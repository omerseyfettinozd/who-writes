package assets

import (
	"bytes"
	"encoding/binary"
	"image/png"
	"testing"
)

func TestEmbeddedPNGs(t *testing.T) {
	cases := []struct {
		name string
		data []byte
		size int
	}{
		{"icon_16.png", Icon16PNG, 16},
		{"icon_32.png", Icon32PNG, 32},
		{"icon_256.png", Icon256PNG, 256},
	}

	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			if len(tc.data) == 0 {
				t.Fatalf("%s is empty", tc.name)
			}
			img, err := png.Decode(bytes.NewReader(tc.data))
			if err != nil {
				t.Fatalf("decode %s: %v", tc.name, err)
			}
			b := img.Bounds()
			if b.Dx() != tc.size || b.Dy() != tc.size {
				t.Fatalf("got %dx%d, want %dx%d", b.Dx(), b.Dy(), tc.size, tc.size)
			}

			regenerated, err := RenderLogoPNG(tc.size)
			if err != nil {
				t.Fatalf("RenderLogoPNG(%d): %v", tc.size, err)
			}
			if !bytes.Equal(tc.data, regenerated) {
				t.Fatalf("embedded %s differs from RenderLogoPNG(%d)", tc.name, tc.size)
			}
		})
	}
}

func TestEmbeddedICO(t *testing.T) {
	if len(IconICO) < 6 {
		t.Fatalf("icon.ico too short: %d bytes", len(IconICO))
	}
	reserved := binary.LittleEndian.Uint16(IconICO[0:2])
	typ := binary.LittleEndian.Uint16(IconICO[2:4])
	count := binary.LittleEndian.Uint16(IconICO[4:6])
	if reserved != 0 || typ != 1 {
		t.Fatalf("invalid ICO header: reserved=%d type=%d", reserved, typ)
	}
	if count != 4 {
		t.Fatalf("got %d ICO frames, want 4", count)
	}
	for i := 0; i < int(count); i++ {
		off := 6 + i*16
		imgSize := binary.LittleEndian.Uint32(IconICO[off+8 : off+12])
		imgOffset := binary.LittleEndian.Uint32(IconICO[off+12 : off+16])
		if int(imgOffset+imgSize) > len(IconICO) {
			t.Fatalf("frame %d out of bounds", i)
		}
		frame := IconICO[imgOffset : imgOffset+imgSize]
		if _, err := png.DecodeConfig(bytes.NewReader(frame)); err != nil {
			t.Fatalf("frame %d is not a valid PNG: %v", i, err)
		}
	}
}

func TestRenderLogoPNGInvalidSize(t *testing.T) {
	if _, err := RenderLogoPNG(0); err == nil {
		t.Fatal("expected error for size 0")
	}
	if _, err := RenderLogoPNG(-8); err == nil {
		t.Fatal("expected error for negative size")
	}
}
