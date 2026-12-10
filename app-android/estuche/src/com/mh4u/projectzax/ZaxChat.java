// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.app.Dialog;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.nio.charset.StandardCharsets;
import org.json.JSONArray;
import org.json.JSONObject;

/** (0.4.68) The chat over the game, Zax's «chat B»: a fourth column of the menu at the right, from the top down: its
 *  header (Chat, ↑ ↓, Volver), its tabs as the menu's rows (Sala, Global, Amigos), the lines as rows (who in ivory, what
 *  they said in sage; who came and went quieter), quick replies a tap sends, and the bar to write. The game goes on beside
 *  it: a touch outside it is the game's. The room's lines and sending are the engine's (zax_charla.cpp, net_rooms). */
final class ZaxChat {
    private static final int IVORY = 0xffffffff, SAGE = 0xffdcdcdc, DIM = 0xffbdbdbd, FAINT = 0xff9e9e9e;  // (135: greys, as the menu)
    private static final String[] QUICK = {"¡Vamos!", "Listo", "Ayuda", "Trampa puesta"};
    private static native byte[] nativeLines(int after);
    private static native boolean nativeSay(byte[] utf8);
    private static native void nativeOpen(boolean open);
    private static ZaxChat shown;

    /** (135) The room's lines after `after`, for the chat's button over the game (ZaxChatBoton); null before the engine. */
    static byte[] lines(int after) {
        try { return nativeLines(after); } catch (UnsatisfiedLinkError engineNotLoaded) { return null; }
    }
    /** (137) A marked line for a friend (ZaxAmigos): false outside a room. */
    static boolean sayMarked(String text) {
        try { return nativeSay(text.getBytes(StandardCharsets.UTF_8)); } catch (UnsatisfiedLinkError old) { return false; }
    }
    /** (135) The column is on the screen. */
    static boolean isOpen() { return shown != null && shown.dialog.isShowing(); }

    static void show(ZaxJuego game) {
        if (game.isFinishing() || game.isDestroyed()) return;
        if (shown != null && shown.dialog.isShowing()) return;
        shown = new ZaxChat(game);
        shown.open();
    }

    private final ZaxJuego game;
    private final Dialog dialog;
    private final LinearLayout column, lines;
    private final ScrollView scroll;
    private final TextView note;
    private final EditText field;
    private final Button send;
    private final LinearLayout quick;
    private int tab, last;
    private boolean inRoom;
    private String me = "";

