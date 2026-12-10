// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.content.res.ColorStateList;
import android.graphics.*;
import android.view.*;
import android.widget.*;

/** The sketch intercepts touches. Native offsets are committed together only on confirmation. */
final class ZaxHudLayoutPanel {
    // (0.2.0-beta, Zax: «que se separe, que se pueda mover con el HUD») the weapon's gauge (phials, extracts…) apart
    // (0.2.0-beta 132, Zax: «el elemento sea independiente junto a esos cuadros negros») the Frenzy's mark, the ninth
    private static final String[] PARTS = {"Reloj", "Vida y resistencia", "Afilado",
        "Compañeros", "Mapa", "Objetivo", "Cinturón de objetos", "Medidor del arma (viales, insecto…)",
        "Marca de Frenesí",
        "Fijar monstruo (panel del juego)", "Señal (panel del juego)",  // (155)
        "Contador de FPS", "Hora, batería y temperatura",
        "Barra del monstruo"};
    private final int parts;   // (the monsters' bars only while they are on: the mod)
    private static final int HANDLE_COLOR = 0xffffffff, GUIDE_COLOR = 0xfff2e8d5;
    private final ZaxMenuTheme theme;
    private final ZaxJuego activity;
    private final ZaxHudDraft draft;
    private static final String TAG = "zax.game.hud.editor";
    private final FrameLayout layer;
    private final SeekBar size;
    private int previewed, touched;
    private boolean accepted;
    private float[] lastPreview;
    private int[] monsterShown;   // (what the engine has now for the bars: x, y, size)
    private final Board board;
    private LinearLayout tools, footer;
    private final RectF selectedBox=new RectF();
    /** (0.4.38) Each bar on the side of the screen away from the part being placed, when it would cover it. */
    private void placeBars(){
        if(tools==null || footer==null || board.getWidth()<=0)return;
        // (0.0.5c) nothing chosen: only the thin bar, in the middle of the top
        if(!chosen){
            FrameLayout.LayoutParams lp=(FrameLayout.LayoutParams)tools.getLayoutParams();
            int g=Gravity.TOP|Gravity.CENTER_HORIZONTAL;
            if(lp!=null && lp.gravity!=g){lp.gravity=g;tools.setLayoutParams(lp);}
            return;
        }
        board.bounds(selected,selectedBox);
        float mid=board.getWidth()*.5f,band=dp(52);
        boolean partRight=selectedBox.centerX()>mid;
        side(tools,Gravity.TOP,selectedBox.top<band?!partRight:true);
        side(footer,Gravity.BOTTOM,selectedBox.bottom>board.getHeight()-band?!partRight:false);
    }
    private void side(View bar,int vertical,boolean right){
        FrameLayout.LayoutParams lp=(FrameLayout.LayoutParams)bar.getLayoutParams();
        int gravity=vertical|(right?Gravity.END:Gravity.START);
        if(lp!=null && lp.gravity!=gravity){lp.gravity=gravity;bar.setLayoutParams(lp);}
    }
    private void faint(boolean on){
        float a=on?.22f:1f;
        if(tools!=null && tools.getAlpha()!=a){tools.setAlpha(a);footer.setAlpha(a);}
    }
    private final Spinner picker;
    private final TextView status;
    private int selected;
    // (0.0.5c, Zax: «cuando no se seleccione ninguno estén escondidos… con todos los hubs») a part chosen: its bars show;
    // none (at the start, or after a tap on the empty scene): only how to choose, Cancelar and Confirmar
    private boolean chosen;
    private TextView hint;
    private View resetButton;

