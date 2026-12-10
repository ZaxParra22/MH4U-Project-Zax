// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

/** (0.2.0-beta 142, Zax: «considere la carga de la GS, el momento en que ataca, como también todas las armas; efectos
 *  más bellos», approved on docs/propuestas/2026-12-03-vivos-carga-golpe-*.png) The live keys' effects in the weapon's
 *  own colour, with «Animaciones» complete:
 *
 *  - a charge: one ring that fills in the weapon's colour with a bright core and its head lit, a notch between its
 *    levels, a soft light behind the key that grows with it, energy drawn into the key while it charges, and at its
 *    best the four-pointed glint (let go now);
 *  - the blow: the instant the game begins the move out of the key, a crescent crossing it in the slash's direction
 *    with a shock ring and embers (a shot: its flash; the horn: its notes; a phial or a shell: a burst);
 *  - a key whose strong action is ready: embers rising slowly in its colour.
 *
 *  Nothing here decides anything: what a key is, its levels and when its blow came out are ZaxVivos'. It draws through
 *  the same `Lapiz` as ZaxVivosDibujo, so the tests draw it on a plain JVM (apk/tests-java/vivos). */
final class ZaxVivosEfectos {
    private ZaxVivosEfectos(){}

    static final int CORTE=0,DISPARO=1,BLOQUEO=2,NOTAS=3,ESTALLIDO=4;
    private static final int BLANCO=0xfffffcf0,RIEL=0x40ffffff,MUESCA=0xff121110,DESTELLO=0xfffff8dc;

    private static int alfa(int argb,float k){
        int a=Math.round((argb>>>24)*Math.max(0f,Math.min(1f,k)));
        return (a<<24)|(argb&0xffffff);
    }
    /** The colour toward white by `k`. */
    private static int claro(int c,float k){
        int r=(c>>16&255),g=(c>>8&255),b=(c&255);
        r+=Math.round((255-r)*k);g+=Math.round((255-g)*k);b+=Math.round((255-b)*k);
        return 0xff000000|r<<16|g<<8|b;
    }
    /** A fixed spread for particle `i` (0 to 1), the same every frame. */
    private static float azar(int i,int sal){
        int h=i*0x45d9f3b+sal*0x119de1f3;h=((h>>>16)^h)*0x45d9f3b;h=((h>>>16)^h);
        return (h&0xffff)/65535f;
    }
    private static float cos(float grados){return (float)Math.cos(Math.toRadians(grados));}
    private static float sin(float grados){return (float)Math.sin(Math.toRadians(grados));}

    /** How full a charge is, 0 to 1 over all its levels. */
    static float lleno(ZaxVivos.Vista v){
        if(v.niveles<=0)return 0f;
        float n=v.nivel>=v.niveles?v.niveles:v.nivel+Math.max(0f,Math.min(1f,v.avance));
        return Math.max(0f,Math.min(1f,n/v.niveles));
    }

    /** Behind the key, before it is drawn: the light of a charge (it grows with it) and the flash of a blow. */
    static void fondo(ZaxVivosDibujo.Lapiz l,ZaxVivos.Vista v,float cx,float cy,float r,float o){
        if(v.color==0)return;
        if(v.aro==ZaxVivos.ARO_CARGA && v.niveles>0){
            float k=lleno(v);
            if(k>0)l.halo(cx,cy,r*(1.45f+.35f*k),alfa(v.color,o*(.22f+.4f*k)));
        }
        if(v.golpe>=0){
            float f=1f-v.golpe;
            l.halo(cx,cy,r*(1.5f+.4f*v.golpe),alfa(v.color,o*.55f*f*f));
        }
    }

