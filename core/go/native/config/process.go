package config

import (
	"encoding/json"
	"errors"
	"fmt"
	"strings"

	"github.com/dlclark/regexp2"

	"lucky/common"

	"github.com/metacubex/mihomo/common/utils"
	"github.com/metacubex/mihomo/config"
	C "github.com/metacubex/mihomo/constant"
	"github.com/metacubex/mihomo/log"
)

func patchOverride(cfg *config.RawConfig, _ string) {
	applyOverride(cfg, ReadOverride(OverrideSlotPersist), "persist")
	applyOverride(cfg, ReadOverride(OverrideSlotSession), "session")
}

// 先把 override 解码到一个空副本校验，成功了才解码进 cfg。
// 直接解码进 cfg 时中途报错会让前面的字段已经生效（部分生效）；
// 副本与 cfg 字段类型完全相同，类型/语法错误在副本上就会暴露，
// 校验通过后对 cfg 的解码不会再中途失败。深拷贝 cfg 再解码也能做，
// 但 RawConfig 里有 OrderedMap、枚举等类型，JSON 往返可能丢东西，
// 不如这个简单可靠。用 Unmarshal 而不是 Decoder，尾部垃圾也算错。
func applyOverride(cfg *config.RawConfig, content string, slot string) {
	if strings.TrimSpace(content) == "" {
		return
	}

	var probe config.RawConfig
	if err := json.Unmarshal([]byte(content), &probe); err != nil {
		log.Warnln("Apply %s override: %s", slot, err.Error())

		return
	}

	if err := json.Unmarshal([]byte(content), cfg); err != nil {
		log.Warnln("Apply %s override: %s", slot, err.Error())
	}
}

// 自动选择组：配置里没有就注入一个 url-test 组，include-all 包含全部节点
// 和 provider 节点，定时测速选最快；再把它加进每个手动（select）组的
// 成员里，策略页里选它，指向该组的流量就自动切，选别的节点还是手动。
// 只改内存里的生效配置，不动用户原配置/订阅文件。
// 已有同名组不动；已有 include-all 的 url-test 组视为等价自动组，
// 改名统一叫「自动选择」并同步规则/组内引用，不重复建。
func patchAutoGroup(cfg *config.RawConfig, _ string) {
	const autoName = "自动选择"

	if len(cfg.Proxy) == 0 && len(cfg.ProxyProvider) == 0 {
		return
	}

	for _, group := range cfg.ProxyGroup {
		if group["name"] == autoName {
			return
		}
	}

	for _, group := range cfg.ProxyGroup {
		if group["type"] == "url-test" && group["include-all"] == true {
			oldName, _ := group["name"].(string)
			if oldName == "" {
				continue
			}
			group["name"] = autoName
			renameGroupRefs(cfg, oldName, autoName)
			addAutoToSelectGroups(cfg, autoName)
			return
		}
	}

	cfg.ProxyGroup = append(cfg.ProxyGroup, map[string]any{
		"name":        autoName,
		"type":        "url-test",
		"url":         "https://www.gstatic.com/generate_204",
		"interval":    300,
		"tolerance":   50,
		"include-all": true,
	})
	addAutoToSelectGroups(cfg, autoName)
}

// 把自动选择组加到每个 select 组的成员末尾，已有则不重复加。
func addAutoToSelectGroups(cfg *config.RawConfig, autoName string) {
	for _, group := range cfg.ProxyGroup {
		if group["type"] != "select" {
			continue
		}
		proxies, _ := group["proxies"].([]any)
		found := false
		for _, p := range proxies {
			if p == autoName {
				found = true
				break
			}
		}
		if !found {
			group["proxies"] = append(proxies, autoName)
		}
	}
}

