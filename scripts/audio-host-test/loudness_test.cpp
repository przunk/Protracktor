// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later
#include "../../native/engine/loudness.h"
#include <iostream>
#include <vector>
#include <stdexcept>
#include <limits>
using namespace protracktor;
void require(bool value,const char* message) { if (!value) throw std::runtime_error(message); }
std::vector<float> tone(int rate,double seconds,float amplitude) {
    std::vector<float> samples(static_cast<std::size_t>(rate*seconds)*2);
    for (std::size_t i=0;i<samples.size()/2;++i)
        samples[2*i]=samples[2*i+1]=amplitude*std::sin(2*3.141592653589793*1000*i/rate);
    return samples;
}
int main() {
    int failures=0,total=0;
    auto test=[&](const char* name, auto run) { ++total; try { run(); std::cout<<"✓ "<<name<<'\n'; }
        catch(const std::exception& e) { ++failures; std::cerr<<"✗ "<<name<<": "<<e.what()<<'\n'; } };
    test("calibrated stereo tone measures about -20 LUFS at both engine rates",[] {
        for (int rate:{44100,48000}) { LoudnessMeter m; auto a=tone(rate,4,.1f); m.process(a.data(),a.size()/2,rate);
            require(std::abs(m.profile().lufs+20)<.15,"K-weighted tone calibration failed"); }
    });
    test("absolute and relative gating exclude long silence",[] {
        LoudnessMeter m; auto a=tone(48000,4,.1f); m.process(a.data(),a.size()/2,48000);
        const auto before=m.profile(); std::vector<float> silence(48000*8*2);
        m.process(silence.data(),silence.size()/2,48000);
        require(std::abs(m.profile().lufs-before.lufs)<.2,"silence changed integrated loudness");
    });
    test("short and silent signals do not become valid boost profiles",[] {
        LoudnessMeter m; auto a=tone(48000,.2,.1f); m.process(a.data(),a.size()/2,48000);
        require(!m.profile().usable(),"sub-window signal treated as integrated programme");
        m.reset(48000); std::vector<float> silent(48000*2); m.process(silent.data(),48000,48000);
        require(!m.profile().usable(),"silence acquired a gain");
    });
    test("relative gate excludes quiet audible material above the absolute gate",[] {
        LoudnessMeter m; auto loud=tone(48000,4,.1f); m.process(loud.data(),loud.size()/2,48000);
        const auto before=m.profile(); auto quiet=tone(48000,16,.00316227766f);
        m.process(quiet.data(),quiet.size()/2,48000);
        require(std::abs(m.profile().lufs-before.lufs)<.4,"relative gate included the quiet section");
    });
    test("known trim equalises quiet and loud copies at -18 LUFS",[] {
        for (int rate:{44100,48000}) {
            double final[2]; int i=0;
            for (float amplitude:{.04f,.5f}) { auto a=tone(rate,4,amplitude); LoudnessMeter m;
                m.process(a.data(),a.size()/2,rate); VolumeNormalizer n; n.configure(true,m.profile(true));
                n.process(a.data(),a.size()/2,rate); LoudnessMeter output; output.process(a.data(),a.size()/2,rate);
                final[i++]=output.profile().lufs; }
            require(std::abs(final[0]-final[1])<.2,"track copies were not equalised");
            for (double lufs:final) require(std::abs(lufs+18)<.15,"output missed the -18 LUFS target");
        }
    });
    test("Off is an exact bypass even for unusual sample values",[] {
        VolumeNormalizer n; auto a=tone(48000,1,1.2f), expected=a; n.process(a.data(),a.size()/2,48000);
        require(a==expected,"disabled path altered PCM");
    });
    test("unforeseen peak is bounded with linked stereo gain",[] {
        VolumeNormalizer n; n.configure(true,{20,-30,.02,false});
        std::vector<float> a{4,2,-2,-4}; n.process(a.data(),2,48000);
        for(float x:a) require(std::abs(x)<=VolumeNormalizer::ceiling+1e-6,"sample peak escaped guard");
        require(std::abs(a[0]/a[1]-2)<1e-5,"independent channel limiting shifted stereo");
    });
    test("partial profiles have a conservative boost cap",[] {
        const float partial=VolumeNormalizer::gainFor({20,-30,.01,false});
        const float complete=VolumeNormalizer::gainFor({20,-30,.01,true});
        require(std::abs(20*std::log10(partial)-6)<.001,"partial boost differs from the 6 dB cap");
        require(std::abs(20*std::log10(complete)-12)<.001,"complete boost differs from the 12 dB cap");
    });
    test("sample-peak headroom takes precedence over the louder target",[] {
        const float gain=VolumeNormalizer::gainFor({20,-30,.4,true});
        require(std::abs(gain*.4-VolumeNormalizer::ceiling)<1e-6,"measured peak headroom was not respected");
        require(-30+20*std::log10(gain)<-18,"peak-limited profile incorrectly reached the target");
    });
    test("non-finite input cannot poison following samples",[] {
        VolumeNormalizer n; n.configure(true); std::vector<float> a{NAN,INFINITY,.1f,-.1f};
        n.process(a.data(),2,48000); for(float x:a) require(std::isfinite(x),"non-finite output");
        require(n.profile().lufs==-100,"invalid profile manufactured");
    });
    test("a measured quiet outro retains its relative dynamics",[] {
        VolumeNormalizer n; n.configure(true,{20,-20,.1,false});
        auto a=tone(48000,2,.1f); n.process(a.data(),a.size()/2,48000); const auto loud=a;
        auto quiet=tone(48000,2,.01f); n.process(quiet.data(),quiet.size()/2,48000);
        require(std::abs(quiet[202]/loud[202]-.1)<1e-5,"quiet outro was amplified independently");
    });
    test("fallback still learns audio arriving after a long silent intro",[] {
        VolumeNormalizer n; n.configure(true); std::vector<float> silent(48000*4*2);
        n.process(silent.data(),silent.size()/2,48000);
        auto a=tone(48000,5,.1f); n.process(a.data(),a.size()/2,48000);
        require(n.profile().usable(),"silence prevented later metering");
        auto b=tone(48000,1,.1f); n.process(b.data(),b.size()/2,48000);
        require(std::abs(b[202])>std::abs(tone(48000,1,.1f)[202])*.5,"fallback froze during silence");
    });
    test("a sample-rate reset cannot claim a whole-song measurement",[] {
        VolumeNormalizer n; n.configure(true,{20,-20,.1,false});
        auto a=tone(48000,1,.1f); n.process(a.data(),a.size()/2,48000);
        auto b=tone(44100,1,.1f); n.process(b.data(),b.size()/2,44100);
        require(!n.profile(true).complete,"partial rate-change measurement marked complete");
    });
    test("Maximised distinguishes isolated and recurring peaks at the same sample maximum",[] {
        for(int rate:{44100,48000}) {
            auto x=tone(rate,30,.25f);
            x[rate*4]=1;
            LoudnessMeter rare; rare.process(x.data(),x.size()/2,rate);
            for(size_t i=0;i<x.size();i+=rate/2) x[i]=1;
            LoudnessMeter frequent; frequent.process(x.data(),x.size()/2,rate);
            const float base=VolumeNormalizer::maximisedCeiling;
            const auto high=VolumeNormalizer::maximisedGainFor(rare.profile(true));
            require(high>base*1.4 && high<base*1.413,"isolated transient did not get the bounded lift");
            require(std::abs(VolumeNormalizer::maximisedGainFor(frequent.profile(true))-base)<1e-6,
                "recurring peaks were overdriven");
        }
    });
    test("look-ahead bounds both channels across rates, wraps and the final drain",[] {
        for(int rate:{8000,44100,48000,96000,192000}) {
            PeakLimiter limiter;
            limiter.start(rate);
            const int delay=rate/200;
            const float cap=VolumeNormalizer::maximisedCeiling;
            auto signal=tone(rate,.5,1.35f);
            std::vector<float> output(signal.size()+delay*2);
            for(size_t i=0;i<signal.size();i+=2)
                limiter.push(output.data()+i,signal[i],-.5f*signal[i],cap);
            require(limiter.drain(output.data()+signal.size(),delay)==size_t(delay),"short drain");
            require(limiter.pending()==0,"audio left after drain");
            for(size_t i=0;i<signal.size();i+=2) {
                const auto j=i+delay*2;
                require(std::abs(output[j])<=cap+1e-6 && output[j+1]==-.5f*output[j],"unlinked or clipped");
                require(std::abs(output[j])>=std::abs(signal[i])*.65f,"lost or shifted audio");
            }
        }
    });
    test("a late profile cannot erase an observed peak until the mix changes",[] {
        VolumeNormalizer n;
        for(bool maximised:{true,false}) {
            n.reset();
            n.configureGain(true,2,true,maximised);
            float peak[]={.9f,.9f}; n.process(peak,1,48000);
            auto settle=[&] {
                n.configureGain(true,2,true,maximised);
                std::vector<float> a(48000,.2f); n.process(a.data(),a.size()/2,48000);
                return a.back();
            };
            require(settle()<=.2f,"late result raised gain past the live peak limit");
            n.resetMeasurement();
            require(std::abs(settle()-.4f)<1e-5,"a previous mix limited this one");
        }
    });
    test("Maximised takes the measured peak to -1 dBFS with one gain, and no further than 20 dB (B74)",[] {
        require(std::abs(VolumeNormalizer::maximisedGainFor({20,-30,.25,false})*.25f-VolumeNormalizer::maximisedCeiling)<1e-6f,
            "the peak did not land on -1 dBFS");
        require(std::abs(20*std::log10(VolumeNormalizer::maximisedGainFor({20,-60,.0001,true}))-20)<.001,"no 20 dB cap");
        require(VolumeNormalizer::maximisedGainFor({20,-5,1.6,true})<1.f,"a track over full scale was not turned down");
        require(VolumeNormalizer::maximisedGainFor({})==1.f,"an unmeasured track was guessed at");
    });
    test("Maximised keeps the dynamics: every sample is scaled by the same gain",[] {
        VolumeNormalizer n; n.configureGain(true,VolumeNormalizer::maximisedGainFor({20,-24,.4,true}),true,true);
        auto a=tone(48000,1,.4f); const auto raw=a; n.process(a.data(),a.size()/2,48000);
        const float g=VolumeNormalizer::maximisedCeiling/.4f;
        for (std::size_t i=0;i<a.size();++i) require(std::abs(a[i]-raw[i]*g)<1e-5f,"the shape of the music changed");
    });
    test("Maximised never guesses up from three seconds, and a later peak cannot pass -1 dBFS",[] {
        VolumeNormalizer n; n.configureGain(true,VolumeNormalizer::maximisedGainFor({}),false,true);
        auto quiet=tone(48000,4,.1f); n.process(quiet.data(),quiet.size()/2,48000);
        float peak=0; for (std::size_t i=quiet.size()/2;i<quiet.size();++i) peak=std::max(peak,std::abs(quiet[i]));
        require(peak<.1001f,"three seconds of quiet were boosted on a guess");
        VolumeNormalizer m; m.configureGain(true,VolumeNormalizer::maximisedGainFor({20,-30,.1,false}),true,true);
        auto loud=tone(48000,1,.6f); m.process(loud.data(),loud.size()/2,48000);
        for(float x:loud) require(std::abs(x)<=VolumeNormalizer::maximisedCeiling+1e-6f,"a later peak went past -1 dBFS");
    });
    std::cout<<total<<" loudness checks, "<<failures<<" failed\n";
    return failures?1:0;
}
