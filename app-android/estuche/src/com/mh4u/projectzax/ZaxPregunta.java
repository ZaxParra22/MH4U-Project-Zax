// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;

/**
 * (0.0.7 prueba 427, Zax: «en el menú encima de reporte y asistente de ajustes salir, reiniciar; al salir salga una
 * notificación ¿estás seguro, guardaste tu partida?… reiniciar cuando se restaura la partida un aviso para que cargue y
 * también con las texturas») A question over the game with two answers, and the two ways out of the game: Salir (the
 * whole app closes) and Reiniciar (the game closes and the launcher opens it again by itself).
 * The game runs in its own process (:motor): it leaves a mark in the app's files and ends; the launcher reads the mark
 * when the game comes back (MainActivity.onActivityResult) and closes the app or opens the game again.
 */
final class ZaxPregunta {
    private static final String TAG = "zax.pregunta";
    static final String MARCA = "zax-salida.txt";
    private ZaxPregunta() {}
    private static String L(String es, String en) { return ZaxLang.english() ? en : es; }

    // ───────────── the ways out ─────────────
    static void preguntarSalir(Activity a) {
        mostrar(a, L("¿Seguro que quieres salir?", "Are you sure you want to leave?"),
                L("¿Guardaste tu partida? Lo que no hayas guardado se perderá.", "Did you save your game? Whatever you didn't save will be lost."),
                L("Cancelar", "Cancel"), L("Salir", "Leave"), () -> terminar(a, "salir"));
    }
    static void preguntarReiniciar(Activity a) {
        mostrar(a, L("¿Reiniciar el juego?", "Restart the game?"),
                L("¿Guardaste tu partida? Lo que no hayas guardado se perderá. El juego se cierra y vuelve a abrir solo.",
                  "Did you save your game? Whatever you didn't save will be lost. The game closes and opens again by itself."),
                L("Cancelar", "Cancel"), L("Reiniciar", "Restart"), () -> terminar(a, "reiniciar"));
    }
    /** After «Restaurar» or a change of texture packs: what will load, and the way to load it now. */
    static void avisarReinicio(Activity a, String titulo, String texto) {
        if (!(a instanceof ZaxJuego)) return;  // (from the launcher the game starts fresh anyway)
        mostrar(a, titulo, texto, L("Más tarde", "Later"), L("Reiniciar ahora", "Restart now"), () -> terminar(a, "reiniciar"));
    }
    private static void terminar(Activity a, String como) {
        try { ZaxPackFiles.writeAtomic(new File(a.getFilesDir(), MARCA), como); } catch (Exception ignored) {}
        try { ZaxRespaldoAjustes.respaldar(a); } catch (RuntimeException ignored) {}
        a.setResult(Activity.RESULT_FIRST_USER + 1);
        a.finish();
        // the engine does not end with the activity: its process goes, a moment after the launcher has the answer
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(
                () -> android.os.Process.killProcess(android.os.Process.myPid()), 450);
    }
    /** In the launcher: what the game asked when it ended ("salir", "reiniciar" or ""), read once. */
    static String leerMarca(Context c) {
        File f = new File(c.getFilesDir(), MARCA);
        if (!f.isFile()) return "";
        String s = "";
        try { s = new String(java.nio.file.Files.readAllBytes(f.toPath()), java.nio.charset.StandardCharsets.UTF_8).trim(); }
        catch (Exception ignored) {}
        //noinspection ResultOfMethodCallIgnored
        f.delete();
        return s;
    }

    // ───────────── the question ─────────────
    static boolean abierta(Activity a) { ViewGroup r = a.findViewById(android.R.id.content); return r != null && r.findViewWithTag(TAG) != null; }
    /** With a controller: confirm is the main answer, back cancels. */
    static void confirmar(Activity a) { Capa c = capa(a); if (c != null) c.si.run(); }
    static boolean cerrar(Activity a) { Capa c = capa(a); if (c == null) return false; c.quitar(); return true; }
    private static Capa capa(Activity a) {
        ViewGroup r = a.findViewById(android.R.id.content); View v = r == null ? null : r.findViewWithTag(TAG);
        return v instanceof Capa ? (Capa) v : null;
    }
    static void mostrar(Activity a, String titulo, String texto, String no, String si, Runnable hacer) {
        if (a == null || a.isFinishing()) return;
        a.runOnUiThread(() -> {
            ViewGroup root = a.findViewById(android.R.id.content);
            if (root == null) return;
            View old = root.findViewWithTag(TAG); if (old != null) root.removeView(old);
            Capa c = new Capa(a, titulo, texto, no, si, hacer);
            root.addView(c, new FrameLayout.LayoutParams(-1, -1));
            c.setAlpha(0f); c.animate().alpha(1f).setDuration(140).start();
        });
    }
    private static final class Capa extends FrameLayout {
        final Runnable si;
        Capa(Activity a, String titulo, String texto, String no, String siTexto, Runnable hacer) {
            super(a);
            float d = a.getResources().getDisplayMetrics().density;
            setTag(TAG); setClickable(true); setBackgroundColor(0xb0000000);
            si = () -> { quitar(); hacer.run(); };
            LinearLayout card = new LinearLayout(a); card.setOrientation(LinearLayout.VERTICAL); card.setClickable(true);
            android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
            g.setColor(0xf5000000); g.setStroke(Math.round(2 * d), Color.WHITE); card.setBackground(g);
            int p = Math.round(22 * d); card.setPadding(p, Math.round(18 * d), p, Math.round(18 * d));
            TextView t = new TextView(a); t.setText(titulo); t.setTextSize(21); t.setTextColor(Color.WHITE);
            t.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
            card.addView(t, new LinearLayout.LayoutParams(-1, -2));
            TextView s = new TextView(a); s.setText(texto); s.setTextSize(15); s.setTextColor(0xffd2d2d2);
            s.setPadding(0, Math.round(8 * d), 0, 0); card.addView(s, new LinearLayout.LayoutParams(-1, -2));
            LinearLayout fila = new LinearLayout(a); fila.setPadding(0, Math.round(18 * d), 0, 0);
            fila.addView(new ZaxBotonVivo(a, no, null, false, this::quitar), new LinearLayout.LayoutParams(0, Math.round(48 * d), 1));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, Math.round(48 * d), 1); lp.leftMargin = Math.round(10 * d);
            fila.addView(new ZaxBotonVivo(a, siTexto, null, true, si), lp);
            card.addView(fila, new LinearLayout.LayoutParams(-1, -2));
            int w = Math.min(Math.round(540 * d), a.getResources().getDisplayMetrics().widthPixels - Math.round(32 * d));
            addView(card, new LayoutParams(w, -2, Gravity.CENTER));
        }
        void quitar() { ViewGroup p = (ViewGroup) getParent(); if (p != null) p.removeView(this); }
    }
}
