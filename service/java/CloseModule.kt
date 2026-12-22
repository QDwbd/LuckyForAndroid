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

object StopRequests {
    private val channel = Channel<Unit>(Channel.CONFLATED)

    fun requestStop(reason: String? = null, userStop: Boolean = false) {
        if (reason != null)
            StatusProvider.stopReason = reason

        if (userStop)
            StatusProvider.pendingRestart = null

        StatusProvider.stopping = true
        channel.trySend(Unit)
    }

    fun register(service: Service): BroadcastReceiver {

        while (channel.tryReceive().isSuccess) {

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
