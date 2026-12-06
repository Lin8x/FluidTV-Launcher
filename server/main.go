// FluidTV server: the optional companion for FluidTV Launcher.
//
// It stores encrypted backups, relays encrypted sync changes between your TVs, hands a new TV
// its join ticket, shares a folder with your PC, and can fetch weather and update lists so
// your TVs never have to. Everything a TV sends is end-to-end encrypted before it arrives here:
// this server only ever sees locked blobs.
package main

import (
	"crypto/rand"
	"crypto/sha256"
	"crypto/subtle"
	"encoding/hex"
	"encoding/json"
	"fmt"
	"html/template"
	"io"
	"log"
	"net"
	"net/http"
	"net/url"
	"os"
	"path/filepath"
	"sort"
	"strconv"
	"strings"
	"sync"
	"time"

	"github.com/hashicorp/mdns"
)

// version is set at build time from the VERSION file (-ldflags "-X main.version=...").
var version = "dev"

var (
	dataDir = env("FLUIDTV_DATA", "/data")
	port    = env("FLUIDTV_PORT", "8686")
	name    = env("FLUIDTV_NAME", "FluidTV server")
	mu      sync.Mutex
	code    string
)

func env(k, d string) string {
	if v := os.Getenv(k); v != "" {
		return v
	}
	return d
}

func must(err error) {
	if err != nil {
		log.Fatal(err)
	}
}

func randHex(n int) string { b := make([]byte, n); rand.Read(b); return hex.EncodeToString(b) }
func sha(s string) string  { h := sha256.Sum256([]byte(s)); return hex.EncodeToString(h[:]) }

// ---------------------------------------------------------------- storage helpers

func path(parts ...string) string { return filepath.Join(append([]string{dataDir}, parts...)...) }

func readJSON(p string, v any) error {
	b, err := os.ReadFile(p)
	if err != nil {
		return err
	}
	return json.Unmarshal(b, v)
}

func writeJSON(p string, v any) error {
	os.MkdirAll(filepath.Dir(p), 0o700)
	b, _ := json.MarshalIndent(v, "", " ")
	tmp := p + ".tmp"
	if err := os.WriteFile(tmp, b, 0o600); err != nil {
		return err
	}
	return os.Rename(tmp, p)
}

// safeName keeps file names inside their folder.
func safeName(s string) (string, bool) {
	s = filepath.Base(strings.TrimSpace(s))
	if s == "" || s == "." || s == ".." || strings.ContainsAny(s, "/\\\x00") {
		return "", false
	}
	return s, true
}

// safeRel keeps a relative path inside the shared folder.
func safeRel(base, rel string) (string, bool) {
	p := filepath.Join(base, filepath.Clean("/"+rel))
	if !strings.HasPrefix(p, filepath.Clean(base)) {
		return "", false
	}
	return p, true
}

func writeOut(w http.ResponseWriter, code int, v any) {
	w.Header().Set("Content-Type", "application/json")
	w.WriteHeader(code)
	json.NewEncoder(w).Encode(v)
}

func fail(w http.ResponseWriter, code int, why string) {
	writeOut(w, code, map[string]string{"why": why})
}

// ---------------------------------------------------------------- TVs and auth

type tvToken struct {
	TV    string `json:"tv"`
	Name  string `json:"name"`
	Hash  string `json:"hash"`
	Added int64  `json:"added"`
}

func tokens() []tvToken {
	var t []tvToken
	readJSON(path("tokens.json"), &t)
	return t
}

func authed(r *http.Request) bool {
	tok := strings.TrimPrefix(r.Header.Get("Authorization"), "Bearer ")
	if tok == "" {
		return false
	}
	h := sha(tok)
	for _, t := range tokens() {
		if subtle.ConstantTimeCompare([]byte(t.Hash), []byte(h)) == 1 {
			return true
		}
	}
	return false
}

func auth(next http.HandlerFunc) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		if !authed(r) {
			fail(w, 401, "This TV is not connected to this server")
			return
		}
		next(w, r)
	}
}

