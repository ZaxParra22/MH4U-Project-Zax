// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

/** (0.2.0-beta, Zax: «intégralos según el código del juego, como hiciste con la barra de vida») The hunter's weapon as
 *  the game itself keeps it, for «Botones vivos»: the charge's real level, the long sword's spirit, the demon mode, the
 *  axe or the sword of the two that transform, the phials, the shells, the rounds in the clip, the extracts, the
 *  kinsect. The engine reads it once a frame from the game's memory and hands it over as whole numbers in a fixed order
 *  (its zax_vivos.h says where each one is in the game and which of the game's own functions shows what it means);
 *  nothing is written to the game.
 *
 *  A number that is not what the game can hold (a charge over 3, a gauge far over 100...) is not known, -1: its own
 *  mark is left off the key and the rest stands. No Android here: it is tested on a plain JVM (apk/tests-java/vivos). */
final class ZaxArma {
    /** How many numbers the engine hands over, and the order's version (its first number). */
    static final int CAMPOS=27,VERSION=1;
    /** The hunter's condition word: the glaive's extracts and the long sword's gauge held full. */
    static final int EXTRACTO_ROJO=1<<22,EXTRACTO_NARANJA=1<<23,EXTRACTO_BLANCO=1<<24,ESPIRITU_FIJO=1<<27;
    /** The switch axe's gauge from which its sword can be used, the charge blade's energy levels, its shield's longest
     *  time and the gunlance's cooling after a shot: the game's own numbers. */
    static final int FRASCO_MINIMO=42,ENERGIA_AMARILLA=30,ENERGIA_ROJA=46,ENERGIA_DE_MAS=72,ESCUDO_TOPE=18000,WYVERN_TOPE=7200;

    boolean conocida;
    /** The weapon's kind in the engine's numbers (ZaxVivos': 4 the heavy bowgun, 6 the light one). */
    int arma=-1;
    /** A switch axe or a charge blade: true its sword. */
    boolean espada;
    /** A charge held (great sword, hammer, bow): its level now, 0 to 3 (-1 not known); the one before; the game's ticks
     *  held (60 a second); and, a bow, whether it is past its last level. */
    int carga,cargaAntes,cargaTiempo;
    boolean cargaLlena;
    /** 0 to 100 (-1 not known): the long sword's spirit, the dual blades' demon gauge, the charge blade's sword energy. */
    int medidor;
    /** The long sword's aura (0 none, 1 white, 2 yellow, 3 red); a charge blade: over 0, its shield is charged. */
    int medidor2;
    boolean demonio,archidemonio;
    /** The switch axe's gauge, 0 to 100 (-1 not known). */
    int frasco;
    /** Rounds in the clip (a bowgun), shells (a gunlance) or phials filled (a charge blade), of how many (-1 and -1: not
     *  known). */
    int cargador,cargadorTope;
    /** A bowgun: the kind of ammunition loaded and how many of it are left in the pouch. */
    int municion,municionQueda;
    /** A bow: a coating is on the string. */
    boolean revestido;
    /** The aiming mode is on; a quick aim is held. */
    boolean mira,miraRapida;
    int condicion;
    /** The weapon's own timer (the long sword's aura, the charge blade's shield) and the gunlance's cooling. */
    int tiempoArma,tiempoComun;
    /** A gunlance's shells: 0 normal, 1 wide, 2 long. */
    int proyectil;
    /** The glaive's kinsect: 1 out, 0 at rest on the arm, -1 not known. */
    int kinsecto=-1;
    int kinsectoAguante;
    /** The hunter's own move as the game numbers it (its pl_st, act_st and act_no): which set of moves he is in and
     *  which move of it. No rule uses them yet: no table of them was read from the game's code, and what each number
     *  stands for is to be seen in a hunt's trace first. */
    int postura,conjunto,movimiento;
    /** (129) He rides a monster (the game's pw->mEmRideFlag). */
    boolean montado;

    void olvidar(){conocida=false;}

    /** From the engine's numbers (`n` of them in `v`). False, and nothing known: too few, another order, or no weapon
     *  the keys know. A number the game cannot hold for its weapon (or the engine's own -1) is "not known", -1, and only
     *  the mark that uses it is left off: the rest of the reading stands (candidate 94 dropped the whole reading, the
     *  sword or the axe of the two that transform with it, whenever one gauge was past what was expected of it). */
    boolean leer(int[] v,int n){
        conocida=false;
        if(v==null || n<CAMPOS || v.length<CAMPOS || v[0]!=VERSION)return false;
        if(v[1]<0 || v[1]>15)return false;
        arma=v[1];espada=v[2]==1;
        boolean cargaBien=v[3]>=0 && v[3]<=3 && v[4]>=0 && v[4]<=3;
        carga=cargaBien?v[3]:-1;cargaAntes=cargaBien?v[4]:-1;
        cargaTiempo=cargaBien?Math.max(0,v[5]):0;cargaLlena=cargaBien && v[6]!=0;
        medidor=v[7]<0 || v[7]>1000?-1:v[7];
        medidor2=v[8]<0 || v[8]>255?-1:v[8];
        demonio=(v[9]&1)!=0;archidemonio=(v[9]&2)!=0;
        frasco=v[10]<0 || v[10]>1000?-1:Math.min(100,v[10]);
        boolean cargadorBien=v[11]>=0 && v[11]<=99 && v[12]>=0 && v[12]<=99;
        cargador=cargadorBien?v[11]:-1;cargadorTope=cargadorBien?v[12]:-1;
        municion=v[13];municionQueda=v[14];
        revestido=v[15]>=0 && v[15]!=0xff;
        mira=(v[16]&1)!=0;miraRapida=(v[16]&2)!=0;
        condicion=v[17];
        tiempoArma=Math.max(0,v[18]);tiempoComun=Math.max(0,v[19]);
        proyectil=v[20]<0?0:v[20]%3;
        kinsecto=v[21]<0?-1:v[21]==0?0:1;kinsectoAguante=v[22];
        postura=v[23];conjunto=v[24];movimiento=v[25];montado=v[26]!=0;
        conocida=true;
        return true;
    }

    /** The charge blade's sword energy as the game's HUD grades it: 0 none, 1 yellow, 2 red, 3 too much. */
    int energia(){return medidor>=ENERGIA_DE_MAS?3:medidor>=ENERGIA_ROJA?2:medidor>=ENERGIA_AMARILLA?1:0;}
    boolean extracto(int cual){return (condicion&cual)!=0;}
}
