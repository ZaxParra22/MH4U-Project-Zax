// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * (0.2.0-beta, candidate 96; Zax approved docs/propuestas/2026-11-29-tipo-de-control-1..3-de-3.png: «nuestros controles
 * Zax Control… junto a otros tipos, uno que diga Custom, con su laboratorio y plantilla… y los clásicos de 3DS») Which
 * buttons are played with: Zax Control (ours), Clásico 3DS (the console's, fixed) or Custom (the player's profiles: each
 * born from a template and filled in the button lab). Kept in SharedPreferences «tipos_control». Every type keeps its
 * own places: Zax Control and Clásico 3DS in the usual layout (their keys have their own names), each Custom profile
 * under its own prefix in the same layout (ZaxMotorControls).
 */
final class ZaxTipoControl {
    private ZaxTipoControl() {}
    static final int ZAX=0,CLASICO=1,CUSTOM=2;
    // (0.0.5c, Zax: «Custom se quita… el clásico 3DS, con ese renombre: Control básico, botones de 3DS; puedes asignar
    // macros, skin») two types: Zax Control and Control básico (the console's buttons, with its own lab buttons and skin)
    static final String[] TIPOS={"Zax Control","Control básico","Custom"};
    /** A Custom profile's base: nothing but the stick and the gear, our keys, or the console's. */
    static final int BASE_BLANCO=0,BASE_ZAX=1,BASE_CLASICO=2;
    static final int MAX_PERFILES=5;
    // ---- the console's bits as the touch controls send them (ZL and ZR: bits 14 and 15, val_habar_input.h)
    static final int A=1,B=2,SELECT=4,START=8,DERECHA=16,IZQUIERDA=32,ARRIBA=64,ABAJO=128,R=256,L=512,X=1024,Y=2048,ZL=1<<14,ZR=1<<15;
    /** The console's buttons in the lab's picker (their letters are shown only there and in Clásico 3DS: Zax's call). */
    static final int[] CONSOLA={A,B,X,Y,L,R,ZL,ZR,START,SELECT,ARRIBA,ABAJO,IZQUIERDA,DERECHA};
    static final String[] CONSOLA_NOMBRE={"A","B","X","Y","L","R","ZL","ZR","START","SELECT","Arriba","Abajo","Izquierda","Derecha"};

    static SharedPreferences prefs(Context c){return c.getSharedPreferences("tipos_control",0);}
    static int tipo(Context c){int t=prefs(c).getInt("tipo",ZAX);return t==CLASICO||t==CUSTOM?CLASICO:ZAX;}
    static void tipo(Context c,int t){prefs(c).edit().putInt("tipo",t).apply();}
    static boolean cambioRapido(Context c){return prefs(c).getBoolean("cambioRapido",true);}
    static void cambioRapido(Context c,boolean on){prefs(c).edit().putBoolean("cambioRapido",on).apply();}

