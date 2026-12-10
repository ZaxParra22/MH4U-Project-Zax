// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

/** (0.2.0-beta) What a live key shows around its picture, as the sheets Zax approved draw it (docs/propuestas/
 *  2026-11-28-botones-vivos-1.png): the charge's ring in levels, the follow-up's white ring that empties, the gold rim
 *  and mark of a key that has just become another action, the orange badge that says how the key is used, and the
 *  action's name under it. The picture itself, its turn like a card and its dimming are the key's own drawing.
 *  With the weapon's state read from the game (ZaxArma), the same sheet's other marks: the meter on the rim, the count
 *  in dots, the clock's sweep of an action that cools, the shine of one that is ready (a light behind it, a bright rim
 *  and two glints) and the mode's colour behind the group.
 *
 *  It draws through `Lapiz`, not on an Android canvas: the same lines draw on the phone and, in the tests, on a plain
 *  JVM, where their result can be looked at (apk/tests-java/vivos). */
final class ZaxVivosDibujo {
    private ZaxVivosDibujo(){}

    /** The few strokes this needs. Angles in degrees, 0 at three o'clock, growing clockwise (as Android's arcs). */
    interface Lapiz {
        void disco(float cx,float cy,float r,int argb);
        void aro(float cx,float cy,float r,float grosor,int argb);
        void arco(float cx,float cy,float r,float desde,float barrido,float grosor,int argb);
        void linea(float x0,float y0,float x1,float y1,float grosor,int argb);
        /** How wide a line of text `alto` high is. */
        float ancho(String s,float alto);
        /** One line of text from `x`, its baseline at `base`, `alto` high, with a soft shadow. */
        void texto(String s,float x,float base,float alto,int argb);
        /** A filled slice of a disc (a clock's sweep). */
        void sector(float cx,float cy,float r,float desde,float barrido,int argb);
        /** A soft light: `argb` at the centre, fading to nothing at `r`. */
        void halo(float cx,float cy,float r,int argb);
        /** A ring of light: nothing at the centre, `argb` at `r0`, fading to nothing at `r1` (a key that shines: the
         *  light is around it, and its picture stays as clear as ever). */
        void aura(float cx,float cy,float r0,float r1,int argb);
        /** (142) A filled shape: its corners x0, y0, x1, y1… in order. */
        void poligono(float[] xy,int argb);
    }

    static final int MARFIL=0xffeee9da,ORO=0xffffd682,NARANJA=0xffff8c28,BLANCO=0xfff6f3ea,TINTA=0xf0161512,RIEL=0x38ffffff;
    static final int[] NIVEL={0xffffd650,0xffff9628,0xfff04632};
    /** How long a changed key's name stays under it, and the last part in which it fades. */
    static final int NOMBRE_MS=1600,NOMBRE_SE_VA_MS=450;
    static final int COMPLETAS=0,SUAVES=1,NINGUNA=2;

    private static int alfa(int argb,float k){
        int a=Math.round((argb>>>24)*Math.max(0f,Math.min(1f,k)));
        return (a<<24)|(argb&0xffffff);
    }
    static final int APAGADO=0xff46464c,BORDE_PUNTO=0xe00c0c0e,SOMBRA=0x96000000,FRIO=0xff78c8ff;
    /** A beat, 0 to 1 and back about twice a second (the meter that runs out, the shield about to end). */
    static float latido(long ahora){return .5f+.5f*(float)Math.cos(ahora*.0105);}
    /** A breath, 0 to 1 and back every second and a half (a key that shines: slow enough to be drawn a few times a
     *  second, not at every frame). */
    static float respiro(long ahora){return .5f+.5f*(float)Math.cos(ahora*.0042);}
    /** How strong a key's shine is now, 0 to 1: steady with no animations, a quick beat when it warns, else a breath. */
    private static float fuerza(ZaxVivos.Vista v,long ahora,int animaciones){
        return animaciones==NINGUNA?1f:v.late?.55f+.45f*latido(ahora):.74f+.26f*respiro(ahora);
    }
    private static int mezcla(int a,int b,float k){
        int r=Math.round((a>>16&255)+((b>>16&255)-(a>>16&255))*k),g=Math.round((a>>8&255)+((b>>8&255)-(a>>8&255))*k);
        int z=Math.round((a&255)+((b&255)-(a&255))*k);
        return 0xff000000|r<<16|g<<8|z;
    }

    /**
     * What goes behind a key's picture, drawn before the keys: the mode's colour (`tinte`, 0 none: the group takes it,
     * so every key in sight has it) and the glow of an action that is ready. `ahora` the clock, for what beats.
     */
    static void fondo(Lapiz l,ZaxVivos.Vista v,float cx,float cy,float r,float opacidad,int tinte,long ahora,int animaciones){
        float o=Math.max(.25f,Math.min(1f,opacidad));
        if(tinte!=0)l.halo(cx,cy,r*1.85f,alfa(tinte,o*.56f));   // (a light veil: the hunt is behind it)
        if(animaciones==COMPLETAS)ZaxVivosEfectos.fondo(l,v,cx,cy,r,o);   // (142: a charge's light, a blow's flash)
        if(v.brillo!=0 && v.estado!=ZaxVivos.ATENUADO){
            // (Zax, 29-11: «los botones que brillen») its strong action is ready: a light behind the key that breathes,
            // and a wider white one for a moment as it lights up
            float k=fuerza(v,ahora,animaciones);
            l.aura(cx,cy,r*1.02f,r*2.1f,alfa(v.brillo,o*.92f*k));
            if(v.fulgor>0 && animaciones!=NINGUNA)
                l.aura(cx,cy,r*(1.05f+.5f*(1f-v.fulgor)),r*(1.9f+1.1f*(1f-v.fulgor)),alfa(BLANCO,o*.6f*v.fulgor));
        }
    }
    /** Something on this key moves on its own (a meter that runs out, a key that shines): the keys are to be drawn
     *  again soon. A few times a second are enough for it. */
    static boolean late(ZaxVivos.Vista v,int animaciones){
        return animaciones!=NINGUNA && (v.golpe>=0 || (v.estado!=ZaxVivos.ATENUADO && (v.brillo!=0 || (v.late && v.medidor>=0))));
    }

    /**
     * One key. (cx, cy) its centre and r half its picture, as the key has them on the screen; `opacidad` the player's
     * own for that key (0 to 1); `desdeCambio` the milliseconds since it last became another action; `nombre` the
     * action's name already in the player's language, or null; `animaciones` COMPLETAS, SUAVES or NINGUNA. The name
     * goes on the key's side that looks away from the other keys ((lejosX, lejosY): from the group's middle to this
     * key), `altoTexto` high, and never off the screen (`ancho` by `alto`).
     */
    static void tecla(Lapiz l,ZaxVivos.Vista v,float cx,float cy,float r,float opacidad,long desdeCambio,String nombre,
                      String nivelPalabra,int animaciones,float altoTexto,float lejosX,float lejosY,float ancho,float alto,
                      long ahora){
        float o=Math.max(.25f,Math.min(1f,opacidad));
        float fuera=r*1.085f,grosor=Math.max(2f,r*.085f);
        if(v.espera>0){
            // an action that cools: the clock's sweep over the key for what is left of the wait, and a cold arc around
            // it for what has passed
            float falta=Math.min(1f,v.espera);
            l.sector(cx,cy,r*.97f,-90f,360f*falta,alfa(SOMBRA,o));
            l.arco(cx,cy,fuera,-90f+360f*falta,360f*(1f-falta),grosor*.7f,alfa(FRIO,o));
        }
        if(v.puntos>0)puntos(l,v,cx,cy,r,r*1.335f,o);   // (clear of the two marks at the key's upper corners)
        if(v.cuenta>=0)cuenta(l,v.cuenta,cx,cy,r,o,altoTexto);
        if(animaciones==COMPLETAS)ZaxVivosEfectos.golpe(l,v,cx,cy,r,o);   // (142: the blow that just came out of it)
        if(v.estado==ZaxVivos.ATENUADO)return;  // a key that waits shows nothing else of its own
        boolean vivo=v.aro!=ZaxVivos.SIN_ARO;
        if(v.medidor>=0 && !vivo){
            // the weapon's own gauge on the rim, from lower left over the top to lower right; its mark, if it has one
            final float inicio=120f,total=300f;
            float k=v.late && animaciones!=NINGUNA?.5f+.5f*latido(ahora):1f;
            l.arco(cx,cy,fuera,inicio,total,grosor,alfa(RIEL,o));
            if(v.medidor>0)l.arco(cx,cy,fuera,inicio,total*Math.min(1f,v.medidor),grosor,alfa(v.medidorColor,o*k));
            if(v.marca>=0 && v.marca<=1f){
                double a=Math.toRadians(inicio+total*v.marca);
                float ca=(float)Math.cos(a),sa=(float)Math.sin(a);
                l.linea(cx+ca*(fuera-grosor*1.1f),cy+sa*(fuera-grosor*1.1f),cx+ca*(fuera+grosor*1.1f),cy+sa*(fuera+grosor*1.1f),
                        Math.max(1.6f,grosor*.42f),alfa(BLANCO,o));
            }
        }
        if(v.aro==ZaxVivos.ARO_CARGA && v.niveles>0 && animaciones==COMPLETAS && v.color!=0){
            // (142) one ring in the weapon's colour that fills, its notches, the energy it draws in, the glint at its best
            ZaxVivosEfectos.carga(l,v,cx,cy,r,o,ahora);
        }else if(v.aro==ZaxVivos.ARO_CARGA && v.niveles>0){
            // the levels around the key, from lower left over the top to lower right, a gap between each
            final float inicio=120f,total=300f,hueco=7f;
            float tramo=(total-hueco*(v.niveles-1))/v.niveles;
            for(int i=0;i<v.niveles;i++){
                float desde=inicio+i*(tramo+hueco);
                int color=NIVEL[Math.min(NIVEL.length-1,i*NIVEL.length/v.niveles)];
                l.arco(cx,cy,fuera,desde,tramo,grosor,alfa(RIEL,o));
                if(i<v.nivel)l.arco(cx,cy,fuera,desde,tramo,grosor,alfa(color,o));
                else if(i==v.nivel && v.avance>0)l.arco(cx,cy,fuera,desde,tramo*Math.min(1f,v.avance),grosor,alfa(color,o*.55f));
            }
            if(v.destello>0 && animaciones!=NINGUNA){
                // the level just reached: the whole ring flashes white and a thin one opens around it
                l.arco(cx,cy,fuera,inicio,total,grosor*1.25f,alfa(BLANCO,o*v.destello*.85f));
                l.aro(cx,cy,fuera+grosor*(1.2f+1.6f*(1f-v.destello)),Math.max(1.5f,grosor*.35f),alfa(BLANCO,o*v.destello*.6f));
            }
        }else if(v.aro==ZaxVivos.ARO_VENTANA){
            // the time left to chain the next blow: a white ring from twelve o'clock that empties
            l.aro(cx,cy,fuera,Math.max(1.5f,grosor*.45f),alfa(RIEL,o));
            if(v.avance>0)l.arco(cx,cy,fuera,-90f,360f*Math.min(1f,v.avance),grosor*.8f,alfa(BLANCO,o*(.55f+.45f*v.avance)));
        }
        if(v.estado==ZaxVivos.CAMBIA){
            // another action than the usual one: a gold rim over the key's own, and its mark at the upper left
            l.aro(cx,cy,r*.972f,Math.max(1.5f,r*.05f),alfa(ORO,o*.95f));
            float b=r*.2f,mx=cx-r*.69f,my=cy-r*.69f;
            l.disco(mx,my,b,alfa(TINTA,o));
            l.arco(mx,my,b*.56f,-60f,290f,Math.max(1.5f,b*.3f),alfa(ORO,o));
            l.disco(mx+b*.56f*(float)Math.cos(Math.toRadians(-60)),my+b*.56f*(float)Math.sin(Math.toRadians(-60)),b*.24f,alfa(ORO,o));
        }
        if(v.brillo!=0){
            // the key that shines: a bright rim in the shine's colour outside its ring (a white core in it), two glints
            // on it, and as it lights up a white ring that opens and fades
            float k=fuerza(v,ahora,animaciones),rim=r*1.2f;
            l.aro(cx,cy,rim,Math.max(3f,r*.1f),alfa(v.brillo,o*.5f*k));
            l.aro(cx,cy,rim,Math.max(1.5f,r*.036f),alfa(mezcla(v.brillo,BLANCO,.62f),o*(.6f+.4f*k)));
            destello(l,cx+rim*(float)Math.cos(Math.toRadians(-20)),cy+rim*(float)Math.sin(Math.toRadians(-20)),r*.2f,alfa(BLANCO,o*(.35f+.65f*k)));
            destello(l,cx+rim*(float)Math.cos(Math.toRadians(160)),cy+rim*(float)Math.sin(Math.toRadians(160)),r*.13f,alfa(BLANCO,o*(1f-.6f*k)));
            if(v.fulgor>0 && animaciones!=NINGUNA)
                l.aro(cx,cy,r*(1.22f+.8f*(1f-v.fulgor)),Math.max(1.5f,r*.07f*v.fulgor),alfa(BLANCO,o*.85f*v.fulgor));
            if(animaciones==COMPLETAS)ZaxVivosEfectos.brasas(l,v.brillo,cx,cy,r,o,ahora);   // (142: embers of what is ready)
        }
        if(v.gesto!=ZaxVivos.SIN_GESTO)insignia(l,v.gesto,cx,cy,r,o);
        if(nombre!=null && !nombre.isEmpty()){
            // the name: while the key is in a passing state (a charge, a window), and for a moment after any change
            float k=vivo?1f:desdeCambio>=NOMBRE_MS?0f:desdeCambio<=NOMBRE_MS-NOMBRE_SE_VA_MS?1f:(NOMBRE_MS-desdeCambio)/(float)NOMBRE_SE_VA_MS;
            if(animaciones==NINGUNA && !vivo)k=desdeCambio<NOMBRE_MS?1f:0f;
            if(k>0){
                String linea=v.aro==ZaxVivos.ARO_CARGA && v.niveles>0 && v.nivel>0 && nivelPalabra!=null?nombre+" · "+nivelPalabra+" "+v.nivel:nombre;
                float h=Math.max(10f,altoTexto),w=l.ancho(linea,h),borde=v.brillo!=0?r*1.28f:fuera+grosor,margen=h*.4f;
                float x,base;
                boolean alLado=Math.abs(lejosX)>Math.abs(lejosY)*1.15f;
                if(alLado){
                    // beside the key, at its middle; if the screen's edge is too near, under it instead
                    x=lejosX<0?cx-borde-margen-w:cx+borde+margen;base=cy+h*.36f;
                    if(x<margen || x+w>ancho-margen)alLado=false;
                }else{x=0;base=0;}
                if(!alLado){
                    boolean arriba=lejosY<0 && Math.abs(lejosY)>Math.abs(lejosX)*.5f;
                    base=arriba?cy-borde-margen*.9f:cy+borde+margen*.6f+h;
                    if(base>alto-margen*.5f)base=cy-borde-margen*.9f;
                    if(base-h<margen*.5f)base=cy+borde+margen*.6f+h;
                    x=Math.max(margen,Math.min(ancho-margen-w,cx-w*.5f));
                }
                l.texto(linea,x,base,h,alfa(MARFIL,o*k));
            }
        }
    }

    /** A glint: a small four-pointed star. */
    private static void destello(Lapiz l,float x,float y,float a,int tinta){
        float g=Math.max(1.2f,a*.2f);
        l.linea(x-a,y,x+a,y,g,tinta);l.linea(x,y-a,x,y+a,g,tinta);
        l.disco(x,y,g*.9f,tinta);
    }

    /** A count over the key's top, in dots: shells, phials, rounds, extracts. Lit ones in their colour (the usual
     *  orange), the rest dark. */
    private static void puntos(Lapiz l,ZaxVivos.Vista v,float cx,float cy,float r,float radio,float o){
        int n=v.puntos;
        float abanico=Math.min(160f,30f*n),pr=Math.max(4f,r*.145f);
        for(int i=0;i<n;i++){
            double a=Math.toRadians(-90f-abanico*.5f+(n>1?abanico/(n-1):0f)*i);
            float px=cx+(float)Math.cos(a)*radio,py=cy+(float)Math.sin(a)*radio;
            boolean lleno=(v.puntosLlenos>>i&1)!=0;
            int color=lleno?(v.puntosColor!=null && i<v.puntosColor.length?v.puntosColor[i]:NARANJA):APAGADO;
            if(v.formaPuntos!=0){   // (142) the charge blade's phials, the gunlance's and the bowguns' shells
                ZaxVivosEfectos.lugar(l,v.formaPuntos,px,py,pr,lleno,v.formaPuntos==2 && lleno && (v.puntosColor==null || i>=v.puntosColor.length)?0xffe0b04a:color,BORDE_PUNTO,APAGADO,o);
                continue;
            }
            l.disco(px,py,pr+Math.max(1f,pr*.3f),alfa(BORDE_PUNTO,o));
            l.disco(px,py,pr,alfa(color,o));
        }
    }
    /** A count too long for dots: its number, in a dark tag at the key's lower right. */
    private static void cuenta(Lapiz l,int n,float cx,float cy,float r,float o,float altoTexto){
        String s=Integer.toString(Math.min(99,n));
        float h=Math.max(10f,altoTexto*1.05f),w=l.ancho(s,h),b=Math.max(r*.3f,w*.5f+h*.28f),x=cx+r*.72f,y=cy+r*.72f;
        l.disco(x,y,b,alfa(TINTA,o));
        l.aro(x,y,b,Math.max(1.2f,b*.12f),alfa(n==0?NIVEL[2]:MARFIL,o*.8f));
        l.texto(s,x-w*.5f,y+h*.36f,h,alfa(n==0?NIVEL[2]:MARFIL,o));
    }

    /** The orange badge at a key's upper right: how it is used. */
    static void insignia(Lapiz l,int gesto,float cx,float cy,float r,float opacidad){
        float o=Math.max(.25f,Math.min(1f,opacidad)),b=r*.235f,gx=cx+r*.69f,gy=cy-r*.69f;
        l.disco(gx,gy,b,alfa(TINTA,o));
        l.aro(gx,gy,b,Math.max(1.2f,b*.15f),alfa(NARANJA,o));
        gesto(l,gesto,gx,gy,b,alfa(MARFIL,o));
    }
    /** A key that is being slid (the ammunition, the coatings): a mark over it and one under it, the way the finger
     *  can go; the one it last went (`hacia`: 1 up, -1 down, 0 neither) in gold. */
    static void deslizando(Lapiz l,float cx,float cy,float r,float opacidad,int hacia){
        float o=Math.max(.25f,Math.min(1f,opacidad)),a=r*.3f,g=Math.max(2f,r*.09f),lejos=r*1.34f;
        for(int lado=-1;lado<=1;lado+=2){
            float y=cy-lado*lejos;
            int tinta=alfa(lado==hacia?ORO:MARFIL,o*(lado==hacia?1f:.72f));
            l.linea(cx-a,y+lado*a*.55f,cx,y-lado*a*.45f,g,tinta);
            l.linea(cx,y-lado*a*.45f,cx+a,y+lado*a*.55f,g,tinta);
        }
    }

    /** How the key is used, in the badge: a dot (a touch), three (a chain), a bar (hold), a turning arrow (charge and
     *  let go), two chevrons (quick touches), a sight (aim), an arrow up and one down (slide). */
    private static void gesto(Lapiz l,int gesto,float x,float y,float b,int tinta){
        float g=Math.max(1.2f,b*.2f);
        switch(gesto){
            case ZaxVivos.TOQUE:l.disco(x,y,b*.3f,tinta);break;
            case ZaxVivos.CADENA:
                for(int i=-1;i<=1;i++)l.disco(x+i*b*.44f,y,b*.165f,tinta);
                break;
            case ZaxVivos.MANTENER:l.linea(x-b*.42f,y,x+b*.42f,y,g*1.25f,tinta);break;
            case ZaxVivos.CARGA:
                l.arco(x,y,b*.44f,-40f,270f,g,tinta);
                l.disco(x+b*.44f*(float)Math.cos(Math.toRadians(-40)),y+b*.44f*(float)Math.sin(Math.toRadians(-40)),g*.95f,tinta);
                break;
            case ZaxVivos.REPETIR:
                for(int i=0;i<2;i++){
                    float ox=x-b*.36f+i*b*.42f;
                    l.linea(ox,y-b*.34f,ox+b*.3f,y,g,tinta);l.linea(ox+b*.3f,y,ox,y+b*.34f,g,tinta);
                }
                break;
            case ZaxVivos.APUNTAR:
                l.aro(x,y,b*.44f,g*.8f,tinta);l.disco(x,y,b*.15f,tinta);
                break;
            case ZaxVivos.DESLIZAR:
                for(int lado=-1;lado<=1;lado+=2){
                    float py=y-lado*b*.5f;
                    l.linea(x-b*.3f,py+lado*b*.3f,x,py,g,tinta);l.linea(x,py,x+b*.3f,py+lado*b*.3f,g,tinta);
                }
                l.linea(x,y-b*.44f,x,y+b*.44f,g*.8f,tinta);
                break;
            default:break;
        }
    }

    /** The key's own picture while it becomes another: how wide it is drawn (1 to 0 to 1, a card turning) and which
     *  face shows, `t` milliseconds into a turn of GIRO_MS. */
    static final int GIRO_MS=180;
    static float anchoDelGiro(long t){
        if(t<0 || t>=GIRO_MS)return 1f;
        return Math.max(.04f,(float)Math.abs(Math.cos(Math.PI*t/GIRO_MS)));
    }
    static boolean caraNueva(long t){return t<0 || t*2>=GIRO_MS;}
    /** How much of itself a key that waits shows. */
    static final float ATENUADA=.36f;
}
