// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.app.Activity;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * (0.0.5c, Zax: «haz una mención que si quiere más fps puede colocar los fps que quiere alcanzar como también el
 * comportamiento de fps liberados o ritmo… que más fps hará que el dispositivo se caliente… al igual con las calidades
 * gráficas… que puede tocar las resoluciones internas… una ventana de aviso notable con botones entendí y no entendí: al
 * no entender no se quita, al entender sí se quita»; he chose B, «en los 2 ajustes»: Calidad gráfica and Límite de FPS)
 * The notice over the game when a quality level or a frame limit is put. «Entendí» closes it for good; «No entendí»
 * keeps it open and Zax says it more simply, with a way to the frame limit. Until «Entendí» it shows again at the next
 * change. Black and white, straight edges, sparks around its frame.
 */
final class ZaxAvisoCalidad {
    private static final String TAG = "zax.aviso.calidad", PREFS = "zax-calidad", DONE = "aviso_entendido";
    private ZaxAvisoCalidad() {}
    private static String L(String es, String en) { return ZaxLang.english() ? en : es; }

    /** Shows the notice unless the player already understood it. `what`: the line saying what was just put. */
    static void mostrar(Activity a, String what) {
        if (a == null || a.isFinishing()) return;
        if (a.getSharedPreferences(PREFS, 0).getBoolean(DONE, false)) return;
        a.runOnUiThread(() -> {
            ViewGroup root = a.findViewById(android.R.id.content);
            if (root == null) return;
            View old = root.findViewWithTag(TAG);
            if (old != null) root.removeView(old);
            root.addView(new Capa(a, what), new FrameLayout.LayoutParams(-1, -1));
        });
    }
    /** Whether it is on the screen now. */
    static boolean abierto(Activity a) {
        ViewGroup root = a.findViewById(android.R.id.content);
        return root != null && root.findViewWithTag(TAG) != null;
    }
    /** (0.0.5c review) With a controller: the confirm button is «Entendí». */
    static void entender(Activity a) {
        ViewGroup root = a.findViewById(android.R.id.content);
        View v = root == null ? null : root.findViewWithTag(TAG);
        if (v instanceof Capa) ((Capa) v).entendi();
    }
    /** Back closes it without «Entendí» (it comes back at the next change). */
    static boolean cerrar(Activity a) {
        ViewGroup root = a.findViewById(android.R.id.content);
        View v = root == null ? null : root.findViewWithTag(TAG);
        if (v == null) return false;
        root.removeView(v);
        return true;
    }

    private static final class Capa extends FrameLayout {
        private final Activity a;
        private final float d;
        private final LinearLayout card, simple;
        private final View llevame;
        private final Paint spark = new Paint(Paint.ANTI_ALIAS_FLAG), frame = new Paint();
        private final float[] px = new float[46], py = new float[46], life = new float[46], vy = new float[46];
        private final java.util.Random random = new java.util.Random();
        private long last;
        private final boolean still;

