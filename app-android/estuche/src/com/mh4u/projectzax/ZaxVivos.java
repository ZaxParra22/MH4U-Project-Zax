// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

/** (0.2.0-beta, Zax: «los botones que hemos mejorado ponlo a la versión alpha») «Botones vivos», as the sheets Zax
 *  approved draw them (docs/propuestas/2026-11-28-botones-vivos-*.png): what each of the six combat keys is this
 *  instant — its action's name, its picture, how it is used, its ring — from what the app itself knows for certain:
 *  the weapon out, the keys under a finger and for how long, the one just let go, and the hunter's action as the engine
 *  reports it (a number with no table yet: only its changes are used, to close a follow-up's window when its move ends).
 *
 *  Nothing here guesses a state the game keeps in its own memory (the demon mode, the phials, the ammunition, the
 *  meters). Since the engine reads the weapon's state from the game itself (ZaxArma: Zax, «intégralos según el código
 *  del juego»), those come from there: the charge's real level, the spirit and the demon gauges on the key's rim, the
 *  mode of the weapons that have two, the counts of shells, phials, rounds and extracts, the wyvern's fire cooling.
 *  With an engine that does not read it, or a number that is not what the game can hold, the key stays the alpha's,
 *  as the first sheet's rule says («si el juego no da el estado del arma, quedan los botones de hoy»), and the
 *  charge's level is counted from the hold's time at the game's own pace (Zax, candidate 94: «las velocidades de las
 *  armas vivas están muy adelantadas, que coordinen con el juego»: its clock ticks sixty times a second, and the levels
 *  are its own tables': the great sword's at 50, 100 and 140 ticks, the hammer's and the bow's every 60).
 *
 *  A key whose strong action is ready shines (Zax: «los botones que brillen», «acción fuerte lista»): the charge at its
 *  best, the phials or the gauge that let the weapon do its strong move, the mode that is on.
 *
 *  No Android here: the rules run and are tested on a plain JVM (apk/tests-java/vivos). */
final class ZaxVivos {
    static final int ATAQUE=0,IMPULSO=1,SUPERIOR=2,INFERIOR=3,ENVAINAR=4,RODAR=5,TECLAS=6;
    static int tecla(String id){
        switch(id){
            case "ataque":return ATAQUE;case "impulso":return IMPULSO;case "superior":return SUPERIOR;
            case "inferior":return INFERIOR;case "envainar":return ENVAINAR;case "rodar":return RODAR;default:return -1;
        }
    }
    // The weapons, as the engine numbers them (ZaxWeaponProfile; 15 is the bow with its second control type).
    static final int GRAN_ESPADA=0,ESPADA_ESCUDO=1,MARTILLO=2,LANZA=3,BALLESTA_PESADA=4,BALLESTA_LIGERA=6,ESPADA_LARGA=7,
            HACHA_ESPADA=8,LANZA_PISTOLA=9,ARCO=10,ESPADAS_DOBLES=11,CORNAMUSA=12,GLAIVE=13,HACHA_CARGADA=14,ARCO_2=15;

    static final int IGUAL=0,CAMBIA=1,ATENUADO=2;
    static final int SIN_ARO=0,ARO_CARGA=1,ARO_VENTANA=2;
    static final int SIN_GESTO=0,TOQUE=1,CADENA=2,MANTENER=3,CARGA=4,REPETIR=5,APUNTAR=6,DESLIZAR=7;
    /** The hold that starts a charge, how long a level's flash lasts and how long the flare of a key that begins to
     *  shine. */
    static final int MANTENER_MS=330,DESTELLO_MS=160,FULGOR_MS=450;
    /** The game's own clock, in ticks a second (its timers: the wyvern's fire cools 7200 ticks, two minutes), and its
     *  own tables for a charge: the great sword's levels 1, 2 and 3 at 50, 100 and 140 ticks and, held past 170, back
     *  to 2 (FUN_00c9a600); a level every 60 ticks for the hammer and the bow (FUN_00c9f970, FUN_00cb4994). */
    static final int TICS=60,NIVEL_TICS=60;
    private static final int[] TAJO={0,50,100,140,170};
    /** With no reading of the game's own: the hold, in milliseconds, at which a charge reaches `nivel` (1, 2, 3) with
     *  this weapon, by the game's own pace. A weapon that charges nothing keeps the alpha's own marks of a hold. */
    static int tiempoDeNivel(int arma,int nivel){
        int n=Math.max(1,Math.min(3,nivel));
        switch(arma){
            case GRAN_ESPADA:return TAJO[n]*1000/TICS;
            case MARTILLO:case ARCO:case ARCO_2:return n==1?MANTENER_MS:(n-1)*NIVEL_TICS*1000/TICS;
            default:return n==1?MANTENER_MS:n==2?950:1600;
        }
    }
    private static int tics(long ms){return (int)Math.min(100000L,Math.max(0L,ms)*TICS/1000L);}
    /** The great sword's level for the ticks held: 0 to 3, and 2 again past its best. */
    private static int nivelDelTajo(int tics){return tics<TAJO[1]?0:tics<TAJO[2]?1:tics<TAJO[3]?2:tics<TAJO[4]?3:2;}

    /** The colours of what the game's state puts on a key, as the sheets have them: the spirit's aura (none, white,
     *  yellow, red), the demon and archdemon gauges, the phial, the fire, a coating on the string, a count's dot. */
    static final int C_APAGADO=0xffb4b0a4,C_BLANCO=0xfff0f0f0,C_AMARILLO=0xffffd650,C_ROJO=0xfff04632,C_NARANJA=0xffff9628,
            C_DEMONIO=0xffeb3c32,C_ORO=0xffffbe3c,C_AZUL=0xff5aaaff,C_FUEGO=0xffff7828,C_VERDE=0xff5ac86e;
    /** The colour the group takes with the weapon's mode (the first sheet's «Color del modo»), 0 none. */
    static final int T_ROJO=0xff781418,T_ORO=0xff785610,T_NARANJA=0xff78380a,T_AZUL=0xff14346e;
    /** A vibration the keys ask for: a charge's level, its last one, a change of mode. */
    static final int SIN_PULSO=0,PULSO_NIVEL=1,PULSO_JUSTO=2,PULSO_MODO=3;
    private static final int[] EXTRACTOS={C_ROJO,C_BLANCO,C_NARANJA};
    /** The buttons a key presses when the rules give it others than its own (the 3DS's X, A and R). */
    static final int BOTON_X=1024,BOTON_A=1,BOTON_R=256;

