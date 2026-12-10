// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Locale;

/**
 * MH4U-Project Zax (Zax, 0.4.74: «quiero mi base apk»): de los archivos del jugador a la carpeta que abre el motor.
 *
 * El jugador da su juego descifrado (.3ds/.cci, o .cxi) y su actualización (.cia), y se leen tal como están: nada del
 * juego se copia entero. En la carpeta del juego quedan solo los archivos pequeños que el cargador del motor lee
 * (exheader.bin, code.bin ya descomprimido e icon.bin) y source.txt, con las rutas de los dos archivos, de donde el
 * motor lee la RomFS en su sitio (mh4n, services/fs: dump_source). info.txt dice qué se encontró.
 *
 * Los mensajes son para el jugador: dicen qué hacer, en su idioma (ZaxLang).
 */
final class ZaxCartucho {
    // Los títulos (los 32 bits bajos del id) que reconoce: MH4U de América y de Europa, y Monster Hunter 4G de Japón,
    // que se reconoce solo para decir por qué todavía no sirve
    static final long AMERICA = 0x00126300L, EUROPA = 0x00126100L, MH4G = 0x0011D700L;
    private static final long JUEGO = 0x00040000L, ACTUALIZACION = 0x0004000EL;  // (los 32 bits altos)
    private static final int EXHEADER = 0x800;

    /** Un problema con los archivos del jugador, con el mensaje que se le muestra. */
    static final class Problema extends IOException {
        Problema(String mensaje) { super(mensaje); }
    }

    /** Dónde está el NCCH del juego dentro de su archivo, y lo que se lee de su cabecera. */
    private static final class Ncch {
        long inicio, programa, exefs, tamExefs;
        int tamExheader, versionCia;
        boolean sinCifrar;
    }

    private ZaxCartucho() {}

    private static String dice(String es, String en) { return ZaxLang.english() ? en : es; }

    // ---- lectura

    private static long u32(byte[] b, int i) {
        return (b[i] & 0xFFL) | (b[i + 1] & 0xFFL) << 8 | (b[i + 2] & 0xFFL) << 16 | (b[i + 3] & 0xFFL) << 24;
    }
    private static long u64(byte[] b, int i) { return u32(b, i) | u32(b, i + 4) << 32; }
    private static long g32(byte[] b, int i) {  // (las cabeceras de un .cia son big endian)
        return (b[i] & 0xFFL) << 24 | (b[i + 1] & 0xFFL) << 16 | (b[i + 2] & 0xFFL) << 8 | (b[i + 3] & 0xFFL);
    }
    private static int g16(byte[] b, int i) { return (b[i] & 0xFF) << 8 | (b[i + 1] & 0xFF); }
    private static long g64(byte[] b, int i) { return g32(b, i) << 32 | g32(b, i + 4); }
    private static long redondeo64(long x) { return (x + 63) & ~63L; }
    private static boolean firma(byte[] b, int i, String cuatro) {
        return new String(b, i, 4, StandardCharsets.US_ASCII).equals(cuatro);
    }

    private static byte[] bloque(RandomAccessFile f, long donde, long cuanto) throws Problema {
        try {
            if (donde < 0 || cuanto < 0 || cuanto > Integer.MAX_VALUE || donde + cuanto > f.length())
                throw new Problema(dice("El archivo termina antes de tiempo: ¿una copia que quedó cortada?",
                                        "The file ends too soon: a copy that was cut short?"));
            byte[] b = new byte[(int) cuanto];
            f.seek(donde);
            f.readFully(b);
            return b;
        } catch (Problema p) {
            throw p;
        } catch (IOException e) {
            throw new Problema(dice("Android no dejó leer el archivo: ", "Android wouldn't let the file be read: ") + e.getMessage());
        }
    }

    private static Ncch ncch(RandomAccessFile f, long inicio) throws Problema {
        byte[] h = bloque(f, inicio, 0x200);
        if (!firma(h, 0x100, "NCCH")) throw new Problema(dice("Este archivo no tiene forma de juego de 3DS.", "This file isn't shaped like a 3DS game."));
        Ncch n = new Ncch();
        n.inicio = inicio;
        n.programa = u64(h, 0x118);
        n.tamExheader = (int) u32(h, 0x180);
        long unidad = 0x200L << (h[0x18E] & 0xFF);          // (los «media units» del NCCH)
        n.exefs = u32(h, 0x1A0) * unidad;
        n.tamExefs = u32(h, 0x1A4) * unidad;
        n.sinCifrar = (h[0x18F] & 0x04) != 0;               // (la bandera NoCrypto)
        return n;
    }