    /** A charge's ring, in place of the levels' segments. */
    static void carga(ZaxVivosDibujo.Lapiz l,ZaxVivos.Vista v,float cx,float cy,float r,float o,long ahora){
        int col=v.color;
        float k=lleno(v),fuera=r*1.09f,g=Math.max(2.5f,r*.095f);
        l.aro(cx,cy,fuera,g,alfa(RIEL,o));
        if(k>0){
            float barrido=360f*k;
            l.arco(cx,cy,fuera,-90f,barrido,g*2.4f,alfa(col,o*.2f));           // its glow
            l.arco(cx,cy,fuera,-90f,barrido,g,alfa(col,o));                      // the ring
            l.arco(cx,cy,fuera,-90f,barrido,Math.max(1f,g*.36f),alfa(claro(col,.7f),o*.95f));   // its bright core
            float hx=cx+cos(-90f+barrido)*fuera,hy=cy+sin(-90f+barrido)*fuera;
            l.halo(hx,hy,g*2.6f,alfa(claro(col,.75f),o*.9f));                   // its head
        }
        for(int i=1;i<v.niveles;i++){
            float a=-90f+360f*i/v.niveles,c=cos(a),s=sin(a);
            l.linea(cx+c*(fuera-g*.75f),cy+s*(fuera-g*.75f),cx+c*(fuera+g*.75f),cy+s*(fuera+g*.75f),Math.max(1.5f,g*.3f),alfa(MUESCA,o));
        }
        if(v.nivel<v.niveles){
            // the energy it gathers: thin streaks drawn into the key, faster as it fills
            int n=10;
            float vuelta=720f-260f*k;
            for(int i=0;i<n;i++){
                float fase=((ahora+(long)(azar(i,3)*vuelta))%(long)vuelta)/vuelta;
                float a=azar(i,1)*360f,d=r*(2.0f-.72f*fase),largo=r*(.16f+.14f*azar(i,2));
                float brillo=(float)Math.sin(Math.PI*fase);
                raya(l,cx+cos(a)*(d+largo),cy+sin(a)*(d+largo),cx+cos(a)*d,cy+sin(a)*d,Math.max(1.4f,r*.035f),alfa(claro(col,.35f),o*brillo*.9f));
            }
        }else{
            // at its best: the four-pointed glint (it flares as the level is reached, then breathes)
            float pulso=v.destello>0?1f+.55f*v.destello:.9f+.1f*(float)Math.cos(ahora*.008);
            estrella(l,cx+r*.74f,cy-r*.74f,r*.95f*pulso,alfa(DESTELLO,o));
            estrella(l,cx-r*.66f,cy-r*.58f,r*.36f*pulso,alfa(DESTELLO,o*.85f));
        }
        if(v.destello>0){
            float d=v.destello;
            l.aro(cx,cy,fuera+g*(1.4f+2.6f*(1f-d)),Math.max(1.5f,g*.5f*d),alfa(BLANCO,o*d*.9f));
        }
    }

