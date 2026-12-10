// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
// Clock reports compatible with MH4U's PC port (mh4n/port/src/netsync.cpp).
#pragma once
#include <array>
#include <algorithm>
#include <cmath>
#include <cstdint>
#include <cstring>
#include <map>

namespace zax_room_sync {
using Mac = std::array<std::uint8_t, 6>;
constexpr std::uint32_t magic = 0x434e5953;
constexpr std::uint8_t packet_type = 0x4d;
constexpr double allowance = 200.;
struct Report {
    double peer_ms;
    Mac waiting{};
};
inline bool decode(const std::uint8_t* data, size_t n, Report& out) {
    if (n < 24) return false;
    std::uint32_t tag, version;
    std::memcpy(&tag, data, 4); std::memcpy(&version, data + 4, 4);
    if (tag != magic || (version != 1 && version != 2)) return false;
    std::memcpy(&out.peer_ms, data + 8, 8);
    std::memcpy(out.waiting.data(), data + 16, out.waiting.size());
    return std::isfinite(out.peer_ms) && out.peer_ms >= 0;
}
inline std::array<std::uint8_t, 24> encode(double own_ms, const Mac& wait) {
    std::array<std::uint8_t, 24> bytes{};
    const std::uint32_t version = 1;  // version 1 supports clock reports only
    std::memcpy(bytes.data(), &magic, 4); std::memcpy(bytes.data() + 4, &version, 4);
    std::memcpy(bytes.data() + 8, &own_ms, 8);
    std::memcpy(bytes.data() + 16, wait.data(), wait.size());
    return bytes;
}

class Session {
    struct Peer {
        Report report{};
        std::uint64_t heard = 0, contacted = 0;
        double local_start = 0, peer_start = 0;
        bool tracking = false;
    };
    std::map<Mac, Peer> peers;
public:
    void clear() { peers.clear(); }
    void contact(const Mac& mac, std::uint64_t now) { peers[mac].contacted = now; }
    void receive(const Mac& mac, const Report& report, std::uint64_t now) {
        auto& p = peers[mac];
        if (report.peer_ms < p.report.peer_ms) p.tracking = false;
        p.report = report; p.heard = now;
    }
    Mac waiting(const Mac& self, double local_ms, std::uint64_t now) {
        Mac target{};
        double largest = allowance;
        for (auto iter = peers.begin(); iter != peers.end();) {
            auto& p = iter->second;
            if (now - std::max(p.heard, p.contacted) > 6000) {
                iter = peers.erase(iter);
                continue;
            }
            const auto mac = iter++->first;
            // Only synchronize hunters exchanging game frames in this hunt.
            if (!p.heard || !p.contacted || now - p.heard > 1800 || now - p.contacted > 3000) {
                p.tracking = false; continue;
            }
            if (!p.tracking || p.report.waiting == self) {
                p.local_start = local_ms; p.peer_start = p.report.peer_ms; p.tracking = true; continue;
            }
            const double lead = (local_ms - p.local_start) - (p.report.peer_ms - p.peer_start);
            if (lead > largest) { largest = lead; target = mac; }
        }
        return target;
    }
};
}

