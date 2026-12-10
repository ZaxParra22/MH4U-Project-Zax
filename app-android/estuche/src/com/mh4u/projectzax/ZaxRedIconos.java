// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

/** (135) The network's own icons, drawn as lines on a 24 × 24 grid (the proposal's drawings, approved on 1-12-2026):
 *  white on the dark menu, green inside a room, and the Wi-Fi with a red stroke across when the network is off. */
final class ZaxRedIconos {
    private ZaxRedIconos() {}

    static final int BLANCO = 0xffffffff, VERDE = 0xff4ade80, GRIS = 0xff9a9a9a, ROJO = 0xffff5a5a, AMARILLO = 0xfffacc15;

    /** The icon `kind` ("wifi", "hub", "sala", "casa", "rayo", "mas", "personas", "chat", "refrescar", "candado"), `size`
     *  pixels a side, in `color`; `tachado`: a red stroke across (the network off). */
    static Drawable icono(String kind, int color, int size, boolean tachado) {
        return new Icono(kind, color, size, tachado);
    }

    private static final class Icono extends Drawable {
        private final String kind;
        private final int color, size;
        private final boolean tachado;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final RectF r = new RectF();

        Icono(String kind, int color, int size, boolean tachado) {
            this.kind = kind; this.color = color; this.size = size; this.tachado = tachado;
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
        }
        @Override public int getIntrinsicWidth() { return size; }
        @Override public int getIntrinsicHeight() { return size; }
        @Override public void setAlpha(int a) { p.setAlpha(a); }
        @Override public void setColorFilter(ColorFilter f) { p.setColorFilter(f); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }

        private void arc(Canvas c, float cx, float cy, float rad, float start, float sweep) {
            r.set(cx - rad, cy - rad, cx + rad, cy + rad);
            c.drawArc(r, start, sweep, false, p);
        }
        private void circle(Canvas c, float cx, float cy, float rad) { c.drawCircle(cx, cy, rad, p); }
        private void line(Canvas c, float x1, float y1, float x2, float y2) { c.drawLine(x1, y1, x2, y2, p); }

