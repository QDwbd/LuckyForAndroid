package lucky

import lucky.common.log.Log
import lucky.core.model.DnsResult
import lucky.design.DnsQueryDesign
import lucky.design.R
import lucky.util.withLucky
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select

class DnsQueryActivity : BaseActivity<DnsQueryDesign>() {
    private var querying = false

    override suspend fun main() {
        val design = DnsQueryDesign(this)
        setContentDesign(design)

        while (isActive) {
            select<Unit> {
                events.onReceive { }
                design.requests.onReceive {
                    when (it) {
                        is DnsQueryDesign.Request.Query ->
                            launch { design.query(it.domain, it.type) }
                    }
                }
            }
        }
    }

    private suspend fun DnsQueryDesign.query(domain: String, type: String) {
        if (querying) return

        if (domain.isEmpty()) {
            setResult(getString(R.string.dns_domain_hint), emptyList())
            return
        }

        if (!luckyRunning) {
            setResult(getString(R.string.dns_not_running), emptyList())
            return
        }

        querying = true
        setQuerying()
        try {
            val json = withLucky { queryDns(domain, type) }
            val result = JSON.decodeFromString(DnsResult.serializer(), json)

            if (result.error != null) {
                setResult(
                    getString(R.string.dns_query_failed, result.error),
                    emptyList()
                )
                return
            }

            val lines = result.answers.map { answer ->
                "${answer.data}\n${answer.name} • ${answer.type} • " +
                    getString(R.string.dns_ttl, answer.ttl)
            }

            val message = buildString {
                append(getString(R.string.dns_status, statusName(result.status)))
                if (result.answers.isEmpty()) {
                    append("\n").append(getString(R.string.dns_no_answers))
                }
                if (result.answers.any { isFakeIp(it.data) }) {
                    append("\n").append(getString(R.string.dns_fake_ip_hint))
                }
            }

            setResult(message, lines)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("Dns query: $e", e)
            setResult(
                getString(R.string.dns_query_failed, e.message ?: e.javaClass.simpleName),
                emptyList()
            )
        } finally {
            querying = false
        }
    }

    private fun statusName(status: Int): String = when (status) {
        0 -> "NOERROR"
        1 -> "FORMERR"
        2 -> "SERVFAIL"
        3 -> "NXDOMAIN"
        4 -> "NOTIMP"
        5 -> "REFUSED"
        else -> status.toString()
    }

    /** fake-ip 段 198.18.0.0/15：198.18.x.x 与 198.19.x.x。 */
    private fun isFakeIp(data: String): Boolean {
        val parts = data.trim().split(".")
        if (parts.size != 4) return false
        val first = parts[0].toIntOrNull() ?: return false
        val second = parts[1].toIntOrNull() ?: return false
        return first == 198 && (second == 18 || second == 19)
    }

}
