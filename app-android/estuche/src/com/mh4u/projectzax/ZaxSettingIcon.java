// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import java.util.HashMap;
import java.util.Map;

/** Hunter-guild menu stamps. Coordinates are on the same 24-unit grid for both themes. */
final class ZaxSettingIcon extends Drawable {
    private static final class Stamp {
        final Path silhouette, cuts;
        Stamp(String ink, String engraving) {
            silhouette = contours(ink);
            silhouette.setFillType(Path.FillType.EVEN_ODD);
            cuts = contours(engraving);
        }
    }

    private static final Map<String, Stamp> CATALOG = new HashMap<>();
    private static final ThreadLocal<Paint> PAINT = new ThreadLocal<Paint>() {
        @Override protected Paint initialValue() {
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setStrokeWidth(1.55f);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeJoin(Paint.Join.ROUND);
            return p;
        }
    };
    private final String key;
    private final int tint, size;
    private int alpha = 255;
    private ColorFilter filter;

    ZaxSettingIcon(String key, int tint, int sizePx) {
        this.key = key;
        this.tint = tint;
        this.size = sizePx;
        setBounds(0, 0, size, size);
    }

    // Each slash begins a contour; z closes it. Inner contours knock out solid ink.
    private static Path contours(String specification) {
        Path path = new Path();
        if (specification.isEmpty()) return path;
        boolean start = true;
        for (String part : specification.split(" ")) {
            if (part.equals("/")) { start = true; continue; }
            if (part.equals("z")) { path.close(); start = true; continue; }
            int comma = part.indexOf(',');
            float x = Float.parseFloat(part.substring(0, comma));
            float y = Float.parseFloat(part.substring(comma + 1));
            if (start) path.moveTo(x, y);
            else path.lineTo(x, y);
            start = false;
        }
        return path;
    }

    private static void add(String key, String silhouette, String engraving) {
        CATALOG.put(key, new Stamp(silhouette, engraving));
    }

