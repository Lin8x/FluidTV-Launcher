package main

import (
	"bufio"
	"crypto/ecdsa"
	"crypto/elliptic"
	"crypto/rand"
	"crypto/sha256"
	"crypto/tls"
	"crypto/x509"
	"crypto/x509/pkix"
	"encoding/hex"
	"encoding/pem"
	"math/big"
	"net"
	"os"
	"path/filepath"
	"strings"
	"time"
)

// The server's own certificate: made once, kept in <data>/tls, and pinned by its SHA-256 on every
// device that pairs (the fingerprint travels in the pairing QR and the mDNS record). No CA involved.
func loadOrMakeCert(dir string) (tls.Certificate, string, error) {
	cp, kp := filepath.Join(dir, "cert.pem"), filepath.Join(dir, "key.pem")
	if _, err := os.Stat(cp); err != nil {
		if err := makeCert(dir, cp, kp); err != nil {
			return tls.Certificate{}, "", err
		}
	}
	return loadCert(cp, kp)
}

func loadCert(cp, kp string) (tls.Certificate, string, error) {
	c, err := tls.LoadX509KeyPair(cp, kp)
	if err != nil {
		return c, "", err
	}
	return c, fingerprint(c.Certificate[0]), nil
}

// fingerprint is the SHA-256 of the certificate, as 64 lowercase hex digits.
func fingerprint(der []byte) string { h := sha256.Sum256(der); return hex.EncodeToString(h[:]) }

// shortFP groups the first 16 hex digits for people to compare: "ab12 cd34 ef56 7890".
func shortFP(fp string) string {
	if len(fp) < 16 {
		return fp
	}
	return fp[0:4] + " " + fp[4:8] + " " + fp[8:12] + " " + fp[12:16]
}

func makeCert(dir, cp, kp string) error {
	if err := os.MkdirAll(dir, 0o700); err != nil {
		return err
	}
	key, err := ecdsa.GenerateKey(elliptic.P256(), rand.Reader)
	if err != nil {
		return err
	}
	serial, _ := rand.Int(rand.Reader, new(big.Int).Lsh(big.NewInt(1), 120))
	host, _ := os.Hostname()
	tpl := &x509.Certificate{
		SerialNumber: serial,
		Subject:      pkix.Name{CommonName: "FluidTV server " + host},
		NotBefore:    time.Now().Add(-time.Hour),
		NotAfter:     time.Now().AddDate(20, 0, 0), // pinned, so it never needs renewing
		KeyUsage:     x509.KeyUsageDigitalSignature,
		ExtKeyUsage:  []x509.ExtKeyUsage{x509.ExtKeyUsageServerAuth},
		DNSNames:     []string{"localhost", host, strings.ToLower(host) + ".local"},
		IPAddresses:  append([]net.IP{net.IPv4(127, 0, 0, 1), net.IPv6loopback}, lanIPs()...),
	}
	der, err := x509.CreateCertificate(rand.Reader, tpl, tpl, &key.PublicKey, key)
	if err != nil {
		return err
	}
	kb, err := x509.MarshalECPrivateKey(key)
	if err != nil {
		return err
	}
	if err := os.WriteFile(kp, pem.EncodeToMemory(&pem.Block{Type: "EC PRIVATE KEY", Bytes: kb}), 0o600); err != nil {
		return err
	}
	return os.WriteFile(cp, pem.EncodeToMemory(&pem.Block{Type: "CERTIFICATE", Bytes: der}), 0o644)
}

// lanIPs are this machine's IPv4 addresses that other devices can reach.
func lanIPs() []net.IP {
	var ips []net.IP
	addrs, err := net.InterfaceAddrs()
	if err != nil {
		return nil
	}
	for _, a := range addrs {
		if n, ok := a.(*net.IPNet); ok && n.IP.To4() != nil && !n.IP.IsLoopback() && !n.IP.IsLinkLocalUnicast() {
			ips = append(ips, n.IP)
		}
	}
	return ips
}

// mixedListener serves TLS 1.3 and plain HTTP on the same port: it peeks at the first byte of each
// connection (0x16 starts a TLS handshake). Plain HTTP is kept for TVs set up before 0.2.4 and for
// a reverse proxy in front; everything they send is end-to-end encrypted anyway.
type mixedListener struct {
	net.Listener
	tls *tls.Config
}

type peekConn struct {
	net.Conn
	r *bufio.Reader
}

func (c peekConn) Read(b []byte) (int, error) { return c.r.Read(b) }

func (l mixedListener) Accept() (net.Conn, error) {
	for {
		c, err := l.Listener.Accept()
		if err != nil {
			return nil, err
		}
		if l.tls == nil {
			return c, nil
		}
		c.SetReadDeadline(time.Now().Add(10 * time.Second))
		r := bufio.NewReader(c)
		first, err := r.Peek(1)
		c.SetReadDeadline(time.Time{})
		if err != nil {
			c.Close()
			continue
		}
		pc := peekConn{c, r}
		if first[0] == 0x16 {
			return tls.Server(pc, l.tls), nil
		}
		return pc, nil
	}
}

func tlsConfig(cert tls.Certificate) *tls.Config {
	return &tls.Config{Certificates: []tls.Certificate{cert}, MinVersion: tls.VersionTLS13}
}

// onlyBridgeIPs: every address is in Docker's default bridge range (172.16.0.0/12).
func onlyBridgeIPs() bool {
	ips := lanIPs()
	_, bridge, _ := net.ParseCIDR("172.16.0.0/12")
	for _, ip := range ips {
		if !bridge.Contains(ip) {
			return false
		}
	}
	return len(ips) > 0
}
