// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.util.Log;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Enumeration;
import java.util.Locale;
import java.util.zip.GZIPInputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;

/**
 * MH4U-Project Zax (Zax, 0.4.74: «quiero mi base apk»): las herramientas con que el teléfono crea el código del juego
 * (ZaxRecompilador). Ninguna va en el APK, que se queda pequeño, y ninguna es del juego:
 *  - python/: el CPython para Android de python.org (licencia PSF): su librería y su biblioteca estándar, sin pruebas.
 *  - zig/: Zig 0.13.0 para ARM de 64 bits (MIT; su clang y su lld son de LLVM, Apache 2.0 con la excepción de LLVM), el
 *    paquete ziglang de PyPI, el mismo que bajan las herramientas en una PC con Linux. Solo su programa y lo que usa
 *    `zig cc` para la librería del juego (sin librerías de C: se compila con -nostdlib).
 *  - guiones/: el recompilador (las herramientas tools/ y config/ de mh4n, de CompaLarios18 y khorne-hub, con su
 *    licencia) y el guion nuestro que lo dirige (zax/zax_recompilar.py), de assets/recompilar/herramientas.zip.
 * Cada descarga se comprueba con su SHA-256 antes de abrirla, sigue desde donde se cortó (un rango de HTTP) y se abre en
 * una carpeta al lado que se renombra cuando está entera: un corte nunca deja media herramienta.
 */
final class ZaxHerramientas {
    private static final String ETIQUETA = "MH4U-Zax";

    /** Algo que se descarga: de dónde, su SHA-256 y su tamaño, y lo que ocupa abierto. */
    static final class Descarga {
        final String nombre, version, url, sha256;
        final long bytes, abierta;
        Descarga(String nombre, String version, String url, String sha256, long bytes, long abierta) {
            this.nombre = nombre; this.version = version; this.url = url; this.sha256 = sha256; this.bytes = bytes; this.abierta = abierta;
        }
        String marca() { return nombre + " " + version + " " + sha256; }
        String titulo() { return (nombre.equals("python") ? "Python " : "Zig ") + version; }
    }

    static final Descarga PYTHON = new Descarga("python", "3.14.9",
            "https://www.python.org/ftp/python/3.14.9/python-3.14.9-aarch64-linux-android.tar.gz",
            "e2601ffefb36bd34f49e8743d7ba3dad793bb4478fe879d45773311868b85cc5", 22_971_453L, 30L << 20);
    static final Descarga ZIG = new Descarga("zig", "0.13.0",
            "https://files.pythonhosted.org/packages/b8/d9/d5e808cbfa20d6b566c27f3445fea30b5ec86d7b45dad237fdc7a8754f53/"
            + "ziglang-0.13.0-py3-none-manylinux_2_17_aarch64.manylinux2014_aarch64.musllinux_1_1_aarch64.whl",
            "5714a4d46f9246ba6180a0930e23df2bc8bc26e62b5fe0dc798b4afca1903308", 77_819_666L, 170L << 20);
    static final Descarga[] DESCARGAS = {PYTHON, ZIG};

    /** El zip del recompilador dentro del APK, y el guion nuestro dentro de él. */
    static final String RECOMPILADOR = "recompilar/herramientas.zip";
    static final String GUION = "zax/zax_recompilar.py";

    /** (beta 0.1.0) Si este APK trae el recompilador para el teléfono (la beta no: el código del juego se hace en la PC). */
    static boolean disponible(Context c) {
        try (InputStream hay = c.getAssets().open(RECOMPILADOR)) { return hay != null; }
        catch (IOException ninguno) { return false; }
    }

    /** Cómo va un paso largo, y si hay que pararlo. */
    interface Avance {
        void paso(String que, long hechos, long total);
        boolean cancelado();
        void anota(String linea);
    }

    static final class Cancelado extends IOException {
        Cancelado() { super("cancelado"); }
    }

    private ZaxHerramientas() {}

