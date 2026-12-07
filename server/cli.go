package main

import (
	"archive/tar"
	"archive/zip"
	"bytes"
	"compress/gzip"
	"crypto/sha256"
	_ "embed"
	"encoding/hex"
	"encoding/json"
	"fmt"
	"io"
	"net/http"
	"os"
	"os/exec"
	"path/filepath"
	"runtime"
	"strings"
	"time"

	"github.com/ProtonMail/go-crypto/openpgp"
	"rsc.io/qr"
)

// local talks to the server running on this machine with the admin token from its data folder.
func local(args []string, method, p string) (map[string]any, error) {
	c, err := loadConfig(args)
	if err != nil {
		return nil, err
	}
	dataDir = c.Data
	tok, err := os.ReadFile(path("admin.token"))
	if err != nil {
		return nil, fmt.Errorf("no server data in %s (is the server running here? In Docker: docker exec fluidtv fluidtv-server %s)", c.Data, strings.TrimPrefix(p, "/api/admin/"))
	}
	// Loopback, so the plain-HTTP side of the port is fine.
	req, _ := http.NewRequest(method, fmt.Sprintf("http://127.0.0.1:%d%s", c.Port, p), nil)
	req.Header.Set("Authorization", "Bearer "+strings.TrimSpace(string(tok)))
	res, err := (&http.Client{Timeout: 5 * time.Second}).Do(req)
	if err != nil {
		return nil, fmt.Errorf("the server isn't answering on port %d: %w", c.Port, err)
	}
	defer res.Body.Close()
	var out map[string]any
	if err := json.NewDecoder(res.Body).Decode(&out); err != nil || res.StatusCode != 200 {
		return nil, fmt.Errorf("server answered %s", res.Status)
	}
	return out, nil
}

