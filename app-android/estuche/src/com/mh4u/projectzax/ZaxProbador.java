// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.app.Activity;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * (0.0.5c, Zax: «en mando, poner probar mando para ver el probador; ampliemos esa parte, que sea directo, limpio, sin
 * depender del otro espacio») The controller's tester on a screen of its own: what is connected (name, battery, how), the
 * live tester big (every button, trigger and stick lights as it is used, and what it does in the game), and the four
 * things to do from it. While it is open the game gets nothing from the controller.
 */
final class ZaxProbador extends FrameLayout {
    private static String L(String es, String en) { return ZaxLang.english() ? en : es; }
    private static ZaxProbador abierto;
    private final Activity game; private final ZaxControlPages.Prueba prueba; private final TextView estado;
    private final Runnable vigila = new Runnable() { public void run() { if (abierto == ZaxProbador.this) { refrescar(); postDelayed(this, 1000); } } };

    static void abrir(Activity a) {
        cerrar(a);
        ZaxRadial r = ZaxRadial.live; if (r != null) r.dismiss();
        FrameLayout host = a.findViewById(android.R.id.content);
        if (host == null) return;
        abierto = new ZaxProbador(a);
        host.addView(abierto, new FrameLayout.LayoutParams(-1, -1));
        ZaxMotorControls.syncVisibility(a, true);
    }
    static boolean cerrar(Activity a) {
        ZaxProbador p = abierto;
        if (p == null) return false;
        abierto = null;
        if (p.getParent() instanceof ViewGroup) ((ViewGroup) p.getParent()).removeView(p);
        ZaxMotorControls.syncVisibility(a, false);
        return true;
    }
    // (0.0.5c review: no leaks) gone from the window by any way (the game's screen closed): its watch stops and the static
    // reference is let go, so neither keeps the game's screen alive
    @Override protected void onDetachedFromWindow() {
        removeCallbacks(vigila);
        if (abierto == this) abierto = null;
        super.onDetachedFromWindow();
    }
    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }
    private Button boton(String t, boolean main, View.OnClickListener l) {
        Button b = new Button(game); b.setAllCaps(false); b.setText(t); b.setTextSize(15); b.setMinWidth(0); b.setMinimumWidth(0);
        b.setMinHeight(0); b.setMinimumHeight(0); b.setPadding(dp(14), 0, dp(14), 0); b.setStateListAnimator(null);
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable(); g.setCornerRadius(0);
        if (main) { g.setColor(0xffffffff); b.setTextColor(0xff000000); b.setTypeface(Typeface.DEFAULT_BOLD); }
        else { g.setColor(0xff080808); g.setStroke(dp(1), 0xffffffff); b.setTextColor(0xffffffff); }
        b.setBackground(g); b.setOnClickListener(v -> { ZaxDeviceSettings.feedback(v); l.onClick(v); }); return b;
    }
    private ZaxProbador(Activity a) {
        super(a); game = a; setClickable(true); setBackgroundColor(0xf00a0a0a);
        LinearLayout page = new LinearLayout(a); page.setOrientation(LinearLayout.VERTICAL); page.setPadding(dp(20), dp(12), dp(20), dp(12));
        LinearLayout head = new LinearLayout(a); head.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout titulos = new LinearLayout(a); titulos.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(a); t.setText(L("Probar mando", "Test the controller")); t.setTextColor(0xffffffff); t.setTextSize(22);
        t.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
        estado = new TextView(a); estado.setTextColor(0xffcfcfcf); estado.setTextSize(14);
        titulos.addView(t); titulos.addView(estado);
        head.addView(titulos, new LinearLayout.LayoutParams(0, -2, 1));
        head.addView(boton(L("Volver", "Back"), false, v -> cerrar(game)), new LinearLayout.LayoutParams(-2, dp(40)));
        page.addView(head, new LinearLayout.LayoutParams(-1, -2));
        prueba = new ZaxControlPages.Prueba(a);
        LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(-1, 0, 1); pl.topMargin = dp(10); pl.bottomMargin = dp(10);
        page.addView(prueba, pl);
        LinearLayout acciones = new LinearLayout(a);
        String[] t4 = {L("Ajustar automáticamente", "Tune automatically"), L("Probar vibración", "Test vibration"),
                L("Asignar botones ›", "Assign buttons ›"), L("Ajuste a mano ›", "Manual tuning ›")};
        View.OnClickListener[] l4 = {
            v -> { ZaxMandos.set(game, "auto", 1); prueba.calibrar(); },
            v -> ZaxMandos.vibrar(300),
            v -> { cerrar(game); ZaxControlScreen.show(game, "gamepad_map"); },
            v -> { cerrar(game); ZaxControlScreen.show(game, "gamepad_manual"); }};
        for (int i = 0; i < 4; i++) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(46), 1); if (i > 0) lp.leftMargin = dp(10);
            acciones.addView(boton(t4[i], i == 0, l4[i]), lp);
        }
        page.addView(acciones, new LinearLayout.LayoutParams(-1, -2));
        TextView nota = new TextView(a); nota.setTextColor(0xffbdbdbd); nota.setTextSize(13); nota.setPadding(0, dp(8), 0, 0);
        nota.setText(L("Pulsa cualquier botón o mueve las palancas: se encienden aquí, con lo que hacen en el juego. Mientras pruebas, el juego no recibe nada del mando. «Ajustar automáticamente» te pide dejar las palancas quietas y luego girarlas.",
                "Press any button or move the sticks: they light up here, with what they do in the game. While testing, the game gets nothing from the controller. «Tune automatically» asks you to leave the sticks still, then spin them."));
        page.addView(nota, new LinearLayout.LayoutParams(-1, -2));
        addView(page, new FrameLayout.LayoutParams(-1, -1));
        refrescar(); postDelayed(vigila, 1000);
    }
    private void refrescar() {
        float[] v = ZaxMandos.vivo();
        if (v == null || v[0] == 0) { estado.setText(L("Ningún mando conectado. Conecta uno por Bluetooth o cable.", "No controller connected. Connect one by Bluetooth or cable.")); return; }
        String n = ZaxMandos.nombre(); if (n.isEmpty()) n = L("Mando", "Controller");
        int fam = ZaxMandos.familia(game, v);
        String tipo = fam == ZaxMandos.SIMB_PS ? "PlayStation" : fam == ZaxMandos.SIMB_XBOX ? "Xbox" : fam == ZaxMandos.SIMB_NINTENDO ? "Nintendo" : L("genérico", "generic");
        estado.setText(n + " · " + tipo + (v[38] >= 0 ? " · " + L("batería ", "battery ") + (int) v[38] + " %" : "")
                + (v[0] > 1 ? " · " + (int) v[0] + L(" conectados", " connected") : ""));
    }
}
