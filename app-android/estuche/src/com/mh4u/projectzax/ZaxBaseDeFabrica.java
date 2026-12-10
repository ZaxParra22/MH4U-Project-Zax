// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.content.Context;
import android.content.SharedPreferences;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * (0.2.0-beta 171, Zax: «que su distribución del HUD, de los botones y de todo lo movible venga como base predeterminada…
 * mételo dentro de la app… coge plantilla todos mis ajustes… y HUD general») The factory base: Zax's own layout of the
 * buttons, the HUD and the port's functions (assets/base-zax.json, taken from his phone by tools/
 * traer_ajustes_del_telefono.py and /home/claude/hacer_base.py's rules; no graphics or effects settings and nothing
 * personal: no nickname, address, port or friends. (171, the 09:50 pull: «todo lo que tengo activo»: with the voice
 * chat's switches and the network's, and the game's menus in the places he gave them).
 * (171, after a new install on another phone: «sale con ajustes custom… y con los efectos activos») It also sets, fixed
 * and not from his phone, every effect and visual style off, and asks for the phone's own level at the first start
 * (zax-calidad: first_level; ZaxRadial.applyFirstLevel).
 *
 * Put only on an app with no settings at all (just installed, or its data cleared) and after the backup's own recovery
 * had nothing to bring back: nobody's own settings are ever changed. Before anything reads the preferences.
 */
final class ZaxBaseDeFabrica {
    private static final String ETIQUETA = "ZaxBase";
    private ZaxBaseDeFabrica() {}

    /** (0.0.5c, Zax: «el menú radial siempre aparece con ítems… que esté vacío hasta que el jugador le asigne esos
     *  recursos») what each player gives himself never comes in the base: the Menú radial's items and its presets' names
     *  (an older base-zax.json carried Zax's own). */
    static boolean delJugador(String key) { return key.matches("ruedaObjetos[0-9]*|ruedaNombre[0-9]*"); }

    /** The base itself (assets/base-zax.json). */
    static JSONObject leer(Context c) throws java.io.IOException, org.json.JSONException {
        try (InputStream in = c.getAssets().open("base-zax.json")) {
            ByteArrayOutputStream all = new ByteArrayOutputStream();
            byte[] chunk = new byte[16384];
            for (int n; (n = in.read(chunk)) != -1;) all.write(chunk, 0, n);
            return new JSONObject(new String(all.toByteArray(), StandardCharsets.UTF_8));
        }
    }

    /** True when the base was put. */
    static boolean ponerSiHaceFalta(Context c) {
        try {
            if (ZaxRespaldoAjustes.tieneAjustes(c)) return false;
            JSONObject base = leer(c);
            int n = 0;
            JSONObject prefs = base.optJSONObject("prefs");
            if (prefs != null) for (Iterator<String> files = prefs.keys(); files.hasNext();) {
                String file = files.next();
                JSONObject keys = prefs.getJSONObject(file);
                SharedPreferences.Editor e = c.getSharedPreferences(file, 0).edit();
                for (Iterator<String> it = keys.keys(); it.hasNext();) {
                    String key = it.next();
                    if (delJugador(key)) continue;
                    JSONObject v = keys.getJSONObject(key);
                    switch (v.optString("t")) {
                        case "boolean": e.putBoolean(key, v.getBoolean("v")); break;
                        case "int": e.putInt(key, v.getInt("v")); break;
                        case "long": e.putLong(key, v.getLong("v")); break;
                        case "float": e.putFloat(key, (float) v.getDouble("v")); break;
                        case "string": e.putString(key, v.getString("v")); break;
                        default: continue;
                    }
                    n++;
                }
                e.commit();
            }
            // the game's own file (motor/user/mh4u.ini): "key = value" lines
            JSONArray juego = base.optJSONArray("juego");
            if (juego != null && juego.length() > 0) {
                List<String> lines = new ArrayList<>();
                for (int i = 0; i < juego.length(); i++) {
                    JSONArray r = juego.getJSONArray(i);
                    lines.add(r.getString(0) + " = " + r.getString(1));
                }
                File f = new File(new File(ZaxCarpetas.motor(c), "user"), "mh4u.ini");
                f.getParentFile().mkdirs();
                Files.write(f.toPath(), lines, StandardCharsets.UTF_8);
                n += lines.size();
            }
            // the app's own file (motor/mh4u-app.ini): by section
            JSONArray app = base.optJSONArray("app");
            if (app != null && app.length() > 0) {
                Map<String, List<String>> sections = new LinkedHashMap<>();
                for (int i = 0; i < app.length(); i++) {
                    JSONArray r = app.getJSONArray(i);
                    sections.computeIfAbsent(r.getString(0), k -> new ArrayList<>()).add(r.getString(1) + " = " + r.getString(2));
                }
                List<String> lines = new ArrayList<>();
                for (Map.Entry<String, List<String>> s : sections.entrySet()) {
                    lines.add("[" + s.getKey() + "]");
                    lines.addAll(s.getValue());
                    n += s.getValue().size();
                }
                File f = new File(ZaxCarpetas.motor(c), "mh4u-app.ini");
                f.getParentFile().mkdirs();
                Files.write(f.toPath(), lines, StandardCharsets.UTF_8);
            }
            android.util.Log.i(ETIQUETA, "base de fábrica puesta: " + n + " ajustes (" + base.optString("hecha") + ")");
            return n > 0;
        } catch (Exception e) {
            android.util.Log.w(ETIQUETA, "no se pudo poner la base de fábrica", e);
            return false;
        }
    }
}