    /** El NCCH del juego: la partición 0 de un NCSD (.3ds/.cci), el contenido 0 de un .cia, o el archivo mismo (.cxi). */
    private static Ncch buscar(RandomAccessFile f) throws Problema {
        byte[] h = bloque(f, 0, 0x200);
        if (firma(h, 0x100, "NCSD")) {
            if (u32(h, 0x124) == 0) throw new Problema(dice("La primera partición, la del juego, no tiene nada.", "The first partition, the game's, holds nothing."));
            return ncch(f, u32(h, 0x120) * 0x200L);
        }
        if (firma(h, 0x100, "NCCH")) return ncch(f, 0);
        if (u32(h, 0) == 0x2020) return contenidoCero(f, h);
        throw new Problema(dice("La app lee juegos de 3DS en .3ds, .cci, .cxi o .cia, y este archivo no es ninguno de ellos.",
                                "The app reads 3DS games as .3ds, .cci, .cxi or .cia, and this file is none of them."));
    }

    /** Un .cia: su cabecera, sus certificados, su ticket y su TMD van alineados a 64; después, sus contenidos en orden. */
    private static Ncch contenidoCero(RandomAccessFile f, byte[] cabecera) throws Problema {
        long certificados = redondeo64(u32(cabecera, 0));
        long ticket = redondeo64(certificados + u32(cabecera, 0x08));
        long tmd = redondeo64(ticket + u32(cabecera, 0x0C));
        long tamTmd = u32(cabecera, 0x10);
        long contenidos = redondeo64(tmd + tamTmd);
        byte[] t = bloque(f, tmd, tamTmd);
        int largoFirma;
        switch ((int) g32(t, 0)) {  // (el tipo de firma decide dónde empieza el TMD de verdad)
            case 0x10000: case 0x10003: largoFirma = 0x200 + 0x3C; break;  // RSA-4096
            case 0x10001: case 0x10004: largoFirma = 0x100 + 0x3C; break;  // RSA-2048
            case 0x10002: case 0x10005: largoFirma = 0x3C + 0x40; break;   // ECDSA
            default: throw new Problema(dice("Este .cia no es de un tipo que la app conozca.", "This .cia is not of a kind the app knows."));
        }
        int datos = 4 + largoFirma;
        int version = g16(t, datos + 0x9C), cuantos = g16(t, datos + 0x9E);
        int registros = datos + 0xC4 + 64 * 0x24;  // (tras la cabecera del TMD, 64 registros de información)
        long donde = contenidos;
        for (int i = 0; i < cuantos; i++) {
            int r = registros + i * 0x30;
            if (r + 0x10 > t.length) break;
            int indice = g16(t, r + 4), tipo = g16(t, r + 6);
            long tam = g64(t, r + 8);
            if (indice == 0) {
                if ((tipo & 1) != 0)
                    throw new Problema(dice("Este .cia sigue cifrado. Hace falta tu copia ya descifrada.",
                                            "This .cia is still encrypted. It needs your own copy, already decrypted."));
                Ncch n = ncch(f, donde);
                n.versionCia = version;
                return n;
            }
            donde += tam;
        }
        throw new Problema(dice("En este .cia no está el contenido principal, el del juego.", "The main content, the game's, isn't in this .cia."));
    }

    /** Un archivo del ExeFS (".code", "icon"), o null si no está. */
    private static byte[] deExefs(RandomAccessFile f, Ncch n, String nombre) throws Problema {
        if (n.tamExefs < 0x200) throw new Problema(dice("Falta el ExeFS, donde va el código del juego.", "The ExeFS, where the game's code goes, is missing."));
        byte[] h = bloque(f, n.inicio + n.exefs, 0x200);
        for (int i = 0; i < 10; i++) {  // (10 entradas de 16 bytes: nombre de 8, posición, tamaño)
            int e = i * 16;
            int largo = 0;
            while (largo < 8 && h[e + largo] != 0) largo++;
            long donde = u32(h, e + 8), tam = u32(h, e + 12);
            if (tam == 0 || !new String(h, e, largo, StandardCharsets.US_ASCII).equals(nombre)) continue;
            if (0x200 + donde + tam > n.tamExefs) throw new Problema(dice("El ExeFS del juego está dañado.", "The game's ExeFS is damaged."));
            return bloque(f, n.inicio + n.exefs + 0x200 + donde, tam);
        }
        return null;
    }

