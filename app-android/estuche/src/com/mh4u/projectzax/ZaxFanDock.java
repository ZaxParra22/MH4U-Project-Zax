// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

/** Four orientations of one semicircle, in physical screen axes (no rotated Views). */
final class ZaxFanDock {
    static int x(int edge,int u,int v,int span,int depth){
        switch(edge){case 1:return depth-v;case 2:return span-u;case 3:return v;default:return u;}
    }
    static int y(int edge,int u,int v,int span,int depth){
        switch(edge){case 1:return u;case 2:return depth-v;case 3:return span-u;default:return v;}
    }
    static float u(int edge,float x,float y,int span,int depth){
        switch(edge){case 1:return y;case 2:return span-x;case 3:return span-y;default:return x;}
    }
    static float v(int edge,float x,float y,int span,int depth){
        switch(edge){case 1:return depth-x;case 2:return depth-y;case 3:return x;default:return y;}
    }
    // Never place the gesture handle outside its measured host. Insets are physical pixels.
    static int handleStart(int edge,int width,int height,int w,int h,int inset,boolean horizontal){
        int extent=horizontal?width:height, handle=horizontal?w:h;
        int max=Math.max(0,extent-handle);
        boolean low=horizontal?edge==1:edge==2,high=horizontal?edge==3:edge==0;
        return low?Math.min(max,inset):high?Math.max(0,max-inset):max/2;
    }
}
