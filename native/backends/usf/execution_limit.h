// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

#ifndef PROTRACKTOR_USF_EXECUTION_LIMIT_H
#define PROTRACKTOR_USF_EXECUTION_LIMIT_H

/* A render waits for DMA. Count interpreter dispatches so a file that never reaches DMA
 * returns control to the host. The budget resets on every call into the interpreter. */
#ifndef PROTRACKTOR_USF_INSTRUCTION_BUDGET
#define PROTRACKTOR_USF_INSTRUCTION_BUDGET (8u * 1024u * 1024u)
#endif

#define PROTRACKTOR_USF_RUN(state, instruction) do { \
    unsigned remaining = PROTRACKTOR_USF_INSTRUCTION_BUDGET; \
    while (!(state)->stop && remaining != 0) { \
        --remaining; \
        instruction; \
    } \
    if (!(state)->stop) { \
        (state)->last_error = "USF emulator did not produce audio within its work limit"; \
        (state)->stop = 1; \
    } \
} while (0)

#endif