    /** What one key shows. Null picture or name: the key's own (the alpha's). */
    static final class Vista {
        String icono,nombre;
        int estado,aro,nivel,niveles,gesto;
        /** A charge: how far toward its next level, 0 to 1. A window: what is left of it, 1 to 0. */
        float avance;
        /** 1 as a charge reaches a level, down to 0 in DESTELLO_MS. */
        float destello;
        /** A meter on the key's rim (the spirit, the demon gauge, the phial, the sword's energy): 0 to 1, under 0
         *  none; its colour; a mark on it (0 to 1, under 0 none). */
        float medidor,marca;
        int medidorColor;
        /** The meter or the glow beats: it is about to run out, or it is held full. */
        boolean late;
        /** A count over the key (shells, phials, rounds, extracts): how many places (0 none), which are lit (a bit
         *  each, the first the lowest), each one's colour (null: the usual one). */
        int puntos,puntosLlenos;
        int[] puntosColor;
        /** A count too long for dots: the number itself, under 0 none. */
        int cuenta;
        /** The action waits on a timer (the wyvern's fire): how much of the wait is left, 1 to 0. */
        float espera;
        /** The key shines (its colour, 0 none): its strong action is ready. */
        int brillo;
        /** 1 as the key begins to shine, down to 0 in FULGOR_MS. */
        float fulgor;
        /** The buttons the key presses instead of its own, 0 its own. */
        int teclas;
        /** The key takes this picture and leaves it without turning like a card (it comes and goes with the stick). */
        boolean sinGiro;
        /** (142, Zax: «la carga de la GS, el momento en que ataca, todas las armas… efectos más bellos») the weapon's own
         *  colour for its effects (0 none: the drawing of before); the blow that has just come out of this key: how far
         *  into its effect, 0 to 1 (under 0 none), its kind (ZaxVivosEfectos.CORTE…) and the slash's direction in
         *  degrees; and how the count's places look (0 dots, 1 phials, 2 shells). */
        int color;
        float golpe,golpeAngulo;
        int golpeEstilo,formaPuntos;
        /** (Zax: «solo en ataques medio y finales, no desde el comienzo») where in its chain the blow is: 1 the
         *  first (only its crescent), 2 a middle one (a short burst), 3 the last or a strong one (the full burst). */
        int golpeNivel;
        void limpiar(){
            icono=null;nombre=null;estado=IGUAL;aro=SIN_ARO;nivel=0;niveles=0;gesto=SIN_GESTO;avance=0;destello=0;
            medidor=-1f;marca=-1f;medidorColor=0;late=false;puntos=0;puntosLlenos=0;puntosColor=null;cuenta=-1;
            espera=0f;brillo=0;fulgor=0f;teclas=0;sinGiro=false;color=0;golpe=-1f;golpeAngulo=0f;golpeEstilo=0;formaPuntos=0;golpeNivel=1;
        }
    }

    /** A follow-up's window: open until its time runs out, or until the move it opened with is over. The hunter's
     *  action is a number with no table: the move running a quarter of a second after the window opened is taken as
     *  that move, and the window closes when the number moves on from it. With no number (-1), time alone. */
    /** (128) The charged slash's blow lands this long after the finger lets go: the absolute's key shows then. */
    static final int ESPERA_ABSOLUTO=700;
    private static final class Ventana {
        long desde=-1;int tope,a0,a1,espera;
        void abrir(long ahora,int tope,int accion){abrir(ahora,tope,accion,0);}
        /** (128) espera: the window takes presses from the start, but shows itself only once the blow has landed */
        void abrir(long ahora,int tope,int accion,int espera){desde=ahora;this.tope=tope;a0=accion;a1=-1;this.espera=espera;}
        void cerrar(){desde=-1;}
        boolean lista(long ahora){return desde>=0 && ahora-desde>=espera;}
        boolean abierta(long ahora,int accion){
            if(desde<0)return false;
            long t=ahora-desde;
            if(t>=tope){desde=-1;return false;}
            if(accion>=0 && a0>=0 && t>=250){
                if(a1<0){if(accion!=a0 || t>=600)a1=accion;}
                else if(accion!=a1){desde=-1;return false;}
            }
            return true;
        }
        float queda(long ahora){return desde<0?0f:Math.max(0f,Math.min(1f,1f-(ahora-desde-espera)/(float)(tope-espera)));}
    }

    private final Vista[] vistas=new Vista[TECLAS];
    private final long[] pulsada=new long[TECLAS];
    private final boolean[] fijo=new boolean[TECLAS],tocada=new boolean[TECLAS];
    private final String[] fijoIcono=new String[TECLAS],fijoNombre=new String[TECLAS];
    private final int[] fijoEstado=new int[TECLAS],fijoGesto=new int[TECLAS];
    private final String[] antesIcono=new String[TECLAS],antesNombre=new String[TECLAS];
    private final long[] cambio=new long[TECLAS];
    // (142) the blows: when each key's last one came out, and the key waiting for the game to begin its move (the
    // hunter's action moves on from what it was as the finger came down, or let go of a charge): only then the effect
    private final long[] golpeDesde=new long[TECLAS];
    private int esperaTecla=-1,esperaAccion=-1,esperaNivel;
    private long esperaDesde;
    // (Zax) the chain: blows close one after another are its middle and its last; a strong one (a charge at its best,
    // a key that shone) is always the last. And where a shot key was aimed (the key dragged as a stick), for its flash.
    private final int[] golpeNivel=new int[TECLAS];
    private long ultimoGolpe=Long.MIN_VALUE/2;
    private int paso;
    private final float[] apunte={-48f,-48f,-48f,-48f,-48f,-48f};
    static final int CADENA_MS=1150;
    /** How long a blow's effect lasts; how long the game is given to begin the move; with no reading of its action,
     *  how long after the touch the blow is drawn. */
    static final int GOLPE_MS=460,GOLPE_ESPERA_MS=1600,GOLPE_SIN_ACCION_MS=90;
    /** (145) How many blows came out with the game's move, and how many were waited for in vain: the log says it. */
    int golpesVistos,golpesPerdidos;
    private final Ventana ventana=new Ventana();
    private int arma=-2,accion=-1,espiritual,fase;
    private boolean fuera,fuerte;
    // (0.2.0-beta 122, Zax: «quiero recrear este ataque y adaptarlo a nuestros botones… considerando mis botones vivos»)
    // the great sword's new chain (Menú › Controles › Ataques): Tajo cargado, held again Tajo cargado fuerte, held again
    // Tajo cargado absoluto. `cadena` on: the game's own follow-up by hand (a tap for the kick, then the hold) is off; the
    // keys drive it (ZaxMotorControls gives the kick itself). `ramas`: the keys around show the chain's branches.
    private boolean cadena,ramas,absoluto;
    private int golpe;
    // what the game itself says (ZaxArma), and what is kept of it from one look to the next: the charge the game held
    // as each finger came down, whether it has begun one since, the level last seen and when; the bow's last level as
    // far as seen; the mode, to tell its change; the longest wait seen of the timers that only run down
    private ZaxArma juego;
    private final int[] carga0=new int[TECLAS],tiempo0=new int[TECLAS],nivelVisto=new int[TECLAS],fijoTeclas=new int[TECLAS];
    private final boolean[] cargaViva=new boolean[TECLAS],delJuego=new boolean[TECLAS],sinJuego=new boolean[TECLAS];
    // (candidate 95) the game's own charge was never measured on a phone: until it has been seen to move with a hold,
    // a hold it does not follow within ESPERA_MS is counted by its time instead, and after SIN_JUEGO such holds in a row
    // its charge is no longer asked for with this weapon (the form, the gauges and the counts are other numbers)
    private boolean cargaJuegoViva;
    private int cargaSinJuego;
    static final int ESPERA_MS=1500,SIN_JUEGO=3;
    private final long[] nivelDesde=new long[TECLAS],brilloDesde=new long[TECLAS];
    private long ultimoAhora;
    private int arcoTope=3,modo=-1,pulso,tinte,esperaTope;
    private long modoDesde=Long.MIN_VALUE/2;
    /** The last ten seconds of a timer of the game's (its ticks: 60 a second). */
    private static final int AVISO_TICKS=600;

    ZaxVivos(){
        for(int t=0;t<TECLAS;t++){vistas[t]=new Vista();pulsada[t]=-1;cambio[t]=Long.MIN_VALUE/2;brilloDesde[t]=-1;golpeDesde[t]=Long.MIN_VALUE/2;}
    }

