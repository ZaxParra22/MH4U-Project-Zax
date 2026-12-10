// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.content.Context;
import android.os.Build;
import android.os.Environment;
import android.util.Log;

import java.io.File;
import java.io.IOException;

/**
 * (0.2.0-beta, Zax: «tus ajustes del juego estaban vacíos… solución pa esto») Un respaldo de los ajustes fuera de la
 * carpeta privada de la app, que Android borra al desinstalar o al borrar los datos: Documentos/MH4U-Project Zax/
 * ajustes. Guarda solo ajustes, nunca la partida ni archivos del juego:
 *   - mh4u.ini (los del juego: motor/user) y mh4u-app.ini (los de la app: motor),
 *   - las preferencias de la app (shared_prefs/*.xml: controles, Menú radial, mandos, tipos de control...).
 *
 * Respaldar: al abrir el lanzador y al salir del juego, si hay ajustes de verdad (nunca encima de un respaldo bueno con
 * una app recién instalada). Recuperar: al abrir el lanzador, solo si la app no tiene ningún ajuste (instalada de cero o
 * con los datos borrados) y hay respaldo; antes de que nada lea las preferencias. Necesita el permiso de archivos que la
 * app ya pide para leer el juego; sin él no hace nada.
 */
final class ZaxRespaldoAjustes {
    private static final String ETIQUETA = "ZaxRespaldo";
    private ZaxRespaldoAjustes() {}

    /** La carpeta del respaldo, o null sin el permiso de archivos. */
    private static File carpeta() {
        if (Build.VERSION.SDK_INT >= 30 && !Environment.isExternalStorageManager()) return null;
        File docs = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS);
        return docs == null ? null : new File(new File(docs, "MH4U-Project Zax"), "ajustes");
    }
    private static File prefs(Context c) { return new File(c.getApplicationInfo().dataDir, "shared_prefs"); }
    private static File juegoIni(Context c) { return new File(new File(ZaxCarpetas.motor(c), "user"), "mh4u.ini"); }
    private static File appIni(Context c) { return new File(ZaxCarpetas.motor(c), "mh4u-app.ini"); }

    private static boolean lleno(File f) { return f.isFile() && f.length() > 0; }

    /** Si la app tiene ajustes propios (no recién instalada ni con los datos borrados). */
    static boolean tieneAjustes(Context c) {
        if (lleno(juegoIni(c)) || lleno(appIni(c))) return true;
        File[] xml = prefs(c).listFiles((d, n) -> n.endsWith(".xml"));
        if (xml != null) for (File f : xml) if (f.getName().startsWith("radial") || f.getName().startsWith("tipos_control")) return true;
        return false;
    }

    /** Al abrir el lanzador, antes que nada: los ajustes del respaldo si la app no tiene ninguno. True si los recuperó. */
    static boolean recuperarSiHaceFalta(Context c) {
        try {
            File r = carpeta();
            if (r == null || !r.isDirectory() || tieneAjustes(c)) return false;
            int n = 0;
            File ri = new File(r, "mh4u.ini"), ra = new File(r, "mh4u-app.ini"), rp = new File(r, "shared_prefs");
            if (lleno(ri)) { File d = juegoIni(c); d.getParentFile().mkdirs(); ZaxCarpetas.copiar(ri, d); n++; }
            if (lleno(ra)) { ZaxCarpetas.copiar(ra, appIni(c)); n++; }
            // (0.0.5) never the record of what each version corrected: brought back, an older backup is corrected again
            File[] xml = rp.listFiles((d, name) -> name.endsWith(".xml") && !name.startsWith(ZaxMigraciones.PREFS));
            if (xml != null) {
                File dp = prefs(c);
                dp.mkdirs();
                for (File f : xml) { ZaxCarpetas.copiar(f, new File(dp, f.getName())); n++; }
            }
            Log.i(ETIQUETA, "ajustes recuperados del respaldo: " + n + " archivos de " + r);
            return n > 0;
        } catch (IOException | RuntimeException e) {
            ZaxCrashNote.aviso("ZaxRespaldoAjustes.recuperar", e);
            return false;
        }
    }

    /** Al abrir el lanzador y al salir del juego: los ajustes actuales al respaldo (en un hilo propio). */
    static void respaldar(Context c) {
        Context app = c.getApplicationContext();
        new Thread(() -> {
            try {
                File r = carpeta();
                if (r == null || !tieneAjustes(app)) return;
                if (!r.isDirectory() && !r.mkdirs()) return;
                if (lleno(juegoIni(app))) ZaxCarpetas.copiar(juegoIni(app), new File(r, "mh4u.ini"));
                if (lleno(appIni(app))) ZaxCarpetas.copiar(appIni(app), new File(r, "mh4u-app.ini"));
                File[] xml = prefs(app).listFiles((d, name) -> name.endsWith(".xml") && !name.startsWith(ZaxMigraciones.PREFS));
                if (xml != null) {
                    File rp = new File(r, "shared_prefs");
                    if (!rp.isDirectory() && !rp.mkdirs()) return;
                    for (File f : xml) if (f.length() < (2 << 20)) ZaxCarpetas.copiar(f, new File(rp, f.getName()));
                }
            } catch (IOException | RuntimeException e) {
                Log.w(ETIQUETA, "no se pudo respaldar los ajustes", e);
            }
        }, "zax-respaldo").start();
    }
}
