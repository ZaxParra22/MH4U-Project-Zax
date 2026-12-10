// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
#pragma once
#include <algorithm>
#include <cmath>
#include <cstdint>
// The dynamic resolution's governor: one-second windows of the frames' times (and of the GPU's own time where the renderer
// measures it), a scale in quarters between lo and hi. A long menu/background pause, a change of target, or a recent
// resize starts a fresh observation window.
// (0.4.48) Headroom is the GPU's: at the screen's vsync a frame takes its period whatever it cost, so the frame time alone
// showed room that was not there; a step up then made the next seconds slow, a step down followed, and each change of
// scale stalls the renderer (a resize: every target made again). Up only when the GPU's time a frame, grown by the next
// step's pixels, stays under 85 % of the target's period (the frame time alone where the GPU's is not known), and not
// within 30 s of a step down.
// (0.4.52, Zax: «amplía más que todo la estabilidad de fps… saturación») A change of scale is itself a stall: every
// target and every shared buffer made again (Zax's log of 24-11: frames of 90 to 236 ms at each one). So the governor
// changes the scale less, and only when the change can help:
//   - a frame longer than four of the target's periods is a hitch (a load, a new shader, the last resize itself), not the
//     GPU's load: it stays out of the window's average, unless most of the window's frames are that long;
//   - slow frames while the GPU's own time is well inside the period (15 % to 60 % of it) are the processor's: fewer
//     pixels would not shorten them, so the scale stays;
//   - down in one step to the scale the GPU's time says will fit (85 % of the period), not a quarter and a stall at a
//     time; a quarter where the GPU's time is not known;
//   - the scale that had to be left is not gone back to for three minutes; left again, six, then twelve, a quarter of an
//     hour at most; forgotten once it has held for five minutes;
//   - up after fifteen seconds of room (seven before), a quarter at a time, and only to a scale the heaviest load of the
//     last minutes would still fit: the GPU's time for each pixel is remembered at its highest and let go slowly (half of
//     it in five minutes), so a fight every minute keeps the scale where the fight needs it instead of a climb and a
//     fall, two stalls, each time.
// (0.2.0-beta 135, Zax: «la calidad ha bajado… sin adivinar, con cálculos matemáticos») The GPU's time a frame that the
// governor had (the renderer's per-screen span, pacing::g_gpu_total_ns) holds the GPU's idle time while it waits for the
// renderer's next submission: on the POCO X5 Pro at x2 in the Arena the per-pass timestamps gave 7.5 ms of work and 8.3 ms
// of waiting in a 15.8 ms frame, and the governor read 100 % and took the scale down (x3 -> x2) for no frame more, the
// processor being the limit. Now the GPU is the limit only when the renderer had to wait for it (wait_ns, its time in
// PaceGpu, pacing::g_gpu_wait_ns): at least 5 % of the window; under it the slow frames are the processor's and the scale
// stays, and with (almost) no wait the span no longer holds a step up back.
class ZaxScaleGovernor {
    std::uint64_t wall_ = 0, time_ = 0, gpu_ = 0, all_gpu_ = 0, wait_ = 0;
    int all_ = 0, frames_ = 0, slow_ = 0, fast_ = 0, last_target_ = 0;
    double slow_gpu_ = 0.0;  // the least GPU share (of the period) of the slow windows in a row; under 0: not known
    int cooldown_ = 0;       // one-second windows left before a step up may come again (after a step down)
    int left_ = 0;           // the scale last left for being too slow (0: none)
    int left_times_ = 0;     // how many times in a row that same scale was left
    int left_hold_ = 0;      // windows left during which it (and any above it) is not gone back to
    int held_ = 0;           // windows spent at or above it since
    double heaviest_ = 0.0;  // the GPU's share of the period for each (quarter of the scale) squared, at its highest lately
    const char* why_ = "";   // the last change, for the log
    double why_gpu_ = -1.0, why_ratio_ = 0.0;
    void window() {wall_ = time_ = gpu_ = all_gpu_ = wait_ = 0; all_ = frames_ = 0;}
public:
    static constexpr int kUpWindows = 15, kDownCooldown = 30, kHold = 180, kHoldMost = 900, kForget = 300;
    void reset() {window(); slow_ = fast_ = last_target_ = 0; slow_gpu_ = 0.0;}
    /// What the last change of scale was for (a word for log.txt), the GPU's share of the period then (under 0: not
    /// known) and the frames' time over the period.
    const char* why() const {return why_;}
    double why_gpu() const {return why_gpu_;}
    double why_ratio() const {return why_ratio_;}
    /// The window's share of time the renderer waited for the GPU (the last full window's)
    double wait_share = 0.0;
    int sample(std::uint64_t ns, std::uint64_t gpu_ns, std::uint64_t wait_ns, int current, int lo, int hi, int fps) {
        if (!ns || ns > 300000000 || last_target_ != fps || fps <= 0) {
            reset();last_target_=fps;return std::clamp(current,lo,hi);
        }
        if (current < lo || current > hi) {reset();last_target_=fps;return std::clamp(current,lo,hi);}
        const std::uint64_t period=1000000000ULL/static_cast<std::uint64_t>(fps);
        wall_+=ns; all_gpu_+=gpu_ns; wait_+=wait_ns; ++all_;
        if (ns <= 4*period) {time_+=ns; gpu_+=gpu_ns; ++frames_;}
        if (wall_ < 1000000000ULL) return current;
        // (most of the frames that long: not hitches, the picture is that slow)
        const bool every=frames_*2 < all_;
        const double t=static_cast<double>(every ? wall_ : time_), g=static_cast<double>(every ? all_gpu_ : gpu_);
        const int n=every ? all_ : frames_;
        const double ratio=t*fps/(1e9*n);
        const double gpu_share=g > 0.0 ? g*fps/(1e9*n) : -1.0;
        wait_share=static_cast<double>(wait_)/static_cast<double>(wall_);
        const bool gpu_waits=wait_share >= 0.05;  // (the renderer stood waiting for the GPU: the GPU is the limit)
        window();
        if (cooldown_ > 0) --cooldown_;
        if (left_hold_ > 0) --left_hold_;
        if (left_ != 0 && current >= left_) {
            if (++held_ >= kForget) {left_ = 0; left_times_ = 0; held_ = 0;}
        } else held_ = 0;
        const double grow=current>0 ? static_cast<double>(current+1)*(current+1)/(static_cast<double>(current)*current) : 2.0;
        // (half of it gone in five minutes of lighter load: 0.5 ^ (1 / 300) a window)
        // (the span is the GPU's work only while the GPU is the limit; otherwise it holds its idle time too)
        if (gpu_waits && gpu_share > 0.0 && current > 0) heaviest_ = std::max(gpu_share/(static_cast<double>(current)*current),heaviest_*0.99769);
        else heaviest_ *= 0.99769;
        const bool slow=ratio > 1.10;
        // the game's processor, not the GPU: measured, more than a trifle, and well inside the period
        const bool processor=slow && (!gpu_waits || (gpu_share >= 0.15 && gpu_share < 0.60));
        const bool room=ratio < 1.02 && wait_share < 0.02 && (gpu_share < 0.0 || wait_share < 0.005 || gpu_share*grow < 0.85);
        if (slow && !processor) {
            slow_gpu_ = slow_ == 0 ? gpu_share : std::min(slow_gpu_,gpu_share);
            ++slow_;
        } else slow_ = 0;
        fast_ = room ? fast_+1 : 0;
        if (slow_ >= 2 && current > lo) {
            int next=current-1;
            if (slow_gpu_ > 0.85) {
                // the GPU's time goes with the pixels: the scale whose pixels fit 85 % of the period, in one resize (never
                // under 60 % of the pixels at once: one bad measurement is not followed all the way)
                const double pixels=std::clamp(0.85/slow_gpu_,0.60,1.0);
                next=std::min(next,static_cast<int>(std::floor(current*std::sqrt(pixels))));
            }
            next=std::max(next,lo);
            left_times_ = current == left_ ? left_times_+1 : 1;
            left_ = current;
            left_hold_ = std::min(kHold << std::min(left_times_-1,3),static_cast<int>(kHoldMost));
            held_ = 0;
            why_ = "the GPU is the limit"; why_gpu_ = slow_gpu_; why_ratio_ = ratio;
            reset();last_target_=fps;cooldown_=kDownCooldown;
            return next;
        }
        const bool held_back=(left_hold_ > 0 && left_ != 0 && current+1 >= left_) ||
                             heaviest_*(current+1)*(current+1) >= 0.85;
        if (fast_ >= kUpWindows && cooldown_ == 0 && current < hi && !held_back) {
            why_ = "there is room"; why_gpu_ = gpu_share; why_ratio_ = ratio;
            reset();last_target_=fps;
            return current+1;
        }
        return current;
    }
};
