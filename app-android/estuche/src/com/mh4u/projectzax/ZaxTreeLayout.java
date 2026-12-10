// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import java.util.ArrayList;
import java.util.List;

/**
 * (0.4.56, Motor Zax) The weapon tree's screen as a list of things to draw, in the pixels of the game's main screen
 * (400 by 240, x right, y down). The window on the right is the one of the Smithy's original tree (its curated
 * weapon_tree.json: every rectangle, pitch and colour below is that file's; GPL-3.0, with its authors'
 * consent), made of the same pieces of the game it uses: the forge list's frame, header bar, row bars, plate, bracket
 * cursor, arrows and "NEW" (ui407), the key bar (ui034), the money window's second box (ui024), the icon sheet's cells
 * and the stats panel's element icons. Which texels each piece is was measured in the game's own layouts by
 * tools/estudio/piezas_arbol.py (the same in its five languages; "NEW" is each language's own).
 * On the left, ours with the same pieces: the classes, and what the weapon under the cursor asks for.
 * Nothing of the game is here: only where its pieces are. No Android: tools/pruebas/arbol-fiel runs this class.
 */
class ZaxTreeLayout {
    /** (0.4.57d) The icon sheet's cells of the palico's kinds (armour, helm, weapon): a body's, a head's, a great sword's. */
    static final int[] PALICO_CELLS = {71, 70, 55};
    static final int RECT = 0, SPRITE = 1, TEXT = 2, HIT = 3, MARK = 4;
    static final int WIN = 0, WIN1 = 1, ICONS = 2, STATUS = 3;                 // the sheets a sprite is cut from
    static final int LEFT = 0, RIGHT = 1, CENTRE = 2;
    static final int MARK_FORGE = 0, MARK_BOX = 1, MARK_ELEMENT = 2;           // MARK_ELEMENT + 0..8
    static final int A_SELECT = 1, A_SCROLL = 2, A_CLASS = 3, A_BUY = 4, A_WAY = 5, A_CLOSE = 6, A_OPTION = 7, A_MODAL = 8,
                     A_DRAG = 9, A_TAB = 10, A_OWN = 11;
    static final int LIST = 0, CHOICE = 1, CONFIRM = 2;

    static final class Prim {
        int kind, sheet, sx, sy, sw, sh, turn, argb, align, action, arg, mark;
        float x, y, w, h, fw, fh;
        String text;
        boolean fit;
    }
    /** What the screen is doing. */
    static final class Ui {
        int mode = LIST, way = ZaxTreeModel.FORGE, option;
        String note = "";
        boolean busy;
        /** (0.4.57) In the Smithy itself: the tree's window alone, where the game has its list; the weapon's panel,
         *  its materials and the money are the game's own, shown by the game beside it. */
        boolean smithy;
        /** (0.4.58) The Smithy's layered gear screen: its parts' tabs (`tab` the one shown, `tabLook` those with a look
         *  chosen) and the look chosen in the part shown (`chosen`, NONE: its own). */
        boolean looks;
        String[] tabs = new String[0];
        boolean[] tabLook = new boolean[0];
        int tab, chosen = ZaxTreeModel.NONE;
        /** (0.4.59, Zax: «que sea de este panel y no el negro con solo iconos») the looks as a list: the part's own piece
         *  (`worn`), «no piece» (`none`), the first row shown (`listTop`) and the piece worn's name (`wornName`). */
        int worn = ZaxTreeModel.NONE, none = ZaxTreeModel.NONE, listTop;
        String wornName = "";
    }
    /** What the running game says of its own looks (ZaxMod.gearLook); the defaults are the game's own tables. */
    static final class Look {
        final int[] rarity = {0xfff0f0f0, 0xffb092f2, 0xffded55e, 0xffe88e9e, 0xff6fc773, 0xff708ef8, 0xffda565a,
                              0xff4c9eac, 0xffee8c5d, 0xffff45bd};
        final int[] cell = {80, 71, 73, 72, 74, 70, 75, 55, 57, 59, 61, 63, 65, 56, 67, 62, 66, 58, 60, 68, 69};
    }

