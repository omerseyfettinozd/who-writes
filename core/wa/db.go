package wa

import (
	"context"
	"fmt"

	"go.mau.fi/whatsmeow/store"
	"go.mau.fi/whatsmeow/store/sqlstore"
	waLog "go.mau.fi/whatsmeow/util/log"
)

type deviceContainer interface {
	GetFirstDevice(ctx context.Context) (*store.Device, error)
	NewDevice() *store.Device
	Close() error
}

func openSQLStoreContainer(ctx context.Context, dsn string, log waLog.Logger) (deviceContainer, error) {
	container, err := sqlstore.New(ctx, "sqlite3", dsn, log)
	if err != nil {
		return nil, fmt.Errorf("wa: open whatsmeow db: %w", err)
	}
	return container, nil
}
