package main

import (
	"crypto/rand"
	"crypto/sha256"
	"crypto/subtle"
	"encoding/binary"
	"encoding/json"
	"fmt"
	"io"
	"log/slog"
	"net/http"
	"net/url"
	"os"
	"strconv"
	"strings"
	"sync"
	"time"
)

// ---------------------------------------------------------------- linked devices

// A linked device: a TV, a phone or a PC. Its token is long-lived and stored only as a hash; Pub is
// the device's own public key (base64), kept so a device can later prove it is the same one.
type tvToken struct {
	TV    string `json:"tv"` // device id
	Name  string `json:"name"`
	Kind  string `json:"kind,omitempty"` // tv, phone, pc (empty = tv, from before 0.2.4)
	Pub   string `json:"pub,omitempty"`
	Sig   string `json:"sig,omitempty"` // its signing key (proof.go): ECDSA P-256, X.509, base64
	Hash  string `json:"hash"`
	Added int64  `json:"added"`
	Last  int64  `json:"last,omitempty"`
	IP    string `json:"ip,omitempty"`
}

var lastSeen sync.Map // device id -> unix ms, written to disk now and then

func tokens() []tvToken {
	var t []tvToken
	readJSON(path("tokens.json"), &t)
	return t
}

func devices() []tvToken {
	ts := tokens()
	for i := range ts {
		if v, ok := lastSeen.Load(ts[i].TV); ok {
			ts[i].Last = v.(int64)
		}
		if ts[i].Kind == "" {
			ts[i].Kind = "tv"
		}
	}
	return ts
}

// deviceFor returns the device a request's token belongs to.
func deviceFor(r *http.Request) (tvToken, bool) {
	tok := strings.TrimPrefix(r.Header.Get("Authorization"), "Bearer ")
	if tok == "" {
		return tvToken{}, false
	}
	h := sha(tok)
	for _, t := range tokens() {
		if subtle.ConstantTimeCompare([]byte(t.Hash), []byte(h)) == 1 {
			lastSeen.Store(t.TV, time.Now().UnixMilli())
			return t, true
		}
	}
	return tvToken{}, false
}

func authed(r *http.Request) bool { _, ok := proven(r); return ok }

func auth(next http.HandlerFunc) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		d, ok := proven(r)
		if !ok {
			if d.TV != "" { // linked, but no valid session: sign a challenge first
				w.Header().Set("X-FluidTV-Proof", "needed")
				fail(w, 401, "Sign a challenge with this device's key first")
				return
			}
			fail(w, 401, "This device is not linked to this server")
			return
		}
		next(w, r)
	}
}

func addDevice(d tvToken) string {
	tok := randHex(24)
	d.Hash, d.Added = sha(tok), time.Now().UnixMilli()
	ts := tokens()
	keep := ts[:0]
	for _, t := range ts {
		if t.TV != d.TV {
			keep = append(keep, t)
		}
	}
	must(writeJSON(path("tokens.json"), append(keep, d)))
	slog.Info("device linked", "name", d.Name, "kind", d.Kind)
	return tok
}

// devicesHandler: GET lists linked devices; DELETE /api/devices/<id> unlinks one (its token stops
// working at once); GET /api/devices/me answers "who am I" for Test connection.
func devicesHandler(w http.ResponseWriter, r *http.Request) {
	me, _ := deviceFor(r)
	id := strings.Trim(strings.TrimPrefix(r.URL.Path, "/api/devices"), "/")
	switch {
	case r.Method == http.MethodGet && id == "":
		out := []map[string]any{}
		for _, d := range devices() {
			out = append(out, map[string]any{"id": d.TV, "name": d.Name, "kind": d.Kind, "added": d.Added, "last": d.Last, "me": d.TV == me.TV})
		}
		writeOut(w, 200, out)
	case r.Method == http.MethodGet && id == "me":
		writeOut(w, 200, map[string]any{"id": me.TV, "name": me.Name, "kind": me.Kind, "server": name, "version": version, "time": time.Now().UnixMilli()})
	case r.Method == http.MethodDelete && id != "":
		mu.Lock()
		defer mu.Unlock()
		ts := tokens()
		keep := ts[:0]
		found := false
		for _, t := range ts {
			if t.TV == id {
				found = true
				continue
			}
			keep = append(keep, t)
		}
		if !found {
			fail(w, 404, "no such device")
			return
		}
		must(writeJSON(path("tokens.json"), keep))
		slog.Info("device unlinked", "id", id, "by", me.Name)
		writeOut(w, 200, map[string]bool{"ok": true})
	default:
		fail(w, 405, "method")
	}
}

