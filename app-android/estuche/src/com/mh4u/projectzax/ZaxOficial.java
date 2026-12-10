// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.net.Uri;
import android.os.Build;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

import org.json.JSONObject;

/**
 * (171, Zax, 6-12-2026: «solo se distribuye por GitHub»; «al launcher añádele una función de actualización») The
 * project's official place and the launcher's update. One address for everything: the notice's «Ir al repositorio
 * oficial», the update and the menu's link. The check reads a small file of the repository (version.json, made with
 * each version) and compares its code with this copy's own version code (the code is what grows).
 *
 * (0.0.1, Zax: «adaptar la app al github, su actualizador a las futuras apk… y que se actualice solo o dé notificación
 * que salió actualización») version.json may name the new copy's own file, and then the app fetches and installs it:
 *   {"code": 223, "name": "0.0.2", "notes_es": "…", "notes_en": "…",
 *    "apk": "https://github.com/ZaxParra22/MH4U-Project-Zax/releases/download/v0.0.2/MH4U-Project-Zax-0.0.2.apk",
 *    "sha256": "<the file's>", "size": <its bytes>}
 * Only a file of the official repository's own releases is taken, checked against that size and that SHA-256, and
 * then for being this very app with a higher code; Android itself checks its signature. Without "apk" (or if anything
 * fails) the way is the one of before: the release's page on GitHub. ZaxAvisoActualizacion is the notification.
 */
final class ZaxOficial {
    private ZaxOficial() {}
    static final String REPO = "https://github.com/ZaxParra22/MH4U-Project-Zax";
    private static final String VERSION = "https://raw.githubusercontent.com/ZaxParra22/MH4U-Project-Zax/main/version.json";
    private static final String RELEASES = REPO + "/releases/latest";
    private static final String DESCARGAS = REPO + "/releases/download/";
    private static volatile JSONObject ultima;      // version.json as last read
    private static volatile boolean trabajando;     // an update is being fetched

    static int codigo(Context c) {
        try {
            PackageInfo p = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            return (int) (Build.VERSION.SDK_INT >= 28 ? p.getLongVersionCode() : p.versionCode);
        } catch (Exception e) { return 0; }
    }

    static String nombre(Context c) {
        try {
            PackageInfo p = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            return p.versionName + " (" + codigo(c) + ")";
        } catch (Exception e) { return ""; }
    }

