// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * (0.4.51, Zax approved docs/propuestas/2026-11-25-nuestra-pantalla-menus.png) The player's own places for the menus the
 * game draws on the main screen: each block (the pieces of a menu that move together) moved, made larger or smaller,
 * or hidden, over the engine's own place for it. The game goes on drawing them, with its own art, and the finger goes
 * on touching them where they are (the engine maps it back with the same place: onescreen.cpp).
 *
 * Kept here for every profile (the profiles follow the weapon; a menu's place does not), as {"key": [mode, dx, dy,
 * scale]} with dx, dy in the game's own pixels (400 x 240), and given to the engine again at each start.
 */
final class ZaxMenuPlaces {
    private ZaxMenuPlaces() {}

    private static native void nativeSet(int key, int mode, float dx, float dy, float scale);
    private static native void nativeClear();
    private static native void nativeEdit(boolean on);
    private static native int[] nativeBlocks();
    /** (0.2.0-beta 132) A block's id in the engine's table (onescreen.json's: "town.bar", "ui409:ui409_ticket"…). */
    private static native String nativeBlockId(int block);
    /** (0.4.56) Where the game has its main screen in the window: {pixels a pixel of the game's screen x 1000 (across,
     *  down), left, top, right, bottom}, or null (an engine without it, or not there yet). */
    static int[] area() {
        try {
            int[] raw = nativeBlocks();
            return raw != null && raw.length >= 6 ? raw : null;
        } catch (UnsatisfiedLinkError older) {
            return null;
        }
    }

    static final int TABLE = 0, HIDDEN = 2;
    private static final String PREFS = "radial", KEY = "menuLugares", TAG = "zax-menu-places";
    private static final float MIN = 0.5f, MAX = 1.8f;

    static final class Place {
        int mode = TABLE;
        float dx, dy, scale = 1;
        boolean plain() { return mode == TABLE && dx == 0 && dy == 0 && scale == 1; }
    }
    private static final java.util.Map<Integer, Place> places = new java.util.HashMap<>();
    private static boolean loaded, given, retired;
    /** (ZaxFormato) the places are kept as on the base's picture (536 pixels across) and given in this phone's. */
    private static float formato = 1f;
    private static final int RETIRED_TOUCH_SCREEN = 0x5A415801;

    /** The kept places, read once and given to the engine once (asked again until the engine is there to take them). */
    static synchronized void load(Context c) {
        if (!loaded) {
            loaded = true;
            formato = ZaxFormato.escalaMenus(c);
            try {
                JSONObject all = new JSONObject(c.getSharedPreferences(PREFS, 0).getString(KEY, "{}"));
                for (java.util.Iterator<String> keys = all.keys(); keys.hasNext();) {
                    String name = keys.next();
                    JSONArray v = all.optJSONArray(name);
                    if (v == null || v.length() < 4) continue;
                    Place p = new Place();
                    p.mode = v.optInt(0) == HIDDEN ? HIDDEN : TABLE;
                    // (ZaxFormato) a narrower picture than the base's: the whole layout as the base's, made smaller in
                    // the same proportion, so the panels side by side still fit and nothing is cut; a wider one: the
                    // same panels, spread to its edges
                    p.dx = (float) v.optDouble(1, 0) * formato;
                    p.dy = (float) v.optDouble(2, 0) * Math.min(1f, formato);
                    p.scale = Math.max(MIN, Math.min(MAX, (float) v.optDouble(3, 1) * Math.min(1f, formato)));
                    // (132: a wider picture's places go past 400 pixels: up to 1024, the most a top screen has)
                    if (!Float.isFinite(p.dx) || !Float.isFinite(p.dy) || Math.abs(p.dx) > 1024 || Math.abs(p.dy) > 240) continue;
                    int key;
                    try { key = (int) Long.parseLong(name, 16); } catch (NumberFormatException bad) { continue; }
                    // (0.2.0-beta 133) the place of a function the app no longer has: dropped
                    if (key == RETIRED_TOUCH_SCREEN) { retired = true; continue; }
                    places.put(key, p);
                }
            } catch (JSONException ignored) {}
            // (0.2.0-beta 171) the common layouts' groups placed in the character creation (the black bar, the Accept /
            // Back plates) have keys of their own there now: what was set (in the creation) goes to those, and the
            // title's and the town's are their own again
            SharedPreferences sp = c.getSharedPreferences(PREFS, 0);
            if (!sp.getBoolean("menuLugaresCreacion171", false)) {
                for (int k : new int[]{0xAA4CB539, 0x5547DCD4, 0x2240EC42, 0xBB49BDF8, 0xDD4B85AF}) {
                    Place p = places.remove(k);
                    if (p != null && !places.containsKey(k ^ 0x5A0C0000)) places.put(k ^ 0x5A0C0000, p);
                }
                sp.edit().putBoolean("menuLugaresCreacion171", true).apply();
                retired = true;
            }
            if (retired) save(c);
        }
        if (given) return;
        try {
            nativeClear();
            for (java.util.Map.Entry<Integer, Place> e : places.entrySet()) {
                Place p = e.getValue();
                nativeSet(e.getKey(), p.mode, p.dx, p.dy, p.scale);
            }
            given = true;   // (once: the engine keeps them while the app lives)
        } catch (UnsatisfiedLinkError older) { /* (a launcher's process, an engine without it, or not loaded yet) */ }
    }

    private static synchronized void save(Context c) {
        JSONObject all = new JSONObject();
        try {
            for (java.util.Map.Entry<Integer, Place> e : places.entrySet()) {
                Place p = e.getValue();
                if (p.plain()) continue;
                all.put(Integer.toHexString(e.getKey()), new JSONArray().put(p.mode).put(p.dx / formato).put(p.dy / Math.min(1f, formato))
                        .put(Math.max(MIN, Math.min(MAX, p.scale / Math.min(1f, formato)))));
            }
        } catch (JSONException impossible) { throw new AssertionError(impossible); }
        c.getSharedPreferences(PREFS, 0).edit().putString(KEY, all.toString()).apply();
    }

    private static synchronized Place of(int key) {
        Place p = places.get(key);
        if (p == null) { p = new Place(); places.put(key, p); }
        return p;
    }

    private static void give(int key, Place p) {
        try { nativeSet(key, p.mode, p.dx, p.dy, p.scale); } catch (UnsatisfiedLinkError ignored) {}
    }

    /** How many blocks have a place of the player's. */
    static synchronized int changed(Context c) {
        load(c);
        int n = 0;
        for (Place p : places.values()) if (!p.plain()) n++;
        return n;
    }

    static boolean close(ZaxJuego game) {
        FrameLayout root = game.findViewById(android.R.id.content);
        View shown = root == null ? null : root.findViewWithTag(TAG);
        if (shown == null) return false;
        root.removeView(shown);
        return true;
    }

    static void show(ZaxJuego game) {
        close(game);
        load(game);
        ZaxMotorControls.suspenderEntrada(game);
        FrameLayout root = game.findViewById(android.R.id.content);
        if (root != null) root.addView(new Screen(game), new FrameLayout.LayoutParams(-1, -1));
    }

    /** One block as the engine gave it last: its key, its state (1 on the screen, 4 hidden by the player), its box. */
    private static final class Block {
        int key, state, left, top, right, bottom;
        int table = -1;   // (132) its block in the engine's table (for its name)
        boolean has(float x, float y) { return x >= left && x < right && y >= top && y < bottom; }
        int area() { return Math.max(1, right - left) * Math.max(1, bottom - top); }
    }

