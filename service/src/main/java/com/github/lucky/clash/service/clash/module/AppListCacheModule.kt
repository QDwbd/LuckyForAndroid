package com.github.lucky.clash.service.clash.module

import android.app.Service
import android.content.Intent
import android.content.pm.PackageInfo
import com.github.lucky.clash.common.log.Log
import com.github.lucky.clash.core.Clash
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import java.util.concurrent.TimeUnit

class AppListCacheModule(service: Service) : Module<Unit>(service) {
    private fun PackageInfo.uniqueUidName(): String =
        if (sharedUserId?.isNotBlank() == true) sharedUserId!! else packageName

    private fun reload() {
        // Single pass: groupBy materialised a List<PackageInfo> per shared-UID
        // group only for its first element and its size. Keep first-seen key
        // order, exactly like groupBy did.
        val grouped = LinkedHashMap<String, Pair<PackageInfo, Int>>()
        for (pkg in service.packageManager.getInstalledPackages(0)) {
            if (pkg.applicationInfo == null) continue
            val key = pkg.uniqueUidName()
            val current = grouped[key]
            grouped[key] = if (current == null) pkg to 1 else current.first to current.second + 1
        }

        val packages = grouped.values.map { (info, size) ->
            if (size == 1) {
                // Force use package name if only one app in a single sharedUid group
                // Example: firefox

                info.applicationInfo!!.uid to info.packageName
            } else {
                info.applicationInfo!!.uid to info.uniqueUidName()
            }
        }

        Clash.notifyInstalledAppsChanged(packages)

        Log.d("Installed ${packages.size} packages cached")
    }

    override suspend fun run() {
        val packageChanged = receiveBroadcast(false, Channel.CONFLATED) {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addDataScheme("package")
        }

        while (true) {
            reload()

            packageChanged.receive()

            delay(TimeUnit.SECONDS.toMillis(10))
        }
    }
}