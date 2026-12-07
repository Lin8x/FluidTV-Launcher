package main

// Encryption at rest for what the server keeps about you that your TVs didn't already encrypt:
// linked devices (names, addresses, keys), the sync group's TV list and log, crash reports, and the
// shared folder (file names, dates and contents).
//
// Same cipher as FluidTV's Standard backups, AES-256-GCM, with a new key for every file the way
// Strong backups do it: HKDF-SHA256(master key, 32-byte random salt, "fluidtv-at-rest-v1").
// Content is sealed in 64 KiB chunks (the STREAM construction: an 11-byte counter and a last-chunk
// flag as the nonce), so a file of any size streams in and out and a cut-off file fails to open.
//
// File layout: "FTVE" 0x01 | salt (32) | metadata length (4, big-endian) | sealed metadata | chunks.
//
// The master key is 32 random bytes in <data>/keys/at-rest.key, or wherever --key-file /
// FLUIDTV_KEY_FILE points (a Docker secret, a USB stick, a systemd credential). Kept in the data
// folder it protects against a copied backup of that folder only if the key isn't copied with it,
// so for real protection keep it elsewhere.

import (
	"bufio"
	"bytes"
	"crypto/aes"
	"crypto/cipher"
	"crypto/hkdf"
	"crypto/hmac"
	"crypto/rand"
	"crypto/sha256"
	"encoding/binary"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"os"
	"path/filepath"
	"strings"
	"sync"
)

const (
	restMagic = "FTVE\x01"
	restChunk = 64 << 10
	restSalt  = 32
)

var (
	restMu     sync.Mutex
	restKeyVal []byte
	restKeyDir string // the data folder the cached key belongs to (tests switch folders)
)

// restKeyPath is where the master key lives.
func restKeyPath() string {
	if cfg.KeyFile != "" {
		return cfg.KeyFile
	}
	return path("keys", "at-rest.key")
}

// restKey loads the master key, making one the first time. A data folder that already holds
// encrypted files never gets a new key silently: that would lock you out of them.
func restKey() []byte {
	restMu.Lock()
	defer restMu.Unlock()
	if restKeyVal != nil && restKeyDir == dataDir+"|"+cfg.KeyFile {
		return restKeyVal
	}
	p := restKeyPath()
	b, err := os.ReadFile(p)
	if err == nil {
		k, derr := hex.DecodeString(strings.TrimSpace(string(b)))
		if derr != nil || len(k) != 32 {
			die("the at-rest key in %s isn't 64 hex digits", p)
		}
		restKeyVal = k
	} else {
		if _, err := os.Stat(path("keys", "check")); err == nil {
			die("the at-rest key %s is missing, but this data folder was encrypted with one. Put the key back (or point --key-file at it)", p)
		}
		k := make([]byte, 32)
		rand.Read(k)
		must(os.MkdirAll(filepath.Dir(p), 0o700))
		must(writeDurable(p, []byte(hex.EncodeToString(k)+"\n")))
		restKeyVal = k
	}
	restKeyDir = dataDir + "|" + cfg.KeyFile
	// A check value, so a wrong key is caught at start-up instead of as unreadable files.
	chk := keyCheck(restKeyVal)
	if old, err := os.ReadFile(path("keys", "check")); err == nil {
		if !hmac.Equal(bytes.TrimSpace(old), []byte(chk)) {
			restKeyVal = nil
			die("the at-rest key in %s doesn't match this data folder", p)
		}
	} else {
		must(writeDurable(path("keys", "check"), []byte(chk+"\n")))
	}
	return restKeyVal
}

func keyCheck(k []byte) string {
	m := hmac.New(sha256.New, k)
	m.Write([]byte("fluidtv-at-rest-check"))
	return hex.EncodeToString(m.Sum(nil))[:16]
}

// die is must() for a message a person can act on.
func die(f string, a ...any) { must(fmt.Errorf(f, a...)) }

// restName turns a shared-folder file name into the name it's stored under, so the name itself
// isn't on disk: HMAC-SHA256 of the folder and name under a key derived from the master key.
func restName(dir, n string) string {
	k, _ := hkdf.Key(sha256.New, restKey(), nil, "fluidtv-at-rest-names-v1", 32)
	m := hmac.New(sha256.New, k)
	m.Write([]byte(dir + "/" + n))
	return hex.EncodeToString(m.Sum(nil))[:40] + ".ftv"
}

func isSealedName(n string) bool { return len(n) == 44 && strings.HasSuffix(n, ".ftv") }

type restMeta struct {
	Name string `json:"name"`
	Time int64  `json:"time"`
}

