package whatsapp

import (
	"context"
	"database/sql"
	"encoding/base64"
	"fmt"
	"mime"
	"net/http"
	"os"
	"path/filepath"
	"strings"
	"sync"
	"time"

	"github.com/google/uuid"
	"github.com/skip2/go-qrcode"
	"go.mau.fi/whatsmeow"
	"go.mau.fi/whatsmeow/proto/waE2E"
	"go.mau.fi/whatsmeow/store/sqlstore"
	"go.mau.fi/whatsmeow/types"
	"go.mau.fi/whatsmeow/types/events"
	"google.golang.org/protobuf/proto"
	_ "modernc.org/sqlite"

	"github.com/vlad/chat-poster/messenger-core/internal/protocol"
)

type uploadedEntry struct {
	resp        whatsmeow.UploadResponse
	mimeType    string
	isVideo     bool
	fileName    string
	jpegThumb   []byte
	width       uint32
	height      uint32
	durationSec uint32
}

type Connector struct {
	mu          sync.RWMutex
	dataDir     string
	container   *sqlstore.Container
	client      *whatsmeow.Client
	status      string
	qrPngBase64 string
	pairingCode string
	userLabel   string
	uploads     map[string]uploadedEntry
}

func New(dataDir string) *Connector {
	c := &Connector{
		dataDir: dataDir,
		status:  "DISCONNECTED",
		uploads: make(map[string]uploadedEntry),
	}
	// Auto-reconnect if a saved session already exists
	_ = c.tryRestoreSession(context.Background())
	return c
}

func (c *Connector) ensureClient(ctx context.Context) error {
	c.mu.Lock()
	defer c.mu.Unlock()
	if c.client != nil {
		return nil
	}

	if err := os.MkdirAll(c.dataDir, 0o755); err != nil {
		return err
	}
	dbPath := filepath.Join(c.dataDir, "whatsapp.db")
	rawDB, err := sql.Open("sqlite", "file:"+dbPath+"?_pragma=foreign_keys(1)&_pragma=busy_timeout(5000)")
	if err != nil {
		return fmt.Errorf("open whatsapp sqlite: %w", err)
	}
	container := sqlstore.NewWithDB(rawDB, "sqlite3", nil)
	if err := container.Upgrade(ctx); err != nil {
		return fmt.Errorf("upgrade whatsapp store: %w", err)
	}
	deviceStore, err := container.GetFirstDevice(ctx)
	if err != nil {
		return fmt.Errorf("get whatsapp device: %w", err)
	}

	cli := whatsmeow.NewClient(deviceStore, nil)
	cli.AddEventHandler(func(evt any) {
		switch evt.(type) {
		case *events.Connected:
			c.mu.Lock()
			c.status = "CONNECTED"
			c.qrPngBase64 = ""
			c.pairingCode = ""
			if cli.Store.ID != nil {
				c.userLabel = "+" + cli.Store.ID.User
			}
			c.mu.Unlock()
		case *events.Disconnected:
			c.mu.Lock()
			if c.status == "CONNECTED" {
				c.status = "DISCONNECTED"
			}
			c.mu.Unlock()
		case *events.LoggedOut:
			c.mu.Lock()
			c.status = "DISCONNECTED"
			c.qrPngBase64 = ""
			c.userLabel = ""
			c.mu.Unlock()
		}
	})

	c.container = container
	c.client = cli
	return nil
}

func (c *Connector) tryRestoreSession(ctx context.Context) error {
	dbPath := filepath.Join(c.dataDir, "whatsapp.db")
	if _, err := os.Stat(dbPath); err != nil {
		return nil
	}
	if err := c.ensureClient(ctx); err != nil {
		return err
	}
	c.mu.RLock()
	cli := c.client
	c.mu.RUnlock()
	if cli.Store.ID == nil {
		return nil
	}
	return cli.Connect()
}

func (c *Connector) Status() (state, qrBase64, pairingCode, user string) {
	c.mu.RLock()
	defer c.mu.RUnlock()
	return c.status, c.qrPngBase64, c.pairingCode, c.userLabel
}

