package lucky

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.Build
import lucky.common.log.Log
import lucky.design.NetworkInfoDesign
import lucky.design.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.URL

class NetworkInfoActivity : BaseActivity<NetworkInfoDesign>() {
    private var refreshing = false

    override suspend fun main() {
        val design = NetworkInfoDesign(this)
        setContentDesign(design)

        launch { design.refresh() }

        while (isActive) {
            select<Unit> {
                events.onReceive {
                    when (it) {
                        Event.LuckyStart, Event.LuckyStop, Event.ActivityStart ->
                            launch { design.refresh() }
                        else -> Unit
                    }
                }
                design.requests.onReceive {
                    when (it) {
                        NetworkInfoDesign.Request.Refresh -> launch { design.refresh() }
                    }
                }
            }
        }
    }

    private suspend fun NetworkInfoDesign.refresh() {
        if (refreshing) return
        refreshing = true
        try {
            setLocalInfoFromSystem()

            val kind = getString(
                if (luckyRunning) R.string.network_exit_proxy
                else R.string.network_exit_direct
            )
            setExitLoading(kind)

            val exit = try {
                withContext(Dispatchers.IO) { fetchExitIp() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("Fetch exit ip: $e", e)
                null
            }

            if (exit == null) {
                setExitInfo(kind, getString(R.string.network_exit_failed), null, null)
            } else {
                setExitInfo(kind, exit.ip, exit.country, exit.asn)
            }
        } finally {
            refreshing = false
        }
    }

    private fun NetworkInfoDesign.setLocalInfoFromSystem() {
        val none = getString(R.string.tool_none)

        if (Build.VERSION.SDK_INT < 23) {
            // API 23 以下拿不到 LinkProperties，只显示连接类型
            @Suppress("DEPRECATION")
            val info = (getSystemService(Context.CONNECTIVITY_SERVICE)
                as? ConnectivityManager)?.activeNetworkInfo
            setLocalInfo(
                info?.typeName ?: getString(R.string.network_no_connection),
                null, none, none, none, none
            )
            return
        }

        val manager = getSystemService(Context.CONNECTIVITY_SERVICE)
            as? ConnectivityManager
        if (manager == null) {
            setLocalInfo(
                getString(R.string.network_no_connection),
                null, none, none, none, none
            )
            return
        }

        // 服务运行时 activeNetwork 是 VPN 本身，优先找底层真实网络
        val network = manager.allNetworks.firstOrNull { candidate ->
            val caps = manager.getNetworkCapabilities(candidate)
            caps != null &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
        } ?: manager.activeNetwork

        if (network == null) {
            setLocalInfo(
                getString(R.string.network_no_connection),
                null, none, none, none, none
            )
            return
        }

        val caps = manager.getNetworkCapabilities(network)
        val type = when {
            caps == null -> getString(R.string.tool_unknown)
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ->
                getString(R.string.network_wifi)
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ->
                getString(R.string.network_cellular)
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ->
                getString(R.string.network_ethernet)
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) ->
                getString(R.string.network_vpn)
            else -> getString(R.string.network_other)
        }
        val isWifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true

        val link = manager.getLinkProperties(network)
        val addresses = link?.linkAddresses?.mapNotNull { it.address } ?: emptyList()
        val ipv4 = addresses.filterIsInstance<Inet4Address>()
            .mapNotNull { it.hostAddress }
        val ipv6 = addresses.filterIsInstance<Inet6Address>()
            .mapNotNull { it.hostAddress?.substringBefore('%') }
        val gateway = link?.routes
            ?.firstOrNull { it.isDefaultRoute && it.gateway != null }
            ?.gateway?.hostAddress
        val dns = link?.dnsServers?.mapNotNull { it.hostAddress } ?: emptyList()

        setLocalInfo(
            type = type,
            ssidText = if (isWifi) wifiSsid() else null,
            ipv4Text = ipv4.joinToString("\n").ifEmpty { none },
            ipv6Text = ipv6.joinToString("\n").ifEmpty { none },
            gatewayText = gateway ?: none,
            dnsText = dns.joinToString("\n").ifEmpty { none },
        )
    }

    /** 无定位/Wi-Fi 权限时系统返回 unknown，此时隐藏，不申请新权限。 */
    private fun wifiSsid(): String? {
        val ssid = runCatching {
            @Suppress("DEPRECATION")
            (applicationContext.getSystemService(Context.WIFI_SERVICE)
                as? WifiManager)?.connectionInfo?.ssid
        }.getOrNull() ?: return null

        val cleaned = ssid.trim().removeSurrounding("\"")
        return cleaned.takeIf {
            it.isNotEmpty() && it != "<unknown ssid>" && it != "unknown"
        }
    }

    private data class ExitIp(val ip: String, val country: String?, val asn: String?)

    private fun fetchExitIp(): ExitIp? {
        // 先 ipapi（带国家/ASN），失败再退 ipify（只有 IP）
        fetchJson("https://ipapi.co/json/")?.let { json ->
            val ip = json.optString("ip")
            if (ip.isNotEmpty()) {
                val country = listOf(
                    json.optString("country_name"),
                    json.optString("city")
                ).filter { it.isNotEmpty() }.joinToString(" · ")
                val asn = listOf(
                    json.optString("asn"),
                    json.optString("org")
                ).filter { it.isNotEmpty() }.joinToString(" ")
                return ExitIp(
                    ip,
                    country.ifEmpty { null },
                    asn.ifEmpty { null }
                )
            }
        }

        fetchJson("https://api.ipify.org?format=json")?.let { json ->
            val ip = json.optString("ip")
            if (ip.isNotEmpty()) {
                return ExitIp(ip, null, null)
            }
        }

        return null
    }

    private fun fetchJson(url: String): JSONObject? {
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 5000
                readTimeout = 5000
                requestMethod = "GET"
                setRequestProperty("User-Agent", "LuckyForAndroid")
            }
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                null
            } else {
                JSONObject(
                    connection.inputStream.bufferedReader().use { it.readText() }
                )
            }
        } catch (e: Exception) {
            Log.w("Fetch $url: $e", e)
            null
        } finally {
            connection?.disconnect()
        }
    }
}
