---
name: update-dependencies
description: Check for updates across Gradle (libs.versions.toml), Go modules (messenger-core/go.mod), and GitHub Actions (.github/workflows/*.yml), and safely apply stable updates
---

1. Run `python3 .agents/skills/update-dependencies/scripts/check_updates.py` from the project root.
   It checks three ecosystems:
   - **Go modules** (`messenger-core/go.mod`, especially `whatsmeow`, `gotd/td`, `modernc.org/sqlite`, `coder/websocket`) via `go list -m -u`.
   - **Gradle dependencies** (`gradle/libs.versions.toml`) via Maven Central / Google Maven metadata.
   - **GitHub Actions** (`.github/workflows/*.yml`) via GitHub API latest tags.
   - **README.md Version Sync** (badges & Tech Stack table in `README.md` vs `libs.versions.toml`, `gradle-wrapper.properties`, and `messenger-core/go.mod`).
2. Review available **stable** updates (skip alpha/beta/RC unless the user asks).
3. Apply approved updates:
   - **Go:** run `cd messenger-core && go get <module>@<version> && go mod tidy`.
   - **Gradle:** update versions in `gradle/libs.versions.toml`.
   - **GitHub Actions:** update `uses:` tags in `.github/workflows/ci.yml` and `.github/workflows/release.yml`.
   - **README.md:** keep version badges and the **Tech Stack & Dependencies** table in sync with any updated versions (and fix any `Outdated` entries reported by `check_updates.py`).
4. Verify both ecosystems build and pass tests:
   - `cd messenger-core && go vet ./... && go build ./cmd/desktop-bridge`
   - `JAVA_HOME=/Users/vlad/.sdkman/candidates/java/21.0.9-tem ./gradlew :composeApp:buildGoDesktopBridge :composeApp:desktopTest :androidApp:assembleDebug`
5. Summarize updated versions for the user and ask before committing.
