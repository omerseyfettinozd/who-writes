package notify

import (
	"encoding/xml"
	"strings"
	"testing"
	"time"

	"github.com/omerseyfettinozd/who-writes/core/model"
)

type parsedToast struct {
	XMLName  xml.Name         `xml:"toast"`
	Duration string           `xml:"duration,attr"`
	Visual   parsedVisual     `xml:"visual"`
	Audio    *parsedToastAudi `xml:"audio"`
}

type parsedVisual struct {
	Binding parsedBinding `xml:"binding"`
}

type parsedBinding struct {
	Template string       `xml:"template,attr"`
	Image    *parsedImage `xml:"image"`
	Texts    []string     `xml:"text"`
}

type parsedImage struct {
	Placement string `xml:"placement,attr"`
	Src       string `xml:"src,attr"`
}

type parsedToastAudi struct {
	Silent string `xml:"silent,attr"`
}

func TestBuildToastXML(t *testing.T) {
	tests := []struct {
		name      string
		notif     model.Notification
		iconPath  string
		wantTexts []string
		wantIcon  string
		wantAudio bool
	}{
		{
			name: "typing with icon and sound",
			notif: model.Notification{
				Key:    "chat1|sender1",
				Kind:   model.KindTyping,
				Title:  "✍️ Mehmet yazıyor…",
				Body:   "Şu an sana yazıyor",
				Silent: false,
			},
			iconPath:  `C:\Program Files\Who Writes\icon.png`,
			wantTexts: []string{"✍️ Mehmet yazıyor…", "Şu an sana yazıyor"},
			wantIcon:  `C:\Program Files\Who Writes\icon.png`,
			wantAudio: false,
		},
		{
			name: "ghost silent without icon",
			notif: model.Notification{
				Key:    "chat1|sender1",
				Kind:   model.KindGhost,
				Title:  "👀 Mehmet yazdı ama göndermedi",
				Body:   "14 sn yazdı · 21:42",
				Silent: true,
			},
			iconPath:  "",
			wantTexts: []string{"👀 Mehmet yazdı ama göndermedi", "14 sn yazdı · 21:42"},
			wantIcon:  "",
			wantAudio: true,
		},
		{
			name: "xml special characters escaped cleanly",
			notif: model.Notification{
				Key:    "k",
				Kind:   model.KindGhost,
				Title:  `A & B <script>"alert('x')"</script> ]]>`,
				Body:   `5 < 10 & 10 > 3 "quoted" 'single'`,
				Silent: true,
			},
			iconPath:  `C:\Users\A&B\"test"\icon.png`,
			wantTexts: []string{`A & B <script>"alert('x')"</script> ]]>`, `5 < 10 & 10 > 3 "quoted" 'single'`},
			wantIcon:  `C:\Users\A&B\"test"\icon.png`,
			wantAudio: true,
		},
		{
			name: "empty body omits second text element",
			notif: model.Notification{
				Key:    "k",
				Kind:   model.KindTyping,
				Title:  "🎙️ Mehmet ses kaydediyor…",
				Body:   "",
				Silent: false,
			},
			iconPath:  "",
			wantTexts: []string{"🎙️ Mehmet ses kaydediyor…"},
			wantIcon:  "",
			wantAudio: false,
		},
	}

	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			raw, err := buildToastXML(tc.notif, tc.iconPath)
			if err != nil {
				t.Fatalf("buildToastXML: %v", err)
			}

			var parsed parsedToast
			if err := xml.Unmarshal([]byte(raw), &parsed); err != nil {
				t.Fatalf("xml.Unmarshal(%q): %v", raw, err)
			}

			if parsed.Duration != "short" {
				t.Errorf("duration = %q, want short", parsed.Duration)
			}
			if parsed.Visual.Binding.Template != "ToastGeneric" {
				t.Errorf("template = %q, want ToastGeneric", parsed.Visual.Binding.Template)
			}
			if len(parsed.Visual.Binding.Texts) != len(tc.wantTexts) {
				t.Fatalf("texts = %q, want %q", parsed.Visual.Binding.Texts, tc.wantTexts)
			}
			for i := range tc.wantTexts {
				if parsed.Visual.Binding.Texts[i] != tc.wantTexts[i] {
					t.Errorf("text[%d] = %q, want %q", i, parsed.Visual.Binding.Texts[i], tc.wantTexts[i])
				}
			}

			if tc.wantIcon == "" {
				if parsed.Visual.Binding.Image != nil {
					t.Errorf("unexpected image element: %+v", parsed.Visual.Binding.Image)
				}
			} else {
				if parsed.Visual.Binding.Image == nil {
					t.Fatalf("expected image element, got nil")
				}
				if parsed.Visual.Binding.Image.Placement != "appLogoOverride" {
					t.Errorf("image placement = %q, want appLogoOverride", parsed.Visual.Binding.Image.Placement)
				}
				if parsed.Visual.Binding.Image.Src != tc.wantIcon {
					t.Errorf("image src = %q, want %q", parsed.Visual.Binding.Image.Src, tc.wantIcon)
				}
			}

			if tc.wantAudio {
				if parsed.Audio == nil || parsed.Audio.Silent != "true" {
					t.Errorf("expected <audio silent=\"true\"/>, got %+v in %s", parsed.Audio, raw)
				}
				if !strings.Contains(raw, `<audio silent="true"/>`) {
					t.Errorf("raw xml %q missing literal <audio silent=\"true\"/>", raw)
				}
			} else if parsed.Audio != nil {
				t.Errorf("expected no audio element when Silent=false, got %+v", parsed.Audio)
			}
		})
	}
}

