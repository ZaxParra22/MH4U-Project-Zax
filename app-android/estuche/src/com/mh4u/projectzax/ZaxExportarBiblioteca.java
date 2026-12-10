// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** (beta 0.1.0, APK 102, Zax: «por qué no se genera los archivos… code native esos 2… dentro de la carpeta donde se
 *  selecciona los juegos… y por qué no aparecen añadidos al volver a entrar al launcher») What «Recompilar» makes, the game's
 *  code (libmh4u_code_projectzax.so) and its .id, goes beside the game the player chose, in that same folder: the launcher finds
 *  the four files there the next time and adds them by itself. Nothing of the player's is lost or written over: a pair that
 *  is already there and is different (an older build, or one made on the PC) goes into «anteriores/<its id>» in that same
 *  folder, and a pair that is the same is left as it is. */
final class ZaxExportarBiblioteca {
    static final String SO = "libmh4u_code_projectzax.so", ID = "libmh4u_code_projectzax.id";
    static final String ANTERIORES = "anteriores";
    private ZaxExportarBiblioteca() {}

    /** How it went: the folder's name, and whether the pair was written now and an older one moved aside. */
    static final class Resultado {
        String carpeta = "";
        boolean escrito, apartado;
    }

    /** Where a file of the launcher's list lives, kept between sessions: "file:<the folder's path>" or
     *  "tree:<the tree's uri>\n<the folder's document uri>". Empty when it can't be said. */
    static String destinoDe(ZaxFileLocations.Entry archivo, ZaxFileLocations.Entry carpeta) {
        if (archivo == null) return "";
        if ("file".equals(archivo.uri.getScheme())) {
            File padre = new File(archivo.uri.getPath()).getParentFile();
            return padre == null ? "" : "file:" + padre.getAbsolutePath();
        }
        if (carpeta == null || carpeta.tree == null || !carpeta.directory) return "";
        return "tree:" + carpeta.tree + "\n" + carpeta.uri;
    }

    /** The same, for a folder of the list. */
    static String destinoDeCarpeta(ZaxFileLocations.Entry carpeta) {
        if (carpeta == null || !carpeta.directory) return "";
        if ("file".equals(carpeta.uri.getScheme())) return "file:" + new File(carpeta.uri.getPath()).getAbsolutePath();
        return carpeta.tree == null ? "" : "tree:" + carpeta.tree + "\n" + carpeta.uri;
    }

    /** The pair of the installation `instalacion` written into `destino` (destinoDe). `reemplazar`: a different pair
     *  that is there already is moved aside (after a new «Recompilar»); without it, a folder that has its own pair keeps it
     *  and nothing is written. */
    static Resultado exportar(Context c, File instalacion, String destino, boolean reemplazar) throws IOException {
        File so = new File(instalacion, SO), id = new File(instalacion, ID);
        if (!so.isFile() || !id.isFile()) throw new IOException("La recompilación no dejó la biblioteca y su .id.");
        if (destino.startsWith("file:")) return aCarpeta(new File(destino.substring(5)), so, id, reemplazar);
        if (destino.startsWith("tree:")) {
            int corte = destino.indexOf('\n');
            if (corte < 0) throw new IOException("No se sabe en qué carpeta está el juego.");
            return aArbol(c, Uri.parse(destino.substring(5, corte)), Uri.parse(destino.substring(corte + 1)), so, id, reemplazar);
        }
        throw new IOException("No se sabe en qué carpeta está el juego.");
    }

    // ---- a folder of the phone's storage (the player gave the app access to it)

