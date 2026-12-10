// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * (0.0.2, Zax: «estando en una sala con vacante o al crearla, copiar una invitación… y pegar invitación en primera
 * fila para entrar de frente»; docs/propuestas/171-invitacion-propuesta.png) A room's invitation: a code that says how
 * to reach the room, inside an ordinary message that can be pasted whole (WhatsApp, Discord…). Nothing goes through a
 * server of ours: the code carries the room's own way in, which the app that pastes it looks for in its lists.
 *
 * The code is «ZAX-» and groups of four letters and numbers (Crockford's base 32: no I, L, O or U, so it is read and
 * typed without mistakes), made of the room's name, its hub server and host (a room of the port's), its public room
 * address (a room of the public 3DS lists) or its direct address (a room on this Wi-Fi or by IP). The password never
 * goes in it.
 */
final class ZaxInvitacion {
    private ZaxInvitacion() {}

    /** What an invitation says. Empty strings: that way in is not in it. */
    static final class Datos {
        String sala = "", servidor = "", anfitrion = "", publica = "", directa = "";
        boolean vacia() { return servidor.isEmpty() && publica.isEmpty() && directa.isEmpty(); }
    }

    private static final String ABC = "0123456789ABCDEFGHJKMNPQRSTVWXYZ";
    private static final char SEP = '\u001f';
    private static final Pattern CODIGO = Pattern.compile("ZAX-([0-9A-Za-z]{1,4}(?:-[0-9A-Za-z]{1,4})*)", Pattern.CASE_INSENSITIVE);

    static String codigo(Datos d) {
        String texto = "1" + SEP + d.sala + SEP + d.servidor + SEP + d.anfitrion + SEP + d.publica + SEP + d.directa;
        byte[] b = texto.getBytes(StandardCharsets.UTF_8);
        StringBuilder out = new StringBuilder();
        int buffer = 0, bits = 0;
        for (byte x : b) {
            buffer = (buffer << 8) | (x & 0xff);
            bits += 8;
            while (bits >= 5) { out.append(ABC.charAt((buffer >> (bits - 5)) & 31)); bits -= 5; }
        }
        if (bits > 0) out.append(ABC.charAt((buffer << (5 - bits)) & 31));
        StringBuilder grouped = new StringBuilder("ZAX");
        for (int i = 0; i < out.length(); i += 4) grouped.append('-').append(out, i, Math.min(out.length(), i + 4));
        return grouped.toString();
    }

    /** The invitation inside `text` (a whole message or the code alone), or null. */
    static Datos leer(String text) {
        if (text == null) return null;
        Matcher m = CODIGO.matcher(text);
        if (!m.find()) return null;
        String letters = m.group(1).replace("-", "").toUpperCase(java.util.Locale.ROOT)
            .replace('O', '0').replace('I', '1').replace('L', '1');
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        int buffer = 0, bits = 0;
        for (int i = 0; i < letters.length(); i++) {
            int v = ABC.indexOf(letters.charAt(i));
            if (v < 0) return null;
            buffer = (buffer << 5) | v;
            bits += 5;
            if (bits >= 8) { bytes.write((buffer >> (bits - 8)) & 0xff); bits -= 8; }
        }
        String[] parts = new String(bytes.toByteArray(), StandardCharsets.UTF_8).split(String.valueOf(SEP), -1);
        if (parts.length < 6 || !parts[0].equals("1")) return null;
        Datos d = new Datos();
        d.sala = parts[1]; d.servidor = parts[2]; d.anfitrion = parts[3]; d.publica = parts[4]; d.directa = parts[5];
        return d.vacia() ? null : d;
    }

    /** The message that is copied or shared, in the inviter's language; the code is the same in both. */
    static String mensaje(Datos d, int vacantes) {
        String sala = d.sala.isEmpty() ? "MH4U" : d.sala;
        String quedan = vacantes < 0 ? "" : ZaxLang.english()
            ? (vacantes == 1 ? " (1 place left)" : " (" + vacantes + " places left)")
            : (vacantes == 1 ? " (queda 1 vacante)" : " (quedan " + vacantes + " vacantes)");
        return ZaxLang.english()
            ? "I'm inviting you to my MH4U-Project Zax room: «" + sala + "»" + quedan + ".\n"
              + "Copy this whole message, open the game and tap Online › Paste invitation.\n\n" + codigo(d)
            : "Te invito a mi sala de MH4U-Project Zax: «" + sala + "»" + quedan + ".\n"
              + "Copia este mensaje completo, abre el juego y toca En línea › Pegar invitación.\n\n" + codigo(d);
    }

    /** A plain address typed in «Unirse» (190.12.34.56 or 190.12.34.56:24872, or a name with its port), or "". */
    static String direccion(String text) {
        if (text == null) return "";
        String t = text.trim();
        if (!t.matches("[A-Za-z0-9.\\-]+(:\\d{1,5})?") || !t.contains(".")) return "";
        return t.contains(":") ? t : t + ":24872";
    }
}
