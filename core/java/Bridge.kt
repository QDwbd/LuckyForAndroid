package lucky.core.bridge

import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.annotation.Keep
import lucky.common.Global
import lucky.common.log.Log
import kotlinx.coroutines.CompletableDeferred
import java.io.File

@Keep
object Bridge {
    external fun nativeReset()
    external fun nativeForceGc()
    external fun nativeQueryTunnelState(): String
    external fun nativeQueryTrafficNow(): Long
    external fun nativeQueryTrafficTotal(): Long
    external fun nativeQueryDashboard(): String
    external fun nativeQueryConnections(): String
    external fun nativeCloseConnection(id: String): Boolean
    external fun nativeNotifyDnsChanged(dnsList: String)
    external fun nativeNotifyTimeZoneChanged(name: String, offset: Int)
    external fun nativeNotifyInstalledAppChanged(uidList: String)
    external fun nativeStartTun(fd: Int, stack: String, gateway: String, portal: String, dns: String, cb: TunInterface): Boolean
    external fun nativeStopTun()
    external fun nativeStartHttp(listenAt: String): String?
    external fun nativeStopHttp()
    external fun nativeQueryGroupNames(excludeNotSelectable: Boolean): String
    external fun nativeQueryGroup(name: String, sort: String): String?
    external fun nativeHealthCheck(completable: CompletableDeferred<Unit>, name: String)
    external fun nativePatchSelector(selector: String, name: String): Boolean
    external fun nativeFetchAndValid(
        completable: FetchCallback,
        path: String,
        url: String,
        force: Boolean
    )

    external fun nativeLoad(completable: CompletableDeferred<Unit>, path: String)
    external fun nativeQueryProviders(): String
    external fun nativeUpdateProvider(
        completable: CompletableDeferred<Unit>,
        type: String,
        name: String
    )

    external fun nativeCloseAllConnections(): Int
    external fun nativeFlushDnsCache()
    external fun nativeUpdateGeoDatabases(completable: CompletableDeferred<Unit>)
    external fun nativeQueryMemory(): Long
    external fun nativeDelayTest(name: String, url: String, timeoutMs: Int): Int
    external fun nativeResetSelector(name: String): Boolean
    external fun nativeQueryProxyDetail(name: String): String?
    external fun nativeReadOverride(slot: Int): String
    external fun nativeWriteOverride(slot: Int, content: String)
    external fun nativeClearOverride(slot: Int)
    external fun nativeSubscribeLogcat(callback: LogcatInterface)
    external fun nativeUnsubscribeLogcat()
    external fun nativeCoreVersion(): String

    private external fun nativeInit(home: String, versionName: String, sdkVersion: Int)

    init {
        System.loadLibrary("bridge")

        val ctx = Global.application

        // 故意 detach 后保活不关闭：nativeInit 不接收这个 fd，用途未核实前不要关
        ParcelFileDescriptor.open(File(ctx.packageCodePath), ParcelFileDescriptor.MODE_READ_ONLY)
            .detachFd()

        val homeDir = ctx.filesDir.resolve("lucky")
        if (!homeDir.isDirectory && !homeDir.mkdirs() && !homeDir.isDirectory) {
            throw IllegalStateException("Failed to create home directory: ${homeDir.absolutePath}")
        }
        val home = homeDir.absolutePath
        val versionName = ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "unknown"
        val sdkVersion = Build.VERSION.SDK_INT

        Log.d("Home = $home")

        nativeInit(home, versionName, sdkVersion)
    }
}