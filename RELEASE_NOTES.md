# Release Notes

This document tracks the release history of **Chat Poster**, highlighting new features, protocol updates, UI improvements, and CI/CD changes.

## 1.0.x Versions (January 2027)

**v1.0.36** (2027-01-02) — Current release

* **CI & Release Reliability:** Switched GitHub Actions macOS build runners from `macos-15` to `macos-26` in `.github/workflows/ci.yml` and `.github/workflows/release.yml` to avoid `macos-15` hosted runner pool capacity timeouts. Includes the adaptive wide-table rendering from `v1.0.35`.

**v1.0.35** (2027-01-02)

* **Adaptive Wide-Table Rendering (Telegram, WhatsApp, MAX):** Updated `MarkdownConverter.kt` so wide tables (> 36 characters) that would otherwise wrap and break inside messenger `<pre>` / ```` ``` ```` blocks are automatically rendered as clean per-row cards (bold row title + `• Column: Value` bullets), while narrow tables (≤ 36 characters) remain aligned monospace tables. Also normalized leading `* ` Markdown list bullets to `• ` across all three platforms (`RichFormattingTest.kt`).

**v1.0.34** (2027-01-01)

* **TSV Table Support & macOS Clipboard HTML Fix:** Added automatic detection and formatting of tab-separated (TSV) tables in `MarkdownConverter.kt` (both on paste via `normalizePastedPlainText` and during platform conversion for Telegram, WhatsApp, and MAX), and improved macOS/Desktop `text/html` clipboard flavor detection in `RichClipboard.desktop.kt` (`String`, `Reader`, and `InputStream` flavors).
* **Rich Styled Platform Previews:** Upgraded the Telegram, WhatsApp, and MAX preview tabs in `ChatPosterApp.kt` (`PlatformFormattedPreview`) to render monospace table/code blocks in horizontally scrollable cards and apply inline formatting (**bold**, *italic*, ~~strikethrough~~, `code`, and links) via `AnnotatedString`.

**v1.0.33** (2027-01-01)

* **WhatsApp Video & Photo Thumbnails + Metadata:** Extracted JPEG thumbnails (≤320px), dimensions (rotation-aware), and video duration on Android (`MediaMetadataRetriever` / `BitmapFactory` in `AndroidGoBridge.kt`) and Desktop (`ffmpeg`/`ffprobe` with macOS `qlmanage`/`mdls` + `ImageIO` fallbacks in `DesktopGoBridge.kt`), and populated `JPEGThumbnail`, `Width`, `Height`, and `Seconds` on `waE2E.VideoMessage` and `waE2E.ImageMessage` (`messenger-core/internal/whatsapp/client.go`) so WhatsApp displays instant video previews instead of black boxes.
* **Rich Clipboard Paste (HTML → Markdown) & Cross-Messenger Table Formatting:** Added `HtmlToMarkdown` and `RichClipboard` (`Android` `ClipboardManager.htmlText`, `Desktop` `text/html` flavor + automatic `Cmd+V`/`Ctrl+V` interception and a `📋 Paste` / `📋 Вставить` toolbar chip) so answers copied from Gemini, ChatGPT, or web pages retain bold, italic, links, headings, lists, code blocks, and tables. Upgraded `MarkdownConverter` to render Markdown pipe tables as column-aligned monospace blocks (`<pre>` in Telegram, ```` ``` ```` in WhatsApp and MAX), convert headings to bold, and protect URLs and code blocks from underscore mangling (`RichFormattingTest.kt`).
* **Mobile Composer Header Layout Fix:** Stacked the step-2 header title and attached files summary in a `Column` (`ChatPosterApp.kt`) so the file count label no longer collapses into a narrow vertical strip on mobile screens.

**v1.0.32** (2027-01-01)

* **Dependency Updates:** Upgraded Go WhatsApp client `go.mau.fi/whatsmeow` (`v0.0.0-20261216173742-6986d8707c02` → `v0.0.0-20261222190848-64f7de68a738`) in `messenger-core/go.mod`.

