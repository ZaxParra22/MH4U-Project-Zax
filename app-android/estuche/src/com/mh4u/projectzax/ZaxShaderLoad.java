// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.annotation.SuppressLint;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.JavascriptInterface;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

/**
 * (0.4.41) The loading screen after Play: while the engine compiles the list of the shaders the earlier sessions used,
 * this screen in the style of «Archivos del juego» (the same archivo.css and explorador.css, frame, brand, steps and bar:
 * assets/carga-shaders.html) shows how far it is, and «Jugar ya» lets the game go on at once. The proposal:
 * docs/propuestas/2026-11-24-carga-de-shaders.png.
 *
 * (0.4.41 r2) The game runs in its own process («:motor», the manifest), and the launcher's process keeps its WebView
 * open meanwhile: a WebView here with the same data folder made Android stop the game at Play («Using WebView from more
 * than one process at once with the same data directory is not supported»). This process has its own folder now.
 *
 * (0.4.41 r3) The screen comes up only once the engine has read its list and is compiling it (the game's first draw):
 * nothing of the engine's start is covered. The game waits only while the screen says it is up (screenShown: the engine
 * holds the game's clock then, zax_shader_load.h), and whatever closes it lets the game go on. It closes by itself when
 * the list is done, with «Jugar ya» or the back key, and when the list stops moving for {@link #STALL_MS} with nothing
 * being built (a driver at work on an ubershader is not stuck: after an update an Adreno took 50 s over the first one):
 * the rest then compiles behind the game, as before 0.4.41.
 *
 * (0.4.53, Zax: «un botón precargar shaders y se haga el proceso sin ejecutar el juego») The launcher's «Precargar
 * shaders» opens the game screen with no game: the engine only compiles the list (zax_shader_load.h, Preload). This same
 * screen is then up from the first moment ({@link #attachPreload}), its button stops the list instead of going on to a
 * game, and it stays until the engine ends and the screen closes with it; the launcher says how it went.
 *
 * (0.4.59, Zax: «al presionar jugar no quiero que me salga la carga de shaders, solo cuando se presione el botón; si pasa
 * una lectura que aparezca un indicador textual sin salir del juego, sencillo, en una esquina inferior») After Play the
 * screen no longer comes up: the game is not held, and while the engine reads its list a line of text in the lower left
 * corner says how far it is («Shaders 12 %»), and goes away when the list is done. The screen is only «Precargar
 * shaders»'s now.
 *
 * (0.4.60, Zax: «esa parte que malogra al inicio de cargar shaders») With the game not held, the first seconds after
 * Play ran while the list was still compiling: a picture with draws left out is not shown (the last whole one stands
 * in), so the start froze and jumped while the game went on under it. The corner's line now holds the game as the
 * screen did (screenShown: the engine stops the game's clock while the list compiles, and lets it go when the list is
 * done), with no screen over it: the game's own picture, still, and «Shaders N %» in the corner. A tap on the line (it
 * says so after a while) or the back key lets the game go on at once; the list stopped for {@link #STALL_MS} too.
 *
 * (0.4.64, Zax: «que la carga de shader empiece con el juego ejecutado sin tener que esperar a que cargue, que sea en
 * tiempo real») The game is no longer held: it runs from Play on while the list compiles behind it, and a thin bar along
 * the bottom edge says how far the list is, the percent at its end (Zax: «solo la c», the «C» of
 * 2026-11-27-sombras-y-carga.png, as it was proposed). What 0.4.60 held the game for is the engine's to smooth now: a picture with a big draw
 * still waiting for its pipeline is held at most 50 ms (NativeGpu's HoldIncomplete), the draws the scene needs go before
 * the rest of the list (PipelineProvider::Hurry), and the list's workers run below the game's threads. The bar takes no
 * touch (the game under it gets them all) and goes when the list is done, or after {@link #STALL_MS} with nothing built.
 */
final class ZaxShaderLoad {
    private ZaxShaderLoad() {}

    private static native int[] state();
    private static final long PRELOADED_WAIT_MS = 6000;
    private static native void playNow();
    private static native void screenShown(boolean up);

    private static final String TAG = "ZaxShaderLoad";
    private static final String PAGE = "file:///android_asset/carga-shaders.html";
    private static final long LOOK_MS = 200;        // how often it looks before the screen is up
    private static final long NO_LIST_MS = 180000;  // no list read this long after Play: no screen this session
    private static final long STALL_MS = 20000;     // nothing built nor being built this long: the game goes on

