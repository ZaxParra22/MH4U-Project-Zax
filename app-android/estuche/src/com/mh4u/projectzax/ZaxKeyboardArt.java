// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.ColorFilter;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import java.util.HashMap;

/** Keyboard marks in the same angular monochrome vocabulary as the HUD. */
final class ZaxKeyboardArt extends Drawable {
    private static final HashMap<String,Path> MARKS=new HashMap<>();
    static {
        Path shift=mark("shift",4,12,12,4,20,12,15,12,15,19,9,19,9,12,4,12);
        Path locked=new Path(shift);line(locked,8,22,16,22);MARKS.put("shift_on",locked);
        Path erase=mark("backspace",2,12,8,5,21,5,21,19,8,19,2,12);
        line(erase,11,9,17,15);line(erase,17,9,11,15);
        mark("left",15,5,8,12,15,19);
        mark("right",9,5,16,12,9,19);
        mark("space",3,10,3,15,21,15,21,10);
        mark("accept",3,12,9,18,21,5);
        Path cancel=mark("cancel",10,4,3,10,10,16);
        line(cancel,4,10,14,10,19,13,19,19,14,21);
        Path numbers=mark("numbers",9,3,6,21);
        line(numbers,17,3,14,21);line(numbers,4,9,20,9);line(numbers,3,15,19,15);
        Path letters=mark("letters",4,20,11,4,13,4,20,20);line(letters,7,14,17,14);
        Path symbols=mark("symbols",4,9,9,5);line(symbols,4,9,9,13);line(symbols,15,10,20,14,15,18);
        Path accent=mark("accent",8,10,15,4);line(accent,6,17,18,17);MARKS.put("accents",accent);
    }
    private static Path mark(String name,float... xy){Path p=new Path();line(p,xy);MARKS.put(name,p);return p;}
    private static void line(Path p,float... xy){
        p.moveTo(xy[0],xy[1]);for(int i=2;i<xy.length;i+=2)p.lineTo(xy[i],xy[i+1]);
    }
    private final String id;
    private final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int size,color;
    private int alpha=255;
    ZaxKeyboardArt(String id,int color,int sizePx){
        this.id=id;this.color=color;size=sizePx;setBounds(0,0,size,size);
    }
    private static void render(Canvas c,String id,float x,float y,float size,Paint pen){
        Path path=MARKS.get(id);if(path==null)return;
        pen.setStyle(Paint.Style.STROKE);pen.setStrokeJoin(Paint.Join.ROUND);
        pen.setStrokeCap(Paint.Cap.ROUND);pen.setStrokeWidth(1.65f);
        int save=c.save();c.translate(x-size/2,y-size/2);c.scale(size/24,size/24);
        c.drawPath(path,pen);c.restoreToCount(save);
    }
    @Override public void draw(Canvas c){
        Rect r=getBounds();pen.setColor(color);pen.setAlpha(android.graphics.Color.alpha(color)*alpha/255);
        render(c,id,r.exactCenterX(),r.exactCenterY(),Math.min(r.width(),r.height()),pen);
    }
    @Override public int getIntrinsicWidth(){return size;}
    @Override public int getIntrinsicHeight(){return size;}
    @Override public void setAlpha(int a){alpha=a;invalidateSelf();}
    @Override public void setColorFilter(ColorFilter f){pen.setColorFilter(f);invalidateSelf();}
    @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
}
