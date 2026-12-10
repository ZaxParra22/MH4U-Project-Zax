// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ComposeShader;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

import java.util.function.IntConsumer;
import java.util.function.IntFunction;
import java.util.function.IntPredicate;
import java.util.function.IntSupplier;

/**
 * (0.2.0-beta, candidate 98; Zax: «quiero que el tema de los controles se vea en pantalla completa, y para redimensionar
 * botones o vista previa de cómo entra en el juego, una previsualización», docs/propuestas/2026-11-29-controles-pantalla-
 * completa.png, «sí me gusta pero que tenga coherencia») Controles on a screen of its own: its sections at the left, the
 * section's page in the middle (ZaxControlPages, through the same Kit the menu gave it), and at the right the buttons as
 * they are now, drawn by the controls themselves (ZaxMotorControls.dibujarVista) at the screen's own shape.
 */
final class ZaxControlScreen extends FrameLayout implements ZaxControlPages.Kit {
    // (135, Zax: «que el color o la barra sea acorde al menú, no con colores crema») the menu's own dark theme: black,
    // grey panels, white text; the one accent is the network's green
    private static final int FONDO=0x9e000000,PANEL=0xb3000000,  // (137, Zax: «que no tengan todo lleno de negro»)
           PANEL2=0xff262626,IVORY=ZaxControlPages.IVORY,DIM=ZaxControlPages.DIM,
            ORO=ZaxControlPages.ORO,NARANJA=ZaxControlPages.NARANJA,VERDE=ZaxControlPages.VERDE;
    // (135, Zax: «el panel de control está muy complejo, simplifícalo») five sections instead of nine: the quick switch goes
    // into Tipo de control, the colour into Estilo with the .zip styles, the controller's four pages into Mandos
    // (0.0.5c: «Custom se quita»: its profiles go with it)
    private static final String[][] SECCIONES={{"control_type","Tipo de control"},
            {"custom_lab","Macros y botones nuevos"},{"button_style","Estilo de los botones"},{"gamepad","Mandos"}};
    /** The menu's older rows, each to the section that has it now. */
    private static String seccion(String key){
        switch(key){
            case "quick_switch":return "control_type";
            case "button_color":return "button_style";
            case "gamepad_test":case "gamepad_map":case "gamepad_settings":case "gamepad_hunt":return "gamepad";
            default:return key;
        }
    }
    private static ZaxControlScreen abierta;
    private final Activity game;
    private final LinearLayout tabs,box;
    private final ScrollView scroll;
    private final Vista vista;
    private String key;

    static boolean handles(String key){key=seccion(key);for(String[] s:SECCIONES)if(s[0].equals(key))return true;return false;}
    /** (135) The open screen again, after a style came in (ZaxEstiloBotones). */
    static void refrescar(Activity a){ZaxControlScreen s=abierta;if(s!=null && s.game==a)s.render();}
    static void show(Activity a,String key){
        cerrar(a);
        ZaxControlScreen s=new ZaxControlScreen(a,key);
        a.addContentView(s,new ViewGroup.LayoutParams(-1,-1));
        abierta=s;
        ZaxMotorControls.syncVisibility(a,true);
    }
    static boolean cerrar(Activity a){
        ZaxControlScreen s=abierta;
        if(s==null)return false;
        abierta=null;
        if(s.getParent() instanceof ViewGroup)((ViewGroup)s.getParent()).removeView(s);
        ZaxMotorControls.syncVisibility(a,false);
        return true;
    }

