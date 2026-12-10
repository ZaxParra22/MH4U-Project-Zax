// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.system.ErrnoException;
import android.system.Os;
import android.util.Log;
import android.view.Display;
import android.view.WindowManager;

import org.json.JSONException;
import org.json.JSONObject;
import org.libsdl.app.SDLActivity;

/**
 * MH4U-Project Zax (Zax, 0.4.74: «quiero mi base apk»): la pantalla del juego.
 *
 * Es la actividad de SDL que carga el motor (libSDL3.so y libmain.so, Motor Zax) en un proceso propio (":motor") y
 * corre el juego en el hilo que SDL le da; encima van los controles, menús y avisos del port. El motor llama desde su
 * hilo a cuatro métodos estáticos de esta clase (zax_main.cpp y zax_lan.cpp): topeDeCuadros, plazoDePresentacionNs,
 * caidaDelMotor y buscandoEnLan; los métodos nativo* son suyos.
 */
public final class ZaxJuego extends SDLActivity {
    private static final String ETIQUETA = "MH4U-Zax";
    private ZaxRadial radial;

    // ---- lo que el motor hace desde su lado

    /** El panel de opciones original del motor, mostrado u oculto (zax_main.cpp). */
    public static native void nativoPanelOriginal(boolean visible);
    private static native boolean nativoPanelOriginalVisible();
    /** El sistema pide memoria: el renderizador baja lo que guarda de texturas (zax_en_vivo.cpp, mh4n MemoryLow). */
    private static native void nativoMemoriaBaja(int nivel);

    // ---- SDL

    /** «Precargar shaders» del lanzador: esta vez solo se compila la lista de shaders, sin juego. */
    private boolean soloShaders() {
        return getIntent() != null && getIntent().getBooleanExtra("precargaShaders", false);
    }

    @Override protected String[] getLibraries() { return new String[]{"SDL3", "main"}; }

    @Override protected String[] getArguments() {
        if (soloShaders()) return new String[]{"precarga-shaders"};  // (el argv[1] de zax_main.cpp)
        ZaxGsState.beforeGame();
        return super.getArguments();
    }

    @Override public void setRequestedOrientation(int pedida) {
        super.setRequestedOrientation(ZaxDeviceSettings.orientationOverride(this, pedida));
    }

    @Override protected void onCreate(Bundle guardado) {
        ZaxBuild.leer(this);  // (0.0.6: a test build or a published one)
        // (0.0.6, Zax: «que no esté presente el seguimiento de recursos o de actividades… que esté apagado en la versión
        // pública») the engine's tracking (its minute lines, frame intervals, build ids: zax_registro.h) only in a test build
        try {
            java.io.File ini = new java.io.File(ZaxCarpetas.motor(this), "mh4u-app.ini");
            ZaxMigraciones.poner(ini, "Log", java.util.Collections.singletonMap("Tracking", ZaxBuild.depurable ? "on" : "off"));
        } catch (java.io.IOException | RuntimeException ignored) {}
        ZaxCrashNote.install(this);  // (un fallo de Java en este proceso queda en java_crash.txt)
        ZaxScreen.expand(this);
        // el idioma del lanzador, para los textos de esta pantalla y, antes de que el motor lea sus opciones, para los suyos
        ZaxLang.from(this, getIntent());
        ZaxLang.engineFile(this);
        // la carpeta del motor, antes de que SDL lo cargue (zax_main.cpp, Carpetas)
        try {
            Os.setenv(ZaxCarpetas.VARIABLE, ZaxCarpetas.motor(this).getAbsolutePath(), true);
        } catch (ErrnoException | RuntimeException e) {  // (el motor la busca entonces en el mismo sitio: files/motor)
            Log.e(ETIQUETA, "no se pudo dar la carpeta al motor: " + e);
        }
        super.onCreate(guardado);
        ZaxLang.watch(getWindow().getDecorView());
        ZaxGraphicsPreset.readScreen(this);  // (0.0.5c: each quality level's FPS by the screen's Hz)
        if (soloShaders()) {  // (sin juego no hay controles ni menús: solo la pantalla que dice cuánto falta)
            ZaxShaderLoad.attachPreload(this);
            return;
        }
        ZaxMotorControls.attach(this);
        ZaxPerf.attach(this);
        // (0.0.4) ZaxCaza no longer attached: the engine draws the monsters' bars and the damage itself (hunt_aids.cpp), and
        // this view asked a reader the engine no longer has (a dead layer over the whole game)
        ZaxVoz.attach(this);        // (el chat de voz de la sala: sus botones sobre el juego)
        ZaxChatBoton.attach(this);  // (135: el botón de chat sobre el juego, solo en una sala con más gente)
        ZaxShaderLoad.attach(this); // (la pantalla de carga de shaders, por encima de todo)
    }