    /** The weapon in hand (the engine's number, -1 none known) and whether it is out. A change forgets what was going on. */
    void arma(int arma,boolean fuera){
        if(arma==this.arma && fuera==this.fuera)return;
        if(arma!=this.arma){arcoTope=3;esperaTope=0;cargaJuegoViva=false;cargaSinJuego=0;}
        this.arma=arma;this.fuera=fuera;modo=-1;olvidar();
    }
    /** The weapon as the game itself keeps it (the engine's reading), or null. The object stays its owner's: it is
     *  read at each look, never kept from. */
    void juego(ZaxArma estado){juego=estado;}
    /** The game's reading is there and it is this weapon's. */
    boolean conJuego(){
        return juego!=null && juego.conocida && fuera && (juego.arma==arma || (arma==ARCO_2 && juego.arma==ARCO));
    }
    /** The charge on this weapon's key is the game's own (its level comes from the game, not from the hold's time). */
    boolean cargaDelJuego(){return conJuego() && juego.carga>=0 && cargaConPulsos() && (cargaJuegoViva || cargaSinJuego<SIN_JUEGO);}
    /** This weapon charges, and its levels' vibrations are asked for here (pulso), from the game's own level or, with
     *  no reading, from the hold's time at the game's pace: the key's own marks of a hold stay quiet for it. */
    boolean cargaConPulsos(){return fuera && (arma==GRAN_ESPADA || arma==MARTILLO || arma==ARCO || arma==ARCO_2);}
    /** The colour the group takes with the weapon's mode (T_ROJO...), 0 none. As of the last look. */
    int tinte(){return tinte;}
    /** The vibration asked for since the last time this was read (PULSO_NIVEL...), SIN_PULSO none. */
    int pulso(){int p=pulso;pulso=SIN_PULSO;return p;}
    /** The hunter's action as the engine reports it, -1 unknown. */
    void accion(int accion){this.accion=accion;}
    /** (0.2.0-beta 122) The great sword's new chain on or off, and whether the keys around it show its branches. */
    void cadena(boolean on,boolean ramas){
        if(on!=cadena){fase=0;fuerte=false;absoluto=false;golpe=0;ventana.cerrar();}
        cadena=on;this.ramas=ramas;
    }
    boolean cadena(){return cadena && arma==GRAN_ESPADA && fuera;}
    /** (0.2.0-beta 122) The chain's step a press of Ataque would take now: 2 the strong charged slash, 3 the absolute
     *  one, 0 none (a charge of its own: the first, the game's). With 2 or 3 the press must be the game's kick first. */
    int pasoDeCadena(long ahora){
        if(!cadena() || fase==0 || !ventana.abierta(ahora,accion))return 0;
        return fase==1?2:fase==3?3:0;
    }
    /** (0.2.0-beta 122) The chain's slash the finger holds on Ataque now: 1 the charge, 2 the strong, 3 the absolute,
     *  0 none. */
    int pasoMantenido(){return !cadena() || pulsada[ATAQUE]<0?0:absoluto?3:fuerte?2:1;}
    /** (0.2.0-beta 122) The slash just let go: 1 the charged, 2 the strong, 3 the absolute (0 none); read once. */
    int golpe(){int g=golpe;golpe=0;return g;}
    /** The long sword's spirit chain, as the alpha counts it (0 to 4). */
    void espiritual(int paso){espiritual=paso;}
    /** Nothing held, nothing going on (the hunt ended, a menu took the controls). */
    void olvidar(){
        fase=0;fuerte=false;absoluto=false;golpe=0;ventana.cerrar();pulso=SIN_PULSO;tinte=0;
        for(int t=0;t<TECLAS;t++){pulsada[t]=-1;fijo[t]=false;tocada[t]=false;cargaViva[t]=false;delJuego[t]=false;sinJuego[t]=false;brilloDesde[t]=-1;golpeDesde[t]=Long.MIN_VALUE/2;}
        esperaTecla=-1;ultimoGolpe=Long.MIN_VALUE/2;paso=0;
    }
    /** When the key last changed what it is (its picture or its name); long ago if it never did. */
    long cambio(int t){return cambio[t];}
    /** Something is moving on its own (a charge, a window): the keys are to be drawn again next frame. */
    boolean animando(){
        if(ventana.desde>=0 || esperaTecla>=0)return true;
        for(int t=0;t<TECLAS;t++){
            if(pulsada[t]>=0)return true;
            if(ultimoAhora-golpeDesde[t]<GOLPE_MS)return true;   // (142: a blow's effect)
            if(brilloDesde[t]>=0 && ultimoAhora-brilloDesde[t]<FULGOR_MS)return true;   // (a key lighting up)
        }
        return false;
    }

    void pulsar(int t,long ahora,boolean enMarcha){
        if(t<0 || t>=TECLAS)return;
        // a key never changes under the finger: what it is as the finger comes down is what it stays (but its charge)
        Vista v=ver(ahora,enMarcha)[t];
        fijoIcono[t]=v.icono;fijoNombre[t]=v.nombre;fijoEstado[t]=v.estado;fijoGesto[t]=v.gesto;fijoTeclas[t]=v.teclas;fijo[t]=true;
        pulsada[t]=ahora;tocada[t]=false;
        // the charge the game holds now is the last one's: this key's begins when the game's own moves on from it
        cargaViva[t]=false;delJuego[t]=false;sinJuego[t]=false;
        boolean hay=conJuego();
        carga0[t]=hay?juego.carga:-1;tiempo0[t]=hay?juego.cargaTiempo:-1;
        if(!fuera)return;
        if(golpea(t,false))esperarGolpe(t,ahora,v.brillo!=0?3:0);   // (142: a key that strikes as it is touched)
        boolean abierta=fase>0 && ventana.abierta(ahora,accion);
        switch(arma){
            case GRAN_ESPADA:
                if(t!=ATAQUE)break;
                if(cadena){fuerte=abierta && (fase==1 || fase==3);absoluto=abierta && fase==3;tocada[t]=false;}
                // (129, Zax: «solo lo predeterminado del juego base cuando está apagada la opción de combate renovado»)
                // the chain off: Ataque is the game's own, no window after its slashes
                else{tocada[t]=false;fuerte=false;}
                break;
            case MARTILLO:
                if(t==IMPULSO)tocada[t]=abierta;
                break;
            case LANZA_PISTOLA:
                if(t==IMPULSO && pulsada[INFERIOR]<0){fase=1;ventana.abrir(ahora,1600,accion);}
                else if(t==ATAQUE)tocada[t]=abierta && fase==1;
                else if(t==SUPERIOR)tocada[t]=abierta && fase==2;
                break;
            case CORNAMUSA:
                if(t==INFERIOR)tocada[t]=abierta && fase==1;
                break;
            case ESPADA_ESCUDO:
                // (0.0.4) the lateral key taken in the combo's window: the window stays open while it is held (the back
                // step and its charge), and the key's ring shows the charge
                if(t==SUPERIOR && abierta)ventana.abrir(ahora,600000,accion);
                break;
            case HACHA_CARGADA:
                // the axe's strong discharge: as it begins, the shield can be charged (the sheet's window)
                if(t==IMPULSO && hay && !juego.espada && juego.cargador>0){fase=1;ventana.abrir(ahora,1100,accion);}
                else if(t==INFERIOR && abierta && fase==1)tocada[t]=true;
                break;
            case ARCO:case ARCO_2:
                if(t==SUPERIOR)tocada[t]=abierta && fase==1;
                break;
            default:break;
        }
    }

