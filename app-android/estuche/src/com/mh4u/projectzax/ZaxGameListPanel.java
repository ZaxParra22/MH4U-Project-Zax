// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import java.util.ArrayList;
import java.util.List;

/**
 * (0.4.59, Zax approved docs/encargos/capas-y-rueda: «que sea de este panel y no el negro con solo iconos… sin bordes
 * negros») Two lists side by side in the game's own pieces (ZaxGameSheets: the forge list's frame, its header bar and its
 * row bars; ZaxGameArt: the game's letters), over the game: a title strip above with what to do on its right, each list
 * with its header and its rows (a picture of the game, a name, a line under it, a value on the right), the row chosen lit
 * gold, and the words of a key bar under the right list. Laid out on the game's screen (400 by 240) scaled to the view;
 * until the game has given its pieces the same is drawn plain. A touch on a row chooses it; dragging a list scrolls it.
 */
final class ZaxGameListPanel extends View {
    static final class Row {
        Bitmap icon;
        String title = "", sub = "", right = "";
        int ink = 0xfff0f0f0;
        boolean dim, mark;
    }
    interface Listener {
        void row(int list, int index);
        void key(int which);
    }

    private static final float H = 240, SIDE_W = 208;
    private float W = 400;
    private static final float TOP = 20, ROW_Y = 42, PITCH = 25, ROW_H = 24, KEYS_Y = 219;
    private static final float[] LEFT_X = {6, 202}, WIDE = {192, 192};
    private static final int TITLE_INK = 0xfff0f0f0, HINT_INK = 0xffffd678, SUB_INK = 0xffc8bea8, RIGHT_INK = 0xffe6e6e6,
                             HEAD_INK = 0xff2c2418, OFF_INK = 0xff787878, MARK_INK = 0xff6fc773;

    String title = "", hint = "";
    final String[] header = {"", ""};
    @SuppressWarnings("unchecked")
    final List<Row>[] rows = new List[]{new ArrayList<Row>(), new ArrayList<Row>()};
    final int[] lit = {-1, -1};
    private final int[] top = {0, 0};
    String[] keys = new String[0];
    boolean[] keyOn = new boolean[0];
    String note = "";
    Listener listener;
    /** (0.4.59, Zax: «quiero ver al cazador… también con la otra ruta mediante el botón») One column, as the Smithy's
     *  looks: the first list as a strip of tabs above (its pictures), the second below it; the view as narrow as that
     *  (SIDE_W by 240), so that the game beside it shows the hunter wearing what is chosen. */
    boolean side;

    private final ZaxTreeLayout layout = new ZaxTreeLayout();
    private final Paint plain = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float k = 1, ox, oy;
    private int downList = -1, downRow = -1, downKey = -1;
    private float downY, dragY;
    private boolean dragging;
    private final float slop;

    ZaxGameListPanel(Context c) {
        super(c);
        slop = ViewConfiguration.get(c).getScaledTouchSlop();
        setClickable(true);
    }

    /** How many rows a list shows: the right one leaves room for its key bar. */
    private int visible(int list) {
        if (side) return list == 1 ? 6 : rows[0].size();
        return list == 1 && keys.length > 0 ? 7 : 8;
    }
    private static final float SIDE_TOP = 46, SIDE_ROW_Y = 68, TAB_Y = 20, TAB_H = 24;
    private float lx(int list) { return side ? 4 : LEFT_X[list]; }
    private float lw(int list) { return side ? 200 : WIDE[list]; }
    private float top0() { return side ? SIDE_TOP : TOP; }
    private float rowY() { return side ? SIDE_ROW_Y : ROW_Y; }

    /** Shows the lit row of each list. */
    void reveal() {
        for (int i = 0; i < 2; i++) {
            int n = visible(i);
            if (lit[i] >= 0 && lit[i] < top[i]) top[i] = lit[i];
            if (lit[i] >= top[i] + n) top[i] = lit[i] - n + 1;
            top[i] = Math.max(0, Math.min(Math.max(0, rows[i].size() - n), top[i]));
        }
        invalidate();
    }

    private void where() {
        W = side ? SIDE_W : 400;
        k = Math.min(getWidth() / W, getHeight() / H);
        ox = (getWidth() - W * k) / 2;
        oy = (getHeight() - H * k) / 2;
    }

