package lucky

import android.net.Uri
import lucky.design.FileViewerDesign
import lucky.design.util.showExceptionToast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

class FileViewerActivity : BaseActivity<FileViewerDesign>() {
    override suspend fun main() {
        val uri = intent.data ?: return finish()

        val design = FileViewerDesign(this)

        setContentDesign(design)

        try {
            val content = withContext(Dispatchers.IO) { loadContent(uri) }

            design.patchContent(content)
        } catch (e: Exception) {
            design.showExceptionToast(e)

            return finish()
        }

        while (isActive) {
            events.receive()
        }
    }

    private fun loadContent(uri: Uri): String? {
        return contentResolver.openInputStream(uri)?.use { input ->
            input.bufferedReader().readText()
        }
    }
}
