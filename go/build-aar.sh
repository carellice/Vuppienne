#!/usr/bin/env bash
# Builds app/libs/libtailscale.aar (Tailscale + Surfshark engine) with gomobile.
# Needs Go, gomobile (go install golang.org/x/mobile/cmd/gomobile golang.org/x/mobile/cmd/gobind)
# and the Android NDK (ANDROID_NDK_HOME).
set -euo pipefail
cd "$(dirname "$0")"
mkdir -p ../app/libs
gomobile bind -target android/arm64,android/arm,android/amd64,android/386 -androidapi 26 \
  -tags not_tailscale_go \
  -ldflags "-s -w -X tailscale.com/version.longStamp=1.107.0-vuppienne -X tailscale.com/version.shortStamp=1.107.0 -extldflags=-Wl,-z,max-page-size=16384" \
  -o ../app/libs/libtailscale.aar ./libtailscale
