package app

import (
	"sync"

	"github.com/dlclark/regexp2"

	"github.com/metacubex/mihomo/log"
)

var uiSubtitlePattern *regexp2.Regexp
var uiSubtitlePatternMu sync.RWMutex

func ApplySubtitlePattern(pattern string) {
	if pattern == "" {
		uiSubtitlePatternMu.Lock()
		uiSubtitlePattern = nil
		uiSubtitlePatternMu.Unlock()

		return
	}

	uiSubtitlePatternMu.RLock()
	o := uiSubtitlePattern
	uiSubtitlePatternMu.RUnlock()

	if o != nil && o.String() == pattern {
		return
	}

	reg, err := regexp2.Compile(pattern, regexp2.IgnoreCase|regexp2.Compiled)
	if err != nil {
		reg = nil

		log.Warnln("Compile ui-subtitle-pattern: %s", err.Error())
	}

	uiSubtitlePatternMu.Lock()
	uiSubtitlePattern = reg
	uiSubtitlePatternMu.Unlock()
}

func SubtitlePattern() *regexp2.Regexp {
	uiSubtitlePatternMu.RLock()
	defer uiSubtitlePatternMu.RUnlock()

	return uiSubtitlePattern
}