    @Override protected void onResume() {
        super.onResume();
        ZaxVoz.resumed(this, true);  // (el micrófono solo mientras el juego está delante)
    }

    @Override protected void onPause() {
        ZaxRespaldoAjustes.respaldar(this);  // (0.2.0-beta: the settings changed in the game, to the backup)
        ZaxVoz.resumed(this, false);
        super.onPause();
    }

    @Override protected void onActivityResult(int pedido, int codigo, android.content.Intent datos) {
        if (ZaxEstiloBotones.resultado(this, pedido, codigo, datos)) return;  // (135: el estilo de los botones)
        super.onActivityResult(pedido, codigo, datos);
    }

    @Override public void onRequestPermissionsResult(int pedido, String[] permisos, int[] respuestas) {
        if (pedido == ZaxVoz.REQUEST) {
            ZaxVoz.permission(this, respuestas.length > 0 && respuestas[0] == PackageManager.PERMISSION_GRANTED);
            return;
        }
        super.onRequestPermissionsResult(pedido, permisos, respuestas);
    }

    /** Atrás cierra lo que esté abierto encima del juego, de lo último a lo primero; si no hay nada, abre el menú. */
    @Override public void onBackPressed() {
        if (ZaxShaderLoad.back()) return;  // (sobre la pantalla de carga, atrás es «Jugar ya»)
        if (ZaxAvisoCalidad.cerrar(this)) return;  // (0.0.5c: the quality notice; it comes back at the next change)
        if (soloShaders()) return;
        if (ZaxPackPanel.back(this) || ZaxHudLayoutPanel.close(this) || ZaxMenuPlaces.close(this)
                || ZaxMotorControls.volverTeclado(this) || ZaxMotorControls.cerrarEditor(this)
                || ZaxControlScreen.cerrar(this)) return;
        if (ZaxReporte.cerrar(this) || ZaxProbador.cerrar(this)) return;
        if (ZaxPregunta.cerrar(this)) return;  // (427: the question «¿Salir? / ¿Reiniciar?»)  // (0.0.5c: the report over the menu; the tester)
        if (radial != null && radial.showing()) {
            radial.leave();  // (0.0.5c: an open question, page or help first; changes not applied: the question)
            return;
        }
        abrirAjustes();
    }

    /** El sistema pide memoria: solo cuando le falta con el juego delante, o con la app detrás desde MODERATE; nunca por
     *  ir al inicio (UI_HIDDEN, BACKGROUND), que pasa cada vez. */
    @Override public void onTrimMemory(int nivel) {
        boolean falta = nivel == TRIM_MEMORY_RUNNING_LOW || nivel == TRIM_MEMORY_RUNNING_CRITICAL || nivel >= TRIM_MEMORY_MODERATE;
        if (falta) {
            try {
                nativoMemoriaBaja(nivel);
            } catch (UnsatisfiedLinkError sinMotor) {
                // (libmain.so aún no cargado: no hay nada que soltar)
            }
        }
        super.onTrimMemory(nivel);
    }

    // ---- el menú del port