    private static ZaxJuego game;
    private static WebView view;
    private static View badge;   // (0.4.59) the corner's line after Play; (0.4.64) the bar along the top edge
    private static EdgeBar bar;
    private static boolean up, done;
    private static boolean preload;   // (0.4.53) «Precargar shaders»: no game under the screen
    private static long attachedAt, movedAt, badgeAt;
    private static int lastProgress = -1;
    private static final Handler main = new Handler(Looper.getMainLooper());

    /** (0.4.53) «Precargar shaders»: the screen at once, over nothing; it goes away with the activity. */
    static void attachPreload(ZaxJuego activity) {
        preload = true;
        game = activity;
        done = false;
        attachedAt = SystemClock.uptimeMillis();
        show();
        if (view != null) main.postDelayed(ZaxShaderLoad::look, 500);
    }

    /** Called once by the game screen as it opens. It only watches until the engine has its list. */
    static void attach(ZaxJuego activity) {
        preload = false;
        int[] first = read();
        if (first == null || first[6] == 1) return;   // (no engine for it, or nothing to wait for any more)
        game = activity;
        done = false;
        attachedAt = SystemClock.uptimeMillis();
        main.postDelayed(ZaxShaderLoad::look, LOOK_MS);
    }

    /** The back key while it shows: the same as «Jugar ya». */
    static boolean back() {
        if (preload) { goOn("the back key"); return true; }  // (0.4.53: with or without its page, the list is stopped)
        // (0.4.60: the back key let the held game go on; 0.4.64: nothing is held, so the key is the game's and the port's)
        if (view == null) return false;
        goOn("the back key");
        return true;
    }

    private static int[] read() {
        try {
            int[] s = state();
            return s != null && s.length >= 8 ? s : null;
        } catch (UnsatisfiedLinkError older) {
            return null;
        }
    }

    /** [0] started, [1] compiling, [2] done, [3] total, [4] loaded, [5] generated, [6] finished, [7] frames shown;
     *  with an engine of 0.4.41 r3 also [8] the list's ubershaders, [9] those built, [10] builds under way. */
    private static void look() {
        if (done || game == null || game.isFinishing()) { finish(); return; }
        if (preload) {   // (nothing to decide here: the page shows how far it is, the engine ends the screen)
            main.postDelayed(ZaxShaderLoad::look, 500);
            return;
        }
        int[] s = read();
        if (s == null || s[6] == 1) { finish(); return; }
        long now = SystemClock.uptimeMillis();
        if (s[0] == 1 && s[1] == 1) {   // (0.4.59) reading its list: the corner's line; (0.4.60) the game waits under it
            // (0.2.0-beta 135, Zax: after «Precargar shaders» «vuelve la barra») with a good preload the list comes out
            // of the driver's blob in a few seconds: the bar shows only if it is still at it after PRELOADED_WAIT_MS
            if (badge == null && s.length >= 14 && s[13] > 0 && now - attachedAt < PRELOADED_WAIT_MS) {
                main.postDelayed(ZaxShaderLoad::look, 250);
                return;
            }
            showBadge(s, now);
            if (badge != null && !up) {
                up = true;   // (0.4.64: the line is up; the game is not held, screenShown stays false)
                movedAt = now;
                lastProgress = -1;
                Log.i(TAG, "the shaders compile behind the game (real time), the bar says how far");
            }
            if (up) {
                int progress = s[2] + s[4] + s[5] + (s.length >= 11 ? s[9] : 0);
                boolean working = s.length >= 11 && s[10] > 0;
                if (progress != lastProgress || working) { lastProgress = progress; movedAt = now; }
                else if (now - movedAt > STALL_MS) { goOn("nothing built for " + STALL_MS / 1000 + " s"); return; }
            }
            main.postDelayed(ZaxShaderLoad::look, 250);
            return;
        }
        if (badge != null && s[0] == 1 && s[1] == 0) { finish(); return; }   // (the list is done: the bar goes)
        if (view == null) {
            if (s[0] == 1 && s[1] == 0) { finish(); return; }        // (no list, or done before it was needed)
            if (now - attachedAt > NO_LIST_MS) {
                Log.w(TAG, "no shader list after " + NO_LIST_MS / 1000 + " s: no loading screen");
                finish();
                return;
            }
        } else if (up) {
            int progress = s[2] + s[4] + s[5] + (s.length >= 11 ? s[9] : 0);
            boolean working = s.length >= 11 && s[10] > 0;
            if (progress != lastProgress || working) { lastProgress = progress; movedAt = now; }
            else if (now - movedAt > STALL_MS) { goOn("nothing built for " + STALL_MS / 1000 + " s"); return; }
        }
        main.postDelayed(ZaxShaderLoad::look, view == null ? LOOK_MS : 500);
    }

