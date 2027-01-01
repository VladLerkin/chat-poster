package max

import (
	"bytes"
	"context"
	"encoding/base64"
	"encoding/json"
	"fmt"
	"io"
	"mime"
	"mime/multipart"
	"net/http"
	"net/url"
	"os"
	"path/filepath"
	"strconv"
	"strings"
	"sync"
	"sync/atomic"
	"time"

	"github.com/coder/websocket"
	"github.com/google/uuid"
	"github.com/skip2/go-qrcode"

	"github.com/vlad/chat-poster/messenger-core/internal/protocol"
)

const (
	wsEndpoint = "wss://api.oneme.ru/websocket"
	originHdr  = "https://web.max.ru"
	userAgent  = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

	opPing         = 1
	opSessionInit  = 6
	opAuthRequest  = 17
	opAuthCode     = 18
	opLoginSync    = 19
	opContactsInfo = 32
	opContactPhone = 46
	opMsgSend      = 64
	opPhotoUpload  = 80
	opVideoUpload  = 82
	opFileUpload   = 87
	opNotifAttach  = 136
	opQRGet        = 288
	opQRPoll       = 289
	opQRConfirm    = 291
)

type wsFrame struct {
	Ver     int             `json:"ver"`
	Cmd     int             `json:"cmd"`
	Seq     int64           `json:"seq"`
	Opcode  int             `json:"opcode"`
	Payload json.RawMessage `json:"payload"`
}

type savedSession struct {
	DeviceID   string `json:"device_id"`
	LoginToken string `json:"login_token"`
	Phone      string `json:"phone"`
	UserLabel  string `json:"user_label"`
}

type uploadedAttach struct {
	attach   map[string]any
	mimeType string
	isVideo  bool
}

type Connector struct {
	mu      sync.RWMutex
	syncMu  sync.Mutex
	dataDir string
	status  string
	sess    savedSession

	conn      *websocket.Conn
	cancelRun context.CancelFunc
	seq       atomic.Int64
	lastCID   atomic.Int64

	pendingMu    sync.Mutex
	pending      map[int64]chan wsFrame
	videoWaiters map[int64]chan error

	verifyToken string
	qrPngBase64 string
	qrLink      string
	cancelQR    context.CancelFunc
	cachedChats []protocol.RemoteChat
	uploads     map[string]uploadedAttach
}

func New(dataDir string) *Connector {
	c := &Connector{
		dataDir:      dataDir,
		status:       "DISCONNECTED",
		pending:      make(map[int64]chan wsFrame),
		videoWaiters: make(map[int64]chan error),
		uploads:      make(map[string]uploadedAttach),
	}
	_ = c.tryRestoreSession()
	return c
}

func (c *Connector) sessionPath() string {
	return filepath.Join(c.dataDir, "max_session.json")
}

func (c *Connector) Status() (state, qrBase64, qrLink, user string) {
	c.mu.RLock()
	defer c.mu.RUnlock()
	return c.status, c.qrPngBase64, c.qrLink, c.sess.UserLabel
}

// TestConnection verifies MAX WebSocket connectivity with an interactive ping,
// reconnecting once if the socket went stale.
func (c *Connector) TestConnection(ctx context.Context) protocol.ConnectionTestResult {
	start := time.Now()
	res := protocol.ConnectionTestResult{
		Platform: protocol.PlatformMax,
	}

	if err := c.ensureConnected(ctx); err != nil {
		res.LatencyMs = time.Since(start).Milliseconds()
		res.Error = err.Error()
		return res
	}

	if _, err := c.call(ctx, opPing, map[string]any{"interactive": true}); err != nil {
		// Reconnect once if the WebSocket became half-open.
		c.mu.Lock()
		conn := c.conn
		cancel := c.cancelRun
		c.conn = nil
		c.cancelRun = nil
		c.mu.Unlock()
		if cancel != nil {
			cancel()
		}
		if conn != nil {
			_ = conn.Close(websocket.StatusNormalClosure, "reconnect")
		}
		if recErr := c.connectAndSync(ctx); recErr != nil {
			res.LatencyMs = time.Since(start).Milliseconds()
			res.Error = fmt.Sprintf("%v (reconnect: %v)", err, recErr)
			return res
		}
		if _, err2 := c.call(ctx, opPing, map[string]any{"interactive": true}); err2 != nil {
			res.LatencyMs = time.Since(start).Milliseconds()
			res.Error = err2.Error()
			return res
		}
	}

	c.mu.RLock()
	res.User = c.sess.UserLabel
	c.mu.RUnlock()
	res.OK = true
	res.LatencyMs = time.Since(start).Milliseconds()
	return res
}

func (c *Connector) saveSessionLocked() {
	_ = os.MkdirAll(c.dataDir, 0o755)
	b, _ := json.MarshalIndent(c.sess, "", "  ")
	_ = os.WriteFile(c.sessionPath(), b, 0o600)
}

func (c *Connector) tryRestoreSession() error {
	raw, err := os.ReadFile(c.sessionPath())
	if err != nil {
		return nil
	}
	var s savedSession
	if err := json.Unmarshal(raw, &s); err != nil || s.LoginToken == "" {
		return nil
	}
	c.mu.Lock()
	c.sess = s
	c.mu.Unlock()

	go func() {
		ctx, cancel := context.WithTimeout(context.Background(), 20*time.Second)
		defer cancel()
		_ = c.connectAndSync(ctx)
	}()
	return nil
}

