package lucky.service

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Intent
import android.net.Network
import lucky.common.compat.startForegroundServiceCompat
import lucky.common.log.Log
import lucky.service.core.LuckyRuntime
import lucky.service.core.LuckyRuntimeScope
import lucky.service.core.module.AppListCacheModule
import lucky.service.core.module.CloseModule
import lucky.service.core.module.ConfigurationModule
import lucky.service.core.module.DynamicNotificationModule
import lucky.service.core.module.NetworkObserveModule
import lucky.service.core.module.StaticNotificationModule
import lucky.service.core.module.StopRequests
import lucky.service.core.module.TimeZoneModule
import lucky.service.store.ServiceStore
import lucky.service.util.cancelScope
import lucky.service.util.sendLuckyStopped
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext

/**
 * LuckyService 与 TunService 共用的服务生命周期与 runtime 主循环：
 * owner 判定、generation、停止接收器、pendingRestart 排队、模块安装与事件循环。
 * 差异（TunModule 安装/开关、underlying networks、销毁前动作）由回调注入，
 * 调用顺序与原两处实现一致。
 */
internal class ServiceHost(
    private val service: Service,
    private val scope: CoroutineScope,
    private val logName: String,
    private val onOwnerDestroy: () -> Unit = {},
) {
    private var reason: String? = null
    private var owner = false
    private var generation = 0
    private var stopReceiver: BroadcastReceiver? = null

    /**
     * runtime 主循环：在 LuckyRuntime 的 block 里调用。
     * installExtra 在 CloseModule 之后、ConfigurationModule 之前安装额外模块；
     * beforeLoop 在进入事件循环前执行；onNetwork 处理网络变化事件；
     * beforeStop 在 finally 里 stopSelf 之前执行。
     */
    suspend fun LuckyRuntimeScope.runRuntime(
        installExtra: LuckyRuntimeScope.() -> Unit = {},
        beforeLoop: suspend () -> Unit = {},
        onNetwork: (Network?) -> Unit = {},
        beforeStop: suspend () -> Unit = {},
    ) {
        val store = ServiceStore(service)

        val close = install(CloseModule(service))
        installExtra()
        val config = install(ConfigurationModule(service))
        val network = install(NetworkObserveModule(service))

        if (store.dynamicNotification)
            install(DynamicNotificationModule(service))
        else
            install(StaticNotificationModule(service))

        install(AppListCacheModule(service))
        install(TimeZoneModule(service))

        try {
            beforeLoop()

            while (currentCoroutineContext().isActive) {
                val quit = select<Boolean> {
                    close.onEvent {
                        true
                    }
                    config.onEvent {
                        reason = it.message

                        true
                    }
                    network.onEvent { n ->
                        onNetwork(n)

                        false
                    }
                }

                if (quit) break
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("Create Lucky runtime: ${e.message}", e)

            reason = e.message
        } finally {
            withContext(NonCancellable) {
                if (generation == StatusProvider.generation)
                    StatusProvider.stopping = true

                beforeStop()

                service.stopSelf()
            }
        }
    }

    fun onCreate(runtime: LuckyRuntime) {
        if (StatusProvider.serviceRunning) {
            // 非 owner：被 startForegroundService 拉起后必须先 startForeground 再 stopSelf，
            // 否则 Android 12+ 抛 ForegroundServiceDidNotStartInTimeException 杀进程。
            // 用独立通知 id，不顶掉 owner 的通知。
            StaticNotificationModule.createNotificationChannel(service)
            StaticNotificationModule.notifyLoadingNotification(service, R.id.nf_lucky_status_dummy)

            // owner 正在退出时到达的启动请求排队，owner 销毁后重新拉起，不丢失
            if (StatusProvider.stopping)
                StatusProvider.pendingRestart = Intent(service, service.javaClass)

            return service.stopSelf()
        }

        owner = true
        generation = StatusProvider.nextGeneration()
        StatusProvider.stopping = false
        StatusProvider.stopReason = null
        StatusProvider.serviceRunning = true
        stopReceiver = StopRequests.register(service)

        StaticNotificationModule.createNotificationChannel(service)
        StaticNotificationModule.notifyLoadingNotification(service)

        runtime.launch()
    }

    /** 退出中到达的启动请求排队重启；Started 由 owner 加载成功后发（ConfigurationModule）。 */
    fun onStartCommand() {
        if (owner && StatusProvider.stopping)
            StatusProvider.pendingRestart = Intent(service, service.javaClass)
    }

    fun onDestroy() {
        if (owner) {
            onOwnerDestroy()

            stopReceiver?.also { runCatching { service.unregisterReceiver(it) } }
            stopReceiver = null

            StatusProvider.serviceRunning = false
            StatusProvider.currentProfile = null

            service.sendLuckyStopped(reason ?: StatusProvider.stopReason)

            val restart = StatusProvider.pendingRestart
            StatusProvider.pendingRestart = null
            StatusProvider.stopping = false
            StatusProvider.stopReason = null

            if (restart != null) {
                runCatching { service.applicationContext.startForegroundServiceCompat(restart) }
                    .onFailure { Log.w("Restart lucky service: $it", it) }
            }
        }

        scope.cancelScope()

        Log.i("$logName destroyed: ${reason ?: "successfully"}")
    }
}
