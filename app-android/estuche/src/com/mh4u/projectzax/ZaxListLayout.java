// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import java.util.List;

/**
 * (0.4.56, Motor Zax) A screen of two lists drawn over the game with the game's own pieces (the forge list's frame,
 * header bar, row bars and cursor bar: ZaxTreeLayout's), in the pixels of the game's main screen: Equipo por capas
 * (what is worn, and how it looks) and the wheel's items (its eight slots, and the pouch). No Android here.
 */
final class ZaxListLayout extends ZaxTreeLayout {
    static final int A_LEFT = 20, A_RIGHT = 21, A_KEY = 22, A_LEFT_DRAG = 23, A_RIGHT_DRAG = 24;
    static final int VISIBLE = 8, PITCH = 24, FIRST_Y = 39;

    static final class Row {
        String name = "", right = "", under = "";
        int item, gearType, rarity;   // an item's own picture, or a piece of gear's (its type's, in its rarity's colour)
        boolean dim, mark;            // `mark`: the one in use (the E)
    }

    private void list(float x, String title, List<Row> rows, int chosen, int top, int select, int drag, Look look) {
        frame(x, 18, 192, 218, true);
        text(title, x + 8, 22, 150, 12, 10, 10, LEFT, HINT);
        if (rows.size() > VISIBLE) text((Math.min(rows.size(), top + VISIBLE)) + "/" + rows.size(), x + 150, 23, 36, 10, 9, 9, RIGHT, COUNT);
        hit(x + 3, 37, 186, 196, drag, 0);
        for (int i = 0; i < VISIBLE && top + i < rows.size(); i++) {
            Row r = rows.get(top + i);
            float y = FIRST_Y + i * PITCH;
            band(x + 4, y, 184, 23, (i & 1) == 0 ? BAND : BAND_ALT, false);
            if (top + i == chosen) band(x + 4, y, 184, 23, 0xb0765900, true);
            float tx = x + 10;
            if (r.item > 0) { Prim p = add(MARK, x + 8, y + 3.5f, 16, 16, r.dim ? 0xff909090 : 0xffffffff); p.mark = -r.item; tx = x + 28; }
            else if (r.gearType > 0) {
                int cell = look.cell[Math.max(0, Math.min(look.cell.length - 1, r.gearType))];
                int colour = look.rarity[Math.max(0, Math.min(9, r.rarity))];
                sprite(ICONS, cell % 10 * 24, 208 + cell / 10 * 24, 24, 24, x + 8, y + 3.5f, 16, 16, r.dim ? greyed(colour) : colour, 0);
                tx = x + 28;
            }
            if (r.mark) sprite(ICONS, 9, 153, 6, 7, x + 8, y + 13, 6, 7, WORN, 0);
            boolean two = !r.under.isEmpty();
            text(r.name, tx, y + (two ? 2 : 6), x + 150 - tx, 11, 10, 10, LEFT, r.dim ? CHOICE_OFF : HINT);
            if (two) text(r.under, tx, y + 12, x + 150 - tx, 9, 8, 8, LEFT, CHOICE_OFF);
            text(r.right, x + 152, y + 6, 32, 11, 9, 9, RIGHT, r.dim ? CHOICE_OFF : HINT);
            hit(x + 3, y, 186, PITCH, select, top + i);
        }
    }

    /** The whole screen: its name, the two lists and the words of the key bar (each a touch: A_KEY with its place). */
    List<Prim> build(String name, String note, String leftTitle, List<Row> left, int leftChosen, int leftTop,
                     String rightTitle, List<Row> right, int rightChosen, int rightTop, String[] keys, Look look) {
        out.clear();
        box(4, 1, 392);
        text(name, 14, 2, 120, 14, 11, 11, LEFT, PRICE);
        text(note, 140, 3, 246, 12, 8, 8, RIGHT, 0xffffd678);
        list(4, leftTitle, left, leftChosen, leftTop, A_LEFT, A_LEFT_DRAG, look);
        list(204, rightTitle, right, rightChosen, rightTop, A_RIGHT, A_RIGHT_DRAG, look);
        win(112, 1, 144, 14, 208, 221, 184, 14, KEY_BAR, 0);
        float w = 184f / Math.max(1, keys.length);
        for (int i = 0; i < keys.length; i++) {
            text(keys[i], 208 + i * w, 223, w, 10, 9, 9, CENTRE, HINT);
            hit(208 + i * w, 217, w, 21, A_KEY, i);
        }
        return out;
    }
}