// The first TV connects freely. After that a TV needs the server code (shown in the log and dashboard).
func register(w http.ResponseWriter, r *http.Request) {
	var in struct{ TV, Name, Code string }
	if json.NewDecoder(io.LimitReader(r.Body, 4096)).Decode(&in) != nil || in.TV == "" {
		fail(w, 400, "bad request")
		return
	}
	mu.Lock()
	defer mu.Unlock()
	ts := tokens()
	if len(ts) > 0 && subtle.ConstantTimeCompare([]byte(in.Code), []byte(code)) != 1 {
		fail(w, 403, "server code needed")
		return
	}
	tok := randHex(24)
	keep := ts[:0]
	for _, t := range ts {
		if t.TV != in.TV {
			keep = append(keep, t)
		}
	}
	keep = append(keep, tvToken{TV: in.TV, Name: in.Name, Hash: sha(tok), Added: time.Now().UnixMilli()})
	must(writeJSON(path("tokens.json"), keep))
	log.Printf("TV connected: %s", in.Name)
	writeOut(w, 200, map[string]string{"token": tok})
}

// ---------------------------------------------------------------- backups

func backups(w http.ResponseWriter, r *http.Request) {
	dir := path("backups")
	os.MkdirAll(dir, 0o700)
	rest := strings.TrimPrefix(r.URL.Path, "/api/backups")
	rest = strings.TrimPrefix(rest, "/")
	if rest == "" {
		ents, _ := os.ReadDir(dir)
		type item struct {
			Name string `json:"name"`
			Size int64  `json:"size"`
			Time int64  `json:"time"`
		}
		out := []item{}
		for _, e := range ents {
			if i, err := e.Info(); err == nil && !e.IsDir() && !strings.HasSuffix(e.Name(), ".tmp") {
				out = append(out, item{e.Name(), i.Size(), i.ModTime().UnixMilli()})
			}
		}
		sort.Slice(out, func(a, b int) bool { return out[a].Name > out[b].Name })
		writeOut(w, 200, out)
		return
	}
	n, ok := safeName(rest)
	if !ok {
		fail(w, 400, "bad name")
		return
	}
	p := filepath.Join(dir, n)
	switch r.Method {
	case http.MethodGet:
		http.ServeFile(w, r, p)
	case http.MethodPut:
		f, err := os.CreateTemp(dir, "up-*.tmp")
		if err != nil {
			fail(w, 500, err.Error())
			return
		}
		_, err = io.Copy(f, io.LimitReader(r.Body, 512<<20))
		f.Close()
		if err != nil || os.Rename(f.Name(), p) != nil {
			os.Remove(f.Name())
			fail(w, 500, "could not save")
			return
		}
		if keep, err := strconv.Atoi(r.URL.Query().Get("keep")); err == nil && keep > 0 {
			ents, _ := os.ReadDir(dir)
			var names []string
			for _, e := range ents {
				if strings.HasSuffix(e.Name(), ".fluidbak") {
					names = append(names, e.Name())
				}
			}
			sort.Sort(sort.Reverse(sort.StringSlice(names)))
			for i := keep; i < len(names); i++ {
				os.Remove(filepath.Join(dir, names[i]))
			}
		}
		writeOut(w, 200, map[string]bool{"ok": true})
	case http.MethodDelete:
		os.Remove(p)
		writeOut(w, 200, map[string]bool{"ok": true})
	default:
		fail(w, 405, "method")
	}
}

// ---------------------------------------------------------------- sync

type logEntry struct {
	Seq  int64  `json:"seq"`
	TV   string `json:"tv"`
	Blob string `json:"blob"`
}

type tvInfo struct {
	ID      string   `json:"id"`
	Name    string   `json:"name"`
	Model   string   `json:"model"`
	Version string   `json:"version"`
	Last    int64    `json:"last"`
	Own     []string `json:"own"`
}

