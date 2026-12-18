# 📨 Chat Poster

> Personal cross-platform multi-messenger broadcaster (Telegram, WhatsApp, MAX) built with Kotlin Multiplatform, Compose Multiplatform, and a pure-Go protocol engine

[![Website](https://img.shields.io/badge/Website-vladlerkin.github.io-2563EB.svg?logo=githubpages&logoColor=white)](https://vladlerkin.github.io/chat-poster/)
[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg)](LICENSE)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.5.0-blue.svg?logo=kotlin)](https://kotlinlang.org)
[![Compose Multiplatform](https://img.shields.io/badge/Compose%20Multiplatform-1.12.2-brightgreen)](https://www.jetbrains.com/lp/compose-multiplatform/)
[![Go](https://img.shields.io/badge/Go-1.26+-00ADD8.svg?logo=go)](https://go.dev)
[![Gradle](https://img.shields.io/badge/Gradle-9.8.1-02303A.svg?logo=gradle)](https://gradle.org)
[![Support the Project](https://img.shields.io/badge/Support%20the%20Project-DonationAlerts-F57507.svg)](https://www.donationalerts.com/r/vladlerkin)

## ✨ Features

- 📤 **One-Click Multi-Messenger Broadcast** — Write a post once (text + multiple photos & videos) and send it to personal chats and groups across **Telegram**, **WhatsApp**, and **MAX** from your personal accounts.
- 👥 **Custom Audience Groups & Preference Profiles** — Organize contacts into overlapping groups ("Family", "Friends", etc.) and assign 1–2 preferred delivery channels per person (e.g., `MAX + WhatsApp`, `Telegram + WhatsApp`) with automatic deduplication.
- ⚡ **Upload Once, Send to All** — Photos and videos are uploaded **once per messenger** and reused by server reference (`InputPhoto`/`InputDocument` in Telegram, `UploadResponse` in WhatsApp, `photoToken`/`fileId` in MAX).
- 📝 **Markdown, Quick Emoji Picker & Media Previews** — Write in Markdown with cursor-aware formatting, quick emoji picker, live per-platform preview, photo/video thumbnails, Android Photo Picker, and direct **Share from Gallery** into Chat Poster.
- 🔍 **Passive Contact Discovery (Zero Invites)** — Import existing dialogs/groups from Telegram, WhatsApp, and MAX, import Android address book (`ContactsContract`), silently verify WhatsApp numbers (`IsOnWhatsApp`), and skip non-`+7` numbers for MAX automatically.
- ☁️ **Local-First Sync & Privacy** — Sync contacts, groups, and preferences between Mac and Android via `sync_data.json` (e.g. Google Drive) using Last-Write-Wins merge, while keeping all messenger sessions strictly local on each device.

## 📦 Download

<div align="center">

### [⬇️ Download Latest Release](https://github.com/VladLerkin/chat-poster/releases)

**[🌐 Official Website](https://vladlerkin.github.io/chat-poster/)** • **[📄 View Release Notes (Changelog)](https://github.com/VladLerkin/chat-poster/blob/main/RELEASE_NOTES.md)**

</div>

**Supported platforms:**
- 🖥️ **macOS** — `.dmg` installer (with bundled Go engine)
- 🐧 **Linux** — `.deb` package
- 🪟 **Windows** — `.msi` installer
- 📱 **Android** — `.apk` for Android 8.0+ (`arm64-v8a` & `x86_64`)

## 👤 Quick Start (For Users)

### 1. Install the App
Download the installer for your platform from [GitHub Releases](https://github.com/VladLerkin/chat-poster/releases) and open **Chat Poster**.

### 2. Connect Your Messengers (*Connections / Подключения* tab)
Each device links independently as its own personal session:

- **Telegram:** Get your personal `api_id` and `api_hash` at [my.telegram.org](https://my.telegram.org), enter your phone number, and confirm with the login code (and 2FA password if enabled).
- **WhatsApp:**
  - *On Desktop:* Click **Show QR Code** and scan it from your phone (*WhatsApp → Linked Devices → Link a Device*).
  - *On Android (single phone):* Enter your phone number (`+7...`), tap **Pairing Code (no QR)** (`Код привязки (без QR)`), and enter the 8-character code in *WhatsApp → Linked Devices → Link with phone number instead*. (Or use the **Share QR Code** trick below.)
- **MAX (VK MAX):** MAX blocks direct SMS login (`opcode 17`) with an anti-bot check, so authorization uses QR code:
  - *On Desktop:* Click **Connect MAX by QR** and scan it from your phone (*MAX → Settings → Devices → Link Device*).
  - *On Android (single phone — Second-Screen QR Trick):*
    1. Tap **Connect MAX by QR** (`Подключить MAX по QR-коду`).
    2. Tap **Share QR Code** (`Поделиться QR-кодом`) and send the QR image to **Telegram Saved Messages** (or any second device/computer).
    3. Open the image on your Mac / second screen.
    4. Open **MAX** on your phone → **Settings → Devices → Link Device** and scan the QR code from the second screen.
    5. Return to **Chat Poster** — the built-in foreground keep-alive service keeps the session active while you switch apps, and MAX switches to `CONNECTED` automatically.

### 3. Organize Contacts & Groups
- Go to **Contacts** (`Контакты`) to import existing chats/groups from your connected messengers (and your phone's address book on Android).
- Create overlapping audience groups in **Groups** (`Группы`) and choose 1–2 preferred delivery channels per contact.

### 4. Compose & Send
- Write your post in the **Post** (`Пост`) tab using Markdown, quick emojis, and the media picker — or on Android, select multiple photos/videos right in your **Gallery**, tap **Share**, and choose **Chat Poster** to attach them directly.
- Pick one or more groups, review the delivery plan, and send!

### 5. Sync Contacts & Groups Between Desktop & Android (Optional)
- At the bottom of the **Connections** (`Подключения`) tab, find **Database Sync (`sync_data.json`)**.
- On **macOS**, Google Drive for Desktop (`~/Library/CloudStorage/GoogleDrive-*/My Drive/ChatPoster/sync_data.json`) is detected automatically.
- On **Android**, tap **Select `sync_data.json`** and pick the same file from Google Drive.
- Tap **Sync Now** (`Синхронизировать сейчас`) on either device to merge contacts, groups, and preferences. Messenger sessions are never uploaded and remain strictly local.

## 💻 Building from Source (For Developers)

### Prerequisites
- **JDK 25** (Temurin / OpenJDK)
- **Go 1.26+** (`brew install go`)
- **Android SDK** (only needed for Android builds)

### Run on macOS / Desktop
```bash
./gradlew :composeApp:buildGoDesktopBridge :composeApp:run
```

### Build & Install on Android
```bash
./gradlew :androidApp:installDebug
```
*(Gradle automatically cross-compiles the pure-Go `libmessenger_bridge.so` for `arm64-v8a` and `x86_64` — no Android NDK required.)*

### Run Tests
```bash
./gradlew :composeApp:desktopTest
cd messenger-core && go vet ./... && go test ./...
```

## 🏗️ Architecture

```text
chat-poster/
├── composeApp/                     # Kotlin Multiplatform (Compose + SQLDelight)
│   └── src/
│       ├── commonMain/             # Shared UI (4 tabs), SQLite schema, Markdown, SendQueueRunner
│       ├── desktopMain/            # macOS/Linux/Windows entry point & DesktopGoBridge
│       └── androidMain/            # Android MainActivity, AndroidGoBridge, ContactsContract, Photo Picker
├── messenger-core/                 # Pure-Go messenger engine (CGO_ENABLED=0)
│   ├── cmd/desktop-bridge/         # JSON-RPC stdin/stdout bridge (Desktop + Android static ELF)
│   └── internal/
│       ├── telegram/               # gotd/td (MTProto)
│       ├── whatsapp/               # whatsmeow (Multi-Device) + modernc.org/sqlite
│       └── max/                    # web.max.ru binary MessagePack+LZ4 WebSocket & QR auth
├── docs/
│   ├── ARCHITECTURE_DECISIONS.md   # Architecture Decision Records (ADRs)
│   └── TECHNICAL_OVERVIEW.md       # Protocol, DB schema, CI/CD & signing overview
└── gradle/
    └── libs.versions.toml          # Centralized Version Catalog (app-version, Kotlin, Compose, SQLDelight)
```

> 📐 **Architecture & Design Docs:** [Architecture Decisions (ADRs)](docs/ARCHITECTURE_DECISIONS.md) • [Technical Overview](docs/TECHNICAL_OVERVIEW.md)

## 🛠️ Tech Stack & Dependencies

| Component | Version |
|-----------|---------|
| Kotlin | 2.5.0 |
| Compose Multiplatform | 1.12.2 |
| SQLDelight | 2.4.1 |
| Gradle | 9.8.1 |
| Android Gradle Plugin | 9.5.3 |
| JDK | 25 |
| Android Target SDK | 37 |
| Go | 1.26+ |
| `whatsmeow` (WhatsApp) | latest (Multi-Device) |
| `gotd/td` (Telegram) | 0.180.0 |
| `modernc.org/sqlite` | 1.64.0 (pure Go, zero CGO) |

## 🐛 Troubleshooting

<details>
<summary><b>JDK Version Issues</b></summary>

Ensure you're using JDK 25:
```bash
export JAVA_HOME=$(/usr/libexec/java_home -v 25)
```
</details>

<details>
<summary><b>Android SDK Not Found</b></summary>

Create `local.properties` in the project root (gitignored):
```properties
sdk.dir=/Users/<you>/Library/Android/sdk
```
</details>

<details>
<summary><b>Local Sessions & Privacy</b></summary>

Messenger sessions (`whatsapp.db`, `telegram.session`, `telegram_config.json`, `max_session.json`) and the SQLite database (`chat_poster.db`) are stored outside the repository in `~/.chat-poster/` on Desktop and app-private `filesDir` on Android.
</details>

## ❤️ Support the Project

**Chat Poster** is a free, open-source project built and maintained to simplify personal multi-messenger broadcasting.

If you find this project useful and would like to support its ongoing development, you can make a donation via DonationAlerts:

[![Support via DonationAlerts](https://img.shields.io/badge/Support%20via%20DonationAlerts-F57507?style=for-the-badge)](https://www.donationalerts.com/r/vladlerkin)

👉 [https://www.donationalerts.com/r/vladlerkin](https://www.donationalerts.com/r/vladlerkin)

Thank you for supporting open-source! 🙏

## 📄 License

This project is licensed under the **GNU General Public License v3.0 (GPL-3.0)** — see the [LICENSE](LICENSE) file for details.

---

<p align="center">Built with Kotlin Multiplatform &amp; Go</p>
