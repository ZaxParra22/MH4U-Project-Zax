// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

/** Lays out one continuous menu surface inside the display's usable rectangle. */
final class ZaxWheelBounds {
    static final int LEFT = 1, RIGHT = 3;
    static final int DOCK_SCHEMA = 3;
    final int[] menu, edit;

    static int restoredEdge(int schema,int savedEdge) {
        return schema < DOCK_SCHEMA || savedEdge < 0 || savedEdge > RIGHT ? 2 : savedEdge;
    }

    ZaxWheelBounds(int w,int h,int edge,float density,int l,int t,int r,int b) {
        this(w,h,edge,density,l,t,r,b,false);
    }

    ZaxWheelBounds(int w,int h,int edge,float density,int l,int t,int r,int b,boolean editorOpen) {
        int width=Math.max(1,w-l-r),height=Math.max(1,h-t-b);
        boolean landscape=width>height;
        // (0.0.5c, Zax: «que nuestro menú se extienda hasta abajo, que muestre todo») the whole usable screen, any size
        int mw=width,mh=height;
        int mx=edge==LEFT?l:edge==RIGHT?l+width-mw:l+(width-mw)/2;
        int my=edge==0?t+height-mh:edge==RIGHT?t+(height-mh)/2:t;
        menu=new int[]{mx,my,mw,mh};
        edit=menu.clone();
    }
}
