// (0.2.0-beta, Project Zax) The hunter's weapon as the game itself keeps it, for the app's «Botones vivos».
//
// Once a frame the local hunter's weapon state is read and kept for the app (Weapon(), any thread). Nothing is written
// to the game: a wrong number here can only show a wrong mark on a key, and a number that is out of the game's own
// ranges is handed over as -1 (the app leaves that one mark off; the rest of the reading stands).
//
// Where the game keeps it (USA 1.3.0). Nothing below was measured on a phone: every place was read in the game's own
// code, in the functions that say what each number means. The game still carries its debug properties' names, and
// they name the two objects and most of the fields:
//   work  = [hunter + 0xa29c]   "pw"   (the registrations name pw->mTameLv, pw->reload_num, pw->bottle_gauge...)
//   state = [hunter + 0xe30]    "pbw"  (pbw->pl_type, pbw->special_gauge, pbw->special_gauge2...)
//
// FUN_00b8f53c is the HUD's step for the weapon's own gauge; it branches on state+0x31 (pl_type, the weapon's kind)
// through the table at 0x00b901e4 and reads, for each weapon, exactly what it draws:
//   long sword (7)     state+0x36c s16  the spirit gauge, 0 to 100 (drawn * 0.01)
//                      state+0x36e s16  its low byte: the aura's level, 0 none, 1 white, 2 yellow, 3 red
//                                       (FUN_00b409e4; FUN_00b3ac0c adds to it and stops at 3)
//                      work+0x060  f32  the level's time left: it starts at the game's table's value for the level
//                                       (0x0100c254, s16 by level: 23400, 16200, 7200) and runs down to 0
//                      work+0x1f4  bit 27: the gauge is held full (FUN_00b64330)
//   dual blades (11)   state+0x36c s16  the demon gauge, 0 to 100
//                      work+0x265  u8   bit 0 the demon mode, bit 1 the archdemon mode (FUN_00b64330, FUN_00b6c4ec;
//                                       FUN_00b34514 fills the gauge only with bit 0 and sets bit 1 at 100)
//   switch axe (8)     work+0x57e  s16  the phial gauge, 0 to 100; from 42 up the sword can be used (FUN_00b42428)
//                      work+0x000  u8   1 the sword mode, 0 the axe (the weapon's virtual +0xac, FUN_00cabfc8; the
//                                       hunter walks at 0.85 with it, FUN_00b43720, as with a great sword out)
//   charge blade (14)  work+0x000  u8   1 the sword and shield, 0 the axe (virtual +0xac, FUN_00cc2b0c; FUN_00cc300c
//                                       starts it at 1 with work+0x515 = 5 phials, 6 with the skill)
//                      work+0x514  u8   the phials filled, of work+0x515 (the HUD lights slot i when 0x514 >= i + 1)
//                      state+0x36c s16  the sword's energy; FUN_00b437b0 gives its level: 30 yellow, 46 red, 72 over
//                      state+0x36e s16  over 0: the shield is charged (4: about to end); work+0x060 its time left, of
//                                       18000 at most (FUN_00cc5d84 adds to it and stops there)
//   insect glaive (13) work+0x1f4  bits 22, 23, 24: the red, orange and white extracts (FUN_00b34a9c; the HUD's three
//                                       lights are 22, 24, 23 in that order)
//                      work+0x934  s16  the kinsect's stamina
//                      [hunter + 0xace0] the kinsect: its state is the byte +0xe31 and the word +0xe34
//                                       (FUN_00341114 sets both). FUN_0033dbcc, the order the hunter gives it, treats
//                                       (0, 3) as the kinsect at rest on the arm: a recall does nothing there and only
//                                       there a launch starts (states (0, 4) and (0, 5)). Any other state: it is out.
//
// The bowguns and the gunlance keep their load in the same two bytes (the game's names: reload_flag, reload_num):
//   work+0x514  u8   rounds or shells loaded, of work+0x515 (FUN_00ca4f20, the bowguns' reload, fills 0x514 up to 0x515
//                    and never over work+0x51e, the rounds left in the pouch; FUN_00cb0978 gives a gunlance 5, 3 or 2
//                    shells by work+0x16c % 3 — normal, long, wide — and one more with the skill)
//   work+0x519  u8   the kind of ammunition loaded
//   work+0x05c  f32  a gunlance: the wyvern's fire cooling, 7200 after a shot down to 0 (FUN_00cb1ce8 sets it, 5400 or
//                    4800 with the skills; FUN_00cb0ef4 runs it down)
//   work+0x50d  u8   the aiming mode is on (FUN_00b166b0 flips it); work+0x50c is over 0 while a quick aim is held
//                    (FUN_00b203cc)
// The bow:
//   work+0x57c  u8   the coating on the string, 0xff none (the HUD's coating panel, FUN_00b8f53c at 0x00b8fb28)
// The charges (great sword, hammer, bow):
//   work+0x174  u8   the charge's level now, work+0x175 the one before (FUN_00b6d468 sets both), work+0x170 f32 the
//                    time held. The great sword's step (FUN_00c9a600) takes the level from the time by the table at
//                    0x01034006: 0 under 50, 1 under 100, 2 under 140, 3 under 170, then 2 again (held too long);
//                    the hammer's (FUN_00c9f970) is the time / 60, 3 at most; the bow's (FUN_00cb4994) the time / 60
//                    up to the bow's own last level (2 or 3: the third or the fourth shot), and it sets bit 19 of
//                    work+0x0ec when the time has gone past it.
// The hunter's move:
//   state+0x370 u8 pl_st, state+0x371 u8 act_st, state+0x372 s16 act_no: the set of moves he is in and the move of it,
//                    as FUN_0029cec4 sets them. The game's own tests read them (FUN_00b3c438: a bowgun's act_st 4 with
//                    act_no 0x1b to 0x1f and 0x21), but no table of them was drawn from the code: they are handed
//                    over as they are and written in the trace, for what a hunt on the phone shows them to be.
#pragma once

