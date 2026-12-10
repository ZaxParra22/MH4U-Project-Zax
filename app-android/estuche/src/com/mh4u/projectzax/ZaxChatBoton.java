// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import java.nio.charset.StandardCharsets;
import org.json.JSONArray;
import org.json.JSONObject;

/** (135, approved on 1-12-2026: docs/propuestas/2026-12-01-red-chat.jpg) The chat's button over the game: small, at the
 *  top, only while playing in a room with someone else, with its own switch (Red › Botón de chat en la partida). A new
 *  message shows beside it for 4 s and goes; the button counts the unread ones; a tap opens the chat column (ZaxChat).
 *  Held and dragged, it moves, and stays where it was left. */
final class ZaxChatBoton extends View {
    private static native String nativeEstado();  // (zax_red.cpp: «in a room|members|button on»)
    private static final String TAG = "zax.game.chat-button";
    private static final long SHOW_MS = 4000;

    static void attach(ZaxJuego game) {
        FrameLayout host = game.findViewById(android.R.id.content);
        if (host.findViewWithTag(TAG) == null) host.addView(new ZaxChatBoton(game));
    }

    private final ZaxJuego game;
    private final float d;
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bubble = new RectF();
    private final Drawable icon;
    private boolean shown, pressed, moving, primed;
    private int last = -1, unread;
    private String said = "", who = "";
    private long saidAt;
    private float cx, cy, downX, downY;
    private final float radius;