func fileAEAD(salt []byte) cipher.AEAD {
	k, err := hkdf.Key(sha256.New, restKey(), salt, "fluidtv-at-rest-v1", 32)
	must(err)
	b, _ := aes.NewCipher(k)
	g, _ := cipher.NewGCM(b)
	return g
}

func chunkNonce(i uint64, last bool) []byte {
	n := make([]byte, 12)
	binary.BigEndian.PutUint64(n[3:11], i)
	if last {
		n[11] = 1
	}
	return n
}

// sealTo writes meta and the whole of r to w, encrypted.
func sealTo(w io.Writer, meta restMeta, r io.Reader) error {
	salt := make([]byte, restSalt)
	rand.Read(salt)
	g := fileAEAD(salt)
	mb, _ := json.Marshal(meta)
	// The metadata uses counter 2^64-1, which the content never reaches.
	sm := g.Seal(nil, chunkNonce(^uint64(0), true), mb, []byte(restMagic))
	hdr := append([]byte(restMagic), salt...)
	hdr = binary.BigEndian.AppendUint32(hdr, uint32(len(sm)))
	if _, err := w.Write(append(hdr, sm...)); err != nil {
		return err
	}
	br := bufio.NewReaderSize(r, restChunk)
	buf := make([]byte, restChunk)
	for i := uint64(0); ; i++ {
		n, err := io.ReadFull(br, buf)
		if err != nil && err != io.ErrUnexpectedEOF && err != io.EOF {
			return err
		}
		_, perr := br.Peek(1)
		last := n < restChunk || perr != nil
		if _, werr := w.Write(g.Seal(nil, chunkNonce(i, last), buf[:n], nil)); werr != nil {
			return werr
		}
		if last {
			return nil
		}
	}
}

// openHeader reads the header and metadata and returns the cipher to read the content with.
func openHeader(r io.Reader) (restMeta, cipher.AEAD, error) {
	var meta restMeta
	hdr := make([]byte, len(restMagic)+restSalt+4)
	if _, err := io.ReadFull(r, hdr); err != nil || string(hdr[:len(restMagic)]) != restMagic {
		return meta, nil, errors.New("not an encrypted FluidTV file")
	}
	g := fileAEAD(hdr[len(restMagic) : len(restMagic)+restSalt])
	ml := binary.BigEndian.Uint32(hdr[len(hdr)-4:])
	if ml > 1<<20 {
		return meta, nil, errors.New("damaged file")
	}
	sm := make([]byte, ml)
	if _, err := io.ReadFull(r, sm); err != nil {
		return meta, nil, err
	}
	mb, err := g.Open(nil, chunkNonce(^uint64(0), true), sm, []byte(restMagic))
	if err != nil {
		return meta, nil, errors.New("can't decrypt (wrong key or damaged file)")
	}
	return meta, g, json.Unmarshal(mb, &meta)
}

// openTo decrypts r's content into w. Fails if anything was changed or cut off.
func openTo(w io.Writer, r io.Reader) (restMeta, error) {
	meta, g, err := openHeader(r)
	if err != nil {
		return meta, err
	}
	br := bufio.NewReaderSize(r, restChunk+16)
	buf := make([]byte, restChunk+16)
	for i := uint64(0); ; i++ {
		n, err := io.ReadFull(br, buf)
		if err != nil && err != io.ErrUnexpectedEOF {
			return meta, errors.New("the file was cut off")
		}
		_, perr := br.Peek(1)
		last := perr != nil
		pt, oerr := g.Open(nil, chunkNonce(i, last), buf[:n], nil)
		if oerr != nil {
			return meta, errors.New("can't decrypt (wrong key, damaged or cut-off file)")
		}
		if _, err := w.Write(pt); err != nil {
			return meta, err
		}
		if last {
			return meta, nil
		}
	}
}

// plainSize is the content size of an encrypted file, from its size on disk.
func plainSize(onDisk, metaLen int64) int64 {
	rest := onDisk - int64(len(restMagic)+restSalt+4) - metaLen
	if rest < 16 {
		return 0
	}
	chunks := (rest + restChunk + 16 - 1) / (restChunk + 16)
	return rest - chunks*16
}

func seal(meta restMeta, b []byte) []byte {
	var out bytes.Buffer
	must(sealTo(&out, meta, bytes.NewReader(b)))
	return out.Bytes()
}

func unseal(b []byte) ([]byte, error) {
	var out bytes.Buffer
	_, err := openTo(&out, bytes.NewReader(b))
	return out.Bytes(), err
}

func isSealed(b []byte) bool { return bytes.HasPrefix(b, []byte(restMagic)) }

