package lucky

object NodeYaml {
    data class Node(
        val name: String,
        val type: String,
        val server: String,
        val port: String,
        val start: Int,
        val end: Int
    )

    fun parse(yaml: String): List<Node> {
        val lines = yaml.lines()
        val section = sectionRange(lines, "proxies:") ?: return emptyList()
        val starts = entryStarts(lines, section)
        return starts.mapIndexed { index, start ->
            val end = starts.getOrNull(index + 1) ?: section.last + 1
            val entry = lines.subList(start, end).joinToString("\n")
            Node(
                name = field(entry, "name") ?: "",
                type = field(entry, "type") ?: "",
                server = field(entry, "server") ?: "",
                port = field(entry, "port") ?: "",
                start = start,
                end = end
            )
        }.filter { it.name.isNotEmpty() }
    }

    fun entryText(yaml: String, node: Node): String =
        yaml.lines().subList(node.start, node.end)
            .joinToString("\n").trimEnd()

    fun replaceEntry(yaml: String, node: Node, text: String): Pair<String, String>? {
        val raw = text.replace("\r\n", "\n").lines()
            .map { line ->
                val leading = line.takeWhile { it == ' ' || it == '\t' }
                "  ".repeat(leading.count { it == '\t' }) +
                    " ".repeat(leading.count { it == ' ' }) +
                    line.drop(leading.length)
            }
            .dropWhile { it.isBlank() }
            .dropLastWhile { it.isBlank() }
        if (raw.isEmpty()) return null
        val first = raw.first()
        val firstTrimmed = first.trimStart()
        if (!firstTrimmed.startsWith("- ") && firstTrimmed != "-") return null

        if (raw.any { Regex("""^[^\s#-][^:]*:""").containsMatchIn(it) }) return null
        val minIndent = raw.filter { it.isNotBlank() }
            .minOf { it.takeWhile { c -> c == ' ' }.length }
        if (first.takeWhile { it == ' ' }.length != minIndent) return null

        val lines = yaml.lines().toMutableList()
        val baseIndent = lines[node.start].takeWhile { it == ' ' }.length
        val entryLines = shiftIndent(raw, baseIndent - minIndent)
        val parsed = parse("proxies:\n" + entryLines.joinToString("\n") + "\n")
        val newNode = parsed.singleOrNull() ?: return null
        if (newNode.type.isEmpty()) return null

        lines.subList(node.start, node.end).clear()
        lines.addAll(node.start, entryLines)
        var result = lines.joinToString("\n")
        if (newNode.name != node.name) result = renameInGroups(result, node.name, newNode.name)
        return ensureTrailingNewline(yaml, result) to newNode.name
    }

    data class EditField(
        val key: String,
        val value: String,
        val required: Boolean,
        val multiline: Boolean
    )

