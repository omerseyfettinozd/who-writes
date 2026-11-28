//go:build windows

package notify

import (
	"fmt"

	toast "git.sr.ht/~jackmordaunt/go-toast/v2"
)

// goToastBackend is a show-only backend built on go-toast. It cannot replace
// or remove toasts and ignores expiration.
type goToastBackend struct {
	appID string
}

func newGoToastBackend(appID string) *goToastBackend {
	return &goToastBackend{appID: appID}
}

func (b *goToastBackend) Show(xmlContent, _, _ string, _ *int64) error {
	c, err := parseToastContent(xmlContent)
	if err != nil {
		return fmt.Errorf("notify: parse toast xml for go-toast: %w", err)
	}
	audio := toast.Default
	if c.Silent {
		audio = toast.Silent
	}
	n := toast.Notification{
		AppID: b.appID,
		Title: c.Title,
		Body:  c.Body,
		Audio: audio,
	}
	return n.Push()
}

func (b *goToastBackend) Remove(_, _ string) error { return nil }

func (b *goToastBackend) Close() error { return nil }