    void soltar(int t,long ahora,boolean enMarcha){
        if(t<0 || t>=TECLAS || pulsada[t]<0)return;
        long tiempo=ahora-pulsada[t];
        boolean toco=tocada[t];
        // the charge let go: its level as last seen (the game's own, or the hold's time at the game's pace)
        boolean vista=cargaViva[t];
        int nivelFinal=vista?nivelVisto[t]:-1;
        pulsada[t]=-1;fijo[t]=false;tocada[t]=false;cargaViva[t]=false;delJuego[t]=false;sinJuego[t]=false;
        if(!fuera)return;
        // (142: a charge strikes as it is let go: at its best, the last of the chain; held, a middle one)
        if(golpea(t,true))esperarGolpe(t,ahora,tiempo>=tiempoDeNivel(arma,3)?3:tiempo>=MANTENER_MS?2:0);
        switch(arma){
            case GRAN_ESPADA:
                if(t!=ATAQUE)break;
                if(cadena){
                    // (122) the new chain: each slash let go opens the next one's window; the absolute ends it. A tap
                    // in a window is only the game's kick (the hold was not kept): the chain ends there.
                    if(tiempo>=MANTENER_MS){
                        golpe=absoluto?3:fuerte?2:1;
                        // (128, Zax: «3 cargas que el botón no coincide, hazlo 2 nomás y que el último sea para esas
                        // vueltas») after the charged slash the next hold is the absolute's; its key shows it as the
                        // blow lands (ESPERA_ABSOLUTO), not as the finger leaves
                        if(absoluto){fase=0;ventana.cerrar();}
                        else{fase=3;ventana.abrir(ahora,ESPERA_ABSOLUTO+2200,accion,ESPERA_ABSOLUTO);}
                    }else{fase=0;ventana.cerrar();}
                    fuerte=false;absoluto=false;
                    break;
                }
                // (129) the chain off: the game's own Ataque, no «Patada» or «Tajo cargado fuerte» window on the key
                fase=0;ventana.cerrar();fuerte=false;
                break;
            case MARTILLO:
                if(t==INFERIOR){
                    // a charge let go: level 3 on the move spins; any other is one blow. «Golpe tras cargar» lights up.
                    boolean tercero=vista?nivelFinal>=2:tiempo>=tiempoDeNivel(MARTILLO,3);
                    fase=tercero && enMarcha?2:1;
                    ventana.abrir(ahora,fase==2?2600:1300,accion);
                }else if(t==IMPULSO && toco){fase=0;ventana.cerrar();}
                break;
            case LANZA_PISTOLA:
                if(t==ATAQUE && toco){fase=2;ventana.abrir(ahora,1400,accion);}
                else if(t==SUPERIOR && toco){fase=0;ventana.cerrar();}
                break;
            case CORNAMUSA:
                if(t!=INFERIOR)break;
                if(toco){fase=0;ventana.cerrar();}else{fase=1;ventana.abrir(ahora,2200,accion);}
                break;
            case HACHA_CARGADA:
                if(t==INFERIOR && toco){fase=0;ventana.cerrar();}
                break;
            case ESPADA_ESCUDO:
                // (0.0.4) each slash opens (or keeps open) the window of what follows; the charged slash ends the combo
                if(t==SUPERIOR && tiempo>=MANTENER_MS){fase=0;ventana.cerrar();}
                else if(t==ATAQUE || t==SUPERIOR || t==IMPULSO){fase=1;ventana.abrir(ahora,1300,accion);}
                break;
            case ARCO:case ARCO_2:
                if(t==ATAQUE && tiempo>=MANTENER_MS){fase=1;ventana.abrir(ahora,1200,accion);}
                else if(t==SUPERIOR && toco){fase=0;ventana.cerrar();}
                break;
            default:break;
        }
    }

    /** The finger left the key with no release of its own (the key went away, the touch was taken). */
    void cancelar(int t){
        if(t<0 || t>=TECLAS)return;
        pulsada[t]=-1;fijo[t]=false;tocada[t]=false;cargaViva[t]=false;delJuego[t]=false;sinJuego[t]=false;
        if(t==ATAQUE && cadena){fuerte=false;absoluto=false;}   // (122: only the new chain's; the game's way stays as it was)
    }

    /** (142) Whether key `t` strikes as the finger comes down (`alSoltar` false) or as it lets go (true): the attack
     *  keys, not a guard, an aim or a key that only holds; a charge's key strikes as it is let go. */
    private boolean golpea(int t,boolean alSoltar){
        if(t<ATAQUE || t>INFERIOR || arma<0 || arma>=GESTOS.length || GESTOS[arma]==null)return false;
        int g=GESTOS[arma][t];
        if(g==MANTENER || g==APUNTAR || g==DESLIZAR || g==SIN_GESTO)return false;
        return alSoltar==(g==CARGA);
    }
    private void esperarGolpe(int t,long ahora,int nivel){esperaTecla=t;esperaDesde=ahora;esperaAccion=accion;esperaNivel=nivel;}
    /** The blow of key `t` came out now: its place in the chain (or the level it was given). */
    private void golpeSale(int t,long cuando){
        paso=cuando-ultimoGolpe<CADENA_MS?paso+1:1;
        ultimoGolpe=cuando;golpeDesde[t]=cuando;golpesVistos++;
        golpeNivel[t]=esperaNivel>0?esperaNivel:Math.min(3,paso);
        esperaTecla=-1;
    }
    /** (Zax: «los botones de disparo se van a mover como joystick para acomodar los disparos») where key `t` is
     *  aimed, in degrees (0 to the right, -90 up): its shot's flash goes that way. */
    void apuntar(int t,float grados){if(t>=0 && t<TECLAS)apunte[t]=grados;}
    /** The weapon's own colour for its effects: its gold, its aura, its demon, its fire. */
    private int colorDelArma(){
        switch(arma){
            case GRAN_ESPADA:case MARTILLO:case ARCO:case ARCO_2:return 0xffff9600;
            case ESPADA_LARGA:{
                // the aura's colour, as intense as the sheet: white-blue, yellow, crimson
                for(int t=0;t<4;t++){
                    int c=vistas[t].medidorColor;
                    if(c==C_ROJO)return 0xffff1428;
                    if(c==C_AMARILLO)return 0xffffeb00;
                    if(c==C_BLANCO)return 0xffaae1ff;
                }
                return 0xffaae1ff;
            }
            case ESPADAS_DOBLES:return tinte==T_ORO?0xffff9600:tinte!=0?0xffff1428:0xffaae1ff;
            case ESPADA_ESCUDO:return 0xffaae1ff;
            case LANZA:return 0xff00aaff;
            case LANZA_PISTOLA:return 0xffff5500;
            case HACHA_ESPADA:return 0xffffeb00;
            case HACHA_CARGADA:return tinte==T_ROJO?0xffff1428:0xffffeb00;
            case GLAIVE:return 0xffff1428;
            case CORNAMUSA:return 0xffe628ff;
            case BALLESTA_PESADA:case BALLESTA_LIGERA:return 0xffff6e00;
            default:return 0;
        }
    }
    /** How the blow out of key `t` looks with this weapon, and the slash's direction. */
    private int estiloDelGolpe(int t){
        switch(arma){
            case BALLESTA_PESADA:case BALLESTA_LIGERA:case ARCO:case ARCO_2:return t==ATAQUE?ZaxVivosEfectos.DISPARO:ZaxVivosEfectos.CORTE;
            case CORNAMUSA:return ZaxVivosEfectos.NOTAS;
            case LANZA_PISTOLA:return t==SUPERIOR?ZaxVivosEfectos.ESTALLIDO:ZaxVivosEfectos.CORTE;
            case HACHA_CARGADA:return t==IMPULSO?ZaxVivosEfectos.ESTALLIDO:ZaxVivosEfectos.CORTE;
            case HACHA_ESPADA:return t==SUPERIOR?ZaxVivosEfectos.ESTALLIDO:ZaxVivosEfectos.CORTE;
            default:return ZaxVivosEfectos.CORTE;
        }
    }
    private static final float[] ANGULO={-100f,15f,-150f,35f};