func (c *Connector) ensureSocket(ctx context.Context) error {
	c.mu.Lock()
	if c.conn != nil {
		c.mu.Unlock()
		return nil
	}
	if c.sess.DeviceID == "" {
		c.sess.DeviceID = uuid.NewString()
	}
	deviceID := c.sess.DeviceID
	c.mu.Unlock()

	dialOpts := &websocket.DialOptions{
		HTTPHeader: http.Header{
			"Origin":     []string{originHdr},
			"User-Agent": []string{userAgent},
		},
	}
	conn, _, err := websocket.Dial(ctx, wsEndpoint, dialOpts)
	if err != nil {
		return fmt.Errorf("connect MAX websocket: %w", err)
	}
	conn.SetReadLimit(16 * 1024 * 1024)

	runCtx, cancel := context.WithCancel(context.Background())

	c.mu.Lock()
	c.conn = conn
	c.cancelRun = cancel
	c.mu.Unlock()

	go c.readLoop(runCtx, conn)
	go c.pingLoop(runCtx)

	// Send SESSION_INIT (opcode 6) immediately after opening WebSocket
	initPayload := map[string]any{
		"userAgent": map[string]any{
			"deviceType":      "WEB",
			"pushDeviceType":  "WEBPUSH",
			"locale":          "ru",
			"deviceLocale":    "ru",
			"osVersion":       "macOS",
			"deviceName":      "Chrome",
			"headerUserAgent": userAgent,
			"isPwa":           false,
			"appVersion":      "26.12.3",
			"screen":          "1080x1920 1.0x",
			"timezone":        "Europe/Moscow",
		},
		"deviceId":        deviceID,
		"clientSessionId": time.Now().UnixMilli(),
	}
	if _, err := c.call(ctx, opSessionInit, initPayload); err != nil {
		c.closeSocket()
		return fmt.Errorf("MAX session init: %w", err)
	}
	return nil
}

func (c *Connector) closeSocket() {
	c.mu.Lock()
	conn := c.conn
	cancel := c.cancelRun
	c.conn = nil
	c.cancelRun = nil
	c.mu.Unlock()

	if cancel != nil {
		cancel()
	}
	if conn != nil {
		_ = conn.Close(websocket.StatusNormalClosure, "bye")
	}
}

func (c *Connector) readLoop(ctx context.Context, conn *websocket.Conn) {
	var readErr error
	defer func() {
		c.mu.Lock()
		if c.conn == conn {
			c.conn = nil
			if c.status == "CONNECTED" {
				c.status = "DISCONNECTED"
			}
		}
		c.mu.Unlock()

		// Wake up all pending requests immediately if socket closed
		errPayload, _ := json.Marshal(map[string]string{
			"error": fmt.Sprintf("websocket closed: %v", readErr),
		})
		c.pendingMu.Lock()
		for seq, ch := range c.pending {
			ch <- wsFrame{Cmd: 3, Seq: seq, Payload: errPayload}
			close(ch)
			delete(c.pending, seq)
		}
		for vid, ch := range c.videoWaiters {
			select {
			case ch <- fmt.Errorf("MAX websocket closed while waiting for video %d: %v", vid, readErr):
			default:
			}
			close(ch)
			delete(c.videoWaiters, vid)
		}
		c.pendingMu.Unlock()
	}()

	for {
		msgType, data, err := conn.Read(ctx)
		if err != nil {
			readErr = err
			return
		}
		var frame wsFrame
		if msgType == websocket.MessageBinary {
			frame, err = decodeBinaryFrame(data)
			if err != nil {
				continue
			}
		} else {
			if err := json.Unmarshal(data, &frame); err != nil {
				continue
			}
		}
		// cmd == 1 (response) or cmd == 3 (error)
		if frame.Cmd == 1 || frame.Cmd == 3 {
			c.pendingMu.Lock()
			ch, ok := c.pending[frame.Seq]
			if ok {
				delete(c.pending, frame.Seq)
			}
			c.pendingMu.Unlock()
			if ok {
				ch <- frame
				close(ch)
			}
		} else if frame.Cmd == 0 && frame.Opcode == opNotifAttach {
			var notif struct {
				VideoID int64 `json:"videoId"`
			}
			if err := json.Unmarshal(frame.Payload, &notif); err == nil && notif.VideoID != 0 {
				c.pendingMu.Lock()
				ch, ok := c.videoWaiters[notif.VideoID]
				if ok {
					delete(c.videoWaiters, notif.VideoID)
				}
				c.pendingMu.Unlock()
				if ok {
					ch <- nil
					close(ch)
				}
			}
		}
	}
}

func (c *Connector) pingLoop(ctx context.Context) {
	ticker := time.NewTicker(25 * time.Second)
	defer ticker.Stop()
	for {
		select {
		case <-ctx.Done():
			return
		case <-ticker.C:
			pingCtx, cancel := context.WithTimeout(ctx, 10*time.Second)
			_, _ = c.call(pingCtx, opPing, map[string]any{"interactive": false})
			cancel()
		}
	}
}

