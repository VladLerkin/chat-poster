package main

import (
	"bufio"
	"flag"
	"fmt"
	"os"

	"github.com/vlad/chat-poster/messenger-core/internal/engine"
)

func main() {
	dataDir := flag.String("data-dir", "./sessions", "directory for local messenger sessions")
	flag.Parse()

	eng := engine.New(*dataDir)

	scanner := bufio.NewScanner(os.Stdin)
	// Allow large JSON payloads (e.g. contact lists / media descriptors)
	buf := make([]byte, 0, 64*1024)
	scanner.Buffer(buf, 16*1024*1024)

	writer := bufio.NewWriter(os.Stdout)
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