    // the curated colours (R, G, B, A) as ARGB
    static final int BAND = 0xe6320f00, BAND_ALT = 0xe6240b00, FILL = 0xff000000, PLATE = 0xff000000,
                     PLATE_LIT = 0xff966e46, PLATE_OWNED = 0xff988d1e, LINK = 0xff644630, LINK_LIT = 0xffebcda5,
                     WORN = 0xff6fc773, BOX = 0xffebcd78, ELEMENT = 0xffffffff, ELEMENT_HIDDEN = 0xff646464,
                     CURSOR = 0xffffffff, KEY_BAR = 0xff000000, HINT = 0xffe6e6e6, COUNT = 0xffe6e6e6,
                     ARROW = 0xfff0f0f0, UNPAYABLE = 0xff423f3c, FORGE = 0xffffd678, CHOICE_ON = 0xfff0f0f0,
                     CHOICE_OFF = 0xff787878, COST = 0xff0080ff, PRICE = 0xffe6e6e6, PRICE_SHORT = 0xff646464,
                     CHOICE_FILL = 0xf5000000, CHOICE_EDGE = 0xff966e46, CHOICE_BAR = 0xe6320f00,
                     CHOICE_CURSOR = 0x6e765900, HEAD = 0xffe6e6e6;
    static final int UNPAYABLE_MIX = 78;
    static final int ORIGIN_X = 202, ORIGIN_Y = 41, PITCH_X = 27, PITCH_Y = 25, BAND_Y = 39;
    private static final String[] ELEMENTS = {"Fuego", "Agua", "Hielo", "Trueno", "Dragón", "Veneno", "Parálisis", "Sueño", "Nitro"};
    // the stats panel's element and status icons in the quest sheet (qst_icon_BM_MQ_NOMIP), 16 a side
    private static final int[][] ELEMENT_TEXELS = {{111, 36}, {0, 54}, {27, 54}, {55, 54}, {69, 90}, {97, 18}, {111, 18},
                                                   {13, 38}, {97, 108}};
    static int[] elementTexels(int icon) { return ELEMENT_TEXELS[icon]; }

    final List<Prim> out = new ArrayList<>();

    Prim add(int kind, float x, float y, float w, float h, int argb) {
        Prim p = new Prim();
        p.kind = kind; p.x = x; p.y = y; p.w = w; p.h = h; p.argb = argb;
        out.add(p);
        return p;
    }
    void rect(float x, float y, float w, float h, int argb) { add(RECT, x, y, w, h, argb); }
    Prim sprite(int sheet, int sx, int sy, int sw, int sh, float x, float y, float w, float h, int argb, int turn) {
        Prim p = add(SPRITE, x, y, w, h, argb);
        p.sheet = sheet; p.sx = sx; p.sy = sy; p.sw = sw; p.sh = sh; p.turn = turn;
        return p;
    }
    void win(int sx, int sy, int sw, int sh, float x, float y, float w, float h, int argb, int turn) {
        sprite(WIN, sx, sy, sw, sh, x, y, w, h, argb, turn);
    }
    void mark(int mark, float x, float y, float w, float h, int argb, boolean fit) {
        Prim p = add(MARK, x, y, w, h, argb);
        p.mark = mark; p.fit = fit;
    }
    void text(String s, float x, float y, float w, float h, float fw, float fh, int align, int argb) {
        Prim p = add(TEXT, x, y, w, h, argb);
        p.text = s; p.fw = fw; p.fh = fh; p.align = align;
    }
    void hit(float x, float y, float w, float h, int action, int arg) {
        Prim p = add(HIT, x, y, w, h, 0);
        p.action = action; p.arg = arg;
    }

    /** A weapon that cannot be bought now: its rarity's colour greyed (the design's unpayable_mix), the alpha kept. */
    static int greyed(int argb) {
        int out = argb & 0xff000000;
        for (int shift = 0; shift < 24; shift += 8) {
            int sum = (argb >> shift & 0xff) * (100 - UNPAYABLE_MIX) + (UNPAYABLE >> shift & 0xff) * UNPAYABLE_MIX;
            out |= sum / 100 << shift;
        }
        return out;
    }