    private val basicFields = listOf(
        "tfo", "mptcp", "interface-name", "routing-mark", "ip-version", "dialer-proxy"
    )
    private val typeFields = mapOf(
        "ss" to listOf("server", "port", "password", "cipher", "udp", "plugin",
            "plugin-opts", "udp-over-tcp", "udp-over-tcp-version", "client-fingerprint"),
        "ssr" to listOf("server", "port", "password", "cipher", "obfs", "obfs-param",
            "protocol", "protocol-param", "udp"),
        "socks5" to listOf("server", "port", "username", "password", "tls", "udp",
            "skip-cert-verify", "fingerprint"),
        "http" to listOf("server", "port", "username", "password", "tls", "sni",
            "skip-cert-verify", "fingerprint", "headers"),
        "vmess" to listOf("server", "port", "uuid", "alterId", "cipher", "udp",
            "network", "tls", "alpn", "skip-cert-verify", "fingerprint", "servername",
            "ech-opts", "reality-opts", "http-opts", "h2-opts", "grpc-opts", "ws-opts",
            "packet-addr", "xudp", "packet-encoding", "global-padding",
            "authenticated-length", "client-fingerprint"),
        "vless" to listOf("server", "port", "uuid", "flow", "tls", "alpn", "udp",
            "packet-addr", "xudp", "packet-encoding", "network", "ech-opts",
            "reality-opts", "http-opts", "h2-opts", "grpc-opts", "ws-opts", "ws-path",
            "ws-headers", "skip-cert-verify", "fingerprint", "servername",
            "client-fingerprint"),
        "snell" to listOf("server", "port", "psk", "udp", "version", "obfs-opts"),
        "trojan" to listOf("server", "port", "password", "alpn", "sni",
            "skip-cert-verify", "fingerprint", "udp", "network", "ech-opts",
            "reality-opts", "grpc-opts", "ws-opts", "ss-opts", "client-fingerprint"),
        "hysteria" to listOf("server", "port", "ports", "protocol", "obfs-protocol",
            "up", "up-speed", "down", "down-speed", "auth", "auth-str", "obfs", "sni",
            "ech-opts", "skip-cert-verify", "fingerprint", "alpn", "ca", "ca-str",
            "recv-window-conn", "recv-window", "disable-mtu-discovery", "fast-open",
            "hop-interval"),
        "hysteria2" to listOf("server", "port", "ports", "hop-interval", "up", "down",
            "password", "obfs", "obfs-password", "sni", "ech-opts", "skip-cert-verify",
            "fingerprint", "alpn", "ca", "ca-str", "cwnd", "udp-mtu",
            "initial-stream-receive-window", "max-stream-receive-window",
            "initial-connection-receive-window", "max-connection-receive-window"),
        "wireguard" to listOf("server", "port", "public-key", "pre-shared-key",
            "reserved", "allowed-ips", "ip", "ipv6", "private-key", "workers", "mtu",
            "udp", "persistent-keepalive", "amnezia-wg-option", "peers",
            "remote-dns-resolve", "dns", "refresh-server-ip-interval"),
        "tuic" to listOf("server", "port", "token", "uuid", "password", "ip",
            "heartbeat-interval", "alpn", "reduce-rtt", "request-timeout",
            "udp-relay-mode", "congestion-controller", "disable-sni",
            "max-udp-relay-packet-size", "fast-open", "max-open-streams", "cwnd",
            "skip-cert-verify", "fingerprint", "ca", "ca-str", "recv-window-conn",
            "recv-window", "disable-mtu-discovery", "max-datagram-frame-size", "sni",
            "ech-opts", "udp-over-stream", "udp-over-stream-version"),
        "ssh" to listOf("server", "port", "username", "password", "private-key",
            "private-key-passphrase", "host-key", "host-key-algorithms"),
        "mieru" to listOf("server", "port", "port-range", "transport", "udp",
            "username", "password", "multiplexing"),
        "anytls" to listOf("server", "port", "password", "alpn", "sni", "ech-opts",
            "client-fingerprint", "skip-cert-verify", "fingerprint", "udp",
            "idle-session-check-interval", "idle-session-timeout", "min-idle-session"),
        "direct" to emptyList(),
        "dns" to emptyList(),
        "reject" to emptyList()
    )

    private val requiredFields = mapOf(
        "ss" to listOf("server", "port", "password", "cipher"),
        "ssr" to listOf("server", "port", "password", "cipher", "obfs", "protocol"),
        "socks5" to listOf("server", "port"),
        "http" to listOf("server", "port"),
        "vmess" to listOf("server", "port", "uuid", "alterId", "cipher"),
        "vless" to listOf("server", "port", "uuid"),
        "snell" to listOf("server", "port", "psk"),
        "trojan" to listOf("server", "port", "password"),
        "hysteria" to listOf("server", "up", "down"),
        "hysteria2" to listOf("server"),
        "wireguard" to listOf("private-key"),
        "tuic" to listOf("server", "port"),
        "ssh" to listOf("server", "port", "username"),
        "mieru" to listOf("server", "transport", "username", "password"),
        "anytls" to listOf("server", "port", "password")
    )

    private val blockFields = setOf(
        "ech-opts", "reality-opts", "http-opts", "h2-opts", "grpc-opts", "ws-opts",
        "ws-headers", "headers", "plugin-opts", "obfs-opts", "ss-opts", "smux",
        "peers", "amnezia-wg-option", "alpn", "dns", "allowed-ips", "host-key",
        "host-key-algorithms", "reserved"
    )

