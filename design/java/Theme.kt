package lucky.design.util

import android.content.Context
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import android.util.TypedValue
import androidx.annotation.AttrRes
import androidx.annotation.StyleRes
import lucky.common.compat.getDrawableCompat
import lucky.design.R
import lucky.design.model.ThemeColor
import lucky.design.store.UiStore

interface ClickableScope {
    fun focusable(defaultValue: Boolean): Boolean
    fun clickable(defaultValue: Boolean): Boolean
    fun background(): Drawable?
    fun foreground(): Drawable?
}

val Context.selectableItemBackground: Drawable?
    get() {
        return getDrawableCompat(resolveThemedResourceId(android.R.attr.selectableItemBackground))
    }

fun Context.resolveClickableAttrs(
    attributeSet: AttributeSet?,
    @AttrRes defaultAttrRes: Int = 0,
    @StyleRes defaultStyleRes: Int = 0,
    block: ClickableScope.() -> Unit,
) {
    theme.obtainStyledAttributes(
        attributeSet,
        R.styleable.Clickable,
        defaultAttrRes,
        defaultStyleRes
    ).apply {
        val impl = object : ClickableScope {
            override fun focusable(defaultValue: Boolean): Boolean {
                return getBoolean(R.styleable.Clickable_android_focusable, defaultValue)
            }

            override fun clickable(defaultValue: Boolean): Boolean {
                return getBoolean(R.styleable.Clickable_android_clickable, defaultValue)
            }

            override fun background(): Drawable? {
                return getDrawable(R.styleable.Clickable_android_background)
            }

            override fun foreground(): Drawable? {
                return getDrawable(R.styleable.Clickable_android_foreground)
            }

        }

        impl.apply(block)

        recycle()
    }
}

fun Context.resolveThemedColor(@AttrRes resId: Int): Int {
    return TypedValue().apply {
        theme.resolveAttribute(resId, this, true)
    }.data
}

fun Context.resolveThemedBoolean(@AttrRes resId: Int): Boolean {
    return TypedValue().apply {
        theme.resolveAttribute(resId, this, true)
    }.data != 0
}

fun Context.resolveThemedResourceId(@AttrRes resId: Int): Int {
    return TypedValue().apply {
        theme.resolveAttribute(resId, this, true)
    }.resourceId
}

/** 主题色预设 overlay：Default 只换 accent（colorSecondary），primary 保持现状。 */
fun themeOverlayRes(color: ThemeColor, night: Boolean): Int = when (color) {
    ThemeColor.Default -> if (night) R.style.ThemeOverlayDefaultDark else R.style.ThemeOverlayDefaultLight
    ThemeColor.Purple -> if (night) R.style.ThemeOverlayPurpleDark else R.style.ThemeOverlayPurpleLight
    ThemeColor.Blue -> if (night) R.style.ThemeOverlayBlueDark else R.style.ThemeOverlayBlueLight
    ThemeColor.Green -> if (night) R.style.ThemeOverlayGreenDark else R.style.ThemeOverlayGreenLight
    ThemeColor.Orange -> if (night) R.style.ThemeOverlayOrangeDark else R.style.ThemeOverlayOrangeLight
    ThemeColor.Pink -> if (night) R.style.ThemeOverlayPinkDark else R.style.ThemeOverlayPinkLight
    ThemeColor.Teal -> if (night) R.style.ThemeOverlayTealDark else R.style.ThemeOverlayTealLight
}

fun Context.applyThemeColorOverlay(night: Boolean) {
    theme.applyStyle(themeOverlayRes(UiStore(this).themeColor, night), true)
}

/** 弹窗用：overlay 打到 dialog 自己的 theme 上，预设读自 context。 */
fun android.content.res.Resources.Theme.applyThemeColorOverlay(context: Context, night: Boolean) {
    applyStyle(themeOverlayRes(UiStore(context).themeColor, night), true)
}