    @Override protected void onDraw(Canvas c) {
        where();
        boolean pieces = ZaxGameSheets.ready();
        plain.setColor(0x9e000000);  // (137: the game seen through)
        c.drawRect(0, 0, getWidth(), getHeight(), plain);
        // the title strip
        layout.out.clear();
        layout.rect(2, 1, W - 4, 17, 0xff000000);
        layout.rect(2, 1, 2, 17, 0xffe6e6e6);
        layout.rect(W - 4, 1, 2, 17, 0xffe6e6e6);
        layout.text(title, 8, 3, side ? W - 16 : 160, 13, 12, 12, ZaxTreeLayout.LEFT, TITLE_INK);
        if (!side) layout.text(hint, 170, 4, 222, 11, 9, 9, ZaxTreeLayout.RIGHT, HINT_INK);
        if (side) {   // the first list as tabs: each a piece worn, the one shown lit
            int n = Math.max(1, rows[0].size());
            float tw = (W - 8) / n;
            for (int t = 0; t < rows[0].size(); t++) {
                boolean on = t == lit[0];
                layout.band(4 + t * tw + 0.5f, TAB_Y, tw - 1, TAB_H, on ? ZaxTreeLayout.LIT : ZaxTreeLayout.BAND, on);
                if (on) { layout.rect(4 + t * tw + 0.5f, TAB_Y, tw - 1, 1, ZaxTreeLayout.LIT_EDGE); layout.rect(4 + t * tw + 0.5f, TAB_Y + TAB_H - 1, tw - 1, 1, ZaxTreeLayout.LIT_EDGE); }
                if (rows[0].get(t).mark) layout.rect(4 + t * tw + tw - 7, TAB_Y + 3, 3, 3, MARK_INK);
            }
        }
        for (int i = side ? 1 : 0; i < 2; i++) {
            float x = lx(i), w = lw(i), top0 = top0();
            layout.frame(x, top0, w, H - top0 - 2, true);
            layout.text(header[i], x + 10, top0 + 3, w - 20, 13, 12, 12, ZaxTreeLayout.LEFT, HEAD_INK);
            List<Row> list = rows[i];
            int n = visible(i);
            for (int r = 0; r < n && top[i] + r < list.size(); r++) {
                int at = top[i] + r;
                Row row = list.get(at);
                float y = rowY() + r * PITCH;
                boolean on = at == lit[i];
                layout.band(x + 4, y, w - 8, ROW_H, on ? ZaxTreeLayout.LIT : r % 2 == 0 ? ZaxTreeLayout.BAND : ZaxTreeLayout.BAND_ALT, on);
                if (on) { layout.rect(x + 4, y, w - 8, 1, ZaxTreeLayout.LIT_EDGE); layout.rect(x + 4, y + ROW_H - 1, w - 8, 1, ZaxTreeLayout.LIT_EDGE); }
                float tx = row.icon != null ? x + 32 : x + 12, room = w - (tx - x) - (row.right.isEmpty() ? 10 : 40);
                int ink = row.dim ? OFF_INK : row.ink;
                if (row.sub.isEmpty()) layout.text(row.title, tx, y + 6, room, 12, 11, 11, ZaxTreeLayout.LEFT, ink);
                else {
                    layout.text(row.title, tx, y + 2, room, 12, 11, 11, ZaxTreeLayout.LEFT, ink);
                    layout.text(row.sub, tx, y + 14, room, 8, 8, 8, ZaxTreeLayout.LEFT, row.dim ? OFF_INK : SUB_INK);
                }
                if (!row.right.isEmpty()) layout.text(row.right, x + w - 44, y + 7, 36, 10, 10, 10, ZaxTreeLayout.RIGHT, RIGHT_INK);
                if (row.mark) layout.rect(x + 8, y + ROW_H - 6, 4, 4, MARK_INK);
            }
            if (top[i] > 0) layout.win(25, 18, 7, 12, x + w - 22, top0 + 4, 10, 8, ZaxTreeLayout.ARROW, 3);
            if (top[i] + n < list.size()) layout.win(25, 18, 7, 12, x + w - 12, top0 + 4, 10, 8, ZaxTreeLayout.ARROW, 5);
        }
        if (keys.length > 0) {
            float x = lx(1), w = lw(1), each = (w - 8) / keys.length;
            layout.win(112, 1, 144, 14, x + 4, KEYS_Y, w - 8, 14, ZaxTreeLayout.KEY_BAR, 0);
            for (int i = 0; i < keys.length; i++)
                layout.text(keys[i], x + 4 + i * each, KEYS_Y + 2, each, 10, 10, 10, ZaxTreeLayout.CENTRE,
                    i < keyOn.length && !keyOn[i] ? OFF_INK : RIGHT_INK);
        }
        if (!note.isEmpty()) {
            layout.rect(lx(1) + 4, KEYS_Y - 16, lw(1) - 8, 14, 0xe6000000);
            layout.text(note, lx(1) + 8, KEYS_Y - 14, lw(1) - 16, 10, 9, 9, ZaxTreeLayout.CENTRE, HINT_INK);
        }
        for (ZaxTreeLayout.Prim p : layout.out) draw(c, p, pieces);
        // the games' pictures, over their rows
        if (side) {
            float tw = (W - 8) / Math.max(1, rows[0].size());
            for (int t = 0; t < rows[0].size(); t++) {
                Row row = rows[0].get(t);
                if (row.icon == null) continue;
                ZaxItemArt.draw(c, row.icon, ox + (4 + t * tw + tw / 2) * k, oy + (TAB_Y + TAB_H / 2) * k, 20 * k, row.dim ? 110 : 255);
            }
        }
        for (int i = side ? 1 : 0; i < 2; i++) {
            int n = visible(i);
            for (int r = 0; r < n && top[i] + r < rows[i].size(); r++) {
                Row row = rows[i].get(top[i] + r);
                if (row.icon == null) continue;
                float cx = ox + (lx(i) + 18) * k, cy = oy + (rowY() + r * PITCH + ROW_H / 2) * k;
                ZaxItemArt.draw(c, row.icon, cx, cy, 21 * k, row.dim ? 110 : 255);
            }
        }
        if (!pieces) postInvalidateDelayed(300);   // (until the game's pieces are here)
    }

