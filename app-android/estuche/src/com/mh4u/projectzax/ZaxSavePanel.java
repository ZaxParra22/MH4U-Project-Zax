// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.app.*;
import android.content.Intent;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import org.json.JSONObject;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;

/**
 * Partidas › Datos de guardado › Gestionar partidas (0.4.35): the save in use and its copies, each with its icon, name,
 * description, date and size; Importar and Exportar through the port's own browser (ZaxInGamePicker), Copia ahora,
 * Restaurar, Duplicar and Borrar (ZaxSaves). Opened from the menu, it goes back to the menu.
 */
public final class ZaxSavePanel extends Fragment {
    private static final String TAG = "zax-partidas";
    private static final long HOLD_MS = 2000;
    private ZaxMenuTheme theme;
    private ViewGroup surface;
    private View.OnLayoutChangeListener resize;
    private FrameLayout host;
    private LinearLayout column, list, detail, sheet;
    private TextView status, notes;
    private Button exit;
    private ZaxInGamePicker picker;
    private boolean busy;
    private String selection = ZaxSaves.ACTIVE, message = "";
    private List<ZaxSaves.Entry> entries = new ArrayList<>();
    private JSONObject pending;
    private final Handler main = new Handler(Looper.getMainLooper());

    public ZaxSavePanel() {}

    static void open(ZaxJuego a) {
        if (a.isFinishing() || a.isDestroyed() || a.getFragmentManager().isStateSaved() || a.getFragmentManager().findFragmentByTag(TAG) != null) return;
        a.getFragmentManager().beginTransaction().add(android.R.id.content, new ZaxSavePanel(), TAG).commitNow();
    }

    /** The back key: the browser, a sheet, then the panel (to the menu). */
    static boolean back(Activity activity) {
        Fragment fragment = activity.getFragmentManager().findFragmentByTag(TAG);
        if (!(fragment instanceof ZaxSavePanel)) return false;
        ZaxSavePanel panel = (ZaxSavePanel) fragment;
        if (panel.picker != null) panel.picker.back();
        else if (panel.sheet != null) panel.closeSheet();
        else panel.dismiss();
        return true;
    }

    private void dismiss() {
        Activity a = getActivity();
        if (isAdded()) getFragmentManager().beginTransaction().remove(this).commitAllowingStateLoss();
        if (a instanceof ZaxJuego && !a.isFinishing()) ((ZaxJuego) a).abrirAjustes();  // (back to the menu, where it was)
    }