    static native float[] snapshot();
    private static native boolean apply(float[] positions, int changed, boolean save);
    static native float[] viewport();
    private static native boolean visibleMap(float[] rect);
    private static native void restore(int changed);
    /** (0.4.38) The game's parts it has drawn in this place (a bit each, HudPartKey's order). */
    private static native int shownParts();
    /** (0.4.38) The game's parts hidden (hud_hidden, a bit each), and hiding them: live, or kept with `save`. */
    private static native int hiddenParts();
    private static native boolean hideParts(int mask, boolean save);
    private int previewHidden;          // the game's parts hidden as the game shows them now
    private boolean barsKeptHidden, barsShownHidden;   // the monsters' bars: as kept, as shown now
    private Button hideButton;
    private int shown=~0;
    /** (0.2.0-beta, candidate 95) What the engine says of the map (its mapState: 1 a quest, 2 a town, 8 its terrain is
     *  measured on the screen now, 16 drawn in the last frames, 32 at least once), -1 with an engine that does not say. */
    private static native int mapState();
    private static boolean mapStateMissing;
    private static int mapBits(){
        if(mapStateMissing)return -1;
        try{return mapState();}catch(UnsatisfiedLinkError older){mapStateMissing=true;return -1;}
    }
    private static final int MAP=4;
    /** A part of the game it has not drawn here (the target camera's icon when the hunt has none): no empty box for it.
     *  (0.2.0-beta, candidate 95, Zax: «el mapa ahora no se muestra para modificar ni tamaño ni HUD») The map is always
     *  there to choose: on the screen it has its frame; not on the screen (a town, a hunt whose map the game does not
     *  draw at that moment) it has a dashed one where it is kept, and what is changed is kept for when the game draws it. */
    private boolean drawn(int n){return n==MAP || !ZaxHudDraft.onPicture(n) || n>=ZaxHudDraft.COUNT || (shown>>n&1)!=0;}
    /** The game is drawing its map on the screen now and the port has it measured (the editor frames it where it is). */
    private boolean mapLive;
    /** Why the map has no frame of its own now, as the engine tells it (one short line under «Mapa» in its dashed frame). */
    private static String mapWhy(){
        int bits=mapBits();
        if(bits<0)return "No está en pantalla ahora";
        if((bits&4)!=0)return "Hay un menú del juego abierto";
        if((bits&2)!=0)return "En el pueblo el juego no lo dibuja";
        if((bits&1)!=0)return (bits&32)!=0?"El juego no lo dibuja ahora":"El juego no lo ha dibujado aquí";
        return "No está en pantalla ahora";
    }
    static boolean close(ZaxJuego game) {
        FrameLayout root=game.findViewById(android.R.id.content);
        View shown=root==null?null:root.findViewWithTag(TAG);
        if(shown==null)return false;
        root.removeView(shown);
        return true;
    }

    static void show(ZaxJuego game) {
        close(game);
        float[] snapshot = snapshot();
        // (beta 0.1.0, APK 98) without the game's parts from the engine the editor still places and hides the port's own:
        // the FPS counter and the clock and battery line (the draft without the game, as the alpha had before a game)
        if (snapshot != null && snapshot.length == 0) snapshot = null;
        ZaxMotorControls.suspenderEntrada(game);
        new ZaxHudLayoutPanel(game,ZaxPerf.layoutDraft(game,snapshot)).open();
    }

