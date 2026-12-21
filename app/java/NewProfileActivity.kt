package lucky

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.result.contract.ActivityResultContracts
import lucky.common.constants.Intents
import lucky.common.util.intent
import lucky.common.util.setUUID
import lucky.design.NewProfileDesign
import lucky.design.model.ProfileProvider
import lucky.service.model.Profile
import lucky.util.withProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import java.util.*
import lucky.design.R

class NewProfileActivity : BaseActivity<NewProfileDesign>() {
    override suspend fun main() {
        val design = NewProfileDesign(this)

        design.patchProviders(queryProfileProviders())

        setContentDesign(design)

        while (isActive) {
            select<Unit> {
                events.onReceive {

                }
                design.requests.onReceive {
                    when (it) {
                        is NewProfileDesign.Request.Create -> {
                            when (it.provider) {
                                is ProfileProvider.Scan -> importFromScan()
                                is ProfileProvider.Clipboard ->
                                    importFromText(clipboardText())
                                else -> createProfile(it.provider)
                            }
                        }
                        is NewProfileDesign.Request.OpenDetail -> {
                            launchAppDetailed(it.provider)
                        }
                    }
                }
            }
        }
    }

    private suspend fun importFromScan() {
        val result = startActivityForResult(
            ActivityResultContracts.StartActivityForResult(),
            ScanActivity::class.intent
        )
        if (result.resultCode == RESULT_OK)
            importFromText(result.data?.getStringExtra(ScanActivity.EXTRA_RESULT))
    }

    private suspend fun importFromText(text: String?) {
        try {
            val uuid = importNodeLink(text)
            if (uuid != null) {
                android.widget.Toast.makeText(
                    this, R.string.node_import_done, android.widget.Toast.LENGTH_SHORT
                ).show()
                finish()
            } else {
                android.widget.Toast.makeText(
                    this, R.string.node_import_failed, android.widget.Toast.LENGTH_LONG
                ).show()
            }
        } catch (e: Exception) {
            android.widget.Toast.makeText(
                this, e.message ?: getString(R.string.node_import_failed),
                android.widget.Toast.LENGTH_LONG
            ).show()
        }
    }

    private suspend fun createProfile(provider: ProfileProvider) {
                            withProfile {
                                val name = getString(R.string.new_profile)

                                val uuid: UUID? = when (val p = provider) {
                                    is ProfileProvider.File ->
                                        create(Profile.Type.File, name)
                                    is ProfileProvider.Url ->
                                        create(Profile.Type.Url, name)
                                    is ProfileProvider.Scan,
                                    is ProfileProvider.Clipboard -> null
                                    is ProfileProvider.External -> {
                                        val data = p.get()

                                        if (data != null) {
                                            val (uri, initialName) = data

                                            create(
                                                Profile.Type.External,
                                                initialName ?: name,
                                                uri.toString()
                                            )
                                        } else {
                                            null
                                        }
                                    }
                                }

                                if (uuid != null)
                                    launchProperties(uuid)
                            }
    }

    private fun launchAppDetailed(provider: ProfileProvider.External) {
        val data = Uri.fromParts(
            "package",
            provider.intent.component?.packageName ?: return,
            null
        )

        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).setData(data))
    }

    private suspend fun launchProperties(uuid: UUID) {
        val r = startActivityForResult(
            ActivityResultContracts.StartActivityForResult(),
            PropertiesActivity::class.intent.setUUID(uuid)
        )

        if (r.resultCode == Activity.RESULT_OK)
            finish()
    }

    private suspend fun ProfileProvider.External.get(): Pair<Uri, String?>? {
        val result = startActivityForResult(
            ActivityResultContracts.StartActivityForResult(),
            intent
        )

        if (result.resultCode != RESULT_OK)
            return null

        val uri = result.data?.data
        val name = result.data?.getStringExtra(Intents.EXTRA_NAME)

        if (uri != null) {
            return uri to name
        }

        return null
    }

    private suspend fun queryProfileProviders(): List<ProfileProvider> {
        return withContext(Dispatchers.IO) {
            val providers = packageManager.queryIntentActivities(
                Intent(Intents.ACTION_PROVIDE_URL),
                0
            ).map {
                val activity = it.activityInfo

                val name = activity.applicationInfo.loadLabel(packageManager)
                val summary = activity.loadLabel(packageManager)
                val icon = activity.loadIcon(packageManager)
                val intent = Intent(Intents.ACTION_PROVIDE_URL)
                    .setComponent(
                        ComponentName(
                            activity.packageName,
                            activity.name
                        )
                    )

                ProfileProvider.External(name.toString(), summary.toString(), icon, intent)
            }

            listOf(
                ProfileProvider.Scan(this@NewProfileActivity),
                ProfileProvider.Clipboard(this@NewProfileActivity),
                ProfileProvider.File(this@NewProfileActivity),
                ProfileProvider.Url(this@NewProfileActivity)
            ) + providers
        }
    }
}
