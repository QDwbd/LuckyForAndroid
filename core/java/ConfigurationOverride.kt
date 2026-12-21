package lucky.core.model

import android.os.Parcel
import android.os.Parcelable
import lucky.core.util.Parcelizer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class ConfigurationOverride(
    @SerialName("port")
    var httpPort: Int? = null,

    @SerialName("socks-port")
    var socksPort: Int? = null,

    @SerialName("redir-port")
    var redirectPort: Int? = null,

    @SerialName("tproxy-port")
    var tproxyPort: Int? = null,

    @SerialName("mixed-port")
    var mixedPort: Int? = null,

    @SerialName("authentication")
    var authentication: List<String>? = null,

    @SerialName("allow-lan")
    var allowLan: Boolean? = null,

    @SerialName("bind-address")
    var bindAddress: String? = null,

    @SerialName("mode")
    var mode: TunnelState.Mode? = null,

    @SerialName("log-level")
    var logLevel: LogMessage.Level? = null,

    @SerialName("ipv6")
    var ipv6: Boolean? = null,

    @SerialName("external-controller")
    var externalController: String? = null,

    @SerialName("external-controller-tls")
    var externalControllerTLS: String? = null,

    @SerialName("external-controller-cors")
    var externalControllerCors: ExternalControllerCors = ExternalControllerCors(),

    @SerialName("secret")
    var secret: String? = null,

    @SerialName("hosts")
    var hosts: Map<String, String>? = null,

    @SerialName("unified-delay")
    var unifiedDelay: Boolean? = null,

    @SerialName("geodata-mode")
    var geodataMode: Boolean? = null,

    @SerialName("tcp-concurrent")
    var tcpConcurrent: Boolean? = null,

    @SerialName("find-process-mode")
    var findProcessMode: FindProcessMode? = null,

    @SerialName("dns")
    val dns: Dns = Dns(),

    @SerialName("lucky-for-android")
    val app: App = App(),

    @SerialName("sniffer")
    val sniffer: Sniffer = Sniffer(),

    @SerialName("experimental")
    val experimental: Experimental = Experimental(),

    @SerialName("ntp")
    val ntp: Ntp = Ntp(),

    @SerialName("geox-url")
    val geoxurl: GeoXUrl = GeoXUrl(),

    @SerialName("ss-config")
    var ssConfig: String? = null,

    @SerialName("vmess-config")
    var vmessConfig: String? = null,

    @SerialName("inbound-tfo")
    var inboundTfo: Boolean? = null,

    @SerialName("inbound-mptcp")
    var inboundMptcp: Boolean? = null,

    @SerialName("skip-auth-prefixes")
    var skipAuthPrefixes: List<String>? = null,

    @SerialName("lan-allowed-ips")
    var lanAllowedIps: List<String>? = null,

    @SerialName("lan-disallowed-ips")
    var lanDisallowedIps: List<String>? = null,

    @SerialName("external-controller-pipe")
    var externalControllerPipe: String? = null,

    @SerialName("external-controller-unix")
    var externalControllerUnix: String? = null,

    @SerialName("external-ui")
    var externalUi: String? = null,

    @SerialName("external-ui-url")
    var externalUiUrl: String? = null,

    @SerialName("external-ui-name")
    var externalUiName: String? = null,

    @SerialName("external-doh-server")
    var externalDohServer: String? = null,

    @SerialName("interface-name")
    var interfaceName: String? = null,

    @SerialName("routing-mark")
    var routingMark: Int? = null,

    @SerialName("geo-auto-update")
    var geoAutoUpdate: Boolean? = null,

    @SerialName("geo-update-interval")
    var geoUpdateInterval: Int? = null,

    @SerialName("geodata-loader")
    var geodataLoader: String? = null,

    @SerialName("geosite-matcher")
    var geositeMatcher: String? = null,

    @SerialName("global-client-fingerprint")
    var globalClientFingerprint: String? = null,

    @SerialName("global-ua")
    var globalUa: String? = null,

    @SerialName("etag-support")
    var etagSupport: Boolean? = null,

    @SerialName("keep-alive-idle")
    var keepAliveIdle: Int? = null,

    @SerialName("keep-alive-interval")
    var keepAliveInterval: Int? = null,

    @SerialName("disable-keep-alive")
    var disableKeepAlive: Boolean? = null,

    // 以下两个不是 override 的真实字段，由 Mihomo.queryOverride/patchOverride 处理，
    // 写回时会被剥掉：decodeFailed 表示原内容解码失败、禁止回写覆盖；
    // preservedJson 保存模型里没有的顶层字段，写回时原样合并回去
    @SerialName("lucky-decode-failed")
    var decodeFailed: Boolean = false,

    @SerialName("lucky-preserved-json")
    var preservedJson: String? = null,
) : Parcelable {
    @Serializable
    data class Dns(
        @SerialName("enable")
        var enable: Boolean? = null,

        @SerialName("prefer-h3")
        var preferH3: Boolean? = null,

        @SerialName("listen")
        var listen: String? = null,

        @SerialName("ipv6")
        var ipv6: Boolean? = null,

        @SerialName("use-hosts")
        var useHosts: Boolean? = null,

        @SerialName("enhanced-mode")
        var enhancedMode: DnsEnhancedMode? = null,

        @SerialName("nameserver")
        var nameServer: List<String>? = null,

        @SerialName("fallback")
        var fallback: List<String>? = null,

        @SerialName("default-nameserver")
        var defaultServer: List<String>? = null,

        @SerialName("fake-ip-filter")
        var fakeIpFilter: List<String>? = null,

        @SerialName("fake-ip-filter-mode")
        var fakeIPFilterMode: FilterMode? = null,

        @SerialName("fallback-filter")
        val fallbackFilter: DnsFallbackFilter = DnsFallbackFilter(),

        @SerialName("nameserver-policy")
        var nameserverPolicy: Map<String, String>? = null,

        @SerialName("ipv6-timeout")
        var ipv6Timeout: Int? = null,

        @SerialName("use-system-hosts")
        var useSystemHosts: Boolean? = null,

        @SerialName("respect-rules")
        var respectRules: Boolean? = null,

        @SerialName("fake-ip-range")
        var fakeIpRange: String? = null,

        @SerialName("cache-algorithm")
        var cacheAlgorithm: String? = null,

        @SerialName("proxy-server-nameserver")
        var proxyServerNameserver: List<String>? = null,

        @SerialName("direct-nameserver")
        var directNameserver: List<String>? = null,

        @SerialName("direct-nameserver-follow-policy")
        var directNameserverFollowPolicy: Boolean? = null,
    )

    @Serializable
    data class DnsFallbackFilter(
        @SerialName("geoip")
        var geoIp: Boolean? = null,

        @SerialName("geoip-code")
        var geoIpCode: String? = null,

        @SerialName("ipcidr")
        var ipcidr: List<String>? = null,

        @SerialName("domain")
        var domain: List<String>? = null,

        @SerialName("geosite")
        var geosite: List<String>? = null,
    )

    @Serializable
    data class App(
        @SerialName("append-system-dns")
        var appendSystemDns: Boolean? = null,

        @SerialName("ui-subtitle-pattern")
        var uiSubtitlePattern: String? = null
    )

    @Serializable
    enum class FindProcessMode {
        @SerialName("off")
        Off,

        @SerialName("strict")
        Strict,

        @SerialName("always")
        Always,
    }
    @Serializable
    enum class DnsEnhancedMode {
        @SerialName("normal")
        None,

        @SerialName("redir-host")
        Mapping,

        @SerialName("fake-ip")
        FakeIp,

        @SerialName("hosts")
        Hosts,
    }
    @Serializable
    enum class FilterMode {
        @SerialName("blacklist")
        BlackList,

        @SerialName("whitelist")
        WhiteList,
    }

    @Serializable
    data class Sniffer(
        @SerialName("enable")
        var enable: Boolean? = null,

        @SerialName("sniff")
        var sniff: Sniff = Sniff(),

        @SerialName("force-dns-mapping")
        var forceDnsMapping: Boolean? = null,

        @SerialName("parse-pure-ip")
        var parsePureIp: Boolean? = null,

        @SerialName("override-destination")
        var overrideDestination: Boolean? = null,

        @SerialName("force-domain")
        var forceDomain: List<String>? = null,

        @SerialName("skip-domain")
        var skipDomain: List<String>? = null,

        @SerialName("skip-src-address")
        var skipSrcAddress: List<String>? = null,

        @SerialName("skip-dst-address")
        var skipDstAddress: List<String>? = null,

        @SerialName("sniffing")
        var sniffing: List<String>? = null,

        @SerialName("port-whitelist")
        var portWhitelist: List<String>? = null,
    )

    @Serializable
    data class Experimental(
        @SerialName("quic-go-disable-gso")
        var quicGoDisableGso: Boolean? = null,

        @SerialName("quic-go-disable-ecn")
        var quicGoDisableEcn: Boolean? = null,

        @SerialName("dialer-ip4p-convert")
        var dialerIp4pConvert: Boolean? = null,

        @SerialName("fingerprints")
        var fingerprints: List<String>? = null,
    )

    @Serializable
    data class Ntp(
        @SerialName("enable")
        var enable: Boolean? = null,

        @SerialName("server")
        var server: String? = null,

        @SerialName("port")
        var port: Int? = null,

        @SerialName("interval")
        var interval: Int? = null,

        @SerialName("dialer-proxy")
        var dialerProxy: String? = null,

        @SerialName("write-to-system")
        var writeToSystem: Boolean? = null,
    )

    @Serializable
    data class GeoXUrl(
        @SerialName("geoip")
        var geoip: String? = null,

        @SerialName("mmdb")
        var mmdb: String? = null,

        @SerialName("geosite")
        var geosite: String? = null,

        @SerialName("asn")
        var asn: String? = null,
    )

    @Serializable
    data class ExternalControllerCors(
        @SerialName("allow-origins")
        var allowOrigins: List<String>? = null,

        @SerialName("allow-private-network")
        var allowPrivateNetwork: Boolean? = null,
    )

    @Serializable
    data class Sniff(
        @SerialName("HTTP")
        var http: ProtocolConig = ProtocolConig(),

        @SerialName("TLS")
        var tls: ProtocolConig = ProtocolConig(),

        @SerialName("QUIC")
        var quic: ProtocolConig = ProtocolConig(),
    )

    @Serializable
    data class ProtocolConig(
        @SerialName("ports")
        var ports: List<String>? = null,

        @SerialName("override-destination")
        var overrideDestination: Boolean? = null,
    )

    override fun writeToParcel(parcel: Parcel, flags: Int) {
        Parcelizer.encodeToParcel(serializer(), parcel, this)
    }

    override fun describeContents(): Int {
        return 0
    }

    companion object CREATOR : Parcelable.Creator<ConfigurationOverride> {
        override fun createFromParcel(parcel: Parcel): ConfigurationOverride {
            return Parcelizer.decodeFromParcel(serializer(), parcel)
        }

        override fun newArray(size: Int): Array<ConfigurationOverride?> {
            return arrayOfNulls(size)
        }
    }
}