    /** The blow just out of the key, `v.golpe` of the way through its effect. Its burst by its place in the chain
     *  (Zax, approved on 2026-12-03-vivos-rafagas-v2-*.png): the first blow only its crescent, a middle one a short
     *  burst and a ring, the last one (or a strong one) the full burst, two rings and embers. */
    static void golpe(ZaxVivosDibujo.Lapiz l,ZaxVivos.Vista v,float cx,float cy,float r,float o){
        if(v.golpe<0 || v.color==0)return;
        float k=v.golpe,f=1f-k,ff=f*f;
        int col=v.color,nivel=Math.max(1,Math.min(3,v.golpeNivel));
        switch(v.golpeEstilo){
            case DISPARO:{
                // the shot, the way the key was aimed: sparks for a plain one, a burst for a strong or a rapid one
                float a=v.golpeAngulo;
                if(nivel==1){
                    for(int i=0;i<8;i++){
                        float b=a-18f+36f*azar(i,7),d0=r*1.05f,largo=r*(.25f+.45f*k)*(.7f+.6f*azar(i,8));
                        raya(l,cx+cos(b)*d0,cy+sin(b)*d0,cx+cos(b)*(d0+largo),cy+sin(b)*(d0+largo),Math.max(1.6f,r*.05f*f),alfa(claro(col,.3f),o*f));
                    }
                }else rafaga(l,cx,cy,r,col,o*f,k,nivel==2?12:22,nivel==2?.6f:.85f,a-(nivel==2?26f:34f),nivel==2?52f:68f,9);
                chispas(l,col,cx,cy,r,k,o,nivel==3?10:5,9);
                break;
            }
            case NOTAS:{
                // the notes, each its colour, rising off the key (a melody: no burst)
                int[] notas={0xffffffff,0xffe628ff,0xff00e6ff,0xffff1428};
                for(int i=0;i<4;i++){
                    float x=cx+(i-1.5f)*r*.5f+(azar(i,4)-.5f)*r*.2f,y=cy-r*(1.05f+.85f*k)-azar(i,5)*r*.25f;
                    nota(l,x,y,r*.13f,alfa(notas[i],o*f));
                }
                break;
            }
            case BLOQUEO:{
                estrella(l,cx-r*.72f,cy-r*.58f,r*(.45f+.35f*k),alfa(0xffdcebff,o*f));
                chispas(l,0xffc8e1ff,cx,cy,r,k,o,10,11);
                break;
            }
            case ESTALLIDO:{
                // a phial, a shell: a burst always (a middle one at least), rings that open, embers
                nivel=Math.max(2,nivel);
                l.halo(cx,cy,r*(.9f+.5f*k),alfa(claro(col,.4f),o*.75f*ff));
                rafaga(l,cx,cy,r,col,o*f,k,nivel==2?14:28,nivel==2?.6f:.85f,0f,360f,13);
                l.aro(cx,cy,r*(1.05f+.7f*k),Math.max(1.5f,r*.09f*f),alfa(col,o*f));
                if(nivel==3)l.aro(cx,cy,r*(1.0f+1.05f*k),Math.max(1.2f,r*.05f*f),alfa(claro(col,.5f),o*f*.7f));
                chispas(l,col,cx,cy,r,k,o,nivel==3?14:8,13);
                break;
            }
            default:{
                // the slash's crescent always; a middle blow a short burst and a ring; the last the full burst
                float barrido=70f+170f*Math.min(1f,k*2.4f);
                if(nivel>=2)rafaga(l,cx,cy,r,col,o*f,k,nivel==2?12:26,nivel==2?.55f:.95f,0f,360f,17+(int)v.golpeAngulo);
                medialuna(l,cx,cy,r*1.22f,v.golpeAngulo,barrido,r*.46f*(.4f+.6f*f),col,o*(.4f+.6f*f));
                if(nivel>=2)l.aro(cx,cy,r*(1.06f+.62f*k),Math.max(1.5f,r*.075f*f),alfa(col,o*f*.85f));
                if(nivel==3)l.aro(cx,cy,r*(1.02f+.95f*k),Math.max(1.2f,r*.045f*f),alfa(claro(col,.5f),o*f*.6f));
                chispas(l,col,cx,cy,r,k,o,nivel==1?5:nivel==2?9:14,17);
                break;
            }
        }
    }

    /** A burst: rays out of the key's rim between `desde` and `desde + barrido` degrees, each with a white core,
     *  growing as the effect goes on; `largo` their length in radii at their longest. */
    static void rafaga(ZaxVivosDibujo.Lapiz l,float cx,float cy,float r,int col,float o,float k,int n,float largo,float desde,float barrido,int sal){
        if(o<=0.01f)return;
        float crece=.55f+.45f*Math.min(1f,k*3f);
        for(int i=0;i<n;i++){
            float a=desde+barrido*(barrido>=360f?(i+azar(i,sal)*.6f)/n:azar(i,sal));
            float d0=r*(1.02f+.06f*azar(i,sal+1)),ln=r*largo*crece*(.45f+.55f*azar(i,sal+2))*(i%5==0?1.25f:1f);
            float w=r*.14f*(.6f+.6f*azar(i,sal+3));
            float c=cos(a),s=sin(a),nx=-s*w*.5f,ny=c*w*.5f;
            float x0=cx+c*d0,y0=cy+s*d0,x1=cx+c*(d0+ln),y1=cy+s*(d0+ln);
            l.poligono(new float[]{x0+nx,y0+ny, x1,y1, x0-nx,y0-ny},alfa(col,o*.9f));
            float xm=x0+(x1-x0)*.7f,ym=y0+(y1-y0)*.7f;
            l.poligono(new float[]{x0+nx*.35f,y0+ny*.35f, xm,ym, x0-nx*.35f,y0-ny*.35f},alfa(BLANCO,o));
        }
    }

