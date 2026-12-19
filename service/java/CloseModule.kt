package lucky.service.core.module

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import lucky.common.compat.registerReceiverCompat
import lucky.common.constants.Intents
import lucky.common.constants.Permissions
import lucky.common.log.Log
import lucky.service.StatusProvider
import kotlinx.coroutines.channels.Channel

// 停止请求通道：接收器在 owner 服务 onCreate 里同步注册（不再等 runtime 异步启动），
// 通道 CONFLATED 缓冲，runtime 还没进入 select 时到达的停止也不会丢。
object StopRequests {
    private val channel = Channel<Unit>(Channel.CONFLATED)

    // userStop=true 表示用户主动停止，同时取消已排队的重启请求
    fun requestStop(reason: String? = null, userStop: Boolean = false) {
        if (reason != null)
            StatusProvider.stopReason = reason

        if (userStop)
            StatusProvider.pendingRestart = null

        StatusProvider.stopping = true
        channel.trySend(Unit)
    }

    fun register(service: Service): BroadcastReceiver {
        // 清掉上一代残留的停止信号，避免误杀本代
        while (channel.tryReceive().isSuccess) {
            // drain
        }

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                Log.d("User request close")

                requestStop(userStop = true)
            }
        }

        service.registerReceiverCompat(
            receiver,
            IntentFilter(Intents.ACTION_LUCKY_REQUEST_STOP),
            Permissions.RECEIVE_SELF_BROADCASTS,
            null
        )

        return receiver
    }

    suspend fun awaitStop() {
        channel.receive()
    }
}

class CloseModule(service: Service) : Module<CloseModule.RequestClose>(service) {
    object RequestClose

    override val critical: Boolean = true

    override suspend fun run() {
        StopRequests.awaitStop()

        return enqueueEvent(RequestClose)
    }
}
