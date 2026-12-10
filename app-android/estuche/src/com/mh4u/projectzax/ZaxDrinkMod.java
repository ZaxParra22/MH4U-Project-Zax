// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;

final class ZaxDrinkMod {
    static final String NAME = "Trago rápido";
    static final String INFO = "Durante esta sesión. Bebidas ×2,5 y carne ×1,8 si el hueco de habilidad está libre. Al apagarlo, la habilidad puede durar hasta la próxima misión.";
    private static native String gameCode();
    private static native int change(String path, int action);

    private static String hash(File f, String algorithm) throws Exception {
        MessageDigest digest = MessageDigest.getInstance(algorithm);
        try (InputStream in = new BufferedInputStream(new FileInputStream(f))) {
            byte[] chunk = new byte[65536];
            for (int n; (n = in.read(chunk)) != -1;) digest.update(chunk, 0, n);
        }
        StringBuilder result = new StringBuilder();
        for (byte b : digest.digest()) result.append(String.format(java.util.Locale.ROOT, "%02x", b & 255));
        return result.toString();
    }

    static void verify(File dir) throws Exception {
        File manifest = new File(dir, "mod.json");
        if (manifest.length() > 65536) throw new IOException("Manifiesto demasiado grande.");
        JSONObject m = new JSONObject(new String(Files.readAllBytes(manifest.toPath()), StandardCharsets.UTF_8));
        File code = new File(dir, "trucos.txt");
        if (!"trucos".equals(m.optString("tipo")) || !"trucos.txt".equals(m.optString("trucos")) ||
            !"0004000000126300".equals(m.optString("juego")) || !"USA v1.3.0".equals(m.optString("version_juego")) ||
            code.length() > 16384 || !"c510b740dc6ad49a98e5ae5d64d1ee8eb81be7bf7a58fc20a0d2a3227cf61489".equals(hash(code, "SHA-256")))
            throw new IOException("El contenido no coincide con Trago rápido 1.0 para USA v1.3.0.");
    }

    static int state() { return change(null, -1); }

    static void apply(File dir, boolean enabled) throws Exception {
        if (enabled) {
            verify(dir);
            String code = gameCode();
            if (code == null || !"c9225f87ca3f65e8537484d029b08b8b04c3717d".equals(hash(new File(code), "SHA-1")))
                throw new IOException("Se requiere MH4U USA v1.3.0.");
        }
        int result = change(new File(dir, "trucos.txt").getPath(), enabled ? 1 : 0);
        if (result != (enabled ? 1 : 0)) throw new IOException(result == -4 ? "El mismo truco ya está activo por separado." :
            result == -2 ? "La biblioteca de juego activa modifica el código base." :
            result == -1 ? "Inicia una partida para aplicar el mod." : "El motor rechazó los datos del mod.");
    }
    private ZaxDrinkMod() {}
}
