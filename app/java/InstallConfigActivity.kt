package lucky

import android.app.Activity
import android.app.AlertDialog
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import lucky.common.util.intent
import lucky.common.util.setUUID
import lucky.design.R
import lucky.service.model.Profile
import lucky.util.withProfile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * lucky://install-config 深链入口。无签名权限（浏览器等外部应用可达），
 * 因此导入前必须校验参数并经用户确认；启停控制仍在
 * [ExternalControlActivity] 的签名权限内。
 */
class InstallConfigActivity : Activity(), CoroutineScope by MainScope() {
    private var importing = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val uri = intent.data
        val url = uri?.getQueryParameter("url")?.trim()
        val rawName = uri?.getQueryParameter("name")?.trim()
        val name = if (rawName.isNullOrEmpty()) getString(R.string.new_profile) else rawName
        val type = when (uri?.getQueryParameter("type")?.lowercase(Locale.ROOT)) {
            null, "", "url" -> Profile.Type.Url
            "file" -> Profile.Type.File
            else -> null
        }

        if (uri == null || type == null || !isValidUrl(url) || name.length > MAX_NAME_LENGTH) {
            Toast.makeText(this, R.string.install_config_invalid, Toast.LENGTH_LONG).show()
            finish()
            return
        }

        AlertDialog.Builder(this)
            .setTitle(R.string.install_config_title)
            .setMessage(getString(R.string.install_config_message, name, url))
            .setPositiveButton(R.string.import_) { _, _ -> importProfile(type, name, url!!) }
            .setNegativeButton(R.string.cancel) { _, _ -> finish() }
            .setOnCancelListener { finish() }
            .show()
    }

    private fun isValidUrl(url: String?): Boolean {
        if (url.isNullOrEmpty() || url.length > MAX_URL_LENGTH)
            return false

        val parsed = Uri.parse(url)
        val scheme = parsed.scheme?.lowercase(Locale.ROOT)

        return (scheme == "http" || scheme == "https") && !parsed.host.isNullOrEmpty()
    }

    private fun importProfile(type: Profile.Type, name: String, url: String) {
        if (importing)
            return
        importing = true

        launch {
            try {
                val uuid = withProfile {
                    create(type, name).also {
                        patch(it, name, url, 0)
                    }
                }
                startActivity(PropertiesActivity::class.intent.setUUID(uuid))
            } catch (e: Exception) {
                Toast.makeText(
                    this@InstallConfigActivity,
                    e.message ?: getString(R.string.install_config_failed),
                    Toast.LENGTH_LONG
                ).show()
            } finally {
                finish()
            }
        }
    }

    override fun onDestroy() {
        cancel()
        super.onDestroy()
    }

    private companion object {
        const val MAX_NAME_LENGTH = 128
        const val MAX_URL_LENGTH = 8192
    }
}