    private ZaxControlScreen(Activity a,String key){
        super(a);game=a;this.key=seccion(key);
        // (0.0.5c, Zax chose the proposal C) the buttons as they are, drawn over the game itself, the whole screen; the
        // sections as tabs above, the page in a column at the left, the editor's way at the bottom
        setClickable(true);setBackgroundColor(0x40000000);
        vista=new Vista(a);
        addView(vista,new LayoutParams(-1,-1));
        LinearLayout arriba=new LinearLayout(a);arriba.setGravity(Gravity.CENTER_VERTICAL);arriba.setBackgroundColor(0xc8000000);
        arriba.setPadding(dp(12),dp(6),dp(12),dp(6));
        android.widget.HorizontalScrollView hs=new android.widget.HorizontalScrollView(a);hs.setHorizontalScrollBarEnabled(false);
        tabs=new LinearLayout(a);tabs.setOrientation(LinearLayout.HORIZONTAL);hs.addView(tabs);
        arriba.addView(hs,new LinearLayout.LayoutParams(0,-2,1));
        TextView volver=pastilla(ZaxLang.english()?"Back to the game ›":"Volver al juego ›",IVORY,0xff080808,()->cerrar(game));
        arriba.addView(volver,new LinearLayout.LayoutParams(-2,dp(38)));
        addView(arriba,new LayoutParams(-1,-2,Gravity.TOP));
        scroll=new ScrollView(a);box=new LinearLayout(a);box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(14),dp(10),dp(14),dp(16));scroll.addView(box);scroll.setBackgroundColor(0xd0000000);
        int ancho=Math.max(dp(340),Math.round(getResources().getDisplayMetrics().widthPixels*.42f));
        LayoutParams sl=new LayoutParams(ancho,-1,Gravity.START);sl.topMargin=dp(52);sl.bottomMargin=dp(66);sl.leftMargin=dp(12);
        addView(scroll,sl);
        LinearLayout abajo=new LinearLayout(a);abajo.setGravity(Gravity.CENTER_VERTICAL);
        TextView mover=pastilla(ZaxLang.english()?"Adjust buttons ›":"Ajustar botones ›",0xff000000,0xffffffff,()->{
            cerrar(game);ZaxMotorControls.editarHud(game,ZaxTipoControl.tipo(game)==ZaxTipoControl.CLASICO?"c_a":"stick");
        });
        mover.setGravity(Gravity.CENTER);mover.setTypeface(Typeface.DEFAULT_BOLD);
        abajo.addView(mover,new LinearLayout.LayoutParams(dp(260),dp(44)));
        TextView nota=text(ZaxLang.english()?"In the editor: drag a button to move it, pinch it to resize; guides help you line them up."
                :"En el editor: arrastra un botón para moverlo y pellízcalo para cambiar su tamaño; las guías te ayudan a alinearlos.",12,IVORY);
        nota.setPadding(dp(12),0,0,0);nota.setShadowLayer(dp(2),0,dp(1),0xff000000);
        abajo.addView(nota,new LinearLayout.LayoutParams(0,-2,1));
        LayoutParams al=new LayoutParams(-1,-2,Gravity.BOTTOM);al.leftMargin=ancho+dp(24);al.rightMargin=dp(16);al.bottomMargin=dp(12);
        addView(abajo,al);
        render();
    }
    private void render(){
        tabs.removeAllViews();
        for(String[] s:SECCIONES){
            final String k=s[0];
            boolean on=k.equals(key);
            TextView t=text(ZaxLang.t(s[1]),15,on?0xff000000:IVORY);
            t.setTypeface(Typeface.DEFAULT,on?Typeface.BOLD:Typeface.NORMAL);
            t.setPadding(dp(14),dp(8),dp(14),dp(8));
            GradientDrawable g=new GradientDrawable();g.setCornerRadius(0);
            g.setColor(on?0xffffffff:0x00000000);if(!on)g.setStroke(dp(1),0xff6a6a6a);
            t.setBackground(g);
            t.setOnClickListener(v->{ZaxDeviceSettings.feedback(v);key=k;scroll.scrollTo(0,0);render();});
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,-2);lp.setMargins(0,0,dp(6),0);
            tabs.addView(t,lp);
        }
        box.removeAllViews();
        String nombre="";for(String[] s:SECCIONES)if(s[0].equals(key))nombre=s[1];
        if(key.equals("gamepad_manual"))nombre="Ajuste a mano";  // (0.0.5c)
        TextView h=text(nombre,17,IVORY);h.setTypeface(Typeface.DEFAULT_BOLD);h.setPadding(0,0,0,dp(8));box.addView(h);
        if(key.equals("button_style"))estilo();  // (0.0.5c, Zax: «quitamos esos cambios de color, solo cargar estilo»)
        else if(key.equals("control_type")){
            ZaxControlPages.page("control_type",this);
            section("Cambio rápido");ZaxControlPages.page("quick_switch",this);
        }else if(key.equals("gamepad")){
            section("Probar y calibrar");ZaxControlPages.page("gamepad_test",this);
            section("Estilo y botones del mando");ZaxControlPages.page("gamepad_map",this);
            section("Ajustes del mando");ZaxControlPages.page("gamepad_settings",this);
            section("Para cazar");ZaxControlPages.page("gamepad_hunt",this);
            section("Ajuste a mano");ZaxControlPages.page("gamepad_manual",this);
        }else ZaxControlPages.page(key,this);
        vista.invalidate();
    }

    // ---- (135) «Estilo de los botones»: a .zip of drawings, as Citra's control skins (ZaxEstiloBotones)
    private void estilo(){
        int n=ZaxEstiloBotones.cuantos(game);
        note(n>0?"Estilo cargado: "+n+(n==1?" botón dibujado":" botones dibujados")+" a tu manera. Mira la vista previa."
                :"Botones de siempre. Carga un .zip con tus dibujos para cambiar su aspecto.");
        if(n>0)box.addView(text(ZaxEstiloBotones.resumen(game),12,DIM));  // (142: by groups)
        tool("Cargar estilo (.zip)",null,()->ZaxEstiloBotones.elegirZip(game));
        tool("Guardar la plantilla (.zip)",null,()->ZaxEstiloBotones.guardarPlantilla(game));
        if(n>0)tool("Volver al de Zax",null,()->{
            android.widget.Toast.makeText(game,ZaxLang.t(ZaxEstiloBotones.volverAlDeZax(game)),android.widget.Toast.LENGTH_SHORT).show();
            ZaxMotorControls.recargarEstilo(game);render();
        });
        note("La plantilla trae los dibujos de los botones con su nombre, por carpetas: combate, armas (los botones vivos de cada arma), Control básico, entorno y palanca. Cambia los que quieras, déjalos con el mismo nombre y comprímelos en un .zip. Un estilo nuevo reemplaza al anterior.");
    }

    // ---- «Color de los botones»: one colour for every button of every type, so they stay one set
    private void colores(){
        note("Un solo color para todos los botones, de cualquier tipo: así siguen viéndose como un mismo juego de botones. Se aplica al dibujo de cada botón; «Original» los deja como son.");
        int actual=ZaxTipoControl.colorBotones(game);
        LinearLayout fila=new LinearLayout(game);
        int[] pre={0,0xffffcd82,0xffff8c28,0xff78d282,0xff6eaaff,0xfff06e5a,0xffc896ff,0xff9fe8ff};
        for(int c:pre){
            View v=new View(game);
            GradientDrawable g=new GradientDrawable();g.setShape(GradientDrawable.OVAL);g.setColor(c==0?0xfff5f5f5:c);
            g.setStroke(dp(c==actual?3:1),c==actual?NARANJA:0xff5a5a60);v.setBackground(g);
            v.setOnClickListener(x->{ZaxDeviceSettings.feedback(x);poner(c);render();});
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(34),dp(34));lp.setMargins(dp(3),dp(6),dp(3),dp(6));
            fila.addView(v,lp);
        }
        box.addView(fila);
        box.addView(text("El primero es «Original».",11,DIM));
        section("Código del color");
        final Selector sel=new Selector(game,actual==0?0xfff5f5f5:actual);
        EditText hex=new EditText(game);hex.setSingleLine(true);hex.setTextColor(IVORY);hex.setTextSize(15);
        hex.setHint("#RRGGBB");hex.setHintTextColor(0xff77777c);
        hex.setText(actual==0?"":String.format("#%06X",actual&0xffffff));
        hex.setBackgroundTintList(ColorStateList.valueOf(DIM));
        hex.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(7)});
        final boolean[] solo={false};
        hex.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int a,int b,int c){}
            public void onTextChanged(CharSequence s,int a,int b,int c){}
            public void afterTextChanged(Editable s){
                if(solo[0])return;
                String t=s.toString().trim();if(t.startsWith("#"))t=t.substring(1);
                if(t.length()!=6)return;
                try{int c=0xff000000|Integer.parseInt(t,16);poner(c);sel.color(c);vista.invalidate();}catch(NumberFormatException ignored){}
            }
        });
        box.addView(hex,new LinearLayout.LayoutParams(dp(150),-2));
        section("Selector");
        sel.alCambiar=c->{
            poner(c);
            solo[0]=true;hex.setText(String.format("#%06X",c&0xffffff));solo[0]=false;
            vista.invalidate();
        };
        box.addView(sel,new LinearLayout.LayoutParams(-1,dp(170)));
        note("Arrastra en el cuadro (más claro o más vivo) y en la barra (el tono). El código se puede copiar para compartir el mismo color.");
        tool("Restablecer · Original",null,()->{poner(0);render();});
    }
    private void poner(int c){ZaxTipoControl.colorBotones(game,c);ZaxMotorControls.aplicarColorEn(game);}

    /** A colour chosen as other programs do: a square of lightness and vividness, and a bar of hues. */
    static final class Selector extends View{
        interface Cambio{void cambio(int color);}
        Cambio alCambiar;
        private final float[] hsv=new float[3];
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF cuadro=new RectF(),barra=new RectF();
        private int toca;
        Selector(Context c,int color){super(c);Color.colorToHSV(color,hsv);}
        void color(int c){Color.colorToHSV(c,hsv);invalidate();}
        @Override protected void onDraw(Canvas c){
            float w=getWidth(),h=getHeight(),m=h*.06f;
            cuadro.set(m,m,w-m,h*.74f);barra.set(m,h*.82f,w-m,h-m);
            Shader s=new LinearGradient(cuadro.left,0,cuadro.right,0,Color.WHITE,Color.HSVToColor(new float[]{hsv[0],1,1}),Shader.TileMode.CLAMP);
            Shader v=new LinearGradient(0,cuadro.top,0,cuadro.bottom,Color.WHITE,Color.BLACK,Shader.TileMode.CLAMP);
            p.setStyle(Paint.Style.FILL);p.setShader(new ComposeShader(v,s,PorterDuff.Mode.MULTIPLY));
            c.drawRoundRect(cuadro,m,m,p);
            int[] tonos=new int[7];for(int i=0;i<7;i++)tonos[i]=Color.HSVToColor(new float[]{i*60f,1,1});
            p.setShader(new LinearGradient(barra.left,0,barra.right,0,tonos,null,Shader.TileMode.CLAMP));
            c.drawRoundRect(barra,barra.height()/2,barra.height()/2,p);
            p.setShader(null);
            float x=cuadro.left+hsv[1]*cuadro.width(),y=cuadro.top+(1-hsv[2])*cuadro.height();
            p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(m*.5f);p.setColor(Color.BLACK);c.drawCircle(x,y,m*1.3f,p);
            p.setColor(Color.WHITE);c.drawCircle(x,y,m*1.0f,p);
            float bx=barra.left+hsv[0]/360f*barra.width();
            p.setColor(Color.WHITE);c.drawCircle(bx,barra.centerY(),barra.height()*.62f,p);
        }
        @Override public boolean onTouchEvent(MotionEvent e){
            if(e.getActionMasked()==MotionEvent.ACTION_DOWN){
                toca=e.getY()>=barra.top-barra.height()?2:1;
                getParent().requestDisallowInterceptTouchEvent(true);
            }
            if(toca==1){
                hsv[1]=Math.max(0,Math.min(1,(e.getX()-cuadro.left)/cuadro.width()));
                hsv[2]=1-Math.max(0,Math.min(1,(e.getY()-cuadro.top)/cuadro.height()));
            }else if(toca==2)hsv[0]=Math.max(0,Math.min(359.9f,(e.getX()-barra.left)/barra.width()*360f));
            if(e.getActionMasked()==MotionEvent.ACTION_UP||e.getActionMasked()==MotionEvent.ACTION_CANCEL)toca=0;
            invalidate();
            if(alCambiar!=null)alCambiar.cambio(Color.HSVToColor(hsv));
            return true;
        }
    }

    /** The buttons as they are now, drawn by the controls themselves, over a plain scene of the screen's own shape. */
    private final class Vista extends View{
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        Vista(Context c){super(c);}
        @Override protected void onDraw(Canvas c){
            float w=getWidth(),h=getHeight();
            float[] real=ZaxMotorControls.medida(game);
            c.save();
            if(real!=null && real[0]>0 && real[1]>0)c.scale(w/real[0],h/real[1]);
            ZaxMotorControls.dibujarVista(game,c);
            c.restore();
            postInvalidateDelayed(250);
        }
    }

    // ---- the Kit (ZaxControlPages draws its pages with these)
    public Activity game(){return game;}
    public LinearLayout box(){return box;}
    public int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
    public TextView text(String s,int size,int color){
        TextView t=new TextView(game);t.setText(s);t.setTextColor(color);t.setTextSize(size);t.setIncludeFontPadding(false);
        t.setLineSpacing(dp(2),1f);return t;
    }
    public void note(String s){TextView v=text(s,12,DIM);v.setPadding(0,dp(3),0,dp(7));box.addView(v);}
    public void section(String s){
        TextView v=text(s.toUpperCase(java.util.Locale.ROOT),11,ORO);v.setLetterSpacing(.08f);v.setPadding(0,dp(12),0,dp(5));box.addView(v);
    }
    private TextView pastilla(String s,int color,int fondo,Runnable r){
        TextView b=text(s,13,color);b.setPadding(dp(12),dp(9),dp(12),dp(9));
        GradientDrawable g=new GradientDrawable();g.setCornerRadius(0);g.setColor(fondo);b.setBackground(g);
        b.setOnClickListener(v->{ZaxDeviceSettings.feedback(v);r.run();});
        return b;
    }
    public void tool(String title,String icon,Runnable r){
        TextView b=pastilla(title,IVORY,PANEL2,r);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.setMargins(0,dp(3),0,dp(3));
        box.addView(b,lp);
    }
    public void segmented(String title,String[] labels,int selected,IntPredicate set){
        if(title!=null && !title.isEmpty())box.addView(text(title,13,IVORY));
        LinearLayout row=new LinearLayout(game);
        // (many or long names: two rows' worth wrap by halves)
        int porFila=labels.length>4?(labels.length+1)/2:labels.length;
        LinearLayout col=new LinearLayout(game);col.setOrientation(LinearLayout.VERTICAL);
        for(int i=0;i<labels.length;i++){
            if(i%porFila==0){row=new LinearLayout(game);col.addView(row,new LinearLayout.LayoutParams(-1,dp(38)));}
            final int index=i;boolean on=i==selected;
            TextView chip=text(labels[i],12,on?0xff080808:IVORY);chip.setGravity(Gravity.CENTER);
            chip.setTypeface(Typeface.DEFAULT,on?Typeface.BOLD:Typeface.NORMAL);
            GradientDrawable g=new GradientDrawable();g.setCornerRadius(0);g.setColor(on?ORO:0xff0a0a0a);g.setStroke(dp(1.2f),on?ORO:0xff666666);  // (171, Zax: «esos cuadros… que sean negros»)
            chip.setBackground(g);
            chip.setOnClickListener(v->{ZaxDeviceSettings.feedback(v);if(index!=selected && set.test(index))again();});
            LinearLayout.LayoutParams cell=new LinearLayout.LayoutParams(0,-1,1);cell.setMargins(dp(2),dp(3),dp(2),dp(3));
            row.addView(chip,cell);
        }
        box.addView(col);
    }
    public void toggle(String title,IntSupplier read,IntConsumer write){
        Switch s=new Switch(game);s.setText(title);s.setTextColor(IVORY);s.setTextSize(14);
        s.setChecked(read.getAsInt()==1);
        int[][] states={{android.R.attr.state_checked},{}};
        s.setThumbTintList(new ColorStateList(states,new int[]{0xffffffff,0xff8a8a8a}));
        s.setTrackTintList(new ColorStateList(states,new int[]{0xffffffff,0xff000000}));  // (135: black and white)
        s.setOnCheckedChangeListener((b,on)->{write.accept(on?1:0);vista.invalidate();});
        box.addView(s,new LinearLayout.LayoutParams(-1,dp(44)));
    }
    public void bar(String title,int value,int min,int max,IntPredicate set,IntFunction<String> label){
        LinearLayout head=new LinearLayout(game);head.setPadding(0,dp(8),0,0);
        head.addView(text(title,13,IVORY),new LinearLayout.LayoutParams(0,-2,1));
        TextView val=text(label.apply(value),13,DIM);head.addView(val);
        box.addView(head);
        SeekBar seek=new SeekBar(game);seek.setMax(max-min);seek.setProgress(value-min);
        seek.setThumbTintList(ColorStateList.valueOf(IVORY));seek.setProgressTintList(ColorStateList.valueOf(NARANJA));
        seek.setProgressBackgroundTintList(ColorStateList.valueOf(0xff3a3a3a));
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onStartTrackingTouch(SeekBar s){}
            public void onStopTrackingTouch(SeekBar s){}
            public void onProgressChanged(SeekBar s,int progress,boolean user){
                if(!user)return;
                if(set.test(min+progress)){val.setText(label.apply(min+progress));vista.invalidate();}
            }
        });
        box.addView(seek,new LinearLayout.LayoutParams(-1,dp(34)));
    }
    public void again(){post(()->{int y=scroll.getScrollY();render();scroll.post(()->scroll.scrollTo(0,y));});}
    public void close(){cerrar(game);}
}