// TestConnection performs a live round-trip check against WhatsApp servers
// and attempts one automatic reconnect if the mobile websocket went stale.
func (c *Connector) TestConnection(ctx context.Context) protocol.ConnectionTestResult {
	start := time.Now()
	res := protocol.ConnectionTestResult{
		Platform: protocol.PlatformWhatsApp,
	}

	cli, err := c.waitLoggedIn(ctx)
	if err != nil {
		res.LatencyMs = time.Since(start).Milliseconds()
		res.Error = err.Error()
		return res
	}

	probe := func(client *whatsmeow.Client) error {
		if client.Store.ID == nil {
			return fmt.Errorf("WhatsApp не подключён")
		}
		_, err := client.IsOnWhatsApp(ctx, []string{"+" + client.Store.ID.User})
		return err
	}

	if err := probe(cli); err != nil {
		// Socket may be half-open after Android background/network switch; reconnect once and retry.
		cli.Disconnect()
		_ = cli.Connect()
		reconnected, recErr := c.waitLoggedIn(ctx)
		if recErr != nil {
			c.mu.Lock()
			c.status = "DISCONNECTED"
			c.mu.Unlock()
			res.LatencyMs = time.Since(start).Milliseconds()
			res.Error = fmt.Sprintf("%v (reconnect: %v)", err, recErr)
			return res
		}
		cli = reconnected
		if err2 := probe(cli); err2 != nil {
			c.mu.Lock()
			c.status = "DISCONNECTED"
			c.mu.Unlock()
			res.LatencyMs = time.Since(start).Milliseconds()
			res.Error = err2.Error()
			return res
		}
	}

	user := ""
	if cli.Store.ID != nil {
		user = "+" + cli.Store.ID.User
	}
	c.mu.Lock()
	c.status = "CONNECTED"
	if user != "" {
		c.userLabel = user
	}
	c.mu.Unlock()

	res.OK = true
	res.LatencyMs = time.Since(start).Milliseconds()
	res.User = user
	return res
}

// PairByPhone links WhatsApp without scanning a QR code using an 8-character pairing code.
func (c *Connector) PairByPhone(ctx context.Context, phone string) (string, error) {
	var digits strings.Builder
	for _, r := range phone {
		if r >= '0' && r <= '9' {
			digits.WriteRune(r)
		}
	}
	cleanPhone := digits.String()
	if len(cleanPhone) < 8 {
		return "", fmt.Errorf("укажите корректный номер телефона (+7...)")
	}

	if err := c.ensureClient(ctx); err != nil {
		return "", err
	}

	c.mu.RLock()
	cli := c.client
	c.mu.RUnlock()

	if cli.Store.ID != nil {
		if !cli.IsConnected() {
			if err := cli.Connect(); err != nil {
				return "", err
			}
		}
		c.mu.Lock()
		c.status = "CONNECTED"
		c.pairingCode = ""
		c.qrPngBase64 = ""
		c.userLabel = "+" + cli.Store.ID.User
		c.mu.Unlock()
		return "", nil
	}

	// Always start a fresh unauthenticated login websocket so the 160-second pairing
	// window is full and not reusing a stale/expiring QR session.
	if cli.IsConnected() {
		cli.Disconnect()
	}

	qrChan, err := cli.GetQRChannel(context.Background())
	if err != nil {
		return "", fmt.Errorf("get qr channel: %w", err)
	}
	if err := cli.Connect(); err != nil {
		return "", fmt.Errorf("connect whatsapp: %w", err)
	}
	// Wait for the first QR event so the login websocket is fully established
	select {
	case <-qrChan:
	case <-time.After(5 * time.Second):
	case <-ctx.Done():
		return "", ctx.Err()
	}
	// Drain remaining QR events in background so the channel never blocks
	go func() {
		for evt := range qrChan {
			if evt.Event == "success" {
				c.mu.Lock()
				c.status = "CONNECTED"
				c.pairingCode = ""
				c.qrPngBase64 = ""
				if cli.Store.ID != nil {
					c.userLabel = "+" + cli.Store.ID.User
				}
				c.mu.Unlock()
			}
		}
	}()

	// WhatsApp strictly validates `Browser (OS)` and rejects mobile OS names like Android.
	code, err := cli.PairPhone(ctx, cleanPhone, true, whatsmeow.PairClientChrome, "Chrome (Linux)")
	if err != nil {
		return "", fmt.Errorf("WhatsApp PairPhone: %w", err)
	}

	c.mu.Lock()
	c.pairingCode = code
	c.status = "WAITING_QR"
	c.mu.Unlock()
	return code, nil
}

