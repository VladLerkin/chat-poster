# 📨 Chat Poster

> Personal cross-platform multi-messenger broadcaster (Telegram, WhatsApp, MAX) built with Kotlin Multiplatform, Compose Multiplatform, and a pure-Go protocol engine

[![Kotlin](https://img.shields.io/badge/Kotlin-2.1.20-blue.svg?logo=kotlin)](https://kotlinlang.org)
[![Compose Multiplatform](https://img.shields.io/badge/Compose%20Multiplatform-1.7.3-brightgreen)](https://www.jetbrains.com/lp/compose-multiplatform/)
[![Go](https://img.shields.io/badge/Go-1.26+-00ADD8.svg?logo=go)](https://go.dev)
[![Gradle](https://img.shields.io/badge/Gradle-8.11.1-02303A.svg?logo=gradle)](https://gradle.org)

## ✨ Features

- 📤 **One-Click Multi-Messenger Broadcast** — Write a post once (text + multiple photos & videos) and send it to personal chats and groups across **Telegram**, **WhatsApp**, and **MAX** from your personal accounts.
- 👥 **Custom Audience Groups & Preference Profiles** — Organize contacts into overlapping groups ("Family", "Friends", etc.) and assign 1–2 preferred delivery channels per person (e.g., `MAX + WhatsApp`, `Telegram + WhatsApp`) with automatic deduplication.
- ⚡ **Upload Once, Send to All** — Photos and videos are uploaded **once per messenger** and reused by server reference (`InputPhoto`/`InputDocument` in Telegram, `UploadResponse` in WhatsApp, `photoToken`/`fileId` in MAX).
- 📝 **Automatic Markdown Conversion** — Write in standard Markdown with live per-platform preview (Telegram HTML, WhatsApp formatting + expanded links, MAX Markdown).
- 🔍 **Passive Contact Discovery (Zero Invites)** — Import existing dialogs/groups from Telegram, WhatsApp, and MAX, import Android address book (`ContactsContract`), silently verify WhatsApp numbers (`IsOnWhatsApp`), and skip non-`+7` numbers for MAX automatically.
- 🔒 **100% Local & Serverless** — All sessions and SQLite data stay on your device (`~/.chat-poster/` on Desktop, app private storage on Android).

## 📦 Download

<div align="center">

### [⬇️ Download Latest Release](https://github.com/VladLerkin/chat-poster/releases)

**[📄 View Release Notes (Changelog)](https://github.com/VladLerkin/chat-poster/blob/main/RELEASE_NOTES.md)**

</div>

**Supported platforms:**
- 🖥️ **macOS** — `.dmg` installer (with bundled Go engine)
- 🐧 **Linux** — `.deb` package
- 🪟 **Windows** — `.msi` installer
- 📱 **Android** — `.apk` for Android 8.0+ (`arm64-v8a` & `x86_64`)

## 🚀 Quick Start

### Prerequisites
- **JDK 21** (Temurin / OpenJDK)
- **Go 1.26+** (`brew install go`)
- **Android SDK** (only needed for Android builds)

### Run on macOS / Desktop
```bash
./gradlew :composeApp:buildGoDesktopBridge :composeApp:run
```

### Build & Install on Android
```bash
./gradlew :composeApp:installDebug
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
| Kotlin | 2.1.20 |
| Compose Multiplatform | 1.7.3 |
| SQLDelight | 2.0.2 |
| Gradle | 8.11.1 |
| Android Gradle Plugin | 8.7.3 |
| JDK | 21 |
| Go | 1.26+ |
| `whatsmeow` (WhatsApp) | latest (Multi-Device) |
| `gotd/td` (Telegram) | 0.179.0 |
| `modernc.org/sqlite` | 1.64.0 (pure Go, zero CGO) |

## 🐛 Troubleshooting

<details>
<summary><b>Gradle fails with JDK 25</b></summary>

Point `JAVA_HOME` to JDK 21:
```bash
JAVA_HOME=/Users/<you>/.sdkman/candidates/java/21.0.9-tem ./gradlew :composeApp:run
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

---

<p align="center">Built with Kotlin Multiplatform &amp; Go</p>