    private val rawFields = setOf(
        "port", "alterId", "version", "udp", "tls", "skip-cert-verify", "tfo",
        "mptcp", "routing-mark", "packet-addr", "xudp", "global-padding",
        "authenticated-length", "disable-sni", "reduce-rtt", "fast-open",
        "disable-mtu-discovery", "udp-over-tcp", "udp-over-tcp-version",
        "udp-over-stream", "udp-over-stream-version", "workers", "mtu",
        "persistent-keepalive", "remote-dns-resolve", "refresh-server-ip-interval",
        "up", "down", "cwnd", "hop-interval", "recv-window", "recv-window-conn",
        "idle-session-check-interval", "idle-session-timeout", "min-idle-session",
        "heartbeat-interval", "request-timeout", "max-udp-relay-packet-size",
        "max-open-streams", "max-datagram-frame-size", "udp-mtu",
        "initial-stream-receive-window", "max-stream-receive-window",
        "initial-connection-receive-window", "max-connection-receive-window"
    )

    fun editFields(yaml: String, node: Node): List<EditField> {
        val present = entryValues(entryText(yaml, node))
        val type = present["type"] ?: node.type
        val known = typeFields[type.lowercase()]
        val keys = mutableListOf("name", "type")
        if (known != null) {
            keys.addAll(known)
            if (known.isNotEmpty()) {
                keys.addAll(basicFields)
                keys.add("smux")
            }
        }
        keys.addAll(present.keys.filter { it !in keys })
        val required = requiredFields[type.lowercase()].orEmpty().toSet()
        return keys.map { key ->
            val value = present[key].orEmpty()
            EditField(
                key = key,
                value = value,
                required = key == "name" || key == "type" || key in required,
                multiline = key in blockFields || value.contains("\n")
            )
        }
    }

    fun missingRequired(type: String, values: Map<String, String>): List<String> {
        fun filled(key: String) = !values[key].isNullOrBlank()
        val missing = mutableListOf<String>()
        if (!filled("name")) missing.add("name")
        if (!filled("type")) missing.add("type")
        missing.addAll(
            requiredFields[type.lowercase()].orEmpty().filter { !filled(it) }
        )
        when (type.lowercase()) {
            "hysteria", "hysteria2" ->
                if (!filled("port") && !filled("ports")) missing.add("port 或 ports")
            "mieru" ->
                if (!filled("port") && !filled("port-range"))
                    missing.add("port 或 port-range")
            "ssh" ->
                if (!filled("password") && !filled("private-key"))
                    missing.add("password 或 private-key")
            "tuic" ->
                if (!filled("token")) {
                    if (!filled("uuid")) missing.add("uuid（或填 token）")
                    if (!filled("password")) missing.add("password（或填 token）")
                }
            "wireguard" ->
                if (!filled("peers")) {
                    listOf("server", "port", "public-key")
                        .filter { !filled(it) }
                        .forEach { missing.add("$it（或填 peers）") }
                }
        }
        if (type.lowercase() == "hysteria2" && filled("obfs") &&
            !filled("obfs-password")
        ) missing.add("obfs-password（已填 obfs）")
        if (type.lowercase() == "ss" && filled("plugin") && !filled("plugin-opts"))
            missing.add("plugin-opts（已填 plugin）")
        return missing
    }

    fun buildEntry(values: List<Pair<String, String>>): String =
        YamlText.buildEntry(values, mapSection = false, blockFields) { key, value ->
            (key in rawFields ||
                (key !in typeFields.values.flatten() && key !in basicFields &&
                    key != "name" && key != "type" && key != "smux")) &&
                (value == "true" || value == "false" ||
                    value.matches(Regex("""-?\d+(\.\d+)?""")))
        }

    private fun entryValues(entry: String): Map<String, String> = YamlText.entryValues(
        entry,
        flowEntry = { it.contains("{") },
        unescapeDoubleQuoted = false,
    )

