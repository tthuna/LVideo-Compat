#!/usr/bin/env bash
# Usage (Git Bash): desktop/build.sh   -> desktop/build/liner/release/Liner-Setup-2.3.0.exe
set -euo pipefail
cd "$(dirname "$0")"
version=2.3.0

rm -rf build && mkdir build
git -c core.autocrlf=false clone -q --depth 1 --branch "v$version" -c core.autocrlf=false \
  -c advice.detachedHead=false https://github.com/tryliner/desktop build/liner
cd build/liner
git apply --whitespace=nowarn "../../liner-$version.patch"
pnpm install --frozen-lockfile
pnpm electron:build:mod
echo "OK : desktop/build/liner/release/Liner-Setup-$version.exe"
