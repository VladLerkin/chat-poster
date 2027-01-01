package engine

import (
	"context"
	"encoding/json"
	"fmt"
	"time"

	"github.com/vlad/chat-poster/messenger-core/internal/max"
	"github.com/vlad/chat-poster/messenger-core/internal/protocol"
	"github.com/vlad/chat-poster/messenger-core/internal/telegram"
	"github.com/vlad/chat-poster/messenger-core/internal/whatsapp"
)

type Engine struct {
	dataDir string
	wa      *whatsapp.Connector
	tg      *telegram.Connector
	mx      *max.Connector
}

func New(dataDir string) *Engine {
	return &Engine{
		dataDir: dataDir,
		wa:      whatsapp.New(dataDir),
		tg:      telegram.New(dataDir),
		mx:      max.New(dataDir),
	}
}

func (e *Engine) HandleJSON(raw []byte) []byte {
	var req protocol.Request
	if err := json.Unmarshal(raw, &req); err != nil {
		return marshalResp(protocol.Response{
			OK:    false,
			Error: fmt.Sprintf("invalid request json: %v", err),
		})
	}

	resp := e.dispatch(req)
	resp.ID = req.ID
	return marshalResp(resp)
}

func (e *Engine) dispatch(req protocol.Request) protocol.Response {
	timeout := 90 * time.Second
	switch req.Method {
	case "upload_media":
		timeout = 5 * time.Minute
	case "test_connection":
		timeout = 25 * time.Second
	}
	ctx, cancel := context.WithTimeout(context.Background(), timeout)
	defer cancel()

	switch req.Method {
	case "ping":
		return okResp(map[string]string{"status": "pong"})

	case "status":
		waState, waQR, waPairCode, waUser := e.wa.Status()
		tgState, tgUser := e.tg.Status()
		mxState, mxQR, mxQRLink, mxUser := e.mx.Status()
		return okResp(protocol.StatusData{
			EngineVersion: "1.0.33",
			Platforms: map[protocol.Platform]string{
				protocol.PlatformTelegram: tgState,
				protocol.PlatformWhatsApp: waState,
				protocol.PlatformMax:      mxState,
			},
			WhatsAppQR:          waQR,
			WhatsAppPairingCode: waPairCode,
			WhatsAppUser:        waUser,
			TelegramUser:        tgUser,
			MaxQR:               mxQR,
			MaxQRLink:           mxQRLink,
			MaxUser:             mxUser,
		})

	case "wa_start_login":
		qrBase64, err := e.wa.StartLogin(ctx)
		if err != nil {
			return errResp(err)
		}
		return okResp(map[string]string{"qr_png_base64": qrBase64})

	case "wa_pair_phone":
		var payload protocol.WhatsAppPairPayload
		if err := json.Unmarshal(req.Payload, &payload); err != nil {
			return errResp(err)
		}
		code, err := e.wa.PairByPhone(ctx, payload.Phone)
		if err != nil {
			return errResp(err)
		}
		return okResp(map[string]string{"pairing_code": code})

	case "tg_start_login":
		var payload protocol.TelegramLoginPayload
		if err := json.Unmarshal(req.Payload, &payload); err != nil {
			return errResp(err)
		}
		if err := e.tg.StartLogin(ctx, payload.APIID, payload.APIHash, payload.Phone); err != nil {
			return errResp(err)
		}
		return okResp(map[string]string{"status": "code_sent"})

	case "tg_submit_code":
		var payload protocol.TelegramCodePayload
		if err := json.Unmarshal(req.Payload, &payload); err != nil {
			return errResp(err)
		}
		if err := e.tg.SubmitCode(ctx, payload.Code, payload.Password); err != nil {
			return errResp(err)
		}
		return okResp(map[string]string{"status": "connected"})

	case "max_start_qr":
		qrBase64, err := e.mx.StartQRLogin(ctx)
		if err != nil {
			return errResp(err)
		}
		return okResp(map[string]string{"qr_png_base64": qrBase64})

	case "max_start_login":
		var payload protocol.MaxLoginPayload
		if err := json.Unmarshal(req.Payload, &payload); err != nil {
			return errResp(err)
		}
		if err := e.mx.StartLogin(ctx, payload.Phone); err != nil {
			return errResp(err)
		}
		return okResp(map[string]string{"status": "code_sent"})

	case "max_submit_code":
		var payload protocol.MaxCodePayload
		if err := json.Unmarshal(req.Payload, &payload); err != nil {
			return errResp(err)
		}
		if err := e.mx.SubmitCode(ctx, payload.Code); err != nil {
			return errResp(err)
		}
		return okResp(map[string]string{"status": "connected"})

	case "test_connection":
		var payload protocol.PlatformPayload
		if err := json.Unmarshal(req.Payload, &payload); err != nil {
			return errResp(err)
		}
		switch payload.Platform {
		case protocol.PlatformWhatsApp:
			return okResp(e.wa.TestConnection(ctx))
		case protocol.PlatformTelegram:
			return okResp(e.tg.TestConnection(ctx))
		case protocol.PlatformMax:
			return okResp(e.mx.TestConnection(ctx))
		default:
			return errResp(fmt.Errorf("неизвестная платформа: %s", payload.Platform))
		}

	case "logout":
		var payload protocol.PlatformPayload
		if err := json.Unmarshal(req.Payload, &payload); err != nil {
			return errResp(err)
		}
		switch payload.Platform {
		case protocol.PlatformWhatsApp:
			if err := e.wa.Logout(ctx); err != nil {
				return errResp(err)
			}
		case protocol.PlatformTelegram:
			if err := e.tg.Logout(ctx); err != nil {
				return errResp(err)
			}
		case protocol.PlatformMax:
			if err := e.mx.Logout(ctx); err != nil {
				return errResp(err)
			}
		}
		return okResp(map[string]string{"status": "logged_out"})

	case "get_chats":
		var payload protocol.PlatformPayload
		if err := json.Unmarshal(req.Payload, &payload); err != nil {
			return errResp(err)
		}
		switch payload.Platform {
		case protocol.PlatformWhatsApp:
			chats, err := e.wa.GetChats(ctx)
			if err != nil {
				return errResp(err)
			}
			return okResp(chats)
		case protocol.PlatformTelegram:
			chats, err := e.tg.GetChats(ctx)
			if err != nil {
				return errResp(err)
			}
			return okResp(chats)
		case protocol.PlatformMax:
			chats, err := e.mx.GetChats(ctx)
			if err != nil {
				return errResp(err)
			}
			return okResp(chats)
		default:
			return errResp(fmt.Errorf("неизвестная платформа: %s", payload.Platform))
		}

	case "check_phones":
		var payload protocol.CheckPhonesPayload
		if err := json.Unmarshal(req.Payload, &payload); err != nil {
			return errResp(err)
		}
		switch payload.Platform {
		case protocol.PlatformWhatsApp:
			res, err := e.wa.CheckPhones(ctx, payload.Phones)
			if err != nil {
				return errResp(err)
			}
			return okResp(res)
		case protocol.PlatformMax:
			res, err := e.mx.CheckPhones(ctx, payload.Phones)
			if err != nil {
				return errResp(err)
			}
			return okResp(res)
		default:
			return errResp(fmt.Errorf("проверка номеров для %s выполняется через импорт чатов", payload.Platform))
		}

	case "upload_media":
		var payload protocol.UploadMediaPayload
		if err := json.Unmarshal(req.Payload, &payload); err != nil {
			return errResp(err)
		}
		switch payload.Platform {
		case protocol.PlatformWhatsApp:
			uploaded, err := e.wa.UploadMedia(ctx, payload.FilePaths, payload.Meta)
			if err != nil {
				return errResp(err)
			}
			return okResp(uploaded)
		case protocol.PlatformTelegram:
			uploaded, err := e.tg.UploadMedia(ctx, payload.FilePaths)
			if err != nil {
				return errResp(err)
			}
			return okResp(uploaded)
		case protocol.PlatformMax:
			uploaded, err := e.mx.UploadMedia(ctx, payload.FilePaths)
			if err != nil {
				return errResp(err)
			}
			return okResp(uploaded)
		default:
			return errResp(fmt.Errorf("неизвестная платформа: %s", payload.Platform))
		}

	case "send_post":
		var payload protocol.SendPostPayload
		if err := json.Unmarshal(req.Payload, &payload); err != nil {
			return errResp(err)
		}
		switch payload.Platform {
		case protocol.PlatformWhatsApp:
			if err := e.wa.SendPost(ctx, payload.ChatID, payload.FormattedText, payload.Media); err != nil {
				return errResp(err)
			}
			return okResp(map[string]string{"status": "sent"})
		case protocol.PlatformTelegram:
			if err := e.tg.SendPost(ctx, payload.ChatID, payload.FormattedText, payload.Media); err != nil {
				return errResp(err)
			}
			return okResp(map[string]string{"status": "sent"})
		case protocol.PlatformMax:
			if err := e.mx.SendPost(ctx, payload.ChatID, payload.FormattedText, payload.Media); err != nil {
				return errResp(err)
			}
			return okResp(map[string]string{"status": "sent"})
		default:
			return errResp(fmt.Errorf("неизвестная платформа: %s", payload.Platform))
		}

	default:
		return protocol.Response{
			OK:    false,
			Error: fmt.Sprintf("unknown method: %s", req.Method),
		}
	}
}

func okResp(data any) protocol.Response {
	b, err := json.Marshal(data)
	if err != nil {
		return errResp(err)
	}
	return protocol.Response{OK: true, Data: b}
}

func errResp(err error) protocol.Response {
	return protocol.Response{OK: false, Error: err.Error()}
}

func marshalResp(resp protocol.Response) []byte {
	b, _ := json.Marshal(resp)
	return b
}
