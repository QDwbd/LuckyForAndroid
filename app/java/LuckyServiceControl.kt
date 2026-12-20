package lucky.util

import android.content.Context
import android.content.Intent
import android.net.VpnService
import lucky.common.compat.startForegroundServiceCompat
import lucky.common.constants.Intents
import lucky.common.util.intent
import lucky.design.store.UiStore
import lucky.service.LuckyService
import lucky.service.TunService
import lucky.service.util.sendBroadcastSelf

fun Context.startLuckyService(): Intent? {
    val startTun = UiStore(this).enableVpn

    if (startTun) {
        val vpnRequest = VpnService.prepare(this)
        if (vpnRequest != null)
            return vpnRequest

        startForegroundServiceCompat(TunService::class.intent)
    } else {
        startForegroundServiceCompat(LuckyService::class.intent)
    }

    return null
}

fun Context.stopLuckyService() {
    sendBroadcastSelf(Intent(Intents.ACTION_LUCKY_REQUEST_STOP))
}