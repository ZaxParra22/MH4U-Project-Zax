// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.app.Activity;
import android.app.Fragment;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ImageSpan;
import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * (0.4.40) Ajustes › Mods › Gestionar mods: only what the mod brings (ZaxMod). On the left what it does
 * as the port does, one of the two at a time; on the right its own options, as its START menu's Mod Settings keeps them
 * (in the character's save), and the port's buttons for it. Zax approved it: docs/propuestas/2026-11-24-mods-en-
 * el-port.png and 2026-11-24-botones-mods-2b.png.
 * (0.4.42, Zax approved: docs/propuestas/2026-11-24-resolucion-sombras-mods.png) Without the mod in the game it
 * opens all the same and says so, with how to add it: before, its entry was hidden and nothing told why.
 * (0.4.44, Zax approved: docs/propuestas/2026-11-24-mods-en-nuestro-codigo.png and 2026-11-24-mods-iconos.png)
 * Without the mod in the game it is the mod's features in the port's own code, with nothing to recompile: what the port does
 * already works from here (holding to gather again, the kick's button, the intro skipped, the smooth camera), each row
 * with its mark and a text that names the port's buttons by their icons, never a console button; what is still to come
 * says so. Nothing tells the player to recompile any more.
 */
public final class ZaxPanel extends Fragment {
    private static final String TAG = "zax-mods";
    private ZaxMenuTheme theme;
    private FrameLayout host;
    private ViewGroup surface;
    private View.OnLayoutChangeListener resize;
    private TextView status, notice;
    private ZaxMod.State state = ZaxMod.read();
    private boolean updating;
    private final List<Runnable> updates = new ArrayList<>();
    private final Runnable poll = new Runnable() {
        public void run() {
            if (host == null || !isAdded()) return;
            state = ZaxMod.read();
            update();
            host.postDelayed(this, 700);
        }
    };

    public ZaxPanel() {}

    private static void show(ZaxJuego a) {
        if (a.isFinishing() || a.isDestroyed() || a.getFragmentManager().isStateSaved() ||
            a.getFragmentManager().findFragmentByTag(TAG) != null) return;
        a.getFragmentManager().beginTransaction().add(android.R.id.content, new ZaxPanel(), TAG).commitNow();
    }

    /** (0.4.44) The panel opened on one of its screens: 1 the rare materials' exchange, 2 the weapon tree, 3 layered
     *  gear, (0.4.46) 4 the wheel's items. From the town's buttons it goes back to the game when closed; `fromMenu`
     *  (Menú › Funciones, 0.4.46), back to the menu. Since 0.4.46 the panel is only these screens: what they switch on
     *  and off is in Menú › Funciones (ZaxRadial.functionEditor). */
    private static int openOn;
    private static boolean openFromMenu;
    private boolean fromMenu;
    static void showExchange(ZaxJuego a) { showOn(a, 1, false); }
    static void showLayered(ZaxJuego a) { showOn(a, 3, false); }
    static void showExchange(ZaxJuego a, boolean fromMenu) { showOn(a, 1, fromMenu); }
    static void showLayered(ZaxJuego a, boolean fromMenu) { showOn(a, 3, fromMenu); }
    static void showWheel(ZaxJuego a, boolean fromMenu) { showOn(a, 4, fromMenu); }
    private static void showOn(ZaxJuego a, int screen, boolean fromMenu) {
        openOn = screen;
        openFromMenu = fromMenu;
        show(a);        // (commitNow: the panel's view is made in it, and takes `openOn`)
        openOn = 0;     // (not taken when the panel was already open or could not open)
        openFromMenu = false;
    }

    /** (0.4.57d) Whether the panel is up (the Smithy's line of layered gear waits for it to come down). */
    static boolean isOpen(ZaxJuego a) {
        return !a.isFinishing() && a.getFragmentManager().findFragmentByTag(TAG) != null;
    }

    static boolean back(ZaxJuego a) {
        Fragment f = a.getFragmentManager().findFragmentByTag(TAG);
        if (!(f instanceof ZaxPanel)) return false;
        ((ZaxPanel) f).dismiss();
        return true;
    }

    private void dismiss() {
        Activity a = ui();
        if (faced) { faced = false; ZaxMod.face(false); }   // (0.4.59: the camera back where it was)
        if (isAdded()) getFragmentManager().beginTransaction().remove(this).commitAllowingStateLoss();
        if (fromMenu && a instanceof ZaxJuego && !a.isFinishing()) ((ZaxJuego) a).abrirAjustes();  // (back to the menu)
    }

    /** (0.2.0-beta 133, Zax: «esos errores no dejes pasar») The activity the panel was made in. A list filled a moment
     *  after the panel left (the wheel's, the exchange's, the looks') still has a context for its views: with
     *  getActivity() null there, `new TextView(null)` stopped the game (java_crash.txt, 0.4.48 to 0.4.56). */
    private Activity ui;
    private Activity ui() { Activity a = getActivity(); return a != null ? a : ui; }

    @Override public View onCreateView(LayoutInflater inflater, ViewGroup container, Bundle saved) {
        ui = getActivity();
        theme = ZaxMenuTheme.from(ui());
        host = new FrameLayout(ui());
        host.setClickable(true);
        LinearLayout card = vertical();
        card.setPadding(dp(14), dp(8), dp(14), dp(8));
        card.setBackground(new ZaxPageFade());ZaxVeil.watch(card);  // (137)
        host.addView(card);

        surface = container;
        notice = label("", 12, theme.foreground);
        notice.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        card.addView(notice);

        fromMenu = openFromMenu;
        if (surface != null) {
            surface.setMotionEventSplittingEnabled(true);
            resize = (v, l, t, r, b, ol, ot, or, ob) -> { if (r - l != or - ol || b - t != ob - ot) size(r - l, b - t); };
            surface.addOnLayoutChangeListener(resize);
            size(surface.getWidth(), surface.getHeight());
        }
        update();
        int screen = openOn;
        openOn = 0;
        host.post(screen == 1 ? this::showExchange : screen == 3 ? this::showLayered
                : screen == 4 ? this::showWheelEditor : this::dismiss);
        return host;
    }

    @Override public void onStart() { super.onStart(); if (host != null) { host.removeCallbacks(poll); host.post(poll); } }
    @Override public void onStop() { if (host != null) host.removeCallbacks(poll); super.onStop(); }
    @Override public void onDestroyView() {
        if (faced) { faced = false; ZaxMod.face(false); }
        if (surface != null && resize != null) surface.removeOnLayoutChangeListener(resize);
        if (host != null) host.removeCallbacks(poll);
        surface = null; resize = null; host = null; updates.clear();
        super.onDestroyView();
    }

    /** Most of the screen, centred: two columns of rows. */
    private void size(int w, int h) {
        if (w <= 0 || h <= 0 || host == null) return;
        if (sideHost) {   // (0.4.59) one column on the right, the game beside it
            int width = Math.min(Math.round(w * .56f), Math.round(h * 208f / 240f));
            host.setLayoutParams(new FrameLayout.LayoutParams(width, -1, Gravity.END | Gravity.CENTER_VERTICAL));
            return;
        }
        if (gameHost) { host.setLayoutParams(new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER)); return; }
        int width = Math.min(w, Math.max(dp(300), Math.round(w * .94f)));
        int height = Math.min(h, Math.max(dp(220), Math.round(h * .94f)));
        host.setLayoutParams(new FrameLayout.LayoutParams(width, height, Gravity.CENTER));
    }

    // ── (0.4.44) the wheel's eight items ───────────────────────────────────────────────────────────────────────────
    // (0.2.0-beta 121, Zax: «la primera imagen se va, la segunda se queda y con un apartado de preset funcional; hazlo
    // pero complejo, añadiendo cosas de baúl y cosas del inventario») The app's own panel again (0.4.44's, not 0.4.59's
    // game-styled lists). Its four presets: each with a name of the player's, the one the hunt uses marked; any of them
    // is worked on without changing the one in use until «Usar en la caza»; renamed, copied from another, its empty
    // slots filled from the pouch, or cleared (a second tap). Its eight slots on a small wheel, as they sit in the hunt,
    // and in a list (one moves a place either way, or is taken out). The items of the pouch and of the item box
    // together, both counts on each, the slot an item already has in the preset; shown all, the pouch's or the box's, and
    // searched by name.
    private int wheelSlot, wheelEdit = -1, wheelShow;  // (wheelShow: 0 all, 1 the pouch, 2 the box)
    private String wheelFind = "";
    private long wheelClearAt;
    private boolean wheelRenaming;
    private int wheelIconsMissing;  // (the game's pictures not read yet in the panel's last fill)
    private final java.util.List<ZaxMod.PouchEntry> wheelBag = new java.util.ArrayList<>(),
            wheelChest = new java.util.ArrayList<>();
    private static final String[] WHEEL_PLACES = {"arriba", "arriba a la derecha", "derecha", "abajo a la derecha", "abajo",
        "abajo a la izquierda", "izquierda", "arriba a la izquierda"};

    private void showWheelEditor() {
        if (host == null) return;
        Activity a = ui();
        if (wheelEdit < 0) wheelEdit = ZaxMod.wheelPage(a);
        FrameLayout layer = new FrameLayout(a);
        layer.setClickable(true);
        layer.setBackground(new ZaxPageFade());ZaxVeil.watch(layer);  // (137)
        LinearLayout box = vertical();
        box.setPadding(dp(14), dp(8), dp(14), dp(6));
        layer.addView(box, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout bar = horizontal();
        box.addView(bar);
        ImageView mark = new ImageView(a);
        mark.setImageDrawable(new ZaxSettingIcon("wheel", theme.foreground, dp(22)));
        bar.addView(mark, new LinearLayout.LayoutParams(dp(22), dp(22)));
        TextView title = label(ZaxLang.t("// Rueda de objetos"), 18, theme.foreground);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        title.setPadding(dp(8), 0, dp(12), 0);
        bar.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        bar.addView(button(ZaxLang.t("Listo"), v -> dismiss()));
        box.addView(label(ZaxLang.t("Toca una casilla y luego un objeto de tu bolsa o de tu baúl. Las casillas van en el "
            + "sentido del reloj, desde arriba."), 12, theme.secondary));
        LinearLayout columns = horizontal();
        columns.setGravity(Gravity.TOP);
        box.addView(columns, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout left = vertical();
        columns.addView(scrolled(left), new LinearLayout.LayoutParams(0, -1, 1));
        columns.addView(new View(a), new LinearLayout.LayoutParams(dp(14), 1));
        LinearLayout right = vertical();
        columns.addView(right, new LinearLayout.LayoutParams(0, -1, 1));
        TextView status = label("", 12, theme.foreground);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        status.setPadding(dp(2), dp(4), dp(2), 0);
        box.addView(status);

        // the items' column: what it shows and the search stay; the list under them is made again
        right.addView(heading(ZaxLang.t("OBJETOS")));
        LinearLayout filters = horizontal();
        right.addView(filters);
        String[] shows = {"Todo", "Bolsa", "Baúl"};
        TextView[] showing = new TextView[shows.length];
        android.widget.EditText find = new android.widget.EditText(a);
        find.setSingleLine(true);
        find.setTextSize(14);
        find.setTextColor(theme.foreground);
        find.setHintTextColor(theme.secondary);
        find.setHint(ZaxLang.t("Buscar"));
        find.setText(wheelFind);
        find.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
                | android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        find.setPadding(dp(10), dp(4), dp(10), dp(4));
        GradientDrawable findBg = new GradientDrawable();
        findBg.setCornerRadius(dp(6));
        findBg.setColor(theme.panel);
        find.setBackground(findBg);
        LinearLayout items = vertical();
        right.addView(scrolled(items), new LinearLayout.LayoutParams(-1, 0, 1));
        Runnable[] fillItems = new Runnable[1], fillLeft = new Runnable[1];
        for (int k = 0; k < shows.length; k++) {
            final int which = k;
            showing[k] = segment(ZaxLang.t(shows[k]));
            mark(showing[k], wheelShow == k);
            showing[k].setOnClickListener(v -> {
                wheelShow = which;
                for (int j = 0; j < showing.length; j++) mark(showing[j], j == which);
                fillItems[0].run();
            });
            filters.addView(showing[k]);
        }
        LinearLayout.LayoutParams findAt = new LinearLayout.LayoutParams(0, dp(34), 1);
        findAt.leftMargin = dp(8);
        filters.addView(find, findAt);
        find.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int af) {}
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) {}
            @Override public void afterTextChanged(android.text.Editable s) { wheelFind = s.toString(); fillItems[0].run(); }
        });

        fillItems[0] = () -> {
            if (host == null || ui() == null || layer.getParent() == null) return;
            items.removeAllViews();
            ZaxMod.WheelChoice[] chosen = ZaxMod.wheelItems(a, wheelEdit);
            // both counts of each item, and its name, the pouch's order first, then the box's
            java.util.Map<Integer, int[]> held = new java.util.LinkedHashMap<>();
            java.util.Map<Integer, String> names = new java.util.HashMap<>();
            for (ZaxMod.PouchEntry p : wheelBag) {
                if (p.item <= 0) continue;
                held.computeIfAbsent(p.item, i -> new int[2])[0] += p.count;
                names.putIfAbsent(p.item, p.name);
            }
            for (ZaxMod.PouchEntry p : wheelChest) {
                if (p.item <= 0) continue;
                held.computeIfAbsent(p.item, i -> new int[2])[1] += p.count;
                if (names.get(p.item) == null || names.get(p.item).isEmpty()) names.put(p.item, p.name);
            }
            if (held.isEmpty()) {
                items.addView(label(ZaxLang.t("Carga tu partida para ver tu bolsa y tu baúl. Se leen al abrir esto, en el "
                    + "pueblo o en una misión."), 12, theme.secondary));
                return;
            }
            String want = plain(wheelFind);
            int shown = 0;
            for (int part = 0; part < 2; part++) {  // (the pouch's, then the box's)
                if (wheelShow == 1 && part == 1 || wheelShow == 2 && part == 0) continue;
                boolean headed = false;
                for (java.util.Map.Entry<Integer, int[]> e : held.entrySet()) {
                    int item = e.getKey(), inBag = e.getValue()[0], inBox = e.getValue()[1];
                    // all: an item of the pouch under it, the box's others under the box; the box alone: all of it
                    boolean here = part == 0 ? inBag > 0 : wheelShow == 2 ? inBox > 0 : inBag == 0 && inBox > 0;
                    String name = names.get(item);
                    if (name == null || name.isEmpty()) name = "#" + item;
                    if (!here || (!want.isEmpty() && !plain(name).contains(want))) continue;
                    if (!headed) {
                        items.addView(heading(ZaxLang.t(part == 0 ? "TU BOLSA" : "TU BAÚL")));
                        headed = true;
                    }
                    LinearLayout r = row();
                    r.addView(wheelPicture(item));
                    LinearLayout text = vertical();
                    text.addView(label(name, 15, theme.foreground));
                    String counts = (inBag > 0 ? ZaxLang.t("bolsa") + " ×" + inBag : "")
                        + (inBag > 0 && inBox > 0 ? "  ·  " : "") + (inBox > 0 ? ZaxLang.t("baúl") + " ×" + inBox : "");
                    text.addView(label(counts, 11, theme.secondary));
                    r.addView(text, new LinearLayout.LayoutParams(0, -2, 1));
                    int slotOf = -1;
                    for (int s = 0; s < chosen.length && slotOf < 0; s++) if (chosen[s].item == item) slotOf = s;
                    if (slotOf >= 0) r.addView(label(ZaxLang.t("casilla") + " " + (slotOf + 1), 12, theme.foreground));
                    final String chosenName = name;
                    r.setClickable(true);
                    r.setOnClickListener(v -> {
                        ZaxMod.wheelItem(a, wheelEdit, wheelSlot, item, chosenName);
                        status.setText(ZaxMod.wheelPresetName(a, wheelEdit) + " · " + ZaxLang.t("casilla") + " "
                            + (wheelSlot + 1) + ": " + chosenName + (inBag == 0 ? ZaxLang.t(" (está en tu baúl: llévalo a la bolsa para usarlo)") : ""));
                        wheelSlot = (wheelSlot + 1) % ZaxMod.WHEEL_SLOTS;
                        fillLeft[0].run();
                        fillItems[0].run();
                    });
                    items.addView(r);
                    shown++;
                }
            }
            if (shown == 0) items.addView(label(want.isEmpty() ? ZaxLang.t("Nada aquí.")
                : ZaxLang.t("Nada se llama así."), 12, theme.secondary));
        };

        fillLeft[0] = () -> {
            if (host == null || ui() == null || layer.getParent() == null) return;
            left.removeAllViews();
            wheelIconsMissing = 0;
            int inUse = ZaxMod.wheelPage(a);
            // the presets: two by two, the one worked on outlined, the one the hunt uses marked
            left.addView(heading(ZaxLang.t("PRESETS")));
            for (int line = 0; line < ZaxMod.WHEEL_PAGES; line += 2) {
                LinearLayout pair = horizontal();
                for (int k = line; k < Math.min(ZaxMod.WHEEL_PAGES, line + 2); k++) {
                    final int page = k;
                    int filled = 0;
                    for (ZaxMod.WheelChoice w : ZaxMod.wheelItems(a, page)) if (w.item > 0) filled++;
                    LinearLayout card = vertical();
                    card.setPadding(dp(10), dp(6), dp(10), dp(6));
                    GradientDrawable bg = new GradientDrawable();
                    bg.setCornerRadius(dp(6));
                    bg.setColor(theme.panel);
                    if (page == wheelEdit) bg.setStroke(Math.max(1, dp(1.5f)), theme.foreground);
                    card.setBackground(bg);
                    TextView name = label(ZaxMod.wheelPresetName(a, page), 14, theme.foreground);
                    name.setTypeface(Typeface.DEFAULT, page == wheelEdit ? Typeface.BOLD : Typeface.NORMAL);
                    name.setSingleLine(true);
                    card.addView(name);
                    card.addView(label(filled + "/" + ZaxMod.WHEEL_SLOTS + (page == inUse ? "  ·  " + ZaxLang.t("en la caza") : ""),
                        11, page == inUse ? theme.foreground : theme.secondary));
                    card.setClickable(true);
                    card.setOnClickListener(v -> {
                        wheelEdit = page;
                        wheelSlot = 0;
                        wheelRenaming = false;
                        status.setText(ZaxMod.wheelPresetName(a, page) + (page == ZaxMod.wheelPage(a) ? ZaxLang.t(": el que usas en la caza.")
                            : ZaxLang.t(": lo editas sin cambiar el de la caza. «Usar en la caza» lo pone.")));
                        fillLeft[0].run();
                        fillItems[0].run();
                    });
                    LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(0, -2, 1);
                    at.rightMargin = k == line ? dp(6) : 0;
                    at.bottomMargin = dp(6);
                    pair.addView(card, at);
                }
                left.addView(pair);
            }
            // what can be done with the preset worked on
            LinearLayout tools = horizontal();
            android.widget.HorizontalScrollView toolsScroll = new android.widget.HorizontalScrollView(a);
            toolsScroll.setHorizontalScrollBarEnabled(false);
            toolsScroll.addView(tools);
            left.addView(toolsScroll);
            boolean used = wheelEdit == inUse;
            Button use = button(ZaxLang.t(used ? "En la caza ✓" : "Usar en la caza"), v -> {
                ZaxMod.wheelPage(a, wheelEdit);
                status.setText(ZaxMod.wheelPresetName(a, wheelEdit) + ZaxLang.t(" es ahora el de la caza."));
                fillLeft[0].run();
            });
            use.setEnabled(!used);
            use.setAlpha(used ? .6f : 1f);
            tools.addView(use);
            tools.addView(button(ZaxLang.t("Renombrar"), v -> { wheelRenaming = !wheelRenaming; fillLeft[0].run(); }));
            tools.addView(button(ZaxLang.t("Copiar de…"), v -> {
                android.widget.PopupMenu menu = new android.widget.PopupMenu(a, v);
                for (int p = 0; p < ZaxMod.WHEEL_PAGES; p++) if (p != wheelEdit) menu.getMenu().add(0, p, p, ZaxMod.wheelPresetName(a, p));
                menu.setOnMenuItemClickListener(it -> {
                    int from = it.getItemId();
                    ZaxMod.wheelPreset(a, wheelEdit, ZaxMod.wheelItems(a, from));
                    status.setText(ZaxMod.wheelPresetName(a, wheelEdit) + ZaxLang.t(": copiados los objetos de ")
                        + ZaxMod.wheelPresetName(a, from) + ".");
                    fillLeft[0].run();
                    fillItems[0].run();
                    return true;
                });
                menu.show();
            }));
            tools.addView(button(ZaxLang.t("Rellenar vacías"), v -> {
                ZaxMod.WheelChoice[] now = ZaxMod.wheelItems(a, wheelEdit);
                java.util.Set<Integer> in = new java.util.HashSet<>();
                for (ZaxMod.WheelChoice w : now) if (w.item > 0) in.add(w.item);
                int added = 0, empty = 0;
                for (ZaxMod.WheelChoice w : now) if (w.item <= 0) empty++;
                for (ZaxMod.PouchEntry p : wheelBag) {
                    if (p.item <= 0 || p.count <= 0 || !in.add(p.item)) continue;
                    int at = -1;
                    for (int s = 0; s < now.length && at < 0; s++) if (now[s].item <= 0) at = s;
                    if (at < 0) break;
                    now[at] = new ZaxMod.WheelChoice(p.item, p.name);
                    added++;
                }
                ZaxMod.wheelPreset(a, wheelEdit, now);
                status.setText(empty == 0 ? ZaxLang.t("No hay casillas vacías.") : added == 0
                    ? ZaxLang.t("Tu bolsa no tiene más objetos para añadir.") : ZaxLang.t("Rellenadas con tu bolsa: ") + added + ".");
                fillLeft[0].run();
                fillItems[0].run();
            }));
            tools.addView(button(ZaxLang.t("Vaciar"), v -> {
                long now = android.os.SystemClock.uptimeMillis();
                if (now - wheelClearAt > 3000) {
                    wheelClearAt = now;
                    status.setText(ZaxLang.t("Toca «Vaciar» otra vez para dejar ") + ZaxMod.wheelPresetName(a, wheelEdit) + ZaxLang.t(" sin objetos."));
                    return;
                }
                wheelClearAt = 0;
                ZaxMod.wheelPreset(a, wheelEdit, new ZaxMod.WheelChoice[0]);
                wheelSlot = 0;
                status.setText(ZaxMod.wheelPresetName(a, wheelEdit) + ZaxLang.t(" quedó sin objetos."));
                fillLeft[0].run();
                fillItems[0].run();
            }));
            if (wheelRenaming) {  // (its name: up to 18 letters; empty, «Preset n» again)
                LinearLayout rename = horizontal();
                android.widget.EditText name = new android.widget.EditText(a);
                name.setSingleLine(true);
                name.setTextSize(14);
                name.setTextColor(theme.foreground);
                name.setHintTextColor(theme.secondary);
                name.setHint("Preset " + (wheelEdit + 1));
                String old = ZaxMod.wheelPresetName(a, wheelEdit);
                if (!old.equals("Preset " + (wheelEdit + 1))) name.setText(old);
                name.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(18)});
                name.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE
                        | android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);
                GradientDrawable nameBg = new GradientDrawable();
                nameBg.setCornerRadius(dp(6));
                nameBg.setColor(theme.panel);
                name.setBackground(nameBg);
                name.setPadding(dp(10), dp(4), dp(10), dp(4));
                rename.addView(name, new LinearLayout.LayoutParams(0, dp(34), 1));
                Runnable save = () -> {
                    ZaxMod.wheelPresetName(a, wheelEdit, name.getText().toString());
                    wheelRenaming = false;
                    status.setText(ZaxLang.t("Nombre guardado: ") + ZaxMod.wheelPresetName(a, wheelEdit) + ".");
                    fillLeft[0].run();
                };
                name.setOnEditorActionListener((t, action, ev) -> { save.run(); return true; });
                rename.addView(button(ZaxLang.t("Guardar"), v -> save.run()));
                left.addView(rename);
            }
            // its eight slots: the small wheel, as they sit in the hunt, and the list
            left.addView(heading(ZaxLang.t("SUS OCHO CASILLAS") + "  ·  " + ZaxMod.wheelPresetName(a, wheelEdit)));
            ZaxMod.WheelChoice[] chosen = ZaxMod.wheelItems(a, wheelEdit);
            LinearLayout wheelLine = horizontal();
            ZaxWheelMini mini = new ZaxWheelMini(a, theme);
            int[] ids = new int[chosen.length];
            for (int s = 0; s < chosen.length; s++) ids[s] = chosen[s].item;
            mini.show(ids, wheelSlot);
            mini.listener(s -> { wheelSlot = s; fillLeft[0].run(); });
            wheelLine.addView(mini, new LinearLayout.LayoutParams(dp(128), dp(128)));
            LinearLayout moves = vertical();
            moves.setPadding(dp(10), 0, 0, 0);
            TextView where = label(ZaxLang.t("Casilla") + " " + (wheelSlot + 1) + " · " + ZaxLang.t(WHEEL_PLACES[wheelSlot]), 13, theme.foreground);
            moves.addView(where);
            LinearLayout moveButtons = horizontal();
            for (int dir : new int[]{-1, 1}) {
                moveButtons.addView(button(dir < 0 ? "◀ " + ZaxLang.t("Mover") : ZaxLang.t("Mover") + " ▶", v -> {
                    ZaxMod.WheelChoice[] now = ZaxMod.wheelItems(a, wheelEdit);
                    int to = (wheelSlot + dir + ZaxMod.WHEEL_SLOTS) % ZaxMod.WHEEL_SLOTS;
                    ZaxMod.WheelChoice keep = now[to];
                    now[to] = now[wheelSlot];
                    now[wheelSlot] = keep;
                    ZaxMod.wheelPreset(a, wheelEdit, now);
                    wheelSlot = to;
                    fillLeft[0].run();
                    fillItems[0].run();
                }));
            }
            moves.addView(moveButtons);
            moves.addView(label(ZaxLang.t("Mover cambia el objeto con la casilla de al lado."), 11, theme.secondary));
            wheelLine.addView(moves, new LinearLayout.LayoutParams(0, -2, 1));
            left.addView(wheelLine);
            for (int i = 0; i < ZaxMod.WHEEL_SLOTS; i++) {
                final int k = i;
                LinearLayout r = row();
                boolean empty = chosen[i].item <= 0;
                r.addView(wheelPicture(chosen[i].item));
                LinearLayout text = vertical();
                text.addView(label((i + 1) + " · " + (empty ? ZaxLang.t("vacía") : chosen[i].name.isEmpty() ? "#" + chosen[i].item
                    : chosen[i].name), 15, empty ? theme.secondary : theme.foreground));
                text.addView(label(ZaxLang.t(WHEEL_PLACES[i]), 11, theme.secondary));
                r.addView(text, new LinearLayout.LayoutParams(0, -2, 1));
                if (!empty) r.addView(button(ZaxLang.t("Quitar"), v -> {
                    ZaxMod.wheelItem(a, wheelEdit, k, 0, "");
                    wheelSlot = k;
                    fillLeft[0].run();
                    fillItems[0].run();
                }));
                GradientDrawable bg = new GradientDrawable();
                bg.setCornerRadius(dp(6));
                bg.setColor(theme.panel);
                if (i == wheelSlot) bg.setStroke(Math.max(1, dp(1.5f)), theme.foreground);
                r.setBackground(bg);
                r.setClickable(true);
                r.setOnClickListener(v -> { wheelSlot = k; fillLeft[0].run(); });
                left.addView(r);
            }
        };

        // the pouch and the box, read by the engine over the next frames: asked again until both are there; and the
        // game's own pictures of their items (ZaxItemArt: the engine reads the game's icon sheet from the player's own
        // game once it runs), drawn again until each one is there (some twenty seconds at most)
        final int[] tries = {0, 0};
        Runnable[] read = new Runnable[1];
        read[0] = () -> {
            if (host == null || ui() == null || layer.getParent() == null) return;
            java.util.List<ZaxMod.PouchEntry> bag = ZaxMod.pouch(), chest = ZaxMod.box();
            if (!bag.isEmpty()) { wheelBag.clear(); wheelBag.addAll(bag); }
            if (!chest.isEmpty()) { wheelChest.clear(); wheelChest.addAll(chest); }
            fillLeft[0].run();
            fillItems[0].run();
            boolean reading = (bag.isEmpty() || chest.isEmpty()) && tries[0]++ < 12;
            boolean pictures = wheelIconsMissing > 0 && tries[1]++ < 30;
            if (reading || pictures) host.postDelayed(read[0], reading ? 500 : 700);
        };
        ZaxMod.pouch();  // (asks the engine for a reading: the next frame's)
        ZaxMod.box();    // (and the item box's, over the next frames)
        host.addView(layer, new FrameLayout.LayoutParams(-1, -1));
        fillLeft[0].run();
        fillItems[0].run();
        host.postDelayed(read[0], 120);
    }

    /** (121) An item's picture in the wheel's editor: the game's own (ZaxItemArt), 32 dp a side; counted while the
     *  game has not given it yet, so the panel draws itself again until it has. An empty slot: its place only. */
    private View wheelPicture(int item) {
        Bitmap b = item > 0 ? ZaxItemArt.icon(item) : null;
        if (item > 0 && b == null) wheelIconsMissing++;
        return gamePicture(b, 32);
    }

    /** A name as the search compares it: lower case, without accents. */
    private static String plain(String s) {
        if (s == null) return "";
        String n = java.text.Normalizer.normalize(s.toLowerCase(java.util.Locale.ROOT), java.text.Normalizer.Form.NFD);
        return n.replaceAll("\\p{M}+", "").trim();
    }

    /** (0.4.59) The game-styled panel over the whole of the panel's place: no card nor black frame around it. */
    private boolean gameHost, sideHost, faced;
    private ZaxGameListPanel gameList(boolean side) {
        gameHost = true;
        sideHost = side;
        if (surface != null) size(surface.getWidth(), surface.getHeight());
        else host.setLayoutParams(new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        host.setBackgroundColor(0);
        ZaxGameListPanel v = new ZaxGameListPanel(ui());
        v.side = side;
        host.addView(v, new FrameLayout.LayoutParams(-1, -1));
        return v;
    }

    // ── (0.4.44) the rare materials' exchange ────────────────────────────────────────────────────────────────────
    private ZaxMod.Exchange chosenExchange;
    private final Map<Integer, Integer> giving = new HashMap<>();
    private boolean showAllExchanges;

    private void showExchange() {
        if (host == null) return;
        FrameLayout layer = new FrameLayout(ui());
        layer.setClickable(true);
        layer.setBackground(new ZaxPageFade());ZaxVeil.watch(layer);  // (137)
        LinearLayout box = vertical();
        box.setPadding(dp(14), dp(8), dp(14), dp(8));
        layer.addView(box, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout bar = horizontal();
        box.addView(bar);
        ImageView mark = new ImageView(ui());
        mark.setImageDrawable(new ZaxSettingIcon("rare_exchange", theme.foreground, dp(22)));
        bar.addView(mark, new LinearLayout.LayoutParams(dp(22), dp(22)));
        TextView title = label("// Materiales raros", 18, theme.foreground);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        title.setPadding(dp(8), 0, dp(12), 0);
        bar.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        Button all = button("", null);
        bar.addView(all);
        bar.addView(button("Listo", v -> dismiss()));
        TextView status = label("", 12, theme.secondary);
        box.addView(status);
        LinearLayout columns = horizontal();
        columns.setGravity(Gravity.TOP);
        box.addView(columns, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout list = vertical(), detail = vertical();
        columns.addView(scrolled(list), new LinearLayout.LayoutParams(0, -1, 1));
        View gap = new View(ui());
        columns.addView(gap, new LinearLayout.LayoutParams(dp(14), 1));
        columns.addView(scrolled(detail), new LinearLayout.LayoutParams(0, -1, 1));
        TextView result = label("", 13, theme.foreground);
        box.addView(result);

        java.util.List<ZaxMod.Exchange> table = ZaxMod.exchanges(ui());
        java.util.LinkedHashSet<Integer> ids = new java.util.LinkedHashSet<>();
        for (ZaxMod.Exchange e : table) { ids.add(e.item); for (int p : e.pool) ids.add(p); }
        int[] asked = new int[ids.size()];
        int n = 0;
        for (int id : ids) asked[n++] = id;
        String[] ranks = {"", "rango bajo", "rango alto", "rango G"};
        final long opened = android.os.SystemClock.uptimeMillis();
        Runnable[] fill = new Runnable[1];
        fill[0] = () -> {
            if (host == null || ui() == null) return;
            boolean[] can = new boolean[1];
            Map<Integer, ZaxMod.Held> held = ZaxMod.exchangeHeld(can);
            all.setText(showAllExchanges ? "Solo los que puedes" : "Ver todos");
            all.setOnClickListener(v -> { showAllExchanges = !showAllExchanges; fill[0].run(); });
            list.removeAllViews();
            detail.removeAllViews();
            if (held.isEmpty()) {
                boolean late = android.os.SystemClock.uptimeMillis() - opened > 3000;
                status.setText(late ? "El juego no responde: abre esto con tu partida cargada, en el pueblo."
                    : "Leyendo tu cofre y tu bolsa…");
                if (late) ZaxMod.exchangeRead(asked);
                host.postDelayed(() -> { if (layer.getParent() != null) fill[0].run(); }, late ? 1000 : 400);
                return;
            }
            status.setText(can[0] ? "Entrega los objetos que pide cada material raro (de cualquiera de los que lo pagan) y " +
                "recibe uno en tu cofre. Se toman del cofre primero y luego de la bolsa."
                : "Solo se cambia en el pueblo y sin un menú del juego abierto: ve al pueblo y vuelve a abrir esto.");
            list.addView(heading("MATERIALES RAROS"));
            int shown = 0;
            for (ZaxMod.Exchange e : table) {
                ZaxMod.Held rare = held.get(e.item);
                if (rare == null || rare.name.isEmpty()) continue;
                int have = 0;
                for (int p : e.pool) { ZaxMod.Held h = held.get(p); if (h != null) have += h.count; }
                boolean enough = have >= e.units;
                if (!showAllExchanges && !enough && e != chosenExchange) continue;
                shown++;
                LinearLayout r = row();
                r.addView(itemPicture(e.item));  // (0.4.55)
                LinearLayout text = vertical();
                text.addView(label(rare.name + (rare.count > 0 ? "  ·  tienes " + rare.count : ""), 15, theme.foreground));
                text.addView(label(ranks[Math.max(0, Math.min(3, e.rank))] + " · pide " + e.units + " · tienes " + have +
                    " de los que lo pagan", 11, theme.secondary));
                r.addView(text, new LinearLayout.LayoutParams(0, -2, 1));
                r.setAlpha(enough ? 1f : .55f);
                GradientDrawable bg = new GradientDrawable();
                bg.setCornerRadius(dp(6));
                bg.setColor(theme.panel);
                if (e == chosenExchange) bg.setStroke(Math.max(1, dp(1.5f)), theme.foreground);
                r.setBackground(bg);
                r.setClickable(true);
                r.setOnClickListener(v -> { chosenExchange = e; giving.clear(); fill[0].run(); });
                list.addView(r);
            }
            if (shown == 0) list.addView(label("Aún no tienes materiales para ninguno: pulsa «Ver todos» para ver qué pide cada uno.",
                12, theme.secondary));
            ZaxMod.Exchange e = chosenExchange;
            if (e == null) {
                detail.addView(label("Elige un material raro.", 13, theme.secondary));
                return;
            }
            ZaxMod.Held rare = held.get(e.item);
            detail.addView(heading("ENTREGAS PARA " + (rare == null ? "#" + e.item : rare.name).toUpperCase(java.util.Locale.ROOT)));
            int total = 0;
            for (int v : giving.values()) total += v;
            for (int p : e.pool) {
                ZaxMod.Held h = held.get(p);
                if (h == null || h.name.isEmpty()) continue;
                final int item = p;
                int give = giving.getOrDefault(p, 0);
                LinearLayout r = row();
                LinearLayout text = vertical();
                text.addView(label(h.name, 14, theme.foreground));
                text.addView(label("tienes " + h.count, 11, theme.secondary));
                r.addView(text, new LinearLayout.LayoutParams(0, -2, 1));
                final int max = h.count;
                final int left = e.units - total;
                Button less = button("−", v -> { int g = giving.getOrDefault(item, 0); if (g > 0) giving.put(item, g - 1); fill[0].run(); });
                Button more = button("+", v -> { int g = giving.getOrDefault(item, 0); if (g < max && left > 0) giving.put(item, g + 1); fill[0].run(); });
                TextView amount = label(String.valueOf(give), 15, theme.foreground);
                amount.setGravity(Gravity.CENTER);
                amount.setMinWidth(dp(34));
                less.setEnabled(give > 0);
                more.setEnabled(give < max && left > 0);
                r.addView(less);
                r.addView(amount);
                r.addView(more);
                r.setAlpha(h.count > 0 ? 1f : .5f);
                detail.addView(r);
            }
            boolean room = rare != null && rare.room > 0;
            TextView sum = label("Entregas " + total + " de " + e.units + (room ? "" : " · tu cofre no tiene sitio para él"), 13,
                theme.foreground);
            sum.setPadding(dp(2), dp(6), dp(2), dp(6));
            detail.addView(sum);
            Button go = button("Cambiar", null);
            go.setEnabled(can[0] && room && total == e.units);
            go.setOnClickListener(v -> {
                int k = 0;
                int[] items = new int[giving.size()], counts = new int[giving.size()];
                for (Map.Entry<Integer, Integer> g : giving.entrySet()) { items[k] = g.getKey(); counts[k++] = g.getValue(); }
                ZaxMod.trade(e.item, items, counts);
                result.setText("Cambiando…");
                long start = android.os.SystemClock.uptimeMillis();
                host.postDelayed(new Runnable() {
                    public void run() {
                        if (host == null || ui() == null) return;
                        int r = ZaxMod.tradeResult();
                        if (r == 0 && android.os.SystemClock.uptimeMillis() - start < 2000) { host.postDelayed(this, 80); return; }
                        result.setText(r == 1 ? "Hecho: " + (rare == null ? "el material" : rare.name) + " está en tu cofre."
                            : r == 2 ? "No tienes todos esos objetos." : r == 3 ? "Tu cofre no tiene sitio."
                            : "Ahora no se puede: ve al pueblo, sin un menú del juego abierto.");
                        giving.clear();
                        ZaxMod.exchangeRead(asked);
                        host.postDelayed(fill[0], 250);
                    }
                }, 80);
            });
            detail.addView(go);
        };
        ZaxMod.exchangeRead(asked);
        host.postDelayed(fill[0], 250);
        host.addView(layer, new FrameLayout.LayoutParams(-1, -1));
    }

    // ── (0.4.44) a screen of ours over the panel: its mark and title, «Listo», a status line ──────────────────────
    private static final class Screen {
        FrameLayout layer;
        LinearLayout box, bar;
        TextView status;
    }

    private Screen screen(String mark, String title) {
        Screen sc = new Screen();
        sc.layer = new FrameLayout(ui());
        sc.layer.setClickable(true);
        sc.layer.setBackground(new ZaxPageFade());ZaxVeil.watch(sc.layer);  // (137)
        sc.box = vertical();
        sc.box.setPadding(dp(14), dp(8), dp(14), dp(8));
        sc.layer.addView(sc.box, new FrameLayout.LayoutParams(-1, -1));
        sc.bar = horizontal();
        sc.box.addView(sc.bar);
        ImageView icon = new ImageView(ui());
        icon.setImageDrawable(new ZaxSettingIcon(mark, theme.foreground, dp(22)));
        sc.bar.addView(icon, new LinearLayout.LayoutParams(dp(22), dp(22)));
        TextView name = label(title, 18, theme.foreground);
        name.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        name.setPadding(dp(8), 0, dp(12), 0);
        sc.bar.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        sc.status = label("", 12, theme.secondary);
        sc.box.addView(sc.status);
        return sc;
    }

    private void close(Screen sc) {
        dismiss();  // (0.4.46: the panel is the screen; back to the game, or to the menu it was opened from)
    }

    private GradientDrawable card(boolean chosen) {
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(6));
        bg.setColor(theme.panel);
        if (chosen) bg.setStroke(Math.max(1, dp(1.5f)), theme.foreground);
        return bg;
    }

    // ── (0.4.44) layered gear ────────────────────────────────────────────────────────────────────────────────────
    private int layeredPart;

    private void showLayered() {
        if (host == null) return;
        // (0.4.59, Zax: «quiero ver al cazador… también con la otra ruta mediante el botón») one column on the right, as
        // the Smithy's: the pieces worn as tabs above, the looks below; beside it the game, where the hunter wears each
        // look as it is chosen (the engine dresses him again in the town), the camera round to his front
        ZaxGameListPanel v = gameList(true);
        v.title = "Armadura superpuesta";
        v.hint = "";
        v.header[0] = "Lo que llevas";
        v.header[1] = "Se ve como";
        faced = true;
        ZaxMod.face(true);
        v.keys = new String[]{"Quitar todos", "Volver"};
        String[] partNames = {"Arma", "Torso", "Brazos", "Cintura", "Piernas", "Cabeza"};
        long[] asked = {android.os.SystemClock.uptimeMillis()};
        java.util.List<ZaxMod.Piece> worn = new java.util.ArrayList<>();
        java.util.List<int[]> choices = new java.util.ArrayList<>();   // (the right list's looks: -1 own, 0 none, an id)
        Runnable[] fill = new Runnable[1];
        fill[0] = () -> {
            if (host == null || ui() == null || v.getParent() == null) return;
            boolean[] can = new boolean[1];
            worn.clear();
            java.util.List<ZaxMod.Piece> offered = ZaxMod.layeredPieces(can, worn);
            v.rows[0].clear();
            v.rows[1].clear();
            choices.clear();
            if (worn.size() < 6) {
                boolean late = android.os.SystemClock.uptimeMillis() - asked[0] > 3000;
                v.note = late ? "Ábrelo en el pueblo, con tu partida cargada." : "Leyendo tu equipo…";
                if (late) { ZaxMod.layeredRead(); asked[0] = android.os.SystemClock.uptimeMillis() - 2000; }
                v.reveal();
                host.postDelayed(fill[0], late ? 1000 : 300);
                return;
            }
            v.note = ZaxMod.layeredOn(ui()) ? "" : "Apagado: enciéndelo en Menú › Funciones.";
            for (int i = 0; i < 6; i++) {
                ZaxMod.Piece p = worn.get(i);
                boolean nothing = p.id == 0;
                int look = nothing ? -1 : ZaxMod.look(ui(), p.type, p.id);
                ZaxGameListPanel.Row r = new ZaxGameListPanel.Row();
                r.icon = ZaxItemArt.gear(p.type, nothing ? 0 : p.rarity);   // (0.4.60: the part's armour picture, dim with nothing on)
                r.title = nothing ? partNames[i] + ": nada puesto" : p.name.isEmpty() ? "#" + p.id : p.name;
                r.sub = nothing ? "" : "se ve como: " + (look < 0 ? "su propio aspecto" : look == 0 ? "sin pieza" : pieceName(offered, p.type, look));
                r.dim = nothing;
                r.mark = look >= 0 && !nothing;
                v.rows[0].add(r);
            }
            layeredPart = Math.max(0, Math.min(5, layeredPart));
            if (worn.get(layeredPart).id == 0)   // (the tab shown: a piece worn)
                for (int i = 0; i < 6; i++) if (worn.get(i).id != 0) { layeredPart = i; break; }
            v.lit[0] = layeredPart;
            ZaxMod.Piece p = worn.get(layeredPart);
            v.header[1] = "Se ve como · " + partNames[layeredPart];
            v.lit[1] = -1;
            if (p.id != 0) {
                int current = ZaxMod.look(ui(), p.type, p.id);
                addLook(v, choices, -1, "Su propio aspecto", ZaxItemArt.gear(p.type, p.rarity), current);
                if (p.type < 7) addLook(v, choices, 0, "Sin pieza", null, current);
                for (ZaxMod.Piece o : offered)
                    if (o.type == p.type && o.id != p.id) addLook(v, choices, o.id, o.name.isEmpty() ? "#" + o.id : o.name, ZaxItemArt.gear(o.type, o.rarity), current);
            } else if (v.note.isEmpty()) v.note = "Elige una pieza que lleves puesta.";
            v.keyOn = new boolean[]{true, true};
            v.reveal();
        };
        v.listener = new ZaxGameListPanel.Listener() {
            @Override public void row(int list, int index) {
                if (list == 0) { if (index < worn.size() && worn.get(index).id != 0) { layeredPart = index; fill[0].run(); } return; }
                if (index >= choices.size() || layeredPart >= worn.size()) return;
                ZaxMod.Piece p = worn.get(layeredPart);
                ZaxMod.look(ui(), p.type, p.id, choices.get(index)[0]);
                fill[0].run();
            }
            @Override public void key(int which) {
                if (which == 1) { dismiss(); return; }
                for (String key : ZaxMod.looks(ui()).keySet()) {
                    String[] k = key.split(":");
                    try { ZaxMod.look(ui(), Integer.parseInt(k[0]), Integer.parseInt(k[1]), -1); }
                    catch (RuntimeException ignored) {}
                }
                fill[0].run();
            }
        };
        ZaxMod.pushLooks(ui());
        ZaxMod.layeredRead();
        host.postDelayed(fill[0], 200);
    }

    private static void addLook(ZaxGameListPanel v, java.util.List<int[]> choices, int look, String name, Bitmap picture, int current) {
        ZaxGameListPanel.Row r = new ZaxGameListPanel.Row();
        r.icon = picture;
        r.title = name;
        if (look == current) { v.lit[1] = v.rows[1].size(); r.right = "Puesto"; }
        v.rows[1].add(r);
        choices.add(new int[]{look});
    }

    private static String pieceName(java.util.List<ZaxMod.Piece> offered, int type, int id) {
        for (ZaxMod.Piece o : offered) if (o.type == type && o.id == id) return o.name;
        return "#" + id;
    }

    private View lookRow(ZaxMod.Piece worn, int look, String name, int current, Runnable[] fill, Bitmap picture) {
        LinearLayout r = row();
        r.addView(gamePicture(picture));  // (0.4.55)
        r.addView(label(name, 14, theme.foreground), new LinearLayout.LayoutParams(0, -2, 1));
        if (look == current) r.addView(label("✓", 15, theme.foreground));
        r.setBackground(card(look == current));
        r.setClickable(true);
        r.setOnClickListener(v -> {
            ZaxMod.look(ui(), worn.type, worn.id, look);
            say((worn.name.isEmpty() ? "La pieza" : worn.name) + ": " + (look < 0 ? "su propio aspecto." : name + "."));
            fill[0].run();
        });
        return r;
    }

    private final Map<String, Bitmap> art = new HashMap<>();

    /** The text with each {name} turned into that button of the port, at the text's height (its picture in the assets:
     *  gran-espada/portada/zax-gs-name.png, the kick's gran-espada/combate/patada.png). */
    private CharSequence withIcons(String text, TextView view) {
        SpannableStringBuilder out = new SpannableStringBuilder();
        int size = Math.round(view.getLineHeight() * 1.35f);
        int at = 0;
        while (at < text.length()) {
            int open = text.indexOf('{', at), close = open < 0 ? -1 : text.indexOf('}', open);
            if (open < 0 || close < 0) { out.append(text.substring(at)); break; }
            out.append(text, at, open);
            String name = text.substring(open + 1, close);
            Bitmap picture = picture(name);
            int start = out.length();
            out.append(name);
            if (picture != null) {
                BitmapDrawable d = new BitmapDrawable(getResources(), picture);
                d.setBounds(0, 0, size, size);
                out.setSpan(new ImageSpan(d, ImageSpan.ALIGN_BOTTOM), start, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            at = close + 1;
        }
        return out;
    }

    /** (0.4.55) An item's picture as the game has it (ZaxItemArt), 28 dp a side with whole pixels; an empty place of
     *  the same size while the game has given none, so the rows keep their line. */
    private View itemPicture(int item) { return gamePicture(ZaxItemArt.icon(item)); }
    private View gamePicture(Bitmap b) { return gamePicture(b, 28); }
    private View gamePicture(Bitmap b, int side) {
        ImageView v = new ImageView(ui());
        if (b != null) {
            BitmapDrawable d = new BitmapDrawable(getResources(), b);
            d.setFilterBitmap(true);
            v.setImageDrawable(d);
        }
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(side), dp(side));
        p.rightMargin = dp(8);
        p.gravity = Gravity.CENTER_VERTICAL;
        v.setLayoutParams(p);
        return v;
    }

    private Bitmap picture(String name) {
        if (art.containsKey(name)) return art.get(name);
        String path = name.equals("patada") ? "gran-espada/combate/patada.png" : "gran-espada/portada/zax-gs-" + name + ".png";
        Bitmap b = null;
        try (InputStream in = ui().getAssets().open(path)) { b = BitmapFactory.decodeStream(in); }
        catch (java.io.IOException missing) { android.util.Log.w("ZaxMod", "falta " + path); }
        art.put(name, b);
        return b;
    }

    private TextView note(String text) {
        TextView v = label(text, 12, theme.secondary);
        v.setPadding(dp(2), 0, dp(2), dp(6));
        return v;
    }

    private void update() {
        if (host == null) return;
        updating = true;
        try {
            for (Runnable r : updates) r.run();
        } finally {
            updating = false;
        }
    }

    private void say(String text) { if (notice != null) notice.setText(text); }

    // ── pieces in the menu's look ───────────────────────────────────────────────────────────────────────────────────
    private int dp(float v) { return Math.round(getResources().getDisplayMetrics().density * v); }
    private LinearLayout vertical() { LinearLayout l = new LinearLayout(ui()); l.setOrientation(LinearLayout.VERTICAL); return l; }
    private LinearLayout horizontal() { LinearLayout l = new LinearLayout(ui()); l.setGravity(Gravity.CENTER_VERTICAL); return l; }
    private ScrollView scrolled(View content) {
        ScrollView s = new ScrollView(ui());
        s.setFillViewport(false);
        s.addView(content);
        return s;
    }
    private TextView label(String text, int sp, int color) {
        TextView v = new TextView(ui());
        v.setText(text); v.setTextSize(sp); v.setTextColor(color);
        return v;
    }
    private TextView heading(String text) {
        TextView v = label(text, 11, theme.secondary);
        v.setLetterSpacing(.08f);
        v.setPadding(dp(2), dp(10), 0, dp(4));
        return v;
    }
    private LinearLayout row() {
        LinearLayout r = horizontal();
        r.setPadding(dp(10), dp(6), dp(8), dp(6));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(6));
        bg.setColor(theme.panel);
        r.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(5);
        r.setLayoutParams(lp);
        return r;
    }
    private TextView segment(String text) {
        TextView v = label(text, 13, theme.foreground);
        v.setGravity(Gravity.CENTER);
        v.setPadding(dp(10), dp(4), dp(10), dp(4));
        v.setClickable(true);
        v.setFocusable(true);
        return v;
    }
    private void mark(TextView segment, boolean selected) {
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(6));
        bg.setColor(selected ? theme.foreground : 0);
        segment.setBackground(bg);
        segment.setTextColor(selected ? theme.background : theme.foreground);
        segment.setTypeface(Typeface.DEFAULT, selected ? Typeface.BOLD : Typeface.NORMAL);
        segment.setSelected(selected);
    }
    private Button button(String text, View.OnClickListener click) {
        Button b = new Button(ui(), null, android.R.attr.borderlessButtonStyle);
        b.setText(text); b.setAllCaps(false); b.setTextColor(theme.foreground);
        b.setTextSize(14); b.setMinWidth(0); b.setMinimumWidth(0); b.setPadding(dp(8), 0, dp(8), 0);
        if (click != null) b.setOnClickListener(click);
        return b;
    }
    private Switch themedSwitch() {
        Switch toggle = new Switch(ui());
        int[][] states = {{android.R.attr.state_checked}, {}};
        toggle.setThumbTintList(new ColorStateList(states, new int[]{theme.foreground, theme.secondary}));
        toggle.setTrackTintList(new ColorStateList(states, new int[]{theme.secondary, theme.line}));
        return toggle;
    }
}
