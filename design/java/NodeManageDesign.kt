package lucky.design

import android.content.Context
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import lucky.design.util.dp
import lucky.design.util.rippleDrawable
import lucky.design.util.secondaryTextColor

class NodeManageDesign(
    context: Context,
    title: String? = null,
) : ToolPageDesign<Unit>(context) {
    data class Item(val title: String, val subtitle: String)

    var onNodeClick: ((Int) -> Unit)? = null
    var onAddClick: (() -> Unit)? = null
    var onSecondaryClick: (() -> Unit)? = null

    init {
        sectionTitle(title ?: context.getString(R.string.tool_node_manage))
    }

    // Declared before message/list so it sits under the title, above the list.
    private val secondaryButton = actionButton("") { onSecondaryClick?.invoke() }
        .apply { visibility = android.view.View.GONE }

    fun showSecondaryButton(text: String) {
        secondaryButton.text = text
        secondaryButton.visibility = android.view.View.VISIBLE
    }

    // Also declared before message/list: title → secondary → add → list.
    private val addButton = actionButton("") { onAddClick?.invoke() }
        .apply { visibility = android.view.View.GONE }

    fun showAddButton(text: String) {
        addButton.text = text
        addButton.visibility = android.view.View.VISIBLE
    }

    private val message = bodyText()
    private val list = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        column.addView(this)
    }

    fun showMessage(text: String) {
        message.text = text
    }

    fun showNodes(items: List<Item>) {
        list.removeAllViews()
        items.forEachIndexed { index, item ->
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(4), dp(12), dp(4), dp(12))
                isClickable = true
                isFocusable = true
                background = rippleDrawable(borderless = false)
                setOnClickListener { onNodeClick?.invoke(index) }
            }
            row.addView(TextView(context).apply {
                text = item.title
                textSize = 16f
            })
            row.addView(TextView(context).apply {
                text = item.subtitle
                textSize = 13f
                setTextColor(secondaryTextColor())
                setPadding(0, dp(2), 0, 0)
            })
            list.addView(row)
        }
    }
}
