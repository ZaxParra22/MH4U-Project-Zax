package com.mh4u.projectzax;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * (0.4.40) the mod (code under GPL-3.0 carried to the port: see THIRD_PARTY_NOTICES) when it is the code mod.
 * Its options are the ones its START menu's Mod Settings keeps in the character's save; the engine reads and changes
 * them as that menu does (zax_mod.h, once a frame), and the game keeps them in the save when it saves. The port
 * adds buttons for what it brings (the kick, the item wheel, the town's map and the world map) and, where it does the
 * same as the port, lets the player choose whose to use so the two never act at once.
 */
final class ZaxMod {
    private ZaxMod() {}

    private static native int[] snapshot();
    private static native boolean choose(int id, int place);
    private static native boolean wheel(boolean on);
    static native void kick(boolean held);
    private static native void fastTalk(boolean held);
    private static native String pouchText();
    private static native String boxText();  // (0.2.0-beta 102: the item box, for the wheel's editor)
    private static native void wheelPick(int item);
    private static native int wheelState();
    // (0.4.55) the game's own item pictures (ZaxItemArt): an item's {cell, ARGB tint} from the running game's item table,
    // and the icon sheet's item area read from the player's game ({width, height, pixels}); null while there is none
    static native int[] itemLook(int item);
    static native int[] itemSheet();
    // a piece of gear's {cell, ARGB tint} (its equipment type's cell, its rarity's colour: the running game's tables)
    static native int[] gearLook(int type, int rarity);
    // a texture of the player's game ({width, height, pixels}) and its text font ({an int[]: size, page width, page
    // height, then code, x, y, width, height, advance a glyph; a byte[]: the page's alpha}); null while being read
    static native int[] gameTexture(String arc, String name);
    static native Object[] gameFont();
    private static native String hornText();
    private static native void exchangeAsk(int[] items);
    private static native String exchangeText();
    private static native void exchangeTrade(int rare, int[] items, int[] counts);
    private static native int exchangeState();
    private static native void treeAsk(int type);
    private static native String treeText();
    private static native void treeBuy(int kind, int type, int id);
    private static native int treeState();
    private static native int smithyState(boolean wanted);
    private static native String smithyKeys();
    private static native void smithyOrder(int serial, int kind, int id, int way, int sound);
    private static native void smithyModal(boolean on);
    private static native int smithyLine(boolean wanted, boolean closed);
    private static native int smithyLooksState();
    private static native String smithyLooksText();
    private static native void layeredSet(int[] looks);
    private static native void faceCamera(boolean front);
    /** (0.4.59) The camera round to the hunter's front in the town (the layered gear's panel open), or back. */
    static void face(boolean front) { try { faceCamera(front); } catch (UnsatisfiedLinkError older) {} }
    private static native void layeredAsk();
    private static native String layeredText();
    static native void cstick(int x, int y);
    private static native int portSetting(int which);
    private static native boolean setPortSetting(int which, boolean on);

    // Its options' numbers (mod_options.py OPTION_IDS, commit bc28434)
    static final int LOCK = 6, HOLD_A = 7, FAST_TEXT = 8, CAMERA_SPEED = 10, BOX = 11, KEYBOARD = 12, DEATH_CAMERA = 13,
        DAMAGE = 14, DAMAGE_OTHER = 15, DAMAGE_STYLE = 16, DAMAGE_SIZE = 17, DAMAGE_TIME = 18, MODERN_CAMERA = 19,
        HORN = 20, INTRO_SKIP = 21, MODERN_SPEED = 22, MODERN_ACCEL = 23, HORN_COLOUR = 24, DISTANCE = 25, SMITHY = 26,
        LAYERED = 27, STARS = 36, RARE = 37, STARS_COLOUR = 38, HONING = 39, TOWN_MAP = 40;

    /** One reading of the engine's. */
    static final class State {
        final boolean found, saved;
        final int wheel, version;
        private final int[] options;
        State(int[] raw) {
            boolean ok = raw != null && raw.length >= 3 + 52;
            found = ok && (raw[0] & 1) != 0;
            saved = ok && (raw[0] & 2) != 0;
            wheel = ok ? raw[1] : 0;
            version = ok ? raw[2] : 0;
            options = new int[52];
            if (ok) System.arraycopy(raw, 3, options, 0, 52);
        }
        int count(int id) { return id >= 0 && id < 52 ? options[id] & 0xF : 0; }
        int value(int id) { return id >= 0 && id < 52 ? (options[id] >> 8) & 0xF : 0; }
        boolean has(int id) { return found && count(id) > 0; }
        boolean on(int id) { return has(id) && value(id) == 1; }
        boolean wheelOn() { return wheel == 1; }
        /** The single-screen module (its town map's option): the town's minimap with L and the world map with X. */
        boolean town() { return has(TOWN_MAP); }
        /** The quality-of-life module (holding A), which always has the item wheel. */
        boolean qol() { return has(HOLD_A); }
    }

    private static final State NONE = new State(null);

    static State read() {
        try { return new State(snapshot()); }
        catch (UnsatisfiedLinkError older) { return NONE; }  // (a launcher's process, an engine without it)
    }
    static boolean installed() { return read().found; }

    static boolean set(int id, int place) {
        try { return choose(id, place); } catch (UnsatisfiedLinkError e) { return false; }
    }
    static boolean setWheel(boolean on) {
        try { return wheel(on); } catch (UnsatisfiedLinkError e) { return false; }
    }
    static void holdKick(boolean held) {
        try { kick(held); } catch (UnsatisfiedLinkError ignored) {}
    }
    static void stick(int x, int y) {
        try { cstick(x, y); } catch (UnsatisfiedLinkError ignored) {}
    }
    // (0.2.0-beta 148) «Apuntado libre» and «Paso atrás del arco», in the engine (hooks.cpp FreeAimStep, BackstepStep)
    private static native int freeAim(int way);
    private static native int freeAim2(int way, int up);  // (171: with the drag's up and down, 1000 the finger all the way up)
    private static boolean freeAim2Linked = true;
    private static native int backstep();
    private static boolean freeAimLinked = true, backstepLinked = true;
    /** The shot key's drag, left and right (-1000 to 1000, 0 let go): 0 no bow or bowgun out, 1 the hunter turned out of
     *  the sight, 2 in the sight (the drag is the C-stick's); -1 an engine without it. */
    static int apuntarLibre(int way) { return apuntarLibre(way, 0); }
    /** (171) The same with the drag's up and down (-1000 to 1000, the finger up is up): out of the sight the view tilts
     *  by it. An engine without it takes the left and right alone. */
    static int apuntarLibre(int way, int up) {
        if (!freeAimLinked) return -1;
        if (freeAim2Linked) try { return freeAim2(way, up); } catch (UnsatisfiedLinkError older) { freeAim2Linked = false; }
        try { return freeAim(way); } catch (UnsatisfiedLinkError older) { freeAimLinked = false; return -1; }
    }
    /** The bow's step back asked: the stick's angle toward the hunter's back (0 up, 0x4000 left, 0x8000 down), or -1. */
    static int pasoAtras() {
        if (!backstepLinked) return -1;
        try { return backstep(); } catch (UnsatisfiedLinkError older) { backstepLinked = false; return -1; }
    }
    static int port(int which) {
        try { return portSetting(which); } catch (UnsatisfiedLinkError e) { return -1; }
    }
    static boolean setPort(int which, boolean on) {
        try { return setPortSetting(which, on); } catch (UnsatisfiedLinkError e) { return false; }
    }

    // ── the port's own switches for the mod's buttons (radial preferences) ────────────────────────────────────────
    static final String PREF_KICK = "modBotonPatada", PREF_MAPS = "modBotonesMapa", PREF_MAP_X = "modMapaX", PREF_MAP_Y = "modMapaY";
    static boolean button(Context c, String key) { return c.getSharedPreferences("radial", 0).getBoolean(key, true); }
    static void button(Context c, String key, boolean on) { c.getSharedPreferences("radial", 0).edit().putBoolean(key, on).apply(); }

    // ── (0.4.44) the mod's features in the port's own code, without it in the game (Zax approved
    // docs/propuestas/2026-11-24-mods-en-nuestro-codigo.png and 2026-11-24-mods-iconos.png) ─────────────────
    /** The kick's button without the mod: the game's own kick (the touch panel's), off until the player turns it on. */
    static final String PREF_KICK_PORT = "patadaDelPort";
    static boolean portKick(Context c) { return c.getSharedPreferences("radial", 0).getBoolean(PREF_KICK_PORT, false); }
    static void portKick(Context c, boolean on) { c.getSharedPreferences("radial", 0).edit().putBoolean(PREF_KICK_PORT, on).apply(); }
    /** The kick's button is on: the mod's switch with the mod in the game, the port's own without it. */
    static boolean kickButton(Context c, State s) { return s.found ? button(c, PREF_KICK) : portKick(c); }

    /** Holding the gathering, carving or mining button gathers again (the port's qol_hold_gather): 1, 0, or -1 unknown
     *  (no game running yet). */
    /** (171, Zax: «el filo de World se quita para siempre») An engine built before still has the World-style gauge and
     *  its switch: turned off for good, and who had it on gets the port's own blade. Today's engine does not know the key
     *  (-1) and nothing is done. */
    private static boolean worldGone;
    static void retireWorldGauge() {
        if (worldGone) return;
        int w = portRead("world_sharpness");
        if (w == 1) { portWrite("world_sharpness", 0); portWrite("sharp_style", 2); }
        else if (w == 0) worldGone = true;
    }
    static int holdGather() { return portRead("hold_gather"); }
    static boolean holdGather(boolean on) { return portWrite("hold_gather", on ? 1 : 0); }


    /** The fast talk's button (the mod's fast text in the port's own code): shown in conversations while this is on,
     *  off until the player turns it on. */
    /** (171, Zax, 6-12-2026: «el tema de fijar objetivo quiero que tenga un ajuste propio en adicionales, donde se
     *  comporte como el que ya tiene de base, o clásico: que cuando se le toque haga la función de pulso de la tecla L»)
     *  The round lock key: the port's own lock (false, as it comes) or the console's way, a short press of L (true). */
    static boolean lockClassic(Context c) { return c.getSharedPreferences("radial", 0).getBoolean("fijarClasico", false); }
    static void lockClassic(Context c, boolean on) { c.getSharedPreferences("radial", 0).edit().putBoolean("fijarClasico", on).apply(); }
    static final String PREF_FAST_TALK = "dialogoRapido";
    // (171, Zax, 6-12-2026: «conversación rápida: el botón que esté presente en cada conversación») always there, in
    // every talk and with every control type; its row left the menu
    static boolean fastTalkButton(Context c) { return true; }
    static void fastTalkButton(Context c, boolean on) { c.getSharedPreferences("radial", 0).edit().putBoolean(PREF_FAST_TALK, on).apply(); }
    /** Its button held or let go. */
    static void holdFastTalk(boolean held) {
        try { fastTalk(held); } catch (UnsatisfiedLinkError ignored) {}
    }

    // ── (0.4.44) the item wheel in the port's own code ──────────────────────────────────────────────────────────────
    static final int WHEEL_SLOTS = 8;
    static final String PREF_WHEEL_PORT = "ruedaDelPort", PREF_WHEEL_ITEMS = "ruedaObjetos";
    static boolean portWheel(Context c) { return c.getSharedPreferences("radial", 0).getBoolean(PREF_WHEEL_PORT, true); }  // (0.4.59: on from the start)
    static void portWheel(Context c, boolean on) { c.getSharedPreferences("radial", 0).edit().putBoolean(PREF_WHEEL_PORT, on).apply(); }
    // (0.2.0-beta, Zax chose the wheel of the MHXX pieces with its four wheels, 1 to 4) which wheel is in use; the first
    // keeps the key of before, so the eight items already chosen stay in it
    static final int WHEEL_PAGES = 4;
    static final String PREF_WHEEL_PAGE = "ruedaPagina";
    static int wheelPage(Context c) {
        return Math.max(0, Math.min(WHEEL_PAGES - 1, c.getSharedPreferences("radial", 0).getInt(PREF_WHEEL_PAGE, 0)));
    }
    static void wheelPage(Context c, int page) {
        c.getSharedPreferences("radial", 0).edit().putInt(PREF_WHEEL_PAGE, Math.max(0, Math.min(WHEEL_PAGES - 1, page))).apply();
    }
    // (Zax: «se va a añadir más, que sea así seleccionable… y de ellos un solo panel de radial con preset 1, preset 2,
    // preset 3, etc., donde el cazador señale») the wheel's types, chosen in the menu (more will come: one name more
    // here), and one set of presets for all of them: the preset in use (wheelPage) is the hunter's choice, its eight
    // items the same whatever the type. Preset 1 keeps the key of always, so the eight already chosen stay in it.
    // (0.2.0-beta 135, Zax: «de nuestro menú radial quitamos el XX») one type: the port's own wheel; a saved XX type
    // reads as it
    static final String[] WHEEL_TYPES = {"Integrado"};
    static final int WHEEL_TYPE_XX = 1;
    static final String PREF_WHEEL_TYPE = "ruedaTipo";
    static int wheelType(Context c) {
        return Math.max(0, Math.min(WHEEL_TYPES.length - 1, c.getSharedPreferences("radial", 0).getInt(PREF_WHEEL_TYPE, 0)));
    }
    static void wheelType(Context c, int type) {
        c.getSharedPreferences("radial", 0).edit().putInt(PREF_WHEEL_TYPE, Math.max(0, Math.min(WHEEL_TYPES.length - 1, type))).apply();
    }
    private static String wheelKey(int page) {
        return page <= 0 ? PREF_WHEEL_ITEMS : PREF_WHEEL_ITEMS + (Math.min(WHEEL_PAGES - 1, page) + 1);
    }
    // (0.2.0-beta 121, Zax: «con un apartado de preset funcional») each preset can have a name of the player's (none:
    // «Preset n»); the editor works on any preset without changing the one the hunt uses
    static final String PREF_WHEEL_NAME = "ruedaNombre";
    static String wheelPresetName(Context c, int page) {
        String name = c.getSharedPreferences("radial", 0).getString(PREF_WHEEL_NAME + (page + 1), "").trim();
        return name.isEmpty() ? "Preset " + (page + 1) : name;
    }
    static void wheelPresetName(Context c, int page, String name) {
        String clean = name == null ? "" : name.replace("|", " ").replace("\n", " ").trim();
        if (clean.length() > 18) clean = clean.substring(0, 18).trim();
        c.getSharedPreferences("radial", 0).edit().putString(PREF_WHEEL_NAME + (page + 1), clean).apply();
    }

    /** One slot of the wheel: the item's number in the game (0 empty) and its name as the game gave it. */
    static final class WheelChoice {
        final int item;
        final String name;
        WheelChoice(int item, String name) { this.item = item; this.name = name == null ? "" : name; }
    }
    /** One slot of the pouch, as the engine read it. */
    static final class PouchEntry {
        final int slot, item, count;
        final String name;
        PouchEntry(int slot, int item, int count, String name) { this.slot = slot; this.item = item; this.count = count; this.name = name; }
    }

    /** The eight slots of the preset in use, clockwise from the top ("item:name" each, | between them). */
    static WheelChoice[] wheelItems(Context c) { return wheelItems(c, wheelPage(c)); }
    /** (121) The eight slots of preset `page` (0-3). */
    static WheelChoice[] wheelItems(Context c, int page) {
        String[] parts = c.getSharedPreferences("radial", 0).getString(wheelKey(page), "").split("\\|", -1);
        WheelChoice[] out = new WheelChoice[WHEEL_SLOTS];
        for (int i = 0; i < WHEEL_SLOTS; i++) {
            int item = 0;
            String name = "";
            if (i < parts.length) {
                int colon = parts[i].indexOf(':');
                try { item = Integer.parseInt(colon < 0 ? parts[i] : parts[i].substring(0, colon)); } catch (NumberFormatException e) { item = 0; }
                if (colon >= 0) name = parts[i].substring(colon + 1);
            }
            out[i] = new WheelChoice(Math.max(0, item), name);
        }
        return out;
    }
    static void wheelItem(Context c, int slot, int item, String name) { wheelItem(c, wheelPage(c), slot, item, name); }
    /** (121) One slot of preset `page`. */
    static void wheelItem(Context c, int page, int slot, int item, String name) {
        WheelChoice[] all = wheelItems(c, page);
        all[slot] = new WheelChoice(item, name);
        wheelPreset(c, page, all);
    }
    /** (121) The eight slots of preset `page` at once (a copy of another, the editor's fill or clear). */
    static void wheelPreset(Context c, int page, WheelChoice[] all) {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < WHEEL_SLOTS; i++) {
            if (i > 0) text.append('|');
            WheelChoice w = i < all.length && all[i] != null ? all[i] : new WheelChoice(0, "");
            text.append(w.item).append(':').append(w.name.replace("|", " ").replace(":", " "));
        }
        c.getSharedPreferences("radial", 0).edit().putString(wheelKey(page), text.toString()).apply();
    }

    /** The pouch the engine read last (and a new reading asked for): empty with no hunter yet. */
    static java.util.List<PouchEntry> pouch() {
        java.util.List<PouchEntry> out = new java.util.ArrayList<>();
        String text;
        try { text = pouchText(); } catch (UnsatisfiedLinkError older) { return out; }
        if (text == null) return out;
        for (String line : text.split("\n")) {
            String[] f = line.split("\t", 4);
            if (f.length < 4) continue;
            try { out.add(new PouchEntry(Integer.parseInt(f[0]), Integer.parseInt(f[1]), Integer.parseInt(f[2]), f[3])); }
            catch (NumberFormatException ignored) {}
        }
        return out;
    }
    /** (102) The item box the engine read last (and a new reading asked for): empty until read, or with an older engine. */
    static java.util.List<PouchEntry> box() {
        java.util.List<PouchEntry> out = new java.util.ArrayList<>();
        String text;
        try { text = boxText(); } catch (UnsatisfiedLinkError older) { return out; }
        if (text == null) return out;
        for (String line : text.split("\n")) {
            String[] f = line.split("\t", 4);
            if (f.length < 4) continue;
            try { out.add(new PouchEntry(Integer.parseInt(f[0]), Integer.parseInt(f[1]), Integer.parseInt(f[2]), f[3])); }
            catch (NumberFormatException ignored) {}
        }
        return out;
    }
    static void wheelSelect(int item) { try { wheelPick(item); } catch (UnsatisfiedLinkError ignored) {} }
    // (171, Zax, 6-12: «añade en Añadidos color del menú radial y pon una barra para que calibre el menú radial. Haz que
    // el menú radial funcione con cosas del cofre sin haber tenido que equiparlo»)
    /** The wheel's own colour (ARGB), 0 its green. */
    static int wheelColor(Context c) { return c.getSharedPreferences("radial", 0).getInt("ruedaColor", 0); }
    static void wheelColor(Context c, int argb) { c.getSharedPreferences("radial", 0).edit().putInt("ruedaColor", argb).apply(); }
    /** (171, Zax: «del menú radial su rayo, el que parece línea, su color poder cambiar también») The colour of the
     *  wheel's needle (ARGB), 0 the wheel's own. */
    static int wheelRayColor(Context c) { return c.getSharedPreferences("radial", 0).getInt("ruedaRayo", 0); }
    static void wheelRayColor(Context c, int argb) { c.getSharedPreferences("radial", 0).edit().putInt("ruedaRayo", argb).apply(); }
    /** The wheel's size, per cent of its own (60 to 140). */
    static int wheelScale(Context c) { return Math.max(60, Math.min(140, c.getSharedPreferences("radial", 0).getInt("ruedaEscala", 100))); }
    static void wheelScale(Context c, int percent) { c.getSharedPreferences("radial", 0).edit().putInt("ruedaEscala", percent).apply(); }
    /** An item of the wheel that is not in the pouch comes out of the item box, one at a time. Off at the start. */
    static boolean wheelBox(Context c) { return c.getSharedPreferences("radial", 0).getBoolean("ruedaBaul", false); }
    static void wheelBox(Context c, boolean on) { c.getSharedPreferences("radial", 0).edit().putBoolean("ruedaBaul", on).apply(); }
    /** The wheel's item for the engine: with the box's switch on, marked so that it may come out of the box. */
    static void wheelSelect(Context c, int item) { wheelSelect(item > 0 && wheelBox(c) ? item | 0x10000 : item); }

    // ── (0.4.44) the Hunting Horn's songs (the engine's horn_songs) ───────────────────────────────────────────────
    static int hornSongs() { return portRead("horn_songs"); }
    static boolean hornSongs(boolean on) { return portWrite("horn_songs", on ? 1 : 0); }
    /** A song the horn in hand can play: its notes in playing order (1 white … 8 orange), the ones lit, its state (0
     *  idle, 1 the first notes played, 2 the whole tune) and its effect on the hunter (0 none, 1 on, 2 encore). */
    static final class HornRow {
        final int[] notes = new int[4];
        int count, lit, state, effect, seconds;
        String name = "";
    }
    // ── (0.4.44) the rare materials' exchange (the mod's table, assets/zax-mods/rare_exchange.tsv) ─────────────
    static final String PREF_EXCHANGE = "materialesRaros";
    static boolean exchangeOn(Context c) { return c.getSharedPreferences("radial", 0).getBoolean(PREF_EXCHANGE, false); }
    static void exchangeOn(Context c, boolean on) { c.getSharedPreferences("radial", 0).edit().putBoolean(PREF_EXCHANGE, on).apply(); }

    /** One rare item: its rank (1 low, 2 high, 3 G), how many items it asks and the items that pay it. */
    static final class Exchange {
        final int item, rank, units;
        final int[] pool;
        Exchange(int item, int rank, int units, int[] pool) { this.item = item; this.rank = rank; this.units = units; this.pool = pool; }
    }
    private static java.util.List<Exchange> exchanges;
    static java.util.List<Exchange> exchanges(Context c) {
        if (exchanges != null) return exchanges;
        java.util.List<Exchange> out = new java.util.ArrayList<>();
        try (java.io.BufferedReader in = new java.io.BufferedReader(new java.io.InputStreamReader(
                c.getAssets().open("zax-mods/rare_exchange.tsv"), java.nio.charset.StandardCharsets.UTF_8))) {
            for (String line; (line = in.readLine()) != null;) {
                if (line.startsWith("#") || line.trim().isEmpty()) continue;
                String[] f = line.split("\t");
                if (f.length < 4) continue;
                String[] p = f[3].split(",");
                int[] pool = new int[p.length];
                for (int i = 0; i < p.length; i++) pool[i] = Integer.parseInt(p[i].trim());
                out.add(new Exchange(Integer.parseInt(f[0]), Integer.parseInt(f[1]), Integer.parseInt(f[2]), pool));
            }
        } catch (java.io.IOException | NumberFormatException e) {
            android.util.Log.w("ZaxMod", "rare_exchange.tsv", e);
        }
        exchanges = out;
        return out;
    }
    /** What the engine read of the items asked for: count (pouch and box), room in the box, the game's name. */
    static final class Held {
        final int item, count, room;
        final String name;
        Held(int item, int count, int room, String name) { this.item = item; this.count = count; this.room = room; this.name = name; }
    }
    static void exchangeRead(int[] items) { try { exchangeAsk(items); } catch (UnsatisfiedLinkError ignored) {} }
    /** The last reading; `can[0]`: a trade can be made now (in a town, no menu of the game open). */
    static java.util.Map<Integer, Held> exchangeHeld(boolean[] can) {
        java.util.Map<Integer, Held> out = new java.util.HashMap<>();
        String text;
        try { text = exchangeText(); } catch (UnsatisfiedLinkError older) { return out; }
        if (text == null) return out;
        String[] lines = text.split("\n");
        if (can != null && can.length > 0) can[0] = lines.length > 0 && lines[0].equals("1");
        for (int i = 1; i < lines.length; i++) {
            int tab = lines[i].indexOf('\t');
            if (tab < 0) continue;
            String[] f = lines[i].substring(0, tab).split(" ");
            if (f.length < 3) continue;
            try {
                int item = Integer.parseInt(f[0]);
                out.put(item, new Held(item, Integer.parseInt(f[1]), Integer.parseInt(f[2]), lines[i].substring(tab + 1)));
            } catch (NumberFormatException ignored) {}
        }
        return out;
    }
    static void trade(int rare, int[] items, int[] counts) { try { exchangeTrade(rare, items, counts); } catch (UnsatisfiedLinkError ignored) {} }
    /** 0 none yet, 1 done, 2 not enough, 3 no room in the box, 4 not now. */
    static int tradeResult() { try { return exchangeState(); } catch (UnsatisfiedLinkError e) { return 4; } }

    // ── (0.4.44) the weapon tree (the mod's, in the port: the engine reads the class and buys) ────────────────
    static final String PREF_TREE = "arbolDeArmas";
    static boolean treeOn(Context c) { return c.getSharedPreferences("radial", 0).getBoolean(PREF_TREE, false); }
    static void treeOn(Context c, boolean on) { c.getSharedPreferences("radial", 0).edit().putBoolean(PREF_TREE, on).apply(); }

    static void treeRead(int type) { try { treeAsk(type); } catch (UnsatisfiedLinkError ignored) {} }
    /** (0.4.56) The engine's last reading of a class as it wrote it (ZaxTreeModel reads it), or null. */
    static String treeRaw() { try { return treeText(); } catch (UnsatisfiedLinkError older) { return null; } }
    /** kind 1 forge, 2 upgrade a copy in the box. */
    static void treeBuy(Context c, int kind, int type, int id) { try { treeBuy(kind, type, id); } catch (UnsatisfiedLinkError ignored) {} }
    /** 0 none yet, 1 done, 2 materials, 3 box full, 4 not offered or not now, 5 money, 6 no copy to upgrade. */
    static int treeResult() { try { return treeState(); } catch (UnsatisfiedLinkError e) { return 4; } }

    // ── (0.4.57) the tree in the Smithy itself: a weapon class chosen in «Crear arma» opens it where the game has
    // its list (the engine's zax_smithy_tree.h; the screen is ZaxTreeScreen, shown by ZaxSmithyTree) ────────────
    /** `wanted`: the switch is on and the app can draw the tree. What there is: the low byte 0 nothing, 1 entered,
     *  2 open; the class in the next byte; from bit 16 the tree's number. -1: an engine without it. */
    static int smithy(boolean wanted) { try { return smithyState(wanted); } catch (UnsatisfiedLinkError older) { return -1; } }
    /** The keys the Smithy read since the last call, a letter and a digit each (U, D and their rows, L, R, A; B too
     *  while a window of the app is open), or null. */
    static String smithyPressed() { try { return smithyKeys(); } catch (UnsatisfiedLinkError older) { return null; } }
    /** The weapon under the cursor into the game's own panels, as `way` (0 its create recipe, 1 its upgrade), with
     *  the game's sound `sound` (0 none). */
    static void smithyShow(int serial, int id, int way, int sound) { try { smithyOrder(serial, 1, id, way, sound); } catch (UnsatisfiedLinkError ignored) {} }
    static void smithyLeave(int serial) { try { smithyOrder(serial, 2, 0, 0, 0); } catch (UnsatisfiedLinkError ignored) {} }
    /** The weapon's «nuevo» mark is seen (as the game's when the weapon is chosen). */
    static void smithySeen(int serial, int id) { try { smithyOrder(serial, 3, id, 0, 0); } catch (UnsatisfiedLinkError ignored) {} }
    static void smithySound(int serial, int sound) { try { smithyOrder(serial, 4, 0, 0, sound); } catch (UnsatisfiedLinkError ignored) {} }
    /** A window of the app's is open over the tree: every key is its (B too). */
    static void smithyWindow(boolean on) { try { smithyModal(on); } catch (UnsatisfiedLinkError ignored) {} }
    /** (0.4.57d) The palico's piece `id` made by the game's own list (its own question): the tree goes away meanwhile. */
    static void smithyPalico(int serial, int id) { try { smithyOrder(serial, 5, id, 0, 0); } catch (UnsatisfiedLinkError ignored) {} }
    /** (0.4.57d) From Hone's tree on to the game's own choices of honing (the weapon chosen in the box). */
    static void smithyHone(int serial, int id) { try { smithyOrder(serial, 6, id, 0, 0); } catch (UnsatisfiedLinkError ignored) {} }
    /** (0.4.57d) The Smithy's menu line of layered gear: `wanted` (layered gear on), `closed` (its screen was closed).
     *  Bit 0: the line was chosen, the Smithy waits for the layered gear; bit 1: the line is in the menus. -1: an engine
     *  without it. */
    static int smithyLayered(boolean wanted, boolean closed) {
        try { return smithyLine(wanted, closed); } catch (UnsatisfiedLinkError older) { return -1; }
    }
    /** (0.4.58) The Smithy's layered gear screen: its level (low 4 bits: 0 none, 1 the entry, 2 the looks), the character
     *  (bits 4-7: 0 the hunter, 1-2 a cat), from bit 16 the number of the looks shown. -1: an engine without it. */
    static int smithyLooks() { try { return smithyLooksState(); } catch (UnsatisfiedLinkError older) { return -1; } }
    static String smithyLooksRaw() { try { return smithyLooksText(); } catch (UnsatisfiedLinkError older) { return null; } }
    /** The look under the screen's cursor (a piece, 0 none, -1 its own) for the part `part`: the game's preview wears it. */
    static void smithyLook(int serial, int part, int look, int sound) { try { smithyOrder(serial, 10, look, part, sound); } catch (UnsatisfiedLinkError ignored) {} }
    static void smithyLookChosen(int serial, int sound) { try { smithyOrder(serial, 11, 0, 0, sound); } catch (UnsatisfiedLinkError ignored) {} }
    static void smithyLooksBack(int serial) { try { smithyOrder(serial, 13, 0, 0, 0); } catch (UnsatisfiedLinkError ignored) {} }

    // ── (0.4.44) layered gear (the mod's, in the port: a look per piece, the game's tables changed in the town) ───
    static final String PREF_LAYERED = "equipoPorCapas", PREF_LOOKS = "capasAspectos";
    /** (171, Zax: «que el botón o la opción no aparezca, que esté suspendido; ya en una update lo revivimos») Layered gear
     *  is suspended: off for everyone whatever was saved (the saved switch and looks are kept for when it comes back), so
     *  its button in the town, the Smithy's line and its looks are not there. */
    static final boolean LAYERED_SUSPENDED = true;
    static boolean layeredOn(Context c) { return !LAYERED_SUSPENDED && c.getSharedPreferences("radial", 0).getBoolean(PREF_LAYERED, false); }
    static void layeredOn(Context c, boolean on) {
        c.getSharedPreferences("radial", 0).edit().putBoolean(PREF_LAYERED, on).apply();
        pushLooks(c);
    }
    /** The looks chosen: "type:id" -> look (a piece of the same type, 0 no armour). */
    static java.util.Map<String, Integer> looks(Context c) {
        java.util.Map<String, Integer> out = new java.util.LinkedHashMap<>();
        for (String part : c.getSharedPreferences("radial", 0).getString(PREF_LOOKS, "").split(";")) {
            int eq = part.indexOf('=');
            if (eq < 0) continue;
            try { out.put(part.substring(0, eq), Integer.parseInt(part.substring(eq + 1))); } catch (NumberFormatException ignored) {}
        }
        return out;
    }
    /** The look of the piece (type, id): -1 its own. */
    static int look(Context c, int type, int id) {
        Integer v = looks(c).get(type + ":" + id);
        return v == null ? -1 : v;
    }
    static void look(Context c, int type, int id, int look) {
        java.util.Map<String, Integer> all = looks(c);
        if (look < 0) all.remove(type + ":" + id); else all.put(type + ":" + id, look);
        StringBuilder text = new StringBuilder();
        for (java.util.Map.Entry<String, Integer> e : all.entrySet()) {
            if (text.length() > 0) text.append(';');
            text.append(e.getKey()).append('=').append(e.getValue());
        }
        c.getSharedPreferences("radial", 0).edit().putString(PREF_LOOKS, text.toString()).apply();
        pushLooks(c);
    }
    /** 0 the engine has none of ours yet this run, 1 it has the looks, 2 it was told none (the mod in the game). */
    private static int looksPushed;
    private static boolean modInGame;
    /** The engine given the looks (none with the option off, or with the mod's own code in the game). */
    static void pushLooks(Context c) {
        java.util.List<Integer> flat = new java.util.ArrayList<>();
        if (layeredOn(c) && !modInGame)
            for (java.util.Map.Entry<String, Integer> e : looks(c).entrySet()) {
                String[] k = e.getKey().split(":");
                if (k.length != 2) continue;
                try {
                    flat.add(Integer.parseInt(k[0]));
                    flat.add(Integer.parseInt(k[1]));
                    flat.add(e.getValue());
                } catch (NumberFormatException ignored) {}
                if (flat.size() >= 3 * 64) break;
            }
        int[] out = new int[flat.size()];
        for (int i = 0; i < out.length; i++) out[i] = flat.get(i);
        try { layeredSet(out); looksPushed = modInGame ? 2 : 1; } catch (UnsatisfiedLinkError ignored) {}
    }
    /** From the touch controls' poll: the looks kept go to the engine once a run (taken off if the mod's own code
     *  turns up in the game: its layered gear is the game's then). */
    static void pushLooksOnce(Context c, boolean modFound) {
        modInGame = modFound;
        if (looksPushed == 0 ? layeredOn(c) || modFound : looksPushed != (modFound ? 2 : 1)) pushLooks(c);
    }
    static final class Piece {
        final int type, id, rarity;   // (rarity: 0 the first, as the game's tables have it; 0.4.55)
        final String name;
        Piece(int type, int id, int rarity, String name) { this.type = type; this.id = id; this.rarity = rarity; this.name = name; }
    }
    static void layeredRead() { try { layeredAsk(); } catch (UnsatisfiedLinkError ignored) {} }
    /** The last reading: `can[0]` in a town now; `worn` the weapon then body, arms, waist, legs, head; the looks offered. */
    static java.util.List<Piece> layeredPieces(boolean[] can, java.util.List<Piece> worn) {
        java.util.List<Piece> offered = new java.util.ArrayList<>();
        String text;
        try { text = layeredText(); } catch (UnsatisfiedLinkError older) { return offered; }
        if (text == null || text.isEmpty()) return offered;
        String[] lines = text.split("\n");
        if (can != null && can.length > 0) can[0] = lines[0].equals("1");
        for (int i = 1; i < lines.length; i++) {
            int tab = lines[i].indexOf('\t');
            if (tab < 0) continue;
            String[] f = lines[i].substring(0, tab).split(" ");
            if (f.length < 3) continue;
            try {
                Piece p = new Piece(Integer.parseInt(f[1]), Integer.parseInt(f[2]), f.length > 3 ? Integer.parseInt(f[3]) : 0,
                    lines[i].substring(tab + 1));
                if (f[0].equals("W")) { if (worn != null) worn.add(p); } else offered.add(p);
            } catch (NumberFormatException ignored) {}
        }
        return offered;
    }

    static java.util.List<HornRow> hornRows() {
        java.util.List<HornRow> out = new java.util.ArrayList<>();
        String text;
        try { text = hornText(); } catch (UnsatisfiedLinkError older) { return out; }
        if (text == null) return out;
        for (String line : text.split("\n")) {
            int tab = line.indexOf('\t');
            if (tab < 0) continue;
            String[] f = line.substring(0, tab).trim().split(" ");
            if (f.length < 9) continue;
            try {
                HornRow r = new HornRow();
                for (int i = 0; i < 4; i++) r.notes[i] = Integer.parseInt(f[i]);
                r.count = Integer.parseInt(f[4]); r.lit = Integer.parseInt(f[5]); r.state = Integer.parseInt(f[6]);
                r.effect = Integer.parseInt(f[7]); r.seconds = Integer.parseInt(f[8]);
                r.name = line.substring(tab + 1);
                out.add(r);
            } catch (NumberFormatException ignored) {}
        }
        return out;
    }
    /** 0 waiting, 1 on the bar, 2 not carried, 3 not now. */
    static int wheelResult() { try { return wheelState(); } catch (UnsatisfiedLinkError e) { return 3; } }

    // ── the pairs: what both do, one of them at a time ──────────────────────────────────────────────────────────────
    static final int PAIR_LOCK = 0, PAIR_DAMAGE = 1, PAIR_CAMERA = 2, PAIR_MAP = 3;
    static final int USE_NONE = 0, USE_PORT = 1, USE_MOD = 2, USE_BOTH = 3;
    // (0.4.46) their names and hints went with the panel's rows: Menú › Funciones has what the port does

    /** Whether the pair can be chosen with this build of the mod. */
    static boolean pairShown(State s, int pair) {
        switch (pair) {
            case PAIR_LOCK: return s.has(LOCK);
            case PAIR_DAMAGE: return s.has(DAMAGE);
            case PAIR_CAMERA: return s.has(MODERN_CAMERA);
            default: return s.found;
        }
    }

    /** Which of the two acts now. */
    static int pairUse(State s, int pair) {
        boolean port, hf;
        switch (pair) {
            case PAIR_LOCK: port = port(0) == 1; hf = s.on(LOCK); break;
            case PAIR_DAMAGE: port = portRead("damage_numbers") == 1; hf = s.on(DAMAGE); break;
            case PAIR_CAMERA: {
                // the controller's right stick reaches the game only as its C-stick: then the mod's camera turns it
                boolean stick = port(1) == 1;
                port = !stick; hf = stick && s.on(MODERN_CAMERA); break;
            }
            default: {
                port = !mapNeutral(); hf = !port; break;
            }
        }
        return (port ? USE_PORT : 0) | (hf ? USE_MOD : 0);
    }

    /** The pair to `use` (USE_PORT or USE_MOD): the one on, the other off. False when something didn't take. */
    static boolean pairChoose(Context c, State s, int pair, int use) {
        boolean hf = use == USE_MOD;
        switch (pair) {
            case PAIR_LOCK: return set(LOCK, hf ? 1 : 0) & setPort(0, !hf);
            case PAIR_DAMAGE: return set(DAMAGE, hf ? 1 : 0) & portWrite("damage_numbers", hf ? 0 : 1);
            case PAIR_CAMERA: return set(MODERN_CAMERA, hf ? 1 : 0) & setPort(1, hf);
            default: {
                SharedPreferences p = c.getSharedPreferences("radial", 0);
                if (hf) {
                    int x = portRead("hud_map_x"), y = portRead("hud_map_y");
                    if (x >= 0 && y >= 0 && (x != 50 || y != 50)) p.edit().putInt(PREF_MAP_X, x).putInt(PREF_MAP_Y, y).apply();
                    return portWrite("hud_map_x", 50) & portWrite("hud_map_y", 50);
                }
                int x = p.getInt(PREF_MAP_X, 50), y = p.getInt(PREF_MAP_Y, 50);
                return portWrite("hud_map_x", x) & portWrite("hud_map_y", y);
            }
        }
    }
    /** The port's map has a place of its own to go back to (else Port and the mod put it in the same place). */
    static boolean mapSaved(Context c) {
        SharedPreferences p = c.getSharedPreferences("radial", 0);
        return p.getInt(PREF_MAP_X, 50) != 50 || p.getInt(PREF_MAP_Y, 50) != 50;
    }
    private static boolean mapNeutral() {
        int x = portRead("hud_map_x"), y = portRead("hud_map_y");
        return x < 0 || y < 0 || (x == 50 && y == 50);
    }
    private static int portRead(String key) {
        try { return ZaxRadial.nativeRead(key); } catch (UnsatisfiedLinkError e) { return -1; }
    }
    private static boolean portWrite(String key, int value) {
        try { return ZaxRadial.nativeWrite(key, value); } catch (UnsatisfiedLinkError e) { return false; }
    }

    // ── its own options, as the panel shows them ────────────────────────────────────────────────────────────────────
    /** A row of the panel: one of its options, the text the port gives it and the names of its values. */
    static final class Row {
        final int id;
        final String group, name, help;
        final String[] values;
        Row(int id, String group, String name, String help, String values) {
            this.id = id; this.group = group; this.name = name; this.help = help;
            this.values = values == null ? null : values.split("\\|");
        }
        boolean toggle() { return values == null; }
        String value(int place) {
            if (values == null) return place == 1 ? "Sí" : "No";
            return place >= 0 && place < values.length ? values[place] : "Valor " + (place + 1);
        }
    }
    static final String GROUP_PLAY = "Al jugar", GROUP_LOOK = "Interfaz", GROUP_CAMERA = "Cámara",
        GROUP_DAMAGE = "Sus números de daño";
    // The values' names are the mod's own Spanish ones (curated mod_settings.json), in its order.
    static final Row[] ROWS = {
        new Row(HOLD_A, GROUP_PLAY, "Mantener A para recoger", "Mantén A para recolectar, minar y tallar sin soltar, y para coger las recompensas una tras otra.", null),
        new Row(FAST_TEXT, GROUP_PLAY, "Texto rápido", "Mantén B para que las charlas pasen deprisa. Las preguntas y los menús te esperan.", null),
        new Row(INTRO_SKIP, GROUP_PLAY, "Saltar la presentación del monstruo", "START la salta cuando el juego lo permite; el botón Saltar del port también.", null),
        new Row(DEATH_CAMERA, GROUP_PLAY, "Saltar la cámara final", "START salta la cámara sobre el monstruo abatido al acabar la misión.", null),
        new Row(BOX, GROUP_PLAY, "Equipo en cualquier caja", "Gestiona tu equipo en todas las cajas de objetos, no solo en casa.", null),
        new Row(KEYBOARD, GROUP_PLAY, "Teclado del sistema para nombres", "Los nombres y el chat abren el cuadro de texto del port en vez del teclado del juego.", null),
        new Row(HORN, GROUP_LOOK, "Canciones de la cornamusa", "Con una cornamusa, sus melodías arriba; las notas que tocas las iluminan.", null),
        new Row(HORN_COLOUR, GROUP_LOOK, "Color de las canciones", "Melodías con su efecto activo en verde; morado tras un encore.", "Fondo|Texto"),
        new Row(STARS, GROUP_LOOK, "Estrellas de mejora", "Una estrella en objetos como la megapoción; dos en la munición de nivel 3.", null),
        new Row(STARS_COLOUR, GROUP_LOOK, "Color de las estrellas", "El color de las estrellas de los objetos mejorados.", "Amarillo|Blanco"),
        new Row(RARE, GROUP_LOOK, "Recompensas raras que brillan", "En la pantalla de recompensas brillan las gemas y otros materiales raros.", null),
        new Row(HONING, GROUP_LOOK, "Brillo de las armas perfeccionadas", "Cambia en la siguiente misión o al cambiar de arma.", null),
        new Row(LAYERED, GROUP_LOOK, "Armadura superpuesta a la vista", "Muestra tu equipo superpuesto y el de los demás. No: el equipo real; no pierdes nada.", null),
        new Row(SMITHY, GROUP_LOOK, "Armas de la forja", "La lista del juego o un árbol de mejoras.", "Lista|Árbol"),
        new Row(TOWN_MAP, GROUP_LOOK, "Minimapa del pueblo al llegar", "Si sale al llegar al pueblo. Su botón Mapa lo muestra u oculta igual.", "Visible|Oculto"),
        new Row(CAMERA_SPEED, GROUP_CAMERA, "Velocidad con la cruceta", "La velocidad máxima de la cámara al girarla con la cruceta.", "Del juego (1x)|1,5x|2x|2,5x|3x|3,5x|4x|4,5x|5x"),
        new Row(DISTANCE, GROUP_CAMERA, "Distancia de la cámara", "Lo lejos que queda la cámara del cazador.", "Del juego (1x)|0,5x|0,6x|0,7x|0,8x|0,9x|1,1x|1,25x|1,5x|1,75x|2x"),
        new Row(MODERN_SPEED, GROUP_CAMERA, "Cámara mejorada: velocidad", "Cuánto gira su cámara con el stick C a fondo.", "0,25x|0,5x|0,75x|1x|1,25x|1,5x|1,75x|2x|2,5x|3x|3,5x|4x"),
        new Row(MODERN_ACCEL, GROUP_CAMERA, "Cámara mejorada: aceleración", "Lo rápido que llega a esa velocidad.", "25 %|50 %|75 %|100 %|125 %|150 %|200 %|250 %|300 %|350 %|400 %"),
        new Row(DAMAGE_OTHER, GROUP_DAMAGE, "Todo el daño", "Todo el daño al monstruo, no solo el tuyo. Nunca el de los felynes.", null),
        new Row(DAMAGE_STYLE, GROUP_DAMAGE, "Estilo", "Wilds: estrellas. Rise: cortes. Clásico: marcas rectas.", "Wilds|Rise|Clásico"),
        new Row(DAMAGE_SIZE, GROUP_DAMAGE, "Tamaño", "Lo grandes que son los números.", "0,5x|0,75x|1x|1,25x|1,5x|1,75x|2x|2,25x|2,5x|2,75x|3x|3,25x|3,5x|3,75x|4x"),
        new Row(DAMAGE_TIME, GROUP_DAMAGE, "Duración", "Cuánto dura cada número en la pantalla.", "0,4 s|0,5 s|0,6 s|0,7 s|0,8 s|0,9 s|1 s|1,2 s|1,4 s|1,6 s|1,8 s|2 s"),
    };

}
