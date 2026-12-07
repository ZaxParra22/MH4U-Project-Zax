package com.mh4u.projectzax;

import android.app.Activity;
import android.view.ViewGroup;
import android.widget.FrameLayout;

/**
 * (0.4.57, Motor Zax; Zax: «no lo quiero en botón, quiero al interactuar con las herrerías, según lo que el mod
 * funciona») The weapon tree of the Smithy: when the engine says a weapon class was chosen in «Crear arma»
 * (zax_smithy_tree.h: the Smithy is in the tree's own state), the tree's screen goes up over the game, where the game
 * has its list, and comes down when the engine says the Smithy left it. Nothing here is a button: the game's own menu
 * opens it and the game's own keys move it.
 *
 * Asked by the controls' own poll (ZaxMotorControls, every 50 ms).
 */
final class ZaxSmithyTree {
    private ZaxSmithyTree() {}

    static final String TAG = "zax-arbol";
    private static ZaxTreeScreen screen;
    private static int shown = -1;      // the engine's number of the tree on the screen
    private static boolean pieces;      // the game's pieces asked for (once in the Smithy with the switch on)
    private static int lastState = Integer.MIN_VALUE;   // (the log: a line each time what the engine says changes)
    private static boolean lastOn;
    // (0.4.58) the layered gear screen's looks (the same screen, its looks mode), while the engine shows them
    private static ZaxTreeScreen looksScreen;
    private static int looksShown = -1, lastLooks = Integer.MIN_VALUE;
    // (0.4.57d) the Smithy's menu line of layered gear: its screen (ZaxPanel) opened by the line, and its close
    private static boolean lineOpen, lineClosed;
    private static int lastLine = Integer.MIN_VALUE;

    /** (0.4.57d; Zax: «botón debajo de perfeccionamiento: superpuestas») The line «Equipo superpuesto» under
     *  «Perfeccionamiento», as the mod's: the engine adds it to the Smithy's menu while layered gear is on (Menú ›
     *  Funciones), and when it is chosen the Smithy waits while the port's own layered gear is up; closing it, the
     *  Smithy's menu comes back. */
    private static void line(Activity game) {
        if (!(game instanceof ZaxJuego)) return;
        ZaxJuego a = (ZaxJuego) game;
        boolean wanted = ZaxMod.layeredOn(game);
        int line = ZaxMod.smithyLayered(wanted, lineClosed);
        lineClosed = false;
        if (line != lastLine) {
            android.util.Log.i(TAG, "línea de equipo superpuesto: " + (line < 0 ? "el motor no la tiene" :
                ((line & 2) != 0 ? "en el menú" : "fuera del menú") + ((line & 1) != 0 ? ", elegida" : "")) + (wanted ? "" : " (apagada)"));
            lastLine = line;
        }
        if (line < 0) return;
        if ((line & 1) != 0 && !lineOpen) {   // (0.4.57d's engine: the panel; since 0.4.58 the Smithy's own screen)
            ZaxPanel.showLayered(a, false);
            lineOpen = ZaxPanel.isOpen(a);
            if (!lineOpen) lineClosed = true;
            android.util.Log.i(TAG, lineOpen ? "equipo superpuesto abierto desde la Herrería" : "no se pudo abrir el equipo superpuesto");
        } else if (lineOpen && !ZaxPanel.isOpen(a)) {
            lineOpen = false;
            lineClosed = (line & 1) != 0;
            if (lineClosed) ZaxMod.smithyLayered(wanted, true);   // (at once: the Smithy's menu back)
            lineClosed = false;
            android.util.Log.i(TAG, "equipo superpuesto cerrado: la Herrería vuelve a su menú");
        } else if (lineOpen && (line & 1) == 0) {
            lineOpen = false;   // (the Smithy stopped waiting by itself: the panel stays the player's)
        }
    }