func syncHandler(w http.ResponseWriter, r *http.Request) {
	parts := strings.Split(strings.Trim(strings.TrimPrefix(r.URL.Path, "/api/sync/"), "/"), "/")
	if len(parts) < 2 {
		fail(w, 404, "not found")
		return
	}
	group, ok := safeName(parts[0])
	if !ok || len(group) > 64 {
		fail(w, 400, "bad group")
		return
	}
	mu.Lock()
	defer mu.Unlock()
	tvsFile := path("sync", group, "tvs.json")
	logFile := path("sync", group, "log.json")
	var tvs []tvInfo
	readJSON(tvsFile, &tvs)
	switch {
	case parts[1] == "tv" && r.Method == http.MethodPost:
		var t tvInfo
		if json.NewDecoder(io.LimitReader(r.Body, 16384)).Decode(&t) != nil || t.ID == "" {
			fail(w, 400, "bad tv")
			return
		}
		t.Last = time.Now().UnixMilli()
		found := false
		for i := range tvs {
			if tvs[i].ID == t.ID {
				tvs[i] = t
				found = true
			}
		}
		if !found {
			tvs = append(tvs, t)
		}
		must(writeJSON(tvsFile, tvs))
		writeOut(w, 200, map[string]bool{"ok": true})
	case parts[1] == "tvs":
		if tvs == nil {
			tvs = []tvInfo{}
		}
		writeOut(w, 200, tvs)
	case parts[1] == "tv" && len(parts) == 3 && r.Method == http.MethodDelete:
		keep := tvs[:0]
		for _, t := range tvs {
			if t.ID != parts[2] {
				keep = append(keep, t)
			}
		}
		must(writeJSON(tvsFile, keep))
		writeOut(w, 200, map[string]bool{"ok": true})
	case parts[1] == "log" && r.Method == http.MethodPost:
		var in struct {
			TV    string   `json:"tv"`
			Blobs []string `json:"blobs"`
		}
		if json.NewDecoder(io.LimitReader(r.Body, 8<<20)).Decode(&in) != nil {
			fail(w, 400, "bad log")
			return
		}
		var all []logEntry
		readJSON(logFile, &all)
		seq := int64(0)
		if len(all) > 0 {
			seq = all[len(all)-1].Seq
		}
		for _, b := range in.Blobs {
			seq++
			all = append(all, logEntry{seq, in.TV, b})
		}
		if len(all) > 20000 { // keep the log small; an offline TV that falls this far behind re-syncs from a backup
			all = all[len(all)-20000:]
		}
		must(writeJSON(logFile, all))
		writeOut(w, 200, map[string]int64{"seq": seq})
	case parts[1] == "log":
		var all []logEntry
		readJSON(logFile, &all)
		after, _ := strconv.ParseInt(r.URL.Query().Get("after"), 10, 64)
		not := r.URL.Query().Get("not")
		out := []logEntry{}
		last := after
		for _, e := range all {
			if e.Seq > after {
				last = e.Seq
				if e.TV != not {
					out = append(out, e)
				}
			}
		}
		writeOut(w, 200, map[string]any{"seq": last, "entries": out})
	default:
		fail(w, 404, "not found")
	}
}

// ---------------------------------------------------------------- joining a new TV

// A join ticket holds the group key, wrapped on the TV with a key derived from six words.
// It is readable once, for ten minutes. The words themselves never reach this server.
func join(w http.ResponseWriter, r *http.Request) {
	id, ok := safeName(strings.TrimPrefix(r.URL.Path, "/api/join/"))
	// 32 hex chars, plus "r" (the new TV's public key) or "k" (the sealed answer) for the post-quantum join.
	if !ok || len(id) < 32 || len(id) > 33 {
		fail(w, 400, "bad ticket")
		return
	}
	p := path("join", id)
	mu.Lock()
	defer mu.Unlock()
	switch r.Method {
	case http.MethodPut:
		// The new TV has no token yet; it may only leave its public key ("r"), which is small.
		newTV := len(id) == 33 && strings.HasSuffix(id, "r")
		if !newTV && !authed(r) {
			fail(w, 401, "not connected")
			return
		}
		limit := int64(4 << 20)
		if newTV {
			limit = 64 << 10
		}
		b, _ := io.ReadAll(io.LimitReader(r.Body, limit))
		os.MkdirAll(filepath.Dir(p), 0o700)
		must(os.WriteFile(p, b, 0o600))
		writeOut(w, 200, map[string]bool{"ok": true})
	case http.MethodGet:
		st, err := os.Stat(p)
		if err != nil || time.Since(st.ModTime()) > 10*time.Minute {
			os.Remove(p)
			fail(w, 404, "These words are old or were already used")
			return
		}
		b, _ := os.ReadFile(p)
		os.Remove(p)
		w.Header().Set("Content-Type", "application/json")
		w.Write(b)
	default:
		fail(w, 405, "method")
	}
}

