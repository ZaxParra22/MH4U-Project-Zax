// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.content.Context;
import android.os.Build;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * (0.4.53, Zax: «un botón precargar shaders y se haga el proceso sin ejecutar el juego») What the engine leaves about the
 * shaders' list compiled alone, for the launcher. (beta 0.1.0) Motor Zax's shader store (zax_motor/gpu/sombreadores.cpp,
 * in user/cache/sombreadores): precarga.marca when a whole list was built (this app's version, the system's build, the
 * list's size, the driver's cache's size), precarga.ultima for how the last run ended (Zax: no .txt). Read only; the
 * engine writes them.
 */
public final class ZaxShaderMark {
    private ZaxShaderMark() {}

    // (0.0.2, Zax: «quisiera que el precargador de shaders funcione») the files are where the engine writes them now
    // (zax_shader_load.h: user/cache/pipelines, precarga.txt and precarga-ultimo.txt): this read beta 0.1.0's
    // cache/sombreadores, which no engine writes any more, so the launcher never saw a run end nor said «precargados»
    private static File folder(Context c) { return new File(new File(ZaxCarpetas.motor(c), "user"), "cache/pipelines"); }
    private static final String MARK = "precarga.txt", LAST = "precarga-ultimo.txt";

    private static Map<String, String> read(File file) {
        Map<String, String> values = new HashMap<>();
        if (!file.isFile()) return values;
        try (BufferedReader in = new BufferedReader(new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))) {
            for (String line = in.readLine(); line != null; line = in.readLine()) {
                int eq = line.indexOf('=');
                if (eq > 0) values.put(line.substring(0, eq), line.substring(eq + 1).trim());
            }
        } catch (IOException unreadable) {
            values.clear();
        }
        return values;
    }

    private static long number(String text) {
        try { return text == null ? 0 : Long.parseLong(text); } catch (NumberFormatException e) { return 0; }
    }

    private static String version(Context c) {
        try { return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName; }
        catch (Exception unknown) { return ""; }
    }

    /** The bytes of the driver's cache files the store keeps (driver-*.bin). */
    private static long driverBytes(Context c) {
        long bytes = 0;
        File[] files = folder(c).listFiles();
        if (files != null) for (File f : files) if (f.getName().startsWith("driver-")) bytes += f.length();
        return bytes;
    }

    /** A whole preload by this version on this system, whose driver's cache is still there. */
    private static boolean markGood(Context c, Map<String, String> mark) {
        if (!version(c).equals(mark.get("version")) || !Build.FINGERPRINT.equals(mark.get("sistema"))) return false;
        long blob = number(mark.get("blob"));
        return blob > 0 && driverBytes(c) >= blob;
    }

    /** (0.0.2 · 229, Zax: «que vuelva a precargar y se genere nuevos los que falta») The keys in the game's list now
     *  (keys.bin, which every session's new pipelines join: its count is the u32 at byte 28, little-endian), 0 without it. */
    static long listSize(Context c) {
        File keys = new File(folder(c), "keys.bin");
        if (!keys.isFile() || keys.length() < 40) return 0;
        try (java.io.RandomAccessFile f = new java.io.RandomAccessFile(keys, "r")) {
            byte[] magic = new byte[8];
            f.readFully(magic);
            f.seek(28);
            int b0 = f.read(), b1 = f.read(), b2 = f.read(), b3 = f.read();
            if ((b0 | b1 | b2 | b3) < 0) return 0;
            return (b0 | (b1 << 8) | (b2 << 16) | ((long) b3 << 24)) & 0xffffffffL;
        } catch (IOException unreadable) { return 0; }
    }

    /** The shaders the game met since the last whole preload (all of the list without a good one). */
    public static long missing(Context c) {
        Map<String, String> mark = read(new File(folder(c), MARK));
        long now = listSize(c);
        if (!markGood(c, mark)) return now;
        return Math.max(0, now - number(mark.get("claves")));
    }

    /** The list was compiled alone by this version on this system, the driver's cache it left is still there, and the
     *  game has met no new shader since. */
    public static boolean ready(Context c) {
        Map<String, String> mark = read(new File(folder(c), MARK));
        return markGood(c, mark) && listSize(c) <= number(mark.get("claves"));
    }

    /** Before a run: the last one's result is forgotten (a run that dies leaves none). */
    public static void begin(Context c) {
        // (229) the keys the last whole preload had, to say afterwards how many of this run's are new
        Map<String, String> mark = read(new File(folder(c), MARK));
        c.getSharedPreferences("zax-shaders", 0).edit().putLong("antes", markGood(c, mark) ? number(mark.get("claves")) : 0).apply();
        File last = new File(folder(c), LAST);
        if (last.exists() && !last.delete()) android.util.Log.w("ZaxShaderMark", "the last result could not be removed");
    }

    private static String clock(long seconds) { return seconds / 60 + ":" + (seconds % 60 < 10 ? "0" : "") + seconds % 60; }
    private static String count(long n) { return String.format(java.util.Locale.ROOT, "%,d", n).replace(',', ' '); }

    /** How the run that just ended went, in the launcher's words. */
    public static String outcome(Context c) {
        Map<String, String> last = read(new File(folder(c), LAST));
        long done = number(last.get("hechas")), total = number(last.get("claves")), seconds = number(last.get("segundos"));
        switch ((int) number(last.get("resultado"))) {
            case 1: {
                long before = c.getSharedPreferences("zax-shaders", 0).getLong("antes", 0), fresh = before > 0 ? Math.max(0, total - before) : 0;
                String nuevos = before <= 0 ? "" : fresh == 0 ? " (ninguno nuevo)" : " (" + count(fresh) + (fresh == 1 ? " nuevo)" : " nuevos)");
                return ready(c)
                    ? "Shaders precargados: " + count(done) + nuevos + " en " + clock(seconds) + ". Al pulsar Jugar ya no se compilan."
                    : "Shaders compilados (" + count(done) + "), pero el controlador gráfico de este teléfono no guardó su caché: al jugar se compilarán igual.";
            }
            case 2:
                return "Precarga detenida: " + count(done) + " de " + count(total) + ". Lo compilado queda guardado; púlsalo otra vez para seguir.";
            case 3:
                return "Aún no hay shaders que precargar: el juego los anota mientras juegas. Juega una vez y vuelve.";
            case 4:
                return "No se pudo abrir la gráfica (Vulkan) para precargar los shaders.";
            default:
                return "La precarga de shaders no terminó.";
        }
    }
}
