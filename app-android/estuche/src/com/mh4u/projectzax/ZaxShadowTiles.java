// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import java.util.function.IntPredicate;

/**
 * (0.4.65, Zax approved docs/propuestas/2026-11-27-sombras-y-carga.png: «así que sea el apartado de sombras») The shadows'
 * edges as the proposal draws them: a tile for each, its own icon, its name and two lines under it, the chosen one white,
 * a «NUEVO» mark on the new ones. As many tiles in a row as fit (five on a wide editor, three and two on a narrow one).
 * A tap chooses; the page is drawn again by its owner.
 */
final class ZaxShadowTiles extends View {
    static final int GAME = 0, SOFT = 1, VERY_SOFT = 2, DETAILED = 3, PROCEDURAL = 4;
    private final String[] names, lines;
    private final boolean[] fresh;
    private final String badge;
    private final int selected;
    private final IntPredicate choose;
    private final int ink, paper, card, line, dim, orange = 0xffff8a1f;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint title = new TextPaint(Paint.ANTI_ALIAS_FLAG), small = new TextPaint(Paint.ANTI_ALIAS_FLAG),
            mark = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final float density;
    private int columns = 5, pressed = -1;

    ZaxShadowTiles(Context c, String[] names, String[] lines, boolean[] fresh, String badge, int selected, int ink, int paper,
                   int card, int line, int dim, IntPredicate choose) {
        super(c);
        this.names = names; this.lines = lines; this.fresh = fresh; this.badge = badge; this.selected = selected;
        this.ink = ink; this.paper = paper; this.card = card; this.line = line; this.dim = dim; this.choose = choose;
        density = getResources().getDisplayMetrics().density;
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextSize(sp(13.5f));
        small.setTextSize(sp(11));
        mark.setTypeface(Typeface.DEFAULT_BOLD);
        mark.setTextSize(sp(9.5f));
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(dp(1));
        setFocusable(true);
        setClickable(true);
        StringBuilder spoken = new StringBuilder();
        for (int i = 0; i < names.length; i++) spoken.append(names[i]).append(i == selected ? " (elegido)" : "").append(". ");
        setContentDescription(spoken.toString());
    }

    private float dp(float v) { return v * density; }
    private float sp(float v) { return v * getResources().getDisplayMetrics().scaledDensity; }

