package com.mh4u.projectzax;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import java.util.ArrayList;
import java.util.List;

/**
 * (0.4.56, Motor Zax; Zax: «no como panel… integrado y funcional») The weapon tree drawn over the game where the game
 * has its main screen, with the game's own pieces and letters: no panel of the app under it. What is drawn and where
 * is ZaxTreeLayout's (the Smithy's original tree's window); the tree is ZaxTreeModel's; the pieces come from the
 * player's game (ZaxGameSheets). The engine reads the class and makes the purchases in the running game
 * (ZaxMod.treeRead, treeBuy).
 *
 * (0.4.57; Zax: «no lo quiero en botón, quiero al interactuar con las herrerías, según lo que el mod funciona») It is
 * the Smithy's own screen now: a weapon class chosen in «Crear arma» opens it where the game has its list
 * (ZaxSmithyTree shows it when the engine says so, zax_smithy_tree.h). The keys are the game's: the engine tells the
 * ones the Smithy read (the cursor's moves, the purchase) and is told the weapon under the cursor, which the game's own
 * panel and materials box then show beside the tree. The button and the menu's «Abrir el árbol» are gone.
 *
 * A touch: a weapon puts the cursor on it (again on the cursor's: buys); dragging the window moves it by rows and
 * columns; the arrows too; the key bar's words buy, change the way and leave. A touch off the window is the game's.
 */
final class ZaxTreeScreen extends View {
    // the game's own sounds (the Smithy's menus'): decide, cancel, refuse, the cursor
    private static final int SOUND_DECIDE = 1, SOUND_CANCEL = 2, SOUND_ERROR = 3, SOUND_CURSOR = 4;
    private final int serial;   // the engine's number of this tree: what it is told is for this one
    private final ZaxTreeLayout layout = new ZaxTreeLayout();
    private final ZaxTreeLayout.Ui ui = new ZaxTreeLayout.Ui();
    private final ZaxTreeLayout.Look look = new ZaxTreeLayout.Look();
    private final Paint plain = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int[] place = new int[2];
    private ZaxTreeModel model;
    private List<ZaxTreeLayout.Prim> prims = new ArrayList<>();
    private String lastText = "";
    private final int type;
    private long askedAt, boughtAt, readAt;
    private boolean window;     // a window of ours is open: the engine sends every key here
    private int draws;          // (the log: the first drawing, and a line when what is drawn changes kind)
    private String drawn = "";
    private boolean misread;
    private boolean looked, sheets;
    private float kx = 1, ky = 1, ox, oy;
    // a touch
    private ZaxTreeLayout.Prim down;
    private float downX, downY, dragX, dragY;
    private boolean dragging;
    private final float slop;

    private final Runnable poll = new Runnable() {
        @Override public void run() {
            if (!isAttachedToWindow()) return;
            step();
            postDelayed(this, ui.busy ? 80 : 250);
        }
    };
    // the keys the Smithy read, every frame of the screen's
    private final Runnable frame = new Runnable() {
        @Override public void run() {
            if (!isAttachedToWindow()) return;
            keys();
            postOnAnimation(this);
        }
    };

    // (0.4.58) the Smithy's layered gear screen: its looks, part by part (a ZaxTreeModel each), the one shown
    private final boolean looks;
    private static final class Part {
        int index, type, worn, chosen = -1, none;
        String name = "";
        ZaxTreeModel model;
    }
    private final List<Part> parts = new ArrayList<>();
    private int part;

    /** The tree `serial` of the Smithy, on the class `type` (its reading is the engine's last). */
    ZaxTreeScreen(Context c, int type, int serial) { this(c, type, serial, false); }

    /** (0.4.58; Zax: «que se vea el personaje con su armadura y sus cambios en tiempo real… cazador o camarada») The
     *  Smithy's layered gear screen, its looks `serial` (ZaxMod.smithyLooksRaw): the looks of each part where the
     *  game has its list, with the game's pieces, while the game's own preview beside it wears the one under the cursor
     *  (the engine dresses it: zax_smithy_looks.h). A puts it on (the port's layered gear, ZaxMod.look), «Quitar»
     *  gives the part its own look, X the next part, B back to the Smithy's menu of characters. */
    static ZaxTreeScreen looks(Context c, int serial) { return new ZaxTreeScreen(c, -1, serial, true); }

