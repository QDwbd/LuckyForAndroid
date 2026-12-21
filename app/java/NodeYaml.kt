package lucky

/**
 * 当前配置 proxies 段的单节点解析/编辑/删除（纯文本行操作，不动其它段）。
 * 改名/删除同步 proxy-groups 里的引用；保存前由内核校验，校验不过不落盘。
 */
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

    /** 节点完整 YAML 条目文本（全部字段，编辑页直接改这个，不丢字段）。 */
    fun entryText(yaml: String, node: Node): String =
        yaml.lines().subList(node.start, node.end)
            .joinToString("\n").trimEnd()

    /**
     * 用编辑后的完整 YAML 条目替换节点，改名时同步策略组引用。
     * 返回新配置文本和新节点名；条目不是恰好一个完整节点（name/type 必填）
     * 时返回 null。缩进自动对齐到原条目，整体去缩进粘贴也能识别。
     */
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
        // 顶格的段头（如 rules:）不是节点内容，拒绝，避免把整段配置吞进来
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


    /** 编辑表单字段：value 为空表示未填，选填留空保存时不写入。 */
    data class EditField(
        val key: String,
        val value: String,
        val required: Boolean,
        val multiline: Boolean
    )

    // 各协议字段按 mihomo 内核 adapter/outbound 的 Option 结构体核对，
    // 末尾统一加 BasicOption 通用字段和 smux；条目里多出的未知字段也会带上。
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

    // 必填项按 Option 结构体无 omitempty 的字段加内核构造校验核对；
    // 二选一类（port/ports 等）在 missingRequired 里单独判断。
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

    /** 节点编辑表单：该协议全部字段加条目里已有的未知字段，值预填。 */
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

    /** 必填没填的字段名列表，空表示齐全。选填留空不算缺。 */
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

    /** 表单值拼回节点条目文本，空值字段不写入。 */
    fun buildEntry(values: List<Pair<String, String>>): String {
        val lines = mutableListOf<String>()
        for ((key, rawValue) in values) {
            val value = rawValue.trim()
            if (value.isEmpty()) continue
            val prefix = if (lines.isEmpty()) "  - " else "    "
            when {
                value.contains("\n") || (key in blockFields &&
                    !value.startsWith("[") && !value.startsWith("{")) -> {
                    lines.add("$prefix$key:")
                    val block = value.lines().dropWhile { it.isBlank() }
                        .dropLastWhile { it.isBlank() }
                    val minIndent = block.filter { it.isNotBlank() }
                        .minOfOrNull { it.takeWhile { c -> c == ' ' }.length } ?: 0
                    lines.addAll(shiftIndent(block, 6 - minIndent))
                }
                value.startsWith("[") || value.startsWith("{") ->
                    lines.add("$prefix$key: $value")
                key in rawFields &&
                    (value == "true" || value == "false" ||
                        value.matches(Regex("""-?\d+(\.\d+)?"""))) ->
                    lines.add("$prefix$key: $value")
                key !in typeFields.values.flatten() && key !in basicFields &&
                    key != "name" && key != "type" && key != "smux" &&
                    (value == "true" || value == "false" ||
                        value.matches(Regex("""-?\d+(\.\d+)?"""))) ->
                    lines.add("$prefix$key: $value")
                else -> lines.add("$prefix$key: ${q(value)}")
            }
        }
        return lines.joinToString("\n")
    }

    /** 条目顶层字段值（按顺序），嵌套块去缩进成多行文本。 */
    private fun entryValues(entry: String): Map<String, String> {
        val lines = entry.lines()
        val first = lines.firstOrNull { it.isNotBlank() } ?: return emptyMap()
        if (first.contains("{")) {
            val inner = entry.substringAfter("{").substringBeforeLast("}")
            return splitFlow(inner).mapNotNull { token ->
                val colon = token.indexOf(':')
                if (colon <= 0) null
                else token.substring(0, colon).trim() to
                    unquote(token.substring(colon + 1).trim())
            }.toMap()
        }
        val baseIndent = first.takeWhile { it == ' ' }.length
        val result = linkedMapOf<String, String>()
        var key: String? = null
        var inline = ""
        val block = mutableListOf<String>()
        fun flush() {
            val current = key ?: return
            result[current] = when {
                block.any { it.isNotBlank() } -> {
                    val minIndent = block.filter { it.isNotBlank() }
                        .minOf { it.takeWhile { c -> c == ' ' }.length }
                    val text = shiftIndent(block, -minIndent)
                        .joinToString("\n").trimEnd()
                    if (inline.isEmpty()) text else "$inline\n$text"
                }
                else -> unquote(inline)
            }
            key = null
            inline = ""
            block.clear()
        }
        val keyPattern = Regex("""^(\s*)(?:-\s+)?([A-Za-z0-9_-]+):(?:\s+(.*))?$""")
        val fieldIndent = lines.drop(1).mapNotNull { line ->
            val indent = line.takeWhile { it == ' ' }.length
            if (indent > baseIndent && keyPattern.containsMatchIn(line) &&
                !line.trimStart().startsWith("- ")
            ) indent else null
        }.minOrNull() ?: (baseIndent + 2)
        for (line in lines) {
            val match = keyPattern.find(line)
            val indent = line.takeWhile { it == ' ' }.length
            val isTopKey = match != null &&
                ((key == null && indent == baseIndent) || indent == fieldIndent) &&
                !line.trimStart().startsWith("- ") || (key == null && match != null &&
                    line.trimStart().startsWith("- "))
            if (isTopKey) {
                flush()
                key = match.groupValues[2]
                inline = match.groupValues[3].trim()
            } else if (key != null) {
                block.add(line)
            }
        }
        flush()
        return result
    }

    /** 删除单个节点，并移除策略组里的引用，返回新配置文本。 */
    fun delete(yaml: String, node: Node): String {
        val lines = yaml.lines().toMutableList()
        lines.subList(node.start, node.end).clear()
        val result = removeFromGroups(lines.joinToString("\n"), node.name)
        return ensureTrailingNewline(yaml, result)
    }

    /** 节点条目文本（proxies 段内容）里的节点名，按顺序。 */
    fun entryNames(entries: String): List<String> =
        parse("proxies:\n" + entries.trimEnd() + "\n").map { it.name }

    /**
     * 条目重名改名：与已有名字或条目内部重名时加 -2/-3 后缀。
     * 返回改名后的条目文本和最终节点名；条目里没有节点返回 null。
     */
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

    /**
     * 把新节点条目合并进配置 proxies（重名自动改名），并把新节点名同步进
     * 每个策略组的 proxies 引用。返回新配置文本和最终节点名；
     * proxies 是非空 flow 写法等合并不了的情况返回 null。
     */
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
                // 没有 proxies 段：在 proxy-groups 前新建，没有就加到末尾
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
        lines.map { line ->
            when {
                line.isBlank() || delta == 0 -> line
                delta > 0 -> " ".repeat(delta) + line
                else -> line.drop(minOf(-delta, line.takeWhile { it == ' ' }.length))
            }
        }

    /** 新节点名同步进每个策略组：flow 列表追加、块列表追加、没有 proxies 的组新建一行。 */
    private fun addToGroups(yaml: String, names: List<String>): String {
        val lines = yaml.lines().toMutableList()
        val section = sectionRange(lines, "proxy-groups:") ?: return yaml
        if (!Regex("""^proxy-groups:\s*(#.*)?$""").matches(lines[section.first].trim()))
            return yaml
        val starts = entryStarts(lines, section)
        // 从后往前改，前面组的行号不受影响
        for (index in starts.indices.reversed()) {
            val start = starts[index]
            val end = starts.getOrNull(index + 1) ?: (section.last + 1)
            val group = lines.subList(start, end)
            val groupText = group.joinToString("\n")
            // include-all 组自动包含全部节点，不用加
            if (Regex("""include-all(-proxies)?\s*:\s*true""").containsMatchIn(groupText))
                continue

            // flow 写法 proxies: [a, b]（含整组 flow 写法一行）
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

            // 块列表写法 proxies: 后跟 - 名字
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

            // 组里没有 proxies（如只用 use 订阅提供者）：补一行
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

    /** flow 列表内容按顶层逗号拆分，引号里的逗号不拆。 */
    private fun splitFlow(content: String): List<String> {
        val tokens = mutableListOf<String>()
        val current = StringBuilder()
        var quote: Char? = null
        var depth = 0
        var i = 0
        while (i < content.length) {
            val c = content[i]
            when {
                quote != null -> {
                    current.append(c)
                    if (c == quote) {
                        if (quote == '\'' && content.getOrNull(i + 1) == '\'') {
                            current.append('\'')
                            i++
                        } else quote = null
                    }
                }
                c == '\'' || c == '"' -> {
                    quote = c
                    current.append(c)
                }
                c == '{' || c == '[' -> {
                    depth++
                    current.append(c)
                }
                c == '}' || c == ']' -> {
                    depth--
                    current.append(c)
                }
                c == ',' && depth == 0 -> {
                    tokens.add(current.toString())
                    current.clear()
                }
                else -> current.append(c)
            }
            i++
        }
        tokens.add(current.toString())
        return tokens.map { it.trim() }.filter { it.isNotEmpty() }
    }

    private fun ensureTrailingNewline(original: String, result: String): String =
        if (original.endsWith("\n") && !result.endsWith("\n")) result + "\n" else result

    /** 顶层段（如 proxies:）的行范围，含段头行。 */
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

    /** proxies 段内每个条目的起始行（最小缩进的 "- " 行）。 */
    private fun entryStarts(lines: List<String>, section: IntRange): List<Int> {
        val candidates = (section.first + 1..section.last).filter {
            Regex("""^(\s*)-\s""").containsMatchIn(lines[it]) ||
                lines[it].trimEnd().endsWith("-")
        }
        if (candidates.isEmpty()) return emptyList()
        val base = candidates.minOf { lines[it].takeWhile { c -> c == ' ' }.length }
        return candidates.filter { lines[it].takeWhile { c -> c == ' ' }.length == base }
    }

    private fun unquote(value: String): String {
        val v = value.trim()
        return when {
            v.length >= 2 && v.startsWith("'") && v.endsWith("'") ->
                v.substring(1, v.length - 1).replace("''", "'")
            v.length >= 2 && v.startsWith("\"") && v.endsWith("\"") ->
                v.substring(1, v.length - 1)
            else -> v
        }
    }

    private fun q(value: String): String = "'" + value.replace("'", "''") + "'"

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

    /** 设置字段：有则替换值，没有且非空则插入，空值则删掉该字段。 */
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

    /** 改名同步：proxy-groups 段内块列表项与 flow 列表里的旧名换新名。 */
    private fun renameInGroups(yaml: String, old: String, new: String): String {
        val lines = yaml.lines().toMutableList()
        val section = sectionRange(lines, "proxy-groups:") ?: return yaml
        for (i in section) {
            lines[i] = mapGroupLine(lines[i], old) { q(new) } ?: lines[i]
        }
        return lines.joinToString("\n")
    }

    /** 删除同步：proxy-groups 段内移除对该节点的引用。 */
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

    /**
     * 处理策略组里一行引用：块列表项 "- 名字" 或 flow "proxies: [a, b]"。
     * transform 返回替换文本，null 表示删掉该引用；整行无引用返回 null，
     * 块列表项被删时返回空串。
     */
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
