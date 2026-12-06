// (0.4.59, Project ZAX) The hunter's own bars, drawn by the app in place of the game's.
//
// The option zax_vitals_bars (on from the start: part of the port, Menú › Funciones turns it off, live) does two things, and neither changes
// a number of the game:
//
//   - the game's own health and stamina bars are drawn off the picture: the two layout objects of the HUD's "bars"
//     part that are the bars themselves (the frame of both, D07F4AA2, and the health's fill, 8293D551), 2000 pixels
//     below it, exactly as the layout editor's hud_hidden does with a whole part. The part's other objects stay where
//     they are (the Frenzy virus' mark, 8D5C9685), and the part keeps its place, its size and "shown": the app draws
//     its bars there, when the game would draw its own;
//   - once a frame the local hunter's health, the health he can get back, its maximum, his stamina and its maximum are
//     read and kept for the app (Vitals(), any thread).
//
// Where the game keeps them (USA 1.3.0; the HUD's own step, FUN_00b7f620(hunter), reads the same five to size its
// panes: health / maximum * clamp(maximum / 100, 0.7, 1.5), red / maximum * the same, stamina / 600, maximum / 600):
//   state = [hunter + 0xe30]                         (the object that also holds his place, +0x10, +0x18)
//   state + 0x34c  s16  health                       FUN_00b6b46c(hunter, change) adds to it, 0 to the maximum
//   state + 0x34e  s16  its maximum                  100 at the start of a quest, 150 at most
//   state + 0x35c  s16  the health he can get back   never under the health (FUN_00b6b46c raises it with it)
//   state + 0x354  f32  stamina                      FUN_00b2ac.. adds to it, 0 to the maximum
//   state + 0x358  f32  its maximum                  150 to 900 (FUN_00b2aa80 clamps it): 600 is the bar's "100"
#pragma once

