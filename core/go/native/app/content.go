package app

import (
	"errors"
	"os"
	"syscall"
)

var openContentImpl = func(url string) (int, error) {
	return -1, errors.New("not implement")
}

func OpenContent(url string) (*os.File, error) {
	fd, err := openContentImpl(url)

	if err != nil {
		return nil, err
	}

	// 必须非阻塞：否则 os.File 走不了 Go 的 poller，SetReadDeadline
	// 失效，content provider 卡住时读取 goroutine 永久阻塞、60 秒
	// 超时形同虚设。设不上就报错，别带着隐患继续读。
	if err := syscall.SetNonblock(fd, true); err != nil {
		_ = syscall.Close(fd)

		return nil, err
	}

	return os.NewFile(uintptr(fd), "fd"), nil
}

func ApplyContentContext(openContent func(string) (int, error)) {
	openContentImpl = openContent
}
