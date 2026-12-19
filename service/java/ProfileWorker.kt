package lucky.service

import android.app.PendingIntent
import android.content.Intent
import android.os.Binder
import android.os.IBinder
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import lucky.common.compat.getColorCompat
import lucky.common.compat.pendingIntentFlags
import lucky.common.compat.startForegroundCompat
import lucky.common.constants.Components
import lucky.common.constants.Intents
import lucky.common.id.UndefinedIds
import lucky.common.util.setUUID
import lucky.common.util.uuid
import lucky.service.data.ImportedDao
import lucky.service.util.importedDir
import lucky.service.util.sanitizeUrls
import lucky.service.util.sendProfileUpdateCompleted
import lucky.service.util.sendProfileUpdateFailed
import kotlinx.coroutines.*
import java.util.*
import java.util.concurrent.TimeUnit

class ProfileWorker : BaseService() {
    private val service: ProfileWorker
        get() = this

    // 同一配置同时只跑一个更新任务，重复请求直接合并
    private val jobs = java.util.concurrent.ConcurrentHashMap<UUID, Job>()
    private var scheduleJob: Job? = null

    @Volatile
    private var latestStartId: Int = 0

    override fun onCreate() {
        super.onCreate()

        createChannels()

        foreground()

        launch {
            delay(TimeUnit.SECONDS.toMillis(10))

            while (true) {
                jobs.values.toList().forEach { it.join() }
                scheduleJob?.join()

                if (jobs.values.none { it.isActive } && scheduleJob?.isActive != true) {
                    // 带 startId 停：期间有新请求进来时 stopSelf 返回 false，继续等新任务，
                    // 不会把刚启动的任务连服务一起停掉
                    if (latestStartId == 0 || stopSelfResult(latestStartId)) {
                        if (latestStartId == 0)
                            stopSelf()

                        break
                    }
                }

                delay(TimeUnit.SECONDS.toMillis(1))
            }
        }
    }

    override fun onDestroy() {
        stopForeground(true)

        super.onDestroy()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)

        when (intent?.action) {
            Intents.ACTION_PROFILE_REQUEST_UPDATE -> {
                intent.uuid?.also { uuid ->
                    if (jobs[uuid]?.isActive != true) {
                        val job = launch {
                            run(uuid)
                        }

                        jobs[uuid] = job
                        job.invokeOnCompletion { jobs.remove(uuid, job) }
                    }
                }
            }
            Intents.ACTION_PROFILE_SCHEDULE_UPDATES -> {
                if (scheduleJob?.isActive != true) {
                    scheduleJob = launch {
                        ProfileReceiver.rescheduleAll(service)

                        delay(TimeUnit.SECONDS.toMillis(30))
                    }
                }
            }
        }

        // 任务登记完再更新：看门狗拿到旧 startId 时 stopSelf 会失败并继续等，不会误停新任务
        latestStartId = startId

        return START_NOT_STICKY
    }

    private suspend fun run(uuid: UUID) {
        val imported = ImportedDao().queryByUUID(uuid) ?: return

        try {
            processing(imported.name) {
                ProfileProcessor.update(this, imported.uuid, null)
            }

            completed(imported.uuid, imported.name)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failed(imported.uuid, imported.name, e.message.sanitizeUrls() ?: "Unknown")

            // scheduleNext 按 config.yaml 的修改时间算下一次；失败时文件没变，
            // 不刷新时间会算出 0 间隔、立刻重试形成死循环
            importedDir.resolve(imported.uuid.toString())
                .resolve("config.yaml")
                .setLastModified(System.currentTimeMillis())
        } finally {
            ImportedDao().queryByUUID(uuid)?.also {
                ProfileReceiver.scheduleNext(this, it)
            }
        }
    }

    private fun createChannels() {
        NotificationManagerCompat.from(this).createNotificationChannelsCompat(
            listOf(
                NotificationChannelCompat.Builder(
                    SERVICE_CHANNEL,
                    NotificationManagerCompat.IMPORTANCE_LOW
                ).setName(getString(R.string.profile_service_status)).build(),
                NotificationChannelCompat.Builder(
                    STATUS_CHANNEL,
                    NotificationManagerCompat.IMPORTANCE_LOW
                ).setName(getString(R.string.profile_process_status)).build(),
                NotificationChannelCompat.Builder(
                    RESULT_CHANNEL,
                    NotificationManagerCompat.IMPORTANCE_DEFAULT
                ).setName(getString(R.string.profile_process_result)).build()
            )
        )
    }

    private fun foreground() {
        val notification = NotificationCompat.Builder(this, SERVICE_CHANNEL)
            .setContentTitle(getString(R.string.profile_updater))
            .setContentText(getString(R.string.running))
            .setColor(getColorCompat(R.color.color_lucky))
            .setSmallIcon(R.drawable.ic_logo_service)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()

        startForegroundCompat(R.id.nf_profile_worker, notification)
    }

    private suspend inline fun processing(name: String, block: () -> Unit) {
        val id = UndefinedIds.next()

        val notification = NotificationCompat.Builder(this, STATUS_CHANNEL)
            .setContentTitle(getString(R.string.profile_updating))
            .setContentText(name)
            .setColor(getColorCompat(R.color.color_lucky))
            .setSmallIcon(R.drawable.ic_logo_service)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setGroup(STATUS_CHANNEL)
            .build()

        NotificationManagerCompat.from(applicationContext)
            .notify(id, notification)
        try {
            block()
        } finally {
            withContext(NonCancellable) {
                NotificationManagerCompat.from(applicationContext)
                    .cancel(id)
            }
        }
    }

    private fun resultBuilder(id: Int, uuid: UUID): NotificationCompat.Builder {
        val intent = PendingIntent.getActivity(
            this,
            id,
            Intent().setComponent(Components.PROPERTIES_ACTIVITY).setUUID(uuid),
            pendingIntentFlags(PendingIntent.FLAG_UPDATE_CURRENT)
        )

        return NotificationCompat.Builder(this, RESULT_CHANNEL)
            .setColor(getColorCompat(R.color.color_lucky))
            .setSmallIcon(R.drawable.ic_logo_service)
            .setOnlyAlertOnce(true)
            .setContentIntent(intent)
            .setAutoCancel(true)
            .setGroup(RESULT_CHANNEL)
    }

    private fun completed(uuid: UUID, name: String) {
        val id = UndefinedIds.next()

        val notification = resultBuilder(id, uuid)
            .setContentTitle(getString(R.string.update_successfully))
            .setContentText(getString(R.string.format_update_complete, name))
            .build()

        NotificationManagerCompat.from(this)
            .notify(id, notification)

        sendProfileUpdateCompleted(uuid)
    }

    private fun failed(uuid: UUID, name: String, reason: String) {
        val id = UndefinedIds.next()

        val content = getString(R.string.format_update_failure, name, reason)

        val notification = resultBuilder(id, uuid)
            .setContentTitle(getString(R.string.update_failure))
            .setContentText(content)
            .setStyle(NotificationCompat.BigTextStyle().bigText(content))
            .build()

        NotificationManagerCompat.from(this)
            .notify(id, notification)

        sendProfileUpdateFailed(uuid, reason)
    }

    companion object {
        private const val SERVICE_CHANNEL = "profile_service_channel"
        private const val STATUS_CHANNEL = "profile_status_channel"
        private const val RESULT_CHANNEL = "profile_result_channel"
    }

    override fun onBind(intent: Intent?): IBinder {
        return Binder()
    }
}