// readSealed reads a file the server encrypted, or a plain one from before 0.2.5 (encrypted the
// next time it's written).
func readSealed(p string) ([]byte, error) {
	b, err := os.ReadFile(p)
	if err != nil || !isSealed(b) {
		return b, err
	}
	return unseal(b)
}

func writeSealed(p string, b []byte) error {
	return writeDurable(p, seal(restMeta{Name: filepath.Base(p)}, b))
}

// migrateAtRest encrypts, once, what servers before 0.2.5 kept in plain form.
func migrateAtRest() (n int) {
	restKey()
	var files []string
	files = append(files, path("tokens.json"))
	if m, _ := filepath.Glob(path("sync", "*", "*.json")); m != nil {
		files = append(files, m...)
	}
	if m, _ := filepath.Glob(path("crash", "*")); m != nil {
		files = append(files, m...)
	}
	for _, p := range files {
		b, err := os.ReadFile(p)
		if err != nil || isSealed(b) {
			continue
		}
		must(writeSealed(p, b))
		n++
	}
	for _, d := range []string{"to-tv", "from-tv"} {
		n += importShared(d)
	}
	return n
}

// ---------------------------------------------------------------- the shared folder, encrypted

// sharedDir is where a shared folder's encrypted files are.
func sharedDir(d string) string { return path("shared", d) }

// importShared encrypts plain files someone put straight into the shared folder (on the server's
// disk, or files from before 0.2.5), then removes the plain copies. Runs at start-up and whenever
// a folder is listed, so dropping files into shared/to-tv still works.
func importShared(d string) (n int) {
	dir := sharedDir(d)
	os.MkdirAll(dir, 0o700)
	ents, _ := os.ReadDir(dir)
	for _, e := range ents {
		nm := e.Name()
		if e.IsDir() || isSealedName(nm) || strings.HasSuffix(nm, ".part") || strings.HasSuffix(nm, ".tmp") || strings.HasPrefix(nm, ".") {
			continue
		}
		src := filepath.Join(dir, nm)
		info, err := e.Info()
		if err != nil {
			continue
		}
		f, err := os.Open(src)
		if err != nil {
			continue
		}
		err = putShared(d, nm, info.ModTime().UnixMilli(), f)
		f.Close()
		if err == nil {
			os.Remove(src)
			n++
		}
	}
	return n
}

// putShared stores one file of the shared folder, encrypted, replacing any with the same name.
func putShared(d, nm string, mtime int64, r io.Reader) error {
	dir := sharedDir(d)
	os.MkdirAll(dir, 0o700)
	dst := filepath.Join(dir, restName(d, nm))
	f, err := os.CreateTemp(dir, ".up-*.tmp")
	if err != nil {
		return err
	}
	err = sealTo(f, restMeta{Name: nm, Time: mtime}, r)
	if err == nil {
		err = f.Sync()
	}
	f.Close()
	if err == nil {
		err = os.Rename(f.Name(), dst)
	}
	if err != nil {
		os.Remove(f.Name())
	}
	return err
}

type sharedItem struct {
	Name string `json:"name"`
	Dir  bool   `json:"dir"`
	Size int64  `json:"size"`
	Time int64  `json:"time"`
}

// listShared lists one shared folder by the names inside the encrypted files.
func listShared(d string) []sharedItem {
	importShared(d)
	out := []sharedItem{}
	ents, _ := os.ReadDir(sharedDir(d))
	for _, e := range ents {
		if !isSealedName(e.Name()) {
			continue
		}
		f, err := os.Open(filepath.Join(sharedDir(d), e.Name()))
		if err != nil {
			continue
		}
		cr := &countReader{r: f}
		meta, _, err := openHeader(cr)
		st, _ := f.Stat()
		f.Close()
		if err != nil || st == nil {
			continue
		}
		ml := cr.n - int64(len(restMagic)+restSalt+4)
		out = append(out, sharedItem{meta.Name, false, plainSize(st.Size(), ml), meta.Time})
	}
	return out
}

func getShared(d, nm string, w io.Writer) error {
	f, err := os.Open(filepath.Join(sharedDir(d), restName(d, nm)))
	if err != nil {
		return os.ErrNotExist
	}
	defer f.Close()
	_, err = openTo(w, f)
	return err
}

func removeShared(d, nm string) { os.Remove(filepath.Join(sharedDir(d), restName(d, nm))) }

type countReader struct {
	r io.Reader
	n int64
}

func (c *countReader) Read(p []byte) (int, error) {
	n, err := c.r.Read(p)
	c.n += int64(n)
	return n, err
}
