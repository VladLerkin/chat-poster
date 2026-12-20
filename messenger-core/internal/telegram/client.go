package telegram

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"mime"
	"os"
	"path/filepath"
	"strconv"
	"strings"
	"sync"
	"time"

	"github.com/google/uuid"
	"github.com/gotd/td/session"
	"github.com/gotd/td/telegram"
	"github.com/gotd/td/telegram/auth"
	"github.com/gotd/td/telegram/message"
	"github.com/gotd/td/telegram/message/html"
	"github.com/gotd/td/telegram/uploader"
	"github.com/gotd/td/tg"

	"github.com/vlad/chat-poster/messenger-core/internal/protocol"
)

type savedConfig struct {
	APIID   int    `json:"api_id"`
	APIHash string `json:"api_hash"`
	Phone   string `json:"phone"`
}

type cachedMedia struct {
	inputMedia tg.InputMediaClass
	inputPhoto *tg.InputPhoto
	inputDoc   *tg.InputDocument
	isVideo    bool
	mimeType   string
}

type Connector struct {
	mu           sync.RWMutex
	dataDir      string
	status       string
	userLabel    string
	cfg          savedConfig
	client       *telegram.Client
	cancelRun    context.CancelFunc
	readyCh      chan struct{}
	phoneCodeHash string

	peers   map[string]tg.InputPeerClass
	uploads map[string]cachedMedia
}

func New(dataDir string) *Connector {
	c := &Connector{
		dataDir: dataDir,
		status:  "DISCONNECTED",
		peers:   make(map[string]tg.InputPeerClass),
		uploads: make(map[string]cachedMedia),
	}
	_ = c.tryRestoreSession()
	return c
}

func (c *Connector) configPath() string  { return filepath.Join(c.dataDir, "telegram_config.json") }
func (c *Connector) sessionPath() string { return filepath.Join(c.dataDir, "telegram.session") }

func (c *Connector) Status() (state, user string) {
	c.mu.RLock()
	defer c.mu.RUnlock()
	return c.status, c.userLabel
}

// TestConnection performs a live Auth().Status RPC check against Telegram servers.
func (c *Connector) TestConnection(ctx context.Context) protocol.ConnectionTestResult {
	start := time.Now()
	res := protocol.ConnectionTestResult{
		Platform: protocol.PlatformTelegram,
	}

	c.mu.RLock()
	cli := c.client
	connected := c.status == "CONNECTED"
	c.mu.RUnlock()

	if cli == nil || !connected {
		res.LatencyMs = time.Since(start).Milliseconds()
		res.Error = "Telegram не подключён"
		return res
	}

	st, err := cli.Auth().Status(ctx)
	res.LatencyMs = time.Since(start).Milliseconds()
	if err != nil {
		res.Error = fmt.Sprintf("Telegram ping: %v", err)
		return res
	}
	if !st.Authorized {
		c.mu.Lock()
		c.status = "DISCONNECTED"
		c.mu.Unlock()
		res.Error = "Сессия Telegram не авторизована"
		return res
	}

	c.setConnectedUser(st.User)
	c.mu.RLock()
	res.User = c.userLabel
	c.mu.RUnlock()
	res.OK = true
	return res
}

func (c *Connector) tryRestoreSession() error {
	raw, err := os.ReadFile(c.configPath())
	if err != nil {
		return nil
	}
	var cfg savedConfig
	if err := json.Unmarshal(raw, &cfg); err != nil || cfg.APIID == 0 || cfg.APIHash == "" {
		return nil
	}
	if _, err := os.Stat(c.sessionPath()); err != nil {
		return nil
	}
	return c.startClient(cfg, true)
}

