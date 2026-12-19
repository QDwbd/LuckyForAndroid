package lucky.design

import android.content.Context
import android.view.View
import android.widget.TextView

/** 通用工具页：标题由 Activity 的 label 决定，内容行由 Activity 填充。 */
class SimpleToolDesign(context: Context) : ToolPageDesign<Unit>(context) {
    fun title(text: String) = sectionTitle(text)
    fun row(label: String): TextView = infoRow(label)
    fun text(): TextView = bodyText()
    fun button(text: String, onClick: () -> Unit) = actionButton(text, onClick)
    fun field(hint: String) = input(hint)
}
