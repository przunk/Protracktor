#!/usr/bin/env bash
# SPDX-FileCopyrightText: 2026 Przunk
# SPDX-License-Identifier: GPL-3.0-or-later
#
# UADE closes its socket to the emulator once (docs/STATUS.md C159). Runs the teardown the app is
# built with, and upstream's own beside it: that one must still fail, or this check sees nothing.
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/.."

uade=native/vendor/uade/src
common=$uade/frontends/common
if [ ! -f "$common/ossupport.c" ]; then
    echo "❌ UADE's sources are not here. Run ./scripts/fetch-uade.py"
    exit 1
fi
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT

build() {  # <source> <program>
    cc -O1 -w -D_GNU_SOURCE -I"$uade/include" -I"$uade/frontends/include" -I"$common" \
        -Inative/vendor/libzakalwe/include -Inative/vendor/bencodetools/include \
        -o "$work/$2" native/probe/uade/close_once.c "$1" "$common/unixatomic.c" "$common/uadeipc.c" -ldl
}
build "$common/ossupport.c" ours
build "$common/unixsupport.c" upstream

# A small limit: the child closes every number up to it, a million of them on some machines.
ulimit -n 256
ours="$("$work/ours" 50)"
upstream="$("$work/upstream" 50)"
[ "$ours" = "50 50 0" ] || { echo "❌ 50 teardowns should close 50 sockets, none of them twice; got: $ours"; exit 1; }
echo "✓ every teardown closes its socket once ($ours)"
[ "$upstream" = "50 100 50" ] || { echo "❌ upstream's teardown should be seen closing twice; got: $upstream"; exit 1; }
echo "✓ upstream's own teardown is seen closing it twice ($upstream)"