    private ZaxHudLayoutPanel(ZaxJuego game, ZaxHudDraft model) {
        activity=game;
        theme=ZaxMenuTheme.from(game);
        draft=model;
        parts=draft.hasMonster?PARTS.length:ZaxHudDraft.MONSTER;
        selected=draft.hasGame?0:ZaxHudDraft.METER;
        if(draft.hasMonster){
            monsterShown=new int[]{draft.monsterX(),draft.monsterY(),draft.monsterSize};
            monsterKept=monsterShown.clone();
        }
        // (0.4.38) what is hidden as kept: the game's parts, the FPS counter, the clock line, the monsters' bars
        int gameHidden=0;boolean bars=false;
        try{gameHidden=hiddenParts();}catch(UnsatisfiedLinkError older){}
        try{bars=ZaxRender.read("monster_bars_hidden")==1;}catch(UnsatisfiedLinkError older){}
        draft.hiddenFrom(gameHidden,ZaxPerf.hidden(game),ZaxDeviceSettings.telemetryHidden(game),bars);
        previewHidden=gameHidden;barsKeptHidden=barsShownHidden=bars;
        layer=new FrameLayout(game);
        layer.setTag(TAG);
        layer.setClickable(true);
        layer.setFocusableInTouchMode(true);
        board=new Board();
        layer.addView(board,new FrameLayout.LayoutParams(-1,-1));
        LinearLayout tools = row();
        android.view.ContextThemeWrapper controlTheme=new android.view.ContextThemeWrapper(game,
            theme.dark?android.R.style.Theme_Material:android.R.style.Theme_Material_Light);
        picker = new Spinner(controlTheme);
        ArrayAdapter<String> names = new ArrayAdapter<>(controlTheme, android.R.layout.simple_spinner_dropdown_item, draft.hasGame?java.util.Arrays.copyOf(PARTS,parts):new String[]{PARTS[ZaxHudDraft.METER],PARTS[ZaxHudDraft.TELEMETRY]});
        picker.setAdapter(names); picker.setContentDescription("Elemento del juego");
        tools.addView(picker, new LinearLayout.LayoutParams(dp(196),-1));
        hint=new TextView(game);hint.setText(ZaxLang.t("Toca un elemento para ajustarlo"));hint.setTextSize(13);
        hint.setTextColor(theme.foreground);hint.setPadding(dp(8),0,dp(10),0);hint.setGravity(Gravity.CENTER_VERTICAL);
        tools.addView(hint,new LinearLayout.LayoutParams(-2,-1));
        resetButton=button("Restablecer", () -> {draft.defaults(); update();});
        tools.addView(resetButton);
        tools.addView(button("Cancelar", ()->close(activity)));
        tools.addView(button("Confirmar", () -> {
            boolean saved=draft.confirm(new ZaxHudDraft.Writer(){
                public boolean originals(float[] values,int mask){return apply(values,mask,true);}
                public void meter(float x,float y){ZaxPerf.applyPosition(activity,x,y);}
                public void telemetry(float x,float y){ZaxDeviceSettings.savePosition(activity,x,y);}
                public void monster(int x,int y,int size){showMonster(x,y,size);}
                public boolean gameHidden(int mask){
                    try{if(!hideParts(mask,true))return false;}catch(UnsatisfiedLinkError older){return false;}
                    previewHidden=mask;return true;
                }
                public void hide(int part,boolean on){
                    if(part==ZaxHudDraft.METER)ZaxPerf.setHidden(activity,on);
                    else if(part==ZaxHudDraft.TELEMETRY)ZaxDeviceSettings.setTelemetryHidden(activity,on);
                    else if(part==ZaxHudDraft.MONSTER){showBarsHidden(on);barsKeptHidden=on;}
                }
            });
            if(!saved){statusError();return;}
            int reverted=touched & ~draft.nativeChanged();
            if(reverted!=0)restore(reverted);
            accepted=true;close(activity);
        }));
        // (0.4.38) the two bars only as wide as their controls, see-through, on the side away from the part being
        // placed, and faint while it is dragged: across the whole width they hid the parts at the picture's top and
        // bottom (the monsters' bars at the top right, the item bar at the bottom) and the finger could not reach them
        this.tools=tools;
        layer.addView(tools,new FrameLayout.LayoutParams(-2,dp(44),Gravity.TOP|Gravity.END));
        LinearLayout footer = row();
        status = new TextView(game);
        status.setTextColor(theme.foreground); status.setTextSize(13); status.setPadding(dp(8),0,dp(6),0);
        status.setMaxWidth(dp(250));status.setSingleLine(true);status.setEllipsize(android.text.TextUtils.TruncateAt.END);
        footer.addView(status,new LinearLayout.LayoutParams(-2,-2));
        size=new SeekBar(game);
        size.setContentDescription("Tamaño del elemento seleccionado");
        theme.tint(size);
        size.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar bar,int value,boolean user){
                if(user && draft.scalable(selected)){draft.resize(selected,50+value);update();}
            }
            public void onStartTrackingTouch(SeekBar bar){}
            public void onStopTrackingTouch(SeekBar bar){}
        });
        footer.addView(size,new LinearLayout.LayoutParams(dp(150),-2));
        // (0.4.38) hide the chosen part in the game (its place and size kept), or show it again
        hideButton=button("Ocultar",()->{draft.toggleHidden(selected);update();});
        hideButton.setContentDescription("Ocultar o mostrar el elemento elegido en la partida");
        footer.addView(hideButton,new LinearLayout.LayoutParams(-2,-1));
        String[] arrows = {"←","↑","↓","→"};
        String[] directions = {"izquierda","arriba","abajo","derecha"};
        int[] dx = {-1,0,0,1}, dy = {0,-1,1,0};
        for(int i=0;i<4;i++) {
            final int k=i;
            Button b=button(arrows[i], ()->{int at=2*selected;
                draft.place(selected,draft.offsets[at]+dx[k],draft.offsets[at+1]+dy[k]); update();});
            b.setContentDescription("Mover un píxel hacia " + directions[i]);
            footer.addView(b,new LinearLayout.LayoutParams(dp(44),-1));
        }
        this.footer=footer;
        layer.addView(footer,new FrameLayout.LayoutParams(-2,dp(44),Gravity.BOTTOM|Gravity.START));
        picker.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){
            public void onItemSelected(AdapterView<?> a,View v,int pos,long id){
                int n=draft.hasGame?pos:ZaxHudDraft.METER+pos;
                if(n!=selected)chosen=true;  // (the list's first call, and the board's own choice, change nothing)
                selected=n;update();}
            public void onNothingSelected(AdapterView<?> a){}
        });
        layer.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener(){
            public void onViewAttachedToWindow(View v){
                if(draft.hasMonster)monsterEditing(true);
                ZaxMotorControls.syncVisibility(activity,true);
                ZaxPerf.editing(activity,true);ZaxDeviceSettings.editing(activity,true);
            }
            public void onViewDetachedFromWindow(View v){
                if(!accepted && touched!=0)restore(touched);
                if(!accepted){   // (cancelled: hidden as it was kept)
                    int kept=draft.hiddenGame(true);
                    if(previewHidden!=kept)try{hideParts(kept,false);}catch(UnsatisfiedLinkError older){}
                    if(barsShownHidden!=barsKeptHidden)showBarsHidden(barsKeptHidden);
                }
                if(draft.hasMonster){   // (cancelled: the bars go back to where they were kept)
                    if(!accepted)showMonster(monsterKept[0],monsterKept[1],monsterKept[2]);
                    monsterEditing(false);
                }
                ZaxMotorControls.syncVisibility(activity,false);
                ZaxPerf.editing(activity,false);ZaxDeviceSettings.editing(activity,false);
            }
        });
        update();
    }
    private int[] monsterKept=new int[3];
    /** The bars where the editor has them, at once (the engine draws them there while the editor is open). */
    private void showMonster(int x,int y,int size){
        if(monsterShown!=null && monsterShown[0]==x && monsterShown[1]==y && monsterShown[2]==size)return;
        try{
            ZaxRender.write("monster_bars_size",size);
            ZaxRender.write("monster_bars_x",x);ZaxRender.write("monster_bars_y",y);
            monsterShown=new int[]{x,y,size};
        }catch(UnsatisfiedLinkError ignored){}
    }
    /** (0.4.38) The monsters' bars hidden or shown at once (the engine keeps it in mh4u-app.ini). */
    private void showBarsHidden(boolean on){
        if(barsShownHidden==on)return;
        try{if(ZaxRender.write("monster_bars_hidden",on?1:0))barsShownHidden=on;}catch(UnsatisfiedLinkError ignored){}
    }
    private void monsterEditing(boolean on){
        try{ZaxRender.write("monster_bars_editing",on?1:0);}catch(UnsatisfiedLinkError ignored){}
    }
    private void statusError() {status.setText("No se guardó la distribución. Puedes reintentar.");}
    private void update(){
        if(picker!=null){
            picker.setVisibility(chosen?View.VISIBLE:View.GONE);hint.setVisibility(chosen?View.GONE:View.VISIBLE);
            resetButton.setVisibility(chosen?View.VISIBLE:View.GONE);footer.setVisibility(chosen?View.VISIBLE:View.GONE);
            placeBars();
        }
        String position=!ZaxHudDraft.onPicture(selected)
            ? "X "+Math.round(100*draft.overlayX(selected))+" %   Y "+Math.round(100*draft.overlayY(selected))+" %"
            : selected==ZaxHudDraft.MONSTER && draft.monsterX()<0 ? "En su sitio (arriba a la derecha)"
            : "X "+Math.round(draft.offsets[2*selected])+"   Y "+Math.round(draft.offsets[2*selected+1]);
        boolean canScale=draft.scalable(selected);
        size.setVisibility(canScale?View.VISIBLE:View.GONE);
        if(canScale){size.setMax(draft.maxSize(selected)-50);size.setProgress(draft.size(selected)-50);
            position+="   "+draft.size(selected)+" %";}
        if(draft.hasMonster && layer.isAttachedToWindow())showMonster(draft.monsterX(),draft.monsterY(),draft.monsterSize);
        // (0.4.38) hidden parts: the game shows it at once, the button says what a tap does
        if(layer.isAttachedToWindow()){
            int gameHidden=draft.hiddenGame(false);
            if(gameHidden!=previewHidden)try{if(hideParts(gameHidden,false))previewHidden=gameHidden;}catch(UnsatisfiedLinkError older){}
            if(draft.hasMonster)showBarsHidden(draft.hidden[ZaxHudDraft.MONSTER]);
        }
        boolean isHidden=selected>=0 && selected<draft.hidden.length && draft.hidden[selected];
        if(hideButton!=null)hideButton.setText(isHidden?"Mostrar":"Ocultar");
        if(isHidden)position+="   ·   Oculto";
        int changed=draft.nativeChanged();
        if(layer.isAttachedToWindow() && (changed|previewed)!=0){
            float[] values=draft.nativeValues(false);
            if(!java.util.Arrays.equals(lastPreview,values) && apply(values,changed|previewed,false)){
                touched|=changed;lastPreview=values;previewed=changed;
            }
        }
        try{shown=shownParts();}catch(UnsatisfiedLinkError older){shown=~0;}
        if(!drawn(selected))position="no está en pantalla ahora";
        // (candidate 95) the map can be placed and sized while the game is not drawing it: it says so first
        else if(selected==MAP && draft.hasGame && !mapLive)position="no está en pantalla ahora   "+position;
        status.setText(PARTS[selected]+"   "+position+(draft.changed()==0 ? "" : "   ·   Borrador"));
        board.invalidate();
    }
    private void open(){
        FrameLayout host=activity.findViewById(android.R.id.content);
        host.addView(layer,new FrameLayout.LayoutParams(-1,-1));
        layer.requestFocus();
    }
    private int dp(int n){return Math.round(activity.getResources().getDisplayMetrics().density*n);}
    private LinearLayout row(){
        LinearLayout row=new LinearLayout(activity);row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(4),0,dp(4),0);
        // (see-through: the game's parts under it stay in sight)
        android.graphics.drawable.GradientDrawable face=new android.graphics.drawable.GradientDrawable();
        face.setColor((theme.background&0x00ffffff)|0xd0000000);face.setCornerRadius(0);
        row.setBackground(face);return row;
    }
    private Button button(String label,Runnable action){
        Button b=new Button(activity);
        b.setStateListAnimator(null);b.setElevation(0);b.setMinWidth(0);b.setMinimumWidth(0);
        b.setMinHeight(dp(42));b.setMinimumHeight(dp(42));b.setPadding(dp(9),0,dp(9),0);
        boolean primary=label.equals("Confirmar");
        android.graphics.drawable.GradientDrawable face=new android.graphics.drawable.GradientDrawable();
        face.setColor(primary?theme.foreground:theme.panel);
        face.setStroke(dp(1),primary?theme.foreground:theme.line);
        face.setCornerRadius(0);
        b.setBackground(new android.graphics.drawable.RippleDrawable(
                ColorStateList.valueOf(theme.ripple),face,null));
        b.setIncludeFontPadding(false);b.setGravity(Gravity.CENTER);b.setMaxLines(1);
        b.setHorizontallyScrolling(false);b.setTextSize(label.length()==1?21:14);b.setAllCaps(false);b.setText(label);
        b.setTextColor(primary?theme.background:theme.foreground);
        b.setOnClickListener(v -> action.run());return b;
    }
    private final class Board extends View {
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float[] mapEdges=new float[4];
        private final RectF scene=new RectF(), rect=new RectF(), hit=new RectF();
        private float scale, scaleY, downX, downY, initialX, initialY;
        private int pointer=-1;
        Board(){super(activity);setContentDescription("Vista previa de las posiciones del HUD");setClickable(true);}
        private SurfaceView surface;
        private final Matrix surfaceToRoot=new Matrix(), boardToRoot=new Matrix(), surfaceToBoard=new Matrix();
        private final RectF surfaceRect=new RectF(), localScene=new RectF(), previousScene=new RectF();
        private final Matrix previousTransform=new Matrix(), boardToSurface=new Matrix();
        private final float[] delta=new float[2];

        private void syncScene(){
            if(surface==null || !surface.isAttachedToWindow())
                surface=ZaxBoxTouch.surface(getRootView());
            float w=getWidth(),h=getHeight();
            surfaceToBoard.reset();
            if(surface!=null && surface.getWidth()>0 && surface.getHeight()>0){
                surfaceToRoot.reset();boardToRoot.reset();
                ZaxGameSurfaceRelay.toRoot(surface,surfaceToRoot);
                ZaxGameSurfaceRelay.toRoot(this,boardToRoot);
                if(boardToRoot.invert(surfaceToBoard)){
                    surfaceToBoard.preConcat(surfaceToRoot);
                    w=surface.getWidth();h=surface.getHeight();
                }
            }
            surfaceRect.set(0,0,w,h);
            float[] view=viewport();
            draft.visibleViewport(view);
            if(view!=null && view.length==4 && view[2]>0 && view[3]>0){
                localScene.set(w*view[0],h*view[1],w*(view[0]+view[2]),h*(view[1]+view[3]));
            }else localScene.set(surfaceRect);
            scene.set(localScene);
            surfaceToBoard.mapRect(scene);
            if(!scene.equals(previousScene) || !surfaceToBoard.equals(previousTransform)){
                pointer=-1; // A drag started under the previous projection.
                previousScene.set(scene);previousTransform.set(surfaceToBoard);
                if(selected==4 && size.getMax()!=draft.maxSize(4)-50)size.setMax(draft.maxSize(4)-50);
            }
            scale=localScene.width()/draft.width;scaleY=localScene.height()/240f;
            if(!surfaceToBoard.invert(boardToSurface))scale=scaleY=0;
        }
        private void bounds(int n,RectF out){
            if(n==4 && visibleMap(mapEdges)){
                float w=surfaceRect.width(),h=surfaceRect.height();
                out.set(mapEdges[0]*w,mapEdges[1]*h,mapEdges[2]*w,mapEdges[3]*h);
                surfaceToBoard.mapRect(out);return;
            }
            boolean gamePart=ZaxHudDraft.onPicture(n);
            float sx=gamePart?scale:getWidth()/draft.width, sy=gamePart?scaleY:getHeight()/240f;
            float x=(gamePart?localScene.left:0)+draft.offsets[2*n]*sx;
            float y=(gamePart?localScene.top:0)+draft.offsets[2*n+1]*sy;
            out.set(x+draft.edge(n,0)*sx,y+draft.edge(n,1)*sy,
                    x+draft.edge(n,2)*sx,y+draft.edge(n,3)*sy);
            if(gamePart)surfaceToBoard.mapRect(out);
        }
        @Override protected void onDraw(Canvas c){
            syncScene();
            paint.setStyle(Paint.Style.STROKE);paint.setColor(0x776f6256);paint.setStrokeWidth(dp(1));
            c.drawRect(scene,paint);
            paint.setColor(0x304b433b);
            for(int i=1;i<4;i++){
                float x=scene.left+scene.width()*i/4, y=scene.top+scene.height()*i/4;
                c.drawLine(x,scene.top,x,scene.bottom,paint);c.drawLine(scene.left,y,scene.right,y,paint);
            }
            // (candidate 95) what the game draws is asked again at each look (four a second): a part that comes on the
            // screen with the editor open gets its box then, and the map its frame
            try{shown=shownParts();}catch(UnsatisfiedLinkError older){shown=~0;}
            boolean live=draft.hasGame && visibleMap(mapEdges);
            if(live!=mapLive){mapLive=live;if(selected==MAP)post(ZaxHudLayoutPanel.this::update);}
            for(int n=draft.hasGame?0:ZaxHudDraft.METER;n<parts;n++)
                if(n!=selected && drawn(n) && (n!=MAP || mapLive)) drawPart(c,n);   // (the map not on the screen: only while chosen)
            if(drawn(selected))drawPart(c,selected);
            placeBars();
            if(isAttachedToWindow())postInvalidateDelayed(250);
        }
        private void drawPart(Canvas c,int n){
            bounds(n,rect);
            if(draft.hidden[n]){
                // (0.4.38) hidden in the game: a dashed box where it is, to choose it and show it again
                paint.setStyle(Paint.Style.FILL);paint.setColor((ZaxHudLayoutPanel.this.chosen&&n==selected)?0x30ffffff:0x20141311);
                c.drawRect(rect,paint);
                paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth((ZaxHudLayoutPanel.this.chosen&&n==selected)?dp(2):dp(1));
                paint.setColor((ZaxHudLayoutPanel.this.chosen&&n==selected)?HANDLE_COLOR:GUIDE_COLOR);
                paint.setPathEffect(new DashPathEffect(new float[]{dp(5),dp(4)},0));
                c.drawRect(rect,paint);paint.setPathEffect(null);
                paint.setStyle(Paint.Style.FILL);paint.setTextSize(dp(11));paint.setTextAlign(Paint.Align.CENTER);
                c.drawText(ZaxLang.t("Oculto"),rect.centerX(),rect.centerY()+dp(4),paint);
                return;
            }
            if(n==MAP) {
                // The game draws the map itself: no fill over it. (Candidate 95) Its frame is always drawn, whole and
                // inside the screen: before, four short corner marks outside the map, most of them off the screen's edge
                // with the map in a corner, and nothing at all when the game was not drawing it.
                float gap=dp(3),inset=dp(2);
                hit.set(rect);hit.inset(-gap,-gap);
                hit.left=Math.max(inset,hit.left);hit.top=Math.max(inset,hit.top);
                hit.right=Math.min(getWidth()-inset,hit.right);hit.bottom=Math.min(getHeight()-inset,hit.bottom);
                if(hit.right-hit.left<dp(12) || hit.bottom-hit.top<dp(12))return;
                boolean chosen=ZaxHudLayoutPanel.this.chosen&&n==selected;
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(chosen?dp(2):dp(1));paint.setColor(chosen?HANDLE_COLOR:GUIDE_COLOR);
                if(!mapLive){
                    // not on the screen now: a dashed frame where it is kept, and what it is
                    paint.setStyle(Paint.Style.FILL);paint.setColor(0x30ffffff);
                    c.drawRect(hit,paint);
                    paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(dp(2));paint.setColor(HANDLE_COLOR);
                    paint.setPathEffect(new DashPathEffect(new float[]{dp(6),dp(4)},0));
                    c.drawRect(hit,paint);paint.setPathEffect(null);
                    paint.setStyle(Paint.Style.FILL);paint.setColor(GUIDE_COLOR);paint.setTextAlign(Paint.Align.CENTER);
                    paint.setTextSize(dp(11));paint.setShadowLayer(dp(2),0,dp(1),0xc0000000);
                    c.drawText(ZaxLang.t("Mapa"),hit.centerX(),hit.centerY()-dp(3),paint);
                    paint.setTextSize(dp(9));
                    c.drawText(ZaxLang.t(mapWhy()),hit.centerX(),hit.centerY()+dp(10),paint);
                    paint.clearShadowLayer();
                    return;
                }
                c.drawRect(hit,paint);
                if(chosen){
                    // its four corners, solid, to see at a glance what is being moved and sized
                    float span=Math.min(dp(12),Math.min(hit.width(),hit.height())*.3f);
                    paint.setStrokeWidth(dp(4));paint.setStrokeCap(Paint.Cap.ROUND);
                    for(int i=0;i<4;i++){
                        boolean right=(i&1)!=0,bottom=(i&2)!=0;
                        float x=right?hit.right:hit.left,y=bottom?hit.bottom:hit.top;
                        c.drawLine(x,y,x+(right?-span:span),y,paint);
                        c.drawLine(x,y,x,y+(bottom?-span:span),paint);
                    }
                    paint.setStrokeCap(Paint.Cap.BUTT);
                }
                return;
            }

            paint.setStyle(Paint.Style.FILL);paint.setColor((ZaxHudLayoutPanel.this.chosen&&n==selected)?0x30ffffff:0x15141311);
            c.drawRect(rect,paint);
            paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth((ZaxHudLayoutPanel.this.chosen&&n==selected)?dp(2):dp(1));paint.setColor((ZaxHudLayoutPanel.this.chosen&&n==selected)?HANDLE_COLOR:GUIDE_COLOR);
            c.drawRect(rect,paint);
            if(ZaxHudDraft.onPicture(n))return; // the original art remains visible inside its live frame (the bars: drawn by the engine)
            int state=c.save(); c.clipRect(rect);
            float l=rect.left,t=rect.top,w=rect.width(),h=rect.height();
            if(n==ZaxHudDraft.METER){
                ZaxPerf.drawPreview(activity,c,rect);
            }else if(n==ZaxHudDraft.TELEMETRY){
                float r=Math.min(w*.1f,h*.35f),cx=l+w*.15f,cy=t+h*.5f;
                c.drawCircle(cx,cy,r,paint);c.drawLine(cx,cy,cx,cy-r*.6f,paint);
                c.drawLine(cx,cy,cx+r*.45f,cy+r*.2f,paint);
                c.drawRect(l+w*.34f,t+h*.25f,l+w*.64f,t+h*.75f,paint);
                c.drawLine(l+w*.67f,t+h*.40f,l+w*.67f,t+h*.60f,paint);
                c.drawCircle(l+w*.84f,t+h*.67f,r*.52f,paint);
                c.drawLine(l+w*.84f,t+h*.2f,l+w*.84f,t+h*.55f,paint);
            }
            c.restoreToCount(state);
        }
        @Override public boolean onTouchEvent(MotionEvent e){
            syncScene();
            int action=e.getActionMasked();
            if(action==MotionEvent.ACTION_DOWN){
                float x=e.getX(),y=e.getY(),area=Float.MAX_VALUE;int chosen=-1;
                for(int n=draft.hasGame?0:ZaxHudDraft.METER;n<parts;n++){
                    if(!drawn(n) || (n==MAP && !mapLive && n!=selected))continue;   // (the map off the screen: only while chosen)
                    bounds(n,rect); hit.set(rect);hit.inset(-dp(5),-dp(5));
                    if(hit.contains(x,y) && rect.width()*rect.height()<area){chosen=n;area=rect.width()*rect.height();}
                }
                // (0.0.5c) a tap on the empty scene lets go of the chosen part: its bars hide
                if(chosen<0){ZaxHudLayoutPanel.this.chosen=false;pointer=-1;update();return true;}
                ZaxHudLayoutPanel.this.chosen=true;
                selected=chosen;picker.setSelection(draft.hasGame?chosen:chosen-ZaxHudDraft.METER);pointer=e.getPointerId(0);downX=x;downY=y;
                initialX=draft.offsets[chosen*2];initialY=draft.offsets[chosen*2+1];update();return true;
            }
            int index=e.findPointerIndex(pointer);
            boolean lift=(action==MotionEvent.ACTION_UP || action==MotionEvent.ACTION_POINTER_UP)
                    && e.getPointerId(e.getActionIndex())==pointer;
            if((action==MotionEvent.ACTION_MOVE || lift) && index>=0 && scale>0 && scaleY>0
                    && (action==MotionEvent.ACTION_MOVE || e.getX(index)!=downX || e.getY(index)!=downY)){
                boolean picture=ZaxHudDraft.onPicture(selected);
                float sx=picture?scale:getWidth()/draft.width;
                float sy=picture?scaleY:getHeight()/240f;
                delta[0]=e.getX(index)-downX;delta[1]=e.getY(index)-downY;
                if(picture)boardToSurface.mapVectors(delta);
                draft.place(selected,initialX+delta[0]/sx,initialY+delta[1]/sy);
                if(action==MotionEvent.ACTION_MOVE)faint(true);
                update();
            }
            if(action==MotionEvent.ACTION_CANCEL || lift){pointer=-1;faint(false);}
            return true;
        }
    }
}
