#!/usr/bin/env bash
# Downloads the official libXray Android build (Xray-core for Android, by XTLS) into app/libs.
# The version is pinned in libxray.version; the update workflow bumps it when XTLS releases a new one.
set -euo pipefail
cd "$(dirname "$0")/.."

version="$(tr -d '[:space:]' < libxray.version)"
url="https://github.com/XTLS/libXray/releases/download/${version}/libxray-android.zip"
tmp="$(mktemp -d)"
trap 'rm -rf "$tmp"' EXIT

echo "Downloading libXray ${version}"
curl -fsSL -o "$tmp/libxray-android.zip" "$url"
unzip -q -o "$tmp/libxray-android.zip" -d "$tmp"
mkdir -p app/libs
cp "$tmp/libxray-android/libXray.aar" app/libs/libXray.aar
echo "libXray ${version} -> app/libs/libXray.aar"
