package lucky.design

import android.content.Context
import android.graphics.Typeface
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.button.MaterialButton
import lucky.design.databinding.DesignSettingsCommonBinding
import lucky.design.util.applyFrom
import lucky.design.util.bindAppBarElevation
import lucky.design.util.dp
import lucky.design.util.layoutInflater
import lucky.design.util.resolveThemedColor
import lucky.design.util.root
import lucky.design.util.secondaryTextColor

/**
 * 工具页子页面共用骨架：复用设置页的滚动容器 + 标题栏，
 * 内容程序化排布。setter 均在主线程调用（Activity 的 main 协程）。
 */
abstract class ToolPageDesign<R>(context: Context) : Design<R>(context) {
    private val binding = DesignSettingsCommonBinding
        .inflate(context.layoutInflater, context.root, false)

    override val root: View
        get() = binding.root

    protected val column = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(20), dp(8), dp(20), dp(32))
        layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
    }

    init {
        binding.surface = surface
        binding.activityBarLayout.applyFrom(context)
        binding.scrollRoot.bindAppBarElevation(binding.activityBarLayout)
        binding.content.addView(column)
    }

    protected fun sectionTitle(text: String): TextView = TextView(context).apply {
        this.text = text
        textSize = 15f
        setTypeface(typeface, Typeface.BOLD)
        setPadding(0, dp(20), 0, dp(4))
        column.addView(this)
    }

    /** 一行「标签 + 值」，返回值的 TextView 供后续更新。 */
    protected fun infoRow(label: String): TextView {
        val labelView = TextView(context).apply {
            text = label
            textSize = 13f
            setTextColor(secondaryTextColor())
            setPadding(0, dp(14), 0, 0)
        }
        val valueView = TextView(context).apply {
            textSize = 16f
            setPadding(0, dp(2), 0, 0)
            setTextIsSelectable(true)
        }
        column.addView(labelView)
        column.addView(valueView)
        return valueView
    }

    protected fun bodyText(): TextView = TextView(context).apply {
        textSize = 15f
        setPadding(0, dp(12), 0, 0)
        column.addView(this)
    }

    protected fun actionButton(text: String, onClick: () -> Unit): MaterialButton =
        MaterialButton(context).apply {
            this.text = text
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(16) }
            setOnClickListener { onClick() }
            column.addView(this)
        }

    protected fun input(hint: String, uri: Boolean = false): EditText =
        EditText(context).apply {
            this.hint = hint
            textSize = 16f
            maxLines = 1
            inputType = InputType.TYPE_CLASS_TEXT or
                (if (uri) InputType.TYPE_TEXT_VARIATION_URI
                else InputType.TYPE_TEXT_VARIATION_NORMAL)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
            column.addView(this)
        }

    protected fun horizontalRow(): LinearLayout = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        )
        column.addView(this)
    }
}
