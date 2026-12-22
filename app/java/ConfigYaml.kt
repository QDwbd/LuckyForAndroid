package lucky

object ConfigYaml {
    data class Entry(
        val section: String,
        val name: String,
        val type: String,
        val start: Int,
        val end: Int,
        val values: Map<String, String>,
    )

    fun parseList(yaml: String, section: String): List<Entry> {
        val lines = yaml.lines()
        val range = sectionRange(lines, section) ?: return emptyList()
        val starts = entryStarts(lines, range)
        return starts.mapIndexed { index, start ->
            val end = starts.getOrNull(index + 1) ?: range.last + 1
            val text = lines.subList(start, end).joinToString("\n")
            val values = entryValues(text)
            Entry(
                section = section,
                name = values["name"]?.takeIf { it.isNotEmpty() }
                    ?: text.lines().firstOrNull()?.trim()
                        ?.removePrefix("- ")?.trim().orEmpty(),
                type = values["type"].orEmpty(),
                start = start,
                end = end,
                values = values,
            )
        }
    }

    fun parseMap(yaml: String, section: String): List<Entry> {
        val lines = yaml.lines()
        val range = sectionRange(lines, section) ?: return emptyList()
        val childIndent = (range.first + 1..range.last)
            .mapNotNull { i ->
                val line = lines[i]
                if (line.isBlank() || line.trimStart().startsWith("#")) null
                else line.takeWhile { it == ' ' }.length
            }.minOrNull() ?: return emptyList()
        val keyPattern = Regex("""^(\s*)([^:\s][^:]*):\s*(.*)$""")
        val starts = mutableListOf<Int>()
        for (i in range.first + 1..range.last) {
            val line = lines[i]
            if (line.isBlank()) continue
            val indent = line.takeWhile { it == ' ' }.length
            if (indent == childIndent && keyPattern.containsMatchIn(line) &&
                !line.trimStart().startsWith("- ")
            ) starts.add(i)
        }
        return starts.mapIndexed { index, start ->
            val end = starts.getOrNull(index + 1) ?: range.last + 1
            val name = unquote(
                keyPattern.find(lines[start])!!.groupValues[2].trim()
            )

            val body = lines.subList(start + 1, end).joinToString("\n")
            val values = entryValues("  - name: ${q(name)}\n$body")
            Entry(
                section = section,
                name = name,
                type = values["type"].orEmpty(),
                start = start,
                end = end,
                values = values,
            )
        }
    }

    fun buildEntry(
        values: List<Pair<String, String>>,
        mapSection: Boolean,
    ): String = YamlText.buildEntry(values, mapSection, blockKeys) { _, value ->
        value == "true" || value == "false" ||
            value.matches(Regex("""-?\d+(\.\d+)?"""))
    }

    private val blockKeys = setOf(
        "proxies", "use", "health-check", "override", "header", "payload",
        "users", "rules", "rule", "ws-opts", "grpc-opts", "reality-opts",
    )

    fun replaceEntry(yaml: String, entry: Entry, text: String): Pair<String, String>? {
        val newName = entryValues(text)["name"]?.takeIf { it.isNotEmpty() }
            ?: if (entry.section in mapSections) {
                unquote(text.lines().firstOrNull()
                    ?.substringBefore(":")?.trim().orEmpty())
            } else null
            ?: return null
        val lines = yaml.lines().toMutableList()
        val baseIndent = lines[entry.start].takeWhile { it == ' ' }.length
        val entryLines = text.lines().map { line ->
            if (line.isBlank()) line
            else " ".repeat(baseIndent) + line.removePrefix("  ")
        }
        lines.subList(entry.start, entry.end).clear()
        lines.addAll(entry.start, entryLines)
        var result = lines.joinToString("\n")
        if (newName != entry.name) {
            result = renameReferences(result, entry.section, entry.name, newName)
        }
        return ensureTrailingNewline(yaml, result) to newName
    }

    fun addEntry(yaml: String, section: String, text: String): String {
        val lines = yaml.lines().toMutableList()
        val range = sectionRange(lines, section)
        val entryLines = text.lines()
        if (range == null) {
            val base = yaml.trimEnd()
            return "$base\n\n$section\n${entryLines.joinToString("\n")}\n"
        }

        if (lines[range.first].trim() != section) {
            lines[range.first] = section
        }

        var insertAt = range.last + 1
        while (insertAt > range.first + 1 && lines[insertAt - 1].isBlank()) insertAt--
        lines.addAll(insertAt, entryLines)
        return ensureTrailingNewline(yaml, lines.joinToString("\n"))
    }

