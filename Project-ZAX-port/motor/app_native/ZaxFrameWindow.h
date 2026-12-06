#pragma once

#include <algorithm>
#include <array>
#include <cmath>
#include <cstddef>
#include <cstdint>

// Real game-frame intervals. Keep the diagnostic independent of the render or Android UI tick.
struct ZaxFrameWindow {
    static constexpr size_t Capacity = 240, Graph = 64;
    std::array<float, Capacity> intervals{};
    size_t next = 0, count = 0;
    unsigned epoch = 0;
    bool primed = false;

    void add(uint64_t ns, unsigned generation) {
        if (generation != epoch || !primed || ns == 0 || ns > 5000000000ULL) {
            next = count = 0;
            epoch = generation;
            primed = true;
            return;
        }
        intervals[next] = static_cast<float>(ns / 1e6);
        next = (next + 1) % Capacity;
        count = std::min(count + 1, Capacity);
    }

    // FPS and average ms share the most recent half second. "1% low" is FPS from the mean duration
    // of the slowest 1% of the rolling window. Wait for 100 valid intervals before showing it.
    void read(float* out) const {
        std::fill_n(out, Graph + 4, 0.f);
        if (!count) return;
        std::array<float, Capacity> sorted{};
        float sum = 0;
        size_t recent = 0;
        for (size_t age = 0; age < count; ++age) {
            float value = intervals[(next + Capacity - age - 1) % Capacity];
            sorted[age] = value;
            if (sum < 500.f) { sum += value; ++recent; }
        }
        out[0] = 1000.f * recent / sum;
        out[1] = sum / recent;
        if (count >= 100) {
            const size_t tail = (count + 99) / 100;
            std::partial_sort(sorted.begin(), sorted.begin()+tail, sorted.begin()+count,
                              [](float a,float b){return a > b;});
            float slow = 0;
            for (size_t i=0;i<tail;++i) slow += sorted[i];
            out[2] = 1000.f * tail / slow;
        }
        const size_t n = std::min(count, Graph);
        out[3] = static_cast<float>(n);
        for (size_t i=0;i<n;++i) out[i+4] = intervals[(next+Capacity-n+i)%Capacity];
    }
};
