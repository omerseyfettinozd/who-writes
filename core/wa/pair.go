package wa

import (
	"context"
	"errors"
	"fmt"
	"time"

	"go.mau.fi/whatsmeow"
	"go.mau.fi/whatsmeow/types/events"

	"github.com/omerseyfettinozd/who-writes/core/model"
)

var (
	// ErrAlreadyPaired is returned when starting pairing while already linked.
	ErrAlreadyPaired = errors.New("already paired")
	// ErrInvalidPhone is returned when a phone number fails validation.
	ErrInvalidPhone = errors.New("invalid phone number: must be 8-15 digits in international format")
)

const pairQRReadyTimeout = 15 * time.Second

// validatePhone checks that phone consists strictly of 8 to 15 ASCII digits
// and does not start with '0' (international format without '+').
func validatePhone(phone string) error {
	if len(phone) < 8 || len(phone) > 15 {
		return ErrInvalidPhone
	}
	if phone[0] == '0' {
		return ErrInvalidPhone
	}
	for i := 0; i < len(phone); i++ {
		if phone[i] < '0' || phone[i] > '9' {
			return ErrInvalidPhone
		}
	}
	return nil
}

// PairQR starts QR-code device linking and forwards each generated QR string
// to Handlers.OnQR. Successful linking triggers Handlers.OnPairSuccess.
func (c *Client) PairQR(ctx context.Context) error {
	if err := ctx.Err(); err != nil {
		return fmt.Errorf("pair qr: %w", err)
	}
	if err := c.prepareForPairing(); err != nil {
		return err
	}

	// Tie QR channel lifetime to the client lifecycle rather than a possibly
	// short-lived RPC request context; CancelPair() or Close() cancels it.
	pairCtx, pairCancel := context.WithCancel(c.eventContext())
	c.mu.Lock()
	if c.closed {
		c.mu.Unlock()
		pairCancel()
		return errors.New("wa: client closed")
	}
	c.pairSeq++
	seq := c.pairSeq
	c.pairCancel = pairCancel
	c.qrActive = true
	cli := c.wa
	c.mu.Unlock()

	cli.InitialAutoReconnect = false
	qrChan, err := cli.GetQRChannel(pairCtx)
	if err != nil {
		pairCancel()
		c.clearPairState(seq)
		return fmt.Errorf("get qr channel: %w", err)
	}

	c.setStatus(model.ConnPairing, "")

	if err := cli.Connect(); err != nil {
		pairCancel()
		c.clearPairState(seq)
		c.setStatus(model.ConnUnpaired, err.Error())
		return fmt.Errorf("connect for qr pairing: %w", err)
	}

	c.mu.Lock()
	if c.closed {
		c.mu.Unlock()
		pairCancel()
		c.clearPairState(seq)
		cli.Disconnect()
		return errors.New("wa: client closed")
	}
	c.wg.Add(1)
	c.mu.Unlock()

	go func() {
		defer c.wg.Done()
		defer pairCancel()
		defer c.clearPairState(seq)

		for item := range qrChan {
			switch item.Event {
			case whatsmeow.QRChannelEventCode:
				if c.cfg.Handlers.OnQR != nil {
					c.cfg.Handlers.OnQR(item.Code)
				}
			case whatsmeow.QRChannelSuccess.Event:
				c.log.Info("qr pairing succeeded")
				return
			case whatsmeow.QRChannelTimeout.Event:
				c.log.Warn("qr pairing timed out")
				if !c.isPaired() {
					c.setStatus(model.ConnUnpaired, "qr pairing timed out")
				}
				return
			case whatsmeow.QRChannelEventError:
				errMsg := "qr pairing failed"
				if item.Error != nil {
					errMsg = item.Error.Error()
				}
				c.log.Warn("qr pairing error", "error", errMsg)
				if !c.isPaired() {
					c.setStatus(model.ConnUnpaired, errMsg)
				}
				return
			case whatsmeow.QRChannelClientOutdated.Event:
				c.log.Error("qr pairing failed: client outdated")
				if !c.isPaired() {
					c.setStatus(model.ConnUnpaired, "client outdated")
				}
				return
			case whatsmeow.QRChannelScannedWithoutMultidevice.Event:
				c.log.Warn("qr scanned without multidevice")
			case whatsmeow.QRChannelErrUnexpectedEvent.Event:
				c.log.Warn("qr pairing unexpected state")
				if !c.isPaired() {
					c.setStatus(model.ConnUnpaired, "unexpected pairing state")
				}
				return
			}
		}
	}()

	return nil
}

