package lucky.service

import android.content.Context
import android.net.Uri
import lucky.common.log.Log
import lucky.core.Mihomo
import lucky.core.bridge.LuckyException
import lucky.service.data.Imported
import lucky.service.data.ImportedDao
import lucky.service.data.Pending
import lucky.service.data.PendingDao
import lucky.service.model.Profile
import lucky.service.remote.IFetchObserver
import lucky.service.store.ServiceStore
import lucky.service.util.importedDir
import lucky.service.util.pendingDir
import lucky.service.util.processingDir
import lucky.service.util.sanitizeUrls
import lucky.service.util.sendProfileChanged
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.*
import java.util.concurrent.TimeUnit

object ProfileProcessor {
    internal val profileLock = Mutex()
    private val httpClient = OkHttpClient.Builder()
        .callTimeout(15, TimeUnit.SECONDS)
        .connectTimeout(10, TimeUnit.SECONDS)
        .build()
    private val processLock = Mutex()

    suspend fun apply(context: Context, uuid: UUID, callback: IFetchObserver? = null) {
        processLock.withLock {
            val (snapshot, force) = profileLock.withLock {
                val pending = PendingDao().queryByUUID(uuid)
                    ?: throw IllegalArgumentException("profile $uuid not found")

                pending.enforceFieldValid()

                context.processingDir.deleteRecursively()
                context.processingDir.mkdirs()

                context.pendingDir.resolve(pending.uuid.toString())
                    .copyRecursively(context.processingDir, overwrite = true)

                // Only re-download when the source actually changed (or on
                // first import). Committing local edits to a subscription
                // profile — e.g. user-added groups/providers kept in the
                // overlay — must validate the pending config as-is instead
                // of overwriting it with a fresh fetch.
                val old = ImportedDao().queryByUUID(pending.uuid)
                val force = pending.type != Profile.Type.File &&
                    (old == null || old.source != pending.source || old.type != pending.type)

                pending to force
            }

            fetchAndValid(context, snapshot.source, force, callback)

            mergeOverlay(context, snapshot.uuid, snapshot.type, snapshot.source, callback)

            val info = if (snapshot.type == Profile.Type.Url)
                fetchSubscriptionInfo(snapshot.source)
            else
                null

            profileLock.withLock {

                if (PendingDao().queryByUUID(snapshot.uuid) != snapshot)
                    throw IllegalStateException("profile changed while applying, please retry")

                replaceImported(context, snapshot.uuid)

                val old = ImportedDao().queryByUUID(snapshot.uuid)
                var upload: Long = old?.upload ?: 0
                var download: Long = old?.download ?: 0
                var total: Long = old?.total ?: 0
                var expire: Long = old?.expire ?: 0
                if (info != null) {
                    upload = info[0]
                    download = info[1]
                    total = info[2]
                    expire = info[3]
                }

                val new = Imported(
                    snapshot.uuid,
                    snapshot.name,
                    snapshot.type,
                    snapshot.source,
                    snapshot.interval,
                    upload,
                    download,
                    total,
                    expire,
                    old?.createdAt ?: System.currentTimeMillis()
                )
                if (old != null) {
                    ImportedDao().update(new)
                } else {
                    ImportedDao().insert(new)
                }

                PendingDao().remove(snapshot.uuid)

                context.pendingDir.resolve(snapshot.uuid.toString())
                    .deleteRecursively()

                context.sendProfileChanged(snapshot.uuid)
            }
        }
    }

    suspend fun update(context: Context, uuid: UUID, callback: IFetchObserver?) {
        processLock.withLock {
            val snapshot = profileLock.withLock {
                val imported = ImportedDao().queryByUUID(uuid)
                    ?: throw IllegalArgumentException("profile $uuid not found")

                if (imported.type == Profile.Type.File)
                    throw IllegalArgumentException("file profile cannot be updated")

                context.processingDir.deleteRecursively()
                context.processingDir.mkdirs()

                context.importedDir.resolve(imported.uuid.toString())
                    .copyRecursively(context.processingDir, overwrite = true)

                imported
            }

            fetchAndValid(context, snapshot.source, true, callback)

            mergeOverlay(context, snapshot.uuid, snapshot.type, snapshot.source, callback)

            val info = if (snapshot.type == Profile.Type.Url)
                fetchSubscriptionInfo(snapshot.source)
            else
                null

            profileLock.withLock {
                val current = ImportedDao().queryByUUID(snapshot.uuid)

                if (current == null || current.source != snapshot.source || current.type != snapshot.type)
                    throw IllegalStateException("profile changed while updating, please retry")

                replaceImported(context, snapshot.uuid)

                if (info != null) {
                    ImportedDao().update(
                        current.copy(
                            upload = info[0],
                            download = info[1],
                            total = info[2],
                            expire = info[3]
                        )
                    )
                }

                context.sendProfileChanged(snapshot.uuid)
            }
        }
    }

    /**
     * Merge user-added groups/providers (ProfileOverlay) into the config
     * just fetched into processingDir, then validate the merged result
     * (force=false: no re-download, but provider files for user-added
     * providers are fetched). Runs on every apply/update — manual and
     * automatic updates both funnel through here — before
     * replaceImported publishes the config.
     *
     * If merging or validating the merged config fails, fall back to the
     * plain subscription config so the update still succeeds; the overlay
     * is kept and retried on the next update.
     */
    private suspend fun mergeOverlay(
        context: Context,
        uuid: UUID,
        type: Profile.Type,
        source: String,
        callback: IFetchObserver?,
    ) {
        if (type == Profile.Type.File) return
        if (!ProfileOverlay.hasEntries(context, uuid)) return

        val config = context.processingDir.resolve("config.yaml")
        val original = config.takeIf { it.exists() }?.readText() ?: return
        try {
            val merged = ProfileOverlay.mergeInto(context, uuid, original)
            if (merged == original) return
            config.writeText(merged)
            fetchAndValid(context, source, false, callback)
        } catch (e: CancellationException) {
            config.writeText(original)
            throw e
        } catch (e: Exception) {
            Log.w("Merge overlay failed, keeping subscription config: $e", e)
            config.writeText(original)
        }
    }

