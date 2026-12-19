package cmd

import (
	"encoding/json"
	"net/url"
	"os"
	"path/filepath"
	"strconv"
	"strings"
	"time"
	"unicode"
	"unicode/utf8"
)

// Extra links at the top of a site, beside Stories, Map and Following: a
// sister site, an Atlas on a subdomain. They are the operator's to set, so
// they live in the site's .env as NAV_LINKS, `Name|address` pairs with `;`
// between them. The site reads that at start (src/lib/nav-links.js, which
// drops whatever it does not like); keep the two in step.

const (
	navLinksKey  = "NAV_LINKS"
	maxNavLinks  = 12
	maxNavLabel  = 30
	maxNavURLLen = 300
)

type navLink struct {
	Name string `json:"name"`
	URL  string `json:"url"`
}

func init() {
	register(&command{name: "links", summary: "fa links [--json] | add NAME ADDRESS | remove NAME | move NAME POSITION — extra links at the top of the site; a change restarts it (--no-restart to wait)", run: runLinks})
}

// parseNavLinks reads NAV_LINKS the way the site does.
func parseNavLinks(raw string) []navLink {
	var out []navLink
	seen := map[string]bool{}
	for _, part := range strings.Split(raw, ";") {
		bar := strings.IndexByte(part, '|')
		if bar < 1 {
			continue
		}
		l, err := checkNavLink(part[:bar], part[bar+1:])
		if err != nil || seen[strings.ToLower(l.Name)] {
			continue
		}
		seen[strings.ToLower(l.Name)] = true
		if out = append(out, l); len(out) == maxNavLinks {
			break
		}
	}
	return out
}

func formatNavLinks(links []navLink) string {
	parts := make([]string, len(links))
	for i, l := range links {
		parts[i] = l.Name + "|" + l.URL
	}
	return strings.Join(parts, ";")
}

// checkNavLink tidies a name and an address, or says what is wrong with them.
// The characters refused are the ones the format itself uses (| and ;) and
// the ones a .env file gives a meaning to ($, quotes, backslash).
func checkNavLink(name, address string) (navLink, error) {
	name = strings.Join(strings.Fields(name), " ")
	address = strings.TrimSpace(address)
	switch {
	case name == "":
		return navLink{}, errorf("a link needs a name")
	case strings.HasPrefix(name, "-"):
		return navLink{}, errorf("a name cannot start with -")
	case utf8.RuneCountInString(name) > maxNavLabel:
		return navLink{}, errorf("the name is longer than %d characters", maxNavLabel)
	case strings.ContainsAny(name, "|;$\"\\`") || strings.IndexFunc(name, unicode.IsControl) >= 0:
		return navLink{}, errorf("a name cannot contain | ; $ \" \\ or `")
	case address == "":
		return navLink{}, errorf("a link needs an address: https://… or a path on the site such as /about")
	case len(address) > maxNavURLLen:
		return navLink{}, errorf("the address is longer than %d characters", maxNavURLLen)
	case strings.ContainsAny(address, "|;$\"'\\`") || strings.IndexFunc(address, func(r rune) bool { return unicode.IsSpace(r) || unicode.IsControl(r) }) >= 0:
		return navLink{}, errorf("an address cannot contain spaces or | ; $ \" ' \\ ` (write them percent-encoded, e.g. %%20 for a space)")
	}
	if strings.HasPrefix(address, "/") {
		if strings.HasPrefix(address, "//") {
			return navLink{}, errorf("a path on the site starts with one /; for another site give the whole address, https://…")
		}
		return navLink{Name: name, URL: address}, nil
	}
	u, err := url.Parse(address)
	if err != nil || (u.Scheme != "http" && u.Scheme != "https") || u.Host == "" {
		return navLink{}, errorf("%q is not an address the site can link to: give https://… or a path on the site such as /about", address)
	}
	return navLink{Name: name, URL: address}, nil
}

// addNavLink adds a link at the end, or changes the address of the one with
// that name (whatever its capitals) where it stands.
func addNavLink(links []navLink, l navLink) ([]navLink, bool, error) {
	for i := range links {
		if strings.EqualFold(links[i].Name, l.Name) {
			links[i] = l
			return links, true, nil
		}
	}
	if len(links) >= maxNavLinks {
		return links, false, errorf("there are already %d links, which is as many as the site shows; remove one first", maxNavLinks)
	}
	return append(links, l), false, nil
}

