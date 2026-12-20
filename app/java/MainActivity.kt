package lucky

import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.core.content.ContextCompat
import lucky.common.log.Log
import lucky.common.util.intent
import lucky.common.util.ticker
import lucky.design.MainDesign
import lucky.design.PolicyGroupsDesign
import lucky.design.SettingsDesign
import lucky.core.Mihomo
import lucky.core.model.DashboardStats
import lucky.core.model.ProxySort
import lucky.core.model.TunnelState
import lucky.design.util.showModeSwitchTips
import lucky.design.ui.ToastDuration
import lucky.design.util.showExceptionToast
import lucky.util.startLuckyService
import lucky.util.stopLuckyService
import lucky.util.withLucky
import lucky.util.withProfile
import lucky.core.bridge.*
import kotlinx.serialization.json.Json
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit
import lucky.design.R

class MainActivity : BaseActivity<MainDesign>() {
    private var togglePending = false
    private var lastDashboardAt = 0L

    override suspend fun main() {
        val design = MainDesign(this)
        // 策略/设置嵌入主界面做 Tab，底栏四格常驻，不再点进去再返回
        val policyDesign = PolicyGroupsDesign(this, null, embedded = true)
        val settingsDesign = SettingsDesign(this, embedded = true)
        design.attachTabContent(policyDesign.root, settingsDesign.root)
        design.onTabSelected = { tab ->
            if (tab == 1) launch { refreshPolicy(policyDesign) }
        }

        setContentDesign(design)

        try {
            design.fetch()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("Main fetch: $e", e)
            design.showExceptionToast(e)
        }

        val ticker = ticker(TimeUnit.SECONDS.toMillis(1))

        while (isActive) {
            try {
                select<Unit> {
                    events.onReceive {
                        when (it) {
                            Event.ActivityStart,
                            Event.ServiceRecreated,
                            Event.ProfileLoaded, Event.ProfileChanged,
                            Event.LuckyStop, Event.LuckyStart -> {
                                design.fetch()
                                if (design.currentTab == 1) {
                                    refreshPolicy(policyDesign)
                                }
                            }
                            else -> Unit
                        }
                    }
                    design.requests.onReceive {
                        when (it) {
                            is MainDesign.Request.ToggleStatus -> toggle(design)
                            is MainDesign.Request.OpenProxy ->
                                launch { changeMode(design, policyDesign) }
                            is MainDesign.Request.OpenProfiles ->
                                startActivity(ProfilesActivity::class.intent)
                            is MainDesign.Request.OpenProviders ->
                                startActivity(ProvidersActivity::class.intent)
                            is MainDesign.Request.OpenLogs -> {
                                if (LogcatService.running) {
                                    startActivity(LogcatActivity::class.intent)
                                } else {
                                    startActivity(LogsActivity::class.intent)
                                }
                            }
                            is MainDesign.Request.OpenHelp ->
                                startActivity(HelpActivity::class.intent)
                            is MainDesign.Request.OpenAbout ->
                                design.showAbout(queryAppVersionName())
                            is MainDesign.Request.OpenNewProfile ->
                                startActivity(NewProfileActivity::class.intent)
                            is MainDesign.Request.OpenNetworkInfo ->
                                startActivity(NetworkInfoActivity::class.intent)
                            is MainDesign.Request.OpenDnsQuery ->
                                startActivity(DnsQueryActivity::class.intent)
                            is MainDesign.Request.OpenRules ->
                                startActivity(RulesActivity::class.intent)
                            is MainDesign.Request.OpenKernelStatus ->
                                startActivity(KernelStatusActivity::class.intent)
                            is MainDesign.Request.OpenConnectivity ->
                                startActivity(ConnectivityActivity::class.intent)
                            is MainDesign.Request.OpenStorage ->
                                startActivity(StorageActivity::class.intent)
                            is MainDesign.Request.OpenLocalProxy ->
                                startActivity(LocalProxyActivity::class.intent)
                            is MainDesign.Request.CloseAllConnections ->
                                launch { closeAllConnections(design) }
                            is MainDesign.Request.FlushDnsCache ->
                                launch { flushDnsCache(design) }
                            is MainDesign.Request.UpdateGeo ->
                                launch { updateGeo(design) }
                            is MainDesign.Request.OpenConnections ->
                                startActivity(
                                    ConnectionsActivity::class.intent
                                        .putExtra(
                                            ConnectionsActivity.EXTRA_TITLE, it.title
                                        )
                                        .putExtra(
                                            ConnectionsActivity.EXTRA_MODE, it.mode
                                        )
                                        .putExtra(
                                            ConnectionsActivity.EXTRA_FILTER, it.filter
                                        )
                                        .apply {
                                            if (it.filterPolicy != null) {
                                                putExtra(
                                                    ConnectionsActivity.EXTRA_FILTER_POLICY,
                                                    it.filterPolicy
                                                )
                                            }
                                        }
                                )
                        }
                    }
                    policyDesign.requests.onReceive {
                        when (it) {
                            is PolicyGroupsDesign.Request.OpenGroup ->
                                startActivity(
                                    ProxyActivity::class.intent
                                        .putExtra(ProxyActivity.EXTRA_GROUP, it.name)
                                )
                            PolicyGroupsDesign.Request.OpenProfiles ->
                                startActivity(ProfilesActivity::class.intent)
                            is PolicyGroupsDesign.Request.PatchMode ->
                                patchMode(it.mode, design, policyDesign)
                        }
                    }
                    settingsDesign.requests.onReceive {
                        when (it) {
                            SettingsDesign.Request.StartApp ->
                                startActivity(AppSettingsActivity::class.intent)
                            SettingsDesign.Request.StartNetwork ->
                                startActivity(NetworkSettingsActivity::class.intent)
                            SettingsDesign.Request.StartOverride ->
                                startActivity(OverrideSettingsActivity::class.intent)
                            SettingsDesign.Request.StartKernelFeature ->
                                startActivity(KernelFeatureSettingsActivity::class.intent)
                        }
                    }
                    // 被其他页面盖住（未 started）时不每秒查询仪表盘
                    if (luckyRunning && activityStarted) {
                        ticker.onReceive {
                            design.fetchDashboard()
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // 单次事件/请求失败不杀主循环
                Log.w("Main loop: $e", e)
                design.showExceptionToast(e)
            }
        }
    }

    /** 工具页「代理模式」：直接弹模式选择改模式，不跳策略页。 */
    private suspend fun changeMode(design: MainDesign, policyDesign: PolicyGroupsDesign) {
        val current = withLucky {
            queryOverride(Mihomo.OverrideSlot.Session).mode
        }
        val choice = design.showModePicker(current) ?: return
        patchMode(choice.mode, design, policyDesign)
    }

    private suspend fun patchMode(
        mode: TunnelState.Mode?,
        design: MainDesign,
        policyDesign: PolicyGroupsDesign
    ) {
        design.showModeSwitchTips()

        withLucky {
            val o = queryOverride(Mihomo.OverrideSlot.Session)

            o.mode = mode

            patchOverride(Mihomo.OverrideSlot.Session, o)
        }

        design.fetch()
        if (design.currentTab == 1) {
            refreshPolicy(policyDesign)
        }
    }

    /** 策略 Tab 数据刷新，逻辑与原 PolicyActivity 一致。 */
    private suspend fun refreshPolicy(design: PolicyGroupsDesign) {
        try {
            val overrideMode = withLucky {
                queryOverride(Mihomo.OverrideSlot.Session).mode
            }
            design.setOverrideMode(overrideMode)

            if (!luckyRunning) {
                design.setEmpty(getString(R.string.policy_not_running), true)
                return
            }

            val mode = withLucky { queryTunnelState().mode }
            if (mode == TunnelState.Mode.Direct) {
                design.setEmpty(getString(R.string.policy_direct_tips), false)
                return
            }

            val names = withLucky { queryProxyGroupNames(false) }
            if (names.isEmpty()) {
                design.setEmpty(getString(R.string.policy_no_groups), true)
                return
            }

            val items = names.map { name ->
                val group = withLucky { queryProxyGroup(name, ProxySort.Default) }

                PolicyGroupsDesign.Item(
                    name = name,
                    type = group.type,
                    now = group.now,
                    icon = group.icon
                )
            }

            design.setGroups(items)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("Policy refresh: $e", e)
            design.setEmpty(getString(R.string.policy_no_groups), true)
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        // 不在分析页时返回键先回分析页，不直接退出
        val design = design
        if (design != null && design.currentTab != 0) {
            design.selectTab(0)
        } else {
            @Suppress("DEPRECATION")
            super.onBackPressed()
        }
    }

    private suspend fun closeAllConnections(design: MainDesign) {
        if (!luckyRunning) {
            design.showToast(R.string.tool_service_not_running, ToastDuration.Short)
            return
        }
        if (!design.confirm(
                getString(R.string.tool_close_all_connections),
                getString(R.string.tool_close_all_confirm)
            )
        ) return
        val count = withLucky { closeAllConnections() }
        design.showToast(
            getString(R.string.tool_close_all_done, count), ToastDuration.Short
        )
    }

    private suspend fun flushDnsCache(design: MainDesign) {
        if (!luckyRunning) {
            design.showToast(R.string.tool_service_not_running, ToastDuration.Short)
            return
        }
        if (!design.confirm(
                getString(R.string.tool_flush_dns_cache),
                getString(R.string.tool_flush_dns_confirm)
            )
        ) return
        withLucky { flushDnsCache() }
        design.showToast(R.string.tool_flush_dns_done, ToastDuration.Short)
    }

    private suspend fun updateGeo(design: MainDesign) {
        if (!luckyRunning) {
            design.showToast(R.string.tool_service_not_running, ToastDuration.Short)
            return
        }
        if (!design.confirm(
                getString(R.string.tool_update_geo),
                getString(R.string.tool_update_geo_confirm)
            )
        ) return
        design.showToast(R.string.tool_update_geo_running, ToastDuration.Short)
        try {
            withLucky { updateGeoDatabases() }
            design.showToast(R.string.tool_update_geo_done, ToastDuration.Short)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("UpdateGeo: $e", e)
            design.showExceptionToast(e)
        }
    }

    private fun toggle(design: MainDesign) {
        if (togglePending)
            return
        togglePending = true

        // 独立协程执行启停（含 VPN 授权等待），期间连点直接丢弃，
        // 不排队到授权完成后再反向切换
        launch {
            try {
                if (luckyRunning)
                    stopLuckyService()
                else
                    design.startLucky()

                delay(1000)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("Toggle: $e", e)
                design.showExceptionToast(e)
            } finally {
                togglePending = false
            }
        }
    }

    private suspend fun MainDesign.fetch() {
        setLuckyRunning(luckyRunning)

        val state = withLucky {
            queryTunnelState()
        }
        val providers = withLucky {
            queryProviders()
        }

        setMode(state.mode)
        setHasProviders(providers.isNotEmpty())

        withProfile {
            setProfileName(queryActive()?.name)
        }

        if (luckyRunning) {
            fetchDashboard()
        }
    }

    private suspend fun MainDesign.fetchDashboard() {
        // 事件触发的 fetch 与 ticker 可能同一秒重复采样，去重避免曲线被压缩
        val now = System.currentTimeMillis()
        if (now - lastDashboardAt < 800)
            return
        lastDashboardAt = now

        val stats = try {
            val json = withLucky {
                queryDashboard()
            }
            Json.decodeFromString(DashboardStats.serializer(), json)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // 查询/解析失败保留上一帧，不清零
            Log.w("Dashboard: $e", e)
            return
        }
        setDashboard(stats)
    }

    private suspend fun MainDesign.startLucky() {
        val active = withProfile { queryActive() }

        if (active == null || !active.imported) {
            showToast(R.string.no_profile_selected, ToastDuration.Long) {
                setAction(R.string.profiles) {
                    startActivity(ProfilesActivity::class.intent)
                }
            }

            return
        }

        val vpnRequest = startLuckyService()

        try {
            if (vpnRequest != null) {
                val result = startActivityForResult(
                    ActivityResultContracts.StartActivityForResult(),
                    vpnRequest
                )

                if (result.resultCode == RESULT_OK)
                    startLuckyService()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            design?.showToast(R.string.unable_to_start_vpn, ToastDuration.Long)
        }
    }

    private suspend fun queryAppVersionName(): String {
        return withContext(Dispatchers.IO) {
            packageManager.getPackageInfo(packageName, 0).versionName + "\n" + Bridge.nativeCoreVersion().replace("_", "-")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val requestPermissionLauncher =
                registerForActivityResult(RequestPermission()
                ) { isGranted: Boolean ->
                }
            // 只请求一次，用户拒绝后每次进主界面不再重复弹
            val prefs = getSharedPreferences("main", MODE_PRIVATE)
            if (!prefs.getBoolean(KEY_NOTIFICATION_REQUESTED, false) &&
                ContextCompat.checkSelfPermission(
                    this,
                    android.Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED) {
                prefs.edit().putBoolean(KEY_NOTIFICATION_REQUESTED, true).apply()
                requestPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    private companion object {
        const val KEY_NOTIFICATION_REQUESTED = "notification_permission_requested"
    }
}

val mainActivityAlias = "${MainActivity::class.java.name}Alias"
