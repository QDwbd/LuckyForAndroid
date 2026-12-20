package lucky

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.annotation.RequiresApi
import lucky.common.compat.registerReceiverCompat
import lucky.common.constants.Intents
import lucky.common.constants.Permissions
import lucky.common.util.intent
import lucky.remote.StatusClient
import lucky.util.stopLuckyService
import lucky.service.R

@RequiresApi(Build.VERSION_CODES.N)
class TileService : TileService() {
    private var currentProfile = ""
    private var luckyRunning = false
    private var receiverRegistered = false

    @Suppress("DEPRECATION")
    override fun onClick() {
        // 以实时状态为准，不信可能过期的 tile.state
        val name = StatusClient(this).currentProfile()

        luckyRunning = name != null
        currentProfile = name ?: ""

        if (luckyRunning) {
            stopLuckyService()
            updateTile()
            return
        }

        // 启动（含无配置提示、VPN 授权承接）统一走透明 Activity
        val startIntent = TileStartActivity::class.intent
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pendingIntent = PendingIntent.getActivity(
                this,
                0,
                startIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            startActivityAndCollapse(pendingIntent)
        } else {
            startActivityAndCollapse(startIntent)
        }
    }

    override fun onStartListening() {
        super.onStartListening()

        if (!receiverRegistered) {
            receiverRegistered = true
            registerReceiverCompat(
                receiver,
                IntentFilter().apply {
                    addAction(Intents.ACTION_LUCKY_STARTED)
                    addAction(Intents.ACTION_LUCKY_STOPPED)
                    addAction(Intents.ACTION_PROFILE_LOADED)
                    addAction(Intents.ACTION_SERVICE_RECREATED)
                },
                Permissions.RECEIVE_SELF_BROADCASTS,
                null
            )
        }

        val name = StatusClient(this).currentProfile()

        luckyRunning = name != null
        currentProfile = name ?: ""

        updateTile()
    }

    override fun onStopListening() {
        super.onStopListening()

        if (receiverRegistered) {
            receiverRegistered = false
            try {
                unregisterReceiver(receiver)
            } catch (e: IllegalArgumentException) {
                // 未注册/已被系统注销时忽略
            }
        }
    }

    private fun updateTile() {
        val tile = qsTile ?: return

        tile.state = if (luckyRunning)
            Tile.STATE_ACTIVE
        else
            Tile.STATE_INACTIVE

        tile.label = if (currentProfile.isEmpty())
            getText(R.string.launch_name)
        else
            currentProfile

        tile.icon = Icon.createWithResource(this, R.drawable.ic_logo_service)

        tile.updateTile()
    }

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intents.ACTION_LUCKY_STARTED -> {
                    luckyRunning = true

                    currentProfile = ""
                }
                Intents.ACTION_LUCKY_STOPPED, Intents.ACTION_SERVICE_RECREATED -> {
                    luckyRunning = false

                    currentProfile = ""
                }
                Intents.ACTION_PROFILE_LOADED -> {
                    currentProfile = StatusClient(this@TileService).currentProfile() ?: ""
                }
            }

            updateTile()
        }
    }
}