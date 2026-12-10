// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.app.*;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;

/**
 * Texturas › Paquetes › Paquetes de texturas (0.4.35): texture packs read where they are, nothing copied. The folders
 * are marked with the port's own browser (ZaxInGamePicker, "marcar-texturas"); each pack has its switch, its priority
 * (the list's order: the first that has a texture wins) and the parts of it in use (its folders, two levels, each with
 * a box), with a preview. The copies optimized by older versions stay in the list, and any pack can still be copied
 * optimized for phones short of memory (ZaxPackStore.add). Every change reaches the engine at once (ZaxLivePacks).
 */
public final class ZaxTexturePacksPanel extends Fragment {
    private static final String TAG = "zax-texturas";
    private ZaxMenuTheme theme;
    private ViewGroup surface;
    private View.OnLayoutChangeListener resize;
    private FrameLayout host;
    private LinearLayout column, list, detail, sheet;
    private TextView status, notes;
    private Button exit;
    private ZaxInGamePicker picker;
    private boolean busy, compact;
    private String selection = "", message = "", applied = "", appliedStatus = "", focus = "";
    private JSONArray rows = new JSONArray();
    private final Map<String, ZaxTextureFolders.Node> trees = new HashMap<>();
    private final Map<String, File> samples = new HashMap<>();
    private final Set<String> tried = new HashSet<>();  // (packs whose folders were read once: no second try in a loop)

    public ZaxTexturePacksPanel() {}

    static void open(ZaxJuego a) {
        if (a.isFinishing() || a.isDestroyed() || a.getFragmentManager().isStateSaved() || a.getFragmentManager().findFragmentByTag(TAG) != null) return;
        a.getFragmentManager().beginTransaction().add(android.R.id.content, new ZaxTexturePacksPanel(), TAG).commitNow();
    }
    static boolean back(Activity activity) {
        Fragment fragment = activity.getFragmentManager().findFragmentByTag(TAG);
        if (!(fragment instanceof ZaxTexturePacksPanel)) return false;
        ZaxTexturePacksPanel panel = (ZaxTexturePacksPanel) fragment;
        if (panel.picker != null) panel.picker.back();
        else if (panel.sheet != null) panel.closeSheet();
        else panel.dismiss();
        return true;
    }
    private void dismiss() {
        Activity a = getActivity();
        if (isAdded()) getFragmentManager().beginTransaction().remove(this).commitAllowingStateLoss();
        if (a instanceof ZaxJuego && !a.isFinishing()) ((ZaxJuego) a).abrirAjustes();
    }

    // ---- views
    private int dp(float v) { return Math.round(getResources().getDisplayMetrics().density * v); }
    private LinearLayout vertical() { LinearLayout l = new LinearLayout(getActivity()); l.setOrientation(LinearLayout.VERTICAL); return l; }
    private LinearLayout horizontal() { LinearLayout l = new LinearLayout(getActivity()); l.setGravity(Gravity.CENTER_VERTICAL); return l; }
    private TextView label(String text, int sp, int color) { TextView v = new TextView(getActivity()); v.setText(text); v.setTextSize(sp); v.setTextColor(color); return v; }
    private TextView bold(String text, int sp, int color) { TextView v = label(text, sp, color); v.setTypeface(Typeface.DEFAULT_BOLD); return v; }
    private Button button(String text, View.OnClickListener click) {
        Button b = new Button(getActivity(), null, android.R.attr.borderlessButtonStyle);
        b.setText(text); b.setAllCaps(false); b.setTextColor(theme.foreground); b.setTextSize(14);
        b.setMinWidth(0); b.setMinimumWidth(0); b.setPadding(dp(8), 0, dp(8), 0); b.setOnClickListener(click);
        return b;
    }
    private Drawable outline(int color) {
        GradientDrawable d = new GradientDrawable(); d.setCornerRadius(dp(4)); d.setStroke(Math.max(1, dp(1)), color); return d;
    }
    private Switch themedSwitch() {
        Switch toggle = new Switch(getActivity());
        int[][] states = {{android.R.attr.state_checked}, {}};
        toggle.setThumbTintList(new ColorStateList(states, new int[] {theme.foreground, theme.secondary}));
        toggle.setTrackTintList(new ColorStateList(states, new int[] {theme.secondary, theme.line}));
        return toggle;
    }
    private ImageView picture(File file, int w, int h) {
        ImageView image = new ImageView(getActivity());
        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        image.setBackground(outline(theme.line));
        image.setLayoutParams(new LinearLayout.LayoutParams(dp(w), dp(h)));
        Bitmap bmp = ZaxSavePanel.thumbnail(file, dp(w));
        if (bmp != null) image.setImageBitmap(bmp);
        return image;
    }

