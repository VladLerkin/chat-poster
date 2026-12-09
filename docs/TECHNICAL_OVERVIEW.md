# Technical Overview

## 1. Module Structure

| Path | Responsibility |
|------|----------------|
| `messenger-core/cmd/desktop-bridge` | JSON-RPC line-delimited stdin/stdout entrypoint used on Desktop and Android |
| `messenger-core/internal/engine` | Request dispatcher, status aggregation, and connector lifecycle |
| `messenger-core/internal/whatsapp` | `whatsmeow` Multi-Device client, pure-Go SQLite store, QR PNG generation, `UploadMedia` cache |
| `messenger-core/internal/telegram` | `gotd/td` MTProto client, `api_id`/`api_hash` + 2FA auth, `MessagesGetDialogs`, `SendMultiMedia` |
| `messenger-core/internal/max` | `wss://api.oneme.ru/websocket` binary MessagePack+LZ4 client, QR auth (`288/289/291`), chat sync (`19/32`) |
| `composeApp/src/commonMain` | Compose UI (4 tabs), SQLDelight schema & repository, `MarkdownConverter`, `DeliveryPlanner`, `SendQueueRunner` |
| `composeApp/src/desktopMain` | macOS/Linux/Windows `Main.kt`, `DesktopGoBridge`, native `FileDialog` media picker |
| `composeApp/src/androidMain` | `MainActivity`, `AndroidGoBridge`, `AndroidContactsImporter`, `OpenMultipleDocuments` media picker |

---

## 2. Kotlin ↔ Go Bridge Protocol

All communication between Kotlin and Go uses newline-delimited JSON over `stdin`/`stdout` (no open network ports):

- **Request:** `{"id":"1","method":"<method>","payload":{...}}`
- **Response:** `{"id":"1","ok":true,"data":{...}}` or `{"id":"1","ok":false,"error":"..."}`

Supported methods:
- `status`, `ping`, `logout`
- `wa_start_login`, `tg_start_login`, `tg_submit_code`, `max_start_qr`, `max_start_login`, `max_submit_code`
- `get_chats`, `check_phones`
- `upload_media`, `send_post`

---

## 3. Local Storage Locations

- **Desktop (macOS/Linux/Windows):**
  - SQLite DB: `~/.chat-poster/chat_poster.db`
  - Messenger sessions: `~/.chat-poster/sessions/` (`whatsapp.db`, `telegram.session`, `telegram_config.json`, `max_session.json`)
- **Android:**
  - SQLite DB: `<app_data>/databases/chat_poster.db`
  - Messenger sessions: `<filesDir>/sessions/`
  - Picked media cache: `<cacheDir>/picked_media/`

---

## 4. CI/CD & Release Pipeline

- **`.github/workflows/ci.yml`** runs on every push/PR to `main` (ignoring `*.md` and `Release v*` commits):
  - `test-go`: `go vet`, `go test`, and `CGO_ENABLED=0` build check.
  - `build-android`: builds `arm64-v8a` & `x86_64` Go bridges + Debug & Release APKs.
  - `build-desktop`: matrix build for `ubuntu-latest` (`.deb`), `macos-latest` (`.dmg`), and `windows-latest` (`.msi`).
- **`.github/workflows/release.yml`** runs when pushing a tag `v*` (e.g., via `.agents/skills/release-app/scripts/release_app.sh`):
  - Builds signed Android Release APK + macOS DMG + Windows MSI + Linux DEB.
  - Publishes all artifacts to **GitHub Releases** automatically.

### Optional GitHub Secrets for Production Android Signing
Add under **Settings → Secrets and variables → Actions**:
- `KEYSTORE_BASE64`
- `RELEASE_STORE_PASSWORD`
- `RELEASE_KEY_ALIAS`
- `RELEASE_KEY_PASSWORD`

Without these secrets, CI falls back to an ephemeral dummy keystore so builds still succeed for testing.