    // a frame of the forge list's: its two sides (each in the list's two pieces when tall), the fill and the header bar
    void frame(float x, float y, float w, float h, boolean header) {
        float upper = Math.min(176, h - 42), lower = h - upper;
        win(1, 74, 3, 176, x, y, 3, upper, 0xffffffff, 0);
        win(1, 74, 3, 42, x, y + upper, 3, lower, 0xffffffff, 0);
        win(1, 74, 3, 176, x + w - 3, y, 3, upper, 0xffffffff, 1);
        win(1, 74, 3, 42, x + w - 3, y + upper, 3, lower, 0xffffffff, 1);
        rect(x + 3, y, w - 6, h, FILL);
        if (header) {
            win(114, 0, 55, 16, x + 4, y + 2, 55, 16, HEAD, 0);
            win(112, 0, 144, 16, x + 58, y + 2, w - 62, 16, HEAD, 0);
        }
    }
    // a row bar of the forge list's, in its three pieces, over `w`
    void band(float x, float y, float w, float h, int argb, boolean cursor) {
        float left = Math.round(w * 95 / 198f), mid = 14, right = w - left - mid;
        win(161, 18, 95, 18, x, y, left, h, argb, 0);
        win(cursor ? 199 : 192, 18, 14, 18, x + left, y, mid, h, argb, 0);
        win(161, 18, 89, 18, x + left + mid, y, right, h, argb, 1);
    }
    // the money window's second box over `w`
    void box(float x, float y, float w) {
        win(128, 96, 12, 16, x, y, 12, 15, 0xffffffff, 0);
        win(140, 100, 1, 1, x + 12, y, w - 24, 15, 0xffffffff, 0);
        win(128, 96, 12, 16, x + w - 12, y, 12, 15, 0xffffffff, 1);
    }

    static final int LIST_ROWS = 7, LIST_Y = 39, LIST_PITCH = 25;
    static final int LIT = 0xe6a07c18, LIT_EDGE = 0xffffe6a0, SUB = 0xffc8bea8, HEAD_INK = 0xff2c2418;

    /** (0.4.59) The looks of the part shown, in the order the list has them: its own piece first, then «no piece»,
     *  then every other look as the class's table lists it. */
    static List<Integer> looksOrder(ZaxTreeModel m, Ui ui) {
        List<Integer> ids = new ArrayList<>();
        if (ui.worn != ZaxTreeModel.NONE && m.get(ui.worn) != null) ids.add(ui.worn);
        if (ui.none != ZaxTreeModel.NONE && ui.none != ui.worn && m.get(ui.none) != null) ids.add(ui.none);
        for (ZaxTreeModel.Weapon w : m.w)
            if (w != null && w.id != ui.worn && w.id != ui.none && w.row != ZaxTreeModel.NONE) ids.add(w.id);
        return ids;
    }