func cliHealth(args []string) int {
	c, _ := loadConfig(args)
	r, err := (&http.Client{Timeout: 3 * time.Second}).Get(fmt.Sprintf("http://127.0.0.1:%d/readyz", c.Port))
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

func cliStatus(args []string) int {
	s, err := local(args, "GET", "/api/admin/status")
	if err != nil {
		fmt.Fprintln(os.Stderr, "✗", err)
		return 1
	}
	fmt.Printf("FluidTV server %v · %s · running %s\n", s["version"], s["name"], (time.Duration(int(s["uptime"].(float64))) * time.Second).String())
	fmt.Printf("Port:        %v (HTTPS and HTTP)\n", s["port"])
	if a, ok := s["addresses"].([]any); ok {
		for i, x := range a {
			lbl := "Addresses:"
			if i > 0 {
				lbl = ""
			}
			fmt.Printf("%-12s %v\n", lbl, x)
		}
	}
	if fp, _ := s["fingerprint"].(string); fp != "" {
		fmt.Printf("Certificate: SHA-256 %s\n", fp)
	} else {
		fmt.Printf("Certificate: none (TLS off: put it behind your reverse proxy)\n")
	}
	fmt.Printf("Data:        %v (%.1f MB)\n", s["data"], s["dataBytes"].(float64)/1e6)
	fmt.Printf("Server code: %v (for TVs from before 0.2.4)\n", s["serverCode"])
	devs, _ := s["devices"].([]any)
	fmt.Printf("Linked:      %d device(s)\n", len(devs))
	for _, d := range devs {
		m := d.(map[string]any)
		last := "never"
		if l, _ := m["last"].(float64); l > 0 {
			last = time.Since(time.UnixMilli(int64(l))).Round(time.Second).String() + " ago"
		}
		fmt.Printf("  · %-24v %-6v last seen %s\n", m["name"], m["kind"], last)
	}
	fmt.Println("Link another: fluidtv-server pair")
	return 0
}

func cliPair(args []string) int {
	p, err := local(args, "POST", "/api/admin/pair")
	if err != nil {
		fmt.Fprintln(os.Stderr, "✗", err)
		return 1
	}
	link, _ := p["link"].(string)
	if q, err := qr.Encode(link, qr.L); err == nil {
		printQR(q)
	}
	fmt.Printf("\nOn the TV: Settings › Devices and linking › Link a device › Type it in\n")
	if a, ok := p["addresses"].([]any); ok && len(a) > 0 {
		fmt.Printf("  Address:     %v\n", a[0])
	}
	fmt.Printf("  Code:        %v   (works once, for 10 minutes)\n", p["code"])
	if fp, _ := p["fingerprint"].(string); fp != "" {
		fmt.Printf("  Fingerprint: %s\n", shortFP(fp))
	}
	if m, ok := p["match"]; ok {
		fmt.Printf("Both screens then show the same match code: %v\n", m)
	}
	fmt.Printf("Or scan the QR code with your phone.\n")
	return 0
}

// printQR draws the code with half blocks, two rows per line, with a quiet zone.
func printQR(q *qr.Code) {
	n := q.Size
	at := func(x, y int) bool { return x >= 0 && y >= 0 && x < n && y < n && q.Black(x, y) }
	for y := -2; y < n+2; y += 2 {
		var b strings.Builder
		for x := -2; x < n+2; x++ {
			t, u := at(x, y), at(x, y+1)
			switch {
			case t && u:
				b.WriteString(" ")
			case t:
				b.WriteString("▄")
			case u:
				b.WriteString("▀")
			default:
				b.WriteString("█")
			}
		}
		fmt.Println(b.String())
	}
}

// ---------------------------------------------------------------- run as a service

const systemdUnit = `[Unit]
Description=FluidTV server (backups, sync and linking for FluidTV Launcher)
Documentation=https://github.com/Lin8x/FluidTV-Launcher/blob/main/docs/self-hosting.md
After=network-online.target
Wants=network-online.target

[Service]
User=fluidtv
Group=fluidtv
Environment=FLUIDTV_DATA=/var/lib/fluidtv
ExecStart=%s serve
Restart=on-failure
RestartSec=3
TimeoutStopSec=30
StateDirectory=fluidtv
StateDirectoryMode=0700
NoNewPrivileges=true
ProtectSystem=strict
ProtectHome=true
PrivateTmp=true
PrivateDevices=true
ProtectKernelTunables=true
ProtectKernelModules=true
ProtectKernelLogs=true
ProtectControlGroups=true
ProtectClock=true
ProtectHostname=true
RestrictSUIDSGID=true
RestrictRealtime=true
RestrictNamespaces=true
LockPersonality=true
MemoryDenyWriteExecute=true
SystemCallArchitectures=native
SystemCallFilter=@system-service
CapabilityBoundingSet=
AmbientCapabilities=
RestrictAddressFamilies=AF_INET AF_INET6 AF_UNIX AF_NETLINK
UMask=0077

[Install]
WantedBy=multi-user.target
`

const launchdPlist = `<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0"><dict>
  <key>Label</key><string>io.github.lin8x.fluidtv-server</string>
  <key>ProgramArguments</key><array><string>%s</string><string>serve</string></array>
  <key>EnvironmentVariables</key><dict><key>FLUIDTV_DATA</key><string>%s</string></dict>
  <key>RunAtLoad</key><true/>
  <key>KeepAlive</key><true/>
  <key>StandardOutPath</key><string>%s</string>
  <key>StandardErrorPath</key><string>%s</string>
</dict></plist>
`

func run(name string, a ...string) error {
	c := exec.Command(name, a...)
	c.Stdout, c.Stderr = os.Stdout, os.Stderr
	return c.Run()
}

func cliInstall(cmd string, args []string) int {
	self, err := os.Executable()
	if err != nil {
		fmt.Fprintln(os.Stderr, err)
		return 1
	}
	self, _ = filepath.EvalSymlinks(self)
	remove := cmd == "uninstall"
	switch runtime.GOOS {
	case "linux":
		if os.Geteuid() != 0 {
			fmt.Fprintln(os.Stderr, "✗ Run it with sudo: sudo "+self+" "+cmd)
			return 1
		}
		unit := "/etc/systemd/system/fluidtv-server.service"
		if remove {
			run("systemctl", "disable", "--now", "fluidtv-server")
			os.Remove(unit)
			run("systemctl", "daemon-reload")
			fmt.Println("✓ Service removed. Your data stays in /var/lib/fluidtv.")
			return 0
		}
		if run("id", "fluidtv") != nil {
			if err := run("useradd", "--system", "--no-create-home", "--shell", "/usr/sbin/nologin", "fluidtv"); err != nil {
				return 1
			}
		}
		if err := os.WriteFile(unit, []byte(fmt.Sprintf(systemdUnit, self)), 0o644); err != nil {
			fmt.Fprintln(os.Stderr, err)
			return 1
		}
		if run("systemctl", "daemon-reload") != nil || run("systemctl", "enable", "--now", "fluidtv-server") != nil {
			return 1
		}
		fmt.Printf("✓ Running as a systemd service on port %d. See it: sudo fluidtv-server status --data /var/lib/fluidtv · logs: journalctl -u fluidtv-server\n", DefaultPort)
	case "darwin":
		home, _ := os.UserHomeDir()
		pl := filepath.Join(home, "Library/LaunchAgents/io.github.lin8x.fluidtv-server.plist")
		if remove {
			run("launchctl", "unload", pl)
			os.Remove(pl)
			fmt.Println("✓ Removed. Your data stays in ~/Library/Application Support/fluidtv-server.")
			return 0
		}
		data := filepath.Join(home, "Library/Application Support/fluidtv-server")
		logf := filepath.Join(home, "Library/Logs/fluidtv-server.log")
		os.MkdirAll(filepath.Dir(pl), 0o755)
		if err := os.WriteFile(pl, []byte(fmt.Sprintf(launchdPlist, self, data, logf, logf)), 0o644); err != nil {
			fmt.Fprintln(os.Stderr, err)
			return 1
		}
		run("launchctl", "unload", pl)
		if run("launchctl", "load", "-w", pl) != nil {
			return 1
		}
		fmt.Printf("✓ Starts with your Mac (launchd) on port %d. See it: fluidtv-server status · log: %s\n", DefaultPort, logf)
	case "windows":
		if remove {
			run("sc.exe", "stop", "FluidTVServer")
			run("sc.exe", "delete", "FluidTVServer")
			fmt.Println("✓ Service removed. Your data stays in %ProgramData%\\FluidTV.")
			return 0
		}
		data := filepath.Join(os.Getenv("ProgramData"), "FluidTV")
		os.MkdirAll(data, 0o700)
		bin := fmt.Sprintf(`"%s" serve --data "%s"`, self, data)
		if run("sc.exe", "create", "FluidTVServer", "binPath=", bin, "start=", "auto", "DisplayName=", "FluidTV server") != nil {
			fmt.Fprintln(os.Stderr, "✗ Run it from an administrator terminal.")
			return 1
		}
		run("sc.exe", "description", "FluidTVServer", "Backups, sync and linking for FluidTV Launcher.")
		run("netsh", "advfirewall", "firewall", "add", "rule", "name=FluidTV server", "dir=in", "action=allow", "protocol=TCP", fmt.Sprintf("localport=%d", DefaultPort))
		run("sc.exe", "start", "FluidTVServer")
		fmt.Printf("✓ Running as a Windows service on port %d. See it: fluidtv-server status --data \"%s\"\n", DefaultPort, data)
	default:
		fmt.Fprintln(os.Stderr, "✗ Not supported here; run it with Docker or start fluidtv-server yourself.")
		return 1
	}
	return 0
}

// ---------------------------------------------------------------- update

//go:embed release-key.asc
var releaseKey []byte

const releaseBase = "https://github.com/Lin8x/FluidTV-Launcher/releases/latest/download/"

func fetch(u string) ([]byte, error) {
	res, err := (&http.Client{Timeout: 5 * time.Minute}).Get(u)
	if err != nil {
		return nil, err
	}
	defer res.Body.Close()
	if res.StatusCode != 200 {
		return nil, fmt.Errorf("%s: %s", u, res.Status)
	}
	return io.ReadAll(io.LimitReader(res.Body, 200<<20))
}

// assetName is the release file for this computer.
func assetName() string {
	osn := map[string]string{"linux": "Linux", "darwin": "macOS", "windows": "Windows"}[runtime.GOOS]
	if runtime.GOOS == "windows" {
		return fmt.Sprintf("FluidTV-Server-%s-%s.zip", osn, runtime.GOARCH)
	}
	return fmt.Sprintf("FluidTV-Server-%s-%s.tar.gz", osn, runtime.GOARCH)
}

// cliUpdate downloads the newest release for this computer, checks SHA256SUMS against the release
// key built into this program, checks the file against SHA256SUMS, and swaps the binary in place.
func cliUpdate(args []string) int {
	sums, err := fetch(releaseBase + "SHA256SUMS")
	if err != nil {
		fmt.Fprintln(os.Stderr, "✗", err)
		return 1
	}
	sig, err := fetch(releaseBase + "SHA256SUMS.asc")
	if err != nil {
		fmt.Fprintln(os.Stderr, "✗", err)
		return 1
	}
	keys, err := openpgp.ReadArmoredKeyRing(bytes.NewReader(releaseKey))
	if err != nil {
		fmt.Fprintln(os.Stderr, "✗ release key:", err)
		return 1
	}
	if _, err := openpgp.CheckArmoredDetachedSignature(keys, bytes.NewReader(sums), bytes.NewReader(sig), nil); err != nil {
		fmt.Fprintln(os.Stderr, "✗ SHA256SUMS is not signed by the FluidTV release key:", err)
		return 1
	}
	asset := assetName()
	want := ""
	for _, l := range strings.Split(string(sums), "\n") {
		if f := strings.Fields(l); len(f) == 2 && strings.TrimPrefix(f[1], "*") == asset {
			want = f[0]
		}
	}
	if want == "" {
		fmt.Fprintf(os.Stderr, "✗ The newest release has no %s\n", asset)
		return 1
	}
	pkg, err := fetch(releaseBase + asset)
	if err != nil {
		fmt.Fprintln(os.Stderr, "✗", err)
		return 1
	}
	if h := sha256.Sum256(pkg); hex.EncodeToString(h[:]) != want {
		fmt.Fprintln(os.Stderr, "✗ The download doesn't match SHA256SUMS")
		return 1
	}
	bin, err := extractBinary(asset, pkg)
	if err != nil {
		fmt.Fprintln(os.Stderr, "✗", err)
		return 1
	}
	self, _ := os.Executable()
	self, _ = filepath.EvalSymlinks(self)
	tmp := self + ".new"
	if err := os.WriteFile(tmp, bin, 0o755); err != nil {
		fmt.Fprintln(os.Stderr, "✗", err, "(run it with sudo, or as the user that owns", self+")")
		return 1
	}
	if runtime.GOOS == "windows" {
		os.Rename(self, self+".old") // Windows can't replace a running .exe, but can rename it
	}
	if err := os.Rename(tmp, self); err != nil {
		fmt.Fprintln(os.Stderr, "✗", err)
		return 1
	}
	out, _ := exec.Command(self, "version").Output()
	fmt.Printf("✓ Updated to %s  Restart the service to use it (systemctl restart fluidtv-server, or restart your Mac/PC service).\n", strings.TrimSpace(string(out)))
	return 0
}

func extractBinary(asset string, pkg []byte) ([]byte, error) {
	want := "fluidtv-server"
	if strings.HasSuffix(asset, ".zip") {
		z, err := zip.NewReader(bytes.NewReader(pkg), int64(len(pkg)))
		if err != nil {
			return nil, err
		}
		for _, f := range z.File {
			if filepath.Base(f.Name) == want+".exe" {
				r, err := f.Open()
				if err != nil {
					return nil, err
				}
				defer r.Close()
				return io.ReadAll(r)
			}
		}
		return nil, fmt.Errorf("no %s.exe in %s", want, asset)
	}
	gz, err := gzip.NewReader(bytes.NewReader(pkg))
	if err != nil {
		return nil, err
	}
	t := tar.NewReader(gz)
	for {
		h, err := t.Next()
		if err != nil {
			return nil, fmt.Errorf("no %s in %s", want, asset)
		}
		if filepath.Base(h.Name) == want {
			return io.ReadAll(t)
		}
	}
}

// cliFiles: the shared folder from the server's own computer, where it's encrypted on disk.
//
//	fluidtv-server files ls [to-tv|from-tv]
//	fluidtv-server files get from-tv/<name> [-o FILE]     (default: stdout)
//	fluidtv-server files put FILE [to-tv/<name>]
//	fluidtv-server files rm to-tv/<name>
func cliFiles(args []string) int {
	var pos, rest []string
	out := ""
	for i := 0; i < len(args); i++ {
		switch {
		case args[i] == "-o" && i+1 < len(args):
			out = args[i+1]
			i++
		case strings.HasPrefix(args[i], "-"):
			rest = append(rest, args[i:]...)
			i = len(args)
		default:
			pos = append(pos, args[i])
		}
	}
	c, err := loadConfig(rest)
	if err != nil {
		fmt.Fprintln(os.Stderr, err)
		return 2
	}
	cfg, dataDir = c, c.Data
	fatal = func(err error) { fmt.Fprintln(os.Stderr, err); os.Exit(1) }
	if _, err := os.Stat(path("keys", "check")); err != nil {
		fmt.Fprintf(os.Stderr, "No encrypted server data in %s. Run this as the server's user (sudo, --data, or docker exec fluidtv …)\n", c.Data)
		return 1
	}
	if len(pos) == 0 {
		pos = []string{"ls"}
	}
	switch pos[0] {
	case "ls", "list":
		dirs := []string{"to-tv", "from-tv"}
		if len(pos) > 1 {
			dirs = pos[1:2]
		}
		for _, d := range dirs {
			for _, it := range listShared(d) {
				fmt.Printf("%s/%s\t%d\t%s\n", d, it.Name, it.Size, time.UnixMilli(it.Time).Format("2006-01-02 15:04"))
			}
		}
	case "get":
		if len(pos) < 2 {
			break
		}
		d, nm, ok := sharedPath(pos[1])
		if !ok || nm == "" {
			fmt.Fprintln(os.Stderr, "Say which file: from-tv/<name> or to-tv/<name>")
			return 2
		}
		var w io.Writer = os.Stdout
		if out != "" {
			f, err := os.Create(out)
			if err != nil {
				fmt.Fprintln(os.Stderr, err)
				return 1
			}
			defer f.Close()
			w = f
		}
		if err := getShared(d, nm, w); err != nil {
			fmt.Fprintln(os.Stderr, pos[1]+":", err)
			return 1
		}
		return 0
	case "put":
		if len(pos) < 2 {
			break
		}
		dst := "to-tv/" + filepath.Base(pos[1])
		if len(pos) > 2 {
			dst = pos[2]
		}
		d, nm, ok := sharedPath(dst)
		f, err := os.Open(pos[1])
		if !ok || nm == "" || err != nil {
			fmt.Fprintln(os.Stderr, "Can't send", pos[1], err)
			return 1
		}
		defer f.Close()
		if err := putShared(d, nm, time.Now().UnixMilli(), f); err != nil {
			fmt.Fprintln(os.Stderr, err)
			return 1
		}
		return 0
	case "rm":
		if len(pos) < 2 {
			break
		}
		if d, nm, ok := sharedPath(pos[1]); ok && nm != "" {
			removeShared(d, nm)
			return 0
		}
	}
	if pos[0] != "ls" && pos[0] != "list" {
		fmt.Fprintln(os.Stderr, "fluidtv-server files ls | get <dir>/<name> [-o FILE] | put FILE [to-tv/<name>] | rm <dir>/<name>")
		return 2
	}
	return 0
}