func (c *Connector) StartLogin(ctx context.Context) (string, error) {
	if err := c.ensureClient(ctx); err != nil {
		return "", err
	}

	c.mu.RLock()
	cli := c.client
	c.mu.RUnlock()

	if cli.Store.ID != nil {
		if !cli.IsConnected() {
			if err := cli.Connect(); err != nil {
				return "", err
			}
		}
		c.mu.Lock()
		c.status = "CONNECTED"
		c.qrPngBase64 = ""
		c.userLabel = "+" + cli.Store.ID.User
		c.mu.Unlock()
		return "", nil
	}

	qrChan, err := cli.GetQRChannel(context.Background())
	if err != nil {
		return "", fmt.Errorf("get qr channel: %w", err)
	}
	if err := cli.Connect(); err != nil {
		return "", fmt.Errorf("connect whatsapp: %w", err)
	}

	c.mu.Lock()
	c.status = "WAITING_QR"
	c.mu.Unlock()

	// Wait for the first QR code synchronously so UI can render it immediately,
	// then keep updating subsequent QR refreshes in the background.
	firstQR := make(chan string, 1)
	go func() {
		sentFirst := false
		for evt := range qrChan {
			switch evt.Event {
			case "code":
				pngBytes, err := qrcode.Encode(evt.Code, qrcode.Medium, 256)
				if err == nil {
					b64 := base64.StdEncoding.EncodeToString(pngBytes)
					c.mu.Lock()
					c.qrPngBase64 = b64
					c.status = "WAITING_QR"
					c.mu.Unlock()
					if !sentFirst {
						firstQR <- b64
						sentFirst = true
					}
				}
			case "success":
				c.mu.Lock()
				c.status = "CONNECTED"
				c.qrPngBase64 = ""
				if cli.Store.ID != nil {
					c.userLabel = "+" + cli.Store.ID.User
				}
				c.mu.Unlock()
				if !sentFirst {
					firstQR <- ""
					sentFirst = true
				}
			case "timeout", "err-client-outdated":
				c.mu.Lock()
				c.status = "DISCONNECTED"
				c.qrPngBase64 = ""
				c.mu.Unlock()
				if !sentFirst {
					firstQR <- ""
					sentFirst = true
				}
			}
		}
		if !sentFirst {
			close(firstQR)
		}
	}()

	select {
	case b64 := <-firstQR:
		return b64, nil
	case <-ctx.Done():
		return "", ctx.Err()
	}
}

func (c *Connector) Logout(ctx context.Context) error {
	c.mu.Lock()
	cli := c.client
	c.mu.Unlock()
	if cli != nil {
		if cli.IsLoggedIn() {
			_ = cli.Logout(ctx)
		}
		cli.Disconnect()
	}
	c.mu.Lock()
	c.status = "DISCONNECTED"
	c.qrPngBase64 = ""
	c.userLabel = ""
	c.client = nil
	c.uploads = make(map[string]uploadedEntry)
	c.mu.Unlock()
	_ = os.Remove(filepath.Join(c.dataDir, "whatsapp.db"))
	return nil
}

func (c *Connector) waitLoggedIn(ctx context.Context) (*whatsmeow.Client, error) {
	c.mu.RLock()
	cli := c.client
	c.mu.RUnlock()
	if cli == nil {
		_ = c.tryRestoreSession(ctx)
		c.mu.RLock()
		cli = c.client
		c.mu.RUnlock()
		if cli == nil {
			return nil, fmt.Errorf("WhatsApp не подключён")
		}
	}
	if cli.IsLoggedIn() {
		return cli, nil
	}
	if cli.Store.ID == nil {
		return nil, fmt.Errorf("WhatsApp не подключён (отсканируйте QR во вкладке Подключения)")
	}
	if !cli.IsConnected() {
		_ = cli.Connect()
	}
	deadline := time.Now().Add(15 * time.Second)
	for time.Now().Before(deadline) {
		if cli.IsLoggedIn() {
			return cli, nil
		}
		select {
		case <-ctx.Done():
			return nil, ctx.Err()
		case <-time.After(200 * time.Millisecond):
		}
	}
	return nil, fmt.Errorf("WhatsApp не успел подключиться, попробуйте ещё раз")
}

func (c *Connector) GetChats(ctx context.Context) ([]protocol.RemoteChat, error) {
	cli, err := c.waitLoggedIn(ctx)
	if err != nil {
		return nil, err
	}

	result := make([]protocol.RemoteChat, 0, 64)

	// 1. Joined WhatsApp groups
	if groups, err := cli.GetJoinedGroups(ctx); err == nil {
		result = append(result, mapJoinedGroups(groups)...)
	}

	// 2. Contacts known to WhatsApp store
	if contacts, err := cli.Store.Contacts.GetAllContacts(ctx); err == nil {
		for jid, info := range contacts {
			if jid.Server != types.DefaultUserServer {
				continue
			}
			name := info.FullName
			if name == "" {
				name = info.PushName
			}
			if name == "" {
				name = info.FirstName
			}
			phone := "+" + jid.User
			if name == "" {
				name = phone
			}
			result = append(result, protocol.RemoteChat{
				Platform:      protocol.PlatformWhatsApp,
				ChatID:        jid.String(),
				Name:          name,
				PhoneE164:     phone,
				DisplayHandle: phone,
				IsGroup:       false,
			})
		}
	}

	return result, nil
}