    /** (0.4.59, Zax) The Smithy's layered gear screen as a list in the game's pieces, where the tree's window is: the
     *  game's preview of the character stays on the left. Above, the parts' tabs; the window's header says the part and
     *  what is worn; each row a look with its picture and name in its rarity's colour, the cursor's lit gold, the look
     *  put on marked; below, the key bar's words. */
    private List<Prim> looksList(ZaxTreeModel m, Ui ui, Look look) {
        frame(190, 18, 206, 218, true);
        hit(190, 18, 206, 218, A_DRAG, -1);
        String part = ui.tab >= 0 && ui.tab < ui.tabs.length ? ui.tabs[ui.tab] : "";
        text("Se ve como" + (part.isEmpty() ? "" : " · " + part), 198, 22, 150, 12, 10, 10, LEFT, HEAD_INK);
        List<Integer> ids = looksOrder(m, ui);
        int at = ids.indexOf(m.cursor);
        if (at >= 0 && at < ui.listTop) ui.listTop = at;
        if (at >= ui.listTop + LIST_ROWS) ui.listTop = at - LIST_ROWS + 1;
        ui.listTop = Math.max(0, Math.min(Math.max(0, ids.size() - LIST_ROWS), ui.listTop));
        text((at + 1) + "/" + ids.size(), 354, 23, 36, 10, 9, 9, RIGHT, HEAD_INK);
        int cell = look.cell[Math.max(0, Math.min(look.cell.length - 1, m.type))];
        for (int r = 0; r < LIST_ROWS && ui.listTop + r < ids.size(); r++) {
            int id = ids.get(ui.listTop + r);
            ZaxTreeModel.Weapon w = m.get(id);
            boolean lit = id == m.cursor, on = id == ui.chosen || (ui.chosen == ZaxTreeModel.NONE && id == ui.worn);
            float y = LIST_Y + r * LIST_PITCH;
            band(194, y, 198, 24, lit ? LIT : r % 2 == 0 ? BAND : BAND_ALT, lit);
            if (lit) { rect(194, y, 198, 1, LIT_EDGE); rect(194, y + 23, 198, 1, LIT_EDGE); }
            String name;
            if (id == ui.worn) name = "Su propio aspecto";
            else if (id == ui.none) name = "Sin pieza";
            else name = w == null ? "#" + id : w.name;
            if (id != ui.none && w != null) {
                int colour = look.rarity[Math.max(0, Math.min(look.rarity.length - 1, w.rarity))];
                sprite(ICONS, cell % 10 * 24, 208 + cell / 10 * 24, 24, 24, 199, y + 2, 20, 20, colour, 0);
            }
            text(name, 224, y + 3, on ? 130 : 160, 12, 11, 11, LEFT, w == null || id == ui.none ? HINT : look.rarity[Math.max(0, Math.min(look.rarity.length - 1, w.rarity))]);
            if (id == ui.worn && !ui.wornName.isEmpty()) text(ui.wornName, 224, y + 14, 160, 8, 7, 7, LEFT, SUB);
            if (on) text("Puesto", 352, y + 7, 36, 10, 8, 8, RIGHT, FORGE);
            hit(194, y, 198, LIST_PITCH, A_SELECT, id);
        }
        if (ui.listTop > 0) { win(25, 18, 7, 12, 368, 24, 10, 8, ARROW, 3); hit(360, 18, 26, 20, A_SCROLL, 2); }
        if (ui.listTop + LIST_ROWS < ids.size()) { win(25, 18, 7, 12, 380, 24, 10, 8, ARROW, 5); hit(374, 18, 22, 20, A_SCROLL, 3); }
        // the parts' tabs above, the one shown lit, a dot where a look is put on
        int n = ui.tabs.length;
        float tw = 205f / Math.max(1, n), size = n > 4 ? 7 : 9;
        for (int i = 0; i < n; i++) {
            float x = 191 + i * tw;
            box(x + 0.5f, 1, tw - 1);
            if (i == ui.tab) rect(x + 4, 3, tw - 8, 11, PLATE_LIT);
            text(ui.tabs[i], x + 2, 4, tw - 4, 9, size, size, CENTRE, i == ui.tab ? HINT : CHOICE_OFF);
            if (i < ui.tabLook.length && ui.tabLook[i]) rect(x + tw - 7, 3, 3, 3, FORGE);
            hit(x, 0, tw, 18, A_TAB, i);
        }
        // the key bar
        win(112, 1, 144, 14, 194, 219, 198, 14, KEY_BAR, 0);
        text("Ponérselo", 198, 221, 60, 10, 9, 9, CENTRE, m.cursor != ZaxTreeModel.NONE ? HINT : CHOICE_OFF);
        hit(194, 217, 64, 20, A_BUY, 0);
        text("Quitar", 264, 221, 56, 10, 9, 9, CENTRE, ui.chosen != ZaxTreeModel.NONE ? HINT : CHOICE_OFF);
        hit(260, 217, 64, 20, A_OWN, 0);
        text("Volver", 334, 221, 54, 10, 9, 9, CENTRE, HINT);
        hit(326, 217, 70, 20, A_CLOSE, 0);
        if (!ui.note.isEmpty()) {
            rect(194, 203, 198, 14, 0xe6000000);
            text(ui.note, 198, 205, 190, 10, 9, 9, CENTRE, 0xffffd678);
        }
        return out;
    }