func TestToastTag(t *testing.T) {
	if got := toastTag(""); got != "" {
		t.Fatalf("toastTag(\"\") = %q, want empty", got)
	}

	k1 := "905551112233@s.whatsapp.net|905551112233@s.whatsapp.net"
	k2 := "120363000000@g.us|905559998877@s.whatsapp.net"

	t1 := toastTag(k1)
	t1Again := toastTag(k1)
	t2 := toastTag(k2)

	if t1 != t1Again {
		t.Errorf("toastTag not deterministic: %q != %q", t1, t1Again)
	}
	if t1 == t2 {
		t.Errorf("different keys produced identical tag: %q", t1)
	}
	if len(t1) == 0 || len(t1) > 16 {
		t.Errorf("len(toastTag) = %d, want 1..16 (and <=64)", len(t1))
	}
	if len(windowsToastGroup) > 64 {
		t.Errorf("windowsToastGroup exceeds 64 chars")
	}
}

func TestToastExpirationAndSpec(t *testing.T) {
	now := time.Date(2026, 11, 28, 21, 42, 0, 0, time.UTC)

	typingSpec, err := buildToastSpec(model.Notification{
		Key:   "chat|sender",
		Kind:  model.KindTyping,
		Title: "✍️ Mehmet yazıyor…",
		Body:  "Şu an sana yazıyor",
	}, "", now)
	if err != nil {
		t.Fatalf("buildToastSpec typing: %v", err)
	}
	if typingSpec.Tag != toastTag("chat|sender") {
		t.Errorf("Tag = %q, want %q", typingSpec.Tag, toastTag("chat|sender"))
	}
	if typingSpec.Group != windowsToastGroup {
		t.Errorf("Group = %q, want %q", typingSpec.Group, windowsToastGroup)
	}
	if typingSpec.ExpireAt == nil {
		t.Fatalf("typing ExpireAt = nil, want %v", now.Add(30*time.Second))
	}
	if !typingSpec.ExpireAt.Equal(now.Add(30 * time.Second)) {
		t.Errorf("typing ExpireAt = %v, want %v", *typingSpec.ExpireAt, now.Add(30*time.Second))
	}

	ghostSpec, err := buildToastSpec(model.Notification{
		Key:    "chat|sender",
		Kind:   model.KindGhost,
		Title:  "👀 Mehmet yazdı ama göndermedi",
		Body:   "14 sn yazdı · 21:42",
		Silent: true,
	}, "", now)
	if err != nil {
		t.Fatalf("buildToastSpec ghost: %v", err)
	}
	if ghostSpec.Tag != typingSpec.Tag {
		t.Errorf("ghost Tag %q != typing Tag %q (same key must replace toast)", ghostSpec.Tag, typingSpec.Tag)
	}
	if ghostSpec.ExpireAt != nil {
		t.Errorf("ghost ExpireAt = %v, want nil", *ghostSpec.ExpireAt)
	}

	healthSpec, err := buildToastSpec(model.Notification{
		Key:   model.HealthKey,
		Kind:  model.KindHealth,
		Title: "Who Writes bağlantısı koptu",
	}, "", now)
	if err != nil {
		t.Fatalf("buildToastSpec health: %v", err)
	}
	if healthSpec.ExpireAt != nil {
		t.Errorf("health ExpireAt = %v, want nil", *healthSpec.ExpireAt)
	}

	emptyKeySpec, err := buildToastSpec(model.Notification{
		Key:   "",
		Kind:  model.KindGhost,
		Title: "Test",
	}, "", now)
	if err != nil {
		t.Fatalf("buildToastSpec empty key: %v", err)
	}
	if emptyKeySpec.Tag != "" || emptyKeySpec.Group != "" {
		t.Errorf("empty key produced Tag=%q Group=%q, want empty", emptyKeySpec.Tag, emptyKeySpec.Group)
	}
}

func TestTimeToWinRTDateTime(t *testing.T) {
	tests := []struct {
		name string
		t    time.Time
		want int64
	}{
		{
			name: "windows epoch 1601-01-01 UTC",
			t:    time.Date(1601, 1, 1, 0, 0, 0, 0, time.UTC),
			want: 0,
		},
		{
			name: "unix epoch 1970-01-01 UTC",
			t:    time.Date(1970, 1, 1, 0, 0, 0, 0, time.UTC),
			want: 116444736000000000,
		},
		{
			name: "subsecond 100ns ticks preserved",
			t:    time.Date(1970, 1, 1, 0, 0, 1, 500_000_750, time.UTC),
			want: 116444736015000007,
		},
		{
			name: "non-UTC zone converted to UTC",
			t:    time.Date(1970, 1, 1, 3, 0, 0, 0, time.FixedZone("TRT", 3*3600)),
			want: 116444736000000000,
		},
	}

	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			if got := timeToWinRTDateTime(tc.t); got != tc.want {
				t.Errorf("timeToWinRTDateTime(%v) = %d, want %d", tc.t, got, tc.want)
			}
		})
	}
}