    fun delete(yaml: String, node: Node): String {
        val lines = yaml.lines().toMutableList()
        lines.subList(node.start, node.end).clear()
        val result = removeFromGroups(lines.joinToString("\n"), node.name)
        return ensureTrailingNewline(yaml, result)
    }

    fun entryNames(entries: String): List<String> =
        parse("proxies:\n" + entries.trimEnd() + "\n").map { it.name }

    fun dedupeEntries(
        entries: String,
        existing: Set<String>
    ): Pair<String, List<String>>? {
        val wrapped = "proxies:\n" + entries.trimEnd() + "\n"
        val nodes = parse(wrapped)
        if (nodes.isEmpty()) return null
        val lines = wrapped.lines().toMutableList()
        val taken = existing.toMutableSet()
        val names = mutableListOf<String>()
        for (node in nodes) {
            var name = node.name
            if (name in taken) {
                var suffix = 2
                while ("$name-$suffix" in taken) suffix++
                name = "$name-$suffix"
                val entry = lines.subList(node.start, node.end).joinToString("\n")
                val renamed = setField(entry, "name", name, quote = true).lines()
                lines.subList(node.start, node.end).clear()
                lines.addAll(node.start, renamed)
            }
            taken.add(name)
            names.add(name)
        }
        return lines.drop(1).joinToString("\n").trimEnd() to names
    }

    fun addNodes(yaml: String, entries: String): Pair<String, List<String>>? {
        val existing = parse(yaml).map { it.name }.toSet()
        val (deduped, names) = dedupeEntries(entries, existing) ?: return null
        val entryLines = deduped.lines()
        val baseIndent = entryLines.firstOrNull { it.isNotBlank() }
            ?.takeWhile { it == ' ' }?.length ?: 2

        val lines = yaml.lines().toMutableList()
        val section = sectionRange(lines, "proxies:")
        val emptyFlow = lines.indexOfFirst { it.trim() == "proxies: []" }
        when {
            emptyFlow >= 0 -> {
                lines[emptyFlow] = "proxies:"
                lines.addAll(emptyFlow + 1, shiftIndent(entryLines, 2 - baseIndent))
            }
            section == null && lines.any { it.startsWith("proxies:") } -> return null
            section == null -> {

                val groupsIndex = lines.indexOfFirst { it.trimEnd() == "proxy-groups:" }
                val insertAt = if (groupsIndex >= 0) groupsIndex else lines.size
                val block = listOf("proxies:") + shiftIndent(entryLines, 2 - baseIndent)
                lines.addAll(insertAt, block)
            }
            !Regex("""^proxies:\s*(#.*)?$""").matches(lines[section.first].trim()) ->
                return null
            else -> {
                val nodes = parse(yaml)
                val targetIndent = nodes.firstOrNull()
                    ?.let { lines[it.start].takeWhile { c -> c == ' ' }.length } ?: 2
                val insertAt = nodes.lastOrNull()?.end ?: (section.first + 1)
                lines.addAll(insertAt, shiftIndent(entryLines, targetIndent - baseIndent))
            }
        }
        val merged = addToGroups(lines.joinToString("\n"), names)
        return ensureTrailingNewline(yaml, merged) to names
    }

    private fun shiftIndent(lines: List<String>, delta: Int): List<String> =
        YamlText.shiftIndent(lines, delta)