    /** A key that shines (its strong action ready): embers rising slowly around it, in its colour. */
    static void brasas(ZaxVivosDibujo.Lapiz l,int color,float cx,float cy,float r,float o,long ahora){
        for(int i=0;i<6;i++){
            float fase=((ahora+(long)(azar(i,21)*1400f))%1400L)/1400f;
            float x=cx+(azar(i,22)-.5f)*r*1.9f,y=cy+r*.55f-r*1.75f*fase;
            float a=(float)Math.sin(Math.PI*fase);
            float s=Math.max(1.3f,r*(.05f-.02f*fase));
            l.halo(x,y,s*3f,alfa(color,o*a*.5f));
            l.disco(x,y,s,alfa(claro(color,.55f),o*a));
        }
    }

    // ---- pieces -----------------------------------------------------------------------------------------------------

    /** A four-pointed star: a long horizontal ray, a shorter upright one, a soft light under them. */
    static void estrella(ZaxVivosDibujo.Lapiz l,float x,float y,float s,int argb){
        if((argb>>>24)==0 || s<=0)return;
        l.halo(x,y,s*.6f,alfa(argb,(argb>>>24)/255f*.5f));
        float w=s*.075f;
        l.poligono(new float[]{x-s,y, x,y-w, x+s,y, x,y+w},argb);
        float h=s*.62f;
        l.poligono(new float[]{x,y-h, x+w,y, x,y+h, x-w,y},argb);
        l.disco(x,y,Math.max(1f,s*.1f),argb);
    }
    /** A streak from (x0, y0) to (x1, y1), thick at its end and fine at its start. */
    static void raya(ZaxVivosDibujo.Lapiz l,float x0,float y0,float x1,float y1,float grosor,int argb){
        if((argb>>>24)==0)return;
        float dx=x1-x0,dy=y1-y0,d=(float)Math.hypot(dx,dy);
        if(d<.5f)return;
        float nx=-dy/d*grosor*.5f,ny=dx/d*grosor*.5f;
        l.poligono(new float[]{x0,y0, x1+nx,y1+ny, x1-nx,y1-ny},argb);
        l.disco(x1,y1,grosor*.5f,argb);
    }
    /** The slash's crescent: thin at both ends, widest in its middle, with a white core. `centro` its direction. */
    static void medialuna(ZaxVivosDibujo.Lapiz l,float cx,float cy,float radio,float centro,float barrido,float ancho,int col,float o){
        if(o<=0.01f)return;
        final int n=26;
        float[] fuera=new float[n*4],dentro=new float[n*4];
        for(int capa=0;capa<2;capa++){
            float w=capa==0?ancho:ancho*.32f;
            float[] p=capa==0?fuera:dentro;
            for(int i=0;i<n;i++){
                float t=i/(n-1f),a=centro-barrido*.5f+barrido*t;
                float g=w*(float)Math.pow(Math.sin(Math.PI*t),1.15);
                float ro=radio+g*.5f,ri=radio-g*.5f;
                p[i*2]=cx+cos(a)*ro;p[i*2+1]=cy+sin(a)*ro;
                p[(2*n-1-i)*2]=cx+cos(a)*ri;p[(2*n-1-i)*2+1]=cy+sin(a)*ri;
            }
        }
        // a wider, fainter layer first: the slash's glow
        float[] brillo=new float[n*4];
        for(int i=0;i<n;i++){
            float t=i/(n-1f),a=centro-barrido*.5f+barrido*t;
            float g=ancho*1.7f*(float)Math.pow(Math.sin(Math.PI*t),1.15);
            brillo[i*2]=cx+cos(a)*(radio+g*.5f);brillo[i*2+1]=cy+sin(a)*(radio+g*.5f);
            brillo[(2*n-1-i)*2]=cx+cos(a)*(radio-g*.5f);brillo[(2*n-1-i)*2+1]=cy+sin(a)*(radio-g*.5f);
        }
        l.poligono(brillo,alfa(col,o*.28f));
        l.poligono(fuera,alfa(claro(col,.2f),o*.92f));
        l.poligono(dentro,alfa(BLANCO,o));
        l.halo(cx+cos(centro)*radio,cy+sin(centro)*radio,ancho*1.4f,alfa(col,o*.45f));
    }
    /** Embers thrown out of the key as the blow fades. */
    private static void chispas(ZaxVivosDibujo.Lapiz l,int col,float cx,float cy,float r,float k,float o,int n,int sal){
        float f=1f-k;
        for(int i=0;i<n;i++){
            float a=azar(i,sal)*360f,d=r*(1.08f+(.55f+.5f*azar(i,sal+1))*k);
            float s=Math.max(1.2f,r*(.045f+.03f*azar(i,sal+2))*f);
            float x=cx+cos(a)*d,y=cy+sin(a)*d;
            l.halo(x,y,s*3.2f,alfa(col,o*f*.45f));
            l.disco(x,y,s,alfa(claro(col,.5f),o*f));
        }
    }
    /** A note: its head and its stem with a flag. */
    private static void nota(ZaxVivosDibujo.Lapiz l,float x,float y,float s,int argb){
        if((argb>>>24)==0)return;
        l.halo(x,y,s*2.6f,alfa(argb,(argb>>>24)/255f*.35f));
        l.disco(x,y,s,argb);
        float g=Math.max(1.4f,s*.32f);
        l.linea(x+s*.85f,y,x+s*.85f,y-s*3f,g,argb);
        l.linea(x+s*.85f,y-s*3f,x+s*1.9f,y-s*2.2f,g,argb);
    }

