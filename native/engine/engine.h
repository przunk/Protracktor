// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later

// The part of the engine that is not Android's: what a decoder looks like, and how one is chosen.
//
// **This header exists because the audio host is not the only one there will be.** `engine.cpp`
// holds seven decoders, a registry and the dispatch that picks between them, and none of that knows
// what a phone is; `player_oboe.cpp` holds the one class that talks to Oboe and the fifteen JNI
// functions above it. Splitting them along this line was measured before it was done: of 1,868
// lines, the Android-bound part was one class and one `extern "C"` block.
//
// `docs/PLAN_WEB.md` §13 S0 is why it happened now. A second host -- an `AudioWorkletProcessor`
// with the same shape as `onAudioReady` -- can include this and link the same backends, and the
// alternative was forking the engine, which is a worse project.

#pragma once

#include <cstddef>
#include <functional>
#include <memory>
#include <string>
#include <vector>

namespace protracktor {


/**
 * One decoder, seen the same way whatever it is underneath.
 *
 * Everything the player needs to know is asked, not assumed -- especially [canSeek]. libopenmpt can
 * move to a position; sc68 emulates a 68000 and cannot, because there is no way back except running
 * the machine again from the start. A UI that offers a control the backend cannot honour is a UI
 * that lies (docs/ARCHITECTURE.md §5).
 */
class Backend {
public:
    virtual ~Backend() = default;

    /** Renders interleaved stereo floats. Returns frames produced; fewer than asked means the end. */
    virtual std::size_t render(int sampleRate, std::size_t frames, float *out) = 0;

    virtual bool canSeek() const = 0;
    virtual void seek(double seconds) = 0;

    /** Some emulators can yield between seek steps. The web host runs one step per callback. */
    virtual bool canStepSeek() const { return false; }
    virtual bool seekStep(double seconds, std::size_t) { seek(seconds); return true; }

    /**
     * Asked, by a seek that takes time, whether it is still wanted (Q11). A SID or an SNDH seeks by
     * running its machine to the place -- seconds on a long SID -- and a newer seek asked meanwhile
     * makes the rest of this one pointless: the owner clicked ten times in a second and heard
     * music ten seconds later. The host sets this before a seek; empty means "always wanted".
     */
    std::function<bool()> seekAbandoned;
    virtual void rewind() = 0;
    virtual double positionSeconds() const = 0;
    virtual double durationSeconds() const = 0;
    virtual std::string describe() const = 0;

    /** 0 means "whatever the device prefers". Non-zero backends are resampled by Oboe if need be. */
    virtual int preferredSampleRate() const { return 0; }

    /** How many tunes are inside. One for a format that holds one. */
    virtual int subsongCount() const { return 1; }

    /**
     * Plays subsong [index], counted from **zero**.
     *
     * Zero-based at this boundary whatever the library underneath does -- sc68 numbers its tracks
     * from one, and letting that leak upwards would put an off-by-one in every caller instead of in
     * one conversion here. Returns whether the switch happened.
     */
    virtual bool selectSubsong(int index) { return index == 0; }

    /**
     * Which subsong is playing, zero-based.
     *
     * Almost always zero, and `GmeBackend` is why this exists at all: HES and KSS files routinely
     * hold nothing at track 0, so it opens at the first track with sound in it and the rest of the
     * app has to be told where that was.
     */
    virtual int currentSubsong() const { return 0; }

    /**
     * The first subsong worth playing, zero-based: where a file played from first to last begins.
     *
     * Not where it opened. A SID or a SAP names a start song, which may be its last (C157); a decoder that
     * walks past silent tunes at the front to open answers the one it stopped at.
     */
    virtual int firstSubsong() const { return 0; }

    /**
     * Called by the host when this tune starts playing, and never by a scan or a metadata pass.
     *
     * For work worth doing only for a tune somebody is listening to. `UadeBackend` is why it
     * exists: an Amiga tune states no length, and finding it means running a second emulator to
     * the end -- a few seconds of a core per tune, which a folder scan opening hundreds of files
     * has no business paying for.
     */
    virtual void startedPlaying() {}

    /**
     * Whether [durationSeconds] may go from zero to a real value while the tune plays.
     *
     * The host publishes a length when a tune opens and when a subsong changes, because for most
     * backends it cannot change otherwise and asking is not cheap. A backend that learns its
     * length later says so, and the host keeps asking until it has one. Must be cheap: it is asked
     * from the audio callback.
     */
    virtual bool durationArrivesLater() const { return false; }

