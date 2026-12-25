#!/usr/bin/env bash
# SPDX-FileCopyrightText: 2026 Przunk
# SPDX-License-Identifier: GPL-3.0-or-later
#
# The store's phone screenshots: each capture under its caption, once per listing language.
#
# Usage:  ./scripts/frame-store-screenshots.sh <folder with the captures> [output folder]
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/.."
source ./scripts/use-tooling.sh > /dev/null
from="${1:?the folder with the captures}"; to="${2:-store/graphics}"
mkdir -p "$to/en-US" "$to/pl-PL"
s=$'\u00a0'   # keeps "half a million" on one line

# name, capture, English, Polish, px to drop from the capture's top [and from its bottom]
shot() {
    java -Djava.awt.headless=true scripts/FrameStoreScreenshots.java "$3" "$from/$2" "$to/en-US/$1.png" "${@:5}"
    java -Djava.awt.headless=true scripts/FrameStoreScreenshots.java "$4" "$from/$2" "$to/pl-PL/$1.png" "${@:5}"
}
shot 1-playlist Screenshot_20261225-202803.png "Amiga, C64, Atari, NES: one player for all of them" "Amiga, C64, Atari i NES w jednym odtwarzaczu" 100
shot 2-archives Screenshot_20261225-202817.png "Five archives, half${s}a${s}million tunes" "Pięć archiwów, pół${s}miliona utworów" 100
shot 3-now-playing Screenshot_20261225-202851.png "See who wrote it, when and on what" "Kto to napisał, kiedy i na czym" 100
shot 4-random Screenshot_20261225-202945.png "Let the dice choose" "Niech wybierze kostka" 100
shot 5-search Screenshot_20261225-203023.png "Find a tune by title, author or file" "Szukaj po tytule, autorze i pliku" 100
# Without the launcher's own row: other companies' icons do not belong in the listing.
shot 6-floating Screenshot_20261225-203337.png "Controls over any app" "Sterowanie nad każdą aplikacją" 110 470
shot 7-queue Screenshot_20261225-203107.png "Queue a tune without losing your place" "Dodaj do kolejki, nie gubiąc miejsca" 100
shot 8-alarms Screenshot_20261225-203226.png "Wake up to a chiptune" "Obudź się przy chiptunie" 100