    /** The game's own data folder for WebView: once per process, before the first WebView. */
    private static boolean folderSet;
    private static void ownFolder() {
        if (folderSet) return;
        folderSet = true;
        try {
            WebView.setDataDirectorySuffix("motor");
        } catch (IllegalStateException alreadyStarted) {   // (a WebView of this process came first: it has its folder)
            Log.w(TAG, "WebView already started in the game's process");
        }
    }

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    private static void show() {
        boolean dark = true;  // (135: the dark theme only)
        try {
            ownFolder();
            WebView web = new WebView(game);
            view = web;
            web.setBackgroundColor(dark ? 0xff080808 : 0xffffffff);
            web.getSettings().setJavaScriptEnabled(true);
            web.getSettings().setAllowContentAccess(false);
            web.getSettings().setAllowFileAccess(false);
            web.getSettings().setAllowFileAccessFromFileURLs(false);
            web.getSettings().setAllowUniversalAccessFromFileURLs(false);
            web.getSettings().setBlockNetworkLoads(true);
            web.getSettings().setSupportMultipleWindows(false);
            web.setWebViewClient(new WebViewClient() {
                @Override public void onPageFinished(WebView v, String url) {
                    if (view != v || up) return;
                    up = true;                                 // (drawn over the game: now the game may wait)
                    movedAt = SystemClock.uptimeMillis();
                    try { screenShown(true); } catch (UnsatisfiedLinkError ignored) {}
                }
                @Override public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail detail) {
                    // (the page's renderer died: without this Android would stop the game too)
                    if (view == v && !preload) goOn("its page stopped");
                    return true;   // (the list alone goes on without its page: the launcher says how it ended)
                }
            });
            web.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
            web.addJavascriptInterface(new Bridge(dark), "zaxCarga");
            game.addContentView(web, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
            web.loadUrl(PAGE);
            lastProgress = -1;
        } catch (RuntimeException failure) {          // (no WebView on this phone, or it refused to start)
            Log.w(TAG, "the loading screen could not be shown: the game goes on", failure);
            close();
        }
    }

    /** The game goes on now: the engine lets the clock run and the screen goes away. */
    private static void goOn(String why) {
        if (preload) {   // (0.4.53) the list alone: stop it; the screen stays until the engine has ended
            Log.i(TAG, "the list is stopped: " + why);
            try { playNow(); } catch (UnsatisfiedLinkError ignored) {}
            return;
        }
        Log.i(TAG, "the game goes on: " + why);
        try { playNow(); } catch (UnsatisfiedLinkError ignored) {}
        finish();
    }