    private fun addToGroups(yaml: String, names: List<String>): String {
        val lines = yaml.lines().toMutableList()
        val section = sectionRange(lines, "proxy-groups:") ?: return yaml
        if (!Regex("""^proxy-groups:\s*(#.*)?$""").matches(lines[section.first].trim()))
            return yaml
        val starts = entryStarts(lines, section)

        for (index in starts.indices.reversed()) {
            val start = starts[index]
            val end = starts.getOrNull(index + 1) ?: (section.last + 1)
            val group = lines.subList(start, end)
            val groupText = group.joinToString("\n")

            if (Regex("""include-all(-proxies)?\s*:\s*true""").containsMatchIn(groupText))
                continue

            val flow = Regex("""(proxies\s*:\s*\[)([^\]]*)(\])""")
            val flowIndex = group.indexOfFirst { flow.containsMatchIn(it) }
            if (flowIndex >= 0) {
                val line = lines[start + flowIndex]
                val match = flow.find(line)!!
                val tokens = splitFlow(match.groupValues[2])
                val present = tokens.map { unquote(it) }.toSet()
                val add = names.filter { it !in present }
                if (add.isNotEmpty()) {
                    val all = tokens + add.map { q(it) }
                    lines[start + flowIndex] = line.replaceRange(
                        match.range,
                        match.groupValues[1] + all.joinToString(", ") + "]"
                    )
                }
                continue
            }

            val proxiesIndex = group.indexOfFirst {
                Regex("""^\s*proxies\s*:\s*$""").matches(it)
            }
            if (proxiesIndex >= 0) {
                val proxiesIndent = group[proxiesIndex].takeWhile { it == ' ' }.length
                val present = mutableSetOf<String>()
                var itemIndent: Int? = null
                var lastItem = proxiesIndex
                for (i in proxiesIndex + 1 until group.size) {
                    val line = group[i]
                    if (line.isBlank()) continue
                    val indent = line.takeWhile { it == ' ' }.length
                    val trimmed = line.trim()
                    if (indent >= proxiesIndent &&
                        (trimmed.startsWith("- ") || trimmed == "-")
                    ) {
                        itemIndent = indent
                        present.add(unquote(trimmed.removePrefix("-").trim()))
                        lastItem = i
                    } else break
                }
                val add = names.filter { it !in present }
                if (add.isNotEmpty()) {
                    val indent = itemIndent ?: (proxiesIndent + 2)
                    lines.addAll(
                        start + lastItem + 1,
                        add.map { " ".repeat(indent) + "- " + q(it) }
                    )
                }
                continue
            }

            val firstLine = lines[start]
            if (firstLine.contains("{") && firstLine.trimEnd().endsWith("}")) {
                val close = firstLine.lastIndexOf('}')
                val inner = firstLine.substring(0, close).trimEnd()
                val separator = if (inner.endsWith("{")) "" else ", "
                lines[start] = inner + separator +
                    "proxies: [" + names.joinToString(", ") { q(it) } + "]" +
                    firstLine.substring(close)
            } else {
                val groupIndent = firstLine.takeWhile { it == ' ' }.length
                lines.add(
                    start + 1,
                    " ".repeat(groupIndent + 2) +
                        "proxies: [" + names.joinToString(", ") { q(it) } + "]"
                )
            }
        }
        return lines.joinToString("\n")
    }

    private fun splitFlow(content: String): List<String> =
        YamlText.splitFlow(content)

    private fun ensureTrailingNewline(original: String, result: String): String =
        YamlText.ensureTrailingNewline(original, result)

    private fun sectionRange(lines: List<String>, header: String): IntRange? {
        val start = lines.indexOfFirst {
            val trimmed = it.trimEnd()
            trimmed == header || trimmed.startsWith("$header #")
        }
        if (start < 0) return null
        var end = lines.lastIndex
        for (i in start + 1..lines.lastIndex) {
            val line = lines[i]
            if (line.isNotBlank() && !line[0].isWhitespace() && !line.startsWith("-")) {
                end = i - 1
                break
            }
        }
        return start..end
    }

    private fun entryStarts(lines: List<String>, section: IntRange): List<Int> {
        val candidates = (section.first + 1..section.last).filter {
            Regex("""^(\s*)-\s""").containsMatchIn(lines[it]) ||
                lines[it].trimEnd().endsWith("-")
        }
        if (candidates.isEmpty()) return emptyList()
        val base = candidates.minOf { lines[it].takeWhile { c -> c == ' ' }.length }
        return candidates.filter { lines[it].takeWhile { c -> c == ' ' }.length == base }
    }

    private fun unquote(value: String): String =
        YamlText.unquote(value, unescapeDoubleQuoted = false)

    private fun q(value: String): String = YamlText.q(value)

    private fun isFlow(entry: String): Boolean =
        entry.lines().firstOrNull { it.isNotBlank() }?.contains("{") == true

