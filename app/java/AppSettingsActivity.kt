package lucky

import android.content.ComponentName
import android.content.pm.PackageManager
import lucky.common.util.componentName
import androidx.activity.result.contract.ActivityResultContracts
import lucky.design.AppSettingsDesign
import lucky.design.R
import lucky.design.ui.ToastDuration
import lucky.design.util.BackgroundImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import lucky.design.model.Behavior
import lucky.service.store.ServiceStore
import lucky.util.ApplicationObserver
import kotlinx.coroutines.isActive
import kotlinx.coroutines.selects.select

class AppSettingsActivity : BaseActivity<AppSettingsDesign>(), Behavior {
    override suspend fun main() {
        val design = AppSettingsDesign(
            this,
            uiStore,
            ServiceStore(this),
            this,
            luckyRunning,
            ::onHideIconChange,
            onBackgroundTransparencyChange = { updateBackgroundAlpha() },
        )

        setContentDesign(design)

        while (isActive) {
            select<Unit> {
                events.onReceive {
                    when (it) {
                        Event.LuckyStart, Event.LuckyStop, Event.ServiceRecreated ->
                            recreate()
                        else -> Unit
                    }
                }
                design.requests.onReceive {
                    when (it) {
                        AppSettingsDesign.Request.ReCreateAllActivities ->
                            recreateAll()
                        AppSettingsDesign.Request.PickBackground ->
                            launch { pickBackground(design) }
                        AppSettingsDesign.Request.ClearBackground -> {
                            BackgroundImage.clear(this@AppSettingsActivity)
                            recreateAll()
                        }
                    }
                }
            }
        }
    }

    private fun recreateAll() {
        ApplicationObserver.createdActivities.forEach {
            it.recreate()
        }
    }

    /** 选 JPG/PNG 背景图，复制进内部存储后重建全部页面生效。 */
    private suspend fun pickBackground(design: AppSettingsDesign) {
        val uri = startActivityForResult(
            ActivityResultContracts.OpenDocument(),
            arrayOf("image/jpeg", "image/png")
        ) ?: return

        val copied = withContext(Dispatchers.IO) {
            try {
                val target = BackgroundImage.file(this@AppSettingsActivity)
                val temp = java.io.File(target.parentFile, target.name + ".tmp")
                contentResolver.openInputStream(uri)?.use { input ->
                    temp.outputStream().use { output -> input.copyTo(output) }
                } ?: return@withContext false

                // 先验能解码再换入，坏图不覆盖旧背景
                val bounds = android.graphics.BitmapFactory.Options()
                    .apply { inJustDecodeBounds = true }
                android.graphics.BitmapFactory.decodeFile(temp.absolutePath, bounds)
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                    temp.delete()
                    return@withContext false
                }

                if (target.exists()) target.delete()
                temp.renameTo(target)
            } catch (e: Exception) {
                false
            }
        }

        if (copied) {
            BackgroundImage.invalidate()
            recreateAll()
        } else {
            design.showToast(R.string.background_pick_failed, ToastDuration.Long)
        }
    }

    override var autoRestart: Boolean
        get() {
            val status = packageManager.getComponentEnabledSetting(
                RestartReceiver::class.componentName
            )

            return status == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        }
        set(value) {
            val status = if (value)
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            else
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED

            packageManager.setComponentEnabledSetting(
                RestartReceiver::class.componentName,
                status,
                PackageManager.DONT_KILL_APP,
            )
        }

    private fun onHideIconChange(hide: Boolean) {
        val newState = if (hide) {
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        } else {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        }
        packageManager.setComponentEnabledSetting(
            ComponentName(this, mainActivityAlias),
            newState,
            PackageManager.DONT_KILL_APP
        )
    }
}