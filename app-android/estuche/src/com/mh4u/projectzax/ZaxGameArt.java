// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LightingColorFilter;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.SystemClock;
import android.util.SparseArray;
import java.nio.ByteBuffer;

/**
 * (0.4.55, Motor Zax) The game's own pieces and its own letters, for what the port draws over the game (the item
 * wheel). Nothing of them is in the app: the engine reads them from the player's game as it runs
 * (ZaxMod.gameTexture, gameFont: platform/weapon_names.h) and this class cuts and draws them as the game does.
 *
 * The pieces are the ones of the game's item bar (its layout ui205, texture qst00_ID): which texels each one is, its
 * colour and where the game puts it about the chosen item's picture were measured in the game's own layout by
 * tools/estudio/piezas_rueda.py (the same in the game's five languages). A piece is drawn as the game draws a sprite:
 * its texels times its colour.
 *
 * The letters are the game's text font (font_loc): each glyph's cell of the font's page and its advance, for the font's
 * own size (14); a text is laid as the game lays it, glyph after glyph, about its middle.
 */
final class ZaxGameArt {
    /** A sprite of the item bar: its texels in qst00_ID and the colour the layout gives it (ARGB). */
    static final class Piece {
        final Rect texels;
        final int w, h, alpha;
        final ColorFilter tint;
        Piece(int x, int y, int w, int h, int argb) {
            texels = new Rect(x, y, x + w, y + h);
            this.w = w; this.h = h;
            alpha = argb >>> 24;
            tint = (argb & 0xffffff) == 0xffffff ? null : new LightingColorFilter(argb & 0xffffff, 0);
        }
    }
    // ui205_shita00: the chosen item's plate (the layout tints it 255, 255, 0); ui205_shita01: a neighbour's (shita03 is
    // the same mirrored, on the other side); ui205_left01: the plate's wing (right01 the same mirrored); ui205_waku10:
    // the count's box; ui205_base00: the name's plate (alpha 220)
    static final Piece PLATE_CHOSEN = new Piece(256, 20, 34, 32, 0xffffff00);
    static final Piece PLATE = new Piece(310, 48, 28, 24, 0xffffffff);
    static final Piece WING = new Piece(291, 24, 13, 24, 0xffffffff);
    static final Piece COUNT_BOX = new Piece(368, 56, 16, 16, 0xffb09e0c);
    static final Piece NAME_PLATE = new Piece(256, 0, 120, 20, 0xdcffffff);
    // Where the game puts each about the middle of the chosen item's picture, in its screen's pixels (x right, y down):
    // the chosen plate's middle (1, 0); a wing's inner side's middle (-11, 4) and (12, 4); a neighbour's plate (0, 1)
    // about its own picture; the count's box (14, 11) and its number (13, 11), letters 12 by 10 with -1 between them;
    // the name's plate (1, 23) and the name (1, 24), letters 9 by 9 in a box 100 wide. The chosen picture is 24 a
    // side, a neighbour's 22; the cross over one that can't be used, 22 and 20.
    static final float NUMBER_W = 12, NUMBER_H = 10, NUMBER_GAP = -1, NAME_W = 9, NAME_H = 9, NAME_BOX = 100;

