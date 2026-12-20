package lucky.service

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.content.Intent
import android.os.Bundle
import lucky.common.Global
import java.util.concurrent.Executors

class StatusProvider : ContentProvider() {
    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        return when (method) {
            METHOD_CURRENT_PROFILE -> {
                return if (serviceRunning)
                    Bundle().apply {
                        putString("name", currentProfile)
                    }
                else
                    null
            }
            else -> super.call(method, arg, extras)
        }
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? {
        throw IllegalArgumentException("Stub!")
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor? {
        throw IllegalArgumentException("Stub!")
    }

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?
    ): Int {
        throw IllegalArgumentException("Stub!")
    }

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int {
        throw IllegalArgumentException("Stub!")
    }

    override fun getType(uri: Uri): String? {
        throw IllegalArgumentException("Stub!")
    }

    override fun onCreate(): Boolean {
        return true
    }

    companion object {
        const val METHOD_CURRENT_PROFILE = "currentProfile"

        private const val LUCKY_SERVICE_RUNNING_FILE = "service_running.lock"

        // 单线程执行器保证启停顺序不乱；文件 IO 不占主线程
        private val bootFileExecutor = Executors.newSingleThreadExecutor()

        @Volatile
        var serviceRunning: Boolean = false
            set(value) {
                field = value

                bootFileExecutor.execute {
                    runCatching { shouldStartLuckyOnBoot = value }
                }
            }

        // owner 正在退出（收到停止请求或 runtime 已结束）时为 true；
        // 期间到达的启动请求记入 pendingRestart，owner 销毁后重新拉起，避免快速停→启丢失
        @Volatile
        var stopping: Boolean = false

        @Volatile
        var pendingRestart: Intent? = null

        @Volatile
        var stopReason: String? = null

        // 每代 owner 递增；旧 runtime 的收尾不能污染新一代的状态
        @Volatile
        var generation: Int = 0
            private set

        fun nextGeneration(): Int = ++generation
        var shouldStartLuckyOnBoot: Boolean
            get() = Global.application.filesDir.resolve(LUCKY_SERVICE_RUNNING_FILE).exists()
            set(value) {
                Global.application.filesDir.resolve(LUCKY_SERVICE_RUNNING_FILE).apply {
                    if (value)
                        createNewFile()
                    else
                        delete()
                }
            }
        @Volatile
        var currentProfile: String? = null

    }
}