    /** (98) One colour for every button of every type (0: as they are). */
    static int colorBotones(Context c){return 0;}  // (0.0.5c, Zax: «que no se permita el cambio de color… solo es blanco y negro»)
    static void colorBotones(Context c,int argb){prefs(c).edit().putInt("colorBotones",argb).apply();}
    /** A lab button's border: its own colour by code when it has one, else the one chosen from the port's seven. */
    static int borde(JSONObject b){
        return COLORES[Math.max(0,Math.min(COLORES.length-1,b.optInt("color",0)))];  // (0.0.5c: white or black only)
    }
    // ---- the Custom profiles
    static JSONArray perfiles(Context c){
        try{
            JSONArray a=new JSONArray(prefs(c).getString("perfiles","[]"));
            if(a.length()==0){a.put(nuevo("Mi perfil",BASE_ZAX,false));guardar(c,a);}
            return a;
        }catch(JSONException e){return new JSONArray();}
    }
    static void guardar(Context c,JSONArray a){prefs(c).edit().putString("perfiles",a.toString()).apply();}
    static int actual(Context c){
        int n=perfiles(c).length();
        return Math.max(0,Math.min(n-1,prefs(c).getInt("perfil",0)));
    }
    static void actual(Context c,int i){prefs(c).edit().putInt("perfil",i).apply();}
    static JSONObject perfil(Context c){
        JSONArray a=perfiles(c);
        return a.length()==0?nuevo("Mi perfil",BASE_ZAX,false):a.optJSONObject(actual(c));
    }
    static JSONObject nuevo(String nombre,int base,boolean espejo){
        try{
            return new JSONObject().put("nombre",nombre).put("base",base).put("espejo",espejo)
                    .put("clave","q"+Long.toString(System.currentTimeMillis()%1000000000L,36)).put("botones",new JSONArray());
        }catch(JSONException e){throw new IllegalStateException(e);}
    }
    /** Replace the profile in use (after the lab or the profile page changed it). */
    static void guardarActual(Context c,JSONObject p){
        try{JSONArray a=perfiles(c);a.put(actual(c),p);guardar(c,a);}catch(JSONException ignored){}
    }
    /** (171, Zax, 6-12-2026: «los botones creados en 3DS se quedan en 3DS, no figuran en el otro tipo») The lab's
     *  buttons belong to the type they were made in: Zax Control's, Clásico 3DS's, or a Custom profile's. This is what
     *  holds the list ("botones") of a type: the Custom profile in use, or the type's own. The first time
     *  Clásico 3DS's list is asked for with that type in use, it starts with the buttons made until now (they were all
     *  kept in the Custom profile, and Zax made his with Clásico 3DS in use); Zax Control's starts empty. */
    static JSONObject portador(Context c,int tipo){
        if(tipo==CUSTOM)return perfil(c);
        String clave=tipo==CLASICO?"propiosClasico":"propiosZax";
        try{
            String saved=prefs(c).getString(clave,null);
            JSONObject p=saved!=null?new JSONObject(saved):new JSONObject().put("nombre",TIPOS[tipo]);
            if(saved==null && tipo==CLASICO && tipo(c)==CLASICO){  // (the ones made so far were made with Clásico 3DS in use)
                JSONArray antes=perfil(c).optJSONArray("botones");
                p.put("botones",antes!=null?new JSONArray(antes.toString()):new JSONArray());
                prefs(c).edit().putString(clave,p.toString()).apply();
            }
            if(p.optJSONArray("botones")==null)p.put("botones",new JSONArray());
            return p;
        }catch(JSONException e){
            try{return new JSONObject().put("nombre",TIPOS[tipo]).put("botones",new JSONArray());}catch(JSONException never){throw new IllegalStateException(never);}
        }
    }
    static JSONObject portador(Context c){return portador(c,tipo(c));}
    static void guardarPortador(Context c,JSONObject p){
        int t=tipo(c);
        if(t==CUSTOM)guardarActual(c,p);
        else prefs(c).edit().putString(t==CLASICO?"propiosClasico":"propiosZax",p.toString()).apply();
    }
    /** The prefix of this profile's places in the layout. */
    static String prefijo(JSONObject p){return p==null?"":p.optString("clave","q")+"_";}

    // ---- one button made in the lab
    static final int QUE_BOTON=0,QUE_COMBINACION=1,QUE_SECUENCIA=2,QUE_FUNCION=3;
    static final String[] QUE={"Un botón","Combinación","Secuencia","Función del port"};
    static final int PULSA_TOQUE=0,PULSA_MANTENER=1,PULSA_INTERRUPTOR=2,PULSA_TURBO=3,PULSA_DESLIZAR=4,PULSA_DOBLE=5;
    static final String[] PULSA={"Toque","Mantener","Interruptor","Turbo","Deslizar","Doble toque"};
    static final int CUANDO_SIEMPRE=0,CUANDO_CAZA=1,CUANDO_PUEBLO=2,CUANDO_FUERA=3,CUANDO_ENFUNDADA=4;
    static final String[] CUANDO={"Siempre","En la caza","Pueblo y menús","Arma fuera","Arma enfundada"};
    static final String[] FUNCION={"Fijar monstruo","Saltar escena","Menú del port","Patada","Diálogo rápido"};
    static final String[] FORMA={"Círculo","Píldora","Cuadrado"};
    static final int[] COLORES={0xffeeeeee,0xff1a1a1a};  // (0.0.5c, Zax: «solo es blanco y negro»)
    static final String[] COLORES_NOMBRE={"Blanco","Negro"};
    /** The pictures a lab button can take: the port's own (never another game's). */
    static final String[] ICONOS={"zax-gs-confirmar","zax-gs-volver","combat_ataque_basico","combat_impulso","combat_evasion_superior",
            "combat_evasion_inferior","combat_envainar","combat_rodar","combat_patada","combat_carga","combat_explosion","zax-gs-ascendente",
            "zax-gs-guardia","zax-gs-horizontal","zax-gs-use","zax-gs-gather","zax-gs-mapa","zax-gs-rueda","zax-gs-saltar","zax-gs-subir",
            "zax-gs-bajar","zax-gs-izquierda","zax-gs-derecha","zax-gs-dialogo-rapido","correr","mira_libre"};
    static final String[] SENTIDOS={"Arriba","Derecha","Abajo","Izquierda"};

