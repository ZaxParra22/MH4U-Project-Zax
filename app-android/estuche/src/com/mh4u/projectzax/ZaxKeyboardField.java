// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.graphics.*;
import android.graphics.drawable.Drawable;

/** Recess for the edited name. Kept independent of the surrounding bone plaque. */
final class ZaxKeyboardField extends Drawable {
    private final boolean light;
    private final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path bevel=new Path();
    private boolean focus;
    private int alpha=255;
    ZaxKeyboardField(boolean light){this.light=light;}
    @Override public boolean isStateful(){return true;}
    @Override protected boolean onStateChange(int[] states){
        boolean focused=false;
        for(int state:states)focused|=state==android.R.attr.state_focused||state==android.R.attr.state_pressed;
        if(focus==focused)return false;focus=focused;invalidateSelf();return true;
    }
    private void color(int c){pen.setColor(c);pen.setAlpha(Color.alpha(c)*alpha/255);}
    @Override public void draw(Canvas c){
        Rect b=getBounds();if(b.isEmpty())return;
        float u=Math.min(b.width(),b.height()),edge=Math.max(1f,u*.019f);
        float l=b.left+edge,t=b.top+edge,r=b.right-edge,d=b.bottom-edge,k=Math.min(u*.16f,14f);
        ZaxKeyboardSurface.cut(bevel,l,t,r,d,k);
        pen.setStyle(Paint.Style.FILL);color(light?0xdbfbf3dd:0xcf171d1c);c.drawPath(bevel,pen);
        pen.setStyle(Paint.Style.STROKE);pen.setStrokeWidth(focus?edge*1.8f:edge);
        color(light?0xff79694f:0xffa2987e);c.drawPath(bevel,pen);
        bevel.reset();bevel.moveTo(l+2*edge,t+k);bevel.lineTo(l+k,t+2*edge);
        bevel.lineTo(r-k,t+2*edge);color(light?0xffb4a07e:0xff0e1211);c.drawPath(bevel,pen);
        bevel.reset();bevel.moveTo(l+k,d-2*edge);bevel.lineTo(r-k,d-2*edge);bevel.lineTo(r-2*edge,d-k);
        color(light?0xfffffaeb:0xff53574d);c.drawPath(bevel,pen);
        // Paired notched corner clasps frame the hunter's name, leaving the writing surface clear.
        float trim=Math.min(k*.84f,u*.09f),off=3.6f*edge;
        for(int corner=0;corner<4;corner++){
            int save=c.save();c.translate((corner&1)==0?l:r,(corner&2)==0?t:d);
            c.scale((corner&1)==0?1:-1,(corner&2)==0?1:-1);
            bevel.reset();bevel.moveTo(off,off+trim*1.7f);bevel.lineTo(off+trim*.72f,off+trim);
            bevel.lineTo(off+trim*.72f,off+trim*.62f);bevel.lineTo(off+trim*1.65f,off);
            color(light?0xff8b795c:0xff958b74);pen.setStrokeWidth(Math.max(1,edge*.75f));
            c.drawPath(bevel,pen);c.restoreToCount(save);
        }
    }
    @Override public void setAlpha(int a){alpha=a;invalidateSelf();}
    @Override public void setColorFilter(ColorFilter f){pen.setColorFilter(f);invalidateSelf();}
    @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
}
