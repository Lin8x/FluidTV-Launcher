// FluidTV server: the optional companion for FluidTV Launcher.
//
// It stores encrypted backups, relays encrypted sync changes between your TVs, hands a new TV
// its join ticket, shares a folder with your PC, and can fetch weather and update lists so
// your TVs never have to. Everything a TV sends is end-to-end encrypted before it arrives here:
// this server only ever sees locked blobs.
package main

import (
	"context"
	"crypto/rand"
	"crypto/sha256"
	"crypto/subtle"
	"crypto/tls"
	"encoding/hex"
	"encoding/json"
	"fmt"
	"html/template"
	"io"
	"log"
	"log/slog"
	"net"
	"net/http"
	"net/url"
	"os"
	"os/signal"
	"path/filepath"
	"sort"
	"strconv"
	"strings"
	"sync"
	"syscall"
	"time"

	"github.com/hashicorp/mdns"
)

// version is set at build time from the VERSION file (-ldflags "-X main.version=...").
var version = "dev"

var (
	cfg     Config
	dataDir = "/data"
	port    = strconv.Itoa(DefaultPort)
	name    = "FluidTV server"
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
		fatal(err)
	}
}

// fatal stops the server (tests make it panic instead).
var fatal = func(err error) {
	slog.Error("fatal", "err", err)
	os.Exit(1)
}

func randHex(n int) string { b := make([]byte, n); rand.Read(b); return hex.EncodeToString(b) }
func sha(s string) string  { h := sha256.Sum256([]byte(s)); return hex.EncodeToString(h[:]) }

// ---------------------------------------------------------------- storage helpers

func path(parts ...string) string { return filepath.Join(append([]string{dataDir}, parts...)...) }

// readJSON and writeJSON keep the server's own records encrypted at rest (atrest.go).
func readJSON(p string, v any) error {
	b, err := readSealed(p)
	if err != nil {
		return err
	}
	return json.Unmarshal(b, v)
}

func writeJSON(p string, v any) error {
	os.MkdirAll(filepath.Dir(p), 0o700)
	b, _ := json.Marshal(v)
	return writeSealed(p, b)
}

