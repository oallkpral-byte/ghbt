#!/usr/bin/env bash
# Собирает Go-мост в app/libs/wabridge.aar. Нужны: Go 1.24+, Android SDK + NDK, JDK 17.
set -e
cd "$(dirname "$0")/wa-bridge"
go mod tidy
go install golang.org/x/mobile/cmd/gomobile@latest
export PATH="$PATH:$(go env GOPATH)/bin"
gomobile init
go get golang.org/x/mobile/bind
gomobile bind -target=android/arm64,android/arm -androidapi 26 -o ../app/libs/wabridge.aar ./wabridge
echo "Готово: app/libs/wabridge.aar"