    private static Resultado aCarpeta(File carpeta, File so, File id, boolean reemplazar) throws IOException {
        Resultado r = new Resultado();
        r.carpeta = carpeta.getName();
        if (!carpeta.isDirectory()) throw new IOException("La carpeta del juego ya no está.");
        File soAhi = new File(carpeta, SO), idAhi = new File(carpeta, ID);
        boolean soIgual = soAhi.isFile() && iguales(new FileInputStream(so), new FileInputStream(soAhi), so.length(), soAhi.length());
        boolean idIgual = idAhi.isFile() && iguales(new FileInputStream(id), new FileInputStream(idAhi), id.length(), idAhi.length());
        if (soIgual && idIgual) return r;
        if ((soAhi.exists() || idAhi.exists()) && !reemplazar) return r;
        if (soAhi.exists() || idAhi.exists()) {
            File aparte = new File(new File(carpeta, ANTERIORES), nombreAparte(idAhi.isFile() ? leerId(new FileInputStream(idAhi)) : ""));
            if (!aparte.isDirectory() && !aparte.mkdirs()) throw new IOException("No se pudo apartar la biblioteca anterior.");
            for (File viejo : new File[]{soAhi, idAhi}) {
                if (!viejo.exists()) continue;
                File donde = libre(new File(aparte, viejo.getName()));
                if (!viejo.renameTo(donde)) throw new IOException("No se pudo apartar " + viejo.getName() + ".");
            }
            r.apartado = true;
        }
        // the library first and its .id after it: a .id there always has its library beside it
        for (File[] par : new File[][]{{so, soAhi}, {id, idAhi}}) {
            File parcial = new File(carpeta, par[1].getName() + ".parcial");
            try (InputStream in = new FileInputStream(par[0]); OutputStream out = new FileOutputStream(parcial)) {
                copiar(in, out);
                ((FileOutputStream) out).getFD().sync();
            } catch (IOException fallo) {
                parcial.delete();  // (only the copy this method was writing)
                throw new IOException("No se pudo escribir " + par[1].getName() + " en «" + r.carpeta + "».");
            }
            if (!parcial.renameTo(par[1])) {
                parcial.delete();
                throw new IOException("No se pudo escribir " + par[1].getName() + " en «" + r.carpeta + "».");
            }
        }
        r.escrito = true;
        return r;
    }

    private static File libre(File f) {
        if (!f.exists()) return f;
        for (int i = 2; ; i++) {
            File otro = new File(f.getParentFile(), f.getName() + "." + i);
            if (!otro.exists()) return otro;
        }
    }

    // ---- a folder the player authorised through Android's picker (a document tree)

    private static Resultado aArbol(Context c, Uri arbol, Uri carpeta, File so, File id, boolean reemplazar) throws IOException {
        ContentResolver cr = c.getContentResolver();
        Resultado r = new Resultado();
        r.carpeta = nombre(cr, carpeta);
        try {
            Uri soAhi = hijo(cr, arbol, carpeta, SO), idAhi = hijo(cr, arbol, carpeta, ID);
            boolean soIgual = soAhi != null && iguales(new FileInputStream(so), cr.openInputStream(soAhi), so.length(), tam(cr, soAhi));
            boolean idIgual = idAhi != null && iguales(new FileInputStream(id), cr.openInputStream(idAhi), id.length(), tam(cr, idAhi));
            if (soIgual && idIgual) return r;
            if ((soAhi != null || idAhi != null) && !reemplazar) return r;
            if (soAhi != null || idAhi != null) {
                String sub = nombreAparte(idAhi != null ? leerId(cr.openInputStream(idAhi)) : "");
                Uri anteriores = hijo(cr, arbol, carpeta, ANTERIORES);
                if (anteriores == null) anteriores = DocumentsContract.createDocument(cr, carpeta, Document.MIME_TYPE_DIR, ANTERIORES);
                Uri aparte = anteriores == null ? null : hijo(cr, arbol, anteriores, sub);
                if (aparte == null && anteriores != null) aparte = DocumentsContract.createDocument(cr, anteriores, Document.MIME_TYPE_DIR, sub);
                if (aparte == null) throw new IOException("No se pudo apartar la biblioteca anterior.");
                for (Uri viejo : new Uri[]{soAhi, idAhi}) {
                    if (viejo == null) continue;
                    Uri movido = null;
                    try { movido = DocumentsContract.moveDocument(cr, viejo, carpeta, aparte); }
                    catch (RuntimeException sinMover) { movido = null; }
                    // (a provider that can't move: the old one keeps its place under a name the launcher doesn't take)
                    if (movido == null && DocumentsContract.renameDocument(cr, viejo, nombre(cr, viejo) + ".anterior-" + sub) == null)
                        throw new IOException("No se pudo apartar la biblioteca anterior.");
                }
                r.apartado = true;
            }
            for (Object[] par : new Object[][]{{so, SO}, {id, ID}}) {
                String final_ = (String) par[1];
                Uri nuevo = DocumentsContract.createDocument(cr, carpeta, "application/octet-stream", final_ + ".parcial");
                if (nuevo == null) throw new IOException("No se pudo escribir " + final_ + " en «" + r.carpeta + "».");
                try (InputStream in = new FileInputStream((File) par[0]); OutputStream out = cr.openOutputStream(nuevo, "w")) {
                    if (out == null) throw new IOException();
                    copiar(in, out);
                } catch (IOException fallo) {
                    try { DocumentsContract.deleteDocument(cr, nuevo); } catch (Exception ignorada) { /* (only our own copy) */ }
                    throw new IOException("No se pudo escribir " + final_ + " en «" + r.carpeta + "».");
                }
                if (DocumentsContract.renameDocument(cr, nuevo, final_) == null)
                    throw new IOException("No se pudo escribir " + final_ + " en «" + r.carpeta + "».");
            }
            r.escrito = true;
            return r;
        } catch (SecurityException soloLectura) {
            throw new IOException("Para dejar la biblioteca y su .id junto al juego, autoriza de nuevo la carpeta «" + r.carpeta
                    + "» (con permiso para escribir).");
        }
    }

