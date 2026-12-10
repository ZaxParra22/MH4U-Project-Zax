// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import java.util.ArrayList;
import java.util.List;

/**
 * (0.0.5, Zax: «solucionar el tema de errores de cada update que se desconecta ciertas cosas y evita que se arreglen»)
 * What each version corrects in the settings the player already has, once, when the app opens: before anything reads
 * them, after the backup was brought back (ZaxRespaldoAjustes) or the factory base was put (ZaxBaseDeFabrica).
 *
 * Its own record (the preferences «zax_migraciones», the last version code done) never goes into the backup, so
 * settings brought back from an older backup are corrected again. Each step only touches what an older version left
 * wrong; what the player chose stays.
 */
final class ZaxMigraciones {
    private static final String ETIQUETA = "ZaxMigraciones";
    static final String PREFS = "zax_migraciones";
    private static final String HECHO = "hecho";

    private ZaxMigraciones() {}

    static void aplicar(Context c) {
        lugaresDeLaBase(c);  // (0.0.6: every start of a published build, before the early return below)
        // (0.0.6, Zax: «el árbol de armas se quita y se elimina») what an older version saved of its switch: gone
        SharedPreferences radial = c.getSharedPreferences("radial", 0);
        if (radial.contains(ZaxMod.PREF_TREE)) radial.edit().remove(ZaxMod.PREF_TREE).apply();
        try {
            SharedPreferences m = c.getSharedPreferences(PREFS, 0);
            int hecho = m.getInt(HECHO, 0);
            int ahora = ZaxOficial.codigo(c);
            if (hecho >= ahora) return;
            if (hecho < 240) rapidosConLaRueda(c);
            if (hecho < 330) distribucionDeLaBase(c);
            m.edit().putInt(HECHO, ahora).apply();
        } catch (RuntimeException e) {
            Log.w(ETIQUETA, "migraciones", e);
        }
    }

    /** (0.0.6, Zax: «el hub del juego, esos recursos traídos a la pantalla principal, es el que ahora nos representa:
     *  asegúrate de que a todos los dispositivos les llegue para que no lo ajusten, y oculta Colocar los menús del juego»)
     *  In a published build, at every start: the game's menus in the base's places (Zax's, assets/base-zax.json), on
     *  every phone, whatever an older version kept; their editor is not offered there (ZaxMenuTree, ZaxGuia). A test
     *  build (debuggable: Zax's own) keeps what is placed on it, to make the next base. */
    static void lugaresDeLaBase(Context c) {
        if (ZaxBuild.depurable) return;
        try {
            org.json.JSONObject prefs = ZaxBaseDeFabrica.leer(c).optJSONObject("prefs");
            org.json.JSONObject radial = prefs == null ? null : prefs.optJSONObject("radial");
            org.json.JSONObject lugares = radial == null ? null : radial.optJSONObject("menuLugares");
            if (lugares == null) return;
            String base = lugares.getString("v");
            SharedPreferences p = c.getSharedPreferences("radial", 0);
            if (!base.equals(p.getString("menuLugares", null))) {
                p.edit().putString("menuLugares", base).commit();
                Log.i(ETIQUETA, "menús del juego: en los lugares de la base");
            }
        } catch (Exception e) {
            Log.w(ETIQUETA, "lugares de la base", e);
        }
    }

