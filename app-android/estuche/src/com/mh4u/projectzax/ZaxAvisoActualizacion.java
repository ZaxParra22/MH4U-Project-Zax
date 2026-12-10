// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;

import org.json.JSONObject;

/**
 * (0.0.1, Zax: «que… dé notificación que salió actualización») The notification of a new version, with the app closed:
 * twice a day, with a connection, the repository's version.json is read (ZaxOficial.leer, nothing else), and a version
 * newer than this copy is told once, by a notification that opens the launcher (where the update is offered). The
 * player allows the notifications or not (Android asks once, from the launcher); without them the launcher still says
 * it when it is opened.
 */
public final class ZaxAvisoActualizacion extends JobService {
    private static final int TRABAJO = 0x5A41, AVISO = 0x5A42;
    private static final String CANAL = "actualizaciones", PREFS = "zax-actualizacion", AVISADA = "avisada";

    /** Twice a day from now on, kept across restarts; asked again each time the launcher opens (the same job). */
    static void programar(Context c) {
        try {
            JobScheduler js = (JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
            if (js == null || js.getPendingJob(TRABAJO) != null) return;
            js.schedule(new JobInfo.Builder(TRABAJO, new ComponentName(c, ZaxAvisoActualizacion.class))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPeriodic(12L * 60 * 60 * 1000).setPersisted(true).build());
        } catch (RuntimeException notNow) {
            android.util.Log.w("ZaxAviso", "the update check could not be scheduled", notNow);
        }
    }

    @Override public boolean onStartJob(final JobParameters p) {
        new Thread(() -> {
            try { revisar(getApplicationContext()); }
            catch (RuntimeException e) { android.util.Log.w("ZaxAviso", "check", e); }
            finally { jobFinished(p, false); }
        }, "zax-aviso").start();
        return true;
    }

    @Override public boolean onStopJob(JobParameters p) { return false; }

    static void revisar(Context c) {
        JSONObject v = ZaxOficial.leer();
        if (v == null) return;
        int nueva = v.optInt("code", 0), mia = ZaxOficial.codigo(c);
        SharedPreferences sp = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (nueva <= mia || sp.getInt(AVISADA, 0) >= nueva) return;
        if (Build.VERSION.SDK_INT >= 33 &&
            c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return;
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        ZaxLang.load(c);
        boolean en = ZaxLang.english();
        nm.createNotificationChannel(new NotificationChannel(CANAL, en ? "Updates" : "Actualizaciones", NotificationManager.IMPORTANCE_DEFAULT));
        String nombre = ZaxOficial.limpio(v.optString("name", ""), 24);
        String notas = ZaxOficial.limpio(v.optString(en ? "notes_en" : "notes_es", ""), 160);
        Intent abrir = new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent alTocar = PendingIntent.getActivity(c, AVISO, abrir, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        String titulo = (en ? "MH4U-Project Zax %s is out" : "Salió MH4U-Project Zax %s").replace("%s", nombre).replace("  ", " ").trim();
        String texto = notas.isEmpty() ? (en ? "Tap to update." : "Toca para actualizar.") : notas;
        nm.notify(AVISO, new Notification.Builder(c, CANAL).setSmallIcon(c.getApplicationInfo().icon).setContentTitle(titulo)
                .setContentText(texto).setStyle(new Notification.BigTextStyle().bigText(texto)).setAutoCancel(true)
                .setContentIntent(alTocar).build());
        sp.edit().putInt(AVISADA, nueva).apply();
    }
}
