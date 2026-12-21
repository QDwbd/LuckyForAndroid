package lucky

import lucky.common.util.intent
import lucky.core.Mihomo
import lucky.core.model.Proxy
import android.app.AlertDialog
import lucky.design.ProxyDesign
import lucky.design.R
import lucky.design.ui.ToastDuration
import lucky.design.util.showModeSwitchTips
import lucky.design.model.ProxyState
import lucky.util.withLucky
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * 策略第二层：单个策略组的选节点页（EXTRA_GROUP 指定组名，标题即组名）。
 * 无 extra 时回第一层 PolicyActivity。
 */
class ProxyActivity : BaseActivity<ProxyDesign>() {
    companion object {
        const val EXTRA_GROUP = "group"
    }

    override suspend fun main() {
        val groupName = intent.getStringExtra(EXTRA_GROUP)

        if (groupName.isNullOrEmpty()) {
            startActivity(PolicyActivity::class.intent)

            finish()

            return
        }

        val mode = withLucky { queryOverride(Mihomo.OverrideSlot.Session).mode }

        // 全部组名只用来给嵌套组节点提供“当前节点”副标题（links），
        // 页面本身只有目标组一页、无页签栏
        var names = withLucky { queryProxyGroupNames(false) }
        if (groupName !in names)
            names = names + groupName

        val targetIndex = names.indexOf(groupName)
        val states = List(names.size) { ProxyState("?") }
        val unorderedStates = names.indices.map { names[it] to states[it] }.toMap()
        val reloadLock = Semaphore(10)
        var reloadGeneration = 0

        uiStore.proxyLastGroup = groupName

        val design = ProxyDesign(
            this,
            mode,
            listOf(groupName),
            uiStore,
            title = groupName
        )

        setContentDesign(design)

        design.requests.send(ProxyDesign.Request.ReloadAll)

        while (isActive) {
            select<Unit> {
                events.onReceive {
                    when (it) {
                        Event.ProfileLoaded -> {
                            val newNames = withLucky {
                                queryProxyGroupNames(false)
                            }

                            if (groupName !in newNames) {
                                // 配置换了且该组已不存在，退回第一层列表
                                finish()
                            } else {
                                design.requests.trySend(
                                    ProxyDesign.Request.ReloadAll
                                )
                            }
                        }
                        else -> Unit
                    }
                }
                design.requests.onReceive {
                    when (it) {
                        ProxyDesign.Request.ReloadAll -> {
                            design.requests.trySend(ProxyDesign.Request.Reload(0))

                            // 刷新嵌套组的当前节点副标题
                            names.indices.forEach { idx ->
                                if (idx == targetIndex)
                                    return@forEach

                                launch {
                                    val group = reloadLock.withPermit {
                                        withLucky {
                                            queryProxyGroup(
                                                names[idx],
                                                uiStore.proxySort
                                            )
                                        }
                                    }

                                    states[idx].now = group.now

                                    design.requestRedrawVisible()
                                }
                            }
                        }
                        is ProxyDesign.Request.Reload -> {
                            val generation = ++reloadGeneration
                            launch {
                                val group = reloadLock.withPermit {
                                    withLucky {
                                        queryProxyGroup(groupName, uiStore.proxySort)
                                    }
                                }
                                // 已有更新的 Reload（或 Select）发出，旧结果不覆盖新结果
                                if (generation != reloadGeneration)
                                    return@launch

                                states[targetIndex].now = group.now

                                design.updateGroup(
                                    0,
                                    group.proxies,
                                    group.type == Proxy.Type.Selector,
                                    states[targetIndex],
                                    unorderedStates
                                )
                            }
                        }
                        is ProxyDesign.Request.Select -> {
                            reloadGeneration++
                            val switched = withLucky {
                                patchSelector(groupName, it.name)
                            }
                            states[targetIndex].now = it.name
                            // A9：切节点后关闭该策略组的旧连接（开关默认关）
                            if (switched && uiStore.closeConnectionsOnSwitch) {
                                launch {
                                    runCatching {
                                        withLucky {
                                            val json = queryConnections()
                                            val connections = JSON.decodeFromString(
                                                kotlinx.serialization.builtins.ListSerializer(
                                                    lucky.core.model.ConnectionInfo.serializer()
                                                ), json
                                            )
                                            connections.filter { c ->
                                                c.active && (c.policy == groupName ||
                                                    groupName in c.chains)
                                            }.forEach { c -> closeConnection(c.id) }
                                        }
                                    }
                                }
                            }

                            design.requestRedrawVisible()
                        }
                        is ProxyDesign.Request.UrlTest -> {
                            launch {
                                withLucky {
                                    healthCheck(groupName)
                                }

                                design.requests.send(ProxyDesign.Request.Reload(0))
                            }
                        }
                        is ProxyDesign.Request.NodeMenu -> {
                            showNodeMenu(design, it.name)
                        }
                        ProxyDesign.Request.ResetAuto -> {
                            launch {
                                val ok = withLucky { resetSelector(groupName) }
                                design.showToast(
                                    if (ok) "已恢复自动选择" else "恢复自动选择失败",
                                    ToastDuration.Short
                                )
                                design.requests.send(ProxyDesign.Request.Reload(0))
                            }
                        }
                        is ProxyDesign.Request.PatchMode -> {
                            design.showModeSwitchTips()

                            withLucky {
                                val o = queryOverride(Mihomo.OverrideSlot.Session)

                                o.mode = it.mode

                                patchOverride(Mihomo.OverrideSlot.Session, o)
                            }
                        }
                    }
                }
            }
        }
    }

