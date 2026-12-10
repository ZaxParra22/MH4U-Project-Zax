// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.app.ActivityManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.graphics.Matrix;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * (0.0.5c, Zax: «ceniza blanca en el caso de buscar servidores… al conectarte igual», docs/propuestas/
 * red-propuesta-C-ceniza-blanca.png) The network's search and connection, drawn over the online panel while they last:
 * white ash rising (a few with a violet touch), rings going out from a turning hexagon, a sweep, motes drawn into the
 * middle, and each server found coming in with a burst, tied to the middle with its ping. Only while it shows: it stops
 * drawing when hidden, draws at 30 frames a second at most, and with fewer motes on a phone of little memory.
 */
final class ZaxCeniza extends View {
    static final int VIOLET = 0xffd9ccff;
    /** A server found: its name and its ping (-1 none yet). */
    static final class Server {
        final String name; final int ping;
        Server(String name, int ping) { this.name = name; this.ping = ping; }
    }

    private final float d;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG),
            dash = new Paint(Paint.ANTI_ALIAS_FLAG), sweep = new Paint(Paint.ANTI_ALIAS_FLAG),
            title = new Paint(Paint.ANTI_ALIAS_FLAG), small = new Paint(Paint.ANTI_ALIAS_FLAG), glowPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final Bitmap glowWhite, glowViolet;
    private final float[] px, py, ps, pv, pph, pk;
    private final int count;
    private final long start = System.currentTimeMillis();
    private final List<Server> servers = new ArrayList<>();
    private final List<Long> seenAt = new ArrayList<>();
    private String heading = "", sub = "";
    private float progress = -1;  // (0..1, or -1: none)
    private Runnable onCancel;
    private final RectF cancel = new RectF();
    private final Path hex = new Path();
    private final Matrix matrix = new Matrix();
    private final Rect src = new Rect();
    private final RectF dst = new RectF();

    ZaxCeniza(Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        // (light by default: the motes of a phone of little memory are half)
        ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        if (am != null) am.getMemoryInfo(mi);
        boolean light = am == null || am.isLowRamDevice() || mi.totalMem < 4L * 1024 * 1024 * 1024;
        count = light ? 45 : 90;
        Random r = new Random(0x5A4C);
        px = new float[count]; py = new float[count]; ps = new float[count]; pv = new float[count]; pph = new float[count]; pk = new float[count];
        for (int i = 0; i < count; i++) {
            px[i] = r.nextFloat(); py[i] = r.nextFloat(); ps[i] = .7f + r.nextFloat() * 2f; pv[i] = .4f + r.nextFloat();
            pph[i] = r.nextFloat() * 6.28f; pk[i] = r.nextFloat();
        }
        glowWhite = glow(0xffffffff);
        glowViolet = glow(VIOLET);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        dash.setStyle(Paint.Style.STROKE);
        dash.setStrokeWidth(d);
        dash.setColor(0x40ffffff);
        dash.setPathEffect(new DashPathEffect(new float[]{3 * d, 6 * d}, 0));
        title.setColor(0xffffffff);
        title.setTextAlign(Paint.Align.CENTER);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextSize(20 * d);
        title.setShadowLayer(3 * d, 0, d, 0xdd000000);
        small.setColor(0xffd6dde3);
        small.setTextAlign(Paint.Align.CENTER);
        small.setTextSize(11 * d);
        small.setShadowLayer(2 * d, 0, d, 0xdd000000);
        setClickable(true);
    }

    private static Bitmap glow(int color) {
        Bitmap b = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new RadialGradient(32, 32, 32, new int[]{color, color & 0x66ffffff, color & 0x00ffffff}, new float[]{0, .35f, 1}, Shader.TileMode.CLAMP));
        new Canvas(b).drawCircle(32, 32, 32, p);
        return b;
    }

    /** What it says, the servers found so far and the bar (-1: none); `cancel` runs on «Cancelar». */
    void set(String heading, String sub, List<Server> found, float progress, Runnable cancel) {
        this.heading = ZaxLang.t(heading);
        this.sub = sub;
        this.progress = progress;
        this.onCancel = cancel;
        long now = System.currentTimeMillis();
        for (int i = 0; i < found.size(); i++) {
            Server s = found.get(i);
            boolean known = false;
            for (Server o : servers) if (o.name.equals(s.name)) { known = true; break; }
            if (!known) { servers.add(s); seenAt.add(now); }
        }
        for (int i = 0; i < servers.size(); i++) {  // (their pings as they are now)
            for (Server s : found) if (s.name.equals(servers.get(i).name)) { servers.set(i, s); break; }
        }
    }

    private void glowAt(Canvas c, Bitmap b, float x, float y, float r, float a) {
        if (a <= 0.01f) return;
        glowPaint.setAlpha(Math.min(255, (int) (a * 255)));
        src.set(0, 0, 64, 64);
        dst.set(x - r, y - r, x + r, y + r);
        c.drawBitmap(b, src, dst, glowPaint);
    }

    private final Paint shade = new Paint();

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {  // (the gradients made once for the size)
        shade.setShader(new RadialGradient(w / 2f, h * .38f, Math.max(1, Math.max(w, h) * .55f), 0xa0000000, 0x30000000, Shader.TileMode.CLAMP));
        sweep.setShader(new SweepGradient(w / 2f, h * .36f, new int[]{0x00ffffff, 0x00ffffff, 0x48ffffff, 0x00ffffff}, new float[]{0, .86f, .99f, 1}));
    }

    @Override protected void onDraw(Canvas c) {
        if (getVisibility() != VISIBLE) return;
        float t = (System.currentTimeMillis() - start) / 1000f;
        int w = getWidth(), h = getHeight();
        // a soft dark in the middle, the game still seen at the edges
        c.drawRect(0, 0, w, h, shade);
        // the ash: rising, swaying, with a short trail
        for (int i = 0; i < count; i++) {
            float y = ((py[i] * (h + 20) - t * 45 * d * pv[i]) % (h + 20) + (h + 20)) % (h + 20) - 10;
            float sway = (float) Math.sin(t * 1.3f * pv[i] + pph[i]);
            float x = ((px[i] * w + sway * 20 * d + t * 6 * d) % w + w) % w;
            float a = .3f + .6f * pk[i], r = ps[i] * d;
            boolean violet = pk[i] > .8f;
            line.setStrokeWidth(r * .9f);
            line.setColor(((int) (a * 128) << 24) | ((violet ? VIOLET : 0xffffffff) & 0xffffff));
            c.drawLine(x, y, x - (float) Math.cos(t * 1.3f * pv[i] + pph[i]) * 4 * d, y + 14 * d * pv[i], line);
            glowAt(c, violet ? glowViolet : glowWhite, x, y, r * 4, a * .45f);
            fill.setColor(((int) (a * 255) << 24) | 0xffffff);
            c.drawCircle(x, y, r * .8f, fill);
        }
        float cx = w / 2f, cy = h * .36f, R = Math.min(w * .22f, h * .30f);
        // rings going out, the dashed orbits, the sweep
        line.setStrokeWidth(1.5f * d);
        for (int i = 0; i < 3; i++) {
            float rr = ((t * 45 * d + i * R * .5f) % (R * 1.4f)) + 20 * d;
            line.setColor(((int) (128 * Math.max(0, 1 - rr / (R * 1.5f))) << 24) | 0xffffff);
            c.drawCircle(cx, cy, rr, line);
        }
        for (float k : new float[]{.45f, .75f, 1.1f}) c.drawCircle(cx, cy, R * k, dash);
        matrix.setRotate((float) Math.toDegrees(t * 1.8f), cx, cy);
        if (sweep.getShader() != null) sweep.getShader().setLocalMatrix(matrix);
        c.drawCircle(cx, cy, R * 1.1f, sweep);
        // motes drawn into the middle
        for (int i = 0; i < 40; i++) {
            float ph = (t * .5f + i / 40f) % 1f;
            double ang = i * 2.39996 + Math.floor(t * .5f + i / 40f) * 1.3;
            float rr = R * 1.15f * (1 - ph);
            glowAt(c, glowWhite, cx + (float) Math.cos(ang) * rr, cy + (float) Math.sin(ang) * rr * .85f, (3 + 3 * ph) * d * 2, .5f * ph);
        }
        // the servers found, each with its burst
        long now = System.currentTimeMillis();
        for (int i = 0; i < servers.size(); i++) {
            Server s = servers.get(i);
            double ang = -2.5 + i * 1.33;
            float x = cx + (float) Math.cos(ang) * R * 1.55f, y = cy + (float) Math.sin(ang) * R * .78f;
            float age = (now - seenAt.get(i)) / 1000f, e = Math.min(1, age / .4f);
            line.setStrokeWidth(d);
            line.setColor(((int) (90 * e) << 24) | 0xffffff);
            c.drawLine(cx, cy, x, y, line);
            float burst = Math.max(0, 1 - age / .8f);
            for (int j = 0; j < 10 && burst > 0; j++) {
                double aj = j * .628;
                float rr = burst * (1 - burst) * 60 * d;
                glowAt(c, glowWhite, x + (float) Math.cos(aj) * rr, y + (float) Math.sin(aj) * rr, 8 * d, burst * .8f);
            }
            glowAt(c, glowWhite, x, y, 14 * d, .8f * e);
            fill.setColor(((int) (255 * e) << 24) | 0xffffff);
            c.drawCircle(x, y, 5 * d, fill);
            small.setColor(((int) (255 * e) << 24) | 0xffffff);
            c.drawText(s.name, x, y - 10 * d, small);
            if (s.ping >= 0) { small.setColor(((int) (210 * e) << 24) | 0xd6dde3); c.drawText(s.ping + " ms", x, y + 18 * d, small); }
        }
        // the hexagon in the middle
        glowAt(c, glowWhite, cx, cy, (60 + 6 * (float) Math.sin(t * 3)) * d, .45f);
        glowAt(c, glowWhite, cx, cy, 16 * d, .95f);
        hex.reset();
        for (int i = 0; i < 6; i++) {
            double a2 = t * .7f + i * Math.PI / 3;
            float hx = cx + (float) Math.cos(a2) * 28 * d, hy = cy + (float) Math.sin(a2) * 28 * d;
            if (i == 0) hex.moveTo(hx, hy); else hex.lineTo(hx, hy);
        }
        hex.close();
        line.setStrokeWidth(2 * d);
        line.setColor(0xe6d9ccff);
        c.drawPath(hex, line);
        // its words, the bar, «Cancelar»
        float ty = cy + R * 1.25f + 22 * d;
        c.drawText(heading, cx, ty, title);
        small.setColor(0xffd6dde3);
        if (!sub.isEmpty()) c.drawText(sub, cx, ty + 18 * d, small);
        if (progress >= 0) {
            float bw = 300 * d, bx = cx - bw / 2, by = ty + 28 * d;
            fill.setColor(0x2effffff);
            c.drawRect(bx, by, bx + bw, by + 4 * d, fill);
            fill.setColor(0xffffffff);
            c.drawRect(bx, by, bx + bw * Math.min(1, progress), by + 4 * d, fill);
        }
        if (onCancel != null) {
            String label = ZaxLang.t("Cancelar");
            float tw = small.measureText(label) + 52 * d, bh = 30 * d;
            cancel.set(cx - tw / 2, h - bh - 14 * d, cx + tw / 2, h - 14 * d);
            fill.setColor(0xb3000000);
            c.drawRect(cancel, fill);
            line.setStrokeWidth(d);
            line.setColor(0x88ffffff);
            c.drawRect(cancel, line);
            float size = small.getTextSize();
            small.setTextSize(13 * d);
            small.setColor(0xffffffff);
            c.drawText(label, cx, cancel.centerY() + 4.5f * d, small);
            small.setTextSize(size);
        }
        postInvalidateDelayed(33);  // (30 frames a second at most, and only while shown)
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (e.getAction() == MotionEvent.ACTION_UP && onCancel != null && cancel.contains(e.getX(), e.getY())) onCancel.run();
        return true;  // (the panel under it waits)
    }
}
