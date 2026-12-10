// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** (0.4.65) ZaxLang's words, with nothing of Android: a Spanish text of the app's in English (ZaxLangTable). */
final class ZaxLangWords {
    private ZaxLangWords() {}
    private static Map<String, String> exact;
    private static Map<String, String> templates;          // a whole text's numbers as «#»
    private static List<String[]> pieces;                   // longest first
    private static final Pattern NUMBER = Pattern.compile("\\d+(?:[.,]\\d+)?");

    static String english(String s) { return translate(s); }

    private static synchronized void table() {
        if (exact != null) return;
        Map<String, String> e = new HashMap<>(), tm = new HashMap<>();
        for (String part : ZaxLangTable.EXACT) read(part, e);
        for (Map.Entry<String, String> x : e.entrySet()) {
            if (NUMBER.matcher(x.getKey()).find()) tm.put(NUMBER.matcher(x.getKey()).replaceAll("#"), x.getValue());
        }
        Map<String, String> f = new HashMap<>();
        for (String part : ZaxLangTable.PIECES) read(part, f);
        List<String[]> p = new ArrayList<>();
        for (Map.Entry<String, String> x : f.entrySet()) p.add(new String[]{x.getKey(), x.getValue()});
        p.sort((a, b) -> b[0].length() - a[0].length());
        templates = tm;
        pieces = p;
        exact = e;
    }

    private static void read(String packed, Map<String, String> into) {
        int at = 0;
        while (at < packed.length()) {
            int mid = packed.indexOf('\u0001', at), end = packed.indexOf('\u0002', mid + 1);
            if (mid < 0 || end < 0) break;
            into.put(packed.substring(at, mid), packed.substring(mid + 1, end));
            at = end + 1;
        }
    }

    static String translate(String s) {
        table();
        String whole = exact.get(s);
        if (whole != null) return whole;
        String shaped = byShape(s);
        if (shaped != null) return shaped;
        // the pieces glued to numbers and names
        String out = s;
        for (String[] p : pieces) if (out.contains(p[0])) out = out.replace(p[0], p[1]);
        // then its lines and its « · » parts, each a whole text by itself
        for (String cut : new String[]{"\n", " · "}) {
            if (!out.contains(cut)) continue;
            String[] parts = out.split(Pattern.quote(cut), -1);
            StringBuilder joined = new StringBuilder();
            for (int i = 0; i < parts.length; i++) {
                if (i > 0) joined.append(cut);
                joined.append(parts[i].isEmpty() ? parts[i] : part(parts[i]));
            }
            out = joined.toString();
        }
        return out;
    }

    /** A part of a text: a whole text of the table, or one with other numbers; else itself. */
    private static String part(String s) {
        String whole = exact.get(s);
        if (whole != null) return whole;
        String shaped = byShape(s);
        return shaped != null ? shaped : s;
    }

    /** A known text with other numbers: its English with these numbers in their order; null if none. */
    private static String byShape(String s) {
        Matcher m = NUMBER.matcher(s);
        if (!m.find()) return null;
        String shape = templates.get(NUMBER.matcher(s).replaceAll("#"));
        if (shape == null) return null;
        List<String> numbers = new ArrayList<>();
        m.reset();
        while (m.find()) numbers.add(m.group());
        Matcher n = NUMBER.matcher(shape);
        StringBuffer out = new StringBuffer();
        int k = 0;
        while (n.find()) n.appendReplacement(out, Matcher.quoteReplacement(k < numbers.size() ? numbers.get(k++) : n.group()));
        n.appendTail(out);
        return out.toString();
    }
}