    /** (0.2.0-beta 132) A block's name for the panel: the town's pieces and the touch screen by what they are, the rest by
     *  the game's own layout and group («Menú ui409 · ticket»). */
    private static final java.util.Map<Integer, String> ids = new java.util.HashMap<>();
    static String name(int table) {
        if (table < 0) return ZaxLang.t("Bloque");
        String id = ids.get(table);
        if (id == null) {
            try { id = nativeBlockId(table); } catch (UnsatisfiedLinkError older) { id = ""; }
            if (id == null) id = "";
            ids.put(table, id);
        }
        switch (id) {
            // (158, Zax: «sigue pegado esos verdes de menú y búsqueda de cazador») the bar without its Menu button
            case "town.bar": return ZaxLang.t("Búsqueda de cazador (barra verde)");
            case "town.solo": return ZaxLang.t("Solo/multijugador (con el mapa abierto)");  // (0.0.5c: its own place)
            case "town.chat": return ZaxLang.t("Chat (modo local / en línea)");
            case "town.keys": return ZaxLang.t("Teclado (modo local / en línea)");
            case "info.board": return ZaxLang.t("Info de jugador: tablero");
            case "info.title": return ZaxLang.t("Info de jugador: título");
            case "info.cards": return ZaxLang.t("Info de jugador: tarjetas de jugador");
            // (0.0.7 prueba 392) the Arena's choice of equipment, in pieces
            case "arena.items": return ZaxLang.t("Arena: Objetos");
            case "arena.equipment": return ZaxLang.t("Arena: Equipo");
            case "arena.status": return ZaxLang.t("Arena: Estado");
            case "arena.skills": return ZaxLang.t("Arena: Habilidades");
            case "arena.weapon1": return ZaxLang.t("Arena: arma 1");
            case "arena.weapon2": return ZaxLang.t("Arena: arma 2");
            case "arena.weapon3": return ZaxLang.t("Arena: arma 3");
            case "arena.weapon4": return ZaxLang.t("Arena: arma 4");
            case "arena.weapon5": return ZaxLang.t("Arena: arma 5");
            case "town.help": return ZaxLang.t("Ayuda (botón morado)");  // (0.0.5c)
            case "town.menu": return ZaxLang.t("Menú (botón verde)");
            case "town.tabs": return ZaxLang.t("Pestañas (Tarjeta · Gestos · Amigos)");
            case "town.name": return ZaxLang.t("Nombre del pueblo");
            case "town.online": return ZaxLang.t("En línea / Sin conexión");
            case "town.buttons": return ZaxLang.t("Cazadores a sueldo");  // (153: the world map is its own piece)
            case "town.world": return ZaxLang.t("Mapa del mundo");
            case "bottom.panel": return ZaxLang.t("Menús de la pantalla inferior");  // (154)
            // (158, Zax: «quisiera poder mover sus iconos, el mapa, el fondo, el botón atrás») the world map's pieces
            // (162) each choice of the creation, its box with its icon
            case "create.opt1": return ZaxLang.t("Crear personaje: Nombre");
            case "create.opt2": return ZaxLang.t("Crear personaje: Sexo");
            case "create.opt3": return ZaxLang.t("Crear personaje: Piel");
            case "create.opt4": return ZaxLang.t("Crear personaje: Ropa");
            case "create.opt5": return ZaxLang.t("Crear personaje: Cara");
            case "create.opt6": return ZaxLang.t("Crear personaje: Rasgos");
            case "create.opt7": return ZaxLang.t("Crear personaje: Ojos");
            case "create.opt8": return ZaxLang.t("Crear personaje: Peinado");
            case "create.opt9": return ZaxLang.t("Crear personaje: Voz");
            // (166) the other screens' lists (Ropa's «Tipo 1…6»…), each box of its own, apart from the main's
            case "create.sub1": return ZaxLang.t("Lista de tipos: casilla") + " 1";
            case "create.sub2": return ZaxLang.t("Lista de tipos: casilla") + " 2";
            case "create.sub3": return ZaxLang.t("Lista de tipos: casilla") + " 3";
            case "create.sub4": return ZaxLang.t("Lista de tipos: casilla") + " 4";
            case "create.sub5": return ZaxLang.t("Lista de tipos: casilla") + " 5";
            case "create.sub6": return ZaxLang.t("Lista de tipos: casilla") + " 6";
            case "create.sub7": return ZaxLang.t("Lista de tipos: casilla") + " 7";
            case "create.sub8": return ZaxLang.t("Lista de tipos: casilla") + " 8";
            case "create.sub9": return ZaxLang.t("Lista de tipos: casilla") + " 9";
            case "ui415:ui415_l_botan_4": return ZaxLang.t("Tipos (cuadrícula de 16)");
            case "ui415:ui415_l_botan_5": return ZaxLang.t("Tipos (lista)");
            case "ui415:ui415_l_botan_iro": return ZaxLang.t("Cambiar color");
            case "ui415:ui415_l_botan_page": return ZaxLang.t("Página 1 / Página 2");
            case "ui415:ui415_l_sentaku_color": return ZaxLang.t("Color elegido");
            case "ui415:ui415_l_colorscale": return ZaxLang.t("Paleta de colores");
            case "ui415:ui415_l_syoki": return ZaxLang.t("Botón Reset");
            case "ui415:ui415_l_camera": return ZaxLang.t("Girar (cámara)");
            // (168) the Sexo screen's two cards, each of its own
            case "create.male": return ZaxLang.t("Sexo: Varón");
            case "create.female": return ZaxLang.t("Sexo: Mujer");
            // (161) the character creation's pieces
            case "ui800:ui800_l_top_icon": return ZaxLang.t("Crear personaje: opciones");
            case "ui800:ui800_l_midashi": return ZaxLang.t("Crear personaje: título");
            case "ui800:ui800_l_seibetsu": return ZaxLang.t("Crear personaje: sexo");
            case "ui800:ui800_l_hadairo": return ZaxLang.t("Crear personaje: color");
            case "ui800:ui800_l_kirikae": return ZaxLang.t("Crear personaje: cambiar");
            case "ui800:ui800_l_uraita_p": case "ui800:ui800_l_uraita_o": return ZaxLang.t("Crear personaje: fondo");
            case "ui802:ui802_l_player": return ZaxLang.t("Crear personaje: placa del cazador");
            case "ui802:ui802_l_otomo": return ZaxLang.t("Crear personaje: placa del camarada");
            case "ui802:ui802_l_kanban": return ZaxLang.t("Crear personaje: letrero");
            case "ui802:ui802_l_botan": return ZaxLang.t("Crear personaje: botón");
            case "ui811:ui811_setumei": return ZaxLang.t("Crear personaje: mensaje");
            case "ui811:ui811_system_button": return ZaxLang.t("Crear personaje: botones");
            case "panel.board": return ZaxLang.t("Mapa del mundo: fondo");
            case "panel.map": return ZaxLang.t("Mapa del mundo: mapa");
            case "panel.marks": return ZaxLang.t("Mapa del mundo: iconos");
            case "panel.buttons": return ZaxLang.t("Botón Atrás");
            // (155, Zax: los nombres técnicos «Menú ui409 · list») the quest counter's and the common pieces by what they are
            case "ui409:ui409_list": return ZaxLang.t("Lista de misiones");
            case "ui409:ui409_ticket": return ZaxLang.t("Niveles de misión");
            case "ui409:ui409_q_menu": return ZaxLang.t("Menú del puesto de misión");
            case "ui409:ui409_boad_haikei": return ZaxLang.t("Fondo del puesto de misión");
            case "ui409:ui409_hit_area_v": case "ui409:ui409_hit_area_l": case "ui409:ui409_hit_area_h":
            case "ui409:ui409_hit_area_list": return ZaxLang.t("Zona táctil del puesto de misión");
            case "ui006:ui006_page": return ZaxLang.t("Página (« 1/2 »)");
            // (169, Zax: «esos 2 botones de aceptar y atrás no se encuentran») each plate by its own name
            case "ui006:ui006_button00": return ZaxLang.t("Botón Aceptar / Sí");
            case "ui006:ui006_button01": return ZaxLang.t("Botón Atrás / No");
            case "ui006:ui006_button02": return ZaxLang.t("Botón Volver");
            case "ui006:ui006_left00": case "ui006:ui006_right00": return ZaxLang.t("Flechas de página");
            case "ui006:ui006_help00": case "ui006:ui006_help01": return ZaxLang.t("Barra negra (mensaje / descripción)");
            // (171) the dialogs and messages (lyt common ui015)
            case "ui015:ui015_YN_window": return ZaxLang.t("Diálogo Sí / No");
            case "ui015:ui015_YN_window_1": return ZaxLang.t("Diálogo (mensaje)");
            case "ui015:ui015_l_bg": return ZaxLang.t("Fondo oscuro del diálogo");
            case "ui015:ui015_loading": return ZaxLang.t("Cargando");
            case "town.plate": return ZaxLang.t("Letrero de abajo (lugar)");
            case "ui409:ui409_button_que00": case "ui409:ui409_button_que01":
                return ZaxLang.t("Rango alto / bajo (misiones)");
            case "ui422.map": return ZaxLang.t("Mapa del pueblo (rótulos e icono)");  // (133: they go with it)
            // (0.0.5c, Zax: «que todo sea independiente») the touch screen's pieces brought to the main one, each of its own
            case "ui002:ui002_custum": return ZaxLang.t("Personalizar paneles");
            case "ui002:ui002_seach": return ZaxLang.t("Posición de la búsqueda de cazador");
            default: break;
        }
        if (id.isEmpty()) return ZaxLang.t("Bloque") + " " + table;
        if (id.startsWith("group:")) return ZaxLang.t("Pieza") + " " + id.substring(6);  // (171) a group with no layout name
        // "ui409:ui409_ticket" → «Menú ui409 · ticket»; "ui011.list" → «Menú ui011 · list»
        String layout = id, part = "";
        int cut = id.indexOf(':') >= 0 ? id.indexOf(':') : id.indexOf('.');
        if (cut > 0) {
            layout = id.substring(0, cut);
            part = id.substring(cut + 1);
            if (part.startsWith(layout + "_")) part = part.substring(layout.length() + 1);
        }
        return ZaxLang.t("Menú") + " " + layout + (part.isEmpty() ? "" : " · " + part.replace('_', ' '));
    }

