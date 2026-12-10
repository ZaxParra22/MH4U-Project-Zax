// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
// (0.4.59, Project ZAX) The hunter's own health and stamina bars, drawn by the app in place of the game's.
//
// With the option zax_vitals_bars (on from the start, part of the port; Menú › Funciones turns it off) mh4n draws the game's own two
// bars off the picture and reads the hunter's health and stamina once a frame (mh4n/port/src/zax_vitals.h). These are
// drawn where the game's were (the HUD's "bars" part: its place and its size are the layout editor's), whenever the
// game would draw its own, on the hunt's frame of Dear ImGui (zax_hunt_overlay.h).
//
// The drawing is this app's own («Latido», docs/propuestas/2026-11-26-barras-1-direcciones.png): a mark with a heart
// and two chevrons, the health as a thread of light that a heartbeat runs along, the stamina as a thinner amber thread.
// How they move is zax_vitals_logic.h (the times of the reference video); here are the shapes, the lights and the
// particles: embers where health was lost, sparks rising while a heal climbs and a burst when it gets there, sparks at
// the stamina's tip while it is spent.
//
// Paint is a template on the draw list so that the desktop test draws the same shapes without Dear ImGui.
#pragma once

#include <algorithm>
#include <cmath>
#include <vector>

#include "zax_vitals_logic.h"

