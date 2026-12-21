package lucky.design.model

import android.content.Context
import android.content.Intent
import android.graphics.drawable.Drawable
import lucky.common.compat.getDrawableCompat
import lucky.design.R

sealed class ProfileProvider {
    class File(private val context: Context) : ProfileProvider() {
        override val name: String
            get() = context.getString(R.string.file)
        override val summary: String
            get() = context.getString(R.string.import_from_file)
        override val icon: Drawable?
            get() = context.getDrawableCompat(R.drawable.ic_baseline_attach_file)
    }

    class Url(private val context: Context) : ProfileProvider() {
        override val name: String
            get() = context.getString(R.string.url)
        override val summary: String
            get() = context.getString(R.string.import_from_url)
        override val icon: Drawable?
            get() = context.getDrawableCompat(R.drawable.ic_baseline_cloud_download)
    }

    class Scan(private val context: Context) : ProfileProvider() {
        override val name: String
            get() = context.getString(R.string.scan_qr)
        override val summary: String
            get() = context.getString(R.string.import_from_scan)
        override val icon: Drawable?
            get() = context.getDrawableCompat(R.drawable.ic_baseline_qr_code_scanner)
    }

    class Clipboard(private val context: Context) : ProfileProvider() {
        override val name: String
            get() = context.getString(R.string.clipboard)
        override val summary: String
            get() = context.getString(R.string.import_from_clipboard_node)
        override val icon: Drawable?
            get() = context.getDrawableCompat(R.drawable.ic_baseline_content_copy)
    }

    class External(
        override val name: String,
        override val summary: String,
        override val icon: Drawable?,
        val intent: Intent,
    ) : ProfileProvider()

    abstract val name: String
    abstract val summary: String
    abstract val icon: Drawable?
}
