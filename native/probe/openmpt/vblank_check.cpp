// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

// B70: does load.mod_vblank_timing (native/patches/libopenmpt/0002) change a ProTracker module's
// timing? A synthetic M.K. module whose first row says F40: under CIA that is tempo 64, under
// VBlank speed 64 -- about 15 s against about 82 s for one 64-row pattern.
#include <libopenmpt/libopenmpt.hpp>
#include <cstdio>
#include <iostream>
#include <map>
#include <vector>

static std::vector<char> module() {
    std::vector<char> m(1084 + 1024, 0);
    std::snprintf(m.data(), 20, "b70 vblank check");
    m[950] = 1;      // song length: one order
    m[951] = 127;
    m[952] = 0;      // order 0 -> pattern 0
    m[1080] = 'M'; m[1081] = '.'; m[1082] = 'K'; m[1083] = '.';
    m[1084 + 2] = 0x0F;  // row 0, channel 1: effect F
    m[1084 + 3] = 0x40;  //   parameter 0x40 = 64
    return m;
}

static double seconds(const std::map<std::string, std::string> &ctls) {
    const auto m = module();
    openmpt::module mod(m.data(), m.size(), std::clog, ctls);
    return mod.get_duration_seconds();
}

int main() {
    const double cia = seconds({});
    const double off = seconds({{"load.mod_vblank_timing", "0"}});
    const double vbl = seconds({{"load.mod_vblank_timing", "1"}});
    std::printf("CIA (no ctl) %.2f s | ctl 0 %.2f s | ctl 1 (VBlank) %.2f s\n", cia, off, vbl);
    const bool ok = cia > 10 && cia < 20 && off == cia && vbl > 75 && vbl < 90;
    std::printf("%s\n", ok ? "PASS" : "FAIL");
    return ok ? 0 : 1;
}
