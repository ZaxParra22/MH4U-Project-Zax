// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

/**
 * Carrera del HUD táctil. Solo empieza a propósito: con el botón de correr o estirando la palanca
 * hacia el icono de correr. Inclinar la palanca a fondo, por sí solo, es caminar.
 * En carrera la dirección es libre. El enganche (candado) la mantiene al levantar el dedo.
 */
final class ZaxRunLatch {
    /** Recorrido de la palanca (de 156) por debajo del cual termina la carrera iniciada al estirar. */
    private static final int KEEP = 100;
    /** Inclinación mínima que cambia el rumbo de una carrera ya iniciada. */
    private static final int TURN = 24;
    private static final float SLACK = .05f;
    /** Valor de «toward» en el borde del aro de la palanca; los umbrales (60–100 %) quedan siempre fuera del aro. */
    static final float RING = .59f;
    private boolean stickEnabled, buttonEnabled, allowLatch, eligible;
    private boolean held, latched, pulled, armed = true, suppressed;
    private float start = .80f, lock = .96f, reach;
    private int x, y, lastX, lastY = 156;
    private double travel;

    void configure(String mode, boolean latch, int startPercent, int latchPercent) {
        reset();
        stickEnabled = !"boton".equals(mode);
        buttonEnabled = !"palanca".equals(mode);
        allowLatch = latch;
        start = Math.max(60, Math.min(99, startPercent)) / 100f;
        lock = Math.max(start, Math.max(60, Math.min(100, latchPercent)) / 100f);
    }
    void eligible(boolean value) {
        if (eligible != value) { reset(); eligible = value; }
    }
    /**
     * @param toward tramo recorrido por el dedo desde el centro de la palanca hacia el icono de correr:
     *               0 en el centro o fuera de ese camino, RING en el borde del aro y 1 al tocar el icono.
     */
    void steer(int horizontal, int forward, float toward) {
        x = horizontal; y = forward; travel = Math.hypot(x, y);
        reach = eligible && stickEnabled && toward > 0 ? toward : 0;
        if (reach < start - SLACK) { armed = true; suppressed = false; }
        if (suppressed || !eligible || !stickEnabled) pulled = false;
        else if (reach >= start) pulled = true;
        else if (travel < KEEP) pulled = false;
        if (eligible && stickEnabled && allowLatch && armed && !suppressed && reach >= lock) {
            armed = false;
            // Sin botón propio, repetir el gesto es la forma de soltar el candado.
            if (latched && !buttonEnabled) { latched = false; pulled = false; suppressed = true; }
            else latched = true;
        }
        settle();
    }
    boolean stickEnabled() { return eligible && stickEnabled; }
    boolean buttonVisible() { return eligible && buttonEnabled; }
    void button(boolean down) {
        if (!buttonVisible()) return;
        if (down && !held && allowLatch) {
            latched = !latched; armed = false; suppressed = !latched;
            if (!latched) pulled = false;
        }
        held = down;
        settle();
    }
    /** Otra acción del cazador corta la carrera; hay que volver a pedirla. */
    void cancelButton() { held = false; latched = false; pulled = false; armed = false; suppressed = true; settle(); }
    boolean running() { return eligible && (latched || (held && !allowLatch) || pulled); }
    boolean locked() { return eligible && latched; }
    /** 0 dentro del aro; crece al estirar hacia el icono y vale 1 desde que la palanca hace correr. */
    float pull() {
        if (!eligible || !stickEnabled || suppressed) return 0;
        if (pulled) return 1;
        return Math.max(0, Math.min(1, (reach - RING) / (start - RING)));
    }
    int horizontal() { return running() ? lastX : x; }
    int forward() { return running() ? lastY : y; }
    void reset() {
        held = latched = pulled = suppressed = false; armed = true;
        x = y = lastX = 0; lastY = 156; travel = 0; reach = 0;
    }
    /** En carrera el rumbo sigue a la palanca con el recorrido completo; sin palanca conserva el último. */
    private void settle() {
        if (!running()) { lastX = 0; lastY = 156; return; }
        if (travel >= TURN) {
            lastX = (int) Math.round(156 * x / travel);
            lastY = (int) Math.round(156 * y / travel);
        }
    }
}