    fun deleteEntry(yaml: String, entry: Entry): String {
        val lines = yaml.lines().toMutableList()
        lines.subList(entry.start, entry.end).clear()
        return ensureTrailingNewline(yaml, lines.joinToString("\n"))
    }

    private val mapSections = setOf("proxy-providers:", "rule-providers:")

    private fun renameReferences(
        yaml: String,
        section: String,
        old: String,
        new: String,
    ): String {
        var result = yaml
        when (section) {
            "proxy-groups:" -> {
                result = replaceInSection(result, "proxy-groups:") { line ->
                    replaceListToken(line, old, new)
                }
                result = replaceInSection(result, "rules:") { line ->
                    val trimmed = line.trimEnd()
                    when {
                        trimmed.endsWith(",$old") ->
                            trimmed.dropLast(old.length) + new
                        trimmed.endsWith(",${q(old)}") ->
                            trimmed.dropLast(q(old).length) + q(new)
                        else -> line
                    }
                }
            }
            "proxy-providers:" -> {
                result = replaceInSection(result, "proxy-groups:") { line ->
                    replaceListToken(line, old, new)
                }
            }
            "rule-providers:" -> {
                result = replaceInSection(result, "rules:") { line ->
                    line.replace("RULE-SET,$old,", "RULE-SET,$new,")
                        .replace("RULE-SET,${q(old)},", "RULE-SET,${q(new)},")
                }
            }
        }
        return result
    }

    private fun replaceListToken(line: String, old: String, new: String): String {
        val trimmed = line.trim()
        return when {
            trimmed == "- $old" -> line.replace("- $old", "- ${q(new)}")
            trimmed == "- ${q(old)}" -> line.replace("- ${q(old)}", "- ${q(new)}")
            line.contains("[") && line.contains(old) ->
                line.replace(Regex("""(?<=[\[,]\s*)${Regex.escape(old)}(?=\s*[\],])"""), q(new))
                    .replace(Regex("""(?<=[\[,]\s*)${Regex.escape(q(old))}(?=\s*[\],])"""), q(new))
            else -> line
        }
    }

    private fun replaceInSection(
        yaml: String,
        section: String,
        transform: (String) -> String,
    ): String {
        val lines = yaml.lines().toMutableList()
        val range = sectionRange(lines, section) ?: return yaml
        for (i in range.first + 1..range.last) {
            lines[i] = transform(lines[i])
        }
        return lines.joinToString("\n")
    }

    private fun sectionRange(lines: List<String>, header: String): IntRange? {
        val start = lines.indexOfFirst {
            it.trimEnd() == header || it.startsWith("$header ")
        }
        if (start < 0) return null

        if (lines[start].trim() != header) return start..start
        var end = lines.lastIndex
        for (i in start + 1..lines.lastIndex) {
            val line = lines[i]
            if (line.isNotBlank() && !line.startsWith(" ") &&
                !line.startsWith("\t") && !line.startsWith("#")
            ) {
                end = i - 1
                break
            }
        }
        return start..end
    }

    private fun entryStarts(lines: List<String>, section: IntRange): List<Int> {
        val starts = mutableListOf<Int>()
        var entryIndent: Int? = null
        for (i in section.first + 1..section.last) {
            val line = lines[i]
            val trimmed = line.trimStart()
            if (!trimmed.startsWith("- ") && trimmed != "-") continue
            val indent = line.takeWhile { it == ' ' }.length
            if (entryIndent == null) entryIndent = indent
            if (indent == entryIndent) starts.add(i)
        }
        return starts
    }

    fun entryValues(entry: String): Map<String, String> = YamlText.entryValues(
        entry,
        flowEntry = { it.contains("{") && it.trimStart().startsWith("- {") },
        unescapeDoubleQuoted = true,
    )

    private fun shiftIndent(lines: List<String>, delta: Int): List<String> =
        YamlText.shiftIndent(lines, delta)

    private fun ensureTrailingNewline(original: String, result: String): String =
        YamlText.ensureTrailingNewline(original, result)

    private fun unquote(value: String): String =
        YamlText.unquote(value, unescapeDoubleQuoted = true)

    private fun q(value: String): String = YamlText.q(value)
}
