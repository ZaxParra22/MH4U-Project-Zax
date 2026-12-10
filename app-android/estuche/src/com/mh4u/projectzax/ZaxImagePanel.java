// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

/** Calibrates the renderer while the unoccluded part of the scene stays visible. */
final class ZaxImagePanel {
    private final ZaxMenuTheme theme;
    private static final int PREVIEW = 0, ORIGINAL = 1, SAVE = 2, RESTORE = 3;
    private static final int[] NEUTRAL = {0, 255, 100};
    private static final int[] MIN = {0, 191, 0}, MAX = {64, 255, 200};
    private static final String[] NAMES = {"Nivel negro", "Nivel blanco", "Brillo"};
    private final ZaxJuego activity;
    private final Dialog dialog;
    private final LinearLayout body;
    private final Chart chart;
    private final TextView status;
    private final SeekBar[] bars = new SeekBar[3];
    private final TextView[] labels = new TextView[3];
    private int[] current;
    private boolean adjusting, original;

    private static native int[] values();
    private static native boolean adjust(int black, int white, int light, int action);
    private static native int[] swatches();

    static void show(ZaxJuego activity) {
        // (0.5.0, Motor Zax 0.2.0) the picture's calibration came with 0.4.x's OpenGL screens: an engine without it
        // answers no values, and the panel says so instead of opening empty
        int[] hay;
        try { hay = values(); } catch (UnsatisfiedLinkError older) { hay = null; }
        if (hay == null || hay.length < 3) {
            android.widget.Toast.makeText(activity, ZaxLang.t("La calibración de la imagen todavía no está en este motor."),
                    android.widget.Toast.LENGTH_LONG).show();
            return;
        }
        new ZaxImagePanel(activity).open();
    }

    private ZaxImagePanel(ZaxJuego game) {
        activity = game;
        theme = ZaxMenuTheme.from(game);
        current = values();
        dialog = new Dialog(game, theme.dark ? android.R.style.Theme_Material_NoActionBar : android.R.style.Theme_Material_Light_NoActionBar);
        body = new LinearLayout(game);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(14), dp(8), dp(14), dp(8));
        body.setBackground(new ZaxPageFade());ZaxVeil.watch(body);  // (137: the game seen through, as every panel)
        TextView title = text("Calibrar imagen", 19);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        body.addView(title);
        chart = new Chart(game);
        body.addView(chart, -1, dp(30));
        for (int i = 0; i < bars.length; i++) addSlider(i);
        status = text("Distingue los cuadros más oscuros y los más claros.", 13);
        body.addView(status);

        LinearLayout buttons = new LinearLayout(game);
        Button compare = button("Ver original");
        compare.setContentDescription("Mantener para comparar. Con teclado, alternar vista original");
        compare.setOnTouchListener((v, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: compare.setPressed(true); compare(true); return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL: compare.setPressed(false); compare(false); return true;
                default: return true;
            }
        });
        compare.setOnClickListener(v -> compare(!original));
        Button reset = button("Restablecer");
        reset.setOnClickListener(v -> {
            current = NEUTRAL.clone();
            if (!apply(SAVE)) current = values();
            refresh();
        });
        Button close = button("Volver");
        close.setOnClickListener(v -> dialog.dismiss());
        for (Button b : new Button[]{compare, reset, close})
            buttons.addView(b, new LinearLayout.LayoutParams(0, dp(44), 1));
        body.addView(buttons);
        ScrollView scroller = new ScrollView(game);
        scroller.setFillViewport(false);
        scroller.addView(body);
        dialog.setContentView(scroller);
        dialog.setOnDismissListener(d -> apply(RESTORE));
        refresh();
    }

    private void open() {
        Window window = dialog.getWindow();
        if (window == null) return;
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        window.getDecorView().setSystemUiVisibility(activity.getWindow().getDecorView().getSystemUiVisibility());
        window.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        int width = activity.getWindow().getDecorView().getWidth();
        window.setLayout(Math.min(dp(420), Math.max(dp(215), Math.round(width * .48f))), -2);
        dialog.show();
    }
    private int dp(float value) { return Math.round(activity.getResources().getDisplayMetrics().density * value); }
    private TextView text(String value, int size) {
        TextView t = new TextView(activity); t.setTextColor(theme.foreground); t.setTextSize(size); t.setText(value); return t;
    }
    private Button button(String value) {
        Button b = new Button(activity, null, android.R.attr.borderlessButtonStyle);
        b.setBackground(new android.graphics.drawable.RippleDrawable(
            ColorStateList.valueOf(theme.ripple), null, new ColorDrawable(Color.WHITE)));
        b.setText(value); b.setAllCaps(false); b.setTextColor(theme.foreground); b.setTextSize(13); b.setPadding(0,0,0,0);
        return b;
    }
    private void addSlider(int i) {
        labels[i] = text("", 14); body.addView(labels[i]);
        SeekBar bar = bars[i] = new SeekBar(activity);
        bar.setMax(MAX[i] - MIN[i]); bar.setContentDescription(NAMES[i]);
        theme.tint(bar);
        body.addView(bar, -1, dp(34));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            private boolean dragging;
            @Override public void onStartTrackingTouch(SeekBar s) { dragging = true; }
            @Override public void onStopTrackingTouch(SeekBar s) {
                dragging = false;
                if (!apply(SAVE)) current = values();
                refresh();
            }
            @Override public void onProgressChanged(SeekBar s, int n, boolean fromUser) {
                if (!fromUser || adjusting) return;
                current[i] = MIN[i] + n;
                original = false;
                if (!apply(dragging ? PREVIEW : SAVE)) current = values();
                refresh();
            }
        });
    }
    private boolean apply(int action) {
        boolean ok = adjust(current[0], current[1], current[2], action);
        if (!ok) status.setText("No se pudo guardar la calibración.");
        return ok;
    }
    private void compare(boolean enabled) {
        original = enabled; apply(enabled ? ORIGINAL : PREVIEW); chart.refresh();
    }
    private void refresh() {
        adjusting = true;
        for (int i = 0; i < bars.length; i++) {
            bars[i].setProgress(current[i] - MIN[i]);
            labels[i].setText(NAMES[i] + "   " + (i == 2 ? (current[i] - 100) + " %" : current[i]));
        }
        adjusting = false;
        chart.refresh();
    }
    private static final class Chart extends View {
        private final Paint paint = new Paint();
        private int[] colors;
        Chart(Context context) {
            super(context); setContentDescription("Escala de grises de calibración, de negro a blanco");
        }
        void refresh() { colors = swatches(); invalidate(); }
        @Override protected void onDraw(Canvas canvas) {
            if (colors == null || colors.length == 0) return;
            for (int i = 0; i < colors.length; i++) {
                paint.setColor(colors[i]);
                canvas.drawRect(getWidth()*i/colors.length, 2, getWidth()*(i+1)/colors.length, getHeight()-2, paint);
            }
        }
    }
}
