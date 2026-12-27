#!/usr/bin/env bash
# SPDX-FileCopyrightText: 2026 Przunk
# SPDX-License-Identifier: GPL-3.0-or-later
#
# Builds the whole engine for this computer with AddressSanitizer and gives it files with damage in them
# (`native/probe/engine/damaged_files.cpp`). What dies is kept in OUT, one folder each, with the detector's report.
#
# Usage: ./scripts/probe-damaged-files.sh OUT ROUNDS FILE...
#        ./scripts/probe-damaged-files.sh --one FILE [COMPANION...]
#        ./scripts/probe-damaged-files.sh --sound FILE...   a number for each file's sound, to compare before and after
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
source "$ROOT/scripts/use-tooling.sh" >/dev/null 2>&1 || true
BUILD="$HOME/.protracktor/build/host-asan"
JOBS="${JOBS:-$(( $(nproc) > 4 ? $(nproc) - 4 : 2 ))}"
# This computer has zlib without its headers; the web engine's toolchain keeps the source of its own.
ZLIB="$(dirname "$(ls "${PROTRACKTOR_TOOLING:-/mnt/workspace/.tooling}"/emsdk/upstream/emscripten/cache/ports/zlib/*/zlib.h | head -1)")"
# NDEBUG as in the app. Bounds as well: an index past a table inside a structure is no other's memory, and the first detector misses it.
FLAGS="-DNDEBUG -fsanitize=address,bounds -fno-sanitize-recover=bounds -fno-omit-frame-pointer -g -O1 -I$ZLIB -DHAVE_ZLIB_H"
mkdir -p "$BUILD/zlib"
( cd "$BUILD/zlib" && [ -f done ] || { cc $FLAGS -w -DHAVE_UNISTD_H -c "$ZLIB"/{adler32,crc32,inflate,inffast,inftrees,zutil,uncompr,deflate,trees,compress,gzlib,gzread,gzwrite,gzclose}.c && ar rcs libz.a ./*.o && touch done; } )
cmake -S "$ROOT/native" -B "$BUILD" -G Ninja -DCMAKE_BUILD_TYPE=None -DPROTRACKTOR_BUILD_ENGINE=OFF \
    -DPROTRACKTOR_WITH_ZXTUNE=ON -DPROTRACKTOR_WITH_UADE=ON -DPROTRACKTOR_BUILD_HOST_PROBE=ON \
    -DCMAKE_C_FLAGS="$FLAGS" -DCMAKE_CXX_FLAGS="$FLAGS -DFMT_CONSTEVAL=" -DCMAKE_EXE_LINKER_FLAGS="-L$BUILD/zlib" \
    >"$BUILD/configure.log" 2>&1 || { tail -30 "$BUILD/configure.log"; exit 1; }
cmake --build "$BUILD" -j "$JOBS" --target damaged-files >"$BUILD/build.log" 2>&1 || { grep -m12 "error\|undefined" "$BUILD/build.log"; tail -15 "$BUILD/build.log"; exit 1; }
export ASAN_OPTIONS="detect_leaks=0:allocator_may_return_null=1:max_allocation_size_mb=1500:detect_stack_use_after_return=0:exitcode=99"
if [ $# -eq 0 ]; then echo "built"; exit 0; fi
if [ "$1" = "--one" ]; then exec "$BUILD/damaged-files" "$@"; fi
if [ "$1" = "--sound" ]; then
    shift
    printf '%s\0' "$@" | xargs -0 -n 1 -P "$JOBS" "$BUILD/damaged-files" --sound 2>&1 >/dev/null | grep -a "SOUND\|ERROR\|runtime error" | sort -k3
    exit 0
fi
OUT="$1"; ROUNDS="$2"; shift 2
mkdir -p "$OUT"
export ASAN_OPTIONS="$ASAN_OPTIONS:log_path=$OUT/asan"
UBSAN_OPTIONS="print_stacktrace=1:log_path=$OUT/asan" "$BUILD/damaged-files" "$OUT" "$ROUNDS" "$JOBS" "$@" 2>"$OUT/stderr.log" | tee "$OUT/found.txt" || true
for report in "$OUT"/asan.*; do [ -d "$OUT/${report##*.}" ] && mv "$report" "$OUT/${report##*.}/report.txt"; done 2>/dev/null
exit 0
