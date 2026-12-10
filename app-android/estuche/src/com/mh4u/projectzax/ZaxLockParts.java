// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;

/**
 * (0.2.0-beta, Zax: «al mantener [Fijar] quiero que funcione como la propuesta que me diste: cabeza, cola, cuerpo, ala,
 * piernas, algo así tipo Outlanders»; docs/CONTROLES-DINAMICOS.md: «tocar fijar = fijar o soltar; mantener fijar = rueda
 * de partes») The wheel of parts of «Fijar monstruo». Held a moment, the button opens five parts around itself; the
 * finger slides to one and lets go there, and the lock-on aims at that part: the camera turns to it and the light sits
 * on it (Port::Hooks::SetLockPart; the lock-on is turned on if it was off). Let go in the middle: nothing changes. A
 * tap still fixes or lets go. The parts the monster has not are dim and do nothing; a monster with arms has «Brazos»
 * where the wings go. Our own drawing: dark slots on a thin gold ring, each part with a pictogram of ours.
 */
final class ZaxLockParts {
    /** The parts, as Port::Hooks::LockPart numbers them. */
    static final int BODY = 0, HEAD = 1, TAIL = 2, LIMB = 3, LEGS = 4;
    /** How long the button is held before the wheel opens. */
    static final long HOLD_MS = 320;
    private static final long GROW_MS = 140;
    /** Around the ring from the top, clockwise. */
    private static final int[] ORDER = {HEAD, LIMB, LEGS, TAIL, BODY};

