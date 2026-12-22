package lucky

/**
 * ConfigYaml 与 NodeYaml 共用的 YAML 纯文本工具。
 * 两处原实现有细微语义差异（flow 条目判定、双引号转义），
 * 通过参数保留各自行为，不擅自统一。
 * sectionRange/entryStarts 两处语义不同（段头 flow 写法、条目缩进判定），
 * 仍留在各自文件里。
 */
internal object YamlText {
    /**
     * 条目顶层字段值（按顺序），嵌套块去缩进成多行文本。
     * flowEntry 判定首行是否为 flow 写法条目（整条目 {k: v}）；
     * unescapeDoubleQuoted 为 true 时双引号值做 \" 与 \\ 反转义。
     */
    fun entryValues(
        entry: String,
        flowEntry: (String) -> Boolean,
        unescapeDoubleQuoted: Boolean,
    ): Map<String, String> {
        val lines = entry.lines()
        val first = lines.firstOrNull { it.isNotBlank() } ?: return emptyMap()
        if (flowEntry(first)) {
            val inner = entry.substringAfter("{").substringBeforeLast("}")
            return splitFlow(inner).mapNotNull { token ->
                val colon = token.indexOf(':')
                if (colon <= 0) null
                else token.substring(0, colon).trim() to
                    unquote(token.substring(colon + 1).trim(), unescapeDoubleQuoted)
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
                else -> unquote(inline, unescapeDoubleQuoted)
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

    /**
     * 表单值拼条目文本，空值字段不写入。
     * mapSection=true 时第一行是 "名字:"，name 字段本身不写入；
     * blockKeys 是按嵌套块写入的字段；rawValue 判定值是否原样写入（不加引号）。
     */
    fun buildEntry(
        values: List<Pair<String, String>>,
        mapSection: Boolean,
        blockKeys: Set<String>,
        rawValue: (key: String, value: String) -> Boolean,
    ): String {
        val lines = mutableListOf<String>()
        for ((key, raw) in values) {
            val value = raw.trim()
            if (value.isEmpty()) continue
            if (mapSection && key == "name") {
                lines.add("  ${q(value)}:")
                continue
            }
            val prefix = if (lines.isEmpty() && !mapSection) "  - " else "    "
            when {
                value.contains("\n") || (key in blockKeys &&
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
                rawValue(key, value) ->
                    lines.add("$prefix$key: $value")
                else -> lines.add("$prefix$key: ${q(value)}")
            }
        }
        return lines.joinToString("\n")
    }

    /** flow 列表内容按顶层逗号拆分，引号里的逗号不拆（单引号内 '' 是转义）。 */
    fun splitFlow(content: String): List<String> {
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

    fun shiftIndent(lines: List<String>, delta: Int): List<String> =
        lines.map { line ->
            when {
                line.isBlank() || delta == 0 -> line
                delta > 0 -> " ".repeat(delta) + line
                else -> line.drop(minOf(-delta, line.takeWhile { it == ' ' }.length))
            }
        }

    fun ensureTrailingNewline(original: String, result: String): String =
        if (original.endsWith("\n") && !result.endsWith("\n")) result + "\n" else result

    fun unquote(value: String, unescapeDoubleQuoted: Boolean): String {
        val trimmed = value.trim()
        return when {
            trimmed.length >= 2 && trimmed.startsWith("'") && trimmed.endsWith("'") ->
                trimmed.substring(1, trimmed.length - 1).replace("''", "'")
            trimmed.length >= 2 && trimmed.startsWith("\"") && trimmed.endsWith("\"") -> {
                val inner = trimmed.substring(1, trimmed.length - 1)
                if (unescapeDoubleQuoted)
                    inner.replace("\\\"", "\"").replace("\\\\", "\\")
                else inner
            }
            else -> trimmed
        }
    }

    fun q(value: String): String = "'" + value.replace("'", "''") + "'"
}