**v1.0.31** (2027-01-01)

* **MAX Native Video Attachments with Preview:** Switched MAX video uploads in `messenger-core/internal/max/client.go` from `opFileUpload` (`FILE` document attachment without preview) to the native `opVideoUpload` (opcode `82`) streaming upload with `Content-Range` headers and `NOTIF_ATTACH` (opcode `136`) processing confirmation, attaching videos as native playable `VIDEO` objects (`_type: "VIDEO"`, `videoId`, `token`) with thumbnail previews.

**v1.0.30** (2027-01-01)

* **MAX Mixed Photo & Video Sending Fix (Error 64):** Fixed MAX opcode 64 validation errors (`Ошибка валидации`) when sending a media block containing both photos and videos (or multiple files / >10 photos). `SendPost` in `messenger-core/internal/max/client.go` now splits attachments in order via `splitMaxAttachBatches` (grouping consecutive `PHOTO` attaches up to 10 per message and isolating each `FILE`/video into its own message).
* **Detailed MAX Server Errors:** Updated MAX error formatting (`formatMaxError`) to include the server error code and technical message alongside the localized message for faster diagnostics.

**v1.0.29** (2027-01-01)

* **Go Bridge JSON-RPC Reliability Fix (Android & Desktop):** Fixed a stdin/stdout pipe desynchronization bug that could cause `ConnectionTestResult` (and other RPC calls) to fail with missing-field deserialization errors (`Fields [platform, ok] are required...`). Reserved raw `os.Stdout` exclusively for JSON-RPC responses in `messenger-core/cmd/desktop-bridge/main.go` (redirecting `os.Stdout` to `os.Stderr` for third-party libraries), added request-ID matching (`resp.id == req.id`) with stale/stray line skipping, added background `stderr` draining, and reset the bridge process on EOF/I/O errors in `AndroidGoBridge.kt` and `DesktopGoBridge.kt`.

## 1.0.x Versions (December 2026)

**v1.0.28** (2026-12-20)

* **UI Cleanup (Connections Tab):** Removed the redundant **App language** / **«Язык интерфейса»** selector row from the **Connections** tab (`ChatPosterApp.kt`, `AppStrings.kt`), keeping the global **RU / EN** language toggle chip in the top app bar accessible from every screen.

**v1.0.27** (2026-12-20)

* **Live Connection Testing (WhatsApp, Telegram, MAX):** Added a `test_connection` RPC method in `messenger-core` (`engine.go`, `whatsapp`, `telegram`, `max`) and **Test connection** / **Test all** buttons on the **Connections** tab (`ChatPosterApp.kt`) that perform live server round-trip checks with latency reporting and automatic one-shot reconnect for stale WhatsApp/MAX sockets.
* **Per-Messenger Broadcast Filter:** Added platform filter chips (**Telegram / WhatsApp / MAX** with live per-platform recipient counts) below group selection in `ComposerScreen`, wired into `DeliveryPlanner.buildPlan(..., allowedPlatforms)` so a group broadcast can target only selected messengers.
* **Persistent Send Progress & Top-Level Retry for Failed Recipients:** Hoisted `sendProgress` and send execution scope to `ChatPosterApp` so broadcast results and failed items survive tab switches (e.g. checking Connections), and placed the **Retry failed (N)** button prominently at the top of the progress card.
* **WhatsApp Video Upload Reliability:** Increased the Go engine `upload_media` timeout from 90 seconds to 5 minutes (`engine.go`) and added an automatic reconnect-and-retry fallback in `whatsapp.Connector.UploadMedia` when a mobile socket goes stale.

**v1.0.26** (2026-12-19)

* **CI & Release Reliability:** Pinned GitHub Actions macOS build runners from `macos-latest` to `macos-15` in `.github/workflows/ci.yml` and `.github/workflows/release.yml` to avoid runner queue starvation.

