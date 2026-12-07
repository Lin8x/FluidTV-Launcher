package main

import (
	"net/http"
	"strconv"
	"sync"
	"time"
)

// Long-polling: GET /api/sync/<group>/log?after=N&wait=S holds the request open (up to 55 s) until
// another device writes a change, so "Live" sync is one quiet open connection instead of polling.
var (
	nmu     sync.Mutex
	waiters = map[string]chan struct{}{}
)

func changed(group string) <-chan struct{} {
	nmu.Lock()
	defer nmu.Unlock()
	c, ok := waiters[group]
	if !ok {
		c = make(chan struct{})
		waiters[group] = c
	}
	return c
}

// bump wakes everyone waiting on [group].
func bump(group string) {
	nmu.Lock()
	defer nmu.Unlock()
	if c, ok := waiters[group]; ok {
		close(c)
		delete(waiters, group)
	}
}

// wakeAll answers every waiting request (used when the server stops).
func wakeAll() {
	nmu.Lock()
	defer nmu.Unlock()
	for g, c := range waiters {
		close(c)
		delete(waiters, g)
	}
}

func logSince(group string, after int64, not string) (int64, []logEntry) {
	mu.Lock()
	defer mu.Unlock()
	var all []logEntry
	readJSON(path("sync", group, "log.json"), &all)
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
	return last, out
}

func logLongPoll(w http.ResponseWriter, r *http.Request, group string) {
	q := r.URL.Query()
	after, _ := strconv.ParseInt(q.Get("after"), 10, 64)
	not := q.Get("not")
	wait := min(max(atoiDef(q.Get("wait"), 0), 0), 55)
	deadline := time.Now().Add(time.Duration(wait) * time.Second)
	for {
		ch := changed(group) // take the channel before reading, so a write in between still wakes us
		last, out := logSince(group, after, not)
		if len(out) > 0 || wait == 0 || shuttingDown.Load() {
			writeOut(w, 200, map[string]any{"seq": last, "entries": out})
			return
		}
		t := time.NewTimer(time.Until(deadline))
		select {
		case <-ch:
			t.Stop()
		case <-t.C:
			writeOut(w, 200, map[string]any{"seq": last, "entries": out})
			return
		case <-r.Context().Done():
			t.Stop()
			return
		}
		after = last
	}
}