namespace zax_vitals {

struct Rgb {
    float r, g, b;
};
constexpr Rgb kCarbon{28, 26, 22}, kIvory{239, 233, 218}, kLine{185, 174, 148}, kOrange{255, 106, 43},
    kGreen{87, 227, 137}, kGreenDeep{31, 175, 90}, kAmber{255, 200, 69}, kAmberDeep{232, 155, 12}, kRed{255, 77, 77},
    kWhite{255, 255, 255}, kBlack{0, 0, 0};

inline Rgb Mix(Rgb a, Rgb b, float t) {
    t = std::clamp(t, 0.0f, 1.0f);
    return Rgb{a.r + (b.r - a.r) * t, a.g + (b.g - a.g) * t, a.b + (b.b - a.b) * t};
}

// The bars in their own units: a unit is a pixel of a picture 1080 high at the part's size 1.
constexpr float kPlaqueW = 30, kPlaqueH = 62, kRailX = 8, kLifeY = 17, kStaminaY = 43, kRailUnits = 425;
// (0.2.0-beta 132) Estilo Wilds in the HUD's box: how far its end marks reach past the rails, and how tall the two rails
// and their strands are, in its units
constexpr float kEndReach = 10, kWildsTall = 52;
// (0.2.0-beta 171, Zax's captures of the reference: «actualízalo… consigue recrearlo al completo») Estilo Wilds as the
// reference has it: an emblem at each bar's start (kEmblemW units of the box are theirs), the bar itself as long as his
// maximum (food and items lengthen it, hunger shortens it), a thin grey line from there to where the most he could have
// ends (150 of health, 900 of stamina), an ornament at that far end (kFarReach units), and a tall flare at the health's
// and the stamina's tip. (The states he is in are the game's own icons, not drawn here: Zax, «los iconos del juego, no
// creados».) All of it alive (Zax: «hazlo más activo, todo que esté activo… se mueve como ritmo cardíaco, con sus efectos
// de plasma»): a heartbeat runs along the health at each beat, the emblems beat with it, the flares flicker, wisps of
// plasma leave the ribbon; and under a quarter of his health the pulse takes the whole bar and leaps far out of it.
constexpr float kEmblemW = 25, kFarReach = 11;

struct Mote {
    int kind;      // 0 an ember, 1 a heal's spark, 2 the burst at its end, 3 a spark of the stamina, 4 a wisp of plasma
    float x, y;    // units, from the rail's start and the health's line
    float vx, vy;  // units a second
    float age, life, size;
};

/// What the drawing keeps from one frame to the next.
struct Fx {
    std::vector<Mote> motes;
    unsigned seed = 0x9E3779B9u;
    float heal_spawn = 0, stamina_spawn = 0, plasma_spawn = 0;
    float Random() {  // 0 to 1
        seed = seed * 1664525u + 1013904223u;
        return static_cast<float>(seed >> 8) / 16777216.0f;
    }
    float Random(float a, float b) { return a + (b - a) * Random(); }
};

/// One beat's shape along the thread: `d` units from its middle, `a` high.
inline float Beat(float d, float a) {
    const auto g = [](float u, float w) { return std::exp(-u * u / (2 * w * w)); };
    return a * (0.16f * g(d - 15, 3.5f) - 0.22f * g(d - 4.5f, 1.4f) + g(d, 1.5f) - 0.42f * g(d + 4.2f, 1.6f) +
                0.28f * g(d + 17, 4.5f));
}

/// The particles of this step, born and moved (units; `rail` units long).
inline void StepMotes(const State& s, Fx& fx, float dt) {
    // (v2: the health's rail ends at its maximum; 132: in the HUD's box it is the whole box)
    const float hrail = kRailUnits * s.rail_h;  // (171: in the box too)
    const float tip = OnRail(s.tip, s.health_max) * hrail;
    if (s.hit) {  // embers: most from the part he cannot get back
        const float lo = OnRail(s.hit_lo, s.health_max) * hrail, hi = OnRail(s.hit_hi, s.health_max) * hrail;
        const float red = std::clamp(OnRail(s.hit_red, s.health_max) * hrail, lo, hi);
        const int n = std::clamp(static_cast<int>((hi - lo) * 0.28f), 3, 22);
        for (int k = 0; k < n; ++k) {
            const bool gone = hi > red + 1 && fx.Random() < 0.75f;
            const float x = gone ? fx.Random(red, hi) : fx.Random(lo, hi);
            fx.motes.push_back(Mote{0, x, fx.Random(-2, 2), fx.Random(-7, 7), fx.Random(-26, -12),
                                    -fx.Random(0.12f, 0.42f), fx.Random(0.7f, 1.1f), fx.Random(1.0f, 2.2f)});
        }
    }
    if (s.healing) {  // sparks rise behind the climbing tip
        fx.heal_spawn += dt * 30.0f;
        while (fx.heal_spawn >= 1.0f) {
            fx.heal_spawn -= 1.0f;
            fx.motes.push_back(Mote{1, tip - fx.Random(0, 26), fx.Random(-3, 3), fx.Random(-5, 5),
                                    fx.Random(-34, -16), 0, fx.Random(0.45f, 0.8f), fx.Random(1.3f, 2.4f)});
        }
    } else {
        fx.heal_spawn = 0;
    }
    if (s.heal_ended) {  // ... and burst where it gets to
        for (int k = 0; k < 14; ++k) {
            const float a = fx.Random(0, 6.2831853f), v = fx.Random(28, 74);
            fx.motes.push_back(Mote{2, tip, 0, std::cos(a) * v, std::sin(a) * v * 0.7f, 0, fx.Random(0.35f, 0.55f),
                                    fx.Random(1.4f, 2.6f)});
        }
    }
    const float stamina = std::clamp(s.stamina / kStaminaRail, 0.0f, s.rail_s) * kRailUnits;
    // (v2) a maximum that rose: a burst where the new rail will end (171: in the box too, the rails grow there now)
    if (s.grew_h) {
        for (int k = 0; k < 18; ++k) {
            const float a = fx.Random(0, 6.2831853f), v = fx.Random(30, 80);
            fx.motes.push_back(Mote{2, s.grow_h_to * kRailUnits, 0, std::cos(a) * v, std::sin(a) * v * 0.7f,
                                    -fx.Random(0.45f, 0.65f), fx.Random(0.35f, 0.6f), fx.Random(1.4f, 2.6f)});
        }
    }
    if (s.grew_s) {
        for (int k = 0; k < 14; ++k) {
            const float a = fx.Random(0, 6.2831853f), v = fx.Random(26, 70);
            fx.motes.push_back(Mote{3, s.grow_s_to * kRailUnits, kStaminaY - kLifeY, std::cos(a) * v,
                                    std::sin(a) * v * 0.6f, -fx.Random(0.45f, 0.65f), fx.Random(0.3f, 0.5f),
                                    fx.Random(1.0f, 1.8f)});
        }
    }
    if (s.stamina_rate < -0.02f) {  // spent fast (a run): sparks fly back from its tip
        fx.stamina_spawn += dt * 22.0f;
        while (fx.stamina_spawn >= 1.0f) {
            fx.stamina_spawn -= 1.0f;
            fx.motes.push_back(Mote{3, stamina + fx.Random(-2, 3), (kStaminaY - kLifeY) + fx.Random(-3, 3),
                                    fx.Random(8, 34), fx.Random(-14, 14), 0, fx.Random(0.25f, 0.45f),
                                    fx.Random(0.9f, 1.6f)});
        }
    } else {
        fx.stamina_spawn = 0;
    }
    // (171) wisps of plasma leave the ribbon all the time, more the less health he has; under a quarter of it the pulse
    // throws embers from the whole bar
    {
        const float part = s.health_max > 0 ? std::clamp(s.tip / s.health_max, 0.0f, 1.0f) : 1.0f;
        const bool alarm = false;  // (171: the clip's alarm throws no embers; «que sea idéntico al vídeo»)
        fx.plasma_spawn += dt * (alarm ? 70.0f : 5.0f + 14.0f * (1.0f - part));
        while (fx.plasma_spawn >= 1.0f) {
            fx.plasma_spawn -= 1.0f;
            if (alarm) {
                fx.motes.push_back(Mote{0, fx.Random(0, kRailUnits), fx.Random(-26, 26), fx.Random(-20, 20), fx.Random(-50, -12),
                                        0, fx.Random(0.3f, 0.7f), fx.Random(1.0f, 2.4f)});
            } else if (tip > 6.0f) {
                fx.motes.push_back(Mote{4, fx.Random(0, tip), fx.Random(-3, 3), fx.Random(6, 26), fx.Random(-20, -7),
                                        0, fx.Random(0.5f, 1.0f), fx.Random(0.8f, 1.6f)});
            }
        }
    }
    for (Mote& m : fx.motes) {
        m.age += dt;
        if (m.age <= 0) continue;  // (an ember waits for the lit part to go out)
        m.x += m.vx * dt, m.y += m.vy * dt;
        if (m.kind == 0) m.vy -= 6.0f * dt;
        if (m.kind == 2) m.vx *= 1.0f - 2.2f * dt, m.vy *= 1.0f - 2.2f * dt;
    }
    fx.motes.erase(std::remove_if(fx.motes.begin(), fx.motes.end(), [](const Mote& m) { return m.age >= m.life; }),
                   fx.motes.end());
    if (fx.motes.size() > 400) fx.motes.erase(fx.motes.begin(), fx.motes.end() - 400);
}

/// The bars, with the mark's top left corner at (x0, y0), `u` pixels a unit. `DL` is Dear ImGui's ImDrawList, or
/// anything with its AddLine, AddPolyline (points, count, colour, thickness, flags: Dear ImGui 1.92.8's order),
/// AddRectFilled, AddCircleFilled and AddConvexPolyFilled.
/// The flag of a closed line for a draw list (1.92.8 changed Dear ImGui's ImDrawFlags_Closed: never a bare 1).
template <class DL>
struct DrawFlags {
    static constexpr int closed = 1;
};

// ── (0.2.0-beta, style 3 «Línea», Zax: docs/propuestas/2026-11-29-vida-filo-v6.png, prev-funciona.png) ───────────
// Two thin bars, both ends cut on a slant: the health in mint, the stamina in amber, each filling right up to its
// slanted end (his maximum) with a dark edge left at the end of the fill; past the end two slanted strokes and a
// hollow triangle as tall as the bar, its flat base below, white, or the bar's colour while the bar is full. The health
// moves as a steady charge (State::line_tip), what he can get back stays red; the rails grow and shrink with his
// maximum, lit while they grow; sparks where health is lost or gained and at the stamina's tip (option zax_vitals_fx).
constexpr Rgb kMint{72, 214, 178}, kLineAmber{236, 205, 60}, kSilver{205, 208, 212}, kHurt{232, 72, 52};
constexpr float kLineStaminaY = kLifeY + 13.0f;

// (v2, Zax) What ails him tints the health (Estilo Wilds' strands; Estilo Rise's bar too, 0.2.0-beta 118): fire red and
// orange, thunder yellow, water blue, ice sky blue, dragon dark red, poison purple; blast orange with white flashes,
// paralysis pale yellow, sleep night blue, stun grey white, frenzy dark violet, bleeding crimson, defence down slate,
// stench and mud brown green, snow white. By Blight (zax_vitals_logic.h): a deep colour and a light one.
constexpr Rgb kBlightBase[kBlightCount] = {
    {26, 158, 56},  {205, 40, 18},  {205, 165, 10}, {24, 90, 205},  {70, 175, 225}, {125, 18, 36}, {112, 36, 168},
    {235, 110, 20}, {215, 205, 60}, {28, 40, 120},  {150, 150, 160}, {60, 20, 80},  {170, 0, 40},  {90, 100, 115},
    {105, 110, 45}, {200, 225, 240}};
constexpr Rgb kBlightHigh[kBlightCount] = {
    {190, 255, 204}, {255, 168, 60},  {255, 248, 150}, {140, 205, 255}, {215, 246, 255}, {230, 90, 110}, {215, 150, 255},
    {255, 236, 190}, {255, 255, 200}, {130, 150, 255}, {245, 245, 250}, {190, 90, 230},  {255, 90, 110}, {190, 200, 215},
    {200, 200, 120}, {255, 255, 255}};

// (0.2.0-beta, the same day, Zax: «que no tengan borde blanco… sus símbolos // y triángulo más pegados… negro no
// blanco, sin partículas, solo que se pierda vida y se recupere como lo clásico, se haga morado con el veneno y
// parpadee cuando esté en algún estado») The frame and its marks are dark; the fill takes the whole bar, up to its
// slanted end; the strokes and the triangle sit close to it; no sparks nor lights. The health falls at once (what he
// can get back stays red) and rises steadily; purple while poisoned, and it blinks while anything ails him.
constexpr Rgb kLineDark{10, 10, 12};

// (0.2.0-beta 118, Zax: «adelgaza pa que entre completo y que se llene») The bars fill the HUD's box of «Vida y
// resistencia» (the layout's, with the editor's size in it: part.rect): from its left edge to its right one, the strokes
// and the triangle inside it, and thin enough for both bars to sit inside its height, whatever his maximum (in this
// style the rails do not grow with it). Without a box, the old measure: `u` pixels a unit from (x0, y0).
struct LineBox {
    float x = 0, y = 0, w = 0, h = 0;  // (pixels; none while w or h is 0)
};
// (the same day, Zax: «añádele los efectos según el estado copiando del estilo Wilds, ese se cambia de color y parpadea
// en cada estado») the health takes the colour of what ails him, Estilo Wilds' own, coming in 0.3 s as there; it blinks
// in each; blast flashes white and paralysis twitches, as there.
// (0.0.5, Zax: «así se queda», docs/propuestas/vida-rise-0.0.5-propuesta-7.png) Estilo Rise, drawn again:
//  - each bar as long as his maximum (rail_h, rail_s: food lengthens it, hunger shortens it); the box's width is the
//    most he could have, end marks included; nothing past the bar's end but its marks;
//  - both bars equally thick, a thin black frame, their left ends together a «>» (the health «\», the stamina «/»);
//  - what is not filled is dark with a thin light rim; the stamina just spent keeps a copper rim for a moment;
//  - the right end cut on the same slant as the left (health «\», stamina «/»), then two strokes and a triangle with a
//    dot (health ▼, stamina ▲), all on that slant, close to the bar and inside its height: amber while the bar is
//    full, light when it is not;
//  - the health falls at once (what he can get back stays red), rises as a steady charge with a grey part ahead of it
//    while a potion heals, takes the colour of what ails him and blinks, and under a quarter blinks orange.
constexpr Rgb kRimLight{226, 226, 220}, kRimCopper{214, 120, 64}, kCopperDeep{60, 30, 16}, kEmptyDark{10, 11, 12},
    kLineCritical{255, 96, 40}, kHealGrey{160, 162, 158};

// The part of a convex polygon between x = a and x = b (at most n + 4 points).
template <class Vec>
inline int ClipX(const Vec* in, int n, float a, float b, Vec* out) {
    Vec tmp[16];
    int m = 0;
    for (int i = 0; i < n && m < 15; ++i) {  // x >= a
        const Vec p = in[i], q = in[(i + 1) % n];
        const bool ip = p.x >= a, iq = q.x >= a;
        if (ip) tmp[m++] = p;
        if (ip != iq && m < 16) tmp[m++] = Vec(a, p.y + (a - p.x) / (q.x - p.x) * (q.y - p.y));
    }
    int k = 0;
    for (int i = 0; i < m && k < 15; ++i) {  // x <= b
        const Vec p = tmp[i], q = tmp[(i + 1) % m];
        const bool ip = p.x <= b, iq = q.x <= b;
        if (ip) out[k++] = p;
        if (ip != iq && k < 16) out[k++] = Vec(b, p.y + (b - p.x) / (q.x - p.x) * (q.y - p.y));
    }
    return k;
}

template <class DL, class Vec, class Colour>
void PaintLine(DL* dl, const State& s, float x0, float y0, float u, const LineBox& box, Colour (*colour)(Rgb, float)) {
    const float al = s.alpha;
    const auto C = [&](Rgb c, float a) { return colour(c, std::clamp(a, 0.0f, 1.0f) * al); };
    // the measures in pixels: one thickness for both bars (h), their gap (g), the «>»'s point (ax, ym), the slant of
    // every cut (sl: across for a bar's height) and the length of a full rail (R: at 150 of health, 900 of stamina)
    float h, g, ax, ym, R;
    if (box.w > 8.0f && box.h > 4.0f) {
        h = box.h * 0.36f, g = box.h * 0.08f;
        ym = box.y + box.h * 0.5f;
        ax = box.x + h + g * 0.5f;                      // (the health's top-left corner on the box's left edge)
        R = std::max(4.0f * h, box.x + box.w - 1.62f * h - ax);
    } else {
        h = 10.0f * u, g = 2.6f * u;
        ym = y0 + (kLifeY + 6.0f) * u;
        ax = x0 + kRailX * u + h;
        R = kRailUnits * u;
    }
    const float sl = h * 0.6f;
    const float th = ym - g * 0.5f - h, bh = ym - g * 0.5f;  // the health's top and bottom
    const float ts = ym + g * 0.5f, bs = ym + g * 0.5f + h;  // the stamina's
    const auto Left = [&](float y) { return ax - std::abs(y - ym); };
    const float t = static_cast<float>(s.time);
    const float lw = std::max(1.0f, h * 0.09f);  // (the frame's black line)

    // the health's colour: what ails him (Estilo Wilds' own, fading in 0.3 s), else mint; orange under a quarter
    const auto Of = [&](int k) { return k > 0 && k < kBlightCount ? Mix(kBlightBase[k], kBlightHigh[k], 0.45f) : kMint; };
    Rgb hcol = s.blight || s.blight_mix < 1 ? Mix(Of(s.blight_was), Of(s.blight), s.blight_mix) : kMint;
    const float tipv = s.line_tip >= 0 ? s.line_tip : s.tip;
    const bool critical = s.blight == 0 && s.health_max > 0 && tipv < 0.25f * s.health_max;
    if (critical) hcol = kLineCritical;
    if (s.blight == kBlast && s.blight_mix >= 1) {  // (blast: white flashes, a couple a second)
        const float f = std::sin(t * 13.0f) * std::sin(t * 5.1f);
        if (f > 0.75f) hcol = Mix(hcol, kWhite, (f - 0.75f) * 4.0f);
    } else if (s.blight == kParalysis && s.blight_mix >= 1) {  // (paralysis: a twitching flicker)
        hcol = Mix(hcol, kWhite, 0.25f * std::max(0.0f, std::sin(t * 31.0f)));
    }
    // anything ails him, or under a quarter: the health blinks, twice a second
    const float blink = s.blight != 0 || critical ? 0.62f + 0.38f * (0.5f + 0.5f * std::cos(t * 12.566371f)) : 1.0f;

    // one bar: `down` true for the health («\» ends, ▼), false for the stamina («/» ends, ▲). `part` is how much is
    // filled (0 to 1), `back` how far its red or copper part reaches, `ahead` a heal's grey part
    const auto Bar = [&](bool down, float top, float bot, float rail, float part, float back, float ahead, Rgb col,
                         float lit, bool full) {
        const float end = ax + R * std::clamp(rail, 0.05f, 1.0f);
        const Vec o[4] = {Vec(Left(top), top), down ? Vec(end - sl, top) : Vec(end, top), down ? Vec(end, bot) : Vec(end - sl, bot),
                          Vec(Left(bot), bot)};
        const float a0 = std::min(o[0].x, o[3].x), span = std::max(1.0f, end - a0);
        const float fx = full ? end + 1.0f : a0 + span * std::clamp(part, 0.0f, 1.0f);
        Vec q[16];
        // the dark bed, then the grey of a heal, the red (or copper) part, the fill
        dl->AddConvexPolyFilled(o, 4, C(kEmptyDark, 0.88f));
        if (ahead > part) {
            const int n = ClipX(o, 4, fx, a0 + span * std::min(1.0f, ahead), q);
            if (n > 2) dl->AddConvexPolyFilled(q, n, C(kHealGrey, 1.0f));
        }
        const float bx = a0 + span * std::clamp(back, 0.0f, 1.0f);
        if (back > part) {
            const int n = ClipX(o, 4, fx, bx, q);
            if (n > 2) dl->AddConvexPolyFilled(q, n, down ? C(kHurt, 1.0f) : C(kCopperDeep, 1.0f));
        }
        {
            const int n = ClipX(o, 4, a0 - 1.0f, fx, q);
            if (n > 2) dl->AddConvexPolyFilled(q, n, C(col, lit));
        }
        dl->AddPolyline(o, 4, C(kBlack, 0.95f), lw, DrawFlags<DL>::closed);
        // the light rim of what is not filled (copper on the stamina just spent), just inside the frame
        if (!full) {
            const float in = std::max(1.0f, h * 0.10f);
            const Vec r[4] = {Vec(o[0].x + in, o[0].y + in), Vec(o[1].x - in, o[1].y + in), Vec(o[2].x - in, o[2].y - in),
                              Vec(o[3].x + in, o[3].y - in)};
            const float rw = std::max(1.0f, h * 0.075f);
            const auto Rim = [&](float a, float b, Rgb c) {
                const int n = ClipX(r, 4, a, b, q);
                if (n > 2) dl->AddPolyline(q, n, C(c, 0.95f), rw, DrawFlags<DL>::closed);
            };
            if (!down && back > part) Rim(fx, bx, kRimCopper), Rim(bx, end, kRimLight);
            else Rim(fx, end, kRimLight);
        }
        // the end: two strokes and the triangle with its dot, on the same slant, inside the bar's height
        const Rgb mark = full ? kLineAmber : kRimLight;
        const float gap = h * 0.18f, step = h * 0.35f, sw = h * 0.18f, mw = std::max(1.0f, h * 0.07f);
        const float x1 = end - sl + gap;
        for (int k = 0; k < 2; ++k) {
            const float x = x1 + k * step;
            const Vec st[4] = {down ? Vec(x, top) : Vec(x + sl, top), down ? Vec(x + sw, top) : Vec(x + sl + sw, top),
                               down ? Vec(x + sw + sl, bot) : Vec(x + sw, bot), down ? Vec(x + sl, bot) : Vec(x, bot)};
            dl->AddConvexPolyFilled(st, 4, C(mark, 1.0f));
            dl->AddPolyline(st, 4, C(kBlack, 0.95f), mw, DrawFlags<DL>::closed);
        }
        const float tx = x1 + 2.0f * step + h * 0.06f;
        const Vec tri[3] = {down ? Vec(tx, top) : Vec(tx, bot), down ? Vec(tx + 2.0f * sl, top) : Vec(tx + 2.0f * sl, bot),
                            down ? Vec(tx + sl, bot) : Vec(tx + sl, top)};
        dl->AddConvexPolyFilled(tri, 3, C(mark, 1.0f));
        dl->AddPolyline(tri, 3, C(kBlack, 0.95f), mw, DrawFlags<DL>::closed);
        const float cy = down ? top + h * 0.36f : bot - h * 0.36f, r = std::max(0.8f, h * 0.12f);
        dl->AddCircleFilled(Vec(tx + sl, cy), r, C(kBlack, 1.0f), 10);
    };

    // the health: its tip as a steady charge (line_tip), the red he can get back, the grey of a heal
    const float hmax = std::max(1.0f, s.health_max);
    const bool hfull = s.health >= s.health_max - 0.5f && tipv >= s.health_max - 0.5f;
    const float heal = s.healing && s.heal_target > tipv ? s.heal_target / hmax : 0.0f;
    Bar(true, th, bh, s.rail_h, tipv / hmax, std::max(s.red, tipv) / hmax, heal, hcol, blink, hfull);
    // the stamina, with the copper of what was just spent
    const float smax = std::max(1.0f, s.stamina_max);
    const bool sfull = s.stamina >= s.stamina_max - 0.5f;
    Bar(false, ts, bs, s.rail_s, s.stamina / smax, std::max(s.stamina_trail, s.stamina) / smax, 0.0f, kLineAmber, 1.0f, sfull);
}

template <class DL, class Vec, class Colour>
void Paint(DL* dl, const State& s, const Fx& fx, float x0, float y0, float u, Colour (*colour)(Rgb, float),
           const LineBox& box = LineBox{}) {
    if (s.alpha <= 0 || s.health_max <= 0) return;
    if (s.style == 3) {  // (Estilo Rise: in the HUD's box when there is one)
        PaintLine<DL, Vec, Colour>(dl, s, x0, y0, u, box, colour);
        return;
    }
    const float al = s.alpha;
    const auto C = [&](Rgb c, float a) { return colour(c, std::clamp(a, 0.0f, 1.0f) * al); };
    // (0.2.0-beta 132, Zax: «barra de Wilds: rellena el espacio hasta los márgenes izquierdo y derecho, sin huecos») in
    // the HUD's box of «Vida y resistencia» (the editor's frame, with its size) both rails run from its left edge to its
    // right one, their end marks inside it, and both fit its height: `ux` pixels a unit across, `uy` down (the strands'
    // thickness and the lights go by `uy`). Without a box (never in the game), the old measure: `u` both ways.
    // (171) the box's left end is the emblems', its right end the far ornaments'; the rails between them are the most
    // he could ever have, and each bar is as long on them as his maximum now
    float ux = u, uy = u, ox = x0, oy = y0;
    if (s.boxed && box.w > 8.0f && box.h > 4.0f) {
        // (171, Zax: «¿por qué la barra tranquila llena parece estirada? Al estar completa no significa que se estire»)
        // one unit both ways, as the reference's: the bars take the box's width, emblem to far end, and the height that
        // goes with it (about twice the box's, under its top edge); nothing is stretched to fit
        ux = uy = box.w / (kEmblemW + kRailUnits + kFarReach);
        ox = box.x + (kEmblemW - kRailX) * ux;
        oy = box.y;
    }
    const float q = uy;  // (a unit both ways, for what must not stretch with the box: emblems, flares, badges)
    const auto P = [&](float x, float y) { return Vec(ox + x * ux, oy + y * uy); };
    const auto W = [&](float w) { return std::max(1.0f, w * uy); };
    const auto Halo = [&](float x, float y, float r, Rgb c, float a) {  // a soft round light
        for (int k = 6; k >= 1; --k) dl->AddCircleFilled(P(x, y), r * uy * k / 6.0f, C(c, a / 5.0f), 20);
    };
    const auto Rhombus = [&](float x, float y, float rx, float ry, Colour col) {
        const Vec q[4] = {P(x, y - ry), P(x + rx, y), P(x, y + ry), P(x - rx, y)};
        dl->AddConvexPolyFilled(q, 4, col);
    };
    const float rail = kRailUnits, lx = kRailX, ly = kLifeY, sy = kStaminaY;
    const float hrail = rail * s.rail_h;  // (v2: the health's rail ends at his maximum, as the game's; 171: in the box too)
    const float tip = lx + OnRail(s.tip, s.health_max) * hrail;
    const float most = lx + hrail, full = lx + rail;
    const bool danger = InDanger(s);
    // (171, the reference: «an orange, flashing bar») under a quarter of his maximum the health is the pulse
    const bool critical = s.tip < kCritical * s.health_max;
    const float flash = 1.0f;  // (the strands' and the emblem's own light; the alarm has its own)
    // the far end's ornament (a rhombus on the line, a tail and a tick past it), and the groove of a bar up to his
    // maximum with the thin grey line from there to the most he could have
    const auto FarMark = [&](float x, float y, float k) {
        const Vec c = P(x, y);
        const float d = k * q;
        // (the clip: an upright tick where the bar ends, a small arrowhead after it and a curl of a tail)
        dl->AddLine(Vec(c.x, c.y - 6.0f * d), Vec(c.x, c.y + 6.0f * d), C(kIvory, 0.85f), W(1.1f));
        const Vec head[3] = {Vec(c.x + 1.6f * d, c.y - 2.6f * d), Vec(c.x + 4.6f * d, c.y), Vec(c.x + 1.6f * d, c.y + 2.6f * d)};
        dl->AddPolyline(head, 3, C(kIvory, 0.80f), W(1.0f), 0);
        const Vec tail[4] = {Vec(c.x + 4.6f * d, c.y), Vec(c.x + 6.8f * d, c.y - 1.4f * d), Vec(c.x + 8.2f * d, c.y + 0.9f * d), Vec(c.x + 9.6f * d, c.y)};
        dl->AddPolyline(tail, 4, C(kIvory, 0.60f), W(1.0f), 0);
    };
    const auto Groove = [&](float y, float top, float k) {
        dl->AddLine(P(lx, y), P(top, y), C(kBlack, 0.50f), W(4.6f * k));
        dl->AddLine(P(lx, y), P(top, y), C(kIvory, 0.20f), W(1.0f));
        if (full > top + 1.5f) {
            dl->AddLine(P(top, y), P(full, y), C(kIvory, 0.42f), W(1.0f));
            const Vec c = P(top, y);
            dl->AddLine(Vec(c.x, c.y - 3.6f * k * q), Vec(c.x, c.y + 3.6f * k * q), C(kIvory, 0.70f), W(1.1f));
        }
        FarMark(full, y, k);
    };
    // a tall thin flare across a bar's tip
    const auto Flare = [&](float x, float y, float tall, Rgb outer, Rgb core, float a) {
        const Vec c = P(x, y);
        const float ft = static_cast<float>(s.time);  // (171: it flickers)
        tall *= 1.0f + 0.13f * std::sin(ft * 17.0f + x) + 0.08f * std::sin(ft * 31.0f);
        const Vec o[4] = {Vec(c.x, c.y - tall * q), Vec(c.x + 1.9f * q, c.y), Vec(c.x, c.y + tall * q), Vec(c.x - 1.9f * q, c.y)};
        const Vec i[4] = {Vec(c.x, c.y - tall * 0.8f * q), Vec(c.x + 0.8f * q, c.y), Vec(c.x, c.y + tall * 0.8f * q), Vec(c.x - 0.8f * q, c.y)};
        dl->AddConvexPolyFilled(o, 4, C(outer, 0.85f * a));
        dl->AddConvexPolyFilled(i, 4, C(core, a));
        dl->AddLine(Vec(c.x - 4.5f * q, c.y), Vec(c.x + 4.5f * q, c.y), C(core, 0.55f * a), W(0.8f));
    };
    const float phase = s.beat - std::floor(s.beat);
    const float heal = s.healing ? std::min(1.0f, s.heal_age / 0.2f)
                                 : (s.done_age >= 0 ? 1.0f - s.done_age / kDone : 0.0f);
    const float struck = s.flash_age >= 0 ? 1.0f - s.flash_age / kFlash : 0.0f;

    // (0.4.59 v2, Zax: «limpio, solo vida y estamina con su línea») no shade, no plate: the two bars and their rails;
    // a heal's or a hit's light is at the start of the health instead
    const float emblem_x = lx - 13.0f * q / ux;  // (the emblems' middle, in units across)
    if (heal > 0) Halo(emblem_x, ly, 14, kGreen, 0.55f * heal);
    else if (struck > 0) Halo(emblem_x, ly, 14, Mix(kOrange, kRed, 0.5f), 0.6f * struck);
    // (171, the clip) hurt, a red light behind the emblem: faint with some health gone, strong and beating under a quarter
    else if (critical) Halo(emblem_x, ly, 17, Rgb{255, 30, 20}, 0.50f + 0.25f * std::exp(-phase * 4.0f));
    else if (s.tip < 0.8f * s.health_max) Halo(emblem_x, ly, 12, Rgb{255, 40, 24}, 0.26f * std::min(1.0f, (1.0f - s.tip / s.health_max) / 0.5f));

    // ── the health ──
    Groove(ly, most, 1.0f);
    // the health he can get back: dashes from the tip (a heal's red part keeps the length it had when it began)
    const float red_health = s.healing ? (s.tip < s.heal_red ? s.heal_red : s.tip) : s.red;
    const float red = lx + OnRail(red_health, s.health_max) * hrail;
    if (red > tip + 1.5f) {
        // (0.2.0-beta, Zax: «no quiero puntitos rojos, una línea roja es suficiente») one red line
        dl->AddLine(P(tip + 2, ly), P(red, ly), C(Rgb{120, 0, 6}, 0.40f), W(7));  // (v2: the same blood red)
        dl->AddLine(P(tip + 2, ly), P(red, ly), C(Rgb{210, 14, 20}, 0.95f), W(2.6f));
    }
    // a heal's target
    if (s.healing && s.heal_target > s.tip) {
        const float target = lx + OnRail(s.heal_target, s.health_max) * hrail;
        // (171, the reference: «the grey portion shows how much a Potion will heal»)
        dl->AddLine(P(tip, ly), P(target, ly), C(Rgb{150, 152, 150}, 0.55f), W(4.6f));
        dl->AddLine(P(tip, ly), P(target, ly), C(kIvory, 0.75f), W(1.6f));
        dl->AddLine(P(target, ly - 5), P(target, ly + 5), C(kIvory, 0.90f), W(1.6f));
    }
    // a hit: what was lost, lit and shrinking
    if (s.flash_age >= 0 && s.flash_hi > s.flash_lo) {
        const float ph = std::clamp(s.flash_age / kFlash, 0.0f, 1.0f);
        const float a = lx + OnRail(s.flash_lo, s.health_max) * hrail, b = lx + OnRail(s.flash_hi, s.health_max) * hrail;
        const float h = 14 - 12 * ph;
        // (v2, Zax: «un rojo más intenso») blood red, not pink: a dark red glow, a deep red core with a hot thin centre
        constexpr Rgb kBlood{210, 14, 20}, kBloodDeep{120, 0, 6}, kHot{255, 70, 40};
        dl->AddRectFilled(P(a - 2, ly - h * 1.2f), P(b + 2, ly + h * 1.2f), C(kBloodDeep, 0.35f * (1 - ph)), h * uy * 0.6f);
        dl->AddRectFilled(P(a, ly - h * 0.8f), P(b, ly + h * 0.8f), C(kBlood, 0.45f * (1 - ph)), h * uy * 0.4f);
        dl->AddRectFilled(P(a, ly - h / 2), P(b, ly + h / 2), C(kBlood, 1 - 0.3f * ph));
        dl->AddRectFilled(P(a, ly - h / 6), P(b, ly + h / 6), C(kHot, 0.8f * (1 - ph)));
    }
    Rgb emblem_base{26, 158, 56}, emblem_high{190, 255, 204};  // (the strands' colours now, for the emblem and the flare)
    // the strands of life (0.4.59 v2 «Trenza»): three see-through strands, still at the mark and at the tip and
    // widest between, each twisting (bright where it faces us, thin on its edge) at its own pace, so they cross and
    // loop; each beat and each hit swells them. Style 1 weaves two dark, glossy strands of tar among them.
    {
        const float len = std::max(tip - lx, 1.0f), t = static_cast<float>(s.time);
        // (v2, Zax's second clip) full, the strands lie almost flat, a soft swell in the middle; the more he has lost, the
        // wider they swing (at half, as wide as the first clip)
        const float lost = std::clamp((1.0f - s.tip / s.health_max) / 0.55f, 0.0f, 1.0f);
        // (171, Zax's clip of the reference, second by second: «cuando está normal, sin disminuir vida, el trenzado es lo
        // que se muestra») a braid of two strands, mirrored, with a third thin one through them: the same waves along
        // the ribbon whatever its length. Full, they lie close and cross gently; the more he has lost, the higher and
        // broader they swing (at under half, as tall as the emblem); under a quarter they are wound tight and twitch.
        const float amp = (critical ? 12.5f * (0.88f + 0.12f * std::sin(t * 19.0f)) : 5.4f + 6.4f * std::pow(lost, 0.8f)) *
                          (1.0f + 0.10f * std::exp(-phase * phase / 0.006f) + 0.5f * struck);
        const float waves = critical ? 2.7f : 2.0f, broad = critical ? 0.80f : 0.31f + 0.69f * std::pow(lost, 0.7f);
        // (full, its loops gather in the middle and both ends run close and thin, as the clip's; hurt, they open all along)
        const float gather = critical ? 0.9f : 1.5f - 0.6f * lost;
        const int n = std::clamp(static_cast<int>(len * ux / 3.0f), 8, 160);
        struct Strand { float amp, cycles, speed, phase, width, opacity; };
        static constexpr Strand kLife[3] = {{1.00f, 1.00f, 2.6f, 0.0f, 7.4f, 0.95f},
                                            {0.92f, 1.21f, 2.2f, 3.1415927f, 7.4f, 0.86f},  // (not its exact mirror: the braid's loops differ)
                                            {0.50f, 1.45f, -1.9f, 1.3f, 3.6f, 0.55f}};
        static constexpr Strand kTar[2] = {{0.95f, 2.8f, -1.9f, 1.0f, 5.1f, 1.0f}, {0.70f, 3.9f, 2.2f, 3.3f, 3.7f, 1.0f}};
        const bool low = s.tip < 0.3f * s.health_max;  // (in the clip they stay green to well under half)
        Rgb base = low ? Rgb{178, 128, 13} : Rgb{26, 158, 56};
        Rgb high = low ? Rgb{255, 242, 153} : Rgb{190, 255, 204};
        // (v2, Zax) a blight tints them (kBlightBase, kBlightHigh: above, shared with Estilo Rise since 0.2.0-beta 118)
        const auto Tint = [&](Rgb a, int k, const Rgb* table) { return k ? table[k] : a; };
        if (s.blight || s.blight_mix < 1) {
            const Rgb fb = Tint(base, s.blight_was, kBlightBase), fh = Tint(high, s.blight_was, kBlightHigh);
            base = Mix(fb, Tint(base, s.blight, kBlightBase), s.blight_mix);
            high = Mix(fh, Tint(high, s.blight, kBlightHigh), s.blight_mix);
        }
        if (s.blight == kBlast && s.blight_mix >= 1) {  // (blast: white flashes, a couple a second)
            const float f = std::sin(t * 13.0f) * std::sin(t * 5.1f);
            if (f > 0.75f) high = Mix(high, kWhite, (f - 0.75f) * 4.0f);
        } else if (s.blight == kParalysis && s.blight_mix >= 1) {  // (paralysis: a twitching flicker)
            base = Mix(base, kWhite, 0.25f * std::max(0.0f, std::sin(t * 31.0f)));
        }
        if (critical) {  // (171, the clip: red, and the colour of fire over green, turn about with each beat)
            const float turn = 0.5f + 0.5f * std::sin(6.2831853f * phase * 1.0f);
            base = Mix(Rgb{226, 26, 22}, Rgb{222, 150, 20}, turn), high = Mix(Rgb{255, 150, 130}, Rgb{236, 255, 170}, turn);
        }
        if (heal > 0) high = Mix(high, Rgb{232, 255, 218}, heal);
        emblem_base = base, emblem_high = high;
        float ys[161], ws[161], faces[161];
        const auto Lay = [&](const Strand& k) {
            for (int i = 0; i <= n; ++i) {
                const float f = static_cast<float>(i) / n, x = len * f / 259.0f;
                const float e = std::pow(std::max(0.0f, std::sin(3.1415927f * f)), gather);
                (void)x;
                const float turn = 6.2831853f * waves * k.cycles * f - t * k.speed + k.phase;
                // (its face: broad where the strand crosses the middle, on edge at its crests, as a ribbon turning)
                const float tw = std::cos(turn);
                ys[i] = ly + amp * k.amp * e * std::sin(turn);
                ws[i] = (0.25f + k.width * broad * (0.22f + 0.78f * std::fabs(tw))) * (0.34f + 0.66f * std::pow(e, 0.5f));
                faces[i] = std::fabs(tw);
            }
        };
        // one band along the strand, `grow` times its width plus `pad` units, each piece in its own colour
        const auto Band = [&](float grow, float pad, float dy, auto colour_of) {
            for (int i = 0; i < n; ++i) {
                const float xa = lx + len * i / n, xb = lx + len * (i + 1) / n;
                const float ha = ws[i] * grow / 2 + pad, hb = ws[i + 1] * grow / 2 + pad;
                const Vec q[4] = {P(xa, ys[i] - ha + dy), P(xb, ys[i + 1] - hb + dy), P(xb, ys[i + 1] + hb + dy),
                                  P(xa, ys[i] + ha + dy)};
                dl->AddConvexPolyFilled(q, 4, colour_of(i));
            }
        };
        const auto Life = [&](const Strand& k, float dim) {
            Lay(k);
            Band(1.0f, 0.0f, 1.4f, [&](int) { return C(kBlack, 0.16f * k.opacity); });  // its shadow
            Band(1.9f, 2.2f, 0, [&](int) { return C(base, 0.07f * k.opacity); });
            Band(1.3f, 0.8f, 0, [&](int) { return C(base, 0.14f * k.opacity); });
            Band(1.0f, 0.0f, 0, [&](int i) { return C(Mix(base, high, 0.30f * faces[i]) , k.opacity * dim * flash); });
            Band(0.45f, 0.0f, 0, [&](int i) { return C(Mix(base, high, 0.75f), k.opacity * dim * faces[i] * faces[i] * flash); });
            Band(0.14f, 0.0f, 0, [&](int i) {
                const float f = faces[i] * faces[i] * faces[i];
                return C(Mix(high, kWhite, 0.5f), k.opacity * f * flash);
            });
        };
        const auto Tar = [&](const Strand& k) {
            Lay(k);
            Band(1.0f, 0.0f, 1.6f, [&](int) { return C(kBlack, 0.30f); });
            Band(1.25f, 0.5f, 0, [&](int i) {  // its rim: an oil's sheen, changing along it and with time
                const float h = 0.5f + 0.5f * std::sin((lx + len * i / n) * 0.05f + t * 1.3f);
                return C(Mix(Rgb{40, 150, 170}, Rgb{120, 70, 170}, h), 0.55f);
            });
            Band(1.0f, 0.0f, 0, [&](int) { return C(Rgb{6, 6, 9}, 0.97f); });
            Band(0.22f, 0.0f, -0.25f, [&](int i) { return C(kWhite, 0.75f * std::pow(faces[i], 6.0f)); });
        };
        const auto Echo = [&](const Strand& k) {  // style 2 «Holo»: two ghosts of a strand, a little above and below
            Lay(k);
            const float drift = 1.6f + 0.8f * std::sin(t * 3.0f);
            Band(1.0f, 0.0f, -drift, [&](int) { return C(Rgb{80, 220, 255}, 0.22f * k.opacity); });
            Band(1.0f, 0.0f, drift, [&](int) { return C(Rgb{170, 255, 110}, 0.16f * k.opacity); });
        };
        if (s.style == 2) Echo(kLife[0]), Echo(kLife[1]);
        if (s.style == 1) Tar(kTar[0]);
        Life(kLife[2], 0.75f);
        Life(kLife[1], 0.85f);
        if (s.style == 1) Tar(kTar[1]);
        Life(kLife[0], 1.0f);
        // (171: «dale más detalles») a fine bright filament through the braid, and glints that run along it
        {
            static constexpr Strand kFine{0.62f, 1.9f, -3.3f, 0.6f, 1.5f, 0.9f};
            Lay(kFine);
            Band(1.0f, 0.4f, 0, [&](int) { return C(base, 0.30f); });
            Band(0.7f, 0.0f, 0, [&](int) { return C(Mix(high, kWhite, 0.55f), 0.80f); });
            for (int g = 0; g < 3; ++g) {
                const float f = std::fmod(t * 0.23f + g / 3.0f, 1.0f);
                const float gx = lx + len * f, a = std::sin(3.1415927f * f);
                dl->AddCircleFilled(P(gx, ly), 2.6f * q, C(high, 0.35f * a), 10);
                dl->AddCircleFilled(P(gx, ly), 1.0f * q, C(kWhite, 0.95f * a), 8);
            }
        }
        if (s.done_age >= 0) {  // the sweep at a heal's end
            const float k = s.done_age / kDone;
            Halo(lx + len * std::min(1.0f, k * 1.3f), ly, 16, kWhite, 0.9f * (1 - k));
            // (171, the clip: a green orb of light bursts at the tip when the heal gets there)
            Halo(tip, ly, 24.0f + 30.0f * k, Rgb{60, 235, 110}, 0.75f * (1 - k));
            Halo(tip, ly, 10.0f + 8.0f * k, kWhite, 0.85f * (1 - k));
        }
        if (heal > 0) Halo(tip, ly, 20, Rgb{60, 235, 110}, 0.45f * heal);
    }
    // (171, the clip) under a quarter of his health a slow red wave lies over the empty bar, from the tip to a little
    // past its far end
    if (critical) {
        const float t = static_cast<float>(s.time), from = tip + 2.0f, to = full;  // (Zax: never past the whole bar's end)
        const int n = 48;
        for (int i = 0; i < n; ++i) {
            const float fa = static_cast<float>(i) / n, fb = static_cast<float>(i + 1) / n;
            const auto Y = [&](float f) { return ly + 4.6f * std::sin(6.2831853f * 1.55f * f - t * 1.5f) * std::sin(3.1415927f * f); };
            const auto Th = [&](float f) { return 0.7f + 3.0f * std::pow(std::fabs(std::sin(6.2831853f * 1.55f * f - t * 1.5f + 0.9f)), 1.5f) * std::sin(3.1415927f * f); };
            const float xa = from + (to - from) * fa, xb = from + (to - from) * fb;
            const Vec qd[4] = {P(xa, Y(fa) - Th(fa)), P(xb, Y(fb) - Th(fb)), P(xb, Y(fb) + Th(fb)), P(xa, Y(fa) + Th(fa))};
            dl->AddConvexPolyFilled(qd, 4, C(Rgb{230, 28, 30}, 0.62f));
        }
    }
    // (171, Zax: «cuando estás con poca vida y el monstruo te quiere rematar, se altera»; his clip at 5.5 s, 12 s and
    // 23.5 s, frame by frame; «el límite es el límite principal de la barra completa, incluso no teniéndola»; «se notan
    // formas iguales: que sea idéntico al vídeo») the alarm, kAlarm seconds: first a hot beam along the health's line and
    // the tongues' grey ghost; then for half a second a few tall, sharp tongues of fire, up and down by turns, most of
    // them from the middle of the bar to its far end and a small one or two over the ribbon, each changing height and
    // place many times a second, never two alike; then they sink, broaden and redden until only the line is left. All
    // of it between the emblem and where the whole bar ends, whatever his maximum.
    if (s.alarm_age >= 0) {
        const float t = static_cast<float>(s.time), age = s.alarm_age;
        // (the clip's times, from its 5.50 s: ghost and beam to 0.07 s; the burst, its tallest, to 0.20 s; standing to
        // 0.60 s; sinking until kAlarm)
        const float rise = std::clamp((age - 0.05f) / 0.05f, 0.0f, 1.0f);
        const float burst = 1.0f - std::clamp((age - 0.20f) / 0.10f, 0.0f, 1.0f);
        const float sink = std::clamp((age - 0.60f) / (kAlarm - 0.05f - 0.60f), 0.0f, 1.0f);
        // (171, Zax, 6-12, with the clip's right end cut out: «tenías razón, dale [fuera] del límite, y tiene ese brillo»)
        // as the clip's: the tongues go on a fifth of the bar past its far end, and the beam half a bar, fading; just
        // past the end the beam swells into a thick white-hot piece, and red light lies behind all of it
        const float stand = std::pow(1.0f - sink, 1.3f), span = full - lx, to = full + 0.20f * span, far = full + 0.50f * span;
        const float lit = std::min(1.0f, age / 0.04f), hot = lit * (1.0f - std::clamp((age - 0.25f) / 0.35f, 0.0f, 1.0f));
        const float line = lit * (1.0f - sink * sink);
        const auto Fade = [&](float x) { return x <= full ? 1.0f : std::max(0.0f, 1.0f - (x - full) / (far - full)); };
        const auto Swell = [&](float x) {  // (the thick piece: centred a tenth of the bar past its end)
            const float d = (x - (full + 0.13f * span)) / (0.12f * span);
            return std::exp(-d * d);
        };
        constexpr int kBeam = 48;
        for (int i = 0; i < kBeam; ++i) {  // its red light, and the line
            const float xa = lx + (far - lx) * i / kBeam, xb = lx + (far - lx) * (i + 1) / kBeam;
            const float g = line * std::pow(Fade((xa + xb) / 2), 0.7f), big = 0.45f + 0.55f * stand;
            dl->AddLine(P(xa, ly), P(xb, ly), C(Rgb{225, 18, 8}, 0.09f * g * big), W(34.0f));
            dl->AddLine(P(xa, ly), P(xb, ly), C(Rgb{225, 18, 8}, 0.16f * g * big), W(19.0f));
            dl->AddLine(P(xa, ly), P(xb, ly), C(Rgb{215, 20, 8}, 0.36f * g), W(10.0f));
            dl->AddLine(P(xa, ly), P(xb, ly), C(Rgb{255, 84, 18}, 0.70f * g), W(2.0f + 2.4f * hot));
        }
        dl->AddLine(P(lx, ly), P(tip, ly), C(Rgb{255, 170, 60}, 0.55f * line), W(1.4f));
        // a value that changes smoothly `rate` times a second, 0 to 1, its own for each `voice`
        const auto Noise = [&](int voice, float rate, float seed) {
            const float at = t * rate + seed;
            const float k = std::floor(at), f = at - k, e = f * f * (3.0f - 2.0f * f);
            const auto H = [&](float n) {
                const float v = std::sin(voice * 12.9898f + n * 78.233f + seed * 3.7f) * 43758.547f;
                return v - std::floor(v);
            };
            return H(k) + (H(k + 1.0f) - H(k)) * e;
        };
        // the tongues, read off the clip: where along the whole bar (0 to 1), how tall of the tallest and to which side
        // (up +, down -), half its foot (units). Next to each other, up and down, so the edge runs from one's point to
        // the next's as the clip's does
        struct Tongue { float at, tall, half; };
        static constexpr Tongue kTongues[] = {{0.11f, 0.26f, 7.0f},  {0.19f, -0.30f, 7.0f},  {0.28f, 0.50f, 9.0f},  {0.38f, -1.0f, 11.0f},
                                              {0.465f, 1.0f, 11.0f}, {0.55f, -0.85f, 10.0f}, {0.635f, 0.92f, 11.0f}, {0.72f, -1.0f, 12.0f},
                                              {0.805f, 1.0f, 11.0f}, {0.89f, -0.90f, 10.0f}, {0.965f, 0.70f, 9.0f},
                                              {1.045f, 0.90f, 10.0f}, {1.12f, -0.55f, 8.0f}, {1.17f, 0.24f, 6.0f}};
        constexpr int kCount = static_cast<int>(sizeof kTongues / sizeof kTongues[0]);
        float at[kCount * 2], tall[kCount * 2], half[kCount * 2], lean[kCount * 2];
        for (int j = 0; j < kCount; ++j) {
            const Tongue& k = kTongues[j];
            // (its place wanders; its height goes from a fifth to all of it nine times a second; now and then it turns
            // to the other side, as the clip's from one frame to the next)
            const float turn = Noise(j, 3.0f, 9.9f) > 0.86f ? -1.0f : 1.0f;
            at[j] = lx + span * (k.at + 0.045f * (Noise(j, 5.0f, 1.3f) - 0.5f));
            tall[j] = k.tall * turn * (0.40f + 0.60f * Noise(j, 9.0f, 7.1f));
            half[j] = k.half * 1.45f * (0.78f + 0.44f * Noise(j, 6.0f, 4.2f)) * (1.0f + 0.6f * sink);
            lean[j] = 0.7f * (Noise(j, 6.0f, 8.4f) - 0.5f), lean[kCount + j] = 0;  // (a flame's: one side steeper)
            // (and a shoulder beside it, another height and another side each time: no two of them alike)
            const float side = Noise(j, 5.0f, 2.6f) > 0.5f ? 1.0f : -1.0f;
            at[kCount + j] = at[j] + side * half[j] * (0.30f + 0.35f * Noise(j, 7.0f, 5.5f));
            tall[kCount + j] = tall[j] * (0.10f + 0.38f * Noise(j, 8.0f, 3.3f));
            half[kCount + j] = half[j] * 0.34f;
        }
        const float up = (50.0f + 10.0f * burst) * stand, down = (58.0f + 48.0f * burst) * stand, peak = 1.7f - 0.5f * sink;
        const float run = to - lx;
        const int n = std::clamp(static_cast<int>(run * ux / 1.5f), 64, 319);
        Vec pts[320], inner[320], outer[320];
        float hs[320];
        for (int i = 0; i <= n; ++i) {
            const float x = lx + run * i / n;
            float h = 0;
            for (int j = 0; j < kCount * 2; ++j) {
                const float foot = half[j] * (x < at[j] ? 1.0f + lean[j] : 1.0f - lean[j]), d = std::fabs(x - at[j]);
                if (d < foot) h += tall[j] * std::pow(1.0f - d / foot, peak);
            }
            const float edge = std::clamp(std::min(x - lx, to - x) / 6.0f, 0.0f, 1.0f);
            const float ragged = 1.0f + 0.09f * std::sin(x * 1.31f + t * 31.0f) + 0.06f * std::sin(x * 2.9f - t * 47.0f);
            hs[i] = std::clamp(h, -1.15f, 1.15f) * (h > 0 ? up : down) * ragged * edge;
            pts[i] = P(x, ly - hs[i]);
            inner[i] = P(std::min(to, x + 2.2f), ly - hs[i] * 0.72f);
            outer[i] = P(std::max(lx, x - 1.8f), ly - hs[i] * 1.07f);
        }
        if (rise < 1.0f) dl->AddPolyline(pts, n + 1, C(Rgb{196, 186, 170}, 0.55f * lit * (1.0f - rise)), W(1.2f), 0);  // (its ghost)
        if (rise > 0.0f) {
            const float a = rise * (0.25f + 0.75f * std::sqrt(stand));
            for (int i = 0; i < n; ++i) {
                if (std::fabs(hs[i]) < 1.0f && std::fabs(hs[i + 1]) < 1.0f) continue;
                const float xa = lx + run * i / n, xb = lx + run * (i + 1) / n;
                const Vec body[4] = {P(xa, ly), pts[i], pts[i + 1], P(xb, ly)};
                dl->AddConvexPolyFilled(body, 4, C(Mix(Rgb{246, 84, 14}, Rgb{210, 28, 16}, sink), 0.46f * a));
                const Vec heart[4] = {P(xa, ly), P(xa, ly - hs[i] * 0.45f), P(xb, ly - hs[i + 1] * 0.45f), P(xb, ly)};
                dl->AddConvexPolyFilled(heart, 4, C(Rgb{255, 150, 30}, 0.24f * a * (1.0f - sink)));
            }
            dl->AddPolyline(pts, n + 1, C(Rgb{225, 18, 8}, 0.11f * a), W(19.0f), 0);  // (the red light behind them)
            dl->AddPolyline(outer, n + 1, C(Rgb{214, 24, 10}, 0.40f * a), W(1.2f), 0);
            dl->AddPolyline(pts, n + 1, C(Rgb{200, 16, 6}, 0.28f * a), W(8.0f), 0);
            dl->AddPolyline(pts, n + 1, C(Rgb{255, 100, 18}, 0.85f * a), W(3.2f), 0);
            dl->AddPolyline(pts, n + 1, C(Mix(Rgb{255, 226, 96}, Rgb{255, 140, 64}, sink), 0.98f * a), W(1.4f), 0);
            dl->AddPolyline(inner, n + 1, C(Rgb{255, 214, 110}, 0.55f * a * (1.0f - sink)), W(0.9f), 0);
        }
        // (over the tongues, as the clip's)
        for (int i = 0; i < kBeam; ++i) {  // its white-hot part, from the tip on
            const float xa = tip + (far - tip) * i / kBeam, xb = tip + (far - tip) * (i + 1) / kBeam;
            const auto Wide = [&](float x) { return (x <= full ? 3.6f : 1.7f) + 9.5f * Swell(x) * (0.55f + 0.45f * burst); };
            // (the thick piece outlasts the rest of the hot beam: in the clip it is still there at 0.4 s)
            const float sw = Swell((xa + xb) / 2), late = lit * (1.0f - std::clamp((age - 0.45f) / 0.40f, 0.0f, 1.0f));
            const float wa = Wide(xa), wb = Wide(xb), f = std::max(hot, late * sw) * std::pow(Fade((xa + xb) / 2), 0.6f);
            const auto Slab = [&](float k, float pad, Rgb c, float alpha) {
                const Vec qd[4] = {P(xa, ly - wa * k / 2 - pad), P(xb, ly - wb * k / 2 - pad), P(xb, ly + wb * k / 2 + pad),
                                   P(xa, ly + wa * k / 2 + pad)};
                dl->AddConvexPolyFilled(qd, 4, C(c, alpha));
            };
            Slab(1.0f, 9.0f, Rgb{255, 110, 18}, 0.14f * f * sw);
            Slab(1.0f, 4.5f, Rgb{255, 140, 26}, 0.24f * f * sw);
            Slab(1.0f, 1.8f, Rgb{255, 170, 40}, 0.40f * f * sw);
            Slab(1.0f, 0.0f, Rgb{255, 214, 96}, 0.95f * f);
            Slab(0.42f, 0.0f, Rgb{255, 250, 226}, 0.95f * f);
        }
        Halo(emblem_x, ly, 18, Rgb{255, 40, 16}, 0.60f * line);
    }
    // the tip: a seed of fire, its flame trailing back along the rail
    {
        const float t = static_cast<float>(s.time);
        const float fl = 0.8f + 0.2f * std::sin(t * 23.0f) + 0.12f * std::sin(t * 41.0f);
        if (danger) Halo(tip, ly, 11, kOrange, 0.45f + 0.40f * (0.5f + 0.5f * std::cos(6.2831853f * phase)));
        if (heal > 0) Halo(tip, ly, 13, kGreen, 0.8f * heal);
        // (v2) full: a thin green lance across the rail, no fire; as he loses health it turns into the seed of fire
        const float burn = std::clamp((0.97f - s.tip / s.health_max) / 0.25f, 0.0f, 1.0f);
        const Rgb seed = Mix(Rgb{110, 240, 150}, Rgb{255, 110, 36}, burn), core = Mix(Rgb{225, 255, 230}, Rgb{255, 236, 170}, burn);
        Halo(tip, ly, 8, Mix(kGreen, kOrange, burn), 0.55f * (burn > 0 ? fl : 0.8f));
        if (s.style == 2) {  // «Holo»: rings leaving the tip, one after another
            Vec ring[32];
            for (int j = 0; j < 3; ++j) {
                const float f = std::fmod(t * 0.9f + j / 3.0f, 1.0f), r = 4 + 18 * f;
                for (int i = 0; i < 32; ++i) {
                    const float a = 6.2831853f * i / 32;
                    ring[i] = P(tip + std::cos(a) * r * 1.3f, ly + std::sin(a) * r);
                }
                dl->AddPolyline(ring, 32, C(Mix(kGreen, Rgb{80, 220, 255}, 0.5f), 0.55f * (1 - f)), W(1.2f), DrawFlags<DL>::closed);
            }
        }
        if (burn > 0) {
            const Vec flame[3] = {P(tip - 12 * fl * burn, ly), P(tip, ly - 3.4f), P(tip, ly + 3.4f)};
            dl->AddConvexPolyFilled(flame, 3, C(Rgb{255, 120, 40}, 0.85f * burn));
        }
        // (171) the reference's flare: tall and thin across the bar whatever his health, warmer as he loses it
        (void)seed;
        // (the clip: a thin upright line at the tip, green full, fire-red once he is hurt)
        const Rgb edge_col = critical ? Rgb{255, 40, 30} : Mix(emblem_high, Rgb{255, 96, 40}, burn);
        dl->AddLine(P(tip, ly - 9.5f), P(tip, ly + 9.5f), C(edge_col, 0.95f), W(1.1f));
        Flare(tip, ly, 9.0f, edge_col, Mix(kWhite, core, 0.35f), 0.9f);
    }
    // (171) the health's emblem: a ring with its heart and a fine ring between, a chevron at its left, a mark over and
    // under it; in the bar's colour now (green, what ails him, the pulse's orange)
    {
        const Vec c = P(emblem_x, ly);
        const Rgb col = Mix(emblem_base, emblem_high, 0.55f);
        // (171) it beats: at each beat the ring swells and a light of the bar's colour goes out from it
        const float thump = std::exp(-phase * phase / 0.012f), er = 6.4f * (1.0f + 0.16f * thump);
        Halo(emblem_x, ly, 9.0f + 7.0f * phase, col, 0.32f * (1.0f - phase) * (1.0f - phase));
        Vec ring[20];
        for (int i = 0; i < 20; ++i) ring[i] = Vec(c.x + std::cos(0.314159f * i) * er * q, c.y + std::sin(0.314159f * i) * er * q);
        dl->AddCircleFilled(c, 7.4f * q, C(kBlack, 0.38f), 20);
        dl->AddPolyline(ring, 20, C(col, 0.95f * flash), W(1.3f), DrawFlags<DL>::closed);
        for (int i = 0; i < 20; ++i) ring[i] = Vec(c.x + std::cos(0.314159f * i) * 4.0f * q, c.y + std::sin(0.314159f * i) * 4.0f * q);
        dl->AddPolyline(ring, 20, C(col, 0.50f), W(0.8f), DrawFlags<DL>::closed);
        dl->AddCircleFilled(c, (2.3f + 1.1f * thump) * q, C(Mix(col, kWhite, 0.35f + 0.4f * thump), flash), 12);
        const Vec wing[3] = {Vec(c.x - 8.6f * q, c.y - 3.2f * q), Vec(c.x - 11.4f * q, c.y), Vec(c.x - 8.6f * q, c.y + 3.2f * q)};
        dl->AddPolyline(wing, 3, C(kIvory, 0.75f), W(1.0f), 0);
        for (int side : {-1, 1}) {
            const Vec m[4] = {Vec(c.x, c.y + side * 8.2f * q), Vec(c.x + 1.3f * q, c.y + side * 9.6f * q),
                              Vec(c.x, c.y + side * 11.0f * q), Vec(c.x - 1.3f * q, c.y + side * 9.6f * q)};
            dl->AddConvexPolyFilled(m, 4, C(kIvory, 0.70f));
        }
    }

    // ── the stamina ──
    {
        // (0.4.59 v2) its rail ends at its maximum (full is full, and food lengthens it); what hunger took is hatched
        // (132) in the HUD's box the rail is the most stamina he had in this quest: his maximum ends where it does, what
        // hunger took of it hatched after it, all of it inside the box
        // (171) in the box too: the bar is as long as his maximum, the thin line goes on to the most he could have
        const float top = lx + s.rail_s * rail;
        const float end = std::min(lx + std::clamp(s.stamina / kStaminaRail, 0.0f, 1.0f) * rail, top);
        const bool low = s.stamina < kStaminaLow * kStaminaRail;
        const bool rising = s.stamina_rate > 0.004f, spent = s.stamina_rate < -0.02f;
        const float flick = low ? 0.65f + 0.35f * std::sin(static_cast<float>(s.time) * 31.0f) : 1.0f;
        const Rgb col = low ? Mix(kAmber, kOrange, 0.7f) : kAmber;
        Groove(sy, top, 0.8f);
        // the stream (0.4.59 v2): thin at the mark, thicker toward its head, with bright clumps that run along it
        // (faster while he runs) and frayed wisps on its edges
        {
            const float span = std::max(end - lx, 1.0f), t = static_cast<float>(s.time), run = spent ? 2.6f : 1.0f;
            const int n = std::clamp(static_cast<int>(span * ux / 3.0f), 6, 160);
            float ys[161], th[161], cl[161];
            for (int i = 0; i <= n; ++i) {
                const float x = lx + span * i / n, g = static_cast<float>(i) / n;
                const float c = 0.6f + 0.30f * std::sin(x * 0.11f - t * 3.1f * run) + 0.25f * std::sin(x * 0.047f + t * 1.7f) +
                                0.15f * std::sin(x * 0.23f - t * 5.3f * run);
                cl[i] = std::clamp(c, 0.15f, 1.6f);
                // (v2: thicker, it read thin on a phone; 171: fuller from its start, as the reference's band)
                th[i] = (2.6f + 4.4f * cl[i] * (0.60f + 0.40f * g)) * (0.70f + 0.30f * std::sqrt(g));
                ys[i] = sy + 0.55f * std::sin(x * 0.09f + t * 2.0f) * g;
            }
            const auto Band = [&](float grow, float pad, float dy, auto colour_of) {
                for (int i = 0; i < n; ++i) {
                    const float xa = lx + span * i / n, xb = lx + span * (i + 1) / n;
                    const float ha = th[i] * grow / 2 + pad, hb = th[i + 1] * grow / 2 + pad;
                    const Vec q[4] = {P(xa, ys[i] - ha + dy), P(xb, ys[i + 1] - hb + dy), P(xb, ys[i + 1] + hb + dy),
                                      P(xa, ys[i] + ha + dy)};
                    dl->AddConvexPolyFilled(q, 4, colour_of(i));
                }
            };
            const auto G = [&](int i) { return static_cast<float>(i) / n; };
            Band(2.2f, 2.0f, 0, [&](int i) { return C(kAmberDeep, 0.08f * flick * (0.4f + G(i))); });
            Band(1.5f, 0.6f, 0, [&](int i) { return C(kAmberDeep, 0.16f * flick * (0.4f + G(i))); });
            // (171, the clip: faint where it starts, in full light from a fifth of the way)
            Band(1.0f, 0.0f, 0, [&](int i) { return C(Mix(col, kAmberDeep, 0.35f * (1 - G(i))), std::min(1.0f, 0.10f + 4.5f * G(i)) * (0.62f + 0.38f * G(i)) * flick); });
            Band(0.3f, 0.0f, 0, [&](int i) {
                return C(Mix(col, kWhite, 0.7f), std::min(1.0f, cl[i] * (0.3f + 0.7f * G(i))) * flick);
            });
            for (int side : {-1, 1}) {  // the wisps
                for (int i = 0; i < n; ++i) {
                    const float xa = lx + span * i / n, xb = lx + span * (i + 1) / n;
                    const float k = std::sin(xa * 0.13f - t * 3.7f * run + side * 2.0f);
                    if (k <= 0.2f) continue;
                    const float off = 0.5f + 0.3f * std::sin(xa * 0.21f + t * 2.3f + side);
                    dl->AddLine(P(xa, ys[i] + side * th[i] * off), P(xb, ys[i + 1] + side * th[i + 1] * off),
                                C(Mix(col, kWhite, 0.3f), 0.5f * k * G(i) * flick), W(0.6f));
                }
            }
        }
        if (rising) Halo(end, sy, 9, kAmber, 0.8f);
        Halo(end, sy, 6, col, 0.5f * flick);  // its head: a flare across the stream
        Flare(end, sy, 8.0f, Mix(col, kWhite, 0.25f), rising ? kWhite : Mix(col, kWhite, 0.7f), flick);
        // (171) its emblem: four seeds in a rhombus inside a fine rhombus, a chevron at its left
        {
            const Vec c = P(emblem_x, sy);
            const Vec ring[4] = {Vec(c.x, c.y - 6.6f * q), Vec(c.x + 6.6f * q, c.y), Vec(c.x, c.y + 6.6f * q), Vec(c.x - 6.6f * q, c.y)};
            dl->AddConvexPolyFilled(ring, 4, C(kBlack, 0.38f));
            dl->AddPolyline(ring, 4, C(col, 0.90f * flick), W(1.1f), DrawFlags<DL>::closed);
            for (int k = 0; k < 4; ++k) {
                const float a = 1.5707963f * k + static_cast<float>(s.time) * (spent ? 3.4f : 0.7f);  // (171: its seeds turn, faster while he runs)
                dl->AddCircleFilled(Vec(c.x + std::cos(a) * 2.7f * q, c.y + std::sin(a) * 2.7f * q), 1.25f * q, C(Mix(col, kWhite, 0.35f), flick), 10);
            }
            const Vec wing[3] = {Vec(c.x - 8.6f * q, c.y - 2.8f * q), Vec(c.x - 11.0f * q, c.y), Vec(c.x - 8.6f * q, c.y + 2.8f * q)};
            dl->AddPolyline(wing, 3, C(kIvory, 0.75f), W(1.0f), 0);
        }
    }

    // ── (v2) a maximum that rose: the new stretch of the rail lit, a light running to its new end ──
    const auto Grew = [&](float age, float from, float to, float y, Rgb c) {
        if (age < 0) return;  // (171: in the HUD's box too, the bars grow with his maximum there now)
        const float k = std::min(1.0f, age / (kGrow + 0.35f)), a = lx + from * rail, b = lx + to * rail;
        const float at = a + (b - a) * std::min(1.0f, age / kGrow);
        dl->AddLine(P(a, y), P(at, y), C(c, 0.30f * (1 - k)), W(7));
        dl->AddLine(P(a, y), P(at, y), C(Mix(c, kWhite, 0.6f), 0.9f * (1 - k)), W(2));
        Halo(at, y, 10, c, 0.9f * (1 - k));
    };
    Grew(s.grow_h_age, s.grow_h_from, s.grow_h_to, ly, kGreen);
    Grew(s.grow_s_age, s.grow_s_from, s.grow_s_to, sy, kAmber);

    // ── the particles ──
    for (const Mote& m : fx.motes) {
        if (m.age <= 0) continue;
        const float k = 1.0f - std::clamp(m.age / m.life, 0.0f, 1.0f);
        const float x = lx + m.x, y = ly + m.y;
        if (m.kind == 0) {
            const Rgb c = Mix(Rgb{230, 70, 20}, Rgb{255, 236, 170}, k);
            dl->AddCircleFilled(P(x, y), m.size * uy * 2.2f, C(c, 0.25f * k), 10);
            dl->AddCircleFilled(P(x, y), std::max(1.0f, m.size * uy), C(c, k), 10);
        } else if (m.kind == 3) {
            dl->AddCircleFilled(P(x, y), std::max(1.0f, m.size * uy), C(Mix(kAmber, kWhite, 0.4f), k), 8);
        } else if (m.kind == 4) {  // (171) a wisp of plasma, in the health's colour now
            dl->AddCircleFilled(P(x, y), m.size * uy * 2.4f, C(emblem_base, 0.22f * k), 10);
            dl->AddCircleFilled(P(x, y), std::max(1.0f, m.size * uy * 0.9f), C(Mix(emblem_high, kWhite, 0.3f), 0.9f * k), 8);
        } else {
            const Rgb c = Mix(kGreen, kWhite, m.kind == 2 ? 0.55f : 0.30f);
            Rhombus(x, y, m.size * 2.0f, m.size * 2.0f, C(c, 0.22f * k));
            Rhombus(x, y, m.size, m.size, C(c, k));
        }
    }
}

}  // namespace zax_vitals

