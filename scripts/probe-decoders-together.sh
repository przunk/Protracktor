#!/usr/bin/env bash
# SPDX-FileCopyrightText: 2026 Przunk
# SPDX-License-Identifier: GPL-3.0-or-later
#
# Builds the engine for this computer with ThreadSanitizer and opens files beside one another
# (`native/probe/engine/open_beside_playback.cpp`). UADE is left out: it runs in a process of its own.
#
# Usage: ./scripts/probe-decoders-together.sh FILE...
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
source "$ROOT/scripts/use-tooling.sh" >/dev/null 2>&1 || true
BUILD="$HOME/.protracktor/build/host-tsan"
JOBS=$(( $(nproc) > 4 ? $(nproc) - 2 : 2 ))
# This computer has zlib without its headers; the web engine's toolchain keeps the source of its own.
ZLIB="$(dirname "$(ls "${PROTRACKTOR_TOOLING:-/mnt/workspace/.tooling}"/emsdk/upstream/emscripten/cache/ports/zlib/*/zlib.h | head -1)")"
FLAGS="-fsanitize=thread -g -O1 -I$ZLIB"
mkdir -p "$BUILD"
cmake -S "$ROOT/native" -B "$BUILD" -G Ninja -DCMAKE_BUILD_TYPE=None -DPROTRACKTOR_BUILD_ENGINE=OFF \
    -DPROTRACKTOR_WITH_ZXTUNE=ON -DCMAKE_C_FLAGS="$FLAGS" -DCMAKE_CXX_FLAGS="$FLAGS" >"$BUILD/configure.log" 2>&1 \
    || { tail -30 "$BUILD/configure.log"; exit 1; }
cmake --build "$BUILD" -j "$JOBS" --target all gme_static >"$BUILD/build.log" 2>&1 || { tail -40 "$BUILD/build.log"; exit 1; }
mkdir -p "$BUILD/zlib"
( cd "$BUILD/zlib" && cc $FLAGS -w -DHAVE_UNISTD_H -c "$ZLIB"/{adler32,crc32,inflate,inffast,inftrees,zutil,uncompr,deflate,trees,compress,gzlib,gzread,gzwrite,gzclose}.c )
V="$ROOT/native/vendor"; B="$ROOT/native/backends"
compile() { # one of the two sources, unless what was made of it last time is newer than both
    local source=$1 object=$2
    [ "$object" -nt "$source" ] && [ "$object" -nt "$ROOT/native/engine/engine.h" ] && return
    c++ -std=gnu++20 $FLAGS -DHAVE_ZLIB_H -DPROTRACKTOR_WITH_ZXTUNE=1 -DMINIMP3_FLOAT_OUTPUT -DFMT_CONSTEVAL= \
        -c "$source" -o "$object" \
        -I"$ROOT/native/engine" -I"$V/libopenmpt" -I"$V/libopenmpt/src" -I"$V/libopenmpt/common" \
        -I"$B/sc68/generated" -I"$B/sc68/generated/sc68" -I"$V/sc68-3" -I"$V/sc68-3/libsc68" \
        -I"$V/sc68-3/libsc68/sc68" -I"$V/sc68-3/libsc68/emu68" -I"$V/sc68-3/libsc68/io68" \
        -I"$V/sc68-3/file68" -I"$V/sc68-3/file68/sc68" -I"$V/sc68-3/unice68" \
        -I"$V/asap" -I"$B/asap" -I"$V/gme" -I"$V/gme/gme" \
        -I"$V/sidplayfp/src" -I"$V/sidplayfp/src/builders/sidlite-builder" -I"$B/sidplayfp/public" \
        -I"$V/hively/hvl2wav" -I"$V/minimp3" \
        -I"$V/zxtune/src" -I"$V/zxtune/include" -I"$V/zxtune" -I"$V/zxtune/3rdparty/fmt/include"
}
compile "$ROOT/native/engine/engine.cpp" "$BUILD/engine.o" & engine=$!
compile "$ROOT/native/probe/engine/open_beside_playback.cpp" "$BUILD/probe.o"
wait $engine
c++ $FLAGS "$BUILD/probe.o" "$BUILD/engine.o" -o "$BUILD/open-beside-playback" \
    -Wl,--start-group $(find "$BUILD" -name '*.a' | sort) -Wl,--end-group "$BUILD"/zlib/*.o -pthread
# This kernel scatters addresses wider than the detector can follow, so the program runs without that.
if [ $# -gt 0 ]; then TSAN_OPTIONS="report_thread_leaks=0" setarch -R "$BUILD/open-beside-playback" "$@"; fi
