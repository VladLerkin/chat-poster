#!/usr/bin/env python3
"""
Checks for dependency updates across:
  1. Go modules (messenger-core/go.mod)
  2. Gradle Version Catalog (gradle/libs.versions.toml)
  3. GitHub Actions (.github/workflows/*.yml)
  4. README.md version sync (badges & Tech Stack table vs actual project versions)
"""
import json
import os
import re
import subprocess
import urllib.request
import xml.etree.ElementTree as ET
from pathlib import Path


def check_go_modules():
    print("\n=== 1. Go Modules (messenger-core/go.mod) ===")
    go_dir = Path("messenger-core")
    if not (go_dir / "go.mod").exists():
        print("messenger-core/go.mod not found.")
        return

    try:
        proc = subprocess.run(
            ["go", "list", "-m", "-u", "-json", "all"],
            cwd=go_dir,
            capture_output=True,
            text=True,
            timeout=60,
        )
    except Exception as e:
        print(f"Could not run `go list`: {e}")
        return

    decoder = json.JSONDecoder()
    text = proc.stdout.strip()
    pos = 0
    updates = []
    while pos < len(text):
        while pos < len(text) and text[pos].isspace():
            pos += 1
        if pos >= len(text):
            break
        obj, next_pos = decoder.raw_decode(text, pos)
        pos = next_pos
        if obj.get("Indirect") or obj.get("Main"):
            continue
        upd = obj.get("Update")
        if upd:
            updates.append((obj["Path"], obj.get("Version", "?"), upd.get("Version", "?")))
        else:
            print(f"  OK           {obj['Path']:45} {obj.get('Version', '')}")

    for path, cur, latest in updates:
        print(f"  Update Avail {path:45} {cur} -> {latest}")


def fetch_latest_maven(group: str, artifact: str) -> str | None:
    gpath = group.replace(".", "/")
    urls = [
        f"https://repo1.maven.org/maven2/{gpath}/{artifact}/maven-metadata.xml",
        f"https://dl.google.com/dl/android/maven2/{gpath}/{artifact}/maven-metadata.xml",
    ]
    for url in urls:
        try:
            with urllib.request.urlopen(url, timeout=8) as resp:
                root = ET.fromstring(resp.read())
                versions = [v.text for v in root.findall(".//version") if v.text]
                stable = [v for v in versions if not re.search(r"(alpha|beta|rc|dev|snapshot)", v, re.I)]
                if stable:
                    return stable[-1]
        except Exception:
            continue
    return None


def check_gradle_toml():
    print("\n=== 2. Gradle Dependencies (gradle/libs.versions.toml) ===")
    toml_path = Path("gradle/libs.versions.toml")
    if not toml_path.exists():
        print("gradle/libs.versions.toml not found.")
        return

    content = toml_path.read_text()
    versions = dict(re.findall(r'^([\w-]+)\s*=\s*"([^"]+)"', content, re.M))
    libs = re.findall(r'module\s*=\s*"([^":]+):([^":]+)".*?version\.ref\s*=\s*"([^"]+)"', content)

    seen_refs = set()
    for group, artifact, ref in libs:
        if ref in seen_refs:
            continue
        seen_refs.add(ref)
        cur = versions.get(ref, "?")
        latest = fetch_latest_maven(group, artifact)
        if not latest:
            print(f"  Unknown      {ref:28} {cur}")
        elif latest != cur:
            print(f"  Update Avail {ref:28} {cur} -> {latest}")
        else:
            print(f"  OK           {ref:28} {cur}")


