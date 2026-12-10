// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.Layout;
import android.view.DisplayCutout;
import android.view.Gravity;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.Locale;

/** A touch keyboard belonging to the port. It edits the current game request over the SDL scene. */
public final class ZaxNameKeyboard extends FrameLayout {
    private boolean throughToGear;
    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        // (162, Zax: «que el icono de ajustes no desaparezca») a finger that goes down on the gear is the gear's: the
        // keyboard lets it through to the controls under it, for the whole gesture
        if(event.getActionMasked()==MotionEvent.ACTION_DOWN){
            int[] g=getContext() instanceof Activity?ZaxMotorControls.gearBox((Activity)getContext()):null;
            throughToGear=g!=null && event.getRawX()>=g[0] && event.getRawX()<g[2] && event.getRawY()>=g[1] && event.getRawY()<g[3];
        }
        if(throughToGear){
            if(event.getActionMasked()==MotionEvent.ACTION_UP||event.getActionMasked()==MotionEvent.ACTION_CANCEL){
                throughToGear=false;
            }
            return false;
        }
        ZaxPanelContact.onDown(this,event);
        return super.dispatchTouchEvent(event);
    }

    public interface Listener {
        void edited(String value);
        boolean accepted(String value);
        void cancelled();
    }
    private enum Page { LETTERS, DIGITS, SIGNS, ACCENTS }
    private final Listener listener;
    private final ZaxNameText model;
    private final boolean light,allowCancel;
    private final int ink,muted;
    private final LinearLayout bank, bankRight, namePanel, commands;
    private final NameField field;
    private final TextView title,count,notice;
    private final ActionKey left,right;
    private ActionKey delete;
    private Page page=Page.LETTERS;
    private boolean upper,numbersOnly,closed,finishing;
    private int measuredH=-1,measuredW=-1,keyboardRow,capacity=10;
    private boolean chat;  // (171) the room chat's line: the field in the middle, between the two halves of keys
    private static final int WRAP=ViewGroup.LayoutParams.WRAP_CONTENT,MATCH=ViewGroup.LayoutParams.MATCH_PARENT;

    public static ZaxNameKeyboard show(Activity activity,String prompt,String initial,int maxUtf16,
                                       boolean cancelAllowed,Listener listener){
        if(listener==null)throw new IllegalArgumentException("Keyboard listener required");
        ZaxNameKeyboard keyboard=new ZaxNameKeyboard(activity,prompt,initial,maxUtf16,cancelAllowed,listener);
        FrameLayout host=activity.findViewById(android.R.id.content);
        host.addView(keyboard,new FrameLayout.LayoutParams(MATCH,MATCH));
        keyboard.requestFocus();keyboard.requestApplyInsets();
        return keyboard;
    }
    /** Explicit rehearsal. The listener is local to this window; it has no game request or serial. */
    static void showPreview(Activity activity){
        if(activity.isFinishing()||activity.isDestroyed())return;
        Dialog preview=new Dialog(activity,android.R.style.Theme_Translucent_NoTitleBar_Fullscreen);
        ZaxNameKeyboard content=new ZaxNameKeyboard(activity,"Prueba de escritura","",10,true,new Listener(){
            public void edited(String value){}
            public boolean accepted(String value){
                preview.dismiss();
                android.widget.Toast.makeText(activity,ZaxLang.t("Prueba finalizada. El texto se descartó."),android.widget.Toast.LENGTH_SHORT).show();
                return true;
            }
            public void cancelled(){preview.dismiss();}
        });
        content.setAccessibilityPaneTitle("Prueba local del teclado");
        content.showError("Solo para probar las teclas.");
        preview.setContentView(content);
        android.view.Window window=preview.getWindow();
        if(window!=null){
            window.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT));
            window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            window.setDimAmount(0f);
            window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
            android.view.WindowManager.LayoutParams params=window.getAttributes();
            params.layoutInDisplayCutoutMode=activity.getWindow().getAttributes().layoutInDisplayCutoutMode;
            window.setAttributes(params);
            window.getDecorView().setSystemUiVisibility(activity.getWindow().getDecorView().getSystemUiVisibility());
        }
        preview.show();
        if(window!=null)window.setLayout(MATCH,MATCH);
        content.requestFocus();content.requestApplyInsets();
    }
    private ZaxNameKeyboard(Activity game,String prompt,String initial,int maxUtf16,boolean cancelAllowed,Listener callback){
        super(game);
        listener=callback;model=new ZaxNameText(initial,maxUtf16);allowCancel=cancelAllowed;
        light=false;  // (135: the dark theme only)
        ink=light?0xff2b261d:0xfff8efdc;muted=light?0xff574a37:0xffd1c6ae;
        setBackgroundColor(android.graphics.Color.TRANSPARENT);setClickable(true);setFocusableInTouchMode(true);
        setAccessibilityPaneTitle("Teclado del juego");setPadding(dp(8),dp(4),dp(6),dp(4));
        namePanel=new LinearLayout(game);namePanel.setOrientation(LinearLayout.VERTICAL);
        namePanel.setGravity(Gravity.CENTER_VERTICAL);
        namePanel.setBackground(new ZaxKeyboardSurface(ZaxKeyboardSurface.Material.PANEL,light));
        title=text(prompt==null||prompt.trim().isEmpty()?"Nombre":prompt,17,ink);
        title.setTypeface(Typeface.create("serif",Typeface.BOLD));title.setMaxLines(2);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);namePanel.addView(title,new LinearLayout.LayoutParams(MATCH,WRAP));
        field=new NameField(game);field.setId(View.generateViewId());title.setLabelFor(field.getId());
        namePanel.addView(field,new LinearLayout.LayoutParams(MATCH,dp(86)));
        count=text("",13,muted);count.setGravity(Gravity.END);
        namePanel.addView(count,new LinearLayout.LayoutParams(MATCH,WRAP));
        notice=text("",13,ink);notice.setMaxLines(2);notice.setVisibility(GONE);
        notice.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);namePanel.addView(notice);
        commands=new LinearLayout(game);commands.setGravity(Gravity.CENTER_VERTICAL);
        left=icon("left","Mover cursor a la izquierda",()->{model.left();refresh();});
        right=icon("right","Mover cursor a la derecha",()->{model.right();refresh();});
        bank=new LinearLayout(game);bank.setOrientation(LinearLayout.VERTICAL);
        bank.setBackgroundColor(android.graphics.Color.TRANSPARENT);
        bank.setPadding(0,dp(3),0,dp(3));
        // (0.2.0-beta 161, Zax chose «B · partido para pulgares»: «que el texto se escriba en ese recuadro rojo y sea así
        // el teclado») the keys in two halves at the foot of the screen, one for each thumb, the game in the middle; the
        // text where the game shows its own name plate (the creation's red plate, top left), with no panel round it
        bankRight=new LinearLayout(game);bankRight.setOrientation(LinearLayout.VERTICAL);
        bankRight.setBackgroundColor(android.graphics.Color.TRANSPARENT);
        bankRight.setPadding(0,dp(3),0,dp(3));
        namePanel.setBackground(null);title.setVisibility(GONE);
        // (161) the text on the game's red plate itself: no box of ours, white letters with a dark edge
        android.graphics.drawable.GradientDrawable plate=new android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,new int[]{0xff781e1c,0xff5c1715});
        plate.setCornerRadius(dp(3));
        field.setBackground(plate);field.setTextColor(0xffffffff);
        field.setShadowLayer(dp(2),0,dp(1),0xff1a0606);field.setTypeface(Typeface.create("sans-serif-condensed",Typeface.BOLD));
        count.setTextColor(0xffffffff);count.setShadowLayer(dp(2),0,dp(1),0xff000000);
        notice.setShadowLayer(dp(2),0,dp(1),0xff000000);notice.setTextColor(0xffffd27a);
        addView(namePanel);addView(bank);addView(bankRight);
        keyboardRow=dp(46);rebuildKeys();refresh();
    }
    private int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private TextView text(String s,int sp,int color){
        TextView t=new TextView(getContext());t.setText(s);t.setTextSize(sp);t.setTextColor(color);return t;
    }
    private LinearLayout.LayoutParams weighted(int h){
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,h,1);
        int gap=dp(1);lp.setMargins(gap,gap,gap,gap);return lp;
    }
    @Override public WindowInsets onApplyWindowInsets(WindowInsets insets){
        DisplayCutout cut=insets.getDisplayCutout();
        setPadding(dp(8)+(cut==null?0:cut.getSafeInsetLeft()),dp(4)+(cut==null?0:cut.getSafeInsetTop()),
                dp(6)+(cut==null?0:cut.getSafeInsetRight()),dp(4)+(cut==null?0:cut.getSafeInsetBottom()));
        return super.onApplyWindowInsets(insets);
    }
    // (161) the split keyboard's geometry: each half a third of the width, at the foot; the field over the game's red
    // name plate (in the picture's top left: 13 % across, 16 % down, 22 % wide)
    private int halfW,rowsH;
    @Override protected void onMeasure(int widthSpec,int heightSpec){
        int w=MeasureSpec.getSize(widthSpec),h=MeasureSpec.getSize(heightSpec);setMeasuredDimension(w,h);
        int availW=Math.max(1,w-getPaddingLeft()-getPaddingRight()),availH=Math.max(1,h-getPaddingTop()-getPaddingBottom());
        halfW=Math.max(dp(150),Math.round(availW*.34f));
        int maxColumns=5;
        if(maxColumns!=capacity){capacity=maxColumns;rebuildKeys();}
        int rows=Math.max(bank.getChildCount(),bankRight.getChildCount());
        int newRow=Math.max(1,Math.min(dp(44),Math.round(availH*.46f)/Math.max(1,rows)));
        if(newRow!=keyboardRow){keyboardRow=newRow;resizeRows();}
        if(availW!=measuredW||availH!=measuredH){
            measuredW=availW;measuredH=availH;
            namePanel.setPadding(0,0,0,0);
            // (161, measured on Zax's phone: the game writes the name on its plate itself, from 18.75 % across, its
            // capitals 3.6 % of the height tall, centred at 19.9 % down) ours lies exactly over the game's, in the plate's
            // red, so the plate's icon (from 13.6 % to 18 %) stays in sight and the two texts are one
            field.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,h*.05f);
            field.setPadding(Math.round(w*.0045f),0,dp(4),0);
            field.getLayoutParams().height=Math.round(h*.062f);
        }
        namePanel.measure(MeasureSpec.makeMeasureSpec(Math.round(w*(chat?.30f:.156f)),MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(availH,MeasureSpec.AT_MOST));
        bank.measure(MeasureSpec.makeMeasureSpec(halfW,MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(availH,MeasureSpec.AT_MOST));
        bankRight.measure(MeasureSpec.makeMeasureSpec(halfW,MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(availH,MeasureSpec.AT_MOST));
    }
    @Override protected void onLayout(boolean changed,int l,int t,int r,int b){
        int w=getWidth(),h=getHeight();
        int fx=Math.round(w*.183f),fy=Math.round(h*.199f-h*.031f);
        if(chat){fx=(w-namePanel.getMeasuredWidth())/2;fy=Math.round(h*.66f);}  // (171: in the middle, under the lines)
        namePanel.layout(fx,fy,fx+namePanel.getMeasuredWidth(),fy+namePanel.getMeasuredHeight());
        int bottom=h-getPaddingBottom();
        // (162) the gear stays at hand (bottom left): the left half starts past it
        int lx=getPaddingLeft();
        int[] g=getContext() instanceof Activity?ZaxMotorControls.gearBox((Activity)getContext()):null;
        if(g!=null){
            int[] me=new int[2];getLocationOnScreen(me);
            if(g[3]-me[1]>bottom-bank.getMeasuredHeight() && g[0]-me[0]<w/3)lx=Math.max(lx,g[2]-me[0]+dp(6));
        }
        bank.layout(lx,bottom-bank.getMeasuredHeight(),lx+bank.getMeasuredWidth(),bottom);
        int rx=w-getPaddingRight()-bankRight.getMeasuredWidth();
        bankRight.layout(rx,bottom-bankRight.getMeasuredHeight(),rx+bankRight.getMeasuredWidth(),bottom);
    }
    /** (171, Zax, 6-12-2026: «el chat, cuando se presione el icono, salga al medio con el teclado que hemos integrado
     *  para escribir, y al presionar un vacío o el icono de chat regresamos a la partida») The keyboard as the room
     *  chat's: the line is written in the middle of the screen, between the two halves of keys, in a plain dark bar
     *  (not on the creation's red plate); a touch on anything that is not a key, or the phone's back key, closes it. */
    public void chatLayout(){
        chat=true;
        android.graphics.drawable.GradientDrawable bar=new android.graphics.drawable.GradientDrawable();
        bar.setColor(0x99000000);bar.setStroke(dp(1),0x66dcdcdc);bar.setCornerRadius(dp(14));
        field.setBackground(bar);
        setOnClickListener(v->cancel());
        setOnKeyListener((v,code,e)->{
            if(code!=android.view.KeyEvent.KEYCODE_BACK)return false;
            if(e.getAction()==android.view.KeyEvent.ACTION_UP)cancel();
            return true;
        });
        measuredW=-1;requestLayout();
    }
    /** Start the actual digit pad when the game requests one. */
    public void numeric(boolean onlyDigits){
        if(numbersOnly==onlyDigits)return;
        numbersOnly=onlyDigits;model.numeric(onlyDigits);page=onlyDigits?Page.DIGITS:Page.LETTERS;rebuildKeys();
    }
    public void inputFilters(int mask,int maximumDigits){model.filters(mask,maximumDigits);}
    public void replaceFromGame(String value){
        if(!closed&&model.replaceFromGame(value)){clearNotice();refresh();}
    }
    public void showError(String message){
        if(closed)return;notice.setText(message==null?"":message);notice.setVisibility(message==null||message.isEmpty()?GONE:VISIBLE);
    }
    private void clearNotice(){if(notice.getVisibility()==VISIBLE){notice.setVisibility(GONE);notice.setText("");}}
    private void refresh(){
        if(!model.value().contentEquals(field.getText()))field.setText(model.value());
        field.invalidate();
        count.setText(model.length()+" / "+model.maximum());
        count.setContentDescription(model.length()+" de "+model.maximum()+" unidades de texto");
        left.setEnabled(model.caret()>0);right.setEnabled(model.caret()<model.length());
        if(delete!=null)delete.setEnabled(model.caret()>0);
    }
    private void insert(String s){
        if(closed)return;
        if(s.codePoints().anyMatch(cp->cp>0xffff)){showError("El juego no dibuja este carácter.");return;}
        if(model.insert(s)){changed();return;}
        if(!s.isEmpty())showError(s.length()>model.maximum()-model.length()?"Has llegado al límite de texto.":"Este carácter no se admite aquí.");
    }
    private void erase(){if(!closed&&model.erase())changed();}
    private void changed(){clearNotice();refresh();listener.edited(model.value());}
    private void commit(){
        if(closed||finishing)return;
        finishing=true;
        try{if(listener.accepted(model.value()))dismiss();}finally{finishing=false;}
    }
    private void cancel(){
        if(closed||finishing||!allowCancel)return;
        finishing=true;
        try{listener.cancelled();dismiss();}finally{finishing=false;}
    }
    public boolean back(){
        if(closed)return false;
        if(allowCancel)cancel();else showError("El juego requiere confirmar este texto.");
        return true;
    }
    public void dismiss(){
        if(closed)return;
        closed=true;if(delete!=null)delete.stopRepeating();
        if(getParent() instanceof ViewGroup)((ViewGroup)getParent()).removeView(this);
    }
    private ActionKey icon(String id,String description,Runnable action){
        return new ActionKey(getContext(),id,description,action);
    }
    private final class ActionKey extends Button {
        
        private boolean repeat,holding;
        private final Runnable repeated=new Runnable(){
            @Override public void run(){if(holding&&isEnabled()&&!closed){performClick();postDelayed(this,65);}}
        };
        ActionKey(Context c,String id,String name,Runnable action){
            super(c);
            style(this);setContentDescription(name);setText(actionLabel(id));setWillNotDraw(false);
            boolean pageKey=id.equals("numbers")||id.equals("letters")||id.equals("symbols")||id.equals("accent")||id.equals("space");
            setTypeface(Typeface.create("sans-serif",Typeface.BOLD));setTextSize(pageKey?15:23);
            setOnClickListener(v->action.run());
        }
        void stopRepeating(){holding=false;removeCallbacks(repeated);setPressed(false);}
        @Override protected void onDetachedFromWindow(){stopRepeating();super.onDetachedFromWindow();}
        @Override public boolean onTouchEvent(MotionEvent e){
            if(!repeat || (!isEnabled()&&!holding))return super.onTouchEvent(e);
            switch(e.getActionMasked()){
                case MotionEvent.ACTION_DOWN:
                    holding=true;setPressed(true);performClick();postDelayed(repeated,ViewConfiguration.getLongPressTimeout());return true;
                case MotionEvent.ACTION_MOVE:
                    if(e.getX()<0||e.getY()<0||e.getX()>getWidth()||e.getY()>getHeight())stopRepeating();return true;
                case MotionEvent.ACTION_UP:case MotionEvent.ACTION_CANCEL:stopRepeating();return true;
                default:return true;
            }
        }
    }
    private static String actionLabel(String id){
        switch(id){
            case "letters":return "ABC";
            case "numbers":return "123";
            case "symbols":return "#+=";
            case "accent":return "ÁÉ";
            case "space":return "Espacio";
            case "left":return "◀";
            case "right":return "▶";
            case "accept":return "✓";
            case "cancel":return "↶";
            case "backspace":return "⌫";
            case "shift_on":return "⇪";
            case "shift":return "⇧";
            default:throw new IllegalArgumentException("Unknown keyboard action "+id);
        }
    }
    private final class CharacterKey extends Button {
        private final String letter;
        CharacterKey(String value){
            super(ZaxNameKeyboard.this.getContext());letter=value;style(this);setText(value);setContentDescription(value);
            setHorizontallyScrolling(false);
            setTypeface(Typeface.create("serif",Typeface.BOLD));
            setShadowLayer(dp(1),0,Math.max(1,dp(1)),light?0xfffff5d8:0xff131813);
            setWillNotDraw(false);setOnClickListener(v->insert(letter));
        }
        @Override protected void onDraw(Canvas canvas){
            // TextView handles scrolling, bidi and font scale for the actual legend.
            super.onDraw(canvas);
            int saved=canvas.save();
            canvas.translate(getScrollX(),getScrollY());
            ZaxHuntLegend.drawStamp(canvas,letter,getWidth(),getHeight(),ink);
            canvas.restoreToCount(saved);
        }
    }
    private void style(Button b){
        b.setAllCaps(false);b.setMinimumWidth(0);b.setMinWidth(0);b.setMinimumHeight(0);b.setMinHeight(0);
        b.setPadding(0,0,0,0);b.setSingleLine(true);b.setIncludeFontPadding(false);b.setTextColor(ink);
        b.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));b.setTextSize(19);
        b.setGravity(Gravity.CENTER);b.setBackground(new ZaxKeyboardSurface(ZaxKeyboardSurface.Material.KEY,light));b.setStateListAnimator(null);
    }
    private final class NameField extends TextView {
        private final Paint caretPaint=new Paint(Paint.ANTI_ALIAS_FLAG);
        NameField(Context c){
            super(c);setTextSize(23);setTextColor(ink);setSingleLine(true);setHorizontallyScrolling(true);
            setBackground(new ZaxKeyboardField(light));setPadding(dp(20),0,dp(20),0);setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
            setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));setHint("…");setHintTextColor(muted);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);setFocusable(false);setClickable(false);caretPaint.setColor(ink);caretPaint.setStrokeWidth(dp(2));
        }
        private float textY(){Layout layout=getLayout();return layout==null?0:(getHeight()-layout.getHeight())*.5f;}
        @Override protected void onDraw(Canvas c){
            Layout layout=getLayout();if(layout==null){super.onDraw(c);return;}
            int offset=Math.min(model.caret(),layout.getText().length());
            float caretX=layout.getPrimaryHorizontal(offset);
            int visible=Math.max(1,getWidth()-getPaddingLeft()-getPaddingRight()-dp(3));
            int next=Math.max(0,Math.round(caretX)-visible);
            if(caretX>=getScrollX() && caretX<=getScrollX()+visible)next=getScrollX();
            if(next!=getScrollX())scrollTo(next,0);
            super.onDraw(c);int line=layout.getLineForOffset(offset);
            float x=getPaddingLeft()+caretX;
            c.drawLine(x,textY()+layout.getLineTop(line)+dp(2),x,textY()+layout.getLineBottom(line)-dp(2),caretPaint);
        }
    }
    private LinearLayout row(){return row(bank);}
    private LinearLayout rowR(){return row(bankRight);}
    private LinearLayout row(LinearLayout into){
        LinearLayout r=new LinearLayout(getContext());r.setGravity(Gravity.CENTER);
        into.addView(r,new LinearLayout.LayoutParams(MATCH,keyboardRow));return r;
    }
    private void resizeRows(){
        for(LinearLayout b:new LinearLayout[]{bank,bankRight})
            for(int i=0;i<b.getChildCount();i++){View row=b.getChildAt(i);row.getLayoutParams().height=keyboardRow;}
    }
    private void put(LinearLayout row,View v,float weight){
        if(v.getParent() instanceof ViewGroup)((ViewGroup)v.getParent()).removeView(v);  // (161: ◀ ▶ move with the pages)
        LinearLayout.LayoutParams lp=weighted(MATCH);lp.weight=weight;row.addView(v,lp);
    }
    private void chars(LinearLayout row,String chars){
        for(int i=0;i<chars.length();){
            int cp=chars.codePointAt(i);i+=Character.charCount(cp);
            String s=new String(Character.toChars(cp));
            final String value=upper&&(page==Page.LETTERS||page==Page.ACCENTS)?s.toUpperCase(Locale.ROOT):s;
            put(row,new CharacterKey(value),1);
        }
    }
    private void compactChars(String letters){
        StringBuilder part=new StringBuilder();int cells=0;
        for(int offset=0;offset<letters.length();){
            int cp=letters.codePointAt(offset);offset+=Character.charCount(cp);part.appendCodePoint(cp);
            if(++cells==capacity){chars(row(),part.toString());part.setLength(0);cells=0;}
        }
        if(cells>0)chars(row(),part.toString());
    }
    private void eraseKey(LinearLayout r){
        delete=icon("backspace","Borrar carácter. Mantén pulsado para repetir.",this::erase);delete.repeat=true;put(r,delete,1.25f);
    }
    private void shift(LinearLayout r){
        ActionKey key=icon(upper?"shift_on":"shift",upper?"Cambiar a minúsculas":"Cambiar a mayúsculas",()->{upper=!upper;rebuildKeys();});
        key.setSelected(upper);put(r,key,1.2f);
    }
    private void pageKey(LinearLayout r,Page next,String id,String label){
        put(r,icon(id,label,()->{page=next;clearNotice();rebuildKeys();}),1);
    }
    private void rebuildKeys(){
        if(delete!=null)delete.stopRepeating();bank.removeAllViews();bankRight.removeAllViews();
        commands.removeAllViews();
        if(numbersOnly){
            chars(row(),"123");chars(row(),"456");chars(row(),"789");
            LinearLayout r=rowR();chars(r,"0");eraseKey(r);
            LinearLayout c=rowR();put(c,left,1);put(c,right,1);
            if(allowCancel)put(c,icon("cancel","Cancelar entrada de texto",this::cancel),1);
            put(c,icon("accept","Aceptar texto",this::commit),1.3f);
        }else{
            // (161) each page in two halves: the left thumb's and the right thumb's
            String[] l,rr;
            switch(page){
                case ACCENTS:l=new String[]{"áéí","àèì","âêî"};rr=new String[]{"óúü","òùñ","ôû"};break;
                case DIGITS:l=new String[]{"12345",".,+-/"};rr=new String[]{"67890",""};break;
                case SIGNS:l=new String[]{"¿?¡!@","()[]{","._/'\""};rr=new String[]{"#$%&*","}+–=:",",;<>"+(char)92};break;
                default:l=new String[]{"qwert","asdfg","zxcv"};rr=new String[]{"yuiop","hjklñ","bnm"};break;
            }
            for(int i=0;i<l.length;i++){
                LinearLayout a=row();
                if(i==l.length-1 && (page==Page.LETTERS||page==Page.ACCENTS))shift(a);
                chars(a,l[i]);
                LinearLayout b=rowR();
                if(!rr[i].isEmpty())chars(b,rr[i]);
                if(i==l.length-1)eraseKey(b);
            }
            LinearLayout a=row();
            if(page!=Page.LETTERS)pageKey(a,Page.LETTERS,"letters","Letras");
            if(page!=Page.DIGITS)pageKey(a,Page.DIGITS,"numbers","Números");
            if(page!=Page.SIGNS)pageKey(a,Page.SIGNS,"symbols","Signos");
            put(a,icon("space","Espacio",()->insert(" ")),2.2f);
            LinearLayout b=rowR();
            if(page!=Page.ACCENTS)pageKey(b,Page.ACCENTS,"accent","Vocales acentuadas y diéresis");
            put(b,left,1);put(b,right,1);
            if(allowCancel)put(b,icon("cancel","Cancelar entrada de texto",this::cancel),1);
            put(b,icon("accept","Aceptar texto",this::commit),1.4f);
        }
        if(delete!=null)delete.setEnabled(model.caret()>0);
    }
    @Override public boolean dispatchKeyEvent(KeyEvent e){
        if(closed)return super.dispatchKeyEvent(e);
        int code=e.getKeyCode();
        if(code==KeyEvent.KEYCODE_ESCAPE||code==KeyEvent.KEYCODE_BACK){
            if(e.getAction()==KeyEvent.ACTION_UP)back();return true;
        }
        if(code==KeyEvent.KEYCODE_ENTER||code==KeyEvent.KEYCODE_NUMPAD_ENTER){
            if(e.getAction()==KeyEvent.ACTION_UP)commit();return true;
        }
        if(code==KeyEvent.KEYCODE_DEL){if(e.getAction()==KeyEvent.ACTION_DOWN)erase();return true;}
        if(code==KeyEvent.KEYCODE_DPAD_LEFT||code==KeyEvent.KEYCODE_DPAD_RIGHT){
            if(findFocus()==this||findFocus()==field){
                if(e.getAction()==KeyEvent.ACTION_DOWN){if(code==KeyEvent.KEYCODE_DPAD_LEFT)model.left();else model.right();refresh();}
                return true;
            }
        }
        int cp=e.getUnicodeChar();
        if(!e.isCtrlPressed()&&!e.isAltPressed() && cp>0 && (cp&KeyCharacterMap.COMBINING_ACCENT)==0 && !Character.isISOControl(cp)){
            if(e.getAction()==KeyEvent.ACTION_DOWN)insert(new String(Character.toChars(cp)));return true;
        }
        return super.dispatchKeyEvent(e);
    }
}
