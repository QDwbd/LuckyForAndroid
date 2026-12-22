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

class TileStartActivity : Activity(), CoroutineScope by MainScope() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (savedInstanceState != null) {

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
