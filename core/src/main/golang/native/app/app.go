package app

import (
	"strconv"
	"strings"
	"sync/atomic"
	"time"
)

var appVersionName string
var platformVersion int

// installedAppsUid is written by NotifyInstallAppsChanged and read by
// QueryAppByUid (called per connection from delegate/init.go) on different
// goroutines, so the map is swapped atomically instead of reassigned.
// A nil pointer means no list has been installed yet.
var installedAppsUid atomic.Pointer[map[int]string]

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
	uids := make(map[int]string, strings.Count(uidList, ",")+1)

	for _, item := range strings.Split(uidList, ",") {
		// Package names cannot contain ':', so exactly one colon means
		// "uid:package". strings.Cut keeps that requirement without
		// allocating a slice per item.
		uidStr, pkg, ok := strings.Cut(item, ":")
		if !ok || strings.Contains(pkg, ":") {
			continue
		}

		uid, err := strconv.Atoi(uidStr)
		if err != nil {
			continue
		}

		uids[uid] = pkg
	}

	installedAppsUid.Store(&uids)
}

func QueryAppByUid(uid int) string {
	uids := installedAppsUid.Load()
	if uids == nil {
		return ""
	}

	return (*uids)[uid]
}

func NotifyTimeZoneChanged(name string, offset int) {
	time.Local = time.FixedZone(name, offset)
}