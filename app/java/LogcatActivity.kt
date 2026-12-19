package lucky

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.net.Uri
import android.os.IBinder
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import lucky.common.compat.startForegroundServiceCompat
import lucky.common.log.Log
import lucky.common.util.fileName
import lucky.common.util.intent
import lucky.common.util.ticker
import lucky.core.model.LogMessage
import lucky.design.LogcatDesign
import lucky.design.dialog.withModelProgressBar
import lucky.design.model.LogFile
import lucky.design.ui.ToastDuration
import lucky.design.util.showExceptionToast
import lucky.log.LogcatFilter
import lucky.log.LogcatReader
import lucky.util.logsDir
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import java.io.OutputStreamWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine
import lucky.design.R

class LogcatActivity : BaseActivity<LogcatDesign>() {
    private var conn: ServiceConnection? = null

    override suspend fun main() {
        val fileName = intent?.fileName

        if (fileName != null) {
            val file = LogFile.parseFromFileName(fileName) ?: return showInvalid()

            return mainLocalFile(file)
        }

        return mainStreaming()
    }

    private suspend fun mainLocalFile(file: LogFile) {
        val messages = try {
            LogcatReader(this, file).use { it.readAll() }
        } catch (e: Exception) {
            Log.e("Fail to read log file ${file.fileName}: ${e.message}")
            return showInvalid()
        }

        val design = LogcatDesign(this, false)

        setContentDesign(design)

        design.patchMessages(messages)

        while (isActive) {
            when (design.requests.receive()) {
                LogcatDesign.Request.Delete -> {
                    withContext(Dispatchers.IO) {
                        logsDir.resolve(file.fileName).delete()
                    }

                    finish()
                }
                LogcatDesign.Request.Export -> {
                    // 工具栏导出：整份历史文件（原有行为）
                    exportMessages(design, messages, file.date, file.fileName)
                }
                LogcatDesign.Request.ExportFiltered -> {
                    exportMessages(
                        design, design.filteredMessages(), file.date, file.fileName
                    )
                }
                LogcatDesign.Request.Share -> {
                    shareMessages(design.filteredMessages())
                }
                else -> Unit
            }
        }
    }

    private suspend fun mainStreaming() {
        val design = LogcatDesign(this, true)

        setContentDesign(design)

        startForegroundServiceCompat(LogcatService::class.intent)

        val logcat = bindLogcatService()
        val ticker = ticker(500)

        var initial = true

        while (isActive) {
            select<Unit> {
                events.onReceive {

                }
                design.requests.onReceive {
                    when (it) {
                        LogcatDesign.Request.Close -> {
                            stopService(LogcatService::class.intent)
                            startActivity(LogsActivity::class.intent)
                            finish()
                        }
                        LogcatDesign.Request.ExportFiltered -> {
                            val file = LogFile.generate()
                            exportMessages(
                                design, design.filteredMessages(),
                                file.date, file.fileName
                            )
                        }
                        LogcatDesign.Request.Share -> {
                            shareMessages(design.filteredMessages())
                        }
                        else -> Unit
                    }
                }
                if (activityStarted) {
                    ticker.onReceive {
                        val snapshot = logcat.snapshot(initial) ?: return@onReceive

                        design.patchMessages(snapshot.messages)

                        initial = false
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        conn?.let { runCatching { unbindService(it) } }

        super.onDestroy()
    }

    private suspend fun bindLogcatService(): LogcatService {
        return suspendCoroutine { ctx ->
            var resumed = false
            val connection = object : ServiceConnection {
                override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                    if (resumed)
                        return

                    resumed = true

                    val srv = service!!.queryLocalInterface("") as LogcatService

                    ctx.resume(srv)
                }

                override fun onServiceDisconnected(name: ComponentName?) {
                    conn = null
                }
            }

            conn = connection

            if (!bindService(LogcatService::class.intent, connection, Context.BIND_AUTO_CREATE)) {
                conn = null

                ctx.resumeWith(Result.failure(IllegalStateException("bind LogcatService failed")))
            }
        }
    }

    private suspend fun exportMessages(
        design: LogcatDesign,
        messages: List<LogMessage>,
        date: Date,
        fileName: String,
    ) {
        val output = startActivityForResult(
            ActivityResultContracts.CreateDocument("text/plain"),
            fileName
        )

        if (output != null) {
            try {
                withContext(Dispatchers.IO) {
                    writeLogTo(messages, date, output)
                }

                design.showToast(R.string.file_exported, ToastDuration.Long)
            } catch (e: Exception) {
                design.showExceptionToast(e)
            }
        }
    }

    /**
     * 文本分享（项目没有 FileProvider，不分享文件）：
     * 过长只保留最后约 10 万字并注明截断，避免 Binder 事务超限。
     */
    private fun shareMessages(messages: List<LogMessage>) {
        val format = SimpleDateFormat("HH:mm:ss", Locale.US)
        var text = messages.joinToString("\n") {
            "${format.format(it.time)} ${it.level.name}: ${it.message}"
        }
        if (text.isEmpty()) text = "（无日志）"
        if (text.length > SHARE_MAX_CHARS) {
            text = "（内容过长，已截断，仅保留最后部分）\n" +
                text.takeLast(SHARE_MAX_CHARS)
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Lucky 日志")
            putExtra(Intent.EXTRA_TEXT, text)
        }
        runCatching {
            startActivity(Intent.createChooser(intent, "分享日志"))
        }.onFailure { Log.w("Share log: $it", it) }
    }

    @Suppress("BlockingMethodInNonBlockingContext")
    private suspend fun writeLogTo(messages: List<LogMessage>, date: Date, uri: Uri) {
        LogcatFilter(OutputStreamWriter(contentResolver.openOutputStream(uri)), this).use {
            withContext(Dispatchers.Main) {
                withModelProgressBar {
                    configure {
                        isIndeterminate = true
                        max = messages.size
                    }

                    withContext(Dispatchers.IO) {
                        it.writeHeader(date)

                        messages.forEachIndexed { idx, msg ->
                            configure {
                                isIndeterminate = false
                                progress = idx
                            }

                            it.writeMessage(msg)
                        }
                    }
                }
            }
        }
    }

    private fun showInvalid() {
        Toast.makeText(this, R.string.invalid_log_file, Toast.LENGTH_LONG).show()

        finish()
    }

    private companion object {
        const val SHARE_MAX_CHARS = 100_000
    }
}