    // ---- dónde está cada cosa

    static File raiz(Context c) { return new File(c.getFilesDir(), "recompilar"); }
    static File guiones(Context c) { return new File(raiz(c), "guiones"); }
    static File python(Context c) { return new File(raiz(c), PYTHON.nombre); }
    static File zig(Context c) { return new File(new File(raiz(c), ZIG.nombre), "zig"); }
    static File zigLib(Context c) { return new File(new File(raiz(c), ZIG.nombre), "lib"); }
    private static File carpeta(Context c, Descarga d) { return new File(raiz(c), d.nombre); }
    private static File marca(File carpeta) { return new File(carpeta, ".zax-instalado"); }
    private static File parte(Context c, Descarga d) { return new File(new File(raiz(c), "descargas"), d.nombre + ".parte"); }

    static boolean instalada(Context c, Descarga d) { return d.marca().equals(texto(marca(carpeta(c, d)))); }

    /** Los bytes que faltan por bajar (0 con todo en su sitio). */
    static long porDescargar(Context c) {
        mudar(c);
        long n = 0;
        for (Descarga d : DESCARGAS) if (!instalada(c, d)) n += d.bytes - Math.min(d.bytes, parte(c, d).length());
        return n;
    }

    /** El espacio que las herramientas necesitan todavía (lo que se baja y lo que ocupa abierto). */
    static long porInstalar(Context c) {
        mudar(c);  // (las de versiones anteriores cuentan como ya puestas)
        long n = 0;
        for (Descarga d : DESCARGAS) if (!instalada(c, d)) n += d.bytes + d.abierta;
        return n;
    }

    /**
     * Las herramientas de versiones anteriores de la app (files/builder): Python y Zig se quedan, ya bajados y
     * comprobados (con su marca de antes), y lo demás se borra: los guiones se abren de nuevo, y una compilación a medias
     * no sirve con el compilador de ahora (el recompilador nombra sus objetos con el del compilador).
     */
    private static synchronized void mudar(Context c) {
        File vieja = new File(c.getFilesDir(), "builder"), nueva = raiz(c);
        if (!vieja.isDirectory() || nueva.exists()) return;
        if (!vieja.renameTo(nueva)) {
            Log.w(ETIQUETA, "recompilar: no se pudo mudar " + vieja);
            return;
        }
        for (Descarga d : DESCARGAS) {
            File antes = new File(carpeta(c, d), ".installed");
            if (d.marca().equals(texto(antes))) {
                escribir(marca(carpeta(c, d)), d.marca());
                antes.delete();
            }
        }
        for (String n : new String[]{"scripts", "work", "downloads", "tmp", "scripts.new"}) aparte(new File(nueva, n));
        for (String n : new String[]{"state.txt", "last_failure.txt"}) new File(nueva, n).delete();
        Log.i(ETIQUETA, "recompilar: las herramientas de antes, mudadas a " + nueva);
    }

    /** Todo lo que corre la recompilación, bajado y abierto donde falte. */
    static void preparar(Context c, Avance a) throws IOException {
        mudar(c);
        File raiz = raiz(c);
        if (!raiz.isDirectory() && !raiz.mkdirs()) throw new IOException("no se pudo crear " + raiz);
        abrirGuiones(c);
        for (Descarga d : DESCARGAS) {
            if (instalada(c, d)) continue;
            long desde = System.currentTimeMillis(), habia = parte(c, d).length();
            File archivo = bajar(c, d, a);
            long bajado = System.currentTimeMillis();
            a.anota(d.titulo() + ": " + ((d.bytes - habia) >> 20) + " MB en " + (bajado - desde) / 1000 + " s"
                    + (habia > 0 ? " (" + (habia >> 20) + " MB ya estaban)" : "") + ", SHA-256 comprobado");
            File destino = carpeta(c, d), nueva = new File(raiz, d.nombre + ".nueva");
            borrar(nueva);
            if (!nueva.mkdirs()) throw new IOException("no se pudo crear " + nueva);
            a.paso("abrir:" + d.nombre, 0, 1);
            if (d == PYTHON) abrirPython(archivo, nueva, a);
            else abrirZig(archivo, nueva, a);
            escribirConError(marca(nueva), d.marca());
            borrar(destino);
            if (!nueva.renameTo(destino)) throw new IOException("no se pudo poner " + nueva + " en " + destino);
            archivo.delete();
            a.paso("abrir:" + d.nombre, 1, 1);
            a.anota(d.titulo() + ": abierto en " + (System.currentTimeMillis() - bajado) / 1000 + " s, " + (tamano(destino) >> 20) + " MB");
        }
    }

