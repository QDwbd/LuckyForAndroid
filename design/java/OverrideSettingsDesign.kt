package lucky.design

import android.content.Context
import android.view.View
import lucky.core.model.ConfigurationOverride
import lucky.core.model.LogMessage
import lucky.core.model.TunnelState
import lucky.design.databinding.DesignSettingsOverideBinding
import lucky.design.preference.*
import lucky.design.util.*

class OverrideSettingsDesign(
    context: Context,
    configuration: ConfigurationOverride
) : Design<OverrideSettingsDesign.Request>(context) {
    enum class Request {
        ResetOverride
    }

    private val binding = DesignSettingsOverideBinding
        .inflate(context.layoutInflater, context.root, false)

    override val root: View
        get() = binding.root

    init {
        binding.self = this

        binding.activityBarLayout.applyFrom(context)

        binding.scrollRoot.bindAppBarElevation(binding.activityBarLayout)

        val booleanValues: Array<Boolean?> = arrayOf(
            null,
            true,
            false
        )
        val booleanValuesText: Array<Int> = arrayOf(
            R.string.dont_modify,
            R.string.enabled,
            R.string.disabled
        )

        val screen = preferenceScreen(context) {
            category(R.string.general)

            editableText(
                value = configuration::httpPort,
                adapter = NullableTextAdapter.Port,
                title = R.string.http_port,
                placeholder = R.string.dont_modify,
                empty = R.string.disabled,
            )

            editableText(
                value = configuration::socksPort,
                adapter = NullableTextAdapter.Port,
                title = R.string.socks_port,
                placeholder = R.string.dont_modify,
                empty = R.string.disabled,
            )

            editableText(
                value = configuration::redirectPort,
                adapter = NullableTextAdapter.Port,
                title = R.string.redirect_port,
                placeholder = R.string.dont_modify,
                empty = R.string.disabled,
            )

            editableText(
                value = configuration::tproxyPort,
                adapter = NullableTextAdapter.Port,
                title = R.string.tproxy_port,
                placeholder = R.string.dont_modify,
                empty = R.string.disabled,
            )

            editableText(
                value = configuration::mixedPort,
                adapter = NullableTextAdapter.Port,
                title = R.string.mixed_port,
                placeholder = R.string.dont_modify,
                empty = R.string.disabled,
            )

            editableTextList(
                value = configuration::authentication,
                adapter = TextAdapter.String,
                title = R.string.authentication,
                placeholder = R.string.dont_modify,
            )

            selectableList(
                value = configuration::allowLan,
                values = booleanValues,
                valuesText = booleanValuesText,
                title = R.string.allow_lan,
            )

            selectableList(
                value = configuration::ipv6,
                values = booleanValues,
                valuesText = booleanValuesText,
                title = R.string.ipv6,
            )

            editableText(
                value = configuration::bindAddress,
                adapter = NullableTextAdapter.String,
                title = R.string.bind_address,
                placeholder = R.string.dont_modify,
                empty = R.string.default_
            )

            editableText(
                value = configuration::externalController,
                adapter = NullableTextAdapter.String,
                title = R.string.external_controller,
                placeholder = R.string.dont_modify,
                empty = R.string.default_
            )

            editableText(
                value = configuration::externalControllerTLS,
                adapter = NullableTextAdapter.String,
                title = R.string.external_controller_tls,
                placeholder = R.string.dont_modify,
                empty = R.string.default_
            )

            editableTextList(
                value = configuration.externalControllerCors::allowOrigins,
                adapter = TextAdapter.String,
                title = R.string.allow_origins,
                placeholder = R.string.dont_modify,
            )

            selectableList(
                value = configuration.externalControllerCors::allowPrivateNetwork,
                values = booleanValues,
                valuesText = booleanValuesText,
                title = R.string.allow_private_network,
            )

            editableText(
                value = configuration::secret,
                adapter = NullableTextAdapter.String,
                title = R.string.secret,
                placeholder = R.string.dont_modify,
                empty = R.string.default_
            )

            selectableList(
                value = configuration::mode,
                values = arrayOf(
                    null,
                    TunnelState.Mode.Direct,
                    TunnelState.Mode.Global,
                    TunnelState.Mode.Rule
                ),
                valuesText = arrayOf(
                    R.string.dont_modify,
                    R.string.direct_mode,
                    R.string.global_mode,
                    R.string.rule_mode
                ),
                title = R.string.mode
            )

            selectableList(
                value = configuration::logLevel,
                values = arrayOf(
                    null,
                    LogMessage.Level.Info,
                    LogMessage.Level.Warning,
                    LogMessage.Level.Error,
                    LogMessage.Level.Debug,
                    LogMessage.Level.Silent,
                ),
                valuesText = arrayOf(
                    R.string.dont_modify,
                    R.string.info,
                    R.string.warning,
                    R.string.error,
                    R.string.debug,
                    R.string.silent,
                ),
                title = R.string.log_level,
            )

            editableTextMap(
                value = configuration::hosts,
                keyAdapter = TextAdapter.String,
                valueAdapter = TextAdapter.String,
                title = R.string.hosts,
                placeholder = R.string.dont_modify,
            )

            // 以下行标题暂无 strings 资源，直接写死中文（title 参数传占位资源后在 configure 里覆盖）
            selectableList(
                value = configuration::inboundTfo,
                values = booleanValues,
                valuesText = booleanValuesText,
                title = R.string.dont_modify,
            ) {
                title = "inbound-tfo（入站 TCP Fast Open）"
            }

            selectableList(
                value = configuration::inboundMptcp,
                values = booleanValues,
                valuesText = booleanValuesText,
                title = R.string.dont_modify,
            ) {
                title = "inbound-mptcp（入站 Multipath TCP）"
            }

            selectableList(
                value = configuration::etagSupport,
                values = booleanValues,
                valuesText = booleanValuesText,
                title = R.string.dont_modify,
            ) {
                title = "etag-support（Provider ETag 缓存）"
            }

            editableText(
                value = configuration::globalUa,
                adapter = NullableTextAdapter.String,
                title = R.string.dont_modify,
                placeholder = R.string.dont_modify,
                empty = R.string.default_,
            ) {
                title = "global-ua（全局 User-Agent）"
            }

            editableText(
                value = configuration::keepAliveIdle,
                adapter = NullableIntTextAdapter(0..86400),
                title = R.string.dont_modify,
                placeholder = R.string.dont_modify,
                empty = R.string.default_,
            ) {
                title = "keep-alive-idle（秒）"
            }

            editableText(
                value = configuration::keepAliveInterval,
                adapter = NullableIntTextAdapter(0..86400),
                title = R.string.dont_modify,
                placeholder = R.string.dont_modify,
                empty = R.string.default_,
            ) {
                title = "keep-alive-interval（秒）"
            }

            editableText(
                value = configuration::lanAllowedIps,
                adapter = NullableCidrListTextAdapter,
                title = R.string.dont_modify,
                placeholder = R.string.dont_modify,
                empty = R.string.default_,
            ) {
                title = "lan-allowed-ips（逗号分隔 CIDR）"
            }

            editableText(
                value = configuration::lanDisallowedIps,
                adapter = NullableCidrListTextAdapter,
                title = R.string.dont_modify,
                placeholder = R.string.dont_modify,
                empty = R.string.default_,
            ) {
                title = "lan-disallowed-ips（逗号分隔 CIDR）"
            }

            editableText(
                value = configuration::skipAuthPrefixes,
                adapter = NullableCidrListTextAdapter,
                title = R.string.dont_modify,
                placeholder = R.string.dont_modify,
                empty = R.string.default_,
            ) {
                title = "skip-auth-prefixes（逗号分隔 CIDR）"
            }

            category(R.string.dns)

            val dnsDependencies: MutableList<Preference> = mutableListOf()

            val dns = selectableList(
                value = configuration.dns::enable,
                values = arrayOf(
                    null,
                    true,
                    false
                ),
                valuesText = arrayOf(
                    R.string.dont_modify,
                    R.string.force_enable,
                    R.string.use_built_in,
                ),
                title = R.string.strategy
            ) {
                listener = OnChangedListener {
                    if (configuration.dns.enable == false) {
                        dnsDependencies.forEach {
                            it.enabled = false
                        }
                    } else {
                        dnsDependencies.forEach {
                            it.enabled = true
                        }
                    }
                }
            }

            selectableList(
                value = configuration.dns::preferH3,
                values = booleanValues,
                valuesText = booleanValuesText,
                title = R.string.prefer_h3,
                configure = dnsDependencies::add,
            )

            editableText(
                value = configuration.dns::listen,
                adapter = NullableTextAdapter.String,
                title = R.string.listen,
                placeholder = R.string.dont_modify,
                empty = R.string.disabled,
                configure = dnsDependencies::add,
            )

            selectableList(
                value = configuration.app::appendSystemDns,
                values = booleanValues,
                valuesText = booleanValuesText,
                title = R.string.append_system_dns,
                configure = dnsDependencies::add,
            )

            selectableList(
                value = configuration.dns::ipv6,
                values = booleanValues,
                valuesText = booleanValuesText,
                title = R.string.ipv6,
                configure = dnsDependencies::add,
            )

            selectableList(
                value = configuration.dns::useHosts,
                values = booleanValues,
                valuesText = booleanValuesText,
                title = R.string.use_hosts,
                configure = dnsDependencies::add,
            )

            selectableList(
                value = configuration.dns::enhancedMode,
                values = arrayOf(
                    null,
                    ConfigurationOverride.DnsEnhancedMode.None,
                    ConfigurationOverride.DnsEnhancedMode.FakeIp,
                    ConfigurationOverride.DnsEnhancedMode.Mapping
                ),
                valuesText = arrayOf(
                    R.string.dont_modify,
                    R.string.disabled,
                    R.string.fakeip,
                    R.string.mapping
                ),
                title = R.string.enhanced_mode,
                configure = dnsDependencies::add,
            )

            editableTextList(
                value = configuration.dns::nameServer,
                adapter = TextAdapter.String,
                title = R.string.name_server,
                placeholder = R.string.dont_modify,
                configure = dnsDependencies::add,
            )

            editableTextList(
                value = configuration.dns::fallback,
                adapter = TextAdapter.String,
                title = R.string.fallback,
                placeholder = R.string.dont_modify,
                configure = dnsDependencies::add,
            )

            editableTextList(
                value = configuration.dns::defaultServer,
                adapter = TextAdapter.String,
                title = R.string.default_name_server,
                placeholder = R.string.dont_modify,
                configure = dnsDependencies::add,
            )

            editableTextList(
                value = configuration.dns::fakeIpFilter,
                adapter = TextAdapter.String,
                title = R.string.fakeip_filter,
                placeholder = R.string.dont_modify,
                configure = dnsDependencies::add,
            )

            selectableList(
                value = configuration.dns::fakeIPFilterMode,
                values = arrayOf(
                    null,
                    ConfigurationOverride.FilterMode.BlackList,
                    ConfigurationOverride.FilterMode.WhiteList
                ),
                valuesText = arrayOf(
                    R.string.dont_modify,
                    R.string.blacklist,
                    R.string.whitelist
                ),
                title = R.string.fakeip_filter_mode,
                configure = dnsDependencies::add,
            )

            selectableList(
                value = configuration.dns.fallbackFilter::geoIp,
                values = booleanValues,
                valuesText = booleanValuesText,
                title = R.string.geoip_fallback,
                configure = dnsDependencies::add,
            )

            editableText(
                value = configuration.dns.fallbackFilter::geoIpCode,
                adapter = NullableTextAdapter.String,
                title = R.string.geoip_fallback_code,
                placeholder = R.string.dont_modify,
                empty = R.string.raw_cn,
                configure = dnsDependencies::add,
            )

            editableTextList(
                value = configuration.dns.fallbackFilter::domain,
                adapter = TextAdapter.String,
                title = R.string.domain_fallback,
                placeholder = R.string.dont_modify,
                configure = dnsDependencies::add,
            )

            editableTextList(
                value = configuration.dns.fallbackFilter::ipcidr,
                adapter = TextAdapter.String,
                title = R.string.ipcidr_fallback,
                placeholder = R.string.dont_modify,
                configure = dnsDependencies::add,
            )

            editableTextMap(
                value = configuration.dns::nameserverPolicy,
                keyAdapter = TextAdapter.String,
                valueAdapter = TextAdapter.String,
                title = R.string.name_server_policy,
                placeholder = R.string.dont_modify,
                configure = dnsDependencies::add,
            )

            editableText(
                value = configuration.dns::fakeIpRange,
                adapter = NullableCidrTextAdapter,
                title = R.string.dont_modify,
                placeholder = R.string.dont_modify,
                empty = R.string.default_,
            ) {
                title = "fake-ip-range（CIDR，如 198.18.0.1/16）"
                dnsDependencies.add(this)
            }

            selectableList(
                value = configuration.dns::respectRules,
                values = booleanValues,
                valuesText = booleanValuesText,
                title = R.string.dont_modify,
            ) {
                // 内核要求：开启时 proxy-server-nameserver 不能为空（覆写或配置里要有），否则加载报错
                title = "respect-rules（开启需同时填 proxy-server-nameserver）"
                dnsDependencies.add(this)
            }

            editableTextList(
                value = configuration.dns::proxyServerNameserver,
                adapter = TextAdapter.String,
                title = R.string.dont_modify,
                placeholder = R.string.dont_modify,
            ) {
                title = "proxy-server-nameserver"
                dnsDependencies.add(this)
            }

            editableTextList(
                value = configuration.dns::directNameserver,
                adapter = TextAdapter.String,
                title = R.string.dont_modify,
                placeholder = R.string.dont_modify,
            ) {
                title = "direct-nameserver"
                dnsDependencies.add(this)
            }

            selectableList(
                value = configuration.dns::directNameserverFollowPolicy,
                values = booleanValues,
                valuesText = booleanValuesText,
                title = R.string.dont_modify,
            ) {
                title = "direct-nameserver-follow-policy"
                dnsDependencies.add(this)
            }

            selectableList(
                value = configuration.dns::useSystemHosts,
                values = booleanValues,
                valuesText = booleanValuesText,
                title = R.string.dont_modify,
            ) {
                title = "use-system-hosts"
                dnsDependencies.add(this)
            }

            editableText(
                value = configuration.dns::cacheAlgorithm,
                adapter = NullableEnumTextAdapter(setOf("lru", "arc")),
                title = R.string.dont_modify,
                placeholder = R.string.dont_modify,
                empty = R.string.default_,
            ) {
                title = "cache-algorithm（lru / arc）"
                dnsDependencies.add(this)
            }

            editableText(
                value = configuration.dns::ipv6Timeout,
                adapter = NullableIntTextAdapter(0..600000),
                title = R.string.dont_modify,
                placeholder = R.string.dont_modify,
                empty = R.string.default_,
            ) {
                title = "ipv6-timeout（毫秒）"
                dnsDependencies.add(this)
            }

            dns.listener?.onChanged()
        }

        binding.content.addView(screen.root)
    }

    fun requestClear() {
        requests.trySend(Request.ResetOverride)
    }
}

