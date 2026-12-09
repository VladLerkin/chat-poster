# Release Notes

## v1.0.0 (December 2026)

- Initial release of **Chat Poster** for macOS, Linux, Windows, and Android.
- Personal account connectors in Go (`messenger-core`):
  - **WhatsApp** (`whatsmeow`) with QR login, chat import, silent phone verification, and single-upload media reuse.
  - **Telegram** (`gotd/td` MTProto) with `api_id`/`api_hash` login, dialog import, HTML Markdown formatting, and media albums.
  - **MAX (VK MAX)** (`wss://api.oneme.ru/websocket` binary MessagePack + LZ4) with QR login, chat import, `+7` filter rule, and media uploads.
- 4-tab Compose Multiplatform UI: **Пост**, **Группы**, **Контакты**, **Подключения**.
- Local SQLite storage (SQLDelight) with UUIDs & timestamps ready for Google Drive sync.
- Android support with pure-Go static bridge, system Contacts import, and Photo/Video picker.
