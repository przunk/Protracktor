// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

/* Counts what libuade's own teardown closes (`docs/STATUS.md` C159).
 *
 * Spawns with `uade_arch_spawn` and tears down with `uade_arch_kill_and_wait_uadecore`, as every
 * UADE tune does, and watches `close`. A close that finds nothing open is the defect: in the app
 * another thread may have been given that number a moment before.
 *
 *   close-once <teardowns>      prints "<teardowns> <closes> <closes that found nothing>"
 */
#define _GNU_SOURCE
#include <dlfcn.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/types.h>
#include <unistd.h>

#include <uade/uadeipc.h>

extern int uade_arch_spawn(struct uade_ipc *, pid_t *, const char *, const int *);
extern void uade_arch_kill_and_wait_uadecore(struct uade_ipc *, pid_t *);

/* The rest of libuade, which these two do not need. */
void uade_warning(const char *format, ...) { (void) format; }
void uade_die(const char *format, ...) { (void) format; _exit(1); }
void uade_file_free(void *file) { (void) file; }

static int watching, closes, nothing;

int close(int fd) {
    static int (*real)(int);
    if (!real) real = dlsym(RTLD_NEXT, "close");
    const int result = real(fd);
    if (watching) {
        ++closes;
        if (result != 0) ++nothing;
    }
    return result;
}

int main(int argc, char **argv) {
    const int teardowns = argc > 1 ? atoi(argv[1]) : 50;
    for (int i = 0; i < teardowns; ++i) {
        struct uade_ipc ipc;
        memset(&ipc, 0, sizeof ipc);
        pid_t pid = 0;
        if (uade_arch_spawn(&ipc, &pid, "true", NULL) != 0) return 2;
        watching = 1;
        uade_arch_kill_and_wait_uadecore(&ipc, &pid);
        watching = 0;
    }
    printf("%d %d %d\n", teardowns, closes, nothing);
    return 0;
}
