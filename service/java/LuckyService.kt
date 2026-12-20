package lucky.service

import android.content.BroadcastReceiver
import android.content.Intent
import android.os.Binder
import android.os.IBinder
import lucky.common.log.Log
import lucky.service.core.luckyRuntime
import lucky.service.core.module.*
import lucky.service.store.ServiceStore
import lucky.common.compat.startForegroundServiceCompat
import lucky.service.util.cancelScope
import lucky.service.util.sendLuckyStopped
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.isActive
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext

class LuckyService : BaseService() {
    private val self: LuckyService
        get() = this

    private var reason: String? = null
    private var owner = false
    private var generation = 0
    private var stopReceiver: BroadcastReceiver? = null

    private val runtime = luckyRuntime {
        val store = ServiceStore(self)

        val close = install(CloseModule(self))
        val config = install(ConfigurationModule(self))
        val network = install(NetworkObserveModule(self))

        if (store.dynamicNotification)
            install(DynamicNotificationModule(self))
        else
            install(StaticNotificationModule(self))

        install(AppListCacheModule(self))
        install(TimeZoneModule(self))

        try {
            while (isActive) {
                val quit = select<Boolean> {
                    close.onEvent {
                        true
                    }
                    config.onEvent {
                        reason = it.message

                        true
                    }
                    network.onEvent {
                        false
                    }
                }

                if (quit) break
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("Create Lucky runtime: ${e.message}", e)

            reason = e.message
        } finally {
            withContext(NonCancellable) {
                if (generation == StatusProvider.generation)
                    StatusProvider.stopping = true

                stopSelf()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()

        if (StatusProvider.serviceRunning) {
            // 非 owner：被 startForegroundService 拉起后必须先 startForeground 再 stopSelf，
            // 否则 Android 12+ 抛 ForegroundServiceDidNotStartInTimeException 杀进程。
            // 用独立通知 id，不顶掉 owner 的通知。
            StaticNotificationModule.createNotificationChannel(this)
            StaticNotificationModule.notifyLoadingNotification(this, R.id.nf_lucky_status_dummy)

            // owner 正在退出时到达的启动请求排队，owner 销毁后重新拉起，不丢失
            if (StatusProvider.stopping)
                StatusProvider.pendingRestart = Intent(this, javaClass)

            return stopSelf()
        }

        owner = true
        generation = StatusProvider.nextGeneration()
        StatusProvider.stopping = false
        StatusProvider.stopReason = null
        StatusProvider.serviceRunning = true
        stopReceiver = StopRequests.register(this)

        StaticNotificationModule.createNotificationChannel(this)
        StaticNotificationModule.notifyLoadingNotification(this)

        runtime.launch()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // 退出中到达的启动请求排队重启；Started 由 owner 加载成功后发（ConfigurationModule）
        if (owner && StatusProvider.stopping)
            StatusProvider.pendingRestart = Intent(this, javaClass)

        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder {
        return Binder()
    }

    override fun onDestroy() {
        if (owner) {
            stopReceiver?.also { runCatching { unregisterReceiver(it) } }
            stopReceiver = null

            StatusProvider.serviceRunning = false
            StatusProvider.currentProfile = null

            sendLuckyStopped(reason ?: StatusProvider.stopReason)

            val restart = StatusProvider.pendingRestart
            StatusProvider.pendingRestart = null
            StatusProvider.stopping = false
            StatusProvider.stopReason = null

            if (restart != null) {
                runCatching { applicationContext.startForegroundServiceCompat(restart) }
                    .onFailure { Log.w("Restart lucky service: $it", it) }
            }
        }

        cancelScope()

        Log.i("LuckyService destroyed: ${reason ?: "successfully"}")

        super.onDestroy()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)

        runtime.requestGc()
    }
}