        Capa(Activity a, String what) {
            super(a); this.a = a; d = a.getResources().getDisplayMetrics().density;
            setTag(TAG); setClickable(true); setWillNotDraw(false); setBackgroundColor(0xb0000000);
            still = ZaxDeviceSettings.get(a, "reduce_fx") != 0;
            frame.setStyle(Paint.Style.STROKE); frame.setStrokeWidth(2 * d); frame.setColor(Color.WHITE);
            for (int i = 0; i < life.length; i++) life[i] = -random.nextFloat();

            card = new LinearLayout(a); card.setOrientation(LinearLayout.VERTICAL);
            card.setBackgroundColor(0xf5000000);
            View band = new View(a); band.setBackgroundColor(Color.WHITE);
            card.addView(band, new LinearLayout.LayoutParams(-1, dp(5)));
            ScrollView scroll = new ScrollView(a); scroll.setVerticalScrollBarEnabled(false);
            LinearLayout body = new LinearLayout(a); body.setOrientation(LinearLayout.VERTICAL);
            body.setPadding(dp(22), dp(16), dp(22), dp(6));
            scroll.addView(body, new ScrollView.LayoutParams(-1, -2));
            card.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
            body.addView(text(L("Antes de jugar: FPS, calor y calidad", "Before you play: FPS, heat and quality"), 21, true, Color.WHITE));
            if (what != null && !what.isEmpty()) body.addView(text(what, 14, false, 0xffd2d2d2), top(4));
            String[][] points = {
                {"Más FPS: elige a cuántos quieres llegar en «Límite de FPS» (30, 60, 90, 120…).",
                 "More FPS: choose how many you want to reach in «FPS limit» (30, 60, 90, 120…)."},
                {"«Liberar FPS» deja pasar de los Hz de tu pantalla; «Ritmo de FPS» mantiene un paso estable aunque sea un poco menor.",
                 "«Free FPS» lets the game go past your screen's Hz; «FPS pace» keeps a steady step even if a little lower."},
                {"Más FPS y más calidad calientan el teléfono y gastan más batería. Tenlo en cuenta.",
                 "More FPS and more quality heat the phone and use more battery. Keep it in mind."},
                {"Para una imagen más nítida, sube «Resolución interna» poco a poco y mira cómo responde tu teléfono.",
                 "For a sharper picture, raise «Internal resolution» little by little and see how your phone responds."}};
            for (String[] p : points) body.addView(point(L(p[0], p[1])), top(10));
            simple = new LinearLayout(a); simple.setOrientation(LinearLayout.VERTICAL); simple.setVisibility(GONE);
            View rule = new View(a); rule.setBackgroundColor(0x80ffffff);
            simple.addView(rule, new LinearLayout.LayoutParams(-1, Math.max(1, dp(1))));
            LinearLayout zax = new LinearLayout(a); zax.setGravity(Gravity.TOP);
            TextView badge = text("Z", 18, true, Color.BLACK); badge.setGravity(Gravity.CENTER); badge.setBackgroundColor(Color.WHITE);
            zax.addView(badge, new LinearLayout.LayoutParams(dp(34), dp(34)));
            TextView plain = text(L("Más simple: los FPS son las imágenes por segundo; más es más fluido. Pero el teléfono trabaja más, se calienta y puede bajar solo su velocidad. Si notas calor o tirones, baja los FPS o la calidad un paso.",
                    "Simpler: FPS are the pictures per second; more is smoother. But the phone works harder, heats up and may slow itself down. If you feel heat or stutters, lower the FPS or the quality one step."), 14, false, 0xffe6e6e6);
            plain.setPadding(dp(12), 0, 0, 0);
            zax.addView(plain, new LinearLayout.LayoutParams(0, -2, 1));
            simple.addView(zax, top(12));
            body.addView(simple, top(14));

            LinearLayout buttons = new LinearLayout(a); buttons.setGravity(Gravity.CENTER_VERTICAL);
            buttons.setPadding(dp(22), dp(8), dp(22), dp(16));
            llevame = new ZaxBotonVivo(a, L("Llévame a «Límite de FPS»", "Take me to «FPS limit»"), null, false, this::llevar);
            llevame.setVisibility(GONE);
            buttons.addView(llevame, new LinearLayout.LayoutParams(-2, dp(48)));
            buttons.addView(new View(a), new LinearLayout.LayoutParams(0, 1, 1));
            buttons.addView(new ZaxBotonVivo(a, L("No entendí", "I didn't understand"), null, false, this::noEntendi), new LinearLayout.LayoutParams(dp(170), dp(48)));
            View gap = new View(a); buttons.addView(gap, new LinearLayout.LayoutParams(dp(10), 1));
            buttons.addView(new ZaxBotonVivo(a, L("Entendí", "Got it"), null, true, this::entendi), new LinearLayout.LayoutParams(dp(170), dp(48)));
            card.addView(buttons, new LinearLayout.LayoutParams(-1, -2));
            addView(card, new LayoutParams(-1, -1));
        }
        private int dp(float n) { return Math.round(n * d); }
        private LinearLayout.LayoutParams top(int m) { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2); p.topMargin = dp(m); return p; }
        private TextView text(String s, float size, boolean bold, int color) {
            TextView t = new TextView(a); t.setText(s); t.setTextSize(size); t.setTextColor(color);
            t.setTypeface(Typeface.DEFAULT, bold ? Typeface.BOLD : Typeface.NORMAL); return t;
        }
        private View point(String s) {
            LinearLayout row = new LinearLayout(a); row.setGravity(Gravity.TOP);
            View mark = new View(a); mark.setBackgroundColor(Color.WHITE);
            LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(dp(7), dp(7)); mp.topMargin = dp(8); mp.rightMargin = dp(12);
            row.addView(mark, mp);
            row.addView(text(s, 15, false, Color.WHITE), new LinearLayout.LayoutParams(0, -2, 1));
            return row;
        }
        private void entendi() {
            a.getSharedPreferences(PREFS, 0).edit().putBoolean(DONE, true).apply();
            ViewGroup p = (ViewGroup) getParent(); if (p != null) p.removeView(this);
        }
        private void noEntendi() {
            // (B: it stays; Zax says it more simply and offers the way)
            simple.setVisibility(VISIBLE); llevame.setVisibility(VISIBLE); requestLayout();
        }
        private void llevar() {
            ViewGroup p = (ViewGroup) getParent(); if (p != null) p.removeView(this);
            ZaxRadial r = ZaxRadial.live;
            if (r != null && r.isShown()) r.guideOpen("fps_limit");
        }
        @Override protected void onMeasure(int ws, int hs) {
            int w = MeasureSpec.getSize(ws), h = MeasureSpec.getSize(hs);
            setMeasuredDimension(w, h);
            int cw = Math.min(w - dp(24), dp(620)), ch = Math.min(h - dp(24), dp(simple.getVisibility() == VISIBLE ? 420 : 360));
            card.measure(MeasureSpec.makeMeasureSpec(cw, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(ch, MeasureSpec.EXACTLY));
        }
        @Override protected void onLayout(boolean c, int l, int t, int r, int b) {
            int cw = card.getMeasuredWidth(), ch = card.getMeasuredHeight(), x = (r - l - cw) / 2, y = (b - t - ch) / 2;
            card.layout(x, y, x + cw, y + ch);
        }
        @Override protected void dispatchDraw(Canvas c) {
            super.dispatchDraw(c);
            float l = card.getLeft(), t = card.getTop(), r = card.getRight(), b = card.getBottom();
            c.drawRect(l, t, r, b, frame);
            if (still) return;
            // sparks rising off the frame's edges
            long now = android.os.SystemClock.uptimeMillis(); float dt = last == 0 ? 0 : Math.min(.05f, (now - last) / 1000f); last = now;
            for (int i = 0; i < px.length; i++) {
                life[i] += dt * .55f;
                if (life[i] >= 1f || (life[i] >= 0 && px[i] == 0)) {
                    life[i] = 0; boolean side = random.nextBoolean();
                    px[i] = side ? (random.nextBoolean() ? l : r) : l + random.nextFloat() * (r - l);
                    py[i] = side ? t + random.nextFloat() * (b - t) : (random.nextBoolean() ? t : b);
                    vy[i] = -(10 + random.nextFloat() * 26) * d;
                }
                if (life[i] < 0) continue;
                py[i] += vy[i] * dt;
                spark.setColor(Color.argb(Math.round(255 * (1 - life[i])), 255, 255, 255));
                float s = (1.5f + 2.5f * (1 - life[i])) * d;
                c.drawRect(px[i] - s, py[i] - s, px[i] + s, py[i] + s, spark);
            }
            postInvalidateOnAnimation();
        }
    }
}
