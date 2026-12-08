#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT_DIR"

MOBILE_TOOLS_VERSION="$(tr -d '[:space:]' < android/gomobile.version)"
OUTPUT_AAR="$ROOT_DIR/android/app/libs/masterdnsvpn.aar"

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

PROTO="https"
HOST="github.com"
REPO="masterking32/MasterDnsVPN.git"
UPSTREAM_REPO="${PROTO}://${HOST}/${REPO}"

echo "Cloning latest upstream MasterDnsVPN..."
git clone --depth 1 "$UPSTREAM_REPO" upstream_src

rm -rf internal cmd
cp -r upstream_src/internal ./
cp -r upstream_src/cmd ./
CORE_INFO=$(git -C upstream_src log -1 --format="%cd (%h)" --date=short)
mkdir -p "$ROOT_DIR/android/app/src/main/res/values"
cat > "$ROOT_DIR/android/app/src/main/res/values/core_version.xml" <<EOF
<?xml version="1.0" encoding="utf-8"?>
<resources>
    <string name="core_build_info">${CORE_INFO}</string>
</resources>
EOF

rm -rf upstream_src

GO111MODULE=on go get "golang.org/x/mobile@${MOBILE_TOOLS_VERSION}"
GO111MODULE=on go mod download

gomobile bind \
  -v \
  -target=android/arm64 \
  -androidapi 21 \
  -o "$OUTPUT_AAR" \
  ./mobile/

echo "Built android/app/libs/masterdnsvpn.aar with latest upstream (arm64 only)"