    public boolean panelOriginalVisible() { return nativoPanelOriginalVisible(); }
    public void mostrarPanelOriginal(boolean visible) { nativoPanelOriginal(visible); }
    public void abrirAjustes() { abrirMenu(0, 0, false); }
    /** El menú abierto desde un punto de la pantalla (arrastrando el botón de ajustes). */
    public void abrirAjustesEn(float x, float y) { abrirMenu(x, y, true); }

    private void abrirMenu(float x, float y, boolean arrastrado) {
        if (isFinishing()) return;
        if (radial == null) radial = new ZaxRadial(this);
        radial.show(x, y, arrastrado);
    }

    /** El perfil de controles del HUD, guardado en las opciones del motor. */
    public boolean guardarPerfilHud(String perfil) {
        try {
            return new JSONObject(MotorSettings.writeControls(this, perfil)).optBoolean("ok");
        } catch (JSONException e) {
            return false;
        }
    }

    // ---- lo que el motor pide desde su hilo (métodos estáticos: zax_main.cpp, ConActividad)

    private static ZaxJuego actual() { return mSingleton instanceof ZaxJuego ? (ZaxJuego) mSingleton : null; }

    private static Display pantalla(android.app.Activity a) {
        return Build.VERSION.SDK_INT >= 30 ? a.getDisplay() : a.getWindowManager().getDefaultDisplay();
    }

    /** Cuánto antes del refresco hay que entregar un cuadro para que salga en él (Display.getPresentationDeadlineNanos). */
    public static long plazoDePresentacionNs() {
        ZaxJuego juego = actual();
        Display d = juego != null ? pantalla(juego) : null;
        return d != null ? d.getPresentationDeadlineNanos() : 0;
    }

    /** El tope de cuadros del juego: la pantalla pasa a la frecuencia que mejor le va (preferredRefreshRate). */
    public static void topeDeCuadros(float fps) {
        ZaxJuego juego = actual();
        if (juego == null || !(fps > 0) || Float.isInfinite(fps)) return;
        juego.runOnUiThread(() -> {
            WindowManager.LayoutParams p = juego.getWindow().getAttributes();
            p.preferredRefreshRate = frecuenciaPara(juego, fps);
            juego.getWindow().setAttributes(p);
        });
    }

    /** De las frecuencias de la pantalla (con su resolución de ahora), la más baja que llega al tope (60 para 30 o 60,
     *  120 para 90 en una de 60/120 Hz); si ninguna llega (240: «Sin límite»), la más alta. */
    static float frecuenciaPara(android.app.Activity a, float fps) {
        float quiero = Math.max(60f, fps);
        try {
            Display d = pantalla(a);
            if (d == null) return quiero;
            Display.Mode ahora = d.getMode();
            float justa = Float.MAX_VALUE, mayor = 0;
            for (Display.Mode m : d.getSupportedModes()) {
                if (m.getPhysicalWidth() != ahora.getPhysicalWidth() || m.getPhysicalHeight() != ahora.getPhysicalHeight()) continue;
                float hz = m.getRefreshRate();
                mayor = Math.max(mayor, hz);
                if (hz + 0.5f >= quiero) justa = Math.min(justa, hz);
            }
            return justa != Float.MAX_VALUE ? justa : mayor > 0 ? mayor : quiero;
        } catch (RuntimeException desconocida) {
            return quiero;
        }
    }

    /** El motor se cayó y ya lo dijo en su pantalla: la actividad termina y el lanzador lo sabe por su resultado. */
    public static void caidaDelMotor() {
        ZaxJuego juego = actual();
        if (juego != null) juego.runOnUiThread(() -> {
            juego.setResult(RESULT_FIRST_USER);
            juego.finish();
        });
    }

    /** La búsqueda de salas en la red local: el candado de multicast del Wi-Fi mientras dura (zax_lan.cpp). */
    public static void buscandoEnLan(boolean si) { ZaxNetworkPanel.lanLock(mSingleton, si); }
}
