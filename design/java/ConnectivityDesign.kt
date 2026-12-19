package lucky.design

import android.content.Context
import android.view.View
import android.widget.EditText
import android.widget.TextView
import com.google.android.material.button.MaterialButton
import lucky.design.util.secondaryTextColor

class ConnectivityDesign(context: Context) :
    ToolPageDesign<ConnectivityDesign.Request>(context) {
    sealed class Request {
        data class Test(val target: String) : Request()
    }

    private val targetInput: EditText
    private val testButton: MaterialButton
    private val resultText: TextView

    init {
        val tips = bodyText()
        tips.text = context.getString(R.string.connectivity_tips)
        tips.setTextColor(secondaryTextColor())

        targetInput = input(context.getString(R.string.connectivity_hint), uri = true)

        testButton = actionButton(context.getString(R.string.connectivity_button)) {
            requests.trySend(Request.Test(targetInput.text.toString().trim()))
        }

        resultText = bodyText()
        resultText.visibility = View.GONE
    }

    fun setTesting() {
        testButton.isEnabled = false
        resultText.visibility = View.VISIBLE
        resultText.text = context.getString(R.string.connectivity_testing)
    }

    fun setResult(text: String) {
        testButton.isEnabled = true
        resultText.visibility = View.VISIBLE
        resultText.text = text
    }
}
