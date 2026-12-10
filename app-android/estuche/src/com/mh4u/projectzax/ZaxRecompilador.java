// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.app.ActivityManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.util.Log;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * MH4U-Project Zax (Zax, 0.4.74: «quiero mi base apk»): el código del juego, creado en el teléfono.
 *
 * Un servicio en primer plano, con su notificación y un wake lock parcial: sigue con la pantalla apagada o con otra app
 * delante. Primero las herramientas (ZaxHerramientas), luego nuestro guion, zax/zax_recompilar.py, que corre el
 * recompilador (tools/build_game.py de mh4n --native --android) con el Python bajado y el Zig bajado, a través de los
 * dos lanzadores nuestros que van en el APK (app_native/zax_lanzador.c: libzaxpy.so y libzaxzig.so). El guion avisa
 * con líneas «#zax ...» (zax_recompilar.py lo explica) y este servicio mueve con ellas las etapas.
 *
 * El calor y la batería (vigilar): con el teléfono tibio (estado térmico moderado) solo trabajan dos compiladores; muy
 * caliente (severo o peor), o con 15 % de batería o menos sin cargar, la recompilación espera (SIGSTOP a sus procesos)
 * y sigue sola cuando el teléfono se enfría o se carga. Un estado térmico que contradicen la temperatura de la batería
 * y el margen térmico (un teléfono fresco) se toma por una lectura falsa; una batería a 47 °C la pausa diga lo que diga
 * el estado. Una recompilación callada un minuto deja en su registro qué hacen sus procesos.
 *
 * Cancelada, cerrada por Android o cortada por un reinicio, conserva su carpeta de trabajo: la siguiente sigue desde
 * los objetos ya compilados. El registro de cada una es recompilar.txt en la carpeta del motor.
 */
public final class ZaxRecompilador extends Service {
    private static final String ETIQUETA = "MH4U-Zax";
    static final String JUEGO = "juego", ACTUALIZACION = "actualizacion", MODS = "mods", DESTINO = "destino";
    static final String CANCELAR = "com.motorzax.mh4u.CANCELAR_RECOMPILACION";  // (0.5.0: el paquete nuevo)
    static final String REGISTRO = "recompilar.txt";
    static final String LIBRERIA = "libmh4u_code_projectzax.so";
    private static final String CANAL = "recompilar";
    private static final int AVISO = 0x5A01, AVISO_FINAL = 0x5A02;

    /** Las etapas que se muestran, en orden. */
    static final String[] ETAPAS = {"herramientas", "leer", "traducir", "compilar", "instalar"};

    /** Qué está haciendo la recompilación, para la pantalla y la notificación. */
    static final class Trabajo {
        // quieto, en-marcha, tibio, pausa-calor, pausa-bateria, listo, fallo, cancelado
        volatile String estado = "quieto";
        volatile String etapa = "herramientas", detalle = "";
        volatile long hechos, total, empezo;
        volatile String claseFallo = "", textoFallo = "", libreria = "";
        volatile String carpeta = "";  // (la carpeta del juego de esta recompilación)
        volatile float bateriaC = Float.NaN;
        volatile long ultimaLinea;
        boolean enMarcha() { return estado.equals("en-marcha") || estado.equals("tibio") || estado.startsWith("pausa"); }
    }

    static final Trabajo trabajo = new Trabajo();
    private static final Handler principal = new Handler(Looper.getMainLooper());

    private volatile Process proceso;
    private volatile int pidRaiz;
    private volatile boolean cancelar;
    private volatile Thread obrero;
    private PowerManager.WakeLock despierto;
    private long ultimoAviso;
    private int compiladores;