func (c *Connector) call(ctx context.Context, opcode int, payload any) (json.RawMessage, error) {
	c.mu.RLock()
	conn := c.conn
	c.mu.RUnlock()
	if conn == nil {
		return nil, fmt.Errorf("MAX WebSocket не подключён")
	}

	seq := c.seq.Add(1) - 1
	rawFrame, err := encodeBinaryFrame(0, int16(seq), int16(opcode), payload)
	if err != nil {
		return nil, err
	}

	respCh := make(chan wsFrame, 1)
	c.pendingMu.Lock()
	c.pending[seq] = respCh
	c.pendingMu.Unlock()

	if err := conn.Write(ctx, websocket.MessageBinary, rawFrame); err != nil {
		c.pendingMu.Lock()
		delete(c.pending, seq)
		c.pendingMu.Unlock()
		return nil, fmt.Errorf("MAX write opcode %d: %w", opcode, err)
	}

	select {
	case resp := <-respCh:
		if resp.Cmd == 3 {
			return nil, fmt.Errorf("MAX ошибка (%d): %s", opcode, formatMaxError(resp.Payload))
		}
		return resp.Payload, nil
	case <-ctx.Done():
		c.pendingMu.Lock()
		delete(c.pending, seq)
		c.pendingMu.Unlock()
		return nil, ctx.Err()
	}
}

func (c *Connector) StartQRLogin(ctx context.Context) (string, error) {
	if err := c.ensureSocket(ctx); err != nil {
		return "", err
	}

	c.mu.Lock()
	if c.cancelQR != nil {
		c.cancelQR()
		c.cancelQR = nil
	}
	c.mu.Unlock()

	raw, err := c.call(ctx, opQRGet, nil)
	if err != nil {
		return "", fmt.Errorf("MAX QR request: %w", err)
	}

	var qrResp struct {
		TrackID         string `json:"trackId"`
		QRLink          string `json:"qrLink"`
		PollingInterval int64  `json:"pollingInterval"`
		TTL             int64  `json:"ttl"`
	}
	if err := json.Unmarshal(raw, &qrResp); err != nil || qrResp.TrackID == "" || qrResp.QRLink == "" {
		return "", fmt.Errorf("MAX не вернул QR-ссылку: %s", string(raw))
	}

	pngBytes, err := qrcode.Encode(qrResp.QRLink, qrcode.Medium, 256)
	if err != nil {
		return "", fmt.Errorf("encode MAX QR: %w", err)
	}
	b64 := base64.StdEncoding.EncodeToString(pngBytes)

	pollCtx, cancel := context.WithTimeout(context.Background(), 3*time.Minute)
	c.mu.Lock()
	c.qrPngBase64 = b64
	c.qrLink = qrResp.QRLink
	c.status = "WAITING_QR"
	c.cancelQR = cancel
	c.mu.Unlock()

	interval := time.Duration(qrResp.PollingInterval) * time.Millisecond
	if interval < 1500*time.Millisecond || interval > 10*time.Second {
		interval = 3 * time.Second
	}

	go func() {
		defer cancel()
		ticker := time.NewTicker(interval)
		defer ticker.Stop()
		for {
			select {
			case <-pollCtx.Done():
				c.mu.Lock()
				if c.status == "WAITING_QR" {
					c.status = "DISCONNECTED"
					c.qrPngBase64 = ""
				}
				c.mu.Unlock()
				return
			case <-ticker.C:
				reqCtx, reqCancel := context.WithTimeout(pollCtx, 10*time.Second)
				pollRaw, err := c.call(reqCtx, opQRPoll, map[string]any{"trackId": qrResp.TrackID})
				reqCancel()
				if err != nil {
					continue
				}
				var pollResp struct {
					Status struct {
						LoginAvailable bool `json:"loginAvailable"`
					} `json:"status"`
				}
				if err := json.Unmarshal(pollRaw, &pollResp); err == nil && pollResp.Status.LoginAvailable {
					finCtx, finCancel := context.WithTimeout(context.Background(), 20*time.Second)
					_ = c.confirmQRLogin(finCtx, qrResp.TrackID)
					finCancel()
					return
				}
			}
		}
	}()

	return b64, nil
}

func (c *Connector) confirmQRLogin(ctx context.Context, trackID string) error {
	raw, err := c.call(ctx, opQRConfirm, map[string]any{"trackId": trackID})
	if err != nil {
		return err
	}

	var resp struct {
		TokenAttrs struct {
			LOGIN struct {
				Token string `json:"token"`
			} `json:"LOGIN"`
		} `json:"tokenAttrs"`
		Profile struct {
			Contact struct {
				Phone int64 `json:"phone"`
				Names []struct {
					FirstName string `json:"firstName"`
					LastName  string `json:"lastName"`
					Name      string `json:"name"`
				} `json:"names"`
			} `json:"contact"`
		} `json:"profile"`
	}
	if err := json.Unmarshal(raw, &resp); err != nil {
		return err
	}
	loginToken := resp.TokenAttrs.LOGIN.Token
	if loginToken == "" {
		return fmt.Errorf("MAX QR confirm: empty login token")
	}

	label := ""
	if len(resp.Profile.Contact.Names) > 0 {
		n := resp.Profile.Contact.Names[0]
		label = strings.TrimSpace(n.FirstName + " " + n.LastName)
		if label == "" {
			label = strings.TrimSpace(n.Name)
		}
	}
	if label == "" && resp.Profile.Contact.Phone > 0 {
		label = "+" + strconv.FormatInt(resp.Profile.Contact.Phone, 10)
	}

	c.mu.Lock()
	c.sess.LoginToken = loginToken
	c.sess.UserLabel = label
	c.qrPngBase64 = ""
	c.qrLink = ""
	c.saveSessionLocked()
	c.mu.Unlock()

	return c.connectAndSync(ctx)
}

