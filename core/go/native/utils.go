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

func completeAndRelease(obj unsafe.Pointer, err error, fetch bool) {
	if fetch {
		C.fetch_complete(obj, marshalError(err))
	} else {
		C.complete(obj, marshalError(err))
	}

	C.release_object(obj)
}
