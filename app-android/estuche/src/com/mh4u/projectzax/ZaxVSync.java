// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;

/** SDL renderer state for the in-game settings. */
final class ZaxVSync {
    static final int LEGACY = -3, PENDING = -2, UNKNOWN = -1, OFF = 0, ON = 1, FIXED_ON = 2, FIXED_OFF = 3;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static boolean legacy;
    private static native int read();
    private static native boolean write(boolean enabled);

    static int state() {
        if (legacy) return LEGACY;
        try { return read(); }
        catch (UnsatisfiedLinkError e) {
            legacy = true;
            return LEGACY;
        }
    }

    static void change(View host, boolean enabled, Runnable complete) {
        int before = state();
        if ((before != ON && before != OFF) || before == (enabled ? ON : OFF)) {
            complete.run();
            return;
        }
        try {
            if (!write(enabled)) { complete.run(); return; }
        } catch (UnsatisfiedLinkError e) {
            legacy = true;
            complete.run();
            return;
        }
        // An SDL request finishes on the render thread. Read its result before updating the menu.
        long deadline = SystemClock.uptimeMillis() + 2200;
        final Handler handler = host.getHandler() == null ? MAIN : host.getHandler();
        handler.post(new Runnable() {
            public void run() {
                if (state() != PENDING || SystemClock.uptimeMillis() >= deadline) complete.run();
                else handler.postDelayed(this, 30);
            }
        });
    }
    private ZaxVSync() {}
}
