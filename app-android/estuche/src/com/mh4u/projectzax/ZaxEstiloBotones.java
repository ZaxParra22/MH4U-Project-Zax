// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/** (135, Zax: «como en Citra le carga un zip de texturas y ocupa esas skin de controles», «cuando se cargue el nuevo
 *  estilo se reemplaza») The buttons' style: a .zip of PNGs named as the template names them replaces the drawing of
 *  those buttons; a new one replaces the one before; «Volver al de Zax» goes back. The template is the port's own
 *  drawings with a note on the names. Only PNGs with a known name go in (a file with any other name, or that isn't a
 *  picture, is left out), at most 1024 px a side. */
final class ZaxEstiloBotones {
    private ZaxEstiloBotones() {}

    static final int PEDIR_ZIP = 0x5a1e, GUARDAR_PLANTILLA = 0x5a1f;
    private static final int LADO_MAXIMO = 1024, BYTES_MAXIMOS = 4 << 20;

    /** The drawings a style can replace: the name in the .zip (and in the controls' images) → its asset. */
    static Map<String, String> dibujos(Context c) {
        Map<String, String> m = new LinkedHashMap<>();
        for (String n : new String[]{"ataque_basico", "carga", "impulso", "evasion_superior", "evasion_inferior", "envainar", "rodar",
                "mira_libre", "mira_fijada", "correr", "correr_flechas"})
            m.put(n, "gran-espada/Materiales/" + n + ".png");
        for (String n : new String[]{"confirmar", "volver", "ajustes", "interact", "talk", "gather", "carve", "honey", "mushroom", "mine",
                "bugnet", "use", "casa", "ascendente", "guardia", "horizontal", "candado", "saltar", "rueda", "mapa", "mundo",
                "dialogo-rapido", "materiales", "capas", "subir", "bajar", "izquierda", "derecha", "municion", "pagina",
                "pagina-izquierda", "pagina-derecha"})
            m.put("zax-gs-" + n, "gran-espada/portada/zax-gs-" + n + ".png");
        for (String n : new String[]{"ataque_basico", "carga", "explosion", "impulso", "evasion_superior", "evasion_inferior", "envainar",
                "agacharse", "rodar", "mira_libre", "mira_fijada", "patada", "sujetarse", "senal", "objetivo"})
            m.put("combat_" + n, "gran-espada/combate/" + n + ".png");
        m.put("combat_lanzarse", "armas/14/dive.png");  // (142: the posture button running with the weapon away)
        m.put("combat_paso_atras", "armas/10/backstep.png");  // (148: the posture button with the bow out, «Paso atrás»)
        m.put("gs_joystick_base", "gran-espada/Materiales/joystick_base.png");
        m.put("gs_joystick_cursor", "gran-espada/Materiales/joystick_cursor.png");
        // (142, Zax: «estilos de botones como en Citra», terminado) the classic 3DS keys, drawn by the port until a
        // style brings their picture (the template carries the port's drawing of each one, estilo/clasico)
        for (String n : CLASICOS) m.put("clasico_" + n, "estilo/clasico/clasico_" + n + ".png");
        // and the live buttons of every weapon (armas/<n>/<icono>.png): «arma14_dive» is the charge blade's dive
        try {
            String[] dirs = c.getAssets().list("armas");
            if (dirs != null) {
                java.util.Arrays.sort(dirs, (x, y) -> numero(x) - numero(y));
                for (String d : dirs) {
                    if (numero(d) <= 0) continue;
                    String[] f = c.getAssets().list("armas/" + d);
                    if (f == null) continue;
                    java.util.Arrays.sort(f);
                    for (String n : f) if (n.endsWith(".png")) m.put("arma" + d + "_" + n.substring(0, n.length() - 4), "armas/" + d + "/" + n);
                }
            }
        } catch (IOException none) {
            // (no weapons' folder in this build: no weapon in the template)
        }
        return m;
    }
    /** The classic 3DS keys' names (ZaxMotorControls' «c_» keys without it). */
    static final String[] CLASICOS = {"a", "b", "x", "y", "l", "r", "zl", "zr", "start", "select", "arriba", "abajo", "izquierda", "derecha", "palancac"};
    private static int numero(String d) {
        try { return Integer.parseInt(d); } catch (NumberFormatException no) { return -1; }
    }
    /** The template's folder for each drawing, so the .zip reads by groups (the name alone decides where it goes in). */
    private static String grupo(String clave) {
        if (clave.startsWith("combat_")) return "combate/";
        if (clave.startsWith("clasico_")) return "clasico-3ds/";
        if (clave.startsWith("gs_joystick")) return "palanca/";
        if (clave.startsWith("arma")) {
            int n = numero(clave.substring(4, clave.indexOf('_')));
            ZaxWeaponProfile w = ZaxWeaponProfile.forWeapon(n);
            return "armas/" + (n < 10 ? "0" : "") + n + (w != null ? " " + w.name : "") + "/";
        }
        if (clave.startsWith("zax-gs-")) return "entorno/";
        return "combate/";
    }

