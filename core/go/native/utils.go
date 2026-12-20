package main

//#include "bridge.h"
import "C"

import (
	"encoding/json"
	"unsafe"

	"github.com/metacubex/mihomo/log"
)

func marshalJson(obj any) *C.char {
	res, err := json.Marshal(obj)
	if err != nil {
		// 不能返回 nil：多数 C 调用方不判空会直接崩；"null" 至少是合法 JSON。
		log.Errorln("Marshal json: %s", err.Error())

		return C.CString("null")
	}

	return C.CString(string(res))
}

func marshalString(s string) *C.char {
	return C.CString(s)
}

func marshalError(err error) *C.char {
	if err == nil {
		return nil
	}

	return C.CString(err.Error())
}

// completeAndRelease 回调 Kotlin 后释放 global ref；fetch 走 fetch_complete，
// 其余走 complete，两条通道的回调接口不同，不能合并成一个 C 函数。
func completeAndRelease(obj unsafe.Pointer, err error, fetch bool) {
	if fetch {
		C.fetch_complete(obj, marshalError(err))
	} else {
		C.complete(obj, marshalError(err))
	}

	C.release_object(obj)
}