    static JSONObject botonNuevo(int n){
        try{
            return new JSONObject().put("id",n).put("nombre","").put("que",QUE_COMBINACION).put("mascara",X|A)
                    .put("pasos",new JSONArray()).put("funcion",0).put("pulsa",PULSA_TOQUE).put("sentido",0)
                    .put("icono","combat_impulso").put("forma",0).put("tam",100).put("color",0).put("verNombre",true)
                    .put("cuando",CUANDO_SIEMPRE).put("armas",0);  // (171, Zax: «no se muestran los botones creados en el juego»: it was «En la caza»)
        }catch(JSONException e){throw new IllegalStateException(e);}
    }
    /** (171, Zax: «en cómo se ve no quiero iconos, solo que sea A + B, o Y+A, A+B+Y…») What a lab button shows on its
     *  face: the letters of what it sends (a combination «A+B», a sequence «A›X», a port's function by its word). */
    /** (0.0.5c, Zax: «los botones añadidos, que no salgan con el nombre de botón 1, botón 2») a lab button's name: the
     *  player's own, else what it does (its letters, a sequence «A › X», or the port's function). */
    static String nombre(JSONObject b){
        if(b==null)return "";
        String n=b.optString("nombre","").trim();
        if(!n.isEmpty() && !n.matches("(Botón|Button)( \\d+)?"))return n;
        int que=b.optInt("que",QUE_COMBINACION);
        if(que==QUE_FUNCION)return ZaxLang.t(FUNCION[Math.max(0,Math.min(FUNCION.length-1,b.optInt("funcion",0)))]);
        String c=cara(b);
        return c.isEmpty()?(ZaxLang.english()?"New button":"Botón nuevo"):c;
    }
    static String cara(JSONObject def){
        if(def==null)return "";
        int que=def.optInt("que",QUE_COMBINACION);
        if(que==QUE_FUNCION)return new String[]{"Fijar","Saltar","Menú","Patada","Diálogo"}[Math.max(0,Math.min(4,def.optInt("funcion",0)))];
        if(que==QUE_SECUENCIA){
            JSONArray pasos=def.optJSONArray("pasos");
            StringBuilder b=new StringBuilder();
            for(int i=0;pasos!=null && i<pasos.length();i++){
                if(i==4){b.append("…");break;}
                JSONArray paso=pasos.optJSONArray(i);if(paso==null)continue;
                if(b.length()>0)b.append("›");b.append(letras(paso.optInt(0)));
            }
            return b.length()==0?"…":b.toString();
        }
        return letras(def.optInt("mascara",0));
    }
    private static final String[] CONSOLA_CORTO={"A","B","X","Y","L","R","ZL","ZR","START","SELECT","↑","↓","←","→"};
    static String letras(int m){
        StringBuilder b=new StringBuilder();
        for(int i=0;i<CONSOLA.length;i++)if((m&CONSOLA[i])!=0){if(b.length()>0)b.append("+");b.append(CONSOLA_CORTO[i]);}
        return b.length()==0?"…":b.toString();
    }
    static String nombreMascara(int m){
        if(m==0)return "nada";
        StringBuilder b=new StringBuilder();
        for(int i=0;i<CONSOLA.length;i++)if((m&CONSOLA[i])!=0){if(b.length()>0)b.append(" + ");b.append(CONSOLA_NOMBRE[i]);}
        return b.toString();
    }