// 组改名后同步引用：规则末段、sub-rules 末段、其他组的成员列表。
func renameGroupRefs(cfg *config.RawConfig, oldName string, newName string) {
	renameRule := func(rule string) string {
		parts := strings.Split(rule, ",")
		if len(parts) >= 2 && strings.TrimSpace(parts[len(parts)-1]) == oldName {
			parts[len(parts)-1] = newName
			return strings.Join(parts, ",")
		}
		return rule
	}
	for i, rule := range cfg.Rule {
		cfg.Rule[i] = renameRule(rule)
	}
	for key, rules := range cfg.SubRules {
		for i, rule := range rules {
			rules[i] = renameRule(rule)
		}
		cfg.SubRules[key] = rules
	}
	for _, group := range cfg.ProxyGroup {
		proxies, _ := group["proxies"].([]any)
		for i, p := range proxies {
			if p == oldName {
				proxies[i] = newName
			}
		}
	}
}

func patchExternalController(cfg *config.RawConfig, _ string) {
	cfg.ExternalController = ""
	cfg.ExternalControllerTLS = ""
}

func patchGeneral(cfg *config.RawConfig, profileDir string) {
	cfg.Interface = ""
	cfg.RoutingMark = 0
	if cfg.ExternalController != "" || cfg.ExternalControllerTLS != "" {
		cfg.ExternalUI = profileDir + "/ui"
	}
}

func patchProfile(cfg *config.RawConfig, _ string) {
	cfg.Profile.StoreSelected = false
	cfg.Profile.StoreFakeIP = true
}

func patchDns(cfg *config.RawConfig, _ string) {
	if !cfg.DNS.Enable {
		cfg.DNS = config.RawDNS{
			Enable:            true,
			UseHosts:          true,
			DefaultNameserver: defaultNameServers,
			NameServer:        defaultNameServers,
			EnhancedMode:      C.DNSFakeIP,
			FakeIPRange:       defaultFakeIPRange,
			FakeIPFilter:      defaultFakeIPFilter,
		}

		cfg.LuckyForAndroid.AppendSystemDNS = true
	}

	if cfg.LuckyForAndroid.AppendSystemDNS {
		cfg.DNS.NameServer = append(cfg.DNS.NameServer, "system://")
	}
}

func patchTun(cfg *config.RawConfig, _ string) {
	cfg.Tun.Enable = false
	cfg.Tun.AutoRoute = false
	cfg.Tun.AutoDetectInterface = false
}

func patchListeners(cfg *config.RawConfig, _ string) {
	newListeners := make([]map[string]any, 0, len(cfg.Listeners))
	for _, mapping := range cfg.Listeners {
		if proxyType, existType := mapping["type"].(string); existType {
			switch proxyType {
			case "tproxy", "redir", "tun":
				continue // remove those listeners which is not supported
			}
		}
		newListeners = append(newListeners, mapping)
	}
	cfg.Listeners = newListeners
}

func patchProviders(cfg *config.RawConfig, profileDir string) {
	forEachProviders(cfg, func(index int, total int, key string, provider map[string]any, prefix string) {
		path, _ := provider["path"].(string)
		if len(path) > 0 {
			path = common.ResolveAsRoot(path)
		} else if url, ok := provider["url"].(string); ok {
			path = prefix + "/" + utils.MakeHash([]byte(url)).String() // same as C.GetPathByHash
		} else {
			return // both path and url is empty, WTF???
		}
		provider["path"] = profileDir + "/providers/" + path
	})
}

func validConfig(cfg *config.RawConfig, _ string) error {
	if len(cfg.Proxy) == 0 && len(cfg.ProxyProvider) == 0 {
		return errors.New("profile does not contain `proxies` or `proxy-providers`")
	}

	if _, err := regexp2.Compile(cfg.LuckyForAndroid.UiSubtitlePattern, 0); err != nil {
		return fmt.Errorf("compile ui-subtitle-pattern: %s", err.Error())
	}

	return nil
}

func process(cfg *config.RawConfig, profileDir string) error {
	// patchExternalController must before patchOverride, so we only apply ExternalController in Override settings
	patchExternalController(cfg, profileDir)
	patchOverride(cfg, profileDir)
	patchAutoGroup(cfg, profileDir)
	patchGeneral(cfg, profileDir)
	patchProfile(cfg, profileDir)
	patchDns(cfg, profileDir)
	patchTun(cfg, profileDir)
	patchListeners(cfg, profileDir)
	patchProviders(cfg, profileDir)

	return validConfig(cfg, profileDir)
}
