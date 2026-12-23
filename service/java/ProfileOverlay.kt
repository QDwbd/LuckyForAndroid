package lucky.service

import android.content.Context
import java.io.File
import java.util.UUID

/**
 * User-added proxy-groups / proxy-providers / rule-providers for a
 * subscription (non-File) profile.
 *
 * Entries live outside imported/<uuid>/ (which is replaced wholesale on
 * every subscription update) in filesDir/overlay/<uuid>.yaml, formatted
 * as a mini config holding only the three sections, entries in canonical
 * two-space indent. ProfileProcessor merges them back into the freshly
 * downloaded config.yaml after each fetch, before validation, so nodes
 * keep updating from the subscription while user additions survive.
 */
object ProfileOverlay {
    val SECTIONS = listOf("proxy-groups:", "proxy-providers:", "rule-providers:")
    private val MAP_SECTIONS = setOf("proxy-providers:", "rule-providers:")

    data class Entry(val section: String, val name: String, val text: String)

    private fun overlayFile(context: Context, uuid: UUID): File =
        context.filesDir.resolve("overlay/$uuid.yaml")

    fun readRaw(context: Context, uuid: UUID): String? =
        overlayFile(context, uuid).takeIf { it.exists() }?.readText()

    fun restoreRaw(context: Context, uuid: UUID, raw: String?) {
        val file = overlayFile(context, uuid)
        if (raw.isNullOrBlank()) {
            file.delete()
        } else {
            writeRaw(file, raw)
        }
    }

    fun entries(context: Context, uuid: UUID): List<Entry> =
        readRaw(context, uuid)?.let { parse(it) } ?: emptyList()

    /** (section, name) pairs the user added themselves. */
    fun names(context: Context, uuid: UUID): Set<Pair<String, String>> =
        entries(context, uuid).map { it.section to it.name }.toSet()

    /** Insert or replace one entry; [oldName] handles renames. */
    fun put(
        context: Context,
        uuid: UUID,
        section: String,
        oldName: String?,
        name: String,
        text: String,
    ) {
        val kept = entries(context, uuid).filterNot {
            it.section == section && (it.name == name || it.name == oldName)
        }
        save(context, uuid, kept + Entry(section, name, text.trimEnd()))
    }

    fun remove(context: Context, uuid: UUID, section: String, name: String) {
        save(
            context, uuid,
            entries(context, uuid).filterNot { it.section == section && it.name == name }
        )
    }

    fun delete(context: Context, uuid: UUID) {
        overlayFile(context, uuid).delete()
    }

    /**
     * Append every overlay entry at the end of its section in [yaml].
     * A same-name entry already present (subscription-shipped or a stale
     * merged copy) is removed first, so the user's version wins and no
     * duplicate names reach the kernel.
     */
    fun mergeInto(context: Context, uuid: UUID, yaml: String): String {
        var result = yaml
        for (entry in entries(context, uuid)) {
            result = deleteEntry(result, entry.section, entry.name)
            result = appendEntry(result, entry.section, entry.text)
        }
        return result
    }

    fun hasEntries(context: Context, uuid: UUID): Boolean =
        entries(context, uuid).isNotEmpty()

    private fun save(context: Context, uuid: UUID, entries: List<Entry>) {
        val file = overlayFile(context, uuid)
        if (entries.isEmpty()) {
            file.delete()
            return
        }
        val text = SECTIONS.mapNotNull { section ->
            val inSection = entries.filter { it.section == section }
            if (inSection.isEmpty()) null
            else section + "\n" + inSection.joinToString("\n") { it.text }
        }.joinToString("\n\n") + "\n"
        writeRaw(file, text)
    }

    private fun writeRaw(file: File, text: String) {
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(text)
        if (!tmp.renameTo(file)) {
            file.writeText(text)
            tmp.delete()
        }
    }

    private fun parse(text: String): List<Entry> {
        val lines = text.lines()
        return SECTIONS.flatMap { section ->
            entryRanges(lines, section).mapNotNull { (start, end) ->
                val name = entryName(lines, start, end, section) ?: return@mapNotNull null
                val body = lines.subList(start, end).joinToString("\n").trimEnd()
                if (body.isBlank()) null else Entry(section, name, body)
            }
        }
    }

    private fun deleteEntry(yaml: String, section: String, name: String): String {
        val lines = yaml.lines()
        val range = entryRanges(lines, section)
            .firstOrNull { entryName(lines, it.first, it.second, section) == name }
            ?: return yaml
        val kept = lines.toMutableList()
        kept.subList(range.first, range.second).clear()
        return kept.joinToString("\n")
    }

