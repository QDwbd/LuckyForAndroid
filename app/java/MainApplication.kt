package lucky

import android.app.Application
import android.content.Context
import android.os.Process
import lucky.common.Global
import lucky.common.compat.currentProcessName
import lucky.common.log.Log
import lucky.remote.Remote
import lucky.service.util.sendServiceRecreated
import lucky.util.luckyDir
import java.io.File
import java.io.FileOutputStream


@Suppress("unused")
class MainApplication : Application() {
    override fun attachBaseContext(base: Context?) {
        super.attachBaseContext(base)

        Global.init(this)
    }

    override fun onCreate() {
        super.onCreate()

        val processName = currentProcessName
        extractGeoFiles()

        Log.d("Process $processName started")

        if (processName == packageName) {
            Remote.launch()
        } else {
            sendServiceRecreated()
        }
    }

    private fun extractGeoFiles() {
        try {
            luckyDir.mkdirs()

            extractGeoFile("geoip.metadb")
            extractGeoFile("geosite.dat")
            extractGeoFile("ASN.mmdb")
        } catch (e: Exception) {
            Log.w("Extract geo files: $e", e)
        }
    }

    private fun extractGeoFile(name: String) {
        val file = File(luckyDir, name)

        if (file.exists() && file.length() > 0)
            return

        // 主进程与 :background 进程可能同时解压：各写各的临时文件，
        // 写完再改名，避免互相写坏或留下空/截断的目标文件
        val tmp = File(luckyDir, "$name.${Process.myPid()}.tmp")

        try {
            assets.open(name).use { input ->
                FileOutputStream(tmp).use { output ->
                    input.copyTo(output)
                }
            }

            if (!tmp.renameTo(file))
                tmp.delete()
        } catch (e: Exception) {
            tmp.delete()

            Log.w("Extract $name: $e", e)
        }
    }

    fun finalize() {
        Global.destroy()
    }
}