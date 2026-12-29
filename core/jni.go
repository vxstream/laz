package main

/*
#include <jni.h>
#include <stdlib.h>
static jsize laz_len(JNIEnv *e, jbyteArray a) { return a ? (*e)->GetArrayLength(e, a) : 0; }
static void laz_get(JNIEnv *e, jbyteArray a, jsize n, void *p) { (*e)->GetByteArrayRegion(e, a, 0, n, (jbyte*)p); }
static jbyteArray laz_new(JNIEnv *e, const void *p, jsize n) {
	jbyteArray a = (*e)->NewByteArray(e, n);
	if (a && n) (*e)->SetByteArrayRegion(e, a, 0, n, (const jbyte*)p);
	return a;
}
*/
import "C"

import (
	"encoding/json"
	"fmt"
	"time"
	"unsafe"

	xlog "github.com/xtls/xray-core/common/log"
	"github.com/xtls/xray-core/core"
)

// Строки гоняем байтами UTF-8: NewStringUTF ломается на эмодзи-флагах.
func in(e *C.JNIEnv, a C.jbyteArray) []byte {
	n := C.laz_len(e, a)
	if n == 0 {
		return nil
	}
	b := make([]byte, int(n))
	C.laz_get(e, a, n, unsafe.Pointer(&b[0]))
	return b
}
func out(e *C.JNIEnv, b []byte) C.jbyteArray {
	if len(b) == 0 {
		return C.laz_new(e, nil, 0)
	}
	return C.laz_new(e, unsafe.Pointer(&b[0]), C.jsize(len(b)))
}
func errb(err error) []byte {
	if err == nil {
		return nil
	}
	return []byte(err.Error())
}
func guard(res *[]byte) {
	if r := recover(); r != nil {
		*res = []byte(fmt.Sprint("panic: ", r))
	}
}

//export Java_app_laz_core_Native_init
func Java_app_laz_core_Native_init(e *C.JNIEnv, _ C.jclass, dir C.jbyteArray) {
	initCore(string(in(e, dir)))
}

//export Java_app_laz_core_Native_version
func Java_app_laz_core_Native_version(e *C.JNIEnv, _ C.jclass) C.jbyteArray {
	return out(e, []byte(core.Version()))
}

//export Java_app_laz_core_Native_start
func Java_app_laz_core_Native_start(e *C.JNIEnv, _ C.jclass, cfg C.jbyteArray, fd C.jint) C.jbyteArray {
	c := in(e, cfg)
	var res []byte
	func() { defer guard(&res); res = errb(startCore(c, int(fd))) }()
	return out(e, res)
}

//export Java_app_laz_core_Native_stop
func Java_app_laz_core_Native_stop(e *C.JNIEnv, _ C.jclass) { stopCore() }

//export Java_app_laz_core_Native_validate
func Java_app_laz_core_Native_validate(e *C.JNIEnv, _ C.jclass, cfg C.jbyteArray) C.jbyteArray {
	c := in(e, cfg)
	var res []byte
	func() { defer guard(&res); res = errb(validate(c)) }()
	return out(e, res)
}

//export Java_app_laz_core_Native_stats
func Java_app_laz_core_Native_stats(e *C.JNIEnv, _ C.jclass) C.jbyteArray {
	b, _ := json.Marshal(readStats())
	return out(e, b)
}

//export Java_app_laz_core_Native_logs
func Java_app_laz_core_Native_logs(e *C.JNIEnv, _ C.jclass, since C.jlong) C.jbyteArray {
	return out(e, logs.since(int64(since)))
}

//export Java_app_laz_core_Native_logLevel
func Java_app_laz_core_Native_logLevel(e *C.JNIEnv, _ C.jclass, l C.jint) {
	logs.level = xlog.Severity(l)
}

//export Java_app_laz_core_Native_pingOpen
func Java_app_laz_core_Native_pingOpen(e *C.JNIEnv, _ C.jclass, req C.jbyteArray) C.jlong {
	id, err := pingOpen(in(e, req))
	if err != nil {
		return 0
	}
	return C.jlong(id)
}

//export Java_app_laz_core_Native_pingNext
func Java_app_laz_core_Native_pingNext(e *C.JNIEnv, _ C.jclass, id C.jlong) C.jbyteArray {
	b := pingNext(int64(id), 500*time.Millisecond)
	if b == nil {
		return 0
	}
	return out(e, b)
}

//export Java_app_laz_core_Native_pingClose
func Java_app_laz_core_Native_pingClose(e *C.JNIEnv, _ C.jclass, id C.jlong) { pingClose(int64(id)) }

//export Java_app_laz_core_Native_fetch
func Java_app_laz_core_Native_fetch(e *C.JNIEnv, _ C.jclass, req C.jbyteArray) C.jbyteArray {
	b, _ := json.Marshal(fetch(in(e, req)))
	return out(e, b)
}

//export Java_app_laz_core_Native_geoCodes
func Java_app_laz_core_Native_geoCodes(e *C.JNIEnv, _ C.jclass, f C.jbyteArray) C.jbyteArray {
	return out(e, geoCodes(string(in(e, f))))
}
