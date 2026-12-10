// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.SystemClock;
import java.util.HashMap;
import java.util.Map;

/**
 * (0.4.55, Motor Zax) The game's own item pictures for the port's wheel and lists. Nothing of them is in the app: the
 * engine reads the icon sheet's item area from the player's game (ZaxMod.itemSheet: ten cells of 24 pixels a
 * row, each texel's intensity and alpha) and each item's cell and tint from the running game's item table
 * (ZaxMod.itemLook); a piece of gear's cell and its rarity's colour from the game's tables too
 * (ZaxMod.gearLook). A cell is tinted as the game does (intensity times the colour) and kept, a texel a pixel.
 * Null while the game has not been read yet (no hunter loaded, the sheet still being read) or in an engine without it:
 * the caller then draws as before.
 */
final class ZaxItemArt {
    private static final int CELL = 24, ROW = 10;
    private static int[] sheet;
    private static int sheetW, sheetH, unit = 1;  // (0.4.56) `unit` pixels a texel: more than one with a texture pack's sheet
    private static long askedAt;
    private static boolean missing;  // (an engine without these functions)
    private static final Map<Integer, Bitmap> icons = new HashMap<>();
    private static final Paint paint = new Paint();
    private static final RectF box = new RectF();
    static { paint.setFilterBitmap(true); }  // (smooth, as the game's own pictures are on a larger screen)

    private ZaxItemArt() {}

    private static final Map<Long, Bitmap> cells = new HashMap<>();

    /** The sheet, asked of the engine until it has it (twice a second at most). */
    private static boolean sheetReady() {
        if (sheet != null) return true;
        long now = SystemClock.uptimeMillis();
        if (askedAt != 0 && now - askedAt < 500) return false;
        askedAt = now;
        // (0.4.56) the sheet itself, which is the player's texture pack's when it has it; in an engine without it, the
        // item area as before
        int[] raw = ZaxGameSheets.itemArea();
        if (raw == null) {
            if (!ZaxGameSheets.missing()) return false;
            raw = ZaxMod.itemSheet();
        }
        if (raw == null || raw.length < 2 || raw[0] <= 0 || raw[1] <= 0 || raw.length != 2 + raw[0] * raw[1]) return false;
        if (raw[0] % 240 != 0 || raw[0] / 240 * 288 != raw[1]) return false;
        sheetW = raw[0]; sheetH = raw[1]; unit = raw[0] / 240;
        sheet = raw;
        return true;
    }

    /** A cell of the item area tinted as the game tints it (intensity times the colour), or null: no sheet yet, a cell
     *  outside it, or the game's empty cell. */
    private static Bitmap tinted(int cell, int tint) {
        long key = (long) cell << 32 | (tint & 0xffffffffL);
        Bitmap ready = cells.get(key);
        if (ready != null) return ready;
        int side = CELL * unit, cx = cell % ROW * side, cy = cell / ROW * side;
        if (cell < 0 || cx + side > sheetW || cy + side > sheetH) return null;
        int r = tint >> 16 & 255, g = tint >> 8 & 255, b = tint & 255;
        int[] out = new int[side * side];
        boolean any = false;
        for (int y = 0; y < side; y++) {
            for (int x = 0; x < side; x++) {
                int texel = sheet[2 + (cy + y) * sheetW + cx + x];
                int alpha = texel >>> 24, light = texel & 255;
                if (alpha != 0) any = true;
                out[y * side + x] = alpha << 24 | light * r / 255 << 16 | light * g / 255 << 8 | light * b / 255;
            }
        }
        if (!any) return null;
        Bitmap made = Bitmap.createBitmap(out, side, side, Bitmap.Config.ARGB_8888);
        cells.put(key, made);
        return made;
    }

    /** The picture of `item` (24 by 24), or null (see above). The main thread's. */
    static Bitmap icon(int item) {
        if (item <= 0 || missing) return null;
        Bitmap ready = icons.get(item);
        if (ready != null) return ready;
        try {
            if (!sheetReady()) return null;
            int[] look = ZaxMod.itemLook(item);
            if (look == null || look.length < 2) return null;
            Bitmap made = tinted(look[0], look[1]);
            if (made != null) icons.put(item, made);
            return made;
        } catch (UnsatisfiedLinkError older) {
            missing = true;
            return null;
        }
    }

    /** The picture of a piece of gear: its equipment type's (1-6 body, arms, waist, legs, head and talisman, 7-20 the
     *  weapons) in its rarity's colour (0 the first), both from the running game's own tables. Null (see above). */
    static Bitmap gear(int type, int rarity) {
        if (type <= 0 || missing) return null;
        try {
            if (!sheetReady()) return null;
            int[] look = ZaxMod.gearLook(type, rarity);
            return look == null || look.length < 2 ? null : tinted(look[0], look[1]);
        } catch (UnsatisfiedLinkError older) {
            missing = true;
            return null;
        }
    }

    /** A piece of the sheet's item area by its texels (the game's cross over an item that can't be used: x 1, y 217,
     *  22 a side, which the game's layout tints red), tinted. Null (see above). */
    static Bitmap sheetPiece(int x, int y, int w, int h, int tint) {
        if (missing) return null;
        long key = 1L << 62 | (long) (x << 20 | y << 8 | w) << 32 | (tint & 0xffffffffL);
        Bitmap ready = cells.get(key);
        if (ready != null) return ready;
        try {
            if (!sheetReady()) return null;
        } catch (UnsatisfiedLinkError older) {
            missing = true;
            return null;
        }
        x *= unit; y *= unit; w *= unit; h *= unit;  // (the texels asked for, in the sheet's pixels)
        if (x < 0 || y < 0 || x + w > sheetW || y + h > sheetH) return null;
        int r = tint >> 16 & 255, g = tint >> 8 & 255, b = tint & 255;
        int[] out = new int[w * h];
        for (int j = 0; j < h; j++) {
            for (int i = 0; i < w; i++) {
                int texel = sheet[2 + (y + j) * sheetW + x + i];
                int light = texel & 255;
                out[j * w + i] = (texel >>> 24) << 24 | light * r / 255 << 16 | light * g / 255 << 8 | light * b / 255;
            }
        }
        Bitmap made = Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888);
        cells.put(key, made);
        return made;
    }

    /** Draws a picture of these centred at (x, y), `size` a side, at `alpha` (0-255). */
    static void draw(Canvas canvas, Bitmap picture, float x, float y, float size, int alpha) {
        if (picture == null) return;
        box.set(x - size / 2, y - size / 2, x + size / 2, y + size / 2);
        paint.setAlpha(alpha);
        canvas.drawBitmap(picture, null, box, paint);
    }

    /** Draws `item`'s picture centred at (x, y), `size` a side, at `alpha` (0-255). False when there is none yet. */
    static boolean draw(Canvas canvas, int item, float x, float y, float size, int alpha) {
        Bitmap picture = icon(item);
        if (picture == null) return false;
        draw(canvas, picture, x, y, size, alpha);
        return true;
    }
}
