package com.github.lucky.clash.design.component

import android.content.Context
import android.graphics.Color
import com.github.lucky.clash.design.R
import com.github.lucky.clash.design.util.getPixels
import com.github.lucky.clash.design.util.resolveThemedColor
import com.github.lucky.clash.design.util.resolveThemedResourceId

class ProxyViewConfig(val context: Context, proxyLine: Int) {
    // Dimension getters used to call Resources on every access, including
    // per-frame in ProxyView.onDraw. Cache them and recompute only when
    // proxyLine changes (ProxyDesign mutates it from the menu callback).
    var proxyLine: Int = proxyLine
        set(value) {
            if (field == value) return
            field = value
            updateDimensions()
        }

    var contentPadding: Float = 0f
        private set
    var textMargin: Float = 0f
        private set
    var textSize: Float = 0f
        private set

    private fun updateDimensions() {
        contentPadding =
            if (proxyLine == 2) context.getPixels(R.dimen.proxy_content_padding).toFloat()
            else context.getPixels(R.dimen.proxy_content_padding_grid3).toFloat()
        textMargin =
            if (proxyLine == 2) context.getPixels(R.dimen.proxy_text_margin).toFloat()
            else context.getPixels(R.dimen.proxy_text_margin_grid3).toFloat()
        textSize =
            if (proxyLine == 2) context.getPixels(R.dimen.proxy_text_size).toFloat()
            else context.getPixels(R.dimen.proxy_text_size_grid3).toFloat()
    }

    init {
        updateDimensions()
    }

    private val colorSurface = context.resolveThemedColor(com.google.android.material.R.attr.colorSurface)

    val clickableBackground =
        context.resolveThemedResourceId(android.R.attr.selectableItemBackground)

    val selectedControl = context.resolveThemedColor(com.google.android.material.R.attr.colorOnPrimary)
    val selectedBackground = context.resolveThemedColor(com.google.android.material.R.attr.colorPrimary)

    val unselectedControl = context.resolveThemedColor(com.google.android.material.R.attr.colorOnSurface)
    val unselectedBackground: Int
        get() = if (proxyLine==1) Color.TRANSPARENT else colorSurface

    val layoutPadding = context.getPixels(R.dimen.proxy_layout_padding).toFloat()

    val shadow = Color.argb(
        0x15,
        Color.red(Color.DKGRAY),
        Color.green(Color.DKGRAY),
        Color.blue(Color.DKGRAY),
    )

    val cardRadius = context.getPixels(R.dimen.proxy_card_radius).toFloat()
    var cardOffset = context.getPixels(R.dimen.proxy_card_offset).toFloat()
}