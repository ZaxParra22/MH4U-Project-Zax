// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.content.Context;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * (0.4.41b) A Java crash in the game's process («:motor») is written to java_crash.txt in the engine's folder, beside
 * log.txt, where TRAER-LOG-DEL-TELEFONO.bat takes it from: a stop at Play left nothing in log.txt (the engine had not
 * started) and Android's own report stays in the phone. Then Android's own handling goes on as before.
 */
final class ZaxCrashNote {
    private ZaxCrashNote() {}

    static final String FILE = "java_crash.txt";
    private static boolean installed;

    private static Context appContext;  // (0.2.0-beta: for aviso)

    /** (0.2.0-beta, Zax: «añade log para verificar si se repite») An error the app caught and survived, written down
     *  in the same file as a crash (so «Copiar registro» shows it first): where it happened and its trace. */
    static void aviso(String where, Throwable error) {
        try {
            StringWriter text = new StringWriter();
            try (PrintWriter w = new PrintWriter(text)) {
                w.println("Aviso (la app siguió), " + new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).format(new Date())
                          + ", " + (appContext != null ? version(appContext) : "?") + ", " + where + ":");
                error.printStackTrace(w);
            }
            Log.w("ZaxCrashNote", text.toString());
            Context c = appContext;
            if (c == null) return;
            File f = new File(ZaxCarpetas.motor(c), FILE);
            try (OutputStream o = new FileOutputStream(f, f.length() < (48 << 10))) {
                o.write((text + "\n").getBytes(StandardCharsets.UTF_8));
            }
        } catch (Throwable ignored) {}
    }

    static synchronized void install(Context context) {
        if (appContext == null) appContext = context.getApplicationContext();
        if (installed) return;
        installed = true;
        keepThisBuild(appContext);
        Thread.setDefaultUncaughtExceptionHandler(new Note(context.getApplicationContext(), Thread.getDefaultUncaughtExceptionHandler()));
    }

    /** Writes the crash down, then hands it to whoever handled crashes before (Android's own report, the app's exit). */
    private static final class Note implements Thread.UncaughtExceptionHandler {
        private final Context app;
        private final Thread.UncaughtExceptionHandler then;

        Note(Context app, Thread.UncaughtExceptionHandler then) {
            this.app = app;
            this.then = then;
        }

        @Override public void uncaughtException(Thread thread, Throwable error) {
            try {
                write(thread, error);
            } catch (Throwable whileCrashing) {  // (the note is a help, never a second crash)
            } finally {
                if (then != null) then.uncaughtException(thread, error);
            }
        }

        private void write(Thread thread, Throwable error) throws IOException {
            StringWriter text = new StringWriter();
            try (PrintWriter w = new PrintWriter(text)) {
                w.println("Java crash, " + new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).format(new Date())
                          + ", " + version(app) + ", game process, thread \"" + thread.getName() + "\":");
                error.printStackTrace(w);
            }
            Log.e("ZaxCrashNote", text.toString());
            File f = new File(ZaxCarpetas.motor(app), FILE);
            boolean keep = f.length() < (48 << 10);  // (the last few; a long run of them starts the file again)
            try (OutputStream o = new FileOutputStream(f, keep)) {
                o.write((text + "\n").getBytes(StandardCharsets.UTF_8));
            }
        }
    }

    /** The build as the notes name it: its name and its code, «0.2.0-beta (133)» (the candidates share their name). */
    private static String version(Context c) {
        try {
            android.content.pm.PackageInfo p = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            return p.versionName + " (" + p.getLongVersionCode() + ")";
        } catch (Exception unknown) { return "?"; }
    }

    /** (0.2.0-beta 133, Zax: «esos errores no dejes pasar, corrígelos») The file keeps only this build's notes: a fault an
     *  earlier build had (fixed since) no longer shows at the top of every log copied after it. Each note ends with a
     *  blank line; its first line names its build. */
    private static void keepThisBuild(Context c) {
        try {
            File f = new File(ZaxCarpetas.motor(c), FILE);
            if (!f.isFile()) return;
            String all = new String(java.nio.file.Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
            String mine = ", " + version(c) + ",";
            StringBuilder kept = new StringBuilder();
            for (String note : all.split("\n\n")) {
                if (note.trim().isEmpty()) continue;
                int end = note.indexOf('\n');
                if ((end < 0 ? note : note.substring(0, end)).contains(mine)) kept.append(note).append("\n\n");
            }
            if (kept.length() == all.length()) return;
            if (kept.length() == 0) { if (!f.delete()) Log.w("ZaxCrashNote", "the earlier builds' notes stay: " + f); return; }
            try (OutputStream o = new FileOutputStream(f, false)) { o.write(kept.toString().getBytes(StandardCharsets.UTF_8)); }
        } catch (Throwable ignored) {}  // (a help, never a fault of its own)
    }
}