    boolean open;
    private int info, sector = -1;
    private float px, py, cx, cy, ring, slot, dead;
    private long openAt;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG),
            text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();

    /** Whether `info` (the engine's LockPartsInfo) says the monster has `part`. */
    static boolean has(int info, int part) { return (info & (1 << part)) != 0; }
    /** The part chosen now. */
    static int current(int info) { return info >> 12 & 7; }
    /** Whether its forelimbs are arms (not wings). */
    static boolean arms(int info) { return (info & 0x100) != 0; }

    static String name(int part, boolean arms) {
        switch (part) {
            case HEAD: return ZaxLang.t("Cabeza");
            case TAIL: return ZaxLang.t("Cola");
            case LIMB: return ZaxLang.t(arms ? "Brazos" : "Alas");
            case LEGS: return ZaxLang.t("Piernas");
            default: return ZaxLang.t("Cuerpo");
        }
    }

    /** Opens on the button: its middle (px, py), `size` its picture across, whole on a screen `w` × `h`. */
    void open(float px, float py, float size, int w, int h, int info) {
        this.px = px;
        this.py = py;
        this.info = info;
        slot = size * .44f;
        ring = size * 1.32f;
        dead = size * .36f;
        float reach = ring + slot * 1.9f;  // (the slots and their names)
        cx = Math.max(reach, Math.min(w - reach, px));
        cy = Math.max(reach, Math.min(h - reach, py));
        sector = -1;
        open = true;
        openAt = android.os.SystemClock.uptimeMillis();
    }

    /** The finger at (x, y): the slot nearest to it once it has left the button's middle. True when that changed. */
    boolean drag(float x, float y) {
        int s = -1;
        if (Math.hypot(x - px, y - py) >= dead) {
            double best = Double.MAX_VALUE;
            for (int i = 0; i < ORDER.length; i++) {
                double d = Math.hypot(x - slotX(i), y - slotY(i));
                if (d < best) { best = d; s = i; }
            }
        }
        if (s == sector) return false;
        sector = s;
        return true;
    }

    /** Closed: the part chosen, -1 none (let go in the middle, or on a part the monster has not). */
    int close() {
        open = false;
        int part = sector >= 0 ? ORDER[sector] : -1;
        sector = -1;
        return part >= 0 && has(info, part) ? part : -1;
    }

    private float slotX(int i) { return cx + (float) Math.sin(Math.toRadians(i * 72)) * ring; }
    private float slotY(int i) { return cy - (float) Math.cos(Math.toRadians(i * 72)) * ring; }

    /** Draws it; true while it is still opening (draw again). */
    boolean draw(Canvas c) {
        float t = Math.min(1f, (android.os.SystemClock.uptimeMillis() - openAt) / (float) GROW_MS);
        float grow = .72f + .28f * (1f - (1f - t) * (1f - t));
        int fade = Math.round(255 * t);
        boolean withArms = arms(info);
        int now = current(info);
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(0x9a0c0a07);
        fill.setAlpha(Math.round(0x9a * t));
        c.drawCircle(cx, cy, (ring + slot * 1.3f) * grow, fill);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(Math.max(1.5f, slot * .06f));
        line.setColor(0xd0c9a24a);
        line.setAlpha(Math.round(0xd0 * t));
        c.drawCircle(cx, cy, ring * grow, line);
        for (int i = 0; i < ORDER.length; i++) {
            int part = ORDER[i];
            boolean there = has(info, part), chosen = i == sector, isNow = part == now;
            float sx = cx + (slotX(i) - cx) * grow, sy = cy + (slotY(i) - cy) * grow;
            float r = slot * (chosen && there ? 1.14f : 1f) * grow;
            int a = there ? fade : Math.round(fade * .36f);
            fill.setColor(chosen && there ? 0xf05a4314 : 0xe61c1710);
            fill.setAlpha(Math.round((chosen && there ? 0xf0 : 0xe6) * a / 255f));
            c.drawCircle(sx, sy, r, fill);
            line.setStrokeWidth(Math.max(1.5f, r * (chosen ? .1f : .065f)));
            line.setColor(chosen && there ? 0xfff3c453 : isNow ? 0xffe2b54b : 0xff8a7444);
            line.setAlpha(a);
            c.drawCircle(sx, sy, r, line);
            pictogram(c, part, withArms, sx, sy, r * .62f, a);
            if (isNow) {  // (the part aimed at now: a gold point at the slot's top)
                fill.setColor(0xfff3c453);
                fill.setAlpha(a);
                c.drawCircle(sx, sy - r * 1.02f, Math.max(2f, r * .12f), fill);
            }
            text.setTextAlign(Paint.Align.CENTER);
            text.setTextSize(slot * .36f * grow);
            text.setFakeBoldText(chosen);
            text.setColor(0xe6f1e6c8);
            text.setAlpha(a);
            float ly = sy + r + slot * .44f * grow;
            if (i == 0) ly = sy - r - slot * .2f * grow;  // (the top one's name above it)
            text.setShadowLayer(slot * .08f, 0, 0, 0xff000000);
            c.drawText(name(part, withArms), sx, ly, text);
        }
        // the middle: what letting go there does, or the part under the finger
        fill.setColor(0xe6120f0a);
        fill.setAlpha(Math.round(0xe6 * t));
        c.drawCircle(cx, cy, slot * .95f * grow, fill);
        text.setTextSize(slot * .34f * grow);
        text.setFakeBoldText(true);
        text.setColor(0xfff3c453);
        text.setAlpha(fade);
        String middle = sector >= 0 ? name(ORDER[sector], withArms) : ZaxLang.t("Parte");
        c.drawText(middle, cx, cy + slot * .12f * grow, text);
        text.setShadowLayer(0, 0, 0, 0);
        text.setFakeBoldText(false);
        return t < 1f;
    }

    /** A part's pictogram of ours, in a box of half-side `h` around (x, y), cream strokes. */
    private void pictogram(Canvas c, int part, boolean arms, float x, float y, float h, int alpha) {
        line.setColor(0xfff1e6c8);
        line.setAlpha(alpha);
        line.setStrokeWidth(Math.max(1.5f, h * .16f));
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeJoin(Paint.Join.ROUND);
        path.reset();
        switch (part) {
            case HEAD:  // (a horned head in profile, its jaws open, its eye)
                move(x, y, h, -.7f, .05f);
                quad(x, y, h, -.55f, -.6f, .05f, -.5f);
                quad(x, y, h, .5f, -.42f, .88f, -.12f);
                line(x, y, h, .32f, .02f);
                line(x, y, h, .82f, .3f);
                quad(x, y, h, .25f, .62f, -.38f, .42f);
                path.close();
                move(x, y, h, -.42f, -.46f);
                quad(x, y, h, -.7f, -.62f, -.86f, -.9f);
                c.drawPath(path, line);
                fill.setColor(0xfff1e6c8);
                fill.setAlpha(alpha);
                c.drawCircle(x + .05f * h, y - .2f * h, h * .1f, fill);
                return;
            case TAIL:  // (a tail curling up to its point)
                move(x, y, h, -.82f, .55f);
                quad(x, y, h, .1f, .6f, .28f, -.05f);
                quad(x, y, h, .4f, -.48f, .84f, -.62f);
                move(x, y, h, .84f, -.62f);
                line(x, y, h, .62f, -.78f);
                move(x, y, h, .84f, -.62f);
                line(x, y, h, .74f, -.38f);
                break;
            case LIMB:
                if (arms) {  // (an arm and its three claws)
                    move(x, y, h, -.74f, -.66f);
                    line(x, y, h, -.1f, -.02f);
                    line(x, y, h, .36f, .18f);
                    move(x, y, h, .36f, .18f);
                    quad(x, y, h, .66f, .3f, .78f, .64f);
                    move(x, y, h, .36f, .18f);
                    quad(x, y, h, .5f, .46f, .46f, .8f);
                    move(x, y, h, .36f, .18f);
                    quad(x, y, h, .22f, .44f, .1f, .72f);
                } else {  // (a wing: its arm and fingers, the skin between them in scallops)
                    move(x, y, h, -.84f, .3f);
                    line(x, y, h, -.14f, -.58f);
                    line(x, y, h, .86f, -.42f);
                    move(x, y, h, -.14f, -.58f);
                    line(x, y, h, .08f, .52f);
                    move(x, y, h, -.14f, -.58f);
                    line(x, y, h, .52f, .3f);
                    move(x, y, h, -.84f, .3f);
                    quad(x, y, h, -.36f, .2f, .08f, .52f);
                    quad(x, y, h, .26f, .3f, .52f, .3f);
                    quad(x, y, h, .62f, -.06f, .86f, -.42f);
                }
                break;
            case LEGS:  // (a hind leg: thigh, shin, toes)
                move(x, y, h, -.28f, -.84f);
                quad(x, y, h, .3f, -.5f, .14f, -.08f);
                line(x, y, h, -.18f, .44f);
                move(x, y, h, -.18f, .44f);
                line(x, y, h, .46f, .74f);
                move(x, y, h, -.18f, .44f);
                line(x, y, h, .14f, .82f);
                move(x, y, h, -.18f, .44f);
                line(x, y, h, -.5f, .66f);
                break;
            default:  // (the body: its round and its middle)
                path.addOval(x - .8f * h, y - .48f * h, x + .8f * h, y + .48f * h, Path.Direction.CW);
                c.drawPath(path, line);
                fill.setColor(0xfff1e6c8);
                fill.setAlpha(alpha);
                c.drawCircle(x, y, h * .14f, fill);
                return;
        }
        c.drawPath(path, line);
    }

    private void move(float x, float y, float h, float u, float v) { path.moveTo(x + u * h, y + v * h); }
    private void line(float x, float y, float h, float u, float v) { path.lineTo(x + u * h, y + v * h); }
    private void quad(float x, float y, float h, float u1, float v1, float u2, float v2) {
        path.quadTo(x + u1 * h, y + v1 * h, x + u2 * h, y + v2 * h);
    }
}
