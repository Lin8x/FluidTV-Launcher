package main

import (
	"encoding/json"
	"flag"
	"fmt"
	"os"
	"path/filepath"
	"strconv"
	"strings"
)

// DefaultPort is the one port FluidTV's server uses: HTTPS and HTTP on the same port.
const DefaultPort = 8686

// Config is everything the server can be told. Sources, lowest to highest priority: built-in
// defaults, the config file, FLUIDTV_* environment variables, then command-line flags.
type Config struct {
	Port    int    `json:"port"`     // FLUIDTV_PORT, --port
	Data    string `json:"data"`     // FLUIDTV_DATA, --data: the one folder the server keeps everything in
	Name    string `json:"name"`     // FLUIDTV_NAME, --name: what TVs and phones show
	Code    string `json:"code"`     // FLUIDTV_CODE: fixes the server code (otherwise random, saved in the data folder)
	TLS     string `json:"tls"`      // FLUIDTV_TLS, --tls: "auto" (self-signed, pinned), "off" (behind a reverse proxy), or "cert.pem,key.pem"
	MDNS    bool   `json:"mdns"`     // FLUIDTV_MDNS, --mdns: announce _fluidtv._tcp on the network
	Metrics bool   `json:"metrics"`  // FLUIDTV_METRICS, --metrics: serve /metrics (Prometheus text)
	Log     string `json:"log"`      // FLUIDTV_LOG, --log: "text" or "json"
	Rate    int    `json:"rate"`     // FLUIDTV_RATE, --rate: requests per minute per address for sign-in style endpoints
	Public  string `json:"public"`   // FLUIDTV_PUBLIC, --public: extra addresses to offer when pairing (a VPN address or a domain), comma separated
	KeyFile string `json:"key_file"` // FLUIDTV_KEY_FILE, --key-file: the at-rest key (default <data>/keys/at-rest.key)
	File    string `json:"-"`        // --config: where the config file is (default: <data>/fluidtv-server.json)
}

func defaultConfig() Config {
	d := "/data"
	if _, err := os.Stat("/data"); err != nil {
		// Outside Docker: a folder in the user's config directory, or next to the binary as a fallback.
		if c, err := os.UserConfigDir(); err == nil {
			d = filepath.Join(c, "fluidtv-server")
		} else {
			d = "fluidtv-data"
		}
	}
	return Config{Port: DefaultPort, Data: d, Name: "FluidTV server", TLS: "auto", MDNS: true, Log: "text", Rate: 30}
}

func envBool(v string) bool {
	return v == "1" || strings.EqualFold(v, "true") || strings.EqualFold(v, "on") || strings.EqualFold(v, "yes")
}

// loadConfig reads defaults, file, environment and flags (in that order) for the given arguments.
func loadConfig(args []string) (Config, error) {
	c := defaultConfig()
	fs := flag.NewFlagSet("fluidtv-server", flag.ContinueOnError)
	cfgPath := fs.String("config", os.Getenv("FLUIDTV_CONFIG"), "config file (JSON); default <data>/fluidtv-server.json")
	port := fs.Int("port", 0, fmt.Sprintf("port (default %d)", DefaultPort))
	data := fs.String("data", "", "data folder")
	name := fs.String("name", "", "server name shown on your devices")
	tls := fs.String("tls", "", `"auto", "off", or "cert.pem,key.pem"`)
	mdns := fs.String("mdns", "", `announce on the network: "on" or "off"`)
	metrics := fs.Bool("metrics", false, "serve /metrics")
	logf := fs.String("log", "", `"text" or "json"`)
	rate := fs.Int("rate", 0, "sign-in requests per minute per address")
	keyFile := fs.String("key-file", "", "the key that encrypts the data folder (default <data>/keys/at-rest.key)")
	public := fs.String("public", "", "extra addresses for pairing (VPN address or domain), comma separated")
	if err := fs.Parse(args); err != nil {
		return c, err
	}
	// The data folder decides where the default config file is, so settle it first.
	if v := os.Getenv("FLUIDTV_DATA"); v != "" {
		c.Data = v
	}
	if *data != "" {
		c.Data = *data
	}
	c.File = *cfgPath
	if c.File == "" {
		c.File = filepath.Join(c.Data, "fluidtv-server.json")
	}
	if b, err := os.ReadFile(c.File); err == nil {
		if err := json.Unmarshal(b, &c); err != nil {
			return c, fmt.Errorf("%s: %w", c.File, err)
		}
		if *data != "" {
			c.Data = *data
		}
	} else if *cfgPath != "" {
		return c, err
	}
	// Environment.
	if v := os.Getenv("FLUIDTV_PORT"); v != "" {
		if p, err := strconv.Atoi(v); err == nil {
			c.Port = p
		}
	}
	if v := os.Getenv("FLUIDTV_DATA"); v != "" && *data == "" {
		c.Data = v
	}
	for k, dst := range map[string]*string{"FLUIDTV_NAME": &c.Name, "FLUIDTV_CODE": &c.Code, "FLUIDTV_TLS": &c.TLS, "FLUIDTV_LOG": &c.Log, "FLUIDTV_PUBLIC": &c.Public, "FLUIDTV_KEY_FILE": &c.KeyFile} {
		if v := os.Getenv(k); v != "" {
			*dst = v
		}
	}
	if v := os.Getenv("FLUIDTV_MDNS"); v != "" {
		c.MDNS = envBool(v)
	}
	if v := os.Getenv("FLUIDTV_METRICS"); v != "" {
		c.Metrics = envBool(v)
	}
	if v := os.Getenv("FLUIDTV_RATE"); v != "" {
		if n, err := strconv.Atoi(v); err == nil {
			c.Rate = n
		}
	}
	// Flags.
	if *port != 0 {
		c.Port = *port
	}
	if *name != "" {
		c.Name = *name
	}
	if *tls != "" {
		c.TLS = *tls
	}
	if *mdns != "" {
		c.MDNS = envBool(*mdns)
	}
	if *metrics {
		c.Metrics = true
	}
	if *logf != "" {
		c.Log = *logf
	}
	if *rate != 0 {
		c.Rate = *rate
	}
	if *public != "" {
		c.Public = *public
	}
	if *keyFile != "" {
		c.KeyFile = *keyFile
	}
	if c.Port < 1 || c.Port > 65535 {
		return c, fmt.Errorf("port %d is out of range", c.Port)
	}
	if c.Rate < 1 {
		c.Rate = 30
	}
	return c, nil
}