// ---------------------------------------------------------------- shared files with your PC

func files(w http.ResponseWriter, r *http.Request) {
	base := path("shared")
	os.MkdirAll(filepath.Join(base, "to-tv"), 0o755)
	os.MkdirAll(filepath.Join(base, "from-tv"), 0o755)
	p, ok := safeRel(base, r.URL.Query().Get("path"))
	if !ok {
		fail(w, 400, "bad path")
		return
	}
	raw := strings.HasSuffix(r.URL.Path, "/raw")
	switch {
	case raw && r.Method == http.MethodGet:
		http.ServeFile(w, r, p)
	case raw && r.Method == http.MethodPut:
		os.MkdirAll(filepath.Dir(p), 0o755)
		f, err := os.Create(p + ".part")
		if err != nil {
			fail(w, 500, err.Error())
			return
		}
		_, err = io.Copy(f, io.LimitReader(r.Body, 8<<30))
		f.Close()
		if err != nil || os.Rename(p+".part", p) != nil {
			fail(w, 500, "could not save")
			return
		}
		writeOut(w, 200, map[string]bool{"ok": true})
	case raw && r.Method == http.MethodDelete:
		os.RemoveAll(p)
		writeOut(w, 200, map[string]bool{"ok": true})
	default:
		type item struct {
			Name string `json:"name"`
			Dir  bool   `json:"dir"`
			Size int64  `json:"size"`
			Time int64  `json:"time"`
		}
		out := []item{}
		ents, _ := os.ReadDir(p)
		for _, e := range ents {
			if i, err := e.Info(); err == nil && !strings.HasSuffix(e.Name(), ".part") {
				out = append(out, item{e.Name(), e.IsDir(), i.Size(), i.ModTime().UnixMilli()})
			}
		}
		writeOut(w, 200, out)
	}
}

// ---------------------------------------------------------------- weather and updates, fetched for the TVs

var cache = struct {
	sync.Mutex
	m map[string]struct {
		at   time.Time
		body []byte
	}
}{m: map[string]struct {
	at   time.Time
	body []byte
}{}}

func proxyGet(w http.ResponseWriter, u string, ttl time.Duration) {
	cache.Lock()
	c, hit := cache.m[u]
	cache.Unlock()
	if !hit || time.Since(c.at) > ttl {
		req, _ := http.NewRequest("GET", u, nil)
		req.Header.Set("User-Agent", "FluidTV-server/"+version)
		res, err := (&http.Client{Timeout: 20 * time.Second}).Do(req)
		if err != nil {
			fail(w, 502, err.Error())
			return
		}
		b, _ := io.ReadAll(io.LimitReader(res.Body, 4<<20))
		res.Body.Close()
		if res.StatusCode != 200 {
			fail(w, 502, res.Status)
			return
		}
		c = struct {
			at   time.Time
			body []byte
		}{time.Now(), b}
		cache.Lock()
		cache.m[u] = c
		cache.Unlock()
	}
	w.Header().Set("Content-Type", "application/json")
	w.Write(c.body)
}

func weather(w http.ResponseWriter, r *http.Request) {
	if strings.HasSuffix(r.URL.Path, "/geo") {
		proxyGet(w, "https://geocoding-api.open-meteo.com/v1/search?count=1&name="+url.QueryEscape(r.URL.Query().Get("name")), 24*time.Hour)
		return
	}
	proxyGet(w, "https://api.open-meteo.com/v1/forecast?"+r.URL.RawQuery, 15*time.Minute)
}

func releases(w http.ResponseWriter, r *http.Request) {
	proxyGet(w, "https://api.github.com/repos/Lin8x/FluidTV-Launcher/releases?per_page=10", time.Hour)
}

func crash(w http.ResponseWriter, r *http.Request) {
	b, _ := io.ReadAll(io.LimitReader(r.Body, 64<<10))
	os.MkdirAll(path("crash"), 0o700)
	os.WriteFile(path("crash", time.Now().Format("2006-01-02-150405")+".txt"), b, 0o600)
	writeOut(w, 200, map[string]bool{"ok": true})
}