    /** (0.4.64, Zax: «solo la c») The list's progress as a thin bar along the bottom edge over the game: a faint track, the
     *  part as far as the list is built (built of the list, as the page counts it), and at its right end «Sombreadores N %»
     *  on a dark plate. It takes no touch. (0.4.65, Zax chose «B · polvo dorado» of propuesta-carga-dorada.mp4: «quiero que
     *  la carga de shaders tenga animación de partículas sutil, y que sea de color dorado») golden, with fine motes over
     *  what is built, drawn at 30 a second while it is up (a handful of sprites: nothing for the game's threads). */
    private static void showBadge(int[] s, long now) {
        if (game == null) return;
        if (badge == null) {
            float dp = game.getResources().getDisplayMetrics().density;
            EdgeBar b = new EdgeBar(game, dp);
            FrameLayout.LayoutParams where = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    (int) (64 * dp), android.view.Gravity.BOTTOM);
            try {
                game.addContentView(b, where);
                badge = b;
                bar = b;
                badgeAt = now;
            } catch (RuntimeException failure) {
                Log.w(TAG, "the shaders' bar could not be shown", failure);
                return;
            }
        }
        // (APK 102) the ubershaders of the list's states count too: they go first, as in the alpha
        bar.set(s[2] + (s.length >= 11 ? s[9] : 0), s[3] + (s.length >= 11 ? s[8] : 0));
    }

    /** (0.4.64) The bar of the «C»: 4 dp at the bottom edge, and the percent at its right end. (0.4.65) Gold, and the «B» of
     *  the golden proposal: motes born over the built part rise a few dp, sway and twinkle as they fade; the tip glows. */
    private static final class EdgeBar extends View {
        // (0.2.0-beta 133, Zax: «restaura la carga dorada») back to the proportions Zax approved (carga-dorada-0.4.65.png):
        // a bar that reads from across the screen (7 dp, not 4), its dust bigger and livelier, and the plate's text larger
        private static final int MOTES = 36;
        private static final float RATE = 11f;           // motes born a second
        private final float dp;
        private final android.graphics.Paint track = new android.graphics.Paint(), fill = new android.graphics.Paint(),
                shine = new android.graphics.Paint(), sprite = new android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG),
                plate = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG),
                text = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG),
                gold = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.RectF box = new android.graphics.RectF(), at = new android.graphics.RectF();
        private final android.graphics.Bitmap glow;      // a mote's light, drawn once and stamped with its alpha
        private final java.util.Random random = new java.util.Random();
        private final float[] x0 = new float[MOTES], y0 = new float[MOTES], rise = new float[MOTES], life = new float[MOTES],
                size = new float[MOTES], phase = new float[MOTES];
        private final long[] born = new long[MOTES];
        private int built, total, alive;
        private float shaderWidth = -1, owed;
        private long last;

        EdgeBar(android.content.Context context, float dp) {
            super(context);
            this.dp = dp;
            track.setColor(0x1fffffff);
            shine.setColor(0x8cfff6d6);
            plate.setColor(0x8c000000);
            text.setColor(0xffefe9da);
            gold.setColor(0xfff1cf72);
            float sp = android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, 14f,
                    context.getResources().getDisplayMetrics());
            text.setTextSize(sp);
            gold.setTextSize(sp);
            gold.setFakeBoldText(true);
            int side = 48;
            glow = android.graphics.Bitmap.createBitmap(side, side, android.graphics.Bitmap.Config.ARGB_8888);
            android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            p.setShader(new android.graphics.RadialGradient(side / 2f, side / 2f, side / 2f,
                    new int[]{0xfffff0be, 0x8cf1c860, 0x00f1c860}, new float[]{0f, .3f, 1f}, android.graphics.Shader.TileMode.CLAMP));
            new android.graphics.Canvas(glow).drawCircle(side / 2f, side / 2f, side / 2f, p);
            setClickable(false);
            setFocusable(false);
        }

        void set(int now, int all) {
            if (now == built && all == total) return;
            built = now;
            total = all;
            invalidate();
        }

        private void stamp(android.graphics.Canvas c, float x, float y, float r, float alpha) {
            float half = r * 3.2f;
            at.set(x - half, y - half, x + half, y + half);
            sprite.setAlpha(Math.max(0, Math.min(255, Math.round(alpha * 255))));
            c.drawBitmap(glow, null, at, sprite);
        }

        @Override
        protected void onDraw(android.graphics.Canvas c) {
            float w = getWidth(), h = getHeight(), thin = 7 * dp, top = h - thin;
            int pct = total > 0 ? (int) Math.min(100L, (long) built * 100 / total) : 0;
            float tip = w * pct / 100f;
            c.drawRect(0, top, w, h, track);
            if (tip > 0) {
                if (shaderWidth != tip) {
                    fill.setShader(new android.graphics.LinearGradient(0, 0, tip, 0, new int[]{0xff8c6a1f, 0xffd9b24e, 0xffffe39a},
                            new float[]{0f, .7f, 1f}, android.graphics.Shader.TileMode.CLAMP));
                    shaderWidth = tip;
                }
                c.drawRect(0, top, tip, h, fill);
                c.drawRect(0, top, tip, top + Math.max(1f, dp * .8f), shine);
            }
            // the motes: born over what is built, a few dp above the bar, rising, swaying and twinkling as they fade
            long now = android.os.SystemClock.uptimeMillis();
            float dt = last == 0 ? 0 : Math.min(.1f, (now - last) / 1000f);
            last = now;
            owed += dt * RATE;
            while (owed >= 1 && tip > 8 * dp) {
                owed -= 1;
                if (alive == MOTES) break;
                int i = alive++;
                x0[i] = random.nextFloat() * tip;
                y0[i] = top - (1 + 4 * random.nextFloat()) * dp;
                rise[i] = (8 + 12 * random.nextFloat()) * dp;
                life[i] = 1.6f + random.nextFloat();
                size[i] = (1.4f + 1.6f * random.nextFloat()) * dp;
                phase[i] = random.nextFloat() * 6.283f;
                born[i] = now;
            }
            if (tip <= 8 * dp) owed = 0;
            for (int i = 0; i < alive; ) {
                float age = (now - born[i]) / 1000f;
                if (age >= life[i]) {   // (the last one takes its place)
                    int k = --alive;
                    x0[i] = x0[k]; y0[i] = y0[k]; rise[i] = rise[k]; life[i] = life[k]; size[i] = size[k];
                    phase[i] = phase[k]; born[i] = born[k];
                    continue;
                }
                float f = age / life[i], fade = Math.min(1f, f * 5) * (1 - f);
                float twinkle = .55f + .45f * (float) Math.sin(phase[i] + age * 7);
                float x = x0[i] + (float) Math.sin(phase[i] + age * 2) * 2 * dp, y = y0[i] - rise[i] * age;
                stamp(c, x, y, size[i], .85f * fade * twinkle);
                i++;
            }
            if (tip > 0) stamp(c, tip, top + thin / 2, 3.4f * dp, .85f);
            String word = ZaxLang.english() ? "Shaders " : "Sombreadores ", number = pct + " %";
            android.graphics.Paint.FontMetrics m = text.getFontMetrics();
            float ww = text.measureText(word), nw = gold.measureText(number), th = m.descent - m.ascent;
            float right = w - 14 * dp, bottom = h - thin - 8 * dp;
            box.set(right - ww - nw - 22 * dp, bottom - th - 8 * dp, right, bottom);
            c.drawRoundRect(box, 9 * dp, 9 * dp, plate);
            c.drawText(word, box.left + 11 * dp, box.top + 4 * dp - m.ascent, text);
            c.drawText(number, box.left + 11 * dp + ww, box.top + 4 * dp - m.ascent, gold);
            if (isAttachedToWindow()) postInvalidateDelayed(33);   // (30 a second while it is up)
        }
    }

    private static void finish() {
        done = true;
        main.removeCallbacksAndMessages(null);
        if (badge != null) {
            ViewGroup parent = (ViewGroup) badge.getParent();
            if (parent != null) parent.removeView(badge);
            badge = null;
            bar = null;
        }
        close();
        game = null;
    }

    private static void close() {
        WebView web = view;
        view = null;
        if (up) {
            up = false;
            try { screenShown(false); } catch (UnsatisfiedLinkError ignored) {}
        }
        if (web == null) return;
        ViewGroup parent = (ViewGroup) web.getParent();
        if (parent != null) parent.removeView(web);
        web.removeJavascriptInterface("zaxCarga");
        web.destroy();
    }

    private static final class Bridge {
        private final boolean dark;
        Bridge(boolean dark) { this.dark = dark; }
        @JavascriptInterface public String tema() { return dark ? "dark" : "light"; }
        /** (0.4.53) The page's words: «Precargando shaders» and «Detener» instead of the wait after Play. */
        @JavascriptInterface public boolean precarga() { return preload; }
        @JavascriptInterface public String estado() {
            int[] s = read();
            if (s == null) return "{\"terminado\":true,\"empezado\":true,\"listos\":0,\"total\":0,\"cargados\":0,\"generados\":0,\"resultado\":0}";
            boolean r3 = s.length >= 11;
            return "{\"empezado\":" + (s[0] == 1) + ",\"listos\":" + s[2] + ",\"total\":" + s[3] + ",\"cargados\":" + s[4] +
                   ",\"generados\":" + s[5] + ",\"terminado\":" + (s[6] == 1) + ",\"bases\":" + (r3 ? s[8] : 0) +
                   ",\"basesListas\":" + (r3 ? s[9] : 0) + ",\"trabajando\":" + (r3 ? s[10] : 0) +
                   ",\"resultado\":" + (s.length >= 13 ? s[12] : 0) + "}";
        }
        @JavascriptInterface public void jugarYa() { main.post(() -> goOn("«Jugar ya»")); }
        @JavascriptInterface public void cerrar() { main.post(() -> { if (!preload) finish(); }); }
    }
}
