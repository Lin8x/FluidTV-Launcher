package main

import (
	"bytes"
	"crypto/ecdsa"
	"crypto/elliptic"
	"crypto/rand"
	"crypto/sha256"
	"crypto/x509"
	"encoding/base64"
	"encoding/json"
	"io"
	"net/http"
	"net/http/httptest"
	"net/url"
	"os"
	"path/filepath"
	"strings"
	"testing"
)

func callH(t *testing.T, srv *httptest.Server, method, p, token, session string, body []byte) (int, []byte, http.Header) {
	t.Helper()
	req, _ := http.NewRequest(method, srv.URL+p, bytes.NewReader(body))
	if token != "" {
		req.Header.Set("Authorization", "Bearer "+token)
	}
	if session != "" {
		req.Header.Set("X-FluidTV-Session", session)
	}
	res, err := http.DefaultClient.Do(req)
	if err != nil {
		t.Fatal(err)
	}
	defer res.Body.Close()
	b, _ := io.ReadAll(res.Body)
	return res.StatusCode, b, res.Header
}

func newSigKey(t *testing.T) (*ecdsa.PrivateKey, string) {
	k, _ := ecdsa.GenerateKey(elliptic.P256(), rand.Reader)
	der, _ := x509.MarshalPKIXPublicKey(&k.PublicKey)
	return k, base64.StdEncoding.EncodeToString(der)
}

// signIn runs challenge → signature → session, the way a device does on connect.
func signIn(t *testing.T, srv *httptest.Server, tok, id string, k *ecdsa.PrivateKey, sendKey string) (int, string) {
	t.Helper()
	st, b, _ := callH(t, srv, "GET", "/api/auth/challenge", tok, "", nil)
	if st != 200 {
		return st, ""
	}
	var c struct{ Nonce string }
	json.Unmarshal(b, &c)
	h := sha256.Sum256(proofMessage(id, c.Nonce))
	sig, _ := ecdsa.SignASN1(rand.Reader, k, h[:])
	body, _ := json.Marshal(map[string]string{"nonce": c.Nonce, "sig": base64.StdEncoding.EncodeToString(sig), "key": sendKey})
	st, b, _ = callH(t, srv, "POST", "/api/auth/session", tok, "", body)
	var s struct{ Session string }
	json.Unmarshal(b, &s)
	return st, s.Session
}

func claimWithKey(t *testing.T, srv *httptest.Server, inviter, id, sigKey string) string {
	t.Helper()
	_, b := call(t, srv, "POST", "/api/pair/start", inviter, nil)
	var p struct{ Code string }
	json.Unmarshal(b, &p)
	body, _ := json.Marshal(map[string]string{"code": p.Code, "id": id, "name": id, "kind": "tv", "sig": sigKey})
	st, b := call(t, srv, "POST", "/api/pair/claim", "", body)
	var c struct{ Token string }
	json.Unmarshal(b, &c)
	if st != 200 || c.Token == "" {
		t.Fatalf("claim: %d %s", st, b)
	}
	return c.Token
}

func TestDeviceMustProveItsKey(t *testing.T) {
	srv := setup(t)
	_, first := registerTV(t, srv, "old", "")
	k, pub := newSigKey(t)
	tok := claimWithKey(t, srv, first, "tv2", pub)

	// The token alone isn't enough any more.
	st, _, h := callH(t, srv, "GET", "/api/devices/me", tok, "", nil)
	if st != 401 || h.Get("X-FluidTV-Proof") != "needed" {
		t.Fatalf("token without proof: %d %q", st, h.Get("X-FluidTV-Proof"))
	}
	st, sess := signIn(t, srv, tok, "tv2", k, "")
	if st != 200 || sess == "" {
		t.Fatalf("sign in: %d", st)
	}
	if st, _, _ := callH(t, srv, "GET", "/api/devices/me", tok, sess, nil); st != 200 {
		t.Fatalf("token + session: %d", st)
	}
	// A session is bound to its device: another device's token with it fails.
	if st, _, _ := callH(t, srv, "GET", "/api/backups", first, "", nil); st != 200 {
		t.Fatalf("a device from before 0.2.5 keeps working with its token: %d", st)
	}
	k2, pub2 := newSigKey(t)
	tok3 := claimWithKey(t, srv, first, "tv3", pub2)
	if st, _, _ := callH(t, srv, "GET", "/api/devices/me", tok3, sess, nil); st != 401 {
		t.Fatalf("someone else's session: %d", st)
	}
	// Signing with the wrong key fails.
	if st, _ := signIn(t, srv, tok3, "tv3", k, ""); st != 403 {
		t.Fatalf("wrong key: %d", st)
	}
	if st, _ := signIn(t, srv, tok3, "tv3", k2, ""); st != 200 {
		t.Fatalf("right key: %d", st)
	}
	// Removing a device stops its token and its session at once.
	if st, _ := call(t, srv, "DELETE", "/api/devices/tv2", first, nil); st != 200 {
		t.Fatalf("revoke: %d", st)
	}
	if st, _, _ := callH(t, srv, "GET", "/api/devices/me", tok, sess, nil); st != 401 {
		t.Fatalf("removed device still works: %d", st)
	}
	if st, _ := signIn(t, srv, tok, "tv2", k, ""); st != 401 {
		t.Fatalf("removed device got a challenge: %d", st)
	}
}