    /**
     * El .code del ExeFS comprimido como lo comprime la 3DS: LZ77 hacia atrás. Al final van 8 bytes: el largo de la
     * parte comprimida (24 bits) con el de esa cola (8 bits), y cuánto crece el archivo. Se lee desde el final hacia el
     * principio: un byte de 8 marcas, y por cada marca un byte tal cual (0) o una copia de lo ya escrito (1: 2 bytes,
     * 4 bits de largo menos 3 y 12 de distancia menos 3).
     */
    static byte[] descomprimir(byte[] c) throws IOException {
        if (c.length < 8) throw new IOException("código demasiado corto");
        long cola = u32(c, c.length - 8);
        int comprimida = (int) (cola & 0xFFFFFF), largoCola = (int) (cola >>> 24);
        long crece = u32(c, c.length - 4);
        if (largoCola < 8 || largoCola > 11 || comprimida < largoCola || comprimida > c.length || c.length + crece > Integer.MAX_VALUE)
            throw new IOException("la cola del código comprimido no cuadra");
        byte[] s = Arrays.copyOf(c, (int) (c.length + crece));
        int piso = c.length - comprimida;  // (lo de antes se queda como está)
        int lee = c.length - largoCola, escribe = s.length;
        while (lee > piso) {
            int marcas = c[--lee] & 0xFF;
            for (int bit = 0x80; bit != 0; bit >>= 1) {
                if ((marcas & bit) == 0) {
                    if (lee <= piso || escribe <= piso) throw new IOException("el código comprimido se sale");
                    s[--escribe] = c[--lee];
                } else {
                    if (lee - 2 < piso) throw new IOException("una copia cortada");
                    lee -= 2;
                    int par = (c[lee + 1] & 0xFF) << 8 | (c[lee] & 0xFF);
                    int largo = (par >>> 12) + 3, distancia = (par & 0xFFF) + 3;
                    if (escribe - largo < piso || escribe + distancia > s.length) throw new IOException("una copia fuera de lugar");
                    for (int k = 0; k < largo; k++, escribe--) s[escribe - 1] = s[escribe - 1 + distancia];
                }
                if (lee <= piso) break;  // (la parte comprimida se acabó a mitad de las marcas)
            }
        }
        return s;
    }

    // ---- la carpeta del juego

    private static String titulo(long id) { return String.format(Locale.ROOT, "%016X", id); }