    static File carpeta(Context c) { return new File(c.getFilesDir(), "estilo-botones"); }
    static int cuantos(Context c) {
        String[] f = carpeta(c).list();
        return f == null ? 0 : f.length;
    }

    /** The style's drawings over the port's, in `images` (the controls' own map); `base` keeps the port's to go back to. */
    static void aplicar(Context c, Map<String, Bitmap> images, Map<String, Bitmap> base) {
        for (Map.Entry<String, Bitmap> e : base.entrySet()) images.put(e.getKey(), e.getValue());  // (the port's first)
        images.keySet().removeIf(k -> k.startsWith("clasico_"));  // (the port draws these itself: none of its own)
        File[] files = carpeta(c).listFiles();
        if (files == null) return;
        Map<String, String> validos = dibujos(c);
        for (File f : files) {
            String n = f.getName();
            if (!n.endsWith(".png")) continue;
            String clave = n.substring(0, n.length() - 4);
            if (!validos.containsKey(clave) || clave.startsWith("arma")) continue;  // (a weapon's: aplicarArma)
            if (clave.startsWith("clasico_")) {
                Bitmap b = BitmapFactory.decodeFile(f.getAbsolutePath());
                if (b != null) images.put(clave, b);
                continue;
            }
            if (!images.containsKey(clave)) continue;
            Bitmap b = BitmapFactory.decodeFile(f.getAbsolutePath());
            if (b == null) continue;
            if (!base.containsKey(clave)) base.put(clave, images.get(clave));
            images.put(clave, b);
        }
    }

    /** The style's drawings of the weapon in hand (its live buttons, «weapon_<icono>»), over the port's just loaded. */
    static void aplicarArma(Context c, Map<String, Bitmap> images, int arma) {
        File[] files = carpeta(c).listFiles();
        if (files == null) return;
        String prefijo = "arma" + arma + "_";
        for (File f : files) {
            String n = f.getName();
            if (!n.startsWith(prefijo) || !n.endsWith(".png")) continue;
            String clave = "weapon_" + n.substring(prefijo.length(), n.length() - 4);
            if (!images.containsKey(clave)) continue;
            Bitmap b = BitmapFactory.decodeFile(f.getAbsolutePath());
            if (b != null) images.put(clave, b);
        }
    }
    /** What a loaded style changes, by groups, for the page: «12 de combate · 8 de armas · 15 clásicos». */
    static String resumen(Context c) {
        String[] f = carpeta(c).list();
        if (f == null) return "";
        int combate = 0, armas = 0, clasicos = 0, entorno = 0, palanca = 0;
        for (String n : f) {
            if (n.startsWith("combat_")) combate++;
            else if (n.startsWith("arma")) armas++;
            else if (n.startsWith("clasico_")) clasicos++;
            else if (n.startsWith("gs_joystick")) palanca++;
            else if (n.startsWith("zax-gs-")) entorno++;
            else combate++;  // (the Materiales ones are the combat buttons' too)
        }
        boolean en = ZaxLang.english();
        StringBuilder s = new StringBuilder();
        if (combate > 0) s.append(combate).append(en ? " combat" : " de combate");
        if (armas > 0) s.append(s.length() > 0 ? " · " : "").append(armas).append(en ? " weapon" : " de armas");
        if (clasicos > 0) s.append(s.length() > 0 ? " · " : "").append(clasicos).append(en ? " classic" : clasicos == 1 ? " clásico" : " clásicos");
        if (entorno > 0) s.append(s.length() > 0 ? " · " : "").append(entorno).append(en ? " field" : " del entorno");
        if (palanca > 0) s.append(s.length() > 0 ? " · " : "").append(palanca).append(en ? " stick" : " de la palanca");
        return s.toString();
    }

