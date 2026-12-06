package com.mh4u.projectzax;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.View;
import android.widget.FrameLayout;

/** (beta 0.1.0, APK 103, Zax: «en la alpha estaba la barra de monstruo... todos esos añadidos») The hunt's aids of the
 *  alpha over the game, drawn the alpha's way: each large monster's health as «the thread of life» (a thin lit line that
 *  drops at a hit and leaves the part lost glowing for a moment; the target camera's monster marked), and each hit's
 *  damage in figures weighed against the hunt's usual hit (red twice it or more, yellow the usual, white half or less),
 *  rising where the monster is. Always on, as Zax asked on 23-11: no switch. What it shows is what the engine reads of
 *  the game each frame (zax_motor/juego/caza.h); it takes no touches. */
public final class ZaxCaza extends View {
    private static native void nativeRead(float[] values);
    private static final int BARS = 4, HITS = 16, SIZE = 4 + 5 * BARS + 5 * HITS;
    private static final String TAG = "zax.game.hunt.aids";
    private static boolean missing;  // an engine without the reader (an older libmain): nothing drawn, asked once

    static void attach(ZaxJuego game) {
        FrameLayout host = game.findViewById(android.R.id.content);
        if (host.findViewWithTag(TAG) == null)
            // right over the game's picture, under the port's controls and menus
            host.addView(new ZaxCaza(game), Math.min(1, host.getChildCount()), new FrameLayout.LayoutParams(-1, -1));
    }

    private final float[] v = new float[SIZE];
    // (0.2.0-beta 133, Zax: «siguen los tirones»; measured on the POCO X5 Pro: the window over the game drawn again at every
    // vsync, 120 a second, by this view alone, with nothing to show in the town: 0.2 to 0.45 of a core for Android's
    // RenderThread and as much for the app's own thread, on the fast cores the game runs on) Drawn again only when what
    // the engine reads changes or something of its own still moves (a number rising, a lost part glowing), at most 60 a
    // second; otherwise the engine's values are looked at 15 times a second in a hunt and 4 in the town, without drawing.
    private final float[] seen = new float[SIZE];
    private boolean moving;
    private final Runnable look = new Runnable() {
        @Override public void run() {
            if (!isAttachedToWindow() || missing) return;
            try {
                nativeRead(seen);
            } catch (UnsatisfiedLinkError older) {
                missing = true;
                return;
            }
            if (!java.util.Arrays.equals(seen, v)) invalidate();
            else postDelayed(this, v[0] != 0 ? 66 : 250);
        }
    };
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float dp;
    // the bars' memory, by the monster's slot: the health shown before the last drop and when it dropped
    private final int[] slot = new int[BARS];
    private final float[] before = new float[BARS], last = new float[BARS];
    private final long[] dropAt = new long[BARS];
    // the numbers in the air
    private final int[] amount = new int[HITS];
    private final float[] hx = new float[HITS], hy = new float[HITS];
    private final long[] bornAt = new long[HITS];
    private final int[] tone = new int[HITS];
    private int nextNumber, lastSeries = -1;
    private float usual;  // the hunt's usual hit (a running mean)