    static {

        // Categorías
        add("controls", "2,15 5,12 8,14 8,9 12,7 14,10 16,8 18,11 20,10 22,14 19,18 14,21 8,20 z", "4,9 7,5 11,4 / 16,5 19,3 21,6 / 12,13 13,16 16,14");
        add("graphics", "2,18 7,14 9,15 15,8 17,11 21,8 19,15 13,19 8,18 4,21 z / 7,9 9,4 11,8 9,10 z", "14,6 17,3 18,6 / 12,20 17,19 21,16");
        add("hud", "2,4 10,4 8,7 5,7 5,11 2,13 z / 22,20 14,20 16,17 19,17 19,13 22,11 z / 8,12 12,8 16,12 12,16 z", "14,4 20,4 22,6 / 10,20 4,20 2,18");
        add("camera", "2,13 5,8 13,5 21,7 17,8 9,9 5,13 10,16 16,14 20,11 18,15 11,19 6,18 z / 10,12 13,9 15,11 12,15 z", "15,5 18,3 21,4");
        add("image", "2,17 7,11 11,14 15,9 22,17 18,17 15,13 11,17 7,14 5,17 z / 6,6 9,3 12,6 9,9 z", "3,19 5,21 20,21 22,19");
        add("sound", "3,14 6,14 10,12 14,7 15,3 18,3 20,8 21,11 18,14 14,15 10,18 6,19 3,17 z", "4,12 3,16 / 13,9 16,13 / 20,4 22,3 / 17,18 20,17 22,15");
        add("network", "2,17 6,10 9,15 8,17 z / 12,16 16,9 20,16 18,18 z / 5,20 8,18 13,20 18,19 21,21 13,22 z", "5,7 8,5 11,6 / 13,5 16,3 20,5");

        // Field equipment and display settings. The marks stay legible on both the olive focus and the dark rows.
        add("mods","2,8 12,3 22,8 12,13 z / 3,11 12,16 21,11 21,14 12,19 3,14 z","4,17 12,21 20,17 / 9,7 12,6 15,7");
        add("scale","2,3 13,3 10,6 5,6 5,11 2,14 z / 22,21 11,21 14,18 19,18 19,13 22,10 z","5,18 18,5 / 13,5 18,5 18,10");
        add("sharpness","2,18 7,5 11,15 15,2 22,20 18,20 15,10 11,22 7,12 5,19 z","");
        add("edges","2,18 6,18 6,14 10,14 10,10 14,10 14,6 18,6 18,2 21,2 21,8 16,8 16,12 12,12 12,16 8,16 8,21 2,21 z","14,19 20,13");
        // (0.4.52) «Pulido de bordes»: the stair of "edges" turned into a clean blade, the steps it takes away beside it
        // (0.2.0-beta) «Reconstrucción de bordes»: the steps of a low resolution and, over them, the clean line they become
        add("edge_rebuild","2,21 2,17 7,17 7,12 12,12 12,7 17,7 17,2 21,2 21,21 z","1,15 15,1");
        add("edge_polish","2,18 18,2 21,2 21,8 8,21 2,21 z","13,20 16,20 16,17 19,17 19,14 22,14");
        add("dither","2,4 7,4 7,9 2,9 z / 10,4 15,4 15,9 10,9 z / 6,10 11,10 11,15 6,15 z / 14,10 19,10 19,15 14,15 z / 3,16 8,16 8,21 3,21 z / 11,16 16,16 16,21 11,21 z","18,4 21,4 / 19,18 22,18");
        add("stereo","1,8 5,5 19,5 23,8 21,16 16,18 12,13 8,18 3,16 z / 4,9 9,8 8,13 5,14 z / 15,8 20,9 19,14 16,13 z","7,20 10,18 / 17,20 14,18");
        add("wave","2,13 6,13 9,5 12,16 15,9 17,13 22,13 22,15 16,15 15,13 12,21 9,11 7,15 2,15 z","3,4 6,4 / 17,20 21,20");
        add("lock","4,10 7,10 7,6 10,3 14,3 17,6 17,10 20,10 20,19 12,22 4,19 z / 9,10 15,10 15,7 13,5 11,5 9,7 z / 11,13 13,13 13,17 11,17 z","");
        add("calibration","2,5 22,5 22,19 2,19 z / 4,7 20,7 20,17 4,17 z / 5,8 8,8 8,16 5,16 z / 9,10 12,8 12,16 9,16 z / 13,13 16,8 16,16 13,16 z","5,21 19,21");
        // Características
        add("lighting", "8,4 15,4 17,7 16,16 12,19 7,16 6,8 z / 9,8 10,14 12,16 14,13 14,8 z / 7,20 17,20 15,22 9,22 z", "10,4 10,2 14,2 14,4 / 3,10 2,11 / 20,9 22,8");
        add("motion", "2,14 7,13 13,8 18,4 16,10 11,14 8,15 z / 8,19 14,15 18,11 22,9 19,15 14,19 z", "2,9 7,8 / 3,20 6,19");
        add("textures", "3,7 9,4 15,7 9,12 z / 10,13 16,8 22,11 16,16 z / 4,15 8,12 14,17 9,21 z", "4,9 3,12 6,14 / 16,18 20,16 21,13");
        add("movement", "3,16 5,11 8,10 10,14 9,18 5,21 z / 13,10 14,6 17,4 20,7 19,12 16,15 z", "4,8 6,6 / 8,8 10,7 / 15,3 16,2 / 20,4 21,3");
        add("keyboard", "2,8 6,4 19,4 22,7 22,16 19,19 5,19 2,16 z / 4,9 7,6 18,6 20,8 20,15 18,17 6,17 4,15 z", "7,10 8,10 / 11,10 12,10 / 15,10 17,10 / 8,14 16,14");
        add("buttons", "2,12 7,7 12,12 7,17 z / 9,6 13,2 17,6 13,10 z / 14,13 18,9 22,13 18,17 z / 9,18 13,14 17,18 13,22 z", "5,12 7,10");
        add("map", "2,6 8,3 15,6 22,3 21,18 15,21 8,18 2,21 z / 4,8 4,17 8,15 15,18 19,16 20,7 15,9 8,6 z", "8,7 8,14 / 15,10 15,16 / 10,12 12,10 13,12");
        add("indicators", "2,7 6,4 22,4 19,8 6,8 3,10 z / 3,12 7,10 18,10 15,14 7,14 4,16 z / 4,18 8,16 14,16 11,20 6,20 z", "");
        add("target", "2,5 9,5 7,8 4,8 4,11 2,13 z / 22,19 15,19 17,16 20,16 20,13 22,11 z / 7,12 12,8 17,12 12,16 z", "10,4 13,2 15,4 / 12,10 12,14 / 9,20 11,22 14,20");
        // (0.4.40) the mod's panel (Ajustes › Mods › Gestionar mods) and its rows: the falling star, the hunter
        // kicking, the item wheel, the world map's compass. Approved by Zax (docs/propuestas/2026-11-24-botones-mods-2b.png)
        add("mods_star", "15,2 17,7 22,8 18,11 19,16 15,13 11,16 12,11 8,8 13,7 z / 13,9 15,8 17,9 16,11 14,11 z / 9,13 11,15 4,22 2,21 z", "3,15 7,11 / 7,21 12,17");
        add("kick", "3.5,2.5 7.5,1.5 8.5,5.5 4.5,6.5 z / 2.5,8.5 7,7 10.5,12.5 6.5,14.5 z / 11.2,12.4 16,10 16.8,12.5 12,15.2 z / 16.6,7.4 19.6,6.4 20.8,12.8 17.6,13.4 z / 7.5,15.6 10.6,14.6 11.4,18.6 9.8,20.2 7.4,19.6 z / 4.6,21.2 9.8,20.8 10.4,23 4,23 z", "8,7.8 11,8.6 12,6 / 3,9.5 1.6,12 / 21.6,5 23,3.4 / 22.4,9.6 23.4,9.6 / 13,21.6 17,19.4 19.6,16");
        add("wheel", "12,1 15,4 12,7 9,4 z / 12,2.8 13.2,4 12,5.2 10.8,4 z / 18.9,6 20.9,8 18.9,10 16.9,8 z / 18.9,14 20.9,16 18.9,18 16.9,16 z / 12,18 14,20 12,22 10,20 z / 5.1,14 7.1,16 5.1,18 3.1,16 z / 5.1,6 7.1,8 5.1,10 3.1,8 z / 12,8.6 15,15.4 12,13.6 9,15.4 z", "");
        add("compass", "12,1 14,10 23,12 14,14 12,23 10,14 1,12 10,10 z / 12,9.6 14.4,12 12,14.4 9.6,12 z", "5,5 7,7 / 19,5 17,7 / 5,19 7,17 / 19,19 17,17");
        // (0.4.44) the mod's features in the port's own code, its rows (Zax approved docs/propuestas/2026-11-24-mods-iconos.png):
        // holding to gather again, the fast conversation, the smooth camera, the horn's songs, the intro skipped, the
        // the weapon's sharpness, the weapon tree, layered gear and the rare materials' exchange
        add("gather_hold", "11.2,22 11.2,15.2 7.4,14.6 4.6,12 4.4,8.6 8.2,9.2 11.2,12 11.6,9.6 13.6,6.8 17.6,5.2 19.4,5.6 18.8,9.4 16.4,12.2 12.8,13.4 12.8,22 z", "2.4,17.6 1.6,13 2.6,8.2 5.2,4.6 9,2.4 / 9,2.4 7,1.2 / 9,2.4 7.8,4.4 / 21.6,10.6 22.4,15 21,19.4 17.8,22.2 / 17.8,22.2 19.8,23.2 / 17.8,22.2 18.8,20.2");
        add("talk_fast", "3,4 21,4 21,16 10,16 5.5,20.5 6.5,16 3,16 z / 7,6.6 9.6,6.6 12.4,10 9.6,13.4 7,13.4 9.8,10 z / 12,6.6 14.6,6.6 17.4,10 14.6,13.4 12,13.4 14.8,10 z", "");
        add("smooth_camera", "4,9 8.5,9 10,6.8 14,6.8 15.5,9 20,9 20,19 4,19 z / 12,10.8 14.6,12 15.4,14 14.6,16 12,17.2 9.4,16 8.6,14 9.4,12 z", "2.2,5.6 6,3 11,1.8 / 21.8,5.6 18,3 13,1.8 / 11,1.8 9.2,0.8 / 13,1.8 14.8,0.8");
        // (0.0.7 prueba 427) «Salir»: a door with an arrow out; «Reiniciar»: a turning arrow
        add("exit", "3,3 13,3 13,7 10,7 10,6 6,6 6,18 10,18 10,17 13,17 13,21 3,21 z", "15,8 21,12 15,16 15,13.5 9,13.5 9,10.5 15,10.5 z");
        add("restart", "12,3 12,1 17,5 12,9 12,6 8,7.5 6,12 8,16.5 12,18 16,16.5 18,12 21,12 19,18 12,21 5,18 3,12 5,6 z", "");
        // (0.0.7 prueba 404) «Primera persona»: an eye (its pupil filled, its lids drawn)
        add("first_person", "12,8.6 15.4,12 12,15.4 8.6,12 z", "2,12 6,7.5 12,5.5 18,7.5 22,12 / 2,12 6,16.5 12,18.5 18,16.5 22,12");
        add("horn_songs", "4.2,17 7.4,15.8 9,17.6 6.6,20.4 3.4,19.8 z / 15.2,15 18.4,13.8 20,15.6 17.6,18.4 14.4,17.8 z / 7.6,5.4 19.6,2 19.6,5.4 7.6,8.8 z", "8.3,17.4 8.3,7 / 19.3,15.4 19.3,4");
        add("skip_intro", "2,6 6.5,6 12,12 6.5,18 2,18 7.5,12 z / 9.5,6 14,6 19.5,12 14,18 9.5,18 15,12 z / 19,5 22,5 22,19 19,19 z", "");
        // (0.4.59) «Barras vivas»: two strands crossing up to a seed of fire, and under them a stream that thickens to its lance
        add("vitals_bars", "17.6,5.2 20,7.6 17.6,10 15.2,7.6 z / 2.6,15.6 18.2,14.8 18.2,17.2 2.6,16.4 z / 19.6,12.4 20.6,16 19.6,19.6 18.6,16 z", "2.6,7.6 5.4,4.8 8.6,7.6 11.6,10.4 14.6,7.6 / 2.6,7.6 5.4,10.4 8.6,7.6 11.6,4.8 14.6,7.6");
        // (0.2.0-beta) «Barra de objetos»: the item box with its point, a neighbour on each side, the strip under them
        // and a chevron at each end
        add("xx_items", "8,3 16,3 16,13 13.4,13 12,15.4 10.6,13 8,13 z / 9.6,4.6 14.4,4.6 14.4,11.4 9.6,11.4 z / 3,6.6 6.2,6.6 6.2,9.8 3,9.8 z / 17.8,6.6 21,6.6 21,9.8 17.8,9.8 z / 2.4,17.4 21.6,17.4 21.6,19.6 2.4,19.6 z", "11,6.2 13,6.2 / 12,6.2 12,7.6 / 10.8,10.2 13.2,10.2 13.2,8.2 10.8,8.2 10.8,10.2 / 1.6,6.6 0.6,8.2 1.6,9.8 / 22.4,6.6 23.4,8.2 22.4,9.8");
        // (0.2.0-beta) «Menú radial»: a ring of eight, the top one in gold corners with the beam from the centre
        add("xx_wheel", "12,1.4 14.2,3.6 12,5.8 9.8,3.6 z / 18.4,4.6 20,6.2 18.4,7.8 16.8,6.2 z / 21,10.4 22.6,12 21,13.6 19.4,12 z / 18.4,16.2 20,17.8 18.4,19.4 16.8,17.8 z / 12,19.4 13.6,21 12,22.6 10.4,21 z / 5.6,16.2 7.2,17.8 5.6,19.4 4,17.8 z / 3,10.4 4.6,12 3,13.6 1.4,12 z / 5.6,4.6 7.2,6.2 5.6,7.8 4,6.2 z / 12,9.6 14.4,12 12,14.4 9.6,12 z", "8.6,1.6 8.6,0.6 9.6,0.6 / 14.4,0.6 15.4,0.6 15.4,1.6 / 12,9.6 12,6.4");
        add("weapon_sharpness", "3,10 9,10 9,14 3,14 z / 10.2,10 14.6,10 14.6,14 10.2,14 z / 15.8,10 18.4,10 18.4,14 15.8,14 z / 19.6,10 20.6,10 20.6,14 19.6,14 z", "1.6,8.2 22.4,8.2 22.4,15.8 1.6,15.8 1.6,8.2");
        add("layered_gear", "2.4,9 6.4,6.8 8.2,7.2 9.8,10 11.4,7.2 13.2,6.8 17.2,9 18.2,13.4 15.2,14.2 15,18 13.8,21.2 9.8,22.6 5.8,21.2 4.6,18 4.4,14.2 1.4,13.4 z", "9.6,3.4 13.6,1.4 15.4,1.8 17.4,4.6 / 17.4,4.6 18.8,1.8 20.6,1.4 22.8,3.2 23.4,8.6 21,9.4 20.6,13 19.4,16");
        add("rare_exchange", "7.6,9 10.2,6 13.8,6 16.4,9 12,17 z / 9.4,9.6 14.6,9.6 12,14 z", "4,15 3.2,11 5,6.6 8.4,4.2 / 8.4,4.2 6.4,3 / 8.4,4.2 7.4,6.4 / 20,9 20.8,13 19,17.4 15.6,19.8 / 15.6,19.8 17.6,21 / 15.6,19.8 16.6,17.6");
        // (0.4.46) Menú › Funciones, its section (Zax approved docs/propuestas/2026-11-24-funciones-menu.png): a toothed
        // wheel with a spark cut through it, the port's own functions
        add("functions", "12,1 14.5,5 19,4 19,9 23,12 19,15 19,20 14.5,19 12,23 9.5,19 5,20 5,15 1,12 5,9 5,4 9.5,5 z / 13.4,5.6 8.6,13.2 11.6,13.2 10.4,18.4 15.4,10.6 12.4,10.6 z", "");
        add("screen", "2,5 19,5 22,8 22,17 19,20 2,20 z / 5,8 18,8 19,9 19,16 17,17 5,17 z", "7,15 12,10 / 12,15 15,12");
        add("mix", "4,11 8,8 10,10 7,14 z / 10,17 14,14 17,16 14,20 z / 16,7 19,4 22,6 19,10 z", "6,4 6,8 / 6,16 6,20 / 13,4 13,13 / 13,21 13,22 / 19,12 19,20");
        add("connectivity", "2,13 7,8 10,11 6,15 9,18 13,14 15,16 9,22 z / 10,8 16,2 22,8 16,14 14,12 18,8 16,6 12,10 z", "9,14 14,9");

        // Ajustes
        add("shadows", "3,17 10,3 16,16 12,18 10,9 6,16 z / 7,19 15,17 22,19 17,21 z", "14,6 16,4");
        add("bloom", "2,13 9,10 12,2 14,9 21,11 15,14 12,22 10,15 z / 17,4 19,2 20,4 19,6 z", "4,5 6,7 / 18,17 21,19");
        add("haze", "2,17 7,15 11,16 16,14 22,16 17,17 11,19 6,18 2,20 z", "5,13 8,10 6,7 9,4 / 12,13 15,10 13,7 16,4 / 18,13 21,10 20,8");
        add("ambient_light", "3,17 7,11 13,8 18,11 22,17 17,16 14,12 10,12 7,16 z / 6,20 12,18 18,20 12,22 z", "5,7 3,5 / 11,6 11,2 / 17,6 19,3");
        add("stick_mode", "6,7 11,3 16,6 16,9 12,12 9,11 z / 3,17 8,15 13,16 19,14 22,17 18,20 7,21 2,19 z", "11,11 13,16");
        add("dead_zone", "2,12 7,5 14,3 21,9 22,13 17,19 11,21 4,17 z / 5,12 9,7 14,6 18,10 19,13 15,17 11,18 7,16 z / 9,12 12,9 15,12 12,15 z", "");
        // (0.2.0-beta) «Botones vivos»: a combat key with its badge, and inside it the turn of a key that becomes another
        add("live_buttons", "12,3.4 16.6,4.9 19.6,8.6 20.4,12.6 19,16.8 15.6,19.8 12,20.6 8.4,19.8 5,16.8 3.6,12.6 4.4,8.6 7.4,4.9 z / 17.4,1.2 22.8,1.2 22.8,6.6 17.4,6.6 z",
            "8.4,13.6 8.4,10.8 10.2,8.8 13.4,8.4 15.4,10.2 15.6,13 14,15.2 / 14,15.2 14.4,12.6 / 14,15.2 11.4,14.9");
        // (0.2.0-beta 122) «Ataques»: a great sword's blade across, its guard, and the three marks of a chain beside it
        add("attacks", "3,19.6 14.2,8.4 16.4,10.6 5.2,21.8 z / 13,6.2 18.6,11.8 20,10.4 14.4,4.8 z", "16.8,3.6 20.4,7.2 / 18.4,14 21.4,17 / 15.4,16.6 18,19.2 / 6,5 9,8");
        add("edit_hud", "4,18 6,13 16,3 20,7 10,17 z / 4,19 9,18 6,21 3,21 z", "3,10 3,4 9,4 / 14,20 20,20 20,14 / 13,7 17,11");
        add("button_scale", "2,14 7,9 12,14 7,19 z / 12,9 19,2 22,2 22,10 19,8 16,12 z", "11,17 15,21 21,15");
        add("button_opacity", "3,15 10,4 16,14 16,17 11,21 6,20 z / 5,15 10,8 10,18 7,18 z", "15,4 21,12 21,16 18,19");
        add("original_panel", "2,4 20,4 22,6 22,13 2,13 z / 5,6 5,10 19,10 19,6 z / 7,15 18,15 20,18 16,21 6,21 z", "9,18 15,18");
        add("credits", "3,4 8,4 12,7 16,4 21,4 21,18 16,18 12,21 8,18 3,18 z / 5,7 5,16 9,16 11,18 11,9 8,7 z / 14,9 14,17 16,15 19,15 19,7 17,7 z", "");
        add("fov", "2,12 20,3 17,9 9,12 18,16 21,21 z / 10,12 14,10 16,12 14,14 z", "20,9 22,12 20,15");
        add("motion_blur", "9,13 15,5 22,9 16,18 12,18 z / 3,18 9,17 7,20 2,21 z", "3,7 11,6 / 2,12 7,11");
        add("depth_of_field", "2,15 6,9 12,9 16,15 12,21 6,21 z / 5,15 8,12 11,12 13,15 11,18 8,18 z / 14,6 17,3 21,4 22,8 20,10 17,10 z", "17,14 21,14 / 19,12 19,16");
        add("radial_blur", "9,12 12,8 16,12 12,16 z / 2,4 8,7 7,9 z / 15,7 21,2 18,9 z / 16,16 22,19 20,21 z / 2,21 6,15 8,17 z", "");
        add("brightness", "6,13 9,8 14,7 18,12 15,17 10,18 z", "4,4 6,6 / 11,2 11,5 / 20,5 18,7 / 19,12 22,12 / 18,18 20,20 / 12,20 12,22 / 4,19 6,17 / 2,12 4,12");
        add("contrast", "2,12 6,5 12,2 19,6 22,12 18,19 12,22 5,18 z / 12,5 8,7 5,12 7,16 12,19 z", "");
        add("saturation", "3,13 7,5 11,12 9,15 5,16 z / 11,8 15,2 19,9 16,12 13,12 z / 11,17 17,10 21,16 18,21 13,21 z", "5,19 8,18");
        add("volume", "2,14 8,13 15,6 16,3 19,4 21,12 18,14 14,14 9,18 5,19 2,17 z", "13,9 15,12 / 19,17 21,15 / 16,20 19,19");
        add("reverb", "2,12 7,6 8,16 6,18 z / 9,10 13,7 16,11 15,15 11,17 12,13 z", "15,4 20,7 22,12 20,17 15,20");
        add("hud_edges", "3,3 10,3 8,6 6,6 6,9 3,11 z / 21,21 14,21 16,18 18,18 18,15 21,13 z / 8,13 11,10 15,9 14,13 11,16 z", "15,4 20,4 20,8 / 4,15 4,20 9,20");
        add("monsters_on_map", "2,9 5,4 6,9 10,7 13,2 14,8 19,5 21,9 18,15 14,17 12,21 9,17 5,16 z / 5,11 10,12 9,14 7,14 z / 14,11 18,9 17,12 14,14 z", "");
        add("hud_map_x", "3,5 9,3 15,5 21,3 20,11 15,14 9,12 3,14 z / 5,7 5,11 9,9 14,11 18,9 18,6 14,8 9,6 z", "2,19 21,19 / 6,16 2,19 6,22 / 18,16 22,19 18,22");
        add("hud_map_y", "2,6 7,3 11,5 15,3 14,17 10,20 6,18 2,20 z / 4,8 4,16 6,15 10,17 12,15 13,7 10,8 7,6 z", "20,3 20,21 / 17,6 20,3 23,6 / 17,18 20,21 23,18");
        add("hud_bars_x", "2,7 6,3 21,3 18,7 z / 3,12 7,9 17,9 14,13 z", "2,19 22,19 / 6,16 2,19 6,22 / 18,16 22,19 18,22");
        add("hud_bars_y", "2,7 5,3 15,3 12,7 z / 2,13 5,9 13,9 10,13 z", "20,3 20,21 / 17,6 20,3 23,6 / 17,18 20,21 23,18");
        add("clean_view", "2,13 6,7 12,5 17,6 14,9 10,9 5,13 8,15 6,17 z / 9,18 17,10 22,7 19,13 12,20 8,22 z", "17,17 21,13");
        add("frame_pacing", "2,17 5,12 8,12 10,15 14,5 17,4 18,11 22,10 21,14 16,15 15,11 11,21 8,21 6,17 z", "");
        add("bars", "2,5 5,3 22,3 18,8 4,8 z / 2,11 16,11 12,15 3,15 z / 3,18 10,18 7,21 3,21 z", "7,5 17,5");
        add("colour", "3,17 10,3 14,8 10,16 6,19 z / 11,16 16,7 21,13 18,18 12,21 z", "6,21 9,19");
        add("inventory", "2,7 12,3 22,7 22,16 13,21 2,17 z / 5,9 5,15 11,17 11,12 z / 14,12 14,17 19,14 19,10 z", "8,6 16,9");
        add("encuadre", "2,4 10,4 8,7 5,7 5,10 2,12 z / 22,4 15,4 17,7 19,7 19,11 22,9 z / 2,20 2,15 5,13 5,17 10,17 8,20 z / 22,20 14,20 16,17 19,17 19,14 22,12 z", "9,12 15,12 / 12,9 12,15");
        add("info", "5,2 18,2 20,5 20,20 16,18 12,22 8,19 4,20 4,5 z / 7,6 8,4 16,4 17,6 17,16 15,15 12,18 9,16 7,16 z", "9,8 15,8 / 9,11 14,11");
        add("textures_hd", "2,9 12,3 22,9 12,15 z / 6,9 12,12 18,9 12,6 z / 2,14 5,12 12,16 19,12 22,14 12,20 z", "4,18 12,22 20,18");
        add("keyboard_preview", "2,7 6,3 19,3 21,6 21,11 18,9 18,7 17,6 7,6 5,8 5,16 10,16 11,19 4,19 2,17 z / 13,10 22,16 13,22 z", "7,9 9,9 / 12,9 14,9 / 7,13 10,13");
        add("category", "2,12 9,3 12,4 7,11 12,17 10,21 z / 11,12 16,6 21,11 17,17 z", "");
        add("subgroup", "2,6 6,2 10,6 6,10 z / 14,12 18,8 22,12 18,16 z / 5,19 9,15 13,19 9,23 z", "6,10 6,12 14,12 / 6,13 6,16");
        add("setting", "3,15 11,10 13,4 18,2 16,7 18,9 22,7 21,12 15,15 7,21 3,20 z / 5,17 7,16 8,18 6,19 z", "");

        // Referencias
        add("temperature", "6,15 9,12 9,4 12,2 15,4 15,12 18,15 18,19 14,22 10,22 6,19 z / 10,16 12,14 14,16 14,18 12,19 10,18 z", "18,5 21,5 / 18,8 20,8");
        add("vibration", "7,7 15,4 18,16 10,19 z / 10,9 13,8 15,14 12,15 z", "3,8 2,11 4,16 / 4,5 5,3 / 20,6 22,11 21,15");
        add("battery", "2,7 16,5 18,7 20,7 22,12 21,15 18,15 17,17 5,20 z / 5,9 7,17 15,15 16,9 14,8 z / 8,10 12,9 11,12 14,12 9,16 10,13 z", "");
        add("weapon", "3,3 13,8 16,13 14,15 10,14 5,8 z / 10,18 17,11 20,12 16,16 21,20 19,22 14,17 12,20 z", "");
        add("folder", "2,6 8,4 12,7 20,7 21,11 15,11 12,9 4,10 z / 2,12 11,10 14,12 22,11 19,19 5,21 z", "6,17 10,16");
        add("clock", "4,4 18,3 20,5 17,10 14,12 18,15 20,20 18,21 4,21 6,16 10,12 6,9 z / 7,6 9,8 12,10 15,7 16,6 z / 9,17 7,19 16,18 12,15 z", "");
        add("gyro", "9,10 12,7 15,10 13,15 10,15 z", "2,14 4,10 10,5 16,3 20,4 21,7 / 3,18 8,20 15,17 21,11 / 8,3 6,7 / 16,20 15,22");
        add("chat", "2,7 6,3 19,3 22,6 22,14 18,17 11,17 5,22 5,17 2,15 z / 5,8 5,13 8,15 8,17 11,14 17,14 19,12 19,7 17,6 7,6 z", "8,10 10,10 / 13,10 16,10");
        add("pause", "4,5 10,3 10,18 5,21 z / 14,5 20,3 20,18 15,21 z", "");

        // Navegación
        add("prev", "2,12 12,3 15,3 9,11 21,9 18,14 9,14 14,21 10,20 z", "");
        add("next", "22,12 12,3 9,3 15,11 3,9 6,14 15,14 10,21 14,20 z", "");
        add("up", "12,2 21,12 21,15 14,9 15,21 10,18 10,9 3,14 4,10 z", "");
        add("down", "12,22 21,12 21,9 14,15 15,3 10,6 10,15 3,10 4,14 z", "");
        add("close", "3,5 5,3 12,9 18,3 21,4 15,12 21,18 19,21 12,15 5,21 3,19 9,12 z", "");
        add("more", "2,12 5,8 8,12 5,15 z / 9,12 12,8 15,12 12,15 z / 16,12 19,8 22,12 19,15 z", "");
        add("confirm", "2,12 5,9 10,14 18,5 22,3 20,9 11,21 8,20 z", "");
        add("back", "2,11 11,3 10,8 17,8 21,12 21,17 17,21 12,21 16,17 17,14 15,12 10,12 11,17 z", "");
        add("undo", "2,11 9,3 9,7 16,6 21,10 22,16 18,21 12,22 16,18 18,15 17,12 14,10 9,11 9,15 z", "");
        add("preview", "2,5 7,4 7,7 5,7 5,17 7,17 7,20 2,19 z / 9,5 21,12 9,20 z / 12,10 12,15 16,12 z", "");
        add("fallback", "3,5 7,2 18,2 21,5 21,17 12,22 3,17 z / 6,7 8,5 17,5 18,7 18,15 12,19 6,15 z / 9,12 12,8 15,12 12,16 z", "");
    }

