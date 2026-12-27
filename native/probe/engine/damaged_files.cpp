// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later
//
// What a damaged file does to the decoders. Each file given is opened as it is and then with bytes changed,
// cut out or missing, and driven as the app drives it: described, started, rendered, sought, its tunes changed.
//
// Every worker is a process of its own, so one that dies is an answer: the file that did it is kept in OUT,
// the detector's report beside it, and the work goes on with the next one. The same arguments damage the same
// bytes, so what is found can be run again:
//
//   damaged-files OUT ROUNDS JOBS FILE...    round 0 is the file as it is
//   damaged-files --one FILE [COMPANION...]  one file, in this process
//   damaged-files --sound FILE...            what each file sounds like and says, as one number a line: the same
//                                            before and after a correction, or the correction changed good files
//
// Built and run by `scripts/probe-damaged-files.sh`.

#include "engine.h"

#include <algorithm>
#include <chrono>
#include <csignal>
#include <cstdint>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <fstream>
#include <iterator>
#include <map>
#include <random>
#include <string>
#include <sys/mman.h>
#include <sys/stat.h>
#include <sys/wait.h>
#include <unistd.h>

using protracktor::Companion;

namespace {

constexpr double kTooLong = 40.0;  // seconds; the detector alone costs two or three times

double now() { return std::chrono::duration<double>(std::chrono::steady_clock::now().time_since_epoch()).count(); }

Companion load(const std::string &path) {
    std::ifstream in(path, std::ios::binary);
    return {path.substr(path.find_last_of('/') + 1), std::vector<char>(std::istreambuf_iterator<char>(in), {})};
}

/** A file that only goes with another. */
bool isPart(const std::string &name) { return name.ends_with(".usflib") || name.starts_with("smpl."); }

std::vector<char> damaged(const std::vector<char> &whole, std::uint32_t seed, int round) {
    std::vector<char> out = whole;
    if (round == 0 || out.size() < 8) return out;
    std::mt19937 random(seed * 7919u + static_cast<std::uint32_t>(round));
    auto below = [&](std::size_t n) { return n ? random() % n : 0; };
    // Half of the damage goes where the counts and offsets are.
    auto place = [&] { return random() % 2 ? below(std::min<std::size_t>(out.size(), 1100)) : below(out.size()); };
    static const unsigned char kEdges[] = {0x00, 0x01, 0x7f, 0x80, 0xfe, 0xff};
    switch (round % 6) {
        case 0: out.resize(1 + below(out.size())); break;
        case 1: for (int n = 1 + below(8); n > 0; --n) out[place()] ^= static_cast<char>(1u << below(8)); break;
        case 2: for (int n = 1 + below(6); n > 0; --n) out[place()] = static_cast<char>(kEdges[below(6)]); break;
        case 3: {  // a count or an offset of two or four bytes at its limits
            const std::size_t at = place() & ~std::size_t{1}, size = random() % 2 ? 2 : 4;
            for (std::size_t i = at; i < std::min(at + size, out.size()); ++i) out[i] = static_cast<char>(kEdges[below(6)]);
            break;
        }
        case 4: {  // a piece missing, or in twice
            const std::size_t at = place(), size = 1 + below(std::min<std::size_t>(out.size() - at, 600));
            if (random() % 2) out.erase(out.begin() + at, out.begin() + at + size);
            else { const std::vector<char> piece(out.begin() + at, out.begin() + at + size); out.insert(out.begin() + at, piece.begin(), piece.end()); }
            break;
        }
        default: {  // a stretch of noise
            const std::size_t at = place(), size = 1 + below(std::min<std::size_t>(out.size() - at, 64));
            for (std::size_t i = at; i < at + size; ++i) out[i] = static_cast<char>(random());
        }
    }
    return out;
}

/** True when a decoder took it. */
bool drive(const Companion &file, const std::vector<Companion> &parts) {
    std::string error;
    auto tune = protracktor::openBackend(std::vector<char>(file.bytes), file.name, error, parts);
    if (!tune) return false;
    constexpr std::size_t kFrames = 2048;
    std::vector<float> out(kFrames * 2);
    const int rate = tune->preferredSampleRate() ? tune->preferredSampleRate() : 48000;
    auto play = [&](int blocks) { for (int i = 0; i < blocks; ++i) if (tune->render(rate, kFrames, out.data()) < kFrames) break; };
    protracktor::describeOf(*tune);
    tune->durationSeconds();
    protracktor::startAtFirst(*tune);
    play(40);
    if (tune->canSeek()) { tune->seek(6.0); play(4); tune->seek(1.0); play(2); }
    if (const int tunes = tune->subsongCount(); tunes > 1) { tune->selectSubsong(tunes - 1); play(6); tune->selectSubsong(tunes / 2); play(2); }
    tune->rewind();
    play(4);
    protracktor::describeOf(*tune);
    return true;
}

/** An exception ends a tune in the app, not the app (`guarded` in player_oboe.cpp). */
bool opened(const Companion &file, const std::vector<Companion> &parts) {
    try { return drive(file, parts); } catch (...) { return false; }
}

/** The sound and the words of an undamaged file, folded into a number. */
std::uint64_t soundOf(const Companion &file, const std::vector<Companion> &parts) {
    std::string said;
    auto tune = protracktor::openBackend(std::vector<char>(file.bytes), file.name, said, parts);
    std::uint64_t sum = 1469598103934665603ull;
    auto add = [&](const void *data, std::size_t size) {
        for (std::size_t i = 0; i < size; ++i) sum = (sum ^ static_cast<const unsigned char *>(data)[i]) * 1099511628211ull;
    };
    add(said.data(), said.size());
    if (!tune) return sum;
    constexpr std::size_t kFrames = 2048;
    std::vector<float> out(kFrames * 2);
    const int rate = tune->preferredSampleRate() ? tune->preferredSampleRate() : 48000;
    auto play = [&](int blocks) {
        for (int i = 0; i < blocks; ++i) {
            const std::size_t got = tune->render(rate, kFrames, out.data());
            add(out.data(), got * 2 * sizeof(float));
            if (got < kFrames) break;
        }
    };
    const std::string words = protracktor::describeOf(*tune);
    add(words.data(), words.size());
    const double seconds = tune->durationSeconds();
    add(&seconds, sizeof seconds);
    play(600);  // some 25 seconds
    if (const int tunes = tune->subsongCount(); tunes > 1) { tune->selectSubsong(tunes - 1); play(120); }
    if (tune->canSeek()) { tune->seek(40.0); play(60); }
    return sum;
}

struct Desk { volatile long task; volatile double since; volatile long done, taken; };

}  // namespace

