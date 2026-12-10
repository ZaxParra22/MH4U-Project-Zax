// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Matrix;
import android.os.Build;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.view.View;

/** A window-overlay effect: it cannot consume input, resize the HUD or be clipped by the triggering button. */
final class ZaxTouchBurst extends Drawable implements Runnable {
    static final int DURATION_MS = 390;
    static final int SPARK_COUNT = 9;
    private final View root;
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float x, y, radius;
    private final long start;
    private final double phase;
    /** (0.4.60, Zax: «el toque que no sea verde, solo blanco») On the quest counter's board (the touch controls say so as
     *  it comes and goes) a touch's effect is a white flash: a soft white disc that opens and fades, a white ring. */
    static volatile boolean white;
    private final boolean pale = white;

    static void emit(View source, float localX, float localY) {
        emit(source, localX, localY, Math.min(source.getWidth(), source.getHeight()) / 2f);
    }

    static void emit(View source, float localX, float localY, float radius) {
        if (!source.isAttachedToWindow() || !source.isShown() || !source.isEnabled() || radius <= 0
                || !ValueAnimator.areAnimatorsEnabled()
                || source.getContext().getSharedPreferences("zax_device",0).getInt("reduce_fx",0) != 0) return;
        View root = source.getRootView();
        float[] hit = {localX, localY};
        if (Build.VERSION.SDK_INT >= 29) {
            Matrix map = new Matrix();
            source.transformMatrixToGlobal(map);
            root.transformMatrixToLocal(map);
            map.mapPoints(hit);
        } else {
            int[] at = new int[2], origin = new int[2];
            source.getLocationInWindow(at);
            root.getLocationInWindow(origin);
            hit[0] += at[0] - origin[0];
            hit[1] += at[1] - origin[1];
        }
        ZaxTouchBurst burst = new ZaxTouchBurst(root, hit[0], hit[1], radius);
        root.getOverlay().add(burst);
        root.postOnAnimation(burst);
    }

    private ZaxTouchBurst(View root, float x, float y, float radius) {
        this.root = root; this.x = x; this.y = y; this.radius = radius;
        start = SystemClock.uptimeMillis();
        phase = (start % 311) * 2 * Math.PI / 311;
        int spread = (int)Math.ceil(radius * 2 + 2);
        setBounds((int)x-spread,(int)y-spread,(int)x+spread+1,(int)y+spread+1);
        ink.setStyle(Paint.Style.STROKE);
        ink.setStrokeCap(Paint.Cap.ROUND);
    }

    @Override public void draw(Canvas c) {
        float u = Math.min(1f, (SystemClock.uptimeMillis() - start) / (float)DURATION_MS);
        float left = 1 - u, advance = 1 - left * left;
        if (pale) {
            ink.setStyle(Paint.Style.FILL);
            ink.setColor(0xffffffff);
            ink.setAlpha(Math.round(255 * .45f * left * left));
            c.drawCircle(x, y, radius * (.5f + .55f * advance), ink);
            ink.setStyle(Paint.Style.STROKE);
        }
        ink.setColor(pale ? 0xffffffff : 0xffffe2a0);
        ink.setAlpha(Math.round(255 * .8f * left * left));
        ink.setStrokeWidth(Math.max(1f, radius * .046f));
        c.drawCircle(x, y, radius * (.83f + .55f * advance), ink);
        for (int i=0; i<SPARK_COUNT; i++) {
            double a = phase + i*(2*Math.PI/SPARK_COUNT) + .11*Math.sin(i*4.1);
            float r = radius * (.81f + advance*(.58f + .26f*(float)Math.cos(i*2.3)));
            float tail = radius * (.09f + .13f*left);
            float dx=(float)Math.cos(a), dy=(float)Math.sin(a);
            ink.setColor(pale ? (i%3==0 ? 0xffffffff : 0xffe9eef3) : i%3==0 ? 0xfffff2be : 0xfff3c262);
            ink.setAlpha((int)Math.round(255 * Math.pow(left,.8)));
            ink.setStrokeWidth(Math.max(1.25f,radius*(i%3==0?.085f:.061f)*(1-.45f*u)));
            c.drawLine(x+dx*(r-tail), y+dy*(r-tail), x+dx*r, y+dy*r, ink);
        }
    }

    @Override public void run() {
        if (!root.isAttachedToWindow() || SystemClock.uptimeMillis() - start >= DURATION_MS) {
            root.getOverlay().remove(this);
        } else {
            invalidateSelf();
            root.postOnAnimation(this);
        }
    }

    @Override public void setAlpha(int a) {}
    @Override public void setColorFilter(ColorFilter f) {}
    @Override public int getOpacity() {return PixelFormat.TRANSLUCENT;}
}
