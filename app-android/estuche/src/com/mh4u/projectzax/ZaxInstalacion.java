package com.mh4u.projectzax;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.os.Build;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

import org.json.JSONObject;

/**
 * (0.0.1, Zax: «que se actualice solo o dé notificación que salió actualización») The new copy handed to Android's own
 * installer (ZaxOficial.actualizar fetched and checked it). Android asks the player before it installs; on Android 12
 * and later, once the app has updated itself this way, it may install the next ones without asking. What the installer
 * answers comes back here: its question is shown, a refusal or a failure is told to the launcher's page.
 */
public final class ZaxInstalacion extends BroadcastReceiver {
    private static final String ACCION = "com.mh4u.projectzax.INSTALACION";
    /** The launcher's page while it is open (MainActivity): what the installer said, as the page's event. */
    static volatile ZaxOficial.Respuesta oyente;
    /** (0.0.4) The copy being installed, and whether Android's installer screen was already offered for it. */
    private static volatile File ultimo;
    private static volatile boolean clasico;

    static void instalar(Context c, File apk) throws IOException {
        ultimo = apk;
        clasico = false;
        // (0.0.4) without «install unknown apps» for this app, some systems end the session without asking: its setting
        // is opened first, and the page says to come back and tap again
        if (Build.VERSION.SDK_INT >= 26 && !c.getPackageManager().canRequestPackageInstalls()) {
            try {
                c.startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        android.net.Uri.parse("package:" + c.getPackageName())).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (RuntimeException noScreen) {
                android.util.Log.w("ZaxInstalacion", "the unknown apps setting could not be opened", noScreen);
            }
            decir("permiso", "instalacion");
            return;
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
        } catch (IOException | RuntimeException e) {
            try { instalador.abandonSession(id); } catch (RuntimeException ignored) {}
            throw e;
        }
    }

    @Override public void onReceive(Context c, Intent i) {
        if (i == null || !ACCION.equals(i.getAction())) return;
        int estado = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        if (estado == PackageInstaller.STATUS_SUCCESS) return;  // (the app is replaced: nothing left to say)
        if (estado == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent pregunta = Build.VERSION.SDK_INT >= 33 ? i.getParcelableExtra(Intent.EXTRA_INTENT, Intent.class)
                                                          : i.<Intent>getParcelableExtra(Intent.EXTRA_INTENT);
            if (pregunta != null) {
                try {
                    c.startActivity(pregunta.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    return;
                } catch (RuntimeException noScreen) {
                    android.util.Log.w("ZaxInstalacion", "the installer's question could not be shown", noScreen);
                }
            }
            decir("fallo", "instalacion");
            return;
        }
        android.util.Log.w("ZaxInstalacion", "installer: " + estado + " " + i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE));
        // (0.0.4, a Xiaomi: «Instalación cancelada» without having been asked) once a copy, the session that ended or
        // failed is followed by Android's own installer screen with the same checked file, which those systems honour
        if (!clasico && ultimo != null && ultimo.isFile() && estado != PackageInstaller.STATUS_FAILURE_STORAGE) {
            clasico = true;
            try {
                Intent ver = new Intent(Intent.ACTION_VIEW).setDataAndType(ZaxApkProvider.uri(ultimo), "application/vnd.android.package-archive")
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
                c.startActivity(ver);
                decir("pantalla", "instalacion");
                return;
            } catch (RuntimeException noInstaller) {
                android.util.Log.w("ZaxInstalacion", "Android's installer screen could not be opened", noInstaller);
            }
        }
        decir(estado == PackageInstaller.STATUS_FAILURE_ABORTED ? "cancelada" : "fallo", "instalacion");
    }

    private static void decir(String estado, String motivo) {
        ZaxOficial.Respuesta o = oyente;
        if (o == null) return;
        try {
            o.decir(new JSONObject().put("tipo", "actualizacion").put("estado", estado).put("motivo", motivo));
        } catch (Exception ignored) {}
    }
}