// 以下 adapter 供覆写页与内核特性页共用。校验不通过一律返回 null（不修改），
// 避免坏值写入覆写导致整份 override 被内核拒绝或加载报错；
// 输入框的「重置」按钮本来就是 null，语义一致。

internal class NullableIntTextAdapter(
    private val range: IntRange,
) : NullableTextAdapter<Int?> {
    override fun from(value: Int?): String? {
        return value?.toString()
    }

    override fun to(text: String?): Int? {
        return text?.trim()?.toIntOrNull()?.takeIf { it in range }
    }
}

internal class NullableEnumTextAdapter(
    private val allowed: Set<String>,
) : NullableTextAdapter<String?> {
    override fun from(value: String?): String? {
        return value
    }

    override fun to(text: String?): String? {
        return text?.trim()?.lowercase()?.takeIf { it in allowed }
    }
}

internal object NullableStringTextAdapter : NullableTextAdapter<String?> {
    override fun from(value: String?): String? {
        return value
    }

    override fun to(text: String?): String? {
        return text?.trim()?.takeIf { it.isNotEmpty() }
    }
}

internal object NullableUrlTextAdapter : NullableTextAdapter<String?> {
    override fun from(value: String?): String? {
        return value
    }

    override fun to(text: String?): String? {
        val url = text?.trim() ?: return null

        return url.takeIf {
            (it.startsWith("http://") || it.startsWith("https://")) && !it.contains(' ')
        }
    }
}

