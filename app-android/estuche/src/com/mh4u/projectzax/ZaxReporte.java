// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.app.Activity;
import android.content.ContentValues;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.text.InputType;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.PixelCopy;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * (0.0.5c, Zax: «encima de ayuda, reporte, para que el usuario describa; que mande una captura, opcional, y tengamos una
 * herramienta de dibujo para que recalque exactamente la descripción») A report: what happened, in the player's words and
 * of a kind; the scene as it was when the report opened (the game alone, without the menu), marked with a pen in three
 * colours and three widths if the player wants; the app's log. Saved in the app's folder (Reportes) and handed to Android's
 * «send» so it goes wherever the player chooses.
 */
final class ZaxReporte {
    private ZaxReporte() {}
    private static String L(String es, String en) { return ZaxLang.english() ? en : es; }
    private static final String[][] KINDS = {{"Error o cierre", "Error or crash"}, {"Gráficos", "Graphics"}, {"Controles o tacto", "Controls or touch"},
            {"Red", "Network"}, {"Sonido", "Sound"}, {"Sugerencia", "Suggestion"}, {"Otro", "Other"}};

    static void abrir(Activity a) {
        View root = a.getWindow().getDecorView();
        SurfaceView surface = find(root);
        if (surface == null || !surface.getHolder().getSurface().isValid() || surface.getWidth() <= 0) { show(a, null); return; }
        int w = Math.min(1280, surface.getWidth()), h = Math.max(1, Math.round((float) w * surface.getHeight() / surface.getWidth()));
        try {
            Bitmap pic = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            PixelCopy.request(surface, pic, r -> show(a, r == PixelCopy.SUCCESS ? pic : null), new Handler(Looper.getMainLooper()));
        } catch (IllegalArgumentException | OutOfMemoryError e) { show(a, null); }
    }
    /** (0.0.5c review) Whether a report is open (the menu's controller leaves it alone then). */
    static boolean abierto(Activity a) {
        FrameLayout host = a.findViewById(android.R.id.content);
        if (host == null) return false;
        for (int i = 0; i < host.getChildCount(); i++) if (host.getChildAt(i) instanceof Panel) return true;
        return false;
    }
    /** Back: the image browser first, then the report itself. False when no report is open. */
    static boolean cerrar(Activity a) {
        FrameLayout host = a.findViewById(android.R.id.content);
        if (host == null) return false;
        for (int i = host.getChildCount() - 1; i >= 0; i--) {
            if (!(host.getChildAt(i) instanceof Panel)) continue;
            Panel p = (Panel) host.getChildAt(i);
            if (p.picker != null) { ZaxInGamePicker k = p.picker; p.picker = null; k.release(); p.removeView(k); }
            else p.close();
            return true;
        }
        return false;
    }
    private static SurfaceView find(View v) {
        if (v instanceof SurfaceView) return (SurfaceView) v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            SurfaceView s = find(((ViewGroup) v).getChildAt(i)); if (s != null) return s;
        }
        return null;
    }
    private static void show(Activity a, Bitmap scene) {
        if (a.isFinishing()) return;
        FrameLayout host = a.findViewById(android.R.id.content);
        if (host == null) return;
        Panel p = new Panel(a, scene);
        host.addView(p, new FrameLayout.LayoutParams(-1, -1));
    }

    /** The scene with the player's strokes over it, in the picture's own pixels. */
    static final class Drawing extends View {
        static final class Stroke { final Path path = new Path(); final int color; final float width; Stroke(int c, float w) { color = c; width = w; } }
        Bitmap scene; final List<Stroke> strokes = new ArrayList<>(); final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Matrix fit = new Matrix(), back = new Matrix(); final RectF box = new RectF();
        int color = 0xffff2a2a; float width = 6; Stroke drawing; float lx, ly;
        final boolean inGame;  // (0.0.6) opened from the game (its scene can be taken) or from the launcher
        Drawing(Activity a, Bitmap scene) {
            super(a); this.scene = scene; inGame = find(a.getWindow().getDecorView()) != null;
            pen.setStyle(Paint.Style.STROKE); pen.setStrokeCap(Paint.Cap.ROUND); pen.setStrokeJoin(Paint.Join.ROUND);
        }
        void setScene(Bitmap b) { scene = b; strokes.clear(); onSizeChanged(getWidth(), getHeight(), 0, 0); invalidate(); }
        @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
            if (scene == null || w == 0) return;
            box.set(0, 0, w, h);
            fit.setRectToRect(new RectF(0, 0, scene.getWidth(), scene.getHeight()), box, Matrix.ScaleToFit.CENTER);
            fit.invert(back);
        }
        @Override protected void onDraw(Canvas c) {
            c.drawColor(0xff000000);
            if (scene == null) {
                Paint t = new Paint(Paint.ANTI_ALIAS_FLAG); t.setColor(0xffbdbdbd); t.setTextSize(14 * getResources().getDisplayMetrics().scaledDensity); t.setTextAlign(Paint.Align.CENTER);
                c.drawText(inGame ? L("Sin captura: sácala del juego o pon una imagen", "No screenshot: take it from the game or put an image")
                        : L("Sin captura: pon una imagen", "No screenshot: put an image"), getWidth() / 2f, getHeight() / 2f, t);
                Paint edge = new Paint(); edge.setStyle(Paint.Style.STROKE); edge.setColor(0xff6a6a6a); edge.setStrokeWidth(2);
                c.drawRect(1, 1, getWidth() - 1, getHeight() - 1, edge);
                return;
            }
            c.save(); c.concat(fit); c.drawBitmap(scene, 0, 0, null);
            for (Stroke s : strokes) { pen.setColor(s.color); pen.setStrokeWidth(s.width); c.drawPath(s.path, pen); }
            c.restore();
            Paint edge = new Paint(); edge.setStyle(Paint.Style.STROKE); edge.setColor(0xffffffff); edge.setStrokeWidth(2);
            c.drawRect(1, 1, getWidth() - 1, getHeight() - 1, edge);
        }
        @Override public boolean onTouchEvent(MotionEvent e) {
            if (scene == null || !isEnabled()) return false;
            float[] p = {e.getX(), e.getY()}; back.mapPoints(p);
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    getParent().requestDisallowInterceptTouchEvent(true);
                    float scale = scene.getWidth() / Math.max(1f, box.width());
                    drawing = new Stroke(color, width * Math.max(1f, scale * getResources().getDisplayMetrics().density));
                    drawing.path.moveTo(p[0], p[1]); drawing.path.lineTo(p[0] + .1f, p[1]); strokes.add(drawing); lx = p[0]; ly = p[1];
                    invalidate(); return true;
                case MotionEvent.ACTION_MOVE:
                    if (drawing == null) return false;
                    drawing.path.quadTo(lx, ly, (lx + p[0]) / 2, (ly + p[1]) / 2); lx = p[0]; ly = p[1]; invalidate(); return true;
                case MotionEvent.ACTION_UP: case MotionEvent.ACTION_CANCEL:
                    if (drawing != null) drawing.path.lineTo(p[0], p[1]);
                    drawing = null; invalidate(); return true;
            }
            return false;
        }
        Bitmap render() {
            Bitmap out = scene.copy(Bitmap.Config.ARGB_8888, true);
            Canvas c = new Canvas(out);
            for (Stroke s : strokes) { pen.setColor(s.color); pen.setStrokeWidth(s.width); c.drawPath(s.path, pen); }
            return out;
        }
    }

    private static final class Panel extends FrameLayout {
        final Activity game; Bitmap scene; Drawing drawing; ZaxInGamePicker picker; android.widget.Switch attachSwitch; EditText text; int kind = 0; boolean attach, log = true, wide;
        final List<Button> kindButtons = new ArrayList<>(), colorButtons = new ArrayList<>(), widthButtons = new ArrayList<>();
        LinearLayout left, right;
        Panel(Activity a, Bitmap scene) {
            super(a); game = a; this.scene = scene; attach = scene != null;
            setClickable(true); setBackgroundColor(0xe6000000);
            build();
        }
        int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }
        TextView label(String s, int size, int color) { TextView t = new TextView(game); t.setText(s); t.setTextSize(size); t.setTextColor(color); return t; }
        Button plate(String s, boolean main, View.OnClickListener l) {
            Button b = new Button(game); b.setAllCaps(false); b.setText(s); b.setTextSize(14); b.setMinWidth(0); b.setMinimumWidth(0);
            b.setMinHeight(0); b.setMinimumHeight(0); b.setPadding(dp(12), 0, dp(12), 0); b.setStateListAnimator(null); style(b, main); b.setOnClickListener(l); return b;
        }
        void style(Button b, boolean on) {
            android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable(); g.setCornerRadius(0);
            if (on) { g.setColor(0xffffffff); b.setTextColor(0xff000000); b.setTypeface(Typeface.DEFAULT_BOLD); }
            else { g.setColor(0xd0000000); g.setStroke(dp(1), 0xffcfcfcf); b.setTextColor(0xffffffff); b.setTypeface(Typeface.DEFAULT); }
            b.setBackground(g);
        }
        Switch toggle(String s, boolean on, java.util.function.Consumer<Boolean> set) {
            Switch w = new Switch(game); w.setText(s); w.setTextColor(0xffffffff); w.setTextSize(14); w.setChecked(on);
            int[][] st = {{android.R.attr.state_checked}, {}};
            w.setThumbTintList(new ColorStateList(st, new int[]{0xffffffff, 0xff8a8a8a}));
            w.setTrackTintList(new ColorStateList(st, new int[]{0xffffffff, 0xff000000}));
            w.setOnCheckedChangeListener((v, c) -> set.accept(c)); return w;
        }
        void build() {
            removeAllViews();
            LinearLayout page = new LinearLayout(game); page.setOrientation(LinearLayout.VERTICAL); page.setPadding(dp(16), dp(10), dp(16), dp(10));
            LinearLayout head = new LinearLayout(game); head.setGravity(Gravity.CENTER_VERTICAL);
            TextView badge = label("Z", 15, 0xff000000); badge.setBackgroundColor(0xffffffff); badge.setGravity(Gravity.CENTER); badge.setTypeface(Typeface.DEFAULT_BOLD);
            head.addView(badge, new LinearLayout.LayoutParams(dp(26), dp(26)));
            TextView title = label(L("Reporte para Zax", "Report for Zax"), 20, 0xffffffff); title.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
            title.setPadding(dp(10), 0, 0, 0);
            head.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
            head.addView(plate(L("Cancelar", "Cancel"), false, v -> close()), new LinearLayout.LayoutParams(-2, dp(34)));
            LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-2, dp(34)); sp.leftMargin = dp(8);
            head.addView(plate(L("Guardar y enviar", "Save and send"), true, v -> save()), sp);
            page.addView(head, new LinearLayout.LayoutParams(-1, -2));
            LinearLayout body = new LinearLayout(game); body.setPadding(0, dp(10), 0, 0);
            boolean narrow = getResources().getDisplayMetrics().widthPixels / getResources().getDisplayMetrics().density < 600;
            if (narrow) body.setOrientation(LinearLayout.VERTICAL);
            // the scene and the pen
            left = new LinearLayout(game); left.setOrientation(LinearLayout.VERTICAL);
            drawing = new Drawing(game, scene);
            // (0.0.5c, Zax: «en el apartado de la captura, que el usuario la ponga o la saque del juego») where the picture
            // comes from: the game's scene now, an image of the phone, or none
            LinearLayout source = new LinearLayout(game); source.setGravity(Gravity.CENTER_VERTICAL); source.setPadding(0, 0, 0, dp(8));
            // (0.0.6) from the launcher there is no game to take a picture of: that button only in the game
            final boolean inGame = find(game.getWindow().getDecorView()) != null;
            if (inGame) source.addView(plate(L("Sacar del juego", "Take from the game"), false, v -> retake()), new LinearLayout.LayoutParams(-2, dp(34)));
            LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-2, dp(34)); sl.leftMargin = inGame ? dp(6) : 0;
            source.addView(plate(L("Poner una imagen", "Put an image"), false, v -> pickImage()), sl);
            LinearLayout.LayoutParams ql = new LinearLayout.LayoutParams(-2, dp(34)); ql.leftMargin = dp(6);
            source.addView(plate(L("Quitar", "Remove"), false, v -> setScene(null)), ql);
            HorizontalScroll ss = new HorizontalScroll(game); ss.addView(source);
            left.addView(ss, new LinearLayout.LayoutParams(-1, -2));
            left.addView(drawing, new LinearLayout.LayoutParams(-1, 0, 1));
            LinearLayout tools = new LinearLayout(game); tools.setGravity(Gravity.CENTER_VERTICAL); tools.setPadding(0, dp(8), 0, 0);
            int[] colors = {0xffff2a2a, 0xffffffff, 0xff000000};
            String[][] names = {{"Rojo", "Red"}, {"Blanco", "White"}, {"Negro", "Black"}};
            for (int i = 0; i < 3; i++) {
                final int c = colors[i];
                Button b = plate("", false, v -> { drawing.color = c; marks(); });
                b.setContentDescription(L(names[i][0], names[i][1]));
                b.setTag(c); colorButtons.add(b);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(34), dp(34)); lp.rightMargin = dp(6);
                tools.addView(b, lp);
            }
            float[] widths = {3, 6, 11};
            String[][] wn = {{"Fino", "Thin"}, {"Medio", "Medium"}, {"Grueso", "Thick"}};
            for (int i = 0; i < 3; i++) {
                final float w = widths[i];
                Button b = plate(L(wn[i][0], wn[i][1]), false, v -> { drawing.width = w; marks(); });
                b.setTag(w); widthButtons.add(b);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, dp(34)); lp.rightMargin = dp(6);
                tools.addView(b, lp);
            }
            tools.addView(plate(L("Deshacer trazo", "Undo stroke"), false, v -> { if (!drawing.strokes.isEmpty()) { drawing.strokes.remove(drawing.strokes.size() - 1); drawing.invalidate(); } }),
                    new LinearLayout.LayoutParams(-2, dp(34)));
            LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-2, dp(34)); cl.leftMargin = dp(6);
            tools.addView(plate(L("Borrar trazos", "Clear strokes"), false, v -> { drawing.strokes.clear(); drawing.invalidate(); }), cl);
            tools.addView(plate(L("Ampliar", "Enlarge"), false, v -> { wide = !wide; layoutWide(); }), new LinearLayout.LayoutParams(cl));
            HorizontalScroll hs = new HorizontalScroll(game); hs.addView(tools);
            left.addView(hs, new LinearLayout.LayoutParams(-1, -2));
            attachSwitch = toggle(L("Adjuntar la imagen (con lo que marcaste)", "Attach the image (with your marks)"), attach, c -> attach = c);
            left.addView(attachSwitch, new LinearLayout.LayoutParams(-1, dp(40)));
            TextView tip = label(L("Dibuja con el dedo sobre la imagen para señalar justo dónde está el problema.",
                    "Draw with your finger on the image to point at exactly where the problem is."), 12, 0xffbdbdbd);
            left.addView(tip, new LinearLayout.LayoutParams(-1, -2));
            marks();
            // the words
            right = new LinearLayout(game); right.setOrientation(LinearLayout.VERTICAL);
            right.addView(label(L("¿De qué trata?", "What is it about?"), 13, 0xffdcdcdc), new LinearLayout.LayoutParams(-1, -2));
            FlowRow kinds = new FlowRow(game, dp(6));
            for (int i = 0; i < KINDS.length; i++) {
                final int k = i;
                Button b = plate(L(KINDS[i][0], KINDS[i][1]), i == kind, v -> { kind = k; for (int j = 0; j < kindButtons.size(); j++) style(kindButtons.get(j), j == kind); });
                kindButtons.add(b); kinds.addView(b, new ViewGroup.LayoutParams(-2, dp(32)));
            }
            right.addView(kinds, new LinearLayout.LayoutParams(-1, -2));
            TextView ask = label(L("Describe qué pasó: qué hacías, qué esperabas y qué salió. Cuanto más detalle, mejor.",
                    "Describe what happened: what you were doing, what you expected and what you got. The more detail, the better."), 13, 0xffdcdcdc);
            ask.setPadding(0, dp(10), 0, dp(4));
            right.addView(ask, new LinearLayout.LayoutParams(-1, -2));
            text = new EditText(game); text.setTextColor(0xffffffff); text.setHintTextColor(0xff8a8a8a); text.setTextSize(15);
            text.setHint(L("Ej.: en la forja, al tocar «Martillo» se elige otra fila…", "E.g.: at the forge, tapping «Hammer» picks another row…"));
            text.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            text.setGravity(Gravity.TOP | Gravity.START); text.setMinLines(4);
            text.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);
            android.graphics.drawable.GradientDrawable box = new android.graphics.drawable.GradientDrawable(); box.setCornerRadius(0);
            box.setColor(0xe0000000); box.setStroke(dp(1), 0xffffffff); text.setBackground(box); text.setPadding(dp(10), dp(8), dp(10), dp(8));
            right.addView(text, new LinearLayout.LayoutParams(-1, 0, 1));
            right.addView(toggle(L("Incluir el registro de la app (ayuda a encontrar el fallo)", "Include the app's log (helps find the fault)"), log, c -> log = c),
                    new LinearLayout.LayoutParams(-1, dp(40)));
            TextView where = label(L("Se guarda en la carpeta de la app (Reportes) y después eliges por dónde enviarlo.",
                    "It is saved in the app's folder (Reportes) and then you choose where to send it."), 12, 0xffbdbdbd);
            right.addView(where, new LinearLayout.LayoutParams(-1, -2));
            if (narrow) {
                body.addView(left, new LinearLayout.LayoutParams(-1, 0, 1));
                LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, 0, 1); rp.topMargin = dp(10); body.addView(right, rp);
            } else {
                body.addView(left, new LinearLayout.LayoutParams(0, -1, 1.15f));
                LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(0, -1, 1f); rp.leftMargin = dp(16); body.addView(right, rp);
            }
            page.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));
            addView(page, new FrameLayout.LayoutParams(-1, -1));
        }
        void setScene(Bitmap b) {
            // (0.0.5c review: no leaks) a picture replaced (taken again, another image) gives its memory back at once
            Bitmap old = scene;
            scene = b; drawing.setScene(b); attach = b != null;
            if (old != null && old != b && !old.isRecycled()) old.recycle();
            if (attachSwitch != null) { attachSwitch.setChecked(attach); attachSwitch.setEnabled(b != null); }
        }
        /** The game's scene as it is now (the game alone: this page is not in it). */
        void retake() {
            SurfaceView surface = find(game.getWindow().getDecorView());
            if (surface == null || !surface.getHolder().getSurface().isValid() || surface.getWidth() <= 0) {
                Toast.makeText(game, L("La escena todavía no tiene imagen.", "The scene has no picture yet."), Toast.LENGTH_SHORT).show(); return;
            }
            int w = Math.min(1280, surface.getWidth()), h = Math.max(1, Math.round((float) w * surface.getHeight() / surface.getWidth()));
            try {
                Bitmap pic = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                PixelCopy.request(surface, pic, r -> { if (r == PixelCopy.SUCCESS) setScene(pic); }, new Handler(Looper.getMainLooper()));
            } catch (IllegalArgumentException | OutOfMemoryError e) {
                Toast.makeText(game, L("No se pudo sacar la imagen del juego.", "Couldn't take the game's picture."), Toast.LENGTH_SHORT).show();
            }
        }
        /** An image of the phone, chosen in the port's own browser. */
        void pickImage() {
            if (picker != null) return;
            picker = new ZaxInGamePicker(game, "imagen", choice -> {
                ZaxInGamePicker p = picker; picker = null;
                if (p != null) { p.release(); removeView(p); }
                if (choice == null || choice.getBooleanExtra("directory", false)) return;
                String local = choice.getStringExtra("localPath"), uri = choice.getStringExtra("uri");
                new Thread(() -> {
                    Bitmap b = load(local, uri);
                    game.runOnUiThread(() -> {
                        if (b == null) Toast.makeText(game, L("No se pudo abrir esa imagen.", "Couldn't open that image."), Toast.LENGTH_SHORT).show();
                        else setScene(b);
                    });
                }, "zax-reporte-imagen").start();
            });
            addView(picker, new FrameLayout.LayoutParams(-1, -1));
        }
        Bitmap load(String local, String uri) {
            try {
                android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options(); o.inJustDecodeBounds = true;
                java.io.InputStream in = local != null ? new java.io.FileInputStream(local) : game.getContentResolver().openInputStream(Uri.parse(uri));
                if (in == null) return null;
                android.graphics.BitmapFactory.decodeStream(in, null, o); in.close();
                int sample = 1; while (o.outWidth / sample > 1600 || o.outHeight / sample > 1600) sample *= 2;
                o = new android.graphics.BitmapFactory.Options(); o.inSampleSize = sample;
                in = local != null ? new java.io.FileInputStream(local) : game.getContentResolver().openInputStream(Uri.parse(uri));
                if (in == null) return null;
                Bitmap b = android.graphics.BitmapFactory.decodeStream(in, null, o); in.close();
                return b == null ? null : b.copy(Bitmap.Config.ARGB_8888, false);
            } catch (Exception e) { return null; }
        }
        void layoutWide() {
            if (right == null) return;
            right.setVisibility(wide ? GONE : VISIBLE);
        }
        void marks() {
            for (Button b : colorButtons) {
                int c = (Integer) b.getTag();
                android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable(); g.setCornerRadius(0);
                g.setColor(c); g.setStroke(dp(c == drawing.color ? 3 : 1), c == drawing.color ? 0xffffffff : 0xff6a6a6a);
                if (c == 0xffffffff && c == drawing.color) g.setStroke(dp(3), 0xff8a8a8a);
                b.setBackground(g);
            }
            for (Button b : widthButtons) style(b, (Float) b.getTag() == drawing.width);
        }
        void close() {
            if (picker != null) { ZaxInGamePicker k = picker; picker = null; k.release(); }
            android.view.inputmethod.InputMethodManager im = (android.view.inputmethod.InputMethodManager) game.getSystemService(android.content.Context.INPUT_METHOD_SERVICE);
            if (im != null && text != null) im.hideSoftInputFromWindow(text.getWindowToken(), 0);
            if (getParent() instanceof ViewGroup) ((ViewGroup) getParent()).removeView(this);
            // (0.0.5c review) the scene's memory with the report gone (a copy was made before, for the one being sent)
            Bitmap s = scene; scene = null; drawing.scene = null;
            if (s != null && !s.isRecycled()) s.recycle();
        }
        void save() {
            String words = text.getText().toString().trim();
            if (words.isEmpty() && !(attach && scene != null)) {
                Toast.makeText(game, L("Escribe qué pasó o adjunta la captura marcada.", "Write what happened or attach the marked screenshot."), Toast.LENGTH_SHORT).show();
                return;
            }
            final Bitmap picture = attach && scene != null ? drawing.render() : null;
            final int k = kind; final boolean withLog = log;
            close();
            Toast.makeText(game, L("Zax: preparando tu reporte…", "Zax: preparing your report…"), Toast.LENGTH_SHORT).show();
            new Thread(() -> write(game, k, words, picture, withLog), "zax-reporte").start();
        }
    }

    private static String header(Activity a, int kind, String words) {
        StringBuilder b = new StringBuilder();
        b.append("MH4U-Project Zax · ").append(L("Reporte", "Report")).append('\n');
        b.append(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).format(new Date())).append('\n');
        String version = "?";
        try { version = a.getPackageManager().getPackageInfo(a.getPackageName(), 0).versionName; } catch (Exception ignored) {}
        b.append(L("Versión: ", "Version: ")).append(version).append('\n');
        b.append(L("Teléfono: ", "Phone: ")).append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
         .append(" · Android ").append(Build.VERSION.RELEASE).append(" (API ").append(Build.VERSION.SDK_INT).append(")\n");
        b.append(L("Idioma: ", "Language: ")).append(ZaxLang.english() ? "EN" : "ES").append('\n');
        b.append(L("Tipo: ", "Kind: ")).append(KINDS[kind][0]).append(" / ").append(KINDS[kind][1]).append('\n');
        try {
            b.append(L("Ajustes: ", "Settings: ")).append("fps_limit=").append(ZaxRadial.nativeRead("fps_limit"))
             .append(" fps_free=").append(ZaxRadial.nativeRead("fps_free")).append(" steady=").append(ZaxRadial.nativeRead("steady"))
             .append(" base=").append(ZaxRender.read("base")).append(" percent=").append(ZaxRender.read("percent"))
             .append(" dynamic=").append(ZaxRender.read("dynamic")).append('\n');
        } catch (Throwable ignored) {}
        b.append('\n').append(L("Descripción:", "Description:")).append('\n').append(words.isEmpty() ? "—" : words).append('\n');
        return b.toString();
    }
    private static void write(Activity a, int kind, String words, Bitmap picture, boolean withLog) {
        String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(new Date());
        String report = header(a, kind, words), logText = "";
        if (withLog) { try { logText = ZaxLogExport.text(a); } catch (IOException | RuntimeException ignored) {} }
        File dir = null; Uri image = null; String saved;
        try {
            File base = a.getExternalFilesDir(null);
            if (base == null) throw new IOException();
            dir = new File(new File(base, "Reportes"), "reporte-" + stamp);
            if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException();
            try (FileOutputStream o = new FileOutputStream(new File(dir, "reporte.txt"))) { o.write(report.getBytes(StandardCharsets.UTF_8)); }
            if (!logText.isEmpty()) try (FileOutputStream o = new FileOutputStream(new File(dir, "registro.txt"))) { o.write(logText.getBytes(StandardCharsets.UTF_8)); }
            if (picture != null) {
                try (FileOutputStream o = new FileOutputStream(new File(dir, "captura.png"))) { picture.compress(Bitmap.CompressFormat.PNG, 100, o); }
                image = publish(a, picture, "MH4U-Zax-reporte-" + stamp);
                picture.recycle();  // (0.0.5c review: the marked copy is written: its memory goes back now)
            }
            saved = L("Reporte guardado en Android/data/", "Report saved in Android/data/") + a.getPackageName() + "/files/Reportes/reporte-" + stamp;
        } catch (IOException | SecurityException e) {
            saved = L("No se pudo guardar el reporte en la carpeta de la app; se envía igual.", "The report couldn't be saved in the app's folder; it is sent anyway.");
        }
        String tail = logText.length() > 40000 ? logText.substring(logText.length() - 40000) : logText;
        final String message = report + (tail.isEmpty() ? "" : "\n— " + L("Registro (final)", "Log (end)") + " —\n" + tail);
        final Uri shot = image; final String note = saved;
        a.runOnUiThread(() -> {
            Toast.makeText(a, note, Toast.LENGTH_LONG).show();
            Intent send = new Intent(Intent.ACTION_SEND);
            send.putExtra(Intent.EXTRA_SUBJECT, "MH4U-Project Zax · " + L("Reporte", "Report") + " " + stamp);
            send.putExtra(Intent.EXTRA_TEXT, message);
            if (shot != null) { send.setType("image/png"); send.putExtra(Intent.EXTRA_STREAM, shot); send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION); }
            else send.setType("text/plain");
            try { a.startActivity(Intent.createChooser(send, L("Enviar el reporte", "Send the report"))); }
            catch (RuntimeException none) { ZaxLogExport.clip(a, message); Toast.makeText(a, L("Copiado: pégalo donde quieras.", "Copied: paste it wherever you like."), Toast.LENGTH_LONG).show(); }
        });
    }
    /** The marked screenshot in the phone's Pictures (MH4U-Project Zax/Reportes), so any app can receive it; null before Android 10. */
    private static Uri publish(Activity a, Bitmap picture, String name) {
        if (Build.VERSION.SDK_INT < 29) return null;
        try {
            ContentValues v = new ContentValues();
            v.put(MediaStore.Images.Media.DISPLAY_NAME, name + ".png");
            v.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
            v.put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/MH4U-Project Zax/Reportes");
            Uri uri = a.getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
            if (uri == null) return null;
            try (OutputStream o = a.getContentResolver().openOutputStream(uri)) { if (o == null || !picture.compress(Bitmap.CompressFormat.PNG, 100, o)) return null; }
            return uri;
        } catch (Exception e) { return null; }
    }

    /** A row that wraps its children onto more lines (the report's kinds). */
    static final class FlowRow extends ViewGroup {
        final int gap;
        FlowRow(Activity a, int gap) { super(a); this.gap = gap; }
        @Override protected void onMeasure(int ws, int hs) {
            int max = MeasureSpec.getSize(ws), x = 0, y = 0, line = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View c = getChildAt(i);
                c.measure(MeasureSpec.makeMeasureSpec(max, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(c.getLayoutParams().height, MeasureSpec.EXACTLY));
                if (x > 0 && x + c.getMeasuredWidth() > max) { x = 0; y += line + gap; line = 0; }
                x += c.getMeasuredWidth() + gap; line = Math.max(line, c.getMeasuredHeight());
            }
            setMeasuredDimension(max, y + line);
        }
        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int max = r - l, x = 0, y = 0, line = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View c = getChildAt(i);
                if (x > 0 && x + c.getMeasuredWidth() > max) { x = 0; y += line + gap; line = 0; }
                c.layout(x, y, x + c.getMeasuredWidth(), y + c.getMeasuredHeight());
                x += c.getMeasuredWidth() + gap; line = Math.max(line, c.getMeasuredHeight());
            }
        }
    }
    /** The pen's tools, scrolled sideways on a narrow screen. */
    static final class HorizontalScroll extends android.widget.HorizontalScrollView {
        HorizontalScroll(Activity a) { super(a); setHorizontalScrollBarEnabled(false); }
    }
}
