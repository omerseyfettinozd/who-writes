package model

import "testing"

func TestCleanPushName(t *testing.T) {
	tests := []struct{ in, want string }{
		{"", ""}, {"   ", ""}, {"\t\n", ""}, {".", ""}, {"..", ""}, {"-", ""}, {"_", ""},
		{" . ", ""}, {"...", ""}, {"~", ""}, {"@@", ""}, {"​", ""},
		{"Ali", "Ali"}, {"  Ayşe  ", "Ayşe"}, {"7", "7"}, {"a", "a"},
		{"😀", "😀"}, {"❤️", "❤️"}, {"..Ali..", "..Ali.."}, {"Çiğdem", "Çiğdem"},
	}
	for _, tc := range tests {
		if got := CleanPushName(tc.in); got != tc.want {
			t.Errorf("CleanPushName(%q) = %q, want %q", tc.in, got, tc.want)
		}
	}
}

func TestDescribeIdentityRule(t *testing.T) {
	const pn = "905321234567@s.whatsapp.net"
	tests := []struct {
		name     string
		id       string
		isGroup  bool
		saved    string
		push     string
		members  int
		title    string
		subtitle string
		isSaved  bool
	}{
		{"saved", pn, false, "Çağrı", "cg", 0, "Çağrı", "+90 532 123 45 67", true},
		{"saved ignores push", pn, false, "Çağrı", "", 0, "Çağrı", "+90 532 123 45 67", true},
		{"unsaved with push", pn, false, "", "Ali", 0, "~ Ali", "+90 532 123 45 67 · Rehberde kayıtlı değil", false},
		{"unsaved push trimmed", pn, false, "", "  Ali  ", 0, "~ Ali", "+90 532 123 45 67 · Rehberde kayıtlı değil", false},
		{"unsaved no push", pn, false, "", "", 0, "+90 532 123 45 67", "Rehberde kayıtlı değil", false},
		{"meaningless push dot", pn, false, "", ".", 0, "+90 532 123 45 67", "Rehberde kayıtlı değil", false},
		{"meaningless push dots", pn, false, "", "..", 0, "+90 532 123 45 67", "Rehberde kayıtlı değil", false},
		{"meaningless push dash", pn, false, "", " - ", 0, "+90 532 123 45 67", "Rehberde kayıtlı değil", false},
		{"emoji push", pn, false, "", "😀", 0, "~ 😀", "+90 532 123 45 67 · Rehberde kayıtlı değil", false},
		{"foreign phone", "4915112345678@s.whatsapp.net", false, "", "", 0, "+4915112345678", "Rehberde kayıtlı değil", false},
		{"lid with push", "123456789@lid", false, "", "Veli", 0, "~ Veli", "Numara gizli", false},
		{"lid meaningless push", "123456789@lid", false, "", "..", 0, "Gizli numara", "Numara gizli", false},
		{"lid no push", "123456789@lid", false, "", "", 0, "Gizli numara", "Numara gizli", false},
		{"lid saved", "123456789@lid", false, "Kaydı Var", "x", 0, "Kaydı Var", "Numara gizli", true},
		{"group", "120363000111@g.us", true, "İstanbul Ekibi", "", 12, "İstanbul Ekibi", "12 üye", true},
		{"group by suffix", "120363000111@g.us", false, "Aile", "", 3, "Aile", "3 üye", true},
		{"group unknown count", "120363000111@g.us", true, "Aile", "", 0, "Aile", "Grup", true},
		{"group unnamed", "120363000111@g.us", true, "", "", 5, "Grup", "5 üye", false},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			d := Describe(tc.id, tc.isGroup, tc.saved, tc.push, tc.members)
			if d.Title != tc.title || d.Subtitle != tc.subtitle || d.IsSaved != tc.isSaved {
				t.Fatalf("Describe = %+v, want title=%q subtitle=%q saved=%v", d, tc.title, tc.subtitle, tc.isSaved)
			}
		})
	}
}

func TestPhoneHelpers(t *testing.T) {
	if got := PhoneDigits("905321234567:12@s.whatsapp.net"); got != "905321234567" {
		t.Fatalf("PhoneDigits = %q", got)
	}
	for _, id := range []string{"1@lid", "1@g.us", "", "abc@s.whatsapp.net"} {
		if PhoneDigits(id) != "" || FormatPhone(id) != "" {
			t.Fatalf("expected no phone for %q", id)
		}
	}
}
