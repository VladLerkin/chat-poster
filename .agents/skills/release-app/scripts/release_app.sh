#!/bin/bash
set -e

TOML_FILE="gradle/libs.versions.toml"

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

echo "Releasing Chat Poster v$CURRENT_VERSION (code $CURRENT_CODE)..."

git add .
git commit -m "Release v$CURRENT_VERSION"

TAG_NAME="v$CURRENT_VERSION"
RELEASE_NOTES=$(awk "/^\*\*v$CURRENT_VERSION\*\*/ {flag=1; next} /^\*\*v/ {flag=0} flag" RELEASE_NOTES.md | sed -e 's/^[[:space:]]*//' -e 's/[[:space:]]*$//')

if [ -n "$RELEASE_NOTES" ]; then
    git tag -a "$TAG_NAME" -m "Release $TAG_NAME" -m "$RELEASE_NOTES"
    echo "Tagged $TAG_NAME with notes from RELEASE_NOTES.md"
else
    git tag "$TAG_NAME"
    echo "Tagged $TAG_NAME"
fi

git push origin main
git push origin "$TAG_NAME"

echo "Release v$CURRENT_VERSION pushed successfully!"
