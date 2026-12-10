// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.content.Context;
import android.os.StatFs;
import android.util.Log;

import java.io.File;
import java.util.Locale;

/**
 * (0.0.5, Zax: «tras generar archivos supera los 9 GB de espacio, supongo con datos residuales») What the app leaves
 * behind, cleared by itself when the launcher opens, and how much each of its folders takes, for the log.
 *
 *  - recompilar/temporal: the recompiler's scratch files; nothing needs them once it stopped.
 *  - recompilar/trabajo: the C, its objects and Zig's copies (about 600 MB). Kept to go on where a cut recompilation
 *    stopped, but not past two days unused: then it goes (a new recompilation starts from the beginning).
 *  - recompilar/descargas: a download of Python or Zig left half done, past two days.
 *  - the update's copy (cache/actualizacion): once that version or a newer one is installed.
 *  - the shaders' cache (motor/user/cache/pipelines): past 600 MB it is emptied; the engine makes it again as it plays.
 *
 * Nothing of the player's (games, saves, settings, textures, the game library) is ever touched. Never while a
 * recompilation runs.
 */
final class ZaxEspacio {
    private static final String ETIQUETA = "ZaxEspacio";
    private static final long DOS_DIAS = 48L * 3600 * 1000;
    private static final long TOPE_SHADERS = 600L << 20;

    private ZaxEspacio() {}

    /** In the background: whatever is left over goes. */
    static void limpiar(Context context) {
        final Context c = context.getApplicationContext();
        new Thread(() -> {
            try {
                if (ZaxRecompilador.trabajo.enMarcha()) return;
                long antes = 0;
                File raiz = ZaxHerramientas.raiz(c);
                antes += borrar(new File(raiz, "temporal"));
                File trabajo = ZaxRecompilador.carpetaDeTrabajo(c);
                if (trabajo.isDirectory() && System.currentTimeMillis() - masNuevo(trabajo, 4) > DOS_DIAS) antes += borrar(trabajo);
                File[] partes = new File(raiz, "descargas").listFiles();
                if (partes != null) for (File f : partes)
                    if (System.currentTimeMillis() - f.lastModified() > DOS_DIAS) antes += borrar(f);
                int mia = ZaxOficial.codigo(c);
                File[] copias = new File(c.getCacheDir(), "actualizacion").listFiles();
                if (copias != null) for (File f : copias) {
                    String n = f.getName().replaceAll("\\D+", "");
                    int code = 0;
                    try { code = n.isEmpty() ? 0 : Integer.parseInt(n.length() > 9 ? n.substring(n.length() - 9) : n); }
                    catch (NumberFormatException ignored) {}
                    if (code <= mia) antes += borrar(f);
                }
                File shaders = new File(new File(new File(ZaxCarpetas.motor(c), "user"), "cache"), "pipelines");
                if (!juegoAbierto(c) && tamano(shaders) > TOPE_SHADERS) antes += borrar(shaders);
                if (antes > 0) Log.i(ETIQUETA, "liberados " + mb(antes));
            } catch (RuntimeException e) {
                Log.w(ETIQUETA, "limpiar", e);
            }
        }, "zax-espacio").start();
    }

    /** For the log: each folder of the app and what it takes, and the space left on the phone. */
    static String informe(Context c) {
        StringBuilder s = new StringBuilder("\n===== espacio =====\n");
        File raiz = ZaxHerramientas.raiz(c), motor = ZaxCarpetas.motor(c);
        File user = new File(motor, "user");
        Object[][] filas = {
            {"recompilar/trabajo", ZaxRecompilador.carpetaDeTrabajo(c)}, {"recompilar/temporal", new File(raiz, "temporal")},
            {"recompilar/python", new File(raiz, "python")}, {"recompilar/zig", new File(raiz, "zig")},
            {"recompilar/descargas", new File(raiz, "descargas")}, {"motor/user/cache", new File(user, "cache")},
            {"motor/user (sin cache)", user}, {"motor", motor}, {"files", c.getFilesDir()}, {"cache", c.getCacheDir()},
            {"code_cache", c.getCodeCacheDir()}, {"externa", ZaxCarpetas.externa(c)}};
        long cache = tamano(new File(user, "cache"));
        for (Object[] f : filas) {
            File d = (File) f[1];
            long t = tamano(d);
            if (f[0].equals("motor/user (sin cache)")) t -= cache;
            s.append(String.format(Locale.US, "%-24s %s%n", f[0], mb(t)));
        }
        try {
            StatFs fs = new StatFs(c.getFilesDir().getPath());
            s.append(String.format(Locale.US, "%-24s %s%n", "libre en el teléfono", mb(fs.getAvailableBytes())));
        } catch (RuntimeException ignored) {}
        return s.toString();
    }

    /** Whether the game's process (ZaxJuego, «:motor») is alive: its shaders' cache is left alone then. */
    private static boolean juegoAbierto(Context c) {
        android.app.ActivityManager am = (android.app.ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
        java.util.List<android.app.ActivityManager.RunningAppProcessInfo> ps = am == null ? null : am.getRunningAppProcesses();
        if (ps == null) return true;
        for (android.app.ActivityManager.RunningAppProcessInfo p : ps) if (p.processName != null && p.processName.endsWith(":motor")) return true;
        return false;
    }

    private static String mb(long b) { return String.format(Locale.US, "%.1f MB", b / 1048576.0); }

    /** The bytes under a folder (or of a file); links are not followed. */
    static long tamano(File f) {
        if (f == null || !f.exists()) return 0;
        if (f.isFile()) return f.length();
        long t = 0;
        File[] hijos = f.listFiles();
        if (hijos != null) for (File h : hijos) if (!enlace(f, h)) t += tamano(h);
        return t;
    }

    /** The newest change under a folder, `hondo` levels down at most. */
    private static long masNuevo(File f, int hondo) {
        long m = f.lastModified();
        File[] hijos = hondo > 0 && f.isDirectory() ? f.listFiles() : null;
        if (hijos != null) for (File h : hijos) m = Math.max(m, masNuevo(h, hondo - 1));
        return m;
    }

    /** A file or a folder gone; how many bytes it freed. Links are removed, never followed. */
    private static long borrar(File f) {
        if (f == null || !f.exists()) return 0;
        long t = 0;
        if (f.isDirectory()) {
            File[] hijos = f.listFiles();
            if (hijos != null) for (File h : hijos) {
                if (enlace(f, h)) { if (!h.delete()) Log.w(ETIQUETA, "no se pudo quitar el enlace " + h.getName()); }
                else t += borrar(h);
            }
        } else t += f.length();
        if (!f.delete()) Log.w(ETIQUETA, "no se pudo borrar " + f.getName());
        return t;
    }

    /** Whether `hijo` (in `padre`) is a link that leads elsewhere. */
    private static boolean enlace(File padre, File hijo) {
        try { return !hijo.getCanonicalPath().equals(new File(padre.getCanonicalPath(), hijo.getName()).getPath()); }
        catch (java.io.IOException e) { return true; }
    }

    /** (a recompilation cancelled by the player) its work folder goes, in the background. */
    static void borrarTrabajo(Context c) {
        final File trabajo = ZaxRecompilador.carpetaDeTrabajo(c);
        new Thread(() -> { long t = borrar(trabajo); Log.i(ETIQUETA, "recompilación cancelada: liberados " + mb(t)); }, "zax-espacio").start();
    }
}
