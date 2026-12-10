// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.function.IntConsumer;
import java.util.function.IntFunction;
import java.util.function.IntPredicate;
import java.util.function.IntSupplier;

/**
 * (0.2.0-beta, candidate 96) The pages of Menú › Controles › «Tipo de control» and «Mandos», as Zax approved them in
 * docs/propuestas/2026-11-29-tipo-de-control-1..3-de-3.png and 2026-11-29-mandos-1..2-de-2.png: the three types, the
 * Custom profiles and their templates, the button lab with its test bench, and the controller's live test, calibration,
 * buttons and settings. Built with the menu's own pieces (ZaxRadial hands them over as a Kit).
 */
final class ZaxControlPages {
    private ZaxControlPages() {}

    interface Kit {
        Activity game();
        LinearLayout box();
        int dp(float n);
        TextView text(String s,int size,int color);
        void note(String s);
        void section(String s);
        void tool(String title,String icon,Runnable r);
        void segmented(String title,String[] labels,int selected,IntPredicate set);
        void toggle(String title,IntSupplier read,IntConsumer write);
        void bar(String title,int value,int min,int max,IntPredicate set,IntFunction<String> label);
        void again();
        void close();
    }
    // (135, Zax: «acorde al menú, no con colores crema») the menu's dark theme: white text, grey secondary, and the one
    // accent (what is on, chosen or pressed) the network's green
    // (135, Zax: «blanco y negro, nada de verde o café») what is on or chosen: white
    static final int IVORY=0xfff5f5f5,DIM=0xffcccccc,ORO=0xfff5f5f5,NARANJA=0xffffffff,VERDE=0xffffffff;

    static boolean handles(String key){
        switch(key){
            case "control_type":case "custom_profiles":case "custom_lab":case "quick_switch":
            case "gamepad_test":case "gamepad_map":case "gamepad_settings":case "gamepad_hunt":case "gamepad_manual":return true;
            default:return false;
        }
    }
    static void page(String key,Kit k){
        switch(key){
            case "control_type":tipos(k);break;
            case "custom_profiles":perfiles(k);break;
            case "custom_lab":laboratorio(k);break;
            case "quick_switch":
                k.toggle("Cambio rápido",()->ZaxTipoControl.cambioRapido(k.game())?1:0,v->ZaxTipoControl.cambioRapido(k.game(),v==1));
                k.note(L("Mantén el engranaje un segundo durante la partida: sale la lista de tipos para cambiar sin abrir el menú.","Hold the gear for a second while playing: the list of types shows, to switch without opening the menu."));
                break;
            case "gamepad_test":prueba(k);break;
            case "gamepad_map":mapa(k);break;
            case "gamepad_settings":ajustesMando(k);break;
            case "gamepad_hunt":ajustesCaza(k);break;
            case "gamepad_manual":manual(k);break;
            default:break;
        }
    }
    private static void aplicar(Kit k){ZaxMotorControls.aplicarTipoEn(k.game());}

