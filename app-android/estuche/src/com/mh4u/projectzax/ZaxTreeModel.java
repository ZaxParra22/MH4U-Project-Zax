// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * (0.4.56, Motor Zax) The weapon tree of one class, as the tree of the Smithy's original design reads, discovers and
 * places it (its weapon_tree.c: read_weapons, read_links, read_box, read_upgrades, discover, place, the cursor and
 * view_build, GPL-3.0, used with its authors' consent), over what the engine reads from the running
 * game (zax_mod_port.h TreeRead). No Android here: tools/pruebas/arbol-fiel runs this same class on a computer.
 *
 * What is shown: a weapon the forge lists, one the hunter has had and what it upgrades into, the upgrades whose first
 * material was obtained once, and the weapons between two shown ones. Each shown weapon hangs from its shown parent of
 * the lowest id. Roots go in the create recipes' order, then by id; a line's first child stays on its row, each other
 * takes the row after the last the line before it used.
 */
final class ZaxTreeModel {
    static final int NONE = -1, ROWS = 7, COLUMNS = 7, MOST_ROWS = 1024, MOST_DEPTH = 32;   // (0.4.57c: an armour part has hundreds of lines)
    static final int FORGE = 0, UPGRADE = 1;
    static final int FIRST_CLASS = 7, CLASSES = 14, LIGHT_BOWGUN = 11, HEAVY_BOWGUN = 12;
    /** (0.4.57c) The armour parts' types (1 body ... 5 head): their tree joins each look's pieces, low rank to G, and
     *  nothing upgrades into anything (only Crear). */
    static final int FIRST_ARMOR = 1, LAST_ARMOR = 5;
    boolean armor() { return type >= FIRST_ARMOR && type <= LAST_ARMOR; }
    /** (0.4.57d) The palico's gear (the engine's 30 + its kind: 30 armour, 31 helms, 32 weapons): the game's own list
     *  of Forjar equipo camar., placed as an armour part's single pieces (each rarity's on lines of seven); the game's
     *  list makes them. */
    static final int FIRST_PALICO = 30, LAST_PALICO = 32;
    boolean palico() { return type >= FIRST_PALICO && type <= LAST_PALICO; }
    /** (0.4.58) The Smithy's layered gear screen's looks: single pieces, placed by rarity whatever their type. */
    boolean pack;
    /** Pieces that upgrade into nothing, placed by rarity on lines (armour, the palico's, the looks). */
    boolean pieces() { return armor() || palico() || pack; }
    /** (0.4.57d) Opened from Perfeccionamiento on the weapon chosen in its box (`fixed`): A on it goes on to the game's
     *  own choices of honing. */
    boolean hone;
    // a cell of the window: what it holds
    static final int V_NODE = 0x001, V_LINK = 0x002, V_UPPER = 0x004, V_LOWER = 0x008, V_WORN = 0x010, V_NEW = 0x020,
                     V_LINK_LIT = 0x040, V_UPPER_LIT = 0x080, V_LOWER_LIT = 0x100, V_FORGE = 0x200, V_BOX = 0x400;
    static final int NO_ELEMENT = -1, ELEMENT_HIDDEN = 0x80;
    private static final int[] ELEMENT_ICON = {0, 1, 3, 4, 2};  // the record's fire, water, thunder, dragon, ice

    static final class Weapon {
        int id, rarity, attack, affinity, element, elementValue, status, statusValue, slots, price, flags, owned,
            upgradable, forgePrice, recipeState;
        String name = "";
        int[] kids = new int[0];
        int[] create;       // item, count, item, count...; null: no create recipe
        int[] upgrade;      // the same for the upgrade into it; null: none read
        int parent = NONE, row = NONE, column;
        boolean shown, lit, reaches, child, payUpgrade;
        boolean worn() { return (flags & 1) != 0; }
        boolean had() { return (flags & 2) != 0; }
        boolean recipe() { return (flags & 4) != 0; }
        boolean fresh() { return (flags & 8) != 0; }
        boolean upgradeKnown() { return (flags & 16) != 0; }
        boolean honable() { return (flags & 32) != 0; }   // (0.4.57d) Perfeccionamiento takes it
        boolean listed() { return recipe() && (recipeState & 0x10) == 0; }
        boolean payForge() { return recipe() && recipeState == 0; }
        boolean payable() { return payForge() || payUpgrade; }
    }

    static final class View {
        final int[][] id = new int[ROWS][COLUMNS], bits = new int[ROWS][COLUMNS];
        final boolean[] alt = new boolean[ROWS];
        int rows;  // the rows of the tree the window holds
    }

    int type, count, money;
    boolean melee, can;
    Weapon[] w = new Weapon[0];
    final Map<Integer, Integer> held = new HashMap<>();
    final Map<Integer, String> items = new HashMap<>();
    int[] recipeOrder = new int[0];
    int rows, columns, cursor = NONE, top, left, remember;
    /** (0.4.57c) Opened from Upgrade on a box copy: that weapon (the tree opens on it), NONE otherwise. */
    int fixed = NONE;
    private int loneRow, loneCount, loneRarity;

    Weapon get(int id) { return id >= 0 && id < w.length ? w[id] : null; }

    /** The attack the game shows: the record's (its true attack) times the class's multiplier. */
    static int shownAttack(int type, int attack) {
        double m;
        switch (type) {
            case 7: m = 4.8; break;
            case 8: case 17: m = 1.4; break;
            case 9: case 18: m = 5.2; break;
            case 10: case 15: m = 2.3; break;
            case 13: m = 3.3; break;
            case 14: m = 5.4; break;
            case 19: m = 3.1; break;
            case 20: m = 3.6; break;
            case 12: m = 1.5; break;
            case 11: m = 1.3; break;
            case 16: m = 1.2; break;
            default: m = 1;
        }
        return (int) Math.round(attack * m);
    }

    /** The class as the engine wrote it (TreeRead's lines), read, discovered and placed. Null: not a reading. */
    static ZaxTreeModel parse(String text) {
        if (text == null || !text.startsWith("T ")) return null;
        ZaxTreeModel m = new ZaxTreeModel();
        try {
            for (String line : text.split("\n")) {
                if (line.length() < 2) continue;
                int tab = line.indexOf('\t');
                String[] f = (tab < 0 ? line : line.substring(0, tab)).split(" ");
                String name = tab < 0 ? "" : line.substring(tab + 1);
                switch (line.charAt(0)) {
                    case 'T':
                        m.type = n(f, 1); m.melee = n(f, 2) != 0; m.count = n(f, 3); m.money = n(f, 4); m.can = n(f, 5) != 0;
                        m.w = new Weapon[Math.max(0, Math.min(m.count, 4096))];
                        break;
                    case 'W': {
                        int id = n(f, 1);
                        if (id <= 0 || id >= m.w.length) break;
                        Weapon x = new Weapon();
                        x.id = id; x.rarity = Math.max(0, Math.min(9, n(f, 2))); x.attack = n(f, 3); x.affinity = n(f, 4);
                        x.element = n(f, 5); x.elementValue = n(f, 6); x.status = n(f, 7); x.statusValue = n(f, 8);
                        x.slots = n(f, 9); x.price = n(f, 10); x.flags = n(f, 11); x.owned = n(f, 12); x.upgradable = n(f, 13);
                        x.forgePrice = n(f, 14); x.recipeState = n(f, 15); x.name = name;
                        m.w[id] = x;
                        break;
                    }
                    case 'C': { Weapon x = m.get(n(f, 1)); if (x != null) x.create = rest(f); break; }
                    case 'U': { Weapon x = m.get(n(f, 1)); if (x != null) x.upgrade = rest(f); break; }
                    case 'K': { Weapon x = m.get(n(f, 1)); if (x != null) x.kids = rest(f); break; }
                    case 'O': m.recipeOrder = restFrom(f, 1); break;
                    case 'F': m.fixed = n(f, 1); break;
                    case 'H': m.hone = true; break;
                    case 'Q': m.pack = true; break;
                    case 'I': m.held.put(n(f, 1), n(f, 2)); m.items.put(n(f, 1), name); break;
                    default: break;
                }
            }
        } catch (RuntimeException broken) {
            return null;
        }
        m.build();
        return m;
    }
    private static int n(String[] f, int i) { return i < f.length ? Integer.parseInt(f[i]) : 0; }
    private static int[] rest(String[] f) { return restFrom(f, 2); }
    private static int[] restFrom(String[] f, int from) {
        int[] out = new int[Math.max(0, f.length - from)];
        for (int i = 0; i < out.length; i++) out[i] = Integer.parseInt(f[from + i]);
        return out;
    }

    private void build() {
        if (pieces()) for (Weapon x : w) if (x != null) { x.upgradable = 0; x.upgrade = null; }  // (no piece upgrades)
        for (Weapon x : w) {  // (the engine names only real children; a line may name one twice)
            if (x == null) continue;
            int[] kept = new int[x.kids.length];
            int k = 0;
            for (int kid : x.kids) if (get(kid) != null && kid != x.id) kept[k++] = kid;
            x.kids = java.util.Arrays.copyOf(kept, k);
            for (int kid : x.kids) w[kid].child = true;
        }
        for (Weapon x : w) {  // a weapon a copy in the box upgrades into, with the money and its materials
            if (x == null || x.upgradable <= 0) continue;
            for (int kid : x.kids) if (!w[kid].payUpgrade && upgradePaid(w[kid])) w[kid].payUpgrade = true;
        }
        discover();
        place();
        start();
    }

    boolean heldAll(int[] pairs) {
        if (pairs == null) return true;
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            Integer have = held.get(pairs[i]);
            if (pairs[i] != 0 && (have == null ? 0 : have) < pairs[i + 1]) return false;
        }
        return true;
    }
    boolean upgradePaid(Weapon x) { return money >= x.price && heldAll(x.upgrade); }
    /** A copy of a weapon that upgrades into `id` is in the box (not a customized one). */
    boolean hasCopy(int id) {
        for (Weapon x : w) {
            if (x == null || x.upgradable <= 0) continue;
            for (int kid : x.kids) if (kid == id) return true;
        }
        return false;
    }
    /** The weapon a copy of which upgrades into `id` (the first that has one), or NONE. */
    int copyOf(int id) {
        for (Weapon x : w) {
            if (x == null || x.upgradable <= 0) continue;
            for (int kid : x.kids) if (kid == id) return x.id;
        }
        return NONE;
    }
    /** What the screen shows for `id` and its button buys: the upgrade when a copy of a parent is in the box and the
     *  upgrade can be paid, or it has no create recipe, or that recipe cannot be paid; else the create recipe. */
    int choice(int id) {
        Weapon x = get(id);
        if (x == null || !x.recipe()) return UPGRADE;
        if (x.payUpgrade || (!x.payForge() && hasCopy(id))) return UPGRADE;
        return FORGE;
    }
    boolean bothWays(int id) { Weapon x = get(id); return x != null && x.listed() && hasCopy(id); }
    boolean canBuy(int id, int way) {
        Weapon x = get(id);
        if (x == null) return false;
        return way == FORGE ? x.payForge() : hasCopy(id) && upgradePaid(x);
    }
    int priceOf(int id, int way) { Weapon x = get(id); return x == null ? 0 : way == FORGE ? x.forgePrice : x.price; }

    /** The icon of the weapon's element or status (0 fire, water, ice, thunder, dragon, poison, paralysis, sleep,
     *  8 blast), with ELEMENT_HIDDEN when it needs Awaken; NO_ELEMENT: none (a bowgun's panel has no element row). */
    int elementOf(int id) {
        Weapon x = get(id);
        if (x == null || type == LIGHT_BOWGUN || type == HEAVY_BOWGUN) return NO_ELEMENT;
        if (x.element >= 1 && x.element <= 5) return ELEMENT_ICON[x.element - 1] | (x.elementValue < 0 ? ELEMENT_HIDDEN : 0);
        if (x.status >= 1 && x.status <= 4) return (4 + x.status) | (x.statusValue < 0 ? ELEMENT_HIDDEN : 0);
        return NO_ELEMENT;
    }

    // ── discovered and placed ────────────────────────────────────────────────────────────────────────────────────
    private boolean grow(boolean known) {
        boolean grown = false;
        for (boolean more = true; more;) {
            more = false;
            for (Weapon x : w) {
                if (x == null || !x.shown) continue;
                for (int kid : x.kids) {
                    Weapon c = w[kid];
                    if (c.shown || !(known ? c.upgradeKnown() : c.reaches)) continue;
                    c.shown = true;
                    more = grown = true;
                }
            }
        }
        return grown;
    }
    private void markReaches() {
        for (Weapon x : w) if (x != null) x.reaches = x.shown;
        for (boolean more = true; more;) {
            more = false;
            for (Weapon x : w) {
                if (x == null || x.reaches) continue;
                for (int kid : x.kids) if (w[kid].reaches) { x.reaches = true; more = true; break; }
            }
        }
    }
    private void discover() {
        for (Weapon x : w) {
            if (x == null) continue;
            if (x.listed()) x.shown = true;
            if (x.had()) {
                x.shown = true;
                for (int kid : x.kids) w[kid].shown = true;
            }
        }
        for (boolean more = true; more;) {
            grow(true);
            markReaches();
            more = grow(false);  // (what came between may lead to more known upgrades)
        }
        for (Weapon x : w) {
            if (x == null || !x.shown) continue;
            for (int kid : x.kids) if (w[kid].shown && w[kid].parent == NONE) w[kid].parent = x.id;
        }
    }
    private List<Integer> kidsOf(int id) {
        List<Integer> out = new ArrayList<>();
        for (int kid : w[id].kids) if (w[kid].parent == id && w[kid].row == NONE) out.add(kid);
        return out;
    }
    private int placeLine(int id, int row, int column, int depth) {
        w[id].row = row;
        w[id].column = column;
        if (column + 1 > columns) columns = column + 1;
        int last = row;
        if (depth >= MOST_DEPTH) return last;
        int placed = 0;
        for (int kid : kidsOf(id)) {
            if (w[kid].row != NONE) continue;  // (named twice by the record: placed already)
            int at = placed++ > 0 ? last + 1 : row;
            if (at >= MOST_ROWS) break;
            last = placeLine(kid, at, column + 1, depth + 1);
        }
        return last;
    }
    private void placeRoot(int id) {
        Weapon x = get(id);
        if (x == null || !x.shown || x.parent != NONE || x.row != NONE || rows >= MOST_ROWS) return;
        if (!kidsOf(id).isEmpty()) {
            loneRow = NONE;
            rows = placeLine(id, rows, 0, 0) + 1;
        } else if (loneRow != NONE && (pieces() ? loneCount < COLUMNS && x.rarity == loneRarity : loneCount < 1)) {
            // (the design packs one childless root a row; an armour part, whose looks are mostly one piece, as many as
            // the window shows of one rarity: hundreds of pieces in a few dozen lines)
            x.row = loneRow;
            x.column = loneCount++;
            if (x.column + 1 > columns) columns = x.column + 1;
        } else {
            loneRow = rows++;
            loneCount = 1;
            loneRarity = x.rarity;
            x.row = loneRow;
            x.column = 0;
            if (columns == 0) columns = 1;
        }
    }
    private void place() {
        loneRow = NONE; loneCount = 0;
        rows = columns = 0;
        for (int id : recipeOrder) placeRoot(id);
        for (int id = 0; id < w.length; id++) placeRoot(id);
    }

    // ── the cursor ───────────────────────────────────────────────────────────────────────────────────────────────
    /** The placed node of `row` nearest to `column` (the left one of two as near), or NONE. */
    int nearest(int row, int column) {
        int best = NONE, gap = 0x100;
        for (Weapon x : w) {
            if (x == null || x.row != row) continue;
            int d = Math.abs(x.column - column);
            if (d < gap || (d == gap && x.column < w[best].column)) { best = x.id; gap = d; }
        }
        return best;
    }
    /** The node of the cursor's row before (way < 0) or after it, or NONE. */
    int beside(int way) {
        Weapon c = get(cursor);
        if (c == null) return NONE;
        int best = NONE;
        for (Weapon x : w) {
            if (x == null || x.row != c.row || x.column == c.column || (way < 0) != (x.column < c.column)) continue;
            if (best == NONE || (way < 0 ? x.column > w[best].column : x.column < w[best].column)) best = x.id;
        }
        return best;
    }
    private void follow() {
        Weapon x = get(cursor);
        if (x == null) return;
        if (x.row < top) top = x.row; else if (x.row >= top + ROWS) top = x.row - ROWS + 1;
        if (x.column < left) left = x.column; else if (x.column >= left + COLUMNS) left = x.column - COLUMNS + 1;
    }
    private void light() {
        for (Weapon x : w) if (x != null) x.lit = false;
        int id = cursor;
        for (int steps = 0; steps < w.length && id != NONE; steps++) {
            w[id].lit = true;
            id = w[id].parent;
        }
    }
    private void start() {
        cursor = NONE;
        for (Weapon x : w) if (x != null && x.row != NONE && x.worn()) { cursor = x.id; break; }
        if (cursor == NONE) for (Weapon x : w) if (x != null && x.row != NONE && x.owned > 0) { cursor = x.id; break; }
        if (cursor == NONE) cursor = nearest(0, 0);
        if (cursor == NONE) return;
        remember = w[cursor].column;
        top = left = 0;
        follow();
        light();
    }
    /** The cursor on `id` (a placed weapon). */
    boolean select(int id) {
        Weapon x = get(id);
        if (x == null || x.row == NONE) return false;
        cursor = id;
        remember = x.column;
        follow();
        light();
        return true;
    }
    /** The cursor a row up (-1) or down (1), or a node left (-1) or right (1). False: nowhere to go. */
    boolean move(int rowsBy, int nodesBy) {
        Weapon c = get(cursor);
        if (c == null) return false;
        if (rowsBy != 0) {
            for (int row = c.row + rowsBy; row >= 0 && row < rows; row += rowsBy) {
                int id = nearest(row, remember);
                if (id == NONE) continue;
                cursor = id;
                follow();
                light();
                return true;
            }
            return false;
        }
        int id = beside(nodesBy);
        return id != NONE && select(id);
    }
    /** (0.4.57) The cursor `by` rows up or down as the original's keys move it: to the row that far, within the tree
     *  (a held key takes several rows a step), on its node nearest to the column kept. False: it stays. */
    boolean moveRows(int by) {
        Weapon c = get(cursor);
        if (c == null || rows <= 0) return false;
        int row = Math.max(0, Math.min(rows - 1, c.row + by));
        if (row == c.row) return false;
        int id = nearest(row, remember);
        if (id == NONE) return false;
        cursor = id;
        follow();
        light();
        return true;
    }
    /** (0.4.57) The cursor a node left or right as the original's keys move it: left of the row's first node is the
     *  weapon it comes from. False: it stays. */
    boolean moveSide(int way) {
        Weapon c = get(cursor);
        if (c == null) return false;
        int id = beside(way);
        if (id == NONE && way < 0) id = c.parent;
        return id != NONE && select(id);
    }
    /** (0.4.57) The cursor where the original's tree opens: on the box copy chosen in Upgrade (0.4.57c), else on the
     *  weapon worn, else on the first. */
    void startAsOriginal() {
        int at = NONE;
        for (Weapon x : w) if (x != null && x.row != NONE && x.worn()) at = x.id;
        Weapon chosen = get(fixed);
        if (chosen != null && chosen.row != NONE) at = fixed;
        if (at == NONE) at = nearest(0, 0);
        if (at == NONE) return;
        top = left = 0;
        select(at);
    }
    /** The window moved by rows and columns, kept within the tree. True when it moved. */
    boolean scroll(int rowsBy, int columnsBy) {
        int t = Math.max(0, Math.min(top + rowsBy, Math.max(0, rows - ROWS)));
        int l = Math.max(0, Math.min(left + columnsBy, Math.max(0, columns - COLUMNS)));
        boolean moved = t != top || l != left;
        top = t; left = l;
        return moved;
    }
    /** After a new reading of the same class: the cursor and the window where they were, when they still can be. */
    void keep(ZaxTreeModel before) {
        if (before == null || before.type != type) return;
        if (fixed == NONE) fixed = before.fixed;   // (0.4.57d: a reading again keeps where the tree came from)
        hone |= before.hone;
        Weapon x = get(before.cursor);
        cursor = x != null && x.row != NONE ? before.cursor : nearest(0, 0);
        if (cursor == NONE) return;
        remember = w[cursor].column;
        top = Math.max(0, Math.min(before.top, Math.max(0, rows - ROWS)));
        left = Math.max(0, Math.min(before.left, Math.max(0, columns - COLUMNS)));
        follow();
        light();
    }

    /** The window's cells: their nodes, links and trunks, lit or not. */
    View view() {
        View v = new View();
        for (int[] row : v.id) java.util.Arrays.fill(row, NONE);
        boolean[] root = new boolean[ROWS];
        int trees = 0;  // the trees begun above the window
        for (Weapon x : w) {
            if (x == null || x.row == NONE) continue;
            int r = x.row - top, c = x.column - left;
            if (x.column == 0 && x.parent == NONE) {
                if (r >= 0 && r < ROWS) root[r] = true; else if (x.row < top) trees++;
            }
            if (r >= 0 && r < ROWS && c >= 0 && c < COLUMNS) {
                v.id[r][c] = x.id;
                v.bits[r][c] |= V_NODE | (x.worn() ? V_WORN : x.owned > 0 ? V_BOX : 0) | (x.fresh() ? V_NEW : 0)
                                | (x.recipe() ? V_FORGE : 0);
                if (x.parent != NONE) v.bits[r][c] |= x.lit ? V_LINK | V_LINK_LIT : V_LINK;
            }
            if (x.parent == NONE || x.row <= w[x.parent].row) continue;
            // a later child: the trunk from its parent's row down to its own
            int from = Math.max(w[x.parent].row, top), to = Math.min(x.row, top + ROWS - 1);
            for (int row = from; row <= to; row++) {
                int half = row == w[x.parent].row ? V_LOWER : row == x.row ? V_UPPER : V_UPPER | V_LOWER;
                int cc = x.column - left;
                if (cc >= 0 && cc < COLUMNS) v.bits[row - top][cc] |= x.lit ? half | half << 5 : half;
            }
        }
        for (int r = 0; r < ROWS; r++) {
            if (root[r]) trees++;
            v.alt[r] = ((trees + 1) & 1) != 0;
        }
        v.rows = Math.max(0, Math.min(ROWS, rows - top));
        return v;
    }
}