    private ZaxTreeScreen(Context c, int type, int serial, boolean looks) {
        super(c);
        this.type = type;
        this.serial = serial;
        this.looks = looks;
        ui.smithy = true;
        ui.looks = looks;
        slop = ViewConfiguration.get(c).getScaledTouchSlop();
        plain.setColor(0xffffffff);
        plain.setTextAlign(Paint.Align.CENTER);
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        super.onSizeChanged(w, h, oldW, oldH);
        android.util.Log.i(ZaxSmithyTree.TAG, "pantalla del árbol: " + w + "x" + h);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        android.util.Log.i(ZaxSmithyTree.TAG, "pantalla del árbol en la ventana (clase " + type + ", número " + serial + ")");
        askedAt = SystemClock.uptimeMillis();
        post(poll);
        postOnAnimation(frame);
    }
    @Override protected void onDetachedFromWindow() {
        removeCallbacks(poll);
        removeCallbacks(frame);
        if (window) ZaxMod.smithyWindow(false);
        super.onDetachedFromWindow();
    }

    private void ask() {
        ZaxMod.treeRead(type);
        askedAt = SystemClock.uptimeMillis();
    }

    /** Where the game has its main screen (its 400 x 240 of the menus) in this view: the engine's place of it in pixels
     *  (ZaxMenuPlaces.area, 0.4.57b on); with an older engine, which gave it in fractions of its window, from the game's
     *  top screen as a fraction of the window (ZaxHudLayoutPanel.viewport) and this view's size, which is the window's,
     *  the game's pixels square; with neither, the whole view with the game's proportions. */
    private void where() {
        getLocationInWindow(place);
        int[] a = ZaxMenuPlaces.area();
        if (a != null && a[4] - a[2] >= 100 && a[5] - a[3] >= 60) {
            kx = (a[4] - a[2]) / 400f; ky = (a[5] - a[3]) / 240f;
            ox = a[2] - place[0]; oy = a[3] - place[1];
            return;
        }
        float[] v = null;
        try { v = ZaxHudLayoutPanel.viewport(); } catch (UnsatisfiedLinkError older) { v = null; }
        if (v != null && v.length >= 4 && v[2] > 0 && v[3] > 0 && getWidth() > 0 && getHeight() > 0) {
            float w = v[2] * getWidth(), h = v[3] * getHeight();
            ky = h / 240f; kx = ky;
            ox = v[0] * getWidth() + w / 2 - 200 * kx; oy = v[1] * getHeight();
            return;
        }
        float k = Math.min(getWidth() / 400f, getHeight() / 240f);
        kx = ky = k;
        ox = (getWidth() - 400 * k) / 2; oy = (getHeight() - 240 * k) / 2;
    }

    private void rebuild() {
        prims = new ArrayList<>(layout.build(model, ui, look));
        boolean open = ui.mode != ZaxTreeLayout.LIST;
        if (open != window) { window = open; ZaxMod.smithyWindow(open); }
        invalidate();
    }

    /** The weapon under the cursor into the game's own panels, as the way shown, with the game's sound `sound`. */
    private void show(int sound) {
        if (model == null || model.cursor == ZaxTreeModel.NONE) return;
        ZaxMod.smithyShow(serial, model.cursor, ui.way, sound);
    }

