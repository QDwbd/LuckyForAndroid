package lucky.design.util

import android.view.View
import androidx.databinding.BindingAdapter

@BindingAdapter("android:minHeight")
fun bindMinHeight(view: View, value: Float) {
    view.minimumHeight = value.toInt()
}

@BindingAdapter("android:layout_marginBottom")
fun bindLayoutMarginBottom(view: View, value: Int) {
    val params = view.layoutParams as? android.view.ViewGroup.MarginLayoutParams ?: return
    params.bottomMargin = value
    view.layoutParams = params
}
