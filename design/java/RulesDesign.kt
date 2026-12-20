package lucky.design

import android.content.Context
import android.graphics.Typeface
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.button.MaterialButton
import lucky.core.model.RuleItem
import lucky.design.util.dp
import lucky.design.util.secondaryTextColor

class RulesDesign(context: Context) : ToolPageDesign<RulesDesign.Request>(context) {
    sealed class Request {
        data class Search(val keyword: String) : Request()
        object LoadMore : Request()
    }

    private val searchInput: EditText
    private val totalText: TextView
    private val list: LinearLayout
    private val loadMoreButton: MaterialButton

    init {
        searchInput = input(context.getString(R.string.rules_search_hint))

        val row = horizontalRow()
        row.addView(MaterialButton(context).apply {
            text = context.getString(R.string.rules_search_button)
            setOnClickListener {
                requests.trySend(Request.Search(searchInput.text.toString().trim()))
            }
        })

        totalText = bodyText()

        list = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            column.addView(this)
        }

        loadMoreButton = actionButton(context.getString(R.string.rules_load_more)) {
            requests.trySend(Request.LoadMore)
        }
        loadMoreButton.visibility = View.GONE
    }

    fun setMessage(message: String) {
        totalText.text = message
        list.removeAllViews()
        loadMoreButton.visibility = View.GONE
    }

    /**
     * append=false 时清空重排；startIndex 为本页第一条的序号（0 起）。
     */
    fun setRules(
        items: List<RuleItem>,
        total: Int,
        append: Boolean,
        startIndex: Int,
        hasMore: Boolean,
    ) {
        totalText.text = context.getString(R.string.rules_total, total)
        if (!append) {
            list.removeAllViews()
        }
        items.forEachIndexed { index, item ->
            list.addView(ruleRow(startIndex + index + 1, item))
        }
        loadMoreButton.visibility = if (hasMore) View.VISIBLE else View.GONE
    }

    private fun ruleRow(number: Int, item: RuleItem): View {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(12), 0, 0)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        row.addView(TextView(context).apply {
            text = "$number. ${item.type}"
            textSize = 14f
            setTypeface(typeface, Typeface.BOLD)
        })
        if (item.payload.isNotEmpty()) {
            row.addView(TextView(context).apply {
                text = item.payload
                textSize = 15f
                setPadding(0, dp(2), 0, 0)
                setTextIsSelectable(true)
            })
        }
        row.addView(TextView(context).apply {
            text = "→ ${item.proxy}"
            textSize = 14f
            setTextColor(secondaryTextColor())
            setPadding(0, dp(2), 0, 0)
        })
        return row
    }
}