**v1.0.25** (2026-12-19)

* **Dependency Updates:** Upgraded Go module `github.com/coder/websocket` (`v1.8.16` → `v1.8.17`) in `messenger-core/go.mod` and AndroidX `activity-compose` (`1.13.0` → `1.13.1`) in `gradle/libs.versions.toml`.

**v1.0.24** (2026-12-19)

* **Text-Only Mode per Contact (No Media):** Added a **“Text only (no photos or videos)”** / **«Только текст (без фото и видео)»** toggle to the contact editor (`RecipientEditorDialog`) with a `[Text only]` badge in contact lists and a `(text only)` indicator in the broadcast preview and confirmation dialog.
* **Smart Media Filtering & Skipping in `SendQueueRunner`:** Media blocks (`PostBlock.Media`) are automatically skipped for text-only recipients while text blocks are delivered in order. Platforms whose targets are all text-only skip media uploads entirely, and media-only posts cleanly mark text-only recipients as `SKIPPED` (`⏭️`) rather than failing.
* **Database Migration & Cross-Device Sync:** Added `text_only` to `recipients` (`ChatPoster.sq` + `1.sqm` migration with automatic schema migration for existing desktop SQLite databases) and `SyncRecipient` (`SyncEngine.kt`) with full backward compatibility for existing `sync_data.json` files.

**v1.0.23** (2026-12-19)

* **Open-Source Licensing (GPL-3.0):** Added the official GNU General Public License v3.0 (`LICENSE`), a GPLv3 badge and License section in `README.md`, and the `license` property to `SoftwareApplication` Schema.org metadata in `docs/index.html`.
* **Website & Documentation Polish:** Added official GitHub Pages links (`vladlerkin.github.io/chat-poster`) to `README.md` and replaced the bright orange DonationAlerts button on the landing page (`docs/index.html`) with an understated text link.

**v1.0.22** (2026-12-18)

* **Telegram Forum Topics & WhatsApp Communities Subgroups:** Added Telegram forum topic discovery (`MessagesGetForumTopics`) and topic-targeted delivery (`channel:<id>:<hash>:topic:<topic_id>` with `ReplyToMsgID` for non-General topics) in `messenger-core/internal/telegram/client.go`. Updated WhatsApp group import (`messenger-core/internal/whatsapp/client.go`) to skip non-sendable Community parent containers (`IsParent`) and label linked community subgroups with their parent Community name. Added a collapsible parent/subgroup tree picker in `GroupMembersPickerDialog` so individual topics or subgroups can be selected across broadcast groups.
* **Broadcast Group Renaming:** Added in-place renaming for broadcast groups on the **Groups** tab (edit icon next to delete) using a safe `UPDATE` query (`renameAudienceGroup` in `ChatPoster.sq` / `ChatPosterRepository.kt`) that preserves all member links and propagates cleanly via UUID/LWW sync.
* **Groups Tab Cleanup:** Removed the per-group **Check MAX** phone-lookup button from the **Groups** tab so MAX messaging relies strictly on imported existing MAX chats.

**v1.0.21** (2026-12-17)

* **Dependency Updates:** Upgraded Go WhatsApp client `go.mau.fi/whatsmeow` (`v0.0.0-20261209130540-c9d56b97bb4c` → `v0.0.0-20261216173742-6986d8707c02`) and its transitive Go dependencies (`go.mau.fi/util` `v0.12.0`, `golang.org/x/crypto` `v0.62.0`, `golang.org/x/net` `v0.65.0`, `golang.org/x/sys` `v0.51.0`, `golang.org/x/text` `v0.45.0`, `golang.org/x/mod` `v0.44.0`, `golang.org/x/tools` `v0.54.0`, `golang.org/x/exp`, `github.com/petermattis/goid`) in `messenger-core/go.mod`.

**v1.0.20** (2026-12-16)