    /**
     * A lab button at work: what it holds on the console's buttons now, as its press mode makes it. The same class runs
     * the game's button and the lab's test bench (which only lights what it would send).
     */
    static final class Ejecucion {
        interface Salida{void cambio(int bits);void funcion(int f,boolean abajo);}
        final JSONObject def;
        private final Salida salida;
        private final Handler h=new Handler(Looper.getMainLooper());
        private int bits;
        private boolean interruptor,turbo;
        private long ultimoToque=-10000;
        private int generacion;
        private float abajoX,abajoY;
        private boolean deslizo;
        Ejecucion(JSONObject def,Salida salida){this.def=def;this.salida=salida;}
        int bits(){return bits;}
        boolean encendido(){return interruptor;}
        private int mascara(){return def.optInt("mascara",0);}
        private void poner(int b){if(b!=bits){bits=b;salida.cambio(b);}}
        private void pulso(int b,long ms){
            final int g=++generacion;poner(b);
            h.postDelayed(()->{if(g==generacion)poner(0);},ms);
        }
        private void secuencia(){
            JSONArray pasos=def.optJSONArray("pasos");
            if(pasos==null || pasos.length()==0){pulso(mascara(),90);return;}
            final int g=++generacion;long t=0;
            for(int i=0;i<pasos.length();i++){
                JSONArray p=pasos.optJSONArray(i);if(p==null)continue;
                final int m=p.optInt(0,0);final long dur=Math.max(40,p.optLong(1,90)),hueco=Math.max(0,p.optLong(2,60));
                h.postDelayed(()->{if(g==generacion)poner(m);},t);
                h.postDelayed(()->{if(g==generacion)poner(0);},t+dur);
                t+=dur+hueco;
            }
        }
        private void disparar(boolean abajo){
            int que=def.optInt("que",QUE_BOTON);
            if(que==QUE_FUNCION){salida.funcion(def.optInt("funcion",0),abajo);return;}
            if(!abajo)return;
            if(que==QUE_SECUENCIA)secuencia();else pulso(mascara(),90);
        }
        void abajo(float x,float y){
            abajoX=x;abajoY=y;deslizo=false;
            long now=SystemClock.uptimeMillis();
            int que=def.optInt("que",QUE_BOTON),pulsa=def.optInt("pulsa",PULSA_TOQUE);
            switch(pulsa){
                case PULSA_MANTENER:
                    if(que==QUE_FUNCION)salida.funcion(def.optInt("funcion",0),true);
                    else if(que==QUE_SECUENCIA)secuencia();
                    else {generacion++;poner(mascara());}
                    break;
                case PULSA_INTERRUPTOR:
                    interruptor=!interruptor;
                    if(que==QUE_FUNCION)salida.funcion(def.optInt("funcion",0),interruptor);
                    else {generacion++;poner(interruptor?mascara():0);}
                    break;
                case PULSA_TURBO:{
                    turbo=true;final int g=++generacion;
                    Runnable r=new Runnable(){public void run(){
                        if(g!=generacion||!turbo)return;
                        poner(mascara());
                        h.postDelayed(()->{if(g==generacion)poner(0);},45);
                        h.postDelayed(this,110);
                    }};
                    if(que==QUE_FUNCION)salida.funcion(def.optInt("funcion",0),true);else r.run();
                    break;
                }
                case PULSA_DOBLE:
                    if(now-ultimoToque<=320){ultimoToque=-10000;disparar(true);}
                    else ultimoToque=now;
                    break;
                case PULSA_DESLIZAR:break;  // (on the way out: the finger must travel)
                default:disparar(true);
            }
        }
        void mover(float x,float y,float umbral){
            if(def.optInt("pulsa",PULSA_TOQUE)!=PULSA_DESLIZAR || deslizo)return;
            float dx=x-abajoX,dy=y-abajoY;
            if(Math.hypot(dx,dy)<umbral)return;
            int sentido=Math.abs(dx)>Math.abs(dy)?(dx>0?1:3):(dy>0?2:0);
            if(sentido==def.optInt("sentido",0)){deslizo=true;disparar(true);}
        }
        void arriba(){
            int que=def.optInt("que",QUE_BOTON),pulsa=def.optInt("pulsa",PULSA_TOQUE);
            if(pulsa==PULSA_MANTENER){
                if(que==QUE_FUNCION)salida.funcion(def.optInt("funcion",0),false);
                else if(que!=QUE_SECUENCIA){generacion++;poner(0);}
            }else if(pulsa==PULSA_TURBO){
                turbo=false;generacion++;poner(0);
                if(que==QUE_FUNCION)salida.funcion(def.optInt("funcion",0),false);
            }else if(pulsa==PULSA_TOQUE && que==QUE_FUNCION)salida.funcion(def.optInt("funcion",0),false);
        }
        void soltarTodo(){turbo=false;interruptor=false;generacion++;h.removeCallbacksAndMessages(null);poner(0);}
    }

    /** Whether a lab button shows now. */
    static boolean visible(JSONObject b,boolean hunt,boolean combat,boolean sheathed,int weapon,int flags){
        if((flags&ZaxWorldActions.CINEMATIC)!=0)return false;
        int armas=b.optInt("armas",0);
        if(armas!=0 && hunt && weapon>=0 && (armas&(1<<weapon))==0)return false;
        switch(b.optInt("cuando",CUANDO_SIEMPRE)){
            case CUANDO_CAZA:return combat;
            case CUANDO_PUEBLO:return !combat;
            case CUANDO_FUERA:return combat && !sheathed;
            case CUANDO_ENFUNDADA:return combat && sheathed;
            default:return true;
        }
    }
}
