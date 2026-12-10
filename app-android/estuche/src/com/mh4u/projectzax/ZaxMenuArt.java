// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.util.LruCache;
import java.io.InputStream;

/** (0.4.65d) A menu row's picture from assets/menu-iconos (ZaxMenuArtNames says which). White pictures: the rows
 *  further from the chosen one fade, as the drawn stamps did, and never take the menu's cream tint (Zax: white, not
 *  brown). On a light page the picture is turned dark so it still reads. A row with no picture keeps its stamp. */
final class ZaxMenuArt extends Drawable {
    private static final LruCache<String, Bitmap> CACHE = new LruCache<String, Bitmap>(4 * 1024 * 1024) {
        @Override protected int sizeOf(String key, Bitmap value) { return value.getByteCount(); }
    };
    private static final Bitmap NONE = Bitmap.createBitmap(1, 1, Bitmap.Config.ALPHA_8);
    private static final ColorMatrixColorFilter DARKEN = new ColorMatrixColorFilter(new ColorMatrix(new float[]{
        -0.85f, 0, 0, 0, 235, 0, -0.85f, 0, 0, 235, 0, 0, -0.85f, 0, 235, 0, 0, 0, 1, 0}));

    private final Bitmap picture;
    private final int size, strength;
    private final boolean dark;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Rect source;
    private int alpha = 255;
    private ColorFilter filter;

    private ZaxMenuArt(Bitmap picture, String art, int tint, int sizePx) {
        this.picture = picture;
        this.size = sizePx;
        source = new Rect(0, 0, picture.getWidth(), picture.getHeight());
        float light = (0.2126f * Color.red(tint) + 0.7152f * Color.green(tint) + 0.0722f * Color.blue(tint)) / 255f;
        // the three colour pictures keep their colours on any page
        dark = light < 0.5f && !("colour".equals(art) || "calibration".equals(art) || "saturation".equals(art)
                                 || art.startsWith("comunidad_"));  // (151: the community's icons keep theirs)
        // IVORY (the chosen row) full, then SAGE, DIM and FAINT a step fainter each, like the text beside them
        float fade = light < 0.5f ? 1f : Math.max(0f, Math.min(1f, (light - 0.6f) / 0.37f));
        strength = Math.round(Color.alpha(tint) * (light < 0.5f ? 1f : 0.35f + 0.65f * fade));
        setBounds(0, 0, size, size);
    }

    /** The row's picture, or its drawn stamp when it has none (or the picture can't be read). */
    static Drawable of(Context context, String art, String stamp, int tint, int sizePx) {
        Bitmap picture = art == null ? null : load(context, art);
        if (picture == null) return new ZaxSettingIcon(stamp, tint, sizePx);
        return new ZaxMenuArt(picture, art, tint, sizePx);
    }

    private static Bitmap load(Context context, String art) {
        Bitmap cached = CACHE.get(art);
        if (cached != null) return cached == NONE ? null : cached;
        Bitmap read = null;
        try (InputStream in = context.getAssets().open("menu-iconos/" + art + ".png")) {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inPreferredConfig = Bitmap.Config.ARGB_8888;
            read = BitmapFactory.decodeStream(in, null, o);
        } catch (Exception ignored) {}
        CACHE.put(art, read == null ? NONE : read);
        return read;
    }

    @Override public void draw(Canvas canvas) {
        Rect b = getBounds();
        int side = Math.min(b.width(), b.height());
        int x = b.left + (b.width() - side) / 2, y = b.top + (b.height() - side) / 2;
        paint.setAlpha(strength * alpha / 255);
        paint.setColorFilter(filter != null ? filter : dark ? DARKEN : null);
        canvas.drawBitmap(picture, source, new Rect(x, y, x + side, y + side), paint);
    }
    @Override public int getIntrinsicWidth() { return size; }
    @Override public int getIntrinsicHeight() { return size; }
    @Override public void setAlpha(int value) { alpha = value; invalidateSelf(); }
    @Override public void setColorFilter(ColorFilter value) { filter = value; invalidateSelf(); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
