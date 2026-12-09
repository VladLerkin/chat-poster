#!/bin/bash
set -e

TOML_FILE="gradle/libs.versions.toml"
GO_ENGINE_FILE="messenger-core/internal/engine/engine.go"

if [ ! -f "$TOML_FILE" ]; then
    echo "Error: $TOML_FILE not found!"
    exit 1
fi

get_toml_version() {
    grep "^$1 =" "$TOML_FILE" | cut -d'=' -f2 | tr -d ' "'
}

CURRENT_VERSION=$(get_toml_version "app-version")
CURRENT_CODE=$(get_toml_version "app-versionCode")

if [ -z "$CURRENT_VERSION" ] || [ -z "$CURRENT_CODE" ]; then
    echo "Error: Could not read app-version or app-versionCode from $TOML_FILE"
    exit 1
fi

IFS='.' read -r MAJOR MINOR PATCH <<< "$CURRENT_VERSION"
NEW_PATCH=$((PATCH + 1))
NEW_VERSION="$MAJOR.$MINOR.$NEW_PATCH"
NEW_CODE=$((CURRENT_CODE + 1))

echo "Bumping version: $CURRENT_VERSION ($CURRENT_CODE) -> $NEW_VERSION ($NEW_CODE)"

sed -i '' "s/^app-version = .*/app-version = \"$NEW_VERSION\"/" "$TOML_FILE"
sed -i '' "s/^app-versionCode = .*/app-versionCode = \"$NEW_CODE\"/" "$TOML_FILE"

if [ -f "$GO_ENGINE_FILE" ]; then
    sed -i '' "s/EngineVersion: \"[^\"]*\"/EngineVersion: \"$NEW_VERSION\"/" "$GO_ENGINE_FILE"
    echo "Synced Go EngineVersion in $GO_ENGINE_FILE to $NEW_VERSION"
fi

echo "Done: $NEW_VERSION (code $NEW_CODE)"
