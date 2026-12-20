package main

//#include "bridge.h"
import "C"

import (
	"errors"
	"unsafe"

	"lucky/app"

	"github.com/metacubex/mihomo/log"
)

func openRemoteContent(url string) (int, error) {
	u := C.CString(url)
	e := (*C.char)(C.malloc(1024))
	if u == nil || e == nil {
		C.free(unsafe.Pointer(u))
		C.free(unsafe.Pointer(e))

		return -1, errors.New("out of memory")
	}

	log.Debugln("Open remote url: %s", url)

	defer C.free(unsafe.Pointer(e))
	// u 由 bridge.c 的 open_content 释放

	fd := C.open_content(u, e, 1024)

	if fd < 0 {
		return -1, errors.New(C.GoString(e))
	}

	return int(fd), nil
}

//export notifyDnsChanged
func notifyDnsChanged(dnsList C.c_string) {
	d := C.GoString(dnsList)

	app.NotifyDnsChanged(d)
}

//export notifyInstalledAppsChanged
func notifyInstalledAppsChanged(uids C.c_string) {
	u := C.GoString(uids)

	app.NotifyInstallAppsChanged(u)
}

//export notifyTimeZoneChanged
func notifyTimeZoneChanged(name C.c_string, offset C.int) {
	app.NotifyTimeZoneChanged(C.GoString(name), int(offset))
}

func init() {
	app.ApplyContentContext(openRemoteContent)
}