func mapJoinedGroups(groups []*types.GroupInfo) []protocol.RemoteChat {
	parentNames := make(map[string]string)
	for _, g := range groups {
		if g == nil {
			continue
		}
		if g.IsParent {
			if name := strings.TrimSpace(g.Name); name != "" {
				parentNames[g.JID.String()] = name
			}
		}
	}

	out := make([]protocol.RemoteChat, 0, len(groups))
	for _, g := range groups {
		if g == nil || g.IsParent {
			// Community parent containers are not sendable chats; only their linked subgroups are.
			continue
		}
		name := strings.TrimSpace(g.Name)
		if name == "" {
			name = g.JID.User
		}
		displayHandle := ""
		if !g.LinkedParentJID.IsEmpty() {
			if parentName, ok := parentNames[g.LinkedParentJID.String()]; ok && parentName != "" {
				displayHandle = parentName
				if !strings.EqualFold(parentName, name) {
					name = fmt.Sprintf("%s / %s", parentName, name)
				}
			}
		}
		out = append(out, protocol.RemoteChat{
			Platform:      protocol.PlatformWhatsApp,
			ChatID:        g.JID.String(),
			Name:          name,
			DisplayHandle: displayHandle,
			IsGroup:       true,
		})
	}
	return out
}

func (c *Connector) CheckPhones(ctx context.Context, phones []string) ([]protocol.PhoneCheckResult, error) {
	cli, err := c.waitLoggedIn(ctx)
	if err != nil {
		return nil, err
	}

	resp, err := cli.IsOnWhatsApp(ctx, phones)
	if err != nil {
		return nil, err
	}

	out := make([]protocol.PhoneCheckResult, 0, len(resp))
	for _, r := range resp {
		item := protocol.PhoneCheckResult{
			Phone:     r.Query,
			Available: r.IsIn,
		}
		if r.IsIn {
			item.ChatID = r.JID.String()
		}
		out = append(out, item)
	}
	return out, nil
}

// UploadMedia uploads each photo/video ONCE to WhatsApp CDN and caches the UploadResponse
// under a handle ID so SendPost can reuse it across all recipients without re-uploading.
func (c *Connector) UploadMedia(ctx context.Context, filePaths []string, meta map[string]protocol.MediaMeta) ([]protocol.UploadedMedia, error) {
	cli, err := c.waitLoggedIn(ctx)
	if err != nil {
		return nil, err
	}

	out := make([]protocol.UploadedMedia, 0, len(filePaths))
	for _, path := range filePaths {
		data, err := os.ReadFile(path)
		if err != nil {
			return nil, fmt.Errorf("read %s: %w", path, err)
		}

		mimeType := detectMime(path, data)
		isVideo := strings.HasPrefix(mimeType, "video/")
		mediaType := whatsmeow.MediaImage
		if isVideo {
			mediaType = whatsmeow.MediaVideo
		} else if !strings.HasPrefix(mimeType, "image/") {
			mediaType = whatsmeow.MediaDocument
		}

		uploaded, err := cli.Upload(ctx, data, mediaType)
		if err != nil && ctx.Err() == nil {
			// Retry once after reconnecting in case the websocket/media conn went stale on mobile.
			cli.Disconnect()
			_ = cli.Connect()
			if reconnected, recErr := c.waitLoggedIn(ctx); recErr == nil {
				cli = reconnected
				uploaded, err = cli.Upload(ctx, data, mediaType)
			}
		}
		if err != nil {
			return nil, fmt.Errorf("upload %s to WhatsApp: %w", filepath.Base(path), err)
		}

		var jpegThumb []byte
		var width, height, durationSec uint32
		if m, ok := meta[path]; ok {
			if m.ThumbnailJPEGBase64 != "" {
				if decoded, decErr := base64.StdEncoding.DecodeString(m.ThumbnailJPEGBase64); decErr == nil {
					jpegThumb = decoded
				}
			}
			width = m.Width
			height = m.Height
			durationSec = m.DurationSeconds
		}

		handle := uuid.NewString()
		c.mu.Lock()
		c.uploads[handle] = uploadedEntry{
			resp:        uploaded,
			mimeType:    mimeType,
			isVideo:     isVideo,
			fileName:    filepath.Base(path),
			jpegThumb:   jpegThumb,
			width:       width,
			height:      height,
			durationSec: durationSec,
		}
		c.mu.Unlock()

		out = append(out, protocol.UploadedMedia{
			LocalPath: path,
			Handle:    handle,
			MimeType:  mimeType,
			IsVideo:   isVideo,
		})
	}
	return out, nil
}