    /** El recompilador de este APK, abierto otra vez tras cada instalación o actualización de la app. */
    private static void abrirGuiones(Context c) throws IOException {
        File destino = guiones(c);
        String sello;
        try {
            PackageInfo p = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            sello = p.lastUpdateTime + " " + p.versionName;
        } catch (Exception e) {
            sello = "?";
        }
        if (sello.equals(texto(marca(destino))) && new File(destino, GUION).isFile()) return;
        // (beta 0.1.0, Motor Zax 0.2.0) an APK without the recompiler: the library is made on the PC for now
        try (InputStream hay = c.getAssets().open(RECOMPILADOR)) {
            if (hay == null) throw new IOException();
        } catch (IOException ninguno) {
            throw new IOException("En esta versión la biblioteca del juego se prepara en la PC, con el recompilador del port de PC: la "
                    + "recompilación en el teléfono vuelve en la siguiente prueba.");
        }
        File nueva = new File(raiz(c), "guiones.nueva");
        borrar(nueva);
        byte[] trozo = new byte[1 << 16];
        try (ZipInputStream zip = new ZipInputStream(new BufferedInputStream(c.getAssets().open(RECOMPILADOR)))) {
            for (ZipEntry e; (e = zip.getNextEntry()) != null; ) {
                File sale = dentro(nueva, e.getName());
                if (e.isDirectory()) {
                    sale.mkdirs();
                    continue;
                }
                sale.getParentFile().mkdirs();
                try (OutputStream o = new FileOutputStream(sale)) {
                    for (int n; (n = zip.read(trozo)) > 0; ) o.write(trozo, 0, n);
                }
            }
        }
        if (!new File(nueva, GUION).isFile()) throw new IOException("el APK no trae " + GUION);
        escribirConError(marca(nueva), sello);
        borrar(destino);
        if (!nueva.renameTo(destino)) throw new IOException("no se pudo poner " + nueva + " en " + destino);
    }

    /** El archivo de la herramienta, entero y comprobado; sigue desde donde quedó la vez anterior (un rango de HTTP). */
    private static File bajar(Context c, Descarga d, Avance a) throws IOException {
        File parte = parte(c, d);
        parte.getParentFile().mkdirs();
        if (parte.length() > d.bytes) parte.delete();
        for (int vez = 1; ; vez++) {
            long tengo = parte.length();
            if (tengo < d.bytes) tengo = traer(d, parte, tengo, a);
            a.paso("bajar:" + d.nombre, Math.min(tengo, d.bytes), d.bytes);
            if (parte.length() == d.bytes && d.sha256.equals(sha256(parte))) return parte;
            parte.delete();  // (otro archivo, o uno dañado: una vez más desde el principio, y si no, es un error)
            if (vez >= 2) throw new IOException(d.titulo() + ": lo bajado no coincide con su SHA-256 (" + d.url + ")");
        }
    }

