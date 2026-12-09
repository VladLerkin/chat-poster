# Architecture Decision Records (ADRs)

This document captures the key architectural and design decisions made while building **Chat Poster**, along with the rationale and trade-offs behind each choice.

---

## ADR-001: Personal Account Protocol Clients over Bot API or UI Automation

- **Context:** The primary use case is broadcasting identical personal posts (text + photos/videos) to ~20 personal 1:1 chats and existing group chats across Telegram, WhatsApp, and MAX.
- **Decision:** Connect as a linked personal device using client protocols (**MTProto** for Telegram, **Multi-Device Noise/Protobuf** for WhatsApp, **WebSocket** for MAX).
- **Alternatives Considered:**
  - *Official Bot APIs:* Rejected because bots cannot initiate 1:1 conversations with arbitrary contacts and cannot post in existing private groups without being added as members.
  - *UI Automation ("clicking" via Accessibility/AppleScript):* Rejected as primary transport because it hijacks the screen, breaks on messenger UI updates, and requires completely separate implementations for macOS and Android.
- **Consequences:** Works silently in the background across platforms and allows importing existing chats/groups. Requires polite anti-ban pacing (2–4s random delays) and periodic library updates when unofficial protocols evolve.

---

## ADR-002: Hybrid Stack — Kotlin Multiplatform (Compose) UI + Pure-Go Messenger Engine

- **Context:** The app must run natively as a personal local application (no backend server) on **macOS** and **Android** (with easy expansion to Windows, Linux, and iOS).
- **Decision:** Use **Compose Multiplatform (Kotlin)** for UI, local SQLite (SQLDelight), and business logic, paired with a single **Go** engine (`messenger-core`) compiled with `CGO_ENABLED=0`.
- **Rationale:**
  - `whatsmeow` (WhatsApp) and `gotd/td` (Telegram) are mature, battle-tested Go libraries. There is no equivalent pure-Kotlin WhatsApp Multi-Device library that works reliably on Android ART.
  - Using `modernc.org/sqlite` (pure Go) eliminates all CGO cross-compilation friction.
  - Compose Multiplatform gives native Android API access (`ContactsContract`, `ActivityResultContracts`) and fast JVM Desktop packaging (`.dmg`, `.msi`, `.deb`).

---

## ADR-003: Pure-Go Static ELF Bridge in Android `jniLibs` instead of `gomobile` + NDK

- **Context:** Integrating Go into Android traditionally uses `gomobile bind`, which requires Android NDK (`CGO_ENABLED=1`) both locally and in CI.
- **Decision:** Cross-compile `cmd/desktop-bridge` with `CGO_ENABLED=0 GOOS=linux GOARCH=arm64/amd64` into `composeApp/src/androidMain/jniLibs/{arm64-v8a,x86_64}/libmessenger_bridge.so`, enable `jniLibs.useLegacyPackaging = true`, and communicate over `stdin/stdout` JSON lines (identical to Desktop).
- **Rationale:**
  - Zero Android NDK installation or CGO toolchain maintenance locally or on GitHub Actions.
  - Android extracts `lib*.so` from `jniLibs` into `nativeLibraryDir` with execute permission (`+x`), complying with Android 10–16 W^X security restrictions.
  - Desktop and Android share the exact same JSON-RPC protocol and Go entrypoint.

---

## ADR-004: Upload Once, Send N Times (Media Reference Reuse)

- **Context:** Broadcasting videos and multiple photos to 20 chats by re-uploading per recipient wastes bandwidth and slows down sending.
- **Decision:** `SendQueueRunner` groups targets by platform and calls `uploadMedia(platform, filePaths)` **once per involved platform**, caching opaque handles in `messenger-core` and passing them to `sendPost`:
  - **WhatsApp:** `client.Upload()` returns `UploadResponse` (`URL`, `DirectPath`, `MediaKey`, hashes) reused across all E2EE protobuf messages in the batch.
  - **Telegram:** `messages.uploadMedia` returns server-side `InputPhoto` / `InputDocument` references sent as normal (non-forwarded) messages or albums (`SendMultiMedia`).
  - **MAX:** Two-step upload (`opcode 80` for photos → `photoToken`, `opcode 87` for files/videos → `fileId`) attached to each `opcode 64` send.

---

## ADR-005: Contact Model, Preference Profiles, Deduplication, and `+7` MAX Rule

- **Context:** Users maintain 500+ contacts across multiple messengers, belong to overlapping audience groups, and rarely want to receive the same post in all 3 messengers at once.
- **Decision:**
  - Separate **available channels** (`is_available`) from **enabled delivery channels** (`is_enabled`), with reusable 1–2 channel **Preference Profiles** (`Только Telegram`, `MAX + WhatsApp`, `Telegram + WhatsApp`, etc.).
  - Deduplicate recipients in `DeliveryPlanner` when multiple overlapping audience groups are selected.
  - Never send platform invitations during contact checks.
  - Enforce the **`+7` rule for MAX**: non-`+7` phone numbers are skipped automatically during MAX lookup; `+7` numbers are never assumed to have MAX and are checked passively with rate-limit protection (`errors.too-many-get-tam-contacts`).

---

## ADR-006: MAX WebSocket Binary MessagePack (`ver=10`) + LZ4 + QR Auth

- **Context:** Modern `web.max.ru` (`26.12.3+`) connects to `wss://api.oneme.ru/websocket` using a binary framing protocol rather than legacy JSON text frames, and gates plain SMS auth (`opcode 17`) behind anti-bot checks.
- **Decision:**
  - Implemented a zero-dependency Go binary codec (`messenger-core/internal/max/codec.go`) supporting 10-byte headers (`ver=10`), MessagePack encoding/decoding, LZ4 block decompression, and MAX's custom `ext type 1` nested `int64` ID encoding.
  - Implemented QR-code authentication (`opcode 288` get QR, `opcode 289` poll status, `opcode 291` confirm login) plus session sync (`opcode 19`) and batch contact resolution (`opcode 32`).

---

## ADR-007: Local SQLite + Planned Google Drive JSON Merge (No Synced Sessions)

- **Context:** The app needs Mac ↔ Android synchronization without hosting a custom server.
- **Decision:**
  - Every table in `ChatPoster.sq` includes `id (UUID)`, `updated_at`, and `deleted_at` (soft delete) to support deterministic Last-Write-Wins JSON merge via Google Drive (`sync_data.json`, Stage 5).
  - **Messenger sessions are strictly excluded from sync:** Mac and Android connect as independent linked devices to prevent WhatsApp/Telegram/MAX cryptographic key conflicts.
