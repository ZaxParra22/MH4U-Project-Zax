// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.content.Context;
import android.content.Intent;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.json.JSONException;
import org.json.JSONObject;

/** Between the launcher's page and the phone's own build of the game's code (ZaxRecompilador). */
public final class ZaxBuild {
    private ZaxBuild() {}
    /** (0.4.39) A private test build, for Zax alone: no «Acerca de» in the menu and no credits card at the start (the
     *  engine's own switch is ZAX_PRIVATE_TEST, from app/brand.json "private_test"). Any build given to anyone else is
     *  not one: the credits of the code that isn't ours (the runtime and the recompiler: CompaLarios18 and khorne-hub)
     *  are required there, so this goes back to false. */
    public static final boolean PRUEBA_PRIVADA = false;
    /** (0.0.6) A test build (debuggable, for Zax) and not one to publish: set by MainActivity and ZaxJuego as they start.
     *  In a published one the game's menus keep the base's places and «Colocar los menús del juego» is not offered. */
    static volatile boolean depurable = false;
    static void leer(android.content.Context c) {
        depurable = (c.getApplicationInfo().flags & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0;
    }  // (171, Zax: «crea app para visualizar» los créditos)

    static String expectedId(Context context) throws IOException {
        try (InputStream source = context.getAssets().open("code_library_id.txt");
             java.io.BufferedReader reader = new java.io.BufferedReader(new java.io.InputStreamReader(source, StandardCharsets.US_ASCII))) {
            String id = reader.readLine();
            // (beta 0.1.0) the beta's tools (MH4UltimateDC) name their libraries «mh4dc-…»; 0.4.x, 16 hex digits
            if (id == null || !id.trim().matches("[0-9a-f]{16}|mh4dc-[a-f0-9]{6,40}-android[0-9]{2}-o[0-3sz]"))
                throw new IOException("Identificador de motor inválido.");
            return id.trim();
        }
    }

    public static boolean busy() { return ZaxRecompilador.trabajo.enMarcha(); }

    public static void start(Context context, File folder) throws IOException {
        if (busy()) throw new IOException(ZaxLang.english() ? "A build is already going on." : "Ya hay una recompilación en curso.");
        if (folder.getUsableSpace() < ZaxHerramientas.porInstalar(context) + (850L << 20))
            throw new IOException(ZaxLang.english() ? "There isn't room for the tools and the build's objects."
                                                    : "Falta espacio para las herramientas y los objetos de compilación.");
        expectedId(context);
        ZaxCarpetas.preparar(context);
        Intent intent = new Intent(context, ZaxRecompilador.class);
        intent.putExtra(ZaxRecompilador.JUEGO, new File(folder, "base.cci").getAbsolutePath());
        intent.putExtra(ZaxRecompilador.ACTUALIZACION, new File(folder, "actualizacion.cia").getAbsolutePath());
        intent.putExtra(ZaxRecompilador.DESTINO, folder.getAbsolutePath());
        if (ValHabarRuntime.codeMods(folder) != null)  // (the code mod kept with this installation: built in)
            intent.putExtra(ZaxRecompilador.MODS, new File(folder, "mods").getAbsolutePath());
        context.startForegroundService(intent);
    }

    /** The page's words for a state and a stage (archivo.js: estado and fase). */
    private static String pageState(String estado) {
        switch (estado) {
            case "en-marcha": return "running";
            case "tibio": return "warm";
            case "pausa-calor": return "paused-hot";
            case "pausa-bateria": return "paused-battery";
            case "listo": return "done";
            case "fallo": return "failed";
            case "cancelado": return "cancelled";
            default: return "idle";
        }
    }

    private static String pageStage(String etapa) {
        switch (etapa) {
            case "leer": return "extract";
            case "traducir": return "recompile";
            case "compilar": return "compile";
            case "instalar": return "install";
            default: return "tools";
        }
    }

    public static JSONObject snapshot(Context context, File folder) throws JSONException {
        ZaxRecompilador.Trabajo t = ZaxRecompilador.trabajo;
        boolean es = !ZaxLang.english();
        boolean same = folder.getAbsolutePath().equals(t.carpeta);
        String state = same ? pageState(t.estado) : "idle";
        JSONObject result = new JSONObject().put("tipo", "compilacion").put("estado", state);
        if (same && t.enMarcha()) {
            result.put("etapa", ZaxAvisosRecompilar.estado(t, es)).put("fase", pageStage(t.etapa));
            boolean measured = t.etapa.equals("compilar") || t.etapa.equals("traducir") || t.detalle.startsWith("bajar:");
            result.put("hechos", measured ? t.hechos : 0).put("total", measured ? t.total : 0);
        } else if (state.equals("failed")) {
            // (0.4.75, Zax: «texto en txt, no integrado», and 0.4.74's first proposal chosen) What to do, said once, and
            // the stage it stopped at, for the page's stages; what the tool said stays in the build's log (recompilar.txt),
            // which «Guardar registro» puts in Downloads as a .txt
            result.put("mensaje", ZaxAvisosRecompilar.fallo(t.claseFallo, es)).put("fase", pageStage(t.etapa));
        }
        return result;
    }
}