    /** A count's place as a phial (the charge blade's) or a shell (the gunlance's, the bowguns'). */
    static void lugar(ZaxVivosDibujo.Lapiz l,int forma,float x,float y,float pr,boolean lleno,int color,int borde,int apagado,float o){
        float h=pr*2.3f,w=pr*1.05f;
        if(forma==1){
            // a phial: a rounded body, its neck, the liquid up to its shoulder
            l.poligono(cuerpo(x,y,w*1.25f,h*1.2f),alfa(borde,o));
            l.poligono(cuerpo(x,y,w,h),alfa(apagado,o));
            if(lleno){
                l.poligono(cuerpo(x,y+h*.12f,w*.8f,h*.72f),alfa(color,o));
                l.halo(x,y,w*2.2f,alfa(color,o*.35f));
            }
            l.linea(x-w*.42f,y-h*.6f,x+w*.42f,y-h*.6f,Math.max(1.5f,w*.35f),alfa(0xffc8c4b8,o));
        }else{
            // a shell: a short cartridge, its brass when loaded
            l.poligono(cuerpo(x,y,w*1.2f,h*1.08f),alfa(borde,o));
            l.poligono(cuerpo(x,y,w*.92f,h*.86f),alfa(lleno?color:apagado,o));
            if(lleno){
                l.linea(x-w*.46f,y+h*.3f,x+w*.46f,y+h*.3f,Math.max(1f,w*.22f),alfa(0xff5a3c10,o));
                l.halo(x,y,w*2f,alfa(color,o*.3f));
            }
        }
    }
    /** A rounded upright body, as a polygon. */
    private static float[] cuerpo(float x,float y,float w,float h){
        final int n=10;
        float[] p=new float[n*4*2];
        float rw=w*.5f,rh=h*.5f,rad=Math.min(rw,rh)*.95f;
        int k=0;
        float[][] centros={{x+rw-rad,y-rh+rad},{x+rw-rad,y+rh-rad},{x-rw+rad,y+rh-rad},{x-rw+rad,y-rh+rad}};
        float[] desde={-90f,0f,90f,180f};
        for(int c=0;c<4;c++)for(int i=0;i<n;i++){
            float a=desde[c]+90f*i/(n-1f);
            p[k++]=centros[c][0]+cos(a)*rad;p[k++]=centros[c][1]+sin(a)*rad;
        }
        return p;
    }
}