    private static long traer(Descarga d, File parte, long tengo, Avance a) throws IOException {
        HttpURLConnection http = (HttpURLConnection) new URL(d.url).openConnection();
        try {
            http.setConnectTimeout(20_000);
            http.setReadTimeout(30_000);
            http.setRequestProperty("User-Agent", "MH4U-Project-Zax");
            if (tengo > 0) http.setRequestProperty("Range", "bytes=" + tengo + "-");
            int codigo = http.getResponseCode();
            boolean sigue = codigo == HttpURLConnection.HTTP_PARTIAL;
            if (codigo != HttpURLConnection.HTTP_OK && !sigue) throw new IOException(d.url + ": HTTP " + codigo);
            if (!sigue) tengo = 0;  // (el servidor manda el archivo entero)
            try (InputStream entrada = http.getInputStream(); OutputStream salida = new FileOutputStream(parte, sigue)) {
                byte[] trozo = new byte[1 << 16];
                long dicho = 0;
                for (int n; (n = entrada.read(trozo)) > 0 && tengo <= d.bytes; ) {
                    if (a.cancelado()) throw new Cancelado();
                    salida.write(trozo, 0, n);
                    tengo += n;
                    if (tengo - dicho >= (256 << 10)) {
                        a.paso("bajar:" + d.nombre, Math.min(tengo, d.bytes), d.bytes);
                        dicho = tengo;
                    }
                }
            }
            return tengo;
        } finally {
            http.disconnect();
        }
    }

    // ---- abrir lo bajado

    /** Del .tar.gz de python.org (./prefix/...): la librería de Python y su biblioteca estándar, sin sus pruebas ni los
     *  módulos que piden OpenSSL o SQLite (Python usa entonces los suyos: los hashes de hashlib, por ejemplo). */
    private static void abrirPython(File archivo, File destino, Avance a) throws IOException {
        String[] sinCarpetas = {"test/", "idlelib/", "tkinter/", "turtledemo/", "ensurepip/", "pydoc_data/", "__phello__/", "config-3."};
        String[] sinModulos = {"_test", "xx", "_ssl.", "_hashlib.", "_sqlite3.", "_ctypes_test."};
        byte[] cabecera = new byte[512], trozo = new byte[1 << 16];
        try (InputStream tar = new GZIPInputStream(new BufferedInputStream(new FileInputStream(archivo), 1 << 16))) {
            String nombreLargo = null;
            while (lleno(tar, cabecera) && cabecera[0] != 0) {
                long tam = octal(cabecera, 124, 12), relleno = (512 - tam % 512) % 512;
                char tipo = (char) cabecera[156];
                String nombre = nombreLargo != null ? nombreLargo : nombreTar(cabecera);
                nombreLargo = null;
                if (tipo == 'L' || tipo == 'x') {  // (un nombre largo de GNU, o una cabecera pax con su «path=»)
                    if (tam > (1 << 20)) throw new IOException("python: una cabecera demasiado grande");
                    byte[] datos = new byte[(int) tam];
                    if (!lleno(tar, datos)) throw new IOException("python: el archivo está cortado");
                    saltar(tar, relleno);
                    String t = new String(datos, StandardCharsets.UTF_8);
                    if (tipo == 'L') nombreLargo = t.replace("\0", "");
                    else for (String linea : t.split("\n")) {
                        int i = linea.indexOf(" path=");
                        if (i > 0) nombreLargo = linea.substring(i + 6);
                    }
                    continue;
                }
                if (a.cancelado()) throw new Cancelado();
                String queda = rutaPython(nombre, sinCarpetas, sinModulos);
                if (queda == null || (tipo != '0' && tipo != '\0')) {
                    saltar(tar, tam + relleno);
                    continue;
                }
                File sale = dentro(destino, queda);
                sale.getParentFile().mkdirs();
                try (OutputStream o = new FileOutputStream(sale)) {
                    for (long falta = tam; falta > 0; ) {
                        int n = tar.read(trozo, 0, (int) Math.min(trozo.length, falta));
                        if (n < 0) throw new IOException("python: el archivo está cortado");
                        o.write(trozo, 0, n);
                        falta -= n;
                    }
                }
                saltar(tar, relleno);
            }
        }
        File[] libs = new File(destino, "lib").listFiles();
        boolean estandar = false;
        if (libs != null) for (File f : libs) estandar |= f.getName().startsWith("python3.") && new File(f, "os.py").isFile();
        if (!estandar) throw new IOException("python: el archivo no trae la biblioteca estándar");
    }

