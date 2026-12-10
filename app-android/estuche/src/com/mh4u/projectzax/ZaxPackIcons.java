// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapRegionDecoder;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.View;
import android.view.ViewGroup;

import java.io.File;
import java.lang.ref.WeakReference;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * (0.2.0-beta, Zax: «para los iconos utiliza los que te di mediante texturas del xx y mh4u»; «considera a todos los
 * monstruos») The pictures of two touch buttons: «Señal» (the Signal's rings) and «Cámara de objetivo» (the icon of the
 * monster the target camera has chosen, every monster of the game: ZaxMonsterIcons, GameState::target_kind; the «?»
 * while none is found). Drawn on the button's own disc. Nothing to switch on; without them, the app's own pictures.
 * (Zax, 0.2.0-beta 120: «restaura este botón, que no choque con los nuevos») «Fijar monstruo» has its own pictures again
 * (mira_libre, mira_fijada): the game's yellow corners are no longer read.
 *
 * (Zax: «dentro del port que esté incluido… es el mismo juego… del propio juego») They are the game's own: the engine
 * reads its two sheets from the player's game files as soon as the game runs (ZaxMod.gameTexture, as ZaxGameArt and
 * ZaxGameSheets read theirs; the player's texture pack's larger ones when the engine has it): the monsters' icons,
 * cmn_micon_BM_MQ_NOMIP of core_common.arc, and the quest's pieces, qst00_ID of core_quest.arc (found in the game's files:
 * the same pictures as the pack's tex1_512x512_04D4A9C00FD86A2C_4 and tex1_512x512_2E16B3E45429FBC8_13). Nothing of the
 * game is in the APK. A pack's copy of the two on the phone (PONER-ICONOS-MH4U.bat, a pack in Download...) comes first,
 * four times larger. A pack's pack.json with flip_png_files false has its pictures upside down: read turned over, as
 * the engine reads them.
 */
final class ZaxPackIcons {
    private ZaxPackIcons() {}

    /** The game's monster sheet in a pack (five names of the game's for one picture: any of them). */
    static final String[] SHEETS = {
        "tex1_512x512_04D4A9C00FD86A2C_4.png", "tex1_512x512_371A14F2CA6B8019_4.png", "tex1_512x512_809E5395B581D10C_4.png",
        "tex1_512x512_C3E26A94B2963301_4.png", "tex1_512x512_E88E7C1E98BD81B3_4.png"};
    /** The game's sheet of the quest's small pictures (the Signal's rings, the «?» monster). */
    static final String UI = "tex1_512x512_2E16B3E45429FBC8_13.png";
    /** The same two in the game's own files (%L: the folder of the game's language; platform/weapon_names.h). */
    static final String GAME_COMMON = "%L/data/core_common.arc", GAME_SHEET = "%L\\lyt\\common\\texture\\cmn_micon_BM_MQ_NOMIP",
                        GAME_QUEST = "%L/data/core_quest.arc", GAME_PIECES = "%L\\lyt\\quest\\texture\\qst00_ID";
    /** A player's corrections of the monsters' icons (ZaxMonsterIcons.fixes). */
    static final String FIXES = "iconos-monstruos.txt";
    // (the pieces in the game's 512-pixel sheet: left, top, right, bottom)
    private static final float[] SIGNAL_AT = {94.5f, 258.25f, 129.75f, 293.25f},
                                 NONE_AT = {4.25f, 342.25f, 42.75f, 373.75f};
    private static final String[] FOLDERS = {"mh4u", "MH4U", "Texturas MH4U", "texturas mh4u", "Texturas", "textures"};
    private static final int MAX_DEPTH = 6, MAX_ENTRIES = 40000;
    /** The game's sheet is kept at most this wide (a pack's 2048: 1024, icons of 72 pixels, more than the buttons use). */
    private static final int MOST_SHEET = 1024;

