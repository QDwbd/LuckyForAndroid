package lucky.design

import android.content.Context
import android.view.View
import android.widget.TextView

class NetworkInfoDesign(context: Context) : ToolPageDesign<NetworkInfoDesign.Request>(context) {
    sealed class Request {
        object Refresh : Request()
    }

    private val connectionType: TextView
    private val ssid: TextView
    private val ipv4: TextView
    private val ipv6: TextView
    private val gateway: TextView
    private val dnsServers: TextView
    private val exitKind: TextView
    private val exitIp: TextView
    private val country: TextView
    private val asn: TextView

    init {
        sectionTitle(context.getString(R.string.tool_network_info))
        connectionType = infoRow(context.getString(R.string.network_connection_type))
        ssid = infoRow(context.getString(R.string.network_ssid))
        ipv4 = infoRow(context.getString(R.string.network_local_ipv4))
        ipv6 = infoRow(context.getString(R.string.network_local_ipv6))
        gateway = infoRow(context.getString(R.string.network_gateway))
        dnsServers = infoRow(context.getString(R.string.network_dns_servers))

        sectionTitle(context.getString(R.string.network_exit_ip))
        exitKind = infoRow(context.getString(R.string.network_exit_kind))
        exitIp = infoRow(context.getString(R.string.network_exit_ip))
        country = infoRow(context.getString(R.string.network_country))
        asn = infoRow(context.getString(R.string.network_asn))

        actionButton(context.getString(R.string.tool_refresh)) {
            requests.trySend(Request.Refresh)
        }
    }

    /** ssid 为 null 时整行隐藏（无权限或非 Wi-Fi 时降级）。 */
    fun setLocalInfo(
        type: String,
        ssidText: String?,
        ipv4Text: String,
        ipv6Text: String,
        gatewayText: String,
        dnsText: String,
    ) {
        connectionType.text = type
        setRow(ssid, ssidText)
        ipv4.text = ipv4Text
        ipv6.text = ipv6Text
        gateway.text = gatewayText
        dnsServers.text = dnsText
    }

    fun setExitLoading(kind: String) {
        exitKind.text = kind
        exitIp.text = context.getString(R.string.tool_loading)
        setRow(country, null)
        setRow(asn, null)
    }

    fun setExitInfo(kind: String, ip: String, countryText: String?, asnText: String?) {
        exitKind.text = kind
        exitIp.text = ip
        setRow(country, countryText)
        setRow(asn, asnText)
    }

    private fun setRow(value: TextView, text: String?) {
        // 标签在值的前一个兄弟节点，一起显隐
        val label = column.getChildAt(column.indexOfChild(value) - 1)
        if (text.isNullOrEmpty()) {
            label.visibility = View.GONE
            value.visibility = View.GONE
        } else {
            label.visibility = View.VISIBLE
            value.visibility = View.VISIBLE
            value.text = text
        }
    }
}
