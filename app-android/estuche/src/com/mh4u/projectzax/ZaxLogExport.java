// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Build;
import android.widget.Toast;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * (0.4.39) El registro: el de esta sesión y los dos anteriores (log.txt, log_prev.txt, log_prev2.txt, en la carpeta
 * privada del motor), el de la última recompilación y el de una parada de Java, para mandarlo sin cable. Solo texto de
 * la app: ningún archivo del juego.
 *
 * (beta 0.1.0, Zax: «no quiero que nada se genere en txt») Ya no se escribe ningún archivo en Descargas: el final de cada
 * registro va al portapapeles, para pegarlo donde se quiera. El portapapeles de Android no lleva textos enormes (sus
 * datos pasan por un mensaje del sistema de ~1 MB): de cada registro, sus últimos 48 KB, que es donde está lo último.
 */
final class ZaxLogExport {
    private ZaxLogExport() {}

    // (0.4.74: with the last build's; 0.4.75: and a Java stop of the game's process, ZaxCrashNote)
    // (0.2.0-beta, Zax: the registro pasted was cut before the crash's note) the Java crashes and warnings first, then this
    // session's log; the older ones last and shorter (what a paste in a chat keeps is its beginning)
    private static final String[] NAMES = {ZaxCrashNote.FILE, "log.txt", ZaxInstalacion.REGISTRO, ZaxRecompilador.REGISTRO, "log_prev.txt", "log_prev2.txt"};
    private static final int TAIL = 48 << 10;
    static final String COPIED = "Registro copiado: pégalo donde quieras.";
    static final String NONE_YET = "Aún no hay registro: juega un momento y vuelve a probar.";

    /** The in-game menu's «Copiar registro»: what happened, in a toast. Not on the main thread: the logs are read. */
    static void save(Activity a) {
        new Thread(() -> {
            String said;
            try {
                String text = text(a);
                if (text.isEmpty()) said = NONE_YET;
                else { a.runOnUiThread(() -> clip(a, text)); said = COPIED; }
            } catch (IOException | RuntimeException e) {
                said = "No se pudo copiar el registro: " + e.getMessage();
            }
            String toast = said;
            a.runOnUiThread(() -> Toast.makeText(a, ZaxLang.t(toast), Toast.LENGTH_LONG).show());
        }, "zax-registro").start();
    }

    /** The launcher's «Copiar registro»: the text that goes to the clipboard, "" when there's no log yet. */
    static String text(Activity a) throws IOException {
        String body = gather(a);
        return body.isEmpty() ? "" : header(a, "registro de la app") + body;
    }

    /** On the clipboard (call on the main thread). */
    static void clip(Context c, String text) {
        ClipboardManager board = (ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE);
        if (board == null) throw new IllegalStateException("sin portapapeles");
        board.setPrimaryClip(ClipData.newPlainText("MH4U-Project Zax", text));
    }

    /** One line on top: which app, which phone, when (no game data, no names of the player's). */
    private static String header(Activity a, String what) {
        String version;
        try { version = a.getPackageManager().getPackageInfo(a.getPackageName(), 0).versionName; }
        catch (Exception unknown) { version = "?"; }
        return "MH4U-Project Zax " + version + " · " + what + " · " + Build.MANUFACTURER + " " + Build.MODEL + ", Android "
                + Build.VERSION.RELEASE + " · " + new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date()) + "\n";
    }

    /** The end of the engine's three logs and of the last build's, each under a line with its name, newest first. */
    static String gather(Activity a) throws IOException {
        StringBuilder all = new StringBuilder();
        try { all.append(ZaxEspacio.informe(a)); } catch (RuntimeException ignored) {}  // (0.0.5) what each folder takes
        File[] dirs = {ZaxCarpetas.motor(a), ZaxCarpetas.externa(a)};
        for (String n : NAMES) {
            for (File dir : dirs) {
                File f = dir == null ? null : new File(dir, n);
                if (f == null || !f.isFile() || f.length() == 0) continue;
                long size = f.length(), from = Math.max(0, size - (n.startsWith("log_prev") ? TAIL / 4 : TAIL));
                all.append("\n===== ").append(n).append(from > 0 ? " (su final)" : "").append(" =====\n");
                try (RandomAccessFile in = new RandomAccessFile(f, "r")) {
                    byte[] buf = new byte[(int) (size - from)];
                    in.seek(from);
                    in.readFully(buf);
                    String s = new String(buf, StandardCharsets.UTF_8);
                    if (from > 0) { int nl = s.indexOf('\n'); if (nl >= 0 && nl < 512) s = s.substring(nl + 1); }  // (from a whole line)
                    all.append(s);
                }
                break;
            }
        }
        return all.toString();
    }
}
