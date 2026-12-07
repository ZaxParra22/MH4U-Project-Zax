package com.mh4u.projectzax;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import java.util.ArrayList;

/** Inspector over the live surface. Only its toolbar consumes touch outside editable pieces. */
final class ZaxHudScene extends LinearLayout {
    interface Listener {
        void choose(int index);
        void adjust(int property,int value);
        void defaults();
        void close(boolean save);
    }
    private final Listener listener;
    private final Spinner pieces;
    private final SeekBar slider;
    private final TextView value;
    private final Button property;
    static final int SCALE=0, OPACITY=1, TOUCH=2;
    // (0.0.4, Zax: «aunque se suba su tamaño no sube») a key could not grow past 150 %, and the factory base starts them at
    // 88 %: the size slider and the pinch now reach 200 %
    static final int SCALE_MAX=200;
    private final LinearLayout tools;
    private final TextView warning;
    private boolean refresh;
    private int field=SCALE;
    private int scale=100,alpha=100,touch=100;
    private final float unit;

    ZaxHudScene(Activity a, ArrayList<String> names, Listener listener) {
        super(a);this.listener=listener;unit=getResources().getDisplayMetrics().density;
        setOrientation(VERTICAL);
        tools=new LinearLayout(a);tools.setGravity(Gravity.CENTER_VERTICAL);addView(tools,new LayoutParams(-1,0,1));
        setPadding(dp(5),dp(2),dp(5),dp(2));setClickable(true);
        GradientDrawable bg=new GradientDrawable();bg.setColor(0xf2161616);
        bg.setCornerRadius(dp(5));bg.setStroke(dp(1),0xff909090);setBackground(bg);
        pieces=new Spinner(a,Spinner.MODE_DROPDOWN);
        ArrayAdapter<String> choices=new ArrayAdapter<String>(a,android.R.layout.simple_spinner_dropdown_item,names){
            @Override public View getView(int p,View v,android.view.ViewGroup parent){
                TextView row=(TextView)super.getView(p,v,parent);row.setTextColor(Color.WHITE);
                row.setTextSize(12);row.setSingleLine();return row;
            }
        };
        pieces.setAdapter(choices);pieces.setContentDescription("Control que se está editando");
        tools.addView(pieces,new LayoutParams(0,-1,1.3f));
        property=button("Escala",()->{field=(field+1)%3;show(scale,alpha,touch);});
        slider=new SeekBar(a);
        android.content.res.ColorStateList white=android.content.res.ColorStateList.valueOf(Color.WHITE);
        slider.setProgressTintList(white);slider.setThumbTintList(white);
        slider.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0xff777777));tools.addView(slider,new LayoutParams(0,-1,1.15f));
        value=new TextView(a);value.setGravity(Gravity.CENTER);value.setTextColor(Color.WHITE);value.setTextSize(12);
        tools.addView(value,new LayoutParams(dp(40),-1));
        button("Restablecer",listener::defaults);
        button("Cancelar",()->listener.close(false));
        button("Confirmar",()->listener.close(true));
        warning=new TextView(a);warning.setTextSize(12);warning.setGravity(Gravity.CENTER);
        warning.setSingleLine();warning.setTextColor(0xffe6d69e);
        warning.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        addView(warning,new LayoutParams(-1,-2));
        pieces.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
            public void onItemSelected(AdapterView<?> p,View v,int pos,long id){if(!refresh)listener.choose(pos);}
            public void onNothingSelected(AdapterView<?> p){}
        });
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar s,int n,boolean fromUser){if(fromUser)listener.adjust(field,minimum()+n);}
            public void onStartTrackingTouch(SeekBar s){}
            public void onStopTrackingTouch(SeekBar s){}
        });
        show(100,100,100);
    }
    private int dp(int n){return Math.round(n*unit);}
    private Button button(String caption,Runnable action){
        Button button=new Button(getContext(),null,android.R.attr.borderlessButtonStyle);
        button.setText(caption);button.setAllCaps(false);button.setMinWidth(0);button.setMinimumWidth(0);
        button.setTextColor(Color.WHITE);button.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        button.setTextSize(12);button.setSingleLine(true);button.setPadding(dp(5),0,dp(5),0);
        button.setOnClickListener(v->action.run());
        tools.addView(button,new LayoutParams(-2,-1));return button;
    }
    void select(int index){if(pieces.getSelectedItemPosition()!=index){refresh=true;pieces.setSelection(index);refresh=false;}}
    void proximity(String text){
        if(!text.contentEquals(warning.getText()))warning.setText(text);
    }
    private int minimum(){return field==TOUCH?100:field==OPACITY?25:60;}
    void show(int scalePercent,int opacityPercent,int touchPercent){
        scale=scalePercent;alpha=opacityPercent;touch=touchPercent;
        int n=field==TOUCH?touch:field==OPACITY?alpha:scale;
        String name=field==TOUCH?"Área táctil":field==OPACITY?"Opacidad":"Escala";
        property.setText(name);property.setContentDescription(name+" · tocar para cambiar de propiedad");
        slider.setContentDescription(name+" del control");
        slider.setMax((field==TOUCH?160:field==OPACITY?100:SCALE_MAX)-minimum());
        slider.setProgress(n-minimum());value.setText(n+" %");
    }
}
