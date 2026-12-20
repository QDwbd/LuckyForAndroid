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
            val snapshot = profileLock.withLock {
                val pending = PendingDao().queryByUUID(uuid)
                    ?: throw IllegalArgumentException("profile $uuid not found")

                pending.enforceFieldValid()

                context.processingDir.deleteRecursively()
                context.processingDir.mkdirs()

                context.pendingDir.resolve(pending.uuid.toString())
                    .copyRecursively(context.processingDir, overwrite = true)

                pending
            }

            val force = snapshot.type != Profile.Type.File

            fetchAndValid(context, snapshot.source, force, callback)

            val info = if (snapshot.type == Profile.Type.Url)
                fetchSubscriptionInfo(snapshot.source)
            else
                null

            profileLock.withLock {
                // 下载期间 pending 被改/删就明确报错，不能静默丢弃这次提交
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

                // File 配置没有远程源，自动/手动更新都不能覆盖它
                if (imported.type == Profile.Type.File)
                    throw IllegalArgumentException("file profile cannot be updated")

                context.processingDir.deleteRecursively()
                context.processingDir.mkdirs()

                context.importedDir.resolve(imported.uuid.toString())
                    .copyRecursively(context.processingDir, overwrite = true)

                imported
            }

            fetchAndValid(context, snapshot.source, true, callback)

            val info = if (snapshot.type == Profile.Type.Url)
                fetchSubscriptionInfo(snapshot.source)
            else
                null

            profileLock.withLock {
                val current = ImportedDao().queryByUUID(snapshot.uuid)

                // 下载期间被删或源已变更：报错，不用旧源下载结果覆盖新配置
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

    // 原子替换 imported 目录：先完整复制到临时目录，再 rename 交换；
    // 复制失败/崩溃时旧配置原样保留。调用方须持 profileLock。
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

    // 上次替换在 rename 中途崩溃时，把备份目录恢复回来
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
            // Go 侧下载取消不了；等它真正结束再释放 processLock，
            // 避免下一次 apply/update 与它同时写 processing 目录
            withContext(NonCancellable) {
                runCatching { deferred.await() }
            }

            throw e
        } catch (e: LuckyException) {
            // Go 错误信息可能带完整订阅 URL，抛给 UI 前脱敏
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

                val store = ServiceStore(context)

                if (store.activeProfile == uuid)
                    store.activeProfile = null

                context.sendProfileChanged(uuid)
            }
        }
    }

    suspend fun release(context: Context, uuid: UUID): Boolean {
        return withContext(NonCancellable) {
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

    // 返回 [upload, download, total, expire]；取不到或解析失败返回 null，不影响保存。
    // Go 侧下载不回传响应头，这里只发 Range 请求拿 subscription-userinfo 头，
    // 拿到头立刻关连接，不再把整个订阅 body 下载第二遍。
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
            // 异常信息可能带完整订阅 URL，只记类型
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
