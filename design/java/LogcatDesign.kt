package lucky.design

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Typeface
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.getSystemService
import androidx.recyclerview.widget.LinearLayoutManager
import lucky.core.model.LogMessage
import lucky.design.adapter.LogMessageAdapter
import lucky.design.databinding.DesignLogcatBinding
import lucky.design.ui.ToastDuration
import lucky.design.util.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class LogcatDesign(
    context: Context,
    private val streaming: Boolean,
) : Design<LogcatDesign.Request>(context) {
    enum class Request {
        Close, Delete, Export, Share, ExportFiltered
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

    // 全量日志 + 当前过滤条件；patchMessages 传全量，内部过滤后喂 adapter
    private var allMessages: List<LogMessage> = emptyList()
    private var keyword: String = ""
    private var level: LogMessage.Level? = null
    private val levelChips = mutableListOf<Pair<LogMessage.Level?, TextView>>()

    private val filtering: Boolean
        get() = keyword.isNotEmpty() || level != null

    /** 当前过滤结果（分享/导出用）。 */
    fun filteredMessages(): List<LogMessage> {
        val kw = keyword.trim()
        return allMessages.filter { msg ->
            (level == null || msg.level == level) &&
                (kw.isEmpty() || msg.message.contains(kw, ignoreCase = true))
        }
    }

    /** 布局里算过滤栏高度用（dp 转 px）。 */
    fun dpPx(value: Int): Int = dp(value)

    suspend fun patchMessages(messages: List<LogMessage>) {
        withContext(Dispatchers.Main) {
            allMessages = messages
            applyFilter(scrollToEnd = true)
        }
    }

    private fun applyFilter(scrollToEnd: Boolean) {
        val filtered = filteredMessages()
        adapter.messages = filtered
        adapter.notifyDataSetChanged()

        // 搜索/过滤时暂停自动滚底，避免看着看着被拽走
        if (scrollToEnd && streaming && !filtering &&
            filtered.isNotEmpty() && binding.recyclerList.isTop
        ) {
            binding.recyclerList.scrollToPosition(filtered.size - 1)
        }
    }

    private fun refreshChips() {
        levelChips.forEach { (chipLevel, chip) ->
            val selected = chipLevel == level
            chip.setTypeface(
                chip.typeface,
                if (selected) Typeface.BOLD else Typeface.NORMAL
            )
            chip.alpha = if (selected) 1.0f else 0.55f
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

        binding.logSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                keyword = s?.toString() ?: ""
                applyFilter(scrollToEnd = false)
            }
        })

        val levels = listOf(
            null to "全部",
            LogMessage.Level.Debug to "debug",
            LogMessage.Level.Info to "info",
            LogMessage.Level.Warning to "warning",
            LogMessage.Level.Error to "error",
        )
        levels.forEach { (chipLevel, label) ->
            val chip = TextView(context).apply {
                text = label
                textSize = 14f
                setPadding(dp(12), dp(6), dp(12), dp(6))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = dp(4) }
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    level = chipLevel
                    refreshChips()
                    applyFilter(scrollToEnd = false)
                }
            }
            levelChips.add(chipLevel to chip)
            binding.logLevelRow.addView(chip)
        }
        refreshChips()
    }
}
