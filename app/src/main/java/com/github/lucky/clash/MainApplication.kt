package com.github.lucky.clash

import android.app.Application
import android.content.Context
import com.github.lucky.clash.common.Global
import com.github.lucky.clash.common.compat.currentProcessName
import com.github.lucky.clash.common.log.Log
import com.github.lucky.clash.remote.Remote
import com.github.lucky.clash.service.util.sendServiceRecreated
import com.github.lucky.clash.util.clashDir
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
        clashDir.mkdirs();

        val geoipFile = File(clashDir, "geoip.metadb")
        if(!geoipFile.exists()) {
            FileOutputStream(geoipFile).use { output ->
                assets.open("geoip.metadb").use { input ->
                    input.copyTo(output)
                }
            }
        }

        val geositeFile = File(clashDir, "geosite.dat")
        if(!geositeFile.exists()) {
            FileOutputStream(geositeFile).use { output ->
                assets.open("geosite.dat").use { input ->
                    input.copyTo(output)
                }
            }
        }

        val ASNFile = File(clashDir, "ASN.mmdb")
        if(!ASNFile.exists()) {
            FileOutputStream(ASNFile).use { output ->
                assets.open("ASN.mmdb").use { input ->
                    input.copyTo(output)
                }
            }
        }
    }

    fun finalize() {
        Global.destroy()
    }
}