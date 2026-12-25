// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

#include <iostream>
#include <stdexcept>
#include <functional>
#include <limits>
#include <future>
#include <atomic>
#include <thread>
#include <chrono>
#include "../../native/engine/player_oboe.cpp"

namespace protracktor {
// The engine's way out for a description, which converts a file's bytes to UTF-8. Here one letter,
// enough to tell a caller that asks it from one that hands out the decoder's own bytes.
std::string describeOf(const Backend &backend) {
    std::string out;
    for (const char c : backend.describe()) if (c == '\xE9') out += "\xC3\xA9"; else out += c;
    return out;
}
}

namespace {
void require(bool value, const char *why) { if (!value) throw std::runtime_error(why); }
thread_local std::vector<std::unique_ptr<std::string>> javaStrings;
jstring JNICALL captureJavaString(JNIEnv *, const char *text) {
    javaStrings.push_back(std::make_unique<std::string>(text));
    return reinterpret_cast<jstring>(javaStrings.back().get());
}
struct Decoder : Backend {
    double position = 12.0;
    int renders = 0, rewinds = 0, started = 0, subsong = 2, lastRate = 0;
    bool ended = false;
    float left = 1.0f, right = 1.0f;
    std::size_t frameLimit = std::numeric_limits<std::size_t>::max();
    std::size_t render(int sampleRate, std::size_t frames, float *out) override {
        ++renders;
        lastRate = sampleRate;
        if (ended) return 0;
        frames = std::min(frames, frameLimit);
        for (std::size_t i = 0; i < frames; ++i) {
            out[i * 2] = left;
            out[i * 2 + 1] = right;
        }
        position += 0.25;
        return frames;
    }
    bool canSeek() const override { return true; }
    void seek(double seconds) override { position = seconds; }
    void rewind() override { ++rewinds; position = 0.0; }
    double positionSeconds() const override { return position; }
    double durationSeconds() const override { return 100.0; }
    std::string describe() const override { return "test backend"; }
    int subsongCount() const override { return 4; }
    int currentSubsong() const override { return subsong; }
    bool selectSubsong(int value) override { subsong = value; return true; }
    void startedPlaying() override { ++started; }
};
struct Fixture {
    Decoder *decoder;
    Player player;
    Fixture() : Fixture(std::make_unique<Decoder>()) {}
    explicit Fixture(std::unique_ptr<Decoder> backend, int ownStart = -1)
        : decoder(backend.get()), player(std::move(backend), ownStart) {}
    std::shared_ptr<oboe::AudioStream> stream() { return oboe::TestDevice::streams.back(); }
};
}

