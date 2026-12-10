// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/** A row of the menu: a dark band, its corners straight (0.0.5c, Zax: «que no tenga borde ovalado, todo filo»), fading
 *  only a little at its right end so the game shows past it. The chosen row: darker, with a white bar at its left. */
final class ZaxMenuSurface extends Drawable {
    private final Paint paint = new Paint();
    private final Paint mark = new Paint();
    private final boolean active;
    private int alpha=255;
    ZaxMenuSurface(boolean active){ this.active=active; mark.setColor(0xffffffff); }
    @Override protected void onBoundsChange(Rect r){
        if(r.isEmpty())return;
        int dark=active?0xe0000000:0x8c000000;
        paint.setShader(new LinearGradient(r.left,0,r.right,0,
            new int[]{dark,dark,dark&0x00ffffff|((dark>>>24)/3<<24)},new float[]{0,.82f,1},Shader.TileMode.CLAMP));
    }
    @Override public void draw(Canvas c){
        Rect r=getBounds();paint.setAlpha(alpha);
        c.drawRect(r,paint);
        if(active){mark.setAlpha(alpha);c.drawRect(r.left,r.top,r.left+Math.max(3,r.height()/14f),r.bottom,mark);}
    }
    @Override public void setAlpha(int n){alpha=n;invalidateSelf();}
    @Override public void setColorFilter(ColorFilter f){paint.setColorFilter(f);invalidateSelf();}
    @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}

    /** (0.0.5c, C2) the description's column: an even dark pane with a thin white line down its left side. */
    static final class Pane extends Drawable {
        private final Paint fill=new Paint(),line=new Paint();
        Pane(){fill.setColor(0xa6000000);line.setColor(0x99ffffff);}
        @Override public void draw(Canvas c){Rect r=getBounds();c.drawRect(r,fill);c.drawRect(r.left,r.top,r.left+Math.max(1,r.height()/400f),r.bottom,line);}
        @Override public void setAlpha(int n){fill.setAlpha(n*0xa6/255);line.setAlpha(n*0x99/255);invalidateSelf();}
        @Override public void setColorFilter(ColorFilter f){fill.setColorFilter(f);line.setColorFilter(f);}
        @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    }
    /** (0.0.5c, C2) a subgroup's heading: its name over a thin straight line the column's width. */
    static final class Rule extends Drawable {
        private final Paint line=new Paint();
        Rule(){line.setColor(0x80ffffff);}
        @Override public void draw(Canvas c){Rect r=getBounds();c.drawRect(r.left,r.bottom-3,r.right,r.bottom-1.5f,line);}
        @Override public void setAlpha(int n){line.setAlpha(n/2);invalidateSelf();}
        @Override public void setColorFilter(ColorFilter f){line.setColorFilter(f);}
        @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    }
    /** (0.0.5c) a question's card: an even black box with a white edge, straight corners. */
    static final class Card extends Drawable {
        private final Paint fill=new Paint(),line=new Paint();
        Card(){fill.setColor(0xf2080808);line.setColor(0xffffffff);line.setStyle(Paint.Style.STROKE);line.setStrokeWidth(3);}
        @Override public void draw(Canvas c){Rect r=getBounds();c.drawRect(r,fill);c.drawRect(r.left+1.5f,r.top+1.5f,r.right-1.5f,r.bottom-1.5f,line);}
        @Override public void setAlpha(int n){fill.setAlpha(n);line.setAlpha(n);invalidateSelf();}
        @Override public void setColorFilter(ColorFilter f){fill.setColorFilter(f);line.setColorFilter(f);}
        @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    }
}
