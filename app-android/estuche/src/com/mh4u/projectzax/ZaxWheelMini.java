// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

/**
 * (0.2.0-beta 121) The item wheel's eight slots in small, in the wheel editor (ZaxPanel): where each one is in the
 * hunt, clockwise from the top, with its item's picture (the game's own, ZaxItemArt) or its number while empty; the
 * slot being filled has the theme's ring. A tap chooses a slot. Our own drawing.
 */
final class ZaxWheelMini extends View {
    interface Listener { void slot(int index); }

    private final ZaxMenuTheme theme;
    private final int[] items = new int[ZaxMod.WHEEL_SLOTS];
    private int selected;
    private Listener listener;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF to = new RectF();

    ZaxWheelMini(Context c, ZaxMenuTheme theme) {
        super(c);
        this.theme = theme;
        setClickable(true);
        setFocusable(true);
    }

    void listener(Listener l) { listener = l; }

    /** The preset's items (0 empty) and the slot being filled. */
    void show(int[] now, int slot) {
        System.arraycopy(now, 0, items, 0, Math.min(now.length, items.length));
        selected = slot;
        setContentDescription(ZaxLang.t("Rueda: casilla ") + (slot + 1));
        invalidate();
    }

    private float cx() { return getWidth() * .5f; }
    private float cy() { return getHeight() * .5f; }
    private float ring() { return Math.min(getWidth(), getHeight()) * .36f; }
    private float spot() { return Math.min(getWidth(), getHeight()) * .125f; }
    private float sx(int i) { return cx() + (float) Math.sin(Math.toRadians(i * 45)) * ring(); }
    private float sy(int i) { return cy() - (float) Math.cos(Math.toRadians(i * 45)) * ring(); }

    @Override protected void onDraw(Canvas c) {
        float r = spot(), side = Math.min(getWidth(), getHeight());
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1f, side * .012f));
        paint.setColor(theme.line);
        c.drawCircle(cx(), cy(), ring(), paint);
        for (int i = 0; i < items.length; i++) {
            float x = sx(i), y = sy(i);
            boolean on = i == selected;
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(theme.panel);
            c.drawCircle(x, y, r, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(1.5f, side * (on ? .026f : .012f)));
            paint.setColor(on ? theme.foreground : theme.line);
            c.drawCircle(x, y, r, paint);
            Bitmap art = items[i] > 0 ? ZaxItemArt.icon(items[i]) : null;
            if (art != null) {
                float h = r * .78f;
                to.set(x - h, y - h, x + h, y + h);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(0xffffffff);
                c.drawBitmap(art, null, to, paint);
            } else {
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(items[i] > 0 ? theme.foreground : theme.secondary);
                paint.setTextAlign(Paint.Align.CENTER);
                paint.setTextSize(r * .9f);
                c.drawText(items[i] > 0 ? "•" : String.valueOf(i + 1), x, y + r * .32f, paint);
            }
        }
        // the middle: the slot being filled
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(theme.foreground);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTextSize(side * .15f);
        paint.setFakeBoldText(true);
        c.drawText(String.valueOf(selected + 1), cx(), cy() + side * .055f, paint);
        paint.setFakeBoldText(false);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) return true;
        if (e.getActionMasked() != MotionEvent.ACTION_UP) return super.onTouchEvent(e);
        int best = -1;
        float bestD = spot() * 2.2f;
        for (int i = 0; i < items.length; i++) {
            float d = (float) Math.hypot(e.getX() - sx(i), e.getY() - sy(i));
            if (d < bestD) { bestD = d; best = i; }
        }
        if (best >= 0) {
            performClick();
            if (listener != null) listener.slot(best);
        }
        return true;
    }

    @Override public boolean performClick() { return super.performClick(); }
}
