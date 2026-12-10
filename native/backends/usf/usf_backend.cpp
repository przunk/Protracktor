// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

#include "usf_backend.h"

#include <usf/usf.h>

#include <algorithm>
#include <array>
#include <cmath>
#include <cstdlib>
#include <map>
#include <span>
#include <sstream>
#include <stdexcept>
#include <string_view>

namespace protracktor {
namespace {

constexpr std::size_t kMaxLibraries = 16;
constexpr std::size_t kMaxTagBytes = 64 * 1024;
constexpr uint32_t kSra = 0x34365253;
constexpr uint32_t kMaxRom = 64 * 1024 * 1024;
constexpr uint32_t kSaveStateSize = 0x80275c;
constexpr std::size_t kBlock = 1024;

uint32_t little32(std::span<const char> bytes, std::size_t offset) {
    uint32_t result = 0;
    for (unsigned int i = 0; i < 4; ++i) {
        result |= uint32_t(static_cast<unsigned char>(bytes[offset + i])) << (8 * i);
    }
    return result;
}

std::string_view trim(std::string_view value) {
    const auto first = value.find_first_not_of(" \t\r");
    if (first == std::string_view::npos) return {};
    return value.substr(first, value.find_last_not_of(" \t\r") - first + 1);
}

std::string lower(std::string_view text) {
    std::string result(text);
    for (char &c : result) if (c >= 'A' && c <= 'Z') c += 'a' - 'A';
    return result;
}

using Tags = std::map<std::string, std::string>;

struct UsfFile {
    std::span<const char> section;
    Tags tags;

    explicit UsfFile(const std::vector<char> &bytes) {
        if (bytes.size() < 16 || !recognisesUsf(bytes)) throw std::runtime_error("invalid USF header");
        const auto reserved = little32(bytes, 4);
        const auto program = little32(bytes, 8);
        if (reserved > bytes.size() - 16 || program != 0) {
            throw std::runtime_error("invalid USF section lengths");
        }
        section = std::span(bytes).subspan(16, reserved);
        std::string_view text(bytes.data() + 16 + reserved, bytes.size() - 16 - reserved);
        if (!text.starts_with("[TAG]")) return;
        if (text.size() > kMaxTagBytes) throw std::runtime_error("USF tags are too large");
        text.remove_prefix(5);
        text = text.substr(0, text.find('\0'));
        while (!text.empty()) {
            const auto end = text.find_first_of("\r\n");
            const auto line = text.substr(0, end);
            const auto equals = line.find('=');
            if (equals != std::string_view::npos) {
                const auto key = lower(trim(line.substr(0, equals)));
                if (!key.empty()) tags.try_emplace(key, trim(line.substr(equals + 1)));
            }
            if (end == std::string_view::npos) break;
            text.remove_prefix(end + 1);
        }
    }

    std::string_view tag(const std::string &key) const {
        const auto it = tags.find(key);
        return it == tags.end() ? std::string_view{} : it->second;
    }

