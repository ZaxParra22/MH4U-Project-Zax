// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.content.Context;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * MH4U-Project Zax (Zax, 0.4.74: «quiero mi base apk»): las carpetas de la app y sus archivos pequeños.
 *
 * La carpeta del motor es privada de la app (files/motor): allí escriben Java y el motor (libmain.so, Motor Zax) las
 * opciones (mh4u-app.ini), el registro (log.txt), la partida (user/) y launch.txt, que dice al motor qué juego abrir.
 * ZaxJuego se la da al motor en la variable ZAX_CARPETA antes de cargarlo (zax_main.cpp, Carpetas), así que no hace
 * falta ningún archivo que la señale.
 */
final class ZaxCarpetas {
    /** La variable del proceso del juego con la carpeta del motor (zax_main.cpp la lee al empezar). */
    static final String VARIABLE = "ZAX_CARPETA";
    private static final String NOMBRE = "motor";
    private static final String ETIQUETA = "MH4U-Zax";

    private ZaxCarpetas() {}

    /** La carpeta del motor, creada si no estaba. */
    static File motor(Context c) {
        File carpeta = new File(c.getFilesDir(), NOMBRE);
        if (!carpeta.isDirectory() && !carpeta.mkdirs() && !carpeta.isDirectory())
            throw new IllegalStateException(ZaxLang.english() ? "The engine's private folder could not be made."
                                                              : "No se pudo crear la carpeta privada del motor.");
        return carpeta;
    }

    /** La carpeta de la app en el almacenamiento compartido (donde versiones viejas dejaban registros); puede ser null. */
    static File externa(Context c) { return c.getExternalFilesDir(null); }

    /** Antes de abrir el juego o de recompilar: la carpeta del motor lista. (El marcador home.txt de versiones anteriores
     *  ya no se usa: el motor recibe la carpeta en ZAX_CARPETA.) */
    static synchronized void preparar(Context c) {
        motor(c);
        File marcadorViejo = new File(c.getFilesDir(), "home.txt");
        if (marcadorViejo.isFile() && !marcadorViejo.delete()) Log.w(ETIQUETA, "no se pudo quitar " + marcadorViejo);
    }

    /** Una copia byte a byte, llevada al disco antes de volver; la copia corta es un error. */
    static void copiar(File de, File a) throws IOException {
        long copiados = 0;
        try (FileInputStream entrada = new FileInputStream(de); FileOutputStream salida = new FileOutputStream(a)) {
            byte[] trozo = new byte[256 << 10];
            for (int n; (n = entrada.read(trozo)) >= 0; ) {
                salida.write(trozo, 0, n);
                copiados += n;
            }
            salida.getFD().sync();
        }
        if (copiados != de.length() || a.length() != copiados)
            throw new IOException("copia incompleta de " + de.getName() + " (" + copiados + " de " + de.length() + " bytes)");
    }

    /**
     * Un archivo de texto pequeño de la app, entero o nada: se escribe al lado y se pone en su lugar con un renombre.
     * Si la carpeta no admite el archivo nuevo, se escribe encima del viejo como último recurso.
     */
    static void escribir(File archivo, String texto) throws IOException {
        byte[] datos = texto.getBytes(StandardCharsets.UTF_8);
        File junto = new File(archivo.getParentFile(), "." + archivo.getName() + ".nuevo");
        IOException fallo;
        try {
            try (FileOutputStream salida = new FileOutputStream(junto)) {
                salida.write(datos);
                salida.getFD().sync();
            }
            if (junto.renameTo(archivo) || (archivo.delete() && junto.renameTo(archivo))) return;
            fallo = new IOException("no se pudo poner " + archivo.getName() + " en su lugar");
        } catch (IOException e) {
            fallo = e;
        }
        junto.delete();
        try (FileOutputStream salida = new FileOutputStream(archivo)) {
            salida.write(datos);
            salida.getFD().sync();
        } catch (IOException tampoco) {
            throw fallo;
        }
    }

    /** escribir(), sin excepción: false si no se pudo (queda en el registro). */
    static boolean escribirTexto(File archivo, String texto) {
        try {
            escribir(archivo, texto);
            return true;
        } catch (IOException e) {
            Log.e(ETIQUETA, "al escribir " + archivo + ": " + e);
            return false;
        }
    }

    /** Un archivo de texto pequeño (hasta 64 KB), sin espacios a los lados: "" si no se puede leer. */
    static String leer(File archivo) {
        try (InputStream entrada = new FileInputStream(archivo)) {
            ByteArrayOutputStream leido = new ByteArrayOutputStream();
            byte[] trozo = new byte[8192];
            for (int n; leido.size() < (64 << 10) && (n = entrada.read(trozo)) >= 0; ) leido.write(trozo, 0, n);
            return new String(leido.toByteArray(), StandardCharsets.UTF_8).trim();
        } catch (IOException e) {
            return "";
        }
    }
}