    private ZaxChat(ZaxJuego g) {
        game = g;
        dialog = new Dialog(g);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        column = new LinearLayout(g);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(dp(14), dp(4), dp(8), dp(6));
        // (171, Zax, 6-12-2026: «el chat de grupo que sea minimalista, que no tape nada, que sea degradado, que solo
        // enfoque los mensajes, y el teclado sea el que hemos integrado») no plaque over the game: a fade from nothing
        // to a soft dark at the screen's edge, just enough to read the lines; one thin row (the tabs as words, the
        // close mark), the lines, the quick replies and the bar that opens the port's own keyboard
        // (171, later that day: «salga al medio…») in the middle now: dark at its centre, nothing at its sides
        // (0.0.6 prueba 368, Zax: «en el online oscurece un poco el chat, muy transparente está») darker in its middle
        column.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{0x00000000, 0xB8000000, 0xCC000000, 0xB8000000, 0x00000000}));
        column.setPadding(dp(26), dp(4), dp(26), dp(6));

        LinearLayout tabs = new LinearLayout(g);
        tabs.setGravity(Gravity.CENTER_VERTICAL);
        String[] names = {"Sala", "Global", "Amigos"};
        Button[] buttons = new Button[names.length];
        for (int i = 0; i < names.length; i++) {
            final int at = i;
            buttons[i] = flat(ZaxLang.t(names[i]), 12, SAGE);
            buttons[i].setShadowLayer(dp(2), 0, dp(1), 0xcc000000);
            buttons[i].setOnClickListener(v -> { tab = at; paintTabs(buttons); refill(); });
            tabs.addView(buttons[i], new LinearLayout.LayoutParams(-2, dp(28)));
        }
        paintTabs(buttons);
        View gap = new View(g);
        tabs.addView(gap, new LinearLayout.LayoutParams(0, 1, 1));
        Button back = flat("✕", 15, IVORY);
        back.setShadowLayer(dp(2), 0, dp(1), 0xcc000000);
        back.setContentDescription(ZaxLang.t("Volver"));
        back.setOnClickListener(v -> dialog.dismiss());
        tabs.addView(back, new LinearLayout.LayoutParams(dp(36), dp(28)));
        column.addView(tabs);
        tabs.setVisibility(View.GONE);  // (171: only the room's lines; a touch outside or the chat's icon closes it)

        scroll = new ScrollView(g);
        lines = new LinearLayout(g);
        lines.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(lines);
        column.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        note = text("", 12, FAINT);
        note.setPadding(dp(6), dp(2), dp(6), dp(2));
        column.addView(note);

        HorizontalScrollView quickScroll = new HorizontalScrollView(g);
        quickScroll.setHorizontalScrollBarEnabled(false);
        quick = new LinearLayout(g);
        for (String q : QUICK) {
            Button chip = flat(ZaxLang.t(q), 12, IVORY);
            GradientDrawable outline = new GradientDrawable();
            outline.setColor(0x66000000);
            outline.setStroke(dp(1), 0x44dcdcdc);
            outline.setCornerRadius(dp(12));
            chip.setBackground(outline);
            chip.setPadding(dp(10), 0, dp(10), 0);
            chip.setOnClickListener(v -> say(ZaxLang.t(q)));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, dp(28));
            lp.setMarginEnd(dp(6));
            quick.addView(chip, lp);
        }
        quickScroll.addView(quick);
        column.addView(quickScroll, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout bar = new LinearLayout(g);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(0, dp(6), 0, 0);
        field = new EditText(g);
        field.setHint(ZaxLang.t("Escribe algo…"));
        field.setHintTextColor(FAINT);
        field.setTextColor(IVORY);
        field.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        field.setSingleLine(true);
        // (171: the port's own keyboard writes the line, not the phone's: the bar only opens it)
        field.setInputType(InputType.TYPE_NULL);
        field.setFocusable(false);
        field.setCursorVisible(false);
        field.setOnClickListener(v -> escribir());
        GradientDrawable box = new GradientDrawable();
        box.setColor(0x80000000);
        box.setStroke(dp(1), 0x55dcdcdc);
        box.setCornerRadius(dp(16));
        field.setBackground(box);
        field.setPadding(dp(12), 0, dp(12), 0);
        field.setOnEditorActionListener((v, action, ev) -> {
            boolean enter = ev != null && ev.getKeyCode() == KeyEvent.KEYCODE_ENTER && ev.getAction() == KeyEvent.ACTION_DOWN;
            if (action == EditorInfo.IME_ACTION_SEND || enter) { sendField(); return true; }
            return false;
        });
        bar.addView(field, new LinearLayout.LayoutParams(0, dp(34), 1));
        send = flat("→ " + ZaxLang.t("Enviar"), 13, IVORY);
        send.setOnClickListener(v -> sendField());
        send.setVisibility(View.GONE);  // (171: the keyboard's own «accept» sends the line)
        bar.addView(send, new LinearLayout.LayoutParams(-2, dp(34)));
        column.addView(bar);
        bar.setVisibility(View.GONE);  // (171: the line is written in the port's keyboard, open with the chat)
        dialog.setContentView(column);
    }

    private void open() {
        Window win = dialog.getWindow();
        if (win == null) return;
        win.setBackgroundDrawableResource(android.R.color.transparent);
        win.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        // (the game beside it keeps its fingers: a touch outside the column is the game's, the column stays)
        // (171: nor the keys: the port's keyboard, in the game's own window, keeps the focus and the back key)
        win.addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
        win.setGravity(Gravity.CENTER_HORIZONTAL | Gravity.TOP);
        win.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE | WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN);
        win.getDecorView().setSystemUiVisibility(game.getWindow().getDecorView().getSystemUiVisibility());
        dialog.setCanceledOnTouchOutside(false);
        dialog.setOnDismissListener(d -> {
            column.removeCallbacks(poll);
            if (teclado != null) { ZaxNameKeyboard k = teclado; teclado = null; k.dismiss(); }
            try { nativeOpen(false); } catch (UnsatisfiedLinkError old) {}
            if (shown == this) shown = null;
        });
        dialog.show();
        View screen = game.getWindow().getDecorView();
        WindowManager.LayoutParams lp = win.getAttributes();
        lp.x = dp(8);
        lp.y = dp(8);
        win.setAttributes(lp);
        lp.x = 0;
        lp.y = Math.round(screen.getHeight() * .07f);
        win.setAttributes(lp);
        win.setLayout(Math.min(screen.getWidth(), Math.max(dp(300), Math.round(screen.getWidth() * .40f))),
                      Math.round(screen.getHeight() * .56f));
        ZaxLang.watch(column);
        try { nativeOpen(true); } catch (UnsatisfiedLinkError old) {}
        refill();
        column.post(poll);
        // (171) the keyboard with it, at once; out of a room there is nothing to write: it says so and goes
        column.post(() -> {
            if (inRoom) escribir();
            else {
                android.widget.Toast.makeText(game, ZaxLang.t("No estás en una sala: entra en una desde Red y servidores."), android.widget.Toast.LENGTH_SHORT).show();
                dialog.dismiss();
            }
        });
    }

    private final Runnable poll = new Runnable() {
        public void run() {
            if (!dialog.isShowing()) return;
            read();
            column.postDelayed(this, 400);
        }
    };

    private void paintTabs(Button[] buttons) {
        for (int i = 0; i < buttons.length; i++) {
            boolean on = i == tab;
            buttons[i].setTextColor(on ? IVORY : SAGE);
            buttons[i].setTypeface(Typeface.create("sans-serif-condensed", on ? Typeface.BOLD : Typeface.NORMAL));
            buttons[i].setBackground(null);  // (171: words only; the one in use, white and heavier)
            buttons[i].setAlpha(on ? 1f : .72f);
            buttons[i].setPadding(dp(4), 0, dp(10), 0);
        }
    }

    // The tab chosen: the room's lines from the start, or what Global and Amigos are for now
    private void refill() {
        lines.removeAllViews();
        last = 0;
        boolean room = tab == 0;
        quick.setVisibility(room ? View.VISIBLE : View.GONE);
        field.setEnabled(room);
        send.setEnabled(room);
        if (!room) {
            note.setText("");
            lines.addView(row(null, ZaxLang.t(tab == 1
                ? "Global: el chat con cazadores de todas partes llega en la próxima versión del port."
                : "Amigos: los mensajes con tus amigos llegan en la próxima versión del port."), FAINT));
            return;
        }
        read();
    }

    private void read() {
        if (tab != 0) return;
        try {
            byte[] raw = nativeLines(last);
            if (raw == null) return;
            JSONObject o = new JSONObject(new String(raw, StandardCharsets.UTF_8));
            inRoom = o.optBoolean("room");
            me = o.optString("me");
            JSONArray a = o.optJSONArray("lines");
            boolean added = false;
            for (int i = 0; a != null && i < a.length(); i++) {
                JSONObject l = a.getJSONObject(i);
                last = Math.max(last, l.optInt("s"));
                if (l.optString("k").equals("zx")) continue;  // (137: a friend's request or message: Amigos)
                lines.addView(line(l.optString("k"), l.optString("n"), l.optString("t")));
                added = true;
            }
            if (lines.getChildCount() > 120) lines.removeViews(0, lines.getChildCount() - 120);
            if (added) scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
        } catch (UnsatisfiedLinkError | Exception notYet) {
            inRoom = false;
        }
        note.setText(inRoom ? "" : ZaxLang.t("No estás en una sala: entra en una desde Red y servidores."));
        field.setEnabled(inRoom);
        send.setEnabled(inRoom);
        send.setAlpha(inRoom ? 1f : .4f);
        quick.setAlpha(inRoom ? 1f : .4f);
    }

    private View line(String kind, String nick, String said) {
        switch (kind) {
        case "chat": return row(nick, said, SAGE);
        case "mine": return row(ZaxLang.t("Tú"), said, SAGE);
        case "joined": return row(null, nick + " " + ZaxLang.t("entró a la sala"), FAINT);
        case "left": return row(null, nick + " " + ZaxLang.t("salió de la sala"), FAINT);
        case "kicked": return row(null, nick + " " + ZaxLang.t("fue sacado de la sala"), FAINT);
        case "banned": return row(null, nick + " " + ZaxLang.t("ya no puede volver a la sala"), FAINT);
        case "you_joined": return row(null, said.isEmpty() ? ZaxLang.t("Estás en la sala") : ZaxLang.t("Estás en") + " " + said, FAINT);
        case "you_left": return row(null, ZaxLang.t("Saliste de la sala"), FAINT);
        default: return row(nick.isEmpty() ? null : nick, said, SAGE);
        }
    }

    // A line as the menu's rows: who in ivory and heavier, then what was said
    private TextView row(String who, String said, int ink) {
        SpannableStringBuilder s = new SpannableStringBuilder();
        if (who != null && !who.isEmpty()) {
            s.append(who);
            s.setSpan(new StyleSpan(Typeface.BOLD), 0, who.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            s.setSpan(new ForegroundColorSpan(IVORY), 0, who.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            s.append("  ");
        }
        s.append(said);
        TextView t = text("", who == null ? 12 : 14, ink);
        t.setText(s);
        t.setShadowLayer(dp(3), 0, dp(1), 0xe6000000);  // (171: read over the game with no plaque behind)
        t.setPadding(dp(2), dp(3), dp(4), dp(3));
        return t;
    }

    /** (171, Zax: «salga al medio con el teclado que hemos integrado para escribir, y al presionar un vacío o el icono
     *  de chat regresamos a la partida») The port's own keyboard, open with the chat: its «accept» sends the line and
     *  leaves it ready for the next; a touch on anything that is not a key, or back, closes the keyboard and the chat. */
    private ZaxNameKeyboard teclado;
    private void escribir() {
        if (teclado != null) return;
        // (prueba 368, Zax: «el teclado no aparece») out of a room it said nothing: now it says why
        if (!inRoom) { note.setText(ZaxLang.t("Entra a una sala para escribir.")); return; }
        try {
            // (prueba 368: the port's keyboard goes on the game's own window, under this chat's: it was drawn behind it and
            // never seen) the chat steps aside while the keyboard is up; the keyboard's own field shows the line
            dialog.hide();
            teclado = ZaxNameKeyboard.show(game, ZaxLang.t("Mensaje para la sala"), "", 60, true, new ZaxNameKeyboard.Listener() {
                public void edited(String value) {}
                public boolean accepted(String value) {
                    String text = value == null ? "" : value.trim();
                    if (!text.isEmpty() && say(text) && teclado != null) teclado.replaceFromGame("");
                    return false;  // (it stays for the next line)
                }
                public void cancelled() { teclado = null; dialog.show(); }
            });
            teclado.chatLayout();
        } catch (RuntimeException noKeyboard) {
            teclado = null;
            dialog.show();
        }
    }

    private void sendField() {
        String text = field.getText().toString().trim();
        if (text.isEmpty()) return;
        if (say(text)) field.setText("");
    }

    private boolean say(String text) {
        boolean sent = false;
        try { sent = nativeSay(text.getBytes(StandardCharsets.UTF_8)); } catch (UnsatisfiedLinkError old) {}
        if (!sent) note.setText(ZaxLang.t("No se envió: no estás en una sala."));
        return sent;
    }

    private Button arrow(String symbol, int way) {
        Button b = flat(symbol, 15, SAGE);
        b.setOnClickListener(v -> scroll.smoothScrollBy(0, way * Math.max(dp(60), scroll.getHeight() * 2 / 3)));
        b.setContentDescription(ZaxLang.t(way < 0 ? "Anterior" : "Siguiente"));
        b.setLayoutParams(new LinearLayout.LayoutParams(dp(34), dp(30)));
        return b;
    }

    private Button flat(String label, float sp, int ink) {
        Button b = new Button(game);
        b.setAllCaps(false);
        b.setText(label);
        b.setTextColor(ink);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        b.setTypeface(Typeface.create("sans-serif-condensed", Typeface.NORMAL));
        b.setBackground(null);
        b.setMinWidth(0); b.setMinimumWidth(0); b.setMinHeight(0); b.setMinimumHeight(0);
        b.setPadding(dp(6), 0, dp(6), 0);
        b.setStateListAnimator(null);
        return b;
    }

    private TextView text(String s, float sp, int ink) {
        TextView t = new TextView(game);
        t.setText(s);
        t.setTextColor(ink);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTypeface(Typeface.create("sans-serif-condensed", Typeface.NORMAL));
        t.setGravity(Gravity.CENTER_VERTICAL);
        return t;
    }

    private int dp(float v) { return Math.round(v * game.getResources().getDisplayMetrics().density); }
}