    /** La carpeta del juego desde el juego y su actualización; un Problema dice al jugador qué arreglar. */
    static void preparar(File juego, File actualizacion, File carpeta) throws IOException {
        try (RandomAccessFile fj = new RandomAccessFile(juego, "r"); RandomAccessFile fa = new RandomAccessFile(actualizacion, "r")) {
            Ncch j = buscar(fj), a = buscar(fa);
            long titJ = j.programa & 0xFFFFFFFFL, titA = a.programa & 0xFFFFFFFFL;
            if (!j.sinCifrar || !a.sinCifrar)
                throw new Problema(dice("El juego o su actualización siguen cifrados. Hacen falta tus copias ya descifradas.",
                                        "The game or its update is still encrypted. It needs your own copies, already decrypted."));
            if (titJ == MH4G || titA == MH4G)
                throw new Problema(dice("Esto es Monster Hunter 4G (Japón), que el port todavía no corre: su código no es el de MH4U "
                                        + "y las herramientas aún no saben dónde está cada cosa en él. Usa MH4U de América o de "
                                        + "Europa, con su actualización.",
                                        "This is Monster Hunter 4G (Japan), which the port doesn't run yet: its code is not MH4U's and "
                                        + "the tools don't know yet where everything is in it. Use MH4U of America or Europe, with "
                                        + "its update."));
            if (j.programa >>> 32 != JUEGO || (titJ != AMERICA && titJ != EUROPA))
                throw new Problema(dice("Este juego es otro: la app crea Monster Hunter 4 Ultimate.", "This is another game: the app builds Monster Hunter 4 Ultimate."));
            if (a.programa >>> 32 != ACTUALIZACION)
                throw new Problema(dice("En el lugar de la actualización hay otra cosa: va el .cia de la actualización 1.3.0.",
                                        "Something else is where the update goes: it takes the .cia of the 1.3.0 update."));
            if (titA != titJ)
                throw new Problema(dice("La actualización es de otra región: el juego y su actualización tienen que ser de la misma.",
                                        "The update is of another region: the game and its update have to be of the same one."));
            if (a.tamExheader == 0)
                throw new Problema(dice("La actualización viene sin su exheader (la cabecera que describe su código).",
                                        "The update comes without its exheader (the header that describes its code)."));
            byte[] exheader = bloque(fa, a.inicio + 0x200, EXHEADER);
            byte[] codigo = deExefs(fa, a, ".code");
            if (codigo == null) throw new Problema(dice("La actualización viene sin el código del juego.", "The update comes without the game's code."));
            if ((exheader[0x0D] & 1) != 0) {  // (la bandera del exheader: el .code va comprimido)
                try {
                    codigo = descomprimir(codigo);
                } catch (IOException e) {
                    throw new Problema(dice("El código de la actualización está dañado (" + e.getMessage() + ").",
                                            "The update's code is damaged (" + e.getMessage() + ")."));
                }
            }
            byte[] icono = deExefs(fa, a, "icon");
            if (!carpeta.isDirectory() && !carpeta.mkdirs())
                throw new Problema(dice("No se pudo crear la carpeta del juego.", "The game's folder could not be made."));
            poner(new File(carpeta, "exheader.bin"), exheader);
            poner(new File(carpeta, "code.bin"), codigo);
            File archivoIcono = new File(carpeta, "icon.bin");
            if (icono != null) poner(archivoIcono, icono);
            else archivoIcono.delete();
            // (una RomFS extraída tendría prioridad sobre source.txt: no debe quedar ninguna de antes)
            new File(carpeta, "romfs.bin").delete();
            new File(carpeta, "update_romfs.bin").delete();
            poner(new File(carpeta, "source.txt"), ("base=" + juego.getAbsolutePath() + "\nupdate=" + actualizacion.getAbsolutePath()
                    + "\n").getBytes(StandardCharsets.UTF_8));
            poner(new File(carpeta, "info.txt"), String.format(Locale.ROOT,
                    dice("MH4U-Project Zax: la carpeta del juego (ZaxCartucho)\n"
                    + "juego         : %s (%s), %s, %d bytes\n"
                    + "actualización : %s, versión %d.%d.%d (la que dice su .cia), %s, %d bytes\n"
                    + "código        : %d bytes%s, icono: %s\n",
                         "MH4U-Project Zax: the game's folder (ZaxCartucho)\n"   // (0.2.0-beta 140: the report in English too)
                    + "game          : %s (%s), %s, %d bytes\n"
                    + "update        : %s, version %d.%d.%d (the one its .cia says), %s, %d bytes\n"
                    + "code          : %d bytes%s, icon: %s\n"),
                    titulo(j.programa), titJ == AMERICA ? dice("América", "America") : dice("Europa", "Europe"), juego.getAbsolutePath(), juego.length(),
                    titulo(a.programa), a.versionCia >> 10, (a.versionCia >> 4) & 0x3F, a.versionCia & 0xF,
                    actualizacion.getAbsolutePath(), actualizacion.length(), codigo.length,
                    (exheader[0x0D] & 1) != 0 ? dice(" (descomprimido)", " (decompressed)") : "",
                    icono != null ? dice("de la actualización", "from the update") : dice("ninguno", "none"))
                    .getBytes(StandardCharsets.UTF_8));
        } catch (Problema p) {
            throw p;
        } catch (IOException e) {
            throw new Problema(dice("La lectura de tus archivos se cortó: ", "Reading your files broke off: ") + e.getMessage());
        }
    }

    /** Un archivo de la carpeta del juego, entero o nada (escrito al lado y renombrado). */
    private static void poner(File archivo, byte[] datos) throws IOException {
        File junto = new File(archivo.getParentFile(), archivo.getName() + ".parte");
        try (FileOutputStream salida = new FileOutputStream(junto)) {
            salida.write(datos);
            salida.getFD().sync();
        }
        if (!junto.renameTo(archivo) && !(archivo.delete() && junto.renameTo(archivo))) {
            junto.delete();
            throw new IOException(archivo.getName() + " no quedó escrito en la carpeta del juego");
        }
    }
}