func (c *Connector) StartLogin(ctx context.Context, phone string) error {
	phone = strings.TrimSpace(phone)
	if phone == "" {
		return fmt.Errorf("укажите номер телефона MAX (+7...)")
	}
	if err := c.ensureSocket(ctx); err != nil {
		return err
	}

	raw, err := c.call(ctx, opAuthRequest, map[string]any{
		"phone":    phone,
		"type":     "START_AUTH",
		"language": "ru",
	})
	if err != nil {
		return err
	}

	var resp struct {
		Token string `json:"token"`
	}
	if err := json.Unmarshal(raw, &resp); err != nil || resp.Token == "" {
		return fmt.Errorf("MAX не вернул токен подтверждения: %s", string(raw))
	}

	c.mu.Lock()
	c.verifyToken = resp.Token
	c.sess.Phone = phone
	c.status = "WAITING_CODE"
	c.mu.Unlock()
	return nil
}

func (c *Connector) SubmitCode(ctx context.Context, code string) error {
	c.mu.RLock()
	token := c.verifyToken
	c.mu.RUnlock()
	if token == "" {
		return fmt.Errorf("сначала запросите SMS-код MAX")
	}

	raw, err := c.call(ctx, opAuthCode, map[string]any{
		"token":         token,
		"verifyCode":    strings.TrimSpace(code),
		"authTokenType": "CHECK_CODE",
	})
	if err != nil {
		return err
	}

	var resp struct {
		TokenAttrs struct {
			LOGIN struct {
				Token string `json:"token"`
			} `json:"LOGIN"`
		} `json:"tokenAttrs"`
		Profile struct {
			Contact struct {
				Phone int64 `json:"phone"`
				Names []struct {
					FirstName string `json:"firstName"`
					LastName  string `json:"lastName"`
					Name      string `json:"name"`
				} `json:"names"`
			} `json:"contact"`
		} `json:"profile"`
	}
	if err := json.Unmarshal(raw, &resp); err != nil {
		return fmt.Errorf("parse MAX auth response: %w", err)
	}
	loginToken := resp.TokenAttrs.LOGIN.Token
	if loginToken == "" {
		return fmt.Errorf("MAX не вернул login-токен: %s", string(raw))
	}

	label := c.sess.Phone
	if len(resp.Profile.Contact.Names) > 0 {
		n := resp.Profile.Contact.Names[0]
		full := strings.TrimSpace(n.FirstName + " " + n.LastName)
		if full == "" {
			full = strings.TrimSpace(n.Name)
		}
		if full != "" {
			label = full
		}
	}

	c.mu.Lock()
	c.sess.LoginToken = loginToken
	c.sess.UserLabel = label
	c.verifyToken = ""
	c.saveSessionLocked()
	c.mu.Unlock()

	return c.connectAndSync(ctx)
}

func (c *Connector) connectAndSync(ctx context.Context) error {
	c.syncMu.Lock()
	defer c.syncMu.Unlock()

	c.mu.RLock()
	alreadyConnected := c.status == "CONNECTED" && c.conn != nil && len(c.cachedChats) > 0
	c.mu.RUnlock()
	if alreadyConnected {
		return nil
	}

	// opcode 19 (LOGIN) must be sent on a fresh session after SESSION_INIT (opcode 6)
	c.closeSocket()
	if err := c.ensureSocket(ctx); err != nil {
		return err
	}
	c.mu.RLock()
	token := c.sess.LoginToken
	c.mu.RUnlock()
	if token == "" {
		return fmt.Errorf("MAX не авторизован")
	}

	raw, err := c.call(ctx, opLoginSync, map[string]any{
		"token":        token,
		"chatsSync":    0,
		"contactsSync": 0,
		"presenceSync": 0,
		"draftsSync":   0,
	})
	if err != nil {
		return err
	}

	chats, missingContactIDs := parseSyncChats(raw)
	if len(missingContactIDs) > 0 {
		// Fetch names/phones for 1:1 dialog participants in batches of 50 via opcode 32
		extraContacts := c.fetchContactsByID(ctx, missingContactIDs)
		if len(extraContacts) > 0 {
			chats = enrichChatsWithContacts(raw, extraContacts)
		}
	}

	c.mu.Lock()
	c.status = "CONNECTED"
	c.cachedChats = chats
	c.saveSessionLocked()
	c.mu.Unlock()
	return nil
}

func (c *Connector) fetchContactsByID(ctx context.Context, ids []int64) map[int64]maxContactInfo {
	out := make(map[int64]maxContactInfo, len(ids))
	for start := 0; start < len(ids); start += 50 {
		end := start + 50
		if end > len(ids) {
			end = len(ids)
		}
		raw, err := c.call(ctx, opContactsInfo, map[string]any{
			"contactIds": ids[start:end],
		})
		if err != nil {
			continue
		}
		var resp struct {
			Contacts []struct {
				ID    int64 `json:"id"`
				Phone int64 `json:"phone"`
				Names []struct {
					FirstName string `json:"firstName"`
					LastName  string `json:"lastName"`
					Name      string `json:"name"`
				} `json:"names"`
			} `json:"contacts"`
		}
		if err := json.Unmarshal(raw, &resp); err != nil {
			continue
		}
		for _, ct := range resp.Contacts {
			name := ""
			if len(ct.Names) > 0 {
				n := ct.Names[0]
				name = strings.TrimSpace(n.FirstName + " " + n.LastName)
				if name == "" {
					name = strings.TrimSpace(n.Name)
				}
			}
			phone := ""
			if ct.Phone > 0 {
				phone = "+" + strconv.FormatInt(ct.Phone, 10)
			}
			out[ct.ID] = maxContactInfo{name: name, phone: phone}
		}
	}
	return out
}