    static File registro(android.content.Context c) { return new File(ZaxCarpetas.motor(c), REGISTRO); }
    static File carpetaDeTrabajo(android.content.Context c) { return new File(ZaxHerramientas.raiz(c), "trabajo"); }
    private static File ultimoFallo(android.content.Context c) { return new File(ZaxHerramientas.raiz(c), "ultimo-fallo.txt"); }

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        enPrimerPlano();  // (lo primero, sea cual sea el intent: un servicio iniciado en primer plano tiene que decirlo ya)
        if (intent != null && CANCELAR.equals(intent.getAction())) {
            pararlo();
            if (!trabajo.enMarcha()) stopSelf();
            return START_NOT_STICKY;
        }
        Thread antes = obrero;
        if (intent == null || trabajo.enMarcha() || (antes != null && antes.isAlive())) return START_NOT_STICKY;
        String juego = intent.getStringExtra(JUEGO), actualizacion = intent.getStringExtra(ACTUALIZACION);
        String mods = intent.getStringExtra(MODS), destino = intent.getStringExtra(DESTINO);
        trabajo.estado = "en-marcha";
        trabajo.etapa = "herramientas";
        trabajo.detalle = trabajo.claseFallo = trabajo.textoFallo = trabajo.libreria = "";
        trabajo.hechos = trabajo.total = 0;
        trabajo.carpeta = destino == null ? "" : destino;
        trabajo.empezo = System.currentTimeMillis();
        cancelar = false;
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        despierto = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "zax:recompilar");
        despierto.acquire(6 * 3600 * 1000L);
        obrero = new Thread(() -> correr(juego, actualizacion, mods, destino), "zax-recompilar");
        obrero.start();
        return START_NOT_STICKY;
    }

    /** (Android 15) se acabó el tiempo diario de un servicio de sincronización: se para, y la próxima sigue desde aquí. */
    @Override public void onTimeout(int startId, int tipo) {
        Log.w(ETIQUETA, "recompilar: el sistema dio por acabado el tiempo de este servicio");
        pararlo();
    }

    private void pararlo() {
        cancelar = true;
        Process p = proceso;
        if (p != null) senalArbol(p, SIGKILL);
    }

    private void correr(String juego, String actualizacion, String mods, String destino) {
        try (OutputStream reg = new FileOutputStream(registro(this), false)) {
            anotar(reg, "MH4U-Project Zax: recompilar en el teléfono, " + new java.util.Date() + ", " + Build.MANUFACTURER + " "
                    + Build.MODEL + ", Android " + Build.VERSION.RELEASE + ", " + Runtime.getRuntime().availableProcessors()
                    + " núcleos, " + (memoria().totalMem >> 20) + " MB");
            anotar(reg, "juego " + juego + "\nactualización " + actualizacion + "\nmods " + mods + "\ndestino " + destino);
            anotar(reg, "calor al empezar: " + lectura().texto());
            ZaxHerramientas.barrer(this);
            ZaxHerramientas.preparar(this, new ZaxHerramientas.Avance() {
                @Override public void paso(String que, long hechos, long total) {
                    trabajo.detalle = que;
                    trabajo.hechos = hechos;
                    trabajo.total = total;
                    avisar();
                }
                @Override public boolean cancelado() { return cancelar; }
                @Override public void anota(String linea) { anotar(reg, linea); }
            });
            anotar(reg, "herramientas: " + ZaxHerramientas.PYTHON.titulo() + ", " + ZaxHerramientas.ZIG.titulo());
            int salida = recompilar(reg, juego, actualizacion, mods, destino);
            if (cancelar) terminar("cancelado", "", "");
            else if (salida == 0 && !trabajo.libreria.isEmpty()) terminar("listo", "", "");
            else if (salida == 137 || salida == 9) terminar("fallo", "memoria", "Android cerró un proceso (lo más probable, por memoria)");
            else if (trabajo.claseFallo.isEmpty()) terminar("fallo", trabajo.etapa, "salió con " + salida);
            else terminar("fallo", trabajo.claseFallo, trabajo.textoFallo);
        } catch (ZaxHerramientas.Cancelado e) {
            terminar("cancelado", "", "");
        } catch (IOException e) {
            Log.e(ETIQUETA, "recompilar", e);
            String t = String.valueOf(e.getMessage());
            boolean lleno = t.contains("ENOSPC") || t.contains("No space");
            terminar("fallo", lleno ? "espacio" : trabajo.etapa.equals("herramientas") ? "descarga" : trabajo.etapa, t);
        } catch (Exception e) {
            Log.e(ETIQUETA, "recompilar", e);
            terminar("fallo", trabajo.etapa, String.valueOf(e));
        }
    }

    /** Nuestro guion, por libzaxpy.so; sus líneas «#zax» mueven las etapas. */
    private int recompilar(OutputStream reg, String juego, String actualizacion, String mods, String destino)
            throws IOException, InterruptedException {
        String libs = getApplicationInfo().nativeLibraryDir;
        File trabajoDir = carpetaDeTrabajo(this), python = ZaxHerramientas.python(this);
        File temporal = new File(ZaxHerramientas.raiz(this), "temporal");
        if (!trabajoDir.isDirectory() && !trabajoDir.mkdirs()) throw new IOException("no se pudo crear " + trabajoDir);
        temporal.mkdirs();
        List<String> orden = new ArrayList<>();
        orden.add(libs + "/libzaxpy.so");
        orden.add("-u");
        orden.add(new File(ZaxHerramientas.guiones(this), ZaxHerramientas.GUION).getAbsolutePath());
        orden.add("--actualizacion"); orden.add(actualizacion);
        if (juego != null) { orden.add("--juego"); orden.add(juego); }
        if (mods != null) { orden.add("--mods"); orden.add(mods); }
        orden.add("--trabajo"); orden.add(trabajoDir.getAbsolutePath());
        orden.add("--destino"); orden.add(destino);
        orden.add("--cc"); orden.add(libs + "/libzaxzig.so");
        orden.add("--compiladores"); orden.add(String.valueOf(cuantosCompiladores()));
        orden.add("--limpiar");
        orden.add("--id"); orden.add(ZaxBuild.expectedId(this));
        ProcessBuilder pb = new ProcessBuilder(orden).redirectErrorStream(true).directory(ZaxHerramientas.raiz(this));
        Map<String, String> env = pb.environment();
        File cache = new File(trabajoDir, "zig-cache");
        env.put("PYTHONHOME", python.getAbsolutePath());
        env.put("LD_LIBRARY_PATH", new File(python, "lib").getAbsolutePath());
        for (String[] fijo : PYTHON_FIJO) env.put(fijo[0], fijo[1]);
        env.put("HOME", ZaxHerramientas.raiz(this).getAbsolutePath());
        env.put("TMPDIR", temporal.getAbsolutePath());
        env.put("ZAX_ZIG", ZaxHerramientas.zig(this).getAbsolutePath());
        env.put("ZIG_LIB_DIR", ZaxHerramientas.zigLib(this).getAbsolutePath());
        env.put("ZIG_GLOBAL_CACHE_DIR", cache.getAbsolutePath());
        env.put("ZIG_LOCAL_CACHE_DIR", cache.getAbsolutePath());
        anotar(reg, "orden: " + String.join(" ", orden));
        etapa("leer", "");
        pidRaiz = 0;
        trabajo.ultimaLinea = System.currentTimeMillis();
        proceso = pb.start();
        Thread vigia = new Thread(() -> vigilar(reg), "zax-recompilar-calor");
        vigia.start();
        try (BufferedReader lee = new BufferedReader(new InputStreamReader(proceso.getInputStream(), StandardCharsets.UTF_8))) {
            for (String linea; (linea = lee.readLine()) != null; ) {
                trabajo.ultimaLinea = System.currentTimeMillis();
                anotar(reg, linea);
                if (linea.startsWith("#zax ")) delGuion(linea.substring(5));
            }
        }
        int salida = proceso.waitFor();
        proceso = null;
        vigia.interrupt();
        anotar(reg, "salió con " + salida);
        return salida;
    }

    /** Una línea «#zax» del guion (zax_recompilar.py, Aviso). */
    private void delGuion(String linea) {
        String[] p = linea.split(" ", 4);
        try {
            switch (p[0]) {
                case "proceso": pidRaiz = Integer.parseInt(p[1].trim()); break;
                case "etapa": etapa(p[1], p.length > 2 ? p[2] : ""); break;
                case "avance":
                    if (p.length > 3) {
                        if (!trabajo.etapa.equals(p[1])) etapa(p[1], "");
                        trabajo.hechos = Long.parseLong(p[2]);
                        trabajo.total = Long.parseLong(p[3].trim());
                    }
                    break;
                case "fallo":
                    trabajo.claseFallo = p.length > 1 ? p[1] : trabajo.etapa;
                    trabajo.textoFallo = linea.length() > 6 + trabajo.claseFallo.length() ? linea.substring(6 + trabajo.claseFallo.length()).trim() : "";
                    break;
                case "listo": trabajo.libreria = linea.substring(5).trim(); break;
                default: break;
            }
        } catch (RuntimeException mal) {
            Log.w(ETIQUETA, "recompilar: una línea que no se entiende: " + linea);
        }
        avisar();
    }

    private void etapa(String e, String detalle) {
        boolean conocida = false;
        for (String s : ETAPAS) conocida |= s.equals(e);
        if (!conocida) return;
        trabajo.detalle = detalle;
        if (!e.equals(trabajo.etapa)) {
            trabajo.etapa = e;
            trabajo.hechos = trabajo.total = 0;
        }
    }

    private static void anotar(OutputStream reg, String linea) {
        try {
            synchronized (reg) {  // (las líneas del guion y las del vigía del calor llegan de dos hilos)
                reg.write((linea + "\n").getBytes(StandardCharsets.UTF_8));
                reg.flush();
            }
        } catch (IOException ignorada) {
            // (el registro no es imprescindible)
        }
    }

    private void terminar(String estado, String clase, String texto) {
        if (estado.equals("fallo") && (clase.equals("compilar") || clase.equals("memoria")))
            ZaxHerramientas.escribir(ultimoFallo(this), "compilar " + compiladores);  // (la próxima, con la mitad)
        else if (estado.equals("listo")) ultimoFallo(this).delete();
        if (!clase.isEmpty()) {
            trabajo.claseFallo = clase;
            trabajo.textoFallo = texto;
        }
        trabajo.estado = estado;
        if (estado.equals("cancelado")) ZaxEspacio.borrarTrabajo(this);  // (0.0.5: cancelled, nothing of it stays)
        Log.i(ETIQUETA, "recompilar: " + estado + (clase.isEmpty() ? "" : " (" + clase + ": " + texto + ")"));
        if (despierto != null && despierto.isHeld()) despierto.release();
        principal.post(() -> {
            stopForeground(STOP_FOREGROUND_REMOVE);
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null && !estado.equals("cancelado")) nm.notify(AVISO_FINAL, aviso(true));
            stopSelf();
        });
    }

    // ---- cuántos compiladores

    private ActivityManager.MemoryInfo memoria() {
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        ActivityManager am = getSystemService(ActivityManager.class);
        if (am != null) am.getMemoryInfo(mi);
        return mi;
    }

    /** Uno por núcleo, pero no más de los que caben en la memoria libre (hasta ~300 MB cada uno en los archivos grandes;
     *  la traducción ya soltó la suya cuando empiezan); con 3 GB, dos como mucho (uno con poca libre); y la mitad de la
     *  vez anterior si esa se cortó compilando (lo más probable: Android cerró un compilador por memoria). */
    private int cuantosCompiladores() {
        ActivityManager.MemoryInfo mi = memoria();
        int nucleos = Runtime.getRuntime().availableProcessors();
        long libre = mi.availMem > 0 ? mi.availMem >> 20 : 1024, total = mi.totalMem >> 20;
        int n = (int) Math.max(1, Math.min(nucleos, (libre - 300) / 300));
        if (total > 0 && total < 3600) n = Math.min(n, libre >= 1200 ? 2 : 1);
        String antes = ZaxHerramientas.texto(ultimoFallo(this));
        if (antes.startsWith("compilar ")) {
            try {
                n = Math.max(1, Math.min(n, Integer.parseInt(antes.substring(9).trim()) / 2));
            } catch (NumberFormatException ignorado) {
                // (un archivo raro: no cuenta)
            }
        }
        Log.i(ETIQUETA, "recompilar: " + n + " compiladores (" + nucleos + " núcleos, " + libre + " MB libres)");
        compiladores = n;
        return n;
    }

    // ---- el calor y la batería

    // (los estados térmicos de PowerManager, aquí con nombre para la regla)
    static final int TERMICO_LEVE = 1, TERMICO_MODERADO = 2, TERMICO_SEVERO = 3;
    /** Tibio: cuántos compiladores trabajan a la vez (los demás esperan, parados). */
    static final int COMPILADORES_TIBIO = 2;
    /** La batería a esto o más (°C): demasiado caliente, diga lo que diga el estado; sigue por debajo de BATERIA_ENFRIADA. */
    static final float BATERIA_CALIENTE = 47f, BATERIA_ENFRIADA = 42f;
    /** Un estado severo o peor con la batería por debajo de esto, y el margen térmico (donde lo hay) por debajo de
     *  MARGEN_CALIENTE, es una lectura falsa: hay teléfonos que avisan de calor sin tenerlo (uno en un congelador «demasiado
     *  caliente»; un Oppo Reno 3 con la batería a 35 °C). Cuenta como tibio: dos compiladores, y sigue. */
    static final float BATERIA_FRESCA = 40f, MARGEN_CALIENTE = 0.85f;
    /** Callada este tiempo, la recompilación deja una línea en su registro (y otra cada vez más). */
    static final long CALLADA_MS = 60_000;

    /** Lo que mira la regla del calor, en un momento. */
    static final class Lectura {
        int termico;               // (0 a 6; -1 antes de Android 10)
        float margen = Float.NaN;  // (el margen térmico, de Android 11 en adelante, donde el teléfono lo da)
        float bateriaC = Float.NaN;
        int nivel = 100;
        boolean cargando;
        String texto() {
            return (termico < 0 ? "estado térmico desconocido (antes de Android 10)" : "estado térmico " + termico)
                    + (Float.isNaN(margen) ? "" : String.format(Locale.ROOT, ", margen %.2f", margen))
                    + (Float.isNaN(bateriaC) ? ", temperatura de la batería desconocida" : String.format(Locale.ROOT, ZaxLang.english() ? ", battery at %.1f °C" : ", batería a %.1f °C", bateriaC))
                    + ", batería al " + nivel + " %" + (cargando ? ", cargando" : "");
        }
    }

    /** Fresco para seguir, más despacio: la batería por debajo de BATERIA_FRESCA y, con un estado peor que severo,
     *  el margen por debajo de MARGEN_CALIENTE (un margen desconocido no lo contradice). */
    static boolean fresco(int termico, float margen, float bateriaC) {
        if (!(bateriaC < BATERIA_FRESCA)) return false;  // (NaN: no se sabe si está fresco)
        return termico <= TERMICO_SEVERO || !(margen >= MARGEN_CALIENTE);
    }

    static boolean lecturaFalsa(int termico, float margen, float bateriaC) {
        return termico >= TERMICO_SEVERO && fresco(termico, margen, bateriaC);
    }

    /**
     * La regla del calor: qué tiene que ser la recompilación, desde lo que era y una lectura. Leve o menos: en marcha.
     * Moderado: tibio, hasta que vuelve a nada. Severo o peor: en pausa hasta volver a leve, salvo lectura falsa (tibio, y
     * una pausa sigue); la batería caliente pausa también, hasta que baja de BATERIA_ENFRIADA. Con 15 % o menos y sin
     * cargar: en pausa hasta que se carga (o pasa del 20 %).
     */
    static String regla(String era, Lectura l) {
        boolean fresco = fresco(l.termico, l.margen, l.bateriaC);
        int termico = lecturaFalsa(l.termico, l.margen, l.bateriaC) ? TERMICO_MODERADO : l.termico;
        if (l.bateriaC >= BATERIA_CALIENTE) termico = Math.max(termico, TERMICO_SEVERO);
        switch (era) {
            case "pausa-calor":
                boolean sigue = termico < TERMICO_SEVERO && (termico <= TERMICO_LEVE || fresco) && !(l.bateriaC >= BATERIA_ENFRIADA);
                return sigue ? "en-marcha" : era;
            case "pausa-bateria":
                return l.cargando || l.nivel > 20 ? "en-marcha" : era;
            default:
                if (termico >= TERMICO_SEVERO) return "pausa-calor";
                if (!l.cargando && l.nivel <= 15) return "pausa-bateria";
                if (termico == TERMICO_MODERADO) return "tibio";
                if (era.equals("tibio") && termico == TERMICO_LEVE) return "tibio";
                return "en-marcha";
        }
    }

    /** La temperatura de la batería en las décimas de ACTION_BATTERY_CHANGED: NaN si no hay (o el 0 que dan algunos). */
    static float celsius(int decimas) {
        return decimas <= -400 || decimas >= 1500 || decimas == 0 ? Float.NaN : decimas / 10f;
    }

    private Lectura lectura() {
        Lectura l = new Lectura();
        PowerManager pm = getSystemService(PowerManager.class);
        l.termico = Build.VERSION.SDK_INT >= 29 && pm != null ? pm.getCurrentThermalStatus() : -1;
        if (Build.VERSION.SDK_INT >= 30 && pm != null) {
            try {
                l.margen = pm.getThermalHeadroom(0);
            } catch (RuntimeException sinMargen) {
                // (el teléfono no lo da)
            }
        }
        Intent b = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (b != null) {
            l.nivel = b.getIntExtra(BatteryManager.EXTRA_LEVEL, 100) * 100 / Math.max(1, b.getIntExtra(BatteryManager.EXTRA_SCALE, 100));
            l.cargando = b.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
            l.bateriaC = celsius(b.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0));
        }
        return l;
    }

    /** Cada 5 s, la regla del calor (cada cambio va al registro con lo leído) y las señales a los procesos. Si una lectura
     *  falla (una excepción del sistema), los procesos siguen (SIGCONT) y la vigilancia empieza otra vez: nunca se quedan
     *  parados para siempre. */
    private void vigilar(OutputStream reg) {
        while (proceso != null && !Thread.currentThread().isInterrupted()) {
            try {
                vigilarUnaVez(reg);
                return;
            } catch (RuntimeException e) {
                Log.w(ETIQUETA, "recompilar: el calor", e);
                anotar(reg, "falló una lectura del calor (" + e + "): sigue");
                Process p = proceso;
                if (p != null) senalArbol(p, SIGCONT);
                if (trabajo.enMarcha() && !trabajo.estado.equals("en-marcha")) {
                    trabajo.estado = "en-marcha";
                    avisar();
                }
            }
        }
    }

    /** Python tal como lo queremos: el texto en UTF-8 siempre, sin nada de una carpeta del usuario, y cada línea fuera en
     *  cuanto se escribe (así el avance llega al momento). */
    private static final String[][] PYTHON_FIJO = {{"PYTHONUTF8", "1"}, {"PYTHONNOUSERSITE", "1"}, {"PYTHONUNBUFFERED", "1"}};

    /** Cada cuánto mira el calor y la batería mientras recompila. */
    private static final long VIGILAR_CADA_MS = 5000;

    private void vigilarUnaVez(OutputStream reg) {
        String etapaDicha = "";
        boolean falsaDicha = false;
        long calladaDicha = 0;
        try {
            for (;;) {  // (hasta que lo interrumpen: sleep lanza entonces InterruptedException)
                Thread.sleep(VIGILAR_CADA_MS);
                Process p = proceso;
                if (p == null) return;
                Lectura l = lectura();
                trabajo.bateriaC = l.bateriaC;
                if (!trabajo.etapa.equals(etapaDicha)) {  // (una lectura en cada etapa, aunque no cambie nada)
                    etapaDicha = trabajo.etapa;
                    anotar(reg, "calor en la etapa " + etapaDicha + ": " + l.texto());
                }
                boolean falsa = lecturaFalsa(l.termico, l.margen, l.bateriaC);
                if (falsa != falsaDicha) {
                    falsaDicha = falsa;
                    anotar(reg, "calor: " + l.texto() + (falsa ? ": el estado se toma por una lectura falsa (el teléfono está fresco): sigue, más despacio"
                                                                 : ": el estado vuelve a cuadrar con el calor del teléfono"));
                }
                String era = trabajo.estado, debe = regla(era, l);
                if (!debe.equals(era)) {
                    Log.i(ETIQUETA, "recompilar: " + debe + " (" + l.texto() + ")");
                    anotar(reg, "calor: " + debe + " (" + l.texto() + ")");
                    trabajo.estado = debe;
                    avisar();
                }
                // (en cada vuelta: los compiladores nacen todo el rato, y uno parado sigue parado hasta su turno)
                List<Integer> todos = arbol(p);
                Set<Integer> hojas = hojas(todos);
                if (debe.startsWith("pausa")) {
                    for (int pid : todos) android.os.Process.sendSignal(pid, SIGSTOP);  // (de padres a hijos)
                } else {
                    int pueden = debe.equals("tibio") ? COMPILADORES_TIBIO : Integer.MAX_VALUE, siguen = 0;
                    for (int i = todos.size() - 1; i >= 0; i--) {  // (de hijos a padres)
                        int pid = todos.get(i);
                        boolean compilador = hojas.contains(pid);
                        android.os.Process.sendSignal(pid, !compilador || siguen++ < pueden ? SIGCONT : SIGSTOP);
                    }
                }
                long ahora = System.currentTimeMillis(), callada = ahora - trabajo.ultimaLinea;
                if (callada >= CALLADA_MS && ahora - calladaDicha >= CALLADA_MS) {
                    calladaDicha = ahora;
                    anotar(reg, callada(todos, callada));
                }
            }
        } catch (InterruptedException terminada) {
            // (la recompilación acabó)
        }
    }

    // ---- los procesos de la recompilación (/proc: los de la app misma)

    static final int SIGKILL = 9, SIGCONT = 18, SIGSTOP = 19;

    /** Una línea para el registro con qué hace cada proceso: si trabaja (R, su CPU crece), espera a que la memoria vuelva
     *  del swap (D, sus fallos mayores crecen) o está parado (T), y cuánta memoria le queda al teléfono. */
    static String callada(List<Integer> pids, long ms) {
        StringBuilder s = new StringBuilder("callada hace " + ms / 1000 + " s:");
        for (int pid : pids)
            s.append(' ').append(lineaDeProceso(pid, ZaxHerramientas.texto(new File("/proc/" + pid + "/stat")),
                                               ZaxHerramientas.texto(new File("/proc/" + pid + "/status")))).append(';');
        String mem = ZaxHerramientas.texto(new File("/proc/meminfo"));
        return s.append(" memoria disponible ").append(kb(mem, "MemAvailable:") / 1024).append(" MB, swap libre ")
                .append(kb(mem, "SwapFree:") / 1024).append(" MB").toString();
    }

    /** Los campos de /proc/<pid>/stat que siguen al nombre (que va entre paréntesis y puede llevar espacios). */
    static String[] campos(String stat) {
        int cierra = stat.lastIndexOf(')');
        return cierra < 0 || cierra + 2 > stat.length() ? new String[0] : stat.substring(cierra + 2).split(" ");
    }

    /** «pid 123 R, 45 s de CPU, 6 fallos mayores, 1234 MB (56 MB en swap)»; «pid 123 ya no está». */
    static String lineaDeProceso(int pid, String stat, String status) {
        String[] f = campos(stat);
        try {
            long mayores = Long.parseLong(f[9]), ticks = Long.parseLong(f[11]) + Long.parseLong(f[12]);  // (utime + stime)
            return "pid " + pid + " " + f[0] + ", " + ticks / 100 + " s de CPU, " + mayores + " fallos mayores, "
                    + kb(status, "VmRSS:") / 1024 + " MB (" + kb(status, "VmSwap:") / 1024 + " MB en swap)";
        } catch (RuntimeException ya) {
            return "pid " + pid + " ya no está";
        }
    }

    /** Los kB que da un archivo de /proc para un nombre («VmRSS:   1234 kB»); 0 si no está. */
    static long kb(String texto, String nombre) {
        for (String linea : texto.split("\n")) {
            if (!linea.startsWith(nombre)) continue;
            try {
                return Long.parseLong(linea.substring(nombre.length()).trim().split("\\s+")[0]);
            } catch (RuntimeException e) {
                return 0;
            }
        }
        return 0;
    }

    /** Un número entero de /proc, o -1 si no lo es (sin excepciones: casi todo /proc son nombres). */
    private static int entero(String texto) {
        if (texto == null || texto.isEmpty() || texto.length() > 9) return -1;
        int n = 0;
        for (int i = 0; i < texto.length(); i++) {
            char c = texto.charAt(i);
            if (c < '0' || c > '9') return -1;
            n = n * 10 + (c - '0');
        }
        return n;
    }

    private static int padre(int pid) {
        String[] f = campos(ZaxHerramientas.texto(new File("/proc/" + pid + "/stat")));
        return f.length > 1 ? entero(f[1]) : -1;
    }

    /** Los procesos de la recompilación, cada padre antes que sus hijos. */
    private List<Integer> arbol(Process p) {
        List<Integer> todos = new ArrayList<>();
        int raiz = pidDe(p);
        if (raiz <= 0) return todos;
        Map<Integer, List<Integer>> hijos = new HashMap<>();
        String[] nombres = new File("/proc").list();
        for (String nombre : nombres != null ? nombres : new String[0]) {
            int pid = entero(nombre);
            if (pid <= 0) continue;  // (no es un proceso: self, net, meminfo…)
            int padre = padre(pid);
            if (padre > 0) hijos.computeIfAbsent(padre, k -> new ArrayList<>()).add(pid);
        }
        ArrayDeque<Integer> cola = new ArrayDeque<>();
        cola.add(raiz);
        while (!cola.isEmpty()) {
            int pid = cola.poll();
            todos.add(pid);
            List<Integer> h = hijos.get(pid);
            if (h != null) cola.addAll(h);
        }
        return todos;
    }

    /** Los que no tienen hijos (los compiladores trabajando), salvo el primero, que es el guion. */
    private static Set<Integer> hojas(List<Integer> todos) {
        Set<Integer> hojas = new HashSet<>(todos.subList(Math.min(1, todos.size()), todos.size()));
        for (int pid : todos) hojas.remove(padre(pid));
        return hojas;
    }

    private void senalArbol(Process p, int senal) {
        List<Integer> todos = arbol(p);
        if (todos.isEmpty()) {
            if (senal == SIGKILL) p.destroyForcibly();
            return;
        }
        if (senal == SIGCONT) Collections.reverse(todos);  // (parar: los padres primero; seguir: los hijos primero)
        for (int pid : todos) android.os.Process.sendSignal(pid, senal);
    }

    private static final Pattern PID = Pattern.compile("pid=(\\d+)");

    /** El primer proceso: el que dijo el guion («#zax proceso»), o el que dice el Process de Android de sí mismo. */
    private int pidDe(Process p) {
        if (pidRaiz > 0) return pidRaiz;
        Matcher m = PID.matcher(String.valueOf(p));
        return m.find() ? Integer.parseInt(m.group(1)) : -1;
    }

    // ---- la notificación

    private void enPrimerPlano() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        boolean es = !ZaxLang.english();
        if (nm != null) {
            // (crearlo cada vez solo le pone el nombre en el idioma de ahora: Android no cambia nada más de un canal que ya existe)
            nm.createNotificationChannel(new NotificationChannel(CANAL, es ? "Recompilación del juego" : "Game recompilation",
                                                                 NotificationManager.IMPORTANCE_LOW));
            nm.deleteNotificationChannel("builder");  // (el canal de las versiones anteriores a 0.4.74)
        }
        if (Build.VERSION.SDK_INT >= 29)
            startForeground(AVISO, aviso(false), Build.VERSION.SDK_INT >= 34 ? ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC : 0);
        else
            startForeground(AVISO, aviso(false));
    }

    private void avisar() {
        long ahora = System.currentTimeMillis();
        if (ahora - ultimoAviso < 1000) return;
        ultimoAviso = ahora;
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (nm != null && trabajo.enMarcha()) nm.notify(AVISO, aviso(false));
    }

    private Notification aviso(boolean final_) {
        boolean es = !ZaxLang.english();
        Intent abrir = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent alTocar = PendingIntent.getActivity(this, 0, abrir, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification.Builder b = new Notification.Builder(this, CANAL)
                .setSmallIcon(getApplicationInfo().icon).setContentIntent(alTocar).setOnlyAlertOnce(true);
        if (final_) {
            boolean listo = trabajo.estado.equals("listo");
            return b.setContentTitle(listo ? (es ? "Tu juego está recompilado" : "Your game is recompiled")
                                           : (es ? "La recompilación no terminó" : "The recompilation didn't finish"))
                    .setContentText(listo ? (es ? "Ya puedes jugar: toca aquí." : "Ready to play: tap here.")
                                          : (es ? "Toca aquí para ver qué pasó." : "Tap here to see what happened."))
                    .setAutoCancel(true).build();
        }
        int porcentaje = trabajo.total > 0 ? (int) Math.min(100, 100.0 * trabajo.hechos / trabajo.total) : -1;
        Intent parar = new Intent(this, ZaxRecompilador.class).setAction(CANCELAR);
        return b.setContentTitle(es ? "Recompilando tu juego" : "Recompiling your game")
                .setContentText(ZaxAvisosRecompilar.estado(trabajo, es))
                .setOngoing(true)
                .setProgress(100, Math.max(0, porcentaje), porcentaje < 0)
                .addAction(new Notification.Action.Builder(null, es ? "Cancelar" : "Cancel",
                        PendingIntent.getForegroundService(this, 1, parar, PendingIntent.FLAG_IMMUTABLE)).build())
                .build();
    }
}
