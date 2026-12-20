package lucky.design

import android.content.Context
import android.widget.TextView

class KernelStatusDesign(context: Context) :
    ToolPageDesign<KernelStatusDesign.Request>(context) {
    sealed class Request {
        object Refresh : Request()
    }

    private val version: TextView
    private val mode: TextView
    private val memory: TextView
    private val connections: TextView

    init {
        version = infoRow(context.getString(R.string.kernel_version))
        mode = infoRow(context.getString(R.string.kernel_mode))
        memory = infoRow(context.getString(R.string.kernel_memory))
        connections = infoRow(context.getString(R.string.kernel_connections))

        actionButton(context.getString(R.string.tool_refresh)) {
            requests.trySend(Request.Refresh)
        }
    }

    fun setStatus(versionText: String, modeText: String, memoryText: String, connectionsText: String) {
        version.text = versionText
        mode.text = modeText
        memory.text = memoryText
        connections.text = connectionsText
    }
}