func (c *Connector) startClient(cfg savedConfig, checkAuth bool) error {
	c.mu.Lock()
	if c.cancelRun != nil {
		c.cancelRun()
		c.cancelRun = nil
	}
	c.cfg = cfg
	if err := os.MkdirAll(c.dataDir, 0o755); err != nil {
		c.mu.Unlock()
		return err
	}
	cfgBytes, _ := json.MarshalIndent(cfg, "", "  ")
	_ = os.WriteFile(c.configPath(), cfgBytes, 0o600)

	runCtx, cancel := context.WithCancel(context.Background())
	c.cancelRun = cancel
	readyCh := make(chan struct{})
	c.readyCh = readyCh

	cli := telegram.NewClient(cfg.APIID, cfg.APIHash, telegram.Options{
		SessionStorage: &session.FileStorage{Path: c.sessionPath()},
	})
	c.client = cli
	c.mu.Unlock()

	errCh := make(chan error, 1)
	go func() {
		err := cli.Run(runCtx, func(ctx context.Context) error {
			if checkAuth {
				st, err := cli.Auth().Status(ctx)
				if err == nil && st.Authorized {
					c.setConnectedUser(st.User)
				}
			}
			close(readyCh)
			<-ctx.Done()
			return ctx.Err()
		})
		if err != nil && !errors.Is(err, context.Canceled) {
			select {
			case errCh <- err:
			default:
			}
		}
	}()

	select {
	case <-readyCh:
		return nil
	case err := <-errCh:
		return err
	}
}

func (c *Connector) setConnectedUser(u *tg.User) {
	c.mu.Lock()
	defer c.mu.Unlock()
	c.status = "CONNECTED"
	if u != nil {
		if u.Username != "" {
			c.userLabel = "@" + u.Username
		} else if u.Phone != "" {
			c.userLabel = "+" + u.Phone
		} else {
			c.userLabel = strings.TrimSpace(u.FirstName + " " + u.LastName)
		}
	}
}

func (c *Connector) StartLogin(ctx context.Context, apiID int, apiHash, phone string) error {
	if apiID <= 0 || strings.TrimSpace(apiHash) == "" || strings.TrimSpace(phone) == "" {
		return fmt.Errorf("укажите api_id, api_hash и номер телефона")
	}
	cfg := savedConfig{
		APIID:   apiID,
		APIHash: strings.TrimSpace(apiHash),
		Phone:   strings.TrimSpace(phone),
	}
	if err := c.startClient(cfg, true); err != nil {
		return err
	}

	c.mu.RLock()
	cli := c.client
	alreadyConnected := c.status == "CONNECTED"
	c.mu.RUnlock()
	if alreadyConnected {
		return nil
	}

	sentCode, err := cli.Auth().SendCode(ctx, cfg.Phone, auth.SendCodeOptions{})
	if err != nil {
		return fmt.Errorf("telegram sendCode: %w", err)
	}
	sc, ok := sentCode.(*tg.AuthSentCode)
	if !ok {
		return fmt.Errorf("неожиданный ответ Telegram SendCode")
	}

	c.mu.Lock()
	c.phoneCodeHash = sc.PhoneCodeHash
	c.status = "WAITING_CODE"
	c.mu.Unlock()
	return nil
}

func (c *Connector) SubmitCode(ctx context.Context, code, password string) error {
	c.mu.RLock()
	cli := c.client
	phone := c.cfg.Phone
	hash := c.phoneCodeHash
	c.mu.RUnlock()
	if cli == nil || hash == "" {
		return fmt.Errorf("сначала запросите код подтверждения")
	}

	authorization, err := cli.Auth().SignIn(ctx, phone, strings.TrimSpace(code), hash)
	if errors.Is(err, auth.ErrPasswordAuthNeeded) {
		if strings.TrimSpace(password) == "" {
			return fmt.Errorf("требуется пароль облачной 2FA-защиты Telegram")
		}
		authorization, err = cli.Auth().Password(ctx, password)
	}
	if err != nil {
		return fmt.Errorf("telegram signIn: %w", err)
	}

	if u, ok := authorization.User.AsNotEmpty(); ok {
		c.setConnectedUser(u)
	} else {
		c.setConnectedUser(nil)
	}
	return nil
}