    // ---- loading a .zip --------------------------------------------------------------------------------------------

    static void elegirZip(Activity a) {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/zip", "application/x-zip-compressed", "application/octet-stream"});
        try { a.startActivityForResult(i, PEDIR_ZIP); }
        catch (android.content.ActivityNotFoundException none) { aviso(a, "Este teléfono no tiene un selector de archivos."); }
    }
    static void guardarPlantilla(Activity a) {
        Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("application/zip");
        i.putExtra(Intent.EXTRA_TITLE, "plantilla-botones-project-zax.zip");
        try { a.startActivityForResult(i, GUARDAR_PLANTILLA); }
        catch (android.content.ActivityNotFoundException none) { aviso(a, "Este teléfono no tiene un selector de archivos."); }
    }

    /** The answer of the file picker (ZaxJuego.onActivityResult); false when it isn't ours. */
    static boolean resultado(Activity a, int pedido, int codigo, Intent datos) {
        if (pedido != PEDIR_ZIP && pedido != GUARDAR_PLANTILLA) return false;
        if (codigo != Activity.RESULT_OK || datos == null || datos.getData() == null) return true;
        Uri uri = datos.getData();
        ZaxHudMods.io.execute(() -> {
            String dicho;
            try {
                dicho = pedido == PEDIR_ZIP ? cargar(a, uri) : plantilla(a, uri);
            } catch (IOException | RuntimeException e) {
                dicho = pedido == PEDIR_ZIP ? "No se pudo leer ese archivo .zip." : "No se pudo guardar la plantilla.";
            }
            final String texto = dicho;
            a.runOnUiThread(() -> {
                ZaxMotorControls.recargarEstilo(a);
                ZaxControlScreen.refrescar(a);
                aviso(a, texto);
            });
        });
        return true;
    }

    /** Reads the .zip into a new folder and, if any drawing came, puts it in the place of the style before. */
    static String cargar(Context c, Uri uri) throws IOException {
        Map<String, String> validos = dibujos(c);
        File nueva = new File(c.getFilesDir(), "estilo-botones.nuevo");
        borrar(nueva);
        if (!nueva.mkdirs()) throw new IOException("no folder");
        int puestos = 0, fuera = 0;
        try (InputStream in = c.getContentResolver().openInputStream(uri); ZipInputStream zip = new ZipInputStream(in)) {
            ZipEntry e;
            int vistos = 0;
            while ((e = zip.getNextEntry()) != null && vistos++ < 600) {
                if (e.isDirectory()) continue;
                String n = e.getName();
                n = n.substring(n.lastIndexOf('/') + 1).toLowerCase(java.util.Locale.ROOT);
                if (!n.endsWith(".png") || !validos.containsKey(n.substring(0, n.length() - 4))) { if (n.endsWith(".png")) fuera++; continue; }
                byte[] bytes = leer(zip, BYTES_MAXIMOS);
                if (bytes == null) { fuera++; continue; }
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                BitmapFactory.decodeByteArray(bytes, 0, bytes.length, o);
                if (o.outWidth <= 0 || o.outHeight <= 0 || o.outWidth > LADO_MAXIMO || o.outHeight > LADO_MAXIMO) { fuera++; continue; }
                try (OutputStream out = new FileOutputStream(new File(nueva, n))) { out.write(bytes); }
                puestos++;
            }
        }
        if (puestos == 0) {
            borrar(nueva);
            return "Ese .zip no trae ningún botón con un nombre de la plantilla. No se cambió nada.";
        }
        File actual = carpeta(c);
        borrar(actual);
        if (!nueva.renameTo(actual)) throw new IOException("rename");
        return "Estilo cargado: " + puestos + (puestos == 1 ? " botón" : " botones") + (fuera > 0 ? " (" + fuera + " archivos no se usaron)" : "") + ".";
    }