    /** (0.0.6, Zax: «la distribución… tanto en partida y fuera… fijarlo en la versión de la app y corregir cambios que la
     *  gente lo ha hecho: si alguien lo movió, esto restablece al que estamos elaborando… en el caso de botones u otros
     *  ajustes no afectaremos») Coming from 0.0.5c or before, once: the game's own layout goes to the base's (Zax's):
     *  the places of the game's menus (in town and in the hunt), the HUD's pieces (map, clock, items, party, sharpness,
     *  target, bars, weapon, frenzy, lock, signal, which are hidden) and the monsters' bars. The buttons, the controls,
     *  graphics and every other setting stay as each player has them. */
    static void distribucionDeLaBase(Context c) {
        // (once for good: its mark goes in «radial», which the backup keeps, so a layout made from 0.0.6 on and brought
        // back by the backup after a new install is never set to the base again)
        android.content.SharedPreferences radialPrefs = c.getSharedPreferences("radial", 0);
        if (radialPrefs.getBoolean("distribucion006", false)) return;
        try {
            org.json.JSONObject base = ZaxBaseDeFabrica.leer(c);
            // 1. the game's menus: their places
            org.json.JSONObject prefs = base.optJSONObject("prefs");
            org.json.JSONObject radial = prefs == null ? null : prefs.optJSONObject("radial");
            org.json.JSONObject lugares = radial == null ? null : radial.optJSONObject("menuLugares");
            if (lugares != null) c.getSharedPreferences("radial", 0).edit().putString("menuLugares", lugares.getString("v")).commit();
            // 2. the HUD's pieces (motor/user/mh4u.ini)
            java.util.Map<String, String> hud = new java.util.LinkedHashMap<>();
            org.json.JSONArray juego = base.optJSONArray("juego");
            if (juego != null) for (int i = 0; i < juego.length(); i++) {
                org.json.JSONArray r = juego.getJSONArray(i);
                if (HUD.matcher(r.getString(0)).matches()) hud.put(r.getString(0), r.getString(1));
            }
            poner(new java.io.File(new java.io.File(ZaxCarpetas.motor(c), "user"), "mh4u.ini"), null, hud);
            // 3. the monsters' bars (motor/mh4u-app.ini, [Graphics])
            java.util.Map<String, String> barras = new java.util.LinkedHashMap<>();
            org.json.JSONArray app = base.optJSONArray("app");
            if (app != null) for (int i = 0; i < app.length(); i++) {
                org.json.JSONArray r = app.getJSONArray(i);
                if (r.getString(0).equals("Graphics") && r.getString(1).startsWith("MonsterBars")) barras.put(r.getString(1), r.getString(2));
            }
            poner(new java.io.File(ZaxCarpetas.motor(c), "mh4u-app.ini"), "Graphics", barras);
            radialPrefs.edit().putBoolean("distribucion006", true).commit();
            Log.i(ETIQUETA, "distribución del juego puesta como la base: menús, " + hud.size() + " piezas del HUD, " + barras.size() + " de barras");
        } catch (Exception e) {
            Log.w(ETIQUETA, "distribución de la base", e);
        }
    }
    private static final java.util.regex.Pattern HUD =
        java.util.regex.Pattern.compile("hud_(bars|map|clock|items|party|sharpness|target|weapon|frenzy|lock|signal|hidden)|item_bar");
    /** «key = value» lines of an .ini: those keys get these values (in that section when one is named); the rest of the
     *  file stays as it is. A key that is not there is added. */
    static void poner(java.io.File f, String seccion, java.util.Map<String, String> valores) throws java.io.IOException {
        if (valores.isEmpty()) return;
        java.util.List<String> lineas = f.exists()
            ? new java.util.ArrayList<>(java.nio.file.Files.readAllLines(f.toPath(), java.nio.charset.StandardCharsets.UTF_8))
            : new java.util.ArrayList<>();
        java.util.Set<String> hechas = new java.util.HashSet<>();
        String actual = null; int finDeSeccion = -1;
        for (int i = 0; i < lineas.size(); i++) {
            String l = lineas.get(i).trim();
            if (l.startsWith("[") && l.endsWith("]")) { actual = l.substring(1, l.length() - 1); continue; }
            if (seccion != null && !seccion.equals(actual)) continue;
            finDeSeccion = i;
            int igual = l.indexOf('=');
            if (igual <= 0) continue;
            String clave = l.substring(0, igual).trim();
            if (valores.containsKey(clave)) { lineas.set(i, clave + " = " + valores.get(clave)); hechas.add(clave); }
        }
        java.util.List<String> faltan = new java.util.ArrayList<>();
        for (java.util.Map.Entry<String, String> e : valores.entrySet()) if (!hechas.contains(e.getKey())) faltan.add(e.getKey() + " = " + e.getValue());
        if (!faltan.isEmpty()) {
            if (seccion == null) lineas.addAll(faltan);
            else if (finDeSeccion >= 0) lineas.addAll(finDeSeccion + 1, faltan);
            else { lineas.add("[" + seccion + "]"); lineas.addAll(faltan); }
        }
        java.io.File dir = f.getParentFile();
        if (dir != null) dir.mkdirs();
        java.nio.file.Files.write(f.toPath(), lineas, java.nio.charset.StandardCharsets.UTF_8);
    }

    /** (240, Zax: «en accesos rápidos que primero esté el menú radial») the radial menu at the head of «Rápidos»: in a
     *  list already saved it goes up once; if the player took it out, it stays out. */
    private static void rapidosConLaRueda(Context c) {
        SharedPreferences p = c.getSharedPreferences("radial", 0);
        String guardado = p.getString(ZaxRadial.PREF_PINNED, null);
        if (guardado == null) return;  // (no list yet: the factory one already starts with it)
        List<String> claves = new ArrayList<>();
        for (String k : guardado.split(",")) if (!k.trim().isEmpty() && !claves.contains(k.trim())) claves.add(k.trim());
        if (!claves.contains("wheel") || claves.get(0).equals("wheel")) return;
        claves.remove("wheel");
        claves.add(0, "wheel");
        p.edit().putString(ZaxRadial.PREF_PINNED, android.text.TextUtils.join(",", claves)).apply();
    }
}
