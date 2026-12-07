package com.mh4u.projectzax;

import java.util.Arrays;

/**
 * A preset is a snapshot of real render, presentation and game settings.
 * (0.2.0-beta 135, Zax: «que los ajustes se reflejen según el usuario lo haga; nosotros nos encargamos de mejorar la
 * reproducción») Each level draws the 3D at its own scale, as it is: none turns the dynamic resolution on (it took the
 * player's ×3 down to ×2 by itself); that one has its own switch. Quality means a cleaner picture: the upscale is always
 * the smooth one with a crisp edge (no blurry stretch, no square pixels), and higher levels add resolution, edge
 * smoothing and the cheap scene effects. No level turns on bloom, depth of field, motion blur or radial blur; those stay
 * individual choices ("A medida"). The dynamic range a level writes (its floor, its scale, 60 FPS) is only what the
 * dynamic resolution takes if the player turns it on.
 * (171, Zax, 6-12: «en los preset gráfico no tocar efectos para nada, solo sombras 50 % procedural… muy bajo 1.5x con
 * todo desactivado, solo suavizado de bordes y nitidez al 80… bajo y medio 2x, alto 3x… todos en fps libre») A level no
 * longer writes any effect (glow, heat haze, the blurs stay as the player has them). It writes the 3D scale (×1, ×1.5,
 * ×2, ×2, ×3, ×3), the shadows (off in the two lowest; from «Bajo» up at 50, procedural edges), edge smoothing (from
 * «Muy bajo» up), the upscale's sharpness (80 in «Muy bajo») and the frame limit: «Sin límite» in all of them.
 */
final class ZaxGraphicsPreset {
    private static final String[] NAMES={"Extremadamente bajo","Muy bajo","Bajo","Medio","Alto","Máximo"};
    private static final String[] KEYS={"shadows","shadow_strength","shadow_edges",
            "fps_limit","antialiasing","smooth_scale","sharpness","base","percent",
            "dynamic","dynamic_fps","dynamic_max","dynamic_min"};
    // (dynamic_max is written before dynamic_min: see set())
    private static final int SHADOW_KEYS=3, BASE=7, PERCENT=8, DYNAMIC=9, TARGET=10, HIGH=11, LOW=12;
    static final int RATE=60, FREE=1000;  // (FREE: «Sin límite», the engine's kFpsUnlimited)
    // (171) the shadows: off in the two lowest levels; from «Bajo» up at 50 (the game's own) with procedural edges (4)
    private static final int[] SHADOWS={0,0,1,1,1,1};
    private static final int SHADOW_STRENGTH=50, SHADOW_PROCEDURAL=4;
    // 3D scale in quarters (4 = the console's resolution): the preferred one and the floor dynamic resolution may use.
    // The top level stops at 4x: beyond it a phone only loses frames, and dynamic resolution would need too long
    // to come down from the engine's own ceiling (up to 10x).
    private static final int[] RENDER={4,6,8,8,12,12}, FLOOR={4,4,4,6,8,8};  // (171: ×1, ×1.5, ×2, ×2, ×3, ×3)
    // Crisp upscale: how much of each pixel's edge stays sharp. Lower scales need more of it.
    private static final int[] DEFINITION={85,80,75,70,60,55};
    interface Settings {
        int read(String key);
        boolean write(String key,int value);
    }
    static final class Snapshot {
        final int[] values;
        Snapshot(int[] values){this.values=values;}
        boolean available(){for(int value:values)if(value<0)return false;return true;}
        boolean same(Snapshot other){return Arrays.equals(values,other.values);}
    }
    static int count(){return NAMES.length;}
    static String name(int i){return i<0?"Custom":NAMES[i];}  // (171, Zax: «aparezca preset custom»)
    static Snapshot read(Settings settings){
        int[] values=new int[KEYS.length];for(int i=0;i<KEYS.length;i++)values[i]=settings.read(KEYS[i]);
        return new Snapshot(values);
    }
    static Snapshot target(int i,int min,int max){
        int[] values=new int[KEYS.length];
        values[0]=SHADOWS[i];values[1]=SHADOW_STRENGTH;values[2]=SHADOW_PROCEDURAL;
        // (0.0.4, Zax: «ni fps libres provocando inestabilidad») a level never asks for «Sin límite»: 60, the 142's
        // rule; a higher limit the player chose stays (keepRate keeps the player's limit)
        values[FPS]=RATE;
        values[4]=i>=1?1:0;
        values[5]=1;
        values[6]=DEFINITION[i];
        values[PERCENT]=100;
        values[BASE]=Math.max(min,Math.min(max,RENDER[i]));
        values[DYNAMIC]=0;  // (135: the level's scale as it is; the dynamic resolution only by its own switch)
        values[TARGET]=RATE;
        values[HIGH]=values[BASE];
        values[LOW]=Math.max(min,Math.min(values[HIGH],FLOOR[i]));
        return new Snapshot(values);
    }
    /**
     * (0.4.40) The level's own settings with the player's effects kept as they are (shadows, glow, heat haze and the
     * blurs: the first six keys). The automatic level uses it: it looks after the resolution and the rate, and no longer
     * turns off, at each session, an effect the player chose (it did: the glow and the shadows went back each time).
     */
    static Snapshot keepEffects(Snapshot goal,Snapshot now){return keepRate(goal,now);}
    private static final int FPS=3;  // (KEYS: fps_limit)
    /**
     * (0.0.2 · 229, Zax: «los preset de calidad no responden bien, ninguno se ajusta, se queda Custom… asígnalos sin
     * tocar los efectos») A level is only its picture: the edge smoothing, the smooth upscale, its sharpness and the 3D
     * scale (base and 100 %). Everything else the player has stays as it is and is not looked at to say which level it
     * is: the shadows (an effect), the frame limit, the dynamic resolution's switch and its range. Before, a shadow, a
     * frame limit or a dynamic range the player had set made every level read «Custom», and a write the engine refused
     * on any of those keys stopped the level half-way.
     */
    private static final boolean[] OWN=new boolean[KEYS.length];
    static{for(int i=4;i<=PERCENT;i++)OWN[i]=true;}  // antialiasing, smooth_scale, sharpness, base, percent
    static Snapshot keepRate(Snapshot goal,Snapshot now){
        int[] values=goal.values.clone();
        for(int i=0;i<values.length;i++)if(!OWN[i] && now.values[i]>=0)values[i]=now.values[i];
        return new Snapshot(values);
    }
    /** (229) The level's own part of a snapshot, to tell whether the player changed the level itself. */
    static String levelPart(Snapshot s){
        StringBuilder b=new StringBuilder();
        for(int i=0;i<KEYS.length;i++)if(OWN[i])b.append(s.values[i]).append(',');
        return b.toString();
    }
    /** (0.4.40) The 3D multiplier a level asks for (quarters), as its row shows it. */
    static int scale(int i,int min,int max){return target(i,min,max).values[BASE];}
    static int selected(Snapshot snapshot,int min,int max){return selected(snapshot,min,max,false);}
    /** (0.4.40) `ownEffects`: the player's effects are not the level's (the automatic level keeps them). */
    static int selected(Snapshot snapshot,int min,int max,boolean ownEffects){
        if(!snapshot.available() || min<2 || max<min)return -1;
        for(int i=0;i<count();i++){
            Snapshot level=target(i,min,max);
            if(snapshot.same(ownEffects?keepEffects(level,snapshot):keepRate(level,snapshot)))return i;
        }
        return -1;
    }
    static boolean set(Settings settings,Snapshot goal){
        if(!goal.available())return false;
        // The engine keeps dynamic_min <= dynamic_max at every write. Opening the range down to the engine's floor
        // first makes any new range reachable: then dynamic_max (never below the floor) and dynamic_min (never above
        // the new maximum) are written in that order, as KEYS lists them.
        int floor=settings.read("min");
        boolean range=settings.read("dynamic_min")!=goal.values[LOW] || settings.read("dynamic_max")!=goal.values[HIGH];
        if(range && floor>=2 && settings.read("dynamic_min")!=floor)settings.write("dynamic_min",floor);
        // (229) every key is tried: one the engine refuses no longer leaves the rest of the level unwritten
        boolean all=true;
        for(int i=0;i<KEYS.length;i++){
            if(settings.read(KEYS[i])==goal.values[i])continue;
            if(!settings.write(KEYS[i],goal.values[i]) || settings.read(KEYS[i])!=goal.values[i]){
                all=false;
                android.util.Log.w("MH4U-Zax","Calidad: el motor no aceptó "+KEYS[i]+"="+goal.values[i]+" (queda "+settings.read(KEYS[i])+")");
            }
        }
        return all;
    }

