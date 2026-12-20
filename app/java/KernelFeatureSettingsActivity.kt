package lucky

import android.database.Cursor
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import lucky.core.Mihomo
import lucky.design.KernelFeatureSettingsDesign
import lucky.design.util.requestResetConfirm
import lucky.util.luckyDir
import lucky.util.withLucky
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import lucky.design.R


class KernelFeatureSettingsActivity : BaseActivity<KernelFeatureSettingsDesign>() {
    override suspend fun main() {
        val configuration = withLucky { queryOverride(Mihomo.OverrideSlot.Persist) }

        defer {
            withLucky {
                patchOverride(Mihomo.OverrideSlot.Persist, configuration)
            }
        }

        val design = KernelFeatureSettingsDesign(
            this,
            configuration
        )

        setContentDesign(design)

        while (isActive) {
            select<Unit> {
                events.onReceive {

                }
                design.requests.onReceive {
                    when (it) {
                        KernelFeatureSettingsDesign.Request.ResetOverride -> {
                            if (design.requestResetConfirm()) {
                                defer {
                                    withLucky {
                                        clearOverride(Mihomo.OverrideSlot.Persist)
                                    }
                                }
                                finish()
                            }
                        }
                        KernelFeatureSettingsDesign.Request.ImportGeoIp -> {
                            val uri = startActivityForResult(
                                ActivityResultContracts.GetContent(),
                                "*/*")
                            importGeoFile(uri, KernelFeatureSettingsDesign.Request.ImportGeoIp)
                        }
                        KernelFeatureSettingsDesign.Request.ImportGeoSite -> {
                            val uri = startActivityForResult(
                                ActivityResultContracts.GetContent(),
                                "*/*")
                            importGeoFile(uri, KernelFeatureSettingsDesign.Request.ImportGeoSite)
                        }
                        KernelFeatureSettingsDesign.Request.ImportCountry -> {
                            val uri = startActivityForResult(
                                ActivityResultContracts.GetContent(),
                                "*/*")
                            importGeoFile(uri, KernelFeatureSettingsDesign.Request.ImportCountry)
                        }
                        KernelFeatureSettingsDesign.Request.ImportASN -> {
                            val uri = startActivityForResult(
                                ActivityResultContracts.GetContent(),
                                "*/*")
                            importGeoFile(uri, KernelFeatureSettingsDesign.Request.ImportASN)
                        }
                    }
                }
            }
        }
    }

    private val validDatabaseExtensions = listOf(
        ".metadb", ".db", ".dat", ".mmdb"
    )

    private suspend fun importGeoFile(uri: Uri?, importType: KernelFeatureSettingsDesign.Request) {
        if (uri == null)
            return

        val cursor: Cursor? = try {
            contentResolver.query(uri, null, null, null, null, null)
        } catch (e: Exception) {
            null
        }
        cursor?.use {
            if (it.moveToFirst()) {
                val columnIndex = it.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val displayName: String =
                    if (columnIndex != -1) it.getString(columnIndex) ?: "" else "";
                val ext = "." + displayName.substringAfterLast(".").lowercase()

                if (!validDatabaseExtensions.contains(ext)) {
                    MaterialAlertDialogBuilder(this)
                        .setTitle(R.string.geofile_unknown_db_format)
                        .setMessage(getString(R.string.geofile_unknown_db_format_message,
                            validDatabaseExtensions.joinToString("/")))
                        .setPositiveButton("OK") { _, _ -> }
                        .show()
                    return
                }
                val outputFileName = when (importType) {
                    KernelFeatureSettingsDesign.Request.ImportGeoIp ->
                        "geoip$ext"
                    KernelFeatureSettingsDesign.Request.ImportGeoSite ->
                        "geosite$ext"
                    KernelFeatureSettingsDesign.Request.ImportCountry ->
                        "country$ext"
                    KernelFeatureSettingsDesign.Request.ImportASN ->
                        "ASN$ext"
                    else -> ""
                }

                val imported = withContext(Dispatchers.IO) {
                    try {
                        val ins = contentResolver.openInputStream(uri)
                            ?: return@withContext false

                        val outputFile = File(luckyDir, outputFileName)
                        val tmpFile = File(luckyDir, "$outputFileName.tmp")

                        ins.use { input ->
                            FileOutputStream(tmpFile).use { output ->
                                input.copyTo(output)
                            }
                        }

                        if (tmpFile.renameTo(outputFile)) {
                            true
                        } else {
                            tmpFile.delete()

                            false
                        }
                    } catch (e: Exception) {
                        false
                    }
                }

                if (imported) {
                    Toast.makeText(this, getString(R.string.geofile_imported, displayName),
                        Toast.LENGTH_LONG).show()
                } else {
                    Toast.makeText(this, R.string.geofile_import_failed,
                        Toast.LENGTH_LONG).show()
                }
                return
            }
        }
        Toast.makeText(this, R.string.geofile_import_failed, Toast.LENGTH_LONG).show()
    }
}