    /** The keys the Smithy read since the last frame: on the tree the cursor's moves (as the original's: a row up or
     *  down, several when held; a node left or right, left of a row's first node the weapon it comes from) and the
     *  purchase; on a window of ours, its cursor, yes and no. */
    private void keys() {
        String pressed = ZaxMod.smithyPressed();
        if (pressed == null || model == null) return;
        for (int i = 0; i + 1 < pressed.length(); i += 2) key(pressed.charAt(i), pressed.charAt(i + 1) - '0');
    }
    private void key(char key, int n) {
        if (ui.busy) return;
        if (looks) { lookKey(key, n); return; }
        if (ui.mode == ZaxTreeLayout.LIST) {
            int before = model.cursor;
            switch (key) {
                case 'U': model.moveRows(-Math.max(1, n)); break;
                case 'D': model.moveRows(Math.max(1, n)); break;
                case 'L': model.moveSide(-1); break;
                case 'R': model.moveSide(1); break;
                case 'A': buy(); break;
                default: return;
            }
            if (model.cursor != before) {
                ui.way = model.choice(model.cursor);
                ui.note = "";
                show(SOUND_CURSOR);
            }
        } else {
            switch (key) {
                case 'U': case 'D':
                    ui.option ^= 1;
                    if (ui.mode == ZaxTreeLayout.CHOICE) {  // (the materials shown follow the window's cursor)
                        ui.way = ui.option == 0 ? ZaxTreeModel.UPGRADE : ZaxTreeModel.FORGE;
                        show(SOUND_CURSOR);
                    } else ZaxMod.smithySound(serial, SOUND_CURSOR);
                    break;
                case 'A': option(ui.option); break;
                case 'B':
                    ui.mode = ZaxTreeLayout.LIST;
                    ZaxMod.smithySound(serial, SOUND_CANCEL);
                    break;
                default: return;
            }
        }
        rebuild();
    }

    private void step() {
        if (!sheets && ZaxGameSheets.ready()) { sheets = true; invalidate(); }
        if (!sheets && model != null) invalidate();  // (the flat screen takes over when the pieces do not come)
        if (!looked) {  // the game's own colours of the rarities and cells of the classes, once it can be read
            try {
                int[] first = ZaxMod.gearLook(ZaxTreeModel.FIRST_CLASS, 0);
                if (first != null && first.length >= 2) {
                    for (int r = 0; r < 10; r++) {
                        int[] g = ZaxMod.gearLook(ZaxTreeModel.FIRST_CLASS, r);
                        if (g != null && g.length >= 2) look.rarity[r] = 0xff000000 | g[1];
                    }
                    for (int t = 1; t < look.cell.length; t++) {
                        int[] g = ZaxMod.gearLook(t, 0);
                        if (g != null && g.length >= 2 && g[0] >= 0 && g[0] < 120) look.cell[t] = g[0];
                    }
                    looked = true;
                    rebuild();
                }
            } catch (UnsatisfiedLinkError older) { looked = true; }
        }
        if (looks) { readLooks(); return; }
        String text = ZaxMod.treeRaw();
        if (text != null && !text.isEmpty() && !text.equals(lastText)) {
            ZaxTreeModel read = ZaxTreeModel.parse(text);
            if ((read == null || read.type != type) && !misread) {
                misread = true;
                android.util.Log.w(ZaxSmithyTree.TAG, "lectura que no es de la clase " + type + ": " + (read == null ? "no se entiende" : "clase " + read.type)
                    + " (" + text.length() + " letras)");
            }
            if (read != null && read.type == type) {
                if (model == null) android.util.Log.i(ZaxSmithyTree.TAG, "árbol leído: " + read.rows + " filas, cursor " + read.cursor);
                lastText = text;
                read.keep(model);
                boolean first = model == null;
                if (first) readAt = SystemClock.uptimeMillis();
                model = read;
                if (first) model.startAsOriginal();
                if (first || ui.mode == ZaxTreeLayout.LIST) ui.way = model.cursor == ZaxTreeModel.NONE ? ZaxTreeModel.FORGE : model.choice(model.cursor);
                show(0);  // (the game's panels: the cursor's weapon as it is now, after a purchase too)
                rebuild();
            }
        }
        if (model == null && SystemClock.uptimeMillis() - askedAt > 1500) ask();  // (the game was not there yet)
        if (ui.busy) {
            int r = ZaxMod.treeResult();
            boolean late = SystemClock.uptimeMillis() - boughtAt > 2500;
            if (r != 0 || late) {
                ui.busy = false;
                ui.note = r == 1 ? "Hecho." : r == 2 ? "Faltan materiales." : r == 3 ? "La caja de equipo está llena."
                    : r == 5 ? "Falta dinero." : r == 6 ? "Falta en la caja el arma anterior."
                    : r == 0 ? "El juego no respondió." : "Ahora no.";
                rebuild();
            }
        }
    }

