package tunnel

import (
	"encoding/json"
	"errors"
	"fmt"
	"time"

	"github.com/metacubex/mihomo/constant/provider"
	"github.com/metacubex/mihomo/log"
	"github.com/metacubex/mihomo/tunnel"
)

var errInvalidType = errors.New("invalid type")

type Provider struct {
	Name        string `json:"name"`
	VehicleType string `json:"vehicleType"`
	Type        string `json:"type"`
	UpdatedAt   int64  `json:"updatedAt"`
	// proxy-provider 订阅流量/到期（无则为 0）
	Upload   int64 `json:"upload"`
	Download int64 `json:"download"`
	Total    int64 `json:"total"`
	Expire   int64 `json:"expire"`
	// rule-provider 条数与 behavior；proxy-provider 节点数
	RuleCount  int    `json:"ruleCount"`
	Behavior   string `json:"behavior"`
	ProxyCount int    `json:"proxyCount"`
}

type updatableProvider interface {
	UpdatedAt() time.Time
}

func appendProviders[T provider.Provider](dst []provider.Provider, src map[string]T) []provider.Provider {
	for _, p := range src {
		if p.VehicleType() == provider.Compatible {
			continue
		}

		dst = append(dst, p)
	}

	return dst
}

func QueryProviders() []*Provider {
	r := tunnel.RuleProviders()
	p := tunnel.Providers()

	providers := make([]provider.Provider, 0, len(r)+len(p))
	providers = appendProviders(providers, r)
	providers = appendProviders(providers, p)

	result := make([]*Provider, 0, len(providers))

	for _, p := range providers {
		updatedAt := time.Time{}

		if s, ok := p.(updatableProvider); ok {
			updatedAt = s.UpdatedAt()
		}

		updatedAtMillis := int64(0)
		if !updatedAt.IsZero() {
			updatedAtMillis = updatedAt.UnixMilli()
		}

		item := &Provider{
			Name:        p.Name(),
			VehicleType: p.VehicleType().String(),
			Type:        p.Type().String(),
			UpdatedAt:   updatedAtMillis,
		}
		if rp, ok := p.(provider.RuleProvider); ok {
			item.RuleCount = rp.Count()
			item.Behavior = rp.Behavior().String()
		}
		if pp, ok := p.(provider.ProxyProvider); ok {
			item.ProxyCount = len(pp.Proxies())
			// subscriptionInfo 只在 MarshalJSON 里暴露，借它取
			if raw, err := json.Marshal(pp); err == nil {
				var m struct {
					SubscriptionInfo *struct {
						Upload   int64
						Download int64
						Total    int64
						Expire   int64
					} `json:"subscriptionInfo"`
				}
				if json.Unmarshal(raw, &m) == nil && m.SubscriptionInfo != nil {
					item.Upload = m.SubscriptionInfo.Upload
					item.Download = m.SubscriptionInfo.Download
					item.Total = m.SubscriptionInfo.Total
					item.Expire = m.SubscriptionInfo.Expire
				}
			}
		}
		result = append(result, item)
	}

	return result
}

func UpdateProvider(t string, name string) error {
	err := errInvalidType

	switch t {
	case "Rule":
		err = updateProvider(tunnel.RuleProviders()[name], name)
	case "Proxy":
		err = updateProvider(tunnel.Providers()[name], name)
	}

	if err != nil {
		log.Warnln("Updating provider %s: %s", name, err.Error())
	}

	return err
}

func updateProvider(p provider.Provider, name string) error {
	if p == nil {
		return fmt.Errorf("%s not found", name)
	}

	return p.Update()
}
