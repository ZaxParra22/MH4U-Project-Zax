// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.SystemClock;
import android.util.SparseArray;

/**
 * (0.4.56, Motor Zax) The game's own sheets for the screens the port draws over the game with the game's pieces (the
 * weapon tree: ZaxTreeLayout). Nothing of them is in the app: the engine reads each from the player's game as it runs
 * (ZaxMod.gameTexture) and this class cuts and draws them as the game draws a sprite: its texels times its
 * colour, mirrored or turned a quarter as the layout says.
 *
 * WIN: the windows' pieces (cmn_win00_ID); WIN1: each language's labels (cmn_win01_ID: "NEW"); ICONS: the icon sheet
 * (cmn_icon_GSM_NOMIP: 16 pixel cells above, the 24 pixel ones from row 208); STATUS: the quest sheet with the stats
 * panel's element icons (qst_icon_BM_MQ_NOMIP). A sheet larger than the game's own (a texture pack's) is cut by the
 * same texels, each that many pixels.
 */
final class ZaxGameSheets {
    private static final String COMMON = "%L/data/core_common.arc";
    private static final String[] NAMES = {"lyt\\common\\texture\\cmn_win00_ID", "%L\\lyt\\common\\texture\\cmn_win01_ID",
        "%L\\lyt\\common\\texture\\cmn_icon_GSM_NOMIP", "lyt\\quest\\texture\\qst_icon_BM_MQ_NOMIP"};
    private static final int[][] SIZE = {{256, 256}, {64, 256}, {256, 512}, {128, 256}};
    private static final Bitmap[] sheet = new Bitmap[4];
    private static final float[] scale = {1, 1, 1, 1};
    private static final long[] askedAt = new long[4];
    private static boolean missing;
    private static final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG), fill = new Paint();
    private static final Rect from = new Rect();
    private static final RectF to = new RectF();
    private static final SparseArray<ColorFilter> tints = new SparseArray<>();
    private static final SparseArray<Bitmap> marks = new SparseArray<>();
    // the forge mark: the mallet's cell of the icon sheet with the Felyne paw on its head repainted with the head's fill
    private static final int[][] FORGE_ERASE = {{8, 3}, {6, 4}, {10, 4}, {7, 5}, {8, 5}, {9, 5}, {7, 6}, {8, 6}, {9, 6}};
    private static final int[] FORGE_FROM = {11, 7};

    private ZaxGameSheets() {}

    /** The sheets and the game's letters are here. Asks the engine for them (twice a second at most) until they are. */
    static boolean ready() {
        boolean all = true;
        for (int i = 0; i < sheet.length; i++) all &= load(i);
        return ZaxGameArt.ready() && all;
    }

    // one sheet: here, or asked of the engine (three times a second at most) until it is
    private static boolean load(int i) {
        if (sheet[i] != null) return true;
        if (missing) return false;
        long now = SystemClock.uptimeMillis();
        if (askedAt[i] != 0 && now - askedAt[i] < 300) return false;
        askedAt[i] = now;
        try {
            int[] raw = ZaxMod.gameTexture(COMMON, NAMES[i]);
            if (raw == null || raw.length < 2) return false;
            int w = raw[0], h = raw[1];
            if (w <= 0 || h <= 0 || raw.length != 2 + w * h || w % SIZE[i][0] != 0 || w / SIZE[i][0] * SIZE[i][1] != h) {
                missing = true;  // (not the texture the pieces were measured in)
                return false;
            }
            sheet[i] = Bitmap.createBitmap(raw, 2, w, w, h, Bitmap.Config.ARGB_8888);
            scale[i] = w / (float) SIZE[i][0];
            return true;
        } catch (UnsatisfiedLinkError older) {
            missing = true;
            return false;
        } catch (RuntimeException | OutOfMemoryError broken) {  // (0.2.0-beta: not a crash; written down)
            missing = true;
            ZaxCrashNote.aviso("ZaxGameSheets.load (hojas de iconos del juego)", broken);
            return false;
        }
    }

    /** The icon sheet's item area (its 24 pixel cells, ten a row, from row 208: 240 by 288 texels) as {width, height,
     *  pixels...}, each texel as many pixels as the sheet has (a texture pack's has more); null: not here (yet). */
    static int[] itemArea() {
        if (!load(ZaxTreeLayout.ICONS)) return null;
        Bitmap b = sheet[ZaxTreeLayout.ICONS];
        int s = Math.max(1, Math.round(scale[ZaxTreeLayout.ICONS])), w = 240 * s, h = 288 * s;
        if (w > b.getWidth() || 208 * s + h > b.getHeight()) return null;
        int[] out = new int[2 + w * h];
        out[0] = w; out[1] = h;
        b.getPixels(out, 2, w, 0, 208 * s, w, h);
        return out;
    }
    /** An engine without these, or a game whose sheets are not the measured ones: the caller draws without them. */
    static boolean missing() { return missing; }

    private static ColorFilter tint(int argb) {
        if (argb == 0xffffffff) return null;
        ColorFilter f = tints.get(argb);
        if (f == null) { f = new PorterDuffColorFilter(argb, PorterDuff.Mode.MULTIPLY); tints.put(argb, f); }
        return f;
    }

    static void rect(Canvas c, float l, float t, float w, float h, int argb) {
        fill.setColor(argb);
        c.drawRect(l, t, l + w, t + h, fill);
    }

    private static void put(Canvas c, Bitmap b, Rect src, float l, float t, float w, float h, int argb, int turn) {
        paint.setColorFilter(tint(argb));
        if (turn == 3 || turn == 5) {  // a quarter turn: drawn lying, then turned about its middle
            float cx = l + w / 2, cy = t + h / 2;
            to.set(cx - h / 2, cy - w / 2, cx + h / 2, cy + w / 2);
            c.save();
            c.rotate(turn == 3 ? 90 : -90, cx, cy);
            c.drawBitmap(b, src, to, paint);
            c.restore();
            return;
        }
        to.set(l, t, l + w, t + h);
        if (turn == 1) {
            c.save();
            c.scale(-1, 1, to.centerX(), to.centerY());
            c.drawBitmap(b, src, to, paint);
            c.restore();
        } else c.drawBitmap(b, src, to, paint);
    }

    /** The texels (sx, sy, sw, sh) of a sheet into (l, t, w, h) of the canvas, times `argb`; `turn` 0 as it is,
     *  1 mirrored, 3 and 5 a quarter turn each way. */
    static void sprite(Canvas c, int which, int sx, int sy, int sw, int sh, float l, float t, float w, float h, int argb, int turn) {
        Bitmap b = sheet[which];
        if (b == null) return;
        float s = scale[which];
        from.set(Math.round(sx * s), Math.round(sy * s), Math.round((sx + sw) * s), Math.round((sy + sh) * s));
        put(c, b, from, l, t, w, h, argb, turn);
    }

    // a cell of a sheet cut to what it holds (its texels that are not empty), or null when it holds nothing
    private static Bitmap cut(int which, int sx, int sy, int side, boolean forge) {
        Bitmap b = sheet[which];
        if (b == null) return null;
        int s = Math.max(1, Math.round(scale[which])), n = side * s;
        if (sx * s + n > b.getWidth() || sy * s + n > b.getHeight()) return null;
        int[] px = new int[n * n];
        b.getPixels(px, 0, n, sx * s, sy * s, n, n);
        if (forge) {
            int paintWith = px[(FORGE_FROM[1] * s + s / 2) * n + FORGE_FROM[0] * s + s / 2];
            for (int[] e : FORGE_ERASE)
                for (int y = 0; y < s; y++)
                    for (int x = 0; x < s; x++) px[(e[1] * s + y) * n + e[0] * s + x] = paintWith;
        }
        int l = n, t = n, r = -1, d = -1;
        for (int y = 0; y < n; y++)
            for (int x = 0; x < n; x++)
                if ((px[y * n + x] >>> 24) != 0) { if (x < l) l = x; if (x > r) r = x; if (y < t) t = y; if (y > d) d = y; }
        if (r < l) return null;
        return Bitmap.createBitmap(Bitmap.createBitmap(px, n, n, Bitmap.Config.ARGB_8888), l, t, r - l + 1, d - t + 1);
    }

    /** A node's mark into (l, t, w, h): ZaxTreeLayout.MARK_FORGE, MARK_BOX, MARK_ELEMENT + its icon; a negative one is
     *  that item's own picture. `fit`: its proportions kept, in the middle. */
    static void mark(Canvas c, int mark, float l, float t, float w, float h, int argb, boolean fit) {
        Bitmap b;
        if (mark < 0) {
            b = ZaxItemArt.icon(-mark);
        } else {
            b = marks.get(mark);
            if (b == null) {
                if (mark == ZaxTreeLayout.MARK_FORGE) b = cut(ZaxTreeLayout.ICONS, 112, 112, 16, true);
                else if (mark == ZaxTreeLayout.MARK_BOX) b = cut(ZaxTreeLayout.ICONS, 48, 32, 16, false);
                else {
                    int[] at = ZaxTreeLayout.elementTexels(Math.max(0, Math.min(8, mark - ZaxTreeLayout.MARK_ELEMENT)));
                    b = cut(ZaxTreeLayout.STATUS, at[0], at[1], 16, false);
                }
                if (b != null) marks.put(mark, b);
            }
        }
        if (b == null) return;
        if (fit && mark >= 0) {
            float k = Math.min(w / b.getWidth(), h / b.getHeight()), nw = b.getWidth() * k, nh = b.getHeight() * k;
            l += (w - nw) / 2; t += (h - nh) / 2; w = nw; h = nh;
        }
        put(c, b, null, l, t, w, h, argb, 0);
    }

    /** `s` in the game's letters in the box (x, y, w, h) of the game's screen, letters `fw` by `fh`, narrower when it
     *  would not fit; `kx` by `ky` pixels a pixel of the game's screen (the letters keep their shape: `ky` both ways),
     *  from (ox, oy). */
    static void text(Canvas c, String s, float x, float y, float w, float h, float fw, float fh, int align, float kx,
                     float ky, float ox, float oy, int argb) {
        if (s == null || s.isEmpty() || ky <= 0) return;
        float room = w * kx / ky, wide = ZaxGameArt.width(s, fw, 0);  // (the box, in the letters' own pixels)
        if (wide > room && wide > 0) { fw = fw * room / wide; wide = room; }
        float half = wide * ky / 2;
        float cx = align == ZaxTreeLayout.LEFT ? x * kx + half : align == ZaxTreeLayout.RIGHT ? (x + w) * kx - half : (x + w / 2) * kx;
        ZaxGameArt.text(c, s, ox + cx, oy + (y + h / 2) * ky, fw, fh, 0, ky, argb);
    }
}