    private ZaxChatBoton(ZaxJuego g) {
        super(g);
        game = g;
        setTag(TAG);
        d = getResources().getDisplayMetrics().density;
        radius = 19 * d;
        icon = ZaxRedIconos.icono("chat", 0xffffffff, Math.round(22 * d), false);
        ink.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        setLayoutParams(new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        setClickable(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    private SharedPreferences prefs() { return game.getSharedPreferences("zax-red", 0); }
    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); post(tick); }
    @Override protected void onDetachedFromWindow() { removeCallbacks(tick); super.onDetachedFromWindow(); }

    private final Runnable tick = new Runnable() {
        public void run() {
            if (!isAttachedToWindow()) return;
            update();
            postDelayed(this, shown ? 250 : 700);
        }
    };

    private long lookedAt, lookingSince;  // (137: Amigos while playing)
    private void update() {
        String state;
        try { state = nativeEstado(); } catch (UnsatisfiedLinkError engineNotLoaded) { return; }
        String[] f = state.split("\\|");
        boolean inRoom = f.length > 0 && f[0].equals("1"), on = f.length > 2 && f[2].equals("1");
        int members = f.length > 1 ? parse(f[1]) : 0;
        readLines();
        // (137) while playing, with friends kept: the servers' lists read for 10 s every 2 minutes, and a friend seen in a
        // room goes to the inbox (ZaxAmigos.watch); the panel open reads them itself
        long nowMs = android.os.SystemClock.uptimeMillis();
        if (!ZaxNetworkPanel.showing && !ZaxAmigos.friends(getContext()).isEmpty()) {
            if (lookingSince == 0 && nowMs - lookedAt >= 120_000) { ZaxNetworkPanel.lookFor(true); lookingSince = nowMs; }
            else if (lookingSince != 0 && nowMs - lookingSince >= 10_000) {
                org.json.JSONObject seen = ZaxNetworkPanel.state();
                if (seen != null) ZaxAmigos.watch(getContext(), seen);
                ZaxNetworkPanel.lookFor(false);
                lookingSince = 0; lookedAt = nowMs;
            }
        }
        // (137) the friends' requests and messages waiting on this phone, for the ones in this room
        if (inRoom && ZaxAmigos.waiting(getContext()) > 0) {
            org.json.JSONObject d = ZaxNetworkPanel.state();
            if (d != null) ZaxAmigos.sendWaiting(getContext(), d.optJSONArray("members"));
        }
        // (171: it stays in sight with the chat open: a touch on it, as on any empty place, goes back to the game)
        boolean show = on && inRoom && members >= 2 && !ZaxMenuArea.open();
        if (ZaxChat.isOpen()) unread = 0;
        if (show != shown) { shown = show; invalidate(); }
        else if (shown) invalidate();
    }

    private void readLines() {
        byte[] bytes = ZaxChat.lines(Math.max(last, 0));
        if (bytes == null) return;
        try {
            JSONObject all = new JSONObject(new String(bytes, StandardCharsets.UTF_8));
            JSONArray lines = all.getJSONArray("lines");
            String me = all.optString("me");
            for (int i = 0; i < lines.length(); i++) {
                JSONObject l = lines.getJSONObject(i);
                int s = l.getInt("s");
                if (s <= last) continue;
                last = s;
                if (primed && l.getString("k").equals("zx")) ZaxAmigos.received(getContext(), me, l.optString("n"), l.optString("t"));  // (137)
                if (!primed || !l.getString("k").equals("chat")) continue;  // (the ones before the game came: not new)
                who = l.getString("n");
                said = l.getString("t");
                saidAt = android.os.SystemClock.uptimeMillis();
                if (!ZaxChat.isOpen()) unread++;
            }
            primed = true;
        } catch (org.json.JSONException ignored) {
        }
    }

    private static int parse(String s) { try { return Integer.parseInt(s); } catch (NumberFormatException e) { return 0; } }

    private void place() {
        float w = getWidth(), h = getHeight();
        cx = prefs().getFloat("chat_x", .70f) * w;  // (155: .80 sat on the town bar's «Búsq.»)
        cy = prefs().getFloat("chat_y", 0) * h;
        cx = Math.max(radius + 4 * d, Math.min(w - radius - 4 * d, cx));
        cy = Math.max(radius + 8 * d, Math.min(h - radius - 4 * d, cy));
    }

    @Override protected void onDraw(Canvas c) {
        if (!shown) return;
        place();
        ink.setStyle(Paint.Style.FILL);
        ink.setColor(pressed ? 0xcc000000 : 0x8c000000);
        c.drawCircle(cx, cy, radius, ink);
        ink.setStyle(Paint.Style.STROKE);
        ink.setStrokeWidth(1.5f * d);
        ink.setColor(0xffffffff);
        c.drawCircle(cx, cy, radius, ink);
        int s = Math.round(22 * d);
        icon.setBounds(Math.round(cx - s / 2f), Math.round(cy - s / 2f), Math.round(cx + s / 2f), Math.round(cy + s / 2f));
        icon.draw(c);
        if (unread > 0) {
            ink.setStyle(Paint.Style.FILL);
            ink.setColor(ZaxRedIconos.VERDE);
            float bx = cx + radius * .72f, by = cy - radius * .72f;
            c.drawCircle(bx, by, 8.5f * d, ink);
            ink.setColor(0xff000000);
            ink.setTextSize(11 * d);
            String n = unread > 9 ? "9+" : String.valueOf(unread);
            c.drawText(n, bx - ink.measureText(n) / 2, by + 4 * d, ink);
        }
        long age = android.os.SystemClock.uptimeMillis() - saidAt;
        if (!said.isEmpty() && age < SHOW_MS) {
            ink.setTextSize(13 * d);
            String name = who + ": ";
            String body = said.length() > 60 ? said.substring(0, 59) + "…" : said;
            float tw = ink.measureText(name) + ink.measureText(body);
            float right = cx - radius - 8 * d, left = Math.max(4 * d, right - tw - 20 * d);
            bubble.set(left, cy - 14 * d, right, cy + 14 * d);
            ink.setStyle(Paint.Style.FILL);
            ink.setColor(0x99000000);
            c.drawRoundRect(bubble, 14 * d, 14 * d, ink);
            ink.setColor(ZaxRedIconos.VERDE);
            c.save();
            c.clipRect(bubble);
            c.drawText(name, left + 10 * d, cy + 4.5f * d, ink);
            ink.setColor(0xffffffff);
            ink.setTypeface(Typeface.DEFAULT);
            c.drawText(body, left + 10 * d + ink.measureText(name), cy + 4.5f * d, ink);
            ink.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
            c.restore();
        }
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        int a = e.getActionMasked();
        if (a == MotionEvent.ACTION_DOWN) {
            if (!shown) return false;
            place();
            float dx = e.getX() - cx, dy = e.getY() - cy, hit = radius + 8 * d;
            if (dx * dx + dy * dy > hit * hit) return false;  // (the rest goes to the game and its controls)
            pressed = true;
            moving = false;
            downX = e.getX();
            downY = e.getY();
            postDelayed(hold, 450);
            invalidate();
            return true;
        }
        if (!pressed) return false;
        if (a == MotionEvent.ACTION_MOVE) {
            // (0.0.7 prueba 403, Zax: «el botón de chat que se pueda mover estando en la pantalla») dragged, it moves at
            // once with the finger (no need to hold it first); a tap still opens the chat
            if (!moving && Math.hypot(e.getX() - downX, e.getY() - downY) > 10 * d) {
                removeCallbacks(hold);
                moving = true;
            }
            if (moving && getWidth() > 0 && getHeight() > 0) {
                prefs().edit().putFloat("chat_x", e.getX() / getWidth()).putFloat("chat_y", e.getY() / getHeight()).apply();
                invalidate();
            }
            return true;
        }
        if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
            removeCallbacks(hold);
            boolean tap = a == MotionEvent.ACTION_UP && !moving && Math.hypot(e.getX() - downX, e.getY() - downY) <= 12 * d;
            pressed = false;
            moving = false;
            if (tap) {
                performClick();
                unread = 0;
                said = "";
                ZaxChat.show(game);
                performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
            }
            invalidate();
            return true;
        }
        return true;
    }
    private final Runnable hold = () -> {  // (held: it moves with the finger)
        if (!pressed) return;
        moving = true;
        performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
        invalidate();
    };
    @Override public boolean performClick() { super.performClick(); return true; }
}
