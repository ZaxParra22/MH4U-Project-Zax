// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

/** World equipment selects the four battle slots. Keys are native 3DS HID levels.
 * Chords and holds reach the game together so its animation owns the follow-up. */
final class ZaxWeaponProfile {
    static final int X=1024,A=1,B=2,R=256;
    final String name;
    final int directory;
    final String[] icons,labels;
    final int[] keys;
    private ZaxWeaponProfile(int directory,String name,String icons,String labels,int...keys){
        this.directory=directory;this.name=name;this.icons=icons.split(" ");this.labels=labels.split("\\|");this.keys=keys;
    }
    private static final ZaxWeaponProfile[] all=new ZaxWeaponProfile[16];
    static {
        all[1]=new ZaxWeaponProfile(1,"Espada y escudo","chop rising lateral bash","Corte vertical|Corte de avance|Corte lateral|Guardia",X,X|A,A,R);
        // (0.2.0-beta, the inputs' sheet Zax approved, «corrige»: the manual's p. 106) the blow after a charge is X, as the
        // game has it; it was R + X
        all[2]=new ZaxWeaponProfile(2,"Martillo","basic1 combo3 basic2 charge_idle","Golpe vertical|Golpe tras cargar|Golpe lateral|Cargar martillo",X,X,A,R);
        all[3]=new ZaxWeaponProfile(3,"Lanza","thrust dash rising counter","Estocada media|Carga de lanza|Estocada alta|Guardia",X,R|X|A,A,R);
        all[4]=new ZaxWeaponProfile(4,"Ballesta pesada","normal burst recarga piercing","Disparar|Disparo agachado|Recargar|Apuntar",A,X|A,X,R);
        all[6]=new ZaxWeaponProfile(6,"Ballesta ligera","fire cambio recarga aim","Disparar|Siguiente munición|Recargar|Apuntar",A,512|X,X,R);
        all[7]=new ZaxWeaponProfile(7,"Espada Larga","ataque_basico evasion remate espiritual_inicio","Corte vertical|Corte de retirada|Estocada|Cadena espiritual",X,X|A,A,R);
        all[8]=new ZaxWeaponProfile(8,"Hacha espada","axe rising wild cambio","Ataque principal|Ascendente o descarga|Ataque secundario|Transformar o recargar",X,X|A,A,R);
        all[9]=new ZaxWeaponProfile(9,"Lanza pistola","thrust rising shell guard","Estocada|Corte ascendente|Bombardeo|Guardia",X,X|A,A,R);
        all[10]=new ZaxWeaponProfile(10,"Arco","bow power rain impulse","Tensar arco|Aplicar revestimiento|Ataque secundario|Apuntar",X,X|A,A,R);
        all[15]=new ZaxWeaponProfile(10,"Arco","bow power rain impulse","Tensar arco|Aplicar revestimiento|Ataque secundario|Apuntar",R,X|A,A,X);
        all[11]=new ZaxWeaponProfile(11,"Espadas dobles","blades burst_normal impulse boost","Cadena doble|Ataque combinado|Corte circular|Modo demonio",X,X|A,A,R);
        all[12]=new ZaxWeaponProfile(12,"Cuerno de caza","note1 note3 note2 perform","Nota uno|Nota tres|Nota dos|Interpretar",X,X|A,A,R);
        all[13]=new ZaxWeaponProfile(13,"Glaive insecto","glaive vault sweep aim","Ataque principal|Salto con pértiga|Barrido|Apuntar kinsecto",X,R|B,A,R);
        all[14]=new ZaxWeaponProfile(14,"Hacha cargada","sword morph charge_strike guard","Ataque principal|Transformar|Ataque secundario|Guardia",X,R|X,A,R);
    }
    static ZaxWeaponProfile forWeapon(int id){return id>=0 && id<all.length?all[id]:null;}
    static int slot(String id){
        switch(id){case "ataque":return 0;case "impulso":return 1;case "superior":return 2;case "inferior":return 3;default:return -1;}
    }
}