    /** Dónde va un archivo del .tar de Python (relativo a python/), o null si no hace falta. */
    static String rutaPython(String nombre, String[] sinCarpetas, String[] sinModulos) {
        if (nombre.startsWith("./")) nombre = nombre.substring(2);
        if (!nombre.startsWith("prefix/lib/")) return null;
        String enLib = nombre.substring("prefix/lib/".length());
        if (enLib.matches("libpython3\\.\\d+\\.so")) return "lib/" + enLib;
        if (!enLib.startsWith("python3.") || enLib.indexOf('/') < 0) return null;
        String enEstandar = enLib.substring(enLib.indexOf('/') + 1);
        for (String c : sinCarpetas) if (enEstandar.startsWith(c) || enEstandar.contains("/" + c)) return null;
        if (enEstandar.startsWith("lib-dynload/"))
            for (String m : sinModulos) if (enEstandar.startsWith("lib-dynload/" + m)) return null;
        return "lib/" + enLib;
    }

    /** Del paquete de ziglang: ziglang/zig, su licencia, y lo que lee `zig cc -nostdlib` de ziglang/lib. */
    private static void abrirZig(File archivo, File destino, Avance a) throws IOException {
        String[] quedan = {"ziglang/zig", "ziglang/LICENSE", "ziglang/lib/c.zig", "ziglang/lib/zig.h", "ziglang/lib/compiler_rt.zig",
                           "ziglang/lib/compiler_rt/", "ziglang/lib/compiler/", "ziglang/lib/include/", "ziglang/lib/std/"};
        byte[] trozo = new byte[1 << 16];
        try (ZipFile zip = new ZipFile(archivo)) {
            int hechos = 0;
            for (Enumeration<? extends ZipEntry> en = zip.entries(); en.hasMoreElements(); ) {
                ZipEntry e = en.nextElement();
                String nombre = e.getName();
                boolean sirve = false;
                for (String q : quedan) sirve |= q.endsWith("/") ? nombre.startsWith(q) : nombre.equals(q);
                if (!sirve || e.isDirectory()) continue;
                if (a.cancelado()) throw new Cancelado();
                File sale = dentro(destino, nombre.substring("ziglang/".length()));
                sale.getParentFile().mkdirs();
                try (InputStream entrada = zip.getInputStream(e); OutputStream o = new FileOutputStream(sale)) {
                    for (int n; (n = entrada.read(trozo)) > 0; ) o.write(trozo, 0, n);
                }
                if (++hechos % 200 == 0) a.paso("abrir:zig", hechos, zip.size());
            }
        }
        if (!new File(destino, "zig").isFile()) throw new IOException("zig: el paquete no trae ziglang/zig");
    }

    // ---- el .tar, a mano (Android no trae un lector)

    private static String nombreTar(byte[] h) {
        String nombre = cadena(h, 0, 100), prefijo = cadena(h, 345, 155);
        boolean ustar = new String(h, 257, 5, StandardCharsets.US_ASCII).equals("ustar");
        return ustar && !prefijo.isEmpty() ? prefijo + "/" + nombre : nombre;
    }

    private static String cadena(byte[] b, int desde, int largo) {
        int fin = desde;
        while (fin < desde + largo && b[fin] != 0) fin++;
        return new String(b, desde, fin - desde, StandardCharsets.UTF_8);
    }

    /** Un número de la cabecera: en octal, o en base 256 si su primer byte tiene el bit alto (tamaños enormes). */
    static long octal(byte[] b, int desde, int largo) {
        long v = 0;
        if ((b[desde] & 0x80) != 0) {
            for (int i = desde + 1; i < desde + largo; i++) v = v << 8 | (b[i] & 0xFF);
            return v;
        }
        for (int i = desde; i < desde + largo && b[i] != 0; i++) if (b[i] >= '0' && b[i] <= '7') v = v * 8 + (b[i] - '0');
        return v;
    }

