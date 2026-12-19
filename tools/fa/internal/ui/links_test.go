package ui

import (
	"reflect"
	"testing"
)

func TestLinksArgs(t *testing.T) {
	got, err := linksArgs("add", "Field notes", "/stories?tag=notes", 0)
	if err != nil || !reflect.DeepEqual(got, []string{"links", "add", "Field notes", "/stories?tag=notes"}) {
		t.Fatalf("add = %v, %v", got, err)
	}
	got, err = linksArgs("move", "Atlas", "", 2)
	if err != nil || !reflect.DeepEqual(got, []string{"links", "move", "Atlas", "2"}) {
		t.Fatalf("move = %v, %v", got, err)
	}
	got, err = linksArgs("remove", "Atlas", "", 0)
	if err != nil || !reflect.DeepEqual(got, []string{"links", "remove", "Atlas"}) {
		t.Fatalf("remove = %v, %v", got, err)
	}
	for name, bad := range map[string]func() ([]string, error){
		"unknown action":       func() ([]string, error) { return linksArgs("list", "Atlas", "", 0) },
		"no name":              func() ([]string, error) { return linksArgs("remove", "", "", 0) },
		"a name like a flag":   func() ([]string, error) { return linksArgs("add", "--no-restart", "/a", 0) },
		"add without address":  func() ([]string, error) { return linksArgs("add", "Atlas", "", 0) },
		"a newline in a value": func() ([]string, error) { return linksArgs("add", "Atlas", "/a\nb", 0) },
	} {
		if _, err := bad(); err == nil {
			t.Errorf("%s: accepted", name)
		}
	}
}
