// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.content.Context;

/** (0.2.0-beta 122, Zax: «hagamos un panel donde estará ataques y en él una lista de las armas, donde tocaremos gs: al
 *  activar estará presente la nueva forma de atacar y apagar la que tiene el juego, por defecto al mismo tiempo el
 *  ajuste de los controles para que coordinen al ataque… considerando mis botones vivos») Menú › Controles › Ataques:
 *  the weapons and, for each, whether it attacks the game's way or with a new chain of the port's.
 *
 *  The great sword's chain (docs/propuestas/2026-11-30-gran-espada-cadena.png): Tajo cargado, then (128: two charges)
 *  the same Ataque key held again for the Tajo cargado absoluto (the sword planted in front, a handspring on it that
 *  carries him forward, then the heavy fall: two hits, the first light, the second heavy). On, the game's own way to the strong one by hand (a tap for the kick, then a
 *  hold) is off; the kick is a key of its own, never Ataque (Zax: «es como el botón de agacharse»). The
 *  second switch, on by default, puts the chain on the «Botones vivos» keys (its names, rings, glow and branches) even
 *  with the live buttons off for the other weapons. The engine adds what buttons cannot (port/src/zax_cadena.h). */
final class ZaxAtaques {
    private ZaxAtaques(){}
    /** The weapons in the engine's numbers (5 is none: the bowguns share 4 and 6). */
    static final String[] ARMAS={"Gran espada","Espada y escudo","Martillo","Lanza","Ballesta pesada","","Ballesta ligera",
            "Espada larga","Hacha espada","Lanza pistola","Arco","Espadas dobles","Cornamusa","Glaive insecto","Hacha cargada"};
    /** The weapons that have a chain of the port's (the rest: the game's way, for now). */
    static boolean tieneCadena(int arma){return arma==ZaxVivos.GRAN_ESPADA;}

    static boolean cadenaGs(Context c){return c.getSharedPreferences("radial",0).getBoolean("ataqueGsCadena",false);}
    static void cadenaGs(Context c,boolean on){c.getSharedPreferences("radial",0).edit().putBoolean("ataqueGsCadena",on).apply();}
    static boolean botonesGs(Context c){return c.getSharedPreferences("radial",0).getBoolean("ataqueGsBotones",true);}
    static void botonesGs(Context c,boolean on){c.getSharedPreferences("radial",0).edit().putBoolean("ataqueGsBotones",on).apply();}

    /** What the menu's row says. */
    static String resumen(Context c){return cadenaGs(c)?"Gran espada: cadena nueva":"Todas como el juego";}
}
