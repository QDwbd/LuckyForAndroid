package lucky

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import lucky.common.compat.pendingIntentFlags
import lucky.common.util.intent
import lucky.design.R
import lucky.service.StatusProvider
import lucky.util.startLuckyService

class RestartReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> {
                if (!StatusProvider.shouldStartLuckyOnBoot)
                    return

                // 返回非空说明 VPN 授权已被回收、服务没起来，不能静默失败
                if (context.startLuckyService() != null)
                    notifyVpnRevoked(context)
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun notifyVpnRevoked(context: Context) {
        try {
            val manager = NotificationManagerCompat.from(context)

            manager.createNotificationChannel(
                NotificationChannelCompat.Builder(
                    CHANNEL_ID,
                    NotificationManagerCompat.IMPORTANCE_DEFAULT
                ).setName(context.getString(R.string.launch_name)).build()
            )

            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(lucky.service.R.drawable.ic_logo_service)
                .setContentTitle(context.getString(R.string.launch_name))
                .setContentText(context.getString(R.string.boot_start_vpn_revoked))
                .setContentIntent(
                    PendingIntent.getActivity(
                        context,
                        0,
                        MainActivity::class.intent
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                        pendingIntentFlags(PendingIntent.FLAG_UPDATE_CURRENT)
                    )
                )
                .setAutoCancel(true)
                .build()

            manager.notify(NOTIFICATION_ID, notification)
        } catch (e: Exception) {
            // 通知权限未授予等情况下不崩开机流程
        }
    }

    private companion object {
        const val CHANNEL_ID = "lucky_boot_channel"
        const val NOTIFICATION_ID = 1023
    }
}