int main() {
    int total = 0, failed = 0;
    auto check = [&](const char *name, const std::function<void()> &run) {
        oboe::TestDevice::reset();
        ++total;
        try { run(); std::cout << "✓ " << name << '\n'; }
        catch (const std::exception &e) { ++failed; std::cerr << "✗ " << name << ": " << e.what() << '\n'; }
    };
    check("rendering JNI metadata follows selection without opening audible playback", [] {
        struct Tunes : Decoder {
            std::string describe() const override { return "title\tTune " + std::to_string(subsong); }
        } decoder;
        JNINativeInterface_ functions{};
        functions.NewStringUTF = captureJavaString;
        JNIEnv environment{&functions};
        const auto handle = reinterpret_cast<jlong>(static_cast<Backend *>(&decoder));
        const auto first = Java_com_przunk_protracktor_engine_NativeEngine_nativeRenderDescribe(&environment, nullptr, handle);
        require(*reinterpret_cast<std::string *>(first) == "title\tTune 2", "initial rendering metadata lost");
        require(Java_com_przunk_protracktor_engine_NativeEngine_nativeRenderSelect(&environment, nullptr, handle, 1) == JNI_TRUE,
                "rendering selection rejected");
        const auto selected = Java_com_przunk_protracktor_engine_NativeEngine_nativeRenderDescribe(&environment, nullptr, handle);
        require(*reinterpret_cast<std::string *>(selected) == "title\tTune 1", "rendering metadata still describes another tune");
        require(oboe::TestDevice::streams.empty(), "metadata lookup opened audible output");
        javaStrings.clear();
    });
    check("rendering JNI metadata is converted as the player's is (RV-B018)", [] {
        struct Accented : Decoder {
            std::string describe() const override { return "title\tCaf\xE9"; }
        } decoder;
        JNINativeInterface_ functions{};
        functions.NewStringUTF = captureJavaString;
        JNIEnv environment{&functions};
        const auto text = Java_com_przunk_protracktor_engine_NativeEngine_nativeRenderDescribe(
            &environment, nullptr, reinterpret_cast<jlong>(static_cast<Backend *>(&decoder)));
        require(*reinterpret_cast<std::string *>(text) == "title\tCaf\xC3\xA9", "the decoder's raw bytes reached Java");
        javaStrings.clear();
    });
    check("normal start and render use the production Player", [] {
        Fixture f;
        require(f.player.start(), "initial start failed");
        f.stream()->render();
        require(f.player.positionSeconds() == 12.25, "position did not come from render");
        require(f.player.running(), "healthy stream not running");
    });
    check("the production builder registers a shared error callback", [] {
        Fixture f;
        f.player.start();
        require(f.stream()->error != nullptr, "no application error callback registered");
    });
    check("disconnection is not reported as a running stream or end of track", [] {
        Fixture f;
        f.player.start();
        f.stream()->fail();
        require(!f.player.running(), "stream existence was mistaken for callback activity");
        require(!f.player.isFinished(), "route error became a track ending");
    });
    check("explicit start replaces a disconnected stream without rewinding the decoder", [] {
        Fixture f;
        f.player.start();
        auto old = f.stream();
        old->render();
        old->fail();
        require(f.player.start(), "resume failed");
        require(oboe::TestDevice::streams.size() == 2, "start reused a dead stream");
        require(f.stream() != old, "stream identity unchanged");
        require(f.player.positionSeconds() == 12.25 && f.decoder->rewinds == 0, "decoder position reset");
        require(f.decoder->subsong == 2, "subsong changed");
    });
    check("healthy polling does not reopen audio or restart decoder work", [] {
        Fixture f;
        require(f.player.recoverOutput() == 0, "unstarted track recovered");
        f.player.start();
        require(f.player.recoverOutput() == 0, "healthy output recovered");
        require(oboe::TestDevice::streams.size() == 1 && f.decoder->started == 1, "healthy stream replaced");
    });
    check("the error thread only signals and the control poll performs stop close and reopen", [] {
        Fixture f;
        f.player.start();
        auto old = f.stream();
        old->fail();
        require(old->closes == 0 && old->stops == 0, "error callback raced control-thread close");
        require(oboe::TestDevice::streams.size() == 1, "error callback opened a stream");
        require(f.player.recoverOutput() == 1, "poll did not recover");
        require(old->closes == 1 && old->stops == 1, "old stream not closed exactly once");
        require(oboe::TestDevice::streams.size() == 2, "replacement stream missing");
    });
    check("JNI recovery preserves position subsong description duration and ducking gain", [] {
        Fixture f;
        f.player.start();
        f.player.setGain(0.25f);
        f.stream()->render();
        const auto text = f.player.describe();
        f.stream()->fail();
        const auto handle = reinterpret_cast<jlong>(&f.player);
        require(Java_com_przunk_protracktor_engine_NativeEngine_nativeRecoverOutput(nullptr, nullptr, handle) == 1,
                "JNI did not expose recovery");
        require(f.player.positionSeconds() == 12.25 && f.decoder->rewinds == 0, "position reset");
        require(f.decoder->subsong == 2 && f.player.describe() == text && f.player.durationSeconds() == 100,
                "track identity changed");
        require(f.decoder->started == 1, "recovery restarted decoder background work");
        auto samples = f.stream()->render();
        require(samples.front() == 0.25f && f.player.positionSeconds() == 12.5, "render/gain did not survive");
    });
    check("a disconnected state can be recovered before the delayed error callback runs", [] {
        Fixture f;
        f.player.start();
        auto old = f.stream();
        old->state = oboe::StreamState::Disconnected;
        require(f.player.recoverOutput() == 1, "state-only disconnection missed");
        old->fail();
        require(f.player.recoverOutput() == 0 && oboe::TestDevice::streams.size() == 2,
                "late old error damaged replacement");
    });
    check("manual pause after disconnection prevents automatic resume", [] {
        Fixture f;
        f.player.start();
        auto old = f.stream();
        old->fail();
        f.player.stop();
        old->fail();
        require(f.player.recoverOutput() == 0 && !f.player.running(), "pause was overridden");
        require(oboe::TestDevice::streams.size() == 1, "paused stream reopened");
    });
    check("late errors from a replaced stream cannot stop or reopen the current stream", [] {
        Fixture f;
        f.player.start();
        auto old = f.stream();
        old->fail();
        f.player.recoverOutput();
        old->error->onError(old.get(), oboe::Result::ErrorInternal);
        require(f.player.recoverOutput() == 0 && f.player.running(), "stale stream error accepted");
        require(oboe::TestDevice::streams.size() == 2, "stale error reopened current stream");
    });
    check("a shared callback can finish after Player destruction without retaining a Player pointer", [] {
        std::shared_ptr<oboe::AudioStream> old;
        {
            Fixture f;
            f.player.start();
            old = f.stream();
        }
        require(old->closes == 1, "Player destruction did not close output");
        require(old->error->onError(old.get(), oboe::Result::ErrorDisconnected), "error handling delegated back to Oboe");
        require(oboe::TestDevice::streams.size() == 1, "deleted Player resumed");
    });
    check("a natural ending is not output disconnection and never restarts the same tune", [] {
        Fixture f;
        f.player.start();
        f.decoder->ended = true;
        f.stream()->render();
        require(f.player.isFinished(), "natural ending lost");
        f.stream()->fail();
        require(f.player.recoverOutput() == 0, "finished tune recovered");
        require(oboe::TestDevice::streams.size() == 1, "finished tune reopened");
    });
    check("a seek after a natural ending restarts output from the poll, at the sought place (RV-B015)", [] {
        Fixture f;
        f.player.start();
        f.decoder->ended = true;
        f.stream()->render();
        require(f.player.isFinished(), "natural ending lost");
        // The seek lands before the poll noticed the end: the mark is cleared, the stream stays stopped.
        f.decoder->ended = false;
        f.player.seek(42.0);
        require(!f.player.isFinished(), "seek did not clear the end");
        require(f.player.recoverOutput() == 1, "stopped stream left silent");
        require(oboe::TestDevice::streams.size() == 2, "output not opened again");
        require(f.decoder->position == 42.0 && f.decoder->rewinds == 0, "restart lost the sought place");
        // And once playing again, the poll leaves it alone.
        require(f.player.recoverOutput() == 0 && oboe::TestDevice::streams.size() == 2, "a live stream was reopened");
    });
    check("non route errors close output and fail instead of advancing or automatically reopening", [] {
        Fixture f;
        f.player.start();
        auto old = f.stream();
        old->fail(oboe::Result::ErrorInternal);
        require(f.player.recoverOutput() == -1, "unrecoverable error hidden");
        require(old->closes == 1 && !f.player.isFinished(), "error did not close or became track ending");
        require(f.player.recoverOutput() == 0 && oboe::TestDevice::streams.size() == 1, "background retry continued");
    });
    check("failed reopen reports failure once and explicit Play can retry at the same position", [] {
        Fixture f;
        f.player.start();
        f.stream()->render();
        f.stream()->fail();
        oboe::TestDevice::openResult = oboe::Result::ErrorInternal;
        require(f.player.recoverOutput() == -1 && !f.player.running(), "open failure concealed");
        require(f.player.recoverOutput() == 0 && !f.player.isFinished(), "failure retried or ended track");
        oboe::TestDevice::openResult = oboe::Result::OK;
        require(f.player.start(), "manual retry failed");
        require(f.player.positionSeconds() == 12.25 && f.decoder->rewinds == 0, "retry reset position");
    });
    check("failed requestStart closes the replacement without leaving a phantom running stream", [] {
        Fixture f;
        f.player.start();
        f.stream()->fail();
        oboe::TestDevice::startResult = oboe::Result::ErrorInternal;
        require(f.player.recoverOutput() == -1 && !f.player.running(), "requestStart failure hidden");
        require(f.stream()->closes == 1 && f.player.recoverOutput() == 0, "failed replacement retained");
    });
    check("repeated route changes each use a fresh output and the newly granted device rate", [] {
        Fixture f;
        f.player.start();
        for (int rate : {44100, 48000, 32000}) {
            f.stream()->fail();
            oboe::TestDevice::rate = rate;
            require(f.player.recoverOutput() == 1, "subsequent route not recovered");
            f.stream()->render();
            require(f.decoder->lastRate == rate, "old output rate reused");
        }
        require(f.decoder->rewinds == 0 && f.decoder->started == 1, "route changes reset decoder");
    });
    check("a seek made during disconnection is retained rather than restoring the old published position", [] {
        Fixture f;
        f.player.start();
        f.stream()->fail();
        f.player.seek(70.0);
        require(f.player.recoverOutput() == 1 && f.player.positionSeconds() == 70.0, "seek overwritten by recovery");
        require(f.decoder->position == 70.0, "published position hid a decoder rewind");
        f.stream()->render();
        require(f.player.positionSeconds() == 70.25, "render resumed from a different seek position");
    });
    check("a subsong selection during disconnection starts only the requested subsong", [] {
        Fixture f;
        f.player.start();
        f.stream()->fail();
        f.player.requestSubsong(1);
        require(f.decoder->subsong == 1 && f.player.running(), "subsong stranded on dead output");
        require(f.player.recoverOutput() == 0 && oboe::TestDevice::streams.size() == 2, "subsong restarted twice");
    });
    check("Original is the default and preserves stereo samples including signed zero", [] {
        Fixture f;
        f.decoder->left = -0.0f;
        f.decoder->right = -0.625f;
        f.player.start();
        const auto samples = f.stream()->render();
        require(std::signbit(samples[0]) && samples[0] == 0.0f && samples[1] == -0.625f,
                "Original altered the source PCM");
    });
    check("Narrow through JNI retains half the original stereo width", [] {
        Fixture f;
        f.decoder->right = 0.0f;
        Java_com_przunk_protracktor_engine_NativeEngine_nativeSetStereoWidth(
            nullptr, nullptr, reinterpret_cast<jlong>(&f.player), 50);
        f.player.start();
        const auto samples = f.stream()->render();
        require(samples[0] == 0.75f && samples[1] == 0.25f, "Narrow did not mix 75/25");
    });
    check("balance to the right through JNI quietens the left and keeps the right (B72)", [] {
        Fixture f;
        f.decoder->left = 0.5f;
        f.decoder->right = 0.5f;
        Java_com_przunk_protracktor_engine_NativeEngine_nativeSetBalance(
            nullptr, nullptr, reinterpret_cast<jlong>(&f.player), 40);
        f.player.start();
        const auto samples = f.stream()->render();
        require(std::abs(samples[0] - 0.3f) < 1e-6f && samples[1] == 0.5f, "right 40 is not left at 60%");
    });
    check("balance to the left quietens the right; the far ends silence a side", [] {
        Fixture f;
        f.decoder->left = 0.5f;
        f.decoder->right = 0.5f;
        f.player.setBalance(-150); // clamped to -100
        f.player.start();
        const auto samples = f.stream()->render();
        require(samples[0] == 0.5f && samples[1] == 0.0f, "left 100 did not silence the right");
    });
    check("the centre leaves samples untouched, signed zero included", [] {
        Fixture f;
        f.decoder->left = -0.0f;
        f.decoder->right = -0.625f;
        f.player.setBalance(0);
        f.player.start();
        const auto samples = f.stream()->render();
        require(std::signbit(samples[0]) && samples[0] == 0.0f && samples[1] == -0.625f, "the centre altered PCM");
    });
    check("a change while playing ramps instead of jumping", [] {
        Fixture f;
        f.decoder->left = 1.0f;
        f.decoder->right = 1.0f;
        f.player.start();
        (void)f.stream()->render();
        f.player.setBalance(100);
        const auto samples = f.stream()->render();
        require(samples[0] > 0.9f && samples[0] < 1.0f, "the first frame after a change already jumped");
        for (std::size_t i = 2; i < samples.size(); i += 2)
            require(samples[i - 2] - samples[i] < 0.01f, "the left side fell faster than the ramp");
    });
    check("Mono sends a left-only signal equally to both ears", [] {
        Fixture f;
        f.decoder->right = 0.0f;
        f.player.setStereoWidth(0);
        f.player.start();
        const auto samples = f.stream()->render();
        require(samples[0] == 0.5f && samples[1] == 0.5f, "Mono did not average both channels");
    });
    check("Narrow and Mono also retain a right-only signal", [] {
        for (int width : {50, 0}) {
            Fixture f;
            f.decoder->left = 0.0f;
            f.player.setStereoWidth(width);
            f.player.start();
            const auto samples = f.stream()->render();
            require(samples[0] == (width == 50 ? 0.25f : 0.5f) &&
                    samples[1] == (width == 50 ? 0.75f : 0.5f), "right channel dropped or swapped");
        }
    });
    check("already mono source stays unchanged and mixing does not amplify full-scale signals", [] {
        for (int width : {100, 50, 0}) {
            Fixture f;
            f.player.setStereoWidth(width);
            f.player.start();
            const auto samples = f.stream()->render();
            require(samples[0] == 1.0f && samples[1] == 1.0f, "correlated channels amplified or attenuated");
        }
    });
    check("Mono averages opposite-phase channels instead of boosting or taking one side", [] {
        Fixture f;
        f.decoder->right = -1.0f;
        f.player.setStereoWidth(0);
        f.player.start();
        const auto samples = f.stream()->render();
        require(samples[0] == 0.0f && samples[1] == 0.0f, "Mono has incorrect opposite-phase behaviour");
    });
    check("changing mode while playing settles smoothly without opening or rewinding a track", [] {
        Fixture f;
        f.decoder->right = 0.0f;
        f.player.start();
        f.stream()->render();
        float previousLeft = 1.0f;
        for (int width : {50, 0, 100}) {
            f.player.setStereoWidth(width);
            const auto samples = f.stream()->render(480);
            const float expectedLeft = 0.5f + width / 200.0f;
            require(std::abs(samples[0] - previousLeft) < 0.003f, "first changed sample made an abrupt step");
            require(std::abs(samples[samples.size() - 2] - expectedLeft) < 0.00001f,
                    "new mode did not settle within 10ms");
            for (std::size_t i = 2; i < samples.size(); i += 2) {
                require(std::abs(samples[i] - samples[i - 2]) < 0.003f, "mode change made an abrupt step");
                require(samples[i] >= 0.0f && samples[i] <= 1.0f, "mix increased peak");
            }
            previousLeft = expectedLeft;
        }
        require(oboe::TestDevice::streams.size() == 1 && f.decoder->rewinds == 0 && f.decoder->started == 1,
                "mode change restarted playback");
        require(f.decoder->subsong == 2 && f.player.positionSeconds() == 13.0, "mode change changed tune or position");
    });
    check("the selected mix and ducking gain survive Bluetooth output recovery", [] {
        Fixture f;
        f.decoder->right = 0.0f;
        f.player.setStereoWidth(50);
        f.player.setGain(0.25f);
        f.player.start();
        f.stream()->render();
        f.stream()->fail();
        require(f.player.recoverOutput() == 1, "output did not recover");
        const auto samples = f.stream()->render();
        require(samples[0] == 0.1875f && samples[1] == 0.0625f, "mix or gain lost after recovery");
    });
    check("changing a paused mix does not resume or create output", [] {
        Fixture f;
        f.decoder->right = 0.0f;
        f.player.start();
        f.player.stop();
        f.player.setStereoWidth(0);
        require(!f.player.running() && oboe::TestDevice::streams.size() == 1, "mode selection resumed playback");
        f.player.start();
        const auto samples = f.stream()->render(480);
        require(samples[samples.size() - 2] == 0.5f && samples.back() == 0.5f, "resume ignored selected mix");
    });
    check("the final short buffer is mixed and its unrendered tail remains silent", [] {
        Fixture f;
        f.decoder->right = 0.0f;
        f.decoder->frameLimit = 2;
        f.player.setStereoWidth(0);
        f.player.start();
        const auto samples = f.stream()->render(8);
        require(samples[0] == 0.5f && samples[1] == 0.5f && samples[2] == 0.5f && samples[3] == 0.5f,
                "final frames not mixed");
        for (std::size_t i = 4; i < samples.size(); ++i) require(samples[i] == 0.0f, "end tail not silent");
        require(f.player.isFinished(), "mix hid EOF");
    });
    check("an unsupported JNI width safely falls back to Original", [] {
        for (int width : {-1, 25, 200}) {
            Fixture f;
            f.decoder->left = -0.5f;
            f.decoder->right = 0.75f;
            f.player.setStereoWidth(width);
            f.player.start();
            const auto samples = f.stream()->render();
            require(samples[0] == -0.5f && samples[1] == 0.75f, "unknown mode did not preserve source");
        }
    });
    check("mix transitions use the granted sample rate and also smooth a second target before settling", [] {
        for (int rate : {32000, 44100, 96000}) {
            Fixture f;
            oboe::TestDevice::rate = rate;
            f.decoder->right = 0.0f;
            f.player.start();
            f.stream()->render();
            f.player.setStereoWidth(0);
            const auto first = f.stream()->render(rate / 200); // half the transition time
            require(first[first.size() - 2] > 0.5f && first[first.size() - 2] < 1.0f,
                    "transition jumped instead of using the device rate");
            f.player.setStereoWidth(100);
            const auto back = f.stream()->render(rate / 100 + 1);
            require(std::abs(back[0] - first[first.size() - 2]) < 0.003f, "mid-ramp retarget jumped");
            require(back[back.size() - 2] == 1.0f && back.back() == 0.0f, "Original did not settle exactly");
        }
    });
    check("normalization JNI applies before independent focus ducking and survives Bluetooth", [] {
        Fixture f; f.decoder->left=.5f; f.decoder->right=.25f;
        Java_com_przunk_protracktor_engine_NativeEngine_nativeSetNormalization(nullptr,nullptr,
            reinterpret_cast<jlong>(&f.player),JNI_TRUE,20,-6,.5,JNI_TRUE,JNI_FALSE,0);
        f.player.setGain(.25f); f.player.start();
        const auto first=f.stream()->render();
        require(first[0]<.05f && first[0]>0,"normalization absent or silent");
        require(std::abs(first[0]-.5f*.25f*std::pow(10.f,-12.f/20.f))<1e-6,
            "JNI playback did not apply the -18 LUFS target before ducking");
        f.stream()->fail(); require(f.player.recoverOutput()==1,"route recovery failed");
        require(f.stream()->render()[0]==first[0],"route reset normalization");
        f.player.setGain(1); const auto restored=f.stream()->render();
        require(std::abs(restored[0]-first[0]*4)<1e-6,"focus gain replaced normalization");
        require(std::abs(restored[0]/restored[1]-2)<1e-5,"stereo balance changed");
    });
    check("cancelling whole-song analysis stops before the next decode block", [] {
        Decoder decoder;
        auto p=protracktor::analyseWholeSong(decoder,decoder.currentSubsong(),100,2000,5,
            [&] { return decoder.renders>=6; });
        require(decoder.renders==6 && !p.usable() && !p.complete,"cancelled analysis ran on or leaked a profile");
    });
    check("the whole-song measurement finds a peak the first twenty seconds miss (B74)", [] {
        // Quiet for a minute, one loud moment, then the end: the kind of track Maximised must not misjudge.
        struct LatePeak : Decoder {
            std::size_t done = 0;
            std::size_t render(int, std::size_t frames, float *out) override {
                const std::size_t total = 48000 * 70;
                if (done >= total) return 0;
                frames = std::min(frames, total - done);
                for (std::size_t i = 0; i < frames; ++i, ++done) {
                    const float v = done == 48000 * 60 ? .9f : .1f * float(((done / 40) % 2) * 2) - .1f;
                    out[i * 2] = v; out[i * 2 + 1] = v;
                }
                return frames;
            }
            int preferredSampleRate() const override { return 48000; }
        };
        LatePeak start, whole;
        const auto first = protracktor::analyseLoudness(start, start.currentSubsong(), 100);
        const auto all = protracktor::analyseWholeSong(whole, whole.currentSubsong(), 100);
        require(first.peak < .11 && !first.complete, "the prefix was not a prefix");
        require(std::abs(all.peak - .9) < 1e-6 && all.complete, "the whole song missed its peak or its end");
        require(protracktor::VolumeNormalizer::maximisedGainFor(all) < protracktor::VolumeNormalizer::maximisedGainFor(first),
            "the whole song did not lower the gain the start allowed");
    });
    check("Maximised through JNI uses the recurring peak and preserves stereo", [] {
        Fixture f; f.decoder->left=.2f; f.decoder->right=.1f;
        Java_com_przunk_protracktor_engine_NativeEngine_nativeSetNormalization(nullptr,nullptr,
            reinterpret_cast<jlong>(&f.player),JNI_TRUE,20,-20,.4,JNI_TRUE,JNI_TRUE,.35);
        f.player.start();
        f.stream()->render(480);
        const auto first=f.stream()->render();
        require(std::abs(first[0]-.2f*protracktor::VolumeNormalizer::maximisedCeiling/.35f)<1e-6f,"wrong adaptive gain");
        require(std::abs(first[0]/first[1]-2)<1e-5f,"stereo changed");
    });
    check("Maximised looks ahead across callbacks and drains a short final buffer", [] {
        Fixture f; f.decoder->left=.1f; f.decoder->right=.05f;
        f.player.setNormalization(true,{20,-20,.89,true,.7},true);
        f.player.start();
        const int delay=f.stream()->getSampleRate()/200;
        f.stream()->render(delay*2);
        f.decoder->left=.89f;
        f.decoder->frameLimit=1;
        const auto attack=f.stream()->render(delay);
        require(!f.player.isFinished() && attack[0]>attack[attack.size()-2]+.01f,"missing look-ahead");
        f.decoder->ended=true;
        const auto tail=f.stream()->render(8);
        require(f.player.isFinished() && tail[0]>.88f && tail[0]<=.891252f && tail[2]==0,
            "delayed last frame was lost or clipped");
    });
    check("Maximised clears buffered audio on seek and restart", [] {
        Fixture f; f.decoder->left=f.decoder->right=.5f;
        f.player.setNormalization(true,{20,-20,.5,true},true);
        f.player.start(); f.stream()->render(500);
        f.decoder->left=f.decoder->right=0;
        f.player.seek(4);
        require(f.stream()->render(500).front()==0,"seek leaked old audio");
        f.decoder->left=1; f.stream()->render(500);
        f.decoder->left=0; f.player.restart();
        require(f.stream()->render(500).front()==0,"restart leaked old audio");
    });
    check("whole-song corrections settle gradually in both directions without delaying peak protection", [] {
        for (bool max : {false,true}) for (double delta : {-3.,3.}) {
            Fixture f; f.decoder->left=f.decoder->right=.1f;
            const double level=max ? -14. : -18.;
            const double base=max ? protracktor::VolumeNormalizer::maximisedCeiling : .1;
            f.player.setNormalization(true,{20,level,base,false},max);
            f.player.start();
            const int rate=f.stream()->getSampleRate();
            require(std::abs(f.stream()->render(rate*2).back()-.1f)<1e-6,"wrong opening gain");
            f.player.setNormalization(true,{180,level-delta,max ? base/std::pow(10.,delta/20.) : base,true},max);
            const float early=f.stream()->render(rate/10).back();
            require(std::abs(early-.1f)<.003f,"profile replacement stepped in 100 ms");
            const double end=.1*std::pow(10.,delta/20.);
            const double progress=(f.stream()->render(rate).back()-.1)/(end-.1);
            require(progress>.2 && progress<.6,"no gradual correction");
            require(std::abs(f.stream()->render(rate*2).back()-end)<1e-5,"correction never settled");
            f.player.setNormalization(true,{200,level-6,.1,true},max);
            f.stream()->render(rate/10);
            f.decoder->left=2.f;
            const float limit=max ? protracktor::VolumeNormalizer::maximisedCeiling : protracktor::VolumeNormalizer::ceiling;
            const auto spike=f.stream()->render(rate/50);
            require(spike.back()<=limit+1e-6 && spike[spike.size()-2]<=limit+1e-6,"peak guard waited for the ramp");
            f.decoder->left=.1f;
            require(f.stream()->render(rate/4).back()<=(max ? .064f : .05f),"live attenuation waited for the ramp");
        }
    });
    check("a new subsong cannot inherit the previous tune's boost", [] {
        Fixture f; f.decoder->left=.01f; f.decoder->right=.01f;
        f.player.setNormalization(true,{20,-45,.01,true}); f.player.start();
        require(f.stream()->render()[0]>.03f,"fixture not boosted");
        f.player.requestSubsong(3);
        require(f.stream()->render()[0]<=.0051f,"new subsong inherited boost");
    });
    check("normalized final audio retains its sample bound and silent tail", [] {
        Fixture f; f.decoder->left=5; f.decoder->right=2.5; f.decoder->frameLimit=2;
        f.player.setNormalization(true,{20,-30,.01,false}); f.player.start();
        const auto data=f.stream()->render(8);
        for(float x:data) require(std::abs(x)<=protracktor::VolumeNormalizer::ceiling+1e-6,"peak escaped");
        for(std::size_t i=4;i<data.size();++i) require(data[i]==0,"EOF tail not silent");
        require(f.player.isFinished(),"EOF swallowed");
    });
    check("turning normalization Off settles to exact original PCM without reopening output", [] {
        Fixture f; f.decoder->left=.1f; f.decoder->right=-.1f;
        f.player.setNormalization(true,{20,-6,.5,true}); f.player.start();
        const auto first=f.stream()->render(); f.player.setNormalization(false,{});
        const auto transition=f.stream()->render(5000);
        require(std::abs(transition[0]-first[0])<.0001,"Off produced an abrupt gain jump");
        const auto bypass=f.stream()->render();
        require(bypass[0]==.1f && bypass[1]==-.1f,"Off not exact after settling");
        require(oboe::TestDevice::streams.size()==1 && f.decoder->rewinds==0,"setting reopened playback");
    });
    check("paused normalization settings neither start playback nor call length measurement", [] {
        Fixture f; f.player.setNormalization(true,{}); f.player.setNormalization(false,{});
        require(oboe::TestDevice::streams.empty() && f.decoder->started==0,"setting started audio");
    });
    check("changing stereo mix preserves the live trim while a new profile ramps in", [] {
        Fixture f; f.decoder->left=.1f; f.decoder->right=0;
        f.player.setNormalization(true,{20,-6,.5,true}); f.player.start();
        const auto before=f.stream()->render();
        f.player.setStereoWidth(0);
        f.player.setNormalization(true,{20,-29,.1,false});
        const auto transition=f.stream()->render(12000);
        require(std::abs(transition[0]-before[0])<.0001,"mix change jumped to the new gain");
        require(transition.back()>.09f,"new mix profile did not settle");
    });
    check("a profile for another stereo mode waits until that mode is actually rendered", [] {
        Fixture f; f.decoder->left=.1f; f.decoder->right=0;
        f.player.setNormalization(true,{20,-6,.5,true}); f.player.start(); f.stream()->render();
        // Model the callback seeing a width and a command from different control updates.
        f.player.setStereoWidth(0);
        f.player.setNormalization(true,{20,-29,.1,false});
        f.player.setStereoWidth(100);
        const auto original=f.stream()->render(12000);
        require(std::abs(original[original.size()-2]-.05f)<.0001,"wrong-mode profile was applied");
        f.player.setStereoWidth(0);
        const auto mono=f.stream()->render(12000);
        require(mono.back()>.09f,"matching cached command was lost after the width changed");
    });
    check("an initial mix can finish a whole-song measurement but a live mix change cannot", [] {
        for (int width : {0,50,100}) {
            Fixture f; f.decoder->left=.1f; f.decoder->right=.1f;
            f.player.setStereoWidth(width); f.player.setNormalization(true,{20,-23,.1,false});
            f.player.start(); f.decoder->frameLimit=24000; f.stream()->render(48000);
            const auto profile=f.player.normalizationProfile();
            require(profile.usable() && profile.complete,"initial stereo mode invalidated a complete measurement");
        }
        Fixture f; f.decoder->left=.1f; f.decoder->right=.1f;
        f.player.setNormalization(true,{20,-23,.1,false}); f.player.start(); f.stream()->render(24000);
        f.player.setStereoWidth(0); f.player.setNormalization(true,{20,-23,.1,false});
        f.decoder->frameLimit=24000; f.stream()->render(48000);
        const auto profile=f.player.normalizationProfile();
        require(profile.usable() && !profile.complete,"live mix change claimed a whole-song measurement");
    });
    check("bounded analysis drives a separate decoder without starting background measurements", [] {
        Decoder d; const auto p=protracktor::analyseLoudness(d,2,100,100,.5);
        require(p.seconds>=.49 && p.seconds<=.51 && !p.complete,"prefix marked complete or duration unbounded");
        require(d.started==0 && d.rewinds==0 && d.position>12,"analysis used playback lifecycle");
    });
    check("normalization controls and cache snapshots never wait behind an in-flight seek", [] {
        struct BusyDecoder: Decoder {
            std::promise<void> entered, release;
            void seek(double) override { entered.set_value(); release.get_future().wait(); }
        };
        auto backend=std::make_unique<BusyDecoder>(); auto* busy=backend.get(); Fixture f(std::move(backend));
        f.player.start(); auto seeking=std::async(std::launch::async,[&]{ f.player.seek(20); });
        busy->entered.get_future().wait();
        auto control=std::async(std::launch::async,[&]{
            f.player.setNormalization(true,{20,-20,.1,false}); f.player.setStereoWidth(0);
            return f.player.normalizationProfile().seconds;
        });
        const auto status=control.wait_for(std::chrono::milliseconds(200));
        busy->release.set_value(); seeking.get(); const auto seconds=control.get();
        require(status==std::future_status::ready && seconds==0,"UI waited for the decoder");
    });
    check("restart never rewinds beside a seek in flight, which gives way to it (RV-B011)", [] {
        struct SlowSeek: Decoder {
            std::atomic<int> inside{0}; std::atomic<bool> overlapped{false}; std::promise<void> entered;
            void seek(double) override {
                ++inside; entered.set_value();
                for (int i=0; i<500 && !(seekAbandoned && seekAbandoned()); ++i)
                    std::this_thread::sleep_for(std::chrono::milliseconds(10));
                --inside;
            }
            void rewind() override { if (inside.load()!=0) overlapped=true; Decoder::rewind(); }
        };
        auto backend=std::make_unique<SlowSeek>(); auto* slow=backend.get(); Fixture f(std::move(backend));
        f.player.start(); auto seeking=std::async(std::launch::async,[&]{ f.player.seek(20); });
        slow->entered.get_future().wait();
        const auto began=std::chrono::steady_clock::now();
        f.player.restart();
        const auto waited=std::chrono::steady_clock::now()-began;
        seeking.get();
        require(!slow->overlapped, "rewind ran inside the decoder beside a seek");
        require(slow->rewinds==1, "restart did not rewind");
        require(waited<std::chrono::seconds(1), "restart waited for the whole seek instead of abandoning it");
    });
    check("a subsong switch during a slow seek does not wait it out, nor run beside it (RV-B010)", [] {
        struct SlowSeek: Decoder {
            std::atomic<int> inside{0}; std::atomic<bool> overlapped{false}; std::promise<void> entered;
            void seek(double) override {
                ++inside; entered.set_value();
                for (int i=0; i<500 && !(seekAbandoned && seekAbandoned()); ++i)
                    std::this_thread::sleep_for(std::chrono::milliseconds(10));
                --inside;
            }
            bool selectSubsong(int index) override {
                if (inside.load()!=0) overlapped=true;
                return Decoder::selectSubsong(index);
            }
        };
        auto backend=std::make_unique<SlowSeek>(); auto* slow=backend.get(); Fixture f(std::move(backend));
        f.player.start(); auto seeking=std::async(std::launch::async,[&]{ f.player.seek(20); });
        slow->entered.get_future().wait();
        const auto began=std::chrono::steady_clock::now();
        f.player.requestSubsong(3);
        const auto waited=std::chrono::steady_clock::now()-began;
        seeking.get();
        require(!slow->overlapped, "the switch ran inside the decoder beside a seek");
        require(slow->subsong==3, "the switch did not land");
        require(waited<std::chrono::seconds(1), "the switch waited for the whole seek");
    });
    check("published Android metadata identifies the actual default subsong even without a backend text field", [] {
        Fixture f;
        require(f.player.describe().find("subsong\t2\n")!=std::string::npos,"initial subsong guessed as zero");
        f.player.requestSubsong(3);
        require(f.player.describe().find("subsong\t3\n")!=std::string::npos,"selected subsong metadata not refreshed");
        struct MessageDecoder: Decoder {
            std::string describe() const override { return "message\tNotes\nsubsong\t999"; }
        };
        Fixture withMessage(std::make_unique<MessageDecoder>());
        require(withMessage.player.describe()=="subsong\t2\nmessage\tNotes\nsubsong\t999",
            "metadata was appended inside a multiline message");
    });
    check("a file is moved to its first tune before the player exists, and says where it starts itself (C157)", [] {
        auto backend = std::make_unique<Decoder>();
        const int start = protracktor::startAtFirst(*backend);
        require(start == 2 && backend->subsong == 0, "a file starting at its third tune was not moved to its first");
        Fixture f(std::move(backend), start);
        require(oboe::TestDevice::streams.empty() && !f.player.running(), "moving there started the sound");
        require(f.player.describe().rfind("subsong\t0\nstart_subsong\t2\n", 0) == 0, "the file's own start is lost");
        // Already at its first, or opened past silent ones: nothing to move, and nothing to say.
        struct Later : Decoder { int firstSubsong() const override { return 2; } };
        auto silentFront = std::make_unique<Later>();
        require(protracktor::startAtFirst(*silentFront) == -1 && silentFront->subsong == 2, "went back to a silent tune");
        Fixture other(std::move(silentFront));
        require(other.player.describe().find("start_subsong") == std::string::npos, "said a start for a file at its own");
    });
    std::cout << total << " audio-host checks, " << failed << " failed\n";
    return total == 0 || failed > 0 ? 1 : 0;
}
