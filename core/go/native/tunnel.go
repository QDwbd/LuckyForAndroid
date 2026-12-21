package main

//#include "bridge.h"
import "C"

import (
	"unsafe"

	"lucky/app"
	"lucky/tunnel"
)

//export queryTunnelState
func queryTunnelState() *C.char {
	mode := tunnel.QueryMode()

	response := &struct {
		Mode string `json:"mode"`
	}{mode}

	return marshalJson(response)
}

//export queryNow
func queryNow(upload, download *C.uint64_t) {
	up, down := tunnel.Now()

	*upload = C.uint64_t(up)
	*download = C.uint64_t(down)
}

//export queryTotal
func queryTotal(upload, download *C.uint64_t) {
	up, down := tunnel.Total()

	*upload = C.uint64_t(up)
	*download = C.uint64_t(down)
}

//export queryDashboard
func queryDashboard() *C.char {
	return marshalJson(tunnel.QueryDashboard())
}

//export queryConnections
func queryConnections() *C.char {
	return marshalJson(tunnel.QueryConnections())
}

//export closeConnection
func closeConnection(id C.c_string) C.int {
	if tunnel.CloseConnection(C.GoString(id)) {
		return 1
	}

	return 0
}

//export queryGroupNames
func queryGroupNames(excludeNotSelectable C.int) *C.char {
	return marshalJson(tunnel.QueryProxyGroupNames(excludeNotSelectable != 0))
}

//export queryGroup
func queryGroup(name C.c_string, sortMode C.c_string) *C.char {
	n := C.GoString(name)
	s := C.GoString(sortMode)

	mode := tunnel.Default

	switch s {
	case "Title":
		mode = tunnel.Title
	case "Delay":
		mode = tunnel.Delay
	}

	response := tunnel.QueryProxyGroup(n, mode, app.SubtitlePattern())

	if response == nil {
		return nil
	}

	return marshalJson(response)
}

//export healthCheck
func healthCheck(completable unsafe.Pointer, name C.c_string) {
	go func(name string) {
		completeAndRelease(completable, tunnel.HealthCheck(name), false)
	}(C.GoString(name))
}

//export patchSelector
func patchSelector(selector, name C.c_string) C.int {
	s := C.GoString(selector)
	n := C.GoString(name)

	if tunnel.PatchSelector(s, n) {
		return 1
	}

	return 0
}

//export queryProviders
func queryProviders() *C.char {
	return marshalJson(tunnel.QueryProviders())
}

//export updateProvider
func updateProvider(completable unsafe.Pointer, pType C.c_string, name C.c_string) {
	go func(pType, name string) {
		completeAndRelease(completable, tunnel.UpdateProvider(pType, name), false)
	}(C.GoString(pType), C.GoString(name))
}

//export closeAllConnections
func closeAllConnections() C.int {
	return C.int(tunnel.CloseAllConnections())
}

//export flushDnsCache
func flushDnsCache() {
	tunnel.FlushDnsCache()
}

//export updateGeoDatabases
func updateGeoDatabases(completable unsafe.Pointer) {
	go func() {
		completeAndRelease(completable, tunnel.UpdateGeoDatabases(), false)
	}()
}

//export queryMemory
func queryMemory() C.uint64_t {
	return C.uint64_t(tunnel.QueryMemory())
}

//export delayTest
func delayTest(name, url C.c_string, timeoutMs C.int) C.int {
	delay, err := tunnel.DelayTest(C.GoString(name), C.GoString(url), int(timeoutMs))
	if err != nil {
		return -1
	}
	return C.int(delay)
}

//export resetSelector
func resetSelector(name C.c_string) C.int {
	if tunnel.ResetSelector(C.GoString(name)) {
		return 1
	}
	return 0
}

//export queryProxyDetail
func queryProxyDetail(name C.c_string) *C.char {
	detail := tunnel.QueryProxyDetail(C.GoString(name))
	if detail == nil {
		return nil
	}
	return marshalJson(detail)
}
