// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.View;

/** (0.2.0-beta 122) The great sword's chain on the «Ataques» page, as the approved sheet draws it
 *  (docs/propuestas/2026-11-30-gran-espada-cadena.png): four cards in a row, each with its colour (the hunter's glow at
 *  that step: white, yellow, orange, red), the port's own key picture, its name and how the Ataque key gets there, and
 *  an arrow between them. Own drawing; the pictures are the port's (assets/gran-espada/combate).
 *  (128) Two charges: the charged slash, then the absolute (no strong one between); the absolute's card in fire
 *  (gold, orange, red, purple), as its halo and its impact. */
final class ZaxCadenaVista extends View {
    private static final String[] NOMBRES={"Carga","Tajo cargado","Tajo cargado absoluto"};
    private static final String[] COMO={"mantén Ataque","suelta","mantén otra vez"};
    private static final String[] EXTRA={"niveles 1 · 2 · 3","avanza con el golpe","clava, voltereta, golpe +45 %"};
    private static final String[] ICONOS={"combat_carga","combat_ataque_basico","combat_explosion"};
    private static final int[] COLORES={0xfff0f0f0,0xffffd650,0xfff04632};
    private static final int[] FUEGO={0xffffd24c,0xffff8419,0xfff52914,0xff9e1fe0};   // the absolute's
    private static final int N=NOMBRES.length;
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r=new RectF();
    private final int ink,dim,card;
    private final Bitmap[] iconos=new Bitmap[N];
    private final String[] nombres=new String[N],como=new String[N],extra=new String[N];

    ZaxCadenaVista(Context c,int ink,int dim,int card){
        super(c);this.ink=ink;this.dim=dim;this.card=card;
        for(int i=0;i<N;i++){
            iconos[i]=ZaxControlPages.icono(c,ICONOS[i]);
            nombres[i]=ZaxLang.t(NOMBRES[i]);como[i]=ZaxLang.t(COMO[i]);extra[i]=ZaxLang.t(EXTRA[i]);
        }
        StringBuilder d=new StringBuilder();
        for(int i=0;i<N;i++)d.append(i==0?"":", ").append(como[i]).append(": ").append(nombres[i]);
        setContentDescription(d);
    }

    @Override protected void onDraw(Canvas c){
        float w=getWidth(),h=getHeight(),dp=getResources().getDisplayMetrics().density;
        float flecha=16*dp,ancho=(w-(N-1)*flecha)/N,alto=h-4*dp;
        for(int i=0;i<N;i++){
            float x=i*(ancho+flecha),y=2*dp;
            r.set(x,y,x+ancho,y+alto);
            p.setStyle(Paint.Style.FILL);p.setColor(card);c.drawRoundRect(r,10*dp,10*dp,p);
            boolean fuego=i==N-1;
            p.setStyle(Paint.Style.STROKE);p.setStrokeWidth((fuego?3:2)*dp);p.setColor(COLORES[i]);
            if(fuego)p.setShader(new android.graphics.LinearGradient(r.left,r.top,r.right,r.bottom,FUEGO,null,android.graphics.Shader.TileMode.CLAMP));
            c.drawRoundRect(r,10*dp,10*dp,p);
            p.setShader(null);
            // the glow's colour as a soft band at the top
            p.setStyle(Paint.Style.FILL);p.setColor(COLORES[i]&0x33ffffff);
            if(fuego)p.setShader(new android.graphics.LinearGradient(r.left,r.top,r.left,r.top+alto*.42f,
                    new int[]{FUEGO[0]&0x55ffffff,FUEGO[2]&0x44ffffff,FUEGO[3]&0x22ffffff},null,android.graphics.Shader.TileMode.CLAMP));
            c.drawRoundRect(new RectF(r.left+2*dp,r.top+2*dp,r.right-2*dp,r.top+alto*.42f),8*dp,8*dp,p);
            p.setShader(null);
            float lado=Math.min(ancho*.36f,alto*.30f);
            if(iconos[i]!=null){
                RectF at=new RectF(r.centerX()-lado/2,r.top+8*dp,r.centerX()+lado/2,r.top+8*dp+lado);
                p.setColor(0xffffffff);c.drawBitmap(iconos[i],null,at,p);
            }
            p.setTextAlign(Paint.Align.CENTER);
            float ty=r.top+12*dp+lado;
            p.setTypeface(Typeface.DEFAULT_BOLD);p.setColor(ink);
            ty=texto(c,nombres[i],r.centerX(),ty+13*dp,ancho-8*dp,12.5f*dp);
            p.setTypeface(Typeface.DEFAULT);p.setColor(COLORES[i]);
            ty=texto(c,extra[i],r.centerX(),ty+13*dp,ancho-8*dp,10.5f*dp);
            p.setColor(dim);
            texto(c,como[i],r.centerX(),r.bottom-8*dp,ancho-8*dp,10f*dp);
            if(i<N-1){   // the arrow to the next
                float ax=r.right+2*dp,bx=r.right+flecha-2*dp,ay=r.centerY();
                p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(2*dp);p.setColor(dim);c.drawLine(ax,ay,bx,ay,p);
                c.drawLine(bx,ay,bx-5*dp,ay-4*dp,p);c.drawLine(bx,ay,bx-5*dp,ay+4*dp,p);
                p.setStyle(Paint.Style.FILL);
            }
        }
    }
    /** One line, made smaller until it fits; returns its baseline. */
    private float texto(Canvas c,String s,float x,float y,float max,float size){
        p.setStyle(Paint.Style.FILL);p.setTextSize(size);
        while(p.measureText(s)>max && p.getTextSize()>7)p.setTextSize(p.getTextSize()-.5f);
        c.drawText(s,x,y,p);
        return y;
    }
}
