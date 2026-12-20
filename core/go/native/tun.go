package main

//#include "bridge.h"
import "C"

import (
	"context"
	"io"
	"sync"
	"sync/atomic"
	"unsafe"

	"golang.org/x/sync/semaphore"

	"lucky/app"
	"lucky/tun"
)

var rTunLock sync.Mutex
var rTun *remoteTun

type remoteTun struct {
	closer   io.Closer
	callback unsafe.Pointer

	closed atomic.Bool
	limit  *semaphore.Weighted
}

// enter 占一个回调名额；已关闭时当场归还并返回 ok=false，
// 调用方拿到 ok=true 后必须 defer release() 归还。close 的 Acquire(4) 不走这里。
func (t *remoteTun) enter() (release func(), ok bool) {
	_ = t.limit.Acquire(context.Background(), 1)

	if t.closed.Load() {
		t.limit.Release(1)

		return nil, false
	}

	return func() { t.limit.Release(1) }, true
}

func (t *remoteTun) markSocket(fd int) {
	release, ok := t.enter()
	if !ok {
		return
	}
	defer release()

	C.mark_socket(t.callback, C.int(fd))
}

func (t *remoteTun) querySocketUid(protocol int, source, target string) int {
	release, ok := t.enter()
	if !ok {
		return -1
	}
	defer release()

	return int(C.query_socket_uid(t.callback, C.int(protocol), C.CString(source), C.CString(target)))
}

func (t *remoteTun) close() {
	// 先置 closed，新进来的回调直接返回，不再排队等信号量；
	// 之后等已在飞的回调全部返回才能 release_object，
	// 否则 Kotlin 对象被删时回调还在用它（use-after-free）。
	// 若某个回调本身永久卡住（protect/querySocketUid 不返回），
	// 这里仍会一直等——强行超时释放有崩溃风险，需真机确认
	// 回调是否真的会卡，再决定要不要加超时泄漏式放弃。
	t.closed.Store(true)

	_ = t.limit.Acquire(context.TODO(), 4)
	defer t.limit.Release(4)

	if t.closer != nil {
		_ = t.closer.Close()
	}

	app.ApplyTunContext(nil, nil)

	C.release_object(t.callback)
}

//export startTun
func startTun(fd C.int, stack, gateway, portal, dns C.c_string, callback unsafe.Pointer) C.int {
	rTunLock.Lock()
	defer rTunLock.Unlock()

	if rTun != nil {
		rTun.close()
		rTun = nil
	}

	f := int(fd)
	s := C.GoString(stack)
	g := C.GoString(gateway)
	p := C.GoString(portal)
	d := C.GoString(dns)

	remote := &remoteTun{callback: callback, limit: semaphore.NewWeighted(4)}

	app.ApplyTunContext(remote.markSocket, remote.querySocketUid)

	closer, err := tun.Start(f, s, g, p, d)
	if err != nil {
		remote.close()

		return 1
	}

	remote.closer = closer

	rTun = remote

	return 0
}

//export stopTun
func stopTun() {
	rTunLock.Lock()
	defer rTunLock.Unlock()

	if rTun != nil {
		rTun.close()
		rTun = nil
	}
}
