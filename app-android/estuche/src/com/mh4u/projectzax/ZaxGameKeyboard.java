// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.os.SystemClock;
import android.widget.Toast;

/** Runs in the game's activity. Text only leaves the view via the serial-checked native bridge. */
final class ZaxGameKeyboard {
    private final ZaxJuego game;
    private long decidedAt, decidedSerial;
    private boolean bridgeMissing;
    private ZaxNameKeyboard keyboard;
    private ZaxKeyboardBridge.Request active;

    ZaxGameKeyboard(ZaxJuego game) { this.game = game; }

    /** Called on the UI thread only after the existing motor JNI is available. */
    void update() {
        if (bridgeMissing) return;
        try {
            ZaxKeyboardBridge.Request request = ZaxKeyboardBridge.snapshot();
            if (request == null) {
                decidedSerial = 0;
                closeView();
            } else if (request.serial != decidedSerial || SystemClock.uptimeMillis() - decidedAt >= 1500) {
                if (active == null || active.serial != request.serial) open(request);
                else if (request.revision != active.revision) {
                    active = request;
                    keyboard.replaceFromGame(request.text);
                }
            }
        } catch (UnsatisfiedLinkError unavailable) {
            bridgeMissing = true;
            closeView();
            Toast.makeText(game, ZaxLang.t("Este motor carece del puente de escritura del juego."), Toast.LENGTH_LONG).show();
        }
    }

    private void open(ZaxKeyboardBridge.Request request) {
        closeView();
        active = request;
        ZaxMotorControls.suspenderEntrada(game);
        String title = request.hint.isEmpty() ? "Texto del juego" : request.hint;
        keyboard = ZaxNameKeyboard.show(game, title, request.text, request.limit, request.canCancel(),
            new ZaxNameKeyboard.Listener() {
                public void edited(String value) {
                    if (active != request && (active == null || active.serial != request.serial)) return;
                    String problem = request.problem(value, false);
                    if (problem == null) ZaxKeyboardBridge.edit(request.serial, value);
                    else keyboard.showError(problem);
                }
                public boolean accepted(String value) {
                    String problem = request.problem(value, true);
                    if (problem != null) { keyboard.showError(problem); return false; }
                    if (!ZaxKeyboardBridge.submit(request.serial, value)) return false;
                    decided(request.serial);
                    return true;
                }
                public void cancelled() {
                    if (request.canCancel() && ZaxKeyboardBridge.cancel(request.serial)) decided(request.serial);
                    else { active = null; keyboard = null; }
                }
            });
        keyboard.numeric(request.numeric);
        keyboard.inputFilters(request.filters, request.digits);
        ZaxMotorControls.syncVisibility(game,false);
    }

    private void decided(long serial) {
        decidedSerial = serial;
        decidedAt = SystemClock.uptimeMillis();
        keyboard = null;
        active = null;
        ZaxMotorControls.syncVisibility(game,false);
    }

    private void closeView() {
        if (keyboard == null) return;
        keyboard.dismiss();
        keyboard = null;
        active = null;
        ZaxMotorControls.syncVisibility(game,false);
    }

    boolean showing() { return keyboard != null; }
    boolean back() { return keyboard != null && keyboard.back(); }

    void manual() {
        update();
        if (keyboard == null)
            Toast.makeText(game, ZaxLang.t(bridgeMissing ? "Este motor carece del puente de escritura del juego." :
                "El teclado se abre cuando el juego pide texto."), Toast.LENGTH_SHORT).show();
    }
    void stop() { closeView(); }
}