def check_github_actions():
    print("\n=== 3. GitHub Actions (.github/workflows/*.yml) ===")
    wf_dir = Path(".github/workflows")
    if not wf_dir.exists():
        print("No .github/workflows directory.")
        return

    actions = set()
    for yml in wf_dir.glob("*.yml"):
        for m in re.findall(r"uses:\s*([\w.-]+/[\w.-]+)@(v[\d.]+)", yml.read_text()):
            actions.add(m)

    for repo, cur_tag in sorted(actions):
        try:
            req = urllib.request.Request(
                f"https://api.github.com/repos/{repo}/releases/latest",
                headers={"User-Agent": "chat-poster-update-checker"},
            )
            with urllib.request.urlopen(req, timeout=8) as resp:
                data = json.loads(resp.read().decode())
                latest = data.get("tag_name", "?")
                major_latest = latest.split(".")[0] if latest.startswith("v") else latest
                status = "OK          " if (latest == cur_tag or major_latest == cur_tag) else "Update Avail"
                print(f"  {status} {repo:35} {cur_tag} -> {latest}")
        except Exception:
            print(f"  Unknown      {repo:35} {cur_tag}")


def check_readme_versions():
    print("\n=== 4. README.md Version Sync ===")
    readme_path = Path("README.md")
    toml_path = Path("gradle/libs.versions.toml")
    gomod_path = Path("messenger-core/go.mod")
    wrapper_path = Path("gradle/wrapper/gradle-wrapper.properties")

    if not readme_path.exists():
        print("README.md not found.")
        return

    readme = readme_path.read_text()
    toml_versions = {}
    if toml_path.exists():
        toml_versions = dict(re.findall(r'^([\w-]+)\s*=\s*"([^"]+)"', toml_path.read_text(), re.M))

    go_versions = {}
    if gomod_path.exists():
        for mod, ver in re.findall(r'^\s*([a-zA-Z0-9._/-]+)\s+v([^\s]+)', gomod_path.read_text(), re.M):
            go_versions[mod] = ver

    gradle_ver = None
    if wrapper_path.exists():
        m = re.search(r"gradle-([\d.]+)-", wrapper_path.read_text())
        if m:
            gradle_ver = m.group(1)

    checks = [
        ("Badge: Kotlin", r"badge/Kotlin-([\d.]+)-", toml_versions.get("kotlin")),
        ("Badge: Compose Multiplatform", r"badge/Compose%20Multiplatform-([\d.]+)-", toml_versions.get("compose-multiplatform")),
        ("Badge: Gradle", r"badge/Gradle-([\d.]+)-", gradle_ver),
        ("Table: Kotlin", r"\|\s*Kotlin\s*\|\s*([\d.]+)\s*\|", toml_versions.get("kotlin")),
        ("Table: Compose Multiplatform", r"\|\s*Compose Multiplatform\s*\|\s*([\d.]+)\s*\|", toml_versions.get("compose-multiplatform")),
        ("Table: SQLDelight", r"\|\s*SQLDelight\s*\|\s*([\d.]+)\s*\|", toml_versions.get("sqldelight")),
        ("Table: Gradle", r"\|\s*Gradle\s*\|\s*([\d.]+)\s*\|", gradle_ver),
        ("Table: Android Gradle Plugin", r"\|\s*Android Gradle Plugin\s*\|\s*([\d.]+)\s*\|", toml_versions.get("agp")),
        ("Table: JDK", r"\|\s*JDK\s*\|\s*(\d+)\s*\|", toml_versions.get("java")),
        ("Table: Android Target SDK", r"\|\s*Android Target SDK\s*\|\s*(\d+)\s*\|", toml_versions.get("android-targetSdk")),
        ("Table: gotd/td", r"\|\s*`gotd/td`[^|]*\|\s*([\d.]+)\s*\|", go_versions.get("github.com/gotd/td")),
        ("Table: modernc.org/sqlite", r"\|\s*`modernc\.org/sqlite`\s*\|\s*([\d.]+)", go_versions.get("modernc.org/sqlite")),
    ]

    for label, pattern, expected in checks:
        if not expected:
            continue
        m = re.search(pattern, readme)
        if not m:
            print(f"  Missing      {label:30} expected {expected}")
        elif m.group(1) != expected:
            print(f"  Outdated     {label:30} {m.group(1)} -> {expected}")
        else:
            print(f"  OK           {label:30} {m.group(1)}")


if __name__ == "__main__":
    os.chdir(Path(__file__).resolve().parents[4])
    check_go_modules()
    check_gradle_toml()
    check_github_actions()
    check_readme_versions()
