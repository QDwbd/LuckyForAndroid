package config

import (
	"os"
	P "path"
	"sync"

	"github.com/metacubex/mihomo/constant"
	"github.com/metacubex/mihomo/log"
)

type OverrideSlot int

const (
	OverrideSlotPersist OverrideSlot = iota
	OverrideSlotSession
)

const defaultOverride = `{}`

var sessionOverride = defaultOverride

var overrideMu sync.Mutex

func overridePersistPath() string {
	return constant.Path.Resolve("override.json")
}

func ReadOverride(slot OverrideSlot) string {
	overrideMu.Lock()
	defer overrideMu.Unlock()

	switch slot {
	case OverrideSlotPersist:
		buf, err := os.ReadFile(overridePersistPath())
		if err != nil {
			return defaultOverride
		}

		return string(buf)
	case OverrideSlotSession:
		return sessionOverride
	}

	return ""
}

func WriteOverride(slot OverrideSlot, content string) {
	overrideMu.Lock()
	defer overrideMu.Unlock()

	switch slot {
	case OverrideSlotPersist:
		if err := writeOverridePersist(content); err != nil {
			log.Warnln("Write override: %s", err.Error())
		}
	case OverrideSlotSession:
		sessionOverride = content
	}
}

func writeOverridePersist(content string) error {
	path := overridePersistPath()
	dir := P.Dir(path)

	if err := os.MkdirAll(dir, 0700); err != nil {
		return err
	}

	tmp, err := os.CreateTemp(dir, ".override-*.tmp")
	if err != nil {
		return err
	}

	tmpName := tmp.Name()

	closed := false
	done := false

	defer func() {
		if !closed {
			_ = tmp.Close()
		}
		if !done {
			_ = os.Remove(tmpName)
		}
	}()

	if _, err := tmp.WriteString(content); err != nil {
		return err
	}

	if err := tmp.Chmod(0600); err != nil {
		return err
	}

	if err := tmp.Sync(); err != nil {
		return err
	}

	err = tmp.Close()
	closed = true
	if err != nil {
		return err
	}

	if err := os.Rename(tmpName, path); err != nil {
		return err
	}

	done = true

	return nil
}

func ClearOverride(slot OverrideSlot) {
	overrideMu.Lock()
	defer overrideMu.Unlock()

	switch slot {
	case OverrideSlotPersist:
		_ = os.Remove(overridePersistPath())
	case OverrideSlotSession:
		sessionOverride = defaultOverride
	}
}
