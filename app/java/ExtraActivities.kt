package lucky

import lucky.design.MainDesign
import lucky.design.SimpleToolDesign
import lucky.design.ui.ToastDuration
import lucky.util.logsDir
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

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