    private ZaxCaza(ZaxJuego game) {
        super(game);
        setTag(TAG);
        setClickable(false);
        setFocusable(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        dp = getResources().getDisplayMetrics().density;
        ink.setTypeface(Typeface.create("serif", Typeface.BOLD_ITALIC));
        java.util.Arrays.fill(slot, -1);
    }

    @Override protected void onDraw(Canvas c) {
        if (missing) return;
        try {
            nativeRead(v);
        } catch (UnsatisfiedLinkError older) {
            missing = true;
            return;
        }
        long now = SystemClock.uptimeMillis();
        moving = false;
        if (v[0] != 0) {
            bars(c, now);
            numbers(c, now);
        } else {
            java.util.Arrays.fill(slot, -1);
            lastSeries = -1;
            usual = 0;
            java.util.Arrays.fill(bornAt, 0);
        }
        removeCallbacks(look);
        if (moving) postInvalidateDelayed(16);
        else postDelayed(look, v[0] != 0 ? 66 : 250);
    }

    @Override protected void onDetachedFromWindow() {
        removeCallbacks(look);
        super.onDetachedFromWindow();
    }

    private void bars(Canvas c, long now) {
        int n = Math.min(BARS, (int) v[1]);
        float w = getWidth() * 0.22f, right = getWidth() - 20 * dp, y = 64 * dp;
        for (int i = 0; i < n; i++) {
            int o = 4 + 5 * i;
            float whole = Math.max(1, v[o + 2]), life = Math.max(0, Math.min(1, v[o + 1] / whole));
            int s = (int) v[o + 4];
            int k = place(s, life);
            if (life < last[k] - 1e-4f) {  // a drop: the part lost stays lit from where the last glow was
                if (now - dropAt[k] > 900) before[k] = last[k];
                dropAt[k] = now;
            }
            last[k] = life;
            float left = right - w, age = (now - dropAt[k]) / 900f;
            ink.setStyle(Paint.Style.FILL);
            ink.setColor(0x66000000);
            c.drawRect(left - dp, y - dp, right + dp, y + 3 * dp, ink);
            ink.setColor(0x33ffffff);
            c.drawRect(left, y, right, y + 2 * dp, ink);
            if (age < 1 && before[k] > life) {  // the part just lost, fading
                moving = true;
                ink.setColor(((int) (255 * (1 - age)) << 24) | 0xffb347);
                c.drawRect(left + w * life, y - dp * 0.5f, left + w * before[k], y + 2.5f * dp, ink);
            }
            boolean target = v[o + 3] != 0;
            ink.setColor(life > 0.3f ? 0xfff2efe6 : 0xffff6a4d);
            ink.setShadowLayer(4 * dp, 0, 0, life > 0.3f ? 0x99ffe9b0 : 0x99ff4d2e);
            c.drawRect(left, y, left + w * life, y + 2 * dp, ink);
            ink.clearShadowLayer();
            if (target) {  // the target camera's: a small diamond at the line's start
                ink.setColor(0xffff8a1f);
                c.save();
                c.rotate(45, left - 9 * dp, y + dp);
                c.drawRect(left - 12 * dp, y - 2 * dp, left - 6 * dp, y + 4 * dp, ink);
                c.restore();
            }
            y += 16 * dp;
        }
        for (int k = 0; k < BARS; k++) {  // a slot no longer shown is forgotten
            boolean shown = false;
            for (int i = 0; i < n; i++) shown |= (int) v[4 + 5 * i + 4] == slot[k];
            if (!shown) slot[k] = -1;
        }
    }

    private int place(int s, float life) {
        for (int k = 0; k < BARS; k++) if (slot[k] == s) return k;
        for (int k = 0; k < BARS; k++) if (slot[k] < 0) {
            slot[k] = s; before[k] = last[k] = life; dropAt[k] = 0;
            return k;
        }
        return 0;
    }

    private void numbers(Canvas c, long now) {
        int base = 4 + 5 * BARS, newest = lastSeries;
        for (int i = 0; i < HITS; i++) {
            int o = base + 5 * i, series = (int) v[o];
            if (series == 0) continue;
            if (lastSeries >= 0 && series > lastSeries && v[o + 1] > 0 && v[o + 4] != 0) {
                int k = nextNumber++ % HITS;
                amount[k] = (int) v[o + 1];
                hx[k] = v[o + 2];
                hy[k] = v[o + 3];
                bornAt[k] = now;
                float a = amount[k];
                tone[k] = usual <= 0 ? 0xffffe27a : a >= 2 * usual ? 0xffff5a3c : a <= usual / 2 ? 0xffffffff : 0xffffe27a;
                usual = usual <= 0 ? a : usual * 0.9f + a * 0.1f;
            }
            newest = Math.max(newest, series);
        }
        lastSeries = Math.max(newest, 0);  // (the hits already there when the quest's view began are not told again)
        ink.setStyle(Paint.Style.FILL);
        for (int k = 0; k < HITS; k++) {
            if (bornAt[k] == 0) continue;
            float t = (now - bornAt[k]) / 1100f;
            if (t >= 1) { bornAt[k] = 0; continue; }
            moving = true;
            float pop = t < 0.12f ? 0.6f + t / 0.12f * 0.6f : 1.2f - Math.min(1, (t - 0.12f) / 0.2f) * 0.2f;
            int alpha = (int) (255 * (t < 0.7f ? 1 : 1 - (t - 0.7f) / 0.3f));
            ink.setTextSize(22 * dp * pop);
            ink.setTextAlign(Paint.Align.CENTER);
            float x = hx[k] * getWidth(), y = hy[k] * getHeight() - 60 * dp * t - 30 * dp;
            String text = Integer.toString(amount[k]);
            ink.setColor((alpha << 24));
            ink.setStyle(Paint.Style.STROKE);
            ink.setStrokeWidth(3 * dp);
            c.drawText(text, x, y, ink);
            ink.setStyle(Paint.Style.FILL);
            ink.setColor((alpha << 24) | (tone[k] & 0xffffff));
            c.drawText(text, x, y, ink);
        }
    }
}