    /** true si llenó el arreglo; false si el archivo ya había terminado; un error si terminó a medias. */
    private static boolean lleno(InputStream entrada, byte[] b) throws IOException {
        int hay = 0;
        while (hay < b.length) {
            int n = entrada.read(b, hay, b.length - hay);
            if (n < 0) {
                if (hay == 0) return false;
                throw new IOException("el archivo está cortado");
            }
            hay += n;
        }
        return true;
    }

    private static void saltar(InputStream entrada, long n) throws IOException {
        while (n > 0) {
            long k = entrada.skip(n);
            if (k <= 0) {
                if (entrada.read() < 0) throw new IOException("el archivo está cortado");
                k = 1;
            }
            n -= k;
        }
    }

    // ---- archivos

    /** carpeta/nombre, sin dejar que el nombre se salga de la carpeta. */
    private static File dentro(File carpeta, String nombre) throws IOException {
        File f = new File(carpeta, nombre);
        if (!f.getCanonicalPath().startsWith(carpeta.getCanonicalPath() + File.separator))
            throw new IOException("una ruta que se sale de la carpeta: " + nombre);
        return f;
    }

    static String sha256(File f) throws IOException {
        try (InputStream entrada = new FileInputStream(f)) {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] trozo = new byte[1 << 16];
            for (int n; (n = entrada.read(trozo)) > 0; ) md.update(trozo, 0, n);
            StringBuilder s = new StringBuilder(64);
            for (byte b : md.digest()) s.append(String.format(Locale.ROOT, "%02x", b));
            return s.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
    }

    /** Un archivo de texto pequeño, sin espacios a los lados: "" si no está. */
    static String texto(File f) {
        try {
            return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8).trim();
        } catch (Exception e) {
            return "";
        }
    }

    static void escribirConError(File f, String s) throws IOException {
        File carpeta = f.getParentFile();
        if (carpeta != null) carpeta.mkdirs();
        Files.write(f.toPath(), s.getBytes(StandardCharsets.UTF_8));  // (lo crea o lo deja solo con esto)
    }

    static boolean escribir(File f, String s) {
        try {
            escribirConError(f, s);
            return true;
        } catch (IOException e) {
            Log.w(ETIQUETA, "recompilar: " + f + ": " + e);
            return false;
        }
    }

    static long tamano(File f) {
        File[] hijos = Files.isSymbolicLink(f.toPath()) ? null : f.listFiles();
        if (hijos == null) return f.length();
        long n = 0;
        for (File h : hijos) n += tamano(h);
        return n;
    }

    /** Una carpeta y todo lo suyo (los enlaces se quitan, no se siguen). */
    static void borrar(File f) {
        File[] hijos = Files.isSymbolicLink(f.toPath()) ? null : f.listFiles();
        if (hijos != null) for (File h : hijos) borrar(h);
        f.delete();
    }

    /** Lo que empieza por esto, en una carpeta, es lo que quedó por borrar (aparte). */
    static final String BASURA = "basura-";

    /** Una carpeta renombrada al lado (basura-...) y luego borrada: nadie ve nunca media carpeta. */
    static void aparte(File f) {
        if (!f.exists()) return;
        File al = new File(f.getParentFile(), BASURA + f.getName() + "-" + System.nanoTime());
        borrar(f.renameTo(al) ? al : f);
    }

    /** Lo que un borrado anterior dejó apartado (la app se cerró mientras borraba): borrado ahora. */
    static void barrer(Context c) {
        for (File carpeta : new File[]{c.getFilesDir(), raiz(c)}) {
            File[] hijos = carpeta.listFiles();
            if (hijos != null) for (File h : hijos) if (h.getName().startsWith(BASURA)) borrar(h);
        }
    }
}
