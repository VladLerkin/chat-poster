# Release Notes

This document tracks the release history of **Chat Poster**, highlighting new features, protocol updates, UI improvements, and CI/CD changes.

## 1.0.x Versions (December 2026)

**v1.0.1** (2026-12-09) — Current release

* **Major Toolchain Upgrade:** Upgraded to **Gradle 9.8.1**, **JDK 25**, **Kotlin 2.4.21**, **Compose Multiplatform 1.12.2**, **Android Gradle Plugin 9.5.3** (`compileSdk`/`targetSdk` 37), **SQLDelight 2.4.1**, `kotlinx-coroutines 1.11.0`, `kotlinx-serialization 1.13.0`, and `androidx-activity-compose 1.13.0`.
* **AGP 9 Module Split:** Extracted thin `:androidApp` module while `:composeApp` uses `com.android.kotlin.multiplatform.library`; removed Gradle 9.6 and Compose 1.12 deprecation warnings (`PrimaryTabRow`, `tasks.register`).
* **CI/CD:** Updated GitHub Actions (`ci.yml` and `release.yml`) to JDK 25 and `:androidApp` targets.

**v1.0.0** (2026-12-09)

* **Core Multi-Messenger Engine (Go, `CGO_ENABLED=0`):**
  * **WhatsApp (`whatsmeow`):** QR-code linked device login, chat & group import, silent phone verification (`IsOnWhatsApp`, zero invites), and single-upload media reuse (`UploadResponse`).
  * **Telegram (`gotd/td` MTProto):** Personal `api_id`/`api_hash` login with 2FA support, dialog & group import, HTML Markdown conversion, and multi-photo/video albums via `messages.uploadMedia` reuse.
  * **MAX (VK MAX):** Native binary MessagePack (`ver=10`) + LZ4 + `ext type 1` int64 codec over `wss://api.oneme.ru/websocket`, QR-code login (`opcode 288/289/291`), chat sync (`opcode 19/32`), `+7`-filtered passive phone lookup with rate-limit protection, and single-upload media attachments.
* **Compose Multiplatform UI (macOS, Linux, Windows, Android):**
  * Clean 4-tab navigation: **Пост**, **Группы**, **Контакты**, **Подключения**.
  * Custom audience groups, 1–2 channel preference profiles, live search across 500+ contacts, deduplicated delivery planning, confirmation dialog, and anti-ban paced send queue with retry-failed support.
* **Android Support & CI/CD:**
  * Pure-Go static ELF bridge packaged in `jniLibs` (`arm64-v8a` and `x86_64`) without Android NDK.
  * System Contacts import (`ContactsContract`) and multi-photo/video picker.
  * Unified GitHub Actions CI (`ci.yml`) and tagged GitHub Releases (`release.yml`) for Android APK, macOS DMG, Windows MSI, and Linux DEB.
