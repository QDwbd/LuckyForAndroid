package tunnel

import (
	"context"
	"strings"

	"github.com/metacubex/mihomo/component/resolver"
	"github.com/metacubex/mihomo/component/updater"
	"github.com/metacubex/mihomo/dns"
	"github.com/metacubex/mihomo/log"
	"github.com/metacubex/mihomo/tunnel"
	"github.com/metacubex/mihomo/tunnel/statistic"
	mdns "github.com/miekg/dns"
)

// FlushDnsCache 清 fake-ip 映射与 DNS 缓存，不动系统 DNS 设置。
func FlushDnsCache() {
	if err := resolver.FlushFakeIP(); err != nil {
		log.Warnln("Flush fake-ip: %s", err.Error())
	}

	dns.FlushCacheWithDefaultResolver()
}

type DnsAnswer struct {
	Name string `json:"name"`
	Type string `json:"type"`
	TTL  uint32 `json:"ttl"`
	Data string `json:"data"`
}

type DnsResult struct {
	Status  int         `json:"status"`
	Answers []DnsAnswer `json:"answers"`
	Error   string      `json:"error,omitempty"`
}

// QueryDns 经 mihomo 默认解析器查询，组包照 hub/route/dns.go queryDNS。
func QueryDns(name string, qTypeStr string) *DnsResult {
	result := &DnsResult{Answers: []DnsAnswer{}}

	if resolver.DefaultResolver == nil {
		result.Error = "DNS resolver is not available (service not running or DNS disabled)"

		return result
	}

	name = strings.TrimSpace(name)
	if name == "" {
		result.Error = "empty domain"

		return result
	}

	if qTypeStr == "" {
		qTypeStr = "A"
	}

	qType, exist := mdns.StringToType[strings.ToUpper(qTypeStr)]
	if !exist {
		result.Error = "invalid query type"

		return result
	}

	ctx, cancel := context.WithTimeout(context.Background(), resolver.DefaultDNSTimeout)
	defer cancel()

	msg := mdns.Msg{}
	msg.SetQuestion(mdns.Fqdn(name), qType)

	resp, err := resolver.DefaultResolver.ExchangeContext(ctx, &msg)
	if err != nil {
		result.Error = err.Error()

		return result
	}

	result.Status = resp.Rcode

	for _, rr := range resp.Answer {
		header := rr.Header()

		data := rr.String()
		if prefix := header.String(); len(data) > len(prefix) {
			data = strings.TrimSpace(data[len(prefix):])
		}

		typeName := mdns.TypeToString[header.Rrtype]
		if typeName == "" {
			typeName = qTypeStr
		}

		result.Answers = append(result.Answers, DnsAnswer{
			Name: header.Name,
			Type: typeName,
			TTL:  header.Ttl,
			Data: data,
		})
	}

	return result
}

type RuleItem struct {
	Type    string `json:"type"`
	Payload string `json:"payload"`
	Proxy   string `json:"proxy"`
}

type RulePage struct {
	Total int        `json:"total"`
	Rules []RuleItem `json:"rules"`
}

// QueryRules 按 keyword 过滤（type/payload/proxy 包含匹配，不区分大小写）后分页。
func QueryRules(keyword string, offset int, limit int) *RulePage {
	if offset < 0 {
		offset = 0
	}

	if limit <= 0 {
		limit = 100
	}

	if limit > 200 {
		limit = 200
	}

	keyword = strings.ToLower(strings.TrimSpace(keyword))

	filtered := make([]RuleItem, 0)

	for _, rule := range tunnel.Rules() {
		item := RuleItem{
			Type:    rule.RuleType().String(),
			Payload: rule.Payload(),
			Proxy:   rule.Adapter(),
		}

		if keyword != "" &&
			!strings.Contains(strings.ToLower(item.Type), keyword) &&
			!strings.Contains(strings.ToLower(item.Payload), keyword) &&
			!strings.Contains(strings.ToLower(item.Proxy), keyword) {
			continue
		}

		filtered = append(filtered, item)
	}

	page := &RulePage{Total: len(filtered), Rules: []RuleItem{}}

	if offset < len(filtered) {
		end := offset + limit
		if end > len(filtered) {
			end = len(filtered)
		}

		page.Rules = filtered[offset:end]
	}

	return page
}

// UpdateGeoDatabases 按配置 geox-url 在线更新 GEO 数据库，错误原样回传。
func UpdateGeoDatabases() error {
	return updater.UpdateGeoDatabases()
}

func QueryMemory() uint64 {
	return statistic.DefaultManager.Memory()
}
