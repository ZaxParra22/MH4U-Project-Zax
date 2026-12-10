// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.graphics.Typeface;
import android.os.BatteryManager;
import android.os.Build;
import android.text.format.DateFormat;
import android.view.Display;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.TextView;
import java.util.Date;
import java.util.Locale;
import java.util.TreeSet;

/** Preferences with actual local Android or in-scene effects. Values are private to the game process. */
final class ZaxDeviceSettings {
    private static final int OVERLAY_ID = View.generateViewId();
    private static final int[] BINARY = {0, 1}, ORIENTATION = {0, 1, 2}, POSITIONS = {0, 1, 2, 3};
    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("zax_device", Context.MODE_PRIVATE);
    }
    static boolean binary(String key) {
        switch (key) {
            case "keep_awake": case "clock_hud": case "battery_hud": case "battery_temp": case "net_hud":
            case "reduce_fx": case "fast_cores": return true;
            default: return false;
        }
    }
    static boolean handles(String key) {
        return binary(key) || key.equals("display_rate") || key.equals("orientation")
                || key.equals("telemetry_corner") || key.equals("menu_haptics");
    }
    static int get(Activity a, String key) {
        int value = prefs(a).getInt(key, key.equals("net_hud") ? 1 : 0);  // (135: the network's indicator starts on)
        if (key.equals("display_rate") && value != 0 && mode(a,value) == null) return 0;
        return value;
    }
    static int[] choices(Activity a, String key) {
        if (key.equals("orientation") || key.equals("menu_haptics")) return ORIENTATION.clone();
        if (key.equals("telemetry_corner")) return prefs(a).contains("telemetry_x") ? new int[]{0,1,2,3,4} : POSITIONS.clone();
        if (key.equals("display_rate")) {
            TreeSet<Integer> list = new TreeSet<>(); list.add(0);
            Display d = display(a);
            if (d != null) {
                Display.Mode active = d.getMode();
                for (Display.Mode m : d.getSupportedModes())
                    if (m.getModeId()>0 && sameSize(active,m)) list.add(Math.round(m.getRefreshRate()*1000));
            }
            int[] rates = new int[list.size()]; int i=0;
            for (int rate : list) rates[i++]=rate;
            return rates;
        }
        return binary(key) ? BINARY.clone() : new int[0];
    }
    static String label(String key,int v) {
        switch(key) {
            case "orientation": return new String[]{"Automática","Horizontal normal","Horizontal invertida"}[v];
            case "telemetry_corner": return new String[]{"Arriba izquierda","Arriba derecha","Abajo izquierda","Abajo derecha","Personalizada"}[v];
            case "menu_haptics": return new String[]{"Desactivada","Suave","Firme"}[v];
            case "display_rate":
                if (v==0) return "Automática";
                java.text.NumberFormat fmt=java.text.NumberFormat.getNumberInstance(Locale.getDefault());
                fmt.setMaximumFractionDigits(2);
                return fmt.format(v/1000.0)+" Hz";
            default: return v==1?"Activado":"Desactivado";
        }
    }
    static boolean set(Activity a,String key,int value) {
        boolean allowed=false;
        for(int v:choices(a,key)) if(v==value){allowed=true;break;}
        if(!allowed)return false;
        prefs(a).edit().putInt(key,value).apply();
        if (key.equals("fast_cores")) {
            // The launcher writes the engine's start from another process: it reads this file, not these preferences.
            try { ZaxPackFiles.writeAtomic(ValHabarRuntime.fastCoresFile(a), value != 0 ? "1" : "0"); }
            catch (java.io.IOException failure) { prefs(a).edit().putInt(key, value != 0 ? 0 : 1).apply(); return false; }
        }
        if (key.equals("orientation")) a.setRequestedOrientation(orientationOverride(a,ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE));
        if (key.equals("display_rate")) applyDisplay(a,value);
        Status status=a.findViewById(OVERLAY_ID);
        if(status!=null)status.updateSettings();
        return true;
    }
    static int orientationOverride(Activity a,int fromGame) {
        if (a.getBaseContext()==null) return fromGame;
        int saved=prefs(a).getInt("orientation",0);
        if(saved==1)return ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE;
        if(saved==2)return ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE;
        return fromGame;
    }
    static void feedback(View v) {
        int strength=prefs(v.getContext()).getInt("menu_haptics",0);
        if(strength!=0)v.performHapticFeedback(strength==1?HapticFeedbackConstants.CLOCK_TICK:HapticFeedbackConstants.LONG_PRESS);
    }
    private static Display display(Activity a) {
        return a.getWindowManager().getDefaultDisplay();
    }
    private static boolean sameSize(Display.Mode a,Display.Mode b) {
        return a.getPhysicalWidth()==b.getPhysicalWidth() && a.getPhysicalHeight()==b.getPhysicalHeight();
    }
    private static Display.Mode mode(Activity a,int rate) {
        Display d=display(a);
        if(d!=null)for(Display.Mode m:d.getSupportedModes()){
            if(m.getModeId()>0 && sameSize(d.getMode(),m)&&Math.round(m.getRefreshRate()*1000)==rate)return m;
        }
        return null;
    }
    private static void applyDisplay(Activity a,int rate) {
        Display.Mode mode=rate==0?null:mode(a,rate);
        WindowManager.LayoutParams p=a.getWindow().getAttributes();
        p.preferredDisplayModeId=mode==null?0:mode.getModeId();
        a.getWindow().setAttributes(p);
    }
    static void attach(Activity a) {
        if(a.findViewById(OVERLAY_ID)!=null)return;
        Status status=new Status(a);status.setId(OVERLAY_ID);
        a.addContentView(status,new FrameLayout.LayoutParams(-1,-1));
        int orientation=get(a,"orientation");
        if(orientation!=0)a.setRequestedOrientation(orientationOverride(a,ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE));
        int saved=get(a,"display_rate");
        if(saved!=0)applyDisplay(a,saved);
    }
    private static float relative(SharedPreferences p,boolean horizontal){
        int corner=p.getInt("telemetry_corner",0);
        return ZaxHudDraft.telemetryAnchor(corner,horizontal,p.getFloat(horizontal?"telemetry_x":"telemetry_y",0f));
    }
    static void savePosition(Activity activity,float x,float y){
        SharedPreferences.Editor e=prefs(activity).edit();
        int corner=ZaxHudDraft.telemetryCorner(x,y);
        if(corner==4)e.putFloat("telemetry_x",x).putFloat("telemetry_y",y);
        e.putInt("telemetry_corner",corner).apply();
        Status view=activity.findViewById(OVERLAY_ID);
        if(view!=null)view.requestLayout();
    }
    /** (0.4.38) The clock and battery line hidden in the HUD layout editor (its switches kept as they are). */
    static boolean telemetryHidden(Activity a){return prefs(a).getInt("telemetry_hidden",0)!=0;}
    static void setTelemetryHidden(Activity a,boolean on){
        prefs(a).edit().putInt("telemetry_hidden",on?1:0).apply();
        Status status=a.findViewById(OVERLAY_ID);
        if(status!=null)status.updateSettings();
    }
    static void capturePosition(Activity a,ZaxHudDraft draft,int w,int h){
        Status v=a.findViewById(OVERLAY_ID);
        SharedPreferences p=prefs(a);
        android.util.DisplayMetrics dm=a.getResources().getDisplayMetrics();
        float pad=Math.round(7*dm.density);
        float width=v!=null && v.text.getVisibility()==View.VISIBLE && v.text.getWidth()>0 ? v.text.getWidth()
            : v!=null ? v.text.getPaint().measureText("12:00  ·  Batería 100 %  ·  Batería 35,0 °C") : 179*dm.density;
        float height=v!=null && v.text.getVisibility()==View.VISIBLE && v.text.getHeight()>0 ? v.text.getHeight()
            : v!=null ? v.text.getLineHeight() : 16*dm.density;
        draft.telemetry(relative(p,true),relative(p,false),width/w,height/h,
            (pad+(v!=null?v.getPaddingLeft():0))/w,(pad+(v!=null?v.getPaddingTop():0))/h,
            (pad+(v!=null?v.getPaddingRight():0))/w,(pad+(v!=null?v.getPaddingBottom():0))/h);
    }
    static void editing(Activity a,boolean editing){
        Status status=a.findViewById(OVERLAY_ID);
        if(status!=null){status.editing=editing;status.updateSettings();}
    }
    private static native String nativeRed();  // (zax_red.cpp: «on|in a room|members|slots|ping»)
    private static int parse(String s){try{return Integer.parseInt(s);}catch(NumberFormatException e){return 0;}}
    private static final class Status extends FrameLayout {
        final Activity activity; final TextView text; boolean listening,editing; Intent battery;
        final BroadcastReceiver receiver=new BroadcastReceiver(){
            @Override public void onReceive(Context c,Intent i) {
                if(Intent.ACTION_BATTERY_CHANGED.equals(i.getAction()))battery=i;
                refreshText();
            }
        };
        Status(Activity a) {
            super(a);activity=a;setFocusable(false);setClickable(false);
            text=new TextView(a);text.setTextColor(0xfffff5d9);
            text.setTextSize(12);text.setShadowLayer(3,0,1,0xff152015);
            text.setTypeface(Typeface.create("sans-serif-condensed",Typeface.BOLD));
            text.setGravity(Gravity.CENTER);text.setFocusable(false);text.setClickable(false);
            addView(text,new FrameLayout.LayoutParams(-2,-2));
            setOnApplyWindowInsetsListener((v,insets)->{
                int left=0,top=0,right=0,bottom=0;
                if(Build.VERSION.SDK_INT>=28 && insets.getDisplayCutout()!=null){
                    android.view.DisplayCutout c=insets.getDisplayCutout();
                    left=c.getSafeInsetLeft();top=c.getSafeInsetTop();right=c.getSafeInsetRight();bottom=c.getSafeInsetBottom();
                }
                setPadding(left,top,right,bottom);return insets;
            });
        }
        private final Runnable clearOfMenu=this::requestLayout;  // (0.4.65b: the menu opened, moved or closed: ZaxMenuArea)
        @Override protected void onAttachedToWindow(){super.onAttachedToWindow();requestApplyInsets();updateSettings();ZaxMenuArea.watch(clearOfMenu);}
        // (135) the network's part changes on its own (a room, its people, its ping): asked every 2 s while it shows
        private final Runnable netTick=new Runnable(){public void run(){
            if(!isAttachedToWindow()||text.getVisibility()!=VISIBLE||prefs(activity).getInt("net_hud",1)==0)return;
            refreshText();postDelayed(this,2000);
        }};
        @Override protected void onDetachedFromWindow(){
            removeCallbacks(netTick);
            ZaxMenuArea.unwatch(this,clearOfMenu);
            if(listening){activity.unregisterReceiver(receiver);listening=false;}
            super.onDetachedFromWindow();
        }
        void updateSettings(){
            SharedPreferences p=prefs(activity);
            setKeepScreenOn(p.getInt("keep_awake",0)!=0);
            boolean visible=!editing && p.getInt("telemetry_hidden",0)==0 &&
                (p.getInt("clock_hud",0)!=0||p.getInt("battery_hud",0)!=0||p.getInt("battery_temp",0)!=0||p.getInt("net_hud",1)!=0);
            removeCallbacks(netTick);
            if(visible&&p.getInt("net_hud",1)!=0&&isAttachedToWindow())postDelayed(netTick,2000);
            if(visible&&isAttachedToWindow()&&!listening){
                IntentFilter filter=new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
                filter.addAction(Intent.ACTION_TIME_TICK);filter.addAction(Intent.ACTION_TIME_CHANGED);
                filter.addAction(Intent.ACTION_TIMEZONE_CHANGED);
                battery=activity.registerReceiver(receiver,filter);listening=true;
            }else if(!visible&&listening){activity.unregisterReceiver(receiver);listening=false;}
            text.setVisibility(visible?VISIBLE:GONE);
            FrameLayout.LayoutParams lp=(FrameLayout.LayoutParams)text.getLayoutParams();
            lp.gravity=Gravity.TOP|Gravity.LEFT;
            int pad=Math.round(7*getResources().getDisplayMetrics().density);lp.setMargins(pad,pad,pad,pad);text.setLayoutParams(lp);
            if(visible)refreshText();
        }
        @Override protected void onLayout(boolean changed,int left,int top,int right,int bottom){
            super.onLayout(changed,left,top,right,bottom);
            FrameLayout.LayoutParams lp=(FrameLayout.LayoutParams)text.getLayoutParams();
            float rangeX=Math.max(0,getWidth()-getPaddingLeft()-getPaddingRight()-lp.leftMargin-lp.rightMargin-text.getWidth());
            float rangeY=Math.max(0,getHeight()-getPaddingTop()-getPaddingBottom()-lp.topMargin-lp.bottomMargin-text.getHeight());
            SharedPreferences p=prefs(activity);
            float tx=rangeX*relative(p,true),ty=rangeY*relative(p,false);
            text.setTranslationX(tx);
            // (0.4.65b) the line stood over the menu's «Categoría»: while the menu shows, under it (ZaxMenuArea)
            float x=getPaddingLeft()+lp.leftMargin+tx,y=getPaddingTop()+lp.topMargin+ty;
            float to=text.getVisibility()==VISIBLE?ZaxMenuArea.clearY(this,x,y,text.getWidth(),text.getHeight(),getHeight(),
                Math.round(6*getResources().getDisplayMetrics().density)):y;
            text.setTranslationY(ty+(to-y));
        }
        void refreshText(){
            SharedPreferences p=prefs(activity);java.util.ArrayList<String> parts=new java.util.ArrayList<>();
            if(p.getInt("clock_hud",0)!=0)parts.add(DateFormat.getTimeFormat(activity).format(new Date()));
            if(p.getInt("battery_hud",0)!=0){
                int level=battery==null?-1:battery.getIntExtra(BatteryManager.EXTRA_LEVEL,-1);
                int scale=battery==null?-1:battery.getIntExtra(BatteryManager.EXTRA_SCALE,-1);
                parts.add(level>=0&&scale>0?"Batería "+Math.round(100f*level/scale)+" %":"Batería —");
            }
            if(p.getInt("battery_temp",0)!=0){
                if(battery!=null&&battery.hasExtra(BatteryManager.EXTRA_TEMPERATURE))
                    parts.add(String.format(Locale.getDefault(),"Batería %.1f °C",battery.getIntExtra(BatteryManager.EXTRA_TEMPERATURE,0)/10f));
                else parts.add("Temperatura de batería —");
            }
            android.text.SpannableStringBuilder line=new android.text.SpannableStringBuilder(android.text.TextUtils.join("  ·  ",parts));
            if(p.getInt("net_hud",1)!=0)red(line);
            text.setText(line);
        }
        /** (135, approved on 1-12-2026) the network beside the time and the battery: white online outside a room, green in
         *  a room with its people and ping, struck through with the network off. */
        private void red(android.text.SpannableStringBuilder line){
            String state;
            try{state=nativeRed();}catch(UnsatisfiedLinkError engineNotLoaded){return;}
            String[] f=state.split("\\|");
            boolean on=f.length>0&&f[0].equals("1"),in=f.length>1&&f[1].equals("1");
            int members=f.length>2?parse(f[2]):0,slots=f.length>3?parse(f[3]):0,ping=f.length>4?parse(f[4]):-1;
            // (0.0.6) in English too: «En línea» stayed in Spanish beside «Battery»
            boolean en=ZaxLang.english();
            String label=!on?(en?"Network off":"Red apagada"):in?(en?"Room ":"Sala ")+members+(slots>0?"/"+slots:"")+(ping>=0?" · "+ping+" ms":""):(en?"Online":"En línea");
            int color=!on?ZaxRedIconos.GRIS:in?ZaxRedIconos.VERDE:0xfffff5d9;
            if(line.length()>0)line.append("  ·  ");
            int start=line.length();
            line.append("  ").append(label);
            int size=Math.round(text.getTextSize()*1.15f);
            android.graphics.drawable.Drawable icon=ZaxRedIconos.icono("wifi",color,size,!on);
            icon.setBounds(0,0,size,size);
            line.setSpan(new android.text.style.ImageSpan(icon,android.text.style.DynamicDrawableSpan.ALIGN_BOTTOM),start,start+1,
                android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            line.setSpan(new android.text.style.ForegroundColorSpan(color),start+2,line.length(),android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
    }
}
