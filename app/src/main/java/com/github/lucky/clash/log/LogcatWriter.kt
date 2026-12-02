package com.github.lucky.clash.log

import android.content.Context
import com.github.lucky.clash.core.model.LogMessage
import com.github.lucky.clash.design.model.LogFile
import com.github.lucky.clash.util.logsDir
import java.io.BufferedWriter
import java.io.FileWriter

class LogcatWriter(context: Context) : AutoCloseable {
    private val file = LogFile.generate()
    private val writer = BufferedWriter(FileWriter(context.logsDir.resolve(file.fileName)))

    override fun close() {
        writer.close()
    }

    fun appendMessage(message: LogMessage) {
        // Same output as "%d:%s:%s", without paying for String.format's
        // format-string parsing on every log line.
        writer.appendLine("${message.time.time}:${message.level.name}:${message.message}")
    }
}