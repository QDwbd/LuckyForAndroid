package config

import (
	"os"
	"sync"
	"time"

	"github.com/metacubex/mihomo/component/updater"
	C "github.com/metacubex/mihomo/constant"
	"github.com/metacubex/mihomo/log"
)

var (
	geoMu       sync.Mutex
	geoStop     chan struct{}
	geoInterval int
)

func applyGeoAutoUpdate(enabled bool, intervalHours int) {
	geoMu.Lock()
	defer geoMu.Unlock()

	if !enabled || intervalHours <= 0 {
		if enabled {
			log.Warnln("[GEO] Invalid geo-update-interval: %d, auto update disabled", intervalHours)
		}
		stopGeoUpdaterLocked()
		return
	}

	if geoStop != nil && geoInterval == intervalHours {
		return
	}

	stopGeoUpdaterLocked()

	stop := make(chan struct{})
	geoStop = stop
	geoInterval = intervalHours

	log.Infoln("[GEO] Auto update every %d hours", intervalHours)
	go geoUpdateLoop(stop, intervalHours)
}

func stopGeoUpdaterLocked() {
	if geoStop != nil {
		close(geoStop)
		geoStop = nil
		geoInterval = 0
	}
}

func geoUpdateLoop(stop chan struct{}, intervalHours int) {
	interval := time.Duration(intervalHours) * time.Hour

	if lastUpdate, ok := geoLastUpdate(); !ok || lastUpdate.Add(interval).Before(time.Now()) {
		updateGeoDatabases()
	}

	ticker := time.NewTicker(interval)
	defer ticker.Stop()

	for {
		select {
		case <-stop:
			return
		case <-ticker.C:
			updateGeoDatabases()
		}
	}
}

func updateGeoDatabases() {
	if err := updater.UpdateGeoDatabases(); err != nil {
		log.Warnln("[GEO] Auto update GEO database error: %s", err.Error())
	}
}

func geoLastUpdate() (time.Time, bool) {
	var oldest time.Time
	found := false

	for _, path := range []string{C.Path.GeoIP(), C.Path.MMDB(), C.Path.ASN(), C.Path.GeoSite()} {
		info, err := os.Stat(path)
		if err != nil {
			continue
		}
		if !found || info.ModTime().Before(oldest) {
			oldest = info.ModTime()
			found = true
		}
	}

	return oldest, found
}
