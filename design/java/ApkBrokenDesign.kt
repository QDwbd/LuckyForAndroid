package lucky.design

import android.content.Context
import android.view.View
import lucky.design.databinding.DesignSettingsCommonBinding
import lucky.design.preference.category
import lucky.design.preference.clickable
import lucky.design.preference.preferenceScreen
import lucky.design.preference.tips
import lucky.design.util.applyFrom
import lucky.design.util.bindAppBarElevation
import lucky.design.util.layoutInflater
import lucky.design.util.root

class ApkBrokenDesign(context: Context) : Design<ApkBrokenDesign.Request>(context) {
    data class Request(val url: String)

    private val binding = DesignSettingsCommonBinding
        .inflate(context.layoutInflater, context.root, false)

    override val root: View
        get() = binding.root

    init {
        binding.surface = surface

        binding.activityBarLayout.applyFrom(context)

        binding.scrollRoot.bindAppBarElevation(binding.activityBarLayout)

        val screen = preferenceScreen(context) {
            tips(R.string.application_broken_tips)

            category(R.string.reinstall)

            clickable(
                title = R.string.github_releases,
                summary = R.string.lucky_github_url
            ) {
                clicked {
                    requests.trySend(Request(context.getString(R.string.lucky_github_url)))
                }
            }
        }

        binding.content.addView(screen.root)
    }
}