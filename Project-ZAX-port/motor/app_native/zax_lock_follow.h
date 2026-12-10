// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
#pragma once
// (MH4U-project Zax, 0.4.37) The lock-on that follows the whole hunt: part of the port. It was the mod «Fijación» (2.1,
// its library's source fijacion.c, GPL-3.0-or-later, by Zax), whose thread did this every 40 ms through the touch HUD's
// targetLock; now it is the port's own, the same rule, from the presentation loop (zax_main.cpp), after
// val_habar_input.h.
//
// With the lock-on button the player locks a monster once and the camera follows it all the hunt: when the monster
// changes area or goes out of reach the lock-on lets go (the game's own rule), and as soon as one can be locked again it
// is asked for again. Let go with the button while the monster is in reach, it stays free until the player locks again.
// Never on its own: only after the player has locked. A hunt's end forgets it.
#include <chrono>
#include <mutex>

namespace zax_lock_follow {

/// The rule, plain (tests: app/zax/tests/fijacion): the state of the lock-on each sample (0 none can be locked, 1 one
/// can, 2 or more locked) and whether there is a hunt; true when the lock is to be asked for again.
struct Follow {
    bool wanted = false;
    int last = 0;
    /// (0.4.39) The player let it go with the button: free until he locks again, whatever the next samples say (the
    /// lock-on can read "none" for a moment before "one can be locked", and the rule above then asked for it again:
    /// Zax, 24/11, "no sale de fijar").
    void Release() { wanted = false; last = 0; }
    bool Step(bool hunt, int state) {
        if (!hunt) {
            wanted = false, last = 0;
            return false;
        }
        bool ask = false;
        if (state >= 2) {
            wanted = true;
        } else if (state == 1) {
            if (last >= 2) wanted = false;  // (the player let it go: the monster was still in reach)
            else if (wanted) ask = true;    // (the monster is in reach again)
        }
        last = state;
        return ask;
    }
};

#ifdef ZAX_LOCK_FOLLOW_GAME
/// Once a frame of the presentation loop: a sample every 40 ms, as the mod took them.
inline void Tick() {
    static Follow follow;
    static std::chrono::steady_clock::time_point next{};
    const auto now = std::chrono::steady_clock::now();
    if (now < next) return;
    next = now + std::chrono::milliseconds(40);
    std::lock_guard<std::mutex> lock(val_habar::guard);
    const bool hunt = val_habar::hunt;
    if (val_habar::player_released) {
        val_habar::player_released = false;
        follow.Release();
    }
    const int state = hunt ? val_habar::focus_state(false) : 0;
    if (follow.Step(hunt, state)) val_habar::focus_state(true);
}
#endif

}  // namespace zax_lock_follow