    // ---- views
    private int dp(float v) { return Math.round(getResources().getDisplayMetrics().density * v); }
    private LinearLayout vertical() { LinearLayout l = new LinearLayout(getActivity()); l.setOrientation(LinearLayout.VERTICAL); return l; }
    private LinearLayout horizontal() { LinearLayout l = new LinearLayout(getActivity()); l.setGravity(Gravity.CENTER_VERTICAL); return l; }
    private TextView label(String text, int sp, int color) {
        TextView v = new TextView(getActivity()); v.setText(text); v.setTextSize(sp); v.setTextColor(color); return v;
    }
    private TextView bold(String text, int sp) { TextView v = label(text, sp, theme.foreground); v.setTypeface(Typeface.DEFAULT_BOLD); return v; }
    private Button button(String text, View.OnClickListener click) {
        Button b = new Button(getActivity(), null, android.R.attr.borderlessButtonStyle);
        b.setText(text); b.setAllCaps(false); b.setTextColor(theme.foreground); b.setTextSize(14);
        b.setMinWidth(0); b.setMinimumWidth(0); b.setPadding(dp(8), 0, dp(8), 0); b.setOnClickListener(click);
        return b;
    }
    private Drawable outline(int color, boolean filled) {
        GradientDrawable d = new GradientDrawable(); d.setCornerRadius(dp(4)); d.setStroke(Math.max(1, dp(1)), color);
        d.setColor(filled ? color : Color.TRANSPARENT); return d;
    }
    private TextView tag(String text, boolean strong) {
        TextView t = label(text, 10, strong ? theme.background : theme.secondary);
        t.setTypeface(Typeface.DEFAULT_BOLD); t.setPadding(dp(6), dp(1), dp(6), dp(1));
        t.setBackground(outline(strong ? theme.foreground : theme.line, strong));
        return t;
    }
    private ImageView picture(File file, int w, int h) {
        ImageView image = new ImageView(getActivity());
        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        image.setBackground(outline(theme.line, false));
        image.setLayoutParams(new LinearLayout.LayoutParams(dp(w), dp(h)));
        Bitmap bmp = thumbnail(file, dp(w));
        if (bmp != null) image.setImageBitmap(bmp);
        image.setContentDescription("Icono de la partida");
        return image;
    }
    static Bitmap thumbnail(File file, int width) {
        if (file == null || !file.isFile()) return null;
        BitmapFactory.Options o = new BitmapFactory.Options(); o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getPath(), o);
        if (o.outWidth < 1) return null;
        o.inJustDecodeBounds = false; o.inSampleSize = 1;
        while (o.outWidth / (o.inSampleSize * 2) >= width) o.inSampleSize *= 2;
        return BitmapFactory.decodeFile(file.getPath(), o);
    }

    @Override public View onCreateView(LayoutInflater inflater, ViewGroup container, Bundle state) {
        if (state != null) selection = state.getString("sel", ZaxSaves.ACTIVE);
        theme = ZaxMenuTheme.from(getActivity());
        column = vertical(); column.setPadding(dp(12), dp(5), dp(12), dp(6)); column.setBackgroundColor(theme.background);
        LinearLayout bar = horizontal(); column.addView(bar);
        bar.addView(label("Partidas", 22, theme.foreground), new LinearLayout.LayoutParams(0, -2, 1));
        bar.addView(button("Importar", v -> pick("partidas", this::importChoice)));
        bar.addView(button("Exportar", v -> exportSheet()));
        bar.addView(button("DLC y eventos", v -> extraSheet()));  // (148)
        exit = button("×  Volver", v -> dismiss()); bar.addView(exit);
        LinearLayout body = new LinearLayout(getActivity());
        column.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));
        ScrollView left = new ScrollView(getActivity()); list = vertical(); left.addView(list);
        ScrollView right = new ScrollView(getActivity()); detail = vertical(); detail.setPadding(dp(10), 0, 0, 0); right.addView(detail);
        body.addView(left, new LinearLayout.LayoutParams(0, -1, 1));
        body.addView(right, new LinearLayout.LayoutParams(0, -1, 1.15f));
        notes = label("", 12, theme.secondary); column.addView(notes);
        status = label("", 12, theme.foreground); status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE); column.addView(status);
        host = new FrameLayout(getActivity()); host.setClickable(true); host.addView(column);
        surface = container;
        if (surface != null) {
            surface.setMotionEventSplittingEnabled(true);
            resize = (v, l, t, r, b, ol, ot, or, ob) -> { if (r - l != or - ol || b - t != ob - ot) sizePanel(r - l, b - t, body); };
            surface.addOnLayoutChangeListener(resize);
            sizePanel(surface.getWidth(), surface.getHeight(), body);
        }
        return host;
    }

    /** Wide, as the menu: two columns side by side, or one under the other on a narrow screen. */
    private void sizePanel(int w, int h, LinearLayout body) {
        if (w <= 0 || h <= 0 || host == null) return;
        int width = Math.min(w, Math.min(dp(920), Math.max(dp(320), (int) (w * .78f))));
        int height = Math.min(h, Math.max(dp(220), (int) (h * .94f)));
        host.setLayoutParams(new FrameLayout.LayoutParams(width, height, Gravity.CENTER));
        body.setOrientation(width >= dp(600) ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        for (int i = 0; i < body.getChildCount(); i++) {
            View child = body.getChildAt(i);
            child.setLayoutParams(width >= dp(600) ? new LinearLayout.LayoutParams(0, -1, i == 0 ? 1 : 1.15f)
                                                    : new LinearLayout.LayoutParams(-1, 0, 1));
        }
    }

    @Override public void onStart() {
        super.onStart();
        if (busy || picker != null) return;
        Activity a = getActivity();
        // the scene behind the menu, for the icon of the save in use until the player picks one
        ZaxGameCapture.sceneThumbnail(a, ZaxSaves.scene(a), ok -> { if (isAdded() && !busy) refresh(""); });
    }
    @Override public void onSaveInstanceState(Bundle out) { super.onSaveInstanceState(out); out.putString("sel", selection); }
    @Override public void onDestroyView() {
        if (surface != null && resize != null) surface.removeOnLayoutChangeListener(resize);
        surface = null; resize = null; closePicker(); closeSheet(); host = null; busy = false; main.removeCallbacksAndMessages(null);
        super.onDestroyView();
    }

    // ---- work off the UI thread, then the list again
    private interface Task { String run(Activity a) throws Exception; }
    private void perform(String running, Task task) {
        if (busy || getActivity() == null) return;
        busy = true; status.setText(running); enable(column, false); exit.setEnabled(true);
        Activity a = getActivity();
        FrameLayout requested = host;
        ZaxHudMods.io.execute(() -> {
            String result;
            try { result = task.run(a); } catch (Exception e) { result = "Error · " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()); }
            List<ZaxSaves.Entry> read = null;
            JSONObject waiting = null;
            String notice = "";
            try {
                read = ZaxSaves.list(a);
                waiting = ZaxSaves.pending(a);
                File n = ZaxSaves.noticeFile(a);
                if (n.isFile()) { notice = new String(Files.readAllBytes(n.toPath()), StandardCharsets.UTF_8).trim(); Files.deleteIfExists(n.toPath()); }
            } catch (Exception e) { result = "Error al leer las partidas · " + e.getMessage(); }
            final List<ZaxSaves.Entry> got = read; final JSONObject p = waiting; final String said = result.isEmpty() ? notice : result;
            a.runOnUiThread(() -> {
                if (host != requested || !isAdded() || getView() == null) return;
                busy = false; if (got != null) entries = got; pending = p; message = said;
                enable(column, true); render();
            });
        });
    }
    private void refresh(String said) { perform("Leyendo partidas…", a -> said); }
    private static void enable(View v, boolean on) {
        v.setEnabled(on);
        if (v instanceof ViewGroup) { ViewGroup g = (ViewGroup) v; for (int i = 0; i < g.getChildCount(); i++) enable(g.getChildAt(i), on); }
    }

    private ZaxSaves.Entry selected() {
        for (ZaxSaves.Entry e : entries) if (e.id.equals(selection)) return e;
        return entries.isEmpty() ? null : entries.get(0);
    }
    private boolean restoring(ZaxSaves.Entry e) {
        return pending != null && "restaurar".equals(pending.optString("accion")) && e.id.equals(pending.optString("desde"));
    }
    private boolean clearing() { return pending != null && "nueva".equals(pending.optString("accion")); }

    private void render() {
        list.removeAllViews(); detail.removeAllViews(); status.setText(message);
        ZaxSaves.Entry chosen = selected();
        if (chosen != null) selection = chosen.id;
        for (ZaxSaves.Entry e : entries) list.addView(row(e, e == chosen));
        if (entries.size() == 1 && !entries.get(0).valid)
            list.addView(label("Todavía no hay partida guardada. Guarda en el juego, o trae una con Importar.", 13, theme.secondary));
        if (chosen != null) renderDetail(chosen);
        String note = "Importar deja la partida como copia; Restaurar la pone en uso al volver a abrir el juego, después de guardar la de ahora como copia.";
        if (pending != null) note = "restaurar".equals(pending.optString("accion"))
            ? "Al volver a abrir el juego se restaurará «" + nameOf(pending.optString("desde")) + "»; la partida de ahora se guardará antes como copia."
            : "Al volver a abrir el juego la partida en uso se quitará (antes se guarda como copia) y el juego empezará una nueva.";
        notes.setText(note + "\nBorrar pide mantener pulsado 2 segundos.");
    }
    private String nameOf(String id) {
        for (ZaxSaves.Entry e : entries) if (e.id.equals(id)) return e.name;
        return id;
    }

    private View row(ZaxSaves.Entry e, boolean chosen) {
        LinearLayout row = horizontal(); row.setPadding(dp(6), dp(5), dp(6), dp(5));
        row.setBackground(new ColorDrawable(chosen ? theme.panel : Color.TRANSPARENT));
        row.addView(picture(e.icon, 84, 48));
        LinearLayout text = vertical(); text.setPadding(dp(10), 0, 0, 0);
        text.addView(bold(e.name, 15));
        LinearLayout tags = horizontal();
        tags.addView(tag(e.active && clearing() ? "SE QUITA AL REABRIR" : restoring(e) ? "SE RESTAURA AL REABRIR" : e.kind, e.active));
        text.addView(tags);
        text.addView(label((e.valid ? (e.hunters == 1 ? "1 cazador" : e.hunters + " cazadores") + " · " : "sin partida · ")
                           + ZaxSaves.when(e.time) + " · " + ZaxSaves.size(e.bytes), 12, theme.secondary));
        row.addView(text, new LinearLayout.LayoutParams(0, -2, 1));
        row.setOnClickListener(v -> { selection = e.id; render(); });
        row.setContentDescription(e.name + ", " + e.kind);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.bottomMargin = dp(4); row.setLayoutParams(lp);
        return row;
    }

    private void renderDetail(ZaxSaves.Entry e) {
        LinearLayout top = horizontal(); top.setGravity(Gravity.TOP); detail.addView(top);
        LinearLayout iconBox = vertical(); top.addView(iconBox);
        iconBox.addView(picture(e.icon, 168, 94));
        iconBox.addView(button("Cambiar icono", v -> iconSheet(e)));
        LinearLayout words = vertical(); words.setPadding(dp(10), 0, 0, 0); top.addView(words, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout title = horizontal(); words.addView(title);
        title.addView(bold(e.name, 17), new LinearLayout.LayoutParams(0, -2, 1));
        title.addView(button("Renombrar", v -> editSheet(e)));
        TextView desc = label(e.description.isEmpty() ? "Sin descripción. Toca para escribir una." : e.description, 13,
                              e.description.isEmpty() ? theme.line : theme.secondary);
        desc.setPadding(dp(8), dp(6), dp(8), dp(6)); desc.setBackground(outline(theme.line, false)); desc.setMinLines(2);
        desc.setOnClickListener(v -> editSheet(e)); words.addView(desc);
        addInfo("Cazadores", e.valid ? (e.hunters == 1 ? "1 ranura con cazador" : e.hunters + " ranuras con cazador") : "ninguno");
        addInfo(e.active ? "Último guardado" : "Hecha", ZaxSaves.when(e.time));
        addInfo("Tamaño", ZaxSaves.size(e.bytes) + " · system, ranuras y datos extra");
        addInfo("Juego", "MH4U · " + ZaxSaves.region(ZaxSaves.Store.gameTitle(getActivity())));
        addInfo("Guardada en", e.active ? "la carpeta de la app (user/sdmc)" : "las copias de la app (save_backups/" + e.id + ")");
        View rule = new View(getActivity()); rule.setBackgroundColor(theme.line);
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, Math.max(1, dp(1))); rl.topMargin = dp(6); detail.addView(rule, rl);
        HorizontalScrollView strip = new HorizontalScrollView(getActivity()); strip.setHorizontalScrollBarEnabled(false);
        LinearLayout actions = horizontal(); strip.addView(actions); detail.addView(strip);
        if (e.active) {
            actions.addView(button("Copia ahora", v -> perform("Copiando la partida…", a -> {
                ZaxSaves.Entry made = ZaxSaves.copyNow(a); selection = made.id; return "Copia hecha: «" + made.name + "».";
            })));
            if (clearing()) actions.addView(button("No quitarla", v -> perform("Aplicando…", a -> { ZaxSaves.setPending(a, null, null); return "La partida en uso se queda."; })));
            else if (e.valid) actions.addView(holdButton("Borrar", () -> perform("Aplicando…", a -> {
                ZaxSaves.setPending(a, "nueva", null);
                return "Al volver a abrir el juego, la partida en uso se guardará como copia y el juego empezará una nueva.";
            })));
        } else {
            if (restoring(e)) actions.addView(button("No restaurar", v -> perform("Aplicando…", a -> { ZaxSaves.setPending(a, null, null); return "No se restaurará."; })));
            else actions.addView(button("Restaurar", v -> perform("Aplicando…", a -> {
                ZaxSaves.setPending(a, "restaurar", e.id);
                // (0.0.7 prueba 427, Zax: «reiniciar cuando se restaura la partida, un aviso para que cargue»)
                ZaxPregunta.avisarReinicio(a, ZaxLang.english() ? "Game ready to restore" : "Partida lista para restaurar",
                        ZaxLang.english() ? "«" + e.name + "» loads when the game restarts. The current one is kept first as a copy."
                                : "«" + e.name + "» se cargará al reiniciar el juego. La de ahora se guarda antes como copia.");
                return "«" + e.name + "» se pondrá en uso al volver a abrir el juego. La partida de ahora se guardará antes como copia.";
            })));
            actions.addView(button("Duplicar", v -> perform("Duplicando…", a -> {
                ZaxSaves.Entry made = ZaxSaves.duplicate(a, e.id); selection = made.id; return "Copia duplicada.";
            })));
            actions.addView(holdButton("Borrar", () -> perform("Borrando…", a -> {
                if (restoring(e)) ZaxSaves.setPending(a, null, null);
                ZaxSaves.deleteCopy(a, e.id); selection = ZaxSaves.ACTIVE; return "Copia «" + e.name + "» borrada.";
            })));
        }
        actions.addView(button("Exportar", v -> exportSheet()));
    }
    private void addInfo(String key, String value) {
        LinearLayout line = horizontal(); line.setPadding(0, dp(3), 0, 0);
        TextView k = label(key, 13, theme.line); line.addView(k, new LinearLayout.LayoutParams(dp(120), -2));
        line.addView(label(value, 13, theme.foreground), new LinearLayout.LayoutParams(0, -2, 1));
        detail.addView(line);
    }

    /** A button that acts only when held HOLD_MS (Borrar). */
    private Button holdButton(String text, Runnable action) {
        Button b = button(text, null);
        final Runnable[] armed = {null};
        b.setOnClickListener(v -> status.setText("Mantén pulsado «" + text + "» 2 segundos."));
        b.setOnTouchListener((v, ev) -> {
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    v.setPressed(true);
                    status.setText("Sigue pulsando…");
                    armed[0] = () -> { armed[0] = null; v.setPressed(false); action.run(); };
                    main.postDelayed(armed[0], HOLD_MS);
                    return true;
                case MotionEvent.ACTION_UP: case MotionEvent.ACTION_CANCEL:
                    v.setPressed(false);
                    if (armed[0] != null) {  // (let go too soon)
                        main.removeCallbacks(armed[0]); armed[0] = null;
                        if (ev.getActionMasked() == MotionEvent.ACTION_UP) v.performClick();
                    }
                    return true;
                default:
                    return true;
            }
        });
        return b;
    }

    // ---- sheets
    private void closeSheet() { if (sheet == null) return; host.removeView(sheet); sheet = null; column.setVisibility(View.VISIBLE); }
    private void sheet(String title, View body, String confirm, Runnable action) {
        closeSheet(); sheet = vertical(); sheet.setClickable(true); sheet.setPadding(dp(12), dp(6), dp(12), dp(6)); sheet.setBackgroundColor(theme.background);
        LinearLayout bar = horizontal(); sheet.addView(bar);
        bar.addView(label(title, 17, theme.foreground), new LinearLayout.LayoutParams(0, -2, 1));
        bar.addView(button("Volver", v -> closeSheet()));
        ScrollView scroll = new ScrollView(getActivity()); sheet.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1)); scroll.addView(body);
        if (action != null) sheet.addView(button(confirm, v -> { closeSheet(); action.run(); }));
        column.setVisibility(View.GONE); host.addView(sheet);
    }
    private EditText field(String value, String hint, boolean multi) {
        EditText f = new EditText(getActivity()); f.setText(value); f.setHint(hint); f.setTextColor(theme.foreground); f.setHintTextColor(theme.line);
        f.setTextSize(15); f.setBackgroundTintList(android.content.res.ColorStateList.valueOf(theme.secondary));
        f.setInputType(multi ? InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                             : InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        f.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI | android.view.inputmethod.EditorInfo.IME_FLAG_NO_FULLSCREEN);
        if (multi) { f.setMinLines(3); f.setGravity(Gravity.TOP); }
        return f;
    }
    private void editSheet(ZaxSaves.Entry e) {
        LinearLayout body = vertical();
        body.addView(label("Nombre", 13, theme.secondary)); EditText name = field(e.name, "Nombre de la partida", false); body.addView(name);
        body.addView(label("Descripción", 13, theme.secondary)); EditText desc = field(e.description, "Qué tiene esta partida, de quién es…", true); body.addView(desc);
        sheet("Nombre y descripción", body, "Guardar", () -> {
            String n = name.getText().toString(), d = desc.getText().toString().trim();
            perform("Guardando…", a -> { ZaxSaves.describe(a, e.id, n, d); return "Guardado."; });
        });
    }
    private void iconSheet(ZaxSaves.Entry e) {
        Activity a = getActivity();
        LinearLayout body = vertical();
        List<File> choices = new ArrayList<>();
        if (e.active && ZaxSaves.scene(a).isFile()) choices.add(ZaxSaves.scene(a));
        choices.addAll(Arrays.asList(ZaxGameCapture.captures(a)));
        body.addView(label(choices.isEmpty() ? "No hay capturas. Haz una con Menú › Capturas › Captura de pantalla."
                                             : "Toca una imagen: la escena de ahora o una de tus capturas.", 13, theme.secondary));
        LinearLayout line = null;
        int shown = 0;
        for (File f : choices) {
            if (shown == 24) break;
            if (shown % 4 == 0) { line = horizontal(); body.addView(line); }
            ImageView image = picture(f, 120, 68);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(120), dp(68)); lp.setMargins(dp(3), dp(3), dp(3), dp(3));
            image.setLayoutParams(lp);
            image.setContentDescription(f.equals(ZaxSaves.scene(a)) ? "La escena de ahora" : f.getName());
            image.setOnClickListener(v -> { closeSheet(); perform("Guardando el icono…", x -> { ZaxSaves.setIcon(x, e.id, f); return "Icono cambiado."; }); });
            line.addView(image); shown++;
        }
        body.addView(button("Quitar el icono propio", v -> { closeSheet(); perform("Aplicando…", x -> { ZaxSaves.setIcon(x, e.id, null); return "Sin icono propio."; }); }));
        sheet("Icono de «" + e.name + "»", body, null, null);
    }
    private void exportSheet() {
        ZaxSaves.Entry e = selected();
        if (e == null || !e.valid) { status.setText("Esta partida no tiene datos que exportar."); return; }
        LinearLayout body = vertical();
        body.addView(label("«" + e.name + "» como carpeta (la que leen Azahar, Citra y otros dispositivos), como ZIP o las dos. Después eliges dónde con el navegador.", 14, theme.secondary));
        LinearLayout choices = horizontal(); body.addView(choices);
        choices.addView(button("Carpeta", v -> { closeSheet(); exportTo(e, true, false); }));
        choices.addView(button("ZIP", v -> { closeSheet(); exportTo(e, false, true); }));
        choices.addView(button("Las dos", v -> { closeSheet(); exportTo(e, true, true); }));
        sheet("Exportar", body, null, null);
    }
    private void exportTo(ZaxSaves.Entry e, boolean folder, boolean zip) {
        pick("destino", choice -> perform("Exportando…", a -> {
            String name = ZaxSaves.export(a, e, choice, folder, zip);
            return "Exportada como «" + name + "»" + (folder && zip ? " (carpeta y ZIP)." : zip ? ".zip." : ".");
        }));
    }
    /** (148, Zax: «integra DLC y eventos de región USA y EUR al port») the player's own event quests and DLC. */
    private void extraSheet() {
        LinearLayout body = vertical();
        body.addView(label("Trae las misiones de evento y el DLC que ya tienes, de EE. UU. y de Europa: de un emulador (su carpeta de usuario o su sdmc), de una copia de los datos extra de tu consola (Checkpoint o JKSM), de cualquier carpeta con los archivos quest1 a quest5, de un ZIP o del .cia descifrado del DLC. La app no incluye ni descarga ninguno.", 14, theme.secondary));
        body.addView(label("Se importan una sola vez: desde entonces todas tus partidas los reciben solas, también una nueva en blanco (después de su primer guardado). Cada región va a su sitio y tu juego usa la suya; antes de ponerlos se guarda una copia «Antes del contenido extra».", 13, theme.secondary));
        String waiting = ZaxSaves.extraPending(getActivity());
        if (waiting != null) body.addView(label(waiting, 13, theme.foreground));
        body.addView(button("Elegir carpeta, ZIP o .cia", v -> { closeSheet(); pick("contenido", this::importExtra); }));
        sheet("DLC y misiones de evento", body, null, null);
    }
    private void importExtra(Intent choice) {
        perform("Buscando misiones de evento y DLC…", a -> {
            ZaxSaves.Extra found = ZaxSaves.importExtra(a, choice);
            String more = found.problems.isEmpty() ? "" : " Aviso: " + found.problems.get(0);
            return found.text() + " Se pone en tu partida al volver a abrir el juego." + more;
        });
    }
    private void importChoice(Intent choice) {
        perform("Importando…", a -> {
            ZaxSaves.Entry made = ZaxSaves.importChoice(a, choice);
            selection = made.id;
            return "Importada como copia «" + made.name + "». Con Restaurar la pones en uso al volver a abrir el juego.";
        });
    }

    // ---- the port's own browser
    private interface Chosen { void got(Intent choice); }
    private void pick(String mode, Chosen then) {
        if (picker != null || busy) return;
        picker = new ZaxInGamePicker(getActivity(), mode, choice -> { closePicker(); if (choice != null) then.got(choice); });
        column.setVisibility(View.GONE); host.addView(picker);
    }
    private void closePicker() {
        if (picker == null) return;
        picker.release(); host.removeView(picker); picker = null; column.setVisibility(View.VISIBLE);
    }
}
