package cmd

import (
	"path/filepath"
	"reflect"
	"testing"

	"github.com/fartingaround-org/fartingaround/tools/fa/internal/install"
)

func TestCheckNavLink(t *testing.T) {
	good := [][2]string{
		{"Atlas", "https://atlas.example.org"},
		{"  Night   sky ", "http://example.org/a?b=c#d"},
		{"Tony's notes", "/stories?tag=notes"},
		{"Home", "/"},
	}
	for _, g := range good {
		if _, err := checkNavLink(g[0], g[1]); err != nil {
			t.Errorf("%q %q: %v", g[0], g[1], err)
		}
	}
	if l, _ := checkNavLink("  Night   sky ", " /sky "); l.Name != "Night sky" || l.URL != "/sky" {
		t.Errorf("not tidied: %+v", l)
	}
	bad := [][2]string{
		{"", "https://a.example"},
		{"Atlas", ""},
		{"A|B", "https://a.example"},
		{"A;B", "https://a.example"},
		{"Cash $HOME", "https://a.example"},
		{"this name is much too long to sit in a header", "https://a.example"},
		{"Atlas", "atlas.example.org"},
		{"Atlas", "javascript:alert(1)"},
		{"Atlas", "//evil.example"},
		{"Atlas", "ftp://a.example"},
		{"Atlas", "https://"},
		{"Atlas", "https://a.example/x;y"},
		{"Atlas", "https://a.example/a b"},
		{"Atlas", "https://a.example/$x"},
	}
	for _, b := range bad {
		if _, err := checkNavLink(b[0], b[1]); err == nil {
			t.Errorf("%q %q: accepted", b[0], b[1])
		}
	}
}

func TestNavLinksRoundTrip(t *testing.T) {
	links := []navLink{{"Atlas", "https://atlas.example.org"}, {"Tony's notes", "/stories?tag=notes#top"}}
	raw := formatNavLinks(links)
	if raw != "Atlas|https://atlas.example.org;Tony's notes|/stories?tag=notes#top" {
		t.Fatalf("format: %s", raw)
	}
	// Through a real .env, quoting and all.
	path := filepath.Join(t.TempDir(), ".env")
	in, err := install.Load(filepath.Dir(path))
	if err != nil {
		t.Fatal(err)
	}
	in.Env.Set(navLinksKey, raw)
	if err := in.Env.Save(); err != nil {
		t.Fatal(err)
	}
	back, err := install.ReadEnv(path)
	if err != nil {
		t.Fatal(err)
	}
	if got := parseNavLinks(back.Get(navLinksKey)); !reflect.DeepEqual(got, links) {
		t.Fatalf("got %+v", got)
	}
}

func TestParseNavLinksDropsWhatTheSiteWould(t *testing.T) {
	got := parseNavLinks("Atlas|https://one.example;atlas|https://two.example;junk;X|javascript:1;|/a;Map 2|/map")
	want := []navLink{{"Atlas", "https://one.example"}, {"Map 2", "/map"}}
	if !reflect.DeepEqual(got, want) {
		t.Fatalf("got %+v", got)
	}
}

func TestAddNavLink(t *testing.T) {
	links := []navLink{{"Atlas", "https://a.example"}, {"Notes", "/notes"}}
	links, changed, err := addNavLink(links, navLink{"atlas", "https://b.example"})
	if err != nil || !changed || len(links) != 2 || links[0] != (navLink{"atlas", "https://b.example"}) {
		t.Fatalf("replace in place: %+v %v %v", links, changed, err)
	}
	for i := len(links); i < maxNavLinks; i++ {
		if links, _, err = addNavLink(links, navLink{string(rune('a' + i)), "/x"}); err != nil {
			t.Fatal(err)
		}
	}
	if _, _, err = addNavLink(links, navLink{"one too many", "/x"}); err == nil {
		t.Fatal("went past the limit")
	}
}

func TestMoveNavLink(t *testing.T) {
	links := []navLink{{"a", "/a"}, {"b", "/b"}, {"c", "/c"}}
	names := func(ls []navLink) string {
		s := ""
		for _, l := range ls {
			s += l.Name
		}
		return s
	}
	for _, c := range []struct {
		from, to int
		want     string
	}{{2, 0, "cab"}, {0, 2, "bca"}, {1, 1, "abc"}, {0, 1, "bac"}} {
		if got := names(moveNavLink(links, c.from, c.to)); got != c.want {
			t.Errorf("move %d→%d: %s, want %s", c.from, c.to, got, c.want)
		}
	}
	if names(links) != "abc" {
		t.Error("the list passed in was changed")
	}
}