    private fun replaceImported(context: Context, uuid: UUID) {
        val target = context.importedDir.resolve(uuid.toString())
        val tmp = context.importedDir.resolve("$uuid.tmp")
        val backup = context.importedDir.resolve("$uuid.old")

        recoverImported(context, uuid)

        tmp.deleteRecursively()
        backup.deleteRecursively()

        context.processingDir.copyRecursively(tmp)

        if (target.exists() && !target.renameTo(backup))
            throw IllegalStateException("replace profile failed")

        if (!tmp.renameTo(target)) {
            backup.renameTo(target)

            throw IllegalStateException("replace profile failed")
        }

        backup.deleteRecursively()
    }

    internal fun recoverImported(context: Context, uuid: UUID) {
        val target = context.importedDir.resolve(uuid.toString())
        val backup = context.importedDir.resolve("$uuid.old")

        if (!target.exists() && backup.exists())
            backup.renameTo(target)
    }

    private suspend fun fetchAndValid(
        context: Context,
        source: String,
        force: Boolean,
        callback: IFetchObserver?
    ) {
        var cb = callback

        val deferred = Mihomo.fetchAndValid(context.processingDir, source, force) {
            try {
                cb?.updateStatus(it)
            } catch (e: Exception) {
                cb = null

                Log.w("Report fetch status: ${e.javaClass.simpleName}")
            }
        }

        awaitFetch(deferred)
    }

    private suspend fun awaitFetch(deferred: CompletableDeferred<Unit>) {
        try {
            deferred.await()
        } catch (e: CancellationException) {

            withContext(NonCancellable) {
                runCatching { deferred.await() }
            }

            throw e
        } catch (e: LuckyException) {

            throw LuckyException(e.message.sanitizeUrls() ?: "fetch failed")
        }
    }

    suspend fun delete(context: Context, uuid: UUID) {
        withContext(NonCancellable) {
            profileLock.withLock {
                ImportedDao().remove(uuid)
                PendingDao().remove(uuid)

                val pending = context.pendingDir.resolve(uuid.toString())
                val imported = context.importedDir.resolve(uuid.toString())

                pending.deleteRecursively()
                imported.deleteRecursively()
                context.importedDir.resolve("$uuid.tmp").deleteRecursively()
                context.importedDir.resolve("$uuid.old").deleteRecursively()
                ProfileOverlay.delete(context, uuid)

                val store = ServiceStore(context)

                if (store.activeProfile == uuid)
                    store.activeProfile = null

                context.sendProfileChanged(uuid)
            }
        }
    }

    suspend fun release(context: Context, uuid: UUID) {
        withContext(NonCancellable) {
            profileLock.withLock {
                PendingDao().remove(uuid)

                context.pendingDir.resolve(uuid.toString()).deleteRecursively()
            }
        }
    }

    suspend fun active(context: Context, uuid: UUID) {
        withContext(NonCancellable) {
            profileLock.withLock {
                if (ImportedDao().exists(uuid)) {
                    val store = ServiceStore(context)

                    store.activeProfile = uuid

                    context.sendProfileChanged(uuid)
                }
            }
        }
    }

    private fun fetchSubscriptionInfo(source: String): LongArray? {
        if (!source.startsWith("http://", true) &&
            !source.startsWith("https://", true)
        )
            return null

        return try {
            val request = Request.Builder()
                .url(source)
                .header("User-Agent", "ClashforWindows/0.19.23")
                .header("Range", "bytes=0-0")
                .build()

            httpClient.newCall(request).execute().use { response ->
                val userinfo = response.headers["subscription-userinfo"]

                if (!response.isSuccessful || userinfo == null) {
                    null
                } else {
                    val result = LongArray(4)

                    for (flag in userinfo.split(";")) {
                        val info = flag.split("=")

                        if (info.size < 2)
                            continue

                        val value = info[1].trim()

                        when {
                            info[0].contains("upload") ->
                                result[0] = value.toLongOrNull() ?: 0

                            info[0].contains("download") ->
                                result[1] = value.toLongOrNull() ?: 0

                            info[0].contains("total") ->
                                result[2] = value.toLongOrNull() ?: 0

                            info[0].contains("expire") ->
                                result[3] = ((value.toDoubleOrNull() ?: 0.0) * 1000).toLong()
                        }
                    }

                    result
                }
            }
        } catch (e: Exception) {

            Log.w("Fetch subscription info failed: ${e.javaClass.simpleName}")

            null
        }
    }

    private fun Pending.enforceFieldValid() {
        val scheme = Uri.parse(source)?.scheme?.lowercase(Locale.getDefault())

        when {
            name.isBlank() ->
                throw IllegalArgumentException("Empty name")

            source.isEmpty() && type != Profile.Type.File ->
                throw IllegalArgumentException("Invalid url")

            source.isNotEmpty() && scheme != "https" && scheme != "http" && scheme != "content" ->
                throw IllegalArgumentException("Unsupported url scheme")

            interval != 0L && TimeUnit.MILLISECONDS.toMinutes(interval) < 15 ->
                throw IllegalArgumentException("Invalid interval")
        }
    }
}
