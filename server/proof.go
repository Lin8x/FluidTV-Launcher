package main

// Proof of a device's own key. When a device links it sends the public half of a signing key that
// never leaves it (on a TV: an ECDSA P-256 key in the Android Keystore). From then on its token
// alone isn't enough: on connect it signs a one-time challenge and gets a session (12 hours) that
// every request carries next to the token, in X-FluidTV-Session. A stolen token is useless without
// the device, and removing a device stops its token and its sessions on the next request.
//
// Devices linked before 0.2.5 have no signing key yet. They keep working with the token and bind
// a key the first time they ask for a session; after that the key is required.

import (
	"crypto/ecdsa"
	"crypto/hkdf"
	"crypto/hmac"
	"crypto/sha256"
	"crypto/x509"
	"encoding/base64"
	"encoding/hex"
	"encoding/json"
	"io"
	"log/slog"
	"net/http"
	"strconv"
	"strings"
	"sync"
	"time"
)

const (
	sessionTTL   = 12 * time.Hour
	challengeTTL = 2 * time.Minute
)

var usedNonces sync.Map // nonce -> expiry (unix ms); a challenge signs in once

func proofKey(label string) []byte {
	k, err := hkdf.Key(sha256.New, restKey(), nil, label, 32)
	must(err)
	return k
}

func mac(label string, parts ...string) string {
	m := hmac.New(sha256.New, proofKey(label))
	m.Write([]byte(strings.Join(parts, "\n")))
	return hex.EncodeToString(m.Sum(nil))[:32]
}

// proofMessage is what a device signs: label, its id, the challenge and the server's certificate
// fingerprint (so a signature made for one server is no good on another).
func proofMessage(id, nonce string) []byte {
	return []byte("fluidtv-auth-v1\n" + id + "\n" + nonce + "\n" + certFP)
}

func parseSigKey(b64 string) (*ecdsa.PublicKey, bool) {
	der, err := base64.StdEncoding.DecodeString(b64)
	if err != nil {
		return nil, false
	}
	k, err := x509.ParsePKIXPublicKey(der)
	if err != nil {
		return nil, false
	}
	ek, ok := k.(*ecdsa.PublicKey)
	return ek, ok && ek.Curve.Params().Name == "P-256"
}

// newSession: "<expiry ms>.<mac>", bound to the device and its current token.
func newSession(d tvToken) (string, int64) {
	exp := time.Now().Add(sessionTTL).UnixMilli()
	e := strconv.FormatInt(exp, 10)
	return e + "." + mac("fluidtv-session-v1", d.TV, d.Hash, e), exp
}

func sessionOK(d tvToken, s string) bool {
	e, m, ok := strings.Cut(s, ".")
	exp, err := strconv.ParseInt(e, 10, 64)
	if !ok || err != nil || time.Now().UnixMilli() > exp {
		return false
	}
	return hmac.Equal([]byte(m), []byte(mac("fluidtv-session-v1", d.TV, d.Hash, e)))
}

// proven: the request's token is a linked device's and, for a device with a signing key, it
// carries a valid session.
func proven(r *http.Request) (tvToken, bool) {
	d, ok := deviceFor(r)
	if !ok {
		return d, false
	}
	if d.Sig == "" {
		return d, true
	}
	return d, sessionOK(d, r.Header.Get("X-FluidTV-Session"))
}

// GET /api/auth/challenge: a one-time challenge for a linked device to sign.
func authChallenge(w http.ResponseWriter, r *http.Request) {
	if _, ok := deviceFor(r); !ok {
		fail(w, 401, "This device is not linked to this server")
		return
	}
	e := strconv.FormatInt(time.Now().Add(challengeTTL).UnixMilli(), 10)
	n := e + "." + randHex(16)
	writeOut(w, 200, map[string]any{"nonce": n + "." + mac("fluidtv-challenge-v1", n), "fingerprint": certFP})
}

func challengeOK(nonce string) bool {
	i := strings.LastIndex(nonce, ".")
	if i < 0 {
		return false
	}
	n, m := nonce[:i], nonce[i+1:]
	e, _, _ := strings.Cut(n, ".")
	exp, err := strconv.ParseInt(e, 10, 64)
	now := time.Now().UnixMilli()
	if err != nil || now > exp || !hmac.Equal([]byte(m), []byte(mac("fluidtv-challenge-v1", n))) {
		return false
	}
	usedNonces.Range(func(k, v any) bool {
		if v.(int64) < now {
			usedNonces.Delete(k)
		}
		return true
	})
	_, used := usedNonces.LoadOrStore(nonce, exp)
	return !used
}

// POST /api/auth/session {nonce, sig, key?}: the device signs the challenge with its key (and, the
// first time for a device linked before 0.2.5, sends that key) and gets a session.
func authSession(w http.ResponseWriter, r *http.Request) {
	d, ok := deviceFor(r)
	if !ok {
		fail(w, 401, "This device is not linked to this server")
		return
	}
	var in struct{ Nonce, Sig, Key string }
	if r.Method != http.MethodPost || json.NewDecoder(io.LimitReader(r.Body, 8192)).Decode(&in) != nil {
		fail(w, 400, "bad request")
		return
	}
	keyB64 := d.Sig
	if keyB64 == "" {
		keyB64 = in.Key
	}
	pub, ok := parseSigKey(keyB64)
	if !ok {
		fail(w, 400, "send this device's signing key (ECDSA P-256, X.509 public key, base64)")
		return
	}
	sig, err := base64.StdEncoding.DecodeString(in.Sig)
	h := sha256.Sum256(proofMessage(d.TV, in.Nonce))
	if err != nil || !challengeOK(in.Nonce) || !ecdsa.VerifyASN1(pub, h[:], sig) {
		slog.Warn("device key proof failed", "device", d.TV, "ip", clientIP(r))
		fail(w, 403, "This device couldn't prove it holds its key")
		return
	}
	if d.Sig == "" {
		mu.Lock()
		ts := tokens()
		for i := range ts {
			if ts[i].TV == d.TV && ts[i].Hash == d.Hash {
				ts[i].Sig = keyB64
			}
		}
		must(writeJSON(path("tokens.json"), ts))
		mu.Unlock()
		slog.Info("device key bound", "device", d.TV)
	}
	s, exp := newSession(d)
	writeOut(w, 200, map[string]any{"session": s, "expires": exp})
}
