// (0.4.40, Project Zax) Heavenfall (popzol and BlitzWOLF, GPL-3.0: github.com/popzol/4u-heavenfall-mod-beta) when it
// is the code mod: the options its START menu's Mod Settings keeps, for the port's panel (Ajustes › Mods › Gestionar
// Heavenfall) and its buttons. Included in hooks.cpp's private namespace, after ITEM_BOX_OWNER ([save_control], the
// save object). The rules are zax_heavenfall_zone.h's; here they run over the game's memory, on the emulation thread,
// once a frame (Frame, after the game's): the requests of the app's panel are applied as the mod's own menu applies a
// choice (in memory: the game writes the zone into the save file with the rest, when the player saves), and the reading
// the panel shows is taken again.
//
// The block is found once, in the running code: at its place in bc28434's layout (generated/code_space.json,
// mod_options_data 0x0135CA34), else by its magic in the code past the game's own (another build of the mod puts it
// elsewhere), and only where the host says the memory is mapped (Platform::GuestMapped): without the mod, or on a
// host that can't tell, nothing is read and the panel says Heavenfall isn't there.
#include "zax_heavenfall_zone.h"

constexpr u32 HF_DATA_GUESS = 0x0135CA34;   // bc28434: mod_options_data
constexpr u32 HF_SCAN_FROM = 0x0111E000;    // past the game's code and bss: a code mod's own blocks start here
constexpr u32 HF_SCAN_TO = 0x01800000;

/// The game's memory as zax_heavenfall_zone.h reads it.
struct HfMemory {
    RCtx* ctx;
    u32 r8(u32 a) { return rd8(ctx, a); }
    u32 r16(u32 a) { return rd16(ctx, a); }
    u32 r32(u32 a) { return rd32(ctx, a); }
    void w8(u32 a, u32 v) { wr8(ctx, a, v); }
    void w16(u32 a, u32 v) { wr16(ctx, a, v); }
    void w32(u32 a, u32 v) { wr32(ctx, a, v); }
    bool mapped(u32 a, u32 size) { return P().GuestMapped(a, size); }
};

struct HeavenfallRequest {
    int id;     // an option, or -1: the item wheel
    int place;  // its place; the wheel: 1 on, 2 off
};
std::mutex hf_lock;
HeavenfallState hf_state;                    // (hf_lock) the last reading
std::vector<HeavenfallRequest> hf_requests;  // (hf_lock) for the next frame
bool hf_probed = false;                      // (the emulation thread's, as the rest)
u32 hf_data = 0, hf_zone_at = 0, hf_frames = 0;
u16 hf_version = 0;

/// The character's zone, or 0 without a save (the title screen: the mod's own menu changes nothing there either).
u32 HfZone(RCtx* ctx) {
    const u32 save = rd32(ctx, ITEM_BOX_OWNER);
    if (save == 0) return 0;
    const u32 zone = save + zax_hf::kSaveData + hf_zone_at;
    return P().GuestMapped(zone, zax_hf::kZoneBytes) ? zone : 0;
}

HeavenfallState HfRead(RCtx* ctx) {
    HfMemory m{ctx};
    HeavenfallState s;
    s.found = true;
    s.version = hf_version;
    const u32 zone = HfZone(ctx);
    const bool ours = zax_hf::ZoneOurs(m, zone, hf_version);
    s.saved = zone != 0;
    for (int id = 0; id < HeavenfallState::kOptions; ++id) {
        const zax_hf::Option o = zax_hf::OptionAt(m, hf_data, id);
        bool chosen = false;
        s.count[id] = static_cast<std::uint8_t>(o.count);
        s.initial[id] = static_cast<std::uint8_t>(o.initial);
        s.value[id] = static_cast<std::uint8_t>(zax_hf::Value(m, zone, ours, o, &chosen));
        s.chosen[id] = chosen;
    }
    s.wheel = static_cast<std::uint8_t>(zax_hf::Wheel(m, zone, ours));
    return s;
}

void HeavenfallStep(RCtx* ctx) {
    HfMemory m{ctx};
    if (!hf_probed) {
        hf_probed = true;
        hf_data = zax_hf::Find(m, HF_DATA_GUESS, HF_SCAN_FROM, HF_SCAN_TO);
        if (hf_data != 0) {
            hf_zone_at = rd32(ctx, hf_data);
            hf_version = static_cast<u16>(rd16(ctx, hf_data + 8));
            int present = 0;
            for (int id = 0; id < HeavenfallState::kOptions; ++id) present += zax_hf::OptionAt(m, hf_data, id).count != 0;
            LogInfo("heavenfall: its options at {:08X} (zone {:X}, version {}, {} options): the port's panel and buttons",
                    hf_data, hf_zone_at, hf_version, present);
        }
    }
    if (hf_data == 0) return;
    std::vector<HeavenfallRequest> requests;
    {
        std::lock_guard lock(hf_lock);
        requests.swap(hf_requests);
    }
    const u32 zone = requests.empty() ? 0 : HfZone(ctx);
    for (const HeavenfallRequest& r : requests) {
        if (r.id < 0) {
            if (zax_hf::SetWheel(m, zone, hf_version, r.place == 1))
                LogInfo("heavenfall: the item wheel {}", r.place == 1 ? "on" : "off");
        } else if (zax_hf::Choose(m, zone, hf_version, zax_hf::OptionAt(m, hf_data, r.id), static_cast<u32>(r.place))) {
            LogInfo("heavenfall: option {} to its value {}", r.id, r.place);
        }
    }
    // the reading: every few frames, and at once after a change
    if (!requests.empty() || hf_frames++ % 8 == 0) {
        const HeavenfallState s = HfRead(ctx);
        std::lock_guard lock(hf_lock);
        hf_state = s;
    }
}
