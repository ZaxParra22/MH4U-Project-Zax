// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

/** Geometry of a control. Enlarging its touch target keeps the visible artwork anchored. */
final class ZaxTouchGeometry {
    private ZaxTouchGeometry() {}
    static int touchDiameter(int art, int percent) {
        return Math.round(art * (Math.max(100,Math.min(160,percent)) / 100f));
    }
    static float center(float wanted, float diameter, float span) {
        float radius = Math.min(diameter,span) * .5f;
        return Math.max(radius,Math.min(span-radius,wanted));
    }
    static int overlap(float[] hud, int w, int h, float cx, float cy, float radius, boolean hunt) {
        if (hud==null || (hud.length!=43 && hud.length!=64) || !(hud[0]>0) || w<=0 || h<=0) return -1;
        // The unified layout contains fixed aspect menus and fills the gameplay viewport.
        float scale = hunt ? Math.max(w/hud[0],h/240f) : Math.min(w/hud[0],h/240f);
        float ox=(w-hud[0]*scale)*.5f, oy=(h-240*scale)*.5f;
        for(int i=0;i<7;i++){
            int b=1+i*6;
            float left=ox+(hud[b]+hud[b+4])*scale, top=oy+(hud[b+1]+hud[b+5])*scale;
            float right=ox+(hud[b+2]+hud[b+4])*scale, bottom=oy+(hud[b+3]+hud[b+5])*scale;
            if(!(right>left && bottom>top))continue;
            if(cx+radius>left && cx-radius<right && cy+radius>top && cy-radius<bottom)return i;
        }
        return -1;
    }
}

