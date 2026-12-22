package lucky

import android.net.Uri
import android.util.Base64
import org.json.JSONObject
import java.net.URLDecoder

/**
 * 节点分享链接解析（像 Shadowrocket 扫码/剪贴板导入）。
 * mihomo 内核支持的协议有分享链接格式的都支持：
 * ss/ssr/vmess/vless/trojan/hysteria/hysteria2/tuic/socks5/http(s)代理/
 * wireguard/snell/anytls/mieru/ssh，及 http(s) 订阅链接（无账号密码时）、
 * base64 全格式（整段订阅、套娃、多行混合、链接内编码部分）、YAML 配置文本、
 * Shadowrocket 旧式格式（userinfo base64、remarks/peer/tls/udp/xtls/obfs 等参数）。
 * 内核不支持：naive、socks4；direct/dns/reject 无链接格式。
 */
object NodeLink {
    sealed class Result {
        /** 订阅链接：弹窗询问只添加节点还是添加整个配置 */
        data class Subscription(val url: String) : Result()

        /** 节点条目（proxies 段内容）和节点名，添加到当前配置或填模板新建 */
        data class Nodes(
            val name: String,
            val entries: String,
            val names: List<String>
        ) : Result()

        /** YAML 配置文本：弹窗询问只提取节点还是添加整个配置 */
        data class YamlConfig(
            val name: String,
            val entries: String,
            val names: List<String>,
            val wholeYaml: String
        ) : Result()
    }

    private val schemes = listOf(
        "ss://", "ssr://", "vmess://", "vless://", "trojan://", "trojan-go://",
        "hysteria2://", "hy2://", "hysteria://", "hy://", "tuic://",
        "socks5://", "socks5h://", "socks://",
        "wireguard://", "wg://", "snell://", "anytls://", "mieru://", "ssh://"
    )

    // http(s) 带账号密码的是代理节点链接，不带的是订阅链接
    private fun isNodeLink(link: String): Boolean =
        schemes.any { link.startsWith(it, true) } ||
            ((link.startsWith("http://", true) || link.startsWith("https://", true)) &&
                link.substringAfter("://").substringBefore('/').contains('@'))

    private val uuidRegex =
        Regex("(?i)[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")

    /** 节点名：#fragment 优先，其次 Shadowrocket 的 remarks 参数 */
    private fun nameOf(uri: Uri, default: String): String =
        uri.fragment?.let { decode(it) }?.ifEmpty { null }
            ?: uri.getQueryParameter("remarks")?.ifEmpty { null }
            ?: default

    /** userinfo 原样百分号解码（不把 base64 的 + 变成空格） */
    private fun userInfoOf(uri: Uri): String? = uri.encodedUserInfo?.let { Uri.decode(it) }

    /** 旧式 userinfo 取 uuid：纯 uuid / 明文 auto:uuid / base64(auto:uuid) */
    private fun extractUuid(userInfo: String): String? {
        uuidRegex.find(userInfo)?.let { return it.value }
        val decoded = decodeBase64Deep(userInfo) { uuidRegex.containsMatchIn(it) } ?: return null
        return uuidRegex.find(decoded)?.value
    }

    /** 旧式 vmess userinfo 取 cipher 和 uuid：明文 cipher:uuid / base64(cipher:uuid) / 纯 uuid */
    private fun extractCipherUuid(userInfo: String): Pair<String, String>? {
        val plain = if (uuidRegex.containsMatchIn(userInfo)) userInfo
        else decodeBase64Deep(userInfo) { uuidRegex.containsMatchIn(it) } ?: return null
        val uuid = uuidRegex.find(plain)?.value ?: return null
        val cipher = plain.substringBefore(':')
            .takeIf { plain.contains(':') && it.isNotEmpty() && !uuidRegex.matches(it) } ?: "auto"
        return cipher to uuid
    }

    /** 旧式 trojan 密码是 base64(password)，带 remarks/peer 等旧参数时才解，避免误解明文密码 */
    private fun extractPassword(userInfo: String, oldFormat: Boolean): String {
        if (oldFormat) {
            decodeBase64Deep(userInfo) { d ->
                d.isNotEmpty() && d.none { it.code < 32 }
            }?.let { return it }
        }
        return userInfo
    }

    fun parse(raw: String?): Result? = parse(raw, 0)