    /** The six keys as they are now. The array and its views are this object's: read them, do not keep them. */
    Vista[] ver(long ahora,boolean enMarcha){
        calcular(ahora,enMarcha);
        // (142) the blow waited for: the game's action moved on from what it was (its move began); with no reading of
        // the action, a moment after the touch; with one that does not move in time, no blow is drawn
        if(esperaTecla>=0){
            boolean sinAccion=accion<0 || esperaAccion<0;
            if(!sinAccion && accion!=esperaAccion)golpeSale(esperaTecla,ahora);
            else if(sinAccion && ahora-esperaDesde>=GOLPE_SIN_ACCION_MS)golpeSale(esperaTecla,esperaDesde+GOLPE_SIN_ACCION_MS);
            else if(ahora-esperaDesde>=GOLPE_ESPERA_MS){esperaTecla=-1;golpesPerdidos++;}
        }
        int color=colorDelArma();
        int forma=arma==HACHA_CARGADA?1:arma==LANZA_PISTOLA || arma==BALLESTA_PESADA || arma==BALLESTA_LIGERA?2:0;
        for(int t=0;t<TECLAS;t++){
            Vista v=vistas[t];
            if(pulsada[t]>=0 && fijo[t]){
                // under a finger a key stays what it was as the finger came down: its picture and its name (but a
                // charge's own steps) and, always, the buttons it presses
                v.teclas=fijoTeclas[t];
                if(v.aro!=ARO_CARGA){v.icono=fijoIcono[t];v.nombre=fijoNombre[t];v.estado=fijoEstado[t];v.gesto=fijoGesto[t];}
            }
            if(!igual(v.icono,antesIcono[t]) || !igual(v.nombre,antesNombre[t])){
                antesIcono[t]=v.icono;antesNombre[t]=v.nombre;cambio[t]=ahora;
            }
            v.color=color;v.formaPuntos=forma;
            long g=ahora-golpeDesde[t];
            if(fuera && g>=0 && g<GOLPE_MS && t<=INFERIOR){
                v.golpe=g/(float)GOLPE_MS;v.golpeEstilo=estiloDelGolpe(t);v.golpeNivel=golpeNivel[t];
                v.golpeAngulo=v.golpeEstilo==ZaxVivosEfectos.DISPARO?apunte[t]:ANGULO[t];
            }
            // a key that begins to shine flares for a moment
            if(v.brillo!=0 && v.estado!=ATENUADO){
                if(brilloDesde[t]<0)brilloDesde[t]=ahora;
                v.fulgor=Math.max(0f,1f-(ahora-brilloDesde[t])/(float)FULGOR_MS);
            }else brilloDesde[t]=-1;
        }
        ultimoAhora=ahora;
        return vistas;
    }
    private static boolean igual(String a,String b){return a==null?b==null:a.equals(b);}

    private static final int[][] GESTOS=new int[16][];
    static{
        // how each of the four slots is used with the weapon out (the sheets' orange badges). A slide that moves the
        // hunter (the long sword's fade to a side, the sword and shield's charge) is not a gesture of the keys yet:
        // there the key says what works today, a touch. The light bowgun's ammunition is picked with a slide.
        GESTOS[GRAN_ESPADA]=new int[]{CARGA,TOQUE,CADENA,MANTENER};
        GESTOS[ESPADA_LARGA]=new int[]{CADENA,TOQUE,CADENA,CADENA};
        GESTOS[ESPADA_ESCUDO]=new int[]{CADENA,TOQUE,TOQUE,MANTENER};
        GESTOS[ESPADAS_DOBLES]=new int[]{CADENA,TOQUE,CADENA,TOQUE};
        GESTOS[MARTILLO]=new int[]{CADENA,SIN_GESTO,TOQUE,CARGA};
        GESTOS[CORNAMUSA]=new int[]{TOQUE,TOQUE,TOQUE,TOQUE};
        GESTOS[LANZA]=new int[]{CADENA,TOQUE,CADENA,MANTENER};
        GESTOS[LANZA_PISTOLA]=new int[]{CADENA,TOQUE,TOQUE,MANTENER};
        GESTOS[HACHA_ESPADA]=new int[]{CADENA,TOQUE,REPETIR,TOQUE};
        GESTOS[HACHA_CARGADA]=new int[]{CADENA,TOQUE,CARGA,MANTENER};
        GESTOS[GLAIVE]=new int[]{CADENA,TOQUE,CADENA,APUNTAR};
        GESTOS[BALLESTA_LIGERA]=new int[]{TOQUE,DESLIZAR,TOQUE,APUNTAR};
        GESTOS[BALLESTA_PESADA]=new int[]{TOQUE,TOQUE,TOQUE,APUNTAR};
        GESTOS[ARCO]=new int[]{CARGA,TOQUE,TOQUE,APUNTAR};
        GESTOS[ARCO_2]=new int[]{CARGA,TOQUE,TOQUE,APUNTAR};
    }

    private static final String[] CARGA_DEL_MARTILLO={"weapon_charge1","weapon_charge2","weapon_charge3"};
    private long mantenida(int t,long ahora){return pulsada[t]<0?-1:ahora-pulsada[t];}
    private void atenuarMenos(int una,int otra){
        for(int t=0;t<TECLAS;t++)if(t!=una && t!=otra){vistas[t].estado=ATENUADO;vistas[t].gesto=SIN_GESTO;}
    }
    private static void cambia(Vista v,String icono,String nombre,int gesto){
        v.icono=icono;v.nombre=nombre;v.estado=CAMBIA;v.gesto=gesto;
    }
    private void enVentana(Vista v,String icono,String nombre,int gesto,long ahora){
        cambia(v,icono,nombre,gesto);v.aro=ARO_VENTANA;v.avance=ventana.queda(ahora);
    }
    /** The game's own charge on key `t`, held: its level as the game counts it (0 to `techo`: what the game counts
     *  over it is the same level to the weapon), or -1 while the game has not begun one since the finger came down
     *  (what it holds until then is the last charge's). A level gained asks for its vibration: the last one's when it
     *  is `ultimo` or more. */
    private int cargaReal(int t,long ahora,int techo,int ultimo){
        if(pulsada[t]<0 || !conJuego() || juego.carga<0)return -1;
        ZaxArma j=juego;
        int nivel=Math.min(j.carga,techo);
        if(!delJuego[t]){
            if(j.carga==carga0[t] && j.cargaTiempo==tiempo0[t])return -1;
            // (the game follows the hold: its charge is trusted from here on)
            delJuego[t]=true;cargaJuegoViva=true;cargaSinJuego=0;
            if(!cargaViva[t]){cargaViva[t]=true;nivelVisto[t]=nivel;nivelDesde[t]=Long.MIN_VALUE/2;}
        }
        if(nivel!=nivelVisto[t]){
            if(nivel>nivelVisto[t]){
                nivelDesde[t]=ahora;
                pulso=Math.max(pulso,nivel>=ultimo?PULSO_JUSTO:PULSO_NIVEL);
            }
            nivelVisto[t]=nivel;
        }
        return nivel;
    }
    /** The game's own charge on key `t` held for `ms`, or -2: its reading does not follow this hold (never seen to
     *  move with one, and nothing of it ESPERA_MS into this one), which is then counted by its time. */
    private int cargaDelJuegoO(int t,long ahora,long ms,int techo,int ultimo){
        int n=cargaReal(t,ahora,techo,ultimo);
        if(n>=0 || cargaJuegoViva || ms<ESPERA_MS)return n;
        if(!sinJuego[t]){sinJuego[t]=true;cargaSinJuego++;}
        return -2;
    }
    /** With no reading of the game's own: the charge on key `t` at `nivel` (from the hold's time, by the game's own
     *  pace), kept and told as the game's own is: a level gained asks for its vibration, the last one's when it is
     *  `ultimo` or more. */
    private int cargaContada(int t,long ahora,int nivel,int ultimo){
        if(!cargaViva[t]){cargaViva[t]=true;nivelVisto[t]=nivel;nivelDesde[t]=Long.MIN_VALUE/2;}
        if(nivel!=nivelVisto[t]){
            if(nivel>nivelVisto[t]){
                nivelDesde[t]=ahora;
                pulso=Math.max(pulso,nivel>=ultimo?PULSO_JUSTO:PULSO_NIVEL);
            }
            nivelVisto[t]=nivel;
        }
        return nivel;
    }
    /** The charge on key `t`: `nivel` of `niveles`, `avance` toward the next. */
    private void real(Vista v,int t,long ahora,int nivel,int niveles,float avance){
        v.nivel=nivel;v.niveles=niveles;
        v.avance=nivel>=niveles?1f:Math.max(0f,Math.min(1f,avance));
        v.destello=Math.max(0f,1f-(ahora-nivelDesde[t])/(float)DESTELLO_MS);
    }
    /** The great sword's charge by the game's own table (its ticks: level 1 at 50, 2 at 100, 3 at 140, and held past
     *  170 it falls back to 2): how far toward the next level. */
    private static float avanceDelTajo(int nivel,int ticks){
        if(nivel<0 || nivel>=3)return 1f;
        return (ticks-TAJO[nivel])/(float)(TAJO[nivel+1]-TAJO[nivel]);
    }
    private static void medir(Vista v,float valor,int color){
        v.medidor=Math.max(0f,Math.min(1f,valor));v.medidorColor=color;
    }
    private static void contar(Vista v,int llenos,int tope,int[] colores){
        if(tope<=0)return;
        if(tope>10){v.cuenta=llenos;return;}   // (too many for dots: the number)
        v.puntos=tope;v.puntosLlenos=llenos>=tope?(1<<tope)-1:(1<<Math.max(0,llenos))-1;v.puntosColor=colores;
    }
    /** The weapon's mode as one number, to tell when it changes (a double vibration, the sheet's «modo»). */
    private void modoEs(int m,long ahora){
        if(m!=modo){
            if(modo>=0)pulso=Math.max(pulso,PULSO_MODO);
            modoDesde=ahora;
        }
        modo=m;
    }
    /** The dual blades' roll in their two modes: on the move the key is the demon dash (standing, it stays the alpha's
     *  own: it sheathes and crouches). It comes and goes with the stick, so it does not turn, and it says its name only
     *  as the mode begins. */
    private void esquiva(long ahora,boolean enMarcha){
        if(!enMarcha)return;
        Vista v=vistas[RODAR];
        cambia(v,"weapon_dodge",ahora-modoDesde<ZaxVivosDibujo.NOMBRE_MS?"Esquiva demoníaca":null,TOQUE);
        v.sinGiro=true;
    }