    private static Uri hijo(ContentResolver cr, Uri arbol, Uri carpeta, String nombre) throws IOException {
        Uri hijos = DocumentsContract.buildChildDocumentsUriUsingTree(arbol, DocumentsContract.getDocumentId(carpeta));
        try (Cursor cur = cr.query(hijos, new String[]{Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME}, null, null, null)) {
            if (cur == null) throw new IOException("No se puede leer la carpeta del juego.");
            while (cur.moveToNext())
                if (nombre.equals(cur.getString(1))) return DocumentsContract.buildDocumentUriUsingTree(arbol, cur.getString(0));
        }
        return null;
    }

    private static String nombre(ContentResolver cr, Uri doc) {
        try (Cursor cur = cr.query(doc, new String[]{Document.COLUMN_DISPLAY_NAME}, null, null, null)) {
            if (cur != null && cur.moveToFirst() && !cur.isNull(0)) return cur.getString(0);
        } catch (RuntimeException sinNombre) { /* (the folder keeps no name: its place is enough) */ }
        return "la carpeta del juego";
    }

    private static long tam(ContentResolver cr, Uri doc) {
        try (Cursor cur = cr.query(doc, new String[]{Document.COLUMN_SIZE}, null, null, null)) {
            if (cur != null && cur.moveToFirst() && !cur.isNull(0)) return cur.getLong(0);
        } catch (RuntimeException sinTam) { /* (compared byte by byte, then) */ }
        return -1;
    }

    // ---- the pieces

    /** Byte by byte (a size that differs says it at once). The streams are closed. */
    static boolean iguales(InputStream a, InputStream b, long tamA, long tamB) throws IOException {
        try (InputStream x = a; InputStream y = b) {
            if (x == null || y == null) return false;
            if (tamA >= 0 && tamB >= 0 && tamA != tamB) return false;
            byte[] p = new byte[256 * 1024], q = new byte[256 * 1024];
            while (true) {
                int n = leerTodo(x, p), m = leerTodo(y, q);
                if (n != m) return false;
                if (n <= 0) return true;
                for (int i = 0; i < n; i++) if (p[i] != q[i]) return false;
            }
        }
    }

    private static int leerTodo(InputStream in, byte[] b) throws IOException {
        int hecho = 0;
        while (hecho < b.length) {
            int n = in.read(b, hecho, b.length - hecho);
            if (n < 0) break;
            hecho += n;
        }
        return hecho;
    }

    private static void copiar(InputStream in, OutputStream out) throws IOException {
        byte[] b = new byte[512 * 1024];
        int n;
        while ((n = in.read(b)) != -1) out.write(b, 0, n);
        out.flush();
    }

    private static String leerId(InputStream in) {
        try (InputStream x = in) {
            if (x == null) return "";
            byte[] b = new byte[129];
            int n = leerTodo(x, b);
            return n <= 0 || n > 128 ? "" : new String(b, 0, n, StandardCharsets.US_ASCII).trim();
        } catch (IOException ilegible) {
            return "";
        }
    }

    /** The subfolder of «anteriores» for an older pair: its id when it is a plain one, else the hour it was moved. */
    private static String nombreAparte(String id) {
        if (id.matches("[A-Za-z0-9._-]{1,64}")) return id;
        return new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(new Date());
    }

    /** For the launcher: the installation's four files have the sizes of these (the game, the update and the library) and
     *  the same .id: the folder the player opened holds the files of the game that is ready. */
    static boolean coincide(File instalacion, long base, long update, long so, String idTexto) {
        File b = new File(instalacion, "base.cci"), u = new File(instalacion, "actualizacion.cia"), l = new File(instalacion, SO);
        File i = new File(instalacion, ID);
        if (!b.isFile() || !u.isFile() || !l.isFile() || !i.isFile()) return false;
        if (b.length() != base || u.length() != update || (so >= 0 && l.length() != so)) return false;
        if (idTexto == null) return true;
        try { return idTexto.trim().equals(new String(Files.readAllBytes(i.toPath()), StandardCharsets.US_ASCII).trim()); }
        catch (IOException ilegible) { return false; }
    }
}