func (c *Connector) Logout(_ context.Context) error {
	c.closeSocket()
	c.mu.Lock()
	if c.cancelQR != nil {
		c.cancelQR()
		c.cancelQR = nil
	}
	c.status = "DISCONNECTED"
	c.qrPngBase64 = ""
	c.sess = savedSession{}
	c.verifyToken = ""
	c.cachedChats = nil
	c.uploads = make(map[string]uploadedAttach)
	c.mu.Unlock()
	_ = os.Remove(c.sessionPath())
	return nil
}

func (c *Connector) ensureConnected(ctx context.Context) error {
	c.mu.RLock()
	connected := c.status == "CONNECTED" && c.conn != nil
	hasToken := c.sess.LoginToken != ""
	c.mu.RUnlock()
	if connected {
		return nil
	}
	if !hasToken {
		return fmt.Errorf("MAX не подключён (войдите по номеру телефона во вкладке Подключения)")
	}
	return c.connectAndSync(ctx)
}

func (c *Connector) GetChats(ctx context.Context) ([]protocol.RemoteChat, error) {
	if err := c.ensureConnected(ctx); err != nil {
		return nil, err
	}
	c.mu.RLock()
	hasCached := len(c.cachedChats) > 0
	c.mu.RUnlock()
	if !hasCached {
		if err := c.connectAndSync(ctx); err != nil {
			return nil, err
		}
	}
	c.mu.RLock()
	defer c.mu.RUnlock()
	out := make([]protocol.RemoteChat, len(c.cachedChats))
	copy(out, c.cachedChats)
	return out, nil
}

// CheckPhones respects the domain rule:
// - non-+7 phones are skipped immediately without hitting MAX servers
// - phones already present in synced MAX chats are resolved locally with 0 API calls
// - remaining +7 phones are checked passively with polite pacing and stop on rate-limit
func (c *Connector) CheckPhones(ctx context.Context, phones []string) ([]protocol.PhoneCheckResult, error) {
	if err := c.ensureConnected(ctx); err != nil {
		return nil, err
	}

	c.mu.RLock()
	knownByPhone := make(map[string]string, len(c.cachedChats))
	for _, ch := range c.cachedChats {
		if ch.PhoneE164 != "" {
			knownByPhone[normalizeDigits(ch.PhoneE164)] = ch.ChatID
		}
	}
	c.mu.RUnlock()

	results := make([]protocol.PhoneCheckResult, 0, len(phones))
	apiChecks := 0
	rateLimited := false

	for _, phone := range phones {
		trimmed := strings.TrimSpace(phone)
		if !strings.HasPrefix(trimmed, "+7") {
			results = append(results, protocol.PhoneCheckResult{
				Phone:     phone,
				Available: false,
				Reason:    "non_ru_number_skipped",
			})
			continue
		}

		// 1. Resolve from already-synced MAX chats/contacts without hitting opcode 46
		if chatID, ok := knownByPhone[normalizeDigits(trimmed)]; ok {
			results = append(results, protocol.PhoneCheckResult{
				Phone:     phone,
				Available: true,
				ChatID:    chatID,
				Reason:    "from_chats",
			})
			continue
		}

		if rateLimited {
			results = append(results, protocol.PhoneCheckResult{
				Phone:     phone,
				Available: false,
				Reason:    "rate_limited",
			})
			continue
		}

		// Cap remote lookups per batch to avoid triggering MAX anti-scrape rate limits
		if apiChecks >= 25 {
			results = append(results, protocol.PhoneCheckResult{
				Phone:     phone,
				Available: false,
				Reason:    "batch_limit_25",
			})
			continue
		}

		if apiChecks > 0 {
			select {
			case <-ctx.Done():
				return results, ctx.Err()
			case <-time.After(400 * time.Millisecond):
			}
		}
		apiChecks++

		raw, err := c.call(ctx, opContactPhone, map[string]any{"phone": trimmed})
		if err != nil {
			errMsg := err.Error()
			if strings.Contains(errMsg, "too-many") {
				rateLimited = true
				results = append(results, protocol.PhoneCheckResult{
					Phone:     phone,
					Available: false,
					Reason:    "rate_limited",
				})
				continue
			}
			results = append(results, protocol.PhoneCheckResult{
				Phone:     phone,
				Available: false,
				Reason:    errMsg,
			})
			continue
		}

		var resp struct {
			Contact *struct {
				ID int64 `json:"id"`
			} `json:"contact"`
		}
		if err := json.Unmarshal(raw, &resp); err == nil && resp.Contact != nil && resp.Contact.ID != 0 {
			results = append(results, protocol.PhoneCheckResult{
				Phone:     phone,
				Available: true,
				ChatID:    strconv.FormatInt(resp.Contact.ID, 10),
			})
		} else {
			results = append(results, protocol.PhoneCheckResult{
				Phone:     phone,
				Available: false,
				Reason:    "not_found",
			})
		}
	}
	return results, nil
}

func normalizeDigits(s string) string {
	var b strings.Builder
	for _, r := range s {
		if r >= '0' && r <= '9' {
			b.WriteRune(r)
		}
	}
	return b.String()
}

