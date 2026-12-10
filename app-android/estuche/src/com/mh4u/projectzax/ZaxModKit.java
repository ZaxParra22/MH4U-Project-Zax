// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.content.Context;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Locale;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Mods que se añaden por separado y no forman parte de la app. Un mod.json declara uno de dos tipos:
 * "ajustes" enciende interruptores que el motor ya ofrece, y "nativo" trae una biblioteca ARM64 propia;
 * un mod "nativo" puede traer además sus "ajustes". La app valida el paquete, recuerda si está activado y
 * lo aplica en la partida; no contiene el mod.
 */
final class ZaxModKit {
    static final String SWITCHES = "ajustes", NATIVE = "nativo";
    /**
     * (0.2.0-beta, Zax: «quiero mod en zip no integrado al juego, quiero probarlo primero») "interfaz": a part of the
     * app's own interface that stays off until a mod switches it on, named by "funcion" (one of UI_FUNCTIONS). Its
     * switch is the app's own, not the engine's: it applies at once, in or out of the game.
     */
    static final String INTERFACE = "interfaz";
    static final String UI_ITEMS_XX = "seleccion_objetos_xx";
    private static final Set<String> UI_FUNCTIONS = new HashSet<>(Arrays.asList(UI_ITEMS_XX));
    private static final String UI_PREFS = "mods_interfaz";
    /** Whether that part of the interface is on: by its switch in the menu (Funciones) or by a mod of interface. */
    static boolean uiOn(Context c, String function) {
        return c != null && (c.getSharedPreferences(UI_PREFS, 0).getBoolean(function, false) || menuOn(c, function));
    }
    // (0.2.0-beta, Zax: «intégralo») its own switch in Menú › Funciones, kept apart from the mod's (a mod that leaves the
    // list switches off only what it switched on)
    static boolean menuOn(Context c, String function) {
        return c != null && c.getSharedPreferences(UI_PREFS, 0).getBoolean(function + "_menu", false);
    }
    static void menuOn(Context c, String function, boolean on) {
        c.getSharedPreferences(UI_PREFS, 0).edit().putBoolean(function + "_menu", on).apply();
    }
    // (Zax: «barra de objetos y otro a su abajo menú radial») two switches in the menu: the bar and the wheel apart.
    // The mod «Selección de objetos MHXX» turns on both.
    static final String UI_WHEEL_XX = "rueda_objetos_xx";
    static boolean barOn(Context c) {
        return c != null && (c.getSharedPreferences(UI_PREFS, 0).getBoolean(UI_ITEMS_XX, false) || menuOn(c, UI_ITEMS_XX));
    }
    static boolean wheelOn(Context c) {
        return false;  // (135, Zax: «quitamos el XX»: the radial is the port's own, always; the XX bar stays its own switch)
    }
    private static void syncInterface(Context c, JSONObject row, JSONObject m) {
        boolean on = row.optBoolean("enabled");
        String f = m.optString("funcion");
        if (c.getSharedPreferences(UI_PREFS, 0).getBoolean(f, false) != on)
            c.getSharedPreferences(UI_PREFS, 0).edit().putBoolean(f, on).apply();
        try { row.put(APPLIED, on); } catch (org.json.JSONException ignored) {}
    }
    private static final String GAME = "0004000000126300";
    /** Where a row remembers that its switches are written in the engine: a mod of switches, and a native mod's own. */
    private static final String APPLIED = "applied", SWITCHES_APPLIED = "ajustes_aplicados";
    private static final Set<String> loaded = new HashSet<>();
    private static boolean session, settled, cleared;
    private static long nextPoll, nextClear;
    private static int tries;

    private ZaxModKit() {}

    static boolean handles(String type) { return SWITCHES.equals(type) || NATIVE.equals(type) || INTERFACE.equals(type); }

