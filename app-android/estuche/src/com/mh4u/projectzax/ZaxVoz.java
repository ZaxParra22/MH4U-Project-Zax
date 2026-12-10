// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.Manifest;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.media.AudioDeviceInfo;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.media.audiofx.AcousticEchoCanceler;
import android.media.audiofx.AudioEffect;
import android.media.audiofx.AutomaticGainControl;
import android.media.audiofx.NoiseSuppressor;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import java.util.ArrayList;
import java.util.List;

/** (0.4.72, Zax: «chat de voz», his choice B: «micro abierto») The room's voice on the app's side: its setting (Red ›
 *  Sala › Chat de voz), the microphone and its permission, and two chips over the game: «Micro abierto» under the FPS
 *  counter (a tap silences it) and, at the right, who is in the voice, their waves moving while they speak. The voice
 *  goes through the engine (zax_voz.cpp), only to the others of the room who play MH4U-Project Zax; the microphone is
 *  open only while the game is in front and in a room with the voice on. */
public final class ZaxVoz {
    private ZaxVoz() {}
    private static native void nativeConfig(boolean on, int volume, int sensitivity, boolean muted, int duck);
    private static native void nativeMic(short[] pcm, int frames);
    private static native String nativeState();
    private static native void nativeNotice(String english, String spanish);

