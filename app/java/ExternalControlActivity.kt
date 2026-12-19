package lucky

import android.app.Activity
import android.os.Bundle
import android.widget.Toast
import lucky.common.constants.Intents
import lucky.design.R
import lucky.remote.StatusClient
import lucky.util.startLuckyService
import lucky.util.stopLuckyService

/**
 * 外部启停控制。Manifest 上带签名权限，只有同签名应用能触发；
 * lucky://install-config 深链在 [InstallConfigActivity]，不在这里。
 */
class ExternalControlActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // 冷启动时广播状态还没注册/同步，以实时状态为准
        val luckyRunning = StatusClient(this).currentProfile() != null

        when (intent.action) {
            Intents.ACTION_TOGGLE_LUCKY -> if (luckyRunning) {
                stopLucky()
            } else {
                startLucky()
            }

            Intents.ACTION_START_LUCKY -> if (!luckyRunning) {
                startLucky()
            } else {
                Toast.makeText(this, R.string.external_control_started, Toast.LENGTH_LONG).show()
            }

            Intents.ACTION_STOP_LUCKY -> if (luckyRunning) {
                stopLucky()
            } else {
                Toast.makeText(this, R.string.external_control_stopped, Toast.LENGTH_LONG).show()
            }
        }
        finish()
    }

    private fun startLucky() {
        val vpnRequest = startLuckyService()
        if (vpnRequest != null) {
            Toast.makeText(this, R.string.unable_to_start_vpn, Toast.LENGTH_LONG).show()
            return
        }
        Toast.makeText(this, R.string.external_control_started, Toast.LENGTH_LONG).show()
    }

    private fun stopLucky() {
        stopLuckyService()
        Toast.makeText(this, R.string.external_control_stopped, Toast.LENGTH_LONG).show()
    }
}
