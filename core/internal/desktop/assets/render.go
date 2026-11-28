// Package assets provides embedded application icons rendered according to
// docs/DESIGN.md §6 (Dark Studio rounded square, AccentCyan speech bubble,
// two AccentCyan dots and one AccentRed dot).
package assets

import (
	"bytes"
	"encoding/binary"
	"fmt"
	"image"
	"image/color"
	"image/png"
	"math"
)

// RenderLogoPNG renders the Who Writes application icon at size x size pixels
// using 4x4 supersampling anti-aliasing and encodes it as PNG.
//
// Geometry follows app/shared/src/commonMain/composeResources/drawable/logo.xml
// and docs/DESIGN.md §6 (108x108 virtual viewport):
//   - Rounded square (22% corner radius) with #0B0F17 -> #131926 vertical gradient
//   - AccentCyan (#2DD4BF) speech bubble outline with lower-left tail
//   - Three dots inside: left two AccentCyan (#2DD4BF), right AccentRed (#F87171)
func RenderLogoPNG(size int) ([]byte, error) {
	if size <= 0 {
		return nil, fmt.Errorf("assets: invalid icon size %d", size)
	}
	img := renderLogoImage(size)
	var buf bytes.Buffer
	if err := png.Encode(&buf, img); err != nil {
		return nil, fmt.Errorf("assets: encode %dx%d png: %w", size, size, err)
	}
	return buf.Bytes(), nil
}

// EncodeICO packs one or more PNG-encoded icon frames into a Windows .ico file
// (PNG-in-ICO format supported since Windows Vista).
func EncodeICO(pngFrames [][]byte) ([]byte, error) {
	if len(pngFrames) == 0 {
		return nil, fmt.Errorf("assets: at least one PNG frame is required for ICO")
	}
	type frameInfo struct {
		w, h int
		data []byte
	}
	frames := make([]frameInfo, len(pngFrames))
	for i, raw := range pngFrames {
		cfg, err := png.DecodeConfig(bytes.NewReader(raw))
		if err != nil {
			return nil, fmt.Errorf("assets: decode png frame %d: %w", i, err)
		}
		if cfg.Width <= 0 || cfg.Width > 256 || cfg.Height <= 0 || cfg.Height > 256 {
			return nil, fmt.Errorf("assets: invalid ICO frame dimensions %dx%d", cfg.Width, cfg.Height)
		}
		frames[i] = frameInfo{w: cfg.Width, h: cfg.Height, data: raw}
	}

	const (
		headerSize = 6
		entrySize  = 16
	)
	offset := uint32(headerSize + len(frames)*entrySize)
	var buf bytes.Buffer

	// ICONDIR header: reserved=0, type=1 (ICO), count=len(frames)
	_ = binary.Write(&buf, binary.LittleEndian, uint16(0))
	_ = binary.Write(&buf, binary.LittleEndian, uint16(1))
	_ = binary.Write(&buf, binary.LittleEndian, uint16(len(frames)))

	for _, f := range frames {
		w := byte(f.w)
		if f.w == 256 {
			w = 0
		}
		h := byte(f.h)
		if f.h == 256 {
			h = 0
		}
		buf.WriteByte(w)
		buf.WriteByte(h)
		buf.WriteByte(0)                                                 // palette colors
		buf.WriteByte(0)                                                 // reserved
		_ = binary.Write(&buf, binary.LittleEndian, uint16(1))           // color planes
		_ = binary.Write(&buf, binary.LittleEndian, uint16(32))          // bits per pixel
		_ = binary.Write(&buf, binary.LittleEndian, uint32(len(f.data))) // image size
		_ = binary.Write(&buf, binary.LittleEndian, offset)              // image offset
		offset += uint32(len(f.data))
	}

	for _, f := range frames {
		buf.Write(f.data)
	}
	return buf.Bytes(), nil
}

type rgbaF struct{ r, g, b, a float64 }

var (
	colBgTop   = rgbaF{0x0B / 255.0, 0x0F / 255.0, 0x17 / 255.0, 1}
	colBgBot   = rgbaF{0x13 / 255.0, 0x19 / 255.0, 0x26 / 255.0, 1}
	colCyan    = rgbaF{0x2D / 255.0, 0xD4 / 255.0, 0xBF / 255.0, 1}
	colRed     = rgbaF{0xF8 / 255.0, 0x71 / 255.0, 0x71 / 255.0, 1}
	colStrokeB = rgbaF{0x2A / 255.0, 0x37 / 255.0, 0x50 / 255.0, 1}
)

func renderLogoImage(size int) *image.NRGBA {
	img := image.NewNRGBA(image.Rect(0, 0, size, size))
	const ss = 4 // 4x4 supersampling
	invSS := 1.0 / float64(ss)
	invSamples := 1.0 / float64(ss*ss)
	scale := 108.0 / float64(size)

	// Slightly thicken strokes/dots on tiny icons (16px) so they remain crisp.
	strokeHalf := 2.75
	dotRadius := 5.2
	if size <= 20 {
		strokeHalf = 3.8
		dotRadius = 6.2
	}

	for py := 0; py < size; py++ {
		for px := 0; px < size; px++ {
			var rSum, gSum, bSum, aSum float64
			for sy := 0; sy < ss; sy++ {
				vy := (float64(py) + (float64(sy)+0.5)*invSS) * scale
				for sx := 0; sx < ss; sx++ {
					vx := (float64(px) + (float64(sx)+0.5)*invSS) * scale
					c := sampleLogo(vx, vy, strokeHalf, dotRadius)
					rSum += c.r * c.a
					gSum += c.g * c.a
					bSum += c.b * c.a
					aSum += c.a
				}
			}
			a := aSum * invSamples
			var out color.NRGBA
			if a > 1e-6 {
				out = color.NRGBA{
					R: clampByte(rSum * invSamples / a),
					G: clampByte(gSum * invSamples / a),
					B: clampByte(bSum * invSamples / a),
					A: clampByte(a),
				}
			}
			img.SetNRGBA(px, py, out)
		}
	}
	return img
}

