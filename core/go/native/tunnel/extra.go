package tunnel

import (
	"context"
	"encoding/json"
	"fmt"
	"time"

	"github.com/metacubex/mihomo/adapter/outboundgroup"
	C "github.com/metacubex/mihomo/constant"
	"github.com/metacubex/mihomo/log"
	"github.com/metacubex/mihomo/tunnel"
)

// findProxy 先查顶层 proxies，再查各 provider 里的节点。
func findProxy(name string) C.Proxy {
	if p := tunnel.Proxies()[name]; p != nil {
		return p
	}
	for _, provider := range tunnel.Providers() {
		for _, p := range provider.Proxies() {
			if p.Name() == name {
				return p
			}
		}
	}
	return nil
}

// DelayTest 单节点延迟测试，返回毫秒；失败返回 error。
func DelayTest(name, url string, timeoutMs int) (int, error) {
	p := findProxy(name)
	if p == nil {
		return 0, fmt.Errorf("proxy `%s` not found", name)
	}
	if url == "" {
		url = "https://www.gstatic.com/generate_204"
	}
	if timeoutMs <= 0 {
		timeoutMs = 5000
	}
	ctx, cancel := context.WithTimeout(context.Background(), time.Duration(timeoutMs)*time.Millisecond)
	defer cancel()
	delay, err := p.URLTest(ctx, url, nil)
	if err != nil {
		return 0, err
	}
	return int(delay), nil
}

// ResetSelector 清除自动组的手动固定，恢复自动选择。
func ResetSelector(name string) bool {
	p := tunnel.Proxies()[name]
	if p == nil {
		return false
	}
	g, ok := p.Adapter().(outboundgroup.ProxyGroup)
	if !ok {
		return false
	}
	s, ok := g.(outboundgroup.SelectAble)
	if !ok {
		return false
	}
	s.ForceSet("")
	log.Infoln("Reset selector %s to auto", name)
	closeConnByGroup(name)
	return true
}

type DelayPoint struct {
	Time  int64 `json:"time"`
	Delay int   `json:"delay"`
}

type ProxyDetail struct {
	Name    string       `json:"name"`
	Type    string       `json:"type"`
	Alive   bool         `json:"alive"`
	UDP     bool         `json:"udp"`
	XUDP    bool         `json:"xudp"`
	TFO     bool         `json:"tfo"`
	MPTCP   bool         `json:"mptcp"`
	SMUX    bool         `json:"smux"`
	History []DelayPoint `json:"history"`
}

// QueryProxyDetail 节点详情：延迟历史、UDP/XUDP/TFO 标记、存活状态。
func QueryProxyDetail(name string) *ProxyDetail {
	p := findProxy(name)
	if p == nil {
		return nil
	}
	// alive/udp/xudp/tfo 等取自内核 MarshalJSON，与 /proxies 接口一致
	detail := &ProxyDetail{Name: p.Name(), Type: p.Type().String(), History: []DelayPoint{}}
	if raw, err := json.Marshal(p); err == nil {
		var m map[string]any
		if json.Unmarshal(raw, &m) == nil {
			detail.Alive, _ = m["alive"].(bool)
			detail.UDP, _ = m["udp"].(bool)
			detail.XUDP, _ = m["xudp"].(bool)
			detail.TFO, _ = m["tfo"].(bool)
			detail.MPTCP, _ = m["mptcp"].(bool)
			detail.SMUX, _ = m["smux"].(bool)
		}
	}
	for _, h := range p.DelayHistory() {
		detail.History = append(detail.History, DelayPoint{
			Time:  h.Time.UnixMilli(),
			Delay: int(h.Delay),
		})
	}
	return detail
}