func (c *Connector) Logout(ctx context.Context) error {
	c.mu.Lock()
	cli := c.client
	cancel := c.cancelRun
	c.cancelRun = nil
	c.client = nil
	c.status = "DISCONNECTED"
	c.userLabel = ""
	c.phoneCodeHash = ""
	c.uploads = make(map[string]cachedMedia)
	c.mu.Unlock()

	if cli != nil {
		_, _ = cli.API().AuthLogOut(ctx)
	}
	if cancel != nil {
		cancel()
	}
	_ = os.Remove(c.sessionPath())
	return nil
}

func (c *Connector) GetChats(ctx context.Context) ([]protocol.RemoteChat, error) {
	c.mu.RLock()
	cli := c.client
	connected := c.status == "CONNECTED"
	c.mu.RUnlock()
	if cli == nil || !connected {
		return nil, fmt.Errorf("Telegram не подключён")
	}

	raw, err := cli.API().MessagesGetDialogs(ctx, &tg.MessagesGetDialogsRequest{
		OffsetPeer: &tg.InputPeerEmpty{},
		Limit:      100,
	})
	if err != nil {
		return nil, fmt.Errorf("telegram getDialogs: %w", err)
	}

	var (
		users []tg.UserClass
		chats []tg.ChatClass
	)
	switch d := raw.(type) {
	case *tg.MessagesDialogs:
		users = d.Users
		chats = d.Chats
	case *tg.MessagesDialogsSlice:
		users = d.Users
		chats = d.Chats
	}

	out := make([]protocol.RemoteChat, 0, len(users)+len(chats))

	c.mu.Lock()
	for _, uClass := range users {
		u, ok := uClass.(*tg.User)
		if !ok || u.Bot || u.Deleted || u.Self {
			continue
		}
		chatID := fmt.Sprintf("user:%d:%d", u.ID, u.AccessHash)
		c.peers[chatID] = &tg.InputPeerUser{UserID: u.ID, AccessHash: u.AccessHash}

		name := strings.TrimSpace(u.FirstName + " " + u.LastName)
		if name == "" && u.Username != "" {
			name = "@" + u.Username
		}
		phone := ""
		if u.Phone != "" {
			phone = "+" + strings.TrimPrefix(u.Phone, "+")
		}
		handle := ""
		if u.Username != "" {
			handle = "@" + u.Username
		} else if phone != "" {
			handle = phone
		}
		out = append(out, protocol.RemoteChat{
			Platform:      protocol.PlatformTelegram,
			ChatID:        chatID,
			Name:          name,
			PhoneE164:     phone,
			DisplayHandle: handle,
			IsGroup:       false,
		})
	}

	type forumChannel struct {
		channel *tg.Channel
		peer    *tg.InputPeerChannel
		baseID  string
	}
	var forumChannels []forumChannel

	for _, chClass := range chats {
		switch ch := chClass.(type) {
		case *tg.Chat:
			if ch.Deactivated {
				continue
			}
			chatID := fmt.Sprintf("chat:%d", ch.ID)
			c.peers[chatID] = &tg.InputPeerChat{ChatID: ch.ID}
			out = append(out, protocol.RemoteChat{
				Platform: protocol.PlatformTelegram,
				ChatID:   chatID,
				Name:     ch.Title,
				IsGroup:  true,
			})
		case *tg.Channel:
			if ch.Broadcast && !ch.Creator && ch.AdminRights == (tg.ChatAdminRights{}) {
				continue
			}
			chatID := fmt.Sprintf("channel:%d:%d", ch.ID, ch.AccessHash)
			peer := &tg.InputPeerChannel{ChannelID: ch.ID, AccessHash: ch.AccessHash}
			c.peers[chatID] = peer
			if ch.Forum {
				forumChannels = append(forumChannels, forumChannel{
					channel: ch,
					peer:    peer,
					baseID:  chatID,
				})
				continue
			}
			out = append(out, protocol.RemoteChat{
				Platform: protocol.PlatformTelegram,
				ChatID:   chatID,
				Name:     ch.Title,
				IsGroup:  true,
			})
		}
	}
	c.mu.Unlock()

	for _, fc := range forumChannels {
		topics, err := c.fetchForumTopics(ctx, cli, fc.peer, fc.channel)
		if err != nil || len(topics) == 0 {
			// Fallback to the supergroup itself if topics cannot be fetched.
			out = append(out, protocol.RemoteChat{
				Platform: protocol.PlatformTelegram,
				ChatID:   fc.baseID,
				Name:     fc.channel.Title,
				IsGroup:  true,
			})
			continue
		}
		for _, t := range topics {
			topicChatID := formatTopicChatID(fc.channel.ID, fc.channel.AccessHash, t.ID)
			topicTitle := strings.TrimSpace(t.Title)
			if topicTitle == "" {
				if t.ID == 1 {
					topicTitle = "General"
				} else {
					topicTitle = fmt.Sprintf("Topic %d", t.ID)
				}
			}
			c.mu.Lock()
			c.peers[topicChatID] = fc.peer
			c.mu.Unlock()
			out = append(out, protocol.RemoteChat{
				Platform:      protocol.PlatformTelegram,
				ChatID:        topicChatID,
				Name:          fmt.Sprintf("%s / %s", fc.channel.Title, topicTitle),
				DisplayHandle: fc.channel.Title,
				IsGroup:       true,
			})
		}
	}

	return out, nil
}

