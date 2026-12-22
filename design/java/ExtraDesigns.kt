package lucky.design

import android.content.Context
import android.widget.TextView

class SimpleToolDesign(context: Context) : ToolPageDesign<Unit>(context) {
    fun title(text: String) = sectionTitle(text)
    fun row(label: String): TextView = infoRow(label)
    fun text(): TextView = bodyText()
    fun button(text: String, onClick: () -> Unit) = actionButton(text, onClick)
}
