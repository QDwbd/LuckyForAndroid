package lucky.design

import android.content.Context
import android.graphics.Typeface
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import lucky.core.model.ConnectionInfo
import lucky.design.databinding.DesignConnectionsBinding
import lucky.design.util.applyFrom
import lucky.design.util.dp
import lucky.design.util.layoutInflater
import lucky.design.util.resolveThemedColor
import lucky.design.util.root
import lucky.design.util.secondaryTextColor
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 连接列表页：每秒由 ConnectionsActivity 喂一次数据。
 * 行集合（id+active）不变时只更新文字，不重建，避免闪烁和滚动跳动。
 */
class ConnectionsDesign(context: Context, title: String) :
    Design<ConnectionsDesign.Request>(context) {

    sealed class Request {
        data class CloseConnection(val id: String) : Request()
        data class OpenDetail(val info: ConnectionInfo) : Request()
    }

    private class RowHolder(
        val traffic: TextView,
        val meta: TextView
    )

    private val binding = DesignConnectionsBinding
        .inflate(context.layoutInflater, context.root, false)

    override val root: View
        get() = binding.root

    private var signature: List<Pair<String, Boolean>> = emptyList()
    private var holders: List<RowHolder> = emptyList()

    private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.US)

    suspend fun setConnections(connections: List<ConnectionInfo>, emptyText: String?) {
        withContext(Dispatchers.Main) {
            binding.connectionCount.text =
                context.getString(R.string.connections_count, connections.size)
            if (connections.isEmpty()) {
                binding.connectionEmpty.text =
                    emptyText ?: context.getString(R.string.connections_empty)
                binding.connectionEmpty.visibility = View.VISIBLE
                binding.connectionScroll.visibility = View.GONE
                signature = emptyList()
                holders = emptyList()
                binding.connectionContainer.removeAllViews()
                return@withContext
            }
            binding.connectionEmpty.visibility = View.GONE
            binding.connectionScroll.visibility = View.VISIBLE

            val newSignature = connections.map { it.id to it.active }
            if (newSignature != signature) {
                signature = newSignature
                val container = binding.connectionContainer
                container.removeAllViews()
                holders = connections.map { info ->
                    val (row, holder) = createRow(info)
                    container.addView(row)
                    holder
                }
            }
            connections.forEachIndexed { index, info ->
                val holder = holders.getOrNull(index) ?: return@forEachIndexed
                holder.traffic.text = "↑ ${MainDesign.formatBytes(info.upload)}" +
                    "   ↓ ${MainDesign.formatBytes(info.download)}"
                holder.meta.text = metaText(info)
            }
        }
    }

    private fun metaText(info: ConnectionInfo): String {
        val parts = mutableListOf<String>()
        if (info.start > 0) {
            parts.add(timeFormat.format(Date(info.start)))
            val seconds = ((System.currentTimeMillis() - info.start) / 1000)
                .coerceAtLeast(0)
            val duration = if (seconds >= 3600) {
                String.format(
                    Locale.US, "%d:%02d:%02d",
                    seconds / 3600, seconds % 3600 / 60, seconds % 60
                )
            } else {
                String.format(Locale.US, "%d:%02d", seconds / 60, seconds % 60)
            }
            parts.add(context.getString(R.string.connections_duration, duration))
        }
        if (info.network.isNotEmpty()) parts.add(info.network)
        if (info.type.isNotEmpty()) parts.add(info.type)
        if (info.process.isNotEmpty()) parts.add(info.process)
        return parts.joinToString("  •  ")
    }

    private fun createRow(info: ConnectionInfo): Pair<View, RowHolder> {
        val card = MaterialCardView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(12) }
            radius = dp(16).toFloat()
            cardElevation = 0f
            strokeWidth = dp(1)
            setCardBackgroundColor(
                context.resolveThemedColor(com.google.android.material.R.attr.colorSurface)
            )
            setStrokeColor(context.resolveThemedColor(R.attr.colorGlassBorder))
            // 整行点击进详情；行内关闭按钮自己消费点击，不冲突
            isClickable = true
            isFocusable = true
            setOnClickListener {
                requests.trySend(Request.OpenDetail(info))
            }
        }
        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }

        // 第一行：主机名 + 活跃/已关闭 + 关闭按钮
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val title = TextView(context).apply {
            text = info.host.ifEmpty { info.destination }.ifEmpty { "-" }
            textSize = 16f
            setTypeface(typeface, Typeface.BOLD)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
            )
        }
        val badge = TextView(context).apply {
            text = context.getString(
                if (info.active) R.string.connections_active
                else R.string.connections_closed
            )
            textSize = 13f
            setTextColor(
                if (info.active) 0xFF4CAF50.toInt() else secondaryTextColor()
            )
            setPadding(dp(8), 0, 0, 0)
        }
        header.addView(title)
        header.addView(badge)
        if (info.active) {
            val close = MaterialButton(
                context, null,
                com.google.android.material.R.attr.materialButtonOutlinedStyle
            ).apply {
                text = context.getString(R.string.connections_close)
                textSize = 13f
                minWidth = 0
                minimumWidth = 0
                insetTop = 0
                insetBottom = 0
                setPadding(dp(12), 0, dp(12), 0)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(36)
                ).apply { marginStart = dp(8) }
                setOnClickListener {
                    requests.trySend(Request.CloseConnection(info.id))
                }
            }
            header.addView(close)
        }
        column.addView(header)

        // 目标地址（源 -> 目标）
        val destination = when {
            info.source.isNotEmpty() && info.destination.isNotEmpty() ->
                "${info.source} → ${info.destination}"
            info.destination.isNotEmpty() -> info.destination
            else -> info.source
        }
        if (destination.isNotEmpty()) {
            column.addView(detailText(destination))
        }

        // 策略 + 规则（payload 非空显示 payload）
        val rule = info.rulePayload.ifEmpty { info.rule }
        val policyLine = listOf(info.policy, rule)
            .filter { it.isNotEmpty() }
            .joinToString("  •  ")
        if (policyLine.isNotEmpty()) {
            column.addView(detailText(policyLine))
        }
        if (info.chains.isNotEmpty()) {
            val chains = info.chains.joinToString(" → ")
            if (chains != info.policy) {
                column.addView(detailText(chains))
            }
        }

        val traffic = TextView(context).apply {
            textSize = 15f
            setPadding(0, dp(8), 0, 0)
        }
        column.addView(traffic)

        val meta = TextView(context).apply {
            textSize = 13f
            setTextColor(secondaryTextColor())
            setPadding(0, dp(4), 0, 0)
        }
        column.addView(meta)

        card.addView(column)
        return card to RowHolder(traffic, meta)
    }

    private fun detailText(text: String): TextView = TextView(context).apply {
        this.text = text
        textSize = 14f
        setTextColor(secondaryTextColor())
        setPadding(0, dp(4), 0, 0)
    }

    init {
        binding.self = this
        binding.activityBarLayout.applyFrom(context)
        binding.root.findViewById<TextView>(R.id.activity_bar_title_view)?.text = title
    }

}
