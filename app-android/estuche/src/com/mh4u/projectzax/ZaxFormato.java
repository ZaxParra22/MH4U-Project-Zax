// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.content.Context;

/**
 * (Zax, 11-12-2026: «preparar mi base para cualquier formato manteniendo las ubicaciones») The base's places were set on
 * Zax's phone, 2400 x 1080: a picture of 536 of the game's pixels across (the engine's WideRows: 240 x the window's
 * shape, in whole tiles of 8). On another shape they are brought to it:
 *  - the game's menus (their offsets from the picture's middle, in its pixels): in the same proportion of the picture,
 *    so what was at an edge is at that phone's edge, never past it;
 *  - the touch buttons (fractions of the screen): each keeps its distance from its own side, measured in the screen's
 *    height, as the buttons are sized by it, so a group keeps its shape and nothing goes off the screen.
 * On Zax's own phone nothing changes (the same shape).
 */
final class ZaxFormato {
    private ZaxFormato() {}
    /** Zax's phone: 2400 x 1080. */
    static final float ASPECTO_BASE = 2400f / 1080f;
    static final int FILAS_BASE = 536;

    /** The phone's shape, its long side over its short one (the game is always across). */
    static float aspecto(Context c) {
        try {
            android.util.DisplayMetrics m = new android.util.DisplayMetrics();
            android.view.WindowManager wm = (android.view.WindowManager) c.getSystemService(Context.WINDOW_SERVICE);
            if (wm != null) wm.getDefaultDisplay().getRealMetrics(m);
            int largo = Math.max(m.widthPixels, m.heightPixels), corto = Math.min(m.widthPixels, m.heightPixels);
            return corto > 0 ? (float) largo / corto : ASPECTO_BASE;
        } catch (RuntimeException e) {
            return ASPECTO_BASE;
        }
    }

    /** The picture's width in the game's pixels for that shape, as the engine makes it (hooks.cpp WideRows); on a
     *  screen narrower than 400 of them, the part of it the screen shows. */
    static int filas(float aspecto) {
        if (!(aspecto > 0)) return 400;
        // (0.0.7a, Zax: «que en cada dispositivo llene la imagen») narrower than the game's 400 pixels (a 4:3 tablet):
        // the picture fills the screen and its sides are past it; what is seen of it is 240 x the screen's shape
        if (aspecto < 400f / 240f) return Math.round(240f * aspecto);
        int r = Math.round(240f * aspecto / 8f) * 8;
        return Math.min(1024, r);
    }

    /** How much a menu's offset grows (or shrinks) on this phone. */
    static float escalaMenus(Context c) {
        return 1f;  // (0.0.7a: the engine draws the whole of the menus smaller, as on the base's screen: onescreen.cpp)
    }

    /** (0.0.7a, Zax: «misma posición de mi teléfono a todos, sea cual sea») a screen of shape {@code ahora} shows the
     *  base's screen (shape {@code antes}) as a copy made smaller on a narrower one; on a wider one each in the same
     *  part of it, at its size. How much smaller (1 at most). */
    static float k(float antes, float ahora) {
        return antes > 0 && ahora > 0 ? Math.min(1f, ahora / antes) : 1f;
    }
    /** A button's place across, as on the base's screen. */
    static float x(float x, float antes, float ahora) {
        // (0.0.7a, Zax: «en lugares similares sin romper nada») across, the same part of the screen on every one: a
        // wider screen keeps each button in its part of it, the base's buttons at their sides as on Zax's phone
        return x;
    }
    /** Its place down, as on the base's screen. */
    static float y(float y, float antes, float ahora) {
        if (!(antes > 0) || !(ahora > 0) || Math.abs(antes - ahora) < 0.005f) return y;
        return 0.5f + (y - 0.5f) * k(antes, ahora);
    }
}
