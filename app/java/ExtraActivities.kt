package lucky

import android.content.ClipData
import android.content.ClipboardManager
import androidx.core.content.getSystemService
import lucky.core.Mihomo
import lucky.design.MainDesign
import lucky.design.SimpleToolDesign
import lucky.design.ui.ToastDuration
import lucky.util.logsDir
import lucky.util.withLucky
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.Inet4Address
import java.net.NetworkInterface

private fun dirSize(file: File): Long {
    if (!file.exists()) return 0
    if (file.isFile) return file.length()
    return file.walkTopDown().filter { it.isFile }.sumOf { it.length() }
}

/** A7 存储占用：分项统计 + 清日志/缓存（不动配置）。 */
class StorageActivity : BaseActivity<SimpleToolDesign>() {
    override suspend fun main() {
        val design = SimpleToolDesign(this)
        setContentDesign(design)
        design.title("存储占用")
        val configRow = design.row("配置与内核数据")
        val logsRow = design.row("日志")
        val cacheRow = design.row("缓存")
        val totalRow = design.row("总计")
        suspend fun refresh() {
            val (config, logs, cache) = withContext(Dispatchers.IO) {
                val lucky = filesDir.resolve("lucky")
                val otherFiles = dirSize(filesDir) - dirSize(lucky)
                Triple(
                    dirSize(lucky) + otherFiles.coerceAtLeast(0),
                    dirSize(logsDir),
                    (dirSize(cacheDir) - dirSize(logsDir)).coerceAtLeast(0)
                )
            }
            configRow.text = MainDesign.formatBytes(config)
            logsRow.text = MainDesign.formatBytes(logs)
            cacheRow.text = MainDesign.formatBytes(cache)
            totalRow.text = MainDesign.formatBytes(config + logs + cache)
        }
        design.button("清理日志") {
            Thread {
                logsDir.deleteRecursively()
                launch { design.showToast("日志已清理", ToastDuration.Short); refresh() }
            }.start()
        }
        design.button("清理缓存") {
            Thread {
                cacheDir.listFiles()?.forEach {
                    if (it.name != "logs") it.deleteRecursively()
                }
                launch { design.showToast("缓存已清理", ToastDuration.Short); refresh() }
            }.start()
        }
        design.text().text = "清理只删日志与缓存，不动配置和 GEO 数据。"
        refresh()
    }
}

/** A10 本机代理入口：读覆写端口展示监听地址，可复制。 */
class LocalProxyActivity : BaseActivity<SimpleToolDesign>() {
    override suspend fun main() {
        val design = SimpleToolDesign(this)
        setContentDesign(design)
        design.title("本机代理入口")
        val override = runCatching {
            withLucky { queryOverride(Mihomo.OverrideSlot.Persist) }
        }.getOrNull()
        val allowLan = override?.allowLan == true
        val host = if (allowLan) lanIp() ?: "127.0.0.1" else "127.0.0.1"
        fun show(label: String, scheme: String, port: Int?) {
            val value = design.row(label)
            if (port == null || port == 0) {
                value.text = "未在覆写中设置（使用配置中的值）"
            } else {
                val address = "$scheme://$host:$port"
                value.text = address
                design.button("复制 $label") {
                    getSystemService<ClipboardManager>()
                        ?.setPrimaryClip(ClipData.newPlainText(label, address))
                    launch { design.showToast("已复制", ToastDuration.Short) }
                }
            }
        }
        show("Mixed", "socks5", override?.mixedPort)
        show("HTTP", "http", override?.httpPort)
        show("SOCKS", "socks5", override?.socksPort)
        design.text().text = if (allowLan) {
            "警告：已开启允许局域网连接，局域网内其他设备可使用以上代理入口，请确认网络可信。"
        } else {
            "仅本机可用。如需局域网设备使用，在覆写设置里开启「允许局域网连接」并设置端口。"
        }
        if (!luckyRunning) {
            design.text().text = "服务未运行，以上为覆写中配置的入口，启动后生效。"
        }
    }

    private fun lanIp(): String? = runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback }
            .flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
            .firstOrNull { it.isSiteLocalAddress }
            ?.hostAddress
    }.getOrNull()
}
