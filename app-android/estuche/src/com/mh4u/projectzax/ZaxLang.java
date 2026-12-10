// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.content.Context;
import android.content.Intent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.EditText;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * (0.4.65, Zax: «cuando esté en inglés todo lo convierte en inglés, menú, interfaz, etc.») The language the launcher's
 * ES · EN chose, for every text of the app's own: the radial menu, its panels, the bar of the shaders, the notices and
 * the game screen's dialogs. The launcher keeps it (localStorage «zax-idioma») and gives it to the app (Estuche's
 * idiomaDelJuego): kept here in the app's preferences and handed to the game screen with its start (the "idioma" extra),
 * and to the engine for its own texts (mh4u-app.ini [Interface] Language, settings_spanish). In Spanish nothing here runs.
 *
 * The texts are written in Spanish where they are made; in English they are put in English where they are shown: a
 * view tree is watched ({@link #watch}: every text, hint and description of its TextViews, as the launcher's idioma.js
 * does with its page), and what is drawn by hand or said in a toast or a dialog passes through {@link #t}. The words are
 * ZaxLangTable's: a whole text, or the pieces of one made with numbers and names (the numbers kept, the pieces put in
 * English); a text it does not know stays as it is (the game's own names, the player's).
 */
public final class ZaxLang {
    private ZaxLang() {}

    static final String PREFS = "zax-idioma", KEY = "idioma", EXTRA = "idioma";
    private static volatile boolean english;
    private static volatile boolean known;
    private static final Map<String, String> cache = new LinkedHashMap<String, String>(256, .75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, String> eldest) { return size() > 768; }
    };

    /** The language kept by the launcher, read once (the game screen gives its extra first: {@link #from}). */
    public static void load(Context c) {
        if (known || c == null) return;
        english = "en".equals(c.getSharedPreferences(PREFS, 0).getString(KEY, ""));
        known = true;
    }

    /** The game screen's start: the launcher's choice in its extra (another process), kept for this process too. */
    static void from(Context c, Intent intent) {
        String lang = intent == null ? null : intent.getStringExtra(EXTRA);
        if (lang != null && (lang.equals("en") || lang.equals("es"))) choose(c, lang);
        else load(c);
    }

    /** The launcher's ES · EN: kept in the preferences ("en" or "es"). */
    public static void choose(Context c, String lang) {
        boolean en = "en".equals(lang);
        english = en;
        known = true;
        if (c != null) c.getSharedPreferences(PREFS, 0).edit().putString(KEY, en ? "en" : "es").apply();
        synchronized (cache) { cache.clear(); }
    }

    public static boolean english() { return english; }
    static String code() { return english ? "en" : "es"; }

    /** A text of the app's in the language chosen: itself in Spanish. */
    public static String t(String es) {
        if (!english || es == null || es.isEmpty()) return es;
        synchronized (cache) {
            String hit = cache.get(es);
            if (hit != null) return hit;
        }
        String out = translate(es);
        synchronized (cache) { cache.put(es, out); }
        return out;
    }

    public static CharSequence t(CharSequence es) {
        if (!english || es == null) return es;
        String s = es.toString(), out = t(s);
        return out.equals(s) ? es : out;
    }

    private static String translate(String s) { return ZaxLangWords.english(s); }

    // ── the engine's own texts ─────────────────────────────────────────────────────────────────────────────────────
    /**
     * The engine's texts (its notices, the credits' card, the controls' names) follow the language too: mh4u-app.ini's
     * [Interface] Language (settings_spanish), written before the engine reads its options (ZaxJuego, before SDL
     * starts it). An ini the engine already holds is changed through it ({@link #engineSync}).
     */
    static void engineFile(Context c) {
        if (!known || c == null) return;
        java.io.File dir = c.getExternalFilesDir(null);
        if (dir == null) dir = c.getFilesDir();
        java.io.File ini = new java.io.File(dir, "mh4u-app.ini");
        String want = english ? "en" : "es";
        List<String> lines = new ArrayList<>();
        try {
            if (ini.isFile()) lines.addAll(java.nio.file.Files.readAllLines(ini.toPath(), java.nio.charset.StandardCharsets.UTF_8));
        } catch (java.io.IOException | RuntimeException unreadable) {
            return;   // (an ini that can't be read is left to the engine)
        }
        boolean inside = false, done = false;
        int header = -1;
        for (int i = 0; i < lines.size() && !done; i++) {
            String line = lines.get(i).trim();
            if (line.startsWith("[") && line.endsWith("]")) {
                inside = line.substring(1, line.length() - 1).trim().equalsIgnoreCase("Interface");
                if (inside) header = i;
                continue;
            }
            int eq = line.indexOf('=');
            if (!inside || eq < 0 || line.startsWith("#") || line.startsWith(";")) continue;
            if (!line.substring(0, eq).trim().equalsIgnoreCase("Language")) continue;
            if (line.substring(eq + 1).trim().equalsIgnoreCase(want)) return;   // (already so)
            lines.set(i, "Language = " + want);
            done = true;
        }
        if (!done) {
            if (header >= 0) lines.add(header + 1, "Language = " + want);
            else { if (!lines.isEmpty()) lines.add(""); lines.add("[Interface]"); lines.add("Language = " + want); }
        }
        java.io.File tmp = new java.io.File(dir, "mh4u-app.ini.idioma");
        try {
            java.nio.file.Files.write(tmp.toPath(), lines, java.nio.charset.StandardCharsets.UTF_8);
            if (!tmp.renameTo(ini)) {
                java.nio.file.Files.copy(tmp.toPath(), ini.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                tmp.delete();
            }
        } catch (java.io.IOException | RuntimeException unwritable) {
            tmp.delete();
        }
    }

    private static boolean engineSet;
    /** The engine running (the game screen's poll): its language the chosen one, once. */
    static void engineSync() {
        if (engineSet || !known) return;
        try {
            int now = ZaxRender.read("ui_language");
            if (now < 0) return;   // (the engine is not there yet)
            int want = english ? 1 : 2;
            if (now == want || ZaxRender.write("ui_language", want)) engineSet = true;
        } catch (UnsatisfiedLinkError older) {
            engineSet = true;
        }
    }

    // ── the views ─────────────────────────────────────────────────────────────────────────────────────────────────
    private static final WeakHashMap<View, String> seen = new WeakHashMap<>(), seenHint = new WeakHashMap<>(),
            seenSaid = new WeakHashMap<>();
    private static final WeakHashMap<View, Boolean> kept = new WeakHashMap<>(), watched = new WeakHashMap<>();

    /** A view whose texts are the player's or the game's (names, files): left as they are. */
    static void keep(View v) { if (v != null) kept.put(v, Boolean.TRUE); }

    /** In English, the texts of `root` and of what comes into it put in English, now and at each of its layouts. */
    static void watch(View root) {
        if (!english || root == null || watched.containsKey(root)) return;
        watched.put(root, Boolean.TRUE);
        ViewTreeObserver.OnGlobalLayoutListener again = () -> tree(root);
        root.getViewTreeObserver().addOnGlobalLayoutListener(again);
        tree(root);
    }

    /** Once, now (a dialog's window, a popup). */
    static void tree(View v) {
        if (!english || v == null || kept.containsKey(v)) return;
        CharSequence said = v.getContentDescription();
        if (said != null && said.length() > 0) {
            String now = said.toString();
            if (!now.equals(seenSaid.get(v))) {
                String out = t(now);
                seenSaid.put(v, out);
                if (!out.equals(now)) v.setContentDescription(out);
            }
        }
        if (v instanceof TextView) {
            TextView text = (TextView) v;
            if (!(v instanceof EditText)) {
                CharSequence shown = text.getText();
                if (shown != null && shown.length() > 0) {
                    String now = shown.toString();
                    if (!now.equals(seen.get(v))) {
                        String out = t(now);
                        seen.put(v, out);
                        if (!out.equals(now)) text.setText(out);
                    }
                }
            }
            CharSequence hint = text.getHint();
            if (hint != null && hint.length() > 0) {
                String now = hint.toString();
                if (!now.equals(seenHint.get(v))) {
                    String out = t(now);
                    seenHint.put(v, out);
                    if (!out.equals(now)) text.setHint(out);
                }
            }
        }
        if (v instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) v;
            for (int i = 0; i < group.getChildCount(); i++) tree(group.getChildAt(i));
        }
    }

    /** A dialog just shown: its window's texts. */
    static void dialog(android.app.Dialog d) {
        if (!english || d == null || d.getWindow() == null) return;
        watch(d.getWindow().getDecorView());
    }
}
