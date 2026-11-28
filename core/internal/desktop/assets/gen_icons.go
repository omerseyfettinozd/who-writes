//go:build ignore

package main

import (
	"fmt"
	"os"
	"path/filepath"

	"github.com/omerseyfettinozd/who-writes/core/internal/desktop/assets"
)

func main() {
	if err := run(); err != nil {
		fmt.Fprintf(os.Stderr, "gen_icons: %v\n", err)
		os.Exit(1)
	}
}

func run() error {
	png16, err := assets.RenderLogoPNG(16)
	if err != nil {
		return err
	}
	png32, err := assets.RenderLogoPNG(32)
	if err != nil {
		return err
	}
	png48, err := assets.RenderLogoPNG(48)
	if err != nil {
		return err
	}
	png256, err := assets.RenderLogoPNG(256)
	if err != nil {
		return err
	}
	ico, err := assets.EncodeICO([][]byte{png16, png32, png48, png256})
	if err != nil {
		return err
	}

	out := map[string][]byte{
		"icon_16.png":  png16,
		"icon_32.png":  png32,
		"icon_256.png": png256,
		"icon.ico":     ico,
	}
	for name, data := range out {
		if err := os.WriteFile(name, data, 0o644); err != nil {
			return fmt.Errorf("write %s: %w", name, err)
		}
	}

	linuxIcon := filepath.Join("..", "..", "..", "..", "packaging", "linux", "who-writes.png")
	if err := os.MkdirAll(filepath.Dir(linuxIcon), 0o755); err != nil {
		return fmt.Errorf("mkdir packaging/linux: %w", err)
	}
	if err := os.WriteFile(linuxIcon, png256, 0o644); err != nil {
		return fmt.Errorf("write %s: %w", linuxIcon, err)
	}
	return nil
}
