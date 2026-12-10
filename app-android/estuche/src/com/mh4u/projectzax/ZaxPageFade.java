// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/** (0.2.0-beta 138, Zax: «que todo esté pintado como era antes, pero mejorado» and «la zona superior e inferior, tipo
 *  degradado pero suave») A page painted whole, as before, but see-through (70 % dark: the game shows behind) and fading
 *  softly into the game at its top and bottom instead of a hard edge. */
final class ZaxPageFade extends Drawable {
    static final int DARK = 0xb3000000;  // 70 %
    private static final float EDGE = 0.07f;  // the fade: 7 % of the page's height at each end
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int shaded = -1;
    private final int dark;
    ZaxPageFade() { this(DARK); }
    /** (0.0.5c, C2) the menu's own page: lighter, its rows carry their own bands */
    ZaxPageFade(int dark) { this.dark = dark; }

    @Override public void draw(Canvas c) {
        Rect b = getBounds();
        if (b.height() <= 0) return;
        if (shaded != b.height()) {
            shaded = b.height();
            float edge = Math.min(EDGE, 48f / Math.max(1, b.height()) * 2.5f);
            paint.setShader(new LinearGradient(0, b.top, 0, b.bottom, new int[]{0, dark, dark, 0},
                                               new float[]{0, edge, 1 - edge, 1}, Shader.TileMode.CLAMP));
        }
        c.drawRect(b, paint);
    }
    @Override protected void onBoundsChange(Rect bounds) { shaded = -1; }
    @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
    @Override public void setColorFilter(ColorFilter cf) { paint.setColorFilter(cf); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
