package lucky

import android.content.Intent
import lucky.design.FeedbackDesign
import kotlinx.coroutines.isActive

class FeedbackActivity : BaseActivity<FeedbackDesign>() {
    override suspend fun main() {
        val design = FeedbackDesign(this) {
            runCatching { startActivity(Intent(Intent.ACTION_VIEW).setData(it)) }
        }

        setContentDesign(design)

        while (isActive) {
            events.receive()
        }
    }
}