    private static final String QUEST = "%L/data/core_quest.arc", QST00 = "%L\\lyt\\quest\\texture\\qst00_ID";
    private static final int QST00_SIDE = 512, PAGE_SIDE = 1024;  // (the game's own sizes of the two)
    private static Bitmap quest, page;
    private static int questUnit = 1, pageUnit = 1;  // (0.4.56) pixels a texel: more than one with a texture pack's
    private static final Rect cut = new Rect();
    private static SparseArray<int[]> glyphs;  // by code: x, y, width, height, advance
    private static int fontSize;
    private static long askedAt;
    private static boolean missing;  // (an engine without these, or a game whose files are not as measured)
    private static final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG), ink = new Paint(Paint.FILTER_BITMAP_FLAG);
    private static final RectF box = new RectF();
    private static final Rect cell = new Rect();

    private ZaxGameArt() {}

    /** The pieces and the letters are here. Asks the engine for them (twice a second at most) until they are. */
    static boolean ready() {
        if (quest != null && page != null) return true;
        if (missing) return false;
        long now = SystemClock.uptimeMillis();
        if (askedAt != 0 && now - askedAt < 500) return false;
        askedAt = now;
        try {
            if (quest == null) {
                int[] raw = ZaxMod.gameTexture(QUEST, QST00);
                if (raw != null && raw.length >= 2) {
                    if (raw[0] <= 0 || raw[0] != raw[1] || raw[0] % QST00_SIDE != 0 || raw.length != 2 + raw[0] * raw[0]) {
                        missing = true;  // (not the texture the pieces were measured in)
                        return false;
                    }
                    quest = Bitmap.createBitmap(raw, 2, raw[0], raw[0], raw[0], Bitmap.Config.ARGB_8888);
                    questUnit = raw[0] / QST00_SIDE;
                }
            }
            if (page == null) {
                Object[] font = ZaxMod.gameFont();
                if (font != null && font.length == 2 && font[0] instanceof int[] && font[1] instanceof byte[]) {
                    int[] n = (int[]) font[0];
                    byte[] alpha = (byte[]) font[1];
                    if (n.length < 9 || n[0] <= 0 || n[1] <= 0 || n[2] <= 0 || alpha.length != n[1] * n[2]) { missing = true; return false; }
                    SparseArray<int[]> table = new SparseArray<>();
                    for (int i = 3; i + 5 < n.length; i += 6) table.put(n[i], new int[] {n[i + 1], n[i + 2], n[i + 3], n[i + 4], n[i + 5]});
                    Bitmap made = Bitmap.createBitmap(n[1], n[2], Bitmap.Config.ALPHA_8);
                    made.copyPixelsFromBuffer(ByteBuffer.wrap(alpha));
                    pageUnit = n[1] % PAGE_SIDE == 0 ? Math.max(1, n[1] / PAGE_SIDE) : 1;
                    fontSize = n[0]; glyphs = table; page = made;
                }
            }
        } catch (UnsatisfiedLinkError older) {
            missing = true;
        } catch (RuntimeException | OutOfMemoryError broken) {
            // (0.2.0-beta: the game's pieces or font as they came could not be made into pictures: without them, not a
            // crash; written down for «Copiar registro»)
            missing = true;
            ZaxCrashNote.aviso("ZaxGameArt.ready (piezas y letras del juego)", broken);
        }
        return quest != null && page != null;
    }

    /** An engine without the pieces or the letters, or a game whose files are not the measured ones. */
    static boolean missing() { return missing; }

    /** A piece with its middle at (cx, cy), `k` pixels a pixel of the game's screen; `alpha` 0-255 over its own. */
    static void piece(Canvas c, Piece p, float cx, float cy, float k, boolean mirrored, int alpha) {
        pieceAt(c, p, cx - p.w * k / 2, cy - p.h * k / 2, k, mirrored, alpha);
    }
    /** The same by its left and top. */
    static void pieceAt(Canvas c, Piece p, float left, float top, float k, boolean mirrored, int alpha) {
        if (quest == null) return;
        paint.setColorFilter(p.tint);
        paint.setAlpha(p.alpha * alpha / 255);
        box.set(left, top, left + p.w * k, top + p.h * k);
        cut.set(p.texels.left * questUnit, p.texels.top * questUnit, p.texels.right * questUnit, p.texels.bottom * questUnit);
        if (mirrored) {
            c.save();
            c.scale(-1, 1, box.centerX(), box.centerY());
            c.drawBitmap(quest, cut, box, paint);
            c.restore();
        } else c.drawBitmap(quest, cut, box, paint);
    }

    /** How wide the game writes `s` with letters `letter` wide (in its screen's pixels) and `gap` more between them. */
    static float width(String s, float letter, float gap) {
        if (glyphs == null || fontSize <= 0) return 0;
        float w = 0, scale = letter / fontSize;
        for (int i = 0; i < s.length(); i++) {
            int[] g = glyphs.get(s.charAt(i));
            w += (g != null ? g[4] : 6) * scale + gap;
        }
        return s.isEmpty() ? 0 : w - gap;
    }

    /** `s` in the game's letters with its middle at (cx, cy): letters `letterW` by `letterH` of the game's screen's
     *  pixels, `gap` more between them, `k` pixels a pixel of the game's screen, in `argb` with a dark edge. */
    static void text(Canvas c, String s, float cx, float cy, float letterW, float letterH, float gap, float k, int argb) {
        if (page == null || glyphs == null || fontSize <= 0 || s.isEmpty()) return;
        float sx = letterW / fontSize * k, sy = letterH / fontSize * k;
        float left = cx - width(s, letterW, gap) * k / 2;
        float edge = Math.max(1f, k * .5f);
        for (int pass = 0; pass < 9; pass++) {  // (eight dark copies around, then the letters)
            float dx = pass == 8 ? 0 : EDGE[pass][0] * edge, dy = pass == 8 ? 0 : EDGE[pass][1] * edge;
            ink.setColor(pass == 8 ? argb : (argb & 0xff000000));
            float x = left;
            for (int i = 0; i < s.length(); i++) {
                int[] g = glyphs.get(s.charAt(i));
                if (g == null) { x += 6 * sx + gap * k; continue; }
                if (g[2] > 0 && g[3] > 0) {
                    cell.set(g[0] * pageUnit, g[1] * pageUnit, (g[0] + g[2]) * pageUnit, (g[1] + g[3]) * pageUnit);
                    // (the font's line is two texels taller than its size, 16 for its 14: the line's middle is the
                    // text's, and every cell hangs from the line's top, the few taller ones too)
                    float top = cy - (fontSize + 2) * sy / 2 + dy;
                    box.set(x + dx, top, x + g[2] * sx + dx, top + g[3] * sy);
                    c.drawBitmap(page, cell, box, ink);
                }
                x += g[4] * sx + gap * k;
            }
        }
    }
    private static final float[][] EDGE = {{-1, 0}, {1, 0}, {0, -1}, {0, 1}, {-.7f, -.7f}, {.7f, .7f}, {-.7f, .7f}, {.7f, -.7f}};
}
