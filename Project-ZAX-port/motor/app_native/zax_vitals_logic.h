// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
// (0.4.59, Project ZAX) The hunter's own bars: what they show of his health and stamina, frame by frame.
//
// No drawing and no game here: zax_vitals_bars.h draws what this works out from what mh4n reads of the game
// (Port::Hooks::Vitals()), and the desktop test (docs/encargos/barras-vivas/prueba_barras_vivas.cpp) runs it alone.
//
// The numbers shown are always the game's. What this adds is how the bar gets from one to the next, with the times
// measured in the reference video (docs/encargos/2026-11-26-barras-vida-resistencia.md):
//   - a hit: the tip reaches the new health in 0.10 s; what was lost stays lit 0.45 s, shrinking; then the part he can
//     get back stays as the red part and the rest is gone;
//   - a heal: its target shows at once; the red part fills in 0.12 s and the rest ever faster (7 health a second at
//     first, 2.7 more each second: 31 health in 2.9 s), in 4 s at most; a sweep of 0.4 s when it gets there;
//   - the game's own slow recovery of the red part (a point at a time) is followed as it is;
//   - under half of his maximum the bar is in danger: its tip and its mark say so, and its beat quickens;
//   - the stamina is the game's, as it is: only whether it is rising or falling, and how fast, is worked out here.
#pragma once

#include <algorithm>
#include <cmath>