func findNavLink(links []navLink, name string) int {
	name = strings.Join(strings.Fields(name), " ")
	for i := range links {
		if strings.EqualFold(links[i].Name, name) {
			return i
		}
	}
	return -1
}

// moveNavLink puts the link at index from at position to (both from 0).
func moveNavLink(links []navLink, from, to int) []navLink {
	l := links[from]
	rest := append(append([]navLink{}, links[:from]...), links[from+1:]...)
	out := append([]navLink{}, rest[:to]...)
	out = append(out, l)
	return append(out, rest[to:]...)
}

// siteKnowsNavLinks says whether this install's compose file passes NAV_LINKS
// to the site. One from before the feature does not, and the links would be
// saved but never shown.
func siteKnowsNavLinks(dir string) bool {
	b, err := os.ReadFile(filepath.Join(dir, "docker-compose.yml"))
	return err == nil && strings.Contains(string(b), navLinksKey)
}

func runLinks(c *Ctx, args []string) error {
	asJSON, restart := false, true
	var rest []string
	for _, a := range args {
		switch a {
		case "--json":
			asJSON = true
		case "--no-restart":
			restart = false
		default:
			rest = append(rest, a)
		}
	}
	links := parseNavLinks(c.In.Env.Get(navLinksKey))
	supported := siteKnowsNavLinks(c.In.Dir)

	if len(rest) == 0 || rest[0] == "list" {
		if asJSON {
			if links == nil {
				links = []navLink{}
			}
			b, _ := json.Marshal(map[string]any{"links": links, "max": maxNavLinks, "supported": supported})
			say("%s", b)
			return nil
		}
		if len(links) == 0 {
			say("no extra links — add one with: fa links add NAME ADDRESS")
		}
		for i, l := range links {
			say("%2d  %-*s  %s", i+1, maxNavLabel, l.Name, l.URL)
		}
		if !supported {
			warn("this site's version does not show extra links yet — `fa deploy` first")
		}
		return nil
	}

	var done string
	switch rest[0] {
	case "add":
		if len(rest) != 3 {
			return errorf("usage: fa links add NAME ADDRESS   (quote a name with spaces)")
		}
		l, err := checkNavLink(rest[1], rest[2])
		if err != nil {
			return err
		}
		var changed bool
		if links, changed, err = addNavLink(links, l); err != nil {
			return err
		}
		done = "added " + l.Name
		if changed {
			done = l.Name + " now goes to " + l.URL
		}
	case "remove", "rm":
		if len(rest) != 2 {
			return errorf("usage: fa links remove NAME")
		}
		i := findNavLink(links, rest[1])
		if i < 0 {
			return errorf("no link called %q — `fa links` lists them", rest[1])
		}
		done = "removed " + links[i].Name
		links = append(links[:i], links[i+1:]...)
	case "move":
		if len(rest) != 3 {
			return errorf("usage: fa links move NAME POSITION   (1 is first)")
		}
		i := findNavLink(links, rest[1])
		if i < 0 {
			return errorf("no link called %q — `fa links` lists them", rest[1])
		}
		pos, err := strconv.Atoi(rest[2])
		if err != nil || pos < 1 || pos > len(links) {
			return errorf("the position is a number from 1 to %d", len(links))
		}
		links = moveNavLink(links, i, pos-1)
		done = links[pos-1].Name + " is now number " + strconv.Itoa(pos)
	default:
		return errorf("usage: fa links [--json] | add NAME ADDRESS | remove NAME | move NAME POSITION")
	}

	if len(links) == 0 {
		c.In.Env.Unset(navLinksKey)
	} else {
		c.In.Env.Set(navLinksKey, formatNavLinks(links))
	}
	if err := c.In.Env.Save(); err != nil {
		return err
	}
	ok("%s", done)
	if !supported {
		warn("saved, but this site's version does not show extra links yet — `fa deploy`, and they appear")
		return nil
	}
	if !restart {
		say("saved — it shows once the site is started again with `fa up` (`fa restart` is not enough: it keeps the settings the container was made with)")
		return nil
	}
	// `up`, not `restart`: a restarted container keeps the settings it was
	// made with; only making it again reads .env.
	say("restarting the site to show it…")
	if err := composePass(c.In, "up", "-d", "--no-build", "site"); err != nil {
		return err
	}
	if err := waitHealthy(c.In, 90*time.Second); err != nil {
		return err
	}
	ok("the site is back up")
	return nil
}