* **Reuse Uploaded Media While Post Remains Open:** Added `PostMediaUploadCache` in `SendQueueRunner` and `ChatPosterApp` so media attachments already uploaded to Telegram, WhatsApp, or MAX are reused when sending the same open post to additional groups/recipients or retrying failed items. Newly added files or newly targeted platforms are uploaded incrementally, removed attachments are pruned automatically, stale/expired handles trigger a one-time re-upload fallback, and platform logout clears cached handles in both Kotlin and Go connectors.
* **CI & Release Reliability:** Added `.github/gradle/00-maven-central-mirror.init.gradle` to `.github/workflows/ci.yml` and `.github/workflows/release.yml` to route Maven Central downloads through Google's public mirror first with Maven Central as fallback, preventing GitHub Actions shared-IP transient resolution failures.

**v1.0.19** (2026-12-15)

* **Per-File Media Upload Progress & Clear Broadcast Stages:** Updated `SendQueueRunner` to upload deduplicated media files one at a time per platform (still uploaded once per platform and reused across all recipients), emitting live per-file progress (`SendBatchStage.UPLOADING_MEDIA` → `SENDING_MESSAGES` → `FINISHED`) and giving each file its own Go engine timeout.
* **Responsive Composer Progress UI & Sticky Send Bar:** Added explicit stage headers, an animated indeterminate progress bar and file counter during media upload, a live spinner + stage progress bar in the sticky bottom send bar, and automatic scroll to the progress card when a broadcast starts (`ChatPosterApp.kt`, `AppStrings.kt`).

**v1.0.18** (2026-12-14)

* **Support the Project:** Added a localized (RU/EN) "Support the Project" card with a DonationAlerts button (opened in the system browser via `LocalUriHandler`) to the Connections tab (`ChatPosterApp.kt`, `AppStrings.kt`), and added a DonationAlerts badge and section to `README.md`.
* **Maintenance:** Updated `README.md` versions and added a README version sync check to the `update-dependencies` skill.

**v1.0.17** (2026-12-14)

* **Dependency Updates:** Upgraded Go Telegram MTProto client `github.com/gotd/td` from `v0.179.0` to `v0.180.0` in `messenger-core/go.mod`.

**v1.0.16** (2026-12-14)

* **Prefer Telegram by Default for `+7` Contacts on Group Add:** Added a configurable setting (**«Для номеров +7 выбирать Telegram»** / **“Prefer Telegram for +7 numbers”**, enabled by default) in the **Connections** tab, persisted locally on both Desktop (`~/.chat-poster/prefer_telegram_plus7.txt`) and Android (`SharedPreferences`). When enabled, adding a contact whose phone number or WhatsApp handle/JID starts with `+7` to an audience group (via the group members picker or when assigning the first group in the contact editor) automatically enables Telegram and disables WhatsApp if both channels are available.

**v1.0.15** (2026-12-13)

* **Block-Based Narrative Post Composer (`PostBlock.Text` & `PostBlock.Media`):** Replaced the single text+attachments form with an ordered list of text and media blocks so posts can freely alternate text, photo/video groups, and follow-up text (`Text → Media → Text → Media → Text`). Supports adding/removing blocks, reordering blocks (`↑`/`↓`), reordering media items inside a block (`←`/`→`), per-block Markdown formatting + emoji picker, ordered platform preview, and Android Gallery Share creating new blocks.
* **Ordered Multi-Block Delivery Across All Messengers:** Updated `SendQueueRunner` to upload all unique media across blocks once per platform and deliver each block sequentially in exact order per recipient with inter-block ordering pauses and per-block progress/error reporting. Hardened Go connectors with Telegram 10-item album chunking, WhatsApp empty-caption cleanup + inter-media ordering delay, and strictly monotonic MAX `cid` generation.

**v1.0.14** (2026-12-12)