    /**
     * (0.4.37) What the mods «Barra y daño del monstruo», «Beber en marcha», «Fijación» and «Enfoque al monstruo» did is
     * part of the port, on always, with no switch: those mods (any version: a mod of switches that are all theirs, or
     * the library of Fijación) are not added, not shown, not loaded, and leave the list of whoever had them.
     */
    static final Set<String> BUILT_IN_SWITCHES = new HashSet<>(Arrays.asList(
        "monster_health_bar", "damage_numbers", "lock_light", "drink_walk", "drink_legs", "monster_focus",
        "vitals_bars", "vitals_style"));  // (0.4.59: «Barras vivas» is part of the port too, on from the start)
    static final String BUILT_IN_LIBRARY = "arm64-v8a/libzaxmod_fijacion.so";
    static boolean builtIn(JSONObject m) {
        if (NATIVE.equals(m.optString("tipo"))) return BUILT_IN_LIBRARY.equals(m.optString("biblioteca"));
        JSONObject values = m.optJSONObject("ajustes");
        if (!SWITCHES.equals(m.optString("tipo")) || values == null || values.length() == 0) return false;
        for (Iterator<String> keys = values.keys(); keys.hasNext();) if (!BUILT_IN_SWITCHES.contains(keys.next())) return false;
        return true;
    }
    /** The row of the list is one of those mods (its package read again). */
    static boolean builtIn(Context c, JSONObject row) {
        if (!handles(row.optString("type"))) return false;
        try { return builtIn(manifest(ZaxPackStore.content(c, row))); }
        catch (Exception unread) { return false; }
    }

