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

	if name == timeZoneName && offset == timeZoneOffset {
		return
	}
	timeZoneName = name
	timeZoneOffset = offset

	if loc, err := time.LoadLocation(name); err == nil {
		time.Local = loc

		return
	}

	time.Local = time.FixedZone(name, offset)
}