    std::vector<std::string> libraries() const {
        std::vector<std::string> names;
        for (std::size_t i = 1; i <= kMaxLibraries + 1; ++i) {
            const auto value = tag(i == 1 ? "_lib" : "_lib" + std::to_string(i));
            if (value.empty()) {
                if (i == 1) continue;
                break;
            }
            // Libraries are siblings of the selected track. Never pass a path or URL to a host.
            if (i > kMaxLibraries || value.size() > 255 || value == "." || value == ".." ||
                value.find_first_of("/\\:") != std::string_view::npos ||
                std::any_of(value.begin(), value.end(), [](unsigned char c) { return c < 32 || c == 127; })) {
                throw std::runtime_error("invalid USF library name");
            }
            names.emplace_back(value);
        }
        return names;
    }
};

// LazyUSF2 overlays sparse ROM and save-state patches. Check every range before handing it over.
void validateSection(std::span<const char> data) {
    const auto take = [&]() {
        if (data.size() < 4) throw std::runtime_error("incomplete USF section");
        const auto word = little32(data, 0);
        data = data.subspan(4);
        return word;
    };
    for (const uint32_t limit : {kMaxRom, kSaveStateSize}) {
        if (take() != kSra) continue;
        for (auto length = take(); length != 0; length = take()) {
            const auto start = take();
            if (start > limit || length > limit - start || length > data.size()) {
                throw std::runtime_error("invalid USF patch range");
            }
            data = data.subspan(length);
        }
    }
}

double parseTime(std::string_view tag) {
    if (tag.empty() || tag.find_first_not_of("0123456789:.,") != std::string_view::npos) return 0;
    double seconds = 0;
    for (std::size_t fields = 0; fields < 3; ++fields) {
        const auto colon = tag.find(':');
        std::string field(tag.substr(0, colon));
        std::replace(field.begin(), field.end(), ',', '.');
        char *end = nullptr;
        const auto value = std::strtod(field.c_str(), &end);
        if (field.empty() || *end != '\0') return 0;
        seconds = seconds * 60 + value;
        if (colon == std::string_view::npos) return seconds <= 86400 ? seconds : 0;
        tag.remove_prefix(colon + 1);
    }
    return 0;
}

class UsfBackend final : public Backend {
public:
    UsfBackend(const std::vector<char> &bytes, const std::string &name,
               const std::vector<Companion> &companions)
        : state_(std::malloc(usf_get_state_size()), std::free) {
        if (!state_) throw std::bad_alloc();
        const UsfFile track(bytes);
        usf_clear(state_.get());
        try {
            std::vector<std::string> stack{lower(name)};
            load(track, companions, stack);
            usf_set_compare(state_.get(), tags_.contains("_enablecompare"));
            usf_set_fifo_full(state_.get(), tags_.contains("_enablefifofull"));
            usf_set_hle_audio(state_.get(), 1);
            if (const char *error = usf_render(state_.get(), nullptr, 0, nullptr)) {
                throw std::runtime_error(error);
            }
        } catch (...) {
            usf_shutdown(state_.get());
            throw;
        }
        length_ = parseTime(tag("length"));
        fade_ = parseTime(tag("fade"));
    }

    ~UsfBackend() override { usf_shutdown(state_.get()); }

    std::size_t render(int sampleRate, std::size_t frames, float *out) override {
        if (sampleRate <= 0) return 0;
        sampleRate_ = sampleRate;
        const double end = durationSeconds();
        if (end > 0) {
            const auto left = std::max(0.0, std::round((end - position_) * sampleRate));
            if (left < frames) frames = static_cast<std::size_t>(left);
        }
        std::array<int16_t, kBlock * 2> samples;
        for (std::size_t done = 0; done < frames;) {
            const auto count = std::min(frames - done, kBlock);
            if (const char *error = usf_render_resampled(state_.get(), samples.data(), count, sampleRate)) {
                throw std::runtime_error(error);
            }
            if (out) {
                for (std::size_t i = 0; i < count; ++i) {
                    const double time = position_ + static_cast<double>(i) / sampleRate;
                    const float gain = end > 0 && fade_ > 0 && time >= length_
                        ? static_cast<float>(std::clamp((end - time) / fade_, 0.0, 1.0)) : 1.0f;
                    out[(done + i) * 2] = (samples[i * 2] / 32768.0f) * gain;
                    out[(done + i) * 2 + 1] = (samples[i * 2 + 1] / 32768.0f) * gain;
                }
            }
            position_ += static_cast<double>(count) / sampleRate;
            done += count;
        }
        return frames;
    }

    bool canSeek() const override { return true; }
    bool canStepSeek() const override { return true; }
    void seek(double seconds) override {
        if (!std::isfinite(seconds)) return;
        const double target = seekTarget(seconds);
        while (!(seekAbandoned && seekAbandoned()) && !seekStep(target, kBlock)) {}
    }