    private fun field(entry: String, key: String): String? {
        val pattern = if (isFlow(entry)) {
            Regex("""(?:^|[{,]\s*)""" + Regex.escape(key) +
                """\s*:\s*('(?:[^']|'')*'|"[^"]*"|[^,}\n]+)""")
        } else {
            Regex("""(?m)^[ \t]*-?[ \t]*""" + Regex.escape(key) + """[ \t]*:[ \t]*(.+)$""")
        }
        return pattern.find(entry)?.groupValues?.get(1)?.let { unquote(it) }
    }

    private fun setField(entry: String, key: String, value: String, quote: Boolean): String {
        val rendered = if (quote) q(value) else value
        if (isFlow(entry)) {
            val pattern = Regex("""([,{]\s*)""" + Regex.escape(key) +
                """\s*:\s*('(?:[^']|'')*'|"[^"]*"|[^,}\n]+)""")
            val match = pattern.find(entry)
            return when {
                match != null && value.isEmpty() ->
                    entry.removeRange(match.range).replace("{,", "{")
                match != null ->
                    entry.replaceRange(match.groups[2]!!.range, rendered)
                value.isEmpty() -> entry
                else -> {
                    val close = entry.lastIndexOf('}')
                    if (close < 0) entry
                    else entry.substring(0, close).trimEnd().removeSuffix(",") +
                        ", $key: $rendered" + entry.substring(close)
                }
            }
        }
        val lines = entry.lines().toMutableList()
        val pattern = Regex("""^([ \t]*-?[ \t]*)""" + Regex.escape(key) + """([ \t]*:[ \t]*).*$""")
        val index = lines.indexOfFirst { pattern.containsMatchIn(it) }
        when {
            index >= 0 && value.isEmpty() -> lines.removeAt(index)
            index >= 0 -> lines[index] = pattern.replace(lines[index]) {
                it.groupValues[1] + key + it.groupValues[2] + rendered
            }
            value.isNotEmpty() -> {
                val indent = lines.firstOrNull { it.isNotBlank() }
                    ?.takeWhile { it == ' ' }?.length ?: 2
                lines.add(1, " ".repeat(indent + 2) + "$key: $rendered")
            }
        }
        return lines.joinToString("\n")
    }

    private fun renameInGroups(yaml: String, old: String, new: String): String {
        val lines = yaml.lines().toMutableList()
        val section = sectionRange(lines, "proxy-groups:") ?: return yaml
        for (i in section) {
            lines[i] = mapGroupLine(lines[i], old) { q(new) } ?: lines[i]
        }
        return lines.joinToString("\n")
    }

    private fun removeFromGroups(yaml: String, name: String): String {
        val lines = yaml.lines().toMutableList()
        val section = sectionRange(lines, "proxy-groups:") ?: return yaml
        val remove = mutableListOf<Int>()
        for (i in section) {
            val mapped = mapGroupLine(lines[i], name) { null }
            when {
                mapped == null -> Unit
                mapped.isEmpty() -> remove.add(i)
                else -> lines[i] = mapped
            }
        }
        remove.sortedDescending().forEach { lines.removeAt(it) }
        return lines.joinToString("\n")
    }

    private fun mapGroupLine(line: String, name: String, transform: () -> String?): String? {
        val item = Regex("""^(\s*-\s*)('(?:[^']|'')*'|"[^"]*"|\S.*?)\s*$""").find(line)
        val token = item?.groupValues?.get(2)
        if (item != null && token != null && unquote(token) == name &&
            (token.startsWith("'") || token.startsWith("\"") || !token.contains(":"))
        ) {
            val replacement = transform() ?: return ""
            return item.groupValues[1] + replacement
        }
        val flow = Regex("""^(.*proxies\s*:\s*\[)(.*)(\].*)$""").find(line) ?: return null
        val tokens = flow.groupValues[2].split(",").map { it.trim() }.filter { it.isNotEmpty() }
        if (tokens.none { unquote(it) == name }) return null
        val mapped = tokens.mapNotNull { token ->
            if (unquote(token) == name) transform() else token
        }
        return flow.groupValues[1] + mapped.joinToString(", ") + flow.groupValues[3]
    }
}