func formatTopicChatID(channelID, accessHash int64, topicID int) string {
	return fmt.Sprintf("channel:%d:%d:topic:%d", channelID, accessHash, topicID)
}

func (c *Connector) fetchForumTopics(ctx context.Context, cli *telegram.Client, peer *tg.InputPeerChannel, ch *tg.Channel) ([]*tg.ForumTopic, error) {
	isAdmin := ch.Creator || ch.AdminRights != (tg.ChatAdminRights{})
	var all []*tg.ForumTopic
	seen := make(map[int]struct{})
	offsetDate, offsetID, offsetTopic := 0, 0, 0

	for page := 0; page < 5; page++ {
		resp, err := cli.API().MessagesGetForumTopics(ctx, &tg.MessagesGetForumTopicsRequest{
			Peer:        peer,
			OffsetDate:  offsetDate,
			OffsetID:    offsetID,
			OffsetTopic: offsetTopic,
			Limit:       100,
		})
		if err != nil {
			if len(all) > 0 {
				return all, nil
			}
			return nil, err
		}
		if len(resp.Topics) == 0 {
			break
		}

		var lastTopic *tg.ForumTopic
		addedInPage := 0
		for _, tc := range resp.Topics {
			ft, ok := tc.(*tg.ForumTopic)
			if !ok {
				continue
			}
			lastTopic = ft
			if _, dup := seen[ft.ID]; dup {
				continue
			}
			seen[ft.ID] = struct{}{}
			if ft.Hidden {
				continue
			}
			if ft.Closed && !isAdmin {
				continue
			}
			all = append(all, ft)
			addedInPage++
		}

		if len(resp.Topics) < 100 || lastTopic == nil || addedInPage == 0 {
			break
		}
		offsetDate = lastTopic.Date
		offsetID = lastTopic.TopMessage
		offsetTopic = lastTopic.ID
	}

	return all, nil
}

