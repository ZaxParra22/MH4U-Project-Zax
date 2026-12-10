// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.MotionEvent;
import android.widget.FrameLayout;
import android.widget.TextView;

/**
 * (0.0.5c, Zax: «el botón de ayuda que sea grande y que tenga partículas, al igual que el reporte… que sean notables, que
 * tengan efectos») A big straight-edged button that lives: sparks rise from its edges and fade, a band of light sweeps
 * across it now and then, its edge breathes, and a touch throws a burst of sparks. Filled (white, black letters, dark
 * sparks inside) or outlined (black, white letters and sparks). With «Animaciones reducidas» on, it stays still.
 */
final class ZaxBotonVivo extends FrameLayout {
    private final boolean filled; private final TextView label; private final Runnable action;
    private final Paint spark = new Paint(Paint.ANTI_ALIAS_FLAG), edge = new Paint(), plate = new Paint(), sweep = new Paint();
    private final float[] px = new float[28], py = new float[28], vx = new float[28], vy = new float[28], life = new float[28], size = new float[28];
    private final java.util.Random random = new java.util.Random();
    private long last; private float sweepAt = -1, breath; private boolean still, pressed;
    private final float d;

    ZaxBotonVivo(Context c, String text, android.graphics.drawable.Drawable icon, boolean filled, Runnable action) {
        super(c); this.filled = filled; this.action = action; d = c.getResources().getDisplayMetrics().density;
        setWillNotDraw(false); setClickable(true); setFocusable(true); setContentDescription(text);
        int pad = Math.round(6 * d); setPadding(pad, pad, pad, pad);
        label = new TextView(c); label.setText(text); label.setTextSize(17); label.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
        label.setTextColor(filled ? 0xff000000 : 0xffffffff); label.setGravity(Gravity.CENTER); label.setIncludeFontPadding(false);
        if (icon != null) { icon.setTint(filled ? 0xff000000 : 0xffffffff); label.setCompoundDrawablesRelative(icon, null, null, null); label.setCompoundDrawablePadding(Math.round(8 * d)); }
        addView(label, new LayoutParams(-1, -1));
        edge.setStyle(Paint.Style.STROKE); edge.setStrokeWidth(2 * d);
        plate.setColor(filled ? 0xffffffff : 0xe6000000);
        still = c instanceof android.app.Activity && ZaxDeviceSettings.get((android.app.Activity) c, "reduce_fx") != 0;
        for (int i = 0; i < px.length; i++) life[i] = -random.nextFloat();
    }
    /** (0.0.5c) a card's two lines: its name, bold, and a description under it, both from the left. */
    void dosLineas(String titulo, String texto) {
        android.text.SpannableStringBuilder b = new android.text.SpannableStringBuilder(titulo);
        b.setSpan(new android.text.style.StyleSpan(Typeface.BOLD), 0, titulo.length(), 0);
        b.setSpan(new android.text.style.AbsoluteSizeSpan(19, true), 0, titulo.length(), 0);
        int s = b.length(); b.append("\n").append(texto);
        b.setSpan(new android.text.style.AbsoluteSizeSpan(13, true), s, b.length(), 0);
        label.setText(b); label.setGravity(Gravity.START | Gravity.CENTER_VERTICAL); label.setTypeface(Typeface.DEFAULT);
        label.setPadding(Math.round(14 * d), 0, Math.round(10 * d), 0); label.setLineSpacing(2 * d, 1f);
    }
    /** (427) a smaller label, for the half-width buttons «Salir» and «Reiniciar». */
    void tamano(float sp) { label.setTextSize(sp); }
    void setActive(boolean on) { plate.setColor(on ? (filled ? 0xffe8e8e8 : 0xff202020) : (filled ? 0xffffffff : 0xe6000000)); invalidate(); }
    @Override public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: pressed = true; invalidate(); return true;
            case MotionEvent.ACTION_UP:
                pressed = false; invalidate();
                if (e.getX() >= 0 && e.getY() >= 0 && e.getX() <= getWidth() && e.getY() <= getHeight()) {
                    burst(e.getX(), e.getY()); ZaxDeviceSettings.feedback(this); if (action != null) action.run();
                }
                return true;
            case MotionEvent.ACTION_CANCEL: pressed = false; invalidate(); return true;
        }
        return super.onTouchEvent(e);
    }
    @Override public boolean performClick() { super.performClick(); if (action != null) action.run(); return true; }
    private void burst(float x, float y) {
        if (still) return;
        for (int i = 0; i < px.length; i += 2) { px[i] = x; py[i] = y; float a = random.nextFloat() * 6.283f, s = (60 + random.nextFloat() * 120) * d;
            vx[i] = (float) Math.cos(a) * s; vy[i] = (float) Math.sin(a) * s; life[i] = 1; size[i] = (1.5f + random.nextFloat() * 2.5f) * d; }
    }
    private void spawn(int i, RectF r) {
        // from the edges of the plate, drifting up and out
        int side = random.nextInt(4);
        switch (side) {
            case 0: px[i] = r.left + random.nextFloat() * r.width(); py[i] = r.top; break;
            case 1: px[i] = r.left + random.nextFloat() * r.width(); py[i] = r.bottom; break;
            case 2: px[i] = r.left; py[i] = r.top + random.nextFloat() * r.height(); break;
            default: px[i] = r.right; py[i] = r.top + random.nextFloat() * r.height();
        }
        vx[i] = (random.nextFloat() - .5f) * 22 * d; vy[i] = -(10 + random.nextFloat() * 26) * d;
        life[i] = 1; size[i] = (1 + random.nextFloat() * 2f) * d;
    }
    @Override protected void onDraw(Canvas c) {
        long now = android.os.SystemClock.uptimeMillis(); float dt = last == 0 ? 0 : Math.min(.05f, (now - last) / 1000f); last = now;
        RectF r = new RectF(getPaddingLeft(), getPaddingTop(), getWidth() - getPaddingRight(), getHeight() - getPaddingBottom());
        if (pressed) { float k = 1.5f * d; r.inset(k, k); }
        c.drawRect(r, plate);
        // the band of light, every 2.6 s
        if (!still) {
            if (sweepAt < 0 && random.nextFloat() < dt / 2.6f) sweepAt = 0;
            if (sweepAt >= 0) {
                sweepAt += dt / .9f;
                float x = r.left - r.height() + (r.width() + 2 * r.height()) * sweepAt;
                int glow = filled ? 0x55000000 : 0x66ffffff;
                sweep.setShader(new LinearGradient(x - r.height(), 0, x + r.height(), 0, new int[]{0, glow, 0}, null, Shader.TileMode.CLAMP));
                c.save(); c.clipRect(r); c.skew(-.35f, 0); c.drawRect(r.left - r.height(), r.top, r.right + 2 * r.height(), r.bottom, sweep); c.restore();
                if (sweepAt > 1) sweepAt = -1;
            }
            breath += dt;
        }
        float glowA = still ? 1 : .65f + .35f * (float) Math.sin(breath * 2.4f);
        edge.setColor(filled ? 0xffffffff : 0xffffffff); edge.setAlpha(Math.round(255 * glowA));
        c.drawRect(r, edge);
        if (!filled) { Paint outer = new Paint(edge); outer.setStrokeWidth(1 * d); outer.setAlpha(Math.round(90 * glowA));
            RectF o = new RectF(r); o.inset(-3 * d, -3 * d); c.drawRect(o, outer); }
        super.onDraw(c);
        if (still) return;
        for (int i = 0; i < px.length; i++) {
            if (life[i] < 0) { life[i] += dt * 1.6f; if (life[i] >= 0) spawn(i, r); else continue; }
            if (life[i] <= 0) { spawn(i, r); continue; }
            px[i] += vx[i] * dt; py[i] += vy[i] * dt; vy[i] -= 6 * d * dt; life[i] -= dt * .9f;
            boolean inside = r.contains(px[i], py[i]);
            spark.setColor(inside && filled ? 0xff000000 : 0xffffffff);
            spark.setAlpha(Math.max(0, Math.min(255, Math.round(255 * life[i]))));
            float s = size[i] * (.4f + .6f * Math.max(0, life[i]));
            c.drawRect(px[i] - s, py[i] - s, px[i] + s, py[i] + s, spark);
        }
        if (isShown()) postInvalidateOnAnimation();
    }
    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); last = 0; invalidate(); }
}
