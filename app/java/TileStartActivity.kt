package lucky

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import lucky.design.R
import lucky.remote.StatusClient
import lucky.util.startLuckyService
import lucky.util.withProfile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Quick Settings Tile 的透明启动页：承接 VPN 授权结果，授权通过后真正启动服务。
 * Tile 本身拿不到授权结果，所以点击启动统一走这里。
 */
class TileStartActivity : Activity(), CoroutineScope by MainScope() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (savedInstanceState != null) {
            // 授权弹窗期间被系统回收重建时不再重复发起，避免叠弹窗
            finish()
            return
        }

        if (StatusClient(this).currentProfile() != null) {
            finish()
            return
        }

        launch {
            try {
                val active = withProfile { queryActive() }

                if (active == null || !active.imported) {
                    Toast.makeText(
                        this@TileStartActivity,
                        R.string.no_profile_selected,
                        Toast.LENGTH_LONG
                    ).show()
                    finish()
                    return@launch
                }

                val vpnRequest = startLuckyService()

                if (vpnRequest == null) {
                    finish()
                } else {
                    @Suppress("DEPRECATION")
                    startActivityForResult(vpnRequest, REQUEST_VPN)
                }
            } catch (e: Exception) {
                Toast.makeText(
                    this@TileStartActivity,
                    R.string.unable_to_start_vpn,
                    Toast.LENGTH_LONG
                ).show()
                finish()
            }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)

        if (requestCode == REQUEST_VPN) {
            if (resultCode == RESULT_OK && startLuckyService() != null) {
                Toast.makeText(this, R.string.unable_to_start_vpn, Toast.LENGTH_LONG).show()
            } else if (resultCode != RESULT_OK) {
                Toast.makeText(this, R.string.unable_to_start_vpn, Toast.LENGTH_LONG).show()
            }
        }

        finish()
    }

    override fun onDestroy() {
        cancel()
        super.onDestroy()
    }

    private companion object {
        const val REQUEST_VPN = 1
    }
}
