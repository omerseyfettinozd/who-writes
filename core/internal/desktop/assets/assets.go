package assets

import _ "embed"

//go:generate go run gen_icons.go

// Embedded desktop and tray icons rendered per docs/DESIGN.md §6.
var (
	// Icon16PNG is a 16x16 PNG application icon.
	//go:embed icon_16.png
	Icon16PNG []byte

	// Icon32PNG is a 32x32 PNG application icon.
	//go:embed icon_32.png
	Icon32PNG []byte

	// Icon256PNG is a 256x256 PNG application icon (notifications & Linux desktop).
	//go:embed icon_256.png
	Icon256PNG []byte

	// IconICO is a multi-resolution Windows .ico (16, 32, 48, 256 px).
	//go:embed icon.ico
	IconICO []byte
)
