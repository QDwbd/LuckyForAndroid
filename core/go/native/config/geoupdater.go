package config

import (
	"os"
	"sync"
	"time"

	"github.com/metacubex/mihomo/component/updater"
	C "github.com/metacubex/mihomo/constant"
	"github.com/metacubex/mihomo/log"
)

// mihomo 的 updater.RegisterGeoUpdater 只在桌面版 main 里调用，embed 路径从不调用；
// 且它每次调用都新起一个无法停止的 ticker，重复 Load 会叠加多个定时器。
// 这里自己维护一个可停的定时器：参数没变不重注册，变了先停旧的再起新的，
// 关闭（或 LoadDefault/reset）时停掉。实际下载走 updater.UpdateGeoDatabases，
// 与手动「更新 GEO 数据库」同一条路径，内部有防并发标记。
var (
	geoMu       sync.Mutex
	geoStop     chan struct{}
	geoInterval int // 正在运行的间隔（小时），0 表示没在跑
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

	// 启动时先看数据库文件新旧：不存在或已超过间隔就立即更新一次，
	// 否则等满一个间隔（与上游 RegisterGeoUpdater 的行为一致）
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

// geoLastUpdate 返回现有 GEO 数据库文件里最旧的修改时间；一个都不存在时 ok=false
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
