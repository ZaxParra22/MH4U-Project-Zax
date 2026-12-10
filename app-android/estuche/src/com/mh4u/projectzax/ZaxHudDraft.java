// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

/** Positions in guest layout pixels. The saved values are retained independently of the live preview. */
final class ZaxHudDraft {
    static final int COUNT = 11;  // (155: the game's target camera panel and its Signal panel, out of the touch screen)  // (0.2.0-beta: the weapon's own gauge, the engine's eighth part; 132: the Frenzy's mark, the ninth)
    static final int METER = COUNT, TELEMETRY = COUNT + 1;
    // (0.4.33) The monsters' health bars (the Barra y daño del monstruo mod): on the game's picture like the game's own
    // parts, but the app's to draw. Their block grows to the left and down from its top right corner, as the engine draws
    // it (hunt_bars.cpp: a plate 46% of the picture's height long and 3% tall at size 100, 2% from the edges).
    static final int MONSTER = COUNT + 2;
    static final float BAR_LENGTH = .46f*240, BAR_HEIGHT = .03f*240, BAR_MARGIN = .02f*240;
    static final float DEFAULT_METER_X = .46f, DEFAULT_METER_Y = .02f;
    final boolean hasGame;
    final float width;
    static final float MOST_X = 1024;   // (132) the farthest a part goes across (hooks.cpp's own limit)
    private float mapLeft,mapTop,mapRight,mapBottom;
    // Android overlays are positioned in the remaining space after their footprint and safe insets.
    private final float[] originX=new float[2],originY=new float[2],rangeX=new float[2],rangeY=new float[2];
    final int[] sizes = new int[COUNT], savedSizes = new int[COUNT];
    private final float[] pivots = new float[COUNT*2];
    final float[] base = new float[(COUNT + 3) * 4];
    final float[] saved = new float[(COUNT + 3) * 2];
    final float[] offsets = new float[(COUNT + 3) * 2];
    boolean hasMonster;      // the bars are on (the mod): the editor offers them
    // (0.4.38) Hidden in the editor, a flag per part (the game's seven, the FPS counter, the clock and battery line, the
    // monsters' bars), and as kept: hidden parts are not shown in the game, their place and size are kept.
    final boolean[] hidden = new boolean[COUNT + 3], savedHidden = new boolean[COUNT + 3];
    int monsterSize = 100, savedMonsterSize = 100;

