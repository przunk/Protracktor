#!/usr/bin/env bash
# SPDX-FileCopyrightText: 2026 Przunk
# SPDX-License-Identifier: GPL-3.0-or-later
set -euo pipefail
cd "$(dirname "$0")/.."

tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
"${CC:-cc}" -std=c99 -Wall -Wextra -Werror -I native/backends/usf -x c -o "$tmp/check" - <<'EOF'
#include <assert.h>
#include <stddef.h>
#define PROTRACKTOR_USF_INSTRUCTION_BUDGET 4u
#include "execution_limit.h"

int main(void) {
    struct { int stop; const char *last_error; } state = {0, NULL};
    unsigned instructions = 0;
    PROTRACKTOR_USF_RUN(&state, ++instructions);
    assert(instructions == 4 && state.stop && state.last_error != NULL);

    state.stop = 0;
    state.last_error = NULL;
    instructions = 0;
    PROTRACKTOR_USF_RUN(&state, state.stop = ++instructions == 3);
    assert(instructions == 3 && state.stop && state.last_error == NULL);
}
EOF
"$tmp/check"
echo 'USF emulator work limit checks passed'
