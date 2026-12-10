// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.content.Context;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;

/**
 * (0.4.75, Zax: «no se permite jugar con los archivos preparados, aparece falla de motor») Why the engine stopped, in a
 * line the player can act on. The runtime writes its «[Error] …» lines into the session's log (log.txt, in the engine's
 * folder, mh4n/native/src/common/log.cpp); the end of that log is read here when the game screen comes back with an
 * error. The log itself is not shown in the page (Zax: «texto en txt, no integrado»): «Guardar registro» puts it in
 * Downloads as a .txt (ZaxLogExport).
 */
final class ZaxFalloMotor {
    private ZaxFalloMotor() {}

    static final String GENERAL = "El motor se detuvo con un error.";
    private static final int TAIL = 64 << 10;  // (a stop at the start writes near the end; a long session, far above)

    /** The cases the runtime and the engine name (their English words), and what to do about each one. */
    private static final String[][] CASOS = {
        {"is not the code", "La biblioteca no se hizo con este juego y esta actualización, y el motor no puede correrla. "
            + "Usa los archivos con los que se hizo, o crea la biblioteca de tu juego con «Recompilar»."},
        {"come from different builds", "La biblioteca y su .id son de compilaciones distintas. Añade juntos el .so y "
            + "el .id que salieron de la misma, hechos con esta versión."},
        {"another build of the code mod", "La biblioteca se hizo con otro mod de código, o sin él. Añádela con el ZIP del "
            + "mod con el que se hizo, o crea la de tu juego con «Recompilar»."},
        {"with this version's tools", "La biblioteca se hizo con las herramientas de otra versión. Créala de nuevo con "
            + "esta: «Recompilar» en el teléfono o el kit de la PC."},
        {"dlopen failed", "El teléfono no pudo abrir la biblioteca del juego. Vuelve a añadirla con «Usar juego "
            + "preparado»."},
        {"The game isn't prepared in", "El juego no quedó preparado. Vuelve a añadirlo con «Usar juego preparado»."},
        {"No game folder at", "El juego no quedó preparado. Vuelve a añadirlo con «Usar juego preparado»."},
        {"The game's code library isn't in", "No está la biblioteca del juego. Vuelve a añadirla con «Usar juego "
            + "preparado»."},
        {"No code library at", "No está la biblioteca del juego. Vuelve a añadirla con «Usar juego preparado»."},
    };

    /** The line for the page, from the engine's last session. */
    static String porQue(Context c) {
        return porQue(cola(new File(ZaxCarpetas.motor(c), "log.txt")));
    }

    /** From a log's text: the first error line of a known case wins (the later ones are often its consequences). */
    static String porQue(String log) {
        for (String linea : log.split("\n")) {
            if (!linea.startsWith("[Error]")) continue;
            for (String[] caso : CASOS) if (linea.contains(caso[0])) return caso[1];
        }
        return GENERAL;
    }

    /** The end of a file, as text; "" when it can't be read. */
    static String cola(File f) {
        try (RandomAccessFile in = new RandomAccessFile(f, "r")) {
            long size = in.length(), from = Math.max(0, size - TAIL);
            byte[] b = new byte[(int) (size - from)];
            in.seek(from);
            in.readFully(b);
            return new String(b, StandardCharsets.UTF_8);
        } catch (IOException | RuntimeException absent) {
            return "";
        }
    }
}