internal object NullableCidrTextAdapter : NullableTextAdapter<String?> {
    override fun from(value: String?): String? {
        return value
    }

    override fun to(text: String?): String? {
        return text?.trim()?.takeIf { isValidCidr(it) }
    }
}

internal object NullableCidrListTextAdapter : NullableTextAdapter<List<String>?> {
    override fun from(value: List<String>?): String? {
        return value?.joinToString(", ")
    }

    override fun to(text: String?): List<String>? {
        val items = text?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }
            ?: return null

        if (items.isEmpty() || items.any { !isValidCidr(it) })
            return null

        return items
    }
}

private fun isValidCidr(text: String): Boolean {
    val parts = text.split('/')
    if (parts.size != 2)
        return false

    val prefix = parts[1].toIntOrNull() ?: return false
    val address = parts[0]

    return if (address.contains(':')) {
        prefix in 0..128 && isValidIpv6(address)
    } else {
        prefix in 0..32 && isValidIpv4(address)
    }
}

private fun isValidIpv4(address: String): Boolean {
    val octets = address.split('.')
    if (octets.size != 4)
        return false

    return octets.all { octet ->
        octet.isNotEmpty() && octet.all { it.isDigit() } &&
            (octet.toIntOrNull()?.let { it in 0..255 } == true)
    }
}

private fun isValidIpv6(address: String): Boolean {
    if (address.count { it == ':' } < 2)
        return false

    val halves = address.split("::")
    if (halves.size > 2)
        return false

    val groups = halves.flatMap { half ->
        if (half.isEmpty()) emptyList() else half.split(':')
    }
    if (groups.size > 8)
        return false
    // 没有 :: 时必须正好 8 组；有 :: 时少于 8 组
    if (halves.size == 1 && groups.size != 8)
        return false

    return groups.all { group ->
        group.length in 1..4 && group.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
    }
}