// The first TV connects freely. After that a TV needs the server code (shown in the log and dashboard).
// Kept for TVs from before 0.2.4; new devices pair with a one-time code (below).
func register(w http.ResponseWriter, r *http.Request) {
	var in struct{ TV, Name, Code string }
	if json.NewDecoder(io.LimitReader(r.Body, 4096)).Decode(&in) != nil || in.TV == "" {
		fail(w, 400, "bad request")
		return
	}
	mu.Lock()
	defer mu.Unlock()
	if len(tokens()) > 0 && subtle.ConstantTimeCompare([]byte(in.Code), []byte(code)) != 1 && !usePairCode(in.Code) {
		fail(w, 403, "server code needed")
		return
	}
	writeOut(w, 200, map[string]string{"token": addDevice(tvToken{TV: in.TV, Name: in.Name, Kind: "tv", IP: clientIP(r)})})
}

// ---------------------------------------------------------------- pairing

// A pairing session: a one-time 6-digit code, good for 10 minutes, and a random secret that only
// travels in the QR code. Both sides show the same 6-digit match code, derived from the
// certificate fingerprint each side sees and the code, so you can see nobody is in between: a
// device in the middle would show its own certificate, and so a different match code.
type pairSession struct {
	Code    string `json:"code"`
	Secret  string `json:"secret"`
	Expires int64  `json:"expires"`
}

var (
	pairMu   sync.Mutex
	pairs    = map[string]pairSession{}
	certFP   string   // set at start-up when TLS is on
	pairAddr []string // addresses offered for pairing, best first
)

const pairTTL = 10 * time.Minute

func newPair() pairSession {
	pairMu.Lock()
	defer pairMu.Unlock()
	now := time.Now()
	for k, p := range pairs {
		if now.UnixMilli() > p.Expires {
			delete(pairs, k)
		}
	}
	var c string
	for c == "" || pairs[c].Code != "" {
		b := make([]byte, 4)
		rand.Read(b)
		c = fmt.Sprintf("%06d", binary.BigEndian.Uint32(b)%1000000)
	}
	p := pairSession{Code: c, Secret: randHex(16), Expires: now.Add(pairTTL).UnixMilli()}
	pairs[c] = p
	return p
}

// usePairCode spends a one-time code; true if it was valid.
func usePairCode(c string) bool {
	pairMu.Lock()
	defer pairMu.Unlock()
	p, ok := pairs[strings.TrimSpace(c)]
	if !ok {
		return false
	}
	delete(pairs, p.Code)
	return time.Now().UnixMilli() <= p.Expires
}

// matchCode: the 6 digits both sides show. SHA-256 of "fluidtv-match:<fingerprint>:<code>".
func matchCode(fp, code string) string {
	h := sha256.Sum256([]byte("fluidtv-match:" + fp + ":" + code))
	return fmt.Sprintf("%06d", binary.BigEndian.Uint32(h[:4])%1000000)
}

// pairLink is the QR code's content: fluidtv://pair?v=1&a=<address>&a=…&c=<code>&f=<fingerprint>&s=<secret>&n=<name>
func pairLink(p pairSession) string {
	q := url.Values{}
	q.Set("v", "1")
	for _, a := range pairAddr {
		q.Add("a", a)
	}
	q.Set("c", p.Code)
	if certFP != "" {
		q.Set("f", certFP)
	}
	q.Set("s", p.Secret)
	q.Set("n", name)
	return "fluidtv://pair?" + q.Encode()
}

