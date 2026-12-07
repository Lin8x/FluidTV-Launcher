package main

import (
	"fmt"
	"net"
	"net/http"
	"os"
	"path/filepath"
	"sync"
	"sync/atomic"
	"time"
)

// ---------------------------------------------------------------- rate limiting

// limiter allows each address [perMin] requests a minute (with a burst of the same size) on the
// endpoints that take a code or a password, so guessing a 6-digit code is slow.
type limiter struct {
	mu     sync.Mutex
	perMin float64
	seen   map[string]*bucket
}

type bucket struct {
	tokens float64
	last   time.Time
}

func newLimiter(perMin int) *limiter {
	return &limiter{perMin: float64(perMin), seen: map[string]*bucket{}}
}

func clientIP(r *http.Request) string {
	h, _, err := net.SplitHostPort(r.RemoteAddr)
	if err != nil {
		return r.RemoteAddr
	}
	return h
}

func (l *limiter) allow(ip string) bool {
	l.mu.Lock()
	defer l.mu.Unlock()
	now := time.Now()
	b := l.seen[ip]
	if b == nil {
		b = &bucket{tokens: l.perMin, last: now}
		l.seen[ip] = b
		if len(l.seen) > 10000 { // forget old addresses
			for k, v := range l.seen {
				if now.Sub(v.last) > time.Hour {
					delete(l.seen, k)
				}
			}
		}
	}
	b.tokens = min(l.perMin, b.tokens+now.Sub(b.last).Minutes()*l.perMin)
	b.last = now
	if b.tokens < 1 {
		return false
	}
	b.tokens--
	return true
}

func (l *limiter) wrap(next http.HandlerFunc) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		if !l.allow(clientIP(r)) {
			w.Header().Set("Retry-After", "60")
			fail(w, 429, "Too many tries. Wait a minute and try again")
			return
		}
		next(w, r)
	}
}

// ---------------------------------------------------------------- health, readiness, metrics

var (
	started      = time.Now()
	shuttingDown atomic.Bool
	reqCount     atomic.Int64
	syncWrites   atomic.Int64
	backupWrites atomic.Int64
)

// healthz: the process is up. readyz: it can take work (the data folder is writable, not stopping).
func healthz(w http.ResponseWriter, r *http.Request) {
	writeOut(w, 200, map[string]string{"status": "ok"})
}

func readyz(w http.ResponseWriter, r *http.Request) {
	if shuttingDown.Load() {
		fail(w, 503, "shutting down")
		return
	}
	p := filepath.Join(dataDir, ".ready")
	if err := os.WriteFile(p, []byte("ok"), 0o600); err != nil {
		fail(w, 503, "data folder not writable: "+err.Error())
		return
	}
	os.Remove(p)
	writeOut(w, 200, map[string]string{"status": "ready"})
}

func metrics(w http.ResponseWriter, r *http.Request) {
	w.Header().Set("Content-Type", "text/plain; version=0.0.4")
	devs := len(devices())
	fmt.Fprintf(w, "# HELP fluidtv_up 1 while the server runs.\n# TYPE fluidtv_up gauge\nfluidtv_up 1\n")
	fmt.Fprintf(w, "# TYPE fluidtv_uptime_seconds gauge\nfluidtv_uptime_seconds %d\n", int(time.Since(started).Seconds()))
	fmt.Fprintf(w, "# TYPE fluidtv_requests_total counter\nfluidtv_requests_total %d\n", reqCount.Load())
	fmt.Fprintf(w, "# TYPE fluidtv_devices gauge\nfluidtv_devices %d\n", devs)
	fmt.Fprintf(w, "# TYPE fluidtv_sync_writes_total counter\nfluidtv_sync_writes_total %d\n", syncWrites.Load())
	fmt.Fprintf(w, "# TYPE fluidtv_backup_writes_total counter\nfluidtv_backup_writes_total %d\n", backupWrites.Load())
	fmt.Fprintf(w, "# TYPE fluidtv_data_bytes gauge\nfluidtv_data_bytes %d\n", dirSize(dataDir))
	fmt.Fprintf(w, "# TYPE fluidtv_build_info gauge\nfluidtv_build_info{version=%q} 1\n", version)
}

func dirSize(d string) int64 {
	var n int64
	filepath.Walk(d, func(_ string, i os.FileInfo, err error) error {
		if err == nil && !i.IsDir() {
			n += i.Size()
		}
		return nil
	})
	return n
}

// counting wraps every request: a counter for /metrics, and a log line for anything that failed.
func counting(next http.Handler) http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		reqCount.Add(1)
		next.ServeHTTP(w, r)
	})
}
