// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import java.util.Locale;

/**
 * MH4U-Project Zax (Zax, 0.4.74: «quiero mi base apk»): lo que dice la recompilación en el teléfono, en español y en
 * inglés: sus etapas, cómo va y, si falla, qué puede hacer el jugador. Lo usan la notificación de ZaxRecompilador y la
 * pantalla del lanzador (ZaxBuild).
 */
final class ZaxAvisosRecompilar {
    private ZaxAvisosRecompilar() {}

    /** El nombre de cada etapa: los mismos de los pasos de la página («Herramientas», «Extracción»…). */
    static String etapa(String e, boolean es) {
        switch (e) {
            case "herramientas": return es ? "Herramientas" : "Tools";
            case "leer": return es ? "Extracción" : "Extraction";
            case "traducir": return es ? "Traducción" : "Translation";
            case "compilar": return es ? "Compilación" : "Compilation";
            case "instalar": return es ? "Instalación" : "Installation";
            default: return e;
        }
    }

    /** Una línea para la notificación y la pantalla: qué pasa ahora. */
    static String estado(ZaxRecompilador.Trabajo t, boolean es) {
        switch (t.estado) {
            case "pausa-calor": {
                boolean conBateria = !Float.isNaN(t.bateriaC);
                String grados = conBateria ? String.format(Locale.ROOT, "%.0f °C", t.bateriaC) : "";
                // (con la batería fresca es el procesador el que está al límite, lo dice el propio teléfono; sin lectura de
                // la batería, la comparación da falso y va el segundo aviso)
                if (t.bateriaC < ZaxRecompilador.BATERIA_FRESCA)
                    return es ? "En pausa: el procesador llegó a su límite de calor (la batería está a " + grados + "). Retoma solo en cuanto baje."
                              : "Paused: the processor reached its heat limit (the battery is at " + grados + "). It resumes by itself as soon as it drops.";
                return es ? "En pausa para que el teléfono se enfríe" + (conBateria ? " (batería a " + grados + ")" : "") + ". Retoma solo."
                          : "Paused so the phone can cool down" + (conBateria ? " (battery at " + grados + ")" : "") + ". It resumes by itself.";
            }
            case "tibio":
                return (es ? "Más lento por el calor · " : "Slower because of the heat · ") + ahora(t, es);
            case "pausa-bateria":
                return es ? "En pausa: la batería está baja. Con el cargador puesto, retoma." : "Paused: the battery is low. With the charger in, it resumes.";
            default:
                return ahora(t, es);
        }
    }

    private static String ahora(ZaxRecompilador.Trabajo t, boolean es) {
        String e = etapa(t.etapa, es);
        if (t.etapa.equals("herramientas")) {
            if (t.detalle.startsWith("bajar:"))
                return (es ? "Bajando " : "Getting ") + herramienta(t.detalle.substring(6)) + ": " + (t.hechos >> 20) + " de "
                        + (t.total >> 20) + " MB";
            if (t.detalle.startsWith("abrir:")) return (es ? "Abriendo " : "Unpacking ") + herramienta(t.detalle.substring(6));
            return e;
        }
        if (t.total > 0 && t.etapa.equals("traducir")) return e + ": " + t.hechos + " / " + t.total + (es ? " funciones" : " functions");
        if (t.total > 0 && t.etapa.equals("compilar")) return e + ": " + t.hechos + " / " + t.total + (es ? " archivos" : " files");
        return e;
    }

    private static String herramienta(String nombre) {
        for (ZaxHerramientas.Descarga d : ZaxHerramientas.DESCARGAS) if (d.nombre.equals(nombre)) return d.titulo();
        return nombre;
    }

    /** Un fallo, en palabras con las que el jugador puede hacer algo (lo que dijo la herramienta queda en el registro de
     *  la recompilación, que «Copiar registro» copia: 0.4.75; beta 0.1.0, sin archivo). */
    static String fallo(String clase, boolean es) {
        switch (clase) {
            case "espacio":
                return es ? "Falta espacio: mientras se crea el juego hace falta alrededor de 1 GB libre. Haz sitio y pulsa «Reintentar recompilación»: retoma donde iba."
                          : "Not enough space: building the game needs about 1 GB free. Make room and tap «Retry the recompilation»: it resumes where it was.";
            case "descarga":
                return es ? "Python o Zig no llegaron a bajarse. Comprueba que hay internet y pulsa «Reintentar recompilación»: la descarga retoma donde iba."
                          : "Python or Zig didn't finish downloading. Check there's internet and tap «Retry the recompilation»: the download resumes where it was.";
            case "herramientas":
                return es ? "Las herramientas de esta instalación no coinciden con la app. Instala la app de nuevo."
                          : "The tools of this installation don't match the app. Install the app again.";
            case "destino":
                return es ? "La app no puede escribir en la carpeta del juego. Elige otra, en el teléfono o en la tarjeta SD, a la que tenga acceso."
                          : "The app can't write to the game's folder. Choose another one, in the phone or on the SD card, it has access to.";
            case "leer":
                return es ? "Estos archivos no sirven para crear el juego. Hacen falta tu juego y su actualización 1.3.0 de América (o 1.1.0 de Europa), descifrados; y un mod de código, solo si es de esa misma versión."
                          : "These files can't build the game. It needs your game and its USA 1.3.0 update (or the European 1.1.0), decrypted; and a code mod only if it's for that same version.";
            case "memoria":
                return es ? "Se acabó la memoria del teléfono. Cierra otras apps y pulsa «Reintentar recompilación»: retoma donde iba. Si vuelve a pasar, crea el juego en una PC y añádelo con «Usar juego preparado»."
                          : "The phone's memory ran out. Close other apps and tap «Retry the recompilation»: it resumes where it was. If it happens again, build the game on a PC and add it with «Use the prepared game».";
            case "traducir": case "compilar":
                return es ? "La herramienta falló al crear el código. Pulsa «Reintentar recompilación»: retoma donde iba."
                          : "The tool failed while building the code. Tap «Retry the recompilation»: it resumes where it was.";
            case "instalar":
                return es ? "La librería quedó hecha, pero no pudo guardarse en la carpeta del juego: mira si hay espacio y si la app tiene acceso a ella."
                          : "The library was made but couldn't be saved in the game's folder: check there's space and that the app has access to it.";
            default:
                return es ? "La recompilación se paró a medias. Pulsa «Reintentar recompilación»: retoma donde iba."
                          : "The recompilation stopped halfway. Tap «Retry the recompilation»: it resumes where it was.";
        }
    }
}