    static final int REQUEST = 0x5a0c;  // (the microphone's permission: ZaxJuego.onRequestPermissionsResult)
    private static final int RATE = 16000, FRAME = 320;  // (20 ms, as zax_voz_core.h)
    private static final String TAG = "zax.game.voice";

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("zax-voz", 0); }
    static boolean enabled(Context c) { return prefs(c).getBoolean("on", false); }
    static int volume(Context c) { return prefs(c).getInt("volume", 80); }
    static int sensitivity(Context c) { return prefs(c).getInt("sensitivity", 50); }
    static boolean muted(Context c) { return prefs(c).getBoolean("muted", false); }
    /** (171, Zax, 6-12-2026: «que el audio del juego baje a un 50 % cuando se ocupe el chat de voz») The part of its
     *  volume the game sounds at while someone speaks in the room's voice: 50 as it comes; 100 leaves the game alone. */
    static int duck(Context c) { return prefs(c).getInt("duck", 50); }
    static void setDuck(ZaxJuego game, int v) { prefs(game).edit().putInt("duck", clamp(v)).apply(); apply(game); }
    static boolean micAllowed(Context c) {
        return c.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
    }

    static void setEnabled(ZaxJuego game, boolean on) {
        prefs(game).edit().putBoolean("on", on).apply();
        if (on) {
            if (!micAllowed(game)) askMic(game);
            else earphonesHint(game);
        }
        apply(game);
    }
    static void setVolume(ZaxJuego game, int v) { prefs(game).edit().putInt("volume", clamp(v)).apply(); apply(game); }
    static void setSensitivity(ZaxJuego game, int v) { prefs(game).edit().putInt("sensitivity", clamp(v)).apply(); apply(game); }
    static void setMuted(ZaxJuego game, boolean m) { prefs(game).edit().putBoolean("muted", m).apply(); apply(game); }
    static void askMic(ZaxJuego game) { game.requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQUEST); }
    private static int clamp(int v) { return Math.max(0, Math.min(100, v)); }

    /** The answer to the microphone's permission. */
    static void permission(ZaxJuego game, boolean granted) {
        if (granted) earphonesHint(game);
        else say("Without the microphone's permission you hear the room, but it doesn't hear you.",
                 "Sin permiso del micrófono oyes a la sala, pero no te oye.");
        apply(game);
    }
    /** (Choice B's own warning) the open microphone hears the phone's speaker: with earphones there is no echo. */
    private static boolean hinted;
    private static void earphonesHint(ZaxJuego game) {
        if (hinted || earphones(game)) return;
        hinted = true;
        say("Voice chat on. Better with earphones: the open microphone also hears the phone's speaker.",
            "Chat de voz activado. Mejor con audífonos: el micro abierto también oye el altavoz del teléfono.");
    }
    private static boolean earphones(Context c) {
        AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        if (am == null) return false;
        for (AudioDeviceInfo d : am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
            switch (d.getType()) {
                case AudioDeviceInfo.TYPE_WIRED_HEADSET: case AudioDeviceInfo.TYPE_WIRED_HEADPHONES:
                case AudioDeviceInfo.TYPE_BLUETOOTH_A2DP: case AudioDeviceInfo.TYPE_BLUETOOTH_SCO:
                case AudioDeviceInfo.TYPE_USB_HEADSET: case 26 /* BLE_HEADSET, API 31 */: case 27 /* BLE_SPEAKER */:
                    return true;
                default:
            }
        }
        return false;
    }
    private static void say(String english, String spanish) {
        try { nativeNotice(english, spanish); } catch (UnsatisfiedLinkError engineNotLoaded) {}
    }

    /** The settings to the engine, and the chips and the microphone to their new state. */
    static void apply(ZaxJuego game) {
        try { nativeConfig(enabled(game), volume(game), sensitivity(game), muted(game), duck(game)); }
        catch (UnsatisfiedLinkError engineNotLoaded) { return; }
        Chips chips = chips(game);
        if (chips != null) chips.update();
    }

    private static boolean resumed = true;
    /** The game came to the front, or left it: the microphone only while it is in front. */
    static void resumed(ZaxJuego game, boolean front) {
        resumed = front;
        Chips chips = chips(game);
        if (chips != null) chips.update();
    }

    static void attach(ZaxJuego game) {
        FrameLayout host = game.findViewById(android.R.id.content);
        if (host.findViewWithTag(TAG) == null) host.addView(new Chips(game, host));
        apply(game);
    }
    private static Chips chips(ZaxJuego game) {
        View v = game.getWindow().getDecorView().findViewWithTag(TAG);
        return v instanceof Chips ? (Chips) v : null;
    }

    // ---- the microphone: 20 ms frames of 16 kHz to the engine, with the phone's echo and noise cancelling --------------
    private static final class Mic extends Thread {
        volatile boolean running = true;
        volatile boolean failed;
        Mic() { super("zax-voz-mic"); }
        @Override public void run() {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_URGENT_AUDIO);
            int min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
            AudioRecord rec;
            try {
                rec = new AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION, RATE, AudioFormat.CHANNEL_IN_MONO,
                                      AudioFormat.ENCODING_PCM_16BIT, Math.max(min, FRAME * 2 * 8));
            } catch (RuntimeException noMicrophone) { failed = true; return; }
            if (rec.getState() != AudioRecord.STATE_INITIALIZED) { rec.release(); failed = true; return; }
            List<AudioEffect> effects = new ArrayList<>();
            int session = rec.getAudioSessionId();
            try {
                if (AcousticEchoCanceler.isAvailable()) effects.add(AcousticEchoCanceler.create(session));
                if (NoiseSuppressor.isAvailable()) effects.add(NoiseSuppressor.create(session));
                if (AutomaticGainControl.isAvailable()) effects.add(AutomaticGainControl.create(session));
                for (AudioEffect e : effects) if (e != null) e.setEnabled(true);
            } catch (RuntimeException effectsRefused) {}
            short[] frame = new short[FRAME];
            try {
                rec.startRecording();
                while (running) {
                    int got = 0;
                    while (got < FRAME && running) {
                        int n = rec.read(frame, got, FRAME - got);
                        if (n < 0) { running = false; failed = true; break; }
                        got += n;
                    }
                    if (got == FRAME) nativeMic(frame, FRAME);
                }
            } catch (RuntimeException stopped) {
                failed = true;
            } finally {
                try { rec.stop(); } catch (RuntimeException notStarted) {}
                rec.release();
                for (AudioEffect e : effects) if (e != null) e.release();
            }
        }
    }

    // ---- the chips over the game ---------------------------------------------------------------------------------------
    private static final int GREEN = 0xff9fe3b1, SALMON = 0xfff1b0a0, IVORY = 0xfffff8df, IDLE = 0xff6f7a62, BACK = 0x99000000;

    private static final class Peer { String name; boolean speaks; int level; }

    /** One view over the whole game that draws the chips and takes only the taps on «Micro abierto». */
    private static final class Chips extends View {
        private final ZaxJuego game;
        private final FrameLayout host;
        private final float d;
        private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final RectF micBox = new RectF(), meter = new RectF(), box = new RectF(), arc = new RectF(), hit = new RectF();
        private final List<Peer> peers = new ArrayList<>();
        private boolean room, on, talking, mute, shown, pressed, moving;
        private float downX, downY;
        private int level;
        private Mic mic, stopping;  // (the one closing: a new one opens only once it let go of the microphone)
        private boolean micFailedSaid;

        Chips(ZaxJuego game, FrameLayout host) {
            super(game);
            this.game = game;
            this.host = host;
            setTag(TAG);
            d = getResources().getDisplayMetrics().density;
            ink.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
            setLayoutParams(new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
            setClickable(false);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }
        @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); post(tick); }
        @Override protected void onDetachedFromWindow() { removeCallbacks(tick); stopMic(); super.onDetachedFromWindow(); }
        private final Runnable tick = new Runnable() {
            public void run() {
                if (!isAttachedToWindow()) return;
                update();
                postDelayed(this, shown ? 100 : 400);
            }
        };

        void update() {
            read();
            boolean wantMic = on && room && resumed && micAllowed(game);
            if (wantMic && mic == null && (stopping == null || !stopping.isAlive())) { mic = new Mic(); mic.start(); }
            else if (!wantMic) stopMic();
            if (mic != null && mic.failed) {
                stopMic();
                if (!micFailedSaid) {
                    micFailedSaid = true;
                    say("The microphone could not be opened: you hear the room, but it doesn't hear you.",
                        "No se pudo abrir el micrófono: oyes a la sala, pero no te oye.");
                }
            }
            boolean show = on && room && !ZaxMenuArea.open();
            if (show != shown) { shown = show; invalidate(); }
            else if (shown) invalidate();
        }
        private void stopMic() {
            if (mic == null) return;
            mic.running = false;
            stopping = mic;
            mic = null;
        }
        private void read() {
            String state;
            try { state = nativeState(); } catch (UnsatisfiedLinkError engineNotLoaded) { state = null; }
            peers.clear();
            room = on = talking = false;
            if (state == null) return;
            String[] lines = state.split("\n");
            String[] me = lines[0].split("\\|");
            if (me.length >= 5) {
                room = me[0].equals("1"); on = me[1].equals("1"); talking = me[2].equals("1");
                level = parse(me[3]); mute = me[4].equals("1");
            }
            for (int i = 1; i < lines.length; i++) {
                String[] f = lines[i].split("\\|");
                if (f.length < 3) continue;
                Peer p = new Peer(); p.name = f[0]; p.speaks = f[1].equals("1"); p.level = parse(f[2]);
                peers.add(p);
            }
        }
        private static int parse(String s) { try { return Integer.parseInt(s); } catch (NumberFormatException e) { return 0; } }
        private float dp(float v) { return v * d; }

        @Override protected void onDraw(Canvas c) {
            if (!shown) { micBox.setEmpty(); return; }
            float w = getWidth(), h = getHeight();
            ink.setTextSize(dp(14));
            // «Micro abierto» under the FPS counter, or at the top left under the line of notices
            float x = w * .012f, y = h * .08f;
            if (ZaxPerf.area(game, meter) && meter.left < w * .5f && meter.top < h * .3f) { x = meter.left; y = meter.bottom + dp(4); }
            // (0.0.4, Zax: «el botón de chat de voz se pueda mover, como también el de mensaje») held, it moves with the
            // finger, as the chat's button does; its place is kept (a share of the screen, so any phone keeps it in sight)
            android.content.SharedPreferences sp = game.getSharedPreferences("zax-red", 0);
            float px = sp.getFloat("voz_x", -1f), py = sp.getFloat("voz_y", -1f);
            if (px >= 0 && py >= 0) { x = px * w; y = py * h; }
            String label = ZaxLang.t(mute ? "Micro silenciado" : "Micro abierto");
            int tint = mute ? SALMON : GREEN;
            float waves = !mute && talking ? dp(22) : 0;
            float chipW = dp(8 + 18 + 6) + ink.measureText(label) + waves + dp(12), chipH = dp(30);
            x = Math.max(dp(4), Math.min(w - chipW - dp(4), x));
            y = Math.max(dp(4), Math.min(h - chipH - dp(4), y));
            micBox.set(x, y, x + chipW, y + chipH);
            chip(c, micBox, pressed ? 0xcc000000 : BACK);
            if (moving) {  // (being moved: a white rim, as the chat's button)
                ink.setStyle(Paint.Style.STROKE); ink.setStrokeWidth(dp(1.5f)); ink.setColor(0xffffffff);
                c.drawRoundRect(micBox, chipH / 2, chipH / 2, ink); ink.setStyle(Paint.Style.FILL);
            }
            micIcon(c, x + dp(8 + 9), y + chipH / 2, dp(9), tint, mute);
            ink.setColor(tint);
            float tx = x + dp(8 + 18 + 6);
            c.drawText(label, tx, y + chipH / 2 + dp(5), ink);
            if (waves > 0) wave(c, tx + ink.measureText(label) + dp(8), y + chipH / 2, level, GREEN);
            // who is in the voice, at the right
            float right = w * .988f, top = h * .08f;
            for (Peer p : peers) {
                float nameW = ink.measureText(p.name);
                box.set(right - (dp(12) + nameW + dp(8) + dp(18) + dp(12)), top, right, top + chipH);
                chip(c, box, BACK);
                ink.setColor(IVORY);
                c.drawText(p.name, box.left + dp(12), top + chipH / 2 + dp(5), ink);
                wave(c, box.left + dp(12) + nameW + dp(8), top + chipH / 2, p.speaks ? Math.max(30, p.level) : -1,
                     p.speaks ? GREEN : IDLE);
                top += chipH + dp(6);
                if (top > h * .6f) break;
            }
        }
        private void chip(Canvas c, RectF r, int color) {
            ink.setColor(color);
            ink.setStyle(Paint.Style.FILL);
            c.drawRoundRect(r, r.height() / 2, r.height() / 2, ink);
        }
        /** Three bars that move with the voice's level (0 to 100); -1: a quiet one, three dots */
        private void wave(Canvas c, float x, float cy, int level, int color) {
            ink.setColor(color);
            ink.setStyle(Paint.Style.FILL);
            long t = android.os.SystemClock.uptimeMillis();
            for (int i = 0; i < 3; i++) {
                float hh;
                if (level < 0) hh = dp(1.6f);
                else {
                    float swing = (float) Math.abs(Math.sin(t / 110.0 + i * 1.7));
                    hh = dp(3) + dp(7) * (level / 100f) * (.45f + .55f * swing) * (i == 1 ? 1f : .75f);
                }
                float bx = x + i * dp(6);
                c.drawRoundRect(bx, cy - hh, bx + dp(3.2f), cy + hh, dp(1.6f), dp(1.6f), ink);
            }
        }
        /** The microphone (a capsule, its holder and stem), with a stroke across when silenced */
        private void micIcon(Canvas c, float cx, float cy, float r, int color, boolean slashed) {
            ink.setColor(color);
            ink.setStyle(Paint.Style.STROKE);
            ink.setStrokeWidth(dp(1.8f));
            ink.setStrokeCap(Paint.Cap.ROUND);
            box.set(cx - r * .38f, cy - r, cx + r * .38f, cy + r * .2f);
            c.drawRoundRect(box, r * .38f, r * .38f, ink);
            path.reset();
            arc.set(cx - r * .72f, cy - r * .55f, cx + r * .72f, cy + r * .55f);
            path.addArc(arc, 0, 180);
            c.drawPath(path, ink);
            c.drawLine(cx, cy + r * .55f, cx, cy + r, ink);
            if (slashed) c.drawLine(cx - r * .8f, cy - r * .8f, cx + r * .8f, cy + r * .9f, ink);
            ink.setStyle(Paint.Style.FILL);
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) {
                if (!shown || micBox.isEmpty()) return false;
                hit.set(micBox);
                hit.inset(-dp(8), -dp(8));
                if (!hit.contains(e.getX(), e.getY())) return false;  // (the rest goes to the game and its controls)
                pressed = true;
                moving = false;
                downX = e.getX(); downY = e.getY();
                postDelayed(hold, 450);
                invalidate();
                return true;
            }
            if (!pressed) return false;
            if (a == MotionEvent.ACTION_MOVE) {
                // (0.0.7 prueba 403, Zax: «el botón de micrófono que se pueda mover estando en la pantalla») dragged, it
                // moves at once with the finger (no need to hold it first); a tap still silences or opens it
                if (!moving && Math.hypot(e.getX() - downX, e.getY() - downY) > dp(10)) {
                    removeCallbacks(hold);
                    moving = true;
                }
                if (moving && getWidth() > 0 && getHeight() > 0) {
                    float nx = micBox.left + (e.getX() - downX), ny = micBox.top + (e.getY() - downY);
                    downX = e.getX(); downY = e.getY();
                    game.getSharedPreferences("zax-red", 0).edit().putFloat("voz_x", Math.max(0f, nx / getWidth()))
                        .putFloat("voz_y", Math.max(0f, ny / getHeight())).apply();
                    invalidate();
                }
                return true;
            }
            if (a == MotionEvent.ACTION_UP) {
                removeCallbacks(hold);
                boolean was = moving;
                pressed = false;
                moving = false;
                hit.set(micBox);
                hit.inset(-dp(12), -dp(12));
                if (!was && hit.contains(e.getX(), e.getY())) {
                    performClick();
                    setMuted(game, !muted(game));
                    performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                }
                invalidate();
            } else if (a == MotionEvent.ACTION_CANCEL) {
                removeCallbacks(hold);
                pressed = false;
                moving = false;
                invalidate();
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
}
