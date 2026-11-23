#!/usr/bin/env bash
# SPDX-FileCopyrightText: 2026 Przunk
# SPDX-License-Identifier: GPL-3.0-or-later
#
# B70: does our libopenmpt patch 0002 (load.mod_vblank_timing) make a ProTracker module play with
# VBlank timing? Builds libopenmpt for the host from native/vendor -- as fetched and patched by
# scripts/fetch-native-deps.sh -- in a throwaway copy, and measures a synthetic module both ways
# (native/probe/openmpt/vblank_check.cpp). About two minutes; not part of the full gate.
#
# Without the patch the ctl is ignored silently and the check fails: 15 s both ways.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
SRC="$ROOT/native/vendor/libopenmpt"
[ -f "$SRC/libopenmpt/libopenmpt_impl.cpp" ] || { echo "❌ no libopenmpt in native/vendor -- run scripts/fetch-native-deps.sh"; exit 1; }
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT
cp -r "$SRC" "$WORK/libopenmpt"
( cd "$WORK/libopenmpt" && make clean > /dev/null 2>&1 || true
  make -j"$(nproc)" CONFIG=gcc NO_ZLIB=1 NO_MPG123=1 NO_OGG=1 NO_VORBIS=1 NO_VORBISFILE=1 \
    NO_PORTAUDIO=1 NO_PORTAUDIOCPP=1 NO_PULSEAUDIO=1 NO_SDL2=1 NO_SNDFILE=1 NO_FLAC=1 \
    SHARED_LIB=0 EXAMPLES=0 OPENMPT123=0 TEST=0 bin/libopenmpt.a > "$WORK/build.log" 2>&1 ) \
  || { tail -20 "$WORK/build.log"; echo "❌ libopenmpt did not build"; exit 1; }
g++ -std=c++17 -O1 -I"$WORK/libopenmpt" "$ROOT/native/probe/openmpt/vblank_check.cpp" \
  "$WORK/libopenmpt/bin/libopenmpt.a" -o "$WORK/vblank_check"
if "$WORK/vblank_check"; then echo "✅ libopenmpt plays a module with VBlank timing when asked"; else echo "❌ VBlank timing not applied"; exit 1; fi
