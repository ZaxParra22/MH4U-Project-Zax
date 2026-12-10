// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** (0.4.65b) Where the menu (ZaxRadial) is on the screen while it shows, so that the HUD's own pieces (the FPS counter,
 *  the clock and battery line) stand clear of it instead of over its rows; empty while it is closed. Each piece asks
 *  {@link #clearY} where to stand: where it is if it doesn't touch the menu, else just under it (over it when there is
 *  no room under it), and under any other piece already moved there. Everything here runs on the UI thread. */
final class ZaxMenuArea {
    private ZaxMenuArea() {}
    private static float left, top, right, bottom;  // (empty: right <= left)
    private static final Map<Object, float[]> moved = new IdentityHashMap<>();
    private static final List<Runnable> watchers = new ArrayList<>();

    static void set(float l, float t, float r, float b) {
        if (left == l && top == t && right == r && bottom == b) return;
        left = l; top = t; right = r; bottom = b;
        changed();
    }
    static void clear() {
        if (right <= left && moved.isEmpty()) return;
        left = top = right = bottom = 0;
        moved.clear();
        changed();
    }
    static boolean open() { return right > left && bottom > top; }
    static void watch(Runnable placeAgain) { if (!watchers.contains(placeAgain)) watchers.add(placeAgain); }
    static void unwatch(Object who, Runnable placeAgain) { watchers.remove(placeAgain); moved.remove(who); }
    private static void changed() { for (Runnable r : new ArrayList<>(watchers)) r.run(); }

    private static boolean touches(float[] a, float l, float t, float r, float b) {
        return a[0] < r && l < a[2] && a[1] < b && t < a[3];
    }
    /** The y for `who`, a piece w x h that wants to stand at (x, y) in a host hostH tall (the content view's
     *  coordinates, as the menu's). */
    static float clearY(Object who, float x, float y, float w, float h, float hostH, float gap) {
        moved.remove(who);
        if (!open() || w <= 0 || h <= 0) return y;
        float[] me = {x, y, x + w, y + h};
        boolean shifted = false;
        for (int pass = 0; pass < 6; pass++) {
            float hitTop = 0, hitBottom = 0;
            boolean hit = false;
            if (touches(me, left, top, right, bottom)) { hit = true; hitTop = top; hitBottom = bottom; }
            else for (float[] other : moved.values())
                if (touches(me, other[0], other[1], other[2], other[3])) { hit = true; hitTop = other[1]; hitBottom = other[3]; break; }
            if (!hit) break;
            float under = hitBottom + gap, over = hitTop - gap - h;
            // (0.0.5c: the menu now covers the whole screen) no room under it nor over it: the piece steps out of sight
            // while the menu shows, and comes back when it closes
            float to = under + h <= hostH ? under : over >= 0 ? over : -h - 10000;
            me[1] = to; me[3] = to + h;
            shifted = true;
        }
        if (shifted) moved.put(who, me);
        return me[1];
    }
}
