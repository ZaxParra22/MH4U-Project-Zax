// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * (0.2.0-beta, candidate 96; Zax approved docs/propuestas/2026-11-29-mandos-1-de-2.png and -2-de-2.png: «compatibilidad
 * total con PS, Xbox y genéricos… un mapeado donde se pueda probar los botones, calibrar… y debajo configuraciones para
 * el control y para cazar») «Mandos»: what each input of a controller does (three styles to start from, and the player's
 * own reassignments), its calibration, and the settings for the controller and for hunting. All of it is kept here
 * (SharedPreferences «mandos») and handed to the engine (zax_mandos.h) whenever it changes and when the game starts.
 * With an engine older than 96 the natives are missing: everything here answers «no» and nothing breaks.
 */
final class ZaxMandos {
    private ZaxMandos() {}
    private static native void nativeConfig(int[] cfg);
    private static native int nativeVivo(float[] out);
    private static native String nativeNombre();
    private static native void nativeProbar(boolean on);
    private static native void nativeVibrar(int ms);

    // ---- the inputs, as the engine numbers them: SDL's buttons, then the two triggers
    static final int SUR=0,ESTE=1,OESTE=2,NORTE=3,ATRAS=4,GUIA=5,INICIO=6,CLIC_IZQ=7,CLIC_DER=8,HOMBRO_IZQ=9,HOMBRO_DER=10,
            ARRIBA=11,ABAJO=12,IZQUIERDA=13,DERECHA=14,EXTRA=15,TRASERO_D1=16,TRASERO_I1=17,TRASERO_D2=18,TRASERO_I2=19,PANEL=20,
            GATILLO_IZQ=26,GATILLO_DER=27,ENTRADAS=28;
    // ---- what an input does (zax_mandos.h Accion, same order)
    static final int A_A=0,A_B=1,A_X=2,A_Y=3,A_L=4,A_R=5,A_ZL=6,A_ZR=7,A_START=8,A_SELECT=9,A_UP=10,A_DOWN=11,A_LEFT=12,A_RIGHT=13,
            A_ESPECIAL=14,A_FIJAR=15,A_CAMARA=16,A_PATADA=17,A_SALTAR=18,A_MENU=19,A_OBJ_ANT=20,A_OBJ_SIG=21,A_RUEDA=22,ACCIONES=23;
    /** The actions' names in the menu: what they do in the game, never a console letter. */
    static final String[] ACCIONES_NOMBRE={
        "Confirmar y golpe secundario","Volver y rodar","Ataque principal","Envainar y usar objeto","Cámara y objetos",
        "Correr, guardia y acción del arma","Gatillo izquierdo de la consola","Gatillo derecho de la consola","Menú del juego",
        "Mapa y selección","Arriba","Abajo","Izquierda","Derecha",
        "Acción especial (dos botones)","Fijar monstruo","Cámara detrás del cazador","Patada","Saltar escena","Menú del port",
        "Objeto anterior","Objeto siguiente","Rueda de objetos (mantener)"};
    static final String[] ESTILOS={"Como en la 3DS","Moderno","Personalizado"};
    static final int ESTILO_3DS=0,ESTILO_MODERNO=1,ESTILO_PROPIO=2;

    private static final int C_FIJOS=19;  // (zax_mandos.h kCfgFijos)

    static SharedPreferences prefs(Context c){return c.getSharedPreferences("mandos",0);}
    static int get(Context c,String k,int def){return prefs(c).getInt(k,def);}
    static void set(Context c,String k,int v){prefs(c).edit().putInt(k,v).apply();enviar(c);}