    ZaxHudDraft(float[] snapshot) {
        this(snapshot,400f,DEFAULT_METER_X,DEFAULT_METER_Y,.15f,.08f);
    }
    ZaxHudDraft(float[] snapshot, float screenWidth, float meterX, float meterY,
                float widthFraction, float heightFraction) {
        hasGame = snapshot != null;
        if (hasGame && ((snapshot.length != COUNT*6+1 && snapshot.length != COUNT*9+1) || !(snapshot[0] > 0)))
            throw new IllegalArgumentException("HUD snapshot");
        width = hasGame ? snapshot[0] : Math.max(1,screenWidth);
        mapRight=width;mapBottom=240;
        java.util.Arrays.fill(sizes,100);
        java.util.Arrays.fill(savedSizes,100);
        for (int i = 0; hasGame && i < COUNT; i++) {
            System.arraycopy(snapshot, 1 + i*6, base, i*4, 4);
            System.arraycopy(snapshot, 5 + i*6, saved, i*2, 2);
            int k = 1+COUNT*6+3*i;
            boolean extended = snapshot.length == COUNT*9+1;
            float factor = extended ? snapshot[k+2] : 1f;
            if (!(factor >= .49f && factor <= 2.01f)) throw new IllegalArgumentException("HUD scale");
            sizes[i] = savedSizes[i] = Math.round(factor*100);
            for (int axis=0;axis<2;axis++)
                pivots[i*2+axis] = extended ? snapshot[k+axis] : base[i*4+axis];
            for (int side=0;side<4;side++) {
                float pivot=pivots[i*2+(side&1)];
                base[i*4+side]=pivot+(base[i*4+side]-pivot)/factor;
            }
        }
        System.arraycopy(saved, 0, offsets, 0, saved.length);
        overlay(METER,meterX,meterY,widthFraction,heightFraction,0,0,0,0);
        telemetry(0,0,.26f,.065f,.01f,.01f,.01f,.01f);
        int k=4*MONSTER;   // (their own place, at size 100: the top right corner)
        base[k+2]=width-BAR_MARGIN; base[k+1]=BAR_MARGIN; base[k]=base[k+2]-BAR_LENGTH; base[k+3]=base[k+1]+BAR_HEIGHT;
    }
    /** The bars as the engine keeps them: their block's top right corner in thousandths of the picture (-1: their own
     *  place) and their size in percent. */
    void monster(int x,int y,int size){
        hasMonster=hasGame;
        monsterSize=savedMonsterSize=Math.max(50,Math.min(200,size));
        float dx=0,dy=0;
        if(x>=0 && y>=0){dx=x/1000f*width-base[4*MONSTER+2]; dy=y/1000f*240-base[4*MONSTER+1];}
        saved[2*MONSTER]=offsets[2*MONSTER]=dx; saved[2*MONSTER+1]=offsets[2*MONSTER+1]=dy;
        place(MONSTER,dx,dy);
        saved[2*MONSTER]=offsets[2*MONSTER]; saved[2*MONSTER+1]=offsets[2*MONSTER+1];
    }
    /** For the engine: their top right corner in thousandths of the picture, -1 at their own place (never moved). */
    int monsterX(){return monsterMoved()?Math.round(1000*(base[4*MONSTER+2]+offsets[2*MONSTER])/width):-1;}
    int monsterY(){return monsterMoved()?Math.round(1000*(base[4*MONSTER+1]+offsets[2*MONSTER+1])/240f):-1;}
    private boolean monsterMoved(){return offsets[2*MONSTER]!=0 || offsets[2*MONSTER+1]!=0;}
    int size(int part){return part==MONSTER?monsterSize:part<COUNT?sizes[part]:100;}
    boolean scalable(int part){return part<COUNT || part==MONSTER;}
    /** On the game's picture (its coordinates), not on the phone's screen. */
    static boolean onPicture(int part){return part<COUNT || part==MONSTER;}
    void telemetry(float x,float y,float w,float h,float left,float top,float right,float bottom) {
        overlay(TELEMETRY,x,y,w,h,left,top,right,bottom);
    }
    private void overlay(int part,float x,float y,float w,float h,float left,float top,float right,float bottom) {
        int i=part-METER,k=part*4;
        float defaultX=part==METER?DEFAULT_METER_X:0,defaultY=part==METER?DEFAULT_METER_Y:0;
        originX[i]=unit(left)*width; originY[i]=unit(top)*240;
        float availableW=Math.max(0,width-originX[i]-unit(right)*width);
        float availableH=Math.max(0,240-originY[i]-unit(bottom)*240);
        float spanW=Math.min(availableW,width*unit(w)),spanH=Math.min(availableH,240*unit(h));
        rangeX[i]=availableW-spanW;rangeY[i]=availableH-spanH;
        base[k]=originX[i]+defaultX*rangeX[i];base[k+1]=originY[i]+defaultY*rangeY[i];
        base[k+2]=base[k]+spanW;base[k+3]=base[k+1]+spanH;
        saved[part*2]=offsets[part*2]=(unit(x)-defaultX)*rangeX[i];
        saved[part*2+1]=offsets[part*2+1]=(unit(y)-defaultY)*rangeY[i];
    }
    int changed() {
        int mask = 0;
        for (int i = hasGame ? 0 : METER; i <= TELEMETRY; i++)
            if (offsets[2*i] != saved[2*i] || offsets[2*i+1] != saved[2*i+1] || (i<COUNT && sizes[i]!=savedSizes[i])
                    || hidden[i] != savedHidden[i]) mask |= 1<<i;
        if (hasMonster && (offsets[2*MONSTER] != saved[2*MONSTER] || offsets[2*MONSTER+1] != saved[2*MONSTER+1]
                || monsterSize != savedMonsterSize || hidden[MONSTER] != savedHidden[MONSTER])) mask |= 1<<MONSTER;
        return mask;
    }
    /** (0.4.38) What is hidden as kept: the game's parts (a bit each), the FPS counter, the clock line, the bars. */
    void hiddenFrom(int gameMask, boolean meter, boolean telemetry, boolean monster) {
        for (int i = 0; i < COUNT; i++) hidden[i] = savedHidden[i] = hasGame && (gameMask >> i & 1) != 0;
        hidden[METER] = savedHidden[METER] = meter;
        hidden[TELEMETRY] = savedHidden[TELEMETRY] = telemetry;
        hidden[MONSTER] = savedHidden[MONSTER] = monster;
    }
    void toggleHidden(int part) { if (part >= 0 && part < hidden.length) hidden[part] = !hidden[part]; }
    /** The game's parts hidden now (`kept`: as kept), a bit each. */
    int hiddenGame(boolean kept) {
        boolean[] h = kept ? savedHidden : hidden; int mask = 0;
        for (int i = 0; i < COUNT; i++) if (h[i]) mask |= 1 << i;
        return mask;
    }
    int nativeChanged() { return changed() & ((1<<COUNT)-1); }
    float[] nativeValues(boolean original) {
        float[] result=new float[3*COUNT];
        float[] xy=original?saved:offsets;
        int[] percent=original?savedSizes:sizes;
        for(int i=0;i<COUNT;i++){
            result[i*3]=xy[i*2]; result[i*3+1]=xy[i*2+1]; result[i*3+2]=percent[i];
        }
        return result;
    }
    float edge(int part,int side) {
        float value=base[part*4+side];
        if(part==MONSTER){   // (it grows to the left and down from its top right corner)
            float s=monsterSize/100f;
            if(side==0)return base[part*4+2]-BAR_LENGTH*s;
            if(side==3)return base[part*4+1]+BAR_HEIGHT*s;
            return value;
        }
        if(part>=COUNT)return value;
        float pivot=pivots[part*2+(side&1)];
        return pivot+(value-pivot)*sizes[part]/100f;
    }
    void visibleViewport(float[] viewport){
        if(viewport==null || viewport.length!=4 || !(viewport[2]>0) || !(viewport[3]>0)){
            mapLeft=0;mapTop=0;mapRight=width;mapBottom=240;return;
        }
        mapLeft=width*unit(-viewport[0]/viewport[2]);mapTop=240*unit(-viewport[1]/viewport[3]);
        mapRight=width*unit((1-viewport[0])/viewport[2]);mapBottom=240*unit((1-viewport[1])/viewport[3]);
    }
    int maxSize(int part) {
        if(part==MONSTER)return Math.max(50,Math.min(200,(int)Math.floor(100*width/BAR_LENGTH)));
        float width0=base[part*4+2]-base[part*4],height0=base[part*4+3]-base[part*4+1];
        return Math.max(50,Math.min(200,(int)Math.floor(100*Math.min((part==4?mapRight-mapLeft-6:width)/width0,(part==4?mapBottom-mapTop-6:240f)/height0))));
    }
    void resize(int part,int percent) {
        if(part==MONSTER){
            monsterSize=Math.max(50,Math.min(maxSize(MONSTER),percent));
            place(MONSTER,offsets[2*part],offsets[2*part+1]);
            return;
        }
        if(part>=COUNT)return;
        sizes[part]=Math.max(50,Math.min(maxSize(part),percent));
        place(part,offsets[2*part],offsets[2*part+1]);
    }
    boolean meterChanged(){return (changed() & (1<<METER)) != 0;}
    float meterX(){return overlayX(METER);}
    float meterY(){return overlayY(METER);}
    float overlayX(int part){
        int i=part-METER;float x=part==METER?DEFAULT_METER_X:0;
        return rangeX[i]>0?unit(x+offsets[part*2]/rangeX[i]):x;
    }
    float overlayY(int part){
        int i=part-METER;float y=part==METER?DEFAULT_METER_Y:0;
        return rangeY[i]>0?unit(y+offsets[part*2+1]/rangeY[i]):y;
    }
    private static float unit(float value){return Math.min(1f,Math.max(0f,value));}
    static float telemetryAnchor(int corner, boolean horizontal, float custom) {
        if (corner == 4) return unit(custom);
        if (corner < 0 || corner > 3) return 0;
        return horizontal ? (corner & 1) : ((corner >> 1) & 1);
    }
    static int telemetryCorner(float x, float y) {
        final float epsilon = 0.00001f;
        boolean left = x <= epsilon, right = x >= 1-epsilon;
        boolean top = y <= epsilon, bottom = y >= 1-epsilon;
        if ((left || right) && (top || bottom)) return (right ? 1 : 0) + (bottom ? 2 : 0);
        return 4;
    }
    interface Writer {
        boolean originals(float[] values,int mask);
        /** (0.4.38) The game's parts hidden (a bit each); false: not kept. */
        default boolean gameHidden(int mask){return true;}
        /** (0.4.38) The FPS counter, the clock line or the monsters' bars hidden or shown. */
        default void hide(int part,boolean on){}
        void meter(float x,float y);
        void telemetry(float x,float y);
        /** (0.4.33) The monsters' bars: thousandths of the picture (-1: their own place) and percent. */
        default void monster(int x,int y,int size){}
    }
    boolean confirm(Writer writer) {
        int mask=nativeChanged();
        if(mask!=0 && !writer.originals(nativeValues(false),mask))return false;
        if(hiddenGame(false)!=hiddenGame(true) && !writer.gameHidden(hiddenGame(false)))return false;
        for(int part:new int[]{METER,TELEMETRY,MONSTER})
            if(hidden[part]!=savedHidden[part] && (part!=MONSTER || hasMonster))writer.hide(part,hidden[part]);
        if(meterChanged())writer.meter(meterX(),meterY());
        if((changed() & (1<<TELEMETRY))!=0)writer.telemetry(overlayX(TELEMETRY),overlayY(TELEMETRY));
        if((changed() & (1<<MONSTER))!=0)writer.monster(monsterX(),monsterY(),monsterSize);
        return true;
    }
    void defaults() { java.util.Arrays.fill(offsets, 0); java.util.Arrays.fill(sizes,100); monsterSize=100; java.util.Arrays.fill(hidden,false); }
    void place(int part, float x, float y) {
        int k = 4*part;
        if (part == MONSTER) {   // (whole on the picture)
            offsets[2*part] = clamp(x, -edge(part,0), width-base[k+2]);
            offsets[2*part+1] = clamp(y, -base[k+1], 240-edge(part,3));
            return;
        }
        if (part >= METER) {
            int i=part-METER;
            offsets[2*part] = Math.max(originX[i]-base[k],Math.min(originX[i]+rangeX[i]-base[k],x));
            offsets[2*part+1] = Math.max(originY[i]-base[k+1],Math.min(originY[i]+rangeY[i]-base[k+1],y));
            return;
        }
        // (0.2.0-beta 132, Zax: «amplía el rango de movimiento») the whole picture's width, not 400 pixels at most: in a
        // wider picture a part at one edge goes all the way to the other (the engine takes up to 1024)
        offsets[2*part] = clamp(x, Math.max(-MOST_X,(part==4?mapLeft+3:0)-edge(part,0)), Math.min(MOST_X,(part==4?mapRight-3:width)-edge(part,2)));
        offsets[2*part+1] = clamp(y, Math.max(-240,(part==4?mapTop+3:0)-edge(part,1)), Math.min(240,(part==4?mapBottom-3:240)-edge(part,3)));
    }
    private static float clamp(float n, float lo, float hi) {
        return (float)Math.max(Math.ceil(lo),Math.min(Math.floor(hi),Math.round(n)));
    }
}
