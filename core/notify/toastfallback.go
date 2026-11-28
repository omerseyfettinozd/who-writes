package notify

import (
	"encoding/xml"
	"log/slog"
	"strings"
	"sync"
)

// windowsToastBackend abstracts the Windows toast calls so windowsNotifier can
// be unit tested without a live Windows Notification Platform.
type windowsToastBackend interface {
	Show(xmlContent, tag, group string, expireUniversalTime *int64) error
	Remove(tag, group string) error
	Close() error
}

// resilientToastBackend wraps a primary (WinRT) backend and a show-only
// fallback. If the primary is nil (initialization failed) or its Show fails at
// runtime, it switches permanently to the fallback. With the fallback active,
// Remove is a no-op because the fallback cannot replace or remove toasts.
type resilientToastBackend struct {
	log *slog.Logger

	mu       sync.Mutex
	primary  windowsToastBackend // nil once the fallback is active
	fallback windowsToastBackend
}

// newResilientToastBackend returns a backend that starts on primary. A nil
// primary starts directly on the fallback.
func newResilientToastBackend(primary, fallback windowsToastBackend, log *slog.Logger) *resilientToastBackend {
	return &resilientToastBackend{
		log:      loggerOrDiscard(log),
		primary:  primary,
		fallback: fallback,
	}
}

func (r *resilientToastBackend) Show(xmlContent, tag, group string, expire *int64) error {
	r.mu.Lock()
	defer r.mu.Unlock()

	if r.primary != nil {
		err := r.primary.Show(xmlContent, tag, group, expire)
		if err == nil {
			return nil
		}
		r.log.Warn("windows winrt toast show failed; switching permanently to go-toast fallback", "err", err)
		_ = r.primary.Close()
		r.primary = nil
	}
	return r.fallback.Show(xmlContent, tag, group, expire)
}

func (r *resilientToastBackend) Remove(tag, group string) error {
	r.mu.Lock()
	defer r.mu.Unlock()

	if r.primary == nil {
		r.log.Debug("windows toast fallback active; dismiss is a no-op", "tag", tag, "group", group)
		return nil
	}
	return r.primary.Remove(tag, group)
}

func (r *resilientToastBackend) Close() error {
	r.mu.Lock()
	defer r.mu.Unlock()

	var first error
	if r.primary != nil {
		first = r.primary.Close()
		r.primary = nil
	}
	if err := r.fallback.Close(); err != nil && first == nil {
		first = err
	}
	return first
}

// toastContent is the title/body/audio subset of a toast XML document, which
// is all the show-only fallback can express.
type toastContent struct {
	Title  string
	Body   string
	Silent bool
}

// parseToastContent extracts title, body, and silent audio from XML produced
// by buildToastXML. The first <text> is the title and the second the body; a
// lone <text> becomes the title.
func parseToastContent(xmlContent string) (toastContent, error) {
	var doc struct {
		Texts []string `xml:"visual>binding>text"`
		Audio *struct {
			Silent string `xml:"silent,attr"`
		} `xml:"audio"`
	}
	if err := xml.Unmarshal([]byte(xmlContent), &doc); err != nil {
		return toastContent{}, err
	}
	var c toastContent
	if len(doc.Texts) > 0 {
		c.Title = doc.Texts[0]
	}
	if len(doc.Texts) > 1 {
		c.Body = doc.Texts[1]
	}
	c.Silent = doc.Audio != nil && strings.EqualFold(doc.Audio.Silent, "true")
	return c, nil
}