    private static volatile File sheetFile, uiFile;  // (a pack's copy on the phone)
    private static volatile boolean sheetUpright = true, uiUpright = true;
    private static volatile Bitmap gameSheet;  // (the game's own, from its files)
    private static volatile boolean gamePieces, gameMissing;
    private static volatile Bitmap signal, none, last;
    private static volatile int[] fixes;
    private static volatile boolean looked, looking, fixesRead;
    private static volatile long lookedAt, gameAt;
    private static volatile WeakReference<View> watcher;
    private static final android.util.LruCache<Integer, Bitmap> icons = new android.util.LruCache<>(24);
    private static final Set<Integer> asked = Collections.synchronizedSet(new HashSet<>()),
                                      missing = Collections.synchronizedSet(new HashSet<>());
    private static final java.util.concurrent.ExecutorService worker =
            java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "ZaxPackIcons");
                t.setDaemon(true);
                return t;
            });
    private static BitmapRegionDecoder sheet;  // (the worker's own)
    private static final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private static final Paint sight = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final RectF to = new RectF();
    private static final Path round = new Path();

    /** The view to draw again when a picture is ready (the touch controls). */
    static void watch(View v) { watcher = v == null ? null : new WeakReference<>(v); }

    /** Whether some of the pictures are here (the first call starts looking: true from a later frame on). The game's
     *  own are asked of the engine every little while until it has read them (it reads them once the game runs). */
    static boolean ready(Context c) {
        boolean some = sheetFile != null || gameSheet != null || signal != null || none != null;
        if (c == null || looking) return some;
        long now = android.os.SystemClock.uptimeMillis();
        boolean packs = !looked;  // (a pack's copy on the phone: looked for once)
        boolean game = looked && !gameMissing && ((sheetFile == null && gameSheet == null) || (uiFile == null && !gamePieces))
                && now - gameAt > 700;
        if (packs || game) {
            looking = true;
            if (game) gameAt = now;
            Context app = c.getApplicationContext();
            worker.execute(() -> {
                try {
                    if (packs) look(app);
                    else fromGame(app);
                } catch (Throwable t) {
                    android.util.Log.w("ZaxIconos", "Sin los iconos del juego", t);
                } finally {
                    looking = false;
                    if (packs) { looked = true; lookedAt = android.os.SystemClock.uptimeMillis(); }
                }
            });
        }
        return some;
    }

    /** The Signal's rings: null while they are not here. */
    static Bitmap signal() { return signal; }

    /** The picture of the target camera's monster (`kind`: the game's number, -1 none): its icon in the game's sheet,
     *  the «?» while none is chosen. Null: not here yet. While a new icon is read the last one stays. */
    static Bitmap target(int kind) {
        if (kind < 0) return none != null ? none : icon(ZaxMonsterIcons.NONE);
        int cell = ZaxMonsterIcons.cellOf(kind, fixes);
        if (cell < 0 || missing.contains(cell)) cell = ZaxMonsterIcons.UNKNOWN;
        return icon(cell);
    }

    private static Bitmap icon(int cell) {
        if (missing.contains(cell)) return null;
        Bitmap b = icons.get(cell);
        if (b != null) return last = b;
        if (sheetFile != null) {  // (a pack's file: read on the worker)
            if (asked.add(cell)) worker.execute(() -> read(cell));
            return last;
        }
        Bitmap g = gameSheet;  // (the game's own, here already: cut now)
        if (g == null) return null;
        b = cut(g, cell);
        if (b == null) { missing.add(cell); return null; }
        icons.put(cell, b);
        return last = b;
    }

    // ---- the pack's copy on the phone (the worker)

    private static void look(Context c) {
        java.util.List<File> roots = new java.util.ArrayList<>();
        try {  // (the texture packs marked for the engine: a folder a line, its parts after tabs)
            File list = new File(ZaxPackStore.root(c), "texturas.txt");
            if (list.isFile())
                for (String line : new String(Files.readAllBytes(list.toPath()), StandardCharsets.UTF_8).split("\n")) {
                    String folder = line.split("\t", 2)[0].trim();
                    if (!folder.isEmpty()) roots.add(new File(folder));
                }
        } catch (Throwable unreadable) {
            android.util.Log.w("ZaxIconos", "Sin la lista de paquetes de texturas", unreadable);
        }
        try {  // (the engine's packs of the game folder: textures/)
            File folder = new File(ZaxCarpetas.motor(c), "game_folder.txt");
            if (folder.isFile()) {
                String game = new String(Files.readAllBytes(folder.toPath()), StandardCharsets.UTF_8).split("\n", 2)[0].trim();
                if (!game.isEmpty()) roots.add(new File(game, "textures"));
            }
        } catch (Throwable unreadable) {
            android.util.Log.w("ZaxIconos", "Sin la carpeta del juego", unreadable);
        }
        File external = c.getExternalFilesDir(null);
        if (external != null) roots.add(new File(external, "mh4u"));
        File shared = android.os.Environment.getExternalStorageDirectory();
        if (shared != null)
            for (String d : new String[] {"", "Download", "Downloads", "Documents"})
                for (String n : FOLDERS) roots.add(new File(d.isEmpty() ? shared : new File(shared, d), n));
        Set<String> sheets = new HashSet<>();
        for (String s : SHEETS) sheets.add(s.toLowerCase(Locale.ROOT));
        int[] budget = {MAX_ENTRIES};
        Set<String> seen = new HashSet<>();
        for (File r : roots) {
            if (sheetFile != null && uiFile != null) break;
            walk(r, 0, sheets, budget, seen);
        }
        if (sheetFile != null || uiFile != null)
            android.util.Log.i("ZaxIconos", "Iconos de un paquete en el teléfono: hoja de monstruos " + sheetFile + ", piezas " + uiFile);
        readFixes(c);
        if (uiFile != null) readPieces();
        if (sheetFile == null || uiFile == null) fromGame(c);
        if (sheetFile != null || uiFile != null) changed();
    }

    private static void walk(File dir, int depth, Set<String> sheets, int[] budget, Set<String> seen) {
        if (dir == null || depth > MAX_DEPTH || budget[0] <= 0 || !dir.isDirectory()) return;
        try { if (!seen.add(dir.getCanonicalPath())) return; } catch (java.io.IOException e) { return; }
        File[] kids = dir.listFiles();
        if (kids == null) return;
        budget[0] -= kids.length;
        for (File f : kids) {
            if (!f.isFile()) continue;
            String n = f.getName().toLowerCase(Locale.ROOT);
            if (sheetFile == null && sheets.contains(n)) { sheetUpright = upright(f); sheetFile = f; }
            else if (uiFile == null && n.equals(UI.toLowerCase(Locale.ROOT))) { uiUpright = upright(f); uiFile = f; }
        }
        for (File f : kids) {
            if (sheetFile != null && uiFile != null) return;
            String n = f.getName();
            if (f.isDirectory() && !n.startsWith(".") && !n.equals("Android") && !n.equals("__MACOSX"))
                walk(f, depth + 1, sheets, budget, seen);
        }
    }

    /** Whether a pack's picture is upright: the nearest pack.json above it, flip_png_files false turns its pictures
     *  over (the engine's rule: hd_textures.cpp, f.flip = !flip_png_files; no pack.json: upright). */
    static boolean upright(File picture) {
        File at = picture.getParentFile();
        for (int up = 0; at != null && up <= MAX_DEPTH; up++, at = at.getParentFile()) {
            File json = new File(at, "pack.json");
            if (!json.isFile()) continue;
            try {
                if (json.length() > (16 << 20)) return true;
                org.json.JSONObject options = new org.json.JSONObject(new String(Files.readAllBytes(json.toPath()),
                        StandardCharsets.UTF_8)).optJSONObject("options");
                return options == null || options.optBoolean("flip_png_files", true);
            } catch (Throwable bad) {
                return true;
            }
        }
        return true;
    }

    /** A player's corrections of the monsters' icons: beside a pack's sheet, or in the app's folder «mh4u», or
     *  Download/mh4u. */
    private static void readFixes(Context c) {
        if (fixesRead) return;
        fixesRead = true;
        java.util.List<File> places = new java.util.ArrayList<>();
        if (sheetFile != null) places.add(new File(sheetFile.getParentFile(), FIXES));
        File external = c.getExternalFilesDir(null);
        if (external != null) places.add(new File(new File(external, "mh4u"), FIXES));
        File shared = android.os.Environment.getExternalStorageDirectory();
        if (shared != null) places.add(new File(new File(new File(shared, "Download"), "mh4u"), FIXES));
        for (File text : places) {
            try {
                if (!text.isFile()) continue;
                fixes = ZaxMonsterIcons.fixes(new String(Files.readAllBytes(text.toPath()), StandardCharsets.UTF_8));
                android.util.Log.i("ZaxIconos", "Correcciones de iconos: " + text);
                return;
            } catch (Throwable unreadable) {
                android.util.Log.w("ZaxIconos", "No se pudo leer " + text, unreadable);
            }
        }
    }

    // ---- the game's own (the worker): its files, through the engine

    private static void fromGame(Context c) {
        try {
            if (sheetFile == null && gameSheet == null) {
                Bitmap b = sheetOf(ZaxMod.gameTexture(GAME_COMMON, GAME_SHEET));
                if (b != null) {
                    if (b.getWidth() > MOST_SHEET) {
                        Bitmap small = Bitmap.createScaledBitmap(b, MOST_SHEET, MOST_SHEET, true);
                        if (small != b) b.recycle();
                        b = small;
                    }
                    gameSheet = b;
                    android.util.Log.i("ZaxIconos", "Iconos de monstruos del propio juego (" + b.getWidth() + " px)");
                    changed();
                }
            }
            if (uiFile == null && !gamePieces) {
                Bitmap b = sheetOf(ZaxMod.gameTexture(GAME_QUEST, GAME_PIECES));
                if (b != null) {
                    Bitmap s = piece(b, SIGNAL_AT), n = piece(b, NONE_AT);
                    b.recycle();
                    signal = s != null && !empty(s) ? s : null;
                    none = n != null && !empty(n) ? n : null;
                    gamePieces = true;
                    android.util.Log.i("ZaxIconos", "Señal y «?» del propio juego");
                    changed();
                }
            }
        } catch (UnsatisfiedLinkError older) {
            gameMissing = true;  // (an engine without gameTexture)
        }
    }

    /** A sheet the engine gave ({width, height, ARGB...}; null while it is being read): square, 512 or a multiple of it
     *  (a pack's larger one), else not the sheet the pieces were measured in. */
    private static Bitmap sheetOf(int[] raw) {
        if (raw == null || raw.length < 2) return null;
        int w = raw[0], h = raw[1];
        if (w <= 0 || h != w || w % 512 != 0 || raw.length != 2 + w * h) {
            android.util.Log.w("ZaxIconos", "Una hoja del juego que no es la medida (" + w + "x" + h + ")");
            gameMissing = true;
            return null;
        }
        return Bitmap.createBitmap(raw, 2, w, w, h, Bitmap.Config.ARGB_8888);
    }

    /** A piece of a sheet in memory (`at` in the game's 512 pixels). */
    private static Bitmap piece(Bitmap from, float[] at) {
        float k = from.getWidth() / 512f;
        int l = Math.max(0, Math.round(at[0] * k)), t = Math.max(0, Math.round(at[1] * k)),
            r = Math.min(from.getWidth(), Math.round(at[2] * k)), b = Math.min(from.getHeight(), Math.round(at[3] * k));
        if (r <= l || b <= t) return null;
        return Bitmap.createBitmap(from, l, t, r - l, b - t);
    }

    /** A monster's icon cut from the game's sheet in memory (null: an empty place of it). */
    private static Bitmap cut(Bitmap from, int cell) {
        if (!ZaxMonsterIcons.valid(cell, from.getWidth(), from.getHeight())) return null;
        int[] r = ZaxMonsterIcons.rect(cell, from.getWidth());
        Bitmap b = Bitmap.createBitmap(from, r[0], r[1], r[2] - r[0], r[3] - r[1]);
        return empty(b) ? null : b;
    }

    // ---- a pack's files (the worker)

    @SuppressWarnings("deprecation")
    private static BitmapRegionDecoder open(File f) throws java.io.IOException {
        return BitmapRegionDecoder.newInstance(f.getPath(), false);
    }

    private static BitmapFactory.Options options() {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inPreferredConfig = Bitmap.Config.ARGB_8888;
        return o;
    }

    /** A piece of a pack's sheet (`at` in the game's 512 pixels; the picture may be larger), upright. */
    private static Bitmap piece(BitmapRegionDecoder d, boolean upright, float[] at) {
        int w = d.getWidth(), h = d.getHeight();
        float k = w / 512f;
        Rect r = new Rect(Math.max(0, Math.round(at[0] * k)), Math.max(0, Math.round(at[1] * k)),
                          Math.min(w, Math.round(at[2] * k)), Math.min(h, Math.round(at[3] * k)));
        return cut(d, upright, r);
    }

    private static Bitmap cut(BitmapRegionDecoder d, boolean upright, Rect r) {
        int h = d.getHeight();
        if (r.width() <= 0 || r.height() <= 0) return null;
        if (!upright) r.set(r.left, h - r.bottom, r.right, h - r.top);
        Bitmap b = d.decodeRegion(r, options());
        if (b == null || upright) return b;
        Matrix m = new Matrix();
        m.setScale(1, -1);
        Bitmap turned = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
        if (turned != b) b.recycle();
        return turned;
    }

    /** Whether a picture has nothing drawn (a place of the sheet left empty). */
    private static boolean empty(Bitmap b) {
        int w = b.getWidth(), h = b.getHeight(), drawn = 0;
        for (int y = 0; y < h; y += 2)
            for (int x = 0; x < w; x += 2)
                if ((b.getPixel(x, y) >>> 24) > 24 && ++drawn > 12) return false;
        return true;
    }

    private static void readPieces() {
        BitmapRegionDecoder d = null;
        try {
            d = open(uiFile);
            if (d.getWidth() != d.getHeight() || d.getWidth() < 512) { uiFile = null; return; }  // (not the sheet)
            Bitmap s = piece(d, uiUpright, SIGNAL_AT), n = piece(d, uiUpright, NONE_AT);
            signal = s != null && !empty(s) ? s : null;
            none = n != null && !empty(n) ? n : null;
        } catch (Throwable t) {
            uiFile = null;  // (the game's own then)
            android.util.Log.w("ZaxIconos", "No se pudieron leer las piezas del paquete", t);
        } finally {
            if (d != null) d.recycle();
        }
    }

    private static void read(int cell) {
        try {
            if (sheet == null) {
                sheet = open(sheetFile);
                if (sheet.getWidth() != sheet.getHeight() || sheet.getWidth() < 512) {  // (not the sheet: the game's own)
                    sheet.recycle();
                    sheet = null;
                    sheetFile = null;
                    changed();
                    return;
                }
            }
            if (!ZaxMonsterIcons.valid(cell, sheet.getWidth(), sheet.getHeight())) { missing.add(cell); changed(); return; }
            int[] r = ZaxMonsterIcons.rect(cell, sheet.getWidth());
            Bitmap b = cut(sheet, sheetUpright, new Rect(r[0], r[1], r[2], r[3]));
            if (b == null || empty(b)) { missing.add(cell); changed(); return; }
            icons.put(cell, b);
            changed();
        } catch (Throwable t) {
            missing.add(cell);
            android.util.Log.w("ZaxIconos", "No se pudo leer el icono " + cell + " del paquete", t);
        } finally {
            asked.remove(cell);
        }
    }

    private static void changed() {
        WeakReference<View> w = watcher;
        View v = w == null ? null : w.get();
        if (v != null) v.post(() -> redraw(v));
    }

    private static void redraw(View v) {
        v.invalidate();
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) redraw(g.getChildAt(i));
        }
    }

    // ---- drawing (the interface's thread)

    static final int SIGNAL = 0, MONSTER = 2;

    /** How long the sight takes to close in on a monster just marked. */
    static final long SIGHT_CLOSE_MS = 220;

    /** (0.2.0-beta, Zax: «que se marque y se desmarque con su mira») The Target Cam's sight over the «Cámara de objetivo»
     *  button while its monster is marked: our own drawing, never the game's: a gold ring just outside the monster's
     *  picture and four ticks across it, on a dark edge that reads on any ground. `closing` 1 → 0: the moment after the
     *  mark, wider and fainter, closing in on the monster. */
    static void drawSight(Canvas c, float cx, float cy, float size, float closing, int alpha) {
        float ease = closing * closing;
        float r = size * .5f * (1f + .38f * ease);
        int a = Math.round(alpha * (1f - .65f * ease));
        sight.setStyle(Paint.Style.STROKE);
        sight.setStrokeCap(Paint.Cap.ROUND);
        for (int pass = 0; pass < 2; pass++) {
            boolean edge = pass == 0;
            sight.setStrokeWidth(Math.max(edge ? 2.5f : 1.5f, size * (edge ? .074f : .04f)));
            sight.setColor(edge ? 0xff1a1108 : 0xfff3c453);
            sight.setAlpha(Math.round((edge ? 170 : 255) * a / 255f));
            c.drawCircle(cx, cy, r * .86f, sight);
            for (int k = 0; k < 4; k++) {  // (up, right, down, left: from inside the ring to past it)
                float dx = k == 1 ? 1 : k == 3 ? -1 : 0, dy = k == 0 ? -1 : k == 2 ? 1 : 0;
                c.drawLine(cx + dx * r * .60f, cy + dy * r * .60f, cx + dx * r * .99f, cy + dy * r * .99f, sight);
            }
        }
        sight.setAlpha(255);
    }

    /** A picture on the button's own disc (the app's: dark, its thin gold edge), centred on (cx, cy), `size` across.
     *  `held`: its monster is marked (a gold glow). */
    static void drawOnDisc(Canvas c, Bitmap art, int what, float cx, float cy, float size, boolean held, int alpha) {
        float r = size * .5f;
        paint.setStyle(Paint.Style.FILL);
        paint.setColorFilter(null);
        paint.setColor(held ? 0xb0614a16 : 0x642b281e);
        paint.setAlpha(Math.round((held ? 0xb0 : 0x64) * alpha / 255f));
        c.drawCircle(cx, cy, r * .985f, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1f, size * .018f));
        paint.setColor(held ? 0xffe8b84a : 0xff716746);
        paint.setAlpha(Math.round((held ? 0xf0 : 0x61) * alpha / 255f));
        c.drawCircle(cx, cy, r * .965f, paint);
        paint.setStyle(Paint.Style.FILL);
        float scale = what == MONSTER ? .78f : .6f;
        float w = art.getWidth(), h = art.getHeight(), side = size * scale, k = side / Math.max(w, h);
        to.set(cx - w * k / 2, cy - h * k / 2, cx + w * k / 2, cy + h * k / 2);
        paint.setColor(0xffffffff);
        paint.setAlpha(alpha);
        int saved = c.save();
        if (what == MONSTER) {  // (the icon inside the disc: its corners kept in)
            round.reset();
            round.addCircle(cx, cy, r * .93f, Path.Direction.CW);
            c.clipPath(round);
        }
        c.drawBitmap(art, null, to, paint);
        c.restoreToCount(saved);
        paint.setAlpha(255);
    }
}