    /** The game's pieces are not to be had (an engine without them, a game whose files are not the measured ones, or
     *  they have not come after a good while): the same screen in flat colours and the system's letters, so that the
     *  tree can still be used. */
    private boolean flat() {
        return !sheets && model != null && (ZaxGameSheets.missing() || ZaxGameArt.missing() || SystemClock.uptimeMillis() - readAt > 6000);
    }

    private void drawFlat(Canvas c) {
        for (ZaxTreeLayout.Prim p : prims) {
            float l = ox + p.x * kx, t = oy + p.y * ky, w = p.w * kx, h = p.h * ky;
            switch (p.kind) {
                case ZaxTreeLayout.RECT: ZaxGameSheets.rect(c, l, t, w, h, p.argb); break;
                case ZaxTreeLayout.SPRITE:  // (a white piece of the windows: dark, as the windows are)
                    ZaxGameSheets.rect(c, l, t, w, h, p.sheet == ZaxTreeLayout.WIN && (p.argb == 0xffffffff || p.argb == ZaxTreeLayout.HEAD) ? 0xff2a2a2a : p.argb);
                    break;
                case ZaxTreeLayout.MARK: ZaxGameSheets.rect(c, l, t, w, h, p.argb); break;
                case ZaxTreeLayout.TEXT:
                    plain.setTextSize(p.fh * ky * 1.15f);
                    plain.setColor(p.argb);
                    plain.setTextAlign(p.align == ZaxTreeLayout.LEFT ? Paint.Align.LEFT : p.align == ZaxTreeLayout.RIGHT ? Paint.Align.RIGHT : Paint.Align.CENTER);
                    float x = p.align == ZaxTreeLayout.LEFT ? l : p.align == ZaxTreeLayout.RIGHT ? l + w : l + w / 2;
                    plain.setTextScaleX(1);
                    float wide = plain.measureText(p.text);
                    if (wide > w && wide > 0) plain.setTextScaleX(w / wide);
                    c.drawText(ZaxLang.t(p.text), x, t + h * .82f, plain);
                    plain.setTextScaleX(1);
                    break;
                default: break;
            }
        }
        plain.setTextAlign(Paint.Align.CENTER);
    }

    @Override protected void onDraw(Canvas c) {
        where();
        String kind = flat() ? "plano" : !sheets || model == null ? "leyendo (piezas " + sheets + ", árbol " + (model != null) + ")" : "piezas";
        if (draws++ == 0 || !kind.equals(drawn)) {
            drawn = kind;
            android.util.Log.i(ZaxSmithyTree.TAG, "dibujo " + draws + ": " + kind + ", " + getWidth() + "x" + getHeight() + ", k "
                + kx + " " + ky + ", origen " + ox + " " + oy + ", visible " + isShown());
        }
        if (flat()) { drawFlat(c); return; }
        if (!sheets || model == null) {  // (a moment, the first time: the game's pieces are being read)
            plain.setTextSize(11 * ky);
            plain.setColor(0x9e000000);  // (137: the game seen through)
            c.drawRect(ox + 190 * kx, oy + 18 * ky, ox + 396 * kx, oy + 236 * ky, plain);
            plain.setColor(0xffffffff);
            c.drawText(ZaxLang.t(looks ? "Leyendo los aspectos…" : "Leyendo las armas…"), ox + 293 * kx, oy + 128 * ky, plain);
            return;
        }
        for (ZaxTreeLayout.Prim p : prims) {
            float l = ox + p.x * kx, t = oy + p.y * ky, w = p.w * kx, h = p.h * ky;
            switch (p.kind) {
                case ZaxTreeLayout.RECT: ZaxGameSheets.rect(c, l, t, w, h, p.argb); break;
                case ZaxTreeLayout.SPRITE: ZaxGameSheets.sprite(c, p.sheet, p.sx, p.sy, p.sw, p.sh, l, t, w, h, p.argb, p.turn); break;
                case ZaxTreeLayout.MARK: ZaxGameSheets.mark(c, p.mark, l, t, w, h, p.argb, p.fit); break;
                case ZaxTreeLayout.TEXT: ZaxGameSheets.text(c, p.text, p.x, p.y, p.w, p.h, p.fw, p.fh, p.align, kx, ky, ox, oy, p.argb); break;
                default: break;
            }
        }
    }