// UploadMedia uploads files ONCE to Telegram servers (via Saved Messages / uploadMedia)
// and caches InputMediaPhoto / InputMediaDocument so SendPost reuses server-side file references.
func (c *Connector) UploadMedia(ctx context.Context, filePaths []string) ([]protocol.UploadedMedia, error) {
	c.mu.RLock()
	cli := c.client
	connected := c.status == "CONNECTED"
	c.mu.RUnlock()
	if cli == nil || !connected {
		return nil, fmt.Errorf("Telegram не подключён")
	}

	u := uploader.NewUploader(cli.API())
	out := make([]protocol.UploadedMedia, 0, len(filePaths))

	for _, path := range filePaths {
		inputFile, err := u.FromPath(ctx, path)
		if err != nil {
			return nil, fmt.Errorf("telegram upload %s: %w", filepath.Base(path), err)
		}

		ext := strings.ToLower(filepath.Ext(path))
		mimeType := mime.TypeByExtension(ext)
		if mimeType == "" {
			mimeType = "application/octet-stream"
		}
		isVideo := strings.HasPrefix(mimeType, "video/") || ext == ".mp4" || ext == ".mov" || ext == ".mkv"
		isImage := strings.HasPrefix(mimeType, "image/") || ext == ".jpg" || ext == ".jpeg" || ext == ".png" || ext == ".webp"

		var uploadedReq tg.InputMediaClass
		if isImage {
			uploadedReq = &tg.InputMediaUploadedPhoto{File: inputFile}
		} else {
			attrs := []tg.DocumentAttributeClass{
				&tg.DocumentAttributeFilename{FileName: filepath.Base(path)},
			}
			if isVideo {
				attrs = append(attrs, &tg.DocumentAttributeVideo{SupportsStreaming: true})
			}
			uploadedReq = &tg.InputMediaUploadedDocument{
				File:       inputFile,
				MimeType:   mimeType,
				Attributes: attrs,
			}
		}

		// Upload media once via messages.uploadMedia so Telegram returns a reusable server-side InputPhoto/InputDocument
		msgMedia, err := cli.API().MessagesUploadMedia(ctx, &tg.MessagesUploadMediaRequest{
			Peer:  &tg.InputPeerSelf{},
			Media: uploadedReq,
		})
		if err != nil {
			return nil, fmt.Errorf("telegram messages.uploadMedia %s: %w", filepath.Base(path), err)
		}

		reusable, inputPhoto, inputDoc, err := toReusableInputMedia(msgMedia)
		if err != nil {
			return nil, err
		}

		handle := uuid.NewString()
		c.mu.Lock()
		c.uploads[handle] = cachedMedia{
			inputMedia: reusable,
			inputPhoto: inputPhoto,
			inputDoc:   inputDoc,
			isVideo:    isVideo,
			mimeType:   mimeType,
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

func toReusableInputMedia(m tg.MessageMediaClass) (tg.InputMediaClass, *tg.InputPhoto, *tg.InputDocument, error) {
	switch media := m.(type) {
	case *tg.MessageMediaPhoto:
		photo, ok := media.Photo.AsNotEmpty()
		if !ok {
			return nil, nil, nil, fmt.Errorf("empty photo returned by Telegram")
		}
		ip := &tg.InputPhoto{
			ID:            photo.ID,
			AccessHash:    photo.AccessHash,
			FileReference: photo.FileReference,
		}
		return &tg.InputMediaPhoto{ID: ip}, ip, nil, nil
	case *tg.MessageMediaDocument:
		doc, ok := media.Document.AsNotEmpty()
		if !ok {
			return nil, nil, nil, fmt.Errorf("empty document returned by Telegram")
		}
		id := &tg.InputDocument{
			ID:            doc.ID,
			AccessHash:    doc.AccessHash,
			FileReference: doc.FileReference,
		}
		return &tg.InputMediaDocument{ID: id}, nil, id, nil
	default:
		return nil, nil, nil, fmt.Errorf("unsupported Telegram uploaded media type: %T", m)
	}
}

func parsePeerAndTopic(chatID string) (tg.InputPeerClass, int, bool) {
	parts := strings.Split(chatID, ":")
	switch {
	case len(parts) == 3 && parts[0] == "user":
		id, err1 := strconv.ParseInt(parts[1], 10, 64)
		hash, err2 := strconv.ParseInt(parts[2], 10, 64)
		if err1 == nil && err2 == nil {
			return &tg.InputPeerUser{UserID: id, AccessHash: hash}, 0, true
		}
	case len(parts) == 2 && parts[0] == "chat":
		id, err := strconv.ParseInt(parts[1], 10, 64)
		if err == nil {
			return &tg.InputPeerChat{ChatID: id}, 0, true
		}
	case len(parts) == 3 && parts[0] == "channel":
		id, err1 := strconv.ParseInt(parts[1], 10, 64)
		hash, err2 := strconv.ParseInt(parts[2], 10, 64)
		if err1 == nil && err2 == nil {
			return &tg.InputPeerChannel{ChannelID: id, AccessHash: hash}, 0, true
		}
	case len(parts) == 5 && parts[0] == "channel" && parts[3] == "topic":
		id, err1 := strconv.ParseInt(parts[1], 10, 64)
		hash, err2 := strconv.ParseInt(parts[2], 10, 64)
		topicID, err3 := strconv.Atoi(parts[4])
		if err1 == nil && err2 == nil && err3 == nil && topicID > 0 {
			return &tg.InputPeerChannel{ChannelID: id, AccessHash: hash}, topicID, true
		}
	}
	return nil, 0, false
}

func (c *Connector) resolvePeerAndTopic(chatID string) (tg.InputPeerClass, int, error) {
	parsedPeer, topicID, parsedOK := parsePeerAndTopic(chatID)

	c.mu.RLock()
	cachedPeer, hasCached := c.peers[chatID]
	c.mu.RUnlock()
	if hasCached {
		return cachedPeer, topicID, nil
	}
	if parsedOK {
		return parsedPeer, topicID, nil
	}
	return nil, 0, fmt.Errorf("неизвестный Telegram chat_id: %s (сначала загрузите список чатов)", chatID)
}

func (c *Connector) SendPost(ctx context.Context, chatID, htmlText string, media []protocol.UploadedMedia) error {
	c.mu.RLock()
	cli := c.client
	connected := c.status == "CONNECTED"
	c.mu.RUnlock()
	if cli == nil || !connected {
		return fmt.Errorf("Telegram не подключён")
	}

	peer, topicID, err := c.resolvePeerAndTopic(chatID)
	if err != nil {
		return err
	}

	reqBuilder := message.NewSender(cli.API()).To(peer)
	sender := &reqBuilder.Builder
	// Topic ID 1 is the "General" topic; Telegram MTProto expects ReplyToMsgID only for non-General topics.
	if topicID > 1 {
		sender = reqBuilder.Reply(topicID)
	}
	hasText := strings.TrimSpace(htmlText) != ""
	var styled message.StyledTextOption
	if hasText {
		styled = html.String(nil, htmlText)
	}

	if len(media) == 0 {
		if !hasText {
			return nil
		}
		_, err := sender.StyledText(ctx, styled)
		return err
	}

	// Telegram limits albums (SendMultiMedia) to 10 items max; chunk larger blocks in order.
	const maxAlbumSize = 10
	for start := 0; start < len(media); start += maxAlbumSize {
		end := start + maxAlbumSize
		if end > len(media) {
			end = len(media)
		}
		chunk := media[start:end]

		if len(chunk) == 1 {
			c.mu.RLock()
			entry, ok := c.uploads[chunk[0].Handle]
			c.mu.RUnlock()
			if !ok {
				return fmt.Errorf("uploaded Telegram media handle not found: %s", chunk[0].Handle)
			}
			var opt message.MediaOption
			if start == 0 && hasText {
				opt = message.Media(entry.inputMedia, styled)
			} else {
				opt = message.Media(entry.inputMedia)
			}
			if _, err := sender.Media(ctx, opt); err != nil {
				return err
			}
		} else {
			items := make([]message.MultiMediaOption, 0, len(chunk))
			for idx, m := range chunk {
				c.mu.RLock()
				entry, ok := c.uploads[m.Handle]
				c.mu.RUnlock()
				if !ok {
					return fmt.Errorf("uploaded Telegram media handle not found: %s", m.Handle)
				}
				var caption []message.StyledTextOption
				if start == 0 && idx == 0 && hasText {
					caption = []message.StyledTextOption{styled}
				}
				if entry.inputPhoto != nil {
					items = append(items, message.Photo(entry.inputPhoto, caption...))
				} else if entry.inputDoc != nil {
					items = append(items, message.Document(entry.inputDoc, caption...))
				}
			}
			if len(items) == 1 {
				// Fallback if any entry wasn't photo/doc
				if _, err := sender.Album(ctx, items[0]); err != nil {
					return err
				}
			} else if len(items) > 1 {
				if _, err := sender.Album(ctx, items[0], items[1:]...); err != nil {
					return err
				}
			}
		}

		if end < len(media) {
			select {
			case <-ctx.Done():
				return ctx.Err()
			case <-time.After(300 * time.Millisecond):
			}
		}
	}
	return nil
}