    /**
     * The level this phone can hold at 60 FPS. Memory and big cores stand for the class of the phone;
     * the engine's own scale limit (lower on weaker GPUs) caps it. Dynamic resolution covers what remains.
     */
    // (0.4.41) As in 0.4.39 again: 0.4.40 also raised it by Android's media performance class, which put phones on levels
    // they could not hold (Zax 24/11: frame drops).
    static int recommend(long memoryBytes,int cores,int maxQuarters){
        double gib=memoryBytes/(1024.0*1024*1024);
        int level;
        if(gib<3.2 || cores<=4)level=0;
        else if(gib<4.5)level=1;
        else if(gib<6.5)level=2;
        else if(gib<9)level=3;
        else if(gib<13)level=4;
        else level=5;
        if(maxQuarters>0 && maxQuarters<12)level=Math.min(level,3);
        if(maxQuarters>0 && maxQuarters<8)level=Math.min(level,1);
        return level;
    }

    /**
     * (0.4.40) The automatic level learns from the hunts themselves. Every level asks dynamic resolution for 60 FPS:
     * the 3D scale goes down to its floor while the phone cannot hold them. Over three minutes of hunting (a sample
     * every two seconds), the scale at its floor most of the time: the level is too much for this phone (one down).
     * (0.4.41) It only goes down: 0.4.40 also went one up when the scale stayed at its top, and a level that held for
     * three minutes did not hold later (the phone warm, a busier area): frame drops.
     */
    static final class Learn {
        static final long SAMPLE_MS=2000;
        static final int WINDOW=90;                 // samples: three minutes
        static final int FLOOR_SHARE=60;
        private int samples, atFloor;
        /** One sample: the active scale and the dynamic range (quarters). -1 one level down, 0 nothing (yet). */
        int feed(int actual,int low,int high){
            if(actual<2 || low<2 || high<=low)return 0;  // (a level with no range to read: nothing to learn)
            ++samples;
            if(actual<=low)++atFloor;
            if(samples<WINDOW)return 0;
            int verdict=atFloor*100>=samples*FLOOR_SHARE?-1:0;
            samples=atFloor=0;
            return verdict;
        }
        void reset(){samples=atFloor=0;}
    }
    private ZaxGraphicsPreset(){}
}
