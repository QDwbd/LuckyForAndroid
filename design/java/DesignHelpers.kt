package lucky.design.util

import android.graphics.drawable.Drawable
import android.util.TypedValue
import android.view.Menu
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import lucky.core.model.TunnelState
import lucky.design.Design
import lucky.design.R
import java.util.Locale
import kotlin.coroutines.resume

/** 各 Design 共用的小工具，原先在多个 Design 里逐字重复，合并于此。 */

fun Design<*>.dp(value: Int): Int =
    (value * context.resources.displayMetrics.density).toInt()

// textColorPrimary/Secondary 在主题里是 ColorStateList 资源，
// 直接 resolveThemedColor 拿到的是资源 id 不是颜色，文字会变透明看不见；
// 必须经 getColorStateList 取默认色
fun Design<*>.themedTextColor(attr: Int): Int {
    val resId = context.resolveThemedResourceId(attr)
    if (resId != 0) {
        ContextCompat.getColorStateList(context, resId)
            ?.let { return it.defaultColor }
    }
    return context.resolveThemedColor(attr)
}

fun Design<*>.secondaryTextColor(): Int =
    themedTextColor(android.R.attr.textColorSecondary)

fun Design<*>.rippleDrawable(borderless: Boolean = false): Drawable? {
    val attr = if (borderless) {
        android.R.attr.selectableItemBackgroundBorderless
    } else {
        android.R.attr.selectableItemBackground
    }
    val value = TypedValue()
    if (!context.theme.resolveAttribute(attr, value, true)) return null
    return if (value.resourceId != 0) {
        ContextCompat.getDrawable(context, value.resourceId)
    } else {
        null
    }
}

/** 策略名哈希选色，DIRECT/REJECT 固定色。 */
fun policyColor(name: String): Int {
    return when (name.uppercase(Locale.ROOT)) {
        "DIRECT" -> 0xFF2196F3.toInt()
        "REJECT", "REJECT-DROP" -> 0xFF9E9E9E.toInt()
        else -> POLICY_PALETTE[(name.hashCode() and Int.MAX_VALUE) % POLICY_PALETTE.size]
    }
}

private val POLICY_PALETTE = intArrayOf(
    0xFF4CAF50.toInt(), // green
    0xFFFF9800.toInt(), // orange
    0xFFE040FB.toInt(), // magenta
    0xFFF44336.toInt(), // red
    0xFF00BCD4.toInt(), // cyan
    0xFF3F51B5.toInt(), // indigo
    0xFF009688.toInt(), // teal
    0xFFFF5722.toInt(), // deep orange
    0xFF9C27B0.toInt(), // purple
    0xFF8BC34A.toInt()  // light green
)

suspend fun Design<*>.showModeSwitchTips() {
    withContext(Dispatchers.Main) {
        Toast.makeText(context, R.string.mode_switch_tips, Toast.LENGTH_LONG).show()
    }
}

/** 重置覆盖设置确认框，确认返回 true，取消/关闭/协程取消返回 false。 */
suspend fun Design<*>.requestResetConfirm(): Boolean {
    return suspendCancellableCoroutine { ctx ->
        val dialog = MaterialAlertDialogBuilder(context)
            .setTitle(R.string.reset_override_settings)
            .setMessage(R.string.reset_override_settings_message)
            .setPositiveButton(R.string.ok) { _, _ -> ctx.resume(true) }
            .setNegativeButton(R.string.cancel) { _, _ -> }
            .show()

        dialog.setOnDismissListener {
            if (!ctx.isCompleted)
                ctx.resume(false)
        }

        ctx.invokeOnCancellation {
            dialog.dismiss()
        }
    }
}

/**
 * 模式菜单项点击：是模式项时以所选 Mode 回调（dont_modify 为 null）并返回 true，
 * 不是模式项返回 false。点击翻转 isChecked 由调用方处理，两处行为不同不在此合并。
 */
inline fun handleModeMenuItem(
    itemId: Int,
    block: (TunnelState.Mode?) -> Unit
): Boolean {
    val mode = when (itemId) {
        R.id.dont_modify -> null
        R.id.direct_mode -> TunnelState.Mode.Direct
        R.id.global_mode -> TunnelState.Mode.Global
        R.id.rule_mode -> TunnelState.Mode.Rule
        else -> return false
    }

    block(mode)

    return true
}

/** 按 Mode 勾选模式菜单四项，Script/Unknown 时全不勾。 */
fun Menu.checkModeItem(mode: TunnelState.Mode?) {
    findItem(R.id.dont_modify).isChecked = mode == null
    findItem(R.id.direct_mode).isChecked = mode == TunnelState.Mode.Direct
    findItem(R.id.global_mode).isChecked = mode == TunnelState.Mode.Global
    findItem(R.id.rule_mode).isChecked = mode == TunnelState.Mode.Rule
}