    /** The whole screen. */
    List<Prim> build(ZaxTreeModel m, Ui ui, Look look) {
        out.clear();
        if (m == null) return out;
        ZaxTreeModel.View v = m.view();
        ZaxTreeModel.Weapon cur = m.get(m.cursor);
        int way = ui.way;

        if (ui.looks && ui.smithy) return looksList(m, ui, look);
        // ── on the right: the tree's window ─────────────────────────────────────────────────────────────────────
        frame(190, 18, 206, 218, true);
        if (ui.smithy) hit(190, 18, 206, 218, A_DRAG, -1);  // (nothing of the game's behind the window is touched)
        for (int r = 0; r < v.rows; r++) band(194, BAND_Y + r * PITCH_Y, 198, 24, v.alt[r] ? BAND_ALT : BAND, false);
        hit(193, 37, 200, 180, A_DRAG, 0);
        int cell = m.palico() ? PALICO_CELLS[m.type - ZaxTreeModel.FIRST_PALICO]   // (0.4.57d) a body's, a head's, a sword's
            : look.cell[Math.max(0, Math.min(look.cell.length - 1, m.type))];
        for (int piece = 0; piece < 10; piece++) {
            for (int r = 0; r < ZaxTreeModel.ROWS; r++) {
                for (int c = 0; c < ZaxTreeModel.COLUMNS; c++) {
                    int bits = v.bits[r][c], id = v.id[r][c];
                    float x = ORIGIN_X + c * PITCH_X, y = ORIGIN_Y + r * PITCH_Y;
                    ZaxTreeModel.Weapon w = id == ZaxTreeModel.NONE ? null : m.get(id);
                    boolean node = (bits & ZaxTreeModel.V_NODE) != 0 && w != null;
                    switch (piece) {
                        case 0:
                            if (node) win(92, 40, 16, 16, x, y, 20, 20, w.owned > 0 ? PLATE_OWNED : w.lit ? PLATE_LIT : PLATE, 0);
                            break;
                        case 1:
                            if ((bits & ZaxTreeModel.V_LINK) != 0) rect(x - 7, y + 9, 7, 2, (bits & ZaxTreeModel.V_LINK_LIT) != 0 ? LINK_LIT : LINK);
                            break;
                        case 2:
                            if ((bits & ZaxTreeModel.V_UPPER) != 0) rect(x - 7, y - 2, 2, 13, (bits & ZaxTreeModel.V_UPPER_LIT) != 0 ? LINK_LIT : LINK);
                            break;
                        case 3:
                            if ((bits & ZaxTreeModel.V_LOWER) != 0) rect(x - 7, y + 9, 2, 14, (bits & ZaxTreeModel.V_LOWER_LIT) != 0 ? LINK_LIT : LINK);
                            break;
                        case 4:
                            if (node) {
                                int colour = look.rarity[w.rarity];
                                boolean bright = ui.looks || (m.hone ? w.honable() : w.payable());   // (0.4.57d: honing; 0.4.58: every look)
                                sprite(ICONS, cell % 10 * 24, 208 + cell / 10 * 24, 24, 24, x, y, 20, 20, bright ? colour : greyed(colour), 0);
                                hit(x - 4, y - 2, PITCH_X, PITCH_Y, A_SELECT, id);
                            }
                            break;
                        case 5:
                            if (node && (bits & ZaxTreeModel.V_FORGE) != 0) mark(MARK_FORGE, x + 13, y + 13, 7, 7, FORGE, false);
                            break;
                        case 6:
                            if (node && (bits & ZaxTreeModel.V_WORN) != 0) sprite(ICONS, 9, 153, 6, 7, x, y + 13, 6, 7, WORN, 0);
                            if (node && ui.looks && id == ui.chosen) {   // (0.4.58) the look chosen, framed
                                rect(x - 2, y - 2, 24, 1.5f, FORGE);
                                rect(x - 2, y + 20.5f, 24, 1.5f, FORGE);
                                rect(x - 2, y - 2, 1.5f, 24, FORGE);
                                rect(x + 20.5f, y - 2, 1.5f, 24, FORGE);
                            }
                            break;
                        case 7:
                            if (node && (bits & ZaxTreeModel.V_BOX) != 0) mark(MARK_BOX, x, y + 13, 8, 7, BOX, false);
                            break;
                        case 8:
                            if (node) {
                                int element = m.elementOf(id);
                                if (element != ZaxTreeModel.NO_ELEMENT)
                                    mark(MARK_ELEMENT + (element & ~ZaxTreeModel.ELEMENT_HIDDEN), x + 13, y - 1, 8, 8,
                                         (element & ZaxTreeModel.ELEMENT_HIDDEN) != 0 ? ELEMENT_HIDDEN : ELEMENT, true);
                            }
                            break;
                        default:
                            if (node && (bits & ZaxTreeModel.V_NEW) != 0) sprite(WIN1, 0, 208, 32, 16, x - 5, y - 3, 16, 8, 0xffffffff, 0);
                            break;
                    }
                }
            }
        }
        if (cur != null && cur.row >= m.top && cur.row < m.top + ZaxTreeModel.ROWS && cur.column >= m.left && cur.column < m.left + ZaxTreeModel.COLUMNS) {
            float x = ORIGIN_X + (cur.column - m.left) * PITCH_X, y = ORIGIN_Y + (cur.row - m.top) * PITCH_Y;
            win(113, 17, 16, 20, x - 3, y - 3, 13, 26, CURSOR, 0);
            win(113, 17, 16, 20, x + 10, y - 3, 13, 26, CURSOR, 1);
        }
        if (cur != null) {
            text(cur.name, 198, 22, 134, 12, 10, 10, LEFT, look.rarity[cur.rarity]);
            text((cur.row + 1) + "/" + m.rows, 354, 23, 36, 10, 9, 9, RIGHT, COUNT);
        }
        // the key bar: what a touch does here (the port's own words; the original names the console's keys)
        win(112, 1, 144, 14, 194, 219, 198, 14, KEY_BAR, 0);
        boolean both = cur != null && !m.hone && !ui.looks && m.bothWays(cur.id);
        String buy = ui.looks ? "Ponérselo" : m.hone ? "Perfeccionar" : way == ZaxTreeModel.FORGE ? "Crear" : "Mejorar";   // (0.4.57d: Perfeccionamiento)
        boolean can = cur != null && m.can && (ui.looks || (m.hone ? cur.id == m.fixed && cur.honable() : m.canBuy(cur.id, way)));
        text(buy, 198, 221, 60, 10, 9, 9, CENTRE, can ? HINT : CHOICE_OFF);
        hit(194, 217, 64, 20, A_BUY, 0);
        if (ui.looks) {   // (0.4.58) «Quitar»: the part's own look again
            text("Quitar", 264, 221, 56, 10, 9, 9, CENTRE, ui.chosen != ZaxTreeModel.NONE ? HINT : CHOICE_OFF);
            hit(260, 217, 64, 20, A_OWN, 0);
        }
        if (both) {
            text(way == ZaxTreeModel.FORGE ? "o mejorar" : "o crear", 256, 221, 66, 10, 9, 9, CENTRE, HINT);
            hit(254, 217, 70, 20, A_WAY, 0);
        }
        text("Volver", 334, 221, 54, 10, 9, 9, CENTRE, HINT);
        hit(326, 217, 70, 20, A_CLOSE, 0);
        // the arrows at the window's edges where the tree goes on
        boolean[] more = {m.left > 0, m.columns > m.left + ZaxTreeModel.COLUMNS, m.top > 0, m.rows > m.top + ZaxTreeModel.ROWS};
        float[][] arrows = {{186, 122, 8, 12}, {392, 122, 8, 12}, {333, 24, 10, 8}, {344, 24, 10, 8}};
        int[] turns = {0, 1, 3, 5};
        for (int i = 0; i < 4; i++) {
            if (!more[i]) continue;
            win(25, 18, 7, 12, arrows[i][0], arrows[i][1], arrows[i][2], arrows[i][3], ARROW, turns[i]);
            hit(arrows[i][0] - 8, arrows[i][1] - 8, arrows[i][2] + 16, arrows[i][3] + 16, A_SCROLL, i);
        }
        // the price beside the money, and the money
        if (ui.looks) {   // (0.4.58) the parts' tabs where the forge has its price: the one shown lit, a dot where a look is
            int n = ui.tabs.length;
            float w = 205f / Math.max(1, n), size = n > 4 ? 7 : 9;
            for (int i = 0; i < n; i++) {
                float x = 191 + i * w;
                box(x + 0.5f, 1, w - 1);
                if (i == ui.tab) rect(x + 4, 3, w - 8, 11, PLATE_LIT);
                text(ui.tabs[i], x + 2, 4, w - 4, 9, size, size, CENTRE, i == ui.tab ? HINT : CHOICE_OFF);
                if (i < ui.tabLook.length && ui.tabLook[i]) rect(x + w - 7, 3, 3, 3, FORGE);
                hit(x, 0, w, 18, A_TAB, i);
            }
        }
        if (cur != null && !m.hone && !ui.looks) {   // (0.4.57d: honing's price is in the game's own choices)
            int price = m.priceOf(cur.id, way);
            box(191, 1, 116);
            text("Coste", 201, 3, 40, 12, 12, 12, LEFT, COST);
            text(price + "z", 227, 2, 70, 14, 14, 12, RIGHT, m.money >= price ? PRICE : PRICE_SHORT);
        }
        if (ui.smithy) {  // (the money, the weapon's panel and its materials are the game's own there)
            if (!ui.note.isEmpty()) {
                rect(194, 203, 198, 14, 0xe6000000);
                text(ui.note, 198, 205, 190, 10, 9, 9, CENTRE, 0xffffd678);
            }
            windows(m, ui, cur, way);
            return out;
        }
        box(307, 1, 89);
        text(m.money + "z", 315, 2, 73, 14, 14, 12, RIGHT, PRICE);

        // ── on the left: the classes ────────────────────────────────────────────────────────────────────────────
        box(4, 1, 186);
        for (int i = 0; i < ZaxTreeModel.CLASSES; i++) {
            int type = ZaxTreeModel.FIRST_CLASS + i, at = look.cell[type];
            float x = 7 + i * 12.9f;
            boolean on = type == m.type;
            if (on) win(92, 40, 16, 16, x - 1, 2, 13, 13, PLATE_LIT, 0);
            sprite(ICONS, at % 10 * 24, 208 + at / 10 * 24, 24, 24, x - .5f, 2.5f, 12, 12, on ? 0xffffffff : 0xffa8a8a8, 0);
            hit(x - 1, 0, 12.9f, 17, A_CLASS, type);
        }

        // ── on the left: what the weapon under the cursor asks for (as tall as what it holds, from the bottom) ────
        if (cur != null) {
            int element = m.elementOf(cur.id);
            int[] pairs = way == ZaxTreeModel.FORGE ? cur.create : cur.upgrade;
            int materials = pairs == null ? 0 : Math.min(4, pairs.length / 2);
            String note = ui.note;
            if (note.isEmpty()) {
                if (!m.can) note = "Solo en el pueblo, sin menú abierto.";
                else if (way == ZaxTreeModel.FORGE && !cur.recipe()) note = "Sale de mejorar otra arma.";
                else if (way == ZaxTreeModel.FORGE && !cur.listed()) note = "La Herrería aún no la ofrece.";
                else if (way == ZaxTreeModel.UPGRADE && !m.hasCopy(cur.id)) note = "Falta en la caja el arma anterior.";
            }
            int lines = 1 + (element != ZaxTreeModel.NO_ELEMENT ? 1 : 0) + materials;
            float tall = 20 + lines * 16 + (note.isEmpty() ? 2 : 14), top = 236 - tall;
            frame(4, top, 182, tall, true);
            String title = way == ZaxTreeModel.FORGE ? "Crear" : "Mejorar";
            int from = way == ZaxTreeModel.UPGRADE ? m.copyOf(cur.id) : ZaxTreeModel.NONE;
            if (way == ZaxTreeModel.UPGRADE && from == ZaxTreeModel.NONE && cur.parent != ZaxTreeModel.NONE) from = cur.parent;
            if (from != ZaxTreeModel.NONE && m.get(from) != null) title = "Mejorar " + m.get(from).name;
            text(title, 12, top + 4, 166, 12, 10, 10, LEFT, HINT);
            float y = top + 19;
            band(8, y, 174, 15, BAND, false);
            String stats = "Ataque " + ZaxTreeModel.shownAttack(m.type, cur.attack);
            if (cur.affinity != 0) stats += "  Afinidad " + (cur.affinity > 0 ? "+" : "") + cur.affinity + "%";
            text(stats, 12, y + 3, 120, 10, 9, 9, LEFT, HINT);
            String slots = "";
            for (int i = 0; i < 3; i++) slots += i < cur.slots ? "O" : "-";
            text(slots, 140, y + 3, 38, 10, 9, 9, RIGHT, HINT);
            if (element != ZaxTreeModel.NO_ELEMENT) {
                y += 16;
                band(8, y, 174, 15, BAND_ALT, false);
                int icon = element & ~ZaxTreeModel.ELEMENT_HIDDEN;
                boolean hidden = (element & ZaxTreeModel.ELEMENT_HIDDEN) != 0;
                mark(MARK_ELEMENT + icon, 12, y + 2, 11, 11, hidden ? ELEMENT_HIDDEN : ELEMENT, true);
                int value = Math.abs(icon < 5 ? cur.elementValue : cur.statusValue) * 10;
                text(ELEMENTS[icon] + " " + value + (hidden ? " (Despertar)" : ""), 26, y + 3, 150, 10, 9, 9, LEFT, hidden ? CHOICE_OFF : HINT);
            }
            for (int i = 0; i < materials * 2; i += 2) {
                y += 16;
                band(8, y, 174, 15, (i / 2 & 1) == 0 ? BAND : BAND_ALT, false);
                Integer have = m.held.get(pairs[i]);
                boolean enough = (have == null ? 0 : have) >= pairs[i + 1];
                Prim icon = add(MARK, 11, y + 1.5f, 12, 12, enough ? 0xffffffff : 0xff909090);
                icon.mark = -pairs[i];  // (an item's own picture: the renderer asks the game's item table)
                String name = m.items.get(pairs[i]);
                text(name == null ? "#" + pairs[i] : name, 26, y + 3, 112, 10, 9, 9, LEFT, enough ? HINT : CHOICE_OFF);
                text((have == null ? 0 : have) + "/" + pairs[i + 1], 140, y + 3, 38, 10, 9, 9, RIGHT, enough ? HINT : CHOICE_OFF);
            }
            if (!note.isEmpty()) text(note, 10, y + 18, 170, 10, 8, 8, LEFT, 0xffffd678);
        }

        windows(m, ui, cur, way);
        return out;
    }

