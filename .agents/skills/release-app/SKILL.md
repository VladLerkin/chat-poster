---
name: release-app
description: Release a new version of Chat Poster (bump Kotlin + Go versions, update RELEASE_NOTES.md, commit, tag, and push to trigger GitHub Release CI)
---

1. Run `.agents/skills/release-app/scripts/up_version.sh` from the project root to bump `app-version` (PATCH) and `app-versionCode` in `gradle/libs.versions.toml` and sync `EngineVersion` in `messenger-core/internal/engine/engine.go`.
2. Review recent git commits (or ask the user) to summarize what changed in this release.
3. Update `RELEASE_NOTES.md` by prepending a new section `## v<NEW_VERSION> (<Month Year>)` with bullet points.
4. Run `.agents/skills/release-app/scripts/release_app.sh` from the project root to commit `Release v<NEW_VERSION>`, create an annotated git tag `v<NEW_VERSION>`, and push `main` + tag to `origin` (which triggers `.github/workflows/release.yml` to build Android APK + macOS DMG + Windows MSI + Linux DEB).