#ifndef ZAX_VITALS_NO_APP  // (the desktop test draws with its own list)

#include <SDL3/SDL.h>

#include "hooks.h"
#include "imgui.h"

namespace zax_vitals {

template <>
struct DrawFlags<ImDrawList> {
    static constexpr int closed = ImDrawFlags_Closed;
};

inline State g_state;
inline Fx g_fx;
inline ImU32 ImColour(Rgb c, float a) {
    return IM_COL32(static_cast<int>(c.r), static_cast<int>(c.g), static_cast<int>(c.b),
                    static_cast<int>(std::clamp(a, 0.0f, 1.0f) * 255.0f + 0.5f));
}

// ── (0.2.0-beta «Modo Rise», Zax: docs/propuestas/2026-11-29-filo-rise-v5.png) the blade ──────────────────────
// His sharpness as one sword where the game's gauge was: all his weapon's colours from the hilt, red to purple, each
// as long as it is on his weapon (MH4U's seven levels, read from the game), the highest one filling the point too.
// What is spent stays, faint, in its place: the blade never shrinks. A white mark where he is; the outline in the
// colour he is on. When a colour runs out the blade flashes, that colour's stretch bursts into shards and the outline
// takes the next colour. Sharpening: a soft white light runs from the hilt to the point with glints, and the colours
// come back behind it.
constexpr Rgb kEdge[7] = {{225, 40, 35}, {240, 135, 30}, {245, 225, 45}, {45, 205, 70}, {50, 115, 240}, {245, 245, 245},
                          {185, 80, 230}};
struct Shard {
    float x, y, vx, vy, spin, age, life;
    int level;
};
struct Blade {
    int level = -1, points = -1;  // what was shown
    float flash = -1;             // age of the flash (a colour ran out)
    float shine = -1;             // age of the polish's light (sharpened)
    std::vector<Shard> shards;
    unsigned seed = 0x2545F491u;
    float Random(float a, float b) {
        seed = seed * 1664525u + 1013904223u;
        return a + (b - a) * static_cast<float>(seed >> 8) / 16777216.0f;
    }
};
inline Blade g_blade;
constexpr float kShine = 0.6f;

inline void DrawBlade(ImDrawList* dl, const Port::Hooks::HunterVitals& v, const SDL_FRect& top, float alpha, float dt) {
    Blade& b = g_blade;
    if (!v.sharp_known || alpha <= 0) {
        b = Blade{};
        return;
    }
    const Port::Hooks::GameState game = Port::Hooks::CurrentGameState();
    const auto& part = game.hud[2];  // (HudPartKey: "sharpness")
    const float span = (part.rect[2] - part.rect[0]) * top.w;
    const float u = span > 8.0f ? span / 120.0f : top.h / 1080.0f * 1.9f * std::clamp(part.scale, 0.25f, 4.0f);
    const float x0 = top.x + part.rect[0] * top.w, y0 = top.y + (part.rect[1] + part.rect[3]) * 0.5f * top.h;
    int last = 6;  // his weapon's highest colour
    while (last > 0 && v.sharp_ends[last] <= v.sharp_ends[last - 1]) --last;
    const int total = std::max(1, v.sharp_ends[last]);
    const float hilt = 12, len = 92;  // units: the hilt, and the colours before the point
    const float bx = hilt + 2, end = bx + len, point = end + 10;
    const auto X = [&](int pts) { return bx + len * static_cast<float>(std::clamp(pts, 0, total)) / total; };
    const auto P = [&](float x, float y) { return ImVec2(x0 + x * u, y0 + y * u); };
    const auto C = [&](Rgb c, float a) { return ImColour(c, a * alpha); };
    const int level = std::clamp(v.sharp_level, 0, 6), pts = std::clamp(v.sharp_points, 0, total);
    // what changed
    if (b.level >= 0 && level < b.level) {  // a colour ran out: flash, its stretch bursts
        b.flash = 0;
        const float from = X(v.sharp_ends[level]), to = b.level >= last ? point : X(v.sharp_ends[b.level]);
        for (int i = 0; i < 16; ++i)
            b.shards.push_back(Shard{b.Random(from, std::max(from + 3, to)), b.Random(-2.5f, 2.5f), b.Random(-4, 30),
                                     b.Random(-36, -10), b.Random(-9, 9), 0, b.Random(0.45f, 0.8f), b.level});
    }
    if (b.points >= 0 && (level > b.level || pts > b.points + total / 5)) b.shine = 0;  // sharpened
    b.level = level, b.points = pts;
    if (b.flash >= 0 && (b.flash += dt) > 0.25f) b.flash = -1;
    if (b.shine >= 0 && (b.shine += dt) > kShine + 0.25f) b.shine = -1;
    const float flash = b.flash >= 0 ? 1.0f - b.flash / 0.25f : 0.0f;
    const Rgb edge = Mix(kEdge[level], kWhite, flash);
    const auto Lit = [&](Rgb c) { return Mix(c, kWhite, 0.75f * flash); };
    // the hilt: pommel, grip and guard
    dl->AddRectFilled(P(0, -1.6f), P(hilt - 3, 1.6f), C(edge, 1));
    dl->AddRectFilled(P(hilt - 3, -5), P(hilt, 5), C(edge, 1));
    const ImVec2 bed[5] = {P(hilt, -4.2f), P(end, -4.2f), P(point + 2, 0), P(end, 4.2f), P(hilt, 4.2f)};
    dl->AddConvexPolyFilled(bed, 5, C(Rgb{10, 10, 12}, 0.88f));
    // (0.2.0-beta, Zax: «la punta es unificada al cuerpo») the colours run along the whole blade, point included: one
    // shape cut to the blade's outline (full height to its end, narrowing to the point), no line where the point begins
    const float tipx = point - 1;
    const auto Hh = [&](float x) { return x <= end ? 2.4f : std::max(0.0f, 2.4f * (tipx - x) / (tipx - end)); };
    const auto Run = [&](float a, float bb, Rgb c, float al) {
        a = std::max(a, bx), bb = std::min(bb, tipx);
        if (bb <= a) return;
        ImVec2 q[6];
        int n = 0;
        q[n++] = P(a, -Hh(a));
        if (a < end && bb > end) q[n++] = P(end, -2.4f);
        q[n++] = P(bb, -Hh(bb));
        q[n++] = P(bb, Hh(bb));
        if (a < end && bb > end) q[n++] = P(end, 2.4f);
        q[n++] = P(a, Hh(a));
        dl->AddConvexPolyFilled(q, n, C(c, al));
    };
    const auto XR = [&](int p) { return bx + (tipx - bx) * static_cast<float>(std::clamp(p, 0, total)) / total; };
    int from = 0;
    for (int i = 0; i <= last; ++i) {
        const int to = v.sharp_ends[i];
        if (to > from) {
            if (pts > from) Run(XR(from), XR(std::min(to, pts)), Lit(kEdge[i]), 1.0f);
            if (pts < to) Run(XR(std::max(from, pts)), XR(to), kEdge[i], 0.18f);
        }
        from = std::max(from, to);
    }
    dl->AddPolyline(bed, 5, C(edge, 1), std::max(1.0f, 1.2f * u), ImDrawFlags_Closed);
    if (pts > 0 && pts < total) {  // where he is (none at the very point: the blade is whole there)
        const float mark = XR(pts), hm = Hh(mark) + 1.2f;
        dl->AddRectFilled(P(mark - 0.5f, -hm), P(mark + 0.5f, hm), C(kWhite, 1));
    }
    // sharpened: a soft light running from the hilt to the point, glints around it
    if (b.shine >= 0) {
        const float k = std::min(1.0f, b.shine / kShine), at = bx + (point - bx) * k;
        const float fade = b.shine > kShine ? 1.0f - (b.shine - kShine) / 0.25f : 1.0f;
        for (int r = 5; r >= 1; --r)
            dl->AddRectFilled(P(at - 1.6f * r, -4.2f), P(at + 0.8f * r, 4.2f), C(kWhite, 0.09f * fade), 2.0f * u);
        dl->AddRectFilled(P(bx, -4.2f), P(at, 4.2f), C(kWhite, 0.10f * fade));
        for (int g = 0; g < 4; ++g) {
            const float gx = at - g * 9.0f, gy = (g % 2 ? 5.5f : -5.5f), r = 1.6f - 0.25f * g;
            if (gx < bx) break;
            dl->AddLine(P(gx - r * 2, gy), P(gx + r * 2, gy), C(kWhite, 0.9f * fade), 1.0f);
            dl->AddLine(P(gx, gy - r * 2), P(gx, gy + r * 2), C(kWhite, 0.9f * fade), 1.0f);
        }
    }
    // the shards
    for (Shard& sh : b.shards) {
        sh.age += dt, sh.x += sh.vx * dt, sh.y += sh.vy * dt, sh.vy += 60 * dt;
        const float k = 1.0f - sh.age / sh.life;
        if (k <= 0) continue;
        const float r = 1.8f, a = sh.spin * sh.age;
        const ImVec2 t[3] = {P(sh.x + r * std::cos(a), sh.y + r * std::sin(a)), P(sh.x + r * std::cos(a + 2.2f), sh.y + r * std::sin(a + 2.2f)),
                             P(sh.x + r * std::cos(a + 4.1f), sh.y + r * std::sin(a + 4.1f))};
        dl->AddConvexPolyFilled(t, 3, C(kEdge[std::clamp(sh.level, 0, 6)], k));
        dl->AddPolyline(t, 3, C(kWhite, 0.7f * k), 1.0f, ImDrawFlags_Closed);
    }
    b.shards.erase(std::remove_if(b.shards.begin(), b.shards.end(), [](const Shard& sh) { return sh.age >= sh.life; }),
                   b.shards.end());
}

/// Once a frame of the hunt's Dear ImGui (zax_hunt_overlay.h), over the top screen's picture at `top` (window pixels).
inline void Draw(const SDL_FRect& top) {
    if (!Port::Hooks::VitalsBarsOn()) {
        if (g_state.live) g_state = State{}, g_fx.motes.clear();
        // (135, «Filo del arma» its own switch) the Rise blade alone, where the game's gauge goes, with the bars off
        const Port::Hooks::HunterVitals v = Port::Hooks::Vitals();
        const Port::Hooks::GameState game = Port::Hooks::CurrentGameState();
        const bool shown = v.known && v.sharp_known && game.hud[2].shown != 0 && game.menu != 1 && top.w > 0 && top.h > 0;
        if (!shown) {
            g_blade = Blade{};
            return;
        }
        ImDrawList* dl = ImGui::GetBackgroundDrawList();
        dl->PushClipRect(ImVec2(top.x, top.y), ImVec2(top.x + top.w, top.y + top.h), true);
        DrawBlade(dl, v, top, 1.0f, std::clamp(ImGui::GetIO().DeltaTime, 0.0f, 0.1f));
        dl->PopClipRect();
        return;
    }
    const Port::Hooks::HunterVitals v = Port::Hooks::Vitals();
    const Port::Hooks::GameState game = Port::Hooks::CurrentGameState();
    const Port::Hooks::GameState::HudPart& part = game.hud[1];  // (HudPartKey: "bars")
    Input in;
    // when the game would draw its own: a quest's HUD on, no window of the game's over it (the START menu, a talk)
    in.shown = v.known && !v.hidden && part.shown != 0 && game.menu != 1 && top.w > 0 && top.h > 0;
    in.quest = v.quest;
    in.health = static_cast<float>(v.health), in.health_max = static_cast<float>(v.health_max);
    in.health_red = static_cast<float>(v.health_red);
    in.stamina = v.stamina, in.stamina_max = v.stamina_max;
    in.blight = v.blight;   // (0.4.60: what ails him, read where the game's party list reads it)
    in.ailments = v.ailments, in.blights = v.blights;  // (171: every state on him, for the badges)
    const float dt = std::clamp(ImGui::GetIO().DeltaTime, 0.0f, 0.1f);
    Step(g_state, in, dt);
    if (!g_state.live) {
        g_fx.motes.clear();
        return;
    }
    // (0.2.0-beta 117, Zax: «sin partículas… que en el motor no se dibuje esa función») «Estilo Rise» (style 3) draws no
    // particles: none are made or moved for it
    g_state.style = Port::Hooks::VitalsStyle();
    // (v2, Zax: «siempre permanece pequeña») as wide as the game's own bars where the layout puts them: the HUD editor's
    // size (part.scale, 50 to 200 %) is in that box already, so it grows and shrinks them as it does the game's
    const float span = (part.rect[2] - part.rect[0]) * top.w;
    const float u = span > 8.0f ? span / (kRailX + kRailUnits + 14.0f)
                                : top.h / 1080.0f * std::clamp(part.scale, 0.25f, 4.0f);
    const float x0 = top.x + part.rect[0] * top.w, y0 = top.y + part.rect[1] * top.h;
    // (132) Estilo Wilds fills the box too, as Estilo Rise does since 118 (its particles go by the same rails)
    const float box_h = (part.rect[3] - part.rect[1]) * top.h;
    g_state.boxed = g_state.style != 3 && span > 8.0f && box_h > 4.0f;
    if (g_state.style != 3) StepMotes(g_state, g_fx, dt);
    else if (!g_fx.motes.empty()) g_fx.motes.clear();
    ImDrawList* dl = ImGui::GetBackgroundDrawList();
    dl->PushClipRect(ImVec2(top.x, top.y), ImVec2(top.x + top.w, top.y + top.h), true);
    g_state.style = Port::Hooks::VitalsStyle();
    g_state.effects = v.effects;
    const ImDrawListFlags flags = dl->Flags;
    dl->Flags &= ~ImDrawListFlags_AntiAliasedFill;  // (the strands are drawn in pieces: their seams would show)
    LineBox box;  // (0.2.0-beta 118: Estilo Rise fills the part's box of the layout, the editor's size in it; 132: Wilds too)
    if (span > 8.0f && box_h > 4.0f) box = LineBox{x0, y0, span, box_h};
    Paint<ImDrawList, ImVec2, ImU32>(dl, g_state, g_fx, x0, y0, u, &ImColour, box);
    dl->Flags = flags;
    if (in.shown && v.sharp_known) DrawBlade(dl, v, top, g_state.alpha, dt);  // (0.2.0-beta «Modo Rise»: the blade)
    else g_blade = Blade{};
    dl->PopClipRect();
}

}  // namespace zax_vitals

#endif  // ZAX_VITALS_NO_APP