func TestChallengeWorksOnceAndOldDevicesBindAKey(t *testing.T) {
	srv := setup(t)
	_, tok := registerTV(t, srv, "old", "")
	k, pub := newSigKey(t)
	// No key on file and none sent: refused.
	if st, _ := signIn(t, srv, tok, "old", k, ""); st != 400 {
		t.Fatalf("no key: %d", st)
	}
	// First session binds the key; then the token alone stops working.
	st, sess := signIn(t, srv, tok, "old", k, pub)
	if st != 200 {
		t.Fatalf("bind: %d", st)
	}
	if st, _, _ := callH(t, srv, "GET", "/api/devices/me", tok, "", nil); st != 401 {
		t.Fatalf("bound device without session: %d", st)
	}
	if st, _, _ := callH(t, srv, "GET", "/api/devices/me", tok, sess, nil); st != 200 {
		t.Fatalf("bound device with session: %d", st)
	}
	// Once bound, a different key can't replace it.
	k2, pub2 := newSigKey(t)
	if st, _ := signIn(t, srv, tok, "old", k2, pub2); st != 403 {
		t.Fatalf("key swap: %d", st)
	}
	// A challenge signs in once.
	_, b, _ := callH(t, srv, "GET", "/api/auth/challenge", tok, "", nil)
	var c struct{ Nonce string }
	json.Unmarshal(b, &c)
	h := sha256.Sum256(proofMessage("old", c.Nonce))
	sig, _ := ecdsa.SignASN1(rand.Reader, k, h[:])
	body, _ := json.Marshal(map[string]string{"nonce": c.Nonce, "sig": base64.StdEncoding.EncodeToString(sig)})
	if st, _, _ := callH(t, srv, "POST", "/api/auth/session", tok, "", body); st != 200 {
		t.Fatalf("first use: %d", st)
	}
	if st, _, _ := callH(t, srv, "POST", "/api/auth/session", tok, "", body); st != 403 {
		t.Fatalf("replayed challenge: %d", st)
	}
	// A forged challenge is refused.
	body, _ = json.Marshal(map[string]string{"nonce": "9999999999999.abc.def", "sig": base64.StdEncoding.EncodeToString(sig)})
	if st, _, _ := callH(t, srv, "POST", "/api/auth/session", tok, "", body); st != 403 {
		t.Fatalf("forged challenge: %d", st)
	}
}

// ---------------------------------------------------------------- at rest

