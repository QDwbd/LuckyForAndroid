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

fun Design<*>.dp(value: Int): Int =
    (value * context.resources.displayMetrics.density).toInt()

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

fun policyColor(name: String): Int {
    return when (name.uppercase(Locale.ROOT)) {
        "DIRECT" -> 0xFF2196F3.toInt()
        "REJECT", "REJECT-DROP" -> 0xFF9E9E9E.toInt()
        else -> POLICY_PALETTE[(name.hashCode() and Int.MAX_VALUE) % POLICY_PALETTE.size]
    }
}

private val POLICY_PALETTE = intArrayOf(
    0xFF4CAF50.toInt(),
    0xFFFF9800.toInt(),
    0xFFE040FB.toInt(),
    0xFFF44336.toInt(),
    0xFF00BCD4.toInt(),
    0xFF3F51B5.toInt(),
    0xFF009688.toInt(),
    0xFFFF5722.toInt(),
    0xFF9C27B0.toInt(),
    0xFF8BC34A.toInt()
)

suspend fun Design<*>.showModeSwitchTips() {
    withContext(Dispatchers.Main) {
        Toast.makeText(context, R.string.mode_switch_tips, Toast.LENGTH_LONG).show()
    }
}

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

fun Menu.checkModeItem(mode: TunnelState.Mode?) {
    findItem(R.id.dont_modify).isChecked = mode == null
    findItem(R.id.direct_mode).isChecked = mode == TunnelState.Mode.Direct
    findItem(R.id.global_mode).isChecked = mode == TunnelState.Mode.Global
    findItem(R.id.rule_mode).isChecked = mode == TunnelState.Mode.Rule
}
