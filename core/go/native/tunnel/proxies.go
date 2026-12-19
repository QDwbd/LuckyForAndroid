package tunnel

import (
	"sort"
	"strings"

	"github.com/dlclark/regexp2"

	"github.com/metacubex/mihomo/adapter/outboundgroup"
	C "github.com/metacubex/mihomo/constant"
	"github.com/metacubex/mihomo/log"
	"github.com/metacubex/mihomo/tunnel"
)

type SortMode int

const (
	Default SortMode = iota
	Title
	Delay
)

type Proxy struct {
	Name     string `json:"name"`
	Title    string `json:"title"`
	Subtitle string `json:"subtitle"`
	Type     string `json:"type"`
	Delay    int    `json:"delay"`
}

type ProxyGroup struct {
	Type    string   `json:"type"`
	Now     string   `json:"now"`
	Icon    string   `json:"icon"`
	Proxies []*Proxy `json:"proxies"`
}

func QueryProxyGroupNames(excludeNotSelectable bool) []string {
	mode := tunnel.Mode()

	if mode == tunnel.Direct {
		return []string{}
	}

	globalProxy := tunnel.Proxies()["GLOBAL"]
	if globalProxy == nil {
		return []string{}
	}

	global, ok := globalProxy.Adapter().(outboundgroup.ProxyGroup)
	if !ok || len(global.Providers()) == 0 {
		return []string{}
	}

	proxies := global.Providers()[0].Proxies()
	result := make([]string, 0, len(proxies)+1)

	if mode == tunnel.Global {
		result = append(result, "GLOBAL")
	}

	hasGroup := false

	for _, p := range proxies {
		if _, ok := p.Adapter().(outboundgroup.ProxyGroup); ok {
			hasGroup = true

			if !excludeNotSelectable || p.Type() == C.Selector {
				result = append(result, p.Name())
			}
		}
	}

	// 配置里一个 proxy-group 都没有时（如只有节点），
	// 补 GLOBAL 让策略页能选全部节点；GLOBAL 是 Selector，
	// excludeNotSelectable 时也可选，不破坏过滤语义。
	// 有组但全被过滤掉时不补，保持过滤结果为空。
	if !hasGroup && mode != tunnel.Global {
		result = append(result, "GLOBAL")
	}

	return result
}

// groupIcon 取各组结构体上的 Icon 字段（配置里 icon: 的值），
// 没有的组类型返回空串。
func groupIcon(g outboundgroup.ProxyGroup) string {
	switch v := g.(type) {
	case *outboundgroup.Selector:
		return v.Icon
	case *outboundgroup.URLTest:
		return v.Icon
	case *outboundgroup.Fallback:
		return v.Icon
	case *outboundgroup.LoadBalance:
		return v.Icon
	case *outboundgroup.Relay:
		return v.Icon
	default:
		return ""
	}
}

func QueryProxyGroup(name string, sortMode SortMode, uiSubtitlePattern *regexp2.Regexp) *ProxyGroup {
	p := tunnel.Proxies()[name]

	if p == nil {
		log.Warnln("Query group `%s`: not found", name)

		return nil
	}

	g, ok := p.Adapter().(outboundgroup.ProxyGroup)
	if !ok {
		log.Warnln("Query group `%s`: invalid type %s", name, p.Type().String())

		return nil
	}

	proxies := convertProxies(g.Proxies(), uiSubtitlePattern)

	switch sortMode {
	case Title:
		sort.Slice(proxies, func(i, j int) bool {
			return strings.Compare(proxies[i].Title, proxies[j].Title) < 0
		})
	case Delay:
		sort.Slice(proxies, func(i, j int) bool {
			return proxies[i].Delay < proxies[j].Delay
		})
	}

	return &ProxyGroup{
		Type:    g.Type().String(),
		Now:     g.Now(),
		Icon:    groupIcon(g),
		Proxies: proxies,
	}
}

func PatchSelector(selector, name string) bool {
	p := tunnel.Proxies()[selector]

	if p == nil {
		log.Warnln("Patch selector `%s`: not found", selector)

		return false
	}

	g, ok := p.Adapter().(outboundgroup.ProxyGroup)
	if !ok {
		log.Warnln("Patch selector `%s`: invalid type %s", selector, p.Type().String())

		return false
	}

	s, ok := g.(outboundgroup.SelectAble)
	if !ok {
		log.Warnln("Patch selector `%s`: invalid type %s", selector, p.Type().String())

		return false
	}

	if err := s.Set(name); err != nil {
		log.Warnln("Patch selector `%s`: %s", selector, err.Error())

		return false
	}

	log.Infoln("Patch selector %s -> %s", selector, name)

	closeConnByGroup(selector)

	return true
}

func convertProxies(proxies []C.Proxy, uiSubtitlePattern *regexp2.Regexp) []*Proxy {
	result := make([]*Proxy, 0, 128)

	for _, p := range proxies {
		name := p.Name()
		title := name
		subtitle := p.Type().String()

		if uiSubtitlePattern != nil {
			if _, ok := p.Adapter().(outboundgroup.ProxyGroup); !ok {
				runes := []rune(name)
				match, err := uiSubtitlePattern.FindRunesMatch(runes)
				if err == nil && match != nil {
					title = string(runes[:match.Index]) + string(runes[match.Index+match.Length:])
					subtitle = string(runes[match.Index : match.Index+match.Length])
				}
			}
		}
		testURL := "https://www.gstatic.com/generate_204"
		for k := range p.ExtraDelayHistories() {
			if len(k) > 0 {
				testURL = k
				break
			}
		}

		result = append(result, &Proxy{
			Name:     name,
			Title:    strings.TrimSpace(title),
			Subtitle: strings.TrimSpace(subtitle),
			Type:     p.Type().String(),
			Delay:    int(p.LastDelayForTestUrl(testURL)),
		})
	}
	return result
}
