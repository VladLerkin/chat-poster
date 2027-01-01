package protocol

import "encoding/json"

type Platform string

const (
	PlatformTelegram Platform = "TELEGRAM"
	PlatformWhatsApp Platform = "WHATSAPP"
	PlatformMax      Platform = "MAX"
)

type Request struct {
	ID      string          `json:"id"`
	Method  string          `json:"method"`
	Payload json.RawMessage `json:"payload,omitempty"`
}

type Response struct {
	ID    string          `json:"id"`
	OK    bool            `json:"ok"`
	Data  json.RawMessage `json:"data,omitempty"`
	Error string          `json:"error,omitempty"`
}

type StatusData struct {
	EngineVersion       string              `json:"engine_version"`
	Platforms           map[Platform]string `json:"platforms"`
	WhatsAppQR          string              `json:"whatsapp_qr_png_base64,omitempty"`
	WhatsAppPairingCode string              `json:"whatsapp_pairing_code,omitempty"`
	WhatsAppUser        string              `json:"whatsapp_user,omitempty"`
	TelegramUser        string              `json:"telegram_user,omitempty"`
	MaxQR               string              `json:"max_qr_png_base64,omitempty"`
	MaxQRLink           string              `json:"max_qr_link,omitempty"`
	MaxUser             string              `json:"max_user,omitempty"`
}

type WhatsAppPairPayload struct {
	Phone string `json:"phone"`
}

type MaxLoginPayload struct {
	Phone string `json:"phone"`
}

type MaxCodePayload struct {
	Code string `json:"code"`
}

type TelegramLoginPayload struct {
	APIID   int    `json:"api_id"`
	APIHash string `json:"api_hash"`
	Phone   string `json:"phone"`
}

type TelegramCodePayload struct {
	Code     string `json:"code"`
	Password string `json:"password,omitempty"`
}

type PlatformPayload struct {
	Platform Platform `json:"platform"`
}

type ConnectionTestResult struct {
	Platform  Platform `json:"platform"`
	OK        bool     `json:"ok"`
	LatencyMs int64    `json:"latency_ms"`
	User      string   `json:"user,omitempty"`
	Details   string   `json:"details,omitempty"`
	Error     string   `json:"error,omitempty"`
}

type RemoteChat struct {
	Platform      Platform `json:"platform"`
	ChatID        string   `json:"chat_id"`
	Name          string   `json:"name"`
	PhoneE164     string   `json:"phone_e164,omitempty"`
	DisplayHandle string   `json:"display_handle,omitempty"`
	IsGroup       bool     `json:"is_group"`
}

type CheckPhonesPayload struct {
	Platform Platform `json:"platform"`
	Phones   []string `json:"phones"`
}

type PhoneCheckResult struct {
	Phone     string `json:"phone"`
	Available bool   `json:"available"`
	ChatID    string `json:"chat_id,omitempty"`
	Reason    string `json:"reason,omitempty"`
}

type MediaMeta struct {
	ThumbnailJPEGBase64 string `json:"thumbnail_jpeg_base64,omitempty"`
	Width               uint32 `json:"width,omitempty"`
	Height              uint32 `json:"height,omitempty"`
	DurationSeconds     uint32 `json:"duration_seconds,omitempty"`
}

type UploadMediaPayload struct {
	Platform  Platform             `json:"platform"`
	FilePaths []string             `json:"file_paths"`
	Meta      map[string]MediaMeta `json:"meta,omitempty"`
}

type UploadedMedia struct {
	LocalPath string `json:"local_path"`
	Handle    string `json:"handle"`
	MimeType  string `json:"mime_type"`
	IsVideo   bool   `json:"is_video"`
}

type SendPostPayload struct {
	Platform      Platform        `json:"platform"`
	ChatID        string          `json:"chat_id"`
	FormattedText string          `json:"formatted_text"`
	Media         []UploadedMedia `json:"media,omitempty"`
}