func pairInfo(p pairSession) map[string]any {
	m := map[string]any{"code": p.Code, "link": pairLink(p), "expires": p.Expires, "addresses": pairAddr, "fingerprint": certFP}
	if certFP != "" {
		m["match"] = matchCode(certFP, p.Code)
	}
	return m
}

// POST /api/pair/start: a linked device (or the admin command) makes a code to link another device.
func pairStart(w http.ResponseWriter, r *http.Request) {
	if r.Method != http.MethodPost {
		fail(w, 405, "method")
		return
	}
	writeOut(w, 200, pairInfo(newPair()))
}

// POST /api/pair/claim: the new device spends the code and gets its own long-lived token.
func pairClaim(w http.ResponseWriter, r *http.Request) {
	var in struct {
		Code, ID, Name, Kind, Pub, Sig string
	}
	if r.Method != http.MethodPost || json.NewDecoder(io.LimitReader(r.Body, 8192)).Decode(&in) != nil || in.ID == "" || len(in.ID) > 64 {
		fail(w, 400, "bad request")
		return
	}
	if !usePairCode(in.Code) {
		fail(w, 403, "That code is wrong, was already used, or is older than 10 minutes. Make a new one")
		return
	}
	if in.Sig != "" {
		if _, ok := parseSigKey(in.Sig); !ok {
			fail(w, 400, "bad signing key")
			return
		}
	}
	switch in.Kind {
	case "tv", "phone", "pc":
	default:
		in.Kind = "pc"
	}
	mu.Lock()
	tok := addDevice(tvToken{TV: in.ID, Name: strings.TrimSpace(in.Name), Kind: in.Kind, Pub: in.Pub, Sig: in.Sig, IP: clientIP(r)})
	mu.Unlock()
	writeOut(w, 200, map[string]any{"token": tok, "server": name, "version": version, "fingerprint": certFP})
}

// ---------------------------------------------------------------- local admin (the CLI)

// The admin token lives in the data folder (readable only by the server's user). The CLI on the
// same machine reads it to call /api/admin/*, which also only answers on the loopback address.
func adminToken() string {
	p := path("admin.token")
	if b, err := os.ReadFile(p); err == nil && len(b) >= 32 {
		return strings.TrimSpace(string(b))
	}
	t := randHex(24)
	must(os.WriteFile(p, []byte(t), 0o600))
	return t
}

func adminOnly(next http.HandlerFunc) http.HandlerFunc {
	tok := adminToken()
	return func(w http.ResponseWriter, r *http.Request) {
		ip := clientIP(r)
		local := ip == "127.0.0.1" || ip == "::1"
		got := strings.TrimPrefix(r.Header.Get("Authorization"), "Bearer ")
		if !local || subtle.ConstantTimeCompare([]byte(got), []byte(tok)) != 1 {
			fail(w, 403, "admin only")
			return
		}
		next(w, r)
	}
}

func adminStatus(w http.ResponseWriter, r *http.Request) {
	ds := devices()
	list := []map[string]any{}
	for _, d := range ds {
		list = append(list, map[string]any{"id": d.TV, "name": d.Name, "kind": d.Kind, "last": d.Last})
	}
	writeOut(w, 200, map[string]any{
		"name": name, "version": version, "port": cfg.Port, "addresses": pairAddr, "fingerprint": certFP,
		"tls": cfg.TLS, "data": dataDir, "dataBytes": dirSize(dataDir), "uptime": int(time.Since(started).Seconds()),
		"devices": list, "serverCode": code, "mdns": cfg.MDNS, "metrics": cfg.Metrics,
	})
}

func atoiDef(s string, d int) int {
	if n, err := strconv.Atoi(s); err == nil {
		return n
	}
	return d
}
