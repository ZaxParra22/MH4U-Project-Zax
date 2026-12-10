// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.graphics.*;
import android.graphics.drawable.Drawable;

/** Hand-drawn guild plates; coordinates are taken from the bounds of each actual Android control. */
final class ZaxKeyboardSurface extends Drawable {
    enum Material { KEY, PANEL }
    private final Material material;
    private final boolean light;
    private final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path face=new Path(), tool=new Path();
    private LinearGradient normal,down;
    private boolean pressed,focused;
    private int opacity=255;
    ZaxKeyboardSurface(Material material,boolean light){this.material=material;this.light=light;}
    @Override public boolean isStateful(){return material==Material.KEY;}
    @Override protected boolean onStateChange(int[] states){
        boolean touch=false,focus=false;
        for(int state:states){
            if(state==android.R.attr.state_pressed)touch=true;
            if(state==android.R.attr.state_focused)focus=true;
        }
        if(pressed==touch&&focused==focus)return false;
        pressed=touch;focused=focus;invalidateSelf();return true;
    }
    @Override protected void onBoundsChange(Rect b){
        if(b.isEmpty())return;
        int hi,lo;
        switch(material){
            case PANEL: hi=light?0xfff2e6cb:0xff46443b;lo=light?0xffdecbab:0xff2c302d;break;
            default: hi=light?0xfff7eed7:0xff4c4c42;lo=light?0xffdeccaa:0xff303531;
        }
        normal=gradient(b,hi,lo);
        down=gradient(b,light?0xffd4be97:0xff626052,light?0xffe0cfb1:0xff494c43);
    }
    private static LinearGradient gradient(Rect b,int top,int bottom){
        return new LinearGradient(b.left,b.top,b.left+b.width()*.24f,b.bottom,top,bottom,Shader.TileMode.CLAMP);
    }
    private void ink(int color,float width){
        pen.setShader(null);pen.setStyle(width==0?Paint.Style.FILL:Paint.Style.STROKE);
        pen.setStrokeJoin(Paint.Join.MITER);pen.setStrokeCap(Paint.Cap.ROUND);pen.setStrokeWidth(width);
        pen.setColor(color);pen.setAlpha(Color.alpha(color)*opacity/255);
    }
    static void cut(Path p,float l,float t,float r,float b,float k){
        p.reset();p.moveTo(l+k,t);p.lineTo(r-k,t);p.lineTo(r,t+k);p.lineTo(r,b-k);
        p.lineTo(r-k,b);p.lineTo(l+k,b);p.lineTo(l,b-k);p.lineTo(l,t+k);p.close();
    }
    private void rivet(Canvas c,float x,float y,float r){
        ink(light?0xff625643:0xff191f1d,0);c.drawCircle(x,y,r,pen);
        ink(light?0xffcfc0a1:0xff9a9078,0);c.drawCircle(x-r*.06f,y-r*.12f,r*.68f,pen);
        ink(light?0xff75674e:0xff4c5046,r*.22f);c.drawLine(x-r*.33f,y+r*.2f,x+r*.33f,y-r*.2f,pen);
    }
    /** Paired horns and a central downward fang cut into the panel's upper rim. */
    private void seal(Canvas c,float x,float y,float u){
        tool.reset();tool.moveTo(x-u*3,y);tool.lineTo(x-u*1.8f,y);tool.lineTo(x-u,y+u*.75f);
        tool.lineTo(x-u*.45f,y+u*.75f);tool.moveTo(x+u*3,y);tool.lineTo(x+u*1.8f,y);
        tool.lineTo(x+u,y+u*.75f);tool.lineTo(x+u*.45f,y+u*.75f);
        tool.moveTo(x,y-u*.3f);tool.lineTo(x+u*.47f,y+u*.22f);tool.lineTo(x,y+u);
        tool.lineTo(x-u*.47f,y+u*.22f);tool.close();
        ink(light?0xff806d4e:0xffb3a184,Math.max(1,u*.16f));c.drawPath(tool,pen);
    }
    @Override public void draw(Canvas c){
        Rect b=getBounds();if(b.isEmpty())return;
        float u=Math.min(b.width(),b.height());
        boolean key=material==Material.KEY;
        float rim=Math.max(1,Math.min(key?3:5,u*(key?.023f:.012f)));
        float bevel=Math.max(rim,Math.min(u*.034f,5)),k=Math.min(u*(key?.16f:.075f),key?17f:28f);
        float l=b.left+rim,t=b.top+rim,r=b.right-rim,d=b.bottom-rim;
        cut(face,l,t,r,d,k);
        ink(-1,0);pen.setShader(pressed?down:normal);
        pen.setAlpha(opacity*(pressed?231:(key?177:192))/255);
        c.drawPath(face,pen);
        ink(focused?(light?0xff312719:0xffffe9b4):(light?0xff685d49:0xff191d1a),focused?rim*1.8f:rim);
        c.drawPath(face,pen);
        // A light chiseled edge above and a recessed lower lip; engravings stay outside the label.
        tool.reset();tool.moveTo(l+bevel,t+k);tool.lineTo(l+k,t+bevel);tool.lineTo(r-k,t+bevel);
        ink(light?0xfff6efdc:0xff79786b,bevel*.55f);c.drawPath(tool,pen);
        tool.reset();tool.moveTo(r-bevel,d-k);tool.lineTo(r-k,d-bevel);tool.lineTo(l+k,d-bevel);
        ink(light?0xffaa9676:0xff171d1b,bevel*.75f);c.drawPath(tool,pen);
        if(key){
            ink(light?0x55897655:0x557f8272,Math.max(1,bevel*.35f));
            c.drawLine(l+k*.45f,t+k*1.30f,l+k*1.2f,t+k*.55f,pen);
            c.drawLine(r-k*1.35f,d-k*.48f,r-k*.55f,d-k*1.14f,pen);
            return;
        }
        float bolt=Math.max(1.5f,Math.min(4.8f,u*.012f)),pad=k*.82f;
        rivet(c,l+pad,t+pad,bolt);rivet(c,r-pad,t+pad,bolt);
        rivet(c,l+pad,d-pad,bolt);rivet(c,r-pad,d-pad,bolt);
        if(material==Material.PANEL){
            seal(c,(l+r)*.5f,t+bevel*1.9f,Math.min(k*.42f,u*.035f));
            ink(light?0x817c694b:0x668d856e,Math.max(1,bevel*.38f));
            c.drawLine(l+pad*2,d-bevel*2,r-pad*2,d-bevel*2,pen);
        }
    }
    @Override public void setAlpha(int a){opacity=a;invalidateSelf();}
    @Override public void setColorFilter(ColorFilter f){pen.setColorFilter(f);invalidateSelf();}
    @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
}