    /** `on`: «Árbol de armas» is on (and the game has no tree of its own). */
    /** (0.4.58) The layered gear screen's looks over the game, where it has its list, while the engine shows them. */
    private static void looks(Activity game) {
        int state = ZaxMod.smithyLooks();
        if (state != lastLooks) {
            android.util.Log.i(TAG, "pantalla de equipo superpuesto: " + (state < 0 ? "el motor no la tiene" :
                (state & 0xf) == 0 ? "cerrada" : (state & 0xf) == 1 ? "menú de entrada" :
                "aspectos de " + ((state >> 4 & 0xf) == 0 ? "el cazador" : "un camarada") + ", número " + (state >>> 16)));
            lastLooks = state;
        }
        if (state < 0 || (state & 0xf) != 2 || game.isFinishing()) { removeLooks(); return; }
        int serial = state >>> 16;
        if (looksScreen != null && looksShown == serial && looksScreen.getParent() != null) return;
        removeLooks();
        FrameLayout host = game.findViewById(android.R.id.content);
        if (host == null) return;
        if (!pieces) {
            pieces = true;
            try { ZaxGameSheets.ready(); ZaxGameArt.ready(); } catch (RuntimeException | UnsatisfiedLinkError ignored) {}
        }
        looksScreen = ZaxTreeScreen.looks(game, serial);
        looksShown = serial;
        host.addView(looksScreen, new FrameLayout.LayoutParams(-1, -1));
    }

    private static void removeLooks() {
        if (looksScreen == null) return;
        if (looksScreen.getParent() instanceof ViewGroup) ((ViewGroup) looksScreen.getParent()).removeView(looksScreen);
        looksScreen = null;
        looksShown = -1;
    }

    static void poll(Activity game, boolean on) {
        line(game);
        looks(game);
        int state = ZaxMod.smithy(on);
        if (state != lastState || on != lastOn) {
            android.util.Log.i(TAG, "motor " + (state < 0 ? "sin el árbol" : Integer.toHexString(state)) + ", función "
                + (on ? "encendida" : "apagada") + ", pantalla " + (screen == null ? "no" : screen.getParent() == null ? "suelta" : "puesta"));
            lastState = state;
            lastOn = on;
        }
        if (state < 0) return;  // (an engine without it)
        int open = state & 3, type = state >> 8 & 0xff, serial = state >>> 16;
        boolean inSmithy = (state & 4) != 0;
        if (on && inSmithy && !pieces) {  // (read on the engine's own threads: there when a class is chosen)
            pieces = true;
            try { ZaxGameSheets.ready(); ZaxGameArt.ready(); } catch (RuntimeException | UnsatisfiedLinkError ignored) {}
        }
        if (!on || open == 0 || game.isFinishing()) { remove(); return; }
        if (screen != null && shown == serial && screen.getParent() != null) return;
        remove();
        FrameLayout host = game.findViewById(android.R.id.content);
        if (host == null) { android.util.Log.w(TAG, "sin sitio para el árbol"); return; }
        screen = new ZaxTreeScreen(game, type, serial);
        shown = serial;
        // (0.0.2) under the port's controls, so their pad, Confirmar, Volver and page keys show over the tree
        int below = -1;
        for (int i = 0; i < host.getChildCount(); i++) if (host.getChildAt(i) instanceof ZaxMotorControls) { below = i; break; }
        host.addView(screen, below, new FrameLayout.LayoutParams(-1, -1));
        android.util.Log.i(TAG, "árbol puesto: clase " + type + ", número " + serial + ", en " + host.getClass().getSimpleName()
            + " con " + host.getChildCount() + " vistas, " + host.getWidth() + "x" + host.getHeight());
    }

    /** (0.0.2) The tree is on the screen: the controls show its keys. */
    static boolean up() { return screen != null && screen.getParent() != null; }

    private static void remove() {
        if (screen == null) return;
        android.util.Log.i(TAG, "árbol quitado (número " + shown + ")");
        if (screen.getParent() instanceof ViewGroup) ((ViewGroup) screen.getParent()).removeView(screen);
        screen = null;
        shown = -1;
    }
}
