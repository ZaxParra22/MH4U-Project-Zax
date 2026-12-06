// (0.4.40, Project Zax) Heavenfall's options in the character's save zone, as its Mod Settings keeps them
// (interface/mod_settings/mod_options.c and .py of github.com/popzol/4u-heavenfall-mod-beta, commit bc28434; GPL-3.0,
// popzol and BlitzWOLF): the block that describes them and the zone's half bytes. Only the rules, over any memory that
// reads and writes guest addresses (Mem: r8, r16, r32, w8, w16, w32 and mapped(address, size)), so the tests run them
// over a buffer; zax_heavenfall.h runs them over the game's memory.
//
// The block `mod_options_data`: u32 the zone's place in the save data, the magic "RADL" (4 bytes), u16 the mod's
// version, three u16 texts, then for each of the 52 options {u8 count (0: the build has no such option), u8 the place it
// was installed with, u8 its first value in the pool, u8 its half byte of the zone (20 + n)}. The zone (48 bytes): the
// magic, u16 the version at 4, the item wheel's switch in byte 7 (bits 0-1: 1 on, 2 off, 0 no choice: off), the
// options' half bytes from byte 10 (0 no choice, else the place + 1). It counts only with the magic and the version: a
// first choice in a zone that isn't the mod's makes it anew (zeros, the magic, the version), as mod_option_choose does.
#pragma once

#include <cstdint>

namespace zax_hf {

constexpr std::uint32_t kMagic = 0x4C444152;      // "RADL" read as a little-endian word
constexpr int kOptions = 52;
constexpr std::uint32_t kBlockBytes = 16 + kOptions * 4;   // the header and the options' table
constexpr std::uint32_t kSaveData = 0x5C;         // the save object's data starts here
constexpr std::uint32_t kSaveBytes = 0x12600;     // the data the save file holds
constexpr std::uint32_t kZoneBytes = 48;
constexpr std::uint32_t kZoneVersion = 4;
constexpr std::uint32_t kZoneWheel = 7;

struct Option {
    std::uint32_t count = 0, initial = 0, first = 0, half = 0;
};

template <class Mem>
Option OptionAt(Mem& m, std::uint32_t block, int id) {
    const std::uint32_t o = block + 16 + 4 * static_cast<std::uint32_t>(id);
    return {m.r8(o), m.r8(o + 1), m.r8(o + 2), m.r8(o + 3)};
}

/// The block at `a`, checked as mod_options.py writes it: the magic, a zone inside the save's data, every option's
/// half byte 20 + n, a count of at most 15 and, for an option the build has, a default among its values and a first
/// value in the pool. At least three options.
template <class Mem>
bool BlockAt(Mem& m, std::uint32_t a) {
    if ((a & 3) != 0 || !m.mapped(a, kBlockBytes)) return false;
    const std::uint32_t zone_at = m.r32(a);
    if (m.r32(a + 4) != kMagic || (zone_at & 3) != 0 || zone_at < 0x100 || zone_at + kZoneBytes > kSaveBytes)
        return false;
    int present = 0;
    for (int id = 0; id < kOptions; ++id) {
        const Option o = OptionAt(m, a, id);
        if (o.half != 20u + static_cast<std::uint32_t>(id) || o.count > 15) return false;
        if (o.count == 0) continue;
        if (o.initial >= o.count || o.first == 0 || o.first + o.count > 256) return false;
        ++present;
    }
    return present >= 3;
}

/// Where the block is: at `guess`, else the first one in the mapped pages of [from, to). 0 if none.
template <class Mem>
std::uint32_t Find(Mem& m, std::uint32_t guess, std::uint32_t from, std::uint32_t to) {
    if (BlockAt(m, guess)) return guess;
    for (std::uint32_t page = from & ~0xFFFu; page < to; page += 0x1000) {
        if (!m.mapped(page, 0x1000)) continue;
        // (the magic is the block's second word: read in this page alone, the block checked where it is)
        for (std::uint32_t w = page; w < page + 0x1000; w += 4) {
            if (m.r32(w) == kMagic && w >= 4 && BlockAt(m, w - 4)) return w - 4;
        }
    }
    return 0;
}

template <class Mem>
bool ZoneOurs(Mem& m, std::uint32_t zone, std::uint16_t version) {
    return zone != 0 && m.r32(zone) == kMagic && m.r16(zone + kZoneVersion) == version;
}

template <class Mem>
void ZoneMake(Mem& m, std::uint32_t zone, std::uint16_t version) {
    if (ZoneOurs(m, zone, version)) return;
    for (std::uint32_t w = 0; w < kZoneBytes; w += 4) m.w32(zone + w, 0);
    m.w32(zone, kMagic);
    m.w16(zone + kZoneVersion, version);
}

/// The place in use of option `o`: the character's choice in an own zone, else the installed one. `chosen` says which.
template <class Mem>
std::uint32_t Value(Mem& m, std::uint32_t zone, bool ours, const Option& o, bool* chosen) {
    *chosen = false;
    if (o.count == 0 || !ours) return o.initial;
    const std::uint32_t v = (m.r8(zone + (o.half >> 1)) >> ((o.half & 1) * 4)) & 0xF;
    if (v == 0 || v > o.count) return o.initial;
    *chosen = true;
    return v - 1;
}

/// mod_option_choose: the zone made the mod's if it isn't, then the option's half byte. False for a place it lacks.
template <class Mem>
bool Choose(Mem& m, std::uint32_t zone, std::uint16_t version, const Option& o, std::uint32_t place) {
    if (zone == 0 || place >= o.count) return false;
    ZoneMake(m, zone, version);
    const std::uint32_t shift = (o.half & 1) * 4, at = zone + (o.half >> 1);
    m.w8(at, (m.r8(at) & ~(0xFu << shift)) | ((place + 1) << shift));
    return true;
}

/// The item wheel's switch: 1 on, 2 off (0: no choice yet, its default: off).
template <class Mem>
std::uint32_t Wheel(Mem& m, std::uint32_t zone, bool ours) {
    return ours ? (m.r8(zone + kZoneWheel) & 3) : 0;
}

template <class Mem>
bool SetWheel(Mem& m, std::uint32_t zone, std::uint16_t version, bool on) {
    if (zone == 0) return false;
    ZoneMake(m, zone, version);
    m.w8(zone + kZoneWheel, (m.r8(zone + kZoneWheel) & ~3u) | (on ? 1u : 2u));
    return true;
}

}  // namespace zax_hf
