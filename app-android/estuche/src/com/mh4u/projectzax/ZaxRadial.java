// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.animation.ValueAnimator;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Build;
import android.util.TypedValue;
import android.view.*;
import android.widget.*;
import java.util.ArrayDeque;
import java.util.Iterator;
import java.util.List;
import org.json.JSONObject;
import org.json.JSONException;

/** Edge-docked equipment menu, with two tab strips, setting rows and in-place editors. */
public final class ZaxRadial extends FrameLayout {
    private boolean dispatchingTouch;
    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        ZaxPanelContact.onDown(this,event);
        dispatchingTouch=true;
        try { return super.dispatchTouchEvent(event); }
        finally { dispatchingTouch=false; }
    }

    public static native int nativeRead(String key);
    public static native boolean nativeWrite(String key,int value);
    private static final int MATCH=-1, WRAP=-2, IVORY=0xffffffff, SAGE=0xffdcdcdc, DIM=0xffbdbdbd, FAINT=0xff9e9e9e;  // (135, Zax: «blanco y negro, nada de verde o café»: greys, no cream or sage)
    private static final ZaxGraphicsPreset.Settings GRAPHICS = new ZaxGraphicsPreset.Settings() {
        private boolean scale(String key){
            return key.equals("base")||key.equals("percent")||key.equals("min")||key.equals("max")||key.startsWith("dynamic")||key.startsWith("shadow_");
        }
        public int read(String key){return scale(key)?ZaxRender.read(key):nativeRead(key);}
        public boolean write(String key,int value){return scale(key)?ZaxRender.write(key,value):nativeWrite(key,value);}
    };
    private static final String[] EDGES={"Inferior","Izquierdo","Superior","Derecho"};
    private static final String QUALITY="zax-calidad";
    private static boolean autoApplied;
    /**
     * (171, Zax, with a new phone that only offered 3x and up: «que se muestre toda la escala, no solo x3») The lowest
     * scale a level writes on this phone, in quarters: the engine's floor (0.5x), or 3x on a phone with the Adreno fix
     * (an old Adreno driver draws coloured streaks over the 3D below it: zax_gpu.h), so a level never starts anyone on a
     * broken picture. The resolution's own page offers the whole scale on every phone, and says so there.
     */
    static int adrenoFloor(){int f=ZaxRender.read("adreno_floor");return f>0?f:0;}
    // (0.0.6, Zax: «no quiero el bug de 3x en gamas… con todas las GPU») the levels on the whole scale on every phone: an
    // older Adreno's ×3 floor no longer lifts every level, «Mínimo» too, to ×3 and more (the engine left it in 171)
    static int levelMin(){return ZaxRender.read("min");}
    /** The level chosen for this phone. */
    static int recommendedQuality(android.content.Context c){
        // (0.4.40) the level learned in this phone's hunts first (learnAutoQuality), else the one its hardware suggests.
        // (0.4.41) A level 0.4.40 learned is forgotten once: that version could raise it (and raised it by the phone's
        // performance class), which put phones on levels they could not hold; since then it is only ever lowered.
        int learned=qualityPrefs(c).getInt("auto_level",-1);
        if(learned>=0 && learned<ZaxGraphicsPreset.count())return learned;
        return hardwareQuality(c);
    }
    static int hardwareQuality(android.content.Context c){
        android.app.ActivityManager.MemoryInfo info=new android.app.ActivityManager.MemoryInfo();
        android.app.ActivityManager am=(android.app.ActivityManager)c.getSystemService(android.content.Context.ACTIVITY_SERVICE);
        if(am!=null)am.getMemoryInfo(info);
        int gpu=ZaxRender.read("gpu_nivel");  // (0.0.6: the GPU's own ceiling, every brand; -1 or less from an older engine)
        return ZaxGraphicsPreset.recommend(info.totalMem,Runtime.getRuntime().availableProcessors(),ZaxRender.read("max"),gpu>=0&&gpu<=7?gpu:-1);
    }
    static boolean learnedQuality(android.content.Context c){
        return qualityPrefs(c).getInt("auto_level",-1)>=0;
    }
    private static android.content.SharedPreferences qualityPrefs(android.content.Context c){
        android.content.SharedPreferences prefs=c.getSharedPreferences(QUALITY,0);
        // (0.0.5b) the eight levels: a level learned among the six of before is another one now, forgotten once
        if(prefs.getInt("auto_level_v",0)<3)prefs.edit().remove("auto_level").putInt("auto_level_v",3).apply();
        return prefs;
    }
    private static final ZaxGraphicsPreset.Learn learn=new ZaxGraphicsPreset.Learn();
    private static long learnAt;
    private static boolean steppedThisSession;
    /**
     * (0.4.40, 0.0.5b) Called by the game screen as it polls; `hunting`: a hunt is played (not a menu). With «Automático»
     * on, the real frames of the hunts are measured (ZaxGraphicsPreset.Learn): a level the phone does not hold goes one
     * step down, once a session at most, with a notice at the top that can undo it. «Deshacer» puts the level back and
     * stops the measuring on this phone («Volver a medir este teléfono» starts it again).
     */
    static void learnAutoQuality(android.content.Context c,boolean hunting){
        if(!autoApplied || !autoQuality(c) || steppedThisSession){learn.reset();return;}
        if(qualityPrefs(c).getBoolean("auto_hold",false)){learn.reset();return;}
        long now=android.os.SystemClock.uptimeMillis();
        if(!hunting || now-learnAt<ZaxGraphicsPreset.Learn.SAMPLE_MS)return;
        learnAt=now;
        int verdict=learn.feed(ZaxPerf.fpsNow(),GRAPHICS.read("fps_limit"));
        if(verdict>=0)return;  // (it never goes up by itself)
        int min=levelMin(),max=ZaxRender.read("max");
        if(min<2 || max<min)return;
        ZaxGraphicsPreset.Snapshot before=ZaxGraphicsPreset.read(GRAPHICS);
        if(autoOverridden(c,before)){learn.reset();return;}  // (226: the player's own settings)
        int now_level=recommendedQuality(c),next=now_level-1;
        if(next<0)return;
        ZaxGraphicsPreset.Snapshot goal=ZaxGraphicsPreset.keepEffects(ZaxGraphicsPreset.target(next,min,max),before);
        if(goal.same(before) || !ZaxGraphicsPreset.set(GRAPHICS,goal))return;
        steppedThisSession=true;
        rememberAuto(c);
        c.getSharedPreferences(QUALITY,0).edit().putInt("auto_level",next).apply();
        int rate=GRAPHICS.read("fps_limit");
        android.util.Log.i("MH4U-Zax","Calidad automática: "+ZaxGraphicsPreset.name(now_level)+" → "+ZaxGraphicsPreset.name(next)+
              " (3 minutos de caza bajo el límite de "+rate+" FPS)");
        if(c instanceof android.app.Activity)qualityNotice((android.app.Activity)c,next,rate>=ZaxGraphicsPreset.FREE?ZaxGraphicsPreset.RATE:rate,()->{
            ZaxGraphicsPreset.set(GRAPHICS,before);
            c.getSharedPreferences(QUALITY,0).edit().putInt("auto_level",now_level).putBoolean("auto_hold",true).apply();
            rememberAuto(c);
            android.util.Log.i("MH4U-Zax","Calidad automática: deshecho, vuelve a "+ZaxGraphicsPreset.name(now_level)+" y deja de medir");
        });
    }
    /**
     * (0.0.5b, the proposal Zax approved) The automatic level's change, once, as one line at the top like the viewer's:
     * a white card with the level and the reason, and «Deshacer». It goes by itself after ten seconds.
     */
    private static void qualityNotice(android.app.Activity a,int level,int rate,Runnable undo){
        android.widget.FrameLayout host=a.findViewById(android.R.id.content);
        if(host==null)return;
        float d=a.getResources().getDisplayMetrics().density;
        LinearLayout card=new LinearLayout(a);
        card.setOrientation(LinearLayout.HORIZONTAL);card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding((int)(16*d),(int)(10*d),(int)(10*d),(int)(10*d));
        android.graphics.drawable.GradientDrawable bg=new android.graphics.drawable.GradientDrawable();
        bg.setColor(0xfff2f2f2);bg.setCornerRadius(0);card.setBackground(bg);card.setElevation(8*d);
        LinearLayout words=new LinearLayout(a);words.setOrientation(LinearLayout.VERTICAL);
        TextView title=new TextView(a);
        title.setText(ZaxLang.t("Calidad: ")+ZaxGraphicsPreset.scaleLabel(level,levelMin(),ZaxRender.read("max"))+ZaxLang.t(" para sostener ")+rate+" FPS");
        title.setTextColor(0xff111111);title.setTextSize(15);title.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        TextView why=new TextView(a);why.setText(ZaxLang.t("Medido en 3 minutos de caza"));why.setTextColor(0xff555555);why.setTextSize(12);
        words.addView(title);words.addView(why);
        card.addView(words,new LinearLayout.LayoutParams(0,WRAP,1));
        Button back=new Button(a);back.setText(ZaxLang.t("Deshacer"));back.setAllCaps(false);back.setTextColor(0xffffffff);
        android.graphics.drawable.GradientDrawable pill=new android.graphics.drawable.GradientDrawable();
        pill.setColor(0xff000000);pill.setCornerRadius(0);back.setBackground(pill);
        back.setPadding((int)(14*d),0,(int)(14*d),0);back.setMinHeight(0);back.setMinimumHeight(0);
        card.addView(back,new LinearLayout.LayoutParams(WRAP,(int)(36*d)));
        android.widget.FrameLayout.LayoutParams at=new android.widget.FrameLayout.LayoutParams((int)(420*d),WRAP,Gravity.TOP|Gravity.CENTER_HORIZONTAL);
        at.topMargin=(int)(12*d);
        host.addView(card,at);
        Runnable close=()->{if(card.getParent()!=null)host.removeView(card);};
        back.setOnClickListener(v->{undo.run();close.run();});
        card.postDelayed(close,10000);
    }
    /**
     * (0.2.0-beta 135, Zax: «que los ajustes se reflejen según el usuario lo haga») The automatic level only when the player
     * chose it: it came on by itself and picked the level by the phone. Once, an automatic level nobody chose goes off
     * (the settings stay as they are); «Automático» turns it on again.
     */
    static boolean autoQuality(android.content.Context c){
        android.content.SharedPreferences prefs=c.getSharedPreferences(QUALITY,0);
        if(prefs.getInt("auto_rule",0)<135)prefs.edit().putBoolean("auto",false).putInt("auto_rule",135).apply();
        return prefs.getBoolean("auto",false);
    }
    /**
     * (171, Zax, after a new install on another phone: «sale con ajustes custom en otros dispositivos») A new install
     * starts on a level, the one its phone suggests (hardwareQuality), written whole once at the first start of the
     * game: until now it started on the engine's bare defaults, which are no level («Custom»). The factory base asks
     * for it (assets/base-zax.json: zax-calidad, first_level); anyone's own settings are never touched.
     */
    private static boolean firstLevelChecked;
    private static int firstLevelTries;
    private static void applyFirstLevel(android.content.Context c){
        if(firstLevelChecked)return;
        android.content.SharedPreferences prefs=c.getSharedPreferences(QUALITY,0);
        if(!prefs.getBoolean("first_level",false)){firstLevelChecked=true;return;}
        int min=levelMin(),max=ZaxRender.read("max");
        if(min<2 || max<min)return;      // the engine is still starting
        int level=hardwareQuality(c);
        boolean put=ZaxGraphicsPreset.set(GRAPHICS,ZaxGraphicsPreset.keepEffects(ZaxGraphicsPreset.target(level,min,max),ZaxGraphicsPreset.read(GRAPHICS)));  // (229: never the effects)
        if(put || ++firstLevelTries>=5){  // (a setting that will not take: left as it is, not asked for ever)
            firstLevelChecked=true;
            prefs.edit().putBoolean("first_level",false).apply();
            android.util.Log.i("MH4U-Zax","Nivel gráfico de inicio: "+ZaxGraphicsPreset.name(level)+(put?"":" (no se pudo poner entero)"));
            if(put && c instanceof android.app.Activity)avisoNivel((android.app.Activity)c,level,min,max);
        }
    }
    /**
     * (0.0.4, Zax: «una actualización para gamas en general… ni fps libres provocando inestabilidad») Once: a limit of
     * «Sin límite» goes to 60 FPS. From 0.0.1 to 0.0.3 a new install's first level wrote «Sin límite» by itself, and on
     * many phones that ran the game past what they hold (heat, uneven frames). The player can choose it again; it is not
     * touched after this.
     */
    private static boolean fpsChecked;
    private static void freeFpsOnce(android.content.Context c){
        if(fpsChecked)return;
        android.content.SharedPreferences prefs=c.getSharedPreferences(QUALITY,0);
        if(prefs.getBoolean("fps_sin_limite_004",false)){fpsChecked=true;return;}
        int now=GRAPHICS.read("fps_limit");
        if(now<0)return;  // the engine is still starting
        fpsChecked=true;
        if(now>=UNLIMITED_FPS && GRAPHICS.write("fps_limit",ZaxGraphicsPreset.RATE))
            android.util.Log.i("MH4U-Zax","Límite de FPS: «Sin límite» pasa a 60 FPS (una sola vez, 0.0.4)");
        prefs.edit().putBoolean("fps_sin_limite_004",true).apply();
    }
    /** (0.0.5c) The notice after a level is put: which one, what it draws at and its FPS. */
    static void avisoNivel(android.app.Activity a,int level,int min,int max){
        int q=ZaxGraphicsPreset.levelQuarters(level,min,max);
        ZaxAvisoCalidad.mostrar(a,L("Se puso el nivel ","Level set: ")+ZaxLang.t(ZaxGraphicsPreset.name(level))+": ×"+ZaxGraphicsPreset.times(q)+" · "+ZaxGraphicsPreset.rate(level)+" FPS");
    }
    /** Called by the game screen: in automatic mode the level for this phone is applied once per session. */
    static void applyAutoQuality(android.content.Context c){
        freeFpsOnce(c);
        applyFirstLevel(c);
        if(autoApplied || !autoQuality(c))return;
        int min=levelMin(),max=ZaxRender.read("max");
        if(min<2 || max<min)return;      // the engine is still starting
        autoApplied=true;
        ZaxGraphicsPreset.Snapshot now=ZaxGraphicsPreset.read(GRAPHICS);
        if(autoOverridden(c,now))return;
        ZaxGraphicsPreset.Snapshot goal=ZaxGraphicsPreset.keepEffects(ZaxGraphicsPreset.target(recommendedQuality(c),min,max),now);
        if(!goal.same(now))ZaxGraphicsPreset.set(GRAPHICS,goal);
        rememberAuto(c);
    }
    /**
     * (0.0.1 · 226, Zax: «se pone 30 regresa a sin límite, lo mismo en calidad o resoluciones») With «Automático» on, a
     * limit, a resolution or any other graphics setting the player then changed by hand went back at the next session:
     * the automatic level was written again over it. Now the automatic level remembers what it left; when the settings
     * are no longer that, the player changed them, and «Automático» goes off (their settings stay, as they set them).
     */
    private static final String AUTO_MARK="auto_snapshot_055b";  // (0.0.5b: the mark's form changed with the levels)
    static void rememberAuto(android.content.Context c){
        ZaxGraphicsPreset.Snapshot s=ZaxGraphicsPreset.read(GRAPHICS);
        if(s.available())c.getSharedPreferences(QUALITY,0).edit().putString(AUTO_MARK,ZaxGraphicsPreset.levelPart(s)).apply();
    }
    static boolean autoOverridden(android.content.Context c,ZaxGraphicsPreset.Snapshot now){
        if(!now.available())return false;
        android.content.SharedPreferences prefs=c.getSharedPreferences(QUALITY,0);
        String left=prefs.getString(AUTO_MARK,null);
        boolean changed;
        // (0.0.5b) no mark of this form yet (an automatic level set before the eight levels): not the player's change; the
        // automatic level is written again and leaves its mark
        if(left==null)return false;
        changed=!left.equals(ZaxGraphicsPreset.levelPart(now));
        if(!changed)return false;
        prefs.edit().putBoolean("auto",false).remove(AUTO_MARK).apply();
        android.util.Log.i("MH4U-Zax","Calidad automática apagada: el jugador cambió los ajustes gráficos (se quedan como los puso)");
        return true;
    }
    private final ZaxJuego game;
    private final ZaxMenuTheme menuTheme;
    private ZaxMenuTree tree;
    // (0.2.0-beta 135, Zax: «la propuesta 4… Rápidos con hasta 8 favoritos») the pinned settings, in «radial»
    static final String PREF_QUICK="quick", PREF_PINNED="pinned";
    // (0.0.5, Zax: «en accesos rápidos que primero esté el menú radial») the wheel first
    private static final String PINNED_START="wheel,fps_limit,render_scale,voice_chat";
    static boolean quickOn(android.content.Context c){return c.getSharedPreferences("radial",0).getBoolean(PREF_QUICK,true);}
    static List<String> pinned(android.content.Context c){
        String saved=c.getSharedPreferences("radial",0).getString(PREF_PINNED,PINNED_START);
        List<String> out=new java.util.ArrayList<>();
        for(String k:saved.split(","))if(!k.trim().isEmpty()&&!out.contains(k.trim()))out.add(k.trim());
        return out;
    }
    private void savePinned(List<String> keys){
        game.getSharedPreferences("radial",0).edit().putString(PREF_PINNED,android.text.TextUtils.join(",",keys)).apply();
    }
    /** Holding a setting pins it in «Rápidos» or takes it out. */
    private void togglePin(ZaxMenuTree.Entry e){
        if(!tree.hasQuick()){
            android.widget.Toast.makeText(game,ZaxLang.t("Enciende «Mostrar Rápidos» en Sistema › Apariencia y respuesta para fijar ajustes."),android.widget.Toast.LENGTH_SHORT).show();return;
        }
        if(!tree.pinnable(e.key))return;
        List<String> keys=pinned(game);
        boolean had=keys.remove(e.key);
        if(!had){
            if(keys.size()>=ZaxMenuTree.QUICK_MAX){
                android.widget.Toast.makeText(game,ZaxLang.t("Rápidos ya tiene 8 ajustes: mantén pulsado uno para quitarlo."),android.widget.Toast.LENGTH_SHORT).show();return;
            }
            keys.add(e.key);
        }
        savePinned(keys);tree.setPinned(keys);
        performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
        android.widget.Toast.makeText(game,ZaxLang.t(had?"Quitado de Rápidos":"Fijado en Rápidos"),android.widget.Toast.LENGTH_SHORT).show();
        position(getWidth(),getHeight());refresh();
    }
    /** «Mostrar Rápidos» changed: the tree again, on the same setting. */
    private void rebuildTree(){
        String key=tree.focus(2).key;
        tree=new ZaxMenuTree(quickOn(game)?pinned(game):null);
        if(!tree.followOutside(key))tree.reset();
        lastRows=-1;position(getWidth(),getHeight());refresh();
    }
    private static android.graphics.drawable.Drawable pinStar(int color,int size){
        android.graphics.Path p=new android.graphics.Path();
        for(int i=0;i<10;i++){double a=-Math.PI/2+i*Math.PI/5,r=i%2==0?1:.42;
            float x=(float)(r*Math.cos(a)),y=(float)(r*Math.sin(a)+.08);if(i==0)p.moveTo(x,y);else p.lineTo(x,y);}
        p.close();
        android.graphics.Matrix m=new android.graphics.Matrix();m.setScale(size/2.2f,size/2.2f);m.postTranslate(size/2f,size/2f);p.transform(m);
        android.graphics.drawable.ShapeDrawable d=new android.graphics.drawable.ShapeDrawable(new android.graphics.drawable.shapes.PathShape(p,size,size));
        d.getPaint().setColor(color);d.getPaint().setAntiAlias(true);d.setIntrinsicWidth(size);d.setIntrinsicHeight(size);d.setBounds(0,0,size,size);
        return d;
    }
    private final FrameLayout block,editor;
    private final LinearLayout main,columns;
    private LinearLayout editContents;
    private final Wheel[] wheels=new Wheel[3];
    private final TextView undo,handle,description,descriptionTitle,pendingInfo,pendingNote;
    private final LinearLayout descriptionPane,helpView;
    private final FrameLayout paneBody;
    private final ZaxBotonVivo reportButton,helpButton;
    private final Button applyButton,discardButton;
    private boolean narrow;
    private final ArrayDeque<Runnable> history=new ArrayDeque<>();
    private int edge,lastW,lastH,lastEdge=-1,lastRows=-1;
    private boolean editing,lastEditing;
    private final ScrollView scroll;
    private ConnectivityManager manager;
    private ConnectivityManager.NetworkCallback callback;
    private TextView networkValue;
    private Button editorUndo;

    ZaxRadial(ZaxJuego game){
        super(game);this.game=game;menuTheme=ZaxMenuTheme.from(game);
        setClipChildren(true);setFocusableInTouchMode(true);setClickable(true);
        tree=new ZaxMenuTree(quickOn(game)?pinned(game):null);
        ZaxMenuPlaces.load(game);  // (0.4.51: the player's own places for the game's menus, given to the engine)
        android.content.SharedPreferences dock = game.getSharedPreferences("radial", 0);
        int schema = dock.getInt("dockSchema", 0);
        int saved = dock.getInt("edge", ZaxWheelBounds.LEFT);
        edge = ZaxWheelBounds.restoredEdge(schema, saved);
        if (schema < ZaxWheelBounds.DOCK_SCHEMA || saved != edge) {
            dock.edit().putInt("dockSchema", ZaxWheelBounds.DOCK_SCHEMA).putInt("edge", edge).apply();
        }
        block=new FrameLayout(game);
        block.setBackgroundColor(Color.TRANSPARENT);
        main=new LinearLayout(game);main.setOrientation(LinearLayout.VERTICAL);
        main.setPadding(dp(4),dp(2),dp(4),dp(2));
        block.addView(main,new FrameLayout.LayoutParams(MATCH,MATCH));
        // (0.0.5c, Zax: «que nuestro menú se extienda hasta abajo, que muestre todo, y que no tenga borde ovalado, todo filo»;
        // he chose the proposal C2) the whole height of the screen: the categories in one column, every setting of the
        // chosen category in the next (each subgroup a heading over its settings, the value at the row's end), and the
        // description, whole, in a column of its own; straight edges everywhere
        block.setBackground(new ZaxPageFade(0x8c000000));
        columns=new LinearLayout(game);
        main.addView(columns,new LinearLayout.LayoutParams(MATCH,0,1));
        for(int i=0;i<3;i++){
            wheels[i]=new Wheel(i);
            LinearLayout.LayoutParams cell=new LinearLayout.LayoutParams(0,MATCH,i==0?.27f:i==2?.39f:0f);
            if(i>0)cell.leftMargin=dp(8);
            if(i==1)wheels[i].setVisibility(GONE);
            columns.addView(wheels[i],cell);
        }
        descriptionTitle=text("",20,IVORY);descriptionTitle.setTypeface(Typeface.create("sans-serif-condensed",Typeface.BOLD));
        descriptionTitle.setPadding(0,0,0,dp(8));
        description=text("",15,IVORY);description.setGravity(Gravity.START|Gravity.TOP);description.setLineSpacing(dp(3),1f);
        descriptionPane=new LinearLayout(game);descriptionPane.setOrientation(LinearLayout.VERTICAL);
        descriptionPane.setBackground(new ZaxMenuSurface.Pane());
        descriptionPane.setPadding(dp(14),dp(6),dp(12),dp(10));
        TextView paneTitle=text("Descripción",11,SAGE);
        paneTitle.setCompoundDrawablesRelative(ZaxMenuArt.of(game,"setting","setting",SAGE,dp(14)),null,null,null);paneTitle.setCompoundDrawablePadding(dp(4));
        descriptionPane.addView(paneTitle,new LinearLayout.LayoutParams(MATCH,dp(29)));
        ScrollView paneScroll=new ScrollView(game);paneScroll.setVerticalScrollBarEnabled(false);
        LinearLayout paneText=new LinearLayout(game);paneText.setOrientation(LinearLayout.VERTICAL);
        paneText.addView(descriptionTitle,new LinearLayout.LayoutParams(MATCH,WRAP));
        paneText.addView(description,new LinearLayout.LayoutParams(MATCH,WRAP));
        paneScroll.addView(paneText,new ScrollView.LayoutParams(MATCH,WRAP));
        pendingInfo=text("",14,IVORY);pendingInfo.setPadding(0,dp(10),0,0);pendingInfo.setVisibility(GONE);
        paneText.addView(pendingInfo,new LinearLayout.LayoutParams(MATCH,WRAP));
        // (0.0.5c, Zax: «en la descripción, en su esquina de abajo, un botón de ayuda… encima de ayuda, reporte») the
        // description, or Zax's help in its place; the two buttons at the pane's bottom corner
        paneBody=new FrameLayout(game);
        paneBody.addView(paneScroll,new FrameLayout.LayoutParams(MATCH,MATCH));
        helpView=new LinearLayout(game);helpView.setOrientation(LinearLayout.VERTICAL);helpView.setVisibility(GONE);
        paneBody.addView(helpView,new FrameLayout.LayoutParams(MATCH,MATCH));
        descriptionPane.addView(paneBody,new LinearLayout.LayoutParams(MATCH,0,1));
        // (0.0.5c, Zax: «el botón de ayuda que sea grande, con partículas, al igual que el reporte… notables, con efectos»)
        LinearLayout corner=new LinearLayout(game);corner.setOrientation(LinearLayout.VERTICAL);
        reportButton=new ZaxBotonVivo(game,L("Reporte","Report"),null,true,()->ZaxReporte.abrir(game));  // (Zax: «blanco con ese efecto… quita esos iconos»)
        reportButton.setTag("zax:report");
        helpButton=new ZaxBotonVivo(game,L("Asistente de ajustes","Settings assistant"),null,true,this::toggleHelp);
        helpButton.setTag("zax:help");
        LinearLayout.LayoutParams cb=new LinearLayout.LayoutParams(MATCH,dp(56));cb.topMargin=dp(4);
        // (0.0.7 prueba 427, Zax: «en el menú encima de reporte y asistente de ajustes salir, reiniciar») one small row
        LinearLayout ways=new LinearLayout(game);
        ZaxBotonVivo leaveButton=new ZaxBotonVivo(game,L("Salir","Leave"),ZaxMenuArt.of(game,null,"exit",IVORY,dp(16)),false,()->ZaxPregunta.preguntarSalir(game));
        ZaxBotonVivo restartButton=new ZaxBotonVivo(game,L("Reiniciar","Restart"),ZaxMenuArt.of(game,null,"restart",IVORY,dp(16)),false,()->ZaxPregunta.preguntarReiniciar(game));
        leaveButton.tamano(14);restartButton.tamano(14);
        leaveButton.setTag("zax:exit");restartButton.setTag("zax:restart");
        ways.addView(leaveButton,new LinearLayout.LayoutParams(0,MATCH,1));
        LinearLayout.LayoutParams wr=new LinearLayout.LayoutParams(0,MATCH,1);wr.leftMargin=dp(4);
        ways.addView(restartButton,wr);
        corner.addView(ways,new LinearLayout.LayoutParams(MATCH,dp(44)));
        corner.addView(reportButton,cb);corner.addView(helpButton,new LinearLayout.LayoutParams(MATCH,dp(60)));
        descriptionPane.addView(corner,new LinearLayout.LayoutParams(MATCH,WRAP));
        LinearLayout.LayoutParams paneCell=new LinearLayout.LayoutParams(0,MATCH,.34f);paneCell.leftMargin=dp(8);
        columns.addView(descriptionPane,paneCell);
        LinearLayout bar=new LinearLayout(game);bar.setGravity(Gravity.CENTER_VERTICAL);
        handle=action("MENÚ","more",this::leave);
        handle.setContentDescription("Menú. Tocar para volver o arrastrar hasta otro borde");
        handle.setOnTouchListener(new OnTouchListener(){
            float x,y;boolean moving;
            public boolean onTouch(View v,MotionEvent e){
                if(e.getActionMasked()==MotionEvent.ACTION_DOWN){x=e.getRawX();y=e.getRawY();moving=false;return true;}
                if(e.getActionMasked()==MotionEvent.ACTION_MOVE||e.getActionMasked()==MotionEvent.ACTION_UP){
                    if(Math.hypot(e.getRawX()-x,e.getRawY()-y)>ViewConfiguration.get(game).getScaledTouchSlop())moving=true;
                    if(e.getActionMasked()==MotionEvent.ACTION_UP){if(moving)dockAt(e.getRawX(),e.getRawY());else v.performClick();}
                }
                return true;
            }
        });
        bar.addView(handle,new LinearLayout.LayoutParams(WRAP,MATCH));bar.addView(new View(game),new LinearLayout.LayoutParams(0,1,1));
        // (0.0.5c, Zax: «un botón de aplicar… un aviso al salir sin aplicar») what was changed and not applied yet, and
        // the two answers to it
        pendingNote=text("",13,IVORY);pendingNote.setPadding(dp(8),0,dp(10),0);
        bar.addView(pendingNote,new LinearLayout.LayoutParams(WRAP,MATCH));
        discardButton=plateButton(L("Descartar","Discard"),false,()->discardPending(null));
        LinearLayout.LayoutParams db=new LinearLayout.LayoutParams(WRAP,dp(30));db.rightMargin=dp(6);
        bar.addView(discardButton,db);
        applyButton=plateButton(L("Aplicar","Apply"),true,()->applyPending(null));applyButton.setTag("zax:apply");
        LinearLayout.LayoutParams ab=new LinearLayout.LayoutParams(WRAP,dp(30));ab.rightMargin=dp(8);
        bar.addView(applyButton,ab);
        undo=action("Deshacer","undo",()->{if(!history.isEmpty()){history.pop().run();if(sinceApply>0)sinceApply--;}syncUndo();updateApply();if(editing)renderEditor();else{post(this::refresh);postDelayed(this::refresh,220);}});
        bar.addView(undo,new LinearLayout.LayoutParams(WRAP,MATCH));
        bar.addView(action("Volver","close",this::leave),new LinearLayout.LayoutParams(WRAP,MATCH));
        main.addView(bar,new LinearLayout.LayoutParams(MATCH,dp(36)));addView(block,new FrameLayout.LayoutParams(1,1));

        editor=new FrameLayout(game);editor.setClickable(true);
        editor.setBackground(new ZaxPageFade());  // (137, Zax: «que no tengan todo lleno de negro»: the rows carry their own veil)
        scroll=new ScrollView(game);scroll.setFillViewport(true);
        scroll.setHorizontalScrollBarEnabled(false);scroll.setVerticalScrollBarEnabled(false);
        editContents=new LinearLayout(game);editContents.setOrientation(LinearLayout.VERTICAL);
        editContents.setPadding(dp(12),dp(10),dp(12),dp(10));
        scroll.addView(editContents,new ScrollView.LayoutParams(MATCH,WRAP));
        editor.addView(scroll,new FrameLayout.LayoutParams(MATCH,MATCH));
        editor.setVisibility(GONE);addView(editor,new FrameLayout.LayoutParams(1,1));
        syncUndo();refresh();updateApply();
    }
    private int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private TextView text(String s,int size,int color){
        TextView t=new TextView(game);t.setText(s);t.setTextColor(color);t.setTextSize(size);
        t.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);t.setIncludeFontPadding(false);
        t.setHorizontallyScrolling(false);
        t.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_SIMPLE);
        t.setLineSpacing(dp(2),1f);return t;
    }
    private Button action(String title,String icon,Runnable run){
        Button b=new Button(game);flatButton(b);b.setAllCaps(false);b.setMinWidth(0);b.setMinimumWidth(0);
        b.setMinHeight(0);b.setMinimumHeight(0);b.setTextSize(13);b.setTextColor(IVORY);b.setText(title);b.setPadding(dp(6),0,dp(6),0);
        b.setCompoundDrawablesRelative(ZaxMenuArt.of(game,ZaxMenuArtNames.own(icon)?icon:null,icon,SAGE,dp(15)),null,null,null);b.setCompoundDrawablePadding(dp(4));
        b.setOnClickListener(v->{ZaxDeviceSettings.feedback(v);run.run();});return b;
    }
    private void flatButton(Button b){
        b.setStateListAnimator(null);
        b.setElevation(0);
        b.setBackground(new android.graphics.drawable.RippleDrawable(
                ColorStateList.valueOf(0x33ffffff),null,new android.graphics.drawable.ColorDrawable(Color.WHITE)));
        b.setIncludeFontPadding(false);
    }
    private void syncUndo(){
        boolean enabled=!history.isEmpty();
        undo.setEnabled(enabled);undo.setAlpha(enabled?1f:.45f);
        if(editorUndo!=null){editorUndo.setEnabled(enabled);editorUndo.setAlpha(enabled?1f:.45f);}
    }
    private void record(Runnable r){if(history.size()==256)history.removeLast();history.push(r);sinceApply++;syncUndo();updateApply();}
    public void show(float rawX,float rawY,boolean dragged){
        if(showing()){dismiss();return;}
        FrameLayout host=game.findViewById(android.R.id.content);
        String previous=game.getSharedPreferences("radial",0).getString("lastSetting","");
        boolean wasQuick=game.getSharedPreferences("radial",0).getBoolean("lastInQuick",false);
        if(!(wasQuick&&tree.hasQuick()?tree.follow(previous):tree.followOutside(previous)))tree.reset();
        ZaxMotorControls.suspenderEntrada(game);
        host.addView(this,new FrameLayout.LayoutParams(MATCH,MATCH));
        ZaxMotorControls.syncVisibility(game,true);
        if(dragged)dockAt(rawX,rawY);
        position(host.getWidth(),host.getHeight());publishArea();
        refresh();requestFocus();enter(block,false);live=this;updateApply();padStart();
    }
    public void dismiss(){
        closeEditor();closeDialog();if(helpView.getVisibility()==VISIBLE)closeHelp();
        // (0.0.5c) the menu closed by going to one of its screens: what was changed stays (applied)
        pending.clear();sinceApply=0;
        if(live==this)live=null;
        padStop();
        if(getParent() instanceof ViewGroup)((ViewGroup)getParent()).removeView(this);
        ZaxMenuArea.clear();
        ZaxMotorControls.syncVisibility(game,false);
    }
    public boolean showing(){return getParent()!=null;}
    private void dockAt(float ax,float ay){
        int[] pos={0,0};getLocationOnScreen(pos);
        float x=ax-pos[0],y=ay-pos[1];int w=getWidth(),h=getHeight();
        if(w==0&&getParent() instanceof View){w=((View)getParent()).getWidth();h=((View)getParent()).getHeight();}
        float[] d={h-y,x,y,w-x};int nearest=0;
        for(int i=1;i<4;i++)if(d[i]<d[nearest])nearest=i;
        edge=nearest;game.getSharedPreferences("radial",0).edit().putInt("edge",edge).apply();position(w,h);
    }
    @Override protected void onSizeChanged(int w,int h,int ow,int oh){super.onSizeChanged(w,h,ow,oh);position(w,h);}
    @Override public WindowInsets onApplyWindowInsets(WindowInsets i){lastW=0;post(()->position(getWidth(),getHeight()));return super.onApplyWindowInsets(i);}
    private void position(int w,int h){
        int visible=tree.visible(2);
        if(w<1||h<1||(w==lastW&&h==lastH&&edge==lastEdge&&editing==lastEditing&&visible==lastRows))return;
        lastRows=visible;
        lastW=w;lastH=h;
        layoutForWidth(w);lastEdge=edge;lastEditing=editing;
        int l=0,t=0,r=0,b=0;
        WindowInsets i=getRootWindowInsets();if(i!=null&&Build.VERSION.SDK_INT>=28&&i.getDisplayCutout()!=null){
            DisplayCutout c=i.getDisplayCutout();l=c.getSafeInsetLeft();r=c.getSafeInsetRight();t=c.getSafeInsetTop();b=c.getSafeInsetBottom();
        }
        ZaxWheelBounds layout=new ZaxWheelBounds(w,h,edge,getResources().getDisplayMetrics().density,l,t,r,b,editing);
        int[] panel=layout.menu;
        place(block,panel);place(editor,layout.edit);
        publishArea();
    }
    /** (0.0.5c, C2) a narrow screen (a phone held upright, a small window): the description under the two lists, not
     *  beside them; a wide one: its own column. */
    private void layoutForWidth(int w){
        boolean now=w/getResources().getDisplayMetrics().density<600;
        if(now==narrow && descriptionPane.getParent()!=null)return;
        narrow=now;
        ((ViewGroup)descriptionPane.getParent()).removeView(descriptionPane);
        if(narrow){
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(MATCH,0,.42f);lp.topMargin=dp(6);
            main.addView(descriptionPane,1,lp);
            ((LinearLayout.LayoutParams)columns.getLayoutParams()).weight=.58f;
        }else{
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,MATCH,.34f);lp.leftMargin=dp(8);
            columns.addView(descriptionPane,lp);
            ((LinearLayout.LayoutParams)columns.getLayoutParams()).weight=1f;
        }
        columns.requestLayout();
    }
    /** (0.4.65b) The menu's place (the settings page's while it is open) to ZaxMenuArea: the FPS counter and the clock
     *  line stood over its rows; now they step under it while it shows, and back when it closes. */
    private void publishArea(){
        if(!showing())return;
        View shown=editing&&editor.getVisibility()==VISIBLE?editor:block;
        if(!(shown.getLayoutParams() instanceof FrameLayout.LayoutParams))return;
        FrameLayout.LayoutParams lp=(FrameLayout.LayoutParams)shown.getLayoutParams();
        if(lp.width<=1||lp.height<=1)return;
        ZaxMenuArea.set(lp.leftMargin,lp.topMargin,lp.leftMargin+lp.width,lp.topMargin+lp.height);
    }
    private void place(View v,int[] rect){
        FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(rect[2],rect[3],Gravity.LEFT|Gravity.TOP);
        lp.leftMargin=rect[0];lp.topMargin=rect[1];v.setLayoutParams(lp);
    }
    private void refresh(){
        for(Wheel wheel:wheels)if(wheel!=null)wheel.refresh();
        ZaxMenuTree.Entry focus=tree.focus(2);
        showPendingInfo(focus);
        descriptionTitle.setText(ZaxLang.t(focus.name));
        description.setText(ZaxIconText.spans(game,ZaxLang.t(focus.detail),description.getLineHeight()));  // (0.4.46: the buttons' pictures; 0.4.65b: English first)
    }
    private void choose(int level,int index,boolean activate){
        boolean changed=tree.at(level)!=index;
        if(changed){closeEditor();tree.choose(level,index);game.getSharedPreferences("radial",0).edit().putString("lastSetting",tree.focus(2).key).putBoolean("lastInQuick",tree.inQuick()).apply();position(getWidth(),getHeight());refresh();enter(level==0?wheels[2]:descriptionPane,true);burst(level);}
        if(level==2&&activate){
            lastOpened=tree.focus(2).key;
            switch(tree.focus(2).key){
            // (98) Controles' own pages on a screen of their own, with the buttons' preview
            // (0.0.5c, Zax: «probar mando para ver el probador… directo») «Mandos» opened the old Controls panel (seen in
            // 316): its row opens the full-screen tester; its other rows stay under it in the menu
            case "gamepad_test":dismiss();ZaxProbador.abrir(game);return;
            case "control_type":case "custom_profiles":case "custom_lab":case "quick_switch":
            case "gamepad_map":case "gamepad_settings":case "gamepad_hunt":case "button_color":
                dismiss();ZaxControlScreen.show(game,tree.focus(2).key);return;
            case "manage_mods":dismiss();ZaxModsPanel.show(game);return;
            case "texture_optimize":case "texture_packs":dismiss();ZaxTexturePanel.show(game);return;
            case "manage_saves":dismiss();ZaxSavePanel.open(game);return;
            case "hud_layout":case "fps_counter":dismiss();ZaxHudLayoutPanel.show(game);return;
            case "menu_places":dismiss();ZaxMenuPlaces.show(game);return;  // (0.4.51)
            case "calibration":dismiss();ZaxImagePanel.show(game);return;
            case "net_room":dismiss();ZaxNetworkPanel.show(game);return;
            case "room_chat":dismiss();ZaxChat.show(game);return;  // (0.4.68: Zax's «chat B»)
            case "keyboard":dismiss();ZaxMotorControls.abrirTeclado(game);return;
            case "keyboard_preview":dismiss();ZaxNameKeyboard.showPreview(game);return;
            case "edit_hud":case "hud_buttons":dismiss();ZaxMotorControls.editarHud(game);return;  // (171: hud_buttons, HUD's shortcut)
            case "credits":credits();return;
            case ZaxMenuTree.QUICK_HELP:togglePin(tree.focus(2));return;  // (135: nothing to open; holding pins)
            case "save_log":ZaxLogExport.save(game);return;
            // (151) «Extra › Comunidad»: the project's pages, in the browser or their app
            case "link_facebook":case "link_whatsapp":case "link_github":case "link_kofi":{
                String url=ZaxMenuTree.linkOf(tree.focus(2).key);
                try{game.startActivity(new android.content.Intent(android.content.Intent.ACTION_VIEW,android.net.Uri.parse(url)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));}
                catch(android.content.ActivityNotFoundException none){android.widget.Toast.makeText(game,ZaxLang.t("No hay un navegador en este teléfono."),android.widget.Toast.LENGTH_LONG).show();}
                return;
            }
            }
            pageEntry=tree.focus(2);pageBefore=inlineValue(pageEntry);pageMark=sinceApply;
            editing=true;position(getWidth(),getHeight());editor.setVisibility(VISIBLE);block.setVisibility(INVISIBLE);publishArea();
            scroll.scrollTo(0,0);renderEditor();enter(editor,true);
        }
    }
    private void burst(int level){
        if(dispatchingTouch||!ValueAnimator.areAnimatorsEnabled()||ZaxDeviceSettings.get(game,"reduce_fx")!=0)return;
        View row=wheels[level].selectedRow();
        if(row!=null)row.post(()->{if(isAttachedToWindow()&&row.isShown())ZaxFocusBurst.emit(row,IVORY);});
    }
    private String inlineValue(ZaxMenuTree.Entry e) {
        String value;
        if(ZaxDeviceSettings.handles(e.key)){
            int v=ZaxDeviceSettings.get(game,e.key);
            value=ZaxDeviceSettings.binary(e.key)?toggleLabel(v==1):ZaxDeviceSettings.label(e.key,v);
        } else switch(e.key){
        case "vsync":{
            int state=ZaxVSync.state();
            value=state==ZaxVSync.LEGACY?"Fija":state==ZaxVSync.FIXED_ON?"Fija · activa":
                    state==ZaxVSync.FIXED_OFF?"Fija · inactiva":state==ZaxVSync.UNKNOWN?"Sin lectura":vsyncLabel(state);
            break;
        }
        case "quality_profile":{
            ZaxGraphicsPreset.Snapshot current=ZaxGraphicsPreset.read(GRAPHICS);
            value=current.available()?ZaxGraphicsPreset.name(ZaxGraphicsPreset.selected(current,levelMin(),ZaxRender.read("max"),autoQuality(game))):"Sin lectura";
            if(current.available() && autoQuality(game))value="Automático · "+value;
            break;
        }
        case "menu_edge":value=EDGES[edge];break;
        case "lock_mode":value=ZaxMod.lockClassic(game)?"Clásico: pulso de L":"Del port";break;  // (171)
        case "drink_walk":{int v=nativeRead("drink_walk");if(v<0)return "";value=toggleLabel(v==1);break;}  // (171)
        case "monster_health_bar":{int v=nativeRead("monster_health_bar");if(v<0)return "";value=toggleLabel(v==1);break;}  // (171)
        case "original_panel":value=toggleLabel(game.panelOriginalVisible());break;
        case "fps_counter":value="Siempre visible";break;
        case "fps_limit":{int n=nativeRead(e.key);value=n<0?"Sin lectura":n==0?"Del juego":n>=UNLIMITED_FPS?"Sin límite":n+" FPS";break;}
        case "render_scale":{int q=ZaxRender.read("base");value=q<2?"Sin lectura":scaleLabel(q)+" · "+ZaxRender.read("percent")+" %";break;}
        case "dynamic_scale":{int n=ZaxRender.read("dynamic");value=n<0?"Sin lectura":toggleLabel(n==1);break;}
        case "steady":{int n=nativeRead("steady");value=n<0?"":toggleLabel(n==1);break;}
        case "log_detail":case "net_sync":{int n=nativeRead(e.key);value=n<0?"":toggleLabel(n==1);break;}
        case "edge_rebuild":{int n=ZaxRender.read("edge_rebuild");value=n<0?"Sin lectura":toggleLabel(n==1);break;}  // (0.2.0-beta)
        case "edge_smooth":{int n=ZaxRender.read("edge_smooth");value=n<0?"Sin lectura":toggleLabel(n==1);break;}  // (0.4.52)
        case "sharpness":{int n=nativeRead(e.key);value=n<0?"Sin lectura":n+" %";break;}
        case "facet_style":case "depth_focus":{int depth=ZaxRender.read(e.key);value=depth<0?"Sin lectura":depth==0?toggleLabel(false):depth+" %";break;}
        case "carreraModo":case "carreraEnganche":case "carreraUmbral":case "engancheUmbral":
        case "camaraX":case "camaraY":case "camaraZona":value=movementLabel(e.key);break;
        case "capture_controls":value=toggleLabel(ZaxGameCapture.include(game));break;
        case "bloom":{
            int level=bloomLevel();if(level<0)return "";
            if(ZaxRender.read("glow_radius")<0){value=toggleLabel(level==1);break;}  // (beta 0.1.0: the game's own alone)
            value=level==0?toggleLabel(false):level+" %"+(nativeRead("bloom")==1?"":" · sin el original");
            break;
        }
        case "shadows":{  // (0.4.65c: Intensidad, in Sombras' own group; its resolution and edges have their rows)
            int level=shadowLevel();if(level<0)return "";
            value=level==0?toggleLabel(false):level==50?"50 · como el juego":level==100?"100 · negro intenso":level+" %";
            break;
        }
        case "shadow_scale":{int scale=ZaxRender.read("shadow_scale");value=scale<1?"Sin lectura":scale==1?"×1 · como la consola":"×"+scale;break;}
        case "shadow_edges":{
            int edges=ZaxRender.read("shadow_edges");
            value=edges<0?"Sin lectura":new String[]{"Del juego","Suaves","Muy suaves","Detalladas","Procedural"}[Math.min(edges,4)];
            break;
        }
        case "motion_blur":case "depth_of_field":{
            int v=nativeRead(e.key);if(v<0)return "";
            if(v==0){value=toggleLabel(false);break;}
            int level=e.key.equals("motion_blur")?nativeRead("motion_blur_strength"):ZaxRender.read(e.key.equals("bloom")?"glow_radius":"blur_radius");
            value=level<0?toggleLabel(true):e.key.equals("motion_blur")?"Activado · "+(level*2)+" %":
                  level==0?"Activado · del juego":"Activado · "+level+" %";
            break;
        }
        case "radial_blur":case "haze":
        case "dither":case "antialiasing":case "smooth_scale":case "reverb":case "monsters_on_map":case "hud_edges": {
            int v=nativeRead(e.key);if(v<0)return "";value=toggleLabel(v==1);break;
        }
        case "fov":case "volume":case "hud_map_x":case "hud_map_y":case "hud_bars_x":case "hud_bars_y":
        case "brightness":case "contrast":case "saturation":{
            int v=nativeRead(e.key);if(v<0)return "";
            if(e.key.equals("brightness")||e.key.equals("contrast")||e.key.equals("saturation"))v-=100;
            value=v+" %";break;
        }
        case "menu_places":{int n=ZaxMenuPlaces.changed(game);value=ZaxLang.english()?(n==0?"No changes":n==1?"1 block changed":n+" blocks changed"):(n==0?"Sin cambios":n==1?"1 bloque cambiado":n+" bloques cambiados");break;}  // (0.0.6) in English too  // (0.4.51)
        // (0.4.46) Menú › Funciones
        // (0.0.7 prueba 419) the first person's page
        case "fp_fov":{int v=nativeRead("fp_fov");if(v<0)return "";value=FP_FOV[Math.max(0,Math.min(2,v))];break;}
        case "fp_return":{int v=nativeRead("fp_return");if(v<0)return "";value=FP_RETURN[Math.max(0,Math.min(2,v))];break;}
        case "fp_shake":{int v=nativeRead("fp_shake");if(v<0)return "";value=v+" %";break;}
        case "fp_eye":{int v=nativeRead("fp_eye");if(v<0)return "";value=v==50?"Normal":(v>50?"+":"")+(v-50);break;}
        case "fp_free":case "fp_lock_third":case "town_camera":{int v=nativeRead(e.key);if(v<0)return "";value=toggleLabel(v==1);break;}
        case "gather_hold":case "horn_songs":case "first_person":{int v=functionRead(e.key);if(v<0)return "";value=toggleLabel(v==1);break;}
        case "weapon_sharpness":{int st=nativeRead("sharp_style");if(st<0)return "";value=toggleLabel(st==2);break;}  // (135; 171: the port's own blade)
        case "quick_menu":value=toggleLabel(quickOn(game));break;
        case ZaxMenuTree.QUICK_HELP:value="";break;
        case "vitals_bars":{int v=functionRead(e.key);if(v<0)return "";value=v==1?VITALS_STYLES[Math.max(0,Math.min(3,nativeRead("vitals_style")))]:toggleLabel(false);break;}  // (0.4.59)
        case "kick":case "wheel":case "talk_fast":case "layered_gear":case "rare_exchange":case "xx_items":value=toggleLabel(functionRead(e.key)==1);break;
        case "voice_chat":value=!ZaxVoz.enabled(game)?toggleLabel(false):ZaxVoz.muted(game)?"Micro silenciado":"Micro abierto";break;  // (0.4.72)
        case "smooth_camera":value="Siempre activa";break;
        case "skip_intro":value="Siempre activo";break;
        case "live_buttons":value=toggleLabel(ZaxMotorControls.liveButtons(game));break;
        case "attacks":value=ZaxAtaques.resumen(game);break;   // (0.2.0-beta 122)
        case "clean_view":value=toggleLabel(!ZaxMotorControls.cleanView(game));break;
        case "button_scale":case "button_opacity":value=profile().optInt(e.key.equals("button_scale")?"hudEscala":"hudOpacidad",100)+" %";break;
        case "dead_zone":case "stick_mode":{
            JSONObject joy=profile().optJSONObject("joystick");
            value=e.key.equals("dead_zone")?(joy==null?12:joy.optInt("zonaMuerta",12))+" %":
                (joy==null?"fijo":joy.optString("modo","fijo")).replace("hibrido","híbrido");break;
        }
        default:return "";
        }
        return value;
    }
    private String labelAndValue(ZaxMenuTree.Entry e){
        // (0.4.65b: each one through ZaxLang, as English needs them: joined, «Sombras   59 %» matched nothing)
        String value=inlineValue(e),name=ZaxLang.t(e.name);
        return value==null || value.isEmpty()?name:name+"   "+ZaxLang.t(value);
    }
    private void refreshValue(){
        if(probed==null && wheels[2]!=null)wheels[2].refresh();
    }
    private void enter(View view,boolean sideways){
        if (ZaxDeviceSettings.get(game,"reduce_fx")!=0 || !ValueAnimator.areAnimatorsEnabled()) return;
        view.animate().cancel();
        view.setAlpha(.38f);
        view.setTranslationX(sideways?dp(12):0);
        view.setTranslationY(sideways?0:-dp(7));
        view.animate().alpha(1).translationX(0).translationY(0).setDuration(170).start();
    }
    private void closeEditor(){
        boolean opened=editing;editing=false;stopNetwork();editorUndo=null;editor.setVisibility(GONE);block.setVisibility(VISIBLE);publishArea();
        if(opened){
            if(pageEntry!=null && sinceApply>pageMark){
                String now=inlineValue(pageEntry);
                notePending(pageEntry.key,ZaxLang.t(pageEntry.name),pageBefore!=null&&!pageBefore.isEmpty()?pageBefore:"—",
                        now!=null&&!now.isEmpty()?now:L("cambiado en su página","changed on its page"));
            }
            pageEntry=null;
            position(getWidth(),getHeight());refreshValue();
        }
    }
    /** (138) A choice of a page: an even dark box, the chosen one outlined in white; no fade. */
    private android.graphics.drawable.Drawable choiceBox(boolean selected){
        android.graphics.drawable.GradientDrawable g=ZaxVeil.card(game,selected);
        if(selected)g.setStroke(dp(2),0xffffffff);
        return new android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(0x40ffffff),g,null);
    }
    private android.graphics.drawable.Drawable surface(boolean selected){
        return new android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(0x40ffffff),
                new ZaxMenuSurface(selected),null);
    }
    /** (0.0.5c, C2) A column of the menu: the categories (level 0) or every setting of the chosen category under its
     *  subgroup's heading (level 2); the subgroup's own column (level 1) is no longer shown. All rows at once, at the
     *  whole height, scrolled when they do not fit; straight-edged bands. */
    private final class Wheel extends LinearLayout {
        final int level;final LinearLayout list;final ScrollView scroller;final Button up,down;
        View selected;
        Wheel(int level){
            super(game);this.level=level;setOrientation(VERTICAL);setClipChildren(true);
            LinearLayout header=new LinearLayout(game);header.setGravity(Gravity.CENTER_VERTICAL);
            String icon=new String[]{"category","subgroup","setting"}[level];
            TextView title=text(new String[]{"Categoría","Subgrupo","Subgrupo › Ajuste"}[level],11,SAGE);
            title.setCompoundDrawablesRelative(ZaxMenuArt.of(game,icon,icon,SAGE,dp(14)),null,null,null);title.setCompoundDrawablePadding(dp(4));
            title.setMaxLines(1);title.setEllipsize(android.text.TextUtils.TruncateAt.END);
            title.setPadding(dp(2),0,0,0);header.addView(title,new LinearLayout.LayoutParams(0,MATCH,1));
            up=arrow("up","Anterior");down=arrow("down","Siguiente");
            header.addView(up,new LinearLayout.LayoutParams(dp(26),MATCH));header.addView(down,new LinearLayout.LayoutParams(dp(26),MATCH));
            addView(header,new LinearLayout.LayoutParams(MATCH,dp(29)));
            scroller=new ScrollView(game);scroller.setVerticalScrollBarEnabled(false);scroller.setFillViewport(true);
            list=new LinearLayout(game);list.setOrientation(VERTICAL);
            scroller.addView(list,new ScrollView.LayoutParams(MATCH,WRAP));
            addView(scroller,new LinearLayout.LayoutParams(MATCH,0,1));
        }
        private Button arrow(String key,String label){
            Button b=action("",key,()->step(key.equals("up")?-1:1));
            b.setPadding(0,0,0,0);b.setGravity(Gravity.CENTER);
            b.setContentDescription(ZaxLang.t(label)+(ZaxLang.english()?" in ":" en ")+ZaxLang.t(new String[]{"categorías","subgrupos","ajustes"}[level]));return b;
        }
        /** The arrows: the next row of this column; in the settings, across the subgroups. */
        void step(int by){
            if(level!=2){int to=Math.max(0,Math.min(tree.values(level).size()-1,tree.at(level)+by));
                if(to!=tree.at(level)){if(level==0)guard(false,()->choose(0,to,false));else choose(level,to,false);}return;}
            List<ZaxMenuTree.Entry> groups=tree.values(1);
            int g=tree.at(1),i=tree.at(2)+by;
            if(i<0){if(g==0)return;g--;i=groups.get(g).children.size()-1;}
            else if(i>=groups.get(g).children.size()){if(g+1>=groups.size())return;g++;i=0;}
            pick(g,i,false);
        }
        View selectedRow(){return selected;}
        private Button band(String label,boolean on,ZaxMenuTree.Entry e,boolean pin){
            Button row=new Button(game);
            row.setAllCaps(false);row.setText(label);row.setTextColor(on?IVORY:SAGE);row.setTextSize(on?18:16);
            row.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);row.setIncludeFontPadding(false);
            row.setMinWidth(0);row.setMinimumWidth(0);row.setMinHeight(0);row.setMinimumHeight(0);
            row.setTypeface(Typeface.create("sans-serif-condensed",on?Typeface.BOLD:Typeface.NORMAL));
            flatButton(row);row.setPadding(dp(12),0,dp(8),0);
            row.setBackground(surface(on));row.setSelected(on);row.setContentDescription(label);
            row.setSingleLine(true);row.setEllipsize(android.text.TextUtils.TruncateAt.END);
            row.setCompoundDrawablesRelative(ZaxMenuArt.of(game,e.art,e.icon,on?IVORY:SAGE,dp(on?20:17)),null,
                    pin?pinStar(on?IVORY:SAGE,dp(12)):null,null);row.setCompoundDrawablePadding(dp(6));
            if(Build.VERSION.SDK_INT>=26)row.setAutoSizeTextTypeUniformWithConfiguration(11,on?18:16,1,TypedValue.COMPLEX_UNIT_SP);
            return row;
        }
        void refresh(){
            list.removeAllViews();selected=null;
            int active=tree.at(level);
            if(level==0){
                List<ZaxMenuTree.Entry> items=tree.values(0);
                up.setEnabled(active>0);down.setEnabled(active+1<items.size());
                for(int j=0;j<items.size();j++){
                    final int at=j;ZaxMenuTree.Entry e=items.get(j);boolean on=j==active;
                    Button row=band(ZaxLang.t(e.name),on,e,false);
                    row.setOnClickListener(v->{ZaxDeviceSettings.feedback(v);if(at!=tree.at(0))guard(false,()->choose(0,at,false));});
                    row.setTag("cat:"+e.key);
                    LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(MATCH,dp(42));lp.bottomMargin=dp(4);
                    list.addView(row,lp);if(on)selected=row;
                }
            }else if(level==2){
                padItems.clear();
                final List<String> pinnedNow=tree.hasQuick()?pinned(game):java.util.Collections.emptyList();
                List<ZaxMenuTree.Entry> groups=tree.values(1);int ag=tree.at(1);
                up.setEnabled(ag>0||active>0);down.setEnabled(ag+1<groups.size()||active+1<groups.get(ag).children.size());
                for(int g=0;g<groups.size();g++){
                    ZaxMenuTree.Entry group=groups.get(g);
                    if(groups.size()>1||!group.name.equals(tree.focus(0).name))list.addView(heading(ZaxLang.t(group.name)),new LinearLayout.LayoutParams(MATCH,dp(28)));
                    for(int i=0;i<group.children.size();i++){
                        final int gg=g,ii=i;ZaxMenuTree.Entry e=group.children.get(i);boolean on=g==ag&&i==active;
                        // (0.0.5c, Zax: «propuesta 1») the chosen row's own controls, changed right here: its value between
                        // arrows (a switch: turned by a second touch), the page's other controls as rows under it
                        // a page of its own keeps «›» on its row (the second touch opens it), its bars still under it
                        final List<Control> controls=on?probe():null;final boolean page=on&&probePage;
                        final Control main=!page && controls!=null && (controls.get(0).kind==Control.TOGGLE
                                ? ZaxLang.t(controls.get(0).title).equals(ZaxLang.t(e.name)) : true)?controls.get(0):null;
                        LinearLayout row=setting(e,on,tree.hasQuick()&&pinnedNow.contains(e.key),main,page);
                        // (0.0.5c, Zax: «el tacto en el submenú que sea 2: uno para ver la descripción y el otro para acceder») the first
                        // touch chooses the row and shows its description; a touch on the chosen row opens it
                        row.setOnClickListener(v->{ZaxDeviceSettings.feedback(v);boolean chosen=tree.at(1)==gg&&tree.at(2)==ii;
                            if(chosen && main!=null && main.kind==Control.TOGGLE){stepControl(main,1);return;}
                            pick(gg,ii,chosen);});
                        row.setOnLongClickListener(v->{pick(gg,ii,false);togglePin(tree.focus(2));return true;});
                        row.setTag("set:"+e.key);
                        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(MATCH,dp(42));lp.bottomMargin=dp(4);
                        list.addView(row,lp);if(on)selected=row;
                        padItems.add(new PadItem(row,gg,ii,null,main));
                        if(controls!=null)for(Control c:controls){
                            if(c==main)continue;
                            LinearLayout sub=subSetting(c);
                            padItems.add(new PadItem(sub,gg,ii,c,null));
                            LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(MATCH,dp(c.kind==Control.COLOR?58:36));sp.bottomMargin=dp(4);sp.leftMargin=dp(18);
                            list.addView(sub,sp);
                        }
                    }
                }
            }
            for(Button b:new Button[]{up,down})b.setAlpha(b.isEnabled()?1:.28f);
            final View show=selected;
            if(show!=null)scroller.post(()->{
                int top=show.getTop(),bottom=show.getBottom(),y=scroller.getScrollY(),h=scroller.getHeight();
                if(top<y)scroller.scrollTo(0,Math.max(0,top-dp(30)));else if(bottom>y+h)scroller.scrollTo(0,bottom-h+dp(4));
            });
        }
        private View heading(String name){
            TextView t=text(name.toUpperCase(java.util.Locale.ROOT),12,SAGE);
            t.setTypeface(Typeface.create("sans-serif-condensed",Typeface.BOLD));t.setLetterSpacing(.06f);
            t.setPadding(dp(4),dp(8),0,0);t.setBackground(new ZaxMenuSurface.Rule());
            return t;
        }
        /** Two arrows and the value between them, the arrows a finger wide; a switch: only its value. */
        private void valueBox(LinearLayout row,Control c,boolean on){
            boolean mark=pendingFor(c);
            if(c.kind==Control.TOGGLE){
                TextView v=text((mark?"• ":"")+ZaxLang.t(c.shown()),on?16:15,IVORY);v.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);v.setSingleLine(true);
                row.addView(v,new LinearLayout.LayoutParams(WRAP,MATCH));return;
            }
            Button left=arrowKey(true,c),right=arrowKey(false,c);
            TextView v=text((mark?"• ":"")+ZaxLang.t(c.shown()),16,IVORY);v.setGravity(Gravity.CENTER);v.setSingleLine(true);
            v.setTypeface(Typeface.create("sans-serif-condensed",Typeface.BOLD));
            v.setEllipsize(android.text.TextUtils.TruncateAt.END);
            row.addView(left,new LinearLayout.LayoutParams(dp(40),MATCH));
            row.addView(v,new LinearLayout.LayoutParams(dp(112),MATCH));
            row.addView(right,new LinearLayout.LayoutParams(dp(40),MATCH));
        }
        private Button arrowKey(boolean back,Control c){
            Button b=new Button(game);flatButton(b);b.setText(back?"◀":"▶");b.setTextColor(IVORY);b.setTextSize(15);
            b.setPadding(0,0,0,0);b.setMinWidth(0);b.setMinimumWidth(0);b.setMinHeight(0);b.setMinimumHeight(0);
            boolean can=c.kind==Control.CHOICE?(back?c.selected>0:c.selected<c.labels.length-1):(back?c.value>c.min:c.value<c.max);
            b.setEnabled(can);b.setAlpha(can?1f:.3f);
            b.setContentDescription(ZaxLang.t(back?"Anterior":"Siguiente"));
            b.setOnClickListener(v->{ZaxDeviceSettings.feedback(v);stepControl(c,back?-1:1);});
            return b;
        }
        /** What the page opens (its own screen): its name and «›»; a touch opens it. */
        private LinearLayout toolRow(Control c){
            LinearLayout row=new LinearLayout(game);row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackground(surface(false));row.setPadding(dp(12),0,dp(8),0);row.setClickable(true);
            TextView name=text(ZaxLang.t(c.title),15,IVORY);name.setSingleLine(true);name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            name.setCompoundDrawablesRelative(ZaxMenuArt.of(game,c.icon,c.icon,IVORY,dp(16)),null,null,null);name.setCompoundDrawablePadding(dp(6));
            row.addView(name,new LinearLayout.LayoutParams(0,MATCH,1));
            TextView open=text("›",22,IVORY);open.setPadding(dp(8),0,dp(2),dp(3));row.addView(open,new LinearLayout.LayoutParams(WRAP,MATCH));
            row.setOnClickListener(v->{ZaxDeviceSettings.feedback(v);c.run.run();});
            row.setContentDescription(ZaxLang.t(c.title));
            return row;
        }
        /** A colour: its name, the eight ready colours as squares to touch (the chosen one outlined), and «›» for every tone
         *  (the setting's page, with its selector). */
        private LinearLayout colorRow(Control c){
            LinearLayout box=new LinearLayout(game);box.setOrientation(LinearLayout.VERTICAL);
            box.setBackground(surface(false));box.setPadding(dp(12),dp(4),dp(6),dp(4));
            boolean mark=pendingFor(c);
            TextView name=text((mark?"• ":"")+ZaxLang.t(c.title!=null?c.title:"Color"),14,SAGE);name.setSingleLine(true);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            box.addView(name,new LinearLayout.LayoutParams(MATCH,WRAP));
            LinearLayout row=new LinearLayout(game);row.setGravity(Gravity.CENTER_VERTICAL);
            box.addView(row,new LinearLayout.LayoutParams(MATCH,0,1));
            for(int sw:Control.SWATCHES){
                View v=new View(game);
                android.graphics.drawable.GradientDrawable g=new android.graphics.drawable.GradientDrawable();g.setCornerRadius(0);
                g.setColor(sw==0?c.min:sw);g.setStroke(dp(sw==c.value?2.5f:1),sw==c.value?0xffffffff:0xff5a5a5a);v.setBackground(g);
                v.setContentDescription(Control.colorName(sw));
                v.setOnClickListener(x->{
                    ZaxDeviceSettings.feedback(x);
                    int prev=c.value;if(prev==sw)return;
                    String label=pendingLabel(c);String key=pendingKey(c);
                    c.paint.accept(sw);record(()->c.paint.accept(prev));burst(2);
                    notePending(key,label,Control.colorName(prev),Control.colorName(sw));
                    post(ZaxRadial.this::refresh);
                });
                LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(24),1);lp.rightMargin=dp(5);
                row.addView(v,lp);
            }
            TextView more=text(L("Más tonos","More shades")+" ›",14,IVORY);more.setPadding(dp(8),0,dp(2),0);
            more.setOnClickListener(v->{ZaxDeviceSettings.feedback(v);choose(2,tree.at(2),true);});
            row.addView(more,new LinearLayout.LayoutParams(WRAP,MATCH));
            return box;
        }
        /** One of the page's other controls, under the chosen row: its name, and its value to change. */
        private LinearLayout subSetting(Control c){
            if(c.kind==Control.TOOL)return toolRow(c);
            if(c.kind==Control.COLOR)return colorRow(c);
            LinearLayout row=new LinearLayout(game);row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackground(surface(false));row.setPadding(dp(12),0,dp(6),0);row.setClickable(true);
            TextView name=text(ZaxLang.t(c.title!=null?c.title:""),15,SAGE);name.setSingleLine(true);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            row.addView(name,new LinearLayout.LayoutParams(0,MATCH,1));
            valueBox(row,c,false);
            if(c.kind==Control.TOGGLE)row.setOnClickListener(v->{ZaxDeviceSettings.feedback(v);stepControl(c,1);});
            row.setContentDescription(ZaxLang.t(c.title!=null?c.title:"")+", "+ZaxLang.t(c.shown()));
            return row;
        }
        private LinearLayout setting(ZaxMenuTree.Entry e,boolean on,boolean pin,Control main,boolean page){
            LinearLayout row=new LinearLayout(game);row.setGravity(Gravity.CENTER_VERTICAL);
            row.setBackground(surface(on));row.setSelected(on);row.setClickable(true);row.setPadding(dp(12),0,dp(10),0);
            TextView name=text(ZaxLang.t(e.name),on?18:16,on?IVORY:SAGE);
            name.setTypeface(Typeface.create("sans-serif-condensed",on?Typeface.BOLD:Typeface.NORMAL));
            name.setSingleLine(true);name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            name.setCompoundDrawablesRelative(ZaxMenuArt.of(game,e.art,e.icon,on?IVORY:SAGE,dp(on?20:17)),null,
                    pin?pinStar(on?IVORY:SAGE,dp(12)):null,null);name.setCompoundDrawablePadding(dp(6));
            row.addView(name,new LinearLayout.LayoutParams(0,MATCH,1));
            if(main!=null){valueBox(row,main,true);row.setContentDescription(labelAndValue(e));return row;}
            String value=inlineValue(e);
            if(on && page){
                // a page of its own: its value, and «›» to say the second touch opens it
                if(value!=null && !value.isEmpty()){TextView v=text(ZaxLang.t(value),15,IVORY);v.setSingleLine(true);v.setMaxWidth(dp(150));
                    v.setEllipsize(android.text.TextUtils.TruncateAt.END);row.addView(v,new LinearLayout.LayoutParams(WRAP,MATCH));}
                TextView open=text("›",24,IVORY);open.setPadding(dp(10),0,dp(2),dp(3));row.addView(open,new LinearLayout.LayoutParams(WRAP,MATCH));
                row.setContentDescription(labelAndValue(e));return row;
            }
            if(value!=null && !value.isEmpty()){
                TextView v=text(ZaxLang.t(value),on?16:15,on?IVORY:SAGE);v.setSingleLine(true);v.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);
                v.setEllipsize(android.text.TextUtils.TruncateAt.END);v.setPadding(dp(8),0,0,0);
                LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(WRAP,MATCH);
                row.addView(v,lp);
                v.setMaxWidth(dp(150));
            }
            row.setContentDescription(labelAndValue(e));
            return row;
        }
        @Override public boolean onGenericMotionEvent(MotionEvent event){
            if(event.getActionMasked()==MotionEvent.ACTION_SCROLL && !scroller.canScrollVertically(1) && !scroller.canScrollVertically(-1)){
                float y=event.getAxisValue(MotionEvent.AXIS_VSCROLL);if(y!=0){step(y>0?-1:1);return true;}}
            return super.onGenericMotionEvent(event);
        }
    }
    /** (0.0.5c, C2) a setting of the chosen category: its subgroup chosen first, then the setting (and opened when asked) */
    private void pick(int group,int index,boolean activate){
        if(tree.at(1)!=group){
            closeEditor();tree.choose(1,group);
            if(index==0){
                game.getSharedPreferences("radial",0).edit().putString("lastSetting",tree.focus(2).key).putBoolean("lastInQuick",tree.inQuick()).apply();
                refresh();enter(descriptionPane,true);
            }
        }
        choose(2,index,activate);
    }
    /** (0.0.5c, Zax: «propuesta 1», PC style) one of a setting page's own controls, as its page builds it, to be changed
     *  right in the menu's row: a list of choices, a switch or a bar. */
    private static final class Control{
        static final int CHOICE=0,TOGGLE=1,RANGE=2,TOOL=3,COLOR=4;
        static final int[] SWATCHES={0,0xffffcd82,0xffff8c28,0xff6eaaff,0xfff06e5a,0xffc896ff,0xff9fe8ff,0xffeeeeee};
        Runnable run;String icon;java.util.function.IntConsumer paint;
        final int kind;final String title;
        String[] labels;int selected;java.util.function.IntPredicate choose;
        java.util.function.IntSupplier read;java.util.function.IntConsumer write;
        int value,min,max,step;SetValue set;Finish finish;java.util.function.IntFunction<String> label;
        Control(int kind,String title){this.kind=kind;this.title=title;}
        static String colorName(int c){return c==0?"Original":String.format(java.util.Locale.ROOT,"#%06X",c&0xffffff);}
        String shown(){
            switch(kind){
            case CHOICE:return selected>=0&&selected<labels.length?labels[selected]:"—";
            case TOGGLE:return toggleLabel(read.getAsInt()==1);
            case TOOL:return "";
            case COLOR:return colorName(value);
            default:return label!=null?label.apply(value):String.valueOf(value);
            }
        }
    }
    private List<Control> probed;private boolean probeComplex;private String probeSection;
    /** Whether the last probe found a page of its own (its controls, if any, still shown under the row). */
    private boolean probePage;
    /** The focused setting's page built aside, untouched by the eye: its controls when they are only choices, switches and
     *  bars (five at most) that the menu's row can change; null when the page holds more (a grid, a button, a screen of
     *  its own), which keeps its page. */
    private List<Control> probe(){
        probePage=true;
        if(editing)return null;
        ZaxMenuTree.Entry e=tree.focus(2);
        LinearLayout saved=editContents;Button savedUndo=editorUndo;android.graphics.drawable.Drawable savedBack=editor.getBackground();
        boolean wasNetwork=callback!=null;
        editContents=new LinearLayout(game);editContents.setOrientation(LinearLayout.VERTICAL);
        List<Control> found=new java.util.ArrayList<>();probed=found;probeComplex=false;probeSection=null;
        try{renderEditorRows();}catch(RuntimeException ex){probeComplex=true;}
        // after the page's heading and description, anything but plain text means a page of its own
        for(int i=2;i<editContents.getChildCount();i++){
            View v=editContents.getChildAt(i);
            if(v instanceof Button || !(v instanceof TextView))probeComplex=true;
        }
        editContents=saved;editorUndo=savedUndo;editor.setBackground(savedBack);probed=null;
        if(!wasNetwork && callback!=null){probeComplex=true;stopNetwork();}
        probePage=probeComplex || found.isEmpty() || found.size()>10;
        if(found.isEmpty() || found.size()>10)return null;
        return found;
    }
    /** A control's arrows: the next or previous choice, a bar's step (a twentieth of it), a switch turned. */
    private void stepControl(Control c,int by){
        String before=c.shown(),after=null;
        switch(c.kind){
        case Control.CHOICE:{
            int prev=c.selected,next=Math.max(0,Math.min(c.labels.length-1,prev+by));
            if(next!=prev && c.choose.test(next)){record(()->c.choose.test(prev));burst(2);after=c.labels[next];}
            break;}
        case Control.TOGGLE:{
            int prev=c.read.getAsInt();c.write.accept(prev==1?0:1);record(()->c.write.accept(prev));burst(2);after=toggleLabel(prev!=1);break;}
        default:{
            int step=c.step>0?c.step:Math.max(1,(c.max-c.min)/20),prev=c.value,next=Math.max(c.min,Math.min(c.max,prev+by*step));
            if(next!=prev && c.set.apply(next)){record(()->c.set.apply(prev));burst(2);after=c.label!=null?c.label.apply(next):String.valueOf(next);}
        }}
        if(after!=null)notePending(pendingKey(c),pendingLabel(c),before,after);
        // the engine takes a value at its next picture: read again then
        post(this::refresh);postDelayed(this::refresh,220);
    }
    // ───────────── (0.0.5c, Zax: «un botón de aplicar, un aviso al salir sin aplicar… que todo sea dinámico») ─────────────
    static ZaxRadial live;static String lastOpened;
    private static String L(String es,String en){return ZaxLang.english()?en:es;}
    /** A change not applied yet: what the setting was and what it is now (the game already shows it). */
    private static final class Pending{final String label,before;String after;Pending(String l,String b,String a){label=l;before=b;after=a;}}
    private final java.util.LinkedHashMap<String,Pending> pending=new java.util.LinkedHashMap<>();
    /** The changes recorded since the last «Aplicar» (each with its undo in `history`). */
    private int sinceApply;
    private ZaxMenuTree.Entry pageEntry;private String pageBefore;private int pageMark;
    private FrameLayout dialog;
    private String pendingKey(Control c){return tree.focus(2).key+"|"+(c.title==null?"":c.title);}
    private String pendingLabel(Control c){
        String entry=ZaxLang.t(tree.focus(2).name),own=c.title==null?"":ZaxLang.t(c.title);
        return own.isEmpty()||own.equals(entry)?entry:entry+" › "+own;
    }
    private boolean pendingFor(Control c){return pending.containsKey(pendingKey(c));}
    private void notePending(String key,String label,String before,String after){
        Pending p=pending.get(key);
        String b=ZaxLang.t(before),a=ZaxLang.t(after);
        if(p==null){if(!b.equals(a))pending.put(key,new Pending(label,b,a));}
        else if(p.before.equals(a))pending.remove(key);
        else p.after=a;
        updateApply();
    }
    private int pendingCount(){return pending.isEmpty()&&sinceApply>0?1:pending.size();}
    /** The bar's note and buttons, as the changes stand. */
    private void updateApply(){
        if(applyButton==null)return;
        int n=pendingCount();
        pendingNote.setText(n==0?"":(n==1?L("• 1 cambio sin aplicar","• 1 change not applied"):"• "+n+L(" cambios sin aplicar"," changes not applied")));
        pendingNote.setVisibility(n==0?GONE:VISIBLE);
        applyButton.setText(n==0?L("Aplicar","Apply"):L("Aplicar","Apply")+" ("+n+")");
        styleplate(applyButton,true,n>0);styleplate(discardButton,false,n>0);
        applyButton.setEnabled(n>0);discardButton.setEnabled(n>0);
        if(!editing && tree!=null)showPendingInfo(tree.focus(2));
    }
    private void showPendingInfo(ZaxMenuTree.Entry e){
        if(pendingInfo==null)return;
        StringBuilder b=new StringBuilder();
        for(java.util.Map.Entry<String,Pending> p:pending.entrySet()){
            if(!p.getKey().equals(e.key) && !p.getKey().startsWith(e.key+"|"))continue;
            Pending v=p.getValue();
            if(b.length()>0)b.append("\n\n");
            b.append(v.label).append("\n").append(L("Ahora: ","Before: ")).append(v.before).append("\n")
             .append(L("Nuevo: ","New: ")).append(v.after).append(L("  •  sin aplicar","  •  not applied"));
        }
        pendingInfo.setText(b);pendingInfo.setVisibility(b.length()==0?GONE:VISIBLE);
    }
    /** «Aplicar»: what was changed stays as it is (the game already has it). */
    private void applyPending(Runnable then){
        pending.clear();sinceApply=0;updateApply();refresh();
        if(then!=null)then.run();
    }
    /** «Descartar»: every change since the last «Aplicar» undone, the last first. */
    private void discardPending(Runnable then){
        while(sinceApply>0 && !history.isEmpty()){history.pop().run();sinceApply--;}
        sinceApply=0;pending.clear();syncUndo();updateApply();
        post(this::refresh);postDelayed(this::refresh,220);
        if(then!=null)then.run();
    }
    /** Leaving the menu by its own buttons or Back: an open question or page first; with changes not applied, the
     *  question; else the menu closes. */
    void leave(){
        if(dialog!=null){closeDialog();return;}
        if(editing){closeEditor();return;}
        if(helpView.getVisibility()==VISIBLE){closeHelp();return;}
        guard(true,this::dismiss);
    }
    /** With changes not applied: the question (leaving the menu, or going to another section); else straight on. */
    private void guard(boolean leaving,Runnable proceed){
        if(pendingCount()==0){proceed.run();return;}
        showDialog(leaving,proceed);
    }
    private void closeDialog(){if(dialog!=null){removeView(dialog);dialog=null;}}
    private void showDialog(boolean leaving,Runnable proceed){
        closeDialog();
        int n=pendingCount();
        dialog=new FrameLayout(game);dialog.setClickable(true);dialog.setBackgroundColor(0xa0000000);
        LinearLayout card=new LinearLayout(game);card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(new ZaxMenuSurface.Card());card.setPadding(dp(22),dp(18),dp(22),dp(18));card.setClickable(true);
        TextView title=text(n==1?L("Tienes 1 cambio sin aplicar","You have 1 change not applied")
                :L("Tienes "+n+" cambios sin aplicar","You have "+n+" changes not applied"),21,IVORY);
        title.setTypeface(Typeface.create("sans-serif-condensed",Typeface.BOLD));
        card.addView(title,new LinearLayout.LayoutParams(MATCH,WRAP));
        TextView sub=text(leaving?L("¿Qué hacemos con ellos antes de salir del menú?","What do we do with them before leaving the menu?")
                :L("Vas a cambiar de apartado. ¿Qué hacemos con ellos?","You are moving to another section. What do we do with them?"),15,SAGE);
        sub.setPadding(0,dp(6),0,dp(10));card.addView(sub,new LinearLayout.LayoutParams(MATCH,WRAP));
        LinearLayout list=new LinearLayout(game);list.setOrientation(LinearLayout.VERTICAL);
        if(pending.isEmpty()){
            TextView t=text(L("Cambios hechos en las páginas de los ajustes.","Changes made on the settings' pages."),15,IVORY);
            list.addView(t,new LinearLayout.LayoutParams(MATCH,dp(34)));
        }
        for(Pending p:pending.values()){
            LinearLayout r=new LinearLayout(game);r.setGravity(Gravity.CENTER_VERTICAL);r.setBackground(new ZaxMenuSurface.Rule());
            TextView name=text(p.label,15,IVORY);name.setSingleLine(true);name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            r.addView(name,new LinearLayout.LayoutParams(0,MATCH,1));
            TextView was=text(p.before,15,DIM);was.setSingleLine(true);r.addView(was,new LinearLayout.LayoutParams(WRAP,MATCH));
            TextView arrow=text("  →  ",15,IVORY);r.addView(arrow,new LinearLayout.LayoutParams(WRAP,MATCH));
            TextView now=text(p.after,15,IVORY);now.setTypeface(Typeface.DEFAULT,Typeface.BOLD);now.setSingleLine(true);
            r.addView(now,new LinearLayout.LayoutParams(WRAP,MATCH));
            list.addView(r,new LinearLayout.LayoutParams(MATCH,dp(36)));
        }
        ScrollView sc=new ScrollView(game);sc.addView(list,new ScrollView.LayoutParams(MATCH,WRAP));
        int listH=Math.min(dp(36)*Math.max(1,pending.size()),Math.max(dp(72),getHeight()-dp(250)));
        card.addView(sc,new LinearLayout.LayoutParams(MATCH,listH));
        LinearLayout buttons=new LinearLayout(game);buttons.setPadding(0,dp(16),0,0);
        String[] labels=leaving?new String[]{L("Seguir editando","Keep editing"),L("Salir sin aplicar","Leave without applying"),L("Aplicar y salir","Apply and leave")}
                :new String[]{L("Seguir aquí","Stay here"),L("Descartar y cambiar","Discard and move"),L("Aplicar y cambiar","Apply and move")};
        Runnable[] acts={this::closeDialog,()->{closeDialog();discardPending(proceed);},()->{closeDialog();applyPending(proceed);}};
        for(int i=0;i<3;i++){
            Button b=plateButton(labels[i],i==2,acts[i]);b.setTextSize(15);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(44),1);if(i>0)lp.leftMargin=dp(10);
            buttons.addView(b,lp);
        }
        card.addView(buttons,new LinearLayout.LayoutParams(MATCH,WRAP));
        int w=Math.min(dp(600),Math.max(dp(300),getWidth()-dp(40)));
        dialog.addView(card,new FrameLayout.LayoutParams(w,WRAP,Gravity.CENTER));
        addView(dialog,new FrameLayout.LayoutParams(MATCH,MATCH));
        dialog.setAlpha(0f);dialog.animate().alpha(1f).setDuration(140).start();
    }
    /** A straight-edged plate: filled white with black letters (the main answer) or outlined. */
    private Button plateButton(String label,boolean main,Runnable run){
        Button b=new Button(game);b.setAllCaps(false);b.setText(label);b.setTextSize(14);b.setMinWidth(0);b.setMinimumWidth(0);
        b.setMinHeight(0);b.setMinimumHeight(0);b.setPadding(dp(14),0,dp(14),0);b.setStateListAnimator(null);b.setIncludeFontPadding(false);
        b.setOnClickListener(v->{ZaxDeviceSettings.feedback(v);run.run();});styleplate(b,main,true);return b;
    }
    private void styleplate(Button b,boolean main,boolean on){
        android.graphics.drawable.GradientDrawable g=new android.graphics.drawable.GradientDrawable();g.setCornerRadius(0);
        if(main&&on){g.setColor(0xffffffff);b.setTextColor(0xff000000);b.setTypeface(Typeface.DEFAULT,Typeface.BOLD);}
        else{g.setColor(0xd0000000);g.setStroke(dp(1),on?0xffd0d0d0:0xff5a5a5a);b.setTextColor(on?IVORY:0xff7a7a7a);b.setTypeface(Typeface.DEFAULT,Typeface.NORMAL);}
        b.setBackground(new android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(0x40808080),g,null));
        android.graphics.drawable.Drawable[] d=b.getCompoundDrawablesRelative();
        if(d[0]!=null)d[0].setTint(main&&on?0xff000000:IVORY);
    }
    private Button cornerButton(String label,String icon,Runnable run){
        Button b=plateButton(label,false,run);
        b.setCompoundDrawablesRelative(ZaxMenuArt.of(game,ZaxMenuArtNames.own(icon)?icon:null,icon,IVORY,dp(16)),null,null,null);
        b.setCompoundDrawablePadding(dp(6));return b;
    }
    // ───────────── Zax's help: what the player wants to do, and the guide (ZaxGuia) ─────────────
    private EditText helpSearch;private LinearLayout helpList;
    void toggleHelp(){
        if(helpView.getVisibility()==VISIBLE){closeHelp();return;}
        helpView.removeAllViews();
        LinearLayout head=new LinearLayout(game);head.setGravity(Gravity.CENTER_VERTICAL);
        TextView t=text(L("Asistente de ajustes · Zax","Settings assistant · Zax"),20,IVORY);t.setTypeface(Typeface.create("sans-serif-condensed",Typeface.BOLD));
        head.addView(t,new LinearLayout.LayoutParams(0,MATCH,1));
        Button close=plateButton("×",false,this::closeHelp);close.setTextSize(18);head.addView(close,new LinearLayout.LayoutParams(dp(40),dp(32)));
        helpView.addView(head,new LinearLayout.LayoutParams(MATCH,dp(38)));
        TextView ask=text(L("Soy Zax. ¿Qué quieres hacer? Escríbelo o elige un tema: te llevo paso a paso por el port.",
                "I'm Zax. What do you want to do? Type it or pick a topic: I'll take you step by step through the port."),14,SAGE);
        ask.setPadding(0,dp(2),0,dp(6));helpView.addView(ask,new LinearLayout.LayoutParams(MATCH,WRAP));
        helpSearch=new EditText(game);helpSearch.setSingleLine(true);helpSearch.setTextColor(IVORY);helpSearch.setHintTextColor(0xff8a8a8a);
        helpSearch.setHint(L("Ej.: mover mi partida, FPS, calor, botones…","E.g.: move my save, FPS, heat, buttons…"));helpSearch.setTextSize(15);
        android.graphics.drawable.GradientDrawable box=new android.graphics.drawable.GradientDrawable();box.setCornerRadius(0);
        box.setColor(0xe0000000);box.setStroke(dp(1),0xffffffff);helpSearch.setBackground(box);helpSearch.setPadding(dp(10),0,dp(10),0);
        helpSearch.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH|android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        helpSearch.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence a,int b,int c,int d){}
            public void onTextChanged(CharSequence a,int b,int c,int d){fillHelp(a.toString());}
            public void afterTextChanged(android.text.Editable e){}
        });
        helpView.addView(helpSearch,new LinearLayout.LayoutParams(MATCH,dp(40)));
        ScrollView sc=new ScrollView(game);sc.setVerticalScrollBarEnabled(false);
        helpList=new LinearLayout(game);helpList.setOrientation(LinearLayout.VERTICAL);helpList.setPadding(0,dp(8),0,0);
        sc.addView(helpList,new ScrollView.LayoutParams(MATCH,WRAP));
        helpView.addView(sc,new LinearLayout.LayoutParams(MATCH,0,1));
        fillHelp("");
        paneBody.getChildAt(0).setVisibility(GONE);helpView.setVisibility(VISIBLE);
        helpButton.setActive(true);
    }
    private void closeHelp(){
        if(helpSearch!=null){android.view.inputmethod.InputMethodManager im=(android.view.inputmethod.InputMethodManager)game.getSystemService(android.content.Context.INPUT_METHOD_SERVICE);
            if(im!=null)im.hideSoftInputFromWindow(helpSearch.getWindowToken(),0);}
        helpView.setVisibility(GONE);paneBody.getChildAt(0).setVisibility(VISIBLE);helpButton.setActive(false);
    }
    /** The topics that answer what was typed (all of them for nothing typed), best first. */
    private void fillHelp(String query){
        if(helpList==null)return;
        helpList.removeAllViews();
        List<ZaxGuia.Topic> found=ZaxGuia.search(query);
        if(found.isEmpty()){
            TextView none=text(L("No encontré eso. Prueba con otras palabras (por ejemplo «botones», «red», «resolución»), o cuéntamelo en «Reporte».",
                    "I didn't find that. Try other words (for example «buttons», «network», «resolution»), or tell me about it in «Report»."),14,SAGE);
            helpList.addView(none,new LinearLayout.LayoutParams(MATCH,WRAP));return;
        }
        for(ZaxGuia.Topic tp:found){
            LinearLayout r=new LinearLayout(game);r.setOrientation(LinearLayout.VERTICAL);r.setBackground(surface(false));r.setClickable(true);
            r.setPadding(dp(12),dp(6),dp(10),dp(6));
            TextView a=text(tp.title(),15,IVORY);a.setTypeface(Typeface.create("sans-serif-condensed",Typeface.BOLD));
            TextView b=text(tp.summary(),12,SAGE);b.setMaxLines(2);b.setEllipsize(android.text.TextUtils.TruncateAt.END);
            r.addView(a,new LinearLayout.LayoutParams(MATCH,WRAP));r.addView(b,new LinearLayout.LayoutParams(MATCH,WRAP));
            r.setOnClickListener(v->{ZaxDeviceSettings.feedback(v);closeHelp();ZaxGuia.start(game,tp);});
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(MATCH,WRAP);lp.bottomMargin=dp(5);
            helpList.addView(r,lp);
        }
    }
    // ───────────── what the guide reads and does ─────────────
    String focusKey(int level){try{return tree.focus(level).key;}catch(RuntimeException e){return "";}}
    boolean editingKey(String key){return editing && key.equals(focusKey(2));}
    String sectionOf(String key){return tree.sectionOf(key);}
    String nameOf(String key){String n=tree.nameOf(key);return n==null?key:ZaxLang.t(n);}
    int pending(){return pendingCount();}
    boolean dialogOpen(){return dialog!=null;}
    void guideSection(String key){int i=tree.sectionIndex(key);if(i>=0 && i!=tree.at(0))guard(false,()->choose(0,i,false));}
    void guideSetting(String key){
        if(focusKey(2).equals(key))return;
        String sec=sectionOf(key);
        if(sec!=null && !sec.equals(focusKey(0)) && pendingCount()>0){guard(false,()->guideSetting(key));return;}
        if(tree.followOutside(key)){closeEditor();position(getWidth(),getHeight());refresh();}
    }
    void guideOpen(String key){guideSetting(key);if(focusKey(2).equals(key)&&!editing)choose(2,tree.at(2),true);}
    // ───────────── (0.0.5c, Zax: «navegación por el mando en la interfaz») the menu driven with the controller ─────────────
    private static final class PadItem{final View view;final int group,index;final Control control,main;
        PadItem(View v,int g,int i,Control c,Control m){view=v;group=g;index=i;control=c;main=m;}}
    private final List<PadItem> padItems=new java.util.ArrayList<>();
    private int padAt=-1,dialogAt=2;private View padView;private boolean padActive,padReading;
    private final boolean[] padBefore=new boolean[8];private final long[] padNext=new long[8];
    private final android.graphics.Paint padRing=new android.graphics.Paint();
    private final Runnable padLoop=new Runnable(){public void run(){if(showing()){padTick();postDelayed(this,40);}}};
    private void padStart(){
        if(!padReading && ZaxMandos.motorListo()){padReading=true;ZaxMandos.probar(true);}
        removeCallbacks(padLoop);postDelayed(padLoop,40);
    }
    private void padStop(){removeCallbacks(padLoop);if(padReading){padReading=false;ZaxMandos.probar(false);}padActive=false;padView=null;}
    /** The controller's buttons as directions and answers: 0 up, 1 down, 2 left, 3 right, 4 confirm, 5 back, 6 previous
     *  section, 7 next section; each with its repeat while held (the arrows and the shoulders). */
    private void padTick(){
        float[] v=ZaxMandos.vivo();
        if(v==null||v[0]==0)return;
        int fam=ZaxMandos.familia(game,v);
        float lx=v[34],ly=v[35];  // the left stick as the game gets it (dead zone applied)
        boolean[] now={v[2+ZaxMandos.ARRIBA]>.5f||ly<-.6f,v[2+ZaxMandos.ABAJO]>.5f||ly>.6f,v[2+ZaxMandos.IZQUIERDA]>.5f||lx<-.6f,
                v[2+ZaxMandos.DERECHA]>.5f||lx>.6f,v[2+ZaxMandos.confirmar(fam)]>.5f,v[2+ZaxMandos.volver(fam)]>.5f,
                v[2+ZaxMandos.HOMBRO_IZQ]>.5f,v[2+ZaxMandos.HOMBRO_DER]>.5f};
        boolean help=v[2+ZaxMandos.NORTE]>.5f,apply=v[2+ZaxMandos.OESTE]>.5f||v[2+ZaxMandos.INICIO]>.5f;
        long t=android.os.SystemClock.uptimeMillis();
        for(int i=0;i<8;i++){
            boolean edge=now[i]&&!padBefore[i],repeat=now[i]&&padBefore[i]&&(i<4||i>5)&&t>=padNext[i];
            if(edge)padNext[i]=t+380;else if(repeat)padNext[i]=t+110;
            padBefore[i]=now[i];
            if(edge||repeat)padPress(i);
        }
        if(help&&!helpBefore)toggleHelp();helpBefore=help;
        if(apply&&!applyBefore&&dialog==null&&pendingCount()>0)applyPending(null);applyBefore=apply;
    }
    private boolean helpBefore,applyBefore;
    private void padPress(int b){
        // (0.0.5c review) a notice or a report over the menu takes the controller: confirm is «Entendí», back closes it;
        // nothing reaches the menu under it, which cannot be seen
        if(ZaxAvisoCalidad.abierto(game)){if(b==4)ZaxAvisoCalidad.entender(game);else if(b==5)ZaxAvisoCalidad.cerrar(game);return;}
        if(ZaxReporte.abierto(game)){if(b==5)ZaxReporte.cerrar(game);return;}
        if(ZaxPregunta.abierta(game)){if(b==4)ZaxPregunta.confirmar(game);else if(b==5)ZaxPregunta.cerrar(game);return;}  // (427)
        padActive=true;
        if(dialog!=null){padDialog(b);invalidate();return;}
        if(b==5){leave();invalidate();return;}
        if(editing){padEditor(b);invalidate();return;}
        if(helpView.getVisibility()==VISIBLE){padHelp(b);invalidate();return;}
        if(b==6||b==7){wheels[0].step(b==6?-1:1);padAt=-1;post(this::padFocus);return;}
        if(padItems.isEmpty())return;
        if(padAt<0||padAt>=padItems.size()||padItems.get(padAt).view.getParent()==null)padFocus();
        PadItem it=padItems.get(Math.max(0,padAt));
        switch(b){
            case 0:case 1:{
                int to=Math.max(0,Math.min(padItems.size()-1,padAt+(b==0?-1:1)));
                PadItem n=padItems.get(to);
                if(n.control==null){
                    padAt=to;
                    if(tree.at(1)!=n.group||tree.at(2)!=n.index){final int g=n.group,i=n.index;pick(g,i,false);post(this::padFocus);return;}
                }else padAt=to;
                break;}
            case 2:case 3:{
                int by=b==2?-1:1;
                Control c=it.control!=null?it.control:it.main;
                if(c==null)break;
                if(c.kind==Control.COLOR){padColor(c,by);break;}
                if(c.kind==Control.TOOL){if(by>0)c.run.run();break;}
                stepControl(c,by);break;}
            case 4:{
                if(it.control==null){it.view.performClick();break;}
                Control c=it.control;
                if(c.kind==Control.TOOL)c.run.run();
                else if(c.kind==Control.TOGGLE)stepControl(c,1);
                else if(c.kind==Control.COLOR)choose(2,tree.at(2),true);
                break;}
        }
        padView=padAt>=0&&padAt<padItems.size()?padItems.get(padAt).view:null;
        if(padView!=null)padView.requestRectangleOnScreen(new android.graphics.Rect(0,0,padView.getWidth(),padView.getHeight()),false);
        invalidate();
    }
    /** After the list is drawn again: the focus on the chosen setting's row (or the same sub-row as before). */
    private void padFocus(){
        int keep=padAt;
        if(keep>=0&&keep<padItems.size()&&padItems.get(keep).control!=null&&padItems.get(keep).view.getParent()!=null){padView=padItems.get(keep).view;invalidate();return;}
        padAt=-1;
        for(int i=0;i<padItems.size();i++){PadItem p=padItems.get(i);if(p.control==null&&p.group==tree.at(1)&&p.index==tree.at(2)){padAt=i;break;}}
        if(padAt<0&&!padItems.isEmpty())padAt=0;
        padView=padAt>=0?padItems.get(padAt).view:null;invalidate();
    }
    private void padColor(Control c,int by){
        int at=0;for(int i=0;i<Control.SWATCHES.length;i++)if(Control.SWATCHES[i]==c.value)at=i;
        int to=(at+by+Control.SWATCHES.length)%Control.SWATCHES.length,prev=c.value,sw=Control.SWATCHES[to];
        String label=pendingLabel(c),key=pendingKey(c);
        c.paint.accept(sw);record(()->c.paint.accept(prev));notePending(key,label,Control.colorName(prev),Control.colorName(sw));
        post(this::refresh);
    }
    private void padDialog(int b){
        ViewGroup buttons=findButtons(dialog);
        if(buttons==null)return;
        if(b==2)dialogAt=Math.max(0,dialogAt-1);
        else if(b==3)dialogAt=Math.min(buttons.getChildCount()-1,dialogAt+1);
        else if(b==4){buttons.getChildAt(dialogAt).performClick();dialogAt=2;padView=null;return;}
        else if(b==5){closeDialog();return;}
        padView=buttons.getChildAt(dialogAt);
    }
    private ViewGroup findButtons(View v){
        if(v instanceof LinearLayout && ((LinearLayout)v).getChildCount()==3 && ((LinearLayout)v).getChildAt(0) instanceof Button)return (ViewGroup)v;
        if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++){ViewGroup f=findButtons(((ViewGroup)v).getChildAt(i));if(f!=null)return f;}
        return null;
    }
    /** A setting's page: the arrows move between its controls as Android's own focus does; left and right move a bar or a
     *  choice; confirm presses. */
    private void padEditor(int b){
        View f=editContents.findFocus();
        if(f==null){View first=firstFocusable(editContents);if(first!=null){first.requestFocus();padView=first;}return;}
        int key=b==0?KeyEvent.KEYCODE_DPAD_UP:b==1?KeyEvent.KEYCODE_DPAD_DOWN:b==2?KeyEvent.KEYCODE_DPAD_LEFT:b==3?KeyEvent.KEYCODE_DPAD_RIGHT:-1;
        if(b==4){f.performClick();padView=f;return;}
        if(key<0)return;
        if((b==2||b==3)&&f instanceof SeekBar){f.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN,key));f.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP,key));padView=f;return;}
        View n=f.focusSearch(b==0?View.FOCUS_UP:b==1?View.FOCUS_DOWN:b==2?View.FOCUS_LEFT:View.FOCUS_RIGHT);
        if(n!=null&&isDescendant(editor,n)){n.requestFocus();padView=n;n.requestRectangleOnScreen(new android.graphics.Rect(0,0,n.getWidth(),n.getHeight()),false);}
    }
    private View firstFocusable(View v){
        if(v.isFocusable()&&v.isShown())return v;
        if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++){View f=firstFocusable(((ViewGroup)v).getChildAt(i));if(f!=null)return f;}
        return null;
    }
    private static boolean isDescendant(View parent,View v){
        for(android.view.ViewParent p=v.getParent();p!=null;p=p.getParent())if(p==parent)return true;
        return false;
    }
    private int helpAt;
    private void padHelp(int b){
        if(helpList==null||helpList.getChildCount()==0)return;
        if(b==0)helpAt=Math.max(0,helpAt-1);
        else if(b==1)helpAt=Math.min(helpList.getChildCount()-1,helpAt+1);
        else if(b==4){helpList.getChildAt(helpAt).performClick();padView=null;return;}
        padView=helpList.getChildAt(helpAt);
        padView.requestRectangleOnScreen(new android.graphics.Rect(0,0,padView.getWidth(),padView.getHeight()),false);
    }
    @Override protected void dispatchDraw(android.graphics.Canvas c){
        super.dispatchDraw(c);
        if(!padActive||padView==null||!padView.isShown())return;
        int[] me=new int[2],at=new int[2];getLocationInWindow(me);padView.getLocationInWindow(at);
        float x=at[0]-me[0],y=at[1]-me[1],k=dp(2);
        padRing.setStyle(android.graphics.Paint.Style.STROKE);padRing.setStrokeWidth(k*1.5f);padRing.setColor(0xffffffff);
        c.drawRect(x-k,y-k,x+padView.getWidth()+k,y+padView.getHeight()+k,padRing);
    }
    @Override public boolean onInterceptTouchEvent(MotionEvent e){if(e.getActionMasked()==MotionEvent.ACTION_DOWN&&padActive){padActive=false;invalidate();}return false;}
    private void renderEditor(){
        renderEditorRows();
        veil();
    }
    /** (0.2.0-beta 137, Zax: «opciones como esa que no tengan todo lleno de negro, tapan la visibilidad; que sea como
     *  mencioné, y aplica para todos») A settings page as the menu's rows: no black over the whole page, each row its own
     *  dark band fading at its ends (ZaxMenuSurface), the game seen between them; the texts with a shadow. */
    private void veil(){
        for(int i=0;i<editContents.getChildCount();i++){
            View v=editContents.getChildAt(i);
            shade(v);  // (138: the page is painted whole (ZaxPageFade); its texts keep a soft shadow)
        }
    }
    private void shade(View v){
        if(v instanceof TextView)((TextView)v).setShadowLayer(dp(2),0,dp(1),0xcc000000);
        if(v instanceof ViewGroup)for(int i=0;i<((ViewGroup)v).getChildCount();i++)shade(((ViewGroup)v).getChildAt(i));
    }
    private void renderEditorRows(){
        refreshValue();stopNetwork();editContents.removeAllViews();
        ZaxMenuTree.Entry e=tree.focus(2);
        boolean resolution=themedPage();
        int ink=resolution?menuTheme.foreground:IVORY;
        editor.setBackground(new ZaxPageFade());  // (137: no page of black; the rows have their veil: veil())
        TextView name=text(ZaxLang.t(isShadows(e.key)?"Sombras":e.name),17,ink);name.setTypeface(Typeface.DEFAULT,Typeface.BOLD);  // (0.4.65c: Sombras' three rows, one page)
        name.setCompoundDrawablesRelative(ZaxMenuArt.of(game,isShadows(e.key)?"shadow_group":e.art,e.icon,ink,dp(18)),null,null,null);name.setCompoundDrawablePadding(dp(5));
        LinearLayout heading=new LinearLayout(game);heading.setGravity(Gravity.CENTER_VERTICAL);heading.setBackground(surface(true));  // (137: the same veiled band on every page)
        name.setPadding(dp(6),0,0,0);heading.addView(name,new LinearLayout.LayoutParams(0,MATCH,1));
        editorUndo=action("Deshacer","undo",()->{if(!history.isEmpty())history.pop().run();syncUndo();renderEditor();});
        heading.addView(editorUndo,new LinearLayout.LayoutParams(WRAP,MATCH));syncUndo();
        Button back=action("Volver","close",this::closeEditor);heading.addView(back,new LinearLayout.LayoutParams(WRAP,MATCH));
        editContents.addView(heading,new LinearLayout.LayoutParams(MATCH,dp(42)));
        if(resolution){
            for(Button button:new Button[]{editorUndo,back}){
                button.setTextColor(ink);
                button.setCompoundDrawableTintList(ColorStateList.valueOf(ink));
                button.setBackground(new android.graphics.drawable.RippleDrawable(ColorStateList.valueOf(menuTheme.ripple),null,
                    new android.graphics.drawable.ColorDrawable(Color.WHITE)));
            }
        }
        TextView detail=text(e.detail,13,resolution?menuTheme.secondary:SAGE);
        detail.setText(ZaxIconText.spans(game,ZaxLang.t(e.detail),detail.getLineHeight()));  // (0.4.46: {name}, the port's buttons; 0.4.65b: English first)
        LinearLayout.LayoutParams description=new LinearLayout.LayoutParams(MATCH,WRAP);
        description.setMargins(0,dp(6),0,dp(8));editContents.addView(detail,description);
        if(ZaxDeviceSettings.handles(e.key)){
            if(ZaxDeviceSettings.binary(e.key)){
                toggle(e.name,()->ZaxDeviceSettings.get(game,e.key),v->ZaxDeviceSettings.set(game,e.key,v));
            } else {
                int current=ZaxDeviceSettings.get(game,e.key);
                if(probed!=null){
                    int[] values=ZaxDeviceSettings.choices(game,e.key);String[] labels=new String[values.length];int at=-1;
                    for(int i=0;i<values.length;i++){labels[i]=ZaxDeviceSettings.label(e.key,values[i]);if(values[i]==current)at=i;}
                    Control c=new Control(Control.CHOICE,e.name);c.labels=labels;c.selected=at;
                    c.choose=i->ZaxDeviceSettings.set(game,e.key,values[i]);probed.add(c);return;
                }
                for(int value:ZaxDeviceSettings.choices(game,e.key)){
                    String title=ZaxDeviceSettings.label(e.key,value);
                    Button choice=action(title,value==current?"confirm":e.icon,()->{
                        int before=ZaxDeviceSettings.get(game,e.key);
                        if(before!=value && ZaxDeviceSettings.set(game,e.key,value)){
                            record(()->ZaxDeviceSettings.set(game,e.key,before));burst(2);renderEditor();
                        }
                    });
                    choice.setSelected(value==current);
                    choice.setContentDescription(title+(value==current?", seleccionado":""));
                    choice.setMinimumHeight(dp(44));editContents.addView(choice,new LinearLayout.LayoutParams(MATCH,WRAP));
                }
            }
            return;
        }
        if(functionEditor(e))return;  // (0.4.46: Menú › Funciones)
        // (0.2.0-beta 96) «Tipo de control» and «Mandos» (ZaxControlPages)
        if(ZaxControlPages.handles(e.key)){ZaxControlPages.page(e.key,controlKit());return;}
        switch(e.key){
        case "vsync":vsyncEditor();return;
        case "quality_profile":qualityBar();return;
        case "original_panel":toggle(e.name,()->game.panelOriginalVisible()?1:0,n->game.mostrarPanelOriginal(n==1));return;
        case "render_scale":resolutionEditor();return;
        case "dynamic_scale":dynamicEditor();return;
        case "log_detail":case "net_sync":{  // (135) the detailed log; the wait for a stalled player: their switches, live
            final String k=e.key;
            if(nativeRead(k)<0){unavailable();return;}
            toggle(e.name,()->nativeRead(k),n->nativeWrite(k,n));return;}
        case "steady":  // (0.2.0-beta 97) the engine's steady pacing: its switch, live
            if(nativeRead("steady")<0){unavailable();return;}
            toggle(e.name,()->nativeRead("steady"),n->nativeWrite("steady",n));return;
        case "edge_rebuild":  // (0.2.0-beta) the top screen's reconstruction: its switch, live at the next picture
            toggle(e.name,()->ZaxRender.read("edge_rebuild"),n->ZaxRender.write("edge_rebuild",n));return;
        case "edge_smooth":  // (0.4.52) the engine's own edge smoothing: its switch, live at the next picture
            toggle(e.name,()->ZaxRender.read("edge_smooth"),n->ZaxRender.write("edge_smooth",n));return;
        case "menu_edge":choices(EDGES,edge,n->{setEdge(n);return true;});return;
        case "drink_walk":  // (171) moving while drinking: its own switch (the engine's qol_drink_walk and its legs)
            if(nativeRead("drink_walk")<0){unavailable();return;}
            toggle(e.name,()->nativeRead("drink_walk")==1?1:0,n->{nativeWrite("drink_walk",n);nativeWrite("drink_legs",n);});return;
        case "monster_health_bar":  // (171, Zax: «la barra de vida de los monstruos… con su interruptor»)
            if(nativeRead("monster_health_bar")<0){unavailable();return;}
            toggle(e.name,()->nativeRead("monster_health_bar")==1?1:0,n->nativeWrite("monster_health_bar",n));return;
        case "fp_fov":case "fp_return":{  // (0.0.7 prueba 419)
            final String k=e.key;final int v=nativeRead(k);
            if(v<0){unavailable();return;}
            choices(k.equals("fp_fov")?FP_FOV:FP_RETURN,Math.max(0,Math.min(2,v)),n->nativeWrite(k,n));
            fpReset(k);return;}
        case "fp_shake":case "fp_eye":{
            final String k=e.key;final int v=nativeRead(k);
            if(v<0){unavailable();return;}
            range(e.name,v,0,100,0,n->nativeWrite(k,n),(a,b)->record(()->nativeWrite(k,a)));
            fpReset(k);return;}
        case "fp_free":case "fp_lock_third":{
            final String k=e.key;
            if(nativeRead(k)<0){unavailable();return;}
            toggle(e.name,()->nativeRead(k),n->nativeWrite(k,n));
            fpReset(k);return;}
        case "lock_mode":  // (171, Zax: «fijar objetivo… un ajuste propio en adicionales»)
            choices(new String[]{"Del port","Clásico: pulso de L"},ZaxMod.lockClassic(game)?1:0,n->{ZaxMod.lockClassic(game,n==1);return true;});return;
        case "voice_chat":{
            // (0.4.72, Zax: «chat de voz», choice B) the room's voice: its switch, and while it is on the voices' volume and
            // the microphone's sensitivity (ZaxVoz, zax_voz.cpp)
            toggle(e.name,()->ZaxVoz.enabled(game)?1:0,n->{
                ZaxVoz.setEnabled(game,n==1);
                editContents.post(()->{if(editing && tree.focus(2)==e)renderEditor();});
            });
            if(!ZaxVoz.enabled(game)){
                editContents.addView(text("Desactivado: no se envía ni se recibe voz.",14,DIM));
                return;
            }
            editContents.addView(text("Volumen de voces",15,IVORY));
            range("Volumen de voces",ZaxVoz.volume(game),0,100,v->{ZaxVoz.setVolume(game,v);return true;},
                  (before,after)->record(()->ZaxVoz.setVolume(game,before)),v->v+" %");
            // (171, Zax: «que el audio del juego baje a un 50 % cuando se ocupe el chat de voz, para que no interrumpa»)
            editContents.addView(text("Volumen del juego mientras alguien habla",15,IVORY));
            range("Volumen del juego mientras alguien habla",ZaxVoz.duck(game),0,100,v->{ZaxVoz.setDuck(game,v);return true;},
                  (before,after)->record(()->ZaxVoz.setDuck(game,before)),v->v>=100?ZaxLang.t("Sin bajar"):v+" %");
            editContents.addView(text("El sonido del juego baja a esa parte mientras alguien habla, tú también, y vuelve solo al callar. 100 lo deja como está.",14,DIM));
            editContents.addView(text("Sensibilidad del micro",15,IVORY));
            range("Sensibilidad del micro",ZaxVoz.sensitivity(game),0,100,v->{ZaxVoz.setSensitivity(game,v);return true;},
                  (before,after)->record(()->ZaxVoz.setSensitivity(game,before)),
                  v->ZaxLang.t(v<34?"Baja":v<67?"Media":"Alta")+" · "+v+" %");
            if(!ZaxVoz.micAllowed(game)){
                editContents.addView(text("Sin permiso del micrófono: oyes a la sala, pero no te oye.",14,DIM));
                tool("Dar permiso del micrófono","chat",()->ZaxVoz.askMic(game));
            }
            editContents.addView(text("Tu voz sale solo cuando hablas; un toque en «Micro abierto», sobre el juego, la silencia. Más sensibilidad capta voces suaves, y también el ruido. Se oyen entre jugadores de MH4U-Project Zax en la misma sala. Mejor con audífonos.",14,DIM));
            return;
        }
        case "fps_limit":frameRate();return;
        case "bloom":{
            // (0.4.40) One bar, Zax's: 0 no glow at all, 100 a strong one. Above 0 the port's glow (steady at any resolution)
            // at that strength, and under it the game's own as a choice (it can shimmer above 1x).
            int level=bloomLevel();
            if(level<0){unavailable();return;}
            if(ZaxRender.read("glow_radius")<0){  // (beta 0.1.0: an engine without the port's glow: the game's own, on or off)
                toggle(e.name,()->nativeRead("bloom"),n->{nativeWrite("bloom",n);refreshValue();});
                editContents.addView(text("El resplandor del propio juego, como en la consola: lo claro (cielo, fuego, piedra al sol) brilla a su alrededor.",14,DIM));
                return;
            }
            // (0.2.0-beta 135, Zax: «resplandor tiene su interruptor, recuerda») its own switch first, as the other effects:
            // off, no glow at all; on, its bar at the strength it had (kept while it is off), and the game's own as before
            final android.content.SharedPreferences radial=game.getSharedPreferences("radial",0);
            toggle(e.name,()->bloomLevel()>0?1:0,n->{
                int before=bloomLevel();
                if(n==1)applyBloom(Math.max(1,Math.min(100,radial.getInt("bloom_level",50))));
                else{if(before>0)radial.edit().putInt("bloom_level",before).apply();applyBloom(0);}
                record(()->applyBloom(before));
                refreshValue();
                editContents.post(()->{if(editing && tree.focus(2)==e)renderEditor();});
            });
            if(level==0){
                editContents.addView(text("Desactivado: la escena se dibuja sin resplandor. Actívalo para ver su barra.",14,DIM));
                return;
            }
            range("Intensidad del resplandor",level,1,100,v->{radial.edit().putInt("bloom_level",v).apply();return applyBloom(v);},
                  (before,after)->record(()->applyBloom(before)),v->v+" %");
            editContents.addView(text("100 es un resplandor muy intenso. Lo claro (cielo, fuego, piedra al sol) ilumina lo que tiene alrededor sin pasar a blanco, igual a cualquier resolución.",14,DIM));
            {
                toggle("Incluir el resplandor original del juego",()->nativeRead("bloom"),n->{
                    game.getSharedPreferences("radial",0).edit().putBoolean("bloom_original",n==1).apply();
                    nativeWrite("bloom",n);refreshValue();
                });
                editContents.addView(text("El de la consola. A resolución alta puede titilar o dejar píxeles raros: si los ves, desactívalo y la barra sigue dando el del port.",14,DIM));
            }
            return;
        }
        case "depth_of_field":case "motion_blur":{
            // One switch: the game's own effect, and with it the engine's (its glow, its depth of field), which the
            // bar grades; the bar only while the switch is on. (0.4.32: before, two switches and a bar.)
            int on=nativeRead(e.key);
            if(on<0){unavailable();return;}
            toggle(e.name,()->nativeRead(e.key),n->{
                nativeWrite(e.key,n);
                editContents.post(()->{if(editing && tree.focus(2)==e)renderEditor();});
            });
            if(on==0){
                editContents.addView(text("Desactivado: la escena se dibuja sin este efecto. Actívalo para ver su barra.",14,DIM));
                return;
            }
            if(e.key.equals("motion_blur")){
                final String key="motion_blur_strength";
                int level=nativeRead(key);
                if(level<0){editContents.addView(text("El motor de esta versión no tiene esta barra.",14,DIM));return;}
                range("Largo de la estela",level,0,100,v->nativeWrite(key,v),(before,after)->record(()->nativeWrite(key,before)),
                      v->v==50?"100 % · como el juego":(v*2)+" % del juego");
                editContents.addView(text("La estela que deja lo que se mueve rápido. 0 la quita sin apagar el efecto.",14,DIM));
                return;
            }
            final boolean glow=false;
            final String key="blur_radius";
            int level=ZaxRender.read(key);
            if(level<0){editContents.addView(text("El motor de esta versión no tiene esta barra.",14,DIM));return;}
            range(glow?"Intensidad del resplandor":"Intensidad del desenfoque",level,0,100,v->ZaxRender.write(key,v),
                  (before,after)->record(()->ZaxRender.write(key,before)),v->v==0?"0 % · solo el del juego":v+" %");
            editContents.addView(text(glow?"Lo claro (cielo, fuego, piedra al sol) ilumina lo que tiene alrededor; nada pasa a blanco.":
                    "Suaviza lo plano y lejano y deja nítido lo que tiene cuerpo.",14,DIM));
            return;
        }
        case "sharpness":{
            int n=nativeRead(e.key);
            if(n<0){unavailable();return;}
            if(nativeRead("smooth_scale")==0){editContents.addView(text("El escalado nítido ya aplica la máxima definición. Activa Escalado suave para graduarla.",14,DIM));return;}
            nativeRange(e,n,0,100,false);return;
        }
        case "facet_style":case "depth_focus":{
            int depth=ZaxRender.read(e.key);
            if(depth<0){unavailable();return;}
            // Each effect has its own switch. Off writes zero, so the engine skips the pass; the bar and its
            // options are only offered while the effect is on, and the last level is kept for the next time.
            final String memory="nivel_"+e.key;
            final android.content.SharedPreferences store=game.getSharedPreferences("radial",0);
            final int fallback=e.key.equals("depth_focus")?50:100;
            toggle(e.name,()->{int now=ZaxRender.read(e.key);return now<0?-1:now>0?1:0;},on->{
                int now=ZaxRender.read(e.key);
                if(now<0)return;
                if(on==1 && now==0)ZaxRender.write(e.key,Math.max(1,Math.min(100,store.getInt(memory,fallback))));
                else if(on==0 && now>0){store.edit().putInt(memory,now).apply();ZaxRender.write(e.key,0);}
                editContents.post(()->{if(editing && tree.focus(2)==e)renderEditor();});
            });
            if(e.key.equals("depth_focus")){
                // (0.2.0-beta 135, Zax: «3D con giroscopio para los que tengan y acelerómetro para los que no tengan») as
                // ZaxTilt chooses it since 0.4.32: the gyroscope's rotation where the phone has one, gravity from the
                // accelerometer where it does not; the page says which this phone uses
                android.hardware.SensorManager sm=(android.hardware.SensorManager)game.getSystemService(android.content.Context.SENSOR_SERVICE);
                boolean giro=sm!=null && sm.getDefaultSensor(android.hardware.Sensor.TYPE_GYROSCOPE)!=null;
                boolean acel=sm!=null && sm.getDefaultSensor(android.hardware.Sensor.TYPE_ACCELEROMETER)!=null;
                editContents.addView(text(giro?"Sensor: el giroscopio de este teléfono.":
                        acel?"Sensor: el acelerómetro (este teléfono no tiene giroscopio). Sigue la inclinación del teléfono; el giro en plano no se nota.":
                        "Este teléfono no tiene giroscopio ni acelerómetro: el relieve no puede seguir la inclinación.",14,DIM));
            }
            if(depth==0){
                editContents.addView(text("Desactivado: la escena se dibuja sin este efecto. Actívalo para ver su barra y sus opciones.",14,DIM));
                return;
            }
            range(e.name,depth,1,100,0,v->ZaxRender.write(e.key,v),(before,after)->{
                store.edit().putInt(memory,after).apply();
                record(()->ZaxRender.write(e.key,before));
            });
            if(e.key.equals("depth_focus")){
                int tier=ZaxRender.read("depth_tier");
                String[] tiers={"Gama baja","Gama media","Gama alta"};
                if(tier>=0 && tier<tiers.length){
                    for(int i=0;i<tiers.length;i++){
                        final int level=i;
                        tool((i==tier?"✓ ":"")+tiers[i],"stereo",()->{
                            if(ZaxRender.write("depth_tier",level)){
                                record(()->ZaxRender.write("depth_tier",tier));
                                renderEditor();
                            }
                        });
                    }
                }
            }
            return;
        }
        case "carreraModo":case "carreraEnganche":case "carreraUmbral":case "engancheUmbral":
        case "camaraX":case "camaraY":case "camaraZona":movement(e.key);return;
        case "capture_scene":tool("Guardar PNG",e.icon,()->{
            dismiss(); game.getWindow().getDecorView().postOnAnimation(()->ZaxGameCapture.take(game));});return;
        case "capture_controls":toggle(e.name,()->ZaxGameCapture.include(game)?1:0,
            v->ZaxGameCapture.setInclude(game,v==1));return;
        case "network":networkValue=text("",15,IVORY);editContents.addView(networkValue);watchNetwork();return;
        case "attacks":attacksPage();return;   // (0.2.0-beta 122)
        case "live_buttons":{
            // (0.2.0-beta) «Botones vivos», as the first sheet's «En Controles» lists them: the switch, how much they
            // move and the charge's vibration. The keys read these every twentieth of a second: no restart.
            final android.content.SharedPreferences vivos=game.getSharedPreferences("radial",0);
            toggle(e.name,()->ZaxMotorControls.liveButtons(game)?1:0,v->vivos.edit().putBoolean("liveButtons",v==1).apply());
            segmented("Animaciones",new String[]{"Completas","Suaves","Ninguna"},ZaxMotorControls.liveMotion(game),
                i->{vivos.edit().putInt("liveMotion",i).apply();return true;});
            titledToggle("Vibración en la carga",()->ZaxMotorControls.chargeHaptics(game)?1:0,
                v->vivos.edit().putBoolean("chargeHaptics",v==1).apply());
            // (Zax) the shot key as a stick, and the bowguns' sight guide: each with its switch, off as before
            titledToggle("Apuntar arrastrando el disparo",()->ZaxMotorControls.aimDrag(game)?1:0,
                v->vivos.edit().putBoolean("aimDrag",v==1).apply());
            note("Arco y ballestas: mantén el botón de disparo y arrástralo como una palanca; al soltarlo vuelve a su sitio. Solo se mueve el botón: para que apunte, enciende «Apuntado libre». Apagado, el botón es el de siempre.");
            // (148, Zax: «cuando precargues el mod lo probaré con interruptor») the free aim, in the engine
            titledToggle("Apuntado libre",()->ZaxMotorControls.freeAim(game)?1:0,
                v->vivos.edit().putBoolean("freeAim",v==1).apply());
            note("Con «Apuntar arrastrando el disparo»: fuera de la mira, arrastrar el botón de disparo gira al cazador entero con su disparo, y la cámara gira con él: arma y vista van siempre juntas. Hacia arriba o hacia abajo, la vista se inclina hacia donde va el dedo. Empieza fino y acelera si lo mantienes. En la mira mueve la mira, también hacia donde va el dedo. Apagado, arrastrar el botón no apunta.");
            // (148, Zax: «con arco hay una acción para regresar hacia atrás») the bow's step back
            titledToggle("Paso atrás del arco",()->ZaxMotorControls.bowBackstep(game)?1:0,
                v->vivos.edit().putBoolean("bowBackstep",v==1).apply());
            note("Con el arco fuera y la palanca suelta, el botón de esquivar cambia a «Paso atrás»: el cazador rueda hacia su espalda y vuelve a mirar hacia donde apuntaba. Apagado, el botón es el de siempre.");
            titledToggle("Línea de apuntado en la mira",()->ZaxMotorControls.aimLine(game)?1:0,
                v->vivos.edit().putBoolean("aimLine",v==1).apply());
            note("Ballestas: en la mira, una línea de puntos va del cazador al centro de la mira.");
            note("El nivel de la carga, el modo del arma, sus medidores y sus cuentas (frascos, proyectiles, balas, extractos) se leen del propio juego, y un botón brilla cuando su acción fuerte está lista. Con un motor anterior no se leen: el nivel de la carga se cuenta por el tiempo que mantienes el botón, al ritmo del juego, y lo demás queda como siempre.");
            return;
        }
        case "clean_view":
            toggle(e.name, () -> ZaxMotorControls.cleanView(game) ? 0 : 1, v -> {
                game.getSharedPreferences("radial", 0).edit().putBoolean("cleanView", v == 0).apply();
                ZaxMotorControls.syncVisibility(game, showing());
            });
            return;
        case "stick_mode":case "dead_zone":joystick(e.key);return;
        case "shadow_scale":case "shadow_edges":  // (0.4.65c: Sombras' three rows open the same page)
        case "shadows":{
            // (0.4.40) One bar, Zax's: 0 no shadows (the shadow maps are not drawn either: less work), 50 the game's own;
            // (0.4.64, Zax: «negro intenso ... de ahí bajar intensidad») above 50 what is in a shadow darkens, black at 100.
            // (0.4.65, Zax approved the proposal: «así que sea el apartado de sombras», docs/propuestas/2026-11-27-sombras-y-
            // carga.png, and «que se independice de la resolución, que haya una barra para verlo en x como mencionas y otro
            // de intensidad») two bars, Intensidad and the shadows' own resolution (x1 to x4, whatever the game's), and the
            // edges as tiles with their icons
            int level=shadowLevel();
            if(level<0){unavailable();return;}
            bar("Intensidad",level,0,100,this::applyShadows,(before,after)->record(()->applyShadows(before)),
                v->v==0?"0 · sin sombras":v==50?"50 · como el juego":v==100?"100 · negro intenso":v<50?v+" · más suaves":v+" · más intensas",
                new String[]{"0 sin sombras","50 como el juego","100 negro intenso"},false);
            note("0 apaga las sombras y ahorra trabajo al teléfono; 50 es como el juego; de 50 a 100 lo que queda en sombra se oscurece hasta el negro intenso, sin trabajo extra.");
            if(level==0)return;
            final int scale=ZaxRender.read("shadow_scale");
            if(scale>=1){
                bar("Resolución de las sombras",scale,1,4,v->ZaxRender.write("shadow_scale",v),
                    (before,after)->record(()->ZaxRender.write("shadow_scale",before)),
                    v->v==1?"×1 · como la consola":"×"+v+" · "+(v*v)+" veces sus texels",new String[]{"×1","×2","×3","×4"},true);
                note("Va aparte de la resolución del juego: con el juego a ×1 las sombras pueden ir a ×4. Cada paso multiplica el trabajo del mapa de sombra (×2 cuatro veces, ×4 dieciséis); como mucho 2048 píxeles por lado.");
            }
            final int edges=ZaxRender.read("shadow_edges");
            if(edges>=0){
                sectionNew("Bordes de la sombra");
                final boolean themed=themedPage();
                final int tileInk=themed?menuTheme.foreground:IVORY,tilePaper=themed?menuTheme.background:0xff000000,
                          tileCard=themed?menuTheme.panel:0xff161616,tileLine=themed?menuTheme.line:0xff2c2c2c,
                          tileDim=themed?menuTheme.secondary:DIM;
                String[] names={"Del juego","Suaves","Muy suaves","Detalladas","Procedural"};
                String[] lines={"como la consola\n1–4 lecturas","degradado\n9 lecturas","degradado amplio\n16 lecturas",
                                "nítidas, fiel al personaje\n1 lectura","como los juegos actuales\n9 lecturas"};
                for(int i=0;i<names.length;i++){names[i]=ZaxLang.t(names[i]);lines[i]=ZaxLang.t(lines[i]);}
                ZaxShadowTiles tiles=new ZaxShadowTiles(game,names,lines,new boolean[]{false,false,false,true,true},
                    ZaxLang.t("NUEVO"),Math.max(0,Math.min(edges,4)),tileInk,tilePaper,tileCard,tileLine,tileDim,i->{
                        boolean ok=ZaxRender.write("shadow_edges",i);
                        if(ok){record(()->ZaxRender.write("shadow_edges",edges));burst(2);editContents.post(this::renderEditor);}
                        return ok;
                    });
                LinearLayout.LayoutParams at=new LinearLayout.LayoutParams(MATCH,WRAP);
                at.setMargins(0,dp(2),0,dp(4));
                editContents.addView(tiles,at);
                note("Del juego, Suaves y Muy suaves quedan como estaban. Detalladas lee un solo texel, sin mezclar: con la resolución de las sombras en ×2 o más, el borde sigue la silueta. Procedural usa un disco de 8 lecturas: nítida donde el pie toca el suelo y más suave lejos de él, igual a cualquier ×.");
            }
            return;
        }
        case "button_scale":case "button_opacity":profileSlider(e.key);return;
        }
        int val=nativeRead(e.key);
        if(val<0){editContents.addView(text("Ajuste no disponible en esta escena.",13,DIM));return;}
        switch(e.key){
        case "fov":nativeRange(e,val,50,200,false);return;
        case "brightness":case "contrast":case "saturation":nativeRange(e,val,0,200,true);return;
        case "volume":case "hud_map_x":case "hud_map_y":case "hud_bars_x":case "hud_bars_y":nativeRange(e,val,0,100,false);return;
        default:
            toggle(e.name, () -> nativeRead(e.key), v -> nativeWrite(e.key, v));
        }
    }

    /** (0.4.40) The Resplandor bar: 0 nothing, else the port's glow (1 where only the game's own is on). -1 unknown. */
    private int bloomLevel(){
        int original=nativeRead("bloom"),glow=ZaxRender.read("glow_radius");
        if(original<0)return -1;
        if(glow<0)return original==1?1:0;  // (beta 0.1.0: an engine without the port's glow, the game's own alone)
        return glow>0?glow:original==1?1:0;
    }
    private boolean applyBloom(int v){
        if(v<=0){
            boolean ok=ZaxRender.write("glow_radius",0);
            if(nativeRead("bloom")!=0)ok=nativeWrite("bloom",0)&&ok;
            return ok;
        }
        boolean ok=ZaxRender.write("glow_radius",v);
        int original=game.getSharedPreferences("radial",0).getBoolean("bloom_original",true)?1:0;
        if(nativeRead("bloom")!=original)ok=nativeWrite("bloom",original)&&ok;
        return ok;
    }
    /** (0.4.40) The Sombras bar: 0 off, else their strength (50 the game's own). -1 unknown. */
    private int shadowLevel(){
        int on=nativeRead("shadows"),strength=ZaxRender.read("shadow_strength");
        if(on<0)return -1;
        if(on==0)return 0;
        return strength<0?50:Math.max(1,strength);
    }
    private boolean applyShadows(int v){
        if(v<=0)return nativeRead("shadows")==0 || nativeWrite("shadows",0);
        boolean ok=ZaxRender.write("shadow_strength",v);
        if(nativeRead("shadows")!=1)ok=nativeWrite("shadows",1)&&ok;
        return ok;
    }

    // ── (0.4.46, Zax approved docs/propuestas/2026-11-24-funciones-menu.png) Menú › Funciones ─────────────────────────
    /** A function's switch: 1 on, 0 off, -1 the engine can't tell here (the three it keeps in mh4u.ini). */
    private int functionRead(String key){
        switch(key){
        case "gather_hold":return ZaxMod.holdGather();
        case "horn_songs":return ZaxMod.hornSongs();
        case "first_person":return ZaxMod.firstPerson();  // (0.0.7 prueba 404)
        case "vitals_bars":return nativeRead("vitals_bars");  // (0.4.59: -1 while the engine can't be asked)
        case "kick":return ZaxMod.portKick(game)?1:0;
        case "wheel":return ZaxMod.portWheel(game)?1:0;
        case "talk_fast":return ZaxMod.fastTalkButton(game)?1:0;
        case "layered_gear":return ZaxMod.layeredOn(game)?1:0;
        case "rare_exchange":return ZaxMod.exchangeOn(game)?1:0;
        case "xx_items":return ZaxModKit.menuOn(game,ZaxModKit.UI_ITEMS_XX)?1:0;  // (0.2.0-beta: «Barra de objetos»)
        case "xx_wheel":return ZaxMod.wheelType(game)==ZaxMod.WHEEL_TYPE_XX?1:0;
        default:return -1;
        }
    }
    private void functionWrite(String key,int v){
        boolean on=v==1;
        switch(key){
        case "gather_hold":ZaxMod.holdGather(on);break;
        case "horn_songs":ZaxMod.hornSongs(on);break;
        case "first_person":ZaxMod.firstPerson(on);break;
        case "vitals_bars":nativeWrite("vitals_bars",on?1:0);break;
        case "kick":ZaxMod.portKick(game,on);break;
        case "wheel":ZaxMod.portWheel(game,on);ZaxMandos.enviar(game);break;  // (0.0.1: the controller's wheel input with it)
        case "talk_fast":ZaxMod.fastTalkButton(game,on);break;
        case "layered_gear":ZaxMod.layeredOn(game,on);break;
        case "rare_exchange":ZaxMod.exchangeOn(game,on);break;
        case "xx_items":ZaxModKit.menuOn(game,ZaxModKit.UI_ITEMS_XX,on);break;
        case "xx_wheel":ZaxMod.wheelType(game,on?ZaxMod.WHEEL_TYPE_XX:0);break;
        default:return;
        }  // (their buttons on the screen follow by themselves: ZaxMotorControls.pollMods)
    }
    /** A function's page: its switch and what opens from it (the screens of the town's buttons, the wheel's items).
     *  False for a key that is not one of them. */
    private boolean functionEditor(ZaxMenuTree.Entry e){
        switch(e.key){
        case "smooth_camera":case "skip_intro":
            editContents.addView(text("Es parte del port: no tiene interruptor.",14,DIM));return true;
        case "gather_hold":case "horn_songs":
            if(functionRead(e.key)<0){unavailable();return true;}
            toggle(e.name,()->functionRead(e.key),v->functionWrite(e.key,v));return true;
        case "kick":case "talk_fast":
            toggle(e.name,()->functionRead(e.key),v->functionWrite(e.key,v));return true;
        case "weapon_sharpness":{  // (135; 171, Zax: «el filo de World se quita para siempre»: the port's own blade, on or off)
            if(nativeRead("sharp_style")<0){unavailable();return true;}
            toggle(e.name,()->nativeRead("sharp_style")==2?1:0,v->{nativeWrite("sharp_style",v==1?2:0);});
            editContents.addView(text("Filo Rise: una barra de filo inspirada en Monster Hunter Rise. Apagado, vuelve el medidor del juego.",13,DIM));
            return true;
        }
        case "quick_menu":  // (135) «Rápidos» at the head of the menu, or not
            toggle(e.name,()->quickOn(game)?1:0,v->{game.getSharedPreferences("radial",0).edit().putBoolean(PREF_QUICK,v==1).apply();
                post(this::rebuildTree);});
            editContents.addView(text("Para fijar un ajuste, mantenlo pulsado en su apartado: le sale una estrella. Caben 8.",13,DIM));
            return true;
        case "xx_items":  // (0.2.0-beta) on and off
            toggle(e.name,()->functionRead(e.key),v->functionWrite(e.key,v));
            return true;
        case "vitals_bars":{  // (0.4.59) on and off, and its look, live in the hunt
            if(functionRead(e.key)<0){unavailable();return true;}
            toggle(e.name,()->functionRead(e.key),v->functionWrite(e.key,v));
            // (0.2.0-beta, Zax: «un menú barra de vida: tipo de barra, tipo de filo») three parts, all live in the hunt
            section("Tipo de barra");
            int style=Math.max(0,Math.min(3,nativeRead("vitals_style")));
            segmented("Vida y estamina",BAR_TYPES,BAR_STYLE_INDEX[style],i->nativeWrite("vitals_style",BAR_STYLE_OF[i]));
            editContents.addView(text("Estilo Rise: barras finas que llenan su recuadro del HUD de borde a borde, con su remate de dos rayas y un triángulo que toma su color al tope; la vida baja al instante y sube poco a poco, como en el juego; toma el color de cada estado (el mismo de Estilo Wilds) y parpadea mientras dure. Estilo Wilds: la vida como hebras verdes que laten, y la estamina como un hilo ámbar; las dos también llenan su recuadro de borde a borde, sin huecos.",13,DIM));
            // (135) the sharpness gauge has its own row now: «Filo del arma»
            // (the same day, Zax: «sin partículas»: the sparks' two switches left with them; 0.2.0-beta 132, Zax: «barra de
            // Wilds: rellena el espacio hasta los márgenes, sin huecos»: Estilo Wilds fills its box as Estilo Rise does, so
            // «La barra se alarga o encoge con tu máximo», the last of «Efectos», left too: it was what left the gap)
            return true;
        }
        case "wheel":{
            // (Zax: «un apartado para asignar los objetos del inventario, y otro para seleccionar el tipo de menú: el
            // integrado es uno y este nuevo es otro; de ahí otro para asignar esto»)
            toggle(e.name,()->functionRead(e.key),v->functionWrite(e.key,v));
            // (135, Zax: «quitamos el XX») one wheel, the port's: no type to choose
            section("Presets");
            String[] presets=new String[ZaxMod.WHEEL_PAGES];
            for(int i=0;i<presets.length;i++)presets[i]=ZaxMod.wheelPresetName(game,i);  // (121: their names)
            segmented("Preset en uso",presets,ZaxMod.wheelPage(game),i->{ZaxMod.wheelPage(game,i);return true;});
            tool("Asignar objetos a los presets","inventory",()->{dismiss();ZaxPanel.showWheel(game,true);});
            // (171, Zax, 6-12: «haz que el menú radial funcione con cosas del cofre sin haber tenido que equiparlo»)
            section("Baúl");
            toggle("Usar objetos del baúl",()->ZaxMod.wheelBox(game)?1:0,v->ZaxMod.wheelBox(game,v==1));
            note("Encendido, un objeto de la rueda que no llevas en la bolsa sale de tu baúl al elegirlo: uno cada vez, a un hueco libre de la bolsa. Apagado, la rueda solo muestra lo que llevas en la bolsa.");
            // (171, Zax: «color del menú radial y pon una barra para que calibre el menú radial»)
            section("Tamaño");
            bar("Tamaño del menú radial",ZaxMod.wheelScale(game),60,140,n->{ZaxMod.wheelScale(game,n);return true;},(b,a)->{},n->n+" %",null,false);
            section("Color del menú radial");
            colorDeRueda(ZaxMod.wheelColor(game),0xff57e389,c->ZaxMod.wheelColor(game,c));
            note("El primero es el verde original. En el cuadro, más claro o más vivo; en la barra, el tono.");
            // (171, Zax: «del menú radial su rayo, el que parece línea, su color poder cambiar también»)
            section("Color del rayo");
            colorDeRueda(ZaxMod.wheelRayColor(game),ZaxMod.wheelColor(game)==0?0xff57e389:ZaxMod.wheelColor(game),c->ZaxMod.wheelRayColor(game,c));
            note("El rayo es la línea que va del centro al objeto elegido. El primero lo deja del color del menú.");
            editContents.addView(text("Un solo panel para todos los tipos: cada preset guarda ocho objetos de tu bolsa o de tu baúl, con su nombre, y el tipo elegido usa el preset en uso. En «Asignar objetos» los editas, copias, rellenas o vacías sin cambiar el de la caza.",13,DIM));
            return true;
        }
        case "layered_gear":
            toggle(e.name,()->functionRead(e.key),v->functionWrite(e.key,v));
            tool("Elegir aspectos","layered_gear",()->{dismiss();ZaxPanel.showLayered(game,true);});return true;
        case "rare_exchange":
            toggle(e.name,()->functionRead(e.key),v->functionWrite(e.key,v));
            tool("Cambiar materiales","rare_exchange",()->{dismiss();ZaxPanel.showExchange(game,true);});return true;
        default:return false;
        }
    }

    /** (171) A colour of the wheel's: eight to tap (the first, `original`, is «as it comes»: 0) and the selector. */
    private void colorDeRueda(int actual,int original,java.util.function.IntConsumer poner){
        // (0.0.5c, Zax: «el color no se puede ajustar directamente en esta nueva forma») its colours, in the row too
        if(probed!=null){probeComplex=true;Control c=new Control(Control.COLOR,probeSection);c.value=actual;c.min=original;c.paint=poner;probed.add(c);return;}
        LinearLayout fila=new LinearLayout(game);
        int[] pre={0,0xffffcd82,0xffff8c28,0xff6eaaff,0xfff06e5a,0xffc896ff,0xff9fe8ff,0xffeeeeee};
        for(int c:pre){
            View v=new View(game);
            android.graphics.drawable.GradientDrawable g=new android.graphics.drawable.GradientDrawable();
            g.setShape(android.graphics.drawable.GradientDrawable.OVAL);g.setColor(c==0?original:c);
            g.setStroke(dp(c==actual?3:1),c==actual?0xffffffff:0xff5a5a60);v.setBackground(g);
            v.setOnClickListener(x->{ZaxDeviceSettings.feedback(x);poner.accept(c);renderEditor();});
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(34),dp(34));lp.setMargins(dp(3),dp(6),dp(3),dp(6));
            fila.addView(v,lp);
        }
        editContents.addView(fila);
        ZaxControlScreen.Selector sel=new ZaxControlScreen.Selector(game,actual==0?original:actual);
        sel.alCambiar=c->poner.accept(0xff000000|c);
        editContents.addView(sel,new LinearLayout.LayoutParams(-1,dp(150)));
    }
    private static final String[] VITALS_STYLES={"Estilo Wilds","Estilo Wilds","Estilo Wilds","Estilo Rise"};  // (Zax: Trenza is «Estilo Wilds»; Brea and Holo are gone)
    // (0.2.0-beta) the page's order: Estilo Rise first; zax_vitals_style of each, and the place of each style
    private static final String[] BAR_TYPES={"Estilo Rise","Estilo Wilds"};
    private static final int[] BAR_STYLE_OF={3,0}, BAR_STYLE_INDEX={1,1,1,0};

    private ZaxControlPages.Kit controlKit(){
        return new ZaxControlPages.Kit(){
            public android.app.Activity game(){return game;}
            public LinearLayout box(){return editContents;}
            public int dp(float n){return ZaxRadial.this.dp(n);}
            public TextView text(String s,int size,int color){return ZaxRadial.this.text(s,size,color);}
            public void note(String s){ZaxRadial.this.note(s);}
            public void section(String s){ZaxRadial.this.section(s);}
            public void tool(String t,String icon,Runnable r){ZaxRadial.this.tool(t,icon,r);}
            public void segmented(String t,String[] l,int sel,java.util.function.IntPredicate set){ZaxRadial.this.segmented(t,l,sel,set);}
            public void toggle(String t,java.util.function.IntSupplier r,java.util.function.IntConsumer w){titledToggle(t,r,w);}
            public void bar(String t,int v,int min,int max,java.util.function.IntPredicate set,java.util.function.IntFunction<String> label){
                ZaxRadial.this.bar(t,v,min,max,set::test,(b,a)->{},label,null,false);
            }
            public void again(){editContents.post(ZaxRadial.this::renderEditor);}
            public void close(){dismiss();}
        };
    }
    private static String toggleLabel(boolean on) {
        return on ? "Activado" : "Desactivado";
    }

    private void toggle(String title, java.util.function.IntSupplier read, java.util.function.IntConsumer write) {
        if(probed!=null){Control c=new Control(Control.TOGGLE,title);c.read=read;c.write=write;probed.add(c);return;}
        int initial = read.getAsInt();
        Switch control = new Switch(game);
        final boolean themed = themedPage();  // (0.4.42: the resolution's page, in the menu's own colours)
        control.setTextColor(themed ? menuTheme.foreground : IVORY);
        control.setTextSize(15);
        control.setGravity(Gravity.CENTER_VERTICAL);
        control.setSwitchMinWidth(dp(48));
        control.setSwitchPadding(dp(8));
        control.setShowText(false);
        int[][] states = {{android.R.attr.state_checked}, {}};
        control.setThumbTintList(new ColorStateList(states, themed ? new int[]{menuTheme.foreground, menuTheme.secondary}
                                                                   : new int[]{0xffffffff, 0xff8a8a8a}));
        control.setTrackTintList(new ColorStateList(states, themed ? new int[]{menuTheme.secondary, menuTheme.line}
                                                                   : new int[]{0xffffffff, 0xff000000}));  // (135, Zax: «los interruptores son blanco y negro, nada de verde o café»)
        displayToggle(control, title, initial);
        control.setOnCheckedChangeListener((button, checked) -> {
            int before = read.getAsInt();
            int requested = checked ? 1 : 0;
            if (before >= 0 && before != requested) write.accept(requested);
            int actual = read.getAsInt();
            if (before >= 0 && actual >= 0 && actual != before) {
                record(() -> write.accept(before));
                burst(2);
            }
            // CompoundButton suppresses recursive change notifications while broadcasting.
            displayToggle(control, title, actual);
            refreshValue();
        });
        editContents.addView(control, new LinearLayout.LayoutParams(MATCH, dp(48)));
    }

    private void displayToggle(Switch control, String title, int value) {
        String label = value < 0 ? "No disponible" : toggleLabel(value == 1);
        control.setChecked(value == 1);
        control.setEnabled(value >= 0);
        control.setText(label);
        if (Build.VERSION.SDK_INT >= 30) {
            control.setContentDescription(title);
            control.setStateDescription(label);
        } else {
            control.setContentDescription(title + ", " + label);
        }
    }
    private void tool(String title,String icon,Runnable callback){
        // (0.0.5c, Zax: «asignar objetos tampoco aparece»: what a page opens, a row under the setting too)
        if(probed!=null){probeComplex=true;Control c=new Control(Control.TOOL,title);c.run=callback;c.icon=icon;probed.add(c);return;}
        Button b=action(title,icon,callback);b.setMinimumHeight(dp(44));
        editContents.addView(b,new LinearLayout.LayoutParams(MATCH,WRAP));
    }
    private interface SetValue{boolean apply(int n);}
    private interface Finish{void apply(int before,int after);}
    private void range(String title,int value,int min,int max,int offset,SetValue set,Finish finish){
        range(title,value,min,max,offset,set,finish," %");
    }
    private void range(String title,int value,int min,int max,int offset,SetValue set,Finish finish,String unit){
        range(title,value,min,max,set,finish,v->(v-offset)+unit);
    }
    private void range(String title,int value,int min,int max,SetValue set,Finish finish,java.util.function.IntFunction<String> label){
        if(probed!=null){Control c=new Control(Control.RANGE,title);c.value=value;c.min=min;c.max=max;c.set=set;c.finish=finish;c.label=label;probed.add(c);return;}
        TextView display=text(label.apply(value),14,IVORY);editContents.addView(display);
        SeekBar seek=new SeekBar(game);seek.setMax(max-min);seek.setProgress(value-min);seek.setContentDescription(title);
        seek.setThumbTintList(ColorStateList.valueOf(IVORY));seek.setProgressTintList(ColorStateList.valueOf(SAGE));
        editContents.addView(seek,new LinearLayout.LayoutParams(MATCH,dp(40)));
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            int before=value,last=value;boolean drag;
            public void onStartTrackingTouch(SeekBar s){drag=true;before=last;}
            public void onProgressChanged(SeekBar s,int progress,boolean user){
                if(!user)return;int v=min+progress,prior=last;
                if(!set.apply(v)){s.setProgress(last-min);return;}
                last=v;display.setText(label.apply(v));refreshValue();if(!drag&&v!=prior){finish.apply(prior,v);burst(2);}
            }
            public void onStopTrackingTouch(SeekBar s){drag=false;if(before!=last){finish.apply(before,last);burst(2);}}
        });
    }
    private String vsyncLabel(int state){
        if(state==ZaxVSync.FIXED_ON)return "Activada · fija";
        if(state==ZaxVSync.FIXED_OFF)return "Desactivada · fija";
        if(state==ZaxVSync.LEGACY)return "Solicitada por el motor · fija";
        if(state==ZaxVSync.PENDING)return "Aplicando…";
        if(state==ZaxVSync.ON||state==ZaxVSync.OFF)return toggleLabel(state==ZaxVSync.ON);
        return "Estado no disponible";
    }
    private void vsyncEditor(){
        int was=ZaxVSync.state();
        if(was!=ZaxVSync.ON && was!=ZaxVSync.OFF){
            TextView status=text(vsyncLabel(was),15,IVORY);
            status.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
            editContents.addView(status,new LinearLayout.LayoutParams(MATCH,WRAP));
            return;
        }
        Switch control=new Switch(game);
        control.setTextColor(IVORY);control.setTextSize(15);control.setSwitchMinWidth(dp(48));
        displayToggle(control,"Sincronía vertical",was==ZaxVSync.ON?1:0);
        control.setOnCheckedChangeListener((v,next)->{
            control.setEnabled(false);control.setText("Aplicando…");changeVsync(next,false);
        });
        editContents.addView(control,new LinearLayout.LayoutParams(MATCH,dp(48)));
    }
    private void changeVsync(boolean enabled,boolean undoing){
        int desired=enabled?ZaxVSync.ON:ZaxVSync.OFF;
        int before=ZaxVSync.state();
        if(before==desired){
            if(showing()&&editing)renderEditor();
            return;
        }
        if(before!=ZaxVSync.ON && before!=ZaxVSync.OFF){
            if(undoing)record(()->changeVsync(enabled,true));
            if(showing()&&editing)renderEditor();
            return;
        }
        ZaxVSync.change(this,enabled,()->{
            if(ZaxVSync.state()==desired){
                if(!undoing)record(()->changeVsync(before==ZaxVSync.ON,true));
            }else{
                if(undoing)record(()->changeVsync(enabled,true));
                if(showing())Toast.makeText(game,ZaxLang.t("El motor no pudo confirmar el cambio de sincronía."),Toast.LENGTH_LONG).show();
            }
            if(showing()){
                refreshValue();
                if(editing && tree.focus(2).key.equals("vsync"))renderEditor();
            }
        });
    }
    /** From a custom combination the first relative command selects the first preset. */
    static final class QualitySeek extends SeekBar {
        private final boolean custom;
        private final java.util.function.IntConsumer choose;
        QualitySeek(android.content.Context context,boolean custom,java.util.function.IntConsumer choose){
            super(context);this.custom=custom;this.choose=choose;
        }
        @Override public boolean onKeyDown(int key,KeyEvent event){
            if(custom && (key==KeyEvent.KEYCODE_DPAD_LEFT || key==KeyEvent.KEYCODE_DPAD_RIGHT
                    || key==KeyEvent.KEYCODE_MINUS || key==KeyEvent.KEYCODE_PLUS || key==KeyEvent.KEYCODE_EQUALS)){
                choose.accept(0);return true;
            }
            return super.onKeyDown(key,event);
        }
        @Override public void onInitializeAccessibilityNodeInfo(android.view.accessibility.AccessibilityNodeInfo info){
            super.onInitializeAccessibilityNodeInfo(info);
            if(custom){
                info.addAction(android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
                info.addAction(android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
            }
        }
        @Override public boolean performAccessibilityAction(int action,android.os.Bundle args){
            if(custom){
                if(action==android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_FORWARD ||
                   action==android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD){
                    choose.accept(0);return true;
                }
                if(action==android.R.id.accessibilityActionSetProgress && args!=null &&
                        args.containsKey(android.view.accessibility.AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE)){
                    int requested=Math.round(args.getFloat(android.view.accessibility.AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE));
                    choose.accept(Math.max(0,Math.min(getMax(),requested)));return true;
                }
            }
            return super.performAccessibilityAction(action,args);
        }
    }
    private void unavailable(){editContents.addView(text("El motor todavía no ofrece este ajuste en la escena actual.",14,DIM));}
    private void setEdge(int value){
        edge=value;game.getSharedPreferences("radial",0).edit().putInt("edge",edge).apply();position(getWidth(),getHeight());
    }
    /** (0.0.7 prueba 421, Zax: «que en los ajustes cada cambio tenga su restablecer») a setting of the first person's page
     *  back to how it comes */
    private void fpReset(String k){
        final int def=k.equals("fp_fov")||k.equals("fp_return")||k.equals("fp_free")?1:k.equals("fp_shake")?100:k.equals("fp_eye")?50:0;
        tool("Restablecer","undo",()->{int before=nativeRead(k);if(before>=0&&before!=def){nativeWrite(k,def);record(()->nativeWrite(k,before));}
            renderEditor();refreshValue();});
    }
    /** (0.0.7 prueba 419) the first person page's choices */
    private static final String[] FP_FOV={"Normal","Amplio","Muy amplio"},FP_RETURN={"Nunca","Suave","Rápido"};
    private void choices(String[] labels,int selected,java.util.function.IntPredicate setter){
        if(probed!=null){Control c=new Control(Control.CHOICE,probeSection);c.labels=labels;c.selected=selected;c.choose=setter;probed.add(c);return;}
        for(int i=0;i<labels.length;i++){
            final int index=i;
            Button button=action(labels[i],i==selected?"confirm":"setting",()->{
                if(index!=selected&&setter.test(index)){record(()->setter.test(selected));burst(2);renderEditor();}
            });
            button.setSelected(i==selected);button.setBackground(choiceBox(i==selected));button.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
            editContents.addView(button,new LinearLayout.LayoutParams(MATCH,dp(42)));
        }
    }
    /** (0.4.48, Zax: «quiero nativos ... hasta ilimitado») «Sin límite» in the motor (zax_radial_settings.h kFpsUnlimited). */
    static final int UNLIMITED_FPS=1000;
    private void frameRate(){
        int current=nativeRead("fps_limit");if(current<0){unavailable();return;}
        note("Todos son cuadros reales del juego. «Sin límite»: tan rápido como pueda el teléfono.");
        // (APK 104, Zax: «30 fps nativos, 60 nativos, 90 nativos, 120 nativos, 140 nativos, 165 nativos y 240 con limitado al
        // final») the limits offered, every one the game's own frames; the limit in use stays in the list when it is another
        int[] rates={30,60,90,120,140,165,240,UNLIMITED_FPS};
        java.util.TreeSet<Integer> all=new java.util.TreeSet<>();
        for(int rate:rates)all.add(rate);all.add(current);
        Integer[] values=all.toArray(new Integer[0]);String[] labels=new String[values.length];
        for(int i=0;i<values.length;i++)labels[i]=values[i]==0?"Del juego":values[i]>=UNLIMITED_FPS?"Sin límite":values[i]+" FPS";
        choices(labels,java.util.Arrays.asList(values).indexOf(current),i->{
            boolean put=nativeWrite("fps_limit",values[i]);
            // (0.0.5c, Zax's notice, «en los 2 ajustes»: the frame limit too)
            if(put)ZaxAvisoCalidad.mostrar(game,L("Límite de FPS: ","FPS limit: ")+labels[i]);
            return put;});
        // (0.0.4, Zax: «pongamos en ajustes de FPS liberar FPS… que esté como botón esa nota») the note on a limit past the
        // screen's rate, now a switch: off (the 142's way) such a limit is the screen's Hz; on, it is kept as it is
        if(nativeRead("fps_free")>=0){
            section("Liberar FPS");
            toggle("Liberar FPS",()->nativeRead("fps_free"),n->nativeWrite("fps_free",n));
            note("Activado (de fábrica, como en la última beta): el juego hace todos los cuadros del límite que elijas, aunque pase de los Hz de la pantalla, y el contador los cuenta. Apagado: el límite se queda en los Hz de la pantalla (240 en una de 120 Hz da 120), con menos calor y batería. Con «Ritmo de FPS» activado, el tope siempre es el de la pantalla.");
        }
        // (0.2.0-beta 137, Zax: «ritmo de fps que esté debajo de donde se seleccionan los fps») the steady pace, here
        if(nativeRead("steady")>=0){
            section("Ritmo de FPS");
            toggle("Ritmo de FPS",()->nativeRead("steady"),n->nativeWrite("steady",n));
            note("Si el teléfono no sostiene el límite elegido, el juego pasa solo al ritmo parejo más alto que sí sostiene, sin tirones. Activado, el tope es el de la pantalla: un ritmo parejo no pasa de sus Hz.");
        }
    }
    private static String scaleLabel(int quarters){
        return new java.text.DecimalFormat("0.##").format(quarters/4.0)+"×";
    }
    private void addRenderBar(String name,int current,int min,int max,boolean multiplier,String key){
        if(max<min)return;
        if(probed!=null){
            // (0.0.5c, Zax: «resolución interna tiene su barra para calibrar el %, considera eso») the bar, in the menu's row
            java.util.function.IntPredicate apply=v->{
                boolean ok=ZaxRender.write(key,v);
                if(ok && (key.equals("base")||key.equals("percent")) && ZaxRender.read("dynamic")==1 && ZaxRender.write("dynamic",0))
                    record(()->ZaxRender.write("dynamic",1));
                if(ok)playerQuality();
                return ok;
            };
            if(multiplier){
                java.util.List<Integer> values=new java.util.ArrayList<>();
                for(int q=2;q<=max;q+=q<12?2:4)if(q>=min)values.add(q);
                if(!values.contains(current))values.add(current);java.util.Collections.sort(values);
                Control c=new Control(Control.CHOICE,name);c.labels=new String[values.size()];
                for(int i=0;i<values.size();i++)c.labels[i]=scaleLabel(values.get(i));
                c.selected=values.indexOf(current);c.choose=i->apply.test(values.get(i));probed.add(c);
            }else{
                Control c=new Control(Control.RANGE,name);c.value=current;c.min=min;c.max=max;c.step=5;
                c.set=apply::test;c.finish=(b,a)->record(()->ZaxRender.write(key,b));c.label=v->v+" %";probed.add(c);
            }
            return;
        }
        boolean manual=themedPage();  // (the resolution's page, in the menu's own colours)
        // (0.4.48) the multiplier redraws the page: the fine tuning's top follows it (no step above the engine's ceiling)
        final boolean inPlace=key.equals("percent")||key.equals("town_quarters");
        TextView label=text(name+" · "+(multiplier?scaleLabel(current):current+" %"),15,manual?menuTheme.foreground:IVORY);editContents.addView(label);
        SeekBar bar=new SeekBar(game);bar.setMax(max-min);bar.setProgress(Math.max(0,Math.min(max-min,current-min)));
        bar.setContentDescription(name);bar.setEnabled(max>min);bar.setKeyProgressIncrement(1);
        if(manual)menuTheme.tint(bar);
        else bar.setProgressTintList(ColorStateList.valueOf(0xffffffff));
        editContents.addView(bar,new LinearLayout.LayoutParams(MATCH,dp(45)));
        LinearLayout stops=new LinearLayout(game);
        class ScaleControl implements SeekBar.OnSeekBarChangeListener {
            boolean dragging;
            void select(int value){
                label.setText(name+" · "+(multiplier?scaleLabel(value):value+" %"));
                for(int r=0;r<stops.getChildCount();r++){
                    if(!(stops.getChildAt(r) instanceof LinearLayout))continue;
                    LinearLayout line=(LinearLayout)stops.getChildAt(r);
                    for(int i=0;i<line.getChildCount();i++){
                        if(!(line.getChildAt(i) instanceof Button))continue;
                        Button stop=(Button)line.getChildAt(i);
                        boolean selected=((Integer)stop.getTag())==value;
                        stop.setSelected(selected);
                        stop.setTextColor(selected?menuTheme.background:menuTheme.foreground);
                        android.graphics.drawable.GradientDrawable chip=new android.graphics.drawable.GradientDrawable();
                        chip.setCornerRadius(0);
                        chip.setColor(selected?menuTheme.foreground:0xcc000000);  // (138: a dark box, not see-through)
                        chip.setStroke(dp(1.5f),selected?menuTheme.foreground:menuTheme.secondary);
                        stop.setBackground(chip);
                    }
                }
            }
            void commit(int next){
                int prior=ZaxRender.read(key);
                boolean applied=next==prior || ZaxRender.write(key,next);
                int saved=ZaxRender.read(key);
                if(applied && prior>=0 && saved!=prior)record(()->ZaxRender.write(key,prior));
                if(!applied)Toast.makeText(game,ZaxLang.t("El motor no admite esa escala."),Toast.LENGTH_SHORT).show();
                else if(next!=prior)playerQuality();
                // (0.4.42) a fixed scale chosen with the dynamic resolution on: it goes off, the scale is as chosen
                if(applied && (key.equals("base")||key.equals("percent")) && ZaxRender.read("dynamic")==1 && ZaxRender.write("dynamic",0)){
                    record(()->ZaxRender.write("dynamic",1));
                    post(ZaxRadial.this::renderEditor);
                }
                if(inPlace){
                    int value=saved>=min && saved<=max?saved:current;
                    bar.setProgress(value-min);
                    select(value);
                    refreshValue();
                }else renderEditor();
            }
            public void onStartTrackingTouch(SeekBar b){dragging=true;}
            public void onProgressChanged(SeekBar b,int value,boolean user){
                if(!user)return;
                select(value+min);
                if(!dragging)commit(value+min);
            }
            public void onStopTrackingTouch(SeekBar b){dragging=false;commit(b.getProgress()+min);}
        }
        ScaleControl control=new ScaleControl();
        bar.setOnSeekBarChangeListener(control);
        if(multiplier){
            // (0.4.40) The multiplier's stops as chips in rows that wrap, all in sight: ×0.5, ×1, ×1.5, ×2, ×2.5, ×3 and
            // then each whole one up to the engine's ceiling (Zax: "quitaste el ×1 ×2 ×0.5… no se ve": the strip that
            // scrolled sideways did not show in the editor)
            java.util.List<Integer> values=new java.util.ArrayList<>();
            for(int q=2;q<=max;q+=q<12?2:4)if(q>=min)values.add(q);
            final int perRow=5;
            LinearLayout row=null;
            stops.setOrientation(LinearLayout.VERTICAL);
            editContents.addView(stops,new LinearLayout.LayoutParams(MATCH,LinearLayout.LayoutParams.WRAP_CONTENT));
            for(int i=0;i<values.size();i++){
                if(i%perRow==0){
                    row=new LinearLayout(game);
                    stops.addView(row,new LinearLayout.LayoutParams(MATCH,dp(40)));
                }
                final int value=values.get(i);
                Button stop=new Button(game,null,android.R.attr.borderlessButtonStyle);
                stop.setText(scaleLabel(value));stop.setTag(value);stop.setAllCaps(false);stop.setTextSize(14);
                stop.setPadding(0,0,0,0);stop.setMinWidth(0);stop.setMinimumWidth(0);stop.setMinHeight(0);stop.setMinimumHeight(0);
                stop.setContentDescription("Resolución "+scaleLabel(value));
                stop.setOnClickListener(v->control.commit(value));
                LinearLayout.LayoutParams cell=new LinearLayout.LayoutParams(0,MATCH,1);
                cell.setMargins(dp(2),dp(2),dp(2),dp(2));
                row.addView(stop,cell);
            }
            // (a short last row keeps the chips' width)
            if(row!=null)for(int i=values.size()%perRow;i>0 && i<perRow;i++)row.addView(new View(game),new LinearLayout.LayoutParams(0,MATCH,1));
            control.select(current);
        }
    }
    private void showActiveScale(){
        TextView reading=text("",14,themedPage()?menuTheme.secondary:SAGE);editContents.addView(reading);
        Runnable update=new Runnable(){
            public void run(){
                int actual=ZaxRender.read("actual"),width=ZaxRender.read("width"),height=ZaxRender.read("height");
                String active=actual>=2?scaleLabel(actual):"Sin lectura";
                reading.setText("Escala activa · "+active+(width>0&&height>0?" · "+width+" × "+height+" px":""));
                reading.removeCallbacks(this);   // (130: never two of them going)
                if(reading.isAttachedToWindow())reading.postDelayed(this,650);
            }
        };
        update.run();
        // (130) the first read ran before the line was on the screen: the updates start once it is (they stopped there)
        reading.post(update);
    }
    /** (0.4.42) The resolution's two entries (render_scale, dynamic_scale) share this page, in the menu's own colours. */
    private boolean themedPage(){
        String k=tree.focus(2).key;
        return k.equals("render_scale")||k.equals("dynamic_scale")||isShadows(k);
    }
    /** (0.4.65c) The rows of Sombras' own group: Intensidad, Resolución and Bordes, one page. */
    private static boolean isShadows(String k){
        return k.equals("shadows")||k.equals("shadow_scale")||k.equals("shadow_edges");
    }
    /** (0.4.42) A choice of the player's on the resolution: the automatic quality stops changing it («A medida»). */
    private void playerQuality(){
        game.getSharedPreferences(QUALITY,0).edit().putBoolean("auto",false).apply();
    }
    /**
     * (0.4.42) Resolución interna, Zax's approved page (docs/propuestas/2026-11-24-resolucion-sombras-mods.png): the
     * scale chosen, as it is (before, the dynamic range cut it without a word, so ×10 stayed ×4): choosing one here turns
     * the dynamic resolution off; and «Más opciones», a scale of the town's own and one step down while the phone is hot.
     * (0.4.43, Zax 15:14) Its own options alone: the dynamic resolution's are on its own page (dynamicEditor), not repeated.
     */
    private void resolutionEditor(){
        final int base=ZaxRender.read("base"),min=ZaxRender.read("min"),max=ZaxRender.read("max"),percent=ZaxRender.read("percent");
        final int dynamic=ZaxRender.read("dynamic"),low=ZaxRender.read("dynamic_min"),high=ZaxRender.read("dynamic_max");
        if(base<min||min<2||max<min||percent<25||dynamic<0){unavailable();return;}
        showActiveScale();
        if(dynamic==1){
            note("La resolución dinámica está encendida: la escala va de "+scaleLabel(low)+" a "+scaleLabel(high)+
                 " según la escena. Elegir aquí una escala la apaga y deja esa, tal cual.");
        }else note("La escena se dibuja siempre a esta escala, tal cual.");
        if(adrenoFloor()>min)note("En este teléfono, por debajo de ×3 la imagen puede salir con franjas de colores: es un fallo de su controlador gráfico (Adreno antiguo), no del juego. Puedes bajar igual; si las ves, vuelve a ×3 o más.");  // (171: the whole scale, and what this GPU does under 3x)
        addRenderBar("Multiplicador de resolución",base,min,max,true,"base");
        // (0.4.52, Zax: «quiero que regrese esta barra») the multiplier's percentage as it was, 25 to 300 %; the scale
        // that results is the «Escala activa» above, which the engine keeps under its ceiling (0.4.48 had cut the bar there)
        addRenderBar("Porcentaje del multiplicador",Math.max(25,Math.min(300,percent)),25,300,false,"percent");
        note("La escala que se aplica es la «Escala activa» de arriba; el motor llega hasta "+scaleLabel(max)+". Por encima de tu pantalla, cada punto promedia lo que cubre: más escala, bordes más limpios.");
        section("Más opciones");
        final int town=ZaxRender.read("town_scale");
        if(town>=0){
            titledToggle("Escala propia en el pueblo",()->ZaxRender.read("town_scale"),n->{
                if(ZaxRender.write("town_scale",n))playerQuality();
                post(this::renderEditor);
            });
            note("En el pueblo no se pelea: puede ir más alta (p. ej. ×5) y en la caza, la de arriba.");
            int townQ=ZaxRender.read("town_quarters");
            if(town==1 && townQ>=min && townQ<=max)addRenderBar("Escala en el pueblo",townQ,min,max,true,"town_quarters");
        }
        if(ZaxRender.read("thermal_step")>=0){
            titledToggle("Bajar un paso si el teléfono se calienta",()->ZaxRender.read("thermal_step"),n->{
                if(ZaxRender.write("thermal_step",n))playerQuality();
            });
            note(ZaxRender.read("thermal_hot")==1?"El teléfono está caliente ahora: va un paso más abajo hasta que se enfríe."
                                                 :"Android avisa del calor; vuelve a subir al enfriarse.");
        }
    }
    /** (0.4.43) Resolución dinámica: its switch, its range and its target, and nothing of the fixed scale's. */
    private void dynamicEditor(){
        final int dynamic=ZaxRender.read("dynamic"),min=ZaxRender.read("min"),max=ZaxRender.read("max");
        final int low=ZaxRender.read("dynamic_min"),high=ZaxRender.read("dynamic_max");
        if(dynamic<0||min<2||max<min||low<min||high<low){unavailable();return;}
        showActiveScale();
        titledToggle("Resolución dinámica",()->ZaxRender.read("dynamic"),n->{
            if(ZaxRender.write("dynamic",n))playerQuality();
            post(this::renderEditor);
        });
        note("Baja la resolución solo cuando el juego no llega al objetivo, y nunca pasa de la máxima.");
        if(dynamic!=1)return;
        addRenderBar("Escala mínima",low,min,high,true,"dynamic_min");
        addRenderBar("Escala máxima",high,low,max,true,"dynamic_max");
        final int[] rates={30,60,90,120};
        final int fps=ZaxRender.read("dynamic_fps");
        int selection=1;
        for(int i=0;i<rates.length;i++)if(fps==rates[i])selection=i;
        segmented("Objetivo",new String[]{"30 FPS","60 FPS","90 FPS","120 FPS"},selection,i->{
            boolean ok=ZaxRender.write("dynamic_fps",rates[i]);
            if(ok){playerQuality();record(()->ZaxRender.write("dynamic_fps",fps));}
            return ok;
        });
    }
    /** (0.4.42) A choice among a few, as chips under its name (the resolution's mode, its target, the shadows' edges). */
    private void segmented(String title,String[] labels,int selected,java.util.function.IntPredicate set){
        if(probed!=null){Control c=new Control(Control.CHOICE,title);c.labels=labels;c.selected=selected;c.choose=set;probed.add(c);return;}
        final boolean themed=themedPage();
        final int ink=themed?menuTheme.foreground:IVORY, paper=themed?menuTheme.background:0xff000000,
                  line=themed?menuTheme.secondary:DIM;
        editContents.addView(text(title,15,ink));
        LinearLayout row=new LinearLayout(game);
        for(int i=0;i<labels.length;i++){
            final int index=i;
            final boolean on=i==selected;
            Button chip=new Button(game,null,android.R.attr.borderlessButtonStyle);
            chip.setText(labels[i]);chip.setAllCaps(false);chip.setTextSize(14);
            chip.setPadding(dp(4),0,dp(4),0);chip.setMinWidth(0);chip.setMinimumWidth(0);chip.setMinHeight(0);chip.setMinimumHeight(0);
            android.graphics.drawable.GradientDrawable shape=new android.graphics.drawable.GradientDrawable();
            shape.setCornerRadius(0);
            shape.setColor(on?ink:0xcc000000);  // (138: a dark box, not see-through)
            shape.setStroke(dp(1.5f),on?ink:line);
            chip.setBackground(shape);
            chip.setTextColor(on?paper:ink);
            chip.setTypeface(Typeface.DEFAULT,on?Typeface.BOLD:Typeface.NORMAL);
            chip.setSelected(on);
            chip.setContentDescription(title+": "+labels[i]+(on?", seleccionado":""));
            chip.setOnClickListener(v->{if(index!=selected&&set.test(index)){burst(2);renderEditor();}});
            LinearLayout.LayoutParams cell=new LinearLayout.LayoutParams(0,MATCH,1);
            cell.setMargins(dp(2),dp(3),dp(2),dp(3));
            row.addView(chip,cell);
        }
        editContents.addView(row,new LinearLayout.LayoutParams(MATCH,dp(44)));
    }
    /** (0.4.42) A switch with its name in sight above it (the switch itself says Activado or Desactivado). */
    private void titledToggle(String title,java.util.function.IntSupplier read,java.util.function.IntConsumer write){
        if(probed!=null){toggle(title,read,write);return;}
        TextView name=text(title,15,themedPage()?menuTheme.foreground:IVORY);
        name.setPadding(0,dp(6),0,0);
        editContents.addView(name);
        toggle(title,read,write);
    }
    /**
     * (0.4.65, the approved Sombras page) A bar as the proposal draws it: its name at the left (with «NUEVO» when `fresh`),
     * its value at the right, the bar, and its marks under it (the first at the left, the last at the right).
     */
    private void bar(String title,int value,int min,int max,SetValue set,Finish finish,java.util.function.IntFunction<String> label,
                     String[] ticks,boolean fresh){
        if(probed!=null){Control c=new Control(Control.RANGE,title);c.value=value;c.min=min;c.max=max;c.set=set;c.finish=finish;c.label=label;probed.add(c);return;}
        final boolean themed=themedPage();
        final int ink=themed?menuTheme.foreground:IVORY,dim=themed?menuTheme.secondary:DIM;
        LinearLayout head=new LinearLayout(game);head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(0,dp(8),0,0);
        head.addView(text(title,15,ink),new LinearLayout.LayoutParams(WRAP,WRAP));
        if(fresh){
            LinearLayout.LayoutParams gap=new LinearLayout.LayoutParams(WRAP,WRAP);gap.setMargins(dp(8),0,0,0);
            head.addView(newMark(),gap);
        }
        head.addView(new View(game),new LinearLayout.LayoutParams(0,1,1));
        TextView display=text(label.apply(value),14,dim);
        head.addView(display,new LinearLayout.LayoutParams(WRAP,WRAP));
        editContents.addView(head,new LinearLayout.LayoutParams(MATCH,WRAP));
        SeekBar seek=new SeekBar(game);seek.setMax(max-min);seek.setProgress(value-min);seek.setContentDescription(title);
        seek.setThumbTintList(ColorStateList.valueOf(ink));
        seek.setProgressTintList(ColorStateList.valueOf(themed?menuTheme.secondary:SAGE));
        seek.setProgressBackgroundTintList(ColorStateList.valueOf(themed?menuTheme.line:0xff3a3a3a));
        editContents.addView(seek,new LinearLayout.LayoutParams(MATCH,dp(36)));
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            int before=value,last=value;boolean drag;
            public void onStartTrackingTouch(SeekBar s){drag=true;before=last;}
            public void onProgressChanged(SeekBar s,int progress,boolean user){
                if(!user)return;int v=min+progress,prior=last;
                if(!set.apply(v)){s.setProgress(last-min);return;}
                last=v;display.setText(label.apply(v));refreshValue();if(!drag&&v!=prior){finish.apply(prior,v);burst(2);}
            }
            public void onStopTrackingTouch(SeekBar s){drag=false;if(before!=last){finish.apply(before,last);burst(2);}}
        });
        if(ticks!=null && ticks.length>0){
            LinearLayout marks=new LinearLayout(game);
            for(int i=0;i<ticks.length;i++){
                TextView t=text(ticks[i],11,dim);
                t.setGravity(i==0?Gravity.START:i==ticks.length-1?Gravity.END:Gravity.CENTER_HORIZONTAL);
                marks.addView(t,new LinearLayout.LayoutParams(0,WRAP,1));
            }
            marks.setPadding(dp(4),0,dp(4),dp(2));
            editContents.addView(marks,new LinearLayout.LayoutParams(MATCH,WRAP));
        }
    }
    /** (0.4.65) The proposal's «NUEVO»: a small white plate with dark letters. */
    private TextView newMark(){
        TextView badge=text(ZaxLang.t("NUEVO"),10,0xff111111);
        badge.setTypeface(Typeface.DEFAULT_BOLD);badge.setLetterSpacing(.08f);
        badge.setPadding(dp(6),dp(1),dp(6),dp(2));
        android.graphics.drawable.GradientDrawable plate=new android.graphics.drawable.GradientDrawable();
        plate.setCornerRadius(0);plate.setColor(themedPage()?menuTheme.foreground:IVORY);
        badge.setBackground(plate);
        if(themedPage())badge.setTextColor(menuTheme.background);
        return badge;
    }
    /** (0.4.65) A section's name with the proposal's «NUEVO» beside it. */
    private void sectionNew(String s){
        LinearLayout row=new LinearLayout(game);row.setGravity(Gravity.CENTER_VERTICAL);
        TextView v=text(s.toUpperCase(java.util.Locale.ROOT),12,themedPage()?menuTheme.secondary:DIM);
        v.setLetterSpacing(.08f);
        row.addView(v,new LinearLayout.LayoutParams(WRAP,WRAP));
        LinearLayout.LayoutParams gap=new LinearLayout.LayoutParams(WRAP,WRAP);gap.setMargins(dp(8),0,0,0);
        row.addView(newMark(),gap);
        row.setPadding(0,dp(12),0,dp(6));
        editContents.addView(row,new LinearLayout.LayoutParams(MATCH,WRAP));
    }
    private void note(String s){
        if(probed!=null)return;
        TextView v=text(s,13,themedPage()?menuTheme.secondary:DIM);
        v.setPadding(0,dp(2),0,dp(6));
        editContents.addView(v);
    }
    /** (0.2.0-beta 122, Zax: «un panel donde estará ataques y en él una lista de las armas, donde tocaremos gs: al activar
     *  estará presente la nueva forma de atacar y apagar la que tiene el juego, por defecto al mismo tiempo el ajuste de
     *  los controles») Menú › Controles › Ataques: the weapons; a tap on one shows its way of attacking under the list. */
    private int ataquesArma=ZaxVivos.GRAN_ESPADA;
    private void attacksPage(){
        final boolean themed=themedPage();
        final int ink=themed?menuTheme.foreground:IVORY,dim=themed?menuTheme.secondary:DIM,line=themed?menuTheme.line:0xff2c2c2c,
                  card=themed?menuTheme.panel:0xff161616,gold=0xffffbe3c;
        section("Armas");
        for(int i=0;i<ZaxAtaques.ARMAS.length;i++){
            if(ZaxAtaques.ARMAS[i].isEmpty())continue;
            final int arma=i;
            final boolean propia=ZaxAtaques.tieneCadena(i),activa=propia && ZaxAtaques.cadenaGs(game),elegida=i==ataquesArma;
            LinearLayout row=new LinearLayout(game);row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(12),0,dp(12),0);
            android.graphics.drawable.GradientDrawable shape=new android.graphics.drawable.GradientDrawable();
            shape.setCornerRadius(0);shape.setColor(elegida?card:0xb8000000);  // (138)
            shape.setStroke(dp(elegida?1.5f:1f),elegida?(activa?gold:ink):line);
            row.setBackground(shape);
            android.graphics.Bitmap pic=propia?ZaxControlPages.icono(game,"combat_carga"):null;
            if(pic!=null){
                android.widget.ImageView icon=new android.widget.ImageView(game);icon.setImageBitmap(pic);
                LinearLayout.LayoutParams at=new LinearLayout.LayoutParams(dp(26),dp(26));at.setMargins(0,0,dp(10),0);
                row.addView(icon,at);
            }else row.addView(new View(game),new LinearLayout.LayoutParams(dp(36),1));
            TextView name=text(ZaxAtaques.ARMAS[i],15,propia?ink:dim);
            row.addView(name,new LinearLayout.LayoutParams(0,WRAP,1));
            TextView state=text(activa?"Cadena nueva":propia?"Como el juego · cadena disponible":"Como el juego",12,activa?gold:dim);
            row.addView(state,new LinearLayout.LayoutParams(WRAP,WRAP));
            row.setContentDescription(ZaxLang.t(ZaxAtaques.ARMAS[i])+": "+state.getText());
            row.setOnClickListener(v->{if(arma!=ataquesArma){ataquesArma=arma;burst(2);renderEditor();}});
            LinearLayout.LayoutParams at=new LinearLayout.LayoutParams(MATCH,dp(46));at.setMargins(0,dp(2),0,dp(2));
            editContents.addView(row,at);
        }
        if(!ZaxAtaques.tieneCadena(ataquesArma)){
            section(ZaxAtaques.ARMAS[ataquesArma]);
            note("Ataca como el juego. Su cadena nueva llegará con su propia propuesta; mientras, sus botones vivos siguen como siempre.");
            return;
        }
        sectionNew("Gran espada · cadena cargada");
        titledToggle("Nueva forma de atacar",()->ZaxAtaques.cadenaGs(game)?1:0,v->{ZaxAtaques.cadenaGs(game,v==1);editContents.post(this::renderEditor);});
        if(!ZaxAtaques.cadenaGs(game)){
            note("Desactivada, la gran espada ataca como el juego: tras el tajo cargado, un toque da la patada y mantener da el tajo cargado fuerte.");
            return;
        }
        titledToggle("Ajustar los botones a la cadena",()->ZaxAtaques.botonesGs(game)?1:0,v->ZaxAtaques.botonesGs(game,v==1));
        ZaxCadenaVista diagram=new ZaxCadenaVista(game,ink,dim,card);
        LinearLayout.LayoutParams at=new LinearLayout.LayoutParams(MATCH,dp(150));at.setMargins(0,dp(6),0,dp(4));
        editContents.addView(diagram,at);
        note("Con la tecla de Ataque, dos cargas: mantén y suelta, Tajo cargado; vuelve a mantenerla cuando su golpe cae (la tecla se pone roja entonces), Tajo cargado absoluto: la espada baja y se clava delante (golpe suave), el cazador carga su peso, se impulsa apoyado en ella, pasa por encima, sigue adelante con el impulso y cae en un golpe pesado, un 45 % más, con destello de fuego (dorado, naranja, rojo y morado), vibración fuerte y una pausa de impacto. La patada va en su propio botón, como agacharse. El cazador brilla con el color de la carga.");
        note("Se apaga la forma del juego de llegar al fuerte a mano. Tajo horizontal, Ascendente y Bloqueo siguen en sus teclas y, con «Ajustar los botones», se nombran en ellas cuando se pueden usar. El daño añadido solo se aplica cazando solo (en una sala lo lleva el juego de todos).");
    }
    private void section(String s){
        if(probed!=null){probeSection=s;return;}
        TextView v=text(s.toUpperCase(java.util.Locale.ROOT),12,themedPage()?menuTheme.secondary:DIM);
        v.setLetterSpacing(.08f);
        v.setPadding(0,dp(12),0,dp(4));
        editContents.addView(v);
    }
    private void qualityBar() {
        int min=levelMin(),max=ZaxRender.read("max");
        ZaxGraphicsPreset.Snapshot before=ZaxGraphicsPreset.read(GRAPHICS);
        if(min<2||max<min||!before.available()){unavailable();return;}
        final android.content.SharedPreferences store=game.getSharedPreferences(QUALITY,0);
        final boolean automatic=autoQuality(game);
        int selected=ZaxGraphicsPreset.selected(before,min,max,automatic);
        TextView current=text(ZaxGraphicsPreset.name(selected),18,IVORY);editContents.addView(current);
        final int recommended=recommendedQuality(game);
        java.util.function.IntConsumer change=index->{
            if(index!=recommended || !automatic)store.edit().putBoolean("auto",false).apply();
            ZaxGraphicsPreset.Snapshot wanted=ZaxGraphicsPreset.keepRate(ZaxGraphicsPreset.target(index,min,max),before);
            if(!wanted.same(before)){
                if(ZaxGraphicsPreset.set(GRAPHICS,wanted)){record(()->ZaxGraphicsPreset.set(GRAPHICS,before));avisoNivel(game,index,min,max);}
                else{
                    boolean restored=ZaxGraphicsPreset.set(GRAPHICS,before);
                    if(!restored)record(()->ZaxGraphicsPreset.set(GRAPHICS,before));
                    Toast.makeText(game,ZaxLang.t(restored?"El motor rechazó el perfil. Se recuperó la configuración anterior.":"El cambio de perfil quedó incompleto. Puedes reintentar Deshacer."),Toast.LENGTH_LONG).show();
                }
            }
            renderEditor();
        };
        SeekBar bar=new QualitySeek(game,selected<0,change);bar.setTag("quality-slider");bar.setMax(ZaxGraphicsPreset.count()-1);
        bar.setProgress(Math.max(0,selected));bar.getThumb().mutate().setAlpha(selected<0?0:255);
        bar.setContentDescription("Calidad gráfica, "+ZaxGraphicsPreset.name(selected));bar.setProgressTintList(ColorStateList.valueOf(0xffffffff));
        editContents.addView(bar,new LinearLayout.LayoutParams(MATCH,dp(44)));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            boolean drag;
            public void onStartTrackingTouch(SeekBar b){drag=true;b.getThumb().setAlpha(255);}
            public void onProgressChanged(SeekBar b,int i,boolean user){if(user){current.setText(ZaxGraphicsPreset.name(i));if(!drag)change.accept(i);}}
            public void onStopTrackingTouch(SeekBar b){drag=false;change.accept(b.getProgress());}
        });
        if(adrenoFloor()>ZaxRender.read("min"))note("En este teléfono, por debajo de ×3 la imagen puede salir con franjas de colores: es un fallo de su controlador gráfico (Adreno antiguo), no del juego. Si las ves, elige un nivel o una «Resolución interna» de ×3 o más.");  // (171; 0.0.6: the levels on the whole scale)
        final boolean learned=learnedQuality(game);
        Button auto=action("Automático · "+ZaxGraphicsPreset.name(recommended)+(learned?" (ajustado en tus cacerías)":" para este teléfono"),
                automatic?"confirm":"graphics",()->{
            store.edit().putBoolean("auto",true).apply();
            ZaxGraphicsPreset.Snapshot wanted=ZaxGraphicsPreset.keepEffects(ZaxGraphicsPreset.target(recommended,min,max),before);
            if(!wanted.same(before) && ZaxGraphicsPreset.set(GRAPHICS,wanted)){record(()->ZaxGraphicsPreset.set(GRAPHICS,before));avisoNivel(game,recommended,min,max);}
            rememberAuto(game);
            renderEditor();
        });
        auto.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);auto.setBackground(surface(automatic));auto.setSelected(automatic);
        editContents.addView(auto,new LinearLayout.LayoutParams(MATCH,dp(40)));
        for(int i=0;i<ZaxGraphicsPreset.count();i++){
            final int index=i;boolean mark=i==selected && !automatic;
            // (0.0.5b, the proposal Zax approved) each row: the name, the 3D as multiplier and percentage, the memory it is
            // for, and 30 FPS in the two levels for weak phones
            // (0.0.5c) on this phone: its multiplier and percentage, what it draws at, and the level's own FPS by the screen
            String row=ZaxLang.t(ZaxGraphicsPreset.name(i))+"   "+ZaxGraphicsPreset.scaleLabel(i,min,max)+" · "+ZaxGraphicsPreset.rate(i)+" FPS · "+
                    ZaxGraphicsPreset.memoryLabel(i)+(i==recommended?ZaxLang.t(" · recomendado"):"");
            Button option=action(row,mark?"confirm":"graphics",()->{
                store.edit().putBoolean("auto",false).apply();change.accept(index);
            });
            option.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);option.setBackground(surface(mark));
            option.setSelected(mark);editContents.addView(option,new LinearLayout.LayoutParams(MATCH,dp(40)));
        }
        // (0.2.0-beta 135, Zax: «que los ajustes se reflejen según el usuario lo haga») each level's scale as it is
        editContents.addView(text("Los niveles no tocan tus efectos. Cada uno pone su resolución y sus FPS según tu pantalla: 30 hasta Bajo +, 60 en Medio y, desde Alto, 90 o 120 si tu pantalla los da. Después puedes cambiar los FPS sin perder el nivel. Si tu teléfono no llega a toda la escala, los niveles se reparten en la que tiene. Automático elige el nivel por el teléfono y mide tus cacerías: si en 3 minutos no sostiene el límite, baja un paso (uno por sesión como mucho, nunca sube solo) y lo avisa arriba con Deshacer. Si cambias un ajuste a mano, Automático se apaga y queda tu ajuste.",14,DIM));
        if(learned)tool("Volver a medir este teléfono","graphics",()->{
            store.edit().remove("auto_level").remove("auto_hold").putBoolean("auto",true).apply();
            ZaxGraphicsPreset.Snapshot wanted=ZaxGraphicsPreset.keepEffects(ZaxGraphicsPreset.target(hardwareQuality(game),min,max),before);
            if(!wanted.same(ZaxGraphicsPreset.read(GRAPHICS)) && ZaxGraphicsPreset.set(GRAPHICS,wanted))record(()->ZaxGraphicsPreset.set(GRAPHICS,before));
            rememberAuto(game);
            learn.reset();
            renderEditor();
        });
    }
    private JSONObject stickSettings(){JSONObject joy=profile().optJSONObject("joystick");return joy==null?new JSONObject():joy;}
    private int movementNumber(String key){
        JSONObject settings=stickSettings();
        switch(key){
        case "carreraUmbral":return settings.optInt(key,80);
        case "engancheUmbral":return Math.max(settings.optInt("carreraUmbral",80),settings.optInt(key,96));
        case "camaraZona":return settings.optInt(key,5);
        default:return settings.optInt(key,100);
        }
    }
    private String movementLabel(String key){
        JSONObject settings=stickSettings();
        if(key.equals("carreraEnganche"))return toggleLabel(settings.optBoolean(key,true));
        if(key.equals("carreraModo")){
            String mode=settings.optString(key,"mixto");
            return mode.equals("palanca")?"Solo palanca":mode.equals("boton")?"Solo botón":"Mixto";
        }
        return movementNumber(key)+(key.equals("camaraZona")?" dp":" %");
    }
    private boolean saveMovement(String key,Object value,boolean persist){
        try{
            JSONObject p=profile(),joy=p.optJSONObject("joystick");if(joy==null)joy=new JSONObject();
            joy.put(key,value);
            if(key.equals("carreraUmbral") && joy.optInt("engancheUmbral",96)<joy.optInt(key))
                joy.put("engancheUmbral",joy.optInt(key));
            p.put("joystick",joy);
            if(persist)return saveProfile(p.toString());
            ZaxMotorControls.aplicarPerfil(game,p.toString());return true;
        }catch(JSONException e){return false;}
    }
    private void movement(String key){
        JSONObject joy=stickSettings();
        if(key.equals("carreraModo")){
            String[] ids={"palanca","boton","mixto"};
            int active=java.util.Arrays.asList(ids).indexOf(joy.optString(key,"mixto"));
            choices(new String[]{"Solo palanca","Solo botón","Mixto"},active<0?2:active,i->saveMovement(key,ids[i],true));return;
        }
        if(key.equals("carreraEnganche")){
            toggle("Enganchar carrera",()->stickSettings().optBoolean(key,true)?1:0,n->saveMovement(key,n==1,true));return;
        }
        int min=25,max=300;
        if(key.equals("camaraZona")){min=0;max=24;}
        else if(key.equals("carreraUmbral")){min=60;max=99;}
        else if(key.equals("engancheUmbral")){min=movementNumber("carreraUmbral");max=100;}
        int n=movementNumber(key);
        final String[] saved={profile().toString()};
        range(tree.focus(2).name,n,min,max,0,x->saveMovement(key,x,false),(from,to)->{
            String old=saved[0],updated=profile().toString();
            if(saveProfile(updated)){record(()->saveProfile(old));saved[0]=updated;}else saveProfile(old);
        },key.equals("camaraZona")?" dp":" %");
    }
    private void nativeRange(ZaxMenuTree.Entry e,int v,int min,int max,boolean signed){
        range(e.name,v,min,max,signed?100:0,n->nativeWrite(e.key,n),(a,b)->record(()->nativeWrite(e.key,a)));
    }
    private JSONObject profile(){try{return new JSONObject(ZaxMotorControls.perfilActual(game));}catch(JSONException e){return new JSONObject();}}
    private boolean saveProfile(String s){
        if(!game.guardarPerfilHud(s))return false;ZaxMotorControls.aplicarPerfil(game,s);return true;
    }
    private void joystick(String key){
        JSONObject joy=profile().optJSONObject("joystick");String mode=joy==null?"fijo":joy.optString("modo","fijo");
        int dead=joy==null?12:joy.optInt("zonaMuerta",12);
        if(key.equals("stick_mode")){
            String[] modes={"fijo","flotante","hibrido"},labels={"Fijo","Flotante","Híbrido"};
            int n=Math.max(0,java.util.Arrays.asList(modes).indexOf(mode));
            tool(labels[n]+" · Cambiar",key,()->{String old=profile().toString();
                if(joyValue(modes[(n+1)%3],dead,true)){record(()->saveProfile(old));burst(2);renderEditor();}});return;
        }
        range("Zona muerta",dead,0,45,0,n->joyValue(mode,n,false),(a,b)->{
            if(joyValue(mode,b,true))record(()->joyValue(mode,a,true));else joyValue(mode,a,false);});
    }
    private boolean joyValue(String mode,int dead,boolean save){
        try{JSONObject p=profile();JSONObject j=p.optJSONObject("joystick");if(j==null)j=new JSONObject();
            j.put("modo",mode);j.put("zonaMuerta",dead);p.put("joystick",j);
            if(save)return saveProfile(p.toString());
            ZaxMotorControls.aplicarPerfil(game,p.toString());return true;
        }catch(JSONException e){return false;}
    }
    private void profileSlider(String id){
        boolean size=id.equals("button_scale");
        String key=size?"hudEscala":"hudOpacidad",field=size?"s":"o";int min=size?60:25,max=size?ZaxHudScene.SCALE_MAX:100;
        final String[] baseline={profile().toString()};
        range(size?"Tamaño":"Opacidad",profile().optInt(key,100),min,max,0,n->{
            try{JSONObject p=new JSONObject(baseline[0]);int old=Math.max(1,p.optInt(key,100));
                for(Iterator<String> keys=p.keys();keys.hasNext();){JSONObject item=p.optJSONObject(keys.next());
                    if(item!=null&&item.has(field))item.put(field,Math.max(min,Math.min(max,item.getDouble(field)*n/old)));}
                p.put(key,n);ZaxMotorControls.aplicarPerfil(game,p.toString());return true;
            }catch(JSONException e){return false;}
        },(a,b)->{String previous=baseline[0],next=ZaxMotorControls.perfilActual(game);
            if(saveProfile(next)){record(()->saveProfile(previous));baseline[0]=next;}else saveProfile(previous);});
    }
    private void credits(){
        StringBuilder body=new StringBuilder();
        try(java.io.BufferedReader in=new java.io.BufferedReader(new java.io.InputStreamReader(game.getAssets().open("licenses/ZAX-CREDITS.txt"),java.nio.charset.StandardCharsets.UTF_8))){
            for(String line;(line=in.readLine())!=null;)body.append(line).append('\n');
        }catch(java.io.IOException e){body.append("MH4U-Project Zax");}
        new android.app.AlertDialog.Builder(game).setTitle(ZaxLang.t("Créditos")).setMessage(ZaxLang.t(body)).setPositiveButton(ZaxLang.t("Volver"),null).show();
    }
    private void watchNetwork(){
        manager=(ConnectivityManager)game.getSystemService(android.content.Context.CONNECTIVITY_SERVICE);updateNetwork();
        if(manager==null)return;
        callback=new ConnectivityManager.NetworkCallback(){
            public void onAvailable(Network n){post(()->updateNetwork());}
            public void onLost(Network n){post(()->updateNetwork());}
            public void onCapabilitiesChanged(Network n,NetworkCapabilities c){post(()->updateNetwork());}
        };
        try{manager.registerDefaultNetworkCallback(callback);}catch(SecurityException e){callback=null;}
    }
    private void updateNetwork(){
        if(networkValue==null)return;
        try{NetworkCapabilities c=manager==null?null:manager.getNetworkCapabilities(manager.getActiveNetwork());
            if(c==null){networkValue.setText("Sin conexión de red");return;}
            String kind=c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)?"Wi-Fi":c.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)?"Red móvil":c.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)?"Ethernet":"Red activa";
            networkValue.setText(kind+(c.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)?" · Internet disponible":" · Internet sin verificar"));
        }catch(SecurityException e){networkValue.setText("Estado de red no disponible");}
    }
    private void stopNetwork(){
        if(callback!=null&&manager!=null)try{manager.unregisterNetworkCallback(callback);}catch(IllegalArgumentException ignored){}
        callback=null;networkValue=null;
    }
    // (0.0.5c review: no leaks) the controller's reading and the static reference end with the view, also when the game's
    // screen goes without the menu being closed
    @Override protected void onDetachedFromWindow(){stopNetwork();padStop();if(live==this)live=null;super.onDetachedFromWindow();}
}
