package lucky.design

import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import com.google.android.material.button.MaterialButton
import lucky.design.util.dp

class DnsQueryDesign(context: Context) : ToolPageDesign<DnsQueryDesign.Request>(context) {
    sealed class Request {
        data class Query(val domain: String, val type: String) : Request()
    }

    private val domainInput: EditText
    private val typeSpinner: Spinner
    private val queryButton: MaterialButton
    private val statusText: TextView
    private val results: LinearLayout

    init {
        domainInput = input(context.getString(R.string.dns_domain_hint), uri = true)

        val row = horizontalRow()
        typeSpinner = Spinner(context).apply {
            adapter = ArrayAdapter(
                context,
                android.R.layout.simple_spinner_item,
                TYPES
            ).apply {
                setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        row.addView(typeSpinner)

        queryButton = MaterialButton(context).apply {
            text = context.getString(R.string.dns_query_button)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = dp(12) }
            setOnClickListener {
                requests.trySend(
                    Request.Query(
                        domainInput.text.toString().trim(),
                        TYPES[typeSpinner.selectedItemPosition]
                    )
                )
            }
        }
        row.addView(queryButton)

        statusText = bodyText()
        statusText.visibility = View.GONE

        results = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            column.addView(this)
        }
    }

    fun setQuerying() {
        queryButton.isEnabled = false
        statusText.visibility = View.VISIBLE
        statusText.text = context.getString(R.string.dns_querying)
        results.removeAllViews()
    }

    /** lines 为已格式化的应答行；message 非空时作为状态/错误文案显示。 */
    fun setResult(message: String?, lines: List<String>) {
        queryButton.isEnabled = true
        if (message.isNullOrEmpty()) {
            statusText.visibility = View.GONE
        } else {
            statusText.visibility = View.VISIBLE
            statusText.text = message
        }
        results.removeAllViews()
        lines.forEach { line ->
            results.addView(TextView(context).apply {
                text = line
                textSize = 15f
                setPadding(0, dp(10), 0, 0)
                setTextIsSelectable(true)
            })
        }
    }

    companion object {
        val TYPES = listOf("A", "AAAA", "CNAME", "TXT", "MX", "NS")
    }
}