// UploadMedia uploads each photo/video ONCE to MAX upload servers and caches
// the attachment token/fileId so SendPost reuses it across all recipients.
func (c *Connector) UploadMedia(ctx context.Context, filePaths []string) ([]protocol.UploadedMedia, error) {
	if err := c.ensureConnected(ctx); err != nil {
		return nil, err
	}

	out := make([]protocol.UploadedMedia, 0, len(filePaths))
	for _, path := range filePaths {
		ext := strings.ToLower(filepath.Ext(path))
		mimeType := mime.TypeByExtension(ext)
		if mimeType == "" {
			mimeType = "application/octet-stream"
		}
		isImage := strings.HasPrefix(mimeType, "image/") || ext == ".jpg" || ext == ".jpeg" || ext == ".png" || ext == ".webp"
		isVideo := strings.HasPrefix(mimeType, "video/") || ext == ".mp4" || ext == ".mov" || ext == ".mkv" || ext == ".webm" || ext == ".m4v"

		var attach map[string]any
		var err error
		if isImage {
			attach, err = c.uploadPhotoOnce(ctx, path)
		} else if isVideo {
			attach, err = c.uploadVideoOnce(ctx, path)
		} else {
			attach, err = c.uploadFileOnce(ctx, path)
		}
		if err != nil {
			return nil, err
		}

		handle := uuid.NewString()
		c.mu.Lock()
		c.uploads[handle] = uploadedAttach{
			attach:   attach,
			mimeType: mimeType,
			isVideo:  isVideo,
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

func (c *Connector) uploadPhotoOnce(ctx context.Context, path string) (map[string]any, error) {
	raw, err := c.call(ctx, opPhotoUpload, map[string]any{"count": 1})
	if err != nil {
		return nil, fmt.Errorf("MAX photo upload URL: %w", err)
	}
	var urlResp struct {
		URL string `json:"url"`
	}
	if err := json.Unmarshal(raw, &urlResp); err != nil || urlResp.URL == "" {
		return nil, fmt.Errorf("MAX не вернул URL загрузки фото: %s", string(raw))
	}

	bodyBytes, err := postMultipartFile(ctx, urlResp.URL, "data", path)
	if err != nil {
		return nil, fmt.Errorf("MAX upload photo %s: %w", filepath.Base(path), err)
	}

	var uploadResp struct {
		Photos map[string]struct {
			Token string `json:"token"`
		} `json:"photos"`
	}
	if err := json.Unmarshal(bodyBytes, &uploadResp); err != nil {
		return nil, fmt.Errorf("parse MAX photo upload response: %w", err)
	}
	for _, p := range uploadResp.Photos {
		if p.Token != "" {
			return map[string]any{
				"_type":      "PHOTO",
				"photoToken": p.Token,
			}, nil
		}
	}
	return nil, fmt.Errorf("MAX не вернул photoToken: %s", string(bodyBytes))
}

func (c *Connector) uploadVideoOnce(ctx context.Context, path string) (map[string]any, error) {
	raw, err := c.call(ctx, opVideoUpload, map[string]any{"count": 1, "type": 0})
	if err != nil {
		return nil, fmt.Errorf("MAX video upload URL: %w", err)
	}
	var urlResp struct {
		Info []struct {
			URL     string `json:"url"`
			VideoID int64  `json:"videoId"`
			Token   string `json:"token"`
		} `json:"info"`
	}
	if err := json.Unmarshal(raw, &urlResp); err != nil || len(urlResp.Info) == 0 || urlResp.Info[0].URL == "" {
		return nil, fmt.Errorf("MAX не вернул URL загрузки видео: %s", string(raw))
	}
	info := urlResp.Info[0]

	f, err := os.Open(path)
	if err != nil {
		return nil, err
	}
	defer f.Close()

	st, err := f.Stat()
	if err != nil {
		return nil, err
	}
	fileSize := st.Size()
	if fileSize <= 0 {
		return nil, fmt.Errorf("видеофайл пустой: %s", filepath.Base(path))
	}

	// Register NOTIF_ATTACH waiter before posting bytes so fast server responses are never missed.
	waitCh := make(chan error, 1)
	c.pendingMu.Lock()
	c.videoWaiters[info.VideoID] = waitCh
	c.pendingMu.Unlock()
	defer func() {
		c.pendingMu.Lock()
		delete(c.videoWaiters, info.VideoID)
		c.pendingMu.Unlock()
	}()

	req, err := http.NewRequestWithContext(ctx, http.MethodPost, info.URL, f)
	if err != nil {
		return nil, err
	}
	req.ContentLength = fileSize
	req.Header.Set("Content-Disposition", fmt.Sprintf("attachment; filename=%s", url.PathEscape(filepath.Base(path))))
	req.Header.Set("Content-Range", fmt.Sprintf("bytes 0-%d/%d", fileSize-1, fileSize))
	req.Header.Set("Content-Type", "application/octet-stream")
	req.Header.Set("Origin", originHdr)
	req.Header.Set("User-Agent", userAgent)

	resp, err := http.DefaultClient.Do(req)
	if err != nil {
		return nil, fmt.Errorf("MAX upload video %s: %w", filepath.Base(path), err)
	}
	respBytes, readErr := io.ReadAll(resp.Body)
	resp.Body.Close()
	if readErr != nil {
		return nil, fmt.Errorf("MAX upload video read response: %w", readErr)
	}
	if resp.StatusCode >= 400 {
		return nil, fmt.Errorf("MAX upload video HTTP %d: %s", resp.StatusCode, string(respBytes))
	}

	// Wait for MAX server to finish processing the video and push NOTIF_ATTACH (opcode 136).
	waitTimer := time.NewTimer(60 * time.Second)
	defer waitTimer.Stop()
	select {
	case waitErr := <-waitCh:
		if waitErr != nil {
			return nil, waitErr
		}
	case <-waitTimer.C:
		return nil, fmt.Errorf("MAX не подтвердил обработку видео %s за 60с", filepath.Base(path))
	case <-ctx.Done():
		return nil, ctx.Err()
	}

	return map[string]any{
		"_type":     "VIDEO",
		"videoId":   info.VideoID,
		"token":     info.Token,
		"videoType": 0,
	}, nil
}

func (c *Connector) uploadFileOnce(ctx context.Context, path string) (map[string]any, error) {
	raw, err := c.call(ctx, opFileUpload, map[string]any{"count": 1})
	if err != nil {
		return nil, fmt.Errorf("MAX file upload URL: %w", err)
	}
	var urlResp struct {
		Info []struct {
			URL    string `json:"url"`
			FileID int64  `json:"fileId"`
			Token  string `json:"token"`
		} `json:"info"`
	}
	if err := json.Unmarshal(raw, &urlResp); err != nil || len(urlResp.Info) == 0 || urlResp.Info[0].URL == "" {
		return nil, fmt.Errorf("MAX не вернул URL загрузки файла: %s", string(raw))
	}

	info := urlResp.Info[0]
	if _, err := postMultipartFile(ctx, info.URL, "file", path); err != nil {
		return nil, fmt.Errorf("MAX upload file %s: %w", filepath.Base(path), err)
	}

	return map[string]any{
		"_type":  "FILE",
		"fileId": info.FileID,
	}, nil
}

func postMultipartFile(ctx context.Context, uploadURL, fieldName, path string) ([]byte, error) {
	f, err := os.Open(path)
	if err != nil {
		return nil, err
	}
	defer f.Close()

	var buf bytes.Buffer
	mw := multipart.NewWriter(&buf)
	part, err := mw.CreateFormFile(fieldName, filepath.Base(path))
	if err != nil {
		return nil, err
	}
	if _, err := io.Copy(part, f); err != nil {
		return nil, err
	}
	if err := mw.Close(); err != nil {
		return nil, err
	}

	req, err := http.NewRequestWithContext(ctx, http.MethodPost, uploadURL, &buf)
	if err != nil {
		return nil, err
	}
	req.Header.Set("Content-Type", mw.FormDataContentType())
	req.Header.Set("Origin", originHdr)
	req.Header.Set("User-Agent", userAgent)

	resp, err := http.DefaultClient.Do(req)
	if err != nil {
		return nil, err
	}
	defer resp.Body.Close()

	respBytes, err := io.ReadAll(resp.Body)
	if err != nil {
		return nil, err
	}
	if resp.StatusCode >= 400 {
		return nil, fmt.Errorf("HTTP %d: %s", resp.StatusCode, string(respBytes))
	}
	return respBytes, nil
}

func (c *Connector) SendPost(ctx context.Context, chatIDStr, text string, media []protocol.UploadedMedia) error {
	if err := c.ensureConnected(ctx); err != nil {
		return err
	}

	chatID, err := strconv.ParseInt(strings.TrimSpace(chatIDStr), 10, 64)
	if err != nil {
		return fmt.Errorf("некорректный MAX chat_id: %s", chatIDStr)
	}

	attaches := make([]map[string]any, 0, len(media))
	c.mu.RLock()
	for _, m := range media {
		entry, ok := c.uploads[m.Handle]
		if !ok {
			c.mu.RUnlock()
			return fmt.Errorf("uploaded MAX media handle not found: %s", m.Handle)
		}
		attaches = append(attaches, entry.attach)
	}
	c.mu.RUnlock()

	if len(attaches) == 0 {
		if strings.TrimSpace(text) == "" {
			return nil
		}
		_, err = c.call(ctx, opMsgSend, map[string]any{
			"chatId": chatID,
			"message": map[string]any{
				"text":     text,
				"cid":      c.nextCID(),
				"elements": []any{},
				"attaches": []any{},
			},
			"notify": true,
		})
		return err
	}

	// MAX rejects mixing PHOTO and FILE/VIDEO in one message, multiple FILEs in one message,
	// or more than 10 PHOTO attaches in one message (opcode 64 validation error).
	batches := splitMaxAttachBatches(attaches)
	for i, batch := range batches {
		msgText := ""
		if i == 0 {
			msgText = text
		}
		_, err = c.call(ctx, opMsgSend, map[string]any{
			"chatId": chatID,
			"message": map[string]any{
				"text":     msgText,
				"cid":      c.nextCID(),
				"elements": []any{},
				"attaches": batch,
			},
			"notify": true,
		})
		if err != nil {
			return err
		}
	}
	return nil
}

const maxPhotosPerMsg = 10

// splitMaxAttachBatches groups consecutive PHOTO attachments (up to 10 per message)
// and isolates each non-PHOTO attachment (e.g. FILE/VIDEO) into its own message
// while preserving the original order.
func splitMaxAttachBatches(attaches []map[string]any) [][]map[string]any {
	if len(attaches) == 0 {
		return nil
	}
	var batches [][]map[string]any
	var photoBuf []map[string]any
	flushPhotos := func() {
		if len(photoBuf) > 0 {
			batches = append(batches, photoBuf)
			photoBuf = nil
		}
	}

	for _, a := range attaches {
		t, _ := a["_type"].(string)
		if t == "PHOTO" {
			photoBuf = append(photoBuf, a)
			if len(photoBuf) == maxPhotosPerMsg {
				flushPhotos()
			}
		} else {
			flushPhotos()
			batches = append(batches, []map[string]any{a})
		}
	}
	flushPhotos()
	return batches
}

func formatMaxError(payload json.RawMessage) string {
	var errBody struct {
		Message          string `json:"message"`
		LocalizedMessage string `json:"localizedMessage"`
		Error            string `json:"error"`
	}
	_ = json.Unmarshal(payload, &errBody)

	primary := strings.TrimSpace(errBody.LocalizedMessage)
	if primary == "" {
		primary = strings.TrimSpace(errBody.Message)
	}
	if primary == "" {
		primary = strings.TrimSpace(errBody.Error)
	}
	if primary == "" {
		return string(payload)
	}

	var details []string
	if code := strings.TrimSpace(errBody.Error); code != "" && code != primary {
		details = append(details, code)
	}
	if msg := strings.TrimSpace(errBody.Message); msg != "" && msg != primary && msg != strings.TrimSpace(errBody.Error) {
		details = append(details, msg)
	}
	if len(details) > 0 {
		return fmt.Sprintf("%s [%s]", primary, strings.Join(details, ": "))
	}
	return primary
}

func (c *Connector) nextCID() int64 {
	for {
		prev := c.lastCID.Load()
		next := time.Now().UnixMilli()
		if next <= prev {
			next = prev + 1
		}
		if c.lastCID.CompareAndSwap(prev, next) {
			return next
		}
	}
}

type maxContactInfo struct {
	name  string
	phone string
}

func parseSyncChats(raw json.RawMessage) ([]protocol.RemoteChat, []int64) {
	chats, missing := parseSyncChatsWithExtra(raw, nil)
	return chats, missing
}

func enrichChatsWithContacts(raw json.RawMessage, extra map[int64]maxContactInfo) []protocol.RemoteChat {
	chats, _ := parseSyncChatsWithExtra(raw, extra)
	return chats
}

func parseSyncChatsWithExtra(raw json.RawMessage, extra map[int64]maxContactInfo) ([]protocol.RemoteChat, []int64) {
	var syncResp struct {
		Profile struct {
			Contact struct {
				ID int64 `json:"id"`
			} `json:"contact"`
		} `json:"profile"`
		Chats []struct {
			ID           int64            `json:"id"`
			Type         string           `json:"type"`
			Title        string           `json:"title"`
			Participants map[string]int64 `json:"participants"`
		} `json:"chats"`
		Contacts []struct {
			ID    int64 `json:"id"`
			Phone int64 `json:"phone"`
			Names []struct {
				FirstName string `json:"firstName"`
				LastName  string `json:"lastName"`
				Name      string `json:"name"`
			} `json:"names"`
		} `json:"contacts"`
	}
	if err := json.Unmarshal(raw, &syncResp); err != nil {
		return nil, nil
	}

	selfID := syncResp.Profile.Contact.ID
	contactsByID := make(map[int64]maxContactInfo, len(syncResp.Contacts)+len(extra))
	for id, info := range extra {
		contactsByID[id] = info
	}
	for _, ct := range syncResp.Contacts {
		name := ""
		if len(ct.Names) > 0 {
			n := ct.Names[0]
			name = strings.TrimSpace(n.FirstName + " " + n.LastName)
			if name == "" {
				name = strings.TrimSpace(n.Name)
			}
		}
		phone := ""
		if ct.Phone > 0 {
			phone = "+" + strconv.FormatInt(ct.Phone, 10)
		}
		contactsByID[ct.ID] = maxContactInfo{name: name, phone: phone}
	}

	missingSet := make(map[int64]struct{})
	out := make([]protocol.RemoteChat, 0, len(syncResp.Chats))
	for _, ch := range syncResp.Chats {
		isGroup := strings.EqualFold(ch.Type, "CHAT") || strings.EqualFold(ch.Type, "CHANNEL")
		name := strings.TrimSpace(ch.Title)
		phone := ""

		if !isGroup {
			for pidStr := range ch.Participants {
				pid, err := strconv.ParseInt(pidStr, 10, 64)
				if err != nil || pid == selfID {
					continue
				}
				if info, ok := contactsByID[pid]; ok {
					if name == "" && info.name != "" {
						name = info.name
					}
					if phone == "" && info.phone != "" {
						phone = info.phone
					}
				} else {
					missingSet[pid] = struct{}{}
				}
			}
		}
		if name == "" {
			if phone != "" {
				name = phone
			} else {
				name = fmt.Sprintf("MAX #%d", ch.ID)
			}
		}

		out = append(out, protocol.RemoteChat{
			Platform:      protocol.PlatformMax,
			ChatID:        strconv.FormatInt(ch.ID, 10),
			Name:          name,
			PhoneE164:     phone,
			DisplayHandle: phone,
			IsGroup:       isGroup,
		})
	}

	missing := make([]int64, 0, len(missingSet))
	for id := range missingSet {
		missing = append(missing, id)
	}
	return out, missing
}
