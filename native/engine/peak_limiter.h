// SPDX-FileCopyrightText: 2026 Przunk
// SPDX-License-Identifier: GPL-3.0-or-later
#pragma once

#include <algorithm>
#include <array>
#include <cmath>
#include <cstddef>
#include <cstdint>

namespace protracktor {

/** A stereo delay with a 5 ms attack and a 100 ms release. No allocation in the callback. */
class PeakLimiter {
public:
    void reset() { delay_=pending_=head_=count_=index_=0; time_=0; }
    void start(int rate) {
        if (delay_) return;
        delay_=std::clamp(rate/200,1,capacity);
        release_=std::exp(-10./std::max(rate,1));
        sum_=delay_;
        envelope_=1;
    }
    bool active() const { return delay_!=0; }
    int pending() const { return pending_; }

    void push(float* output,float left,float right,float limit) {
        const double peak=std::max(std::abs(left),std::abs(right));
        const double required=limit>0 && peak>limit ? limit/peak : 1.;
        process(output,{left,right,required,1});
        pending_=delay_;
    }

    std::size_t drain(float* output,std::size_t frames) {
        const auto n=std::min(frames,static_cast<std::size_t>(pending_));
        for (std::size_t i=0;i<n;++i) process(output+2*i,{0,0,1,1});
        pending_-=static_cast<int>(n);
        return n;
    }

private:
    struct Frame { float left,right; double bound,attenuation; };
    struct Minimum { double bound; std::uint64_t time; };
    static constexpr int capacity=960; // 192 kHz
    std::array<Frame,capacity> ring_{};
    std::array<Minimum,capacity+1> minima_{};
    int delay_=0,pending_=0,index_=0,head_=0,count_=0;
    std::uint64_t time_=0;
    double sum_=0,envelope_=1,release_=0;

    void process(float* output,Frame input) {
        // Keep the tightest bound from the outgoing frame through the newest one.
        constexpr int size=capacity+1;
        if (count_ && minima_[head_].time+delay_<time_) {
            head_=(head_+1)%size;
            --count_;
        }
        while (count_ && minima_[(head_+count_-1)%size].bound>=input.bound) --count_;
        minima_[(head_+count_)%size]={input.bound,time_};
        ++count_;
        envelope_=std::min(minima_[head_].bound,1.-(1.-envelope_)*release_);
        // The entire moving average sees a peak before that peak reaches the output.
        const Frame old=time_<static_cast<unsigned>(delay_) ? Frame{0,0,1,1} : ring_[index_];
        input.attenuation=envelope_;
        sum_+=envelope_-old.attenuation;
        const double gain=std::clamp(sum_/delay_,0.,old.bound);
        output[0]=static_cast<float>(old.left*gain);
        output[1]=static_cast<float>(old.right*gain);
        ring_[index_]=input;
        index_=(index_+1)%delay_;
        ++time_;
    }
};
} // namespace protracktor