    private static JSONObject manifest(File dir) throws Exception {
        File file = new File(dir, "mod.json");
        if (!file.isFile() || file.length() > 65536) throw new IOException("Falta mod.json.");
        return new JSONObject(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8));
    }

    static boolean is(File dir) {
        try { return handles(manifest(dir).optString("tipo")); }
        catch (Exception absent) { return false; }
    }

    private static String sha256(File file) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream in = new FileInputStream(file)) {
            byte[] chunk = new byte[65536];
            for (int n; (n = in.read(chunk)) != -1;) digest.update(chunk, 0, n);
        }
        StringBuilder text = new StringBuilder();
        for (byte b : digest.digest()) text.append(String.format(Locale.ROOT, "%02x", b & 255));
        return text.toString();
    }

    private static void checkSwitches(JSONObject values) throws Exception {
        if (values == null || values.length() == 0 || values.length() > 16)
            throw new IOException("El mod no indica qué ajustes del motor cambia.");
        for (Iterator<String> keys = values.keys(); keys.hasNext();) {
            String key = keys.next();
            if (!key.matches("[a-z0-9_]{1,40}") || !(values.get(key) instanceof Integer))
                throw new IOException("Ajuste no válido en el mod: " + key);
        }
    }

    /** Checks the package and returns its manifest. */
    static JSONObject verify(File dir) throws Exception {
        JSONObject m = manifest(dir);
        String type = m.optString("tipo"), name = m.optString("nombre").trim();
        if (name.isEmpty() || name.length() > 60) throw new IOException("El mod no indica su nombre.");
        if (!GAME.equals(m.optString("juego", GAME))) throw new IOException("El mod es de otro juego.");
        if (SWITCHES.equals(type)) {
            checkSwitches(m.optJSONObject("ajustes"));
        } else if (NATIVE.equals(type)) {
            String library = m.optString("biblioteca");
            if (!library.matches("arm64-v8a/libzaxmod_[a-z0-9_]{1,40}\\.so"))
                throw new IOException("El mod debe traer arm64-v8a/libzaxmod_nombre.so.");
            File file = new File(dir, library);
            if (!file.isFile() || file.length() < 64 || file.length() > (8L << 20))
                throw new IOException("Falta la biblioteca del mod.");
            byte[] head = new byte[20];
            try (InputStream in = new FileInputStream(file)) {
                if (in.read(head) != head.length) throw new IOException("La biblioteca del mod está incompleta.");
            }
            if (head[0] != 0x7f || head[1] != 'E' || head[2] != 'L' || head[3] != 'F' || head[4] != 2 || head[5] != 1
                    || head[16] != 3 || head[18] != (byte) 0xb7 || head[19] != 0)
                throw new IOException("La biblioteca del mod no es una biblioteca compartida ARM64.");
            String expected = m.optString("sha256");
            if (expected.isEmpty() || !expected.equalsIgnoreCase(sha256(file)))
                throw new IOException("La biblioteca no coincide con la huella que declara el mod.");
            if (m.has("ajustes")) checkSwitches(m.optJSONObject("ajustes"));  // (its own switches, beside the library)
        } else if (INTERFACE.equals(type)) {
            if (!UI_FUNCTIONS.contains(m.optString("funcion")))
                throw new IOException("Esta versión del port no tiene la parte de interfaz que pide el mod.");
        } else throw new IOException("Tipo de mod no admitido.");
        return m;
    }

    /** What the mod says it does, for the panel's detail line. */
    static String describe(Context c, JSONObject row) {
        String kind = SWITCHES.equals(row.optString("type")) ? "Ajustes del motor · Se aplican en la partida"
                    : INTERFACE.equals(row.optString("type")) ? "Interfaz del port · Se aplica al momento"
                                                              : "Biblioteca propia del mod · Trabaja durante la partida";
        try {
            String text = manifest(ZaxPackStore.content(c, row)).optString("descripcion").trim();
            return text.isEmpty() ? kind : kind + "\n" + text;
        } catch (Exception unread) { return kind; }
    }

    private static File home(Context c, String id) throws IOException {
        if (!id.matches("[a-f0-9-]{36}")) throw new IOException("Identificador inválido.");
        return new File(c.getFilesDir(), "mods-nativos/" + id);
    }

    /** True in the game process once the engine answers. The file manager runs without the engine. */
    private static boolean engine() {
        try { ZaxRadial.nativeRead("drink_walk"); return true; }
        catch (UnsatisfiedLinkError absent) { return false; }
    }

    /**
     * Brings the engine's switches in line with the row; `applied` is the row's note that they are written.
     * Returns false while the engine cannot be asked.
     */
    private static boolean syncSwitches(JSONObject row, JSONObject m, String applied) throws Exception {
        boolean wanted = row.optBoolean("enabled"), written = row.optBoolean(applied);
        if (wanted == written) return true;
        if (!engine()) return false;
        JSONObject values = m.getJSONObject("ajustes");
        JSONObject before = wanted ? new JSONObject() : row.optJSONObject("previo");
        for (Iterator<String> keys = values.keys(); keys.hasNext();) {
            String key = keys.next();
            int now = ZaxRadial.nativeRead(key);
            if (now < 0) {
                if (!session) throw new IOException("El motor de esta versión no ofrece el ajuste «" + key + "».");
                return false; // the engine is still starting; the poll tries again
            }
            int target = wanted ? values.getInt(key) : before == null ? 0 : before.optInt(key, 0);
            if (wanted) before.put(key, now);
            if (now != target && (!ZaxRadial.nativeWrite(key, target) || ZaxRadial.nativeRead(key) != target))
                throw new IOException("El motor rechazó el ajuste «" + key + "».");
        }
        if (wanted) row.put("previo", before); else row.remove("previo");
        row.put(applied, wanted);
        return true;
    }

    private static void syncNative(Context c, JSONObject row, File content, JSONObject m) throws Exception {
        File folder = home(c, row.getString("id"));
        boolean wanted = row.optBoolean("enabled");
        if (!wanted && !folder.isDirectory()) return;
        ZaxPackFiles.mkdir(folder);
        File source = new File(content, m.getString("biblioteca")), library = new File(folder, source.getName());
        if (wanted && (!library.isFile() || library.length() != source.length())) {
            File fresh = new File(folder, source.getName() + ".nuevo");
            Files.copy(source.toPath(), fresh.toPath(), StandardCopyOption.REPLACE_EXISTING);
            if (!fresh.setReadOnly() || !fresh.renameTo(library)) throw new IOException("No se pudo instalar la biblioteca del mod.");
        }
        // The library reads this file about once a second: 1 works, 0 idles.
        ZaxPackFiles.writeAtomic(new File(folder, "estado"), wanted ? "1" : "0");
        if (wanted && session && loaded.add(library.getPath())) {
            try { System.load(library.getPath()); }
            catch (UnsatisfiedLinkError failure) {
                loaded.remove(library.getPath());
                throw new IOException("Android no pudo cargar la biblioteca del mod: " + failure.getMessage());
            }
        }
        row.put(APPLIED, wanted && loaded.contains(library.getPath()));
    }

    /** The switch of the list. The row is updated in place; the caller stores the list. */
    static synchronized String set(Context c, JSONObject row, File content, boolean on) throws Exception {
        JSONObject m = verify(content);
        String name = m.getString("nombre").trim();
        row.put("enabled", on);
        if (INTERFACE.equals(m.getString("tipo"))) {
            syncInterface(c, row, m);
            return name + (on ? " activo." : " desactivado.");
        }
        if (SWITCHES.equals(m.getString("tipo"))) {
            if (syncSwitches(row, m, APPLIED)) return name + (on ? " activo." : " desactivado.");
            return on ? name + " se activará al entrar en la partida." : name + " se desactivará al entrar en la partida.";
        }
        syncNative(c, row, content, m);
        boolean switched = !m.has("ajustes") || syncSwitches(row, m, SWITCHES_APPLIED);
        if (!on) return switched ? name + " desactivado." : name + " se desactivará del todo al entrar en la partida.";
        return row.optBoolean(APPLIED) && switched ? name + " activo." : name + " se cargará al entrar en la partida.";
    }

    /** Switches that are still written in the engine cannot be forgotten from outside the game. */
    static synchronized void retire(Context c, JSONObject row, File content) throws Exception {
        boolean written = SWITCHES.equals(row.optString("type")) ? row.optBoolean(APPLIED) : row.optBoolean(SWITCHES_APPLIED);
        if (written && !engine()) throw new IOException("Desactiva este mod dentro de la partida antes de retirarlo.");
        set(c, row, content, false);
        if (row.optBoolean(SWITCHES_APPLIED) || (SWITCHES.equals(row.optString("type")) && row.optBoolean(APPLIED)))
            throw new IOException("Espera a que la partida termine de abrirse y vuelve a retirarlo.");
    }

    static String state(Context c, JSONObject row) {
        boolean wanted = row.optBoolean("enabled"), applied = row.optBoolean(APPLIED);
        if (INTERFACE.equals(row.optString("type"))) return wanted ? "Activo" : "Inactivo";
        if (SWITCHES.equals(row.optString("type")))
            return wanted ? applied ? "Activo" : "Se activa al entrar en la partida"
                          : applied ? "Se desactiva al entrar en la partida" : "Inactivo";
        if (!wanted) return "Inactivo";
        try {
            File report = new File(home(c, row.optString("id")), "informe.txt");
            if (report.isFile() && report.length() <= 200 && System.currentTimeMillis() - report.lastModified() < 15000) {
                String line = new String(Files.readAllBytes(report.toPath()), StandardCharsets.UTF_8).trim();
                if (!line.isEmpty()) return line;
            }
        } catch (IOException unread) { /* falls through */ }
        return "Activo · trabaja durante la partida";
    }

    /**
     * 0.4.30: the list starts empty. What earlier versions listed by themselves (the quick drink's cheat they offered,
     * and the two mods 0.4.29 listed, whose rows say they came with the app) leaves the list, switched off first:
     * a switch that is written in the engine is put back through the engine, so this waits for the game. A mod the
     * player added from a file of theirs stays. Once.
     */
    private static void clearPreloaded(Context c) {
        long now = android.os.SystemClock.uptimeMillis();
        if (cleared || now < nextClear) return;
        nextClear = now + 1000;
        try {
            File mark = new File(ZaxPackStore.root(c), "precargados-fuera.txt");
            if (mark.isFile()) { cleared = true; return; }
            if (!engine()) return;
            boolean offered = new File(ZaxPackStore.root(c), "trago-1.ofrecido").isFile();
            JSONArray rows = ZaxPackStore.read(c), kept = new JSONArray();
            boolean waiting = false;
            for (int i = 0; i < rows.length(); i++) {
                JSONObject row = rows.getJSONObject(i);
                String type = row.optString("type");
                boolean preloaded = "trucos".equals(type) ? offered
                        : handles(type) && row.optString("source").startsWith("MH4U-project Zax · v1.0");
                if (!preloaded || INTERFACE.equals(type)) { kept.put(row); continue; }
                try {
                    File content = ZaxPackStore.content(c, row);
                    if ("trucos".equals(type)) {
                        if (ZaxDrinkMod.state() == 1) ZaxDrinkMod.apply(content, false);
                    } else {
                        JSONObject m = verify(content);
                        row.put("enabled", false);
                        boolean plain = SWITCHES.equals(type);
                        if (!plain) syncNative(c, row, content, m);
                        if ((plain || m.has("ajustes")) && !syncSwitches(row, m, plain ? APPLIED : SWITCHES_APPLIED)) {
                            waiting = true; kept.put(row); continue;  // (the engine is still starting: next second)
                        }
                    }
                } catch (Exception | UnsatisfiedLinkError broken) {
                    android.util.Log.w("ZaxMods", row.optString("name") + " sale de la lista sin poder apagarse: " + broken.getMessage());
                }
                ZaxPackStore.markForRemoval(c, row.getString("id"));
            }
            if (!kept.toString().equals(rows.toString())) ZaxPackStore.write(c, kept);
            if (!waiting) { ZaxPackFiles.writeAtomic(mark, "1"); cleared = true; }
        } catch (Exception failure) {
            android.util.Log.w("ZaxMods", "No se pudo vaciar la lista de mods precargados", failure);
        }
    }

    private static boolean builtInCleared;
    /** (0.4.37) Those mods leave the list once: a library of theirs set to idle, their private copies taken away. */
    private static void clearBuiltIn(Context c) {
        if (builtInCleared) return;
        try {
            JSONArray rows = ZaxPackStore.read(c), kept = new JSONArray();
            for (int i = 0; i < rows.length(); i++) {
                JSONObject row = rows.getJSONObject(i);
                if (!builtIn(c, row)) { kept.put(row); continue; }
                try {
                    if (NATIVE.equals(row.optString("type"))) {
                        File folder = home(c, row.getString("id"));
                        if (folder.isDirectory()) ZaxPackFiles.writeAtomic(new File(folder, "estado"), "0");
                    }
                    ZaxPackStore.markForRemoval(c, row.getString("id"));
                } catch (Exception failure) {
                    android.util.Log.w("ZaxMods", row.optString("name") + ": " + failure.getMessage());
                }
                android.util.Log.i("ZaxMods", row.optString("name") + " sale de la lista: ya forma parte del port");
            }
            if (kept.length() != rows.length()) ZaxPackStore.write(c, kept);
            builtInCleared = true;
        } catch (Exception failure) {
            android.util.Log.w("ZaxMods", "No se pudieron retirar los mods que ya son parte del port", failure);
        }
    }

    /** Called from the game screen. Applies what was chosen while the engine was not running. */
    static synchronized void poll(Context c) {
        session = true;
        clearBuiltIn(c);
        clearPreloaded(c);
        long now = android.os.SystemClock.uptimeMillis();
        if (settled || now < nextPoll) return;
        nextPoll = now + 1000;
        try {
            JSONArray rows = ZaxPackStore.read(c);
            String before = rows.toString();
            boolean pending = false;
            Set<String> uiSeen = new HashSet<>();  // (a part of interface whose mod left the list goes off)
            for (int i = 0; i < rows.length(); i++) {
                JSONObject row = rows.getJSONObject(i);
                String type = row.optString("type");
                if (!handles(type)) continue;
                try {
                    File content = ZaxPackStore.content(c, row);
                    JSONObject m = verify(content);
                    if (builtIn(m)) continue;  // (0.4.37: part of the port; never loaded nor switched)
                    if (INTERFACE.equals(type)) { syncInterface(c, row, m); if (row.optBoolean("enabled")) uiSeen.add(m.optString("funcion")); }
                    else if (SWITCHES.equals(type)) pending |= !syncSwitches(row, m, APPLIED);
                    else {
                        if (row.optBoolean("enabled")) syncNative(c, row, content, m);
                        if (m.has("ajustes")) pending |= !syncSwitches(row, m, SWITCHES_APPLIED);
                    }
                } catch (Exception broken) {
                    android.util.Log.w("ZaxMods", row.optString("name") + ": " + broken.getMessage());
                }
            }
            if (!before.equals(rows.toString())) ZaxPackStore.write(c, rows);
            for (String f : UI_FUNCTIONS)
                if (!uiSeen.contains(f) && c.getSharedPreferences(UI_PREFS, 0).getBoolean(f, false)) c.getSharedPreferences(UI_PREFS, 0).edit().putBoolean(f, false).apply();
            settled = !pending || ++tries >= 60; // an engine that never offers the switch is not asked forever
        } catch (Exception failure) {
            android.util.Log.w("ZaxMods", "No se pudo leer la lista de mods", failure);
            settled = true;
        }
    }
}
