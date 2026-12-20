package lucky.design

import android.content.Context
import android.view.View
import android.widget.TextView
import com.google.android.material.button.MaterialButton
import lucky.core.model.ConnectionInfo
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 连接详情页：Activity 每秒喂一次最新数据；
 * 连接消失时传 closed=true，保留最后数据只改状态。
 * IP 归属地：core 没有本地查询方法，不显示（不联网查）。
 */
class ConnectionDetailDesign(context: Context) :
    ToolPageDesign<ConnectionDetailDesign.Request>(context) {

    sealed class Request {
        object CloseConnection : Request()
    }

    private val status: TextView
    private val host: TextView
    private val destination: TextView
    private val source: TextView
    private val policy: TextView
    private val chains: TextView
    private val rule: TextView
    private val upload: TextView
    private val download: TextView
    private val startTime: TextView
    private val duration: TextView
    private val process: TextView
    private val network: TextView
    private val type: TextView
    private val id: TextView
    private val closeButton: MaterialButton

    private val timeFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)

    init {
        status = infoRow("状态")
        host = infoRow("主机")
        destination = infoRow("目标地址")
        source = infoRow("源地址")
        policy = infoRow("策略")
        chains = infoRow("策略链")
        rule = infoRow("规则")
        upload = infoRow("上传")
        download = infoRow("下载")
        startTime = infoRow("开始时间")
        duration = infoRow("时长")
        process = infoRow("进程")
        network = infoRow("网络类型")
        type = infoRow("连接类型")
        id = infoRow("连接 ID")

        closeButton = actionButton("关闭此连接") {
            requests.trySend(Request.CloseConnection)
        }
        closeButton.visibility = View.GONE
    }

    /** 主线程调用。closed=true 表示已查不到这条连接（或已关闭）。 */
    fun setConnection(info: ConnectionInfo, closed: Boolean) {
        val active = info.active && !closed
        status.text = if (active) "活跃" else "已关闭"
        host.text = info.host.ifEmpty { "-" }
        destination.text = info.destination.ifEmpty { "-" }
        source.text = info.source.ifEmpty { "-" }
        policy.text = info.policy.ifEmpty { "-" }
        chains.text = info.chains.joinToString(" → ").ifEmpty { "-" }
        rule.text = when {
            info.rule.isNotEmpty() && info.rulePayload.isNotEmpty() ->
                "${info.rule}  ${info.rulePayload}"
            info.rulePayload.isNotEmpty() -> info.rulePayload
            info.rule.isNotEmpty() -> info.rule
            else -> "-"
        }
        upload.text = MainDesign.formatBytes(info.upload)
        download.text = MainDesign.formatBytes(info.download)
        if (info.start > 0) {
            startTime.text = timeFormat.format(Date(info.start))
            val seconds = ((System.currentTimeMillis() - info.start) / 1000)
                .coerceAtLeast(0)
            duration.text = if (seconds >= 3600) {
                String.format(
                    Locale.US, "%d:%02d:%02d",
                    seconds / 3600, seconds % 3600 / 60, seconds % 60
                )
            } else {
                String.format(Locale.US, "%d:%02d", seconds / 60, seconds % 60)
            }
        } else {
            startTime.text = "-"
            duration.text = "-"
        }
        process.text = info.process.ifEmpty { "-" }
        network.text = info.network.ifEmpty { "-" }
        type.text = info.type.ifEmpty { "-" }
        id.text = info.id.ifEmpty { "-" }
        closeButton.visibility = if (active) View.VISIBLE else View.GONE
    }

    /** 打开时就查不到且没有快照数据。 */
    fun setNotFound() {
        status.text = "已关闭（未找到此连接）"
        closeButton.visibility = View.GONE
    }
}