    // ════════════════════════════════════ Tipo de control ════════════════════════════════════
    private static final String[] TIPO_DESC={
        "Botones propios que cambian solos con el arma y el momento: botones vivos, carga y brillo.",
        "Los botones de la 3DS en su sitio. Puedes asignarles macros (Macros y botones nuevos) y ponerles tu skin: guarda la plantilla, dibuja tus botones y cárgala en «Estilo de los botones».",
        ""};
    /** (0.0.5c, Zax chose the proposal C: «cada tipo guarda su sitio o el comportamiento del botón… a Zax Control dale
     *  efectos y partículas que destaquen más») the two types: Zax Control a living card (sparks, a band of light), Control
     *  básico a plain one; a touch puts the type in use, and the buttons behind show it. */
    private static void tipos(Kit k){
        Context c=k.game();
        int actual=ZaxTipoControl.tipo(c);
        for(int t=0;t<2;t++){
            final int tipo=t;
            String nombre=ZaxLang.t(ZaxTipoControl.TIPOS[t])+"   ·   "+(t==actual?L("En uso","In use"):L("Usar","Use"))+(t==0?"   ·   "+L("recomendado","recommended"):"");
            Runnable usar=()->{if(tipo==ZaxTipoControl.tipo(c))return;ZaxTipoControl.tipo(c,tipo);aplicar(k);k.again();};
            View fila;
            if(t==0){
                ZaxBotonVivo v=new ZaxBotonVivo(c,"",null,true,usar);v.dosLineas(nombre,ZaxLang.t(TIPO_DESC[0]));fila=v;
            }else{
                LinearLayout f2=new LinearLayout(c);f2.setOrientation(LinearLayout.VERTICAL);f2.setGravity(Gravity.CENTER_VERTICAL);
                f2.setPadding(k.dp(14),k.dp(8),k.dp(10),k.dp(8));f2.setBackground(new ZaxMenuSurface(t==actual));f2.setClickable(true);
                TextView n=k.text(nombre,18,IVORY);n.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);f2.addView(n);
                TextView d=k.text(ZaxLang.t(TIPO_DESC[1]),13,DIM);d.setPadding(0,k.dp(4),0,0);f2.addView(d);
                f2.setOnClickListener(v->{ZaxDeviceSettings.feedback(v);usar.run();});
                fila=f2;
            }
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,t==0?k.dp(96):-2);lp.setMargins(0,k.dp(4),0,k.dp(6));
            k.box().addView(fila,lp);
        }
        k.note(L("Cada tipo guarda su sitio y el comportamiento de sus botones: lo que muevas o crees en uno no cambia el otro. Detrás ves cómo quedan sobre el juego. Con un mando, los botones de la pantalla se apartan solos.",
                 "Each type keeps its own places and how its buttons behave: what you move or make in one doesn't change the other. Behind, you see how they look over the game. With a controller, the on-screen buttons step aside."));
    }
    private static TextView boton(Kit k,String s,int color,Runnable r){
        TextView b=k.text(s,13,color);
        b.setPadding(k.dp(12),k.dp(7),k.dp(12),k.dp(7));
        android.graphics.drawable.GradientDrawable g=new android.graphics.drawable.GradientDrawable();
        g.setCornerRadius(0);g.setColor(0xff262626);b.setBackground(g);
        b.setOnClickListener(v->{ZaxDeviceSettings.feedback(v);r.run();});
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-2,-2);lp.setMargins(k.dp(6),k.dp(4),0,0);b.setLayoutParams(lp);
        return b;
    }

    /** A type's look in small: the stick, and its buttons as dots where they go. */
    static final class Vista extends View{
        private final int tipo;private final JSONObject perfil;
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        Vista(Context c,int tipo,JSONObject perfil){super(c);this.tipo=tipo;this.perfil=perfil;}
        @Override protected void onDraw(Canvas c){
            float w=getWidth(),h=getHeight();
            p.setStyle(Paint.Style.FILL);p.setColor(0xff2a3326);c.drawRoundRect(new RectF(0,0,w,h),h*.1f,h*.1f,p);
            p.setColor(0xff3c4a35);c.drawRect(0,h*.55f,w,h,p);
            anillo(c,w*.17f,h*.70f,h*.16f,0xffd8cfb0);
            int base=tipo==ZaxTipoControl.CLASICO?ZaxTipoControl.BASE_CLASICO:tipo==ZaxTipoControl.ZAX?ZaxTipoControl.BASE_ZAX:
                     perfil==null?ZaxTipoControl.BASE_ZAX:perfil.optInt("base",1);
            if(base==ZaxTipoControl.BASE_ZAX){
                disco(c,w*.82f,h*.74f,h*.17f,0xffd9a441);
                float[][] a={{.68f,.80f},{.70f,.52f},{.86f,.40f},{.95f,.60f},{.60f,.62f}};
                for(float[] q:a)disco(c,w*q[0],h*q[1],h*.09f,0xffb08a50);
            }else if(base==ZaxTipoControl.BASE_CLASICO){
                float cx=w*.84f,cy=h*.60f,d=h*.14f;
                for(int i=0;i<4;i++)anillo(c,cx+(i==1?d:i==3?-d:0),cy+(i==0?-d:i==2?d:0),h*.065f,0xffe0e0e6);
                p.setColor(0xffe0e0e6);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(Math.max(1,h*.02f));
                c.drawRoundRect(new RectF(w*.04f,h*.08f,w*.22f,h*.20f),h*.06f,h*.06f,p);
                c.drawRoundRect(new RectF(w*.78f,h*.08f,w*.96f,h*.20f),h*.06f,h*.06f,p);
                c.drawRect(w*.33f,h*.72f,w*.37f,h*.94f,p);c.drawRect(w*.29f,h*.80f,w*.41f,h*.86f,p);
                p.setStyle(Paint.Style.FILL);
            }else {
                p.setColor(0xffd8cfb0);c.drawCircle(w*.06f,h*.2f,h*.05f,p);
            }
            // (171: each type shows its own lab buttons)
            JSONArray b=tipo==ZaxTipoControl.CUSTOM?(perfil!=null?perfil.optJSONArray("botones"):null)
                       :ZaxTipoControl.portador(getContext(),tipo).optJSONArray("botones");
            for(int i=0;b!=null && i<b.length();i++){
                JSONObject q=b.optJSONObject(i);if(q==null)continue;
                int col=ZaxTipoControl.borde(q);
                anillo(c,w*(.56f+.09f*(i%4)),h*(.22f+.18f*((i/4)%3)),h*.07f,col);
            }
        }
        private void disco(Canvas c,float x,float y,float r,int col){
            p.setStyle(Paint.Style.FILL);p.setColor(0xff222018);c.drawCircle(x,y,r,p);
            p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(Math.max(1.5f,r*.16f));p.setColor(col);c.drawCircle(x,y,r,p);p.setStyle(Paint.Style.FILL);
        }
        private void anillo(Canvas c,float x,float y,float r,int col){
            p.setStyle(Paint.Style.FILL);p.setColor(0xaa1c1c20);c.drawCircle(x,y,r,p);
            p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(Math.max(1.2f,r*.14f));p.setColor(col);c.drawCircle(x,y,r,p);p.setStyle(Paint.Style.FILL);
        }
    }

    // ════════════════════════════════════ Perfiles Custom ════════════════════════════════════
    private static void perfiles(Kit k){
        Context c=k.game();
        JSONArray a=ZaxTipoControl.perfiles(c);
        int actual=ZaxTipoControl.actual(c);
        String[] nombres=new String[a.length()];
        for(int i=0;i<a.length();i++)nombres[i]=a.optJSONObject(i).optString("nombre","Perfil");
        k.segmented("Perfil en uso",nombres,actual,i->{ZaxTipoControl.actual(c,i);ZaxTipoControl.tipo(c,ZaxTipoControl.CUSTOM);aplicar(k);return true;});
        JSONObject p=a.optJSONObject(actual);
        if(p!=null){
            k.section("Nombre");
            k.box().addView(campo(k,p.optString("nombre",""),24,s->{
                try{p.put("nombre",s.trim().isEmpty()?"Perfil":s.trim());ZaxTipoControl.guardarActual(c,p);}catch(JSONException ignored){}
            }));
            String[] bases={"En blanco","Copia de Zax Control","Copia de Clásico 3DS"};
            k.segmented("Plantilla de este perfil",bases,p.optInt("base",1),i->{
                try{p.put("base",i);ZaxTipoControl.guardarActual(c,p);aplicar(k);}catch(JSONException ignored){}return true;
            });
            k.note("En blanco: solo la palanca, el engranaje y el menú; todo lo demás lo pones tú. Las copias traen los botones de ese tipo, en sus mismos sitios, para cambiar lo que quieras.");
        }
        k.section("Perfiles");
        if(a.length()<ZaxTipoControl.MAX_PERFILES)
            k.tool("Nuevo perfil (copia de Zax Control)","edit_hud",()->{
                a.put(ZaxTipoControl.nuevo((ZaxLang.english()?"Profile ":"Perfil ")+(a.length()+1),ZaxTipoControl.BASE_ZAX,false));  // (224: named in the language chosen)
                ZaxTipoControl.guardar(c,a);ZaxTipoControl.actual(c,a.length()-1);aplicar(k);k.again();
            });
        if(p!=null && a.length()<ZaxTipoControl.MAX_PERFILES)
            k.tool("Duplicar este perfil","edit_hud",()->{
                try{
                    JSONObject d=new JSONObject(p.toString());
                    d.put("nombre",p.optString("nombre",ZaxLang.english()?"Profile":"Perfil")+(ZaxLang.english()?" (copy)":" (copia)")).put("clave",ZaxTipoControl.nuevo("",0,false).optString("clave"));
                    a.put(d);ZaxTipoControl.guardar(c,a);ZaxTipoControl.actual(c,a.length()-1);aplicar(k);k.again();
                }catch(JSONException ignored){}
            });
        if(p!=null)k.tool("Exportar (copia el perfil)","save",()->{
            ClipboardManager cb=(ClipboardManager)c.getSystemService(Context.CLIPBOARD_SERVICE);
            if(cb!=null)cb.setPrimaryClip(ClipData.newPlainText("Perfil Zax",p.toString()));
            try{
                java.io.File dir=new java.io.File(c.getExternalFilesDir(null),"perfiles");dir.mkdirs();
                try(java.io.FileOutputStream o=new java.io.FileOutputStream(new java.io.File(dir,p.optString("nombre","perfil").replaceAll("[^A-Za-z0-9 _-]","_")+".json"))){
                    o.write(p.toString(2).getBytes("UTF-8"));
                }
            }catch(Exception ignored){}
            android.widget.Toast.makeText(c,ZaxLang.t("Perfil copiado: pégalo donde quieras compartirlo"),android.widget.Toast.LENGTH_SHORT).show();
        });
        if(a.length()<ZaxTipoControl.MAX_PERFILES)k.tool("Importar (pega un perfil copiado)","folder",()->{
            ClipboardManager cb=(ClipboardManager)c.getSystemService(Context.CLIPBOARD_SERVICE);
            CharSequence t=cb==null||cb.getPrimaryClip()==null||cb.getPrimaryClip().getItemCount()==0?null:cb.getPrimaryClip().getItemAt(0).getText();
            try{
                JSONObject n=new JSONObject(t==null?"":t.toString());
                if(!n.has("botones") || !n.has("base"))throw new JSONException("no es un perfil");
                n.put("clave",ZaxTipoControl.nuevo("",0,false).optString("clave"));
                a.put(n);ZaxTipoControl.guardar(c,a);ZaxTipoControl.actual(c,a.length()-1);aplicar(k);k.again();
            }catch(JSONException e){
                android.widget.Toast.makeText(c,ZaxLang.t("Lo copiado no es un perfil de Zax"),android.widget.Toast.LENGTH_SHORT).show();
            }
        });
        if(p!=null && a.length()>1)k.tool("Borrar este perfil","close",()->{
            JSONArray b=new JSONArray();for(int i=0;i<a.length();i++)if(i!=actual)b.put(a.opt(i));
            ZaxTipoControl.guardar(c,b);ZaxTipoControl.actual(c,0);aplicar(k);k.again();
        });
        k.note("Hasta "+ZaxTipoControl.MAX_PERFILES+" perfiles. Cada uno guarda sus botones y sus sitios. Exportar copia el perfil como texto (y lo deja en la carpeta de la app, «perfiles»); Importar lo crea desde lo copiado.");
    }
    private static EditText campo(Kit k,String valor,int max,java.util.function.Consumer<String> cambio){
        EditText t=new EditText(k.game());t.setText(valor);t.setTextColor(IVORY);t.setTextSize(15);t.setSingleLine(true);
        t.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(max)});
        t.setBackgroundTintList(android.content.res.ColorStateList.valueOf(DIM));
        t.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int a,int b,int d){}
            public void onTextChanged(CharSequence s,int a,int b,int d){}
            public void afterTextChanged(Editable s){cambio.accept(s.toString());}
        });
        return t;
    }

    // ════════════════════════════════════ Laboratorio ════════════════════════════════════
    private static int labBoton=-1;
    private static void laboratorio(Kit k){
        Context c=k.game();
        // (171, Zax: «los botones creados en 3DS se quedan en 3DS») the buttons of the type in use, and only its own
        final int tipoLab=ZaxTipoControl.tipo(c);
        JSONObject p=ZaxTipoControl.portador(c);
        JSONArray bs=p.optJSONArray("botones");
        if(bs==null){bs=new JSONArray();try{p.put("botones",bs);}catch(JSONException ignored){}}
        if(labBoton>=bs.length())labBoton=-1;
        if(labBoton<0){
            k.note((tipoLab==ZaxTipoControl.CUSTOM?"Perfil «"+p.optString("nombre","")+"»":"Botones de "+ZaxTipoControl.TIPOS[tipoLab]+": solo salen con ese tipo de control")+". Crea un botón en cinco pasos: qué hace, cómo se pulsa, cómo se ve, cuándo sale, y pruébalo en el banco antes de colocarlo.");
            final JSONArray lista=bs;
            for(int i=0;i<bs.length();i++){
                final int n=i;JSONObject b=bs.optJSONObject(i);
                k.tool(ZaxTipoControl.nombre(b)+"  ·  "+resumen(b),"edit_hud",()->{labBoton=n;k.again();});
            }
            if(bs.length()<16)k.tool("+ Crear botón","edit_hud",()->{
                int id=0;for(int i=0;i<lista.length();i++)id=Math.max(id,lista.optJSONObject(i).optInt("id",0)+1);
                lista.put(ZaxTipoControl.botonNuevo(id));
                ZaxTipoControl.guardarPortador(c,p);aplicar(k);labBoton=lista.length()-1;k.again();
            });
            return;
        }
        final JSONObject b=bs.optJSONObject(labBoton);
        final JSONArray lista=bs;
        // (0.0.4, Zax: «aunque se suba su tamaño no sube») each change also goes to the buttons in play: before, only a change
        // of type rebuilt them, so a new size, form, colour or name stayed as it was on screen
        Runnable guardar=()->{ZaxTipoControl.guardarPortador(c,p);aplicar(k);};
        k.tool("‹ Botones del perfil","close",()->{labBoton=-1;k.again();});
        // 1 · what it does
        k.section("1 · Qué hace");
        k.segmented("",ZaxTipoControl.QUE,b.optInt("que",1),i->{put(b,"que",i);guardar.run();return true;});
        int que=b.optInt("que",1);
        if(que==ZaxTipoControl.QUE_FUNCION){
            k.segmented("Función",new String[]{"Fijar","Saltar escena","Menú","Patada","Diálogo"},b.optInt("funcion",0),
                    i->{put(b,"funcion",i);guardar.run();return true;});
            k.note("Función: "+ZaxTipoControl.FUNCION[b.optInt("funcion",0)]+".");
        }else{
            k.note(que==ZaxTipoControl.QUE_BOTON?"Toca un botón de la consola.":
                   que==ZaxTipoControl.QUE_COMBINACION?"Toca los botones que se pulsan a la vez (se marcan en verde).":
                   "Toca los botones en orden: cada toque es un paso; entre pasos hay una pausa corta.");
            Consola consola=new Consola(c,b.optInt("mascara",0),i->{
                int bit=ZaxTipoControl.CONSOLA[i];
                if(que==ZaxTipoControl.QUE_BOTON)put(b,"mascara",bit);
                else if(que==ZaxTipoControl.QUE_COMBINACION)put(b,"mascara",b.optInt("mascara",0)^bit);
                else {
                    JSONArray pasos=b.optJSONArray("pasos");if(pasos==null){pasos=new JSONArray();put(b,"pasos",pasos);}
                    if(pasos.length()<12)pasos.put(new JSONArray().put(bit).put(90).put(80));
                    put(b,"mascara",bit);
                }
                guardar.run();k.again();
            });
            k.box().addView(consola,new LinearLayout.LayoutParams(-1,k.dp(130)));
            if(que==ZaxTipoControl.QUE_SECUENCIA){
                JSONArray pasos=b.optJSONArray("pasos");
                StringBuilder s=new StringBuilder();
                for(int i=0;pasos!=null && i<pasos.length();i++){if(i>0)s.append("  →  ");s.append(ZaxTipoControl.nombreMascara(pasos.optJSONArray(i).optInt(0)));}
                k.box().addView(k.text(s.length()==0?"Sin pasos todavía":s.toString(),14,ORO));
                int hueco=pasos!=null && pasos.length()>0?pasos.optJSONArray(0).optInt(2,80):80;
                k.bar("Pausa entre pasos",hueco,0,400,v->{
                    JSONArray ps=b.optJSONArray("pasos");
                    for(int i=0;ps!=null && i<ps.length();i++)try{ps.getJSONArray(i).put(2,v);}catch(JSONException ignored){}
                    guardar.run();return true;
                },v->v+" ms");
                k.tool("Borrar el último paso","close",()->{
                    JSONArray ps=b.optJSONArray("pasos");if(ps!=null && ps.length()>0)ps.remove(ps.length()-1);guardar.run();k.again();
                });
            }else k.box().addView(k.text("Envía: "+ZaxTipoControl.nombreMascara(b.optInt("mascara",0)),14,ORO));
        }
        // 2 · how it is pressed
        k.section("2 · Cómo se pulsa");
        int pulsa=b.optInt("pulsa",0);
        k.segmented("",new String[]{"Toque","Mantener","Interruptor"},pulsa<3?pulsa:-1,i->{put(b,"pulsa",i);guardar.run();return true;});
        k.segmented("",new String[]{"Turbo","Deslizar","Doble toque"},pulsa>=3?pulsa-3:-1,i->{put(b,"pulsa",i+3);guardar.run();return true;});
        if(pulsa==ZaxTipoControl.PULSA_DESLIZAR)
            k.segmented("Hacia",ZaxTipoControl.SENTIDOS,b.optInt("sentido",0),i->{put(b,"sentido",i);guardar.run();return true;});
        // 3 · how it looks
        k.section("3 · Cómo se ve");
        // (171, Zax: «en el apartado de cómo se ve no quiero iconos, solo que sea A + B, Y+A, A+B+Y…») no pictures to choose:
        // the button shows the letters of what it sends
        k.note("El botón muestra las letras de lo que envía, sin icono:");
        k.box().addView(k.text(ZaxTipoControl.cara(b),20,ORO));
        k.segmented("Forma",ZaxTipoControl.FORMA,b.optInt("forma",0),i->{put(b,"forma",i);guardar.run();return true;});
        // (0.0.5c, Zax: «solo es blanco y negro») the border: white or black, nothing else
        k.segmented("Color del borde",ZaxTipoControl.COLORES_NOMBRE,Math.min(1,b.optInt("color",0)),i->{put(b,"color",i);put(b,"rgb",0);guardar.run();return true;});
        k.bar("Tamaño",b.optInt("tam",100),60,ZaxHudScene.SCALE_MAX,v->{put(b,"tam",v);guardar.run();return true;},v->v+" %");
        k.box().addView(campo(k,b.optString("nombre",""),18,s->{put(b,"nombre",s.trim());guardar.run();}));
        k.toggle("Nombre visible",()->b.optBoolean("verNombre",true)?1:0,v->{put(b,"verNombre",v==1);guardar.run();});
        // 4 · when it shows
        k.section("4 · Cuándo sale");
        int cuando=b.optInt("cuando",1);
        k.segmented("",new String[]{"Siempre","En la caza","Pueblo y menús"},cuando<3?cuando:-1,i->{put(b,"cuando",i);guardar.run();return true;});
        k.segmented("",new String[]{"Arma fuera","Arma enfundada"},cuando>=3?cuando-3:-1,i->{put(b,"cuando",i+3);guardar.run();return true;});
        k.box().addView(armas(k,b,guardar));
        // 5 · test and save
        k.section("5 · Probar y guardar");
        Consola luces=new Consola(c,0,null);
        Banco banco=new Banco(c,b,luces);
        LinearLayout fila=new LinearLayout(c);fila.setGravity(Gravity.CENTER_VERTICAL);
        fila.addView(banco,new LinearLayout.LayoutParams(k.dp(110),k.dp(110)));
        fila.addView(luces,new LinearLayout.LayoutParams(0,k.dp(110),1));
        k.box().addView(fila,new LinearLayout.LayoutParams(-1,-2));
        k.note("Banco de pruebas: pulsa el botón de la izquierda; se ilumina lo que mandaría al juego, sin tocar la partida.");
        k.tool("Guardar y colocar","confirm",()->{
            guardar.run();ZaxTipoControl.tipo(c,ZaxTipoControl.CUSTOM);aplicar(k);k.close();
            ZaxMotorControls.editarHud(k.game(),"p_"+b.optInt("id",0));
        });
        k.tool("Borrar este botón","close",()->{lista.remove(labBoton);labBoton=-1;guardar.run();k.again();});
    }
    private static void put(JSONObject o,String k,Object v){try{o.put(k,v);}catch(JSONException ignored){}}
    private static String resumen(JSONObject b){
        int que=b.optInt("que",1);
        String q=que==ZaxTipoControl.QUE_FUNCION?ZaxTipoControl.FUNCION[Math.max(0,Math.min(4,b.optInt("funcion",0)))]:
                 que==ZaxTipoControl.QUE_SECUENCIA?"Secuencia":ZaxTipoControl.nombreMascara(b.optInt("mascara",0));
        return q+" · "+ZaxTipoControl.PULSA[Math.max(0,Math.min(5,b.optInt("pulsa",0)))]+" · "+ZaxTipoControl.CUANDO[Math.max(0,Math.min(4,b.optInt("cuando",0)))];
    }
    private static View iconos(Kit k,JSONObject b,Runnable guardar){
        Context c=k.game();
        HorizontalScrollView sv=new HorizontalScrollView(c);
        LinearLayout fila=new LinearLayout(c);
        String elegido=b.optString("icono","");
        for(String n:ZaxTipoControl.ICONOS){
            android.graphics.Bitmap bm=icono(c,n);
            if(bm==null)continue;
            ImageView iv=new ImageView(c);iv.setImageBitmap(bm);iv.setPadding(k.dp(4),k.dp(4),k.dp(4),k.dp(4));
            if(n.equals(elegido)){
                android.graphics.drawable.GradientDrawable g=new android.graphics.drawable.GradientDrawable();
                g.setCornerRadius(0);g.setStroke(k.dp(2),NARANJA);iv.setBackground(g);
            }
            iv.setOnClickListener(v->{put(b,"icono",n);guardar.run();k.again();});
            fila.addView(iv,new LinearLayout.LayoutParams(k.dp(48),k.dp(48)));
        }
        sv.addView(fila);
        return sv;
    }
    private static final java.util.HashMap<String,android.graphics.Bitmap> ICONOS=new java.util.HashMap<>();
    static android.graphics.Bitmap icono(Context c,String n){
        if(ICONOS.containsKey(n))return ICONOS.get(n);
        String ruta=n.startsWith("combat_")?"gran-espada/combate/"+n.substring(7)+".png":
                    n.startsWith("zax-gs-")?"gran-espada/portada/"+n+".png":"gran-espada/Materiales/"+n+".png";
        android.graphics.Bitmap bm=null;
        try(java.io.InputStream in=c.getAssets().open(ruta)){bm=android.graphics.BitmapFactory.decodeStream(in);}catch(Exception ignored){}
        ICONOS.put(n,bm);return bm;
    }
    private static final String[] ARMAS={"Gran espada","Espada y escudo","Martillo","Lanza","Ballesta pesada","","Ballesta ligera","Espada larga",
            "Hacha espada","Lanza pistola","Arco","Espadas dobles","Cornamusa","Glaive insecto","Hacha cargada"};
    private static View armas(Kit k,JSONObject b,Runnable guardar){
        Context c=k.game();
        LinearLayout col=new LinearLayout(c);col.setOrientation(LinearLayout.VERTICAL);
        int armas=b.optInt("armas",0);
        col.addView(k.text(armas==0?"Con todas las armas (toca para elegir solo algunas)":"Solo con las armas marcadas",13,DIM));
        HorizontalScrollView sv=new HorizontalScrollView(c);LinearLayout fila=new LinearLayout(c);
        for(int i=0;i<ARMAS.length;i++){
            if(ARMAS[i].isEmpty())continue;
            final int bit=i==10?(1<<10)|(1<<15):1<<i;  // (the bow: both of the game's numbers for it)
            boolean on=(armas&bit)!=0;
            TextView t=boton(k,(on?"✓ ":"")+ZaxLang.t(ARMAS[i]),on?ORO:IVORY,()->{put(b,"armas",b.optInt("armas",0)^bit);guardar.run();k.again();});
            fila.addView(t);
        }
        sv.addView(fila);col.addView(sv);
        return col;
    }

    /** The console's buttons without the console: the lab's picker (a tap chooses one), or the bench's lights. */
    static final class Consola extends View{
        interface Elegir{void elegir(int i);}
        private int marcados,luz;
        private final Elegir elegir;
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF[] zonas=new RectF[ZaxTipoControl.CONSOLA.length];
        Consola(Context c,int marcados,Elegir elegir){super(c);this.marcados=marcados;this.elegir=elegir;for(int i=0;i<zonas.length;i++)zonas[i]=new RectF();}
        void luz(int bits){if(bits!=luz){luz=bits;invalidate();}}
        @Override protected void onDraw(Canvas c){
            float w=getWidth(),h=getHeight(),u=Math.min(w/10f,h/4.2f);
            // places: L R ZL ZR on top, the cross at the left, the four at the right, START SELECT below
            float[][] at={{w*.83f+u*1.0f,h*.52f},{w*.83f,h*.52f+u*1.0f},{w*.83f,h*.52f-u*1.0f},{w*.83f-u*1.0f,h*.52f},
                          {w*.10f,u*.55f},{w*.90f,u*.55f},{w*.27f,u*.55f},{w*.73f,u*.55f},{w*.58f,h-u*.5f},{w*.42f,h-u*.5f},
                          {w*.17f,h*.52f-u*.9f},{w*.17f,h*.52f+u*.9f},{w*.17f-u*.9f,h*.52f},{w*.17f+u*.9f,h*.52f}};
            for(int i=0;i<ZaxTipoControl.CONSOLA.length;i++){
                int bit=ZaxTipoControl.CONSOLA[i];
                boolean marca=(marcados&bit)!=0,encendido=(luz&bit)!=0;
                float x=at[i][0],y=at[i][1];
                boolean ancho=i>=4 && i<=9;
                float rw=ancho?u*(i>=8?.75f:.62f):u*.42f,rh=ancho?u*.30f:u*.42f;
                zonas[i].set(x-rw,y-rh,x+rw,y+rh);
                p.setStyle(Paint.Style.FILL);p.setColor(encendido?NARANJA:marca?0xff3a3a3a:0xff262626);
                c.drawRoundRect(zonas[i],rh,rh,p);
                p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(Math.max(1.5f,u*.05f));p.setColor(marca||encendido?NARANJA:0xff8a8a8a);
                c.drawRoundRect(zonas[i],rh,rh,p);
                p.setStyle(Paint.Style.FILL);p.setColor(encendido?0xff080808:IVORY);p.setTextAlign(Paint.Align.CENTER);
                String t=i>=10?new String[]{"▲","▼","◀","▶"}[i-10]:ZaxTipoControl.CONSOLA_NOMBRE[i];
                p.setTextSize(ancho?u*.26f:u*.36f);
                c.drawText(t,x,y-(p.descent()+p.ascent())/2,p);
            }
        }
        @Override public boolean onTouchEvent(MotionEvent e){
            if(elegir==null)return false;
            if(e.getActionMasked()==MotionEvent.ACTION_UP){
                for(int i=0;i<zonas.length;i++){
                    RectF r=new RectF(zonas[i]);r.inset(-r.height()*.3f,-r.height()*.3f);
                    if(r.contains(e.getX(),e.getY())){ZaxDeviceSettings.feedback(this);elegir.elegir(i);return true;}
                }
            }
            return true;
        }
    }
    /** The bench: the button as it will be, pressed here it lights what it would send (and nothing reaches the game). */
    static final class Banco extends View{
        private final JSONObject def;
        private final Consola luces;
        private final ZaxTipoControl.Ejecucion e;
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        private boolean abajo;
        private String funcion="";
        Banco(Context c,JSONObject def,Consola luces){
            super(c);this.def=def;this.luces=luces;
            e=new ZaxTipoControl.Ejecucion(def,new ZaxTipoControl.Ejecucion.Salida(){
                public void cambio(int bits){luces.luz(bits);invalidate();}
                public void funcion(int f,boolean on){funcion=on?ZaxTipoControl.FUNCION[Math.max(0,Math.min(4,f))]:"";invalidate();}
            });
        }
        @Override protected void onDetachedFromWindow(){super.onDetachedFromWindow();e.soltarTodo();}
        @Override public boolean onTouchEvent(MotionEvent m){
            int a=m.getActionMasked();
            if(a==MotionEvent.ACTION_DOWN){abajo=true;e.abajo(m.getRawX(),m.getRawY());ZaxDeviceSettings.feedback(this);}
            else if(a==MotionEvent.ACTION_MOVE)e.mover(m.getRawX(),m.getRawY(),getWidth()*.25f);
            else if(a==MotionEvent.ACTION_UP||a==MotionEvent.ACTION_CANCEL){abajo=false;e.arriba();}
            invalidate();return true;
        }
        @Override protected void onDraw(Canvas c){
            float w=getWidth(),h=getHeight(),r=Math.min(w,h)*.36f,cx=w/2,cy=h*.45f;
            int col=ZaxTipoControl.borde(def);
            boolean on=abajo||e.bits()!=0||e.encendido();
            int forma=def.optInt("forma",0);
            RectF rr=new RectF(cx-r,cy-(forma==1?r*.55f:r),cx+r,cy+(forma==1?r*.55f:r));
            float esq=forma==0?r:forma==1?r*.55f:r*.25f;
            p.setStyle(Paint.Style.FILL);p.setColor(on?0xff3a3a3a:0xff222222);c.drawRoundRect(rr,esq,esq,p);
            p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(r*(on?.12f:.07f));p.setColor(on?0xffffffff:col);c.drawRoundRect(rr,esq,esq,p);
            // (171: its face as in the game, the letters of what it sends, no picture)
            String cara=ZaxTipoControl.cara(def);
            p.setStyle(Paint.Style.FILL);p.setTextAlign(Paint.Align.CENTER);p.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            float tam=r*.72f;p.setTextSize(tam);
            while(tam>r*.20f && p.measureText(cara)>rr.width()*.82f){tam*=.92f;p.setTextSize(tam);}
            p.setColor(0xfff2ece0);c.drawText(cara,cx,cy-(p.descent()+p.ascent())/2,p);
            p.setTypeface(android.graphics.Typeface.DEFAULT);
            p.setStyle(Paint.Style.FILL);p.setTextAlign(Paint.Align.CENTER);p.setTextSize(h*.10f);
            p.setColor(on?ORO:DIM);
            c.drawText(!funcion.isEmpty()?funcion:on?"tocado":"tócalo",cx,h*.94f,p);
        }
    }

    // ════════════════════════════════════ Mandos ════════════════════════════════════
    private static String L(String es,String en){return ZaxLang.english()?en:es;}
    /** (0.0.5c, Zax approved docs/propuestas «propuesta-mandos»: «que sea directo, limpio… que solo se auto ajuste») the
     *  controller's essentials: what is connected, its tester on a screen of its own, the automatic tuning, its symbols,
     *  the vibration; the rest («Asignar botones», «Ajuste a mano») a touch away. */
    private static void prueba(Kit k){
        Context c=k.game();
        float[] v=ZaxMandos.vivo();
        if(!ZaxMandos.motorListo()){
            k.note("Este motor todavía no trae «Mandos»: compílalo de nuevo (COMPILAR-BETA) y vuelve a armar la APK.");
            return;
        }
        String nombre=ZaxMandos.nombre();
        String bat=v!=null && v[38]>=0?" · "+L("batería ","battery ")+(int)v[38]+" %":"";
        k.box().addView(k.text(v==null||v[0]==0?L("Ningún mando conectado. Conecta uno por Bluetooth o cable.","No controller connected. Connect one by Bluetooth or cable."):
                (nombre.isEmpty()?L("Mando","Controller"):nombre)+bat+(v[0]>1?" · "+(int)v[0]+L(" conectados (manda el último que se usa)"," connected (the last one used leads)"):""),15,IVORY));
        k.tool(L("Probar mando","Test the controller"),"stick_mode",()->ZaxProbador.abrir(k.game()));
        k.toggle(L("Ajuste automático","Automatic tuning"),()->ZaxMandos.get(c,"auto",1),x->ZaxMandos.set(c,"auto",x));
        k.note(L("Activado: el port mide solo cuánto tiembla cada palanca en reposo y hasta dónde llega, y ajusta sus zonas muertas mientras juegas. No tienes que tocar nada.",
                 "On: the port measures by itself how much each stick wobbles at rest and how far it reaches, and tunes its dead zones while you play. Nothing to touch."));
        int fam=ZaxMandos.get(c,"simbolos",0),at=0;
        for(int i=0;i<ZaxMandos.SIMBOLOS_FAMILIA.length;i++)if(ZaxMandos.SIMBOLOS_FAMILIA[i]==fam)at=i;
        k.segmented(L("Símbolos en pantalla","On-screen symbols"),ZaxMandos.SIMBOLOS,at,i->{ZaxMandos.set(c,"simbolos",ZaxMandos.SIMBOLOS_FAMILIA[i]);return true;});
        k.tool(L("Probar la vibración","Test the vibration"),"wave",()->ZaxMandos.vibrar(250));
        k.tool(L("Asignar botones","Assign buttons"),"buttons",()->{k.close();ZaxControlScreen.show(k.game(),"gamepad_map");});
        k.tool(L("Ajuste a mano","Manual tuning"),"setting",()->{k.close();ZaxControlScreen.show(k.game(),"gamepad_manual");});
    }
    /** (0.0.5c) «Ajuste a mano»: the curve, the dead zones and the trigger, as before; the automatic tuning goes off when
     *  one of them is moved by hand. */
    private static void manual(Kit k){
        Context c=k.game();
        k.note(L("Con «Ajuste automático» activado, el port cambia estas zonas solo; si mueves una a mano, el automático se apaga.",
                 "With «Automatic tuning» on, the port changes these zones by itself; moving one by hand turns the automatic tuning off."));
        java.util.function.BiConsumer<String,Integer> mano=(key,x)->{ZaxMandos.set(c,"auto",0);ZaxMandos.set(c,key,x);};
        k.segmented("Curva de respuesta",new String[]{"Lineal","Suave","Rápida"},ZaxMandos.get(c,"curva",1),i->{ZaxMandos.set(c,"curva",i);return true;});
        k.bar("Zona muerta · palanca izquierda",ZaxMandos.get(c,"dzIzq",10),0,40,x->{mano.accept("dzIzq",x);return true;},x->x+" %");
        k.bar("Zona muerta · palanca derecha",ZaxMandos.get(c,"dzDer",12),0,40,x->{mano.accept("dzDer",x);return true;},x->x+" %");
        k.bar("Zona muerta exterior · izquierda",ZaxMandos.get(c,"dzIzqFuera",95),60,100,x->{mano.accept("dzIzqFuera",x);return true;},x->x+" %");
        k.bar("Zona muerta exterior · derecha",ZaxMandos.get(c,"dzDerFuera",95),60,100,x->{mano.accept("dzDerFuera",x);return true;},x->x+" %");
        k.bar("Anti-zona muerta",ZaxMandos.get(c,"anti",0),0,40,x->{ZaxMandos.set(c,"anti",x);return true;},x->x+" %");
        k.bar("El gatillo cuenta como pulsado desde",ZaxMandos.get(c,"gatillo",50),5,95,x->{ZaxMandos.set(c,"gatillo",x);return true;},x->x+" %");
    }

    /** The live test: the controller's buttons without its shape; they light as the real controller is used. */
    static final class Prueba extends View{
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        private float[] v;
        private final float[][] rastro=new float[2][48];
        private int rastroN;
        private String ultimo="";
        private final boolean[] antes=new boolean[ZaxMandos.ENTRADAS];
        // the calibration's assistant: its step (0 none) and what it measured
        private int paso;private long pasoDesde;private float reposo,borde,gatIzq,gatDer;
        Prueba(Context c){super(c);}
        @Override protected void onAttachedToWindow(){super.onAttachedToWindow();ZaxMandos.probar(true);postInvalidateOnAnimation();}
        @Override protected void onDetachedFromWindow(){super.onDetachedFromWindow();ZaxMandos.probar(false);}
        void calibrar(){paso=1;pasoDesde=android.os.SystemClock.uptimeMillis();reposo=borde=gatIzq=gatDer=0;invalidate();}
        @Override protected void onDraw(Canvas c){
            v=ZaxMandos.vivo();
            Context ctx=getContext();
            int fam=ZaxMandos.familia(ctx,v);
            float w=getWidth(),h=getHeight(),u=h/10f;
            p.setStyle(Paint.Style.FILL);p.setColor(0xff0c0c0c);c.drawRect(new RectF(0,0,w,h),p);
            if(v!=null){
                for(int i=0;i<ZaxMandos.ENTRADAS;i++){
                    boolean on=v[2+i]>.5f;
                    if(on && !antes[i]){
                        int[] m=ZaxMandos.mapa(ctx);StringBuilder s=new StringBuilder();
                        for(int a=0;a<m.length;a++)if(m[a]==i){if(s.length()>0)s.append(", ");s.append(ZaxLang.t(ZaxMandos.ACCIONES_NOMBRE[a]));}
                        // (0.0.1 · 224) each name in the language chosen: glued, the dictionary took them for one text
                        ultimo=ZaxLang.t(ZaxMandos.nombreEntrada(fam,i))+" → "+(s.length()==0?ZaxLang.t("nada"):s);
                    }
                    antes[i]=on;
                }
            }
            // triggers and shoulders
            pildora(c,u*.6f,u*.4f,u*3.2f,u*1.1f,ZaxMandos.nombreEntrada(fam,ZaxMandos.GATILLO_IZQ),val(ZaxMandos.GATILLO_IZQ),true);
            pildora(c,u*.6f,u*1.7f,u*3.2f,u*.95f,ZaxMandos.nombreEntrada(fam,ZaxMandos.HOMBRO_IZQ),val(ZaxMandos.HOMBRO_IZQ),false);
            pildora(c,w-u*3.8f,u*.4f,u*3.2f,u*1.1f,ZaxMandos.nombreEntrada(fam,ZaxMandos.GATILLO_DER),val(ZaxMandos.GATILLO_DER),true);
            pildora(c,w-u*3.8f,u*1.7f,u*3.2f,u*.95f,ZaxMandos.nombreEntrada(fam,ZaxMandos.HOMBRO_DER),val(ZaxMandos.HOMBRO_DER),false);
            // centre
            int[] cen={ZaxMandos.ATRAS,ZaxMandos.GUIA,ZaxMandos.INICIO};
            for(int i=0;i<3;i++)pildora(c,w/2-u*3.6f+i*u*2.45f,u*.45f,u*2.2f,u*.8f,ZaxMandos.nombreEntrada(fam,cen[i]),val(cen[i]),false);
            if(fam==ZaxMandos.SIMB_PS)pildora(c,w/2-u*2f,u*1.5f,u*4f,u*.8f,"Panel táctil",val(ZaxMandos.PANEL),false);
            // cross and the four
            float dx=u*1.9f,dy=h*.64f,d=u*1.05f;
            int[] cruz={ZaxMandos.ARRIBA,ZaxMandos.ABAJO,ZaxMandos.IZQUIERDA,ZaxMandos.DERECHA};
            float[][] off={{0,-1},{0,1},{-1,0},{1,0}};
            for(int i=0;i<4;i++){
                float x=dx+off[i][0]*d,y=dy+off[i][1]*d;
                boolean on=val(cruz[i])>.5f;
                p.setStyle(Paint.Style.FILL);p.setColor(on?0xff3a3a3a:0xff262626);c.drawRect(new RectF(x-u*.45f,y-u*.45f,x+u*.45f,y+u*.45f),p);
                p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(u*.08f);p.setColor(on?NARANJA:0xff8a8a8a);c.drawRect(new RectF(x-u*.45f,y-u*.45f,x+u*.45f,y+u*.45f),p);
                flecha(c,x,y,u*.22f,i,on);
            }
            float fx=w-u*1.9f,fy=h*.64f;
            int[] caras={ZaxMandos.NORTE,ZaxMandos.SUR,ZaxMandos.OESTE,ZaxMandos.ESTE};
            for(int i=0;i<4;i++)cara(c,fx+off[i][0]*d*1.1f,fy+off[i][1]*d*1.1f,u*.55f,caras[i],fam,val(caras[i])>.5f);
            // sticks
            if(v!=null){
                palanca(c,w/2-u*2.6f,h*.62f,u*2.3f,v[30],v[31],ZaxMandos.get(ctx,"dzIzq",10)/100f,0,val(ZaxMandos.CLIC_IZQ)>.5f);
                palanca(c,w/2+u*2.6f,h*.62f,u*2.3f,v[32],v[33],ZaxMandos.get(ctx,"dzDer",12)/100f,1,val(ZaxMandos.CLIC_DER)>.5f);
            }
            p.setStyle(Paint.Style.FILL);p.setTextAlign(Paint.Align.CENTER);p.setTextSize(u*.55f);
            if(v==null || v[0]==0){p.setColor(DIM);c.drawText(ZaxLang.t("Conecta un mando para probarlo"),w/2,h*.97f,p);}
            else {p.setColor(ORO);c.drawText(ZaxLang.t(paso>0?calibracion():ultimo.isEmpty()?"Pulsa cualquier botón del mando":"Último: "+ultimo),w/2,h*.97f,p);}
            if(isAttachedToWindow())postInvalidateDelayed(16);
        }
        private float val(int i){return v==null?0:v[2+i];}
        private String calibracion(){
            long t=android.os.SystemClock.uptimeMillis()-pasoDesde;
            float mi=(float)Math.hypot(v[30],v[31]),md=(float)Math.hypot(v[32],v[33]);
            Context c=getContext();
            switch(paso){
                case 1:
                    reposo=Math.max(reposo,Math.max(mi,md));
                    if(t>2500){paso=2;pasoDesde=android.os.SystemClock.uptimeMillis();borde=1;}
                    return "1/3 · Suelta las dos palancas…";
                case 2:
                    if(mi>.3f)borde=Math.min(borde,mi);  // (the weakest reach at the edge of the round)
                    if(md>.3f)borde=Math.min(borde,md);
                    if(t>7000){paso=3;pasoDesde=android.os.SystemClock.uptimeMillis();}
                    return "2/3 · Gira las dos palancas hasta el borde, despacio ("+(7-t/1000)+" s)";
                case 3:
                    gatIzq=Math.max(gatIzq,v[2+ZaxMandos.GATILLO_IZQ]);gatDer=Math.max(gatDer,v[2+ZaxMandos.GATILLO_DER]);
                    if(t>4000){
                        int dz=Math.max(5,Math.min(30,(int)Math.ceil(reposo*100)+4));
                        int fuera=Math.max(80,Math.min(100,(int)Math.floor(borde*100)-1));
                        float g=Math.min(gatIzq>0?gatIzq:1,gatDer>0?gatDer:1);
                        int gat=Math.max(20,Math.min(70,(int)(g*50)));
                        android.content.SharedPreferences.Editor ed=ZaxMandos.prefs(c).edit();
                        ed.putInt("dzIzq",dz).putInt("dzDer",dz).putInt("dzIzqFuera",fuera).putInt("dzDerFuera",fuera).putInt("gatillo",gat).apply();
                        ZaxMandos.enviar(c);
                        paso=0;ultimo="Calibrado: zona muerta "+dz+" %, exterior "+fuera+" %, gatillo "+gat+" %";
                    }
                    return "3/3 · Aprieta los dos gatillos a fondo y suéltalos";
                default:return "";
            }
        }
        private void pildora(Canvas c,float x,float y,float w,float h,String t,float val,boolean barra){
            boolean on=val>.5f;
            p.setStyle(Paint.Style.FILL);p.setColor(on?0xff3a3a3a:0xff262626);c.drawRect(new RectF(x,y,x+w,y+h),p);
            if(barra && val>0){p.setColor(NARANJA);c.drawRect(new RectF(x+h*.2f,y+h*.78f,x+h*.2f+(w-h*.4f)*val,y+h*.92f),p);}
            p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(h*.07f);p.setColor(on?NARANJA:0xff8a8a8a);c.drawRect(new RectF(x,y,x+w,y+h),p);
            p.setStyle(Paint.Style.FILL);p.setColor(IVORY);p.setTextAlign(Paint.Align.CENTER);p.setTextSize(h*.38f);
            // (0.0.6) the text inside its box: in English «Right trigger 0 %» went past its edges
            String s=ZaxLang.t(t)+(barra?" "+Math.round(val*100)+" %":"");float ts=h*.38f;
            while(ts>h*.22f && p.measureText(s)>w*.88f){ts*=.94f;p.setTextSize(ts);}
            c.drawText(s,x+w/2,y+h/2-(p.descent()+p.ascent())/2-(barra?h*.06f:0),p);
        }
        private void flecha(Canvas c,float x,float y,float s,int i,boolean on){
            Path a=new Path();
            float[][] t={{0,-1,-.8f,.6f,.8f,.6f},{0,1,-.8f,-.6f,.8f,-.6f},{-1,0,.6f,-.8f,.6f,.8f},{1,0,-.6f,-.8f,-.6f,.8f}};
            a.moveTo(x+t[i][0]*s,y+t[i][1]*s);a.lineTo(x+t[i][2]*s,y+t[i][3]*s);a.lineTo(x+t[i][4]*s,y+t[i][5]*s);a.close();
            p.setStyle(Paint.Style.FILL);p.setColor(on?0xffffffff:IVORY);c.drawPath(a,p);
        }
        private void cara(Canvas c,float x,float y,float r,int i,int fam,boolean on){
            p.setStyle(Paint.Style.FILL);p.setColor(on?0xff3a3a3a:0xff262626);c.drawCircle(x,y,r,p);
            p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(r*(on?.14f:.09f));p.setColor(on?NARANJA:0xff8a8a8a);c.drawCircle(x,y,r,p);
            p.setColor(IVORY);p.setStrokeWidth(r*.12f);
            float s=r*.42f;
            if(fam==ZaxMandos.SIMB_PS){
                if(i==ZaxMandos.NORTE){Path t=new Path();t.moveTo(x,y-s);t.lineTo(x+s,y+s*.7f);t.lineTo(x-s,y+s*.7f);t.close();c.drawPath(t,p);}
                else if(i==ZaxMandos.ESTE)c.drawCircle(x,y,s*.85f,p);
                else if(i==ZaxMandos.SUR){c.drawLine(x-s*.75f,y-s*.75f,x+s*.75f,y+s*.75f,p);c.drawLine(x+s*.75f,y-s*.75f,x-s*.75f,y+s*.75f,p);}
                else c.drawRect(x-s*.7f,y-s*.7f,x+s*.7f,y+s*.7f,p);
            }else{
                p.setStyle(Paint.Style.FILL);p.setTextAlign(Paint.Align.CENTER);p.setTextSize(r*.85f);
                String t=fam==ZaxMandos.SIMB_XBOX?(i==ZaxMandos.NORTE?"Y":i==ZaxMandos.ESTE?"B":i==ZaxMandos.SUR?"A":"X"):
                          (i==ZaxMandos.NORTE?"4":i==ZaxMandos.ESTE?"2":i==ZaxMandos.SUR?"1":"3");
                c.drawText(t,x,y-(p.descent()+p.ascent())/2,p);
            }
        }
        private void palanca(Canvas c,float cx,float cy,float R,float x,float y,float zona,int lado,boolean clic){
            p.setStyle(Paint.Style.FILL);p.setColor(0xff141414);c.drawCircle(cx,cy,R,p);
            p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(R*.02f+1);p.setColor(clic?NARANJA:0xff6e6e6e);c.drawCircle(cx,cy,R,p);
            p.setColor(0xff343434);c.drawLine(cx-R,cy,cx+R,cy,p);c.drawLine(cx,cy-R,cx,cy+R,p);
            p.setColor(0xffc85a46);c.drawCircle(cx,cy,Math.max(2,R*zona),p);
            // its trace (the last positions)
            int n=rastro[lado].length/2;
            int at=(rastroN/2)%n;
            rastro[lado][at*2]=x;rastro[lado][at*2+1]=y;
            if(lado==1)rastroN+=2;
            p.setStyle(Paint.Style.FILL);
            for(int i=0;i<n;i++){
                p.setColor(Color.argb(40+i*3,255,160,60));
                c.drawCircle(cx+rastro[lado][i*2]*R,cy+rastro[lado][i*2+1]*R,R*.035f,p);
            }
            p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(R*.04f);p.setColor(NARANJA);c.drawLine(cx,cy,cx+x*R,cy+y*R,p);
            p.setStyle(Paint.Style.FILL);p.setColor(clic?NARANJA:IVORY);c.drawCircle(cx+x*R,cy+y*R,R*.16f,p);
            p.setColor(DIM);p.setTextAlign(Paint.Align.CENTER);p.setTextSize(R*.17f);
            c.drawText(String.format(java.util.Locale.ROOT,"X %+.2f · Y %+.2f",x,-y),cx,cy+R+R*.2f,p);
        }
    }

    private static int capturando=-1;
    private static void mapa(Kit k){
        Context c=k.game();
        int estilo=ZaxMandos.get(c,"estilo",ZaxMandos.ESTILO_3DS);
        k.segmented("Estilo",ZaxMandos.ESTILOS,estilo,i->{
            if(i==ZaxMandos.ESTILO_PROPIO)ZaxMandos.prefs(c).edit().putInt("base",estilo==ZaxMandos.ESTILO_PROPIO?ZaxMandos.ESTILO_MODERNO:estilo).apply();
            ZaxMandos.set(c,"estilo",i);return true;
        });
        k.note(estilo==ZaxMandos.ESTILO_3DS?"Como en la 3DS: cada botón hace lo de la consola, en su misma posición. La palanca derecha es la palanca C (la cámara). Mantener el hombro izquierdo (L1 / LB) abre además la rueda de objetos, y la palanca derecha elige en ella.":
               estilo==ZaxMandos.ESTILO_MODERNO?"Moderno: como en la 3DS (con la rueda de objetos en el hombro izquierdo), y además el gatillo derecho hace la acción especial (dos botones a la vez), el clic izquierdo pone la cámara detrás y el panel táctil abre el menú del port.":
               "Personalizado: tu reparto. Toca una acción y pulsa en el mando el botón que quieras.");
        k.segmented("Botones de cara",new String[]{"Por posición","Por nombre"},ZaxMandos.get(c,"porNombre",0),i->{ZaxMandos.set(c,"porNombre",i);return true;});
        k.note("Por posición: el botón de abajo siempre es el de abajo de la consola, sea cual sea su letra. Por nombre: se respeta la letra del mando.");
        int fam=ZaxMandos.familia(c,ZaxMandos.vivo());
        int[] m=ZaxMandos.mapa(c);
        k.section(capturando>=0?"Pulsa ahora en el mando el botón para «"+ZaxLang.t(ZaxMandos.ACCIONES_NOMBRE[capturando])+"»":"Reasignar acciones");
        if(capturando>=0){
            Captura cap=new Captura(c,accion->{});
            final int accion=capturando;
            cap.alPulsar=entrada->{ZaxMandos.asignar(c,accion,entrada);capturando=-1;k.again();};
            k.box().addView(cap,new LinearLayout.LayoutParams(-1,k.dp(4)));
            k.tool("Quitar el botón de esta acción","close",()->{ZaxMandos.asignar(c,accion,-1);capturando=-1;k.again();});
            k.tool("Cancelar","close",()->{capturando=-1;k.again();});
        }
        for(int a=0;a<ZaxMandos.ACCIONES;a++){
            final int accion=a;
            String choque=ZaxMandos.choque(c,a,m[a]);
            k.tool(ZaxLang.t(ZaxMandos.ACCIONES_NOMBRE[a])+"   ·   "+ZaxLang.t(ZaxMandos.nombreEntrada(fam,m[a]))+(choque!=null?"  (también: "+ZaxLang.t(choque)+")":""),
                    "setting",()->{capturando=accion;k.again();});
        }
    }
    /** While an action waits for its button: the first input pressed on the controller (the game gets nothing meanwhile). */
    static final class Captura extends View{
        interface Pulsar{void pulsar(int entrada);}
        Pulsar alPulsar;
        private boolean[] base;
        Captura(Context c,Pulsar p){super(c);alPulsar=p;}
        @Override protected void onAttachedToWindow(){super.onAttachedToWindow();ZaxMandos.probar(true);post(mirar);}
        @Override protected void onDetachedFromWindow(){super.onDetachedFromWindow();removeCallbacks(mirar);ZaxMandos.probar(false);}
        private final Runnable mirar=new Runnable(){public void run(){
            float[] v=ZaxMandos.vivo();
            if(v!=null){
                if(base==null){base=new boolean[ZaxMandos.ENTRADAS];for(int i=0;i<base.length;i++)base[i]=v[2+i]>.5f;}
                for(int i=0;i<ZaxMandos.ENTRADAS;i++){
                    boolean on=v[2+i]>.5f;
                    if(on && !base[i]){alPulsar.pulsar(i);return;}
                    if(!on)base[i]=false;
                }
            }
            if(isAttachedToWindow())postDelayed(this,30);
        }};
    }

    private static void ajustesMando(Kit k){
        Context c=k.game();
        float[] v=ZaxMandos.vivo();
        int caps=v==null?0:(int)v[39];
        k.toggle("Ocultar los botones de la pantalla al usar el mando",()->ZaxMandos.get(c,"ocultar",1),x->ZaxMandos.set(c,"ocultar",x));
        k.note("Desaparecen en cuanto usas el mando y vuelven al tocar la pantalla (ese toque solo los trae de vuelta).");
        k.bar("Vibración",ZaxMandos.get(c,"vibra",80),0,100,x->{ZaxMandos.set(c,"vibra",x);return true;},x->x==0?"apagada":x+" %");
        k.note("Vibra al llegar a cada nivel de carga del arma."+(v!=null && (caps&1)==0?" Este mando no informa que pueda vibrar.":""));
        k.toggle("Gatillos con resistencia (DualSense)",()->ZaxMandos.get(c,"resistencia",1),x->ZaxMandos.set(c,"resistencia",x));
        k.note("El gatillo derecho se endurece mientras llevas fuera un arma que carga (gran espada, martillo, arco)."+(v!=null && (caps&16)==0?" Solo con un DualSense.":""));
        k.segmented("Luz del mando",new String[]{"Apagada","Color del arma","Vida"},ZaxMandos.get(c,"luz",1),i->{ZaxMandos.set(c,"luz",i);return true;});
        k.note("La barra de luz de PS4 y PS5. «Vida» va de verde a rojo con la vida del cazador (necesita las barras propias de vida activadas)."+(v!=null && (caps&2)==0?" Este mando no tiene luz que se pueda cambiar.":""));
        k.segmented("Giroscopio",new String[]{"Apagado","Al apuntar","Con el arma fuera"},ZaxMandos.get(c,"giro",1),i->{ZaxMandos.set(c,"giro",i);return true;});
        k.bar("Sensibilidad del giroscopio",ZaxMandos.get(c,"giroSens",100),20,300,x->{ZaxMandos.set(c,"giroSens",x);return true;},x->x+" %");
        k.toggle("Invertir el giroscopio",()->ZaxMandos.get(c,"invGiro",0),x->ZaxMandos.set(c,"invGiro",x));
        k.note("Mueve la cámara con el movimiento del mando: al apuntar con arco y ballestas, o siempre con el arma fuera."+(v!=null && (caps&8)==0?" Este mando no tiene giroscopio.":""));
        k.note("Botones traseros (P1–P4) y extras: en «Estilo y botones», cualquiera puede hacer cualquier acción. Con dos mandos conectados manda el último que pulsó algo.");
    }
    private static void ajustesCaza(Kit k){
        Context c=k.game();
        k.bar("Cámara · sensibilidad horizontal",ZaxMandos.get(c,"camX",100),20,300,x->{ZaxMandos.set(c,"camX",x);return true;},x->x+" %");
        k.bar("Cámara · sensibilidad vertical",ZaxMandos.get(c,"camY",100),20,300,x->{ZaxMandos.set(c,"camY",x);return true;},x->x+" %");
        k.toggle("Invertir la cámara horizontal",()->ZaxMandos.get(c,"invX",0),x->ZaxMandos.set(c,"invX",x));
        k.toggle("Invertir la cámara vertical",()->ZaxMandos.get(c,"invY",0),x->ZaxMandos.set(c,"invY",x));
        k.segmented("Correr",new String[]{"Mantener","Interruptor"},ZaxMandos.get(c,"correr",0),i->{ZaxMandos.set(c,"correr",i);return true;});
        k.note("Interruptor: con el arma enfundada, un toque y el cazador sigue corriendo hasta el siguiente toque, hasta sacar el arma o hasta soltar la palanca.");
        k.note("Fijar monstruo, cámara detrás, acción especial, rueda de objetos, objeto anterior y siguiente, patada y saltar escena: cada uno se asigna en «Estilo y botones». La rueda de objetos ya viene en el hombro izquierdo (L1 / LB), que sigue haciendo lo suyo: mantenlo y elige con la palanca derecha. Usa los ocho objetos de Añadidos › Menú radial, y solo salen los que tienes.");
    }
}