    /** The window that asks: «¿Mejorar o crear?», or the price's yes and no. */
    private void windows(ZaxTreeModel m, Ui ui, ZaxTreeModel.Weapon cur, int way) {
        if (ui.mode != LIST && cur != null) {
            hit(0, 0, 400, 240, A_MODAL, 0);
            rect(218, 92, 150, 64, CHOICE_FILL);
            rect(218, 92, 150, 1, CHOICE_EDGE); rect(218, 155, 150, 1, CHOICE_EDGE);
            rect(218, 92, 1, 64, CHOICE_EDGE); rect(367, 92, 1, 64, CHOICE_EDGE);
            win(114, 0, 55, 16, 220, 94, 42, 16, HEAD, 0);
            win(112, 0, 144, 16, 261, 94, 105, 16, HEAD, 0);
            String[] words;
            boolean[] bright;
            String title;
            if (ui.mode == CHOICE) {
                title = "¿Mejorar o crear?";
                words = new String[] {"Mejorar", "Crear desde cero"};
                bright = new boolean[] {m.canBuy(cur.id, ZaxTreeModel.UPGRADE), m.canBuy(cur.id, ZaxTreeModel.FORGE)};
            } else {
                title = (way == ZaxTreeModel.FORGE ? "¿Crear por " : "¿Mejorar por ") + m.priceOf(cur.id, way) + "z?";
                words = new String[] {"Sí", "No"};
                bright = new boolean[] {true, true};
            }
            text(title, 224, 96, 138, 12, 10, 10, LEFT, CHOICE_ON);
            for (int option = 0; option < 2; option++) {
                float y = 113 + option * 21;
                band(220, y, 146, 19, CHOICE_BAR, false);
                if (option == ui.option) band(220, y, 146, 19, CHOICE_CURSOR, true);
                text(words[option], 226, y + 4, 134, 12, 10, 10, LEFT, bright[option] ? CHOICE_ON : CHOICE_OFF);
                hit(218, y - 1, 150, 21, A_OPTION, option);
            }
        }
    }
}