func sampleLogo(x, y, strokeHalf, dotRadius float64) rgbaF {
	// Outer rounded square: [0,108]x[0,108], corner radius 24 (~22%).
	bgDist := sdRoundedBox(x-54, y-54, 54, 54, 24)
	if bgDist > 0 {
		return rgbaF{}
	}

	t := clamp01(y / 108.0)
	col := lerpColor(colBgTop, colBgBot, t)

	// Subtle 1.5u inner border so the icon stands out on dark panels.
	if bgDist > -2.0 {
		col = blendOver(rgbaF{colStrokeB.r, colStrokeB.g, colStrokeB.b, 0.7}, col)
	}

	// Speech bubble outline: rounded box [16..92] x [32..78], radius 12, plus lower-left tail.
	bubbleBody := sdRoundedBox(x-54, y-55, 38, 23, 12)
	bubbleTail := sdTriangle(x, y, 34, 76, 48, 76, 30, 90)
	bubbleUnion := math.Min(bubbleBody, bubbleTail)
	if math.Abs(bubbleUnion) <= strokeHalf {
		col = colCyan
	}

	// Three dots at y=55, x in {36, 54, 72}.
	if dist2D(x, y, 36, 55) <= dotRadius {
		col = colCyan
	} else if dist2D(x, y, 54, 55) <= dotRadius {
		col = colCyan
	} else if dist2D(x, y, 72, 55) <= dotRadius {
		col = colRed
	}
	return col
}

func sdRoundedBox(px, py, bx, by, r float64) float64 {
	qx := math.Abs(px) - (bx - r)
	qy := math.Abs(py) - (by - r)
	outside := math.Hypot(math.Max(qx, 0), math.Max(qy, 0))
	inside := math.Min(math.Max(qx, qy), 0)
	return outside + inside - r
}

func sdTriangle(px, py, ax, ay, bx, by, cx, cy float64) float64 {
	e0x, e0y := bx-ax, by-ay
	e1x, e1y := cx-bx, cy-by
	e2x, e2y := ax-cx, ay-cy

	v0x, v0y := px-ax, py-ay
	v1x, v1y := px-bx, py-by
	v2x, v2y := px-cx, py-cy

	pq0x, pq0y := v0x-e0x*clamp01(dot2(v0x, v0y, e0x, e0y)/dot2(e0x, e0y, e0x, e0y)), v0y-e0y*clamp01(dot2(v0x, v0y, e0x, e0y)/dot2(e0x, e0y, e0x, e0y))
	pq1x, pq1y := v1x-e1x*clamp01(dot2(v1x, v1y, e1x, e1y)/dot2(e1x, e1y, e1x, e1y)), v1y-e1y*clamp01(dot2(v1x, v1y, e1x, e1y)/dot2(e1x, e1y, e1x, e1y))
	pq2x, pq2y := v2x-e2x*clamp01(dot2(v2x, v2y, e2x, e2y)/dot2(e2x, e2y, e2x, e2y)), v2y-e2y*clamp01(dot2(v2x, v2y, e2x, e2y)/dot2(e2x, e2y, e2x, e2y))

	s := 1.0
	if e0x*e2y-e0y*e2x < 0 {
		s = -1.0
	}

	d0 := dot2(pq0x, pq0y, pq0x, pq0y)
	d1 := dot2(pq1x, pq1y, pq1x, pq1y)
	d2 := dot2(pq2x, pq2y, pq2x, pq2y)
	minD := math.Min(d0, math.Min(d1, d2))

	s0 := s * (v0x*e0y - v0y*e0x)
	s1 := s * (v1x*e1y - v1y*e1x)
	s2 := s * (v2x*e2y - v2y*e2x)
	minS := math.Min(s0, math.Min(s1, s2))

	sign := 1.0
	if minS > 0 {
		sign = -1.0
	}
	return sign * math.Sqrt(minD)
}

func dot2(ax, ay, bx, by float64) float64 { return ax*bx + ay*by }
func dist2D(ax, ay, bx, by float64) float64 {
	return math.Hypot(ax-bx, ay-by)
}

func clamp01(v float64) float64 {
	if v < 0 {
		return 0
	}
	if v > 1 {
		return 1
	}
	return v
}

func clampByte(v float64) uint8 {
	v = clamp01(v)
	return uint8(math.Round(v * 255))
}

func lerpColor(a, b rgbaF, t float64) rgbaF {
	return rgbaF{
		r: a.r + (b.r-a.r)*t,
		g: a.g + (b.g-a.g)*t,
		b: a.b + (b.b-a.b)*t,
		a: a.a + (b.a-a.a)*t,
	}
}

func blendOver(fg, bg rgbaF) rgbaF {
	a := fg.a + bg.a*(1-fg.a)
	if a <= 1e-6 {
		return rgbaF{}
	}
	return rgbaF{
		r: (fg.r*fg.a + bg.r*bg.a*(1-fg.a)) / a,
		g: (fg.g*fg.a + bg.g*bg.a*(1-fg.a)) / a,
		b: (fg.b*fg.a + bg.b*bg.a*(1-fg.a)) / a,
		a: a,
	}
}