    /** The official repository, or its latest release, in the phone's browser. */
    static void abrir(Activity a, boolean descarga) {
        try {
            a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(descarga ? RELEASES : REPO)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (ActivityNotFoundException | SecurityException e) {
            Toast.makeText(a, ZaxLang.t("No hay un navegador para abrir GitHub."), Toast.LENGTH_LONG).show();
        }
    }

    interface Respuesta { void decir(JSONObject data); }

    /** The repository's version file, or null (no connection, no such file yet, not JSON). On the caller's thread. */
    static JSONObject leer() {
        try {
            HttpURLConnection con = (HttpURLConnection) new URL(VERSION).openConnection();
            try {
                con.setConnectTimeout(6000);
                con.setReadTimeout(6000);
                con.setUseCaches(false);
                con.setInstanceFollowRedirects(false);  // (nowhere but the address above)
                con.setRequestProperty("Accept", "application/json");
                if (con.getResponseCode() != 200) return null;
                ByteArrayOutputStream all = new ByteArrayOutputStream();
                try (InputStream in = con.getInputStream()) {
                    byte[] buf = new byte[2048];
                    for (int n; (n = in.read(buf)) > 0 && all.size() < 16384;) all.write(buf, 0, n);
                }
                JSONObject v = new JSONObject(new String(all.toByteArray(), StandardCharsets.UTF_8));
                return v.optInt("code", 0) > 0 ? v : null;
            } finally {
                con.disconnect();
            }
        } catch (Exception noAnswer) {
            return null;
        }
    }

    /** The new copy's own file, if version.json names one of the official releases'; "" if not. */
    static String archivo(JSONObject v) {
        String url = v == null ? "" : v.optString("apk", "");
        return url.startsWith(DESCARGAS) && url.endsWith(".apk") && url.indexOf('?') < 0 && url.indexOf('#') < 0 &&
               !url.contains("..") ? url : "";
    }

    static String limpio(String s, int max) {
        s = s == null ? "" : s.replaceAll("[\\p{Cntrl}<>]", " ").trim();
        return s.length() > max ? s.substring(0, max) + "…" : s;
    }

    /** Asks the repository for its version file, on a thread of its own; the answer as the page's event. */
    static void buscar(Context c, Respuesta respuesta) {
        final int mia = codigo(c);
        final boolean english = ZaxLang.english();
        new Thread(() -> {
            JSONObject out = new JSONObject();
            try {
                out.put("tipo", "actualizacion").put("estado", "error").put("instalada", mia);
                JSONObject v = leer();
                if (v != null) {
                    ultima = v;
                    int nueva = v.optInt("code", 0);
                    out.put("nueva", nueva).put("estado", nueva > mia ? "nueva" : "al-dia");
                    if (nueva > mia) {
                        String notas = limpio(v.optString(english ? "notes_en" : "notes_es", ""), 160);
                        if (!notas.isEmpty()) out.put("notas", notas);
                        out.put("nombre", limpio(v.optString("name", ""), 24));
                        out.put("apk", !archivo(v).isEmpty());  // (the app can fetch it itself)
                    }
                }
            } catch (Exception noAnswer) {
                // («error», said by the page only when asked by hand)
            }
            respuesta.decir(out);
        }, "zax-actualizacion").start();
    }

    private static JSONObject estado(String estado) throws org.json.JSONException {
        return new JSONObject().put("tipo", "actualizacion").put("estado", estado);
    }

    /**
     * (0.0.1) The new copy, fetched and handed to Android's installer: «bajando» with its percentage as it comes,
     * «instalando» once the installer has it (Android asks the player, or not: ZaxInstalacion), «fallo» with what
     * failed (the page then offers the release's page on GitHub).
     */
    static void actualizar(Context context, Respuesta respuesta) {
        final Context c = context.getApplicationContext();
        if (trabajando) return;
        trabajando = true;
        final int mia = codigo(c);
        new Thread(() -> {
            String motivo = "red";
            try {
                JSONObject v = ultima != null ? ultima : leer();
                String url = archivo(v);
                int nueva = v == null ? 0 : v.optInt("code", 0);
                if (url.isEmpty() || nueva <= mia) { motivo = "sin-archivo"; throw new IllegalStateException(); }
                File dir = new File(c.getCacheDir(), "actualizacion");
                File[] viejos = dir.listFiles();
                if (viejos != null) for (File f : viejos) f.delete();
                if (!dir.isDirectory() && !dir.mkdirs()) { motivo = "espacio"; throw new IllegalStateException(); }
                File apk = new File(dir, "MH4U-Project-Zax-" + nueva + ".apk");
                long esperado = v.optLong("size", 0);
                String huella = v.optString("sha256", "").trim().toLowerCase(java.util.Locale.ROOT);
                respuesta.decir(estado("bajando").put("pct", 0));
                String real = bajar(url, apk, esperado, respuesta);
                motivo = "archivo";
                if (esperado > 0 && apk.length() != esperado) throw new IllegalStateException();
                if (!huella.isEmpty() && !huella.equals(real)) throw new IllegalStateException();
                PackageInfo p = c.getPackageManager().getPackageArchiveInfo(apk.getPath(), 0);
                long suyo = p == null ? 0 : Build.VERSION.SDK_INT >= 28 ? p.getLongVersionCode() : p.versionCode;
                if (p == null || !c.getPackageName().equals(p.packageName) || suyo <= mia) throw new IllegalStateException();
                motivo = "instalacion";
                respuesta.decir(estado("instalando"));
                ZaxInstalacion.instalar(c, apk);
            } catch (Exception e) {
                android.util.Log.w("ZaxOficial", "update: " + motivo, e);
                ZaxInstalacion.anotar(c, "update stopped at " + motivo + ": " + e);
                try { respuesta.decir(estado("fallo").put("motivo", motivo)); } catch (Exception ignored) {}
            } finally {
                trabajando = false;
            }
        }, "zax-actualizar").start();
    }

    /** The file from GitHub's releases (its own hosts only, HTTPS only), its SHA-256 as it is written. */
    private static String bajar(String desde, File a, long esperado, Respuesta respuesta) throws Exception {
        URL url = new URL(desde);
        for (int salto = 0; salto < 6; salto++) {
            String host = url.getHost().toLowerCase(java.util.Locale.ROOT);
            if (!"https".equals(url.getProtocol()) || !(host.equals("github.com") || host.endsWith(".githubusercontent.com")))
                throw new java.io.IOException("not GitHub's: " + host);
            HttpURLConnection con = (HttpURLConnection) url.openConnection();
            try {
                con.setConnectTimeout(10000);
                con.setReadTimeout(20000);
                con.setUseCaches(false);
                con.setInstanceFollowRedirects(false);  // (each hop is looked at above)
                con.setRequestProperty("Accept", "application/octet-stream");
                int code = con.getResponseCode();
                if (code >= 300 && code < 400) {
                    String next = con.getHeaderField("Location");
                    if (next == null) throw new java.io.IOException("redirect without a place");
                    url = new URL(url, next);
                    continue;
                }
                if (code != 200) throw new java.io.IOException("HTTP " + code);
                long total = esperado > 0 ? esperado : con.getContentLengthLong();
                if (total > (400L << 20)) throw new java.io.IOException("too big");
                MessageDigest sha = MessageDigest.getInstance("SHA-256");
                long hecho = 0;
                int dicho = 0;
                try (InputStream in = con.getInputStream(); OutputStream out = new FileOutputStream(a)) {
                    byte[] buf = new byte[1 << 16];
                    for (int n; (n = in.read(buf)) > 0;) {
                        out.write(buf, 0, n);
                        sha.update(buf, 0, n);
                        hecho += n;
                        if (hecho > (400L << 20)) throw new java.io.IOException("too big");
                        int pct = total > 0 ? (int) Math.min(99, hecho * 100 / total) : 0;
                        if (pct != dicho) { dicho = pct; respuesta.decir(estado("bajando").put("pct", pct)); }
                    }
                }
                StringBuilder hex = new StringBuilder(64);
                for (byte b : sha.digest()) hex.append(String.format("%02x", b & 0xff));
                return hex.toString();
            } finally {
                con.disconnect();
            }
        }
        throw new java.io.IOException("too many redirects");
    }
}
