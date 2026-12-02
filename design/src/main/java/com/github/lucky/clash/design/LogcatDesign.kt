package com.github.lucky.clash.design

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.view.View
import androidx.core.content.getSystemService
import androidx.recyclerview.widget.LinearLayoutManager
import com.github.lucky.clash.core.model.LogMessage
import com.github.lucky.clash.design.adapter.LogMessageAdapter
import com.github.lucky.clash.design.databinding.DesignLogcatBinding
import com.github.lucky.clash.design.ui.ToastDuration
import com.github.lucky.clash.design.util.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class LogcatDesign(
    context: Context,
    private val streaming: Boolean,
) : Design<LogcatDesign.Request>(context) {
    enum class Request {
        Close, Delete, Export
    }

    private val binding = DesignLogcatBinding
        .inflate(context.layoutInflater, context.root, false)
    private val adapter = LogMessageAdapter(context) {
        launch {
            val data = ClipData.newPlainText("log_message", it.message)

            context.getSystemService<ClipboardManager>()?.setPrimaryClip(data)

            showToast(R.string.copied, ToastDuration.Short)
        }
    }

    suspend fun patchMessages(messages: List<LogMessage>, removed: Int, appended: Int) {
        withContext(Dispatchers.Main) {
            // The old code notified the insertion first, starting at the NEW
            // size (past the last item), and never clamped the counts — for a
            // full snapshot `appended` can exceed the list size. Removals
            // come from the start of the old list, insertions land at the
            // end of the new one: newSize - appended.
            val removedCount = removed.coerceIn(0, adapter.messages.size)
            val insertedCount = appended.coerceIn(0, messages.size)
            val insertedStart = (messages.size - insertedCount).coerceAtLeast(0)

            adapter.messages = messages

            if (removedCount > 0) {
                adapter.notifyItemRangeRemoved(0, removedCount)
            }
            if (insertedCount > 0) {
                adapter.notifyItemRangeInserted(insertedStart, insertedCount)
            }

            if (streaming && binding.recyclerList.isTop) {
                binding.recyclerList.scrollToPosition(messages.size - 1)
            }
        }
    }

    override val root: View
        get() = binding.root

    init {
        binding.self = this
        binding.streaming = streaming

        binding.activityBarLayout.applyFrom(context)

        binding.recyclerList.bindAppBarElevation(binding.activityBarLayout)

        binding.recyclerList.layoutManager = LinearLayoutManager(context).apply {
            if (streaming) {
                reverseLayout = true
                stackFromEnd = true
            }
        }
        binding.recyclerList.adapter = adapter
    }
}