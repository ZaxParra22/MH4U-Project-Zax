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
