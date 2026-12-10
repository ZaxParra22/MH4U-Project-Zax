// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import java.util.ArrayList;

/**
 * (0.0.5c, Zax: «tamaño, opacidad y posición en un solo hub… que no tape el ajuste; cuando no se seleccione ninguno,
 * estén escondidos») «Ajustar botones»: one panel over the live surface for the chosen button (or all of them) with its
 * size, opacity, touch area and position. With nothing chosen only a thin strip stays (how to choose, Todos, Cancelar,
 * Guardar); with a button chosen the panel stands on the side of the screen away from it (ZaxMotorControls places it),
 * and with Todos in the middle, where the buttons are not. Straight edges, black and white.
 */
final class ZaxHudScene extends FrameLayout {
    interface Listener {
        void choose(int index);
        void adjust(int property,int value);
        /** Moves the chosen button by a step of the screen (in hundredths: -1, 0 or 1 on each axis). */
        void nudge(int dx,int dy);
        /** Todos (true) or back to nothing chosen (false). */
        void all(boolean on);
        void deselect();
        void defaults();
        void close(boolean save);
    }
    private final Listener listener;
    static final int SCALE=0, OPACITY=1, TOUCH=2;
    // (0.0.4, Zax: «aunque se suba su tamaño no sube») a key could not grow past 150 %, and the factory base starts them at
    // 88 %: the size slider and the pinch now reach 200 %
    static final int SCALE_MAX=200;
    private final float unit;
    private final LinearLayout strip, panel;
    private final TextView title, warning, horizontal, vertical, hint;
    private final Bar[] bars=new Bar[3];
    private final View positionBlock;
    private final Button oneButton, allButton;
    private final ArrayList<String> names;
    private boolean everyone, chosen;