    /**
     * Each subsong's length where the host already knows it from a database, zero-based, zero for
     * a subsong it does not know.
     *
     * Said before [startedPlaying]. `UadeBackend` then works out only what is missing: songdb has
     * the length of every Amiga tune the app offers, and running a second emulator to the end to
     * learn a number already on the phone is a few seconds of a core for nothing (A52). Per subsong
     * rather than all-or-nothing, because what is known often is not all of it -- songdb has no
     * length for a subsong that makes no sound, and a length learnt by playing covers only the
     * subsongs somebody has heard.
     */
    virtual void knownLengths(const std::vector<double> &) {}
};

/**
 * Moves a file just opened to its first tune, for playing it from first to last (C157). Answers the
 * tune the file itself starts at when that was another one, and -1 when it opened at its first.
 */
inline int startAtFirst(Backend &backend) {
    const int start = backend.currentSubsong();
    const int first = backend.firstSubsong();
    return start > first && first < backend.subsongCount() && backend.selectSubsong(first) ? start : -1;
}

/**
 * Another file belonging to the same song.
 *
 * **Because a song is not always a file.** TFMX is `mdat.name` beside `smpl.name`, and a dozen
 * other Amiga formats name a sample set the replay routine loads while it plays. A USF track may
 * name several libraries containing shared ROM and save-state data.
 *
 * The caller finds them -- it is the only side that knows whether the neighbours are a folder, an
 * archive or a catalogue -- and the engine only writes them where the decoder will look.
 */
struct Companion {
    std::string name;
    std::vector<char> bytes;
};

/**
 * Opens [bytes] with whichever backend claims them, or returns null and fills [error].
 *
 * The order matters and is documented at the definition: name-claimed formats first, then content
 * magic, then the general trackers, because several formats are told apart only by extension and
 * several others only by their first four bytes.
 *
 * [companions] are the other files of a multifile song and are used by UADE and USF.
 */
/**
 * What the file's source knows about playing it that the file cannot say (B70). Only libopenmpt
 * reads it: [vblank] plays a ProTracker module with VBlank timing instead of CIA, the way AMP
 * measured it was written.
 */
struct OpenHints {
    bool vblank = false;
};

std::unique_ptr<Backend> openBackend(std::vector<char> bytes, const std::string &name,
                                     std::string &error,
                                     std::vector<Companion> companions = {},
                                     OpenHints hints = {});

/**
 * Which decoders this build carries, and at which versions.
 *
 * An index is filtered at build time to what the backends can play, so a stored index is only as
 * good as the set that produced it -- replacing sc68 2.2.1 with 3.0.0b took `.sndh` from 14 of 30
 * to 30 of 30, and every "cannot play this" the old set wrote down became wrong that day. Read from
 * the libraries themselves so a dependency bump cannot leave a hand-written string behind.
 *
 * **On this side of the line rather than the host's** -- the version of libopenmpt is a fact about
 * the decoders, and a second host would otherwise have to include seven headers to repeat it.
 */
std::string backendsFingerprint();

/**
 * Text a decoder read out of a file, as UTF-8 (`docs/BACKLOG.md` A47).
 *
 * A title is bytes from a fixed field in whatever the author's machine wrote, and nothing in the
 * file says which. One rule, in this order:
 *
 * 1. **Valid UTF-8 stays as it is.** A byte sequence that parses as UTF-8 by accident is rare, and
 *    a decoder that already decoded (libopenmpt) hands out UTF-8.
 * 2. **A byte from 0x80 to 0x9F means CP437.** Those are control characters in ISO-8859-1, which
 *    no real text holds, and letters on a DOS machine -- `0x86` "å", `0x94` "ö". The file that
 *    found this, `Zalza/akes lekhorna.mod`, is exactly that.
 * 3. **Anything else is ISO-8859-1**, what an Amiga and a C64 tune wrote, and which maps every
 *    byte to a letter, so nothing comes out as U+FFFD.
 *
 * `native/patches/libopenmpt/` applies rule 2 inside libopenmpt, which decodes its own formats'
 * text before this sees it; the two are checked together by `scripts/check-engine.mjs`.
 */
std::string fileTextToUtf8(const std::string &raw);

/**
 * A backend's description with every line through [fileTextToUtf8].
 *
 * Per line rather than whole: the lines come from different fields -- a title in one encoding, an
 * author in another -- and one byte of CP437 in the title must not decide the author's letters.
 * The one way out of the engine for a description, so both hosts get the same text.
 */
std::string describeOf(const Backend &backend);

/**
 * Where sc68 should look for the replay routines the app does not ship (`docs/LICENSES.md`).
 *
 * Also an engine fact rather than a host one, though what it points at differs: a directory on
 * Android, and whatever a browser build decides to call its storage.
 */
void setSharedDataPath(const std::string &path);

/**
 * Where UADE's emulator binary, its data directory and a scratch directory are.
 *
 * Three rather than one, and none of them a build-time constant. `uadecore` is an executable
 * shipped as `lib/<abi>/libuadecore.so`, because that is the one place Android still permits
 * executing from; the data directory holds the replay routines the app downloads rather than ships
 * (`docs/LICENSES.md`); and the scratch directory is where a tune is written so the emulator can
 * open it by path, which is the only way a multifile song can reach its other half.
 *
 * A build without UADE keeps the function and does nothing, so the host that calls it does not
 * need to know which decoders it was built with.
 */
void setUadePaths(const std::string &coreFile, const std::string &baseDir,
                  const std::string &scratchDir);

}  // namespace protracktor
