// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later
//
// B85: the titles of files on the phone are read while music plays. Whether a decoder can be opened
// beside one that plays, and beside another being opened, is asked of the engine itself here, under
// ThreadSanitizer: three threads, each opening every file given, describing it and rendering a little.
//
// `--race` as the first argument makes every thread set up HivelyTracker's shared tables for itself, which
// the engine does once: the detector must object, or its silence about the rest says nothing.
//
// Built and run by `scripts/probe-decoders-together.sh`.

#include <atomic>
#include <fstream>
#include <iostream>
#include <iterator>
#include <thread>

#include "engine.h"

extern "C" void hvl_InitReplayer(void);

int main(int argc, char **argv) {
    const bool race = argc > 1 && std::string(argv[1]) == "--race";
    std::vector<protracktor::Companion> files, libraries;
    for (int i = race ? 2 : 1; i < argc; ++i) {
        std::ifstream in(argv[i], std::ios::binary);
        const std::string path = argv[i];
        // A library is no tune: a Nintendo 64 tune is given all of them and takes the one it names.
        auto &list = path.ends_with(".usflib") ? libraries : files;
        list.push_back({path.substr(path.find_last_of('/') + 1), std::vector<char>(std::istreambuf_iterator<char>(in), {})});
    }
    std::atomic<int> opened{0}, refused{0};
    auto work = [&](std::size_t offset, int blocks) {
        std::vector<float> out(2048 * 2);
        if (race) hvl_InitReplayer();
        for (std::size_t n = 0; n < files.size(); ++n) {
            const auto &[name, bytes] = files[(n + offset) % files.size()];
            std::string error;
            auto backend = protracktor::openBackend(std::vector<char>(bytes), name, error, libraries);
            if (!backend) { ++refused; if (!blocks) std::cerr << name << ": " << error << '\n'; continue; }
            ++opened;
            protracktor::describeOf(*backend);
            backend->durationSeconds();
            for (int i = 0; i < blocks; ++i) backend->render(44100, 2048, out.data());
        }
    };
    // Two that open one file after another, as the title pass and a tune being started; one that plays.
    std::thread titles(work, 0, 0), starts(work, files.size() / 2, 1), plays(work, files.size() / 3, 60);
    titles.join(); starts.join(); plays.join();
    std::cout << files.size() << " files: " << opened << " opened, " << refused << " refused\n";
    return opened == 0;
}
