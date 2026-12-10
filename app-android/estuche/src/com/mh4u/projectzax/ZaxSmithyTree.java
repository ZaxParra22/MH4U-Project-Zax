// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.app.Activity;
import android.view.ViewGroup;
import android.widget.FrameLayout;

/**
 * (0.0.6) The weapon tree of the port was removed (Zax: «se quita y se elimina»); what stays here is the Smithy's layered
 * gear line and looks screen. Before: (0.4.57, Motor Zax) the weapon tree of the Smithy: when the engine says a weapon class was chosen in «Crear arma»
 * (zax_smithy_tree.h: the Smithy is in the tree's own state), the tree's screen goes up over the game, where the game
 * has its list, and comes down when the engine says the Smithy left it. Nothing here is a button: the game's own menu
 * opens it and the game's own keys move it.
 *
 * Asked by the controls' own poll (ZaxMotorControls, every 50 ms).
 */
final class ZaxSmithyTree {
    private ZaxSmithyTree() {}

    static final String TAG = "zax-arbol";
    private static boolean pieces;      // the game's pieces asked for (once in the Smithy with the switch on)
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

    /** (0.0.6, Zax: «el árbol de armas se quita y se elimina, que sólo esté el del juego») The weapon tree's own screen
     *  is gone: the engine is told it is not wanted (the Smithy keeps the game's own list) and only the layered gear's
     *  line and looks, which share this poll, are left. */
    static void poll(Activity game, boolean on) {
        line(game);
        looks(game);
        ZaxMod.smithy(false);
    }

    /** No tree any more: the controls never show its keys. */
    static boolean up() { return false; }
}