* **English Localization & Language Switcher (Desktop & Android):** Added full English translation alongside Russian (`AppStrings` + `LocalStrings`) covering all screens, dialogs, broadcast progress, Google Drive sync, auto-updater messages, and Android notifications.
* **System Locale Auto-Detection & Persistence:** Automatically selects Russian when the device/OS language is Russian (`ru`) and defaults to English for all other system locales. Added a one-tap `RU` / `EN` switcher in the top app bar and an explicit **Русский / English** selector in the **Connections** tab, persisted locally on both Desktop (`~/.chat-poster/language.txt`) and Android (`SharedPreferences`).

**v1.0.13** (2026-12-10)

* **Android Play Protect-Friendly Updates:** Removed `REQUEST_INSTALL_PACKAGES` permission and in-app APK downloading on Android; tapping **«Скачать обновление»** now opens the direct `.apk` link (or GitHub Release page) in the system browser while keeping automatic update checks, the top-bar version chip, release notes dialog, and full in-app Desktop installers (macOS/Windows/Linux).

**v1.0.12** (2026-12-10)

* **In-App GitHub Releases Auto-Updater (Desktop & Android):** Added `AppUpdateManager` checking GitHub Releases (`releases/latest`) on startup and manually from the **Connections** tab, with a top-bar update chip, release notes dialog, and download progress bar. Includes platform-native installers for macOS (`.dmg` download & open), Windows (`.msi` passive install via `msiexec`), Linux (`.deb` download & open), and Android (`.apk` download & install via `FileProvider` + `REQUEST_INSTALL_PACKAGES`).
* **Dependency Updates:** Upgraded Kotlin to `2.5.0` and `github.com/coder/websocket` to `v1.8.16`.

**v1.0.11** (2026-12-10)

* **Android Pure-Go DNS Fix (`lookup ... on [::1]:53: connection refused`):** Added `configureDNSFallback()` in `messenger-core/cmd/desktop-bridge/main.go` and passed `CHAT_POSTER_DNS_SERVERS=8.8.8.8:53,1.1.1.1:53,77.88.8.8:53` from `AndroidGoBridge.kt` so Go's `net.DefaultResolver` uses rotating public anycast DNS servers whenever `/etc/resolv.conf` is absent on Android, fixing WhatsApp and MAX reconnect/sending failures after idle or Wi-Fi/LTE switches.
* **WhatsApp Reconnect Hardening:** Extended `waitLoggedIn` timeout to 15s and automatically restores the WhatsApp session from disk if the client was not yet initialized.

**v1.0.10** (2026-12-10)

* **Documentation & Onboarding (`README.md`):** Separated the Quick Start into dedicated **For Users** and **Building from Source (For Developers)** guides, documenting Android Gallery Share, Google Drive `sync_data.json` sync, and the step-by-step **Second-Screen QR Code trick** for linking MAX on a single phone.

**v1.0.9** (2026-12-10)

* **Modern Android Photo Picker:** Switched media selection on Android from `OpenMultipleDocuments` (legacy file browser) to `PickMultipleVisualMedia` (`ImageAndVideo`), showing the unified Camera + Gallery timeline with real video thumbnails and MIME-based extension handling.
* **Android Share Target (`ACTION_SEND` & `ACTION_SEND_MULTIPLE`):** Registered Chat Poster in the Android system Share sheet for photos, videos, mixed media batches, and text (with `singleTop` + `onNewIntent` handling), automatically attaching shared items to the Post Composer and preserving composer drafts across tab switches.

**v1.0.8** (2026-12-10)

* **Custom App Icon (All Platforms):** Added the origami messenger dove app icon across Android (adaptive icon + all `mipmap-*` densities in `AndroidManifest.xml`), macOS (`.icns`), Windows (`.ico`), Linux (`.png`), and the Desktop window icon (`app_icon.png`).

**v1.0.7** (2026-12-10)

* **Quick Emoji Picker & Cursor-Aware Formatting:** Added a toggleable **«😊 Эмодзи»** panel in the Post Composer with curated gestures (👋 🙏 🙌 👏 👍), smileys (😊 😄 🥰 🤗), flowers (🌸 🌷 🌹 💐), and celebration emojis (❤️ 🎉 🎂 ✨), and switched the editor to `TextFieldValue` so emojis and Markdown shortcuts (`Ж`, `К`, `З`, `Ссылка`) insert at the cursor position or wrap selected text.

