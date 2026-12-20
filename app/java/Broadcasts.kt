package lucky.remote

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import lucky.common.compat.registerReceiverCompat
import lucky.common.constants.Intents
import lucky.common.constants.Permissions
import lucky.common.log.Log
import java.util.*

class Broadcasts(private val context: Application) {
    interface Observer {
        fun onServiceRecreated()
        fun onStarted()
        fun onStopped(cause: String?)
        fun onProfileChanged()
        fun onProfileUpdateCompleted(uuid: UUID?)
        fun onProfileUpdateFailed(uuid: UUID?, reason: String?)
        fun onProfileLoaded()
    }

    var luckyRunning: Boolean = false

    private var registered = false
    private val receivers = mutableListOf<Observer>()
    private val broadcastReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.`package` != context?.packageName)
                return

            when (intent?.action) {
                Intents.ACTION_SERVICE_RECREATED -> {
                    luckyRunning = false

                    receivers.toList().forEach {
                        it.onServiceRecreated()
                    }
                }
                Intents.ACTION_LUCKY_STARTED -> {
                    luckyRunning = true

                    receivers.toList().forEach {
                        it.onStarted()
                    }
                }
                Intents.ACTION_LUCKY_STOPPED -> {
                    luckyRunning = false

                    receivers.toList().forEach {
                        it.onStopped(intent.getStringExtra(Intents.EXTRA_STOP_REASON))
                    }
                }
                Intents.ACTION_PROFILE_CHANGED ->
                    receivers.toList().forEach {
                        it.onProfileChanged()
                    }
                Intents.ACTION_PROFILE_UPDATE_COMPLETED ->
                    receivers.toList().forEach {
                        it.onProfileUpdateCompleted(uuidOf(intent))
                    }
                Intents.ACTION_PROFILE_UPDATE_FAILED ->
                    receivers.toList().forEach {
                        it.onProfileUpdateFailed(
                            uuidOf(intent),
                            intent.getStringExtra(Intents.EXTRA_FAIL_REASON))
                    }
                Intents.ACTION_PROFILE_LOADED -> {
                    receivers.toList().forEach {
                        it.onProfileLoaded()
                    }
                }
            }
        }
    }

    private fun uuidOf(intent: Intent): UUID? =
        intent.getStringExtra(Intents.EXTRA_UUID)?.let {
            runCatching { UUID.fromString(it) }.getOrNull()
        }

    fun addObserver(observer: Observer) {
        receivers.add(observer)
    }

    fun removeObserver(observer: Observer) {
        receivers.remove(observer)
    }

    fun register() {
        if (registered)
            return

        try {
            context.registerReceiverCompat(broadcastReceiver, IntentFilter().apply {
                addAction(Intents.ACTION_SERVICE_RECREATED)
                addAction(Intents.ACTION_LUCKY_STARTED)
                addAction(Intents.ACTION_LUCKY_STOPPED)
                addAction(Intents.ACTION_PROFILE_CHANGED)
                addAction(Intents.ACTION_PROFILE_UPDATE_COMPLETED)
                addAction(Intents.ACTION_PROFILE_UPDATE_FAILED)
                addAction(Intents.ACTION_PROFILE_LOADED)
            }, Permissions.RECEIVE_SELF_BROADCASTS, null)

            registered = true

            luckyRunning = StatusClient(context).currentProfile() != null
        } catch (e: Exception) {
            Log.w("Register global receiver: $e", e)
        }
    }

    fun unregister() {
        if (!registered)
            return

        try {
            context.unregisterReceiver(broadcastReceiver)

            luckyRunning = false
        } catch (e: Exception) {
            Log.w("Unregister global receiver: $e", e)
        } finally {
            registered = false
        }
    }
}