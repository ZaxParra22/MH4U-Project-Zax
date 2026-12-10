// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
// MH4U-Project Zax (Zax, 0.4.72): the parts of the room's voice that need neither the room nor SDL nor Java (zax_voz.cpp):
// the voice's frames on the wire, the open microphone's gate and each voice's queue. Plain C++, tested on a PC
// (tools/pruebas/zax_voz_prueba.cpp).
#pragma once

#include <algorithm>
#include <cmath>
#include <cstdint>
#include <cstring>
#include <deque>
#include <optional>
#include <vector>

namespace zax_voz {

// The voice travels as local-wireless frames of the room the game plays in, of a kind of the port's own ('V'; the
// clock's sync is 0x4d): the room relays them as it relays every frame, to one member or to all. Only MH4U-Project Zax
// reads them; Azahar and the other MH4U apps pass over a kind they don't know.
constexpr std::uint8_t kFrameType = 0x56;
constexpr std::uint8_t kMagic[4] = {'Z', 'V', 'O', 'Z'};
constexpr std::uint8_t kVersion = 1;
enum class Kind : std::uint8_t {
    Hello = 1,  ///< to all, every few seconds while the voice is on: «I'm in the voice»
    Ack = 2,    ///< to the one who said Hello: «so am I»
    Voice = 3,  ///< to each one in the voice: Opus frames
    Bye = 4,    ///< to all: «I left the voice»
};
constexpr int kRate = 16000;           // Hz, mono: a voice's band, in little data
constexpr int kFrame = 320;            // 20 ms
constexpr int kFramesPerPacket = 3;    // 60 ms a packet: about 17 a second, only while someone speaks (135: was 2,
                                        // 25 a second: fewer packets on the room's link the game shares)
constexpr std::size_t kMaxFrameBytes = 400;

struct Message {
    Kind kind = Kind::Hello;
    std::uint16_t seq = 0;
    std::vector<std::vector<std::uint8_t>> frames;
};

inline std::vector<std::uint8_t> Encode(Kind kind, std::uint16_t seq = 0,
                                        const std::vector<std::vector<std::uint8_t>>& frames = {}) {
    std::vector<std::uint8_t> out(kMagic, kMagic + 4);
    out.push_back(kVersion);
    out.push_back(static_cast<std::uint8_t>(kind));
    if (kind == Kind::Voice) {
        out.push_back(static_cast<std::uint8_t>(seq & 0xff));
        out.push_back(static_cast<std::uint8_t>(seq >> 8));
        out.push_back(static_cast<std::uint8_t>(frames.size()));
        for (const auto& f : frames) {
            out.push_back(static_cast<std::uint8_t>(f.size() & 0xff));
            out.push_back(static_cast<std::uint8_t>(f.size() >> 8));
            out.insert(out.end(), f.begin(), f.end());
        }
    }
    return out;
}

inline std::optional<Message> Decode(const std::uint8_t* p, std::size_t n) {
    if (p == nullptr || n < 6 || std::memcmp(p, kMagic, 4) != 0 || p[4] != kVersion) return std::nullopt;
    Message m;
    if (p[5] < static_cast<std::uint8_t>(Kind::Hello) || p[5] > static_cast<std::uint8_t>(Kind::Bye)) return std::nullopt;
    m.kind = static_cast<Kind>(p[5]);
    if (m.kind != Kind::Voice) return m;
    if (n < 9) return std::nullopt;
    m.seq = static_cast<std::uint16_t>(p[6] | (p[7] << 8));
    const int count = p[8];
    if (count < 1 || count > 4) return std::nullopt;
    std::size_t at = 9;
    for (int i = 0; i < count; ++i) {
        if (at + 2 > n) return std::nullopt;
        const std::size_t len = static_cast<std::size_t>(p[at] | (p[at + 1] << 8));
        at += 2;
        if (len == 0 || len > kMaxFrameBytes || at + len > n) return std::nullopt;
        m.frames.emplace_back(p + at, p + at + len);
        at += len;
    }
    return m;
}

// The loudness of a frame, in dB below full scale (-90 for silence)
inline float Dbfs(const std::int16_t* pcm, int n) {
    double sum = 0;
    for (int i = 0; i < n; ++i) sum += static_cast<double>(pcm[i]) * pcm[i];
    const double rms = n > 0 ? std::sqrt(sum / n) : 0;
    return rms < 1 ? -90.f : static_cast<float>(20 * std::log10(rms / 32768.0));
}

// The open microphone's gate (Zax's choice B): a voice opens it after two frames above the threshold; it stays open
// 400 ms after the voice falls under it, 4 dB lower (a word's tail). The sensitivity, 0 to 100, puts the threshold from
// -30 dBFS (only a near, loud voice) to -55 dBFS (a soft one; and the room's noise).
struct Gate {
    bool open = false;
    int above = 0;
    int quiet_ms = 0;
    float level = 0;  // the last frame's loudness, 0 (silence, -60 dB) to 1 (-10 dB)

    static float Threshold(int sensitivity) { return -30.f - .25f * static_cast<float>(std::clamp(sensitivity, 0, 100)); }

    // One frame of `ms` milliseconds: true while the gate is open after it
    bool Feed(const std::int16_t* pcm, int n, int sensitivity, int ms = 20) {
        const float db = Dbfs(pcm, n), at = Threshold(sensitivity);
        level = std::clamp((db + 60.f) / 50.f, 0.f, 1.f);
        if (!open) {
            above = db > at ? above + 1 : 0;
            if (above >= 2) open = true, quiet_ms = 0;
        } else if (db > at - 4.f) {
            quiet_ms = 0;
        } else if ((quiet_ms += ms) > 400) {
            open = false, above = 0;
        }
        return open;
    }
};

// A voice's queue on the way to the speaker: its frames in their order, a lost packet's frames as empty ones (Opus makes
// them up), at most `max` waiting (older ones go: the delay doesn't grow). It plays once `prebuffer` frames are in, and
// gathers again when it runs dry.
struct Jitter {
    // A packet this far behind the next one (10 s of talk) is no late one: its sender began counting again
    static constexpr std::uint16_t kStartedOver = 250;
    std::deque<std::vector<std::uint8_t>> frames;
    std::uint16_t next = 0;
    bool known = false, playing = false;

    void Push(std::uint16_t seq, std::vector<std::vector<std::uint8_t>> in, std::size_t max) {
        if (known) {
            const std::uint16_t gap = static_cast<std::uint16_t>(seq - next);
            const std::uint16_t behind = static_cast<std::uint16_t>(next - seq);
            if (gap >= 0x8000 && behind <= kStartedOver) return;  // (an old packet: already played or given up)
            if (gap >= 0x8000) {  // (far behind: the sender started over, its app opened again: from here on)
                frames.clear();
                playing = false;
                known = false;
            }
        }
        if (known) {
            const std::uint16_t gap = static_cast<std::uint16_t>(seq - next);
            const std::size_t lost = std::min<std::size_t>(gap, 3) * static_cast<std::size_t>(kFramesPerPacket);
            for (std::size_t i = 0; i < lost; ++i) frames.emplace_back();
        }
        known = true;
        next = static_cast<std::uint16_t>(seq + 1);
        for (auto& f : in) frames.push_back(std::move(f));
        while (frames.size() > max) frames.pop_front();
    }

    bool Pop(std::vector<std::uint8_t>* out, std::size_t prebuffer) {
        if (!playing) {
            if (frames.size() < prebuffer) return false;
            playing = true;
        }
        if (frames.empty()) {
            playing = false;
            return false;
        }
        *out = std::move(frames.front());
        frames.pop_front();
        return true;
    }

    void Clear() {
        frames.clear();
        known = playing = false;
    }
};

}  // namespace zax_voz