        @Override public void draw(Canvas c) {
            android.graphics.Rect b = getBounds();
            c.save();
            c.translate(b.left, b.top);
            float k = Math.min(b.width(), b.height()) / 24f;
            c.scale(k, k);
            p.setColor(color);
            p.setStrokeWidth(2f);
            p.setStyle(Paint.Style.STROKE);
            switch (kind) {
                case "wifi":
                    arc(c, 12, 20, 15, 225, 90); arc(c, 12, 20, 10, 225, 90); arc(c, 12, 20, 5, 225, 90);
                    p.setStyle(Paint.Style.FILL); circle(c, 12, 19.5f, 1.4f);
                    break;
                case "hub":
                    circle(c, 12, 12, 3); circle(c, 4, 6, 2); circle(c, 20, 6, 2); circle(c, 4, 18, 2); circle(c, 20, 18, 2);
                    line(c, 6, 7, 9.5f, 10); line(c, 18, 7, 14.5f, 10); line(c, 6, 17, 9.5f, 14); line(c, 18, 17, 14.5f, 14);
                    break;
                case "sala":
                    r.set(3, 4, 21, 18); c.drawRoundRect(r, 2, 2, p); line(c, 8, 21, 16, 21); line(c, 12, 18, 12, 21);
                    circle(c, 9, 10, 2); circle(c, 15, 10, 2);
                    break;
                case "casa":
                    path.reset(); path.moveTo(3, 11); path.lineTo(12, 4); path.lineTo(21, 11); c.drawPath(path, p);
                    path.reset(); path.moveTo(5, 10); path.lineTo(5, 20); path.lineTo(19, 20); path.lineTo(19, 10); c.drawPath(path, p);
                    break;
                case "rayo":
                    path.reset(); path.moveTo(13, 2); path.lineTo(4, 14); path.lineTo(11, 14); path.lineTo(10, 22);
                    path.lineTo(19, 10); path.lineTo(12, 10); path.close(); c.drawPath(path, p);
                    break;
                case "mas":
                    line(c, 12, 5, 12, 19); line(c, 5, 12, 19, 12);
                    break;
                case "personas":
                    circle(c, 9, 8, 3); path.reset(); path.moveTo(3, 20); path.cubicTo(3, 17, 6, 15, 9, 15); path.cubicTo(12, 15, 15, 17, 15, 20);
                    c.drawPath(path, p); circle(c, 17, 9, 2.5f);
                    path.reset(); path.moveTo(16, 15); path.cubicTo(19, 15, 21, 17, 21, 19); c.drawPath(path, p);
                    break;
                case "chat":
                    path.reset(); path.moveTo(4, 5); path.lineTo(20, 5); path.lineTo(20, 16); path.lineTo(9, 16); path.lineTo(4, 20);
                    path.close(); c.drawPath(path, p); line(c, 8, 9, 16, 9); line(c, 8, 12, 13, 12);
                    break;
                case "refrescar":
                    arc(c, 12, 12, 7, 300, 300);
                    path.reset(); path.moveTo(15.5f, 3.5f); path.lineTo(16, 6.5f); path.lineTo(13, 7.2f); c.drawPath(path, p);
                    break;
                case "campana":  // (137: Bandeja)
                    path.reset(); path.moveTo(6, 16); path.lineTo(6, 11); path.cubicTo(6, 7, 9, 5, 12, 5); path.cubicTo(15, 5, 18, 7, 18, 11);
                    path.lineTo(18, 16); path.lineTo(20, 18); path.lineTo(4, 18); path.close(); c.drawPath(path, p);
                    arc(c, 12, 19.5f, 2, 0, 180);
                    break;
                case "amigo_mas":  // (137: Añadir amigo)
                    c.drawCircle(9, 8, 3.2f, p); arc(c, 9, 20, 6, 180, 180); line(c, 18, 8, 18, 14); line(c, 15, 11, 21, 11);
                    break;
                case "candado":
                    r.set(5, 11, 19, 21); c.drawRoundRect(r, 2, 2, p); arc(c, 12, 11, 4, 180, 180); line(c, 8, 11, 8, 9); line(c, 16, 11, 16, 9);
                    break;
                default:
            }
            if (tachado) {
                p.setStyle(Paint.Style.STROKE);
                p.setColor(ROJO);
                p.setStrokeWidth(2.2f);
                line(c, 3, 21, 21, 3);
            }
            c.restore();
        }
    }

    /** Four bars and the milliseconds: green to 120 ms, yellow to 250, red beyond; grey and «—» for no answer. */
    static Drawable barras(int ms, int height) {
        return new Drawable() {
            final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override public int getIntrinsicWidth() { return Math.round(height * 1.1f); }
            @Override public int getIntrinsicHeight() { return height; }
            @Override public void setAlpha(int a) {}
            @Override public void setColorFilter(ColorFilter f) {}
            @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
            @Override public void draw(Canvas c) {
                android.graphics.Rect b = getBounds();
                int on = ms < 0 ? 0 : ms <= 60 ? 4 : ms <= 120 ? 3 : ms <= 250 ? 2 : 1;
                int tint = ms < 0 ? GRIS : ms <= 120 ? VERDE : ms <= 250 ? AMARILLO : ROJO;
                float w = b.width() / 4f;
                for (int i = 0; i < 4; i++) {
                    float h = b.height() * (0.35f + 0.65f * (i + 1) / 4f);
                    p.setColor(i < on ? tint : 0xff555555);
                    c.drawRoundRect(b.left + i * w + w * .15f, b.bottom - h, b.left + (i + 1) * w - w * .15f, b.bottom, w * .2f, w * .2f, p);
                }
            }
        };
    }
}
