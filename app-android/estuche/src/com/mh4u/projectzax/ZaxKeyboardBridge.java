// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

/** Access to sSoftwareKeyboard. A new serial identifies every game request. */
final class ZaxKeyboardBridge {
    static final class Request {
        final long serial;
        final int limit, buttons, rule, filters, digits, revision;
        final boolean numeric;
        final String hint, text;

        Request(long serial, int limit, int buttons, int rule, int filters, int digits,
                int revision, boolean numeric, String hint, String text) {
            this.serial = serial;
            this.limit = limit;
            this.buttons = buttons;
            this.rule = rule;
            this.filters = filters;
            this.digits = digits;
            this.revision = revision;
            this.numeric = numeric;
            this.hint = hint;
            this.text = text;
        }

        boolean canCancel() { return buttons == 1 || buttons == 2; }

        String problem(String value, boolean deciding) {
            if (value == null || value.length() > limit) return "El texto supera el límite del juego.";
            int digitCount = 0;
            boolean blank = true;
            for (int i = 0; i < value.length(); i++) {
                char c = value.charAt(i);
                boolean digit = c >= '0' && c <= '9';
                if (digit) digitCount++;
                if (numeric && !digit) return "Este campo acepta solo números.";
                if (Character.isISOControl(c) || Character.isSurrogate(c) ||
                        ((filters & 2) != 0 && c == '@') || ((filters & 4) != 0 && c == '%') ||
                        ((filters & 8) != 0 && c == '\\'))
                    return "El juego no admite ese carácter.";
                if (c != ' ' && c != '\u3000') blank = false;
            }
            if ((filters & 1) != 0 && digitCount > digits) return "Hay demasiados dígitos.";
            if (deciding) {
                if (buttons == 3) return "El juego aún no permite confirmar.";
                if ((rule == 1 || rule == 2) && value.isEmpty()) return "Escribe al menos un carácter.";
                if ((rule == 2 || rule == 3) && !value.isEmpty() && blank) return "Escribe algo además de espacios.";
                if (rule == 4 && value.length() != limit) return "El juego pide " + limit + " caracteres.";
            }
            return null;
        }
    }
    static native Request snapshot();
    static native boolean edit(long serial, String text);
    static native boolean submit(long serial, String text);
    static native boolean cancel(long serial);
    private ZaxKeyboardBridge() {}
}