func (c *Connector) SendPost(ctx context.Context, chatID, text string, media []protocol.UploadedMedia) error {
	cli, err := c.waitLoggedIn(ctx)
	if err != nil {
		return err
	}

	jid, err := types.ParseJID(chatID)
	if err != nil {
		// Allow raw phone numbers like "+79991112233" as fallback
		cleaned := strings.TrimPrefix(strings.TrimSpace(chatID), "+")
		jid = types.NewJID(cleaned, types.DefaultUserServer)
	}

	if len(media) == 0 {
		_, err := cli.SendMessage(ctx, jid, &waE2E.Message{
			Conversation: proto.String(text),
		})
		return err
	}

	for idx, m := range media {
		c.mu.RLock()
		entry, ok := c.uploads[m.Handle]
		c.mu.RUnlock()
		if !ok {
			return fmt.Errorf("uploaded media handle not found: %s", m.Handle)
		}

		var captionPtr *string
		if idx == 0 && strings.TrimSpace(text) != "" {
			captionPtr = proto.String(text)
		}

		var msg *waE2E.Message
		if entry.isVideo {
			vm := &waE2E.VideoMessage{
				Caption:       captionPtr,
				Mimetype:      proto.String(entry.mimeType),
				URL:           proto.String(entry.resp.URL),
				DirectPath:    proto.String(entry.resp.DirectPath),
				MediaKey:      entry.resp.MediaKey,
				FileEncSHA256: entry.resp.FileEncSHA256,
				FileSHA256:    entry.resp.FileSHA256,
				FileLength:    proto.Uint64(entry.resp.FileLength),
			}
			if len(entry.jpegThumb) > 0 {
				vm.JPEGThumbnail = entry.jpegThumb
			}
			if entry.width > 0 {
				vm.Width = proto.Uint32(entry.width)
			}
			if entry.height > 0 {
				vm.Height = proto.Uint32(entry.height)
			}
			if entry.durationSec > 0 {
				vm.Seconds = proto.Uint32(entry.durationSec)
			}
			msg = &waE2E.Message{VideoMessage: vm}
		} else if strings.HasPrefix(entry.mimeType, "image/") {
			im := &waE2E.ImageMessage{
				Caption:       captionPtr,
				Mimetype:      proto.String(entry.mimeType),
				URL:           proto.String(entry.resp.URL),
				DirectPath:    proto.String(entry.resp.DirectPath),
				MediaKey:      entry.resp.MediaKey,
				FileEncSHA256: entry.resp.FileEncSHA256,
				FileSHA256:    entry.resp.FileSHA256,
				FileLength:    proto.Uint64(entry.resp.FileLength),
			}
			if len(entry.jpegThumb) > 0 {
				im.JPEGThumbnail = entry.jpegThumb
			}
			if entry.width > 0 {
				im.Width = proto.Uint32(entry.width)
			}
			if entry.height > 0 {
				im.Height = proto.Uint32(entry.height)
			}
			msg = &waE2E.Message{ImageMessage: im}
		} else {
			msg = &waE2E.Message{
				DocumentMessage: &waE2E.DocumentMessage{
					Caption:       captionPtr,
					FileName:      proto.String(entry.fileName),
					Mimetype:      proto.String(entry.mimeType),
					URL:           proto.String(entry.resp.URL),
					DirectPath:    proto.String(entry.resp.DirectPath),
					MediaKey:      entry.resp.MediaKey,
					FileEncSHA256: entry.resp.FileEncSHA256,
					FileSHA256:    entry.resp.FileSHA256,
					FileLength:    proto.Uint64(entry.resp.FileLength),
				},
			}
		}

		if _, err := cli.SendMessage(ctx, jid, msg); err != nil {
			return err
		}

		if idx < len(media)-1 {
			select {
			case <-ctx.Done():
				return ctx.Err()
			case <-time.After(150 * time.Millisecond):
			}
		}
	}
	return nil
}

func detectMime(path string, data []byte) string {
	ext := strings.ToLower(filepath.Ext(path))
	switch ext {
	case ".jpg", ".jpeg":
		return "image/jpeg"
	case ".png":
		return "image/png"
	case ".webp":
		return "image/webp"
	case ".mp4", ".m4v":
		return "video/mp4"
	case ".mov":
		return "video/quicktime"
	}
	if mt := mime.TypeByExtension(ext); mt != "" {
		return mt
	}
	return http.DetectContentType(data)
}
