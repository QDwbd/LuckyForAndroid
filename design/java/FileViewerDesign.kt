package lucky.design

import android.content.Context
import android.view.View
import lucky.design.databinding.DesignFileViewerBinding
import lucky.design.util.applyFrom
import lucky.design.util.layoutInflater
import lucky.design.util.root
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class FileViewerDesign(context: Context) : Design<Unit>(context) {
    private val binding = DesignFileViewerBinding
        .inflate(context.layoutInflater, context.root, false)

    override val root: View
        get() = binding.root

    suspend fun patchContent(content: String?) {
        withContext(Dispatchers.Main) {
            binding.textView.text = content ?: ""
        }
    }

    init {
        binding.self = this

        binding.activityBarLayout.applyFrom(context)
    }
}
