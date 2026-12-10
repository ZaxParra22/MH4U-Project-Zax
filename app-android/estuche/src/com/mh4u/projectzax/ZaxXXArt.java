// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;

/**
 * (0.2.0-beta, Zax: «hazme mod de la selección de objeto utilizando las texturas del mhxx»; 103: «nada para añadir en zip,
 * eso quita e incorpora como lo que hicimos con la mayoría») The pieces the item bar and the item wheel of the XX style
 * are made of: the item box with its gold frame, the gold corners of a choice, the dark strip, the gold name plate, the
 * ring with two claws, the double chevrons and the rhombus. Drawn from scratch for Zax (tools/iconos/piezas_xx.py) and
 * shipped in the APK (assets/xx/piezas-xx.png): nothing to import and no art of another game. Same layout as before
 * (a 1024-pixel sheet), so the bar and the wheel did not change. Read once, on a thread of its own.
 *
 * (103b, Zax: «C:\Users\Zax\Downloads\mhxx») With the player's own MHXX pack on the phone (its HUD file put there by
 * PONER-PIEZAS-XX.bat from the PC, or a folder «mhxx» the player copied), its real pieces are used instead, found by
 * themselves: no button, no ZIP. They are never in the APK.
 */
final class ZaxXXArt {
    static final String ASSET = "xx/piezas-xx.png";
    static final String HUD = "tex1_256x256_DBFB1389D801B582_0.png";
    /** Whether the pieces in use are from the MHXX pack of the player (true) or from the app (false). */
    static volatile boolean fromPack;
    /** The pieces, in the 1024-pixel sheet. */
    static final Rect BOX = new Rect(8, 388, 104, 502),
            CORNERS = new Rect(163, 385, 318, 538),
            PLAQUE = new Rect(0, 180, 380, 244),
            NAMEPLATE = new Rect(2, 942, 590, 1018),
            RING = new Rect(595, 862, 785, 1020),
            CHEVRON = new Rect(515, 815, 575, 875),
            RHOMBUS = new Rect(945, 352, 1020, 410);
    private static volatile Bitmap hud;
    private static volatile boolean looked, looking;
    private static float k = 1f;
    private static final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private static final Rect src = new Rect();
    private static final RectF dst = new RectF();

    private ZaxXXArt() {}

    /** Whether the pieces are there (the first call starts looking for them; true from a later frame on). */
    static boolean ready(Context c) {
        if (hud != null) return true;
        if (!looked && !looking && c != null) {
            looking = true;
            Context app = c.getApplicationContext();
            new Thread(() -> {
                try { load(app); }
                catch (Throwable t) { android.util.Log.w("ZaxXX", "Sin piezas del estilo XX", t); }
                finally { looked = true; looking = false; }
            }, "ZaxXXArt").start();
        }
        return false;
    }
    private static void load(Context c) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inPreferredConfig = Bitmap.Config.ARGB_8888;
        Bitmap b = null;
        java.io.File pack = pack(c);
        if (pack != null) {
            b = BitmapFactory.decodeFile(pack.getPath(), o);
            if (b != null && (b.getWidth() != b.getHeight() || b.getWidth() < 256)) b = null;
            if (b != null) android.util.Log.i("ZaxXX", "Piezas del pack MHXX: " + pack.getPath());
        }
        fromPack = b != null;
        if (b == null) {
            try (java.io.InputStream in = c.getAssets().open(ASSET)) { b = BitmapFactory.decodeStream(in, null, o); }
            catch (java.io.IOException missing) { return; }
        }
        if (b == null || b.getWidth() != b.getHeight() || b.getWidth() < 256) return;
        k = b.getWidth() / 1024f;
        hud = b;
    }
    /** The player's own pack piece on the phone: the app's folder first (where PONER-PIEZAS-XX.bat puts it), then a
     *  folder «mhxx» in the internal storage, Download, Downloads or Documents (a few levels into the pack). */
    static java.io.File pack(Context c) {
        java.util.List<java.io.File> roots = new java.util.ArrayList<>();
        java.io.File own = c.getExternalFilesDir(null);
        if (own != null) roots.add(new java.io.File(own, "mhxx"));
        java.io.File shared = android.os.Environment.getExternalStorageDirectory();
        if (shared != null) for (String d : new String[]{"", "Download", "Downloads", "Documents"})
            for (String n : new String[]{"mhxx", "MHXX"}) roots.add(new java.io.File(d.isEmpty() ? shared : new java.io.File(shared, d), n));
        for (java.io.File r : roots) {
            java.io.File f = new java.io.File(r, HUD);
            if (f.isFile()) return f;
        }
        return null;
    }

    private static void source(Rect piece) {
        src.set(Math.round(piece.left * k), Math.round(piece.top * k), Math.round(piece.right * k), Math.round(piece.bottom * k));
    }

    /** A piece stretched to `to`. */
    static void draw(Canvas c, Rect piece, RectF to, int alpha) {
        Bitmap b = hud;
        if (b == null) return;
        source(piece);
        paint.setAlpha(Math.max(0, Math.min(255, alpha)));
        c.drawBitmap(b, src, to, paint);
    }
    /** A piece at its own shape, `height` tall, centred on (cx, cy). */
    static void drawCentred(Canvas c, Rect piece, float cx, float cy, float height, int alpha) {
        float w = height * piece.width() / (float) piece.height();
        dst.set(cx - w / 2, cy - height / 2, cx + w / 2, cy + height / 2);
        draw(c, piece, dst, alpha);
    }
    /** A wide piece (the strip, the plate) to any width: its two ends kept, its middle stretched. */
    static void drawWide(Canvas c, Rect piece, RectF to, int alpha) {
        Bitmap b = hud;
        if (b == null) return;
        float scale = to.height() / piece.height();
        int cap = Math.min(piece.width() / 3, piece.height());
        float capW = Math.min(to.width() / 3f, cap * scale);
        paint.setAlpha(Math.max(0, Math.min(255, alpha)));
        Rect p = new Rect(piece.left, piece.top, piece.left + cap, piece.bottom);
        source(p); dst.set(to.left, to.top, to.left + capW, to.bottom); c.drawBitmap(b, src, dst, paint);
        p.set(piece.left + cap, piece.top, piece.right - cap, piece.bottom);
        source(p); dst.set(to.left + capW, to.top, to.right - capW, to.bottom); c.drawBitmap(b, src, dst, paint);
        p.set(piece.right - cap, piece.top, piece.right, piece.bottom);
        source(p); dst.set(to.right - capW, to.top, to.right, to.bottom); c.drawBitmap(b, src, dst, paint);
    }
    /** The chevrons, mirrored for the left end. */
    static void drawMirrored(Canvas c, Rect piece, float cx, float cy, float height, int alpha) {
        c.save();
        c.scale(-1, 1, cx, cy);
        drawCentred(c, piece, cx, cy, height, alpha);
        c.restore();
    }
}