// ---------------------------------------------------------------- dashboard

var page = template.Must(template.New("p").Parse(`<!DOCTYPE html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>{{.Name}}</title><style>body{font:16px/1.5 system-ui,sans-serif;max-width:860px;margin:30px auto;padding:0 16px;background:#07090f;color:#eef1f8}
h1{margin:0}.m{color:#98a1b6}.card{background:#ffffff12;border-radius:14px;padding:16px 18px;margin:14px 0}code{font-size:20px;background:#ffffff1a;padding:2px 8px;border-radius:6px}
table{width:100%;border-collapse:collapse}td{padding:4px 0;border-bottom:1px solid #ffffff12}input,button{font:inherit;padding:8px 12px;border-radius:10px;border:0}</style></head><body>
<h1>{{.Name}}</h1><p class="m">FluidTV server {{.Version}} · everything your TVs send here is encrypted on the TV first</p>
{{if .In}}
<div class="card"><b>Server code</b><p class="m">A new TV asks for this when it connects (the first TV does not).</p><code>{{.Code}}</code></div>
<div class="card"><b>TVs</b><table>{{range .TVs}}<tr><td>{{.Name}}</td><td class="m">connected {{.Added}}</td></tr>{{else}}<tr><td class="m">None yet. In FluidTV: Settings › System › Backup and server › Your FluidTV server.</td></tr>{{end}}</table></div>
<div class="card"><b>Backups</b> <span class="m">({{len .Backups}}, encrypted)</span><table>{{range .Backups}}<tr><td>{{.}}</td></tr>{{end}}</table></div>
<div class="card"><b>Send files to your TVs</b><p class="m">They land in Files › From PC on every TV that has "Share with computer" on. Files your TVs send are in the from-tv folder.</p>
<form method="post" action="/upload" enctype="multipart/form-data"><input type="file" name="f" multiple> <button>Send</button></form></div>
{{else}}<div class="card"><form method="post" action="/login"><p>Type the server code from the server's log to open the dashboard.</p><input name="code" autofocus> <button>Open</button></form></div>{{end}}
</body></html>`))

func dashboard(w http.ResponseWriter, r *http.Request) {
	if r.URL.Path != "/" {
		http.NotFound(w, r)
		return
	}
	c, _ := r.Cookie("ftv")
	in := c != nil && subtle.ConstantTimeCompare([]byte(c.Value), []byte(sha("dash"+code))) == 1
	var tvs []map[string]string
	for _, t := range tokens() {
		tvs = append(tvs, map[string]string{"Name": t.Name, "Added": time.UnixMilli(t.Added).Format("2 Jan 2006")})
	}
	var bks []string
	ents, _ := os.ReadDir(path("backups"))
	for _, e := range ents {
		bks = append(bks, e.Name())
	}
	sort.Sort(sort.Reverse(sort.StringSlice(bks)))
	page.Execute(w, map[string]any{"Name": name, "Version": version, "In": in, "Code": code, "TVs": tvs, "Backups": bks})
}

func login(w http.ResponseWriter, r *http.Request) {
	if subtle.ConstantTimeCompare([]byte(strings.TrimSpace(r.FormValue("code"))), []byte(code)) == 1 {
		http.SetCookie(w, &http.Cookie{Name: "ftv", Value: sha("dash" + code), HttpOnly: true, SameSite: http.SameSiteStrictMode, Path: "/"})
	}
	http.Redirect(w, r, "/", http.StatusSeeOther)
}

func upload(w http.ResponseWriter, r *http.Request) {
	c, _ := r.Cookie("ftv")
	if c == nil || subtle.ConstantTimeCompare([]byte(c.Value), []byte(sha("dash"+code))) != 1 {
		http.Redirect(w, r, "/", http.StatusSeeOther)
		return
	}
	if err := r.ParseMultipartForm(64 << 20); err != nil {
		fail(w, 400, err.Error())
		return
	}
	dir := path("shared", "to-tv")
	os.MkdirAll(dir, 0o755)
	for _, fh := range r.MultipartForm.File["f"] {
		n, ok := safeName(fh.Filename)
		if !ok {
			continue
		}
		src, err := fh.Open()
		if err != nil {
			continue
		}
		dst, err := os.Create(filepath.Join(dir, n))
		if err == nil {
			io.Copy(dst, src)
			dst.Close()
		}
		src.Close()
	}
	http.Redirect(w, r, "/", http.StatusSeeOther)
}