    /** 长按节点：单节点测速 / 节点详情。 */
    private fun showNodeMenu(design: ProxyDesign, name: String) {
        AlertDialog.Builder(this)
            .setTitle(name)
            .setItems(arrayOf("延迟测试", "节点详情")) { _, which ->
                when (which) {
                    0 -> launch {
                        design.showToast("正在测速…", ToastDuration.Short)
                        val delay = runCatching {
                            withLucky { delayTest(name, "", 5000) }
                        }.getOrDefault(-1)
                        design.showToast(
                            if (delay >= 0) "$name：${delay}ms" else "$name：测速失败",
                            ToastDuration.Short
                        )
                        design.requests.send(ProxyDesign.Request.Reload(0))
                    }
                    1 -> launch { showNodeDetail(name) }
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private suspend fun showNodeDetail(name: String) {
        val json = runCatching { withLucky { queryProxyDetail(name) } }.getOrNull()
        val text = if (json == null) {
            "查不到节点详情（代理未运行？）"
        } else {
            val obj = JSON.parseToJsonElement(json).let {
                it as? kotlinx.serialization.json.JsonObject
            }
            fun bool(key: String) =
                (obj?.get(key) as? kotlinx.serialization.json.JsonPrimitive)
                    ?.content == "true"
            val history = (obj?.get("history") as? kotlinx.serialization.json.JsonArray)
                ?.mapNotNull {
                    ((it as? kotlinx.serialization.json.JsonObject)
                        ?.get("delay") as? kotlinx.serialization.json.JsonPrimitive)
                        ?.content?.toIntOrNull()
                }.orEmpty()
            buildString {
                appendLine("类型：${(obj?.get("type") as? kotlinx.serialization.json.JsonPrimitive)?.content ?: ""}")
                appendLine("存活：${if (bool("alive")) "是" else "否"}")
                appendLine("UDP：${if (bool("udp")) "支持" else "不支持"}")
                appendLine("XUDP：${if (bool("xudp")) "支持" else "不支持"}")
                appendLine("TFO：${if (bool("tfo")) "支持" else "不支持"}")
                appendLine("MPTCP：${if (bool("mptcp")) "支持" else "不支持"}")
                appendLine("SMUX：${if (bool("smux")) "支持" else "不支持"}")
                append(
                    "延迟历史：" + if (history.isEmpty()) "无"
                    else history.joinToString(" → ") { if (it > 0) "${it}ms" else "失败" }
                )
            }
        }
        AlertDialog.Builder(this)
            .setTitle(name)
            .setMessage(text)
            .setPositiveButton(R.string.ok, null)
            .show()
    }
}
