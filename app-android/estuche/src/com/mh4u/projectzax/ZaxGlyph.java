// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.graphics.Canvas;

/** Also supports the six-sector ordering used by saved radial layouts. */
final class ZaxGlyph {
    private static final String[] SECTORS = {"controls", "camera", "hud", "image", "sound", "network"};
    private ZaxGlyph() {}

    static void drawSetting(Canvas canvas, String key, float x, float y, float size, int color) {
        ZaxSettingIcon.drawAt(canvas, key, x, y, size, color);
    }

    static void draw(Canvas canvas, int sector, float x, float y, float size, int color) {
        if (sector >= 0 && sector < SECTORS.length)
            drawSetting(canvas, SECTORS[sector], x, y, size, color);
    }
}