    static void drawAt(Canvas canvas, String key, float x, float y, float size, int tint) {
        render(canvas, key, x, y, size, tint, 255, null);
    }

    private static void render(Canvas canvas, String key, float x, float y, float size,
                               int tint, int alpha, ColorFilter filter) {
        if (size <= 0) return;
        Stamp stamp = CATALOG.get(key);
        if (stamp == null) stamp = CATALOG.get("fallback");
        Paint paint = PAINT.get();
        paint.setColor(tint);
        paint.setAlpha(Color.alpha(tint) * alpha / 255);
        paint.setColorFilter(filter);
        int saved = canvas.save();
        canvas.translate(x - size / 2, y - size / 2);
        canvas.scale(size / 24f, size / 24f);
        paint.setStyle(Paint.Style.FILL);
        canvas.drawPath(stamp.silhouette, paint);
        paint.setStyle(Paint.Style.STROKE);
        canvas.drawPath(stamp.cuts, paint);
        canvas.restoreToCount(saved);
    }

    @Override public void draw(Canvas canvas) {
        Rect b = getBounds();
        render(canvas, key, b.exactCenterX(), b.exactCenterY(), Math.min(b.width(), b.height()), tint, alpha, filter);
    }
    @Override public int getIntrinsicWidth() { return size; }
    @Override public int getIntrinsicHeight() { return size; }
    @Override public void setAlpha(int value) { alpha = value; invalidateSelf(); }
    @Override public void setColorFilter(ColorFilter value) { filter = value; invalidateSelf(); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}