    /**
     * (0.2.0-beta 132, Zax approved docs/propuestas/2026-11-30-propuesta-A2-menus.png: «un panel como el del hub con un
     * slider para las dimensiones de cada elemento») The placing screen with the HUD editor's panel: below, the block
     * (chosen by touching it or from its list), its X · Y · size, the size's slider (50 to 180 %), Ocultar, Restablecer
     * and arrows of one pixel (held, they repeat); above, Restablecer todo · Cancelar · Listo. Each bar goes to the
     * corner where it covers no block (the one chosen above all), and fades while a block is dragged. The frames are
     * where the pieces are drawn (the engine's boxes, the town's pieces at the picture's right edge too); every block
     * moves over the whole picture, inside its safe area (dashed): the phone's cut-out and system bars, and a margin.
     * «Cancelar» leaves every place as it was when the screen opened.
     */
    private static final class Screen extends FrameLayout {
        private final ZaxJuego game;
        private final ZaxMenuTheme theme;
        private final Board board;
        private final LinearLayout tools, footer;
        private final TextView chooser, numbers;
        private final android.widget.SeekBar size;
        private final Button hide, reset;
        private final Button[] arrows = new Button[4];
        private final java.util.List<Block> blocks = new java.util.ArrayList<>();
        private final java.util.Map<Integer, Place> kept = new java.util.HashMap<>();   // (as they were: «Cancelar»)
        private float kx = 1, ky = 1;                 // the view's pixels per pixel of the game's screen
        private int areaLeft, areaTop, areaRight, areaBottom;   // where a block may be (the safe area), in the view
        private int pictureLeft, pictureTop, pictureRight, pictureBottom;   // the game's picture in the view
        private boolean areaKnown;
        private final android.graphics.drawable.GradientDrawable chooserFace = new android.graphics.drawable.GradientDrawable();
        private int selected;                         // a block's key, 0 none
        private float lastX, lastY;
        private boolean dragging, dirty, seekGuard;
        // (0.2.0-beta 165, Zax eligió A + B: «una cuadrícula en el panel para alinear bien… considerando medio, esquinas»)
        // the grid (the game's 8 pixels, its middle, thirds, the safe area's corners), the magnet (a dragged piece sticks
        // to the middle, the thirds, the margins, the other pieces' edges and centres, the same space as its neighbours,
        // or else the grid) and «Varias» (several pieces chosen, moved together, lined up or spread out)
        private boolean gridOn, magnetOn, several;
        private final java.util.LinkedHashSet<Integer> chosen = new java.util.LinkedHashSet<>();
        private final java.util.Map<Integer, int[]> startBoxes = new java.util.HashMap<>();
        private float downX, downY;
        private boolean moved, wasChosen;
        private final java.util.List<float[]> guides = new java.util.ArrayList<>();   // (x1, y1, x2, y2) orange
        private final java.util.List<Object[]> badges = new java.util.ArrayList<>();  // (x, y, text)
        private final Button gridButton, magnetButton, severalButton;
        // (0.2.0-beta 179, Zax: «cuando se oculten los botones, que aparezca una forma de volverlos a colocar») shown only
        // while this screen has hidden pieces: their list, to show one again (chosen, ready to place) or all of them
        private final Button hiddenButton;
        private int hiddenShown = -1;
        private final LinearLayout aligner;
        private final Runnable poll = new Runnable() {
            @Override public void run() { read(); postDelayed(this, 120); }
        };
        private final android.os.Handler repeat = new android.os.Handler(android.os.Looper.getMainLooper());