namespace ZaxVitals {

constexpr u32 HUNTER_STATE = 0xe30;
constexpr u32 STATE_HEALTH = 0x34c, STATE_HEALTH_MAX = 0x34e, STATE_HEALTH_RED = 0x35c;
constexpr u32 STATE_STAMINA = 0x354, STATE_STAMINA_MAX = 0x358;
constexpr u32 BARS_FRAME = 0xD07F4AA2, BARS_HEALTH = 0x8293D551;  // (HUD_OBJECTS: the two that are the bars)

std::mutex vitals_mutex;
HunterVitals vitals_shared;            // Vitals(), under the mutex
std::atomic<bool> vitals_on{false};    // VitalsBarsOn()
std::atomic<int> vitals_style{0};      // VitalsStyle()
u32 vitals_told_epoch = 0xffffffff;    // the quest whose first reading is in the log
bool vitals_told_hidden = false;

/// The layout object `hash` of the HUD's bars part is one the app's bars stand in for (drawn off the picture then).
// (0.2.0-beta, Zax: «que se separe de la vida, que no esté estorbando») the Frenzy virus' mark at the bars' left end
// (ui202_virus) was drawn only while the hunter had the Frenzy; (132, Zax: «que sea independiente junto a esos
// cuadros negros») it is a part of its own now (hooks.cpp, HUD_FRENZY), out of the bars' box, drawn as the game draws
// it and hidden only from the HUD editor
std::atomic<bool> frenzy_on{false};
bool Replaces(u32 hash) {
    if (!options.zax_vitals_bars || (hash != BARS_FRAME && hash != BARS_HEALTH)) return false;
    if (!vitals_told_hidden) {
        vitals_told_hidden = true;
        LogInfo("vitals: the game's own health and stamina bars are drawn off the picture (the app draws its own)");
    }
    return true;
}

/// (0.2.0-beta, «Línea») the game's own sharpness gauge (ui202_kireaji and its "going down" mark) while the app draws
/// the blade in its place: off the picture as the bars are, the part keeping its place and size. Only with a blade
/// whose sharpness was read (sharp_shown): with a bow or a bowgun the game's gauge stays.
constexpr u32 SHARPNESS_GAUGE = 0xBD56507D, SHARPNESS_DOWN = 0x74EDBE16;
std::atomic<bool> sharp_shown{false};
bool ReplacesSharpness(u32 hash) {
    // (Motor Zax 135, Zax: «el filo… para activar y quitar»: «Filo del arma» its own switch) not tied to the bars now
    return options.zax_sharp_style == 2 && sharp_shown.load(std::memory_order_relaxed) &&
           (hash == SHARPNESS_GAUGE || hash == SHARPNESS_DOWN);
}

/// His blade's sharpness, read from the game (zax_mod_port.h: ModBladeWork, FN_MOD_SHARPNESS_ENDS).
void ReadSharpness(RCtx* ctx, HunterVitals& v) {
    u32 status = 0;
    const u32 work = ModBladeWork(ctx, &status);
    const u32 equipment = rd32(ctx, MOD_EQUIPMENT);
    if (work == 0 || !HeapPointer(equipment)) return;
    const int level = rd8(ctx, work + MOD_LEVEL);
    if (level < 0 || level >= MOD_LEVELS) return;
    const u32 ends = CallGame(ctx, FN_MOD_SHARPNESS_ENDS, {equipment, status + MOD_WEAPON});
    if (ends == 0 || !P().GuestMapped(ends, 2 * MOD_LEVELS)) return;
    int last = 0;
    for (int i = 0; i < MOD_LEVELS; ++i) {
        int e = static_cast<s16>(rd16(ctx, ends + 2 * i));
        if (e < last || e > 1000) return;
        v.sharp_ends[i] = last = e;
    }
    const int cap = static_cast<s16>(rd16(ctx, work + MOD_CAP));
    if (cap > 0 && cap <= 1000)
        for (int& e : v.sharp_ends) e = std::min(e, cap);
    v.sharp_points = std::clamp(static_cast<int>(static_cast<s16>(rd16(ctx, work + MOD_SHARPNESS))), 0, v.sharp_ends[6]);
    v.sharp_level = level;
    v.sharp_known = v.sharp_ends[6] > 0;
}

void Publish(const HunterVitals& v) {
    std::lock_guard lock(vitals_mutex);
    vitals_shared = v;
}

/// (0.4.60, Zax: «de la vida hazlo como sea posible») What ails the hunter, read where the game's party list reads it
/// for its status icons. FUN_00b9226c (the list's step for a hunter) takes three words of his work (hunter + 0xa29c):
/// + 0x1f4 and + 0x1f8, and + 0x800 (FUN_00b315e0); FUN_00b8a7b8 walks the table of the ailments' icon (0x00ed1a24,
/// 27 entries of 8 bytes: the word, 0 for + 0x1f4 and 1 for + 0x1f8, and the bit) and FUN_00b8a4d4 draws each one's
/// cell of the party list's sheet (qst_icon_BM_MQ_NOMIP, 14 by 18 cells, the cells by the table at 0x00b8a754). What
/// those cells show:
///   + 0x1f4: bit 0 poison, 19 noxious poison, 1 sleep, 2 paralysis, 3 stun, 7 snowman, 11 stench, 15 blastblight,
///            26 bleeding (21 webbed, 16 and 25 others: no colour of their own)
///   + 0x1f8: bits 0-1 fireblight (and its strong one), 2-3 water, 4-5 thunder, 6-7 ice, 8-9 dragon, 10-11 defense and
///            resistance down (the Nulberry, FUN_00b15cfc, clears bits 0 to 11), 23-25 the Frenzy virus
/// When several are on, the one that matters most to him is the colour: what holds him still first.
constexpr u32 HUNTER_WORK = 0xa29c, WORK_AILMENTS = 0x1f4, WORK_BLIGHTS = 0x1f8;
u32 blight_told = 0;
u32 blight_words[2] = {0, 0};  // (171) the two words as last read, for the app's badges over the health (0 0: not read)

int Blight(RCtx* ctx, u32 hunter) {
    blight_words[0] = blight_words[1] = 0;
    if (hunter == 0 || !P().GuestMapped(hunter + HUNTER_WORK, 4)) return 0;
    const u32 work = rd32(ctx, hunter + HUNTER_WORK);
    if (!HeapPointer(work) || !P().GuestMapped(work + WORK_AILMENTS, 8)) return 0;
    const u32 a = rd32(ctx, work + WORK_AILMENTS), b = rd32(ctx, work + WORK_BLIGHTS);
    blight_words[0] = a, blight_words[1] = b;
    const auto A = [&](u32 bits) { return (a & bits) != 0; };
    const auto B = [&](u32 bits) { return (b & bits) != 0; };
    int blight = 0;
    if (A(1u << 2)) blight = 8;                                // paralysis
    else if (A(1u << 1)) blight = 9;                           // sleep
    else if (A(1u << 3)) blight = 10;                          // stun
    else if (A(1u << 7)) blight = 15;                          // snowman
    else if (A(1u << 0 | 1u << 19)) blight = 6;                // poison, noxious poison
    else if (A(1u << 26)) blight = 12;                         // bleeding
    else if (A(1u << 15)) blight = 7;                          // blastblight
    else if (B(3u << 0)) blight = 1;                           // fireblight
    else if (B(3u << 4)) blight = 2;                           // thunderblight
    else if (B(3u << 2)) blight = 3;                           // waterblight
    else if (B(3u << 6)) blight = 4;                           // iceblight
    else if (B(3u << 8)) blight = 5;                           // dragonblight
    else if (A(1u << 11)) blight = 14;                         // stench
    else if (B(3u << 10)) blight = 13;                         // defense or resistance down
    else if (B(7u << 23)) blight = 11;                         // the Frenzy
    frenzy_on.store(B(7u << 23), std::memory_order_relaxed);
    const u32 told = static_cast<u32>(blight) << 24 ^ (a & 0x00ffffff);
    if (blight != 0 && told != blight_told)
        LogInfo("vitals: the hunter's ailments 0x{:08x} 0x{:08x}: the bars' colour {}", a, b, blight);
    blight_told = blight != 0 ? told : 0;
    return blight;
}

/// Once a frame, after the game's (hooks.cpp's Frame, after UpdateGameState).
void Frame(RCtx* ctx) {
    const bool on = options.zax_vitals_bars;
    vitals_on.store(on, std::memory_order_relaxed);
    vitals_style.store(options.zax_vitals_style, std::memory_order_relaxed);
    HunterVitals v;
    v.hidden = (options.hud_hidden >> HUD_BARS & 1) != 0;
    v.quest = hud_quest_epoch;
    // (135) the Rise blade (zax_sharp_style 2) is read with the bars off too: it has its own switch now
    if (!on && options.zax_sharp_style != 2) {
        sharp_shown.store(false, std::memory_order_relaxed);
        vitals_told_hidden = false;
        if (vitals_told_epoch != 0xffffffff) vitals_told_epoch = 0xffffffff, Publish(v);
        return;
    }
    const u32 hunter = HunterHere(ctx);  // (zax_mod_port.h)
    const u32 state = hunter && P().GuestMapped(hunter + HUNTER_STATE, 4) ? rd32(ctx, hunter + HUNTER_STATE) : 0;
    if (HeapPointer(state) && P().GuestMapped(state + STATE_HEALTH, 0x14)) {
        v.health = static_cast<s16>(rd16(ctx, state + STATE_HEALTH));
        v.health_max = static_cast<s16>(rd16(ctx, state + STATE_HEALTH_MAX));
        v.health_red = static_cast<s16>(rd16(ctx, state + STATE_HEALTH_RED));
        v.stamina = ReadF32(ctx, state + STATE_STAMINA);
        v.stamina_max = ReadF32(ctx, state + STATE_STAMINA_MAX);
        // what the game's own bars need to be drawn (FUN_00b7f620 returns without them), and nothing out of its ranges
        v.known = v.health_max > 0 && v.health_max <= 150 && v.health >= 0 && v.health <= v.health_max &&
                  std::isfinite(v.stamina) && std::isfinite(v.stamina_max) && v.stamina_max > 0.0f &&
                  v.stamina_max <= 900.0f && v.stamina >= 0.0f && v.stamina <= v.stamina_max + 0.5f;
        if (vitals_told_epoch != hud_quest_epoch) {  // (a line a quest: what the first reading was)
            vitals_told_epoch = hud_quest_epoch;
            LogInfo("vitals: quest {}: the hunter's health {} of {} ({} he can get back), stamina {:.0f} of {:.0f}{}",
                    hud_quest_epoch, v.health, v.health_max, v.health_red, v.stamina, v.stamina_max,
                    v.known ? "" : ": out of the game's ranges, the app's bars are not drawn");
        }
    }
    v.blight = v.known ? Blight(ctx, hunter) : 0;
    if (v.known) v.ailments = blight_words[0], v.blights = blight_words[1];
    if (v.known && options.zax_sharp_style == 2) ReadSharpness(ctx, v);
    v.effects = options.zax_vitals_fx;
    sharp_shown.store(v.sharp_known, std::memory_order_relaxed);
    Publish(v);
}

}  // namespace ZaxVitals