    private void draw(Canvas c, ZaxTreeLayout.Prim p, boolean pieces) {
        float l = ox + p.x * k, t = oy + p.y * k, w = p.w * k, h = p.h * k;
        switch (p.kind) {
            case ZaxTreeLayout.RECT: ZaxGameSheets.rect(c, l, t, w, h, p.argb); break;
            case ZaxTreeLayout.SPRITE:
                if (pieces) ZaxGameSheets.sprite(c, p.sheet, p.sx, p.sy, p.sw, p.sh, l, t, w, h, p.argb, p.turn);
                else ZaxGameSheets.rect(c, l, t, w, h, p.sheet == ZaxTreeLayout.WIN && (p.argb == 0xffffffff || p.argb == ZaxTreeLayout.HEAD) ? 0xff2a2a2a : p.argb);
                break;
            case ZaxTreeLayout.TEXT:
                if (pieces) { ZaxGameSheets.text(c, p.text, p.x, p.y, p.w, p.h, p.fw, p.fh, p.align, k, k, ox, oy, p.argb); break; }
                plain.setTextSize(p.fh * k * 1.15f);
                plain.setColor(p.argb == HEAD_INK ? 0xffe6e6e6 : p.argb);
                plain.setTextAlign(p.align == ZaxTreeLayout.LEFT ? Paint.Align.LEFT : p.align == ZaxTreeLayout.RIGHT ? Paint.Align.RIGHT : Paint.Align.CENTER);
                float x = p.align == ZaxTreeLayout.LEFT ? l : p.align == ZaxTreeLayout.RIGHT ? l + w : l + w / 2;
                plain.setTextScaleX(1);
                float wide = plain.measureText(p.text);
                if (wide > w && wide > 0) plain.setTextScaleX(w / wide);
                c.drawText(ZaxLang.t(p.text), x, t + h * .82f, plain);
                plain.setTextScaleX(1);
                break;
            default: break;
        }
    }

    private int listAt(float gx) { return gx >= LEFT_X[0] && gx < LEFT_X[0] + WIDE[0] ? 0 : gx >= LEFT_X[1] && gx < LEFT_X[1] + WIDE[1] ? 1 : -1; }
    private int listAt(float gx, float gy) {
        if (!side) return listAt(gx);
        if (gx < 4 || gx >= W - 4) return -1;
        return gy >= TAB_Y && gy < TAB_Y + TAB_H ? 0 : gy >= SIDE_TOP ? 1 : -1;
    }
    private int rowAt(int list, float gx, float gy) {
        if (side && list == 0) {
            int t = (int) ((gx - 4) / ((W - 8) / Math.max(1, rows[0].size())));
            return t >= 0 && t < rows[0].size() ? t : -1;
        }
        return rowAt(list, gy);
    }
    private int rowAt(int list, float gy) {
        if (list < 0 || gy < rowY()) return -1;
        int r = (int) ((gy - rowY()) / PITCH);
        if (r >= visible(list)) return -1;
        int at = top[list] + r;
        return at < rows[list].size() ? at : -1;
    }
    private int keyAt(float gx, float gy) {
        if (keys.length == 0 || gy < KEYS_Y - 3 || gy > KEYS_Y + 18 || listAt(gx, gy) != 1) return -1;
        int i = (int) ((gx - lx(1) - 4) / ((lw(1) - 8) / keys.length));
        return i >= 0 && i < keys.length ? i : -1;
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        float gx = (e.getX() - ox) / k, gy = (e.getY() - oy) / k;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downKey = keyAt(gx, gy);
                downList = downKey >= 0 ? -1 : listAt(gx, gy);
                downRow = rowAt(downList, gx, gy);
                downY = dragY = e.getY();
                dragging = false;
                return true;
            case MotionEvent.ACTION_MOVE:
                if (downList < 0 || (side && downList == 0)) return true;
                if (!dragging && Math.abs(e.getY() - downY) > slop) dragging = true;
                if (dragging) {
                    int steps = (int) ((dragY - e.getY()) / (PITCH * k));
                    if (steps != 0) {
                        dragY -= steps * PITCH * k;
                        int n = visible(downList);
                        top[downList] = Math.max(0, Math.min(Math.max(0, rows[downList].size() - n), top[downList] + steps));
                        invalidate();
                    }
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (listener == null) return true;
                if (downKey >= 0 && keyAt(gx, gy) == downKey) {
                    if (downKey >= keyOn.length || keyOn[downKey]) listener.key(downKey);
                } else if (!dragging && downList >= 0 && downRow >= 0 && rowAt(listAt(gx, gy), gx, gy) == downRow && listAt(gx, gy) == downList) {
                    listener.row(downList, downRow);
                }
                downList = downRow = downKey = -1;
                return true;
            default:
                downList = downRow = downKey = -1;
                return true;
        }
    }
}