    private void calcular(long ahora,boolean enMarcha){
        for(Vista v:vistas)v.limpiar();
        tinte=0;
        if(!fuera || arma<0 || arma>=GESTOS.length || GESTOS[arma]==null)return;
        for(int t=0;t<4;t++)vistas[t].gesto=GESTOS[arma][t];
        boolean abierta=fase>0 && ventana.abierta(ahora,accion);
        boolean guardia=pulsada[INFERIOR]>=0;
        final boolean hay=conJuego();
        final ZaxArma j=juego;
        // (the game's own charge, when its reading has it and follows the holds; else the hold's time at the game's pace)
        final boolean cargaLeida=hay && j.carga>=0 && (cargaJuegoViva || cargaSinJuego<SIN_JUEGO);
        switch(arma){
            case GRAN_ESPADA:{
                long t=mantenida(ATAQUE,ahora);
                if(t>=MANTENER_MS){
                    Vista v=vistas[ATAQUE];
                    v.nombre=absoluto?"Tajo cargado absoluto":fuerte?"Tajo cargado fuerte":"Tajo cargado";
                    v.estado=CAMBIA;v.gesto=CARGA;v.aro=ARO_CARGA;
                    // its level: none until the charge begins, then 1, 2, 3, and 2 again held too long (past its best:
                    // no way back up)
                    int n=cargaLeida?cargaDelJuegoO(ATAQUE,ahora,t,3,3):-2,ticks;boolean pasada;
                    if(n>-2){ticks=j.cargaTiempo;pasada=n==2 && j.cargaAntes==3;}
                    else{ticks=tics(t);n=cargaContada(ATAQUE,ahora,nivelDelTajo(ticks),3);pasada=ticks>=TAJO[4];}
                    real(v,ATAQUE,ahora,Math.max(0,n),3,n<0 || pasada?0f:avanceDelTajo(n,ticks));
                    // (122, Zax: «al mantener el botón de carga no se cambia el icono, al soltarlo sale el siguiente») with the
                    // chain the held slash keeps its own picture all the charge long; without it, as before
                    if(cadena)v.icono=absoluto?"combat_explosion":"combat_carga";
                    else v.icono=v.nivel==3?"combat_explosion":"combat_carga";
                    if(v.nivel==3)v.brillo=cadena && absoluto?C_ROJO:cadena && fuerte?C_NARANJA:C_ORO;   // (at its best: let go now)
                    atenuarMenos(ATAQUE,-1);
                }else if(cadena && abierta && (fase==1 || fase==3) && ventana.lista(ahora)){
                    // (122) the next slash of the chain is there to take: hold Ataque again (the kick is the keys' own)
                    boolean ultimo=fase==3;
                    enVentana(vistas[ATAQUE],ultimo?"combat_explosion":"combat_carga",
                              ultimo?"Tajo cargado absoluto":"Tajo cargado fuerte",CARGA,ahora);
                    vistas[ATAQUE].brillo=ultimo?C_ROJO:C_NARANJA;
                    if(ramas){   // (the proposal's branches: the game's own moves on the keys they already are)
                        cambia(vistas[SUPERIOR],null,"Tajo horizontal",TOQUE);
                        cambia(vistas[IMPULSO],null,ultimo?"Tajo ascendente":"Ascendente interceptor",TOQUE);
                        cambia(vistas[INFERIOR],null,"Bloqueo",MANTENER);
                    }
                }else if(!cadena && abierta && fase==1)enVentana(vistas[ATAQUE],"combat_patada","Patada",TOQUE,ahora);
                else if(!cadena && abierta && fase==2){
                    enVentana(vistas[ATAQUE],"combat_carga","Tajo cargado fuerte",CARGA,ahora);
                    vistas[ATAQUE].brillo=C_ROJO;   // (the strong one is there to take)
                }
                break;
            }
            case ESPADA_LARGA:
                // the alpha's own chain, with the sheets' turn of the key as it advances
                if(espiritual==1)cambia(vistas[INFERIOR],"weapon_espiritual_intermedio",null,CADENA);
                else if(espiritual==2)cambia(vistas[INFERIOR],"weapon_espiritual_final",null,CADENA);
                else if(espiritual==3){cambia(vistas[IMPULSO],"weapon_explosion",null,TOQUE);vistas[IMPULSO].brillo=C_ROJO;}
                else if(espiritual==4)cambia(vistas[ATAQUE],"weapon_remate",null,TOQUE);
                if(hay && j.medidor>=0){
                    // the spirit gauge on the chain's key, in its aura's colour; it beats while the game holds it full
                    Vista v=vistas[INFERIOR];
                    int aura=Math.max(0,Math.min(3,j.medidor2));
                    int color=aura==3?C_ROJO:aura==2?C_AMARILLO:aura==1?C_BLANCO:C_APAGADO;
                    medir(v,j.medidor/100f,color);
                    // (the aura's level runs down on the weapon's timer: its last ten seconds beat too)
                    v.late=j.extracto(ZaxArma.ESPIRITU_FIJO) || (aura>0 && j.tiempoArma>0 && j.tiempoArma<AVISO_TICKS);
                    // (the gauge full: the whole spirit chain is there)
                    if(j.medidor>=100 || j.extracto(ZaxArma.ESPIRITU_FIJO))v.brillo=aura>0?color:C_BLANCO;
                }
                break;
            case ESPADA_ESCUDO:{
                // (0.0.4, Zax: «en la espada y escudo corrige los botones, no sé por qué pones una opción para beber:
                // solo es combate»; he approved docs/propuestas/propuesta-espada-escudo-vivos.png, «chévere, así
                // intégralo») its attacks only, with its own pictures (armas/1), alive like the great sword's:
                //  - the guard up: Guardia in blue, the sheathe key dimmed (no item ever: only attacks);
                //  - after a slash, its window: Tajo giratorio on Ataque and Golpe de escudo on the lateral key, gold;
                //  - in that window the lateral key held (the back step and its hold): Tajo cargado, its ring filling by
                //    levels at the game's pace, red at its best; the others dim but Rodar.
                if(guardia){
                    Vista g=vistas[INFERIOR];
                    cambia(g,"weapon_bash","Guardia",MANTENER);g.brillo=C_AZUL;
                    vistas[ENVAINAR].estado=ATENUADO;vistas[ENVAINAR].gesto=SIN_GESTO;
                    break;
                }
                long t=mantenida(SUPERIOR,ahora);
                if(t>=MANTENER_MS && abierta){
                    Vista v=vistas[SUPERIOR];
                    v.estado=CAMBIA;v.gesto=CARGA;v.aro=ARO_CARGA;
                    int ticks=tics(t),n=Math.min(3,1+ticks/NIVEL_TICS);
                    real(v,SUPERIOR,ahora,n,3,(ticks%NIVEL_TICS)/(float)NIVEL_TICS);
                    v.icono="weapon_charged";
                    v.nombre="Tajo cargado";
                    v.brillo=v.nivel>=3?C_ROJO:C_ORO;
                    atenuarMenos(SUPERIOR,RODAR);
                }else if(abierta && fase==1){
                    enVentana(vistas[ATAQUE],"weapon_spinning","Tajo giratorio",TOQUE,ahora);vistas[ATAQUE].brillo=C_ORO;
                    enVentana(vistas[SUPERIOR],"weapon_basic","Golpe de escudo",TOQUE,ahora);vistas[SUPERIOR].brillo=C_ORO;
                    vistas[INFERIOR].estado=ATENUADO;vistas[ENVAINAR].estado=ATENUADO;vistas[ENVAINAR].gesto=SIN_GESTO;
                }
                break;
            }
            case MARTILLO:{
                Vista tras=vistas[IMPULSO];
                long t=mantenida(INFERIOR,ahora);
                if(t>=0){
                    Vista v=vistas[INFERIOR];
                    v.estado=CAMBIA;v.gesto=CARGA;v.aro=ARO_CARGA;
                    // the game counts 0, 1, 2 (and 3: as 2): the first, second and third blow; a level a second
                    int n=cargaLeida?cargaDelJuegoO(INFERIOR,ahora,t,2,2):-2,ticks;
                    if(n>-2)ticks=j.cargaTiempo;
                    else{ticks=tics(t);n=cargaContada(INFERIOR,ahora,Math.min(2,ticks/NIVEL_TICS),2);}
                    real(v,INFERIOR,ahora,n<0?1:n+1,3,n<0?0f:(ticks%NIVEL_TICS)/(float)NIVEL_TICS);
                    v.icono=CARGA_DEL_MARTILLO[v.nivel-1];
                    v.nombre=v.nivel==3?(enMarcha?"Golpe giratorio":"Machaque"):v.nivel==2?"Gancho cargado":"Golpe lateral cargado";
                    if(v.nivel==3)v.brillo=C_ORO;
                    atenuarMenos(INFERIOR,-1);
                }else if(abierta){
                    enVentana(tras,null,"Golpe tras cargar",TOQUE,ahora);
                    if(fase==2){
                        Vista v=vistas[INFERIOR];
                        cambia(v,"weapon_burst_spin","Golpe giratorio",SIN_GESTO);
                        v.aro=ARO_CARGA;v.nivel=3;v.niveles=3;v.avance=1f;
                        vistas[SUPERIOR].estado=vistas[ENVAINAR].estado=vistas[RODAR].estado=ATENUADO;
                        vistas[SUPERIOR].gesto=SIN_GESTO;
                    }
                }else tras.estado=ATENUADO;   // «se enciende al soltar una carga»
                break;
            }
            case CORNAMUSA:
                if(abierta && fase==1){
                    enVentana(vistas[INFERIOR],"weapon_encore","Bis",TOQUE,ahora);
                    vistas[INFERIOR].brillo=C_ORO;
                }
                break;
            case LANZA:
                if(guardia)cambia(vistas[SUPERIOR],"weapon_impact","Contraataque",MANTENER);
                break;
            case LANZA_PISTOLA:
                if(guardia){
                    cambia(vistas[IMPULSO],"weapon_wyvern","Fuego de wyvern",TOQUE);
                    cambia(vistas[SUPERIOR],"weapon_recarga","Recargar",TOQUE);
                }else if(abierta && fase==1)enVentana(vistas[ATAQUE],"weapon_slam","Golpe pesado",TOQUE,ahora);
                else if(abierta && fase==2){
                    enVentana(vistas[SUPERIOR],"weapon_burst","Ráfaga total",TOQUE,ahora);
                    vistas[SUPERIOR].brillo=C_FUEGO;
                }
                if(hay){
                    // the shells left, on the key that fires them (and, in guard, on the one that reloads them)
                    contar(vistas[SUPERIOR],j.cargador,j.cargadorTope,null);
                    // the wyvern's fire: it cools on a timer of the game's after each shot; ready, it shines
                    if(j.tiempoComun<=0)esperaTope=0;else esperaTope=Math.max(esperaTope,j.tiempoComun);
                    if(guardia){
                        Vista v=vistas[IMPULSO];
                        if(j.tiempoComun>0){v.estado=ATENUADO;v.gesto=SIN_GESTO;v.espera=j.tiempoComun/(float)esperaTope;}
                        else v.brillo=C_FUEGO;
                    }
                }
                break;
            case ESPADAS_DOBLES:
                if(!hay)break;
                modoEs(j.demonio?1:j.archidemonio?2:0,ahora);
                if(j.demonio){
                    // the demon mode: its own chain and dance, the way out of it, and its dash in place of the roll
                    tinte=T_ROJO;
                    cambia(vistas[ATAQUE],"weapon_demon_blades","Cadena demoníaca",CADENA);
                    cambia(vistas[IMPULSO],"weapon_burst_demon","Danza de cuchillas",TOQUE);
                    vistas[IMPULSO].brillo=C_DEMONIO;
                    cambia(vistas[INFERIOR],"weapon_boost_active","Salir del modo",TOQUE);
                    esquiva(ahora,enMarcha);
                    if(j.medidor>=0)medir(vistas[INFERIOR],j.medidor/100f,C_DEMONIO);
                }else if(j.archidemonio){
                    // the archdemon mode: the gauge runs down; the demon flurry and the dash stay
                    tinte=T_ORO;
                    cambia(vistas[IMPULSO],"weapon_impulse_demon","Ráfaga demoníaca",TOQUE);
                    vistas[IMPULSO].brillo=C_ORO;
                    esquiva(ahora,enMarcha);
                    if(j.medidor>=0){
                        medir(vistas[INFERIOR],j.medidor/100f,C_ORO);
                        vistas[INFERIOR].late=j.medidor<20;
                    }
                }else if(j.medidor>=0)medir(vistas[INFERIOR],j.medidor/100f,C_NARANJA);
                break;
            case HACHA_ESPADA:{
                if(!hay)break;
                modoEs(j.espada?1:0,ahora);
                Vista cambio=vistas[INFERIOR];
                // the phial gauge on the key that transforms, with the game's own mark: under it the axe cannot become
                // the sword, and the same key reloads instead
                if(j.frasco>=0){
                    medir(cambio,j.frasco/100f,C_AZUL);
                    cambio.marca=ZaxArma.FRASCO_MINIMO/100f;
                }
                if(j.espada){
                    // the sword: its own three moves
                    tinte=T_AZUL;
                    cambia(vistas[ATAQUE],"weapon_sword","Ataque principal",CADENA);
                    cambia(vistas[IMPULSO],"weapon_discharge","Descarga elemental",REPETIR);
                    vistas[IMPULSO].brillo=C_AZUL;
                    cambia(vistas[SUPERIOR],"weapon_slash","Corte lateral",TOQUE);
                    // (at 0 the game itself turns the sword back into the axe)
                    cambio.late=j.frasco>=0 && j.frasco<15;
                    if(cambio.late)cambio.medidorColor=C_ROJO;
                }else if(j.frasco>=0 && j.frasco<ZaxArma.FRASCO_MINIMO){
                    cambia(cambio,"weapon_recarga","Recargar",TOQUE);
                    cambio.medidorColor=C_ROJO;
                }else if(j.frasco>=0)cambio.brillo=C_AZUL;   // (enough in the phial: the sword is there to take)
                break;
            }
            case BALLESTA_LIGERA:case BALLESTA_PESADA:{
                if(!hay)break;
                // the rounds in the clip, on the key that fires them; an empty clip: the same key reloads (the game
                // does it by itself at the next shot) and the reload's own key shines
                Vista disparo=vistas[ATAQUE];
                contar(disparo,j.cargador,j.cargadorTope,null);
                if(j.cargadorTope>0 && j.cargador==0){
                    cambia(disparo,"weapon_recarga","Recargar",TOQUE);
                    disparo.brillo=C_NARANJA;vistas[SUPERIOR].brillo=C_NARANJA;
                }
                if(j.mira)cambia(vistas[INFERIOR],null,"Salir de la mira",TOQUE);
                break;
            }
            case HACHA_CARGADA:
                if(hay){
                    modoEs(j.espada?1:0,ahora);
                    boolean escudo=j.medidor2>0;
                    // (the shield charged: the whole group takes its colour, in either form)
                    if(escudo)tinte=T_ROJO;
                    if(j.espada){
                        // the sword and shield: the sword's energy on the attack's key (yellow and red can fill
                        // phials; past red the blade is spent until they are filled), the phials on the guard's
                        Vista ataque=vistas[ATAQUE];
                        int e=j.energia();
                        if(j.medidor>=0){
                            medir(ataque,j.medidor/(float)ZaxArma.ENERGIA_DE_MAS,e>=2?C_ROJO:e==1?C_AMARILLO:C_APAGADO);
                            ataque.late=e==3;
                        }
                        contar(vistas[INFERIOR],j.cargador,j.cargadorTope,null);
                        // (energy to fill phials with: the guard's key shines, and under it the key that fills them)
                        if(e>0)vistas[INFERIOR].brillo=e>=2?C_ROJO:C_AMARILLO;
                        if(guardia){
                            cambia(vistas[ATAQUE],"weapon_morph","Transformar",TOQUE);
                            Vista carga=vistas[SUPERIOR];
                            cambia(carga,"weapon_load","Cargar frascos",TOQUE);
                            if(e==0 && j.medidor>=0){carga.estado=ATENUADO;carga.gesto=SIN_GESTO;}   // «solo con energía amarilla o roja»
                            else if(e>0)carga.brillo=e>=2?C_ROJO:C_AMARILLO;
                        }
                        if(escudo && j.medidor2==4){
                            // (the shield about to end: the guard's key warns)
                            if(vistas[INFERIOR].brillo==0)vistas[INFERIOR].brillo=C_ROJO;
                            vistas[INFERIOR].late=true;
                        }
                    }else{
                        // the axe: its own attack, the discharges that spend the phials, the strong one on two buttons
                        // (the supreme one with the shield charged) and, as that one begins, the shield's charge
                        if(!escudo)tinte=T_NARANJA;
                        cambia(vistas[ATAQUE],"weapon_axe","Ataque principal",CADENA);
                        Vista potente=vistas[IMPULSO];
                        cambia(potente,"weapon_axe_charge",escudo?"Descarga suprema":"Descarga potente",TOQUE);
                        potente.teclas=BOTON_X|BOTON_A;
                        if(j.cargador>0)potente.brillo=escudo?C_ROJO:C_NARANJA;
                        Vista descarga=vistas[SUPERIOR];
                        cambia(descarga,"weapon_discharge","Descarga I y II",CADENA);
                        contar(descarga,j.cargador,j.cargadorTope,null);
                        Vista vuelta=vistas[INFERIOR];
                        if(abierta && fase==1)enVentana(vuelta,"weapon_upgrade","Potenciar escudo",TOQUE,ahora);
                        else cambia(vuelta,"weapon_morph","Transformar",TOQUE);
                    }
                }else if(guardia){
                    cambia(vistas[ATAQUE],"weapon_morph","Transformar",TOQUE);
                    cambia(vistas[SUPERIOR],"weapon_load","Cargar frascos",TOQUE);
                }
                break;
            case GLAIVE:
                if(guardia){
                    cambia(vistas[ATAQUE],"weapon_send","Lanzar kinsecto",TOQUE);
                    cambia(vistas[SUPERIOR],"weapon_recall","Llamar kinsecto",TOQUE);
                    // (at rest on the arm there is no kinsect to call back)
                    if(hay && j.kinsecto==0){vistas[SUPERIOR].estado=ATENUADO;vistas[SUPERIOR].gesto=SIN_GESTO;}
                }
                if(hay){
                    // the three extracts on the key that aims the kinsect, in the HUD's order: red, white, orange
                    Vista v=vistas[INFERIOR];
                    v.puntos=3;v.puntosColor=EXTRACTOS;
                    v.puntosLlenos=(j.extracto(ZaxArma.EXTRACTO_ROJO)?1:0)|(j.extracto(ZaxArma.EXTRACTO_BLANCO)?2:0)
                            |(j.extracto(ZaxArma.EXTRACTO_NARANJA)?4:0);
                    // (the three at once: the glaive at its strongest)
                    if(v.puntosLlenos==7 && !guardia)vistas[ATAQUE].brillo=C_ORO;
                }
                break;
            case ARCO:case ARCO_2:{
                long t=mantenida(ATAQUE,ahora);
                if(t>=MANTENER_MS){
                    // drawing the bow: aiming goes on with it, the rest waits; the second attack is the arc shot
                    atenuarMenos(ATAQUE,INFERIOR);
                    cambia(vistas[SUPERIOR],null,"Disparo en arco",TOQUE);
                    // the shot's level as the game counts it (its 0 is the first shot), a level a second; a bow has
                    // three levels, or four: the fourth shows once the game has reached it
                    int n=cargaLeida?cargaDelJuegoO(ATAQUE,ahora,t,3,arcoTope-1):-2,ticks;boolean llena;
                    if(n>-2){ticks=j.cargaTiempo;llena=j.cargaLlena;}
                    else{
                        ticks=tics(t);
                        n=cargaContada(ATAQUE,ahora,Math.min(arcoTope-1,ticks/NIVEL_TICS),arcoTope-1);
                        llena=ticks>=NIVEL_TICS*(arcoTope-1);
                    }
                    if(n>=0){
                        arcoTope=Math.max(arcoTope,n+1);
                        Vista v=vistas[ATAQUE];
                        v.nombre="Disparo";v.estado=CAMBIA;v.gesto=CARGA;v.aro=ARO_CARGA;
                        real(v,ATAQUE,ahora,n+1,arcoTope,llena?1f:(ticks%NIVEL_TICS)/(float)NIVEL_TICS);
                        if(v.nivel>=arcoTope)v.brillo=C_ORO;
                    }
                }else if(abierta && fase==1){
                    enVentana(vistas[SUPERIOR],"weapon_rapid","Disparo potente",TOQUE,ahora);
                    vistas[SUPERIOR].brillo=C_ORO;
                }
                // (a coating on the string: its key shines)
                if(hay && j.revestido && vistas[IMPULSO].estado!=ATENUADO)vistas[IMPULSO].brillo=C_VERDE;
                break;
            }
            default:break;
        }
        if(fase>0 && !abierta)fase=0;
    }
}