    ZaxHudScene(Activity a, ArrayList<String> names, Listener listener) {
        super(a);this.listener=listener;this.names=names;unit=getResources().getDisplayMetrics().density;
        setClickable(true);
        // ── the strip: nothing chosen ──
        strip=new LinearLayout(a);strip.setGravity(Gravity.CENTER_VERTICAL);strip.setPadding(dp(10),0,dp(4),0);
        strip.setBackground(face(0xe6000000));
        hint=text(L("Toca un botón para ajustarlo","Tap a button to adjust it"),13,false);
        hint.setTextColor(0xffd8d8d8);
        strip.addView(hint,new LinearLayout.LayoutParams(0,-1,1));
        strip.addView(plate(L("Todos","All"),false,()->listener.all(true)),new LinearLayout.LayoutParams(-2,dp(34)));
        strip.addView(gap(6));
        strip.addView(plate(L("Cancelar","Cancel"),false,()->listener.close(false)),new LinearLayout.LayoutParams(-2,dp(34)));
        strip.addView(gap(6));
        strip.addView(plate(L("Guardar","Save"),true,()->listener.close(true)),new LinearLayout.LayoutParams(-2,dp(34)));
        addView(strip,new LayoutParams(-1,-1));
        // ── the panel: a button (or all) chosen ──
        panel=new LinearLayout(a);panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackground(face(0xeb000000));
        ScrollView scroll=new ScrollView(a);scroll.setFillViewport(true);scroll.setVerticalScrollBarEnabled(false);
        LinearLayout body=new LinearLayout(a);body.setOrientation(LinearLayout.VERTICAL);body.setPadding(dp(14),dp(10),dp(14),dp(6));
        scroll.addView(body,new ScrollView.LayoutParams(-1,-2));
        panel.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout head=new LinearLayout(a);head.setGravity(Gravity.CENTER_VERTICAL);
        title=text(L("Ajustar botones","Adjust buttons"),17,true);
        head.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        head.addView(plate(L("Listo","Done"),false,listener::deselect),new LinearLayout.LayoutParams(-2,dp(32)));
        body.addView(head);
        LinearLayout target=new LinearLayout(a);
        allButton=plate(L("Todos","All"),false,()->listener.all(true));
        oneButton=plate("",false,()->{});
        target.addView(allButton,new LinearLayout.LayoutParams(0,dp(36),1));
        target.addView(gap(6));
        target.addView(oneButton,new LinearLayout.LayoutParams(0,dp(36),1.4f));
        body.addView(target,top(10));
        body.addView(rule(),ruleAt(12));
        bars[SCALE]=new Bar(L("Tamaño","Size"),60,SCALE_MAX,SCALE);
        bars[OPACITY]=new Bar(L("Opacidad","Opacity"),25,100,OPACITY);
        bars[TOUCH]=new Bar(L("Área táctil","Touch area"),100,160,TOUCH);
        for(Bar b:bars)body.addView(b.row,top(10));
        LinearLayout position=new LinearLayout(a);position.setOrientation(LinearLayout.VERTICAL);
        position.addView(rule(),ruleAt(12));
        position.addView(text(L("Posición","Position"),14,true),top(10));
        horizontal=new TextView(a);vertical=new TextView(a);
        position.addView(stepper(L("Horizontal","Horizontal"),horizontal,1,0),top(6));
        position.addView(stepper(L("Vertical","Vertical"),vertical,0,1),top(4));
        TextView drag=text(L("o arrástralo: se pega a las guías y a los demás botones","or drag it: it snaps to the guides and the other buttons"),12,false);
        drag.setTextColor(0xffbdbdbd);position.addView(drag,top(4));
        positionBlock=position;body.addView(position);
        warning=text("",12,false);warning.setTextColor(0xffd8d8d8);
        warning.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(warning,top(10));
        LinearLayout foot=new LinearLayout(a);foot.setPadding(dp(14),dp(6),dp(14),dp(10));
        foot.addView(plate(L("Restablecer","Reset"),false,listener::defaults),new LinearLayout.LayoutParams(0,dp(38),1));
        foot.addView(gap(6));
        foot.addView(plate(L("Cancelar","Cancel"),false,()->listener.close(false)),new LinearLayout.LayoutParams(0,dp(38),1));
        foot.addView(gap(6));
        foot.addView(plate(L("Guardar","Save"),true,()->listener.close(true)),new LinearLayout.LayoutParams(0,dp(38),1));
        panel.addView(foot,new LinearLayout.LayoutParams(-1,-2));
        addView(panel,new LayoutParams(-1,-1));
        target(-1,false);
    }
    private static String L(String es,String en){return ZaxLang.english()?en:es;}
    private int dp(float n){return Math.round(n*unit);}
    private GradientDrawable face(int color){
        GradientDrawable g=new GradientDrawable();g.setColor(color);g.setCornerRadius(0);g.setStroke(Math.max(1,dp(1)),0xffffffff);return g;
    }
    private View gap(int w){View v=new View(getContext());v.setLayoutParams(new LinearLayout.LayoutParams(dp(w),1));return v;}
    private View rule(){View v=new View(getContext());v.setBackgroundColor(0x66ffffff);v.setLayoutParams(new LinearLayout.LayoutParams(-1,Math.max(1,dp(1))));return v;}
    private LinearLayout.LayoutParams top(int m){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=dp(m);return p;}
    /** (0.0.6) the line between blocks: one pixel tall. With top() («as tall as its content») a View with no content
     *  took all the room the panel had left, and the bars and the position were pushed out of sight under a grey block */
    private LinearLayout.LayoutParams ruleAt(int m){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,Math.max(1,dp(1)));p.topMargin=dp(m);return p;}
    private TextView text(String s,float size,boolean bold){
        TextView t=new TextView(getContext());t.setText(s);t.setTextSize(size);t.setTextColor(Color.WHITE);
        t.setTypeface(Typeface.DEFAULT,bold?Typeface.BOLD:Typeface.NORMAL);t.setGravity(Gravity.CENTER_VERTICAL);return t;
    }
    /** A sharp plate: white with black letters when it is the main one or chosen, black with a white edge otherwise. */
    private Button plate(String caption,boolean primary,Runnable action){
        Button b=new Button(getContext(),null,android.R.attr.borderlessButtonStyle);
        b.setText(caption);b.setAllCaps(false);b.setMinWidth(0);b.setMinimumWidth(0);b.setMinHeight(0);b.setMinimumHeight(0);
        b.setTypeface(Typeface.DEFAULT,Typeface.BOLD);b.setTextSize(12.5f);b.setSingleLine(true);b.setPadding(dp(12),0,dp(12),0);
        b.setStateListAnimator(null);paint(b,primary);
        b.setOnClickListener(v->action.run());return b;
    }
    private void paint(Button b,boolean on){
        GradientDrawable g=new GradientDrawable();g.setCornerRadius(0);g.setColor(on?0xffffffff:0xff000000);
        g.setStroke(Math.max(1,dp(1)),0xffffffff);b.setBackground(g);b.setTextColor(on?Color.BLACK:Color.WHITE);
    }
    /** A small triangle pointing left or right, drawn (no glyph). */
    private View arrow(boolean left,Runnable step){
        View v=new View(getContext()){
            final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);final Path path=new Path();
            @Override protected void onDraw(Canvas c){
                float w=getWidth(),h=getHeight(),s=Math.min(w,h)*.22f,cx=w/2,cy=h/2;path.reset();
                if(left){path.moveTo(cx+s*.7f,cy-s);path.lineTo(cx+s*.7f,cy+s);path.lineTo(cx-s*.8f,cy);}
                else{path.moveTo(cx-s*.7f,cy-s);path.lineTo(cx-s*.7f,cy+s);path.lineTo(cx+s*.8f,cy);}
                path.close();p.setColor(isPressed()?0xffbdbdbd:Color.WHITE);c.drawPath(path,p);
            }
        };
        v.setClickable(true);v.setContentDescription(left?"−":"+");
        // held, it repeats (a step every 70 ms after 380 ms)
        final Runnable[] again=new Runnable[1];
        // (only while the finger is still on it and it is on the screen: a panel hidden under the finger stops it)
        again[0]=()->{if(!v.isPressed()||!v.isShown())return;step.run();v.postDelayed(again[0],70);};
        v.setOnTouchListener((view,e)->{
            switch(e.getActionMasked()){
                case android.view.MotionEvent.ACTION_DOWN:view.setPressed(true);step.run();view.postDelayed(again[0],380);view.invalidate();return true;
                case android.view.MotionEvent.ACTION_UP:case android.view.MotionEvent.ACTION_CANCEL:
                    view.setPressed(false);view.removeCallbacks(again[0]);view.invalidate();return true;
            }
            return true;
        });
        return v;
    }
    private LinearLayout stepper(String name,TextView value,int dx,int dy){
        LinearLayout row=new LinearLayout(getContext());row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(text(name,13,false),new LinearLayout.LayoutParams(0,dp(34),1));
        row.addView(arrow(true,()->listener.nudge(-dx,-dy)),new LinearLayout.LayoutParams(dp(38),dp(34)));
        value.setTextColor(Color.WHITE);value.setTextSize(13);value.setTypeface(Typeface.DEFAULT,Typeface.BOLD);value.setGravity(Gravity.CENTER);
        row.addView(value,new LinearLayout.LayoutParams(dp(58),dp(34)));
        row.addView(arrow(false,()->listener.nudge(dx,dy)),new LinearLayout.LayoutParams(dp(38),dp(34)));
        return row;
    }
    private final class Bar {
        final LinearLayout row;final SeekBar seek;final TextView value;final int min,max,property;int current;
        Bar(String name,int min,int max,int property){
            this.min=min;this.max=max;this.property=property;
            row=new LinearLayout(getContext());row.setOrientation(LinearLayout.VERTICAL);
            LinearLayout line=new LinearLayout(getContext());
            line.addView(text(name,13,true),new LinearLayout.LayoutParams(0,-2,1));
            value=text("",13,true);line.addView(value,new LinearLayout.LayoutParams(-2,-2));
            row.addView(line);
            LinearLayout control=new LinearLayout(getContext());control.setGravity(Gravity.CENTER_VERTICAL);
            control.addView(arrow(true,()->set(current-1)),new LinearLayout.LayoutParams(dp(34),dp(34)));
            seek=new SeekBar(getContext());seek.setMax(max-min);
            ColorStateList white=ColorStateList.valueOf(Color.WHITE);
            seek.setProgressTintList(white);seek.setThumbTintList(white);
            seek.setProgressBackgroundTintList(ColorStateList.valueOf(0xff6a6a6a));
            seek.setContentDescription(name);
            control.addView(seek,new LinearLayout.LayoutParams(0,dp(34),1));
            control.addView(arrow(false,()->set(current+1)),new LinearLayout.LayoutParams(dp(34),dp(34)));
            row.addView(control);
            seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
                public void onProgressChanged(SeekBar s,int n,boolean user){if(user)set(min+n);}
                public void onStartTrackingTouch(SeekBar s){}
                public void onStopTrackingTouch(SeekBar s){}
            });
        }
        void set(int n){n=Math.max(min,Math.min(max,n));if(n==current)return;listener.adjust(property,n);}
        void show(int n){current=n;seek.setProgress(n-min);value.setText(n+" %");}
    }

    /** Which button the panel is for: an index of the names, -1 for none; all: Todos. */
    void target(int index,boolean all){
        everyone=all;chosen=all || index>=0;
        strip.setVisibility(chosen?GONE:VISIBLE);
        panel.setVisibility(chosen?VISIBLE:GONE);
        paint(allButton,all);
        if(index>=0 && index<names.size()){
            oneButton.setText(L("Solo ","Only ")+ZaxLang.t(names.get(index)));  // (0.0.6) the name in English too («Only Confirmar»)paint(oneButton,!all);oneButton.setEnabled(true);
        }else{oneButton.setText(L("Toca uno","Tap one"));paint(oneButton,false);}
        title.setText(all?L("Todos los botones","All the buttons"):L("Ajustar botones","Adjust buttons"));
        bars[TOUCH].row.setVisibility(all?GONE:VISIBLE);
        positionBlock.setVisibility(all?GONE:VISIBLE);
        if(all)warning.setText(L("Cambia todos a la vez, cada uno en su proporción.","Changes all of them at once, each in its proportion."));
    }
    boolean panelShown(){return chosen;}
    boolean everyone(){return everyone;}
    /** Kept for callers of the former toolbar: the chosen button by its index. */
    void select(int index){target(index,false);}
    void proximity(String text){if(!everyone && !text.contentEquals(warning.getText()))warning.setText(text);}
    void show(int scalePercent,int opacityPercent,int touchPercent){
        bars[SCALE].show(scalePercent);bars[OPACITY].show(opacityPercent);bars[TOUCH].show(touchPercent);
    }
    void place(float x,float y){
        horizontal.setText(Math.round(x*100)+" %");vertical.setText(Math.round(y*100)+" %");
    }
}
