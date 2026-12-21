package lucky

import lucky.common.util.intent
import lucky.common.util.setUUID
import lucky.common.util.ticker
import lucky.design.ProfilesDesign
import lucky.design.ui.ToastDuration
import lucky.service.model.Profile
import lucky.util.withProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import java.util.*
import java.util.concurrent.TimeUnit
import lucky.design.R

class ProfilesActivity : BaseActivity<ProfilesDesign>() {
    override suspend fun main() {
        val design = ProfilesDesign(this)

        setContentDesign(design)

        val ticker = ticker(TimeUnit.MINUTES.toMillis(1))

        while (isActive) {
            select<Unit> {
                events.onReceive {
                    when (it) {
                        Event.ActivityStart, Event.ProfileChanged -> {
                            design.fetch()
                        }
                        else -> Unit
                    }
                }
                design.requests.onReceive {
                    when (it) {
                        ProfilesDesign.Request.Create ->
                            startActivity(NewProfileActivity::class.intent)
                        ProfilesDesign.Request.UpdateAll -> {
                            try {
                                val profiles = withProfile { queryAll() }
                                profiles.forEach { p ->
                                    if (!p.imported) return@forEach
                                    // 按当初的选择更新，不再询问
                                    if (p.type != Profile.Type.File)
                                        withProfile { update(p.uuid) }
                                    else if (subscriptionSource(p.uuid) != null)
                                        updateNodesOnlyProfile(p.uuid, p.name)
                                }
                            } finally {
                                withContext(Dispatchers.Main) {
                                    design.finishUpdateAll()
                                }
                            }
                        }
                        is ProfilesDesign.Request.Update -> {
                            val profile = it.profile
                            // 按当初的选择更新，不再询问
                            if (profile.type != Profile.Type.File) {
                                withProfile { update(profile.uuid) }
                            } else if (subscriptionSource(profile.uuid) != null) {
                                val ok = try {
                                    updateNodesOnlyProfile(profile.uuid, profile.name)
                                } catch (e: Exception) {
                                    false
                                }
                                design.showToast(
                                    if (ok) getString(
                                        R.string.toast_profile_updated_complete, profile.name
                                    ) else getString(R.string.node_import_failed),
                                    ToastDuration.Long
                                )
                                design.fetch()
                            }
                        }
                        is ProfilesDesign.Request.Delete -> {
                            clearSubscriptionSource(it.profile.uuid)
                            withProfile { delete(it.profile.uuid) }
                        }
                        is ProfilesDesign.Request.Edit ->
                            startActivity(PropertiesActivity::class.intent.setUUID(it.profile.uuid))
                        is ProfilesDesign.Request.Active -> {
                            withProfile {
                                if (it.profile.imported)
                                    setActive(it.profile)
                                else
                                    design.requestSave(it.profile)
                            }
                        }
                        is ProfilesDesign.Request.Duplicate -> {
                            val uuid = withProfile { clone(it.profile.uuid) }

                            startActivity(PropertiesActivity::class.intent.setUUID(uuid))
                        }
                    }
                }
                if (activityStarted) {
                    ticker.onReceive {
                        design.updateElapsed()
                    }
                }
            }
        }
    }

    private suspend fun ProfilesDesign.fetch() {
        withProfile {
            patchProfiles(queryAll())
        }
    }

    override fun onProfileUpdateCompleted(uuid: UUID?) {
        if(uuid == null)
            return;
        launch {
            var name: String? = null;
            withProfile {
                name = queryByUUID(uuid)?.name
            }
            design?.showToast(
                getString(R.string.toast_profile_updated_complete, name),
                ToastDuration.Long
            )
        }
    }
    override fun onProfileUpdateFailed(uuid: UUID?, reason: String?) {
        if(uuid == null)
            return;
        launch {
            var name: String? = null;
            withProfile {
                name = queryByUUID(uuid)?.name
            }
            design?.showToast(
                getString(R.string.toast_profile_updated_failed, name, reason),
                ToastDuration.Long
            ){
                setAction(R.string.edit) {
                    startActivity(PropertiesActivity::class.intent.setUUID(uuid))
                }
            }
        }
    }
}