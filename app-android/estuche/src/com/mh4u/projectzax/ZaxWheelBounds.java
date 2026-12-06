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
        int mw=landscape?Math.min(width,Math.max(Math.round(width*.78f),Math.min(Math.round(660*density),Math.round(width*.82f)))):width;
        int mh=Math.min(height,Math.max(Math.round(height*.55f),Math.min(Math.round(230*density),Math.round(height*.94f))));
        int mx=edge==LEFT?l:edge==RIGHT?l+width-mw:l+(width-mw)/2;
        int my=edge==0?t+height-mh:edge==RIGHT?t+(height-mh)/2:t;
        menu=new int[]{mx,my,mw,mh};
        edit=menu.clone();
    }
}