    /** The template: the port's drawings with their names, and a note. */
    static String plantilla(Context c, Uri uri) throws IOException {
        try (OutputStream out = c.getContentResolver().openOutputStream(uri); ZipOutputStream zip = new ZipOutputStream(out)) {
            zip.putNextEntry(new ZipEntry("LEEME.txt"));
            zip.write(("Plantilla de estilo de botones de MH4U-Project Zax\n\n"
                + "1. Cambia los dibujos que quieras. Deja cada archivo con su mismo nombre (ejemplo: combat_ataque_basico.png).\n"
                + "2. PNG con fondo transparente, cuadrado, de 1024 px de lado como mucho.\n"
                + "3. Comprime en un .zip los que cambiaste (no hace falta incluir todos). Las carpetas no importan: manda el nombre.\n"
                + "4. En el juego: Menú › Controles › Estilo de los botones › Cargar estilo (.zip).\n"
                + "   Un estilo nuevo reemplaza al anterior. «Volver al de Zax» deja los dibujos de siempre.\n\n"
                + "Carpetas de esta plantilla:\n"
                + "  combate/      los botones de la caza (ataque, carga, evasiones, envainar, fijar...)\n"
                + "  armas/        los botones vivos de cada arma (arma14_dive.png = Lanzarse de la hacha cargada)\n"
                + "  clasico-3ds/  los botones de «Clásico 3DS» (A, B, X, Y, L, R, ZL, ZR, START, SELECT, cruceta, palanca C)\n"
                + "  entorno/      hablar, recolectar, mapa, menús y demás acciones del entorno\n"
                + "  palanca/      la base y el cursor de la palanca de movimiento\n\n"
                + "Button style template of MH4U-Project Zax: change the drawings you want, keep each file's name,\n"
                + "zip the ones you changed and load it in Menu › Controls › Button style › Load style (.zip).\n").getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            for (Map.Entry<String, String> e : dibujos(c).entrySet()) {
                try (InputStream in = c.getAssets().open(e.getValue())) {
                    zip.putNextEntry(new ZipEntry(grupo(e.getKey()) + e.getKey() + ".png"));
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = in.read(buf)) > 0) zip.write(buf, 0, n);
                    zip.closeEntry();
                } catch (IOException missing) {
                    // (a drawing this build doesn't have: not in the template)
                }
            }
        }
        return "Plantilla guardada. Cambia los dibujos, comprímelos en un .zip y cárgalo aquí.";
    }

    static String volverAlDeZax(Context c) {
        borrar(carpeta(c));
        return "Vuelven los botones de siempre.";
    }

    private static byte[] leer(InputStream in, int max) throws IOException {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n, total = 0;
        while ((n = in.read(buf)) > 0) {
            total += n;
            if (total > max) return null;
            out.write(buf, 0, n);
        }
        return out.toByteArray();
    }
    private static void borrar(File f) {
        File[] hijos = f.listFiles();
        if (hijos != null) for (File h : hijos) borrar(h);
        f.delete();
    }
    private static void aviso(Activity a, String texto) {
        android.widget.Toast.makeText(a, ZaxLang.t(texto), android.widget.Toast.LENGTH_LONG).show();
    }
}