int main(int argc, char **argv) {
    // UADE's paths, as they come from Kotlin on the phone. Without them nothing is asked of it.
    if (const char *core = std::getenv("UADE_CORE_FILE"), *base = std::getenv("UADE_BASE_DIR"), *scratch = std::getenv("UADE_SCRATCH_DIR");
        core && base && scratch) protracktor::setUadePaths(core, base, scratch);
    if (argc > 2 && std::string(argv[1]) == "--one") {
        std::vector<Companion> parts;
        for (int i = 3; i < argc; ++i) parts.push_back(load(argv[i]));
        std::puts(opened(load(argv[2]), parts) ? "taken" : "refused");
        return 0;
    }
    if (argc > 2 && std::string(argv[1]) == "--sound") {
        std::vector<Companion> files, parts;
        for (int i = 2; i < argc; ++i) { auto file = load(argv[i]); (isPart(file.name) ? parts : files).push_back(std::move(file)); }
        for (const auto &file : files) std::fprintf(stderr, "SOUND %016llx %s\n", static_cast<unsigned long long>(soundOf(file, parts)), file.name.c_str());
        return 0;
    }
    if (argc < 5) { std::fputs("damaged-files OUT ROUNDS JOBS FILE...\n", stderr); return 2; }
    const std::string out = argv[1];
    const long rounds = std::atol(argv[2]);
    const int jobs = std::atoi(argv[3]);
    std::vector<Companion> files, parts;
    for (int i = 4; i < argc; ++i) { auto file = load(argv[i]); (isPart(file.name) ? parts : files).push_back(std::move(file)); }
    const long tasks = rounds * static_cast<long>(files.size());

    auto *desks = static_cast<Desk *>(mmap(nullptr, sizeof(Desk) * jobs, PROT_READ | PROT_WRITE, MAP_SHARED | MAP_ANONYMOUS, -1, 0));
    std::map<pid_t, int> workers;
    auto hire = [&](int seat, long from) {
        desks[seat].since = now();  // the time of the one before is not its own
        const pid_t pid = fork();
        if (pid) { workers[pid] = seat; return; }
        std::freopen("/dev/null", "w", stdout);  // some decoders talk
        for (long task = from; task < tasks; task += jobs) {
            desks[seat].since = now();
            desks[seat].task = task;
            const std::size_t f = static_cast<std::size_t>(task) % files.size();
            const Companion file{files[f].name, damaged(files[f].bytes, static_cast<std::uint32_t>(f), static_cast<int>(task / files.size()))};
            if (opened(file, parts)) desks[seat].taken = desks[seat].taken + 1;
            desks[seat].done = desks[seat].done + 1;
        }
        _exit(0);
    };
    for (int seat = 0; seat < jobs; ++seat) { desks[seat] = {}; desks[seat].since = now(); hire(seat, seat); }

    long bad = 0;
    while (!workers.empty()) {
        int status = 0;
        const pid_t pid = waitpid(-1, &status, WNOHANG);
        if (pid <= 0) {
            for (const auto &[id, seat] : workers) if (now() - desks[seat].since > kTooLong) kill(id, SIGKILL);
            usleep(20000);
            continue;
        }
        const int seat = workers[pid];
        workers.erase(pid);
        if (WIFEXITED(status) && WEXITSTATUS(status) == 0) continue;
        const long task = desks[seat].task;
        const std::size_t f = static_cast<std::size_t>(task) % files.size();
        const long round = task / static_cast<long>(files.size());
        const bool hung = WIFSIGNALED(status) && WTERMSIG(status) == SIGKILL;
        const std::string kept = "r" + std::to_string(round) + "-" + files[f].name;
        const std::string folder = out + "/" + std::to_string(pid);
        mkdir(folder.c_str(), 0755);
        const auto bytes = damaged(files[f].bytes, static_cast<std::uint32_t>(f), static_cast<int>(round));
        std::ofstream(folder + "/" + files[f].name, std::ios::binary).write(bytes.data(), static_cast<std::streamsize>(bytes.size()));
        std::printf("%s\tpid %d\t%s\n", hung ? "HUNG" : "DIED", pid, kept.c_str());
        std::fflush(stdout);
        ++bad;
        hire(seat, task + jobs);
    }
    long done = 0, taken = 0;
    for (int seat = 0; seat < jobs; ++seat) { done += desks[seat].done; taken += desks[seat].taken; }
    std::printf("%zu files, %ld openings: %ld taken, %ld refused, %ld died or hung\n", files.size(), done + bad, taken, done - taken, bad);
    return bad != 0;
}
