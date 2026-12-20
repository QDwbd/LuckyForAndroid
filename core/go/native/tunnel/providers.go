package tunnel

import (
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

		result = append(result, &Provider{
			Name:        p.Name(),
			VehicleType: p.VehicleType().String(),
			Type:        p.Type().String(),
			UpdatedAt:   updatedAtMillis,
		})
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
