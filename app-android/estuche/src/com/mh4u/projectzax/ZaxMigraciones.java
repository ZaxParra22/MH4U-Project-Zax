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
        try {
            SharedPreferences m = c.getSharedPreferences(PREFS, 0);
            int hecho = m.getInt(HECHO, 0);
            int ahora = ZaxOficial.codigo(c);
            if (hecho >= ahora) return;
            if (hecho < 240) rapidosConLaRueda(c);
            m.edit().putInt(HECHO, ahora).apply();
        } catch (RuntimeException e) {
            Log.w(ETIQUETA, "migraciones", e);
        }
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
