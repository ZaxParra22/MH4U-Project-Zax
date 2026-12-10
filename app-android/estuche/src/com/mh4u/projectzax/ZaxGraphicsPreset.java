// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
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
    // (0.0.5b, Zax: «para dispositivos de gama baja… 1x con 130 %… ideas para preset y automático»; «sí»; «aplícalo en
    // teléfonos de baja gama, solo 30 fps») Eight levels in quarter steps of the 3D (the engine draws in quarters: ×1 · 130 %
    // gives what ×1 · 125 % gives, 500×300), each written as the multiplier and its percentage the resolution page shows.
    // The two levels for phones of 2 to 3 GB (Mínimo, Ahorro) hold 30 FPS as part of the level: a weak phone keeps an even
    // 30 better than an uneven 60. From «Bajo» up the frame limit stays the player's (60 the first time).
    private static final String[] NAMES={"Mínimo","Ahorro","Bajo","Bajo +","Medio","Alto","Muy alto","Máximo"};
    private static final String[] KEYS={"shadows","shadow_strength","shadow_edges",
            "fps_limit","antialiasing","smooth_scale","sharpness","base","percent",
            "dynamic","dynamic_fps","dynamic_max","dynamic_min"};
    // (dynamic_max is written before dynamic_min: see set())
    private static final int SHADOW_KEYS=3, BASE=7, PERCENT=8, DYNAMIC=9, TARGET=10, HIGH=11, LOW=12;
    static final int RATE=60, LOW_RATE=30, FREE=1000;  // (FREE: «Sin límite», the engine's kFpsUnlimited)
    // shadows off in the three lowest; from «Bajo +» up at 50 (the game's own) with procedural edges (4)
    private static final int[] SHADOWS={0,0,0,1,1,1,1,1};
    private static final int SHADOW_STRENGTH=50, SHADOW_PROCEDURAL=4;
    // the 3D: the multiplier in quarters (4 = ×1, the console's) and its percentage
    // (0.0.5c, Zax: «según el dispositivo se asignan preset… 0.5x con 180 % en mínimo… bajo 1x 100 %, medio 2x 70 %, alto
    // 2x 100 %, así sucesivamente inteligente»; the table he approved) the low levels on a small multiplier with a high
    // percentage, the high ones on ×2 and ×3, each one quarter of the console's picture above the one before (the engine
    // draws in quarters: ×0.5 · 180 % is ×1 · 100 %, so no two levels give the same picture)
    private static final int[] QUARTERS={3,4,5,6,7,8,10,12};
    private static final int[] MULTIPLIER={2,2,4,4,8,8,8,12}, PERCENTAGE={150,200,125,150,87,100,125,100};
    // edge smoothing from «Ahorro» up; the crisp upscale's sharpness, more for the lower scales
    private static final int[] SMOOTHING={0,1,1,1,1,1,1,1}, DEFINITION={85,85,80,75,70,65,60,55};
    // the levels that hold 30 FPS (the phones of 2 to 3 GB)
    private static final boolean[] HALF_RATE={true,true,true,true,false,false,false,false};
    static boolean holdsLowRate(int i){return i>=0 && i<HALF_RATE.length && HALF_RATE[i];}
    /**
     * (0.0.5c, Zax: «que el 30 fps se aplique en bajo… en medio alto 60 120 etc según sus hz») Each level's own frame
     * limit, by the screen: 30 up to «Bajo +»; 60 in «Medio»; «Alto» 90 on a screen of 90 Hz or more; «Muy alto» and
     * «Máximo» what the screen gives, up to 120. Written when the level is chosen; the player can change it after.
     */
    static int rate(int i){
        int hz=screenHz;
        if(HALF_RATE[i])return LOW_RATE;
        if(i<=4 || hz<90)return RATE;
        if(i==5)return 90;
        return hz>=120?120:90;
    }
    /** The screen's fastest refresh at its current size (60 until the game screen reads it). */
    static volatile int screenHz=60;
    static void readScreen(android.app.Activity a){
        try{
            android.view.Display d=a.getWindowManager().getDefaultDisplay();
            android.view.Display.Mode now=d.getMode();float best=d.getRefreshRate();
            for(android.view.Display.Mode m:d.getSupportedModes())
                if(m.getPhysicalWidth()==now.getPhysicalWidth()&&m.getPhysicalHeight()==now.getPhysicalHeight())best=Math.max(best,m.getRefreshRate());
            screenHz=Math.max(30,Math.round(best));
        }catch(RuntimeException ignored){}
    }
    /** The quarters a level draws on this phone: the table's, spread over the scale the phone has when it is narrower. */
    static int levelQuarters(int i,int min,int max){
        int lo=QUARTERS[0],hi=QUARTERS[QUARTERS.length-1];
        if(max>=hi && min<=lo)return QUARTERS[i];
        int a=Math.max(min,Math.min(max,Math.max(lo,min))),b=Math.max(a,Math.min(max,hi));
        if(min>lo && max>=hi)b=Math.max(a,Math.min(max,16));  // (a floor above the table, an old Adreno's ×3: up to ×4)
        return Math.max(min,Math.min(max,Math.round(a+(QUARTERS[i]-lo)*(b-a)/(float)(hi-lo))));
    }
    /** A multiplier (in quarters) and its percentage that give these quarters, on the table's way. */
    private static int[] split(int i,int q,int min,int max){
        if(q==QUARTERS[i] && MULTIPLIER[i]>=min && MULTIPLIER[i]<=max)return new int[]{MULTIPLIER[i],PERCENTAGE[i]};
        int base=4;
        for(int m:new int[]{2,4,8,12,16,20,24,28,32,36,40})if(m>=min && m<=max && m<=q)base=m;
        base=Math.max(min,Math.min(max,base));
        int pct=Math.max(25,Math.min(300,(100*q+base/2)/base));
        while(quarters(base,pct)<q && pct<300)pct++;
        while(quarters(base,pct)>q && pct>25)pct--;
        return new int[]{base,pct};
    }
    /** «×0.5 · 150 % → ×0.75», as the level's row shows it on this phone. */
    static String scaleLabel(int i,int min,int max){
        int q=levelQuarters(i,min,max);int[] bp=split(i,q,min,max);
        return "×"+times(bp[0])+" · "+bp[1]+" % → ×"+times(q);
    }
    static String times(int quarters){
        return quarters%4==0?String.valueOf(quarters/4):String.valueOf(quarters/4f).replaceAll("0+$","");
    }
    /** The memory a level is for, as its row shows it. */
    static String memoryLabel(int i){return new String[]{"2 GB","2–3 GB","3 GB","4 GB","6 GB","8 GB","12 GB","16 GB"}[i];}
    interface Settings {
        int read(String key);
        boolean write(String key,int value);
    }
    static final class Snapshot {
        final int[] values;
        final boolean ownRate;  // (0.0.5b) the frame limit is the level's own (Mínimo, Ahorro: 30 FPS)
        Snapshot(int[] values){this(values,false);}
        Snapshot(int[] values,boolean ownRate){this.values=values;this.ownRate=ownRate;}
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
        // (0.0.4, Zax: «ni fps libres provocando inestabilidad») a level never asks for «Sin límite»; (0.0.5c) each level
        // writes its own limit by the screen (rate())
        values[FPS]=rate(i);
        values[4]=SMOOTHING[i];
        values[5]=1;
        values[6]=DEFINITION[i];
        // (0.0.5c, Zax: «en otros dispositivos esos cambios no se aplican») on a phone whose scale is narrower than the
        // table (a GPU that stops at ×2, a safe start, an old Adreno from ×3) every level was cut to the same scale and
        // they all looked alike; now the levels are spread over the scale it has, each with a multiplier the engine takes
        int[] bp=split(i,levelQuarters(i,min,max),min,max);
        values[BASE]=bp[0];
        values[PERCENT]=bp[1];
        values[DYNAMIC]=0;  // (135: the level's scale as it is; the dynamic resolution only by its own switch)
        values[TARGET]=values[FPS];
        values[HIGH]=Math.max(min,Math.min(max,quarters(values[BASE],values[PERCENT])));
        values[LOW]=Math.max(min,Math.min(values[HIGH],4));
        return new Snapshot(values,true);
    }
    /** The quarters the engine draws for a multiplier and its percentage (zax_render_settings.h's rounding). */
    static int quarters(int base,int percent){return (base*percent+50)/100;}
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
    private static boolean own(Snapshot level,int i){return OWN[i] || (i==FPS && level.ownRate);}
    /** (0.0.5c) What tells a level: its picture only. Its frame limit is written with it, and the player may change it. */
    private static boolean tells(int i){return OWN[i];}
    static Snapshot keepRate(Snapshot goal,Snapshot now){
        int[] values=goal.values.clone();
        for(int i=0;i<values.length;i++)if(!own(goal,i) && now.values[i]>=0)values[i]=now.values[i];
        return new Snapshot(values,goal.ownRate);
    }
    /** (229) The level's own part of a snapshot, to tell whether the player changed the level itself. */
    static String levelPart(Snapshot s){
        // (0.0.5b) the 3D as the quarters drawn (×1 · 150 % and ×1.5 · 100 % are one picture), and the frame limit: a
        // limit the player changes under «Automático» is theirs (226)
        StringBuilder b=new StringBuilder();
        for(int i=4;i<BASE;i++)b.append(s.values[i]).append(',');
        b.append(quarters(s.values[BASE],s.values[PERCENT])).append(',').append(s.values[FPS]);
        return b.toString();
    }
    /** (0.0.5b) The level's part of `now` is `level`'s: the 3D compared as the quarters drawn. */
    private static boolean matches(Snapshot level,Snapshot now){
        for(int i=0;i<KEYS.length;i++){
            if(i==BASE || i==PERCENT || !tells(i))continue;
            if(level.values[i]!=now.values[i])return false;
        }
        return quarters(level.values[BASE],level.values[PERCENT])==quarters(now.values[BASE],now.values[PERCENT]);
    }
    /** (0.4.40) The 3D multiplier a level asks for (quarters), as its row shows it. */
    static int scale(int i,int min,int max){return target(i,min,max).values[HIGH];}
    static int selected(Snapshot snapshot,int min,int max){return selected(snapshot,min,max,false);}
    /** (0.4.40) `ownEffects`: the player's effects are not the level's (the automatic level keeps them). */
    static int selected(Snapshot snapshot,int min,int max,boolean ownEffects){
        if(!snapshot.available() || min<2 || max<min)return -1;
        // (0.0.5b) by what the level sets, the 3D as the quarters drawn: a scale written as ×1.5 (the levels before 0.0.5b)
        // still reads as «Bajo» (×1 · 150 %)
        for(int i=0;i<count();i++)if(matches(target(i,min,max),snapshot))return i;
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
    static int recommend(long memoryBytes,int cores,int maxQuarters){return recommend(memoryBytes,cores,maxQuarters,-1);}
    /** (0.0.6, Zax: «con todas las GPU… MediaTek, T606… con todos») `gpuCap`: the highest level this GPU holds, by its
     *  family and model (the engine's gpu_nivel: Adreno, Mali, Immortalis, PowerVR, Xclipse, Maleoon); -1 unknown. */
    static int recommend(long memoryBytes,int cores,int maxQuarters,int gpuCap){
        // (0.0.5b) by the memory the system reports (a phone sold as 2 GB reports about 1.8, one of 8 about 7.3)
        double gib=memoryBytes/(1024.0*1024*1024);
        int level;
        if(gib<2.4)level=0;        // 2 GB
        else if(gib<3.0)level=1;   // 2–3 GB
        else if(gib<3.7)level=2;   // 3 GB
        else if(gib<4.6)level=3;   // 4 GB
        else if(gib<6.6)level=4;   // 6 GB
        else if(gib<9.5)level=5;   // 8 GB
        else if(gib<13.5)level=6;  // 12 GB
        else level=7;              // 16 GB
        if(cores<=4)level=Math.min(level,1);
        // the engine's own ceiling (lower on weaker GPUs)
        if(maxQuarters>0 && maxQuarters<12)level=Math.min(level,5);
        if(maxQuarters>0 && maxQuarters<8)level=Math.min(level,3);
        if(gpuCap>=0 && gpuCap<NAMES.length)level=Math.min(level,gpuCap);
        return level;
    }

    /**
     * (0.0.5b) «Automático» measures the real frames of the hunts (the FPS counter's figure, ZaxPerf), no longer the
     * dynamic resolution (off since 135, so the old one never lowered anything). A sample every two seconds of hunting;
     * after three minutes, if a quarter of them or more were under 90 % of the limit, the level is too much for this phone:
     * one step down. At most one step a session, never up by itself; nothing changes while playing in between.
     */
    static final class Learn {
        static final long SAMPLE_MS=2000;
        static final int WINDOW=90;                 // samples: three minutes
        static final int SHORT_SHARE=25;
        private int samples, shortOnes;
        /** One sample: the frames a second now and the limit. -1 one level down, 0 nothing (yet). */
        int feed(float fps,int limit){
            if(fps<=1f || limit<=0)return 0;        // (no reading: a load, a menu of the app's)
            int goal=limit>=FREE?RATE:Math.min(limit,120);
            ++samples;
            if(fps<goal*0.9f)++shortOnes;
            if(samples<WINDOW)return 0;
            int verdict=shortOnes*100>=samples*SHORT_SHARE?-1:0;
            samples=shortOnes=0;
            return verdict;
        }
        void reset(){samples=shortOnes=0;}
    }
    private ZaxGraphicsPreset(){}
}
