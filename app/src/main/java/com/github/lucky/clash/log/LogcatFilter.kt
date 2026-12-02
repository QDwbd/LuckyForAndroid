package com.github.lucky.clash.log

import android.content.Context
import com.github.lucky.clash.core.model.LogMessage
import com.github.lucky.clash.design.util.format
import java.io.BufferedWriter
import java.io.Writer
import java.util.*

class LogcatFilter(output: Writer, private val context: Context) : BufferedWriter(output) {
    fun writeHeader(time: Date) {
        appendLine("# Capture on ${time.format(context)}")
    }

    fun writeMessage(message: LogMessage) {
        val time = message.time.format(context, includeDate = false)
        val level = message.level.name

        // Same output as "%12s %7s: %s" without String.format's per-line
        // Formatter allocation; %Ns never truncates, neither does padStart.
        appendLine("${time.padStart(12)} ${level.padStart(7)}: ${message.message}")
    }
}