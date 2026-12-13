// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later
#pragma once

#include "peak_limiter.h"
#include <algorithm>
#include <array>
#include <cmath>
#include <cstddef>
#include <cstdint>

namespace protracktor {

struct LoudnessProfile {
    double seconds = 0, lufs = -100, peak = 0;
    bool complete = false;
    double recurringPeak = 0;
    bool usable() const { return std::isfinite(seconds) && seconds >= 0.4 && std::isfinite(lufs) && lufs >= -70 &&
        lufs <= 30 && std::isfinite(peak) && peak > 0; }
};

/** Stereo BS.1770 K weighting, 400ms/75%-overlap gates; bounded 0.1-LU histogram.
 * Mathematical filter reference: ITU-R BS.1770; no third-party implementation is embedded.
 * Histogram boundary quantisation is not a claim of certified EBU-meter compliance.
 */
class LoudnessMeter {
    struct Filter {
        double b0=1, b1=0, b2=0, a1=0, a2=0, z1=0, z2=0;
        double apply(double x) {
            const double y=b0*x+z1; z1=b1*x-a1*y+z2; z2=b2*x-a2*y;
            // Long silence must not leave costly denormals in the real-time filter state.
            if (std::abs(z1)<1e-30) z1=0;
            if (std::abs(z2)<1e-30) z2=0;
            return y;
        }
    };
public:
    void reset(int rate) {
        *this = LoudnessMeter(); rate_ = std::clamp(rate, 8000, 192000);
        hop_ = std::max(1, rate_/10);
        const double k=std::tan(3.141592653589793*1681.974450955533/rate_);
        const double q=0.7071752369554196, vh=std::pow(10.,3.999843853973347/20.);
        const double vb=std::pow(vh,0.4996667741545416), d=1+k/q+k*k;
        Filter shelf{(vh+vb*k/q+k*k)/d, 2*(k*k-vh)/d,
            (vh-vb*k/q+k*k)/d, 2*(k*k-1)/d, (1-k/q+k*k)/d};
        const double h=std::tan(3.141592653589793*38.13547087602444/rate_);
        const double hd=1+h/0.5003270373238773+h*h;
        Filter high{1,-2,1,2*(h*h-1)/hd,(1-h/0.5003270373238773+h*h)/hd};
        shelf_.fill(shelf); high_.fill(high);
    }
    void process(const float* audio, std::size_t frames, int rate) {
        if (rate_ != rate) reset(rate);
        for (std::size_t i=0;i<frames;++i) {
            for (int c=0;c<2;++c) {
                const double x=std::isfinite(audio[2*i+c]) ? audio[2*i+c] : 0.;
                hopPeak_=std::max(hopPeak_,std::abs(x));
                const double y=high_[c].apply(shelf_[c].apply(x)); energy_+=y*y;
            }
            ++frames_;
            if (++inHop_ == hop_) {
                // Count active 100 ms spans, so silence cannot buy more limiting.
                if (hopPeak_>0.000316) {
                    const int bin=std::clamp(int(std::ceil(80*std::log10(hopPeak_)))+280,0,400);
                    ++peakBins_[bin];
                    ++activeHops_;
                }
                peak_=std::max(peak_,hopPeak_);
                hopPeak_=0;
                window_[hops_%4]=energy_; energy_=0; inHop_=0; ++hops_;
                if (hops_>=4) {
                    double sum=0; for (double e:window_) sum+=e;
                    const double e=sum/(4.*hop_);
                    const double l=-0.691+10*std::log10(std::max(e,1e-30));
                    if (l>=-70) {
                        const int bin=std::clamp(static_cast<int>((l+70)*10),0,1199);
                        sums_[bin]+=e; ++counts_[bin];
                    }
                }
            }
        }
    }
    double seconds() const { return rate_ ? frames_/double(rate_) : 0.; }
    int sampleRate() const { return rate_; }
    LoudnessProfile profile(bool complete=false) const {
        const double peak=std::max(peak_,hopPeak_);
        double sum=0; std::uint64_t count=0;
        for (int i=0;i<1200;++i) { sum+=sums_[i]; count+=counts_[i]; }
        if (!count) return {rate_ ? frames_/double(rate_) : 0,-100,peak,complete};
        const double relative=-0.691+10*std::log10(sum/count)-10;
        sum=0; count=0;
        for (int i=0;i<1200;++i) if (-70+(i+0.5)/10.>=relative) {
            sum+=sums_[i]; count+=counts_[i];
        }
        // Ignore at most 1% of active spans. Round up to a quarter dB.
        // The absolute peak (including a partial last span) still caps the extra gain.
        auto skip=activeHops_/100;
        double recurring=peak;
        if (skip) for (int i=400;i>=0;--i) {
            if (peakBins_[i]>skip) {
                recurring=std::min(peak,std::pow(10.,(i-280)/80.));
                break;
            }
            skip-=peakBins_[i];
        }
        return {frames_/double(rate_), count ? -0.691+10*std::log10(sum/count) : -100,peak,complete,recurring};
    }
private:
    int rate_=0, hop_=1, inHop_=0;
    std::uint64_t frames_=0, hops_=0;
    double energy_=0, peak_=0, hopPeak_=0;
    std::array<std::uint32_t,401> peakBins_{};
    std::uint32_t activeHops_=0;
    std::array<Filter,2> shelf_{}, high_{};
    std::array<double,4> window_{};
    std::array<double,1200> sums_{};
    std::array<std::uint64_t,1200> counts_{};
};

/** Pure playback policy, separate from system volume and transient focus ducking. */
class VolumeNormalizer {
public:
    static constexpr double targetLufs = -18.0;
    static constexpr float ceiling = 0.794328235f; // -2 dBFS sample-peak headroom, not true-peak certification.
    static constexpr float transientAllowance = 1.41253754f; // 3 dB
    static constexpr float maximisedCeiling = 0.891250938f; // -1 dBFS
    static constexpr double maximisedBoostDb = 20.0;         // a near-silent file is not raised to noise
    static float maximisedGainFor(const LoudnessProfile& p) {
        if (!p.usable()) return 1.f; // Unknown: the music as decoded, never boosted on a guess.
        const double reference=p.recurringPeak>0 && p.recurringPeak<=p.peak ? p.recurringPeak : p.peak;
        const double peak=std::max(reference,p.peak/transientAllowance);
        return static_cast<float>(std::min(std::pow(10.,maximisedBoostDb/20.),maximisedCeiling/peak));
    }
    static float gainFor(const LoudnessProfile& p, bool maximised) {
        return maximised ? maximisedGainFor(p) : gainFor(p);
    }
    static float gainFor(const LoudnessProfile& p) {
        if (!p.usable()) return 0.5f; // Unknown/silence never starts at an inherited boosted gain.
        const double maxBoost=p.complete ? 12. : 6.;
        return static_cast<float>(std::min(std::pow(10.,std::clamp(targetLufs-p.lufs,-36.,maxBoost)/20.),
            double(ceiling)/p.peak));
    }
    void configure(bool enabled, const LoudnessProfile& p={}) {
        configureGain(enabled,gainFor(p),p.usable());
    }
    void configureGain(bool enabled,float gain,bool prepared,bool maximised=false,bool smoothUpdates=false) {
        // A whole-song result can arrive during the opening. Spread that correction
        // over three seconds, but keep setting and mix changes responsive.
        const bool refining=smoothUpdates && started_ && enabled_ && enabled && prepared_ && prepared && maximised==maximised_;
        correctionSeconds_=refining ? correctionDuration : 0.;
        correctionGain_=gain_;
        enabled_=enabled; maximised_=maximised; target_=enabled ? gain : 1.f;
        if (!started_) gain_=target_;
        prepared_=prepared;
    }
    void reset() {
        resetMeasurement(); started_=false; gain_=target_=0.5f; continuous_=true;
    }
    /** A live mix change invalidates statistics, not the gain currently reaching the listener. */
    void resetMeasurement() {
        continuous_=continuous_ && !hasMeasurement();
        correctionSeconds_=0; observedPeak_=0; meter_=LoudnessMeter(); prepared_=false; nextProbe_=3;
    }
    bool hasMeasurement() const { return meter_.seconds()>0; }
    void process(float* audio, std::size_t frames, int rate, PeakLimiter* limiter=nullptr) {
        if (limiter && maximised_ && enabled_) limiter->start(rate);
        if (!frames || (!enabled_ && (!started_ || gain_==1) && !(limiter && limiter->active()))) return;
        if (enabled_) {
            if (meter_.seconds()>0 && meter_.sampleRate()!=rate) continuous_=false;
            meter_.process(audio,frames,rate);
        }
        // Maximised never guesses up from three seconds: it waits for a measured peak, and until then
        // only the guard below can lower it.
        if (enabled_ && !maximised_ && !prepared_ && meter_.seconds()>=nextProbe_) {
            const auto p=meter_.profile(); nextProbe_=meter_.seconds()+1;
            if (p.usable()) { target_=gainFor(p); prepared_=true; }
        }
        float peak=0;
        for (std::size_t i=0;i<frames*2;++i) if (std::isfinite(audio[i])) peak=std::max(peak,std::abs(audio[i]));
        // An unforeseen louder passage may reduce the fixed trim, never amplify the outro back up.
        const float limit=maximised_ ? maximisedCeiling : ceiling;
        // A later worker result may know less about the peak than this playback already does.
        if (enabled_) {
            observedPeak_=std::max(observedPeak_,peak);
            if (observedPeak_>0) {
                const float allowance=limiter && maximised_ && prepared_ ? transientAllowance : 1.f;
                const float bound=limit*allowance/observedPeak_;
                if (gain_>bound) correctionSeconds_=0;
                target_=std::min(target_,bound);
            }
        }
        const float step=1.f/(std::max(rate,1)*0.1f);
        const double frameSeconds=1./std::max(rate,1);
        for (std::size_t i=0;i<frames;++i) {
            if (correctionSeconds_>0) {
                // Keep sub-float steps and follow a tightening peak bound without jumping.
                correctionGain_+=(target_-correctionGain_)*std::min(1.,frameSeconds/correctionSeconds_);
                correctionSeconds_=std::max(0.,correctionSeconds_-frameSeconds);
                gain_=static_cast<float>(correctionGain_);
            } else {
                gain_+=std::clamp(target_-gain_,-step,step);
            }
            // Stereo-linked emergency guard, before focus ducking. Normally the measured peak
            // already limits trim; this catches a later transient outside the analysed prefix.
            const float left=std::isfinite(audio[2*i])?audio[2*i]:0;
            const float right=std::isfinite(audio[2*i+1])?audio[2*i+1]:0;
            const float largest=std::max(std::abs(left),std::abs(right));
            if (limiter && limiter->active()) {
                // Keep the delay after switching modes to avoid skipping buffered frames.
                const float trim=enabled_ && !maximised_ && largest>0 ? std::min(gain_,limit/largest) : gain_;
                limiter->push(audio+2*i,left*trim,right*trim,enabled_ && maximised_ ? limit : 0);
                continue;
            }
            const float safe=enabled_ && largest>0?std::min(gain_,limit/largest):gain_;
            audio[2*i]=left*safe; audio[2*i+1]=right*safe;
        }
        started_=true;
    }
    LoudnessProfile profile(bool complete=false) const { return meter_.profile(complete && continuous_); }
private:
    bool enabled_=false, prepared_=false, started_=false, maximised_=false;
    bool continuous_=true;
    float gain_=1, target_=1, observedPeak_=0;
    static constexpr double correctionDuration=3.;
    double correctionSeconds_=0, correctionGain_=1;
    double nextProbe_=3;
    LoudnessMeter meter_;
};
} // namespace protracktor