    private fun appendEntry(yaml: String, section: String, text: String): String {
        val lines = yaml.lines().toMutableList()
        val range = sectionRange(lines, section)
        if (range == null) {
            val base = yaml.trimEnd()
            return "$base\n\n$section\n$text\n"
        }
        if (lines[range.first].trim() != section) {
            // Inline section such as "proxy-groups: []": expand it.
            lines[range.first] = section
        }
        // Match the indent of existing entries; overlay text is canonical
        // two-space indent.
        val existing = entryRanges(lines, section).firstOrNull()
        val targetIndent = existing?.let {
            lines[it.first].takeWhile { c -> c == ' ' }.length
        } ?: 2
        val entryLines = shiftIndent(text.lines(), targetIndent - 2)
        var insertAt = range.last + 1
        while (insertAt > range.first + 1 && lines[insertAt - 1].isBlank()) insertAt--
        lines.addAll(insertAt, entryLines)
        var result = lines.joinToString("\n")
        if (yaml.endsWith("\n") && !result.endsWith("\n")) result += "\n"
        return result
    }

    /** Line ranges [start, end) of entries in [section]. */
    private fun entryRanges(lines: List<String>, section: String): List<Pair<Int, Int>> {
        val range = sectionRange(lines, section) ?: return emptyList()
        if (range.first == range.last) return emptyList()
        val starts = mutableListOf<Int>()
        if (section in MAP_SECTIONS) {
            val childIndent = (range.first + 1..range.last).mapNotNull { i ->
                val line = lines[i]
                if (line.isBlank() || line.trimStart().startsWith("#")) null
                else line.takeWhile { it == ' ' }.length
            }.minOrNull() ?: return emptyList()
            val keyPattern = Regex("""^(\s*)([^:\s][^:]*):\s*(.*)$""")
            for (i in range.first + 1..range.last) {
                val line = lines[i]
                if (line.isBlank()) continue
                if (line.takeWhile { it == ' ' }.length == childIndent &&
                    keyPattern.containsMatchIn(line) &&
                    !line.trimStart().startsWith("- ")
                ) starts.add(i)
            }
        } else {
            var entryIndent: Int? = null
            for (i in range.first + 1..range.last) {
                val line = lines[i]
                val trimmed = line.trimStart()
                if (!trimmed.startsWith("- ") && trimmed != "-") continue
                val indent = line.takeWhile { it == ' ' }.length
                if (entryIndent == null) entryIndent = indent
                if (indent == entryIndent) starts.add(i)
            }
        }
        return starts.mapIndexed { index, start ->
            start to (starts.getOrNull(index + 1) ?: range.last + 1)
        }
    }

    private fun entryName(
        lines: List<String>,
        start: Int,
        end: Int,
        section: String,
    ): String? {
        if (section in MAP_SECTIONS) {
            val key = lines[start].trim().substringBefore(":").trim()
            return unquote(key).takeIf { it.isNotEmpty() }
        }
        val entryIndent = lines[start].takeWhile { it == ' ' }.length
        val namePattern = Regex("""^(\s*)(?:-\s+)?name:\s*(.*)$""")
        for (i in start until end) {
            val match = namePattern.find(lines[i]) ?: continue
            val indent = match.groupValues[1].length
            if (indent == entryIndent || indent == entryIndent + 2) {
                return unquote(match.groupValues[2].trim()).takeIf { it.isNotEmpty() }
            }
        }
        return null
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

    private fun shiftIndent(lines: List<String>, delta: Int): List<String> =
        lines.map { line ->
            when {
                line.isBlank() || delta == 0 -> line
                delta > 0 -> " ".repeat(delta) + line
                else -> line.drop(minOf(-delta, line.takeWhile { it == ' ' }.length))
            }
        }

    private fun unquote(value: String): String {
        val trimmed = value.trim()
        return when {
            trimmed.length >= 2 && trimmed.startsWith("'") && trimmed.endsWith("'") ->
                trimmed.substring(1, trimmed.length - 1).replace("''", "'")
            trimmed.length >= 2 && trimmed.startsWith("\"") && trimmed.endsWith("\"") ->
                trimmed.substring(1, trimmed.length - 1)
                    .replace("\\\"", "\"").replace("\\\\", "\\")
            else -> trimmed
        }
    }
}
