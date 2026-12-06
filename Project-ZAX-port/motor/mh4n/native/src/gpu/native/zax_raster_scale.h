#pragma once
#include <algorithm>
#include <atomic>
#include <cstdint>
#include <type_traits>

namespace mh4n {
struct RasterScale {
    uint32_t quarters;
    static constexpr RasterScale whole(uint32_t n) { return {4*n}; }
    constexpr float factor() const { return quarters*.25f; }
    constexpr uint32_t pixelShift() const { return std::max(1u,(quarters+2)/4); }
    // Tile edges map exactly (eight native pixels are divisible by four).
    // Round a shared edge once, including negative viewport origins.
    template<class N> friend constexpr N operator*(N edge, RasterScale scale) {
        int64_t q=static_cast<int64_t>(edge)*scale.quarters;
        return static_cast<N>((q+(q<0?-2:2))/4);
    }
    template<class N> constexpr N guestFloor(N x) const { return static_cast<N>(int64_t(x)*4/quarters); }
    template<class N> constexpr N guestCeil(N x) const { return static_cast<N>((int64_t(x)*4+quarters-1)/quarters); }
    friend constexpr bool operator==(RasterScale a,RasterScale b) {return a.quarters==b.quarters;}
};
inline std::atomic<uint32_t> zaxRequestedScale{0}, zaxActiveScale{0};
// (Project Zax, 0.2.0-beta 135) A measurement's per-pass GPU trace asked for while the game runs (the app's live probe,
// «pases=N»): the renderer traces the next N display transfers as MH4N_PASS_TRACE does (native_gpu.cpp) and takes it to 0
inline std::atomic<uint32_t> zaxPassTraceRequest{0};
}