    bool seekStep(double seconds, std::size_t maxFrames) override {
        if (!std::isfinite(seconds)) return true;
        const double target = seekTarget(seconds);
        // A rounded position can land half a sample past the target. Rewind only for a new seek
        // behind that tolerance, otherwise a repeated step would restart the emulator.
        if (target + 0.5 / sampleRate_ < position_) rewind();
        const auto frames = static_cast<std::size_t>(std::llround(std::max(0.0, target - position_) * sampleRate_));
        const auto step = std::min(frames, maxFrames);
        return step == 0 || render(sampleRate_, step, nullptr) < step || step == frames;
    }
    void rewind() override {
        usf_restart(state_.get());
        position_ = 0;
    }
    double positionSeconds() const override { return position_; }
    double durationSeconds() const override { return length_ > 0 ? length_ + fade_ : 0; }

    std::string describe() const override {
        std::ostringstream text;
        text << "format\tNintendo 64 (USF)\nseekable\t1\n";
        for (const char *key : {"title", "artist", "game", "copyright", "year", "genre"}) {
            text << key << '\t' << tag(key) << '\n';
        }
        const auto dumper = tag("dumper");
        text << "dumper\t" << (dumper.empty() ? tag("usfby") : dumper) << '\n';
        text << "message\t" << tag("comment");
        return text.str();
    }

private:
    double seekTarget(double seconds) const {
        const double duration = durationSeconds();
        return std::clamp(seconds, 0.0, duration > 0 ? duration : 86400.0);
    }

    std::string_view tag(const char *key) const {
        const auto it = tags_.find(key);
        return it == tags_.end() ? std::string_view{} : it->second;
    }

    void load(const UsfFile &file, const std::vector<Companion> &companions, std::vector<std::string> &stack) {
        const auto names = file.libraries();
        const auto loadLibrary = [&](const std::string &name) {
            const auto key = lower(name);
            if (stack.size() > kMaxLibraries || ++loaded_ > kMaxLibraries ||
                std::find(stack.begin(), stack.end(), key) != stack.end()) {
                throw std::runtime_error("cyclic or excessive USF library references");
            }
            const auto found = std::find_if(companions.begin(), companions.end(), [&](const auto &entry) {
                return lower(entry.name) == key;
            });
            if (found == companions.end()) throw std::runtime_error("missing USF library: " + name);
            stack.push_back(key);
            load(UsfFile(found->bytes), companions, stack);
            stack.pop_back();
        };
        const bool primary = !file.tag("_lib").empty();
        if (primary) loadLibrary(names.front());
        if (!file.section.empty()) {
            validateSection(file.section);
            if (usf_upload_section(state_.get(), reinterpret_cast<const uint8_t *>(file.section.data()),
                                   file.section.size()) != 0) {
                throw std::runtime_error("could not load USF section");
            }
        }
        for (std::size_t i = primary ? 1 : 0; i < names.size(); ++i) loadLibrary(names[i]);
        for (const auto &[key, value] : file.tags) tags_.insert_or_assign(key, value);
    }

    std::unique_ptr<void, decltype(&std::free)> state_;
    Tags tags_;
    std::size_t loaded_ = 0;
    int sampleRate_ = 44100;
    double length_ = 0;
    double fade_ = 0;
    double position_ = 0;
};

} // namespace

bool recognisesUsf(const std::vector<char> &bytes) {
    return bytes.size() >= 4 && std::string_view(bytes.data(), 4) == "PSF\x21";
}

std::vector<std::string> usfLibraryNames(const std::vector<char> &bytes) {
    return recognisesUsf(bytes) ? UsfFile(bytes).libraries() : std::vector<std::string>{};
}

std::unique_ptr<Backend> openUsf(const std::vector<char> &bytes, const std::string &name,
                                 const std::vector<Companion> &companions) {
    return std::make_unique<UsfBackend>(bytes, name, companions);
}

} // namespace protracktor
