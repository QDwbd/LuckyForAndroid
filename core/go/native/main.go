package main

/*
#cgo LDFLAGS: -llog

#include "bridge.h"
*/
import "C"

import (
	"runtime"
	"runtime/debug"
	"sync"

	"lucky/config"
	"lucky/delegate"
	"lucky/tunnel"

	"github.com/metacubex/mihomo/log"
)

func main() {
	panic("Stub!")
}

// load/reset/fetch 共用一把锁串行化：三者都会改全局配置状态
// （hub.ApplyConfig、provider 文件、统计清零），并发跑可能出现
// 旧配置后应用覆盖新配置、stop 后 load 又把配置应用回去等问题。
// 锁内不回调 Kotlin 的 complete（在锁外调用），fetch 的进度回调
// 只更新 UI、不重入这三个入口，不会死锁。代价是 fetch 下载期间
// reset/load 要排队等它结束（单文件 60 秒超时封顶）。
var opMu sync.Mutex

//export coreInit
func coreInit(home, versionName, gitVersion C.c_string, sdkVersion C.int) {
	h := C.GoString(home)
	v := C.GoString(versionName)
	g := C.GoString(gitVersion)
	s := int(sdkVersion)

	delegate.Init(h, v, g, s)

	reset()
}

//export reset
func reset() {
	opMu.Lock()
	defer opMu.Unlock()

	config.LoadDefault()
	tunnel.ResetStatistic()
	tunnel.CloseAllConnections()

	doGC()
}

func doGC() {
	runtime.GC()
	debug.FreeOSMemory()
}

//export forceGc
func forceGc() {
	go func() {
		log.Infoln("[APP] request force GC")

		doGC()
	}()
}