    private fun parse(raw: String?, depth: Int): Result? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty() || depth > 5) return null

        // 节点链接（多行混合、每行 base64、base64 套 base64 都递归解开收集）
        val links = collectLinks(text, depth)
        if (links.isNotEmpty()) {
            val proxies = links.mapNotNull { parseNode(it) }
            if (proxies.isNotEmpty())
                return Result.Nodes(
                    proxies.first().first,
                    proxies.joinToString("") { it.second }.trimEnd(),
                    proxies.map { it.first }
                )
        }

        // YAML 配置文本（Lucky/mihomo 格式）
        parseYamlProxies(text)?.let { return it }

        // 整段 base64（订阅内容、套娃编码、base64 里是 YAML/订阅链接）
        decodeWholeBase64(text)?.let { decoded ->
            if (decoded != text) parse(decoded, depth + 1)?.let { return it }
        }

        // 单个 http(s) 链接当订阅
        if ((text.startsWith("http://", true) || text.startsWith("https://", true)) &&
            !text.contains(Regex("\\s"))
        ) {
            val uri = Uri.parse(text)
            if (!uri.host.isNullOrEmpty()) return Result.Subscription(text)
        }

        return null
    }

    /** 收集文本里所有节点链接：明文行、base64 行、整段 base64 递归解码。 */
    private fun collectLinks(text: String, depth: Int): List<String> {
        if (depth > 5) return emptyList()
        val links = mutableListOf<String>()

        // vmess/ss/ssr 的 base64 载荷被换行折断时先拼回去
        val joined = if (Regex("(?i)^(vmess|ss|ssr)://[A-Za-z0-9+/=_\\s-]+(#.*)?$", RegexOption.DOT_MATCHES_ALL)
                .matches(text)
        ) text.replace(Regex("\\s+"), "") else text

        for (token in joined.split(Regex("\\s+"))) {
            val link = token.trim().trim(',', '"', '\'')
            if (link.isEmpty()) continue
            when {
                isNodeLink(link) -> links.add(link)
                // 每行单独 base64 编码（里面可能是链接、也是 base64、或多行）
                else -> decodeBase64Token(link)?.let { links.addAll(collectLinks(it, depth + 1)) }
            }
        }

        // 整段 base64（带换行折断的订阅内容）
        if (links.isEmpty()) {
            decodeWholeBase64(text)?.let { decoded ->
                if (decoded != text) links.addAll(collectLinks(decoded, depth + 1))
            }
        }
        return links.distinct()
    }

    private fun decodeWholeBase64(text: String): String? {
        val compact = text.replace(Regex("\\s+"), "")
        return decodeBase64Token(compact)
    }

    /** 像 base64 才解，解出来必须是可打印文本，防止普通词误解。 */
    private fun decodeBase64Token(token: String): String? {
        if (token.length < 16) return null
        if (!token.matches(Regex("^[A-Za-z0-9+/_-]+={0,2}$"))) return null
        val decoded = decodeBase64Text(token) ?: return null
        if (decoded.any { it.code < 32 && it != '\n' && it != '\r' && it != '\t' }) return null
        return decoded
    }

    /** base64 套 base64：一直解到满足条件或解不动为止。 */
    private fun decodeBase64Deep(value: String, accept: (String) -> Boolean): String? {
        var current = value.trim().replace(Regex("\\s+"), "")
        repeat(5) {
            val decoded = decodeBase64Text(current) ?: return null
            if (accept(decoded)) return decoded
            current = decoded.trim()
        }
        return null
    }

    private fun parseYamlProxies(text: String): Result.YamlConfig? {
        val lines = text.lines()
        val start = lines.indexOfFirst { it.trimEnd() == "proxies:" }
        if (start < 0) return null
        val block = mutableListOf<String>()
        for (line in lines.drop(start + 1)) {
            if (line.isNotEmpty() && !line[0].isWhitespace() && !line.startsWith("-")) break
            block.add(line)
        }
        val entries = block.joinToString("\n").trimEnd()
        val names = Regex("""(?m)^\s*-\s*\{?\s*name:\s*'?([^',}\n]+)'?""")
            .findAll(entries).map { it.groupValues[1].trim() }.filter { it.isNotEmpty() }.toList()
        if (names.isEmpty()) return null
        // 条目统一缩进到 proxies 下面（- 在第 2 列）
        val baseIndent = entries.lines()
            .firstOrNull { it.trimStart().startsWith("-") }
            ?.takeWhile { it == ' ' }?.length ?: 2
        val normalized = entries.lines().joinToString("\n") { line ->
            when {
                line.isBlank() -> line
                baseIndent >= 2 -> line.drop(baseIndent - 2)
                else -> " ".repeat(2 - baseIndent) + line
            }
        }
        return Result.YamlConfig(names.first(), normalized, names, text)
    }

    // 用内置模板（全局设置/策略组/规则集/规则）新建配置，只换 proxies 和组里节点名
    fun templateYaml(entries: String, names: List<String>, template: String): String =
        template
            .replace("__PROXIES__", entries.trimEnd())
            .replace("__NODES__", names.joinToString(", ") { q(it) })

    /** 返回 节点名 to proxies 条目 yaml */
    private fun parseNode(link: String): Pair<String, String>? = try {
        when {
            link.startsWith("ssr://", true) -> parseSsr(link)
            link.startsWith("ss://", true) -> parseSs(link)
            link.startsWith("vmess://", true) -> parseVmess(link)
            link.startsWith("vless://", true) -> parseVlessTrojan(link, "vless")
            link.startsWith("trojan://", true) || link.startsWith("trojan-go://", true) ->
                parseVlessTrojan(link, "trojan")
            link.startsWith("hysteria2://", true) || link.startsWith("hy2://", true) ->
                parseHysteria2(link)
            link.startsWith("hysteria://", true) || link.startsWith("hy://", true) ->
                parseHysteria(link)
            link.startsWith("tuic://", true) -> parseTuic(link)
            link.startsWith("wireguard://", true) || link.startsWith("wg://", true) ->
                parseWireGuard(link)
            link.startsWith("snell://", true) -> parseSnell(link)
            link.startsWith("anytls://", true) -> parseAnyTls(link)
            link.startsWith("mieru://", true) -> parseMieru(link)
            link.startsWith("ssh://", true) -> parseSsh(link)
            link.startsWith("http://", true) || link.startsWith("https://", true) ->
                parseHttp(link)
            link.startsWith("socks5://", true) || link.startsWith("socks5h://", true) ||
                link.startsWith("socks://", true) -> parseSocks(link)
            else -> null
        }
    } catch (e: Exception) {
        null
    }

    private fun parseSs(link: String): Pair<String, String>? {
        // ss://base64(method:password)@host:port#name
        // ss://method:password@host:port#name（SIP002 明文或 base64 userinfo）
        // ss://base64(method:password@host:port)#name（旧格式）
        val uri = Uri.parse(link)
        val name = nameOf(uri, "SS")
        var method: String
        var password: String
        var host: String
        var port: Int
        // SIP002 plugin 参数，或 Shadowrocket 旧式 obfs/obfs-host 参数
        var plugin: String? = uri.getQueryParameter("plugin")
            ?: uri.getQueryParameter("obfs")?.let { obfs ->
                "obfs-local;obfs=$obfs" +
                    (uri.getQueryParameter("obfs-host") ?: uri.getQueryParameter("obfsParam"))
                        ?.let { ";obfs-host=$it" }.orEmpty()
            }

        val userInfo = userInfoOf(uri)
        if (userInfo != null && uri.host != null) {
            val plain = if (userInfo.contains(':')) decode(userInfo)
            else decodeBase64Deep(userInfo) { it.contains(':') } ?: return null
            val idx = plain.indexOf(':')
            if (idx < 0) return null
            method = plain.substring(0, idx)
            password = plain.substring(idx + 1)
            host = uri.host!!
            port = uri.port
        } else {
            val body = link.substring(5).substringBefore('#').substringBefore('?')
            val plain = decodeBase64Deep(body) { it.contains('@') && it.contains(':') } ?: return null
            val at = plain.lastIndexOf('@')
            if (at < 0) return null
            val cred = plain.substring(0, at)
            val idx = cred.indexOf(':')
            if (idx < 0) return null
            method = cred.substring(0, idx)
            password = cred.substring(idx + 1)
            val hp = plain.substring(at + 1)
            host = hp.substringBeforeLast(':').trim('[', ']')
            port = hp.substringAfterLast(':').toIntOrNull() ?: return null
        }
        if (port <= 0) return null

        return name to buildString {
            appendLine("  - name: ${q(name)}")
            appendLine("    type: ss")
            appendLine("    server: ${q(host)}")
            appendLine("    port: $port")
            appendLine("    cipher: ${q(method)}")
            appendLine("    password: ${q(password)}")
            appendLine("    udp: ${uri.getQueryParameter("udp") != "0"}")
            if (!plugin.isNullOrEmpty()) {
                val parts = plugin.split(';')
                val pluginName = when (parts[0]) {
                    "obfs-local" -> "obfs"
                    else -> parts[0]
                }
                val opts = parts.drop(1).mapNotNull {
                    val kv = it.split('=', limit = 2)
                    if (kv.size == 2) kv[0] to kv[1] else null
                }.toMap()
                appendLine("    plugin: ${q(pluginName)}")
                if (opts.isNotEmpty()) {
                    appendLine("    plugin-opts:")
                    opts.forEach { (k, v) ->
                        val key = when (k) {
                            "obfs" -> "mode"
                            "obfs-host" -> "host"
                            else -> k
                        }
                        appendLine("      $key: ${q(v)}")
                    }
                }
            }
        }
    }

    // vmess://base64(JSON) 标准格式
    // 旧式（Shadowrocket）：vmess://base64(cipher:uuid)@host:port?remarks=&tls=1&peer=&obfs=websocket&obfsParam=&path=&alterId=
    //                    vmess://base64(cipher:uuid@host:port)?remarks=...（整体 base64）
    private fun parseVmess(link: String): Pair<String, String>? {
        val body = link.substring(8).substringBefore('?').substringBefore('#')
        if (!body.contains('@')) {
            val plain = decodeBase64Deep(body) {
                it.trimStart().startsWith("{") || it.contains('@')
            } ?: return null
            if (plain.trimStart().startsWith("{")) return parseVmessJson(plain, link)
            val rest = link.substring(8).substring(body.length)
            return parseVmess("vmess://$plain$rest")
        }

        val uri = Uri.parse(link)
        val host = uri.host ?: return null
        val port = if (uri.port > 0) uri.port else return null
        val name = nameOf(uri, "VMess")
        val (cipher, uuid) = extractCipherUuid(userInfoOf(uri) ?: return null) ?: return null
        val tls = uri.getQueryParameter("tls") == "1" || uri.getQueryParameter("tls") == "true"
        val sni = uri.getQueryParameter("peer") ?: uri.getQueryParameter("sni") ?: ""
        val network = when ((uri.getQueryParameter("obfs") ?: "").lowercase()) {
            "websocket", "ws" -> "ws"
            "http" -> "http"
            "grpc" -> "grpc"
            else -> uri.getQueryParameter("type") ?: "tcp"
        }
        val obfsParam = uri.getQueryParameter("obfsParam")
            ?: uri.getQueryParameter("obfs-host") ?: uri.getQueryParameter("host") ?: ""
        val path = uri.getQueryParameter("path") ?: "/"
        val alterId = uri.getQueryParameter("alterId")?.toIntOrNull()
            ?: uri.getQueryParameter("aid")?.toIntOrNull() ?: 0

        return name to buildString {
            appendLine("  - name: ${q(name)}")
            appendLine("    type: vmess")
            appendLine("    server: ${q(host)}")
            appendLine("    port: $port")
            appendLine("    uuid: ${q(uuid)}")
            appendLine("    alterId: $alterId")
            appendLine("    cipher: ${q(cipher)}")
            appendLine("    udp: ${uri.getQueryParameter("udp") != "0"}")
            if (tls) {
                appendLine("    tls: true")
                if (sni.isNotEmpty()) appendLine("    servername: ${q(sni)}")
                val fp = uri.getQueryParameter("fp") ?: uri.getQueryParameter("fingerprint")
                if (!fp.isNullOrEmpty()) appendLine("    client-fingerprint: ${q(fp)}")
                if (uri.getQueryParameter("allowInsecure") == "1" ||
                    uri.getQueryParameter("insecure") == "1"
                ) appendLine("    skip-cert-verify: true")
            }
            appendLine("    network: ${q(network)}")
            when (network) {
                "ws" -> {
                    appendLine("    ws-opts:")
                    appendLine("      path: ${q(path)}")
                    if (obfsParam.isNotEmpty()) {
                        appendLine("      headers:")
                        appendLine("        Host: ${q(obfsParam)}")
                    }
                }
                "grpc" -> {
                    appendLine("    grpc-opts:")
                    appendLine("      grpc-service-name: ${q(obfsParam)}")
                }
                "http" -> {
                    appendLine("    http-opts:")
                    appendLine("      path: [${q(path)}]")
                    if (obfsParam.isNotEmpty())
                        appendLine("      host: [${q(obfsParam)}]")
                }
                "h2" -> {
                    appendLine("    h2-opts:")
                    appendLine("      path: ${q(path)}")
                    if (obfsParam.isNotEmpty())
                        appendLine("      host: [${q(obfsParam)}]")
                }
            }
        }
    }

    private fun parseVmessJson(json: String, link: String): Pair<String, String>? {
        val o = JSONObject(json)
        val name = o.optString("ps").ifEmpty { nameOf(Uri.parse(link), "VMess") }
        val host = o.optString("add")
        val port = o.optString("port").toIntOrNull() ?: o.optInt("port", 0)
        if (host.isEmpty() || port <= 0) return null
        val net = o.optString("net", "tcp")
        val tls = o.optString("tls") == "tls"
        val sni = o.optString("sni").ifEmpty { o.optString("host") }

        return name to buildString {
            appendLine("  - name: ${q(name)}")
            appendLine("    type: vmess")
            appendLine("    server: ${q(host)}")
            appendLine("    port: $port")
            appendLine("    uuid: ${q(o.optString("id"))}")
            appendLine("    alterId: ${o.optString("aid").toIntOrNull() ?: 0}")
            appendLine("    cipher: ${q(o.optString("scy", "auto"))}")
            appendLine("    udp: true")
            if (tls) {
                appendLine("    tls: true")
                if (sni.isNotEmpty()) appendLine("    servername: ${q(sni)}")
            }
            appendLine("    network: ${q(net)}")
            when (net) {
                "ws" -> {
                    appendLine("    ws-opts:")
                    appendLine("      path: ${q(o.optString("path", "/"))}")
                    if (o.optString("host").isNotEmpty()) {
                        appendLine("      headers:")
                        appendLine("        Host: ${q(o.optString("host"))}")
                    }
                }
                "grpc" -> {
                    appendLine("    grpc-opts:")
                    appendLine("      grpc-service-name: ${q(o.optString("path"))}")
                }
                "h2" -> {
                    appendLine("    h2-opts:")
                    appendLine("      path: ${q(o.optString("path", "/"))}")
                    if (o.optString("host").isNotEmpty())
                        appendLine("      host: [${q(o.optString("host"))}]")
                }
                "http" -> {
                    appendLine("    http-opts:")
                    appendLine("      path: [${q(o.optString("path", "/"))}]")
                    if (o.optString("host").isNotEmpty())
                        appendLine("      host: [${q(o.optString("host"))}]")
                }
            }
        }
    }

    // 标准：vless://uuid@host:port?security=reality&sni=&flow=&pbk=&fp=#name
    // 旧式（Shadowrocket）：vless://base64(auto:uuid)@host:port?remarks=&tls=1&peer=&udp=1&xtls=2&pbk=&fingerprint=
    //                    trojan://base64(password)@host:port?remarks=&peer=&tls=1&udp=1
    //                    整体 base64：vless://base64(auto:uuid@host:port)?remarks=...
    private fun parseVlessTrojan(link: String, type: String): Pair<String, String>? {
        val uri = Uri.parse(link)
        // 整体 base64 时链接里没有 @，Uri 会把 base64 串当 host（userInfo 为 null）
        if (uri.host == null || userInfoOf(uri) == null) {
            val body = link.substringAfter("://").substringBefore('?').substringBefore('#')
            val plain = decodeBase64Deep(body) { it.contains('@') } ?: return null
            val rest = link.substringAfter("://").substring(body.length)
            return parseVlessTrojan("$type://$plain$rest", type)
        }
        val host = uri.host!!
        val port = if (uri.port > 0) uri.port else 443
        val name = nameOf(uri, type.uppercase())
        val userInfo = userInfoOf(uri) ?: return null
        val oldFormat = listOf("remarks", "peer", "tls", "xtls", "fingerprint", "obfs")
            .any { uri.getQueryParameter(it) != null }
        val credential = if (type == "vless") extractUuid(userInfo) ?: return null
        else extractPassword(userInfo, oldFormat)
        val security = uri.getQueryParameter("security") ?: ""
        val pbk = uri.getQueryParameter("pbk") ?: ""
        val reality = security == "reality" || pbk.isNotEmpty()
        val tls = reality || security == "tls" || type == "trojan" ||
            uri.getQueryParameter("tls") == "1" || uri.getQueryParameter("tls") == "true"
        val rawNetwork = uri.getQueryParameter("type")
            ?: uri.getQueryParameter("obfs") ?: "tcp"
        val network = when (rawNetwork.lowercase()) {
            "websocket" -> "ws"
            "none" -> "tcp"
            else -> rawNetwork
        }
        val sni = uri.getQueryParameter("sni") ?: uri.getQueryParameter("peer")
            ?: uri.getQueryParameter("host") ?: ""
        val flow = uri.getQueryParameter("flow") ?: when (uri.getQueryParameter("xtls")) {
            "2" -> "xtls-rprx-vision"
            "1" -> "xtls-rprx-direct"
            else -> ""
        }
        val fp = uri.getQueryParameter("fp") ?: uri.getQueryParameter("fingerprint") ?: ""
        val obfsParam = uri.getQueryParameter("obfsParam")
            ?: uri.getQueryParameter("obfs-host") ?: ""

        return name to buildString {
            appendLine("  - name: ${q(name)}")
            appendLine("    type: $type")
            appendLine("    server: ${q(host)}")
            appendLine("    port: $port")
            if (type == "vless") appendLine("    uuid: ${q(credential)}")
            else appendLine("    password: ${q(credential)}")
            appendLine("    udp: ${uri.getQueryParameter("udp") != "0"}")
            if (flow.isNotEmpty()) appendLine("    flow: ${q(flow)}")
            val packetEncoding = uri.getQueryParameter("packetEncoding")
            if (type == "vless" && !packetEncoding.isNullOrEmpty())
                appendLine("    packet-encoding: ${q(packetEncoding)}")
            if (tls) {
                appendLine("    tls: true")
                if (sni.isNotEmpty()) appendLine("    servername: ${q(sni)}")
                if (fp.isNotEmpty()) appendLine("    client-fingerprint: ${q(fp)}")
                val alpn = uri.getQueryParameter("alpn")
                if (!alpn.isNullOrEmpty())
                    appendLine("    alpn: [${alpn.split(',').joinToString(", ") { q(it.trim()) }}]")
                if (uri.getQueryParameter("allowInsecure") == "1" ||
                    uri.getQueryParameter("allowInsecure") == "true" ||
                    uri.getQueryParameter("insecure") == "1"
                ) appendLine("    skip-cert-verify: true")
            }
            if (reality) {
                appendLine("    reality-opts:")
                appendLine("      public-key: ${q(pbk)}")
                val sid = uri.getQueryParameter("sid") ?: uri.getQueryParameter("shortId")
                if (!sid.isNullOrEmpty()) appendLine("      short-id: ${q(sid)}")
            }
            appendLine("    network: ${q(network)}")
            when (network) {
                "ws" -> {
                    appendLine("    ws-opts:")
                    appendLine("      path: ${q(uri.getQueryParameter("path") ?: "/")}")
                    val wsHost = uri.getQueryParameter("host") ?: obfsParam.ifEmpty { null }
                    if (!wsHost.isNullOrEmpty()) {
                        appendLine("      headers:")
                        appendLine("        Host: ${q(wsHost)}")
                    }
                }
                "grpc" -> {
                    appendLine("    grpc-opts:")
                    appendLine(
                        "      grpc-service-name: " +
                            q(uri.getQueryParameter("serviceName") ?: obfsParam)
                    )
                }
                "http" -> {
                    appendLine("    http-opts:")
                    appendLine("      path: [${q(uri.getQueryParameter("path") ?: "/")}]")
                    val httpHost = uri.getQueryParameter("host") ?: obfsParam.ifEmpty { null }
                    if (!httpHost.isNullOrEmpty())
                        appendLine("      host: [${q(httpHost)}]")
                }
                "h2" -> {
                    appendLine("    h2-opts:")
                    appendLine("      path: ${q(uri.getQueryParameter("path") ?: "/")}")
                    val h2Host = uri.getQueryParameter("host") ?: obfsParam.ifEmpty { null }
                    if (!h2Host.isNullOrEmpty())
                        appendLine("      host: [${q(h2Host)}]")
                }
                "xhttp", "splithttp" -> {
                    appendLine("    xhttp-opts:")
                    appendLine("      path: ${q(uri.getQueryParameter("path") ?: "/")}")
                    val xHost = uri.getQueryParameter("host") ?: obfsParam.ifEmpty { null }
                    if (!xHost.isNullOrEmpty()) appendLine("      host: ${q(xHost)}")
                    val mode = uri.getQueryParameter("mode")
                    if (!mode.isNullOrEmpty()) appendLine("      mode: ${q(mode)}")
                }
            }
        }
    }

    private fun parseHysteria2(link: String): Pair<String, String>? {
        val uri = Uri.parse(link)
        val host = uri.host ?: return null
        val port = if (uri.port > 0) uri.port else 443
        val name = nameOf(uri, "Hysteria2")
        val password = userInfoOf(uri) ?: return null
        val sni = uri.getQueryParameter("sni") ?: uri.getQueryParameter("peer") ?: ""
        val obfs = uri.getQueryParameter("obfs") ?: ""
        val obfsPassword = uri.getQueryParameter("obfs-password") ?: ""
        val ports = uri.getQueryParameter("mport") ?: uri.getQueryParameter("ports") ?: ""

        return name to buildString {
            appendLine("  - name: ${q(name)}")
            appendLine("    type: hysteria2")
            appendLine("    server: ${q(host)}")
            appendLine("    port: $port")
            if (ports.isNotEmpty()) appendLine("    ports: ${q(ports)}")
            appendLine("    password: ${q(password)}")
            if (sni.isNotEmpty()) appendLine("    sni: ${q(sni)}")
            if (uri.getQueryParameter("insecure") == "1" ||
                uri.getQueryParameter("allowInsecure") == "1"
            ) appendLine("    skip-cert-verify: true")
            if (obfs.isNotEmpty()) {
                appendLine("    obfs: ${q(obfs)}")
                if (obfsPassword.isNotEmpty())
                    appendLine("    obfs-password: ${q(obfsPassword)}")
            }
            val up = (uri.getQueryParameter("up") ?: uri.getQueryParameter("upmbps"))?.toIntOrNull()
            val down = (uri.getQueryParameter("down") ?: uri.getQueryParameter("downmbps"))?.toIntOrNull()
            if (up != null) appendLine("    up: $up")
            if (down != null) appendLine("    down: $down")
        }
    }

    private fun parseTuic(link: String): Pair<String, String>? {
        val uri = Uri.parse(link)
        val host = uri.host ?: return null
        val port = if (uri.port > 0) uri.port else 443
        val name = nameOf(uri, "TUIC")
        val userInfo = userInfoOf(uri) ?: return null
        val idx = userInfo.indexOf(':')
        val uuid = if (idx >= 0) userInfo.substring(0, idx) else userInfo
        val password = if (idx >= 0) userInfo.substring(idx + 1) else ""
        val sni = uri.getQueryParameter("sni") ?: uri.getQueryParameter("peer") ?: ""

        return name to buildString {
            appendLine("  - name: ${q(name)}")
            appendLine("    type: tuic")
            appendLine("    server: ${q(host)}")
            appendLine("    port: $port")
            appendLine("    uuid: ${q(uuid)}")
            if (password.isNotEmpty()) appendLine("    password: ${q(password)}")
            if (sni.isNotEmpty()) appendLine("    sni: ${q(sni)}")
            val alpn = uri.getQueryParameter("alpn")
            if (!alpn.isNullOrEmpty())
                appendLine("    alpn: [${alpn.split(',').joinToString(", ") { q(it.trim()) }}]")
            val cc = uri.getQueryParameter("congestion_control")
                ?: uri.getQueryParameter("congestion-controller")
            if (!cc.isNullOrEmpty()) appendLine("    congestion-controller: ${q(cc)}")
            if (uri.getQueryParameter("allow_insecure") == "1" ||
                uri.getQueryParameter("allowInsecure") == "1" ||
                uri.getQueryParameter("insecure") == "1"
            ) appendLine("    skip-cert-verify: true")
            if (uri.getQueryParameter("disable_sni") == "1")
                appendLine("    disable-sni: true")
            val relayMode = uri.getQueryParameter("udp_relay_mode")
                ?: uri.getQueryParameter("udp-relay-mode") ?: "native"
            appendLine("    udp-relay-mode: ${q(relayMode)}")
        }
    }

    // hysteria://auth@host:port?protocol=udp&peer=sni&insecure=1&upmbps=&downmbps=&obfs=&mport=
    private fun parseHysteria(link: String): Pair<String, String>? {
        val uri = Uri.parse(link)
        val host = uri.host ?: return null
        val port = if (uri.port > 0) uri.port else 443
        val name = nameOf(uri, "Hysteria")
        val auth = uri.getQueryParameter("auth") ?: userInfoOf(uri) ?: ""
        val sni = uri.getQueryParameter("peer") ?: uri.getQueryParameter("sni") ?: ""
        val up = uri.getQueryParameter("upmbps") ?: uri.getQueryParameter("up") ?: "50"
        val down = uri.getQueryParameter("downmbps") ?: uri.getQueryParameter("down") ?: "100"
        val ports = uri.getQueryParameter("mport") ?: uri.getQueryParameter("ports") ?: ""

        return name to buildString {
            appendLine("  - name: ${q(name)}")
            appendLine("    type: hysteria")
            appendLine("    server: ${q(host)}")
            appendLine("    port: $port")
            if (ports.isNotEmpty()) appendLine("    ports: ${q(ports)}")
            appendLine("    protocol: ${q(uri.getQueryParameter("protocol") ?: "udp")}")
            // 内核要求 up/down 必填，没写就给默认值
            appendLine("    up: ${q(if (up.all { it.isDigit() }) "$up Mbps" else up)}")
            appendLine("    down: ${q(if (down.all { it.isDigit() }) "$down Mbps" else down)}")
            if (auth.isNotEmpty()) appendLine("    auth-str: ${q(auth)}")
            val obfs = uri.getQueryParameter("obfs")
            if (!obfs.isNullOrEmpty()) appendLine("    obfs: ${q(obfs)}")
            if (sni.isNotEmpty()) appendLine("    sni: ${q(sni)}")
            val alpn = uri.getQueryParameter("alpn")
            if (!alpn.isNullOrEmpty())
                appendLine("    alpn: [${alpn.split(',').joinToString(", ") { q(it.trim()) }}]")
            if (uri.getQueryParameter("insecure") == "1" ||
                uri.getQueryParameter("allowInsecure") == "1"
            ) appendLine("    skip-cert-verify: true")
        }
    }

    // wireguard://private-key@host:port?publickey=&presharedkey=&address=10.0.0.2/32&mtu=&reserved=1,2,3
    private fun parseWireGuard(link: String): Pair<String, String>? {
        val uri = Uri.parse(link)
        val host = uri.host ?: return null
        val port = if (uri.port > 0) uri.port else 51820
        val name = nameOf(uri, "WireGuard")
        val privateKey = (userInfoOf(uri) ?: return null).replace(' ', '+')
        val publicKey = (uri.getQueryParameter("publickey")
            ?: uri.getQueryParameter("publicKey") ?: return null).replace(' ', '+')
        val address = uri.getQueryParameter("address") ?: uri.getQueryParameter("ip") ?: ""
        val addrs = address.split(',').map { it.trim() }.filter { it.isNotEmpty() }

        return name to buildString {
            appendLine("  - name: ${q(name)}")
            appendLine("    type: wireguard")
            appendLine("    server: ${q(host)}")
            appendLine("    port: $port")
            addrs.firstOrNull { !it.contains(':') }?.let { appendLine("    ip: ${q(it)}") }
            addrs.firstOrNull { it.contains(':') }?.let { appendLine("    ipv6: ${q(it)}") }
            appendLine("    private-key: ${q(privateKey)}")
            appendLine("    public-key: ${q(publicKey)}")
            val psk = (uri.getQueryParameter("presharedkey")
                ?: uri.getQueryParameter("preSharedKey"))?.replace(' ', '+')
            if (!psk.isNullOrEmpty()) appendLine("    pre-shared-key: ${q(psk)}")
            val reserved = uri.getQueryParameter("reserved")
            if (!reserved.isNullOrEmpty()) {
                val nums = reserved.split(',').mapNotNull { it.trim().toIntOrNull() }
                if (nums.isNotEmpty())
                    appendLine("    reserved: [${nums.joinToString(", ")}]")
            }
            uri.getQueryParameter("mtu")?.toIntOrNull()?.let { appendLine("    mtu: $it") }
            val keepalive = uri.getQueryParameter("keepalive")
                ?: uri.getQueryParameter("persistent-keepalive")
            keepalive?.toIntOrNull()?.let { appendLine("    persistent-keepalive: $it") }
            appendLine("    udp: true")
        }
    }

    // snell://psk@host:port?version=3&obfs=tls&obfs-host=&udp=1（内核只支持 v1-v3）
    private fun parseSnell(link: String): Pair<String, String>? {
        val uri = Uri.parse(link)
        val host = uri.host ?: return null
        val port = if (uri.port > 0) uri.port else return null
        val name = nameOf(uri, "Snell")
        val psk = userInfoOf(uri) ?: return null
        val version = uri.getQueryParameter("version")?.toIntOrNull()

        return name to buildString {
            appendLine("  - name: ${q(name)}")
            appendLine("    type: snell")
            appendLine("    server: ${q(host)}")
            appendLine("    port: $port")
            appendLine("    psk: ${q(psk)}")
            if (version != null) appendLine("    version: $version")
            // v1/v2 内核不支持 UDP
            if ((version == null || version >= 3) && uri.getQueryParameter("udp") != "0")
                appendLine("    udp: true")
            val obfs = uri.getQueryParameter("obfs")
            if (!obfs.isNullOrEmpty()) {
                appendLine("    obfs-opts:")
                appendLine("      mode: ${q(obfs)}")
                val obfsHost = uri.getQueryParameter("obfs-host")
                    ?: uri.getQueryParameter("obfsParam")
                if (!obfsHost.isNullOrEmpty()) appendLine("      host: ${q(obfsHost)}")
            }
        }
    }

    // anytls://password@host:port?sni=&insecure=1&alpn=&fp=
    private fun parseAnyTls(link: String): Pair<String, String>? {
        val uri = Uri.parse(link)
        val host = uri.host ?: return null
        val port = if (uri.port > 0) uri.port else 443
        val name = nameOf(uri, "AnyTLS")
        val password = userInfoOf(uri) ?: return null
        val sni = uri.getQueryParameter("sni") ?: uri.getQueryParameter("peer") ?: ""

        return name to buildString {
            appendLine("  - name: ${q(name)}")
            appendLine("    type: anytls")
            appendLine("    server: ${q(host)}")
            appendLine("    port: $port")
            appendLine("    password: ${q(password)}")
            if (sni.isNotEmpty()) appendLine("    sni: ${q(sni)}")
            val alpn = uri.getQueryParameter("alpn")
            if (!alpn.isNullOrEmpty())
                appendLine("    alpn: [${alpn.split(',').joinToString(", ") { q(it.trim()) }}]")
            val fp = uri.getQueryParameter("fp") ?: uri.getQueryParameter("fingerprint")
            if (!fp.isNullOrEmpty()) appendLine("    client-fingerprint: ${q(fp)}")
            if (uri.getQueryParameter("insecure") == "1" ||
                uri.getQueryParameter("allowInsecure") == "1"
            ) appendLine("    skip-cert-verify: true")
            appendLine("    udp: true")
        }
    }

    // mieru://user:pass@host:port?transport=TCP&multiplexing=MULTIPLEXING_LOW
    // 端口也可以是范围 host:2012-2022
    private fun parseMieru(link: String): Pair<String, String>? {
        val uri = Uri.parse(link)
        val host = uri.host ?: return null
        val name = nameOf(uri, "Mieru")
        val userInfo = userInfoOf(uri) ?: return null
        val idx = userInfo.indexOf(':')
        if (idx < 0) return null
        // Uri 解析不了端口范围，从 authority 里取
        val authority = link.substringAfter("://").substringBefore('/').substringBefore('?')
            .substringBefore('#').substringAfterLast('@')
        val portPart = authority.substringAfterLast(':', "")
        val port = uri.port.takeIf { it > 0 }
        val portRange = if (port == null && portPart.contains('-')) portPart else null
        if (port == null && portRange == null) return null

        return name to buildString {
            appendLine("  - name: ${q(name)}")
            appendLine("    type: mieru")
            appendLine("    server: ${q(host)}")
            if (port != null) appendLine("    port: $port")
            if (portRange != null) appendLine("    port-range: ${q(portRange)}")
            val transport = (uri.getQueryParameter("transport") ?: "TCP").uppercase()
            appendLine("    transport: ${q(if (transport == "UDP") "UDP" else "TCP")}")
            appendLine("    username: ${q(userInfo.substring(0, idx))}")
            appendLine("    password: ${q(userInfo.substring(idx + 1))}")
            val mux = uri.getQueryParameter("multiplexing")
            if (!mux.isNullOrEmpty()) appendLine("    multiplexing: ${q(mux)}")
            appendLine("    udp: true")
        }
    }

    // ssh://user:pass@host:port
    private fun parseSsh(link: String): Pair<String, String>? {
        val uri = Uri.parse(link)
        val host = uri.host ?: return null
        val port = if (uri.port > 0) uri.port else 22
        val name = nameOf(uri, "SSH")
        val userInfo = userInfoOf(uri) ?: return null
        val idx = userInfo.indexOf(':')

        return name to buildString {
            appendLine("  - name: ${q(name)}")
            appendLine("    type: ssh")
            appendLine("    server: ${q(host)}")
            appendLine("    port: $port")
            appendLine("    username: ${q(if (idx >= 0) userInfo.substring(0, idx) else userInfo)}")
            if (idx >= 0) appendLine("    password: ${q(userInfo.substring(idx + 1))}")
            val privateKey = uri.getQueryParameter("private-key")
                ?: uri.getQueryParameter("privateKey")
            if (!privateKey.isNullOrEmpty())
                appendLine("    private-key: ${q(privateKey)}")
        }
    }

    // http(s)://user:pass@host:port（https 为 TLS 代理）
    private fun parseHttp(link: String): Pair<String, String>? {
        val uri = Uri.parse(link)
        val host = uri.host ?: return null
        val tls = link.startsWith("https://", true)
        val port = if (uri.port > 0) uri.port else if (tls) 443 else 80
        val name = nameOf(uri, "HTTP")
        val userInfo = userInfoOf(uri)
        val plain = if (userInfo != null && !userInfo.contains(':'))
            decodeBase64Text(userInfo) ?: userInfo else userInfo

        return name to buildString {
            appendLine("  - name: ${q(name)}")
            appendLine("    type: http")
            appendLine("    server: ${q(host)}")
            appendLine("    port: $port")
            if (!plain.isNullOrEmpty()) {
                val idx = plain.indexOf(':')
                if (idx >= 0) {
                    appendLine("    username: ${q(plain.substring(0, idx))}")
                    appendLine("    password: ${q(plain.substring(idx + 1))}")
                } else {
                    appendLine("    username: ${q(plain)}")
                }
            }
            if (tls) {
                appendLine("    tls: true")
                val sni = uri.getQueryParameter("sni") ?: uri.getQueryParameter("peer")
                if (!sni.isNullOrEmpty()) appendLine("    sni: ${q(sni)}")
                if (uri.getQueryParameter("insecure") == "1" ||
                    uri.getQueryParameter("allowInsecure") == "1"
                ) appendLine("    skip-cert-verify: true")
            }
        }
    }

    // ssr://base64(host:port:protocol:method:obfs:base64(password)/?remarks=base64&obfsparam=base64&protoparam=base64)
    private fun parseSsr(link: String): Pair<String, String>? {
        val plain = decodeBase64Deep(link.substring(6)) { it.substringBefore("/?").split(':').size >= 6 } ?: return null
        val main = plain.substringBefore("/?")
        val parts = main.split(':')
        if (parts.size < 6) return null
        val host = parts[0]
        val port = parts[1].toIntOrNull() ?: return null
        val password = decodeBase64Text(parts[5]) ?: return null
        val params = plain.substringAfter("/?", "").split('&').mapNotNull {
            val kv = it.split('=', limit = 2)
            if (kv.size == 2) kv[0] to (decodeBase64Text(kv[1]) ?: "") else null
        }.toMap()
        val name = params["remarks"]?.ifEmpty { null } ?: "SSR"

        return name to buildString {
            appendLine("  - name: ${q(name)}")
            appendLine("    type: ssr")
            appendLine("    server: ${q(host)}")
            appendLine("    port: $port")
            appendLine("    cipher: ${q(parts[3])}")
            appendLine("    password: ${q(password)}")
            appendLine("    obfs: ${q(parts[4])}")
            params["obfsparam"]?.takeIf { it.isNotEmpty() }?.let {
                appendLine("    obfs-param: ${q(it)}")
            }
            appendLine("    protocol: ${q(parts[2])}")
            params["protoparam"]?.takeIf { it.isNotEmpty() }?.let {
                appendLine("    protocol-param: ${q(it)}")
            }
            appendLine("    udp: true")
        }
    }

    private fun parseSocks(link: String): Pair<String, String>? {
        val uri = Uri.parse(link)
        val host = uri.host ?: return null
        val port = if (uri.port > 0) uri.port else 1080
        val name = nameOf(uri, "SOCKS5")
        val userInfo = userInfoOf(uri)
        val plain = if (userInfo != null && !userInfo.contains(':'))
            decodeBase64Text(userInfo) ?: userInfo else userInfo

        return name to buildString {
            appendLine("  - name: ${q(name)}")
            appendLine("    type: socks5")
            appendLine("    server: ${q(host)}")
            appendLine("    port: $port")
            if (!plain.isNullOrEmpty()) {
                val idx = plain.indexOf(':')
                if (idx >= 0) {
                    appendLine("    username: ${q(plain.substring(0, idx))}")
                    appendLine("    password: ${q(plain.substring(idx + 1))}")
                } else {
                    appendLine("    username: ${q(plain)}")
                }
            }
            appendLine("    udp: ${uri.getQueryParameter("udp") != "0"}")
        }
    }

    private fun q(value: String): String = "'" + value.replace("'", "''") + "'"

    private fun decode(value: String): String = try {
        URLDecoder.decode(value, "UTF-8")
    } catch (e: Exception) {
        value
    }

    private fun decodeBase64Text(value: String): String? = try {
        val cleaned = value.trim().replace('-', '+').replace('_', '/')
        val padded = cleaned + "=".repeat((4 - cleaned.length % 4) % 4)
        String(Base64.decode(padded, Base64.DEFAULT), Charsets.UTF_8)
    } catch (e: Exception) {
        null
    }
}