        Screen(ZaxJuego activity) {
            super(activity);
            game = activity;
            theme = ZaxMenuTheme.from(activity);
            setTag(TAG);
            setClickable(true);
            setFocusableInTouchMode(true);
            synchronized (ZaxMenuPlaces.class) {
                for (java.util.Map.Entry<Integer, Place> e : places.entrySet()) kept.put(e.getKey(), copy(e.getValue()));
            }
            board = new Board(activity);
            addView(board, new LayoutParams(-1, -1));

            tools = row();
            SharedPreferences prefs = activity.getSharedPreferences(PREFS, 0);
            gridOn = prefs.getBoolean("menuCuadricula", true);
            magnetOn = prefs.getBoolean("menuIman", true);
            gridButton = button("Cuadrícula", () -> {
                gridOn = !gridOn;
                game.getSharedPreferences(PREFS, 0).edit().putBoolean("menuCuadricula", gridOn).apply();
                update();
            });
            gridButton.setContentDescription(ZaxLang.t("Mostrar u ocultar la cuadrícula"));
            magnetButton = button("Imán", () -> {
                magnetOn = !magnetOn;
                game.getSharedPreferences(PREFS, 0).edit().putBoolean("menuIman", magnetOn).apply();
                update();
            });
            magnetButton.setContentDescription(ZaxLang.t("Pegar las piezas a la cuadrícula, al centro, a los márgenes y a las otras piezas"));
            severalButton = button("Varias", () -> {
                several = !several;
                chosen.clear();
                if (several && selected != 0) chosen.add(selected);
                update();
                placeBars();
            });
            severalButton.setContentDescription(ZaxLang.t("Elegir varias piezas para moverlas, alinearlas o repartirlas"));
            gridButton.setCompoundDrawablesRelative(new Glyph(Glyph.GRID, dp(18)), null, null, null);
            magnetButton.setCompoundDrawablesRelative(new Glyph(Glyph.MAGNET, dp(18)), null, null, null);
            severalButton.setCompoundDrawablesRelative(new Glyph(Glyph.SEVERAL, dp(18)), null, null, null);
            hiddenButton = button("Ocultos", this::chooseHidden);
            hiddenButton.setContentDescription(ZaxLang.t("Volver a mostrar las piezas ocultas de esta pantalla"));
            hiddenButton.setCompoundDrawablesRelative(new Glyph(Glyph.EYE, dp(18)), null, null, null);
            hiddenButton.setVisibility(GONE);
            for (Button b : new Button[]{gridButton, magnetButton, severalButton, hiddenButton}) {
                b.setCompoundDrawablePadding(dp(6));
                tools.addView(b, new LinearLayout.LayoutParams(-2, -1));
            }
            tools.addView(button("Restablecer todo", () -> {
                synchronized (ZaxMenuPlaces.class) { places.clear(); }
                try { nativeClear(); } catch (UnsatisfiedLinkError ignored) {}
                dirty = true;
                update();
            }), new LinearLayout.LayoutParams(-2, -1));
            tools.addView(button("Cancelar", this::cancel), new LinearLayout.LayoutParams(-2, -1));
            tools.addView(button("Listo", () -> close(game)), new LinearLayout.LayoutParams(-2, -1));
            addView(tools, new LayoutParams(-2, dp(50), Gravity.TOP | Gravity.START));

            footer = row();
            chooser = new TextView(activity);
            chooser.setTextColor(theme.foreground);
            chooser.setTextSize(14);
            chooser.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            chooser.setSingleLine(true);
            chooser.setEllipsize(android.text.TextUtils.TruncateAt.END);
            chooser.setGravity(Gravity.CENTER_VERTICAL);
            chooser.setPadding(dp(10), 0, dp(10), 0);
            chooser.setContentDescription(ZaxLang.t("Elegir el bloque"));
            chooser.setOnClickListener(v -> choose());
            footer.addView(chooser, new LinearLayout.LayoutParams(dp(190), dp(42)));
            numbers = new TextView(activity);
            numbers.setTextColor(theme.foreground);
            numbers.setTextSize(13);
            numbers.setSingleLine(true);
            numbers.setPadding(dp(10), 0, dp(8), 0);
            footer.addView(numbers, new LinearLayout.LayoutParams(-2, -2));
            size = new android.widget.SeekBar(activity);
            size.setMax(Math.round((MAX - MIN) * 100));
            size.setContentDescription(ZaxLang.t("Tamaño del bloque elegido"));
            theme.tint(size);
            size.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
                public void onProgressChanged(android.widget.SeekBar bar, int value, boolean user) {
                    if (user && !seekGuard) scaleTo(MIN + value / 100f);
                }
                public void onStartTrackingTouch(android.widget.SeekBar bar) {}
                public void onStopTrackingTouch(android.widget.SeekBar bar) { placeBars(); }
            });
            footer.addView(size, new LinearLayout.LayoutParams(dp(150), -2));
            hide = button("Ocultar", this::toggleHidden);
            hide.setContentDescription(ZaxLang.t("Ocultar o mostrar el bloque elegido en el juego"));
            footer.addView(hide, new LinearLayout.LayoutParams(-2, -1));
            reset = button("Restablecer", () -> {
                if (selected == 0) return;
                Place p = of(selected);
                p.mode = TABLE; p.dx = p.dy = 0; p.scale = 1;
                give(selected, p);
                dirty = true;
                update();
            });
            reset.setContentDescription(ZaxLang.t("Restablecer el bloque elegido"));
            footer.addView(reset, new LinearLayout.LayoutParams(-2, -1));
            String[] marks = {"←", "↑", "↓", "→"};
            String[] towards = {"izquierda", "arriba", "abajo", "derecha"};
            int[][] step = {{-1, 0}, {0, -1}, {0, 1}, {1, 0}};
            for (int i = 0; i < 4; i++) {
                final int k = i;
                Button b = button(marks[i], null);
                b.setContentDescription(ZaxLang.t("Mover un píxel hacia " + towards[i]));
                held(b, () -> nudge(step[k][0], step[k][1]));
                arrows[i] = b;
                footer.addView(b, new LinearLayout.LayoutParams(dp(44), -1));
            }
            addView(footer, new LayoutParams(-2, dp(50), Gravity.BOTTOM | Gravity.START));
            aligner = row();
            int[] kinds = {Glyph.LEFT, Glyph.CENTRE, Glyph.RIGHT, Glyph.TOP, Glyph.MIDDLE, Glyph.BOTTOM, Glyph.SPREAD};
            String[] says = {"Alinear a la izquierda", "Centrar", "Alinear a la derecha", "Alinear arriba", "Alinear al medio",
                             "Alinear abajo", "Repartir con el mismo espacio"};
            for (int i = 0; i < kinds.length; i++) {
                final int k = kinds[i];
                Button b = button(" ", () -> align(k));
                b.setText("");
                b.setCompoundDrawablesRelative(new Glyph(k, dp(22)), null, null, null);
                b.setPadding(dp(11), 0, dp(11), 0);
                b.setContentDescription(ZaxLang.t(says[i]));
                aligner.addView(b, new LinearLayout.LayoutParams(dp(46), -1));
            }
            aligner.setVisibility(GONE);
            addView(aligner, new LayoutParams(-2, dp(50), Gravity.TOP | Gravity.CENTER_HORIZONTAL));
            addOnAttachStateChangeListener(new OnAttachStateChangeListener() {
                @Override public void onViewAttachedToWindow(View v) {
                    ZaxMotorControls.syncVisibility(game, true);
                    try { nativeEdit(true); } catch (UnsatisfiedLinkError ignored) {}
                    post(poll);
                }
                @Override public void onViewDetachedFromWindow(View v) {
                    removeCallbacks(poll);
                    repeat.removeCallbacksAndMessages(null);
                    try { nativeEdit(false); } catch (UnsatisfiedLinkError ignored) {}
                    if (dirty) save(game);
                    ZaxMotorControls.syncVisibility(game, false);
                }
            });
            addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> { if (r - l != or - ol || b - t != ob - ot) placeBars(); });
            update();
        }

        private static Place copy(Place p) {
            Place c = new Place();
            c.mode = p.mode; c.dx = p.dx; c.dy = p.dy; c.scale = p.scale;
            return c;
        }

        /** «Cancelar»: every place as it was when the screen opened, given to the engine again, nothing kept. */
        private void cancel() {
            synchronized (ZaxMenuPlaces.class) {
                places.clear();
                for (java.util.Map.Entry<Integer, Place> e : kept.entrySet()) places.put(e.getKey(), copy(e.getValue()));
            }
            try {
                nativeClear();
                for (java.util.Map.Entry<Integer, Place> e : kept.entrySet()) {
                    Place p = e.getValue();
                    nativeSet(e.getKey(), p.mode, p.dx, p.dy, p.scale);
                }
            } catch (UnsatisfiedLinkError ignored) {}
            dirty = false;
            close(game);
        }

        private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }

        /** A bar as the HUD editor's: only as wide as its controls, see-through, rounded. */
        private LinearLayout row() {
            LinearLayout row = new LinearLayout(game);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(4), dp(4), dp(4), dp(4));
            android.graphics.drawable.GradientDrawable face = new android.graphics.drawable.GradientDrawable();
            face.setColor((theme.background & 0x00ffffff) | 0xd0000000);
            face.setCornerRadius(0);
            row.setBackground(face);
            return row;
        }

        private Button button(String label, Runnable action) {
            Button b = new Button(game);
            b.setStateListAnimator(null); b.setElevation(0); b.setMinWidth(0); b.setMinimumWidth(0);
            b.setMinHeight(dp(42)); b.setMinimumHeight(dp(42)); b.setPadding(dp(9), 0, dp(9), 0);
            b.setAllCaps(false);
            b.setIncludeFontPadding(false); b.setGravity(Gravity.CENTER); b.setMaxLines(1);
            boolean primary = label.equals("Listo");
            android.graphics.drawable.GradientDrawable face = new android.graphics.drawable.GradientDrawable();
            face.setColor(primary ? theme.foreground : theme.panel);
            face.setStroke(dp(1), primary ? theme.foreground : theme.line);
            face.setCornerRadius(0);
            b.setBackground(new android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(theme.ripple), face, null));
            b.setTextColor(primary ? theme.background : theme.foreground);
            b.setTextSize(label.length() == 1 ? 21 : 14);
            b.setText(label.length() == 1 ? label : ZaxLang.t(label));
            if (action != null) b.setOnClickListener(v -> action.run());
            return b;
        }

        /** An arrow: a step at once, then again while it is held (after 350 ms, ten a second). */
        private void held(Button b, Runnable step) {
            final Runnable[] again = new Runnable[1];
            again[0] = () -> { step.run(); repeat.postDelayed(again[0], 100); };
            b.setOnTouchListener((v, e) -> {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        v.setPressed(true);
                        step.run();
                        repeat.postDelayed(again[0], 350);
                        return true;
                    case MotionEvent.ACTION_UP: case MotionEvent.ACTION_CANCEL:
                        v.setPressed(false);
                        repeat.removeCallbacks(again[0]);
                        placeBars();
                        return true;
                    default: return true;
                }
            });
        }

        /** The engine's list of this moment (while the finger drags, the dragged block's box moves with it). */
        private void read() {
            int[] raw;
            try { raw = nativeBlocks(); } catch (UnsatisfiedLinkError older) { raw = null; }
            if (raw == null || raw.length < 6) return;
            kx = Math.max(0.05f, raw[0] / 1000f); ky = Math.max(0.05f, raw[1] / 1000f);
            // (132) the engine's list: the whole picture as the area (the wider one too) and seven numbers a block, the
            // seventh its block in the table; marked 2 in the header's seventh (an older engine: six and six)
            boolean seven = raw.length >= 7 && raw[6] == 2 && (raw.length - 7) % 7 == 0;
            int step = seven ? 7 : 6;
            pictureLeft = raw[2]; pictureTop = raw[3]; pictureRight = raw[4]; pictureBottom = raw[5];
            safeArea(raw[2], raw[3], raw[4], raw[5]);
            java.util.List<Block> now = new java.util.ArrayList<>();
            for (int i = seven ? 7 : 6; i + step - 1 < raw.length; i += step) {
                Block b = new Block();
                b.key = raw[i]; b.state = raw[i + 1];
                b.left = raw[i + 2]; b.top = raw[i + 3]; b.right = raw[i + 4]; b.bottom = raw[i + 5];
                if (seven) b.table = raw[i + 6];
                now.add(b);
            }
            if (dragging) {   // (the dragged blocks keep the box the finger gave them until the engine's catch up)
                for (Block b : now) {
                    Block mine = startBoxes.containsKey(b.key) ? block(b.key) : null;
                    if (mine != null) { b.left = mine.left; b.top = mine.top; b.right = mine.right; b.bottom = mine.bottom; }
                }
            }
            boolean changed = now.size() != blocks.size();
            blocks.clear();
            blocks.addAll(now);
            if (changed && !dragging) placeBars();
            update();
        }

        /** (132, Zax: «todos los elementos deben quedar dentro de los márgenes seguros») Where a block may go: the game's
         *  picture, less what the phone keeps for itself (its camera's cut-out and the system bars: the window's safe
         *  insets) and a margin of 6 dp from every edge. */
        private void safeArea(int left, int top, int right, int bottom) {
            int sl = 0, st = 0, sr = 0, sb = 0;
            android.view.WindowInsets insets = getRootWindowInsets();
            if (insets != null) {
                android.view.DisplayCutout cut = insets.getDisplayCutout();
                if (cut != null) { sl = cut.getSafeInsetLeft(); st = cut.getSafeInsetTop(); sr = cut.getSafeInsetRight(); sb = cut.getSafeInsetBottom(); }
            }
            int[] at = new int[2];
            getLocationInWindow(at);
            View window = getRootView();
            int ww = window != null && window.getWidth() > 0 ? window.getWidth() : getWidth();
            int wh = window != null && window.getHeight() > 0 ? window.getHeight() : getHeight();
            int m = dp(6);
            areaLeft = Math.max(left, sl - at[0]) + m;
            areaTop = Math.max(top, st - at[1]) + m;
            areaRight = Math.min(right, ww - sr - at[0]) - m;
            areaBottom = Math.min(bottom, wh - sb - at[1]) - m;
            if (areaRight - areaLeft < dp(40)) { areaLeft = left; areaRight = right; }
            if (areaBottom - areaTop < dp(40)) { areaTop = top; areaBottom = bottom; }
            areaKnown = true;
        }

        /** (132, Zax: «algunos no se pueden mover») How far a box may go by `d` along one axis inside [lo, hi]: never
         *  further out, always back in; a box larger than the area slides across it. Before, a box partly outside (the
         *  town's pieces, out at the picture's right edge past the console's 400 pixels that were the area) could not move
         *  at all, or only jumped. */
        static float allowed(float d, float boxLo, float boxHi, float lo, float hi) {
            float least = lo - boxLo, most = hi - boxHi;   // (inside: least <= 0 <= most)
            if (least > most) return Math.max(most, Math.min(least, d));   // (larger than the area: it slides over it)
            return Math.max(Math.min(0, least), Math.min(Math.max(0, most), d));
        }

        private Block block(int key) {
            for (Block b : blocks) if (b.key == key) return b;
            return null;
        }

        private void update() {
            Block b = selected == 0 ? null : block(selected);
            boolean on = b != null, hidden = on && b.state == 4;
            Place p = on ? of(selected) : null;
            size.setEnabled(on && !hidden); hide.setEnabled(on); reset.setEnabled(on);
            for (Button x : arrows) x.setEnabled(on && !hidden);
            for (View x : new View[]{size, hide, reset}) x.setAlpha(x.isEnabled() ? 1f : .4f);
            for (Button x : arrows) x.setAlpha(x.isEnabled() ? 1f : .4f);
            hide.setText(ZaxLang.t(hidden ? "Mostrar" : "Ocultar"));
            // (0.0.5c, Zax: «cuando no se seleccione ninguno estén escondidos… con todos los hubs») the block's bar only
            // while a block is chosen (or, with none in the game, to say how to bring one)
            int bar = on || blocks.isEmpty() ? VISIBLE : GONE;
            if (footer.getVisibility() != bar) { footer.setVisibility(bar); placeBarsLater(); }
            toggle(gridButton, gridOn); toggle(magnetButton, magnetOn); toggle(severalButton, several);
            int hiddenNow = 0;
            for (Block x : blocks) if (x.state == 4) hiddenNow++;
            if (hiddenNow != hiddenShown) {   // (the bar changes width: placed again)
                hiddenShown = hiddenNow;
                hiddenButton.setText(ZaxLang.t("Ocultos") + " " + hiddenNow);
                hiddenButton.setVisibility(hiddenNow > 0 ? VISIBLE : GONE);
                placeBarsLater();
            }
            chosen.removeIf(k -> block(k) == null);
            aligner.setVisibility(several && chosen.size() >= 2 ? VISIBLE : GONE);
            chooserFace.setColor(theme.panel);
            chooserFace.setStroke(dp(on ? 2 : 1), on ? 0xffffffff : theme.line);
            chooserFace.setCornerRadius(0);
            if (chooser.getBackground() != chooserFace) chooser.setBackground(chooserFace);
            if (blocks.isEmpty()) {
                chooser.setText(ZaxLang.t("Sin bloques") + "  ▾");
                numbers.setText(ZaxLang.t("Abre en el juego el menú que quieras colocar y vuelve aquí (sin mod de código y con la pantalla inferior oculta)."));
            } else if (!on) {
                chooser.setText(ZaxLang.t("Elige un bloque") + "  ▾");
                numbers.setText(ZaxLang.t("Toca un bloque y arrástralo."));
            } else {
                chooser.setText(name(b.table) + "  ▾");
                numbers.setText(hidden ? ZaxLang.t("Bloque oculto: «Mostrar» lo devuelve")
                        : "X " + Math.round(p.dx) + "   Y " + Math.round(p.dy) + "   " + Math.round(p.scale * 100) + " %");
            }
            if (on && !hidden) {
                seekGuard = true;
                size.setProgress(Math.round((p.scale - MIN) * 100));
                seekGuard = false;
            }
            board.invalidate();
        }

        /** The block's list, by name: the one chosen is framed in orange. */
        private void choose() {
            if (blocks.isEmpty()) return;
            android.widget.PopupMenu menu = new android.widget.PopupMenu(game, chooser);
            for (int i = 0; i < blocks.size(); i++) {
                Block b = blocks.get(i);
                menu.getMenu().add(0, i, i, name(b.table) + (b.state == 4 ? "  (" + ZaxLang.t("oculto") + ")" : ""));
            }
            menu.setOnMenuItemClickListener(item -> {
                int i = item.getItemId();
                if (i >= 0 && i < blocks.size()) { selected = blocks.get(i).key; update(); placeBars(); }
                return true;
            });
            menu.show();
        }

        /** (179) «Ocultos»: this screen's hidden pieces by name. One chosen is shown again and stays chosen, to place it;
         *  the first entry shows them all. */
        private void chooseHidden() {
            final java.util.List<Block> list = new java.util.ArrayList<>();
            for (Block b : blocks) if (b.state == 4) list.add(b);
            if (list.isEmpty()) return;
            android.widget.PopupMenu menu = new android.widget.PopupMenu(game, hiddenButton);
            menu.getMenu().add(0, 0, 0, ZaxLang.t("Mostrar todos") + " (" + list.size() + ")");
            for (int i = 0; i < list.size(); i++) menu.getMenu().add(0, i + 1, i + 1, name(list.get(i).table));
            menu.setOnMenuItemClickListener(item -> {
                int i = item.getItemId();
                for (int k = 0; k < list.size(); k++) {
                    if (i != 0 && i != k + 1) continue;
                    Block b = list.get(k);
                    Place p = of(b.key);
                    p.mode = TABLE;
                    give(b.key, p);
                    if (i != 0) selected = b.key;
                }
                dirty = true;
                update();
                placeBars();
                return true;
            });
            menu.show();
        }

        /** The block's centre from the middle of the game's screen, in the game's pixels. */
        private float[] centre(Block b) {
            float midX = (pictureLeft + pictureRight) / 2f, midY = (pictureTop + pictureBottom) / 2f;
            return new float[]{((b.left + b.right) / 2f - midX) / kx, ((b.top + b.bottom) / 2f - midY) / ky};
        }

        /** The chosen block at `next` (0.5 to 1.8) of its size, about its own centre, kept in the safe area. */
        private void scaleTo(float next) {
            Block b = selected == 0 ? null : block(selected);
            if (b == null || b.state == 4) return;
            Place p = of(selected);
            next = Math.max(MIN, Math.min(MAX, next));
            float k = next / p.scale;
            if (Math.abs(k - 1) < 1e-4f) return;
            // (about the block's own centre: the engine scales about the screen's, so the move makes up for it)
            float[] c = centre(b);
            p.dx = k * p.dx + (1 - k) * c[0];
            p.dy = k * p.dy + (1 - k) * c[1];
            p.scale = next;
            // its new box (the same centre), and back inside the safe area if it went out
            float cx = (b.left + b.right) / 2f, cy = (b.top + b.bottom) / 2f;
            float hw = (b.right - b.left) * k / 2f, hh = (b.bottom - b.top) * k / 2f;
            b.left = Math.round(cx - hw); b.right = Math.round(cx + hw); b.top = Math.round(cy - hh); b.bottom = Math.round(cy + hh);
            inside(b, p);
            give(selected, p);
            dirty = true;
            update();
        }

        /** A box past the safe area's edge goes back in (when it fits). */
        private void inside(Block b, Place p) {
            if (!areaKnown) return;
            float dx = 0, dy = 0;
            if (b.right - b.left <= areaRight - areaLeft) {
                if (b.left < areaLeft) dx = areaLeft - b.left; else if (b.right > areaRight) dx = areaRight - b.right;
            }
            if (b.bottom - b.top <= areaBottom - areaTop) {
                if (b.top < areaTop) dy = areaTop - b.top; else if (b.bottom > areaBottom) dy = areaBottom - b.bottom;
            }
            if (dx == 0 && dy == 0) return;
            p.dx += dx / kx; p.dy += dy / ky;
            b.left += Math.round(dx); b.right += Math.round(dx); b.top += Math.round(dy); b.bottom += Math.round(dy);
        }

        /** One pixel of the game's screen (an arrow), kept in the safe area. */
        private void nudge(int sx, int sy) {
            if (several && chosen.size() >= 2) {
                int[] u = union(moving());
                if (u == null) return;
                float dx = areaKnown ? allowed(sx * kx, u[0], u[2], areaLeft, areaRight) : sx * kx;
                float dy = areaKnown ? allowed(sy * ky, u[1], u[3], areaTop, areaBottom) : sy * ky;
                for (Block m : moving()) shift(m, dx, dy);
                dirty = true;
                update();
                return;
            }
            Block b = selected == 0 ? null : block(selected);
            if (b == null || b.state == 4) return;
            float dx = areaKnown ? allowed(sx * kx, b.left, b.right, areaLeft, areaRight) : sx * kx;
            float dy = areaKnown ? allowed(sy * ky, b.top, b.bottom, areaTop, areaBottom) : sy * ky;
            if (dx == 0 && dy == 0) return;
            Place p = of(selected);
            p.dx += dx / kx; p.dy += dy / ky;
            give(selected, p);
            b.left += Math.round(dx); b.right += Math.round(dx); b.top += Math.round(dy); b.bottom += Math.round(dy);
            dirty = true;
            update();
        }

        private void toggleHidden() {
            Block b = selected == 0 ? null : block(selected);
            if (b == null) return;
            Place p = of(selected);
            p.mode = b.state == 4 ? TABLE : HIDDEN;
            give(selected, p);
            dirty = true;
            update();
        }

        /** Each bar to the corner where it covers the least of the blocks (the chosen one above all), the panel first;
         *  where they tie, the place it has (no jumping back and forth). */
        private void placeBars() {
            // (0.0.5c review) the block's bar hidden (nothing chosen): only the top bar is placed, away from the blocks
            int[] top = {Gravity.TOP | Gravity.START, Gravity.TOP | Gravity.END, Gravity.BOTTOM | Gravity.END, Gravity.BOTTOM | Gravity.START};
            if (footer.getVisibility() != VISIBLE) {
                if (getWidth() > 0 && tools.getWidth() > 0) gravity(tools, best(tools, top, null));
                return;
            }
            if (getWidth() <= 0 || footer.getWidth() <= 0 || tools.getWidth() <= 0) { post(this::placeBarsLater); return; }
            int[] down = {Gravity.BOTTOM | Gravity.START, Gravity.BOTTOM | Gravity.END, Gravity.TOP | Gravity.START, Gravity.TOP | Gravity.END};
            int f = best(footer, down, null);
            android.graphics.Rect fr = rectFor(footer, f);
            int[] up = {Gravity.TOP | Gravity.START, Gravity.TOP | Gravity.END, Gravity.BOTTOM | Gravity.END, Gravity.BOTTOM | Gravity.START};
            int t = best(tools, up, fr);
            gravity(footer, f);
            gravity(tools, t);
        }
        private boolean laterPosted;
        private void placeBarsLater() { if (laterPosted) return; laterPosted = true; postDelayed(() -> { laterPosted = false; if (getWidth() > 0 && (footer.getWidth() > 0 || footer.getVisibility() != VISIBLE)) placeBars(); }, 60); }
        private int best(View bar, int[] gravities, android.graphics.Rect avoid) {
            int now = ((LayoutParams) bar.getLayoutParams()).gravity, chosen = gravities[0];
            long least = Long.MAX_VALUE;
            for (int g : gravities) {
                android.graphics.Rect r = rectFor(bar, g);
                long cost = 0;
                for (Block b : blocks) {
                    long o = overlap(r, b.left, b.top, b.right, b.bottom);
                    cost += b.key == selected ? 8 * o : o;
                }
                if (avoid != null) cost += 64L * overlap(r, avoid.left, avoid.top, avoid.right, avoid.bottom);
                if (cost < least || (cost == least && g == now)) { least = cost; chosen = g; }
            }
            return chosen;
        }
        private android.graphics.Rect rectFor(View bar, int gravity) {
            int m = dp(8), w = bar.getWidth(), h = bar.getHeight() > 0 ? bar.getHeight() : dp(50);
            int left = (gravity & Gravity.HORIZONTAL_GRAVITY_MASK) == Gravity.END ? getWidth() - m - w : m;
            int top = (gravity & Gravity.VERTICAL_GRAVITY_MASK) == Gravity.BOTTOM ? getHeight() - m - h : m;
            if (areaKnown) {   // (inside the safe area too: never under the camera's cut-out)
                left = (gravity & Gravity.HORIZONTAL_GRAVITY_MASK) == Gravity.END ? Math.min(left, areaRight - w) : Math.max(left, areaLeft);
                top = (gravity & Gravity.VERTICAL_GRAVITY_MASK) == Gravity.BOTTOM ? Math.min(top, areaBottom - h) : Math.max(top, areaTop);
            }
            return new android.graphics.Rect(left, top, left + w, top + h);
        }
        private static long overlap(android.graphics.Rect r, int l, int t, int rr, int b) {
            long w = Math.min(r.right, rr) - Math.max(r.left, l), h = Math.min(r.bottom, b) - Math.max(r.top, t);
            return w > 0 && h > 0 ? w * h : 0;
        }
        private void gravity(View bar, int g) {
            LayoutParams lp = (LayoutParams) bar.getLayoutParams();
            android.graphics.Rect r = rectFor(bar, g);
            int ml = (g & Gravity.HORIZONTAL_GRAVITY_MASK) == Gravity.END ? 0 : r.left;
            int mr = (g & Gravity.HORIZONTAL_GRAVITY_MASK) == Gravity.END ? getWidth() - r.right : 0;
            int mt = (g & Gravity.VERTICAL_GRAVITY_MASK) == Gravity.BOTTOM ? 0 : r.top;
            int mb = (g & Gravity.VERTICAL_GRAVITY_MASK) == Gravity.BOTTOM ? getHeight() - r.bottom : 0;
            if (lp.gravity == g && lp.leftMargin == ml && lp.rightMargin == mr && lp.topMargin == mt && lp.bottomMargin == mb) return;
            lp.gravity = g;
            lp.setMargins(ml, mt, mr, mb);
            bar.setLayoutParams(lp);
        }
        private void faint(boolean on) {
            float a = on ? .22f : 1f;
            if (tools.getAlpha() != a) { tools.setAlpha(a); footer.setAlpha(a); aligner.setAlpha(a); }
        }

        /** The toggles of the top bar: white when on, as «Listo» (black and white, no colour). */
        private void toggle(Button b, boolean on) {
            if (Boolean.valueOf(on).equals(b.getTag())) return;   // (drawn again only when it changes)
            b.setTag(on);
            android.graphics.drawable.GradientDrawable face = new android.graphics.drawable.GradientDrawable();
            face.setColor(on ? theme.foreground : theme.panel);
            face.setStroke(dp(1), on ? theme.foreground : theme.line);
            face.setCornerRadius(0);
            b.setBackground(new android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(theme.ripple), face, null));
            int ink = on ? theme.background : theme.foreground;
            b.setTextColor(ink);
            for (android.graphics.drawable.Drawable d : b.getCompoundDrawablesRelative()) if (d instanceof Glyph) ((Glyph) d).ink(ink);
        }

        /** The blocks the finger moves: the ones chosen («Varias») or the one chosen, those on the screen. */
        private java.util.List<Block> moving() {
            java.util.List<Block> out = new java.util.ArrayList<>();
            if (several && !chosen.isEmpty()) { for (int k : chosen) { Block b = block(k); if (b != null && b.state == 1) out.add(b); } }
            else { Block b = selected == 0 ? null : block(selected); if (b != null && b.state == 1) out.add(b); }
            return out;
        }
        private static int[] union(java.util.List<Block> list) {
            if (list.isEmpty()) return null;
            int[] u = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
            for (Block b : list) { u[0] = Math.min(u[0], b.left); u[1] = Math.min(u[1], b.top); u[2] = Math.max(u[2], b.right); u[3] = Math.max(u[3], b.bottom); }
            return u;
        }
        /** A block moved by (dx, dy) of the view's pixels: its place, given to the engine, and its box. */
        private void shift(Block b, float dx, float dy) {
            int rx = Math.round(dx), ry = Math.round(dy);
            if (rx == 0 && ry == 0) return;
            Place p = of(b.key);
            p.dx += rx / kx; p.dy += ry / ky;
            give(b.key, p);
            b.left += rx; b.right += rx; b.top += ry; b.bottom += ry;
        }

        /** The pieces a dragged one can stick to: on the screen, not moving, not a background over most of the picture. */
        private java.util.List<Block> others() {
            java.util.List<Block> out = new java.util.ArrayList<>();
            long picture = (long) Math.max(1, pictureRight - pictureLeft) * Math.max(1, pictureBottom - pictureTop);
            for (Block b : blocks) if (b.state == 1 && !startBoxes.containsKey(b.key) && b.area() < picture * 0.6) out.add(b);
            return out;
        }

        /** (165) The magnet: where the box (l, t, r, b) goes instead, by the nearest of the middle, the thirds, the safe
         *  area's edges, the other pieces' edges and centres and the same space as its neighbours (the guides it draws), or
         *  else the grid. Returns {dx, dy}. */
        private float[] snap(float l, float t, float r, float b) {
            guides.clear(); badges.clear();
            float thr = dp(7);
            float midX = (pictureLeft + pictureRight) / 2f, midY = (pictureTop + pictureBottom) / 2f;
            float w3 = (pictureRight - pictureLeft) / 3f, h3 = (pictureBottom - pictureTop) / 3f;
            java.util.List<Block> others = others();
            // across
            float bestX = thr + 1, sx = 0; float[] gx = null;
            float[] ax = {l, (l + r) / 2, r};
            java.util.List<float[]> tx = new java.util.ArrayList<>();   // (target, from y, to y)
            for (float v : new float[]{midX, pictureLeft + w3, pictureLeft + 2 * w3}) tx.add(new float[]{v, pictureTop, pictureBottom});
            if (areaKnown) { tx.add(new float[]{areaLeft, areaTop, areaBottom}); tx.add(new float[]{areaRight, areaTop, areaBottom}); }
            for (Block o : others) for (float v : new float[]{o.left, (o.left + o.right) / 2f, o.right})
                tx.add(new float[]{v, Math.min(o.top, t), Math.max(o.bottom, b)});
            for (float[] c : tx) for (float a : ax) {
                float d = c[0] - a;
                if (Math.abs(d) < bestX) { bestX = Math.abs(d); sx = d; gx = new float[]{c[0], c[1], c[0], c[2]}; }
            }
            // down
            float bestY = thr + 1, sy = 0; float[] gy = null;
            float[] ay = {t, (t + b) / 2, b};
            java.util.List<float[]> ty = new java.util.ArrayList<>();
            for (float v : new float[]{midY, pictureTop + h3, pictureTop + 2 * h3}) ty.add(new float[]{v, pictureLeft, pictureRight});
            if (areaKnown) { ty.add(new float[]{areaTop, areaLeft, areaRight}); ty.add(new float[]{areaBottom, areaLeft, areaRight}); }
            for (Block o : others) for (float v : new float[]{o.top, (o.top + o.bottom) / 2f, o.bottom})
                ty.add(new float[]{v, Math.min(o.left, l), Math.max(o.right, r)});
            for (float[] c : ty) for (float a : ay) {
                float d = c[0] - a;
                if (Math.abs(d) < bestY) { bestY = Math.abs(d); sy = d; gy = new float[]{c[1], c[0], c[2], c[0]}; }
            }
            // the same space as the neighbours (above and below, left and right)
            Object[] badgeY = null, badgeX = null;
            Block up = null, down = null, left = null, right = null;
            for (Block o : others) {
                boolean acrossOverlap = o.left < r && o.right > l, downOverlap = o.top < b && o.bottom > t;
                if (acrossOverlap && o.bottom <= t + thr && (up == null || o.bottom > up.bottom)) up = o;
                if (acrossOverlap && o.top >= b - thr && (down == null || o.top < down.top)) down = o;
                if (downOverlap && o.right <= l + thr && (left == null || o.right > left.right)) left = o;
                if (downOverlap && o.left >= r - thr && (right == null || o.left < right.left)) right = o;
            }
            for (int side = 0; side < 4; side++) {
                Block n = side == 0 ? up : side == 1 ? down : side == 2 ? left : right;
                if (n == null) continue;
                Block n2 = null;   // the neighbour's own neighbour on the same side
                for (Block o : others) {
                    if (o == n) continue;
                    if (side == 0 && o.left < n.right && o.right > n.left && o.bottom <= n.top && (n2 == null || o.bottom > n2.bottom)) n2 = o;
                    if (side == 1 && o.left < n.right && o.right > n.left && o.top >= n.bottom && (n2 == null || o.top < n2.top)) n2 = o;
                    if (side == 2 && o.top < n.bottom && o.bottom > n.top && o.right <= n.left && (n2 == null || o.right > n2.right)) n2 = o;
                    if (side == 3 && o.top < n.bottom && o.bottom > n.top && o.left >= n.right && (n2 == null || o.left < n2.left)) n2 = o;
                }
                if (n2 == null) continue;
                float gap = side == 0 ? n.top - n2.bottom : side == 1 ? n2.top - n.bottom : side == 2 ? n.left - n2.right : n2.left - n.right;
                if (gap < 0) continue;
                float d = side == 0 ? (n.bottom + gap) - t : side == 1 ? (n.top - gap) - b : side == 2 ? (n.right + gap) - l : (n.left - gap) - r;
                String label = String.valueOf(Math.round(gap / (side < 2 ? ky : kx)));
                if (side < 2 && Math.abs(d) < bestY) {
                    bestY = Math.abs(d); sy = d; gy = null;
                    float cx = (Math.max(l, n.left) + Math.min(r, n.right)) / 2f;
                    float y1 = side == 0 ? (n.top + n2.bottom) / 2f : (n.bottom + n2.top) / 2f;
                    float y2 = side == 0 ? n.bottom + gap / 2f : n.top - gap / 2f;
                    badgeY = new Object[]{cx, y1, label, cx, y2};
                } else if (side >= 2 && Math.abs(d) < bestX) {
                    bestX = Math.abs(d); sx = d; gx = null;
                    float cy = (Math.max(t, n.top) + Math.min(b, n.bottom)) / 2f;
                    float x1 = side == 2 ? (n.left + n2.right) / 2f : (n.right + n2.left) / 2f;
                    float x2 = side == 2 ? n.right + gap / 2f : n.left - gap / 2f;
                    badgeX = new Object[]{x1, cy, label, x2, cy};
                }
            }
            // else the grid (the game's 8 pixels from the picture's corner), its left and top edges
            float step8x = 8 * kx, step8y = 8 * ky;
            if (bestX > thr) { sx = gridOn ? Math.round((l - pictureLeft) / step8x) * step8x + pictureLeft - l : 0; gx = null; }
            if (bestY > thr) { sy = gridOn ? Math.round((t - pictureTop) / step8y) * step8y + pictureTop - t : 0; gy = null; }
            if (gx != null) guides.add(gx);
            if (gy != null) guides.add(gy);
            if (badgeX != null && bestX <= thr) { badges.add(new Object[]{badgeX[0], badgeX[1], badgeX[2]}); badges.add(new Object[]{badgeX[3], badgeX[4], badgeX[2]}); }
            if (badgeY != null && bestY <= thr) { badges.add(new Object[]{badgeY[0], badgeY[1], badgeY[2]}); badges.add(new Object[]{badgeY[3], badgeY[4], badgeY[2]}); }
            return new float[]{sx, sy};
        }

        /** (165, «Varias») The chosen pieces lined up on the edge or centre of them all, or spread with the same space. */
        private void align(int kind) {
            java.util.List<Block> list = moving();
            if (list.size() < 2) return;
            int[] u = union(list);
            if (kind == Glyph.SPREAD) {
                float spreadX = 0, spreadY = 0;
                for (Block b : list) {
                    spreadX = Math.max(spreadX, Math.abs((b.left + b.right) / 2f - (u[0] + u[2]) / 2f));
                    spreadY = Math.max(spreadY, Math.abs((b.top + b.bottom) / 2f - (u[1] + u[3]) / 2f));
                }
                boolean down = spreadY >= spreadX;
                list.sort((p, q) -> down ? Integer.compare(p.top + p.bottom, q.top + q.bottom) : Integer.compare(p.left + p.right, q.left + q.right));
                float sizes = 0;
                for (Block b : list) sizes += down ? b.bottom - b.top : b.right - b.left;
                float span = down ? u[3] - u[1] : u[2] - u[0];
                float gap = (span - sizes) / (list.size() - 1), at = down ? u[1] : u[0];
                for (Block b : list) {
                    if (down) { shift(b, 0, at - b.top); at += b.bottom - b.top + gap; }
                    else { shift(b, at - b.left, 0); at += b.right - b.left + gap; }
                }
            } else {
                for (Block b : list) {
                    switch (kind) {
                        case Glyph.LEFT: shift(b, u[0] - b.left, 0); break;
                        case Glyph.RIGHT: shift(b, u[2] - b.right, 0); break;
                        case Glyph.CENTRE: shift(b, (u[0] + u[2]) / 2f - (b.left + b.right) / 2f, 0); break;
                        case Glyph.TOP: shift(b, 0, u[1] - b.top); break;
                        case Glyph.BOTTOM: shift(b, 0, u[3] - b.bottom); break;
                        case Glyph.MIDDLE: shift(b, 0, (u[1] + u[3]) / 2f - (b.top + b.bottom) / 2f); break;
                        default: break;
                    }
                }
            }
            dirty = true;
            update();
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            float x = e.getX(), y = e.getY();
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: {
                    Block best = null;   // (the smallest under the finger: a piece on top of a larger one)
                    int pad = dp(6);
                    for (Block b : blocks) {
                        boolean near = x >= b.left - pad && x < b.right + pad && y >= b.top - pad && y < b.bottom + pad;
                        if (near && (best == null || b.area() < best.area())) best = b;
                    }
                    if (several) {   // (165: a touch adds a piece; a touch without moving on one already chosen takes it out)
                        wasChosen = best != null && chosen.contains(best.key);
                        if (best != null) { chosen.add(best.key); selected = best.key; }
                    } else {
                        // (0.0.5c) a tap on the empty scene lets go of the chosen block: its bar hides
                        selected = best == null ? 0 : best.key;
                    }
                    startBoxes.clear();
                    if (best != null && best.state == 1) for (Block m : moving()) startBoxes.put(m.key, new int[]{m.left, m.top, m.right, m.bottom});
                    dragging = !startBoxes.isEmpty();
                    moved = false;
                    downX = lastX = x; downY = lastY = y;
                    update();
                    return true;
                }
                case MotionEvent.ACTION_MOVE: {
                    if (!dragging) return true;
                    if (!moved && Math.hypot(x - downX, y - downY) < dp(4)) return true;
                    moved = true;
                    // the boxes as they were at the touch, with the finger's whole way (the magnet never sticks for good)
                    int[] u = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
                    for (int[] s0 : startBoxes.values()) { u[0] = Math.min(u[0], s0[0]); u[1] = Math.min(u[1], s0[1]); u[2] = Math.max(u[2], s0[2]); u[3] = Math.max(u[3], s0[3]); }
                    float tx = x - downX, ty = y - downY;
                    if (magnetOn) {
                        float[] s2 = snap(u[0] + tx, u[1] + ty, u[2] + tx, u[3] + ty);
                        tx += s2[0]; ty += s2[1];
                    } else { guides.clear(); badges.clear(); }
                    // (kept inside the safe area; 132: the whole picture, a wider one too: a block's cut goes with it)
                    if (areaKnown) { tx = allowed(tx, u[0], u[2], areaLeft, areaRight); ty = allowed(ty, u[1], u[3], areaTop, areaBottom); }
                    faint(true);
                    for (java.util.Map.Entry<Integer, int[]> en : startBoxes.entrySet()) {
                        Block b = block(en.getKey());
                        if (b == null) continue;
                        shift(b, en.getValue()[0] + Math.round(tx) - b.left, en.getValue()[1] + Math.round(ty) - b.top);
                    }
                    lastX = x; lastY = y;
                    dirty = true;
                    update();
                    return true;
                }
                case MotionEvent.ACTION_UP: case MotionEvent.ACTION_CANCEL:
                    if (several && !moved && wasChosen && e.getActionMasked() == MotionEvent.ACTION_UP) {
                        chosen.remove(selected);
                        selected = chosen.isEmpty() ? 0 : chosen.iterator().next();
                    }
                    dragging = false;
                    startBoxes.clear();
                    guides.clear(); badges.clear();
                    faint(false);
                    update();
                    placeBars();
                    return true;
                default: return true;
            }
        }

        private final class Board extends View {
            private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG), fill = new Paint(), text = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final DashPathEffect dashes, safeDashes;   // (made once: no new object at each draw)
            Board(Context c) {
                super(c);
                line.setStyle(Paint.Style.STROKE);
                text.setTextSize(dp(12));
                dashes = new DashPathEffect(new float[]{dp(6), dp(5)}, 0);
                safeDashes = new DashPathEffect(new float[]{dp(7), dp(6)}, 0);
            }
            @Override protected void onDraw(Canvas canvas) {
                if (gridOn && pictureRight > pictureLeft && kx > 0.05f) grid(canvas);
                if (areaKnown) {   // the safe area, faint
                    line.setStrokeWidth(dp(1.2f));
                    line.setColor(0x80ffc878);
                    line.setPathEffect(safeDashes);
                    canvas.drawRect(areaLeft, areaTop, areaRight, areaBottom, line);
                }
                for (Block b : blocks) {
                    boolean on = b.key == selected, hidden = b.state == 4;
                    if (on) continue;   // (the chosen one last, over the rest)
                    frame(canvas, b, several && chosen.contains(b.key), hidden);
                }
                Block one = selected == 0 ? null : block(selected);
                if (one != null) frame(canvas, one, true, one.state == 4);
                // (165) the magnet's guides and the same space's marks, orange
                line.setPathEffect(null);
                line.setColor(0xffffffff);
                line.setStrokeWidth(dp(1.6f));
                for (float[] g : guides) canvas.drawLine(g[0], g[1], g[2], g[3], line);
                text.setTextAlign(Paint.Align.CENTER);
                text.setTextSize(dp(11));
                for (Object[] bd : badges) {
                    float cx = (Float) bd[0], cy = (Float) bd[1];
                    String t = (String) bd[2];
                    float hw = text.measureText(t) / 2 + dp(5);
                    fill.setColor(0xffffffff);
                    canvas.drawRect(cx - hw, cy - dp(8), cx + hw, cy + dp(8), fill);
                    text.setColor(0xff000000);
                    canvas.drawText(t, cx, cy + dp(4), text);
                }
                text.setTextAlign(Paint.Align.LEFT);
                text.setTextSize(dp(12));
            }
            /** (165) The grid: a line every 8 pixels of the game's screen, the middle across and down, the thirds dashed,
             *  and the safe area's four corners. White, faint, under the frames. */
            private void grid(Canvas canvas) {
                line.setPathEffect(null);
                line.setStrokeWidth(dp(0.6f));
                line.setColor(0x1fffffff);
                float sx = 8 * kx, sy = 8 * ky;
                if (sx >= dp(4)) for (float gx = pictureLeft; gx <= pictureRight; gx += sx) canvas.drawLine(gx, pictureTop, gx, pictureBottom, line);
                if (sy >= dp(4)) for (float gy = pictureTop; gy <= pictureBottom; gy += sy) canvas.drawLine(pictureLeft, gy, pictureRight, gy, line);
                float w3 = (pictureRight - pictureLeft) / 3f, h3 = (pictureBottom - pictureTop) / 3f;
                line.setColor(0x66ffffff);
                line.setStrokeWidth(dp(1));
                line.setPathEffect(dashes);
                for (int i = 1; i <= 2; i++) {
                    canvas.drawLine(pictureLeft + i * w3, pictureTop, pictureLeft + i * w3, pictureBottom, line);
                    canvas.drawLine(pictureLeft, pictureTop + i * h3, pictureRight, pictureTop + i * h3, line);
                }
                line.setPathEffect(null);
                line.setColor(0x99ffffff);
                line.setStrokeWidth(dp(1.3f));
                float mx = (pictureLeft + pictureRight) / 2f, my = (pictureTop + pictureBottom) / 2f;
                canvas.drawLine(mx, pictureTop, mx, pictureBottom, line);
                canvas.drawLine(pictureLeft, my, pictureRight, my, line);
                canvas.drawCircle(mx, my, dp(4), line);
                if (areaKnown) {
                    line.setColor(0xe6ffffff);
                    line.setStrokeWidth(dp(2.5f));
                    int c = dp(16);
                    canvas.drawLine(areaLeft, areaTop, areaLeft + c, areaTop, line); canvas.drawLine(areaLeft, areaTop, areaLeft, areaTop + c, line);
                    canvas.drawLine(areaRight, areaTop, areaRight - c, areaTop, line); canvas.drawLine(areaRight, areaTop, areaRight, areaTop + c, line);
                    canvas.drawLine(areaLeft, areaBottom, areaLeft + c, areaBottom, line); canvas.drawLine(areaLeft, areaBottom, areaLeft, areaBottom - c, line);
                    canvas.drawLine(areaRight, areaBottom, areaRight - c, areaBottom, line); canvas.drawLine(areaRight, areaBottom, areaRight, areaBottom - c, line);
                }
            }
            private void frame(Canvas canvas, Block b, boolean on, boolean hidden) {
                line.setStrokeWidth(dp(on ? 2.5f : 1.2f));
                line.setColor(on ? 0xffffffff : hidden ? 0x99ffffff : 0xddffffff);
                line.setPathEffect(hidden ? dashes : null);
                if (on) { fill.setColor(0x22ffffff); canvas.drawRect(b.left, b.top, b.right, b.bottom, fill); }
                canvas.drawRect(b.left, b.top, b.right, b.bottom, line);
                if (hidden) {
                    text.setColor(0xccffffff);
                    canvas.drawText(ZaxLang.t("Oculto"), b.left + dp(5), b.top + dp(15), text);
                }
                if (on && !hidden) {
                    fill.setColor(0xffffffff);
                    int r = dp(4);
                    for (int cx : new int[]{b.left, b.right}) for (int cy : new int[]{b.top, b.bottom})
                        canvas.drawRect(cx - r, cy - r, cx + r, cy + r, fill);
                }
            }
        }
    }

    /** (165) The editor's own small icons, drawn (no font's glyph): the grid, the magnet, «Varias» and the aligning ones. */
    static final class Glyph extends android.graphics.drawable.Drawable {
        static final int GRID = 0, MAGNET = 1, SEVERAL = 2, LEFT = 3, CENTRE = 4, RIGHT = 5, TOP = 6, MIDDLE = 7, BOTTOM = 8, SPREAD = 9,
                         EYE = 10;
        private final int kind;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Glyph(int kind, int size) { this.kind = kind; p.setColor(0xfff5f5f5); setBounds(0, 0, size, size); }
        void ink(int color) { p.setColor(color); invalidateSelf(); }
        @Override public void draw(Canvas c) {
            android.graphics.Rect r = getBounds();
            float s = r.width(), x = r.left, y = r.top, u = s / 24f;
            p.setStyle(Paint.Style.FILL);
            switch (kind) {
                case GRID:
                    for (int i = 0; i < 3; i++) for (int j = 0; j < 3; j++) c.drawRect(x + (2 + i * 7) * u, y + (2 + j * 7) * u, x + (8 + i * 7) * u, y + (8 + j * 7) * u, p);
                    break;
                case MAGNET:
                    p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(4.5f * u);
                    c.drawArc(x + 4 * u, y + 2 * u, x + 20 * u, y + 20 * u, 0, 180, false, p);
                    c.drawLine(x + 4 * u, y + 11 * u, x + 4 * u, y + 3 * u, p); c.drawLine(x + 20 * u, y + 11 * u, x + 20 * u, y + 3 * u, p);
                    break;
                case EYE: {   // an eye: its outline and its pupil
                    p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2.4f * u);
                    android.graphics.Path eye = new android.graphics.Path();
                    eye.moveTo(x + 2 * u, y + 12 * u);
                    eye.quadTo(x + 12 * u, y + 1 * u, x + 22 * u, y + 12 * u);
                    eye.quadTo(x + 12 * u, y + 23 * u, x + 2 * u, y + 12 * u);
                    c.drawPath(eye, p);
                    p.setStyle(Paint.Style.FILL);
                    c.drawCircle(x + 12 * u, y + 12 * u, 3.6f * u, p);
                    break;
                }
                case SEVERAL:
                    p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(2.5f * u);
                    c.drawRect(x + 2 * u, y + 8 * u, x + 15 * u, y + 21 * u, p); c.drawRect(x + 9 * u, y + 3 * u, x + 22 * u, y + 16 * u, p);
                    break;
                case LEFT: case CENTRE: case RIGHT: {
                    float lx = x + (kind == LEFT ? 3 : kind == CENTRE ? 12 : 21) * u;
                    c.drawRect(lx - 1.2f * u, y + 2 * u, lx + 1.2f * u, y + 22 * u, p);
                    float[][] bars = {{16, 6}, {10, 14}};
                    for (float[] b : bars) {
                        float w = b[0] * u, top = y + b[1] * u;
                        float l = kind == LEFT ? lx + 2.5f * u : kind == CENTRE ? lx - w / 2 : lx - 2.5f * u - w;
                        c.drawRect(l, top, l + w, top + 5 * u, p);
                    }
                    break;
                }
                case TOP: case MIDDLE: case BOTTOM: {
                    float ly = y + (kind == TOP ? 3 : kind == MIDDLE ? 12 : 21) * u;
                    c.drawRect(x + 2 * u, ly - 1.2f * u, x + 22 * u, ly + 1.2f * u, p);
                    float[][] bars = {{16, 6}, {10, 14}};
                    for (float[] b : bars) {
                        float h = b[0] * u, left = x + b[1] * u;
                        float t = kind == TOP ? ly + 2.5f * u : kind == MIDDLE ? ly - h / 2 : ly - 2.5f * u - h;
                        c.drawRect(left, t, left + 5 * u, t + h, p);
                    }
                    break;
                }
                default:   // SPREAD: three bars between two lines
                    c.drawRect(x + 1.5f * u, y + 2 * u, x + 3.5f * u, y + 22 * u, p); c.drawRect(x + 20.5f * u, y + 2 * u, x + 22.5f * u, y + 22 * u, p);
                    for (float bx : new float[]{6.5f, 10.5f, 14.5f}) c.drawRect(x + bx * u, y + 7 * u, x + (bx + 3) * u, y + 17 * u, p);
                    break;
            }
        }
        @Override public void setAlpha(int a) { p.setAlpha(a); }
        @Override public void setColorFilter(android.graphics.ColorFilter f) { p.setColorFilter(f); }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }
}
