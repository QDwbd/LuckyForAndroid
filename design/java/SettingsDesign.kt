package lucky.design

import android.content.Context
import android.view.View
import lucky.design.databinding.DesignSettingsBinding
import lucky.design.util.layoutInflater
import lucky.design.util.root

class SettingsDesign(
    context: Context,
) : Design<SettingsDesign.Request>(context) {
    enum class Request {
        StartApp, StartNetwork, StartOverride, StartKernelFeature,
    }

    private val binding = DesignSettingsBinding
        .inflate(context.layoutInflater, context.root, false)

    override val root: View
        get() = binding.root

    init {
        binding.self = this
    }

    fun request(request: Request) {
        requests.trySend(request)
    }
}
