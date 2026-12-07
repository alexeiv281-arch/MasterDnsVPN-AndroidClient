#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT_DIR"

MOBILE_TOOLS_VERSION="$(tr -d '[:space:]' < android/gomobile.version)"
OUTPUT_AAR="$ROOT_DIR/android/app/libs/masterdnsvpn.aar"
UPSTREAM_TAG="v2026.11.18.210322-7198b45"

check_go_modules_clean() {
  if ! git diff --quiet -- go.mod go.sum; then
    echo "ERROR: gomobile build modified shared Go module files."
    echo "Refusing to continue because android builds must not change go.mod/go.sum."
    git diff -- go.mod go.sum
    exit 1
  fi
}

trap check_go_modules_clean EXIT
check_go_modules_clean

go install "golang.org/x/mobile/cmd/gomobile@${MOBILE_TOOLS_VERSION}"
go install "golang.org/x/mobile/cmd/gobind@${MOBILE_TOOLS_VERSION}"

export PATH="$(go env GOPATH)/bin:$PATH"
GO111MODULE=on gomobile init

mkdir -p android/app/libs

BUILD_DIR="$(mktemp -d)"
cleanup() {
  cd "$ROOT_DIR"
  rm -rf "$BUILD_DIR"
  check_go_modules_clean
}
trap cleanup EXIT

git archive HEAD | tar -x -C "$BUILD_DIR"
cd "$BUILD_DIR"

echo "Downloading upstream MasterDnsVPN ${UPSTREAM_TAG}..."
curl -sL "https://github.com{UPSTREAM_TAG}.tar.gz" -o upstream.tar.gz
mkdir -p upstream_src
tar -xzf upstream.tar.gz --strip-components=1 -C upstream_src

rm -rf internal cmd go.mod go.sum
cp -r upstream_src/internal ./
cp -r upstream_src/cmd ./
cp upstream_src/go.mod ./
cp upstream_src/go.sum ./
rm -rf upstream_src upstream.tar.gz

# Приводим имя модуля в go.mod к masterdnsvpn-go, чтобы импорты в mobile/ совпали
sed -i '1s|^module .*|module masterdnsvpn-go|' go.mod

GO111MODULE=on go get "golang.org/x/mobile@${MOBILE_TOOLS_VERSION}"
GO111MODULE=on go mod tidy
GO111MODULE=on go mod download

gomobile bind \
  -v \
  -target=android/arm64 \
  -androidapi 21 \
  -o "$OUTPUT_AAR" \
  ./mobile/

echo "Built android/app/libs/masterdnsvpn.aar with ${UPSTREAM_TAG} (arm64 only)"
