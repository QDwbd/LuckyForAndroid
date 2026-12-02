package com.github.lucky.clash.design.adapter

import android.content.Context
import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.TextView
import com.github.lucky.clash.design.R
import com.github.lucky.clash.design.util.layoutInflater
import com.github.lucky.clash.design.util.resolveThemedColor

class PopupListAdapter(
    private val context: Context,
    private val texts: List<CharSequence>,
    private val selected: Int,
) : BaseAdapter() {
    private val colorPrimary = context.resolveThemedColor(com.google.android.material.R.attr.colorPrimary)
    private val colorOnPrimary = context.resolveThemedColor(com.google.android.material.R.attr.colorOnPrimary)
    private val colorControlNormal = context.resolveThemedColor(com.google.android.material.R.attr.colorControlNormal)
    // Selected-row background, computed once instead of per row per bind.
    private val selectedBackground = Color.argb(
        200,
        Color.red(colorPrimary),
        Color.green(colorPrimary),
        Color.blue(colorPrimary)
    )

    override fun getCount(): Int {
        return texts.size
    }

    override fun getItem(position: Int): Any {
        return texts[position]
    }

    override fun getItemId(position: Int): Long {
        return texts[position].hashCode().toLong()
    }

    override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
        val view = convertView ?: context.layoutInflater
            .inflate(android.R.layout.simple_list_item_1, parent, false)

        // Reused rows keep their TextView in the tag instead of looking it
        // up with findViewById on every bind.
        val text: TextView = view.tag as? TextView
            ?: view.findViewById<TextView>(android.R.id.text1).also { view.tag = it }

        text.text = texts[position]

        if (position == selected) {
            text.setBackgroundColor(selectedBackground)
            text.setTextColor(colorOnPrimary)
        } else {
            text.setBackgroundColor(Color.TRANSPARENT)
            text.setTextColor(colorControlNormal)
        }

        return view
    }
}