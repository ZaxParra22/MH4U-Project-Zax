// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

/** Live graphics presets. Each mask is a snapshot of the six engine switches, without a second saved setting. */
final class ZaxQualityProfile {
    interface Effects {
        int read(String key);
        boolean write(String key, int value);
    }
    private static final String[] KEYS = {"shadows", "bloom", "haze", "depth_of_field", "motion_blur", "radial_blur"};
    private static final int[] PRESETS = {0, 3, 15, 63};
    private static final String[] LABELS = {"Baja", "Media", "Alta", "Máxima"};
    private static final String[] DETAILS = {
        "Se desactivan los seis efectos.",
        "Sombras y resplandor.",
        "Sombras, resplandor, calima y profundidad de campo.",
        "Los seis efectos, incluidos los desenfoques de movimiento y radial."
    };
    static final int UNAVAILABLE = -1;
    enum Outcome { APPLIED, UNCHANGED, UNAVAILABLE, RESTORED, INCOMPLETE }
    static final class Result {
        final Outcome outcome;
        final int previous;
        Result(Outcome outcome,int previous) { this.outcome=outcome; this.previous=previous; }
    }

    static int read(Effects effects) {
        int mask=0;
        for(int i=0; i<KEYS.length; i++) {
            int value=effects.read(KEYS[i]);
            if(value!=0 && value!=1)return UNAVAILABLE;
            mask|=value<<i;
        }
        return mask;
    }
    static int index(int mask) {
        for(int i=0; i<PRESETS.length; i++) if(PRESETS[i]==mask)return i;
        return -1;
    }
    static String label(int mask) {
        if(mask==UNAVAILABLE)return "No disponible";
        int i=index(mask);return i<0?"Personalizada":LABELS[i];
    }
    static int count(){return PRESETS.length;}
    static int maskAt(int i){return PRESETS[i];}
    static String detail(int i){return DETAILS[i];}

    /** On failure undo only attempted writes; the caller keeps the prior mask for a retry if rollback fails. */
    static synchronized Result apply(Effects effects,int target) {
        if(target<0||target>63)throw new IllegalArgumentException("Invalid graphics snapshot");
        int before=read(effects);
        if(before==UNAVAILABLE)return new Result(Outcome.UNAVAILABLE,before);
        if(before==target)return new Result(Outcome.UNCHANGED,before);
        int attempted=0;
        boolean ok=true;
        for(int i=0; i<KEYS.length; i++) {
            int bit=1<<i;
            if(((before^target)&bit)==0)continue;
            attempted|=bit;
            int next=(target>>>i)&1;
            if(!effects.write(KEYS[i],next)||effects.read(KEYS[i])!=next){ok=false;break;}
        }
        if(ok&&read(effects)==target)return new Result(Outcome.APPLIED,before);
        for(int i=KEYS.length-1; i>=0; i--) {
            if((attempted&(1<<i))==0)continue;
            int prior=(before>>>i)&1;
            if(effects.read(KEYS[i])!=prior)effects.write(KEYS[i],prior);
        }
        return new Result(read(effects)==before?Outcome.RESTORED:Outcome.INCOMPLETE,before);
    }
    private ZaxQualityProfile(){}
}