    /** The table of a style: one input per action, -1 none. `porNombre`: the controller's letters as the console's. */
    static int[] mapaDe(int estilo,boolean porNombre){
        int[] m=new int[ACCIONES];java.util.Arrays.fill(m,-1);
        m[A_B]=porNombre?ESTE:SUR;m[A_A]=porNombre?SUR:ESTE;m[A_X]=porNombre?OESTE:NORTE;m[A_Y]=porNombre?NORTE:OESTE;
        m[A_L]=HOMBRO_IZQ;m[A_R]=HOMBRO_DER;m[A_ZL]=GATILLO_IZQ;m[A_ZR]=GATILLO_DER;
        // (0.0.1, Zax: «que sirva para activar el menú radial y el joystick derecho para girar… es con L1 o LB») the item
        // wheel on the left shoulder in every style, together with the console's L: held, the wheel comes up; the right
        // stick chooses, and until it moves the button keeps doing the console's (the engine, zax_mandos.h)
        m[A_RUEDA]=HOMBRO_IZQ;
        m[A_SELECT]=ATRAS;m[A_START]=INICIO;m[A_UP]=ARRIBA;m[A_DOWN]=ABAJO;m[A_LEFT]=IZQUIERDA;m[A_RIGHT]=DERECHA;
        m[A_FIJAR]=CLIC_DER;
        if(estilo==ESTILO_MODERNO){
            // the strong move on the right trigger, the camera behind on the left stick's click, the port's menu on the
            // touch panel / the extra button (the item wheel was on the left trigger: on the left shoulder now, above)
            m[A_ZR]=-1;m[A_ESPECIAL]=GATILLO_DER;
            m[A_CAMARA]=CLIC_IZQ;m[A_MENU]=PANEL;
        }
        return m;
    }
    /** The table in use: the style's, or the player's own (a copy of a style he changed). */
    static int[] mapa(Context c){
        int estilo=get(c,"estilo",ESTILO_3DS);
        boolean nombre=get(c,"porNombre",0)==1;
        if(estilo!=ESTILO_PROPIO)return mapaDe(estilo,nombre);
        int[] m=mapaDe(get(c,"base",ESTILO_MODERNO),nombre);
        String s=prefs(c).getString("mapa",null);
        if(s!=null){
            String[] p=s.split(",");
            for(int i=0;i<Math.min(p.length,ACCIONES);i++)try{m[i]=Integer.parseInt(p[i].trim());}catch(NumberFormatException ignored){}
        }
        return m;
    }
    /** Reassign one action (the table becomes the player's own, from the style he was on). */
    static void asignar(Context c,int accion,int entrada){
        int[] m=mapa(c);
        if(get(c,"estilo",ESTILO_3DS)!=ESTILO_PROPIO)prefs(c).edit().putInt("base",get(c,"estilo",ESTILO_3DS)).apply();
        m[accion]=entrada;
        StringBuilder b=new StringBuilder();for(int i=0;i<m.length;i++){if(i>0)b.append(',');b.append(m[i]);}
        prefs(c).edit().putInt("estilo",ESTILO_PROPIO).putString("mapa",b.toString()).apply();
        enviar(c);
    }
    /** The other actions on the same input (a warning in the list, not a refusal: two things on one button is allowed). */
    static String choque(Context c,int accion,int entrada){
        if(entrada<0)return null;
        int[] m=mapa(c);
        for(int i=0;i<m.length;i++)if(i!=accion && m[i]==entrada)return ACCIONES_NOMBRE[i];
        return null;
    }

    /** All the settings and the table to the engine. */
    static void enviar(Context c){
        int[] v=new int[C_FIJOS+ACCIONES];
        v[0]=1;
        v[1]=get(c,"dzIzq",10);v[2]=get(c,"dzIzqFuera",95);v[3]=get(c,"dzDer",12);v[4]=get(c,"dzDerFuera",95);
        v[5]=get(c,"anti",0);v[6]=get(c,"curva",1);v[7]=get(c,"gatillo",50);v[8]=get(c,"vibra",80);v[9]=get(c,"luz",1);
        v[10]=get(c,"giro",1);v[11]=get(c,"giroSens",100);v[12]=get(c,"camX",100);v[13]=get(c,"camY",100);
        v[14]=get(c,"invX",0);v[15]=get(c,"invY",0);v[16]=get(c,"correr",0);v[17]=get(c,"resistencia",1);v[18]=get(c,"invGiro",0);
        System.arraycopy(mapa(c),0,v,C_FIJOS,ACCIONES);
        // (0.0.1) with the radial menu off, its input holds nothing back: the right stick stays the camera's
        if(!ZaxMod.portWheel(c))v[C_FIJOS+A_RUEDA]=-1;
        try{nativeConfig(v);}catch(UnsatisfiedLinkError ignored){}
    }

    // ---- live
    static final int V_N=45;
    /** The controller as the engine reads it now (zax_mandos.h nativeVivo's order), or null without one / an old engine. */
    static float[] vivo(){
        float[] v=new float[V_N];
        try{return nativeVivo(v)==V_N?v:null;}catch(UnsatisfiedLinkError e){return null;}
    }
    static boolean motorListo(){try{nativeVivo(new float[V_N]);return true;}catch(UnsatisfiedLinkError e){return false;}}
    static String nombre(){try{String n=nativeNombre();return n==null?"":n;}catch(UnsatisfiedLinkError e){return "";}}
    /** (0.0.5c) the game gets nothing from the controller while any of the port's own screens reads it (the tester, the
     *  menu driven with the controller): each asks and lets go, the engine is told on the first and the last. */
    private static int lectores;
    static void probar(boolean on){
        lectores=Math.max(0,lectores+(on?1:-1));
        try{nativeProbar(lectores>0);}catch(UnsatisfiedLinkError ignored){}
    }
    static void vibrar(int ms){try{nativeVibrar(ms);}catch(UnsatisfiedLinkError ignored){}}
    /** Whether a controller is being used: its last input after the last touch on the screen. */
    static boolean enUso(float[] v,long msDesdeToque){
        return v!=null && v[0]>0 && v[40]>=0 && v[40]<msDesdeToque;
    }

    // ---- how its inputs are called: by the controller's family (SDL's type), or as the player chose
    static final int SIMB_AUTO=0,SIMB_PS=1,SIMB_XBOX=2,SIMB_GENERICO=3,SIMB_NINTENDO=4;
    /** The choices of «Símbolos en pantalla», in their order, and the family each stands for. */
    static final String[] SIMBOLOS={"Automático","PlayStation","Xbox","Nintendo","Genérico"};
    static final int[] SIMBOLOS_FAMILIA={SIMB_AUTO,SIMB_PS,SIMB_XBOX,SIMB_NINTENDO,SIMB_GENERICO};
    static int familia(Context c,float[] v){
        int elegido=get(c,"simbolos",SIMB_AUTO);
        if(elegido!=SIMB_AUTO)return elegido;
        int tipo=v==null?0:(int)v[1];
        // SDL_GamepadType: 2 Xbox 360, 3 Xbox One, 4 PS3, 5 PS4, 6 PS5
        if(tipo==4||tipo==5||tipo==6)return SIMB_PS;
        if(tipo==2||tipo==3)return SIMB_XBOX;
        // (0.0.5c, Zax: «que cambie según el formato: Xbox, PS, Switch») SDL_GamepadType 7 Pro, 8/9/10 the Joy-Cons
        if(tipo>=7&&tipo<=10)return SIMB_NINTENDO;
        return SIMB_GENERICO;
    }
    static String nombreEntrada(int familia,int i){
        if(i<0)return "Sin asignar";
        switch(i){
            case SUR:return familia==SIMB_PS?"Cruz":familia==SIMB_XBOX?"A":familia==SIMB_NINTENDO?"B":"Botón 1 (abajo)";
            case ESTE:return familia==SIMB_PS?"Círculo":familia==SIMB_XBOX?"B":familia==SIMB_NINTENDO?"A":"Botón 2 (derecha)";
            case OESTE:return familia==SIMB_PS?"Cuadrado":familia==SIMB_XBOX?"X":familia==SIMB_NINTENDO?"Y":"Botón 3 (izquierda)";
            case NORTE:return familia==SIMB_PS?"Triángulo":familia==SIMB_XBOX?"Y":familia==SIMB_NINTENDO?"X":"Botón 4 (arriba)";
            case ATRAS:return familia==SIMB_PS?"Crear":familia==SIMB_XBOX?"Vista":familia==SIMB_NINTENDO?"−":"Select";
            case GUIA:return familia==SIMB_NINTENDO?"Home":"Botón central";
            case INICIO:return familia==SIMB_PS?"Options":familia==SIMB_XBOX?"Menú":familia==SIMB_NINTENDO?"+":"Start";
            case CLIC_IZQ:return familia==SIMB_PS?"L3":familia==SIMB_XBOX?"Clic palanca izq.":"Clic izquierdo";
            case CLIC_DER:return familia==SIMB_PS?"R3":familia==SIMB_XBOX?"Clic palanca der.":"Clic derecho";
            case HOMBRO_IZQ:return familia==SIMB_PS?"L1":familia==SIMB_XBOX?"LB":familia==SIMB_NINTENDO?"L":"Hombro izquierdo";
            case HOMBRO_DER:return familia==SIMB_PS?"R1":familia==SIMB_XBOX?"RB":familia==SIMB_NINTENDO?"R":"Hombro derecho";
            case ARRIBA:return "Cruceta arriba";
            case ABAJO:return "Cruceta abajo";
            case IZQUIERDA:return "Cruceta izquierda";
            case DERECHA:return "Cruceta derecha";
            case EXTRA:return familia==SIMB_XBOX?"Compartir":familia==SIMB_PS?"Micrófono":familia==SIMB_NINTENDO?"Captura":"Extra";
            case TRASERO_D1:return "Trasero P1";
            case TRASERO_I1:return "Trasero P3";
            case TRASERO_D2:return "Trasero P2";
            case TRASERO_I2:return "Trasero P4";
            case PANEL:return "Panel táctil";
            case GATILLO_IZQ:return familia==SIMB_PS?"L2":familia==SIMB_XBOX?"LT":familia==SIMB_NINTENDO?"ZL":"Gatillo izquierdo";
            case GATILLO_DER:return familia==SIMB_PS?"R2":familia==SIMB_XBOX?"RT":familia==SIMB_NINTENDO?"ZR":"Gatillo derecho";
            default:return "Extra "+(i-20);
        }
    }

    /** (0.0.5c) the button that confirms in the port's own screens, and the one that goes back: Nintendo's are swapped. */
    static int confirmar(int familia){return familia==SIMB_NINTENDO?ESTE:SUR;}
    static int volver(int familia){return familia==SIMB_NINTENDO?SUR:ESTE;}

    // ---- (0.0.5c, Zax: «simplifica algunas funciones de mando, como que solo se auto ajuste») «Ajuste automático»
    private static float ruidoIzq,ruidoDer,alcanceIzq,alcanceDer;private static long quieto,guardado;
    /** On: the sticks' own rest (how much they wobble untouched) gives their inner dead zone, and how far they really
     *  reach gives the outer one; measured while the controller is used, saved when it changes. */
    static void autoAjuste(Context c,float[] v){
        if(v==null||v[0]==0||get(c,"auto",1)==0)return;
        long ahora=android.os.SystemClock.uptimeMillis();
        boolean botones=false;for(int i=0;i<ENTRADAS;i++)if(v[2+i]>.5f){botones=true;break;}
        float mi=(float)Math.hypot(v[30],v[31]),md=(float)Math.hypot(v[32],v[33]);
        // at rest: the wobble, kept as the largest seen in the last few seconds
        if(!botones && mi<.3f && md<.3f){
            if(quieto==0)quieto=ahora;
            if(ahora-quieto>600){ruidoIzq=Math.max(ruidoIzq*.995f,mi);ruidoDer=Math.max(ruidoDer*.995f,md);}
        }else quieto=0;
        if(mi>.6f)alcanceIzq=Math.max(alcanceIzq,Math.min(1f,mi));
        if(md>.6f)alcanceDer=Math.max(alcanceDer,Math.min(1f,md));
        if(ahora-guardado<5000)return;
        guardado=ahora;
        cambia(c,"dzIzq",Math.max(4,Math.min(25,Math.round(ruidoIzq*100)+4)));
        cambia(c,"dzDer",Math.max(4,Math.min(25,Math.round(ruidoDer*100)+4)));
        if(alcanceIzq>.6f)cambia(c,"dzIzqFuera",Math.max(80,Math.min(100,Math.round(alcanceIzq*100)-2)));
        if(alcanceDer>.6f)cambia(c,"dzDerFuera",Math.max(80,Math.min(100,Math.round(alcanceDer*100)-2)));
    }
    private static void cambia(Context c,String k,int v){if(Math.abs(get(c,k,-100)-v)>=2)set(c,k,v);}
}