    @Override public View onCreateView(LayoutInflater inflater, ViewGroup container, Bundle state) {
        if (state != null) { selection = state.getString("sel", ""); compact = state.getBoolean("compact"); }
        theme = ZaxMenuTheme.from(getActivity());
        column = vertical(); column.setPadding(dp(12), dp(5), dp(12), dp(6)); column.setBackground(new ZaxPageFade());ZaxVeil.watch(column);  // (137)
        LinearLayout bar = horizontal(); column.addView(bar);
        bar.addView(label("Texturas", 22, theme.foreground), new LinearLayout.LayoutParams(0, -2, 1));
        bar.addView(button("+ Añadir carpetas", v -> pick()));
        exit = button("×  Volver", v -> dismiss()); bar.addView(exit);
        LinearLayout body = new LinearLayout(getActivity());
        column.addView(body, new LinearLayout.LayoutParams(-1, 0, 1));
        ScrollView left = new ScrollView(getActivity()); list = vertical(); left.addView(list);
        ScrollView right = new ScrollView(getActivity()); detail = vertical(); detail.setPadding(dp(10), 0, 0, 0); right.addView(detail);
        body.addView(left); body.addView(right);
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
    private void sizePanel(int w, int h, LinearLayout body) {
        if (w <= 0 || h <= 0 || host == null) return;
        int width = Math.min(w, Math.min(dp(920), Math.max(dp(320), (int) (w * .78f))));
        int height = Math.min(h, Math.max(dp(220), (int) (h * .94f)));
        host.setLayoutParams(new FrameLayout.LayoutParams(width, height, Gravity.CENTER));
        boolean wide = width >= dp(600);
        body.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        for (int i = 0; i < body.getChildCount(); i++)
            body.getChildAt(i).setLayoutParams(wide ? new LinearLayout.LayoutParams(0, -1, i == 0 ? 1 : 1.15f) : new LinearLayout.LayoutParams(-1, 0, 1));
    }
    @Override public void onStart() { super.onStart(); if (!busy && picker == null) perform("Leyendo paquetes…", a -> ""); }
    @Override public void onSaveInstanceState(Bundle out) { super.onSaveInstanceState(out); out.putString("sel", selection); out.putBoolean("compact", compact); }
    @Override public void onDestroyView() {
        if (surface != null && resize != null) surface.removeOnLayoutChangeListener(resize);
        surface = null; resize = null; closePicker(); closeSheet(); host = null; busy = false; super.onDestroyView();
    }

    // ---- work off the UI thread
    private interface Task { String run(Activity a) throws Exception; }
    private static String mark(File dir, String name) {
        try { File f = new File(dir, name); return f.isFile() ? new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8).trim() : ""; }
        catch (IOException e) { return ""; }
    }
    private void perform(String running, Task task) {
        if (busy || getActivity() == null) return;
        busy = true; status.setText(running); enable(column, false); exit.setEnabled(true);
        Activity a = getActivity();
        FrameLayout requested = host;
        String wanted = selection;
        ZaxHudMods.io.execute(() -> {
            String result;
            try { result = task.run(a); } catch (Exception | UnsatisfiedLinkError e) { result = "Error · " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()); }
            JSONArray read = null;
            String ids = "", state = "";
            Map<String, ZaxTextureFolders.Node> scanned = new HashMap<>();
            Map<String, File> found = new HashMap<>();
            try {
                read = ZaxPackStore.read(a);
                File root = ZaxPackStore.root(a);
                ids = mark(root, "textura-inicio.txt"); state = mark(root, "textura.estado");
                for (int i = 0; i < read.length(); i++) {
                    JSONObject r = read.getJSONObject(i);
                    if (!ZaxPackStore.texture(r)) continue;
                    String id = r.getString("id");
                    File folder = ZaxPackStore.content(a, r);
                    if (!samples.containsKey(id)) found.put(id, firstPng(folder, 0));
                    if (id.equals(wanted) || (wanted.isEmpty() && scanned.isEmpty())) {
                        synchronized (tried) { tried.add(id); }
                        if (!trees.containsKey(id) && folder.isDirectory()) scanned.put(id, ZaxTextureFolders.scan(folder));
                    }
                }
            } catch (Exception e) { result = "Error al leer los paquetes · " + e.getMessage(); }
            final JSONArray got = read; final String said = result, i2 = ids, s2 = state;
            a.runOnUiThread(() -> {
                if (host != requested || !isAdded() || getView() == null) return;
                busy = false; if (got != null) rows = got; applied = i2; appliedStatus = s2; message = said;
                trees.putAll(scanned); samples.putAll(found);
                enable(column, true); render();
            });
        });
    }
    static File firstPng(File dir, int depth) {
        File[] kids = dir.listFiles();
        if (kids == null || depth > 6) return null;
        Arrays.sort(kids);
        for (File k : kids) if (k.isFile() && ZaxTextureFolders.png(k.getName())) return k;
        for (File k : kids) if (k.isDirectory()) { File f = firstPng(k, depth + 1); if (f != null) return f; }
        return null;
    }
    private static void enable(View v, boolean on) {
        v.setEnabled(on);
        if (v instanceof ViewGroup) { ViewGroup g = (ViewGroup) v; for (int i = 0; i < g.getChildCount(); i++) enable(g.getChildAt(i), on); }
    }

    private List<JSONObject> packs() {
        List<JSONObject> out = new ArrayList<>();
        for (int i = 0; i < rows.length(); i++) { JSONObject r = rows.optJSONObject(i); if (r != null && ZaxPackStore.texture(r)) out.add(r); }
        return out;
    }
    private JSONObject selected() {
        for (JSONObject r : packs()) if (selection.equals(r.optString("id"))) return r;
        List<JSONObject> all = packs();
        return all.isEmpty() ? null : all.get(0);
    }
    private String state(JSONObject r) {
        boolean on = r.optBoolean("enabled"), taken = Arrays.asList(applied.split("\n")).contains(r.optString("id"));
        if (on != taken) return "pendiente de aplicar";
        if (!on) return "apagado";
        return appliedStatus.isEmpty() || appliedStatus.equals("ok") ? "activo" : "error · " + appliedStatus;
    }

    private void render() {
        list.removeAllViews(); detail.removeAllViews(); status.setText(message);
        JSONObject chosen = selected();
        if (chosen != null && !chosen.optString("id").equals(selection)) { selection = chosen.optString("id"); focus = ""; }
        int priority = 0;
        for (JSONObject r : packs()) {
            if (r.optBoolean("enabled")) priority++;
            list.addView(row(r, r == chosen, r.optBoolean("enabled") ? priority : 0));
        }
        if (packs().isEmpty()) list.addView(label("Sin paquetes. Con «+ Añadir carpetas» marcas en tu navegador las carpetas de texturas (las de Azahar y Citra: tex1_*.png con o sin pack.json).", 14, theme.secondary));
        else list.addView(label("Arriba gana: si dos paquetes cambian la misma textura, manda el de más arriba.", 12, theme.line));
        if (chosen != null) renderDetail(chosen);
        notes.setText("Sin copiar nada: el motor lee las texturas desde tu carpeta. Quitar de la lista no borra tus archivos.\n"
                      + "Necesita el acceso a todo el almacenamiento (se da en el gestor de inicio); una carpeta autorizada suelta solo se puede copiar optimizada.");
        boolean read; synchronized (tried) { read = tried.contains(selection); }
        if (!trees.containsKey(selection) && chosen != null && !busy && !read) perform("Leyendo carpetas…", a -> message);
    }

    private View row(JSONObject r, boolean chosen, int priority) {
        String id = r.optString("id");
        boolean folderPack = ZaxPackStore.FOLDER.equals(r.optString("type")), on = r.optBoolean("enabled");
        LinearLayout row = horizontal(); row.setPadding(dp(6), dp(5), dp(6), dp(5));
        row.setBackground(new ColorDrawable(chosen ? theme.panel : Color.TRANSPARENT));
        row.addView(picture(samples.get(id), 56, 56));
        LinearLayout text = vertical(); text.setPadding(dp(10), 0, dp(6), 0);
        text.addView(bold(r.optString("name"), 15, on ? theme.foreground : theme.secondary));
        text.addView(label(folderPack ? shortPath(r.optString("path")) : "copia optimizada en la app", 11, theme.line));
        String count = r.has("count") ? r.optInt("count") + " texturas" : "";
        String used = folderPack && r.has("parts") ? " · " + r.optJSONArray("parts").length() + " partes marcadas" : "";
        text.addView(label(count + used + (count.isEmpty() ? "" : " · ") + (on ? "prioridad " + priority + " · " : "") + state(r), 12, theme.secondary));
        row.addView(text, new LinearLayout.LayoutParams(0, -2, 1));
        Switch toggle = themedSwitch(); toggle.setChecked(on); toggle.setContentDescription("Usar " + r.optString("name"));
        toggle.setOnCheckedChangeListener((v, enabled) -> mutate(id, enabled ? "on" : "off", null));
        row.addView(toggle);
        row.setOnClickListener(v -> { if (!id.equals(selection)) { selection = id; focus = ""; } render(); });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.bottomMargin = dp(4); row.setLayoutParams(lp);
        return row;
    }
    private static String shortPath(String path) {
        return path.replaceFirst("^/storage/emulated/0", "").replaceFirst("^/sdcard", "");
    }

    private void renderDetail(JSONObject r) {
        String id = r.optString("id");
        boolean folderPack = ZaxPackStore.FOLDER.equals(r.optString("type"));
        detail.addView(bold(r.optString("name") + " · qué se usa", 17, theme.foreground));
        ZaxTextureFolders.Node tree = trees.get(id);
        List<String> parts = ZaxPackStore.parts(r);
        if (!folderPack) {
            detail.addView(label("Copia optimizada que guardó una versión anterior: se usa entera. Para marcar partes, añade la carpeta original.", 13, theme.secondary));
        } else if (tree == null) {
            detail.addView(label("Leyendo sus carpetas…", 13, theme.secondary));
        } else {
            detail.addView(label("Marca las carpetas del paquete que quieres. Se aplica al momento.", 13, theme.secondary));
            if (tree.direct > 0) detail.addView(node(r, tree, null, parts, 0, "Texturas sueltas en la carpeta", tree.direct));
            for (ZaxTextureFolders.Node c : tree.children) {
                detail.addView(node(r, tree, c, parts, 0, c.name, c.count));
                for (ZaxTextureFolders.Node g : c.children) detail.addView(node(r, tree, g, parts, 1, g.name, g.count));
            }
            if (tree.children.isEmpty() && tree.direct == 0) detail.addView(label("No hay texturas PNG en esta carpeta.", 13, theme.secondary));
        }
        // the preview: the first textures of the folder last touched (or of the pack)
        File base = new File(folderPack ? r.optString("path") : "");
        try { if (!folderPack) base = ZaxPackStore.content(getActivity(), r); } catch (Exception ignored) {}
        File shown = focus.isEmpty() ? base : new File(base, focus);
        detail.addView(label("Vista previa de «" + (focus.isEmpty() ? r.optString("name") : focus) + "»", 12, theme.line));
        HorizontalScrollView strip = new HorizontalScrollView(getActivity()); strip.setHorizontalScrollBarEnabled(false);
        LinearLayout pics = horizontal(); strip.addView(pics); detail.addView(strip);
        List<File> some = new ArrayList<>();
        collect(shown, some, 6, 0);
        for (File f : some) {
            ImageView image = picture(f, 72, 72);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(72), dp(72)); lp.setMargins(0, dp(3), dp(6), dp(3)); image.setLayoutParams(lp);
            image.setContentDescription(f.getName());
            pics.addView(image);
        }
        LinearLayout actions = horizontal(); HorizontalScrollView bar = new HorizontalScrollView(getActivity()); bar.setHorizontalScrollBarEnabled(false);
        bar.addView(actions); detail.addView(bar);
        actions.addView(button("Subir", v -> mutate(id, "up", null)));
        actions.addView(button("Bajar", v -> mutate(id, "down", null)));
        actions.addView(button("Quitar de la lista", v -> confirm("Quitar " + r.optString("name"),
            folderPack ? "Sale de la lista. Tus archivos se quedan donde están." : "Sale de la lista y se borra la copia optimizada que guardó la app.",
            "Quitar", () -> mutate(id, "remove", null))));
        if (folderPack) actions.addView(button("Copia optimizada", v -> optimizeSheet(r)));
    }
    private static void collect(File dir, List<File> out, int max, int depth) {
        File[] kids = dir.listFiles();
        if (kids == null || depth > 4) return;
        Arrays.sort(kids);
        for (File k : kids) { if (out.size() >= max) return; if (k.isFile() && ZaxTextureFolders.png(k.getName())) out.add(k); }
        for (File k : kids) { if (out.size() >= max) return; if (k.isDirectory()) collect(k, out, max, depth + 1); }
    }

    /** One folder of the pack with its box (`n` null: the textures right in the pack's folder). */
    private View node(JSONObject r, ZaxTextureFolders.Node tree, ZaxTextureFolders.Node n, List<String> parts, int level, String name, int count) {
        String path = n == null ? "." : n.path;
        boolean whole = n == null ? parts == null || parts.contains(".") : ZaxTextureFolders.whole(parts, n.path);
        boolean some = n != null && !whole && ZaxTextureFolders.some(parts, n.path);
        LinearLayout line = horizontal(); line.setPadding(dp(4 + level * 24), dp(1), dp(4), dp(1));
        CheckBox box = new CheckBox(getActivity()); box.setButtonTintList(ColorStateList.valueOf(theme.foreground));
        box.setChecked(whole || some); box.setAlpha(some ? .55f : 1f);
        box.setContentDescription((whole ? "Usada: " : some ? "En parte: " : "Sin usar: ") + name);
        line.addView(box);
        TextView label = label(name + (some ? " (en parte)" : ""), 14, whole || some ? theme.foreground : theme.line);
        line.addView(label, new LinearLayout.LayoutParams(0, -2, 1));
        line.addView(label(count + " PNG", 12, theme.secondary));
        box.setOnClickListener(v -> {
            ZaxTextureFolders.Node target = n == null ? dotNode(tree) : n;
            try {
                List<String> next = n == null ? dotToggle(tree, parts, !whole) : ZaxTextureFolders.toggle(tree, parts, target, !whole);
                mutate(r.optString("id"), "parts", next);
            } catch (IllegalArgumentException refused) { status.setText(refused.getMessage()); render(); }
        });
        line.setOnClickListener(v -> { focus = n == null ? "" : n.path; render(); });
        return line;
    }
    private ZaxTextureFolders.Node dotNode(ZaxTextureFolders.Node tree) { return tree; }
    /** The textures right in the pack's folder: "." in or out. */
    private static List<String> dotToggle(ZaxTextureFolders.Node tree, List<String> parts, boolean on) {
        List<String> next;
        if (parts == null) {
            if (on) return null;
            next = new ArrayList<>();
            for (ZaxTextureFolders.Node c : tree.children) next.add(c.path);
        } else {
            next = new ArrayList<>(parts);
            next.remove(".");
            if (on) next.add(".");
        }
        if (next.isEmpty()) throw new IllegalArgumentException("Para no usar nada, apaga el paquete.");
        // (all of the pack again: null)
        boolean all = !next.isEmpty() && (tree.direct == 0 || next.contains("."));
        for (ZaxTextureFolders.Node c : tree.children) all &= next.contains(c.path);
        return all ? null : next;
    }

    // ---- changes, each sent to the engine at once
    private void mutate(String id, String op, List<String> parts) {
        selection = id;
        perform(op.equals("on") ? "Cargando texturas…" : "Aplicando…", a -> {
            JSONArray old = ZaxPackStore.read(a), next = new JSONArray(old.toString());
            int i = 0;
            while (i < next.length() && !id.equals(next.getJSONObject(i).getString("id"))) i++;
            if (i == next.length()) throw new IOException("El paquete ya no está en la lista.");
            JSONObject r = next.getJSONObject(i);
            switch (op) {
                case "on": r.put("enabled", true); break;
                case "off": r.put("enabled", false); break;
                case "parts": if (parts == null) r.remove("parts"); else r.put("parts", new JSONArray(parts)); r.put("enabled", true); break;
                case "remove": next.remove(i); break;
                case "up": case "down": {
                    int other = i + (op.equals("up") ? -1 : 1);
                    while (other >= 0 && other < next.length() && !ZaxPackStore.texture(next.getJSONObject(other))) other += op.equals("up") ? -1 : 1;
                    if (other < 0 || other >= next.length()) return "Ya está en ese extremo de la lista.";
                    JSONObject swap = next.getJSONObject(other); next.put(other, r); next.put(i, swap);
                    break;
                }
                default: throw new IOException("Acción desconocida.");
            }
            ZaxLivePacks.update(a, old, next, true);
            if (op.equals("remove")) {
                if ("textura".equals(r.optString("type"))) ZaxPackStore.markForRemoval(a, id);
                trees.remove(id); synchronized (tried) { tried.remove(id); } selection = "";
                return "Quitado de la lista.";
            }
            return op.equals("off") ? "Paquete apagado." : op.equals("parts") ? "Partes aplicadas." : op.equals("on") ? "Texturas aplicadas en esta sesión." : "Prioridad cambiada.";
        });
    }

    private void addMarked(List<String> marked) {
        perform("Añadiendo paquetes…", a -> {
            JSONArray old = ZaxPackStore.read(a);
            String said = ZaxPackStore.addFolders(a, marked);
            JSONArray next = ZaxPackStore.read(a);
            try { ZaxLivePacks.update(a, old, next, true); }
            catch (Exception e) { ZaxPackStore.write(a, next); throw e; }
            for (int i = next.length() - 1; i >= 0; i--) {
                JSONObject r = next.getJSONObject(i);
                if (ZaxPackStore.texture(r)) { selection = r.getString("id"); break; }
            }
            return said;
        });
    }

    private void optimizeSheet(JSONObject r) {
        LinearLayout body = vertical();
        body.addView(label("Hace una copia comprimida del paquete dentro de la app, para teléfonos con poca memoria. Ocupa espacio y tarda; "
                           + "la carpeta original no cambia. La copia aparece como otro paquete de la lista.", 14, theme.secondary));
        Button level = button(compact ? "Compresión · Máxima" : "Compresión · Normal", null);
        level.setOnClickListener(v -> { compact = !compact; ((Button) v).setText(compact ? "Compresión · Máxima" : "Compresión · Normal"); });
        body.addView(level);
        sheetView("Copia optimizada de " + r.optString("name"), body, "Hacer la copia", () -> {
            boolean mode = compact;
            perform("Optimizando copia…", a -> {
                File folder = new File(r.getString("path"));
                Intent choice = new Intent().putExtra("uri", Uri.fromFile(folder).toString()).putExtra("directory", true)
                    .putExtra("name", r.optString("name") + " (optimizada)").putExtra("localPath", folder.getPath()).putExtra("tree", "");
                JSONObject added = ZaxPackStore.add(a, choice, true, mode);
                selection = added.getString("id");
                return "Copia preparada. Enciéndela y apaga la original si quieres usarla en su lugar.";
            });
        });
    }

    // ---- sheets, the browser
    private void closeSheet() { if (sheet == null) return; host.removeView(sheet); sheet = null; column.setVisibility(View.VISIBLE); }
    private void sheetView(String title, View body, String confirm, Runnable action) {
        closeSheet(); sheet = vertical(); sheet.setClickable(true); sheet.setPadding(dp(12), dp(6), dp(12), dp(6)); sheet.setBackground(new ZaxPageFade());ZaxVeil.watch(sheet);  // (137)
        LinearLayout bar = horizontal(); sheet.addView(bar);
        bar.addView(label(title, 17, theme.foreground), new LinearLayout.LayoutParams(0, -2, 1));
        bar.addView(button("Volver", v -> closeSheet()));
        ScrollView scroll = new ScrollView(getActivity()); sheet.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1)); scroll.addView(body);
        if (action != null) sheet.addView(button(confirm, v -> { closeSheet(); action.run(); }));
        column.setVisibility(View.GONE); host.addView(sheet);
    }
    private void confirm(String title, String text, String confirm, Runnable action) {
        sheetView(title, label(text, 14, theme.secondary), confirm, action);
    }
    private void pick() {
        if (picker != null || busy) return;
        picker = new ZaxInGamePicker(getActivity(), "marcar-texturas", choice -> {
            closePicker();
            ArrayList<String> marked = choice == null ? null : choice.getStringArrayListExtra("marked");
            if (marked != null && !marked.isEmpty()) addMarked(marked);
        });
        column.setVisibility(View.GONE); host.addView(picker);
    }
    private void closePicker() {
        if (picker == null) return;
        picker.release(); host.removeView(picker); picker = null; column.setVisibility(View.VISIBLE);
    }
}
