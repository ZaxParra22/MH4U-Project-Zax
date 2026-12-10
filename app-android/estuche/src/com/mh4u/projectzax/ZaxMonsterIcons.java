// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

/**
 * (0.2.0-beta, Zax: «considera a todos los monstruos ya que eso se cambia según el monstruo es visto»; «según la base de
 * datos del juego agrégalo»; «investiga en red todos los monstruos del juego») Which icon of the game's monster sheet each
 * monster has, for the «Cámara de objetivo» button. The monster by its number in the game's own monster table (the row the
 * engine reads, GameState::target_kind: the game's list of its monsters, 0 none, 1 Rathian, 2 Rathalos... 122), the icon
 * by its place in the sheet (14 a row, 36 pixels each in the game's 512-pixel sheet). Only numbers: the pictures are the
 * player's own (ZaxPackIcons), never in the APK. A player's file «iconos-monstruos.txt» beside the sheet corrects any of
 * them without a new APK. Plain Java (tests-java/iconos).
 */
final class ZaxMonsterIcons {
    private ZaxMonsterIcons() {}

    /** The sheet: 14 icons a row, 36 pixels each in the game's 512-pixel picture (a pack's may be larger: 2048 at 4x). */
    static final int COLUMNS = 14, CELL = 36, SHEET = 512;
    /** The sheet's «?» (its first place): no monster chosen. */
    static final int NONE = 0;
    /** The sheet's dark «?» monster: a monster the sheet has no icon of (Fatalis, Gogmazios), or one not in the list. */
    static final int UNKNOWN = 169;
    /** The game's numbers this list covers (0-122). */
    static final int KINDS = 123;

    // By the game's number of the monster, its icon in the sheet (-1: not a monster to show: none, rocks, a dummy).
    // Some monsters are two in the game's list (Dalamadur and Shah Dalamadur: the head and the tail, each its own icon).
    private static final int[] CELL_OF = {
        -1,   1,   4,   2,   5,   3,   6,  14,  15,  16,  // 0 (none), Rathian, Rathalos, Pink Rathian, Azure Rathalos, Gold Rathian, Silver Rathalos, Yian Kut-Ku, Blue Yian Kut-Ku, Gypceros
        17,  18,  19,  28,  29,  30,  31,  32,  33,  34,  // 10 Purple Gypceros, Tigrex, Brute Tigrex, Gendrome, Iodrome, Great Jaggi, Velocidrome, Congalala, Emerald Congalala, Rajang
        43,  44,  45,  46, 142,  47,  48,  56,  57,  58,  // 20 Kecha Wacha, Tetsucabra, Zamtrios, Najarala, Dalamadur, Seltas, Seltas Queen, Nerscylla, Gore Magala, Shagaru Magala
        59,  60,  62,  70,  71,  72,  73,  74,  75,  76,  // 30 Yian Garuga, Kushala Daora, Teostra, Akantor, Kirin, Oroshi Kirin, Khezu, Red Khezu, Basarios, Ruby Basarios
        84,  85,  86,  87,  88,  42,  89,  90,  98,  99,  // 40 Gravios, Black Gravios, Deviljho, Savage Deviljho, Brachydios, Furious Rajang, Dah'ren Mohran, Lagombi, Zinogre, Stygian Zinogre
       100, 101, 102, 103, 104, 112, 113, 114, 115, 116,  // 50 Gargwa, Rhenoplos, Aptonoth, Popo, Slagtoth, Slagtoth (brown), Jaggi, Jaggia, Velociprey, Genprey
       117, 118, 126, 127, 128, 129, 130, 131, 132, 132,  // 60 Ioprey, Remobra, Delex, Conga, Kelbi, Felyne, Melynx, Altaroth, Bnahabra, Bnahabra
       132, 132, 140, 141, 141, 141, 141, 169, 169, 169,  // 70 Bnahabra, Bnahabra, Zamite, Konchu (4), Fatalis (3: no icon in the sheet)
        20,  -1,  61, 143,  -1,  -1,  -1,  -1,   7, 169,  // 80 Molten Tigrex, (rock), Rusted Kushala Daora, Dalamadur (its tail), (rocks), Seregios, Gogmazios (no icon)
         8,   9,  10,  11,  12,  13,  21,  22,  23,  24,  // 90 Ash Kecha Wacha, Berserk Tetsucabra, Tigerstripe Zamtrios, Tidal Najarala, Desert Seltas, Desert Seltas Queen, Shrouded Nerscylla, Chaotic Gore Magala, Raging Brachydios, Diablos
        25,  26,  27,  35,  -1,  36,  37,  38,  39,  40,  // 100 Black Diablos, Monoblos, White Monoblos, Chameleos, (dummy), Cephadrome, Cephalos, Daimyo Hermitaur, Plum Daimyo Hermitaur, Hermitaur
        50,  51,  34,  86,  98,  84,  41, 169,  49,  24,  // 110 Shah Dalamadur, Shah Dalamadur (its tail), Apex Rajang, Apex Deviljho, Apex Zinogre, Apex Gravios, Ukanlos, Fatalis (no icon), Apceros, Apex Diablos
        11,  18,   7,                                     // 120 Apex Tidal Najarala, Apex Tigrex, Apex Seregios
    };

    /** The icon of the monster `kind` (the game's number), the player's corrections first (`fixes`, null none): -1 for
     *  none (no monster, or not one to show); UNKNOWN for a number past the list. */
    static int cellOf(int kind, int[] fixes) {
        if (kind < 0) return -1;
        if (fixes != null && kind < fixes.length && fixes[kind] >= -1) return fixes[kind];
        if (kind >= CELL_OF.length) return UNKNOWN;
        return CELL_OF[kind];
    }

    static int cellOf(int kind) { return cellOf(kind, null); }

    /** The icon's square in a sheet `width` pixels wide (512 the game's, 2048 a pack's at 4x): left, top, right, bottom,
     *  as the picture is upright. */
    static int[] rect(int cell, int width) {
        float k = width / (float) SHEET;
        int col = cell % COLUMNS, row = cell / COLUMNS;
        return new int[] {Math.round(col * CELL * k), Math.round(row * CELL * k), Math.round((col + 1) * CELL * k),
                          Math.round((row + 1) * CELL * k)};
    }

    /** The places of the sheet an icon can be (the sheet's 14 columns, its rows): false past them. */
    static boolean valid(int cell, int width, int height) {
        if (cell < 0) return false;
        int[] r = rect(cell, width);
        return r[2] <= width && r[3] <= height;
    }

    /** A player's corrections (iconos-monstruos.txt): a line «número=icono» or «número icono» each (the monster's number
     *  in the game's list, its place in the sheet; -1 shows none), «#» starts a note. The answer: by number, the icon
     *  (-2 where the file says nothing); null when it says nothing at all. */
    static int[] fixes(String text) {
        if (text == null) return null;
        int[] out = null;
        for (String line : text.split("\r?\n")) {
            int note = line.indexOf('#');
            if (note >= 0) line = line.substring(0, note);
            String[] parts = line.trim().split("[\\s=:;,]+");
            if (parts.length < 2) continue;
            try {
                int kind = Integer.parseInt(parts[0]), cell = Integer.parseInt(parts[1]);
                if (kind < 0 || kind > 255 || cell < -1 || cell >= 400) continue;
                if (out == null) {
                    out = new int[256];
                    java.util.Arrays.fill(out, -2);
                }
                out[kind] = cell;
            } catch (NumberFormatException notNumbers) {
                // (a line of words: left alone)
            }
        }
        return out;
    }
}