// ---------------------------------------------------------------- main

// health is "fluidtv-server health": exit 0 if the server on this machine answers /api/ping.
// The image has no shell or curl, so Docker's HEALTHCHECK runs the binary itself.
func health() int {
	c := &http.Client{Timeout: 3 * time.Second}
	r, err := c.Get("http://127.0.0.1:" + port + "/api/ping")
	if err != nil {
		fmt.Fprintln(os.Stderr, err)
		return 1
	}
	r.Body.Close()
	if r.StatusCode != http.StatusOK {
		fmt.Fprintln(os.Stderr, "status", r.StatusCode)
		return 1
	}
	return 0
}

func main() {
	if len(os.Args) > 1 && os.Args[1] == "health" {
		os.Exit(health())
	}
	must(os.MkdirAll(dataDir, 0o700))
	if b, err := os.ReadFile(path("code")); err == nil {
		code = strings.TrimSpace(string(b))
	}
	if c := os.Getenv("FLUIDTV_CODE"); c != "" {
		code = c
	}
	if code == "" {
		b := make([]byte, 3)
		rand.Read(b)
		code = fmt.Sprintf("%06d", (int(b[0])<<16|int(b[1])<<8|int(b[2]))%1000000)
		must(os.WriteFile(path("code"), []byte(code), 0o600))
	}

	mux := routes()

	// Let TVs find this server with mDNS (_fluidtv._tcp). Needs host networking in Docker.
	if os.Getenv("FLUIDTV_MDNS") != "0" {
		p, _ := strconv.Atoi(port)
		host, _ := os.Hostname()
		var ips []net.IP
		if addrs, err := net.InterfaceAddrs(); err == nil {
			for _, a := range addrs {
				if n, ok := a.(*net.IPNet); ok && n.IP.To4() != nil && !n.IP.IsLoopback() {
					ips = append(ips, n.IP)
				}
			}
		}
		if svc, err := mdns.NewMDNSService(host, "_fluidtv._tcp", "", "", p, ips, []string{"app=fluidtv", "v=" + version}); err == nil {
			if s, err := mdns.NewServer(&mdns.Config{Zone: svc}); err == nil {
				defer s.Shutdown()
				log.Printf("Announcing _fluidtv._tcp on port %d", p)
			} else {
				log.Printf("mDNS off: %v", err)
			}
		}
	}

	log.Printf("FluidTV server %s on :%s, data in %s", version, port, dataDir)
	log.Printf("Server code for new TVs and the dashboard: %s", code)
	srv := &http.Server{Addr: ":" + port, Handler: mux, ReadHeaderTimeout: 10 * time.Second}
	must(srv.ListenAndServe())
}

// routes is every endpoint, in one place so tests can serve them.
func routes() *http.ServeMux {
	mux := http.NewServeMux()
	mux.HandleFunc("/api/ping", func(w http.ResponseWriter, r *http.Request) {
		writeOut(w, 200, map[string]string{"app": "fluidtv", "version": version, "name": name})
	})
	mux.HandleFunc("/api/register", register)
	mux.HandleFunc("/api/backups", auth(backups))
	mux.HandleFunc("/api/backups/", auth(backups))
	mux.HandleFunc("/api/sync/", auth(syncHandler))
	mux.HandleFunc("/api/join/", join)
	mux.HandleFunc("/api/files", auth(files))
	mux.HandleFunc("/api/files/raw", auth(files))
	mux.HandleFunc("/api/weather", weather)
	mux.HandleFunc("/api/weather/geo", weather)
	mux.HandleFunc("/api/update/releases", releases)
	mux.HandleFunc("/api/crash", auth(crash))
	mux.HandleFunc("/login", login)
	mux.HandleFunc("/upload", upload)
	mux.HandleFunc("/", dashboard)

	return mux
}