// PairCode starts phone-number code pairing. phone must be 8-15 digits in
// international format (e.g. "905551234567").
func (c *Client) PairCode(ctx context.Context, phone string) error {
	if err := validatePhone(phone); err != nil {
		return err
	}
	if err := ctx.Err(); err != nil {
		return fmt.Errorf("pair code: %w", err)
	}
	if err := c.prepareForPairing(); err != nil {
		return err
	}

	pairCtx, pairCancel := context.WithCancel(c.eventContext())
	c.mu.Lock()
	if c.closed {
		c.mu.Unlock()
		pairCancel()
		return errors.New("wa: client closed")
	}
	c.pairSeq++
	seq := c.pairSeq
	c.pairCancel = pairCancel
	c.qrActive = false
	cli := c.wa
	c.mu.Unlock()

	defer pairCancel()
	defer c.clearPairState(seq)

	stopCancelLink := context.AfterFunc(ctx, pairCancel)
	defer stopCancelLink()

	cli.InitialAutoReconnect = false

	// WhatsApp requires waiting for the initial *events.QR node after Connect()
	// so the pre-login noise handshake is fully established before PairPhone.
	qrReady := make(chan struct{}, 1)
	handlerID := cli.AddEventHandler(func(raw any) {
		if _, ok := raw.(*events.QR); ok {
			select {
			case qrReady <- struct{}{}:
			default:
			}
		}
	})
	defer cli.RemoveEventHandler(handlerID)

	c.setStatus(model.ConnPairing, "")

	if err := cli.Connect(); err != nil {
		c.setStatus(model.ConnUnpaired, err.Error())
		return fmt.Errorf("connect for code pairing: %w", err)
	}

	timer := time.NewTimer(pairQRReadyTimeout)
	select {
	case <-qrReady:
		timer.Stop()
	case <-pairCtx.Done():
		timer.Stop()
		cli.Disconnect()
		if !c.isPaired() {
			c.setStatus(model.ConnUnpaired, "")
		}
		if err := ctx.Err(); err != nil {
			return fmt.Errorf("pair code cancelled: %w", err)
		}
		return fmt.Errorf("pair code cancelled: %w", pairCtx.Err())
	case <-timer.C:
		cli.Disconnect()
		c.setStatus(model.ConnUnpaired, "pairing handshake timed out")
		return errors.New("pairing handshake timed out waiting for server")
	}

	code, err := cli.PairPhone(pairCtx, phone, true, whatsmeow.PairClientChrome, "Chrome (Linux)")
	if err != nil {
		cli.Disconnect()
		if !c.isPaired() {
			if pairCtx.Err() != nil {
				c.setStatus(model.ConnUnpaired, "")
			} else {
				c.setStatus(model.ConnUnpaired, err.Error())
			}
		}
		return fmt.Errorf("pair phone: %w", err)
	}

	c.log.Info("pairing code generated", "phone", maskPhone(phone))
	if c.cfg.Handlers.OnPairCode != nil {
		c.cfg.Handlers.OnPairCode(code)
	}
	return nil
}

// CancelPair aborts any active pairing flow and returns to unpaired if not linked.
func (c *Client) CancelPair() {
	c.mu.Lock()
	cancel := c.pairCancel
	c.pairCancel = nil
	c.qrActive = false
	cli := c.wa
	paired := cli != nil && cli.Store != nil && cli.Store.ID != nil && !cli.Store.Deleted
	c.mu.Unlock()

	if cancel != nil {
		cancel()
	}
	if !paired && cli != nil {
		cli.Disconnect()
		c.setStatus(model.ConnUnpaired, "")
	}
}

func (c *Client) prepareForPairing() error {
	c.mu.Lock()
	if c.closed {
		c.mu.Unlock()
		return errors.New("wa: client closed")
	}
	if c.wa != nil && c.wa.Store != nil && c.wa.Store.ID != nil && !c.wa.Store.Deleted {
		c.mu.Unlock()
		return ErrAlreadyPaired
	}
	cancel := c.pairCancel
	c.pairCancel = nil
	c.qrActive = false
	needReset := c.wa == nil || c.wa.Store == nil || c.wa.Store.Deleted
	c.mu.Unlock()

	if cancel != nil {
		cancel()
	}

	if needReset {
		c.resetDevice()
	}

	c.mu.Lock()
	cli := c.wa
	c.mu.Unlock()
	if cli.IsConnected() {
		cli.Disconnect()
	}
	return nil
}

func (c *Client) clearPairState(seq uint64) {
	c.mu.Lock()
	defer c.mu.Unlock()
	if c.pairSeq == seq {
		c.pairCancel = nil
		c.qrActive = false
	}
}
