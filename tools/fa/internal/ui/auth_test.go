package ui

import "testing"

func TestLocalOrigin(t *testing.T) {
	for _, o := range []string{"http://127.0.0.1", "http://127.0.0.1:7321", "http://localhost", "http://localhost:7321"} {
		if !localOrigin(o) {
			t.Errorf("%s is this machine and was refused", o)
		}
	}
	for _, o := range []string{
		"http://127.0.0.1.example.com", "http://localhost.example.com", "http://127.0.0.1:7321.example.com",
		"http://127.0.0.1:", "http://127.0.0.10", "https://127.0.0.1", "http://localhost@example.com", "null", "",
	} {
		if localOrigin(o) {
			t.Errorf("%q is not this machine and was let through", o)
		}
	}
}

func TestSafeSSHTarget(t *testing.T) {
	for _, h := range []string{"tony@1.2.3.4", "box", "tony@example.org", "personal"} {
		if !safeSSHTarget(h) {
			t.Errorf("%s is an ordinary server address and was refused", h)
		}
	}
	for _, h := range []string{"", "-oProxyCommand=touch /tmp/x", "-v", "tony@box -oProxyCommand=x", "tony@box\n", "a\tb"} {
		if safeSSHTarget(h) {
			t.Errorf("%q would be read by ssh as something other than a server and was let through", h)
		}
	}
}
