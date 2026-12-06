#pragma once

#include <atomic>
#include <cstdint>

// Producer: the game's own fixed-panel hit test. Consumer: the Android touch HUD.
// A request belongs to the uninterrupted offer on which it was made.
class ZaxSceneSkip {
    using Stamp = std::int64_t;
    static constexpr Stamp fresh_ns = 350'000'000;
    std::atomic<Stamp> sampled{0};
    std::atomic<unsigned> offer{0}, request{0};
    unsigned generation = 0;
    int steps = 0;
    bool was_offered = false, consumed = false;
public:
    bool visible(Stamp now) const {
        const Stamp last = sampled.load(std::memory_order_acquire);
        return offer.load(std::memory_order_acquire) != 0 && last && now >= last && now-last < fresh_ns;
    }
    void tap(Stamp now) {
        const unsigned ticket = offer.load(std::memory_order_acquire);
        if (ticket && visible(now)) request.store(ticket, std::memory_order_release);
    }
    // Called once per guest processTouch. Return only this frame's stylus flags.
    int sample(bool available, Stamp now) {
        if (!available) {
            offer.store(0, std::memory_order_release);
            sampled.store(0, std::memory_order_release);
            request.exchange(0, std::memory_order_acq_rel);
            was_offered = consumed = false;
            steps = 0;
            return 0;
        }
        if (!was_offered) {
            if (++generation == 0) ++generation;
            was_offered = true;
        }
        sampled.store(now, std::memory_order_release);
        offer.store(consumed ? 0u : generation, std::memory_order_release);
        const unsigned pending = request.exchange(0, std::memory_order_acq_rel);
        if (pending == generation && !consumed) {
            consumed = true;
            offer.store(0, std::memory_order_release);
            steps = 3;
        }
        if (!steps) return 0;
        const int phase = steps--;
        return phase == 3 ? 0x4000 : phase == 2 ? 0x1000 : 0x0a00;
    }
};
