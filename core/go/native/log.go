package main

//#include "bridge.h"
import "C"

import (
	"strings"
	"sync"
	"time"
	"unsafe"

	"github.com/metacubex/mihomo/log"
)

type message struct {
	Level   string `json:"level"`
	Message string `json:"message"`
	Time    int64  `json:"time"`
}

func init() {
	go func() {
		sub := log.Subscribe()
		defer log.UnSubscribe(sub)

		for msg := range sub {
			cPayload := C.CString(msg.Payload)

			switch msg.LogLevel {
			case log.INFO:
				C.log_write(C.ANDROID_LOG_INFO, cPayload)
			case log.ERROR:
				C.log_write(C.ANDROID_LOG_ERROR, cPayload)
			case log.WARNING:
				C.log_write(C.ANDROID_LOG_WARN, cPayload)
			case log.DEBUG:
				C.log_write(C.ANDROID_LOG_DEBUG, cPayload)
			case log.SILENT:
				C.log_write(C.ANDROID_LOG_VERBOSE, cPayload)
			}
		}
	}()
}

// 日志页同时只有一个订阅者。新订阅顶掉旧的，Kotlin 取消时也可调
// unsubscribeLogcat 显式退订；否则旧 goroutine 要等下一条合格日志
// 送达失败才释放，没日志时就一直泄漏（订阅、goroutine、global ref）。
// 不用定时探活：探活消息会进 UI 日志列表，凭空多出空行。
var logcatMu sync.Mutex
var logcatDone chan struct{}

//export subscribeLogcat
func subscribeLogcat(remote unsafe.Pointer) {
	done := make(chan struct{})

	logcatMu.Lock()
	if logcatDone != nil {
		close(logcatDone)
	}
	logcatDone = done
	logcatMu.Unlock()

	go func(remote unsafe.Pointer, done chan struct{}) {
		sub := log.Subscribe()
		defer log.UnSubscribe(sub)
		defer C.release_object(remote)

		for {
			select {
			case <-done:
				return
			case msg, ok := <-sub:
				if !ok {
					return
				}
				if msg.LogLevel < log.Level() && !strings.HasPrefix(msg.Payload, "[APP]") {
					continue
				}

				rMsg := &message{
					Level:   msg.LogLevel.String(),
					Message: msg.Payload,
					Time:    time.Now().UnixNano() / 1000 / 1000,
				}

				if C.logcat_received(remote, marshalJson(rMsg)) != 0 {
					log.Debugln("Logcat subscriber closed")

					return
				}
			}
		}
	}(remote, done)

	log.Infoln("[APP] Logcat level: %s", log.Level().String())
}

//export unsubscribeLogcat
func unsubscribeLogcat() {
	logcatMu.Lock()
	defer logcatMu.Unlock()

	if logcatDone != nil {
		close(logcatDone)
		logcatDone = nil
	}
}