// writeDurable writes a file so that a crash or power cut leaves either the old or the new version:
// a temporary file, synced to disk, renamed over the old one, then the folder synced.
func writeDurable(p string, b []byte) error {
	os.MkdirAll(filepath.Dir(p), 0o700)
	tmp := p + ".tmp"
	f, err := os.OpenFile(tmp, os.O_CREATE|os.O_WRONLY|os.O_TRUNC, 0o600)
	if err != nil {
		return err
	}
	if _, err = f.Write(b); err == nil {
		err = f.Sync()
	}
	if cerr := f.Close(); err == nil {
		err = cerr
	}
	if err != nil {
		os.Remove(tmp)
		return err
	}
	if err := os.Rename(tmp, p); err != nil {
		return err
	}
	if d, err := os.Open(filepath.Dir(p)); err == nil {
		d.Sync()
		d.Close()
	}
	return nil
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
	if parts[1] == "log" && r.Method == http.MethodGet {
		logLongPoll(w, r, group)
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
		syncWrites.Add(int64(len(in.Blobs)))
		bump(group)
		writeOut(w, 200, map[string]int64{"seq": seq})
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

// The folder is kept encrypted on the server's disk (atrest.go); the API is unchanged: ?path=to-tv
// or from-tv lists one, ?path=to-tv/<name> on /api/files/raw gets, puts or deletes one file.
func files(w http.ResponseWriter, r *http.Request) {
	d, nm, ok := sharedPath(r.URL.Query().Get("path"))
	if !ok {
		fail(w, 400, "bad path")
		return
	}
	raw := strings.HasSuffix(r.URL.Path, "/raw")
	switch {
	case !raw && nm == "":
		writeOut(w, 200, listShared(d))
	case raw && nm != "" && r.Method == http.MethodGet:
		w.Header().Set("Content-Type", "application/octet-stream")
		if err := getShared(d, nm, w); err == os.ErrNotExist {
			fail(w, 404, "no such file")
		} else if err != nil {
			slog.Warn("shared file", "err", err)
		}
	case raw && nm != "" && r.Method == http.MethodPut:
		if err := putShared(d, nm, time.Now().UnixMilli(), io.LimitReader(r.Body, 8<<30)); err != nil {
			fail(w, 500, "could not save")
			return
		}
		writeOut(w, 200, map[string]bool{"ok": true})
	case raw && nm != "" && r.Method == http.MethodDelete:
		removeShared(d, nm)
		writeOut(w, 200, map[string]bool{"ok": true})
	default:
		fail(w, 405, "method")
	}
}

// sharedPath splits "to-tv/name.mp4" into the folder and a safe file name.
func sharedPath(p string) (dir, nm string, ok bool) {
	p = strings.Trim(filepath.ToSlash(strings.TrimSpace(p)), "/")
	dir, nm, _ = strings.Cut(p, "/")
	if dir != "to-tv" && dir != "from-tv" {
		return "", "", false
	}
	if nm == "" {
		return dir, "", true
	}
	if strings.Contains(nm, "/") {
		return "", "", false
	}
	nm, ok = safeName(nm)
	return dir, nm, ok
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
	writeSealed(path("crash", time.Now().Format("2006-01-02-150405")+".txt"), b)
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
	for _, fh := range r.MultipartForm.File["f"] {
		n, ok := safeName(fh.Filename)
		if !ok {
			continue
		}
		src, err := fh.Open()
		if err != nil {
			continue
		}
		if err := putShared("to-tv", n, time.Now().UnixMilli(), src); err != nil {
			slog.Warn("upload", "err", err)
		}
		src.Close()
	}
	http.Redirect(w, r, "/", http.StatusSeeOther)
}

// ---------------------------------------------------------------- main

func main() {
	cmd, args := "serve", os.Args[1:]
	if len(args) > 0 && !strings.HasPrefix(args[0], "-") {
		cmd, args = args[0], args[1:]
	}
	switch cmd {
	case "serve":
		os.Exit(serve(args))
	case "health":
		os.Exit(cliHealth(args))
	case "status":
		os.Exit(cliStatus(args))
	case "pair":
		os.Exit(cliPair(args))
	case "files":
		os.Exit(cliFiles(args))
	case "install", "uninstall":
		os.Exit(cliInstall(cmd, args))
	case "update":
		os.Exit(cliUpdate(args))
	case "version", "--version", "-v":
		fmt.Println("fluidtv-server", version)
	case "help", "-h", "--help":
		fmt.Print(usageText)
	default:
		fmt.Fprintf(os.Stderr, "Unknown command %q.\n\n%s", cmd, usageText)
		os.Exit(2)
	}
}

const usageText = `FluidTV server: backups, sync and linking for FluidTV Launcher. Port 8686 by default.

  fluidtv-server [serve] [flags]   run it (this is what Docker and the service do)
  fluidtv-server status            address, port, certificate, linked devices, storage
  fluidtv-server pair              a one-time code and QR to link a TV, phone or PC
  fluidtv-server files             ls, get, put or rm files in the shared folder (encrypted on disk)
  fluidtv-server install           run it as a service (systemd, launchd or Windows)
  fluidtv-server uninstall         remove that service (your data stays)
  fluidtv-server update            download, verify and install the newest release
  fluidtv-server health            exit 0 if the server here answers (for health checks)
  fluidtv-server version

Flags (also FLUIDTV_* variables, or the config file <data>/fluidtv-server.json):
  --port 8686   --data DIR   --name NAME   --tls auto|off|cert.pem,key.pem
  --mdns on|off   --metrics   --log text|json   --rate 30   --public ADDRS   --config FILE
`

// serve runs the server until SIGTERM or Ctrl+C, then finishes what it was doing and stops.
func serve(args []string) int {
	var err error
	cfg, err = loadConfig(args)
	setupLog(cfg.Log)
	if err != nil {
		slog.Error("config", "err", err)
		return 2
	}
	dataDir, port, name = cfg.Data, strconv.Itoa(cfg.Port), cfg.Name
	must(os.MkdirAll(dataDir, 0o700))
	if b, err := os.ReadFile(path("code")); err == nil {
		code = strings.TrimSpace(string(b))
	}
	if cfg.Code != "" {
		code = cfg.Code
	}
	if code == "" {
		b := make([]byte, 3)
		rand.Read(b)
		code = fmt.Sprintf("%06d", (int(b[0])<<16|int(b[1])<<8|int(b[2]))%1000000)
		must(os.WriteFile(path("code"), []byte(code), 0o600))
	}
	adminToken()
	if n := migrateAtRest(); n > 0 {
		slog.Info("encrypted data kept in plain form by older versions", "files", n)
	}
	slog.Info("data encrypted at rest", "key", restKeyPath())

	// TLS: the server's own certificate (pinned by fingerprint), yours, or none behind a proxy.
	var tcfg *tls.Config
	scheme := "http"
	switch {
	case cfg.TLS == "off":
	case strings.Contains(cfg.TLS, ","):
		parts := strings.SplitN(cfg.TLS, ",", 2)
		c, fp, err := loadCert(parts[0], parts[1])
		if err != nil {
			slog.Error("TLS certificate", "err", err)
			return 1
		}
		tcfg, certFP, scheme = tlsConfig(c), fp, "https"
	default:
		c, fp, err := loadOrMakeCert(path("tls"))
		if err != nil {
			slog.Error("TLS certificate", "err", err)
			return 1
		}
		tcfg, certFP, scheme = tlsConfig(c), fp, "https"
	}
	for _, ip := range lanIPs() {
		pairAddr = append(pairAddr, fmt.Sprintf("%s://%s:%d", scheme, ip, cfg.Port))
	}
	for _, a := range strings.Split(cfg.Public, ",") {
		if a = strings.TrimSpace(a); a != "" {
			if !strings.Contains(a, "://") {
				a = scheme + "://" + a
			}
			if !strings.Contains(strings.TrimPrefix(strings.SplitN(a, "://", 2)[1], "["), ":") {
				a = fmt.Sprintf("%s:%d", a, cfg.Port)
			}
			pairAddr = append(pairAddr, a)
		}
	}

	if _, err := os.Stat("/.dockerenv"); err == nil && cfg.Public == "" && onlyBridgeIPs() {
		slog.Warn("This container only sees Docker's internal address, which your TV can't reach. " +
			"Run it with --network host (Linux), or tell it your computer's address: -e FLUIDTV_PUBLIC=192.168.1.20")
	}
	ln, err := net.Listen("tcp", ":"+port)
	if err != nil {
		slog.Error("can't listen", "port", cfg.Port, "err", err, "hint", "another program uses this port; pick another with --port")
		return 1
	}
	srv := &http.Server{Handler: counting(routes()), ReadHeaderTimeout: 10 * time.Second, IdleTimeout: 120 * time.Second}

	if cfg.MDNS {
		if s := announce(); s != nil {
			defer s.Shutdown()
		}
	}

	addr := fmt.Sprintf("%s://<this computer's address>:%d", scheme, cfg.Port)
	if len(pairAddr) > 0 {
		addr = pairAddr[0]
	}
	p := newPair()
	match := ""
	if certFP != "" {
		match = matchCode(certFP, p.Code)
	}
	slog.Info(fmt.Sprintf("FluidTV server listening on %s · pair code %s", addr, p.Code),
		"match", match, "version", version, "port", cfg.Port, "data", dataDir, "tls", scheme == "https", "fingerprint", shortFP(certFP))
	slog.Info("To link a device: open FluidTV › Settings › Devices and linking › Link a device, or run: fluidtv-server pair",
		"addresses", strings.Join(pairAddr, " "), "server_code", code)

	ctx, stop := signal.NotifyContext(context.Background(), os.Interrupt, syscall.SIGTERM)
	defer stop()
	errc := make(chan error, 1)
	go func() { errc <- srv.Serve(mixedListener{ln, tcfg}) }()
	select {
	case err := <-errc:
		slog.Error("server stopped", "err", err)
		return 1
	case <-ctx.Done():
	}
	// Stop taking new work, let requests in flight (an upload, a long-poll) finish, then flush.
	shuttingDown.Store(true)
	slog.Info("stopping: finishing requests in flight")
	wakeAll()
	sctx, cancel := context.WithTimeout(context.Background(), 20*time.Second)
	defer cancel()
	srv.Shutdown(sctx)
	mu.Lock() // wait for any write holding the lock
	mu.Unlock()
	slog.Info("stopped cleanly")
	return 0
}

func setupLog(format string) {
	var h slog.Handler = slog.NewTextHandler(os.Stdout, &slog.HandlerOptions{Level: slog.LevelInfo})
	if format == "json" {
		h = slog.NewJSONHandler(os.Stdout, &slog.HandlerOptions{Level: slog.LevelInfo})
	}
	slog.SetDefault(slog.New(h))
	log.SetOutput(os.Stdout)
}

// announce: _fluidtv._tcp on the local network, with a TXT record devices can trust no more than
// they can check: version, name, certificate fingerprint and addresses. No codes, no secrets.
// Needs host networking in Docker (or port 5353/udp published).
func announce() *mdns.Server {
	host, _ := os.Hostname()
	txt := []string{"app=fluidtv", "v=" + version, "n=" + name, "port=" + port}
	if certFP != "" {
		txt = append(txt, "fp="+certFP)
	}
	for _, a := range pairAddr {
		txt = append(txt, "a="+a)
	}
	svc, err := mdns.NewMDNSService(host, "_fluidtv._tcp", "", "", cfg.Port, lanIPs(), txt)
	if err != nil {
		slog.Warn("mDNS off", "err", err)
		return nil
	}
	s, err := mdns.NewServer(&mdns.Config{Zone: svc})
	if err != nil {
		slog.Warn("mDNS off", "err", err)
		return nil
	}
	slog.Info("announcing _fluidtv._tcp on the network")
	return s
}

// routes is every endpoint, in one place so tests can serve them.
func routes() *http.ServeMux {
	rate := cfg.Rate
	if rate < 1 {
		rate = 30
	}
	lim := newLimiter(rate)
	mux := http.NewServeMux()
	mux.HandleFunc("/api/ping", func(w http.ResponseWriter, r *http.Request) {
		writeOut(w, 200, map[string]any{"app": "fluidtv", "version": version, "name": name, "fingerprint": certFP})
	})
	mux.HandleFunc("/healthz", healthz)
	mux.HandleFunc("/readyz", readyz)
	if cfg.Metrics {
		mux.HandleFunc("/metrics", metrics)
	}
	mux.HandleFunc("/api/register", lim.wrap(register))
	mux.HandleFunc("/api/auth/challenge", lim.wrap(authChallenge))
	mux.HandleFunc("/api/auth/session", lim.wrap(authSession))
	mux.HandleFunc("/api/pair/start", auth(pairStart))
	mux.HandleFunc("/api/pair/claim", lim.wrap(pairClaim))
	mux.HandleFunc("/api/devices", auth(devicesHandler))
	mux.HandleFunc("/api/devices/", auth(devicesHandler))
	mux.HandleFunc("/api/admin/status", adminOnly(adminStatus))
	mux.HandleFunc("/api/admin/pair", adminOnly(pairStart))
	mux.HandleFunc("/api/backups", auth(backups))
	mux.HandleFunc("/api/backups/", auth(backups))
	mux.HandleFunc("/api/sync/", auth(syncHandler))
	mux.HandleFunc("/api/join/", lim.wrap(join))
	mux.HandleFunc("/api/files", auth(files))
	mux.HandleFunc("/api/files/raw", auth(files))
	mux.HandleFunc("/api/weather", weather)
	mux.HandleFunc("/api/weather/geo", weather)
	mux.HandleFunc("/api/update/releases", releases)
	mux.HandleFunc("/api/crash", auth(crash))
	mux.HandleFunc("/login", lim.wrap(login))
	mux.HandleFunc("/upload", upload)
	mux.HandleFunc("/", dashboard)
	return mux
}
