package main

import (
	"bufio"
	"context"
	"flag"
	"fmt"
	"net"
	"os"
	"runtime"
	"strings"
	"sync/atomic"
	"time"

	"github.com/vlad/chat-poster/messenger-core/internal/engine"
)

// configureDNSFallback installs a pure-Go DNS resolver on Android/Linux environments
// where /etc/resolv.conf does not exist (otherwise Go falls back to [::1]:53 and
// fails with "connection refused" for WhatsApp and MAX).
func configureDNSFallback() {
	envServers := strings.TrimSpace(os.Getenv("CHAT_POSTER_DNS_SERVERS"))
	resolvMissing := false
	if runtime.GOOS == "linux" {
		if _, err := os.Stat("/etc/resolv.conf"); err != nil {
			resolvMissing = true
		}
	}
	if envServers == "" && !resolvMissing {
		return
	}

	var servers []string
	seen := make(map[string]bool)
	addServer := func(raw string) {
		s := strings.TrimSpace(raw)
		if s == "" {
			return
		}
		if _, _, err := net.SplitHostPort(s); err != nil {
			s = net.JoinHostPort(s, "53")
		}
		if !seen[s] {
			seen[s] = true
			servers = append(servers, s)
		}
	}

	if envServers != "" {
		for _, part := range strings.Split(envServers, ",") {
			addServer(part)
		}
	}
	// Reliable anycast DNS servers that keep working even when Android switches Wi-Fi <-> 4G/5G
	addServer("8.8.8.8:53")
	addServer("1.1.1.1:53")
	addServer("77.88.8.8:53")

	var rr atomic.Uint64
	net.DefaultResolver = &net.Resolver{
		PreferGo: true,
		Dial: func(ctx context.Context, network, _ string) (net.Conn, error) {
			idx := int(rr.Add(1)-1) % len(servers)
			d := &net.Dialer{Timeout: 4 * time.Second}
			return d.DialContext(ctx, network, servers[idx])
		},
	}
}

func main() {
	// Keep the real stdout exclusively for JSON-RPC responses and redirect os.Stdout
	// to os.Stderr so third-party libraries can never inject stray lines into the pipe.
	protoOut := os.Stdout
	os.Stdout = os.Stderr

	configureDNSFallback()

	dataDir := flag.String("data-dir", "./sessions", "directory for local messenger sessions")
	flag.Parse()

	eng := engine.New(*dataDir)

	scanner := bufio.NewScanner(os.Stdin)
	// Allow large JSON payloads (e.g. contact lists / media descriptors)
	buf := make([]byte, 0, 64*1024)
	scanner.Buffer(buf, 16*1024*1024)

	writer := bufio.NewWriter(protoOut)
	for scanner.Scan() {
		line := scanner.Bytes()
		if len(line) == 0 {
			continue
		}
		resp := eng.HandleJSON(line)
		_, _ = writer.Write(resp)
		_ = writer.WriteByte('\n')
		_ = writer.Flush()
	}

	if err := scanner.Err(); err != nil {
		fmt.Fprintf(os.Stderr, "bridge stdin error: %v\n", err)
		os.Exit(1)
	}
}
