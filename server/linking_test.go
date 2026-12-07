package main

import (
	"crypto/tls"
	"encoding/json"
	"net"
	"net/http"
	"net/url"
	"strings"
	"testing"
	"time"
)

func TestPairingIsOneTimeAndLinksADevice(t *testing.T) {
	srv := setup(t)
	_, tv := registerTV(t, srv, "tv1", "")
	st, b := call(t, srv, "POST", "/api/pair/start", tv, nil)
	if st != 200 {
		t.Fatalf("pair start: %d %s", st, b)
	}
	var p struct{ Code, Link string }
	json.Unmarshal(b, &p)
	u, err := url.Parse(p.Link)
	if err != nil || u.Scheme != "fluidtv" || u.Host != "pair" || u.Query().Get("c") != p.Code || u.Query().Get("s") == "" {
		t.Fatalf("bad link %q", p.Link)
	}
	claim := `{"code":"` + p.Code + `","id":"phone1","name":"Sam's phone","kind":"phone","pub":"AAAA"}`
	st, b = call(t, srv, "POST", "/api/pair/claim", "", []byte(claim))
	var c struct{ Token string }
	json.Unmarshal(b, &c)
	if st != 200 || c.Token == "" {
		t.Fatalf("claim: %d %s", st, b)
	}
	if st, _ := call(t, srv, "POST", "/api/pair/claim", "", []byte(strings.Replace(claim, "phone1", "phone2", 1))); st != 403 {
		t.Fatalf("a code must work once, got %d", st)
	}
	st, b = call(t, srv, "GET", "/api/devices", c.Token, nil)
	if st != 200 || !strings.Contains(string(b), `"kind":"phone"`) || !strings.Contains(string(b), `"me":true`) {
		t.Fatalf("devices: %d %s", st, b)
	}
	// Revoke: the phone's token stops working at once.
	if st, _ := call(t, srv, "DELETE", "/api/devices/phone1", tv, nil); st != 200 {
		t.Fatalf("revoke: %d", st)
	}
	if st, _ := call(t, srv, "GET", "/api/devices/me", c.Token, nil); st != 401 {
		t.Fatalf("revoked token still works: %d", st)
	}
}

func TestMatchCodeDependsOnFingerprintAndSecret(t *testing.T) {
	a, b := matchCode("fp1", "s1"), matchCode("fp2", "s1")
	if len(a) != 6 || a == b || matchCode("fp1", "s1") != a || matchCode("fp1", "s2") == a {
		t.Fatalf("match codes: %s %s", a, b)
	}
}

func TestLongPollWakesOnAChange(t *testing.T) {
	srv := setup(t)
	_, a := registerTV(t, srv, "a", "")
	_, b := registerTV(t, srv, "b", "424242")
	got := make(chan []byte, 1)
	start := time.Now()
	go func() {
		_, body := call(t, srv, "GET", "/api/sync/g1/log?after=0&not=b&wait=20", b, nil)
		got <- body
	}()
	time.Sleep(300 * time.Millisecond)
	call(t, srv, "POST", "/api/sync/g1/log", a, []byte(`{"tv":"a","blobs":["x"]}`))
	select {
	case body := <-got:
		if !strings.Contains(string(body), `"blob":"x"`) || time.Since(start) > 5*time.Second {
			t.Fatalf("long-poll answered %s after %v", body, time.Since(start))
		}
	case <-time.After(10 * time.Second):
		t.Fatal("long-poll never woke up")
	}
}

func TestHealthAndReadiness(t *testing.T) {
	srv := setup(t)
	if st, _ := call(t, srv, "GET", "/healthz", "", nil); st != 200 {
		t.Fatalf("healthz %d", st)
	}
	if st, _ := call(t, srv, "GET", "/readyz", "", nil); st != 200 {
		t.Fatalf("readyz %d", st)
	}
}

func TestRateLimit(t *testing.T) {
	l := newLimiter(3)
	n := 0
	for i := 0; i < 10; i++ {
		if l.allow("1.2.3.4") {
			n++
		}
	}
	if n != 3 || !l.allow("5.6.7.8") {
		t.Fatalf("allowed %d of 10", n)
	}
}

// TLS 1.3 and plain HTTP answer on the same port, and the certificate is the pinned one.
func TestTLSAndHTTPShareThePort(t *testing.T) {
	dir := t.TempDir()
	cert, fp, err := loadOrMakeCert(dir)
	if err != nil {
		t.Fatal(err)
	}
	ln, _ := net.Listen("tcp", "127.0.0.1:0")
	srv := &http.Server{Handler: http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) { w.Write([]byte("hi")) })}
	go srv.Serve(mixedListener{ln, tlsConfig(cert)})
	defer srv.Close()
	addr := ln.Addr().String()
	if r, err := http.Get("http://" + addr); err != nil || r.StatusCode != 200 {
		t.Fatalf("plain http: %v", err)
	}
	var seen string
	tr := &http.Transport{TLSClientConfig: &tls.Config{InsecureSkipVerify: true, MaxVersion: tls.VersionTLS13,
		VerifyConnection: func(cs tls.ConnectionState) error {
			seen = fingerprint(cs.PeerCertificates[0].Raw)
			if cs.Version != tls.VersionTLS13 {
				t.Errorf("TLS version %x", cs.Version)
			}
			return nil
		}}}
	if r, err := (&http.Client{Transport: tr}).Get("https://" + addr); err != nil || r.StatusCode != 200 {
		t.Fatalf("https: %v", err)
	}
	if seen != fp {
		t.Fatalf("pinned fingerprint %s, saw %s", fp, seen)
	}
}

func TestConfigPriority(t *testing.T) {
	d := t.TempDir()
	t.Setenv("FLUIDTV_DATA", d)
	t.Setenv("FLUIDTV_PORT", "9000")
	c, err := loadConfig([]string{"--name", "Den"})
	if err != nil || c.Port != 9000 || c.Name != "Den" || c.Data != d {
		t.Fatalf("%+v %v", c, err)
	}
	c, _ = loadConfig([]string{"--port", "9100"})
	if c.Port != 9100 {
		t.Fatalf("flag should beat env: %d", c.Port)
	}
	if c2, _ := loadConfig(nil); c2.Port != 9000 || DefaultPort != 8686 {
		t.Fatal("env and default port")
	}
}

// The TV computes the same match code (app/src/test/…/RulesTest.kt, LinkTest).
func TestMatchCodeVectors(t *testing.T) {
	if matchCode("fp1", "s1") != "482405" || matchCode("35f71033", "abc") != "850428" {
		t.Fatal("match code vectors changed: update the app's LinkTest too")
	}
}