namespace ZaxVivos {

constexpr u32 HUNTER_STATE = 0xe30, HUNTER_WORK = 0xa29c, HUNTER_KINSECT = 0xace0;
constexpr u32 STATE_KIND = 0x31, STATE_GAUGE = 0x36c, STATE_GAUGE2 = 0x36e;
constexpr u32 STATE_PL_ST = 0x370, STATE_ACT_ST = 0x371, STATE_ACT_NO = 0x372;
constexpr u32 WORK_FORM = 0x000, WORK_COMMON_TIME = 0x05c, WORK_WEAPON_TIME = 0x060, WORK_QUEST_FLAGS = 0x0ec;
constexpr u32 WORK_ATTACK_TYPE = 0x16c, WORK_CHARGE_TIME = 0x170, WORK_CHARGE = 0x174, WORK_CHARGE_BEFORE = 0x175;
constexpr u32 WORK_CONDITION = 0x1f4, WORK_DEMON = 0x265, WORK_AIM_HELD = 0x50c, WORK_AIM = 0x50d;
constexpr u32 WORK_CLIP = 0x514, WORK_CLIP_SIZE = 0x515, WORK_AMMO = 0x519, WORK_AMMO_LEFT = 0x51e;
constexpr u32 WORK_COATING = 0x57c, WORK_PHIAL = 0x57e, WORK_KINSECT_STAMINA = 0x934;
// (0.2.0-beta 129, Zax: «el botón de sujetarse… solo aparece cuando estás encima del monstruo») u8 pw->mEmRideFlag: the
// hunter rides a monster (the game's own name for it, registered with the player's other work fields, as a u8, by the
// code at 0x00b2c450: pw + 0x800 + 0x1a8)
constexpr u32 WORK_RIDE = 0x9a8, WORK_END = 0x9ac;
constexpr u32 KINSECT_STATE = 0xe31, KINSECT_STEP = 0xe34;
constexpr int WEAPON_GLAIVE = 13;

std::mutex weapon_mutex;
WeaponLive weapon_shared;   // Weapon(), under the mutex
int told_weapon = -2;       // the weapon whose first reading is in the log
u64 told_state = 0;         // trace_weapon: what the last line of the trace said
u32 told_move = 0;

void Publish(const WeaponLive& w) {
    std::lock_guard lock(weapon_mutex);
    weapon_shared = w;
}

/// A timer of the game's as a whole number the app can carry (they run from a few thousand down to 0).
int Whole(float t) {
    return std::isfinite(t) ? static_cast<int>(std::clamp(t, -1.0f, 1000000.0f)) : -1;
}

/// Once a frame, after the game's (hooks.cpp's Frame, after UpdateGameState).
void Frame(RCtx* ctx) {
    WeaponLive w;
    int weapon = -1;
    const u32 hunter = LocalHunter(ctx, &weapon);
    if (hunter == 0 || !P().GuestMapped(hunter + HUNTER_STATE, 4) || !P().GuestMapped(hunter + HUNTER_WORK, 4)) {
        told_weapon = -2;
        Publish(w);
        return;
    }
    const u32 state = rd32(ctx, hunter + HUNTER_STATE), work = rd32(ctx, hunter + HUNTER_WORK);
    if (!HeapPointer(state) || !HeapPointer(work) || !P().GuestMapped(state + STATE_KIND, 1) ||
        !P().GuestMapped(state + STATE_GAUGE, 8) || !P().GuestMapped(work, WORK_END)) {
        told_weapon = -2;
        Publish(w);
        return;
    }
    // the hunter's class, as GameState::weapon has it for the app: the bowguns are one class, and the state's kind
    // (+0x31, what the game's HUD branches on) tells the light one (6) from the heavy (4)
    w.weapon = weapon == WEAPON_BOWGUN ? (rd8(ctx, state + STATE_KIND) == 6 ? 6 : 4) : weapon;
    w.form = rd8(ctx, work + WORK_FORM) == 1 ? 1 : 0;  // (as the weapons' own virtual +0xac asks it)
    w.charge = rd8(ctx, work + WORK_CHARGE);
    w.charge_before = rd8(ctx, work + WORK_CHARGE_BEFORE);
    w.charge_time = Whole(ReadF32(ctx, work + WORK_CHARGE_TIME));
    w.charge_full = (rd32(ctx, work + WORK_QUEST_FLAGS) >> 19 & 1) != 0 ? 1 : 0;
    w.gauge = static_cast<s16>(rd16(ctx, state + STATE_GAUGE));
    w.gauge2 = static_cast<s16>(rd16(ctx, state + STATE_GAUGE2));
    w.demon = rd8(ctx, work + WORK_DEMON) & 3;
    w.phial = static_cast<s16>(rd16(ctx, work + WORK_PHIAL));
    w.clip = rd8(ctx, work + WORK_CLIP);
    w.clip_size = rd8(ctx, work + WORK_CLIP_SIZE);
    w.ammo = rd8(ctx, work + WORK_AMMO);
    w.ammo_left = static_cast<s16>(rd16(ctx, work + WORK_AMMO_LEFT));
    w.coating = rd8(ctx, work + WORK_COATING);
    w.aim = (rd8(ctx, work + WORK_AIM) != 0 ? 1 : 0) | (rd8(ctx, work + WORK_AIM_HELD) != 0 ? 2 : 0);
    w.condition = rd32(ctx, work + WORK_CONDITION);
    w.weapon_time = Whole(ReadF32(ctx, work + WORK_WEAPON_TIME));
    w.common_time = Whole(ReadF32(ctx, work + WORK_COMMON_TIME));
    w.attack_type = rd8(ctx, work + WORK_ATTACK_TYPE);
    w.kinsect_stamina = static_cast<s16>(rd16(ctx, work + WORK_KINSECT_STAMINA));
    w.riding = rd8(ctx, work + WORK_RIDE) != 0 ? 1 : 0;
    w.pl_st = rd8(ctx, state + STATE_PL_ST);
    w.act_st = rd8(ctx, state + STATE_ACT_ST);
    w.act_no = static_cast<s16>(rd16(ctx, state + STATE_ACT_NO));
    if (w.weapon == WEAPON_GLAIVE && P().GuestMapped(hunter + HUNTER_KINSECT, 4)) {
        const u32 kinsect = rd32(ctx, hunter + HUNTER_KINSECT);
        if (HeapPointer(kinsect) && P().GuestMapped(kinsect + KINSECT_STATE, 8))
            w.kinsect = rd8(ctx, kinsect + KINSECT_STATE) == 0 && rd16(ctx, kinsect + KINSECT_STEP) == 3 ? 0 : 1;
    }
    // What the game itself never leaves, for the weapon that uses each number: a charge of 0 to 3 (great sword, hammer,
    // bow), gauges that run from 0 up to about 100 (long sword, dual blades, charge blade; the switch axe's phial), a
    // load of a few. A weapon that does not use a number may have anything there: it is handed over as nothing. A
    // number its own weapon could not hold is handed over as -1, "not known", and the app leaves that one mark off its
    // key: the rest of the reading stands (the form of the two weapons that transform is a byte of its own, and the
    // candidate before this one dropped it with everything else whenever one gauge was past what was expected of it).
    const bool charges = w.weapon == 0 || w.weapon == 2 || w.weapon == 10;
    const bool gauges = w.weapon == 7 || w.weapon == 11 || w.weapon == 14;
    const bool loads = w.weapon == 4 || w.weapon == 6 || w.weapon == 9 || w.weapon == 14;
    int doubts = 0;
    if (!charges) {
        w.charge = w.charge_before = w.charge_time = w.charge_full = 0;
    } else if (w.charge > 3 || w.charge_before > 3 || w.charge_time < 0) {
        w.charge = w.charge_before = -1, w.charge_time = w.charge_full = 0, doubts |= 1;
    }
    if (!gauges) {
        w.gauge = w.gauge2 = 0;
    } else {
        if (w.gauge < 0 || w.gauge > 1000) w.gauge = -1, doubts |= 2;
        if (w.gauge2 < 0 || w.gauge2 > 0xff) w.gauge2 = -1, doubts |= 4;
    }
    if (w.weapon != 8) {
        w.phial = 0;
    } else if (w.phial < 0 || w.phial > 1000) {
        w.phial = -1, doubts |= 8;
    }
    if (!loads) {
        w.clip = w.clip_size = 0;
    } else if (w.clip > 99 || w.clip_size > 99) {
        w.clip = w.clip_size = -1, doubts |= 16;
    }
    w.known = w.weapon >= 0 && w.weapon <= 15;
    if (told_weapon != w.weapon) {  // (a line a weapon: what the first reading was)
        told_weapon = w.weapon;
        LogInfo("vivos: the hunter's weapon {} (kind {}): form {}, charge {}, gauges {} and {}, modes {}, phial {}, "
                "load {} of {}, ammunition {} ({} left), coating {}, kinsect {}{}",
                w.weapon, rd8(ctx, state + STATE_KIND), w.form, w.charge, w.gauge, w.gauge2, w.demon, w.phial, w.clip,
                w.clip_size, w.ammo, w.ammo_left, w.coating, w.kinsect,
                !w.known ? ": not a weapon the app knows, its keys stay as they were"
                : doubts ? fmt::format(": {} out of the game's ranges, left out (-1)",
                                       doubts & 1 ? "the charge" : doubts & 6 ? "a gauge" : doubts & 8 ? "the phial" : "the load")
                         : std::string());
    }
    if (options.trace_weapon) {
        // (trace_weapon / MH4U_TRACE_WEAPON) a line whenever what the keys show changes, to set a hunt's log beside what
        // was done in it: the timers and the charge's time move every frame and are left out of what counts as a change
        u64 now = 1469598103934665603ull;  // (each number mixed in whole: one that is -1 hides none of the others)
        for (const long long v : {static_cast<long long>(w.form), static_cast<long long>(w.charge),
                                  static_cast<long long>(w.gauge), static_cast<long long>(w.gauge2),
                                  static_cast<long long>(w.demon), static_cast<long long>(w.phial),
                                  static_cast<long long>(w.clip), static_cast<long long>(w.clip_size),
                                  static_cast<long long>(w.aim), static_cast<long long>(w.kinsect),
                                  static_cast<long long>(w.condition >> 22 & 0x27),
                                  static_cast<long long>(w.coating != 0xff), static_cast<long long>(w.common_time > 0),
                                  static_cast<long long>(w.ammo), static_cast<long long>(w.riding)}) {
            now = (now ^ static_cast<u64>(v)) * 1099511628211ull;
        }
        const u32 move = static_cast<u32>(w.pl_st) << 24 | static_cast<u32>(w.act_st) << 16 |
                         (static_cast<u32>(w.act_no) & 0xffff);
        if (now != told_state || move != told_move) {
            told_state = now;
            told_move = move;
            LogInfo("vivos: f{} weapon {} move {}:{}:{} form {} charge {} (before {}, time {}) gauges {} {} modes {} "
                    "phial {} load {}/{} ammunition {} coating {} aim {} extracts {:X} kinsect {} timers {} {} riding {}",
                    frames, w.weapon, w.pl_st, w.act_st, w.act_no, w.form, w.charge, w.charge_before, w.charge_time,
                    w.gauge, w.gauge2, w.demon, w.phial, w.clip, w.clip_size, w.ammo, w.coating, w.aim,
                    w.condition >> 22 & 0x27, w.kinsect, w.weapon_time, w.common_time, w.riding);
        }
    }
    Publish(w);
}

}  // namespace ZaxVivos
