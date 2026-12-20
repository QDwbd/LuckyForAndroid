package app

import (
	"strconv"
	"strings"
	"sync"
	"time"
)

var appVersionName string
var platformVersion int
var installedAppsUid = map[int]string{}
var installedAppsUidMu sync.RWMutex

func ApplyVersionName(versionName string) {
	appVersionName = versionName
}

func ApplyPlatformVersion(version int) {
	platformVersion = version
}

func VersionName() string {
	return appVersionName
}

func PlatformVersion() int {
	return platformVersion
}

func NotifyInstallAppsChanged(uidList string) {
	uids := map[int]string{}

	for _, item := range strings.Split(uidList, ",") {
		kv := strings.Split(item, ":")
		if len(kv) == 2 {
			uid, err := strconv.Atoi(kv[0])
			if err != nil {
				continue
			}

			uids[uid] = kv[1]
		}
	}

	installedAppsUidMu.Lock()
	defer installedAppsUidMu.Unlock()

	installedAppsUid = uids
}

func QueryAppByUid(uid int) string {
	installedAppsUidMu.RLock()
	defer installedAppsUidMu.RUnlock()

	return installedAppsUid[uid]
}

var timeZoneMu sync.Mutex
var timeZoneName string
var timeZoneOffset int

func NotifyTimeZoneChanged(name string, offset int) {
	timeZoneMu.Lock()
	defer timeZoneMu.Unlock()

	// 同一个时区重复通知不重复赋值：time.Local 的赋值与并发读取之间
	// 没有同步（Go 标准库就这么设计的），赋值越少越好。Location 本身
	// 不可变，指针赋值在 arm64 上是原子的，读者只会看到旧的或新的。
	if name == timeZoneName && offset == timeZoneOffset {
		return
	}
	timeZoneName = name
	timeZoneOffset = offset

	// 优先按名字加载：Android 上 Go 能读系统 tzdata
	// （/system/usr/share/zoneinfo/tzdata），带夏令时规则。
	// 加载不了（如 GMT+08:00 这类自定义 id）才退回固定偏移；
	// 注意 offset 是 Kotlin 传的 rawOffset、不含夏令时，
	// 退回路径在夏令时期间会差一小时，Go 侧无从得知。
	if loc, err := time.LoadLocation(name); err == nil {
		time.Local = loc

		return
	}

	time.Local = time.FixedZone(name, offset)
}
