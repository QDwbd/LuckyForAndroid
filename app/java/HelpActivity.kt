package lucky

import android.content.Intent
import lucky.design.HelpDesign
import kotlinx.coroutines.isActive

class HelpActivity : BaseActivity<HelpDesign>() {
    override suspend fun main() {
        val design = HelpDesign(this) {
            runCatching { startActivity(Intent(Intent.ACTION_VIEW).setData(it)) }
        }

        setContentDesign(design)

        while (isActive) {
            events.receive()
        }
    }
}