package lucky

import lucky.common.log.Log
import lucky.design.ConnectivityDesign
import lucky.design.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URL

class ConnectivityActivity : BaseActivity<ConnectivityDesign>() {
    private var testing = false

    override suspend fun main() {
        val design = ConnectivityDesign(this)
        setContentDesign(design)

        while (isActive) {
            select<Unit> {
                events.onReceive { }
                design.requests.onReceive {
                    when (it) {
                        is ConnectivityDesign.Request.Test ->
                            launch { design.test(it.target) }
                    }
                }
            }
        }
    }

    private suspend fun ConnectivityDesign.test(target: String) {
        if (testing) return

        if (target.isEmpty()) {
            setResult(getString(R.string.connectivity_invalid))
            return
        }

        testing = true
        setTesting()
        try {
            val result = withContext(Dispatchers.IO) { probe(target) }
            setResult(result)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("Connectivity test: $e", e)
            setResult(
                getString(
                    R.string.connectivity_failed,
                    e.message ?: e.javaClass.simpleName
                )
            )
        } finally {
            testing = false
        }
    }

    /** http(s):// 走 HTTP 探测，其余按 host:port（无端口默认 443）做 TCP 连接计时。 */
    private fun probe(target: String): String {
        if (target.startsWith("http://", ignoreCase = true) ||
            target.startsWith("https://", ignoreCase = true)
        ) {
            var connection: HttpURLConnection? = null
            try {
                val start = System.nanoTime()
                connection = (URL(target).openConnection() as HttpURLConnection).apply {
                    connectTimeout = TIMEOUT_MS
                    readTimeout = TIMEOUT_MS
                    requestMethod = "GET"
                    instanceFollowRedirects = false
                    setRequestProperty("User-Agent", "LuckyForAndroid")
                }
                val code = connection.responseCode
                val elapsed = (System.nanoTime() - start) / 1_000_000
                return getString(R.string.connectivity_http_result, code, elapsed)
            } finally {
                connection?.disconnect()
            }
        }

        val (host, port) = parseHostPort(target)
            ?: return getString(R.string.connectivity_invalid)

        Socket().use { socket ->
            val start = System.nanoTime()
            socket.connect(InetSocketAddress(host, port), TIMEOUT_MS)
            val elapsed = (System.nanoTime() - start) / 1_000_000
            return getString(R.string.connectivity_success, elapsed)
        }
    }

    private fun parseHostPort(target: String): Pair<String, Int>? {
        // [IPv6]:port
        if (target.startsWith("[")) {
            val end = target.indexOf(']')
            if (end <= 1) return null
            val host = target.substring(1, end)
            val rest = target.substring(end + 1)
            if (rest.isEmpty()) return host to 443
            if (!rest.startsWith(":")) return null
            val port = rest.substring(1).toIntOrNull() ?: return null
            return if (port in 1..65535) host to port else null
        }

        val colon = target.lastIndexOf(':')
        if (colon < 0) {
            return if (target.contains('/')) null else target to 443
        }

        val host = target.substring(0, colon)
        val port = target.substring(colon + 1).toIntOrNull() ?: return null
        if (host.isEmpty() || host.contains('/') || port !in 1..65535) return null
        return host to port
    }

    companion object {
        private const val TIMEOUT_MS = 5000
    }
}
