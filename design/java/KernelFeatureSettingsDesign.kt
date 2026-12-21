package lucky.design

import android.content.Context
import android.view.View
import lucky.core.model.ConfigurationOverride
import lucky.design.databinding.DesignSettingsKernelFeatureBinding
import lucky.design.preference.*
import lucky.design.util.*

class KernelFeatureSettingsDesign(
    context: Context,
    configuration: ConfigurationOverride
) : Design<KernelFeatureSettingsDesign.Request>(context) {
    enum class Request {
        ResetOverride, ImportGeoIp, ImportGeoSite, ImportCountry, ImportASN
    }

    private val binding = DesignSettingsKernelFeatureBinding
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
            category(R.string.settings)

            selectableList(
                value = configuration::unifiedDelay,
                values = booleanValues,
                valuesText = booleanValuesText,
                title = R.string.unified_delay,
            )

            selectableList(
                value = configuration::geodataMode,
                values = booleanValues,
                valuesText = booleanValuesText,
                title = R.string.geodata_mode,
            )

            selectableList(
                value = configuration::tcpConcurrent,
                values = booleanValues,
                valuesText = booleanValuesText,
                title = R.string.tcp_concurrent,
            )

            selectableList(
                value = configuration::findProcessMode,
                values = arrayOf(
                    null,
                    ConfigurationOverride.FindProcessMode.Off,
                    ConfigurationOverride.FindProcessMode.Strict,
                    ConfigurationOverride.FindProcessMode.Always
                ),
                valuesText = arrayOf(
                    R.string.dont_modify,
                    R.string.off,
                    R.string.strict,
                    R.string.always,
                ),
                title = R.string.find_process_mode,
            )

            category(R.string.sniffer_setting)

            val snifferDependencies: MutableList<Preference> = mutableListOf()

            val sniffer = selectableList(
                value = configuration.sniffer::enable,
                values = arrayOf(
                    null,
                    true,
                    false
                ),
                valuesText = arrayOf(
                    R.string.dont_modify,
                    R.string.enabled,
                    R.string.disabled
                ),
                title = R.string.strategy
            ) {
                listener = OnChangedListener {
                    if (configuration.sniffer.enable == false) {
                        snifferDependencies.forEach {
                            it.enabled = false
                        }
                    } else {
                        snifferDependencies.forEach {
                            it.enabled = true
                        }
                    }
                }
            }

            editableTextList(
                value = configuration.sniffer.sniff.http::ports,
                adapter = TextAdapter.String,
                title = R.string.sniff_http_ports,
                placeholder = R.string.dont_modify,
                configure = snifferDependencies::add,
            )

            selectableList(
                value = configuration.sniffer.sniff.http::overrideDestination,
                values = booleanValues,
                valuesText = booleanValuesText,
                title = R.string.sniff_http_override_destination,
                configure = snifferDependencies::add,
            )

            editableTextList(
                value = configuration.sniffer.sniff.tls::ports,
                adapter = TextAdapter.String,
                title = R.string.sniff_tls_ports,
                placeholder = R.string.dont_modify,
                configure = snifferDependencies::add,
            )

            selectableList(
                value = configuration.sniffer.sniff.tls::overrideDestination,
                values = booleanValues,
                valuesText = booleanValuesText,
                title = R.string.sniff_tls_override_destination,
                configure = snifferDependencies::add,
            )

            editableTextList(
                value = configuration.sniffer.sniff.quic::ports,
                adapter = TextAdapter.String,
                title = R.string.sniff_quic_ports,
                placeholder = R.string.dont_modify,
                configure = snifferDependencies::add,
            )

            selectableList(
                value = configuration.sniffer.sniff.quic::overrideDestination,
                values = booleanValues,
                valuesText = booleanValuesText,
                title = R.string.sniff_quic_override_destination,
                configure = snifferDependencies::add,
            )

            selectableList(
                value = configuration.sniffer::forceDnsMapping,
                values = booleanValues,
                valuesText = booleanValuesText,
                title = R.string.force_dns_mapping,
                configure = snifferDependencies::add,
            )

            selectableList(
                value = configuration.sniffer::parsePureIp,
                values = booleanValues,
                valuesText = booleanValuesText,
                title = R.string.parse_pure_ip,
                configure = snifferDependencies::add,
            )

            selectableList(
                value = configuration.sniffer::overrideDestination,
                values = booleanValues,
                valuesText = booleanValuesText,
                title = R.string.override_destination,
                configure = snifferDependencies::add,
            )

            editableTextList(
                value = configuration.sniffer::forceDomain,
                adapter = TextAdapter.String,
                title = R.string.force_domain,
                placeholder = R.string.dont_modify,
                configure = snifferDependencies::add,
            )

            editableTextList(
                value = configuration.sniffer::skipDomain,
                adapter = TextAdapter.String,
                title = R.string.skip_domain,
                placeholder = R.string.dont_modify,
                configure = snifferDependencies::add,
            )

            editableTextList(
                value = configuration.sniffer::skipSrcAddress,
                adapter = TextAdapter.String,
                title = R.string.skip_src_address,
                placeholder = R.string.dont_modify,
                configure = snifferDependencies::add,
            )

            editableTextList(
                value = configuration.sniffer::skipDstAddress,
                adapter = TextAdapter.String,
                title = R.string.skip_dst_address,
                placeholder = R.string.dont_modify,
                configure = snifferDependencies::add,
            )

            sniffer.listener?.onChanged()


            category(R.string.experimental_setting)

            selectableList(
                value = configuration.experimental::quicGoDisableGso,
                values = booleanValues,
                valuesText = booleanValuesText,
                title = R.string.quic_go_disable_gso,
            )

            selectableList(
                value = configuration.experimental::quicGoDisableEcn,
                values = booleanValues,
                valuesText = booleanValuesText,
                title = R.string.quic_go_disable_ecn,
            )

            selectableList(
                value = configuration.experimental::dialerIp4pConvert,
                values = booleanValues,
                valuesText = booleanValuesText,
                title = R.string.dialer_ip4p_convert,
            )

            editableTextList(
                value = configuration.experimental::fingerprints,
                adapter = TextAdapter.String,
                title = R.string.dont_modify,
                placeholder = R.string.dont_modify,
            ) {
                title = "experimental.fingerprints（TLS 指纹）"
            }

            category(R.string.ntp_setting)

            selectableList(
                value = configuration.ntp::enable,
                values = booleanValues,
                valuesText = booleanValuesText,
                title = R.string.strategy,
            )

            editableText(
                value = configuration.ntp::server,
                adapter = NullableStringTextAdapter,
                title = R.string.ntp_server,
                placeholder = R.string.dont_modify,
                empty = R.string.default_,
            )

            editableText(
                value = configuration.ntp::port,
                adapter = NullableIntTextAdapter(1..65535),
                title = R.string.dont_modify,
                placeholder = R.string.dont_modify,
                empty = R.string.default_,
            ) {
                title = "ntp.port（默认 123）"
            }

            editableText(
                value = configuration.ntp::interval,
                adapter = NullableIntTextAdapter(1..100000),
                title = R.string.dont_modify,
                placeholder = R.string.dont_modify,
                empty = R.string.default_,
            ) {
                title = "ntp.interval（分钟）"
            }

            editableText(
                value = configuration.ntp::dialerProxy,
                adapter = NullableStringTextAdapter,
                title = R.string.dont_modify,
                placeholder = R.string.dont_modify,
                empty = R.string.default_,
            ) {
                title = "ntp.dialer-proxy"
            }

            category(R.string.geox_files)

            // 以下行标题暂无 strings 资源，直接写死中文（title 参数传占位资源后在 configure 里覆盖）
            selectableList(
                value = configuration::geoAutoUpdate,
                values = booleanValues,
                valuesText = booleanValuesText,
                title = R.string.dont_modify,
            ) {
                title = "geo-auto-update（GEO 数据库自动更新）"
            }

            editableText(
                value = configuration::geoUpdateInterval,
                adapter = NullableIntTextAdapter(1..8760),
                title = R.string.dont_modify,
                placeholder = R.string.dont_modify,
                empty = R.string.default_,
            ) {
                title = "geo-update-interval（小时，默认 24）"
            }

            editableText(
                value = configuration.geoxurl::geoip,
                adapter = NullableUrlTextAdapter,
                title = R.string.dont_modify,
                placeholder = R.string.dont_modify,
                empty = R.string.default_,
            ) {
                title = "geox-url.geoip"
            }

            editableText(
                value = configuration.geoxurl::mmdb,
                adapter = NullableUrlTextAdapter,
                title = R.string.dont_modify,
                placeholder = R.string.dont_modify,
                empty = R.string.default_,
            ) {
                title = "geox-url.mmdb"
            }

            editableText(
                value = configuration.geoxurl::geosite,
                adapter = NullableUrlTextAdapter,
                title = R.string.dont_modify,
                placeholder = R.string.dont_modify,
                empty = R.string.default_,
            ) {
                title = "geox-url.geosite"
            }

            editableText(
                value = configuration.geoxurl::asn,
                adapter = NullableUrlTextAdapter,
                title = R.string.dont_modify,
                placeholder = R.string.dont_modify,
                empty = R.string.default_,
            ) {
                title = "geox-url.asn"
            }

            editableText(
                value = configuration::geodataLoader,
                adapter = NullableEnumTextAdapter(setOf("standard", "memconservative")),
                title = R.string.dont_modify,
                placeholder = R.string.dont_modify,
                empty = R.string.default_,
            ) {
                title = "geodata-loader（standard / memconservative）"
            }

            editableText(
                value = configuration::geositeMatcher,
                adapter = NullableEnumTextAdapter(setOf("succinct", "mph")),
                title = R.string.dont_modify,
                placeholder = R.string.dont_modify,
                empty = R.string.default_,
            ) {
                title = "geosite-matcher（succinct / mph）"
            }

            clickable (
                title = R.string.import_geoip_file,
                summary = R.string.press_to_import,
            ){
                clicked {
                    requests.trySend(Request.ImportGeoIp)
                }
            }

            clickable (
                title = R.string.import_geosite_file,
                summary = R.string.press_to_import,
            ){
                clicked {
                    requests.trySend(Request.ImportGeoSite)
                }
            }

            clickable (
                title = R.string.import_country_file,
                summary = R.string.press_to_import,
            ){
                clicked {
                    requests.trySend(Request.ImportCountry)
                }
            }
            
            clickable (
                title = R.string.import_asn_file,
                summary = R.string.press_to_import,
            ){
                clicked {
                    requests.trySend(Request.ImportASN)
                }
            }
        }

        binding.content.addView(screen.root)
    }

    fun requestClear() {
        requests.trySend(Request.ResetOverride)
    }
}