**v1.0.6** (2026-12-10)

* **Groups Mobile Layout Fix:** Changed the selected group card header from a horizontal `Row` to a vertical `Column` (group title + delete icon on top, full-width wrapping `FlowRow` of action buttons below with `maxLines = 1`) and shortened the new group input label so long group names never squash action buttons on narrow mobile screens.

**v1.0.5** (2026-12-10)

* **Android Foreground Keep-Alive Service (`BridgeKeepAliveService`):** Added a lightweight `dataSync` Foreground Service while Chat Poster is running on Android so Android/HyperOS does not freeze `libmessenger_bridge.so` and its active WebSockets when switching to WhatsApp/MAX during device pairing or while sending broadcasts.
* **Share QR Code on Android (MAX & WhatsApp):** Added a one-tap **«Поделиться QR-кодом»** button (`FileProvider` + `Intent.ACTION_SEND`) for MAX and WhatsApp QR codes so mobile users can send the QR image to a second screen (e.g. Telegram Saved Messages on Mac) and scan it, and removed the MAX SMS form (`opcode 17`) blocked by MAX's anti-bot check.

**v1.0.4** (2026-12-10)

* **WhatsApp Pairing Code Fix:** Changed `PairPhone` client display name from `"Chrome (Android)"` to `"Chrome (Linux)"` (required by WhatsApp's linked-device validation), force-reset stale unauthenticated WebSockets before requesting a fresh pairing code, and copy the 8-character code without hyphens for clean clipboard pasting.
* **MAX Phone + SMS Login UI:** Added phone number + SMS code login fields (`Получить SMS-код` / `Подтвердить код MAX`) directly in the MAX card so Android users can log in without a second device or camera, alongside the QR code option for desktop.

**v1.0.3** (2026-12-10)

* **Android TLS CA Certificates Fix:** Export Android's trusted `AndroidCAStore` (system + user CA certificates) to a PEM bundle passed via `SSL_CERT_FILE` (with `/apex/com.android.conscrypt/cacerts:/system/etc/security/cacerts` fallback in `SSL_CERT_DIR`) when launching the pure-Go `libmessenger_bridge.so` process, fixing `x509: certificate signed by unknown authority` errors when connecting WhatsApp and MAX on Android.
* **Google Drive Sync Runtime Fix:** Migrated `ChatPosterRepository.nowMillis()` from `kotlinx.datetime.Clock` to Kotlin stdlib `kotlin.time.Clock` and removed the unused `kotlinx-datetime` dependency, fixing `NoClassDefFoundError: kotlinx/datetime/Clock$System` during database sync.

**v1.0.2** (2026-12-09)

* **Google Drive / JSON Sync (Stage 5):** Added local-first database sync via `sync_data.json` with deterministic Last-Write-Wins merge (`UUID` + `updated_at` + `deleted_at` tombstones), auto-detecting Google Drive for Desktop on macOS and using Android SAF (`OpenDocument`/`CreateDocument`) on Android. Messenger sessions remain strictly local per device.
* **Media Thumbnails & Click-to-Preview:** Added 104×104 dp photo and video frame thumbnails in the Post Composer on both Desktop (Skia + `qlmanage`/`ffmpeg`) and Android (`BitmapFactory` + `MediaMetadataRetriever`), with full-size photo preview dialog, in-app `VideoView` playback on Android, and native OS video player launch on Desktop.
* **Camera-Free Mobile Auth:** Added WhatsApp 8-digit pairing code login (`PairPhone`) with one-tap clipboard copy and MAX deep-link authorization button (`Открыть в приложении MAX`) so all three messengers can be linked on a single Android phone without scanning a QR code.

**v1.0.1** (2026-12-09)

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