func TestRecordsAndSharedFolderAreEncryptedAtRest(t *testing.T) {
	srv := setup(t)
	_, tok := registerTV(t, srv, "Living room TV", "")
	raw, _ := os.ReadFile(filepath.Join(dataDir, "tokens.json"))
	if !isSealed(raw) || bytes.Contains(raw, []byte("Living room")) {
		t.Fatalf("tokens.json is readable on disk: %q", raw[:min(len(raw), 60)])
	}
	// Files of every size round-trip, including empty and exactly one chunk.
	for _, n := range []int{0, 1, restChunk - 1, restChunk, restChunk + 1, 3*restChunk + 7} {
		body := bytes.Repeat([]byte{byte(n)}, n)
		nm := "holiday video " + strings.Repeat("x", n%5) + ".mp4"
		if st, b := call(t, srv, "PUT", "/api/files/raw?path="+url.QueryEscape("from-tv/"+nm), tok, body); st != 200 {
			t.Fatalf("put %d: %d %s", n, st, b)
		}
		st, got := call(t, srv, "GET", "/api/files/raw?path="+url.QueryEscape("from-tv/"+nm), tok, nil)
		if st != 200 || !bytes.Equal(got, body) {
			t.Fatalf("get %d bytes: %d, got %d", n, st, len(got))
		}
		_, lb := call(t, srv, "GET", "/api/files?path=from-tv", tok, nil)
		var items []sharedItem
		json.Unmarshal(lb, &items)
		found := false
		for _, it := range items {
			if it.Name == nm && it.Size == int64(n) {
				found = true
			}
		}
		if !found {
			t.Fatalf("list after %d bytes: %s", n, lb)
		}
	}
	ents, _ := os.ReadDir(filepath.Join(dataDir, "shared", "from-tv"))
	for _, e := range ents {
		if strings.Contains(e.Name(), "holiday") {
			t.Fatalf("a file name is on disk: %s", e.Name())
		}
		b, _ := os.ReadFile(filepath.Join(dataDir, "shared", "from-tv", e.Name()))
		if bytes.Contains(b, []byte("holiday")) {
			t.Fatal("a file name is inside a file in plain form")
		}
	}
}

func TestTamperedOrCutFilesDontOpen(t *testing.T) {
	setup(t)
	body := bytes.Repeat([]byte("abc"), restChunk)
	sealed := seal(restMeta{Name: "x"}, body)
	if got, err := unseal(sealed); err != nil || !bytes.Equal(got, body) {
		t.Fatalf("round trip: %v", err)
	}
	bad := append([]byte{}, sealed...)
	bad[len(bad)-20] ^= 1
	if _, err := unseal(bad); err == nil {
		t.Fatal("a changed file opened")
	}
	// Cut exactly at a chunk boundary: the last chunk wasn't marked last.
	hdr := len(sealed) - int(int64(len(body))+3*16)
	if _, err := unseal(sealed[:hdr+restChunk+16]); err == nil {
		t.Fatal("a cut-off file opened")
	}
}

func TestOldPlainDataIsEncryptedOnce(t *testing.T) {
	setup(t)
	os.WriteFile(filepath.Join(dataDir, "tokens.json"), []byte(`[{"tv":"a","name":"Kitchen TV","hash":"x"}]`), 0o600)
	os.MkdirAll(filepath.Join(dataDir, "sync", "g1"), 0o700)
	os.WriteFile(filepath.Join(dataDir, "sync", "g1", "tvs.json"), []byte(`[{"id":"a","name":"Kitchen TV"}]`), 0o600)
	os.MkdirAll(filepath.Join(dataDir, "shared", "to-tv"), 0o700)
	os.WriteFile(filepath.Join(dataDir, "shared", "to-tv", "notes.txt"), []byte("hello"), 0o600)
	if n := migrateAtRest(); n != 3 {
		t.Fatalf("migrated %d files, want 3", n)
	}
	if n := migrateAtRest(); n != 0 {
		t.Fatalf("second run migrated %d", n)
	}
	if ts := tokens(); len(ts) != 1 || ts[0].Name != "Kitchen TV" {
		t.Fatalf("tokens after migration: %+v", ts)
	}
	if _, err := os.Stat(filepath.Join(dataDir, "shared", "to-tv", "notes.txt")); err == nil {
		t.Fatal("the plain copy is still there")
	}
	var out bytes.Buffer
	if err := getShared("to-tv", "notes.txt", &out); err != nil || out.String() != "hello" {
		t.Fatalf("shared file after migration: %v %q", err, out.String())
	}
	// A wrong key is refused instead of silently making a new one.
	os.WriteFile(filepath.Join(dataDir, "keys", "at-rest.key"), []byte(strings.Repeat("ab", 32)), 0o600)
	restKeyVal = nil
	defer func() { restKeyVal = nil; recover() }()
	restKey()
	t.Fatal("a wrong key was accepted")
}
