package lucky.design

import android.content.Context
import android.net.Uri
import android.view.View
import lucky.design.databinding.DesignSettingsCommonBinding
import lucky.design.preference.clickable
import lucky.design.preference.preferenceScreen
import lucky.design.preference.tips
import lucky.design.util.applyFrom
import lucky.design.util.bindAppBarElevation
import lucky.design.util.layoutInflater
import lucky.design.util.root

class FeedbackDesign(
    context: Context,
    openLink: (Uri) -> Unit,
) : Design<Unit>(context) {
    private val binding = DesignSettingsCommonBinding
        .inflate(context.layoutInflater, context.root, false)

    override val root: View
        get() = binding.root

    init {
        binding.surface = surface

        binding.activityBarLayout.applyFrom(context)

        binding.scrollRoot.bindAppBarElevation(binding.activityBarLayout)

        val screen = preferenceScreen(context) {
            tips(R.string.tips_feedback)

            clickable(
                title = R.string.feedback_telegram,
                summary = R.string.feedback_url
            ) {
                clicked {
                    openLink(Uri.parse(context.getString(R.string.feedback_url)))
                }
            }
        }

        binding.content.addView(screen.root)
    }
}
