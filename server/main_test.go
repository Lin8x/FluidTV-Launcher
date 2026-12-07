package main

import (
	"bytes"
	"encoding/json"
	"io"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"strings"
	"testing"
)

func setup(t *testing.T) *httptest.Server {
	t.Helper()
	dataDir = t.TempDir()
	code = "424242"
	fatal = func(err error) { panic(err) }
	srv := httptest.NewServer(routes())
	t.Cleanup(srv.Close)
	return srv
}

func call(t *testing.T, srv *httptest.Server, method, path, token string, body []byte) (int, []byte) {
	t.Helper()
	req, _ := http.NewRequest(method, srv.URL+path, bytes.NewReader(body))
	if token != "" {
		req.Header.Set("Authorization", "Bearer "+token)
	}
	res, err := http.DefaultClient.Do(req)
	if err != nil {
		t.Fatal(err)
	}
	defer res.Body.Close()
	b, _ := io.ReadAll(res.Body)
	return res.StatusCode, b
}

func registerTV(t *testing.T, srv *httptest.Server, tv, codeIn string) (int, string) {
	st, b := call(t, srv, "POST", "/api/register", "", []byte(`{"tv":"`+tv+`","name":"`+tv+`","code":"`+codeIn+`"}`))
	var out struct{ Token string }
	json.Unmarshal(b, &out)
	return st, out.Token
}

func TestPingAndRegistration(t *testing.T) {
	srv := setup(t)
	if st, b := call(t, srv, "GET", "/api/ping", "", nil); st != 200 || !strings.Contains(string(b), `"app":"fluidtv"`) {
		t.Fatalf("ping: %d %s", st, b)
	}
	st, tok := registerTV(t, srv, "a", "")
	if st != 200 || tok == "" {
		t.Fatalf("first TV should connect without the code: %d", st)
	}
	if st, _ := registerTV(t, srv, "b", ""); st != 403 {
		t.Fatalf("second TV without the code: %d", st)
	}
	if st, _ := registerTV(t, srv, "b", "000000"); st != 403 {
		t.Fatalf("second TV with a wrong code: %d", st)
	}
	if st, _ := registerTV(t, srv, "b", "424242"); st != 200 {
		t.Fatalf("second TV with the code: %d", st)
	}
	// Tokens are stored hashed, never as given.
	raw, _ := os.ReadFile(filepath.Join(dataDir, "tokens.json"))
	if strings.Contains(string(raw), tok) {
		t.Fatal("token stored in the clear")
	}
}

func TestBackupsNeedAuthAndKeepTheNewest(t *testing.T) {
	srv := setup(t)
	_, tok := registerTV(t, srv, "a", "")
	if st, _ := call(t, srv, "GET", "/api/backups", "", nil); st != 401 {
		t.Fatalf("no token: %d", st)
	}
	if st, _ := call(t, srv, "GET", "/api/backups", "wrong", nil); st != 401 {
		t.Fatalf("bad token: %d", st)
	}
	for _, d := range []string{"01", "02", "03", "04"} {
		if st, _ := call(t, srv, "PUT", "/api/backups/fluidtv-2026-12-"+d+"-000000.fluidbak?keep=2", tok, []byte("sealed "+d)); st != 200 {
			t.Fatalf("upload %s: %d", d, st)
		}
	}
	_, b := call(t, srv, "GET", "/api/backups", tok, nil)
	var list []struct{ Name string }
	json.Unmarshal(b, &list)
	if len(list) != 2 || list[0].Name != "fluidtv-2026-12-04-000000.fluidbak" {
		t.Fatalf("retention: %s", b)
	}
	if st, got := call(t, srv, "GET", "/api/backups/fluidtv-2026-12-04-000000.fluidbak", tok, nil); st != 200 || string(got) != "sealed 04" {
		t.Fatalf("download: %d %s", st, got)
	}
}

func TestPathTraversalIsRefused(t *testing.T) {
	srv := setup(t)
	_, tok := registerTV(t, srv, "a", "")
	for _, p := range []string{"/api/backups/..%2f..%2ftokens.json", "/api/backups/%2e%2e"} {
		if st, b := call(t, srv, "GET", p, tok, nil); st == 200 && strings.Contains(string(b), "hash") {
			t.Fatalf("%s leaked %s", p, b)
		}
	}
	if st, _ := call(t, srv, "PUT", "/api/files/raw?path=../../escape.txt", tok, []byte("x")); st == 200 {
		if _, err := os.Stat(filepath.Join(filepath.Dir(dataDir), "escape.txt")); err == nil {
			t.Fatal("wrote outside the data folder")
		}
	}
}

func TestSyncLogRelaysOtherTVsChanges(t *testing.T) {
	srv := setup(t)
	_, tok := registerTV(t, srv, "a", "")
	call(t, srv, "POST", "/api/sync/g1/log", tok, []byte(`{"tv":"a","blobs":["A1","A2"]}`))
	call(t, srv, "POST", "/api/sync/g1/log", tok, []byte(`{"tv":"b","blobs":["B1"]}`))
	_, b := call(t, srv, "GET", "/api/sync/g1/log?after=0&not=a", tok, nil)
	var r struct {
		Seq     int64
		Entries []struct{ TV, Blob string }
	}
	json.Unmarshal(b, &r)
	if r.Seq != 3 || len(r.Entries) != 1 || r.Entries[0].Blob != "B1" {
		t.Fatalf("log: %s", b)
	}
	// Asking again from the last seq returns nothing new (no duplicates).
	_, b = call(t, srv, "GET", "/api/sync/g1/log?after=3&not=a", tok, nil)
	if !strings.Contains(string(b), `"entries":[]`) {
		t.Fatalf("after seq: %s", b)
	}
	call(t, srv, "POST", "/api/sync/g1/tv", tok, []byte(`{"id":"a","name":"Living room"}`))
	if _, b := call(t, srv, "GET", "/api/sync/g1/tvs", tok, nil); !strings.Contains(string(b), "Living room") {
		t.Fatalf("tvs: %s", b)
	}
}

func TestJoinTicketsAreOneTime(t *testing.T) {
	srv := setup(t)
	_, tok := registerTV(t, srv, "a", "")
	ticket := strings.Repeat("ab", 16)
	if st, _ := call(t, srv, "PUT", "/api/join/"+ticket, "", []byte(`{"v":2}`)); st != 401 {
		t.Fatalf("a ticket needs a connected TV: %d", st)
	}
	call(t, srv, "PUT", "/api/join/"+ticket, tok, []byte(`{"v":2}`))
	// The new TV has no token, but may leave its public key ("r").
	if st, _ := call(t, srv, "PUT", "/api/join/"+ticket+"r", "", []byte(`{"pub":"x"}`)); st != 200 {
		t.Fatalf("new TV key: %d", st)
	}
	if st, _ := call(t, srv, "PUT", "/api/join/"+ticket+"k", "", []byte(`{}`)); st != 401 {
		t.Fatalf("only a connected TV may answer: %d", st)
	}
	if st, _ := call(t, srv, "GET", "/api/join/"+ticket, "", nil); st != 200 {
		t.Fatalf("read: %d", st)
	}
	if st, _ := call(t, srv, "GET", "/api/join/"+ticket, "", nil); st != 404 {
		t.Fatalf("second read must fail: %d", st)
	}
}