namespace zax_vitals {

constexpr float kRail = 150.0f;         // the rail's length, in health (the game's most)
constexpr float kStaminaRail = 900.0f;  // ... and in stamina
constexpr float kDrop = 0.10f;          // a hit: the tip reaches the health
constexpr float kFlash = 0.45f;         // ... and what was lost stays lit
constexpr float kRedFill = 0.12f;       // a heal: the red part fills
constexpr float kHealSpeed = 7.0f;      // ... the rest begins at this speed (health a second)
constexpr float kHealGain = 2.7f;       // ... and gains this much each second
constexpr float kHealMost = 4.0f;       // ... in this long at most
constexpr float kHealLeast = 2.5f;      // a rise smaller than this in a frame is the game's own slow recovery
constexpr float kDone = 0.40f;          // the sweep at the heal's end
constexpr float kFade = 0.15f;          // the bars come and go with the game's HUD
constexpr float kDanger = 0.5f;         // of his maximum
constexpr float kCritical = 0.25f;      // (171, Estilo Wilds) of his maximum: under it the health blinks red, wound tight
// (171, Zax's clip of the reference, second by second) the alarm: a heart's trace of fire over the whole HUD for this
// long, when a hit leaves him under kCritical, at each hit while he is there, and when the app says something is about
// to finish him (Input::threat)
constexpr float kAlarm = 1.30f;
constexpr float kStaminaLow = 0.15f;    // of the stamina's rail: it flickers under this
constexpr float kGrow = 0.70f;          // (v2) a maximum that rises (food, a nutrient, an item): its rail grows in this long
constexpr float kGrowLeast = 4.0f;      // ... a rise of at least this (health; stamina: 6 times this) lights it up

/// What the game says this frame.
struct Input {
    bool shown = false;    // the game draws its HUD's bars now (so the app's are drawn)
    unsigned quest = 0;    // changes with each quest
    float health = 0, health_max = 0, health_red = 0;
    float stamina = 0, stamina_max = 0;
    int blight = 0;        // (v2) the hunter's element blight or poison: one of Blight (0 none)
    // (0.2.0-beta 171, Zax: «integra esos efectos de estado con los iconos encima») every state the game has on him, as
    // its party list reads them for its icons (mh4n/port/src/zax_vitals.h: the two words of his work, bit by bit)
    unsigned ailments = 0, blights = 0;
    bool threat = false;   // (171) something is about to finish him (the app's word; the alarm starts when it turns on)
};

/// (v2, Zax) What tints the health's strands: the blights the game puts on the hunter.
enum Blight {
    kNoBlight = 0, kFire, kThunder, kWater, kIce, kDragon, kPoison,
    // (v2, Zax: «te faltó nitro y otros estados») the rest of what the game puts on a hunter
    kBlast, kParalysis, kSleep, kStun, kFrenzy, kBleeding, kDefenseDown, kStench, kSnowman, kBlightCount
};

struct State {
    bool live = false;     // following a hunter (false: the next shown frame starts afresh, with no animation)
    unsigned quest = 0;
    float alpha = 0;       // 0 to 1: the bars' own, with the game's HUD
    double time = 0;       // seconds the bars have been live
    int style = 0;         // (0.4.59 v2) 0 «Trenza», 1 «Trenza con brea», 2 «Holo»: the option zax_vitals_style
    int blight = 0, blight_was = 0;  // (v2) the blight that tints the strands, and the one it fades from
    float blight_mix = 0;  // 0 to 1: from blight_was to blight
    unsigned ailments = 0, blights = 0;  // (171) every state on him, for the icons over the health (Input's)
    float alarm_age = -1;  // (171) the alarm's seconds so far (under 0: none)
    bool threat = false;   // (Input's, last frame)
    // the health
    float health = 0, health_max = 0, red = 0;  // the game's, this frame
    float tip = 0;         // where the bar's tip is, in health
    float drop_from = 0, drop_age = -1;         // a hit: the tip on its way down (age < 0: none)
    float flash_lo = 0, flash_hi = 0, flash_age = -1;  // ... and the lost part lit
    bool healing = false;  // a heal: the tip on its way up to heal_target
    float heal_target = 0, heal_red = 0, heal_from = 0, heal_age = 0, heal_rest_age = 0, heal_scale = 1;
    float done_age = -1;   // the sweep at its end
    float beat = 0;        // the heart's beats so far (its fraction: where in a beat)
    // the stamina
    float stamina = 0, stamina_max = 0, stamina_most = 0;  // the game's; the highest maximum of this quest
    float stamina_rate = 0;  // how fast it changes, smoothed (of the rail a second; under 0 it is being spent)
    // (0.4.59 v2, Zax) each rail ends at its maximum, as the game's own bar: full is full, and when the maximum rises
    // the rail grows (lit), when it falls (hunger) it shrinks; 0 to 1 of the whole rail
    float rail_h = 0, rail_s = 0;
    float grow_h_from = 0, grow_h_to = 0, grow_h_age = -1, grow_s_from = 0, grow_s_to = 0, grow_s_age = -1;
    bool grew_h = false, grew_s = false;  // (this step: for the particles)
    // what happened in this step (for the particles)
    bool hit = false;      // the health fell: from hit_hi to hit_lo; hit_red is what he can get back
    float hit_lo = 0, hit_hi = 0, hit_red = 0;
    bool heal_began = false, heal_ended = false;
    // (0.2.0-beta «Línea», Zax: «más simple, como carga continua») the bar's tip moving at one steady speed to his
    // health, up or down; and the option zax_vitals_fx (bits: 1 sparks of a hit and a heal, 2 the stamina's, 4 rails grow)
    float line_tip = -1;
    // (0.0.5, Estilo Rise) the stamina just spent: it trails behind and goes out at once (the bar's copper edge)
    float stamina_trail = 0;
    int effects = 7;
    // (0.2.0-beta 132) Estilo Wilds drawn in the HUD's box (set by the drawing, never by Step): both rails fill it, the
    // health's at his maximum, the stamina's at the most it had this quest
    bool boxed = false;
};

/// How long the part over the red one takes, alone: 7 t + 1.35 t^2 = amount.
inline float HealTime(float amount) {
    if (amount <= 0) return 0;
    return (-kHealSpeed + std::sqrt(kHealSpeed * kHealSpeed + 2.0f * kHealGain * amount)) / kHealGain;
}

/// (v2) The length of the health's rail for a maximum, 0 to 1 of the whole rail: 150 (the game's most) the whole of it.
inline float HealthRail(float health_max) { return std::clamp(health_max / kRail, 0.45f, 1.0f); }
/// ... and of the stamina's: 900 the whole of it.
inline float StaminaRail(float stamina_max) { return std::clamp(stamina_max / kStaminaRail, 0.2f, 1.0f); }

/// Where a health is on its own rail, 0 to 1 of its maximum (the drawing multiplies by the rail's length).
inline float OnRail(float health, float health_max) {
    if (health_max <= 0) return 0;
    // (0.4.59 v2, Zax: «la barra está llena en el juego») full health fills the whole rail, whatever his maximum
    return std::clamp(health / health_max, 0.0f, 1.0f);
}

inline bool InDanger(const State& s) {
    return s.health_max > 0 && s.tip < kDanger * s.health_max;
}

/// The heart's rate at this tip: 62 beats a minute with all his health, 142 with none.
inline float BeatsPerMinute(const State& s) {
    const float part = s.health_max > 0 ? std::clamp(s.tip / s.health_max, 0.0f, 1.0f) : 1.0f;
    return 62.0f + 80.0f * std::pow(1.0f - part, 1.3f);
}

inline void StartHeal(State& s, float target, float red_before) {
    if (!s.healing) {
        s.healing = true;
        s.heal_began = true;
        s.heal_from = s.tip;
        s.heal_age = 0;
        s.heal_rest_age = 0;
        s.heal_red = std::clamp(red_before, s.tip, target);
        s.drop_age = -1;  // (a heal in the middle of a fall: the tip turns from where it is)
    }
    s.heal_target = target;
    // the part over the red one alone would take HealTime: squeezed into kHealMost when it would take longer
    const float rest = target - std::max(s.heal_red, s.heal_from);
    s.heal_scale = std::max(1.0f, HealTime(rest) / kHealMost);
}

/// One frame of `dt` seconds.
inline void Step(State& s, const Input& in, float dt) {
    dt = std::clamp(dt, 0.0f, 0.25f);
    s.hit = s.heal_began = s.heal_ended = false;
    const bool there = in.shown && in.health_max > 0;
    if (!there) {
        s.alpha = std::max(0.0f, s.alpha - dt / kFade);
        if (s.alpha <= 0) s.live = false;
        return;
    }
    const float health = std::clamp(in.health, 0.0f, in.health_max);
    const float red = std::clamp(in.health_red, health, in.health_max);
    if (!s.live || s.quest != in.quest) {  // (afresh: nothing of the last hunter, no animation)
        const float alpha = s.live ? s.alpha : 0.0f;
        s = State{};
        s.live = true, s.quest = in.quest, s.alpha = alpha;
        s.health = s.tip = health, s.health_max = in.health_max, s.red = red;
        s.stamina = s.stamina_trail = in.stamina, s.stamina_max = s.stamina_most = in.stamina_max;
        s.rail_h = HealthRail(in.health_max), s.rail_s = StaminaRail(in.stamina_max);
    }
    s.alpha = std::min(1.0f, s.alpha + dt / kFade);
    s.time += dt;
    const float before = s.health, red_before = s.red;
    s.health = health, s.health_max = in.health_max, s.red = red;
    if (s.tip > s.health_max) s.tip = s.health_max;

    if (health < before - 0.5f) {  // a hit (or poison's bite, or a fall)
        if (health < before - 3.0f && health < kCritical * in.health_max) s.alarm_age = 0;  // (171: not a poison's bite)
        if (s.tip > health) {
            s.hit = true, s.hit_lo = health, s.hit_hi = s.tip, s.hit_red = red;
            s.flash_lo = health, s.flash_hi = std::max(s.tip, s.flash_age >= 0 ? s.flash_hi : 0.0f), s.flash_age = 0;
            s.drop_from = s.tip, s.drop_age = 0;
            s.healing = false;
        } else if (s.healing) {
            StartHeal(s, health, s.heal_red);  // (hit while healing, and still over the tip: a nearer target)
        }
    } else if (health > before + kHealLeast) {  // a heal
        StartHeal(s, health, red_before);
    } else if (s.healing) {  // (the game's slow recovery goes on while the tip climbs)
        if (health <= s.tip) s.healing = false, s.tip = health;
        else s.heal_target = health;
    } else if (s.drop_age < 0) {
        s.tip = health;  // (the slow recovery, a point at a time: followed as it is)
    }

    if (s.drop_age >= 0) {
        s.drop_age += dt;
        const float k = std::min(1.0f, s.drop_age / kDrop);
        s.tip = s.drop_from + (health - s.drop_from) * (1.0f - (1.0f - k) * (1.0f - k));
        if (k >= 1.0f) s.drop_age = -1, s.tip = health;
    }
    if (s.flash_age >= 0) {
        s.flash_age += dt;
        s.flash_lo = std::min(s.flash_lo, s.tip);
        if (s.flash_age >= kFlash) s.flash_age = -1;
    }
    if (s.healing) {
        s.heal_age += dt;
        if (s.tip < s.heal_red - 1e-3f) {  // the red part, in kRedFill whatever its length
            const float speed = std::max((s.heal_red - s.heal_from) / kRedFill, kHealSpeed);
            s.tip = std::min(s.heal_red, s.tip + speed * dt);
        } else {
            s.heal_rest_age += dt;
            const float speed = (kHealSpeed + kHealGain * s.heal_rest_age * s.heal_scale) * s.heal_scale;
            s.tip += speed * dt;
        }
        if (s.tip >= s.heal_target) {
            s.tip = s.heal_target;
            s.healing = false;
            s.heal_ended = true;
            s.done_age = 0;
        }
    }
    if (s.done_age >= 0) {
        s.done_age += dt;
        if (s.done_age >= kDone) s.done_age = -1;
    }
    s.beat += dt * BeatsPerMinute(s) / 60.0f;
    if (s.beat > 1e6f) s.beat -= 1e6f;

    const float rate = dt > 1e-5f ? (in.stamina - s.stamina) / kStaminaRail / dt : 0.0f;
    s.stamina_rate += (rate - s.stamina_rate) * std::min(1.0f, dt * 10.0f);
    s.stamina = in.stamina, s.stamina_max = in.stamina_max;
    // (0.0.5) the copper trail: with the stamina at once when it rises, behind it when it falls, gone in about 0.4 s
    if (s.stamina_trail <= s.stamina) s.stamina_trail = s.stamina;
    else s.stamina_trail = std::max(s.stamina, s.stamina_trail - std::max((s.stamina_trail - s.stamina) * std::min(1.0f, dt * 7.0f),
                                                                           dt * 0.05f * kStaminaRail));
    s.stamina_most = std::max(s.stamina_most, in.stamina_max);

    s.ailments = in.ailments, s.blights = in.blights;
    if (in.threat && !s.threat) s.alarm_age = 0;
    s.threat = in.threat;
    if (s.alarm_age >= 0) {
        s.alarm_age += dt;
        if (s.alarm_age >= kAlarm) s.alarm_age = -1;
    }
    // (v2) a blight's colour comes and goes in 0.3 s
    const int blight = std::clamp(in.blight, 0, static_cast<int>(kBlightCount) - 1);
    if (blight != s.blight) s.blight_was = s.blight_mix >= 0.5f ? s.blight : s.blight_was, s.blight = blight, s.blight_mix = 0;
    s.blight_mix = std::min(1.0f, s.blight_mix + dt / 0.3f);

    // the rails' lengths: a rise grows lit (eased out), a fall follows quickly
    s.grew_h = s.grew_s = false;
    const auto Follow = [&](float target, float least, float& rail, float& from, float& to, float& age, bool& grew) {
        if (target > rail + 1e-4f && (age < 0 || target > to + 1e-4f)) {
            if (target - rail >= least) from = rail, to = target, age = 0, grew = true;
            else rail = target;  // (a little: followed as it is)
        }
        if (age >= 0) {
            age += dt;
            const float k = std::min(1.0f, age / kGrow), e = 1.0f - (1.0f - k) * (1.0f - k) * (1.0f - k);
            rail = from + (to - from) * e;
            if (k >= 1.0f) age = -1, rail = to;
        } else if (target < rail) {
            rail = std::max(target, rail - dt * 1.2f);
        }
    };
    // (0.2.0-beta «Línea», Zax: «solo que se pierda vida y se recupere como lo clásico») the classic bar: what he loses
    // is gone at once (what he can get back stays red), what he gains comes up steadily, 60 health a second, quicker for
    // a long way (never over 1 s)
    if (s.line_tip < 0 || health < s.line_tip) s.line_tip = health;
    {
        const float gap = health - s.line_tip, speed = std::max(60.0f, gap) * dt;
        s.line_tip = gap <= speed ? health : s.line_tip + speed;
    }
    if ((s.effects & 4) == 0) s.grow_h_age = s.grow_s_age = -1, s.rail_h = HealthRail(s.health_max),
                              s.rail_s = StaminaRail(in.stamina_max);
    Follow(HealthRail(s.health_max), kGrowLeast / kRail, s.rail_h, s.grow_h_from, s.grow_h_to, s.grow_h_age, s.grew_h);
    Follow(StaminaRail(in.stamina_max), 6 * kGrowLeast / kStaminaRail, s.rail_s, s.grow_s_from, s.grow_s_to, s.grow_s_age,
           s.grew_s);
}

}  // namespace zax_vitals
