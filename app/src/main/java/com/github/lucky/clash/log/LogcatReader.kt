package com.github.lucky.clash.log

import android.content.Context
import com.github.lucky.clash.core.model.LogMessage
import com.github.lucky.clash.design.model.LogFile
import com.github.lucky.clash.util.logsDir
import java.io.BufferedReader
import java.io.FileReader
import java.util.*

class LogcatReader(context: Context, file: LogFile) : AutoCloseable {
    private val reader = BufferedReader(FileReader(context.logsDir.resolve(file.fileName)))

    override fun close() {
        reader.close()
    }

    fun readAll(): List<LogMessage> {
        var lastTime = Date(0)
        return reader.lineSequence()
            .map { it.trim() }
            .filter { !it.startsWith("#") }
            .map { line -> line to line.split(":", limit = 3) }
            .map { (line, parts) ->
                // Parse the timestamp once; a line without all three fields
                // (or with an unknown level) is a plain message, not a crash.
                // The else branch reuses the trimmed line itself instead of
                // splitting it apart and joining it back together.
                val firstAsLong = parts.getOrNull(0)?.toLongOrNull()
                val time = firstAsLong?.let { Date(it) } ?: lastTime
                val logMessage = if (firstAsLong != null && parts.size >= 3) {
                    LogMessage(
                        time = time,
                        level = runCatching { LogMessage.Level.valueOf(parts[1]) }
                            .getOrDefault(LogMessage.Level.Warning),
                        message = parts[2]
                    )
                } else {
                    LogMessage(
                        time = time,
                        level = LogMessage.Level.Warning, // or any default level
                        message = line
                    )
                }
                lastTime = time
                logMessage
            }
            .toList()
    }
}