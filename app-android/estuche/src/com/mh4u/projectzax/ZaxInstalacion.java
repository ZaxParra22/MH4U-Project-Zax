// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.os.Build;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

import org.json.JSONObject;

/**
 * (0.0.1, Zax: «que se actualice solo o dé notificación que salió actualización») The new copy handed to Android's own
 * installer (ZaxOficial.actualizar fetched and checked it). On Android 12 and later the app updates itself without a
 * question (setRequireUserAction + UPDATE_PACKAGES_WITHOUT_USER_ACTION, a self-update); elsewhere Android asks once.
 * What the installer answers comes back here: its question is shown, a refusal or a failure is told to the launcher's
 * page, and every answer is written to actualizacion.txt, which «Copiar registro» carries.
 *
 * (0.0.4 · 239, Zax: «instalación cancelada sale, que la instalación no se interrumpa, que se instale confiando en esta
 * app el acceso y solucionado») Xiaomi's systems (MIUI, HyperOS) cancel the installer sessions of apps that are not
 * their store: there the copy goes straight to Android's installer screen, which they honour. Without «install unknown
 * apps» for this app its setting is opened, and when the player comes back with it on the installation carries on by
 * itself (MainActivity.onResume → reanudar), without a second tap.
 */
public final class ZaxInstalacion extends BroadcastReceiver {
    private static final String ACCION = "com.mh4u.projectzax.INSTALACION";
    /** What the installer answered, for the log the player copies (ZaxLogExport). */
    static final String REGISTRO = "actualizacion.txt";
    /** The launcher's page while it is open (MainActivity): what the installer said, as the page's event. */
    static volatile ZaxOficial.Respuesta oyente;
    /** (0.0.4) The copy being installed, and whether Android's installer screen was already offered for it. */
    private static volatile File ultimo;
    private static volatile boolean clasico;
    /** (239) The copy waits for «install unknown apps»: back in the app with it on, it carries on. */
    private static volatile boolean pendiente;

    static void instalar(Context c, File apk) throws IOException {
        ultimo = apk;
        clasico = false;
        if (Build.VERSION.SDK_INT >= 26 && !c.getPackageManager().canRequestPackageInstalls()) {
            pendiente = true;
            anotar(c, "no permission to install apps yet: «install unknown apps» opened; continues on return");
            try {
                c.startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        android.net.Uri.parse("package:" + c.getPackageName())).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (RuntimeException noScreen) {
                anotar(c, "the unknown apps setting could not be opened: " + noScreen);
            }
            decir("permiso", "instalacion");
            return;
        }
        pendiente = false;
        if (xiaomi()) {
            anotar(c, "Xiaomi system: the copy goes to Android's installer screen");
            clasico = true;
            if (pantalla(c, apk)) return;
        }
        PackageInstaller instalador = c.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams p = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        p.setAppPackageName(c.getPackageName());
        p.setSize(apk.length());
        if (Build.VERSION.SDK_INT >= 31) p.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
        int id = instalador.createSession(p);
        try (PackageInstaller.Session s = instalador.openSession(id)) {
            try (OutputStream out = s.openWrite("base.apk", 0, apk.length()); InputStream in = new FileInputStream(apk)) {
                byte[] buf = new byte[1 << 16];
                for (int n; (n = in.read(buf)) > 0;) out.write(buf, 0, n);
                s.fsync(out);
            }
            Intent respuesta = new Intent(c, ZaxInstalacion.class).setAction(ACCION).setPackage(c.getPackageName());
            // (the installer fills the answer in: the intent names this class alone, so it may be changed)
            int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
            s.commit(PendingIntent.getBroadcast(c, id, respuesta, flags).getIntentSender());
            anotar(c, "installer session " + id + " committed (" + apk.length() + " bytes)");
        } catch (IOException | RuntimeException e) {
            anotar(c, "installer session " + id + " failed before commit: " + e);
            try { instalador.abandonSession(id); } catch (RuntimeException ignored) {}
            throw e;
        }
    }

    /** (239) MainActivity.onResume: back from «install unknown apps» with it on, the waiting copy is installed. */
    static void reanudar(Context c) {
        final File apk = ultimo;
        if (!pendiente || apk == null || !apk.isFile()) return;
        if (Build.VERSION.SDK_INT >= 26 && !c.getPackageManager().canRequestPackageInstalls()) return;
        pendiente = false;
        final Context app = c.getApplicationContext();
        anotar(app, "permission to install apps granted: the installation carries on");
        decir("instalando", "instalacion");
        new Thread(() -> {
            try {
                instalar(app, apk);
            } catch (Exception e) {
                anotar(app, "the installation could not carry on: " + e);
                decir("fallo", "instalacion");
            }
        }, "zax-instalar").start();
    }

    /** Xiaomi, Redmi and POCO phones (MIUI, HyperOS). */
    static boolean xiaomi() {
        String m = (Build.MANUFACTURER + " " + Build.BRAND).toLowerCase(Locale.ROOT);
        return m.contains("xiaomi") || m.contains("redmi") || m.contains("poco");
    }

    /** Android's own installer screen with the checked copy (ZaxApkProvider, read only). */
    private static boolean pantalla(Context c, File apk) {
        try {
            Intent ver = new Intent(Intent.ACTION_VIEW).setDataAndType(ZaxApkProvider.uri(apk), "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            c.startActivity(ver);
            anotar(c, "Android's installer screen opened");
            decir("pantalla", "instalacion");
            return true;
        } catch (RuntimeException noInstaller) {
            anotar(c, "Android's installer screen could not be opened: " + noInstaller);
            return false;
        }
    }

    @Override public void onReceive(Context c, Intent i) {
        if (i == null || !ACCION.equals(i.getAction())) return;
        int estado = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        anotar(c, "installer answered " + estado + " " + i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE));
        if (estado == PackageInstaller.STATUS_SUCCESS) return;  // (the app is replaced: nothing left to say)
        if (estado == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent pregunta = Build.VERSION.SDK_INT >= 33 ? i.getParcelableExtra(Intent.EXTRA_INTENT, Intent.class)
                                                          : i.<Intent>getParcelableExtra(Intent.EXTRA_INTENT);
            if (pregunta != null) {
                try {
                    c.startActivity(pregunta.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    return;
                } catch (RuntimeException noScreen) {
                    anotar(c, "the installer's question could not be shown: " + noScreen);
                }
            }
            File apk = ultimo;
            if (!clasico && apk != null && apk.isFile()) { clasico = true; if (pantalla(c, apk)) return; }
            decir("fallo", "instalacion");
            return;
        }
        // (0.0.4, a Xiaomi: «Instalación cancelada» without having been asked) once a copy, the session that ended or
        // failed is followed by Android's own installer screen with the same checked file, which those systems honour
        File apk = ultimo;
        if (!clasico && apk != null && apk.isFile() && estado != PackageInstaller.STATUS_FAILURE_STORAGE) {
            clasico = true;
            if (pantalla(c, apk)) return;
        }
        decir(estado == PackageInstaller.STATUS_FAILURE_ABORTED ? "cancelada" : "fallo", "instalacion");
    }

    /** One line in actualizacion.txt (the engine's folder), kept small: past 32 KB it starts again. */
    static void anotar(Context c, String linea) {
        android.util.Log.i("ZaxInstalacion", linea);
        try {
            File dir = ZaxCarpetas.motor(c);
            if (dir == null) return;
            File f = new File(dir, REGISTRO);
            boolean seguir = f.length() < (32 << 10);
            String hora = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date());
            try (FileOutputStream out = new FileOutputStream(f, seguir)) {
                out.write((hora + " " + linea + "\n").getBytes(StandardCharsets.UTF_8));
            }
        } catch (Exception ignored) {}
    }

    private static void decir(String estado, String motivo) {
        ZaxOficial.Respuesta o = oyente;
        if (o == null) return;
        try {
            o.decir(new JSONObject().put("tipo", "actualizacion").put("estado", estado).put("motivo", motivo));
        } catch (Exception ignored) {}
    }
}