    private ZaxTreeLayout.Prim hit(float x, float y) {
        float gx = (x - ox) / kx, gy = (y - oy) / ky;
        for (int i = prims.size() - 1; i >= 0; i--) {
            ZaxTreeLayout.Prim p = prims.get(i);
            if (p.kind == ZaxTreeLayout.HIT && gx >= p.x && gy >= p.y && gx < p.x + p.w && gy < p.y + p.h) return p;
        }
        return null;
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        if (model == null || (!sheets && !flat())) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                down = hit(e.getX(), e.getY());
                if (down == null) return false;  // (off the tree: the game's own touch, its controls)
                downX = dragX = e.getX(); downY = dragY = e.getY();
                dragging = false;
                return true;
            case MotionEvent.ACTION_MOVE:
                if (down == null || ui.mode != ZaxTreeLayout.LIST) return true;
                if (down.action != ZaxTreeLayout.A_DRAG && down.action != ZaxTreeLayout.A_SELECT) return true;
                if (!dragging && Math.hypot(e.getX() - downX, e.getY() - downY) > slop) dragging = true;
                if (dragging) {  // the tree follows the finger, a row or a column at a time
                    int rows = (int) ((dragY - e.getY()) / (ZaxTreeLayout.PITCH_Y * ky));
                    int columns = (int) ((dragX - e.getX()) / (ZaxTreeLayout.PITCH_X * kx));
                    if (rows != 0) dragY -= rows * ZaxTreeLayout.PITCH_Y * ky;
                    if (columns != 0) dragX -= columns * ZaxTreeLayout.PITCH_X * kx;
                    if (looks && ui.smithy) { if (rows != 0) { ui.listTop += rows; rebuild(); } }   // (0.4.59: the looks' list)
                    else if ((rows != 0 || columns != 0) && model.scroll(rows, columns)) rebuild();
                }
                return true;
            case MotionEvent.ACTION_UP: {
                ZaxTreeLayout.Prim up = dragging ? null : hit(e.getX(), e.getY());
                if (up != null && down != null && up.action == down.action && up.arg == down.arg) act(up);
                down = null;
                return true;
            }
            case MotionEvent.ACTION_CANCEL:
                down = null;
                return true;
            default:
                return true;
        }
    }

    private void refuse(int id, int way) {
        ZaxTreeModel.Weapon x = model.get(id);
        ZaxMod.smithySound(serial, SOUND_ERROR);
        ui.note = !model.can ? "Ahora no."
            : way == ZaxTreeModel.FORGE ? (x == null || !x.recipe() ? "Sale de mejorar otra arma." : !x.listed() ? "La Herrería aún no la ofrece."
                : (x.recipeState & 0x08) != 0 ? "Faltan materiales." : (x.recipeState & 0x04) != 0 ? "Falta dinero."
                : model.palico() ? "La caja de camaradas está llena." : "La caja de equipo está llena.")
            : !model.hasCopy(id) ? "Falta en la caja el arma anterior." : model.money < x.price ? "Falta dinero." : "Faltan materiales.";
    }

    private void act(ZaxTreeLayout.Prim p) {
        if (ui.busy) return;
        if (looks) { lookAct(p); return; }
        int cursor = model.cursor;
        switch (p.action) {
            case ZaxTreeLayout.A_SELECT:
                if (p.arg == cursor) { buy(); break; }
                if (model.select(p.arg)) { ui.way = model.choice(p.arg); ui.note = ""; show(SOUND_CURSOR); }
                break;
            case ZaxTreeLayout.A_SCROLL:
                model.scroll(p.arg == 2 ? -3 : p.arg == 3 ? 3 : 0, p.arg == 0 ? -1 : p.arg == 1 ? 1 : 0);
                break;
            case ZaxTreeLayout.A_BUY: buy(); break;
            case ZaxTreeLayout.A_WAY:
                ui.way = ui.way == ZaxTreeModel.FORGE ? ZaxTreeModel.UPGRADE : ZaxTreeModel.FORGE;
                ui.note = "";
                show(SOUND_CURSOR);
                break;
            case ZaxTreeLayout.A_CLOSE: ZaxMod.smithyLeave(serial); return;  // (the engine leaves, as the game's own «Volver»)
            case ZaxTreeLayout.A_MODAL:
                ui.mode = ZaxTreeLayout.LIST;
                ZaxMod.smithySound(serial, SOUND_CANCEL);
                break;
            case ZaxTreeLayout.A_OPTION: option(p.arg); break;
            default: break;
        }
        rebuild();
    }

    // ── (0.4.58) the layered gear screen ────────────────────────────────────────────────────────────────────────
    /** The engine's lines of the looks: "S who parts first\tname", then per part "P index type worn chosen none\tname"
     *  and its own model's lines (packed by rarity: Q). */
    private void readLooks() {
        String text = ZaxMod.smithyLooksRaw();
        if (text == null || text.isEmpty() || text.equals(lastText)) {
            if (model == null && SystemClock.uptimeMillis() - askedAt > 1500) askedAt = SystemClock.uptimeMillis();
            return;
        }
        lastText = text;
        parts.clear();
        int first = 0;
        Part cur = null;
        StringBuilder block = null;
        for (String line : text.split("\n")) {
            int tab = line.indexOf('\t');
            String[] f = (tab < 0 ? line : line.substring(0, tab)).split(" ");
            String name = tab < 0 ? "" : line.substring(tab + 1);
            try {
                if (line.startsWith("S ")) {
                    first = Integer.parseInt(f[3]);
                } else if (line.startsWith("P ")) {
                    addPart(cur, block);
                    cur = new Part();
                    cur.index = Integer.parseInt(f[1]); cur.type = Integer.parseInt(f[2]); cur.worn = Integer.parseInt(f[3]);
                    cur.chosen = Integer.parseInt(f[4]); cur.none = Integer.parseInt(f[5]); cur.name = name;
                    block = new StringBuilder();
                } else if (block != null) {
                    block.append(line).append('\n');
                }
            } catch (RuntimeException broken) { /* (a line not understood: left out) */ }
        }
        addPart(cur, block);
        android.util.Log.i(ZaxSmithyTree.TAG, "aspectos leídos: " + parts.size() + " partes");
        if (parts.isEmpty()) return;
        readAt = SystemClock.uptimeMillis();
        selectPart(first, 0);
    }
    private void addPart(Part p, StringBuilder block) {
        if (p == null || block == null) return;
        p.model = ZaxTreeModel.parse(block.append("Q 1\n").toString());
        if (p.model != null) parts.add(p);
    }
    /** The id of the cell of a look (0 none: the part's «no piece» cell; own: the piece worn). */
    private static int cellOf(Part p, int look) {
        return look > 0 ? look : look == 0 && p.none > 0 ? p.none : p.worn;
    }
    /** The look of the cell under the cursor: a piece, 0 none, -1 its own (the piece worn). */
    private int cursorLook() {
        Part p = parts.get(part);
        int id = model.cursor;
        return id == p.none && p.none > 0 ? 0 : id == p.worn ? -1 : id;
    }
    private void selectPart(int at, int sound) {
        part = Math.max(0, Math.min(parts.size() - 1, at));
        ui.listTop = 0;
        Part p = parts.get(part);
        model = p.model;
        int cell = cellOf(p, p.chosen);
        ZaxTreeModel.Weapon w = model.get(cell);
        if (w == null || w.row == ZaxTreeModel.NONE || !model.select(cell)) model.startAsOriginal();
        ui.way = ZaxTreeModel.FORGE;
        ui.note = p.worn == 0 ? "No llevas nada en esta parte." : "";
        tabs();
        preview(sound);
        rebuild();
    }
    private void tabs() {
        ui.tabs = new String[parts.size()];
        ui.tabLook = new boolean[parts.size()];
        for (int i = 0; i < parts.size(); i++) { ui.tabs[i] = parts.get(i).name; ui.tabLook[i] = parts.get(i).chosen >= 0; }
        ui.tab = part;
        Part p = parts.get(part);
        ui.chosen = p.chosen >= 0 ? cellOf(p, p.chosen) : ZaxTreeModel.NONE;
        // (0.4.59) the list's own rows: the piece worn first, «no piece» after it
        ui.worn = p.worn > 0 && model.get(p.worn) != null ? p.worn : ZaxTreeModel.NONE;
        ui.none = p.none > 0 ? p.none : ZaxTreeModel.NONE;
        ZaxTreeModel.Weapon worn = model.get(p.worn);
        ui.wornName = worn == null ? "" : worn.name;
    }
    /** The game's preview: the cursor's look on the part shown. */
    private void preview(int sound) {
        if (model == null || model.cursor == ZaxTreeModel.NONE) return;
        ZaxMod.smithyLook(serial, parts.get(part).index, cursorLook(), sound);
    }
    /** The cursor's look put on (kept by the port's layered gear, and the engine's preview keeps wearing it). */
    private void choose() {
        Part p = parts.get(part);
        if (model.cursor == ZaxTreeModel.NONE) return;
        if (p.worn == 0) {
            ZaxMod.smithySound(serial, SOUND_ERROR);
            ui.note = "No llevas nada en esta parte.";
            return;
        }
        int look = cursorLook();
        ZaxMod.look(getContext(), p.type, p.worn, look);
        p.chosen = look;
        tabs();
        ZaxTreeModel.Weapon w = model.get(model.cursor);
        ui.note = look < 0 ? "Con su propio aspecto." : "Puesto: " + (w == null ? "" : w.name);
        ZaxMod.smithyLookChosen(serial, SOUND_DECIDE);
    }
    /** «Quitar»: the part's own look again. */
    private void own() {
        Part p = parts.get(part);
        if (p.worn == 0 || p.chosen < 0) { ZaxMod.smithySound(serial, SOUND_ERROR); return; }
        ZaxMod.look(getContext(), p.type, p.worn, -1);
        p.chosen = -1;
        model.select(p.worn);
        tabs();
        ui.note = "Con su propio aspecto.";
        preview(0);
        ZaxMod.smithyLookChosen(serial, SOUND_CANCEL);
    }
    private void lookKey(char key, int n) {
        if (parts.isEmpty() || model == null) return;
        int before = model.cursor;
        if (ui.smithy && (key == 'U' || key == 'D' || key == 'L' || key == 'R')) {   // (0.4.59) the list: a row at a time
            java.util.List<Integer> ids = ZaxTreeLayout.looksOrder(model, ui);
            int at = Math.max(0, ids.indexOf(model.cursor));
            int step = key == 'U' ? -Math.max(1, n) : key == 'D' ? Math.max(1, n) : key == 'L' ? -ZaxTreeLayout.LIST_ROWS : ZaxTreeLayout.LIST_ROWS;
            if (!ids.isEmpty()) model.select(ids.get(Math.max(0, Math.min(ids.size() - 1, at + step))));
            if (model.cursor != before) { ui.note = ""; preview(SOUND_CURSOR); }
            rebuild();
            return;
        }
        switch (key) {
            case 'U': model.moveRows(-Math.max(1, n)); break;
            case 'D': model.moveRows(Math.max(1, n)); break;
            case 'L': model.moveSide(-1); break;
            case 'R': model.moveSide(1); break;
            case 'A': choose(); rebuild(); return;
            case 'X': selectPart((part + 1) % parts.size(), SOUND_CURSOR); return;
            case 'Y': own(); rebuild(); return;
            default: return;
        }
        if (model.cursor != before) { ui.note = ""; preview(SOUND_CURSOR); }
        rebuild();
    }
    private void lookAct(ZaxTreeLayout.Prim p) {
        if (parts.isEmpty() || model == null) return;
        switch (p.action) {
            case ZaxTreeLayout.A_SELECT:
                if (p.arg == model.cursor) choose();
                else if (model.select(p.arg)) { ui.note = ""; preview(SOUND_CURSOR); }
                break;
            case ZaxTreeLayout.A_SCROLL:
                if (ui.smithy) { ui.listTop += p.arg == 2 ? -ZaxTreeLayout.LIST_ROWS : ZaxTreeLayout.LIST_ROWS; break; }   // (0.4.59: the list)
                model.scroll(p.arg == 2 ? -3 : p.arg == 3 ? 3 : 0, p.arg == 0 ? -1 : p.arg == 1 ? 1 : 0);
                break;
            case ZaxTreeLayout.A_BUY: choose(); break;
            case ZaxTreeLayout.A_OWN: own(); break;
            case ZaxTreeLayout.A_TAB: if (p.arg != part) selectPart(p.arg, SOUND_CURSOR); return;
            case ZaxTreeLayout.A_CLOSE: ZaxMod.smithyLooksBack(serial); return;   // (back to the Smithy's menu of characters)
            default: break;
        }
        rebuild();
    }

    /** An option of the window that asks, chosen: the way («¿Mejorar o crear?»), or yes and no to the price. */
    private void option(int which) {
        int cursor = model.cursor;
        if (ui.mode == ZaxTreeLayout.CHOICE) {
            ui.way = which == 0 ? ZaxTreeModel.UPGRADE : ZaxTreeModel.FORGE;
            show(0);
            confirm();
        } else if (which == 0 && cursor != ZaxTreeModel.NONE) {
            ui.mode = ZaxTreeLayout.LIST;
            ui.busy = true;
            ui.note = ui.way == ZaxTreeModel.FORGE ? "Creando…" : "Mejorando…";
            boughtAt = SystemClock.uptimeMillis();
            ZaxMod.treeBuy(getContext(), ui.way == ZaxTreeModel.FORGE ? 1 : 2, type, cursor);
        } else {
            ui.mode = ZaxTreeLayout.LIST;
            ZaxMod.smithySound(serial, SOUND_CANCEL);
        }
    }

    private void confirm() {
        int id = model.cursor;
        if (id != ZaxTreeModel.NONE && model.can && model.canBuy(id, ui.way)) {
            ui.mode = ZaxTreeLayout.CONFIRM; ui.option = 0; ui.note = "";
            ZaxMod.smithySound(serial, SOUND_DECIDE);
        } else { ui.mode = ZaxTreeLayout.LIST; if (id != ZaxTreeModel.NONE) refuse(id, ui.way); }
    }
    private void buy() {
        int id = model.cursor;
        if (id == ZaxTreeModel.NONE) return;
        if (model.palico()) {   // (0.4.57d) the game's own list makes it, with its own question (the tree comes back after)
            ZaxTreeModel.Weapon x = model.get(id);
            if (x != null && model.can && x.payForge()) { ui.note = ""; ZaxMod.smithyPalico(serial, id); }
            else refuse(id, ZaxTreeModel.FORGE);
            return;
        }
        if (model.hone) {   // (0.4.57d) Perfeccionamiento: the weapon chosen in its box goes on to the game's own choices
            if (id == model.fixed) { ui.note = ""; ZaxMod.smithyHone(serial, id); }
            else { ZaxMod.smithySound(serial, SOUND_ERROR); ui.note = "Para perfeccionar otra arma, elígela en la caja."; }
            return;
        }
        ZaxMod.smithySeen(serial, id);  // (as the game's: the weapon chosen is no longer «nuevo»)
        if (model.can && model.bothWays(id)) {
            ui.mode = ZaxTreeLayout.CHOICE; ui.option = ui.way == ZaxTreeModel.UPGRADE ? 0 : 1; ui.note = "";
            ZaxMod.smithySound(serial, SOUND_DECIDE);
        } else confirm();
    }
}