    private int tileHeight() { return Math.round(dp(118)); }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        if (MeasureSpec.getMode(widthSpec) == MeasureSpec.UNSPECIFIED) width = Math.round(dp(420));
        float gap = dp(8);
        // five across when each keeps 76 dp, else three (and the rest under them)
        columns = (width - 4 * gap) / 5f >= dp(76) ? 5 : 3;
        int rows = (names.length + columns - 1) / columns;
        int height = Math.round(rows * tileHeight() + (rows - 1) * gap + dp(8));
        setMeasuredDimension(width, height);
    }

    private void tile(int i, RectF out) {
        float gap = dp(8), w = (getWidth() - (columns - 1) * gap) / columns;
        int col = i % columns, row = i / columns;
        float top = dp(6) + row * (tileHeight() + gap);
        out.set(col * (w + gap), top, col * (w + gap) + w, top + tileHeight());
    }

    @Override protected void onDraw(Canvas c) {
        for (int i = 0; i < names.length; i++) {
            tile(i, box);
            boolean on = i == selected;
            fill.setShader(null);
            fill.setColor(on ? ink : (i == pressed ? blend(card, ink, .12f) : card));
            c.drawRoundRect(box, dp(12), dp(12), fill);
            if (!on) {
                stroke.setColor(line);
                c.drawRoundRect(box, dp(12), dp(12), stroke);
            }
            int fg = on ? paper : ink;
            icon(c, i, box.centerX(), box.top + dp(30), dp(19), on ? paper : blend(ink, dim, .25f));
            title.setColor(fg);
            float tw = title.measureText(names[i]);
            if (tw > box.width() - dp(8)) {
                title.setTextSize(sp(12));
                tw = title.measureText(names[i]);
            }
            c.drawText(names[i], box.centerX() - tw / 2, box.top + dp(68), title);
            title.setTextSize(sp(13.5f));
            small.setColor(on ? blend(paper, ink, .35f) : dim);
            StaticLayout text = StaticLayout.Builder.obtain(lines[i], 0, lines[i].length(), small,
                    Math.max(1, Math.round(box.width() - dp(8)))).setAlignment(Layout.Alignment.ALIGN_CENTER)
                    .setIncludePad(false).setMaxLines(3).build();
            c.save();
            c.translate(box.left + dp(4), box.top + dp(74));
            text.draw(c);
            c.restore();
            if (fresh[i]) {
                float mw = mark.measureText(badge) + dp(10), mh = dp(15);
                RectF pill = new RectF(box.right - mw - dp(3), box.top + dp(3), box.right - dp(3), box.top + dp(3) + mh);
                fill.setColor(orange);
                c.drawRoundRect(pill, dp(6), dp(6), fill);
                mark.setColor(0xff111111);
                c.drawText(badge, pill.left + dp(5), pill.bottom - dp(4), mark);
            }
        }
    }

    /** The edges' own icons: the console's texels as steps, a soft and a softer disc, the hunter, the disc of taps. */
    private void icon(Canvas c, int kind, float x, float y, float r, int color) {
        fill.setShader(null);
        fill.setColor(color);
        switch (kind) {
            case GAME: {
                float w = r * 0.42f, base = y + r * 0.86f;
                for (int k = 0; k < 4; k++) {
                    float h = r * (0.55f + 0.38f * k);
                    c.drawRect(x - 2 * w + k * w, base - h, x - 2 * w + (k + 1) * w - dp(1), base, fill);
                }
                break;
            }
            case SOFT:
            case VERY_SOFT: {
                float edge = kind == SOFT ? 0.55f : 0.2f;
                fill.setShader(new RadialGradient(x, y, r, new int[]{color, color, color & 0x00ffffff},
                        new float[]{0f, edge, 1f}, Shader.TileMode.CLAMP));
                c.drawCircle(x, y, r, fill);
                fill.setShader(null);
                break;
            }
            case DETAILED: {
                float s = r / 22f;
                c.drawCircle(x - 2 * s, y - 13 * s, 5 * s, fill);
                Path body = new Path();
                body.moveTo(x - 9 * s, y - 6 * s);
                body.lineTo(x + 5 * s, y - 6 * s);
                body.lineTo(x + 7 * s, y + 6 * s);
                body.lineTo(x + 3 * s, y + 6 * s);
                body.lineTo(x + 2 * s, y + 18 * s);
                body.lineTo(x - 2 * s, y + 18 * s);
                body.lineTo(x - 3 * s, y + 8 * s);
                body.lineTo(x - 4 * s, y + 18 * s);
                body.lineTo(x - 8 * s, y + 18 * s);
                body.lineTo(x - 9 * s, y + 6 * s);
                body.lineTo(x - 13 * s, y + 6 * s);
                body.close();
                c.drawPath(body, fill);
                Path blade = new Path();
                blade.moveTo(x + 5 * s, y - 7 * s);
                blade.lineTo(x + 15 * s, y + 13 * s);
                blade.lineTo(x + 12 * s, y + 14 * s);
                blade.lineTo(x + 2 * s, y - 5 * s);
                blade.close();
                c.drawPath(blade, fill);
                break;
            }
            default: {
                for (int k = 0; k < 8; k++) {
                    double rr = r * 0.9 * Math.sqrt((k + 0.5) / 8.0), a = k * 2.39996323;
                    c.drawCircle(x + (float) (rr * Math.cos(a)), y + (float) (rr * Math.sin(a)), r * (0.13f - 0.008f * k), fill);
                }
            }
        }
    }

    private static int blend(int a, int b, float t) {
        int ar = a >> 16 & 255, ag = a >> 8 & 255, ab = a & 255, br = b >> 16 & 255, bg = b >> 8 & 255, bb = b & 255;
        return 0xff000000 | Math.round(ar + (br - ar) * t) << 16 | Math.round(ag + (bg - ag) * t) << 8 | Math.round(ab + (bb - ab) * t);
    }

    private int at(float x, float y) {
        for (int i = 0; i < names.length; i++) {
            tile(i, box);
            if (box.contains(x, y)) return i;
        }
        return -1;
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        int i = at(e.getX(), e.getY());
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                pressed = i;
                invalidate();
                return true;
            case MotionEvent.ACTION_MOVE:
                if (pressed != i) { pressed = -1; invalidate(); }
                return true;
            case MotionEvent.ACTION_UP:
                boolean tap = pressed >= 0 && pressed == i;
                pressed = -1;
                invalidate();
                if (tap && i != selected) {
                    performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                    choose.test(i);
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                pressed = -1;
                invalidate();
                return true;
        }
        return super.onTouchEvent(e);
    }
}
