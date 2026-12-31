#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
ARCHIVES="$ROOT/third_party/archives"

extract_archive() {
  local archive="$1"
  local destination="$2"
  local temp
  temp="$(mktemp -d)"
  if [[ ! -s "$ARCHIVES/$archive" ]]; then
    echo "Missing dependency archive: $ARCHIVES/$archive" >&2
    exit 1
  fi
  unzip -q "$ARCHIVES/$archive" -d "$temp"
  mkdir -p "$destination"
  local entries
  entries="$(find "$temp" -mindepth 1 -maxdepth 1 | wc -l)"
  if [[ "$entries" -eq 1 && -d "$(find "$temp" -mindepth 1 -maxdepth 1 -type d | head -n 1)" ]]; then
    local root
    root="$(find "$temp" -mindepth 1 -maxdepth 1 -type d | head -n 1)"
    cp -a "$root/." "$destination/"
  else
    cp -a "$temp/." "$destination/"
  fi
  rm -rf "$temp"
}

echo "Preparing vendored Java dependencies..."
extract_archive "leveldb-gamenative.zip" "$ROOT/iq80-leveldb/upstream"
extract_archive "snappy-java-gamenative.zip" "$ROOT/snappy-java/upstream"
extract_archive "snappy-dc05e026488865bc69313a68bcc03ef2e4ea8e83.zip" "$ROOT/snappy-java/upstream/android/snappy"

echo "Preparing vendored Vulkan dependencies..."
LSFG="$ROOT/app/src/main/cpp/lsfg-vk-android"
extract_archive "lsfg-vk-android-release.zip" "$LSFG"
extract_archive "dxbc-78ab59a8aaeb43cd1b0a5e91ba86722433a10b78.zip" "$LSFG/thirdparty/dxbc"
extract_archive "pe-parse-31ac5966503689d5693cd9fb520bd525a8710e17.zip" "$LSFG/thirdparty/pe-parse"
extract_archive "toml11-be08ba2be2a964edcdb3d3e3ea8d100abc26f286.zip" "$LSFG/thirdparty/toml11"
extract_archive "volk-be3dbd49bf77052665e96b6c7484af855e7e5f67.zip" "$LSFG/thirdparty/volk"

echo "Preparing vendored AdrenoTools..."
ADRENO="$ROOT/app/src/main/cpp/extras/adrenotools"
extract_archive "libadrenotools-master.zip" "$ADRENO"
extract_archive "liblinkernsbypass-b10d48548d608dfca38ffc449d0350335b2f3737.zip" "$ADRENO/lib/linkernsbypass"

echo "Validating extracted dependency sources..."
test -f "$ROOT/iq80-leveldb/upstream/leveldb/src/main/java/org/iq80/leveldb/impl/DbImpl.java"
test -f "$ROOT/snappy-java/upstream/src/main/java/org/xerial/snappy/Snappy.java"
test -f "$ROOT/snappy-java/upstream/android/CMakeLists.txt"
test -f "$ROOT/snappy-java/upstream/android/snappy/CMakeLists.txt"
test -f "$LSFG/thirdparty/dxbc/CMakeLists.txt"
test -f "$LSFG/thirdparty/pe-parse/CMakeLists.txt"
test -d "$LSFG/thirdparty/toml11/include"
test -f "$LSFG/thirdparty/volk/CMakeLists.txt"
test -f "$ADRENO/lib/linkernsbypass/android_linker_ns.cpp"

echo "All vendored dependency archives extracted and validated."
