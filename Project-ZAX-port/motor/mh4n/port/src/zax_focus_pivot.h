#pragma once

#include <algorithm>
#include <cmath>
#include <cstdint>

// The focus' turn in steps (MH4U-project Zax, 0.4.36; hooks.cpp's FocusStep): the owner's "pasos, no correr, como si
// alguien se colocara en una posición" — B of the three proposals, docs/propuestas/2026-11-23-giro-con-pasos.png.
//
// The hunter doesn't sweep round to the monster: he turns in steps of at most kStepMax (45 degrees), each over
// kStepSeconds, eased in and out, the way someone places their feet. A step starts when the monster is more than
// kStart off where he faces; its end is fixed as it starts (a monster that moves meanwhile is followed by the next step,
// not by bending this one), and the next starts at once while he is still more than kStart off: from his back, four
// steps, about 0.6 s; from his side, two. While a step runs hooks.cpp lays his own walk over his legs (zax_drink_legs.h,
// as while he drinks), so each step is a step of his feet. The circle pad pushed (`free` false) stops a step where it is.
//
// 0.4.40 (the owner: "corrigiendo animación de pies", "con todas las armas y todos los ataques"):
//  - the steps are fewer and calmer: at most 60 degrees each over kStepSeconds (0.2 s), so his walk laid over his legs
//    plays at about twice its pace, not three or four times (the feet shuffled). From his back, three steps, 0.6 s;
//  - `quick`: as an attack begins (hooks.cpp: a new action of his after an attack button), the blow is aimed: steps
//    of up to 90 degrees over kQuickSeconds, and no walk over his legs (the attack moves his feet itself).
//
// Angles are the game's: 65536 a turn (a u16), the facing written at hunter+0xa350. Plain arithmetic: the tests run it
// on the PC (app/zax/tests/enfoque).
class ZaxFocusPivot {
public:
    static constexpr int kTurn = 65536;
    static constexpr int kStart = 0x0888;           // 12 degrees: nearer than this, he stays planted
    static constexpr int kStepMax = 0x2aab;         // 60 degrees a step at most
    static constexpr float kStepSeconds = 0.2f;     // a whole step's time (a smaller one takes less, down to kShortest)
    static constexpr float kShortest = 0.6f;        // of kStepSeconds
    static constexpr int kQuickMax = 0x4000;        // an attack's aim: 90 degrees a step at most
    static constexpr float kQuickSeconds = 0.09f;   // over this

    /// The angle from `a` to `b`, the short way round (-32768..32767).
    static int Diff(int a, int b) { return static_cast<std::int16_t>(static_cast<std::uint16_t>(b - a)); }
    static float Ease(float x) {
        x = std::clamp(x, 0.0f, 1.0f);
        return x * x * (3.0f - 2.0f * x);
    }

    /// One frame of `dt` seconds: the hunter faces `facing`, the monster is at `goal`; `free`: he may be turned now (the
    /// focus holds, the pad is let be, he stands). The facing to write, or -1 for none.
    int Advance(int facing, int goal, bool free, float dt, bool quick = false) {
        facing &= 0xffff, goal &= 0xffff;
        if (!free) {
            stepping_ = false;
            return -1;
        }
        if (!stepping_) {
            const int off = Diff(facing, goal);
            if (std::abs(off) <= kStart) return -1;
            Begin(facing, off, quick);
        }
        t_ += std::max(0.0f, dt);
        const float k = Ease(t_ / len_);
        const int now = (from_ + static_cast<int>(std::lround(static_cast<float>(span_) * k))) & 0xffff;
        if (t_ >= len_) {  // (the step is done: the next one, if he is still too far off)
            stepping_ = false;
            const int off = Diff(now, goal);
            if (std::abs(off) > kStart) Begin(now, off, quick);
        }
        return now;
    }

    /// A step runs (his legs step with it).
    bool Stepping() const { return stepping_; }
    /// The step that runs is an attack's aim (no walk over his legs).
    bool Quick() const { return stepping_ && quick_; }
    /// Steps begun since the last Reset (for the log).
    int Steps() const { return steps_; }
    void Reset() { stepping_ = false, steps_ = 0; }

private:
    void Begin(int facing, int off, bool quick) {
        const int most = quick ? kQuickMax : kStepMax;
        span_ = std::clamp(off, -most, most);
        from_ = facing;
        t_ = 0.0f;
        quick_ = quick;
        len_ = (quick ? kQuickSeconds : kStepSeconds) *
               std::max(kShortest, static_cast<float>(std::abs(span_)) / static_cast<float>(most));
        stepping_ = true;
        ++steps_;
    }

    bool stepping_ = false, quick_ = false;
    int from_ = 0, span_ = 0, steps_ = 0;
    float t_ = 0.0f, len_ = kStepSeconds;
};
