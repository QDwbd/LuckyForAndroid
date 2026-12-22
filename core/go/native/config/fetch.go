package config

import (
	"context"
	"encoding/json"
	"fmt"
	"io"
	"net/http"
	U "net/url"
	"os"
	P "path"
	"runtime"
	"time"

	"lucky/app"

	mihomoHttp "github.com/metacubex/mihomo/component/http"
	"github.com/metacubex/mihomo/config"
	"github.com/metacubex/mihomo/log"
)

type status struct {
	Action      string   `json:"action"`
	Args        []string `json:"args"`
	Progress    int      `json:"progress"`
	MaxProgress int      `json:"max"`
}

func sendStatus(reportStatus func(string), action string, args []string, progress, maxProgress int) {
	bytes, _ := json.Marshal(&status{
		Action:      action,
		Args:        args,
		Progress:    progress,
		MaxProgress: maxProgress,
	})

	reportStatus(string(bytes))
}

func openUrl(ctx context.Context, url string) (io.ReadCloser, error) {
	response, err := mihomoHttp.HttpRequest(ctx, url, http.MethodGet, http.Header{"User-Agent": {"ClashMetaForAndroid/" + app.VersionName()}}, nil)

	if err != nil {
		return nil, err
	}

	if response.StatusCode < 200 || response.StatusCode > 299 {
		_ = response.Body.Close()

		return nil, fmt.Errorf("unexpected HTTP status %s", response.Status)
	}

	return response.Body, nil
}

func fetch(url *U.URL, file string) error {
	ctx, cancel := context.WithTimeout(context.Background(), 60*time.Second)
	defer cancel()

	var reader io.ReadCloser
	var err error

	switch url.Scheme {
	case "http", "https":
		reader, err = openUrl(ctx, url.String())
	case "content":
		reader, err = app.OpenContent(url.String())

		if err == nil {

			if f, ok := reader.(interface{ SetReadDeadline(time.Time) error }); ok {
				if deadline, ok := ctx.Deadline(); ok {
					_ = f.SetReadDeadline(deadline)
				}
			}
		}
	default:
		err = fmt.Errorf("unsupported scheme %s of %s", url.Scheme, url)
	}

	if err != nil {
		return err
	}

	defer reader.Close()

	dir := P.Dir(file)

	if err := os.MkdirAll(dir, 0700); err != nil {
		return err
	}

	tmp, err := os.CreateTemp(dir, ".tmp-*")
	if err != nil {
		return err
	}

	tmpName := tmp.Name()

	const maxFetchSize = 64 << 20
	var written int64
	written, err = io.Copy(tmp, io.LimitReader(reader, maxFetchSize+1))
	if err == nil && written > maxFetchSize {
		err = fmt.Errorf("download exceeds %d bytes", maxFetchSize)
	}
	if err == nil {
		err = tmp.Close()
	} else {
		_ = tmp.Close()
	}

	if err != nil {
		_ = os.Remove(tmpName)

		return err
	}

	if err := os.Rename(tmpName, file); err != nil {
		_ = os.Remove(tmpName)

		return err
	}

	return nil
}

func FetchAndValid(
	path string,
	url string,
	force bool,
	reportStatus func(string),
) error {
	configPath := P.Join(path, "config.yaml")

	if _, err := os.Stat(configPath); os.IsNotExist(err) || force {
		url, err := U.Parse(url)
		if err != nil {
			return err
		}

		sendStatus(reportStatus, "FetchConfiguration", []string{url.Host}, -1, -1)

		if err := fetch(url, configPath); err != nil {
			return err
		}
	}

	defer runtime.GC()

	rawCfg, err := UnmarshalAndPatch(path)
	if err != nil {
		return err
	}

	var providerErr error

	forEachProviders(rawCfg, func(index int, total int, name string, provider map[string]any, prefix string) {
		sendStatus(reportStatus, "FetchProviders", []string{name}, index, total)

		u, uok := provider["url"]
		p, pok := provider["path"]

		if !uok || !pok {
			return
		}

		us, uok := u.(string)
		ps, pok := p.(string)

		if !uok || !pok {
			return
		}

		if info, err := os.Stat(ps); err == nil && info.Size() > 0 {
			return
		}

		url, err := U.Parse(us)
		if err != nil {
			log.Warnln("Fetch provider %s: %s", name, err.Error())
			if prefix == proxies && providerErr == nil {
				providerErr = fmt.Errorf("fetch provider %s: %w", name, err)
			}

			return
		}

		if err := fetch(url, ps); err != nil {
			log.Warnln("Fetch provider %s: %s", name, err.Error())
			if prefix == proxies && providerErr == nil {
				providerErr = fmt.Errorf("fetch provider %s: %w", name, err)
			}
		}
	})

	if providerErr != nil {
		return providerErr
	}

	sendStatus(reportStatus, "Verifying", []string{}, 0xffff, 0xffff)

	cfg, err := config.ParseRawConfig(rawCfg)
	if err != nil {
		return err
	}

	destroyProviders(cfg)

	return nil
}
