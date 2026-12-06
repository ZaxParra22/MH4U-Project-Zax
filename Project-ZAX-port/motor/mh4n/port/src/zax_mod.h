// (0.4.40, Project Zax) the mod (code under GPL-3.0 carried to the port: see THIRD_PARTY_NOTICES) when it
// is the code mod: the options its START menu's Mod Settings keeps, for the port's panel (Ajustes › Mods › Gestionar
// mods) and its buttons. Included in hooks.cpp's private namespace, after ITEM_BOX_OWNER ([save_control], the
// save object). The rules are zax_mod_zone.h's; here they run over the game's memory, on the emulation thread,
// once a frame (Frame, after the game's): the requests of the app's panel are applied as the mod's own menu applies a
// choice (in memory: the game writes the zone into the save file with the rest, when the player saves), and the reading
// the panel shows is taken again.
//
// The block is found once, in the running code: at its place in bc28434's layout (generated/code_space.json,
// mod_options_data 0x0135CA34), else by its magic in the code past the game's own (another build of the mod puts it
// elsewhere), and only where the host says the memory is mapped (Platform::GuestMapped): without the mod, or on a
// host that can't tell, nothing is read and the panel says the mod isn't there.
#include "zax_mod_zone.h"

constexpr u32 MOD_DATA_GUESS = 0x0135CA34;   // bc28434: mod_options_data
constexpr u32 MOD_SCAN_FROM = 0x0111E000;    // past the game's code and bss: a code mod's own blocks start here
constexpr u32 MOD_SCAN_TO = 0x01800000;

/// The game's memory as zax_mod_zone.h reads it.
struct ModMemory {
    RCtx* ctx;
    u32 r8(u32 a) { return rd8(ctx, a); }
    u32 r16(u32 a) { return rd16(ctx, a); }
    u32 r32(u32 a) { return rd32(ctx, a); }
    void w8(u32 a, u32 v) { wr8(ctx, a, v); }
    void w16(u32 a, u32 v) { wr16(ctx, a, v); }
    void w32(u32 a, u32 v) { wr32(ctx, a, v); }
    bool mapped(u32 a, u32 size) { return P().GuestMapped(a, size); }
};

struct ZaxModRequest {
    int id;     // an option, or -1: the item wheel
    int place;  // its place; the wheel: 1 on, 2 off
};
std::mutex mod_lock;
ZaxModState mod_state;                    // (mod_lock) the last reading
std::vector<ZaxModRequest> mod_requests;  // (mod_lock) for the next frame
bool mod_probed = false;                      // (the emulation thread's, as the rest)
u32 mod_data = 0, mod_zone_at = 0, mod_frames = 0;
u16 mod_version = 0;

/// The character's zone, or 0 without a save (the title screen: the mod's own menu changes nothing there either).
u32 ModZone(RCtx* ctx) {
    const u32 save = rd32(ctx, ITEM_BOX_OWNER);
    if (save == 0) return 0;
    const u32 zone = save + zax_mods::kSaveData + mod_zone_at;
    return P().GuestMapped(zone, zax_mods::kZoneBytes) ? zone : 0;
}

ZaxModState ModRead(RCtx* ctx) {
    ModMemory m{ctx};
    ZaxModState s;
    s.found = true;
    s.version = mod_version;
    const u32 zone = ModZone(ctx);
    const bool ours = zax_mods::ZoneOurs(m, zone, mod_version);
    s.saved = zone != 0;
    for (int id = 0; id < ZaxModState::kOptions; ++id) {
        const zax_mods::Option o = zax_mods::OptionAt(m, mod_data, id);
        bool chosen = false;
        s.count[id] = static_cast<std::uint8_t>(o.count);
        s.initial[id] = static_cast<std::uint8_t>(o.initial);
        s.value[id] = static_cast<std::uint8_t>(zax_mods::Value(m, zone, ours, o, &chosen));
        s.chosen[id] = chosen;
    }
    s.wheel = static_cast<std::uint8_t>(zax_mods::Wheel(m, zone, ours));
    return s;
}

void ZaxModStep(RCtx* ctx) {
    ModMemory m{ctx};
    if (!mod_probed) {
        mod_probed = true;
        mod_data = zax_mods::Find(m, MOD_DATA_GUESS, MOD_SCAN_FROM, MOD_SCAN_TO);
        if (mod_data != 0) {
            mod_zone_at = rd32(ctx, mod_data);
            mod_version = static_cast<u16>(rd16(ctx, mod_data + 8));
            int present = 0;
            for (int id = 0; id < ZaxModState::kOptions; ++id) present += zax_mods::OptionAt(m, mod_data, id).count != 0;
            LogInfo("zax mods: its options at {:08X} (zone {:X}, version {}, {} options): the port's panel and buttons",
                    mod_data, mod_zone_at, mod_version, present);
        }
    }
    if (mod_data == 0) return;
    std::vector<ZaxModRequest> requests;
    {
        std::lock_guard lock(mod_lock);
        requests.swap(mod_requests);
    }
    const u32 zone = requests.empty() ? 0 : ModZone(ctx);
    for (const ZaxModRequest& r : requests) {
        if (r.id < 0) {
            if (zax_mods::SetWheel(m, zone, mod_version, r.place == 1))
                LogInfo("zax mods: the item wheel {}", r.place == 1 ? "on" : "off");
        } else if (zax_mods::Choose(m, zone, mod_version, zax_mods::OptionAt(m, mod_data, r.id), static_cast<u32>(r.place))) {
            LogInfo("zax mods: option {} to its value {}", r.id, r.place);
        }
    }
    // the reading: every few frames, and at once after a change
    if (!requests.empty() || mod_frames++ % 8 == 0) {
        const ZaxModState s = ModRead(ctx);
        std::lock_guard lock(mod_lock);
        mod_state = s;
    }
}
