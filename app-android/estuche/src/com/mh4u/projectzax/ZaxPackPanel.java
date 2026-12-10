// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.app.*;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;

/** In-game package manager. Selection uses the launcher's own browser, including its existing folder grants. */
public final class ZaxPackPanel extends Fragment {
    private static final int EDGE_TOP=2,EDGE_BOTTOM=0;
    private static final String TAG="zax-contenido";
    private ZaxMenuTheme theme;
    private ViewGroup surface;
    private View.OnLayoutChangeListener resize;
    private LinearLayout sheet;
    private int drinkState=-1;
    private LinearLayout column,list,actions;
    private TextView status,detail;
    private Button exit;
    private boolean textures,busy,compact;
    private FrameLayout host;
    private ZaxInGamePicker picker;
    private String selection="",message="";
    private JSONArray rows=new JSONArray();
    private List<String> mounted=Collections.emptyList();
    private String mountStatus="",textureId="",textureStatus="";
    public ZaxPackPanel(){}
    static void open(ZaxJuego a,String mode){
        if(a.isFinishing()||a.isDestroyed()||a.getFragmentManager().isStateSaved()||a.getFragmentManager().findFragmentByTag(TAG)!=null)return;
        ZaxPackPanel panel=new ZaxPackPanel();Bundle args=new Bundle();args.putString("mode",mode);panel.setArguments(args);
        a.getFragmentManager().beginTransaction().add(android.R.id.content,panel,TAG).commitNow();
    }
    static boolean back(ZaxJuego activity){
        if(ZaxSavePanel.back(activity)||ZaxTexturePacksPanel.back(activity))return true;  // (0.4.35's panels)
        if(ZaxPanel.back(activity))return true;  // (0.4.40)
        Fragment fragment=activity.getFragmentManager().findFragmentByTag(TAG);
        if(!(fragment instanceof ZaxPackPanel))return false;
        ZaxPackPanel panel=(ZaxPackPanel)fragment;
        if(panel.picker!=null)panel.picker.back();else if(panel.sheet!=null)panel.closeSheet();else panel.dismiss();
        return true;
    }
    private void dismiss(){
        Activity a=getActivity();
        if(isAdded())getFragmentManager().beginTransaction().remove(this).commitAllowingStateLoss();
        if(a instanceof ZaxJuego&&!a.isFinishing())((ZaxJuego)a).abrirAjustes();  // (back to the menu, where it was)
    }
    @Override public View onCreateView(LayoutInflater inflater,ViewGroup container,Bundle state){
        textures="texturas".equals(getArguments().getString("mode"));
        if(state!=null){selection=state.getString("sel","");compact=state.getBoolean("compact");}
        theme=ZaxMenuTheme.from(getActivity());
        column=vertical();column.setPadding(dp(12),dp(5),dp(12),dp(8));column.setBackground(new ZaxPageFade());ZaxVeil.watch(column);  // (137)
        LinearLayout bar=horizontal();column.addView(bar);
        TextView heading=label(textures?"Optimizar texturas":"Mods",20,theme.foreground);
        bar.addView(heading,new LinearLayout.LayoutParams(0,-2,1));
        exit=button("Volver",v->dismiss());bar.addView(exit);
        LinearLayout tools=horizontal();column.addView(tools);
        tools.addView(button(textures?"Elegir paquete":"+ Añadir mod",v->pick()));
        if(textures)tools.addView(button(compact?"Compresión · Máxima":"Compresión · Normal",v->{
            compact=!compact;((TextView)v).setText(compact?"Compresión · Máxima":"Compresión · Normal");
        }));
        ScrollView scroll=new ScrollView(getActivity());column.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        list=vertical();scroll.addView(list);
        detail=label("",13,theme.secondary);detail.setMaxLines(3);column.addView(detail);
        HorizontalScrollView strip=new HorizontalScrollView(getActivity());strip.setHorizontalScrollBarEnabled(false);
        actions=horizontal();strip.addView(actions);column.addView(strip);
        status=label("",12,theme.foreground);status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);column.addView(status);
        surface=container;
        host=new FrameLayout(getActivity());host.setClickable(true);host.addView(column);
        // Only the panel rectangle is a touch target. Android allocates each pointer to its
        // own child, so the stick can stay down while a second finger selects a mod.
        if(surface!=null){
            surface.setMotionEventSplittingEnabled(true);
            resize=(v,left,top,right,bottom,ol,ot,or,ob)->{
                if(right-left!=or-ol||bottom-top!=ob-ot)sizePanel(right-left,bottom-top);
            };
            surface.addOnLayoutChangeListener(resize);
            sizePanel(surface.getWidth(),surface.getHeight());
        }
        return host;
    }
    @Override public void onStart(){
        super.onStart();if(!busy&&picker==null)refresh();
    }
    private void sizePanel(int availableWidth,int availableHeight){
        if(availableWidth<=0||availableHeight<=0||host==null||getActivity()==null)return;
        int edge=getActivity().getSharedPreferences("radial",0).getInt("edge",ZaxWheelBounds.LEFT);
        boolean shelf=edge==EDGE_TOP||edge==EDGE_BOTTOM;
        int gravity=edge==ZaxWheelBounds.RIGHT?Gravity.END|Gravity.CENTER_VERTICAL:
            edge==EDGE_TOP?Gravity.TOP|Gravity.CENTER_HORIZONTAL:
            edge==EDGE_BOTTOM?Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL:Gravity.START|Gravity.CENTER_VERTICAL;
        int width=Math.min(availableWidth,Math.min(dp(shelf?690:520),Math.max(dp(290),(int)(availableWidth*(shelf?.72f:.56f)))));
        int height=Math.min(availableHeight,Math.max(dp(195),(int)(availableHeight*(shelf?.71f:.94f))));
        host.setLayoutParams(new FrameLayout.LayoutParams(width,height,gravity));
    }
    @Override public void onSaveInstanceState(Bundle out){super.onSaveInstanceState(out);out.putString("sel",selection);out.putBoolean("compact",compact);}
    private int dp(float v){return Math.round(getResources().getDisplayMetrics().density*v);}
    private LinearLayout vertical(){LinearLayout l=new LinearLayout(getActivity());l.setOrientation(LinearLayout.VERTICAL);return l;}
    private LinearLayout horizontal(){LinearLayout l=new LinearLayout(getActivity());l.setGravity(Gravity.CENTER_VERTICAL);return l;}
    private TextView label(String text,int sp,int color){TextView v=new TextView(getActivity());v.setText(text);v.setTextSize(sp);v.setTextColor(color);v.setGravity(Gravity.CENTER_VERTICAL);return v;}
    private Button button(String text,View.OnClickListener click){
        Button b=new Button(getActivity(),null,android.R.attr.borderlessButtonStyle);b.setText(text);b.setAllCaps(false);b.setTextColor(theme.foreground);
        b.setTextSize(13);b.setMinWidth(0);b.setMinimumWidth(0);b.setPadding(dp(7),0,dp(7),0);b.setOnClickListener(click);return b;
    }
    private Switch themedSwitch(){
        Switch toggle=new Switch(getActivity());
        int[][] states={{android.R.attr.state_checked},{}};
        toggle.setThumbTintList(new ColorStateList(states,new int[]{theme.foreground,theme.secondary}));
        toggle.setTrackTintList(new ColorStateList(states,new int[]{theme.secondary,theme.line}));
        return toggle;
    }
    private static String mark(File dir,String name)throws IOException{
        File f=new File(dir,name);return f.isFile()?new String(Files.readAllBytes(f.toPath()),StandardCharsets.UTF_8).trim():"";
    }
    private interface Task {String run(Activity a)throws Exception;}
    private void perform(String running,Task action){
        if(busy||getActivity()==null)return;busy=true;status.setText(running);disable(column,true);exit.setEnabled(true);
        Activity activity=getActivity();
        final FrameLayout requestedHost=host;
        ZaxHudMods.io.execute(()->{
            String result;
            try{result=action.run(activity);}catch(Exception|UnsatisfiedLinkError e){result="Error · "+(e.getMessage()==null?e.getClass().getSimpleName():e.getMessage());}
            int drink=-1;
            JSONArray entries=null;List<String> paths=new ArrayList<>();String mods="",texture="",texState="";
            try{
                entries=ZaxPackStore.read(activity);File root=ZaxPackStore.root(activity);
                String manifest=mark(root,"romfs.txt");if(!manifest.isEmpty())paths.addAll(Arrays.asList(manifest.split("\n")));
                if(!textures){
                    try{drink=ZaxDrinkMod.state();}catch(UnsatisfiedLinkError unavailable){android.util.Log.w("ZaxMods","Sin enlace del motor de trucos",unavailable);}
                }
                mods=mark(root,"romfs.txt.estado");texture=mark(root,"textura-inicio.txt");texState=mark(root,"textura.estado");
            }catch(Exception e){result="Error al leer el listado · "+e.getMessage();}
            final int readDrink=drink;final JSONArray received=entries;final String notice=result,ms=mods,tx=texture,ts=texState;
            activity.runOnUiThread(()->{
                if(host!=requestedHost || !isAdded() || getView()==null)return;
                busy=false;
                drinkState=readDrink;if(received!=null)rows=received;mounted=paths;mountStatus=ms;textureId=tx;textureStatus=ts;
                message=notice;disable(column,false);render();
            });
        });
    }
    private static void disable(View v,boolean off){
        v.setEnabled(!off);if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++)disable(g.getChildAt(i),off);}
    }
    private void refresh(){perform("Leyendo paquetes…",a->message);}
    private void pick(){
        if(picker!=null||busy)return;
        picker=new ZaxInGamePicker(getActivity(),textures?"texturas":"mods",choice->{
            closePicker();if(choice!=null)importChoice(choice);
        });
        column.setVisibility(View.GONE);host.addView(picker);
    }
    private void closePicker(){
        if(picker==null)return;
        picker.release();host.removeView(picker);picker=null;column.setVisibility(View.VISIBLE);
    }
    private void closeSheet(){
        if(sheet==null)return;
        host.removeView(sheet);sheet=null;column.setVisibility(View.VISIBLE);
    }
    private void sheet(String title,String text,View body,String confirm,Runnable action){
        closeSheet();sheet=vertical();sheet.setClickable(true);sheet.setPadding(dp(10),dp(5),dp(10),dp(5));
        sheet.setBackground(new ZaxPageFade());ZaxVeil.watch(sheet);  // (137)
        LinearLayout bar=horizontal();sheet.addView(bar);bar.addView(label(title,16,theme.foreground),new LinearLayout.LayoutParams(0,-2,1));
        bar.addView(button("Volver",v->closeSheet()));
        ScrollView scroll=new ScrollView(getActivity());sheet.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout contents=vertical();scroll.addView(contents);if(!text.isEmpty())contents.addView(label(text,14,theme.secondary));
        if(body!=null)contents.addView(body);
        if(action!=null)sheet.addView(button(confirm,v->{closeSheet();action.run();}));
        column.setVisibility(View.GONE);host.addView(sheet);
    }
    @Override public void onDestroyView(){
        if(surface!=null&&resize!=null)surface.removeOnLayoutChangeListener(resize);
        surface=null;resize=null;closePicker();closeSheet();host=null;busy=false;super.onDestroyView();
    }
    private void importChoice(Intent intent){
            boolean mode=compact;
            perform(textures?"Optimizando copia…":"Leyendo mod…",a->{
                JSONObject added=ZaxPackStore.add(a,intent,textures,mode);selection=added.getString("id");
                return textures?"Copia preparada. Compara el resultado antes de activarla.":"Mod añadido. Activa el interruptor para aplicarlo.";
            });
    }
    private JSONObject selected(){
        for(int i=0;i<rows.length();i++){
            JSONObject row=rows.optJSONObject(i);
            if(row!=null&&selection.equals(row.optString("id")))return row;
        }
        return null;
    }
    private boolean applies(JSONObject r){
        if(textures)return ZaxPackStore.texture(r);
        // (0.4.37: the mods that are part of the port now are not shown, even before they leave the list)
        return !ZaxPackStore.texture(r)&&!ZaxModKit.builtIn(getActivity(),r);
    }
    private String state(JSONObject r){
        if("trucos".equals(r.optString("type")))return drinkState<0?"Se activa dentro de la partida (Ajustes › Mods)":drinkState==1?"Activo en esta sesión":"Inactivo";
        // (0.4.40) a code mod (exefs: the mod, the single-screen mods) runs with the code library made with it: it goes in
        // with the game's files, not here
        if(r.optString("type").equals("codigo"))return "Mod de código · se instala en Archivos del juego junto a la biblioteca hecha con él (kit de PC)";
        if(ZaxModKit.handles(r.optString("type")))return ZaxModKit.state(getActivity(),r);
        String id=r.optString("id");boolean on=r.optBoolean("enabled");
        if(r.optString("type").equals("hud")){
            if(on&&!ZaxHudMods.lastError.isEmpty())return "Error · "+ZaxHudMods.lastError;
            return on?(ZaxHudMods.active(id)?"Activo":"Cargando…"):"Inactivo";
        }
        boolean current=false;String ack="";
        if(r.optString("type").equals("textura")){current=id.equals(textureId);ack=textureStatus;}
        else try{
            current=mounted.contains(ZaxPackStore.content(getActivity(),r).getCanonicalPath());ack=mountStatus;
            if(current&&on){
                List<String> expected=new ArrayList<>();
                for(int k=0;k<rows.length();k++){JSONObject candidate=rows.getJSONObject(k);
                    if(candidate.getString("type").equals("romfs")&&candidate.getBoolean("enabled"))
                        expected.add(ZaxPackStore.content(getActivity(),candidate).getCanonicalPath());}
                if(!expected.equals(mounted))return "Orden sin confirmar";
            }
        }catch(Exception e){return "Error de ruta";}
        if(current!=on)return "Pendiente de aplicar";
        if(!on)return "Inactivo";
        if(ack.equals("ok"))return "Activo";
        return ack.isEmpty()?"Pendiente de confirmación del motor":"Error · "+ack;
    }
    private void render(){
        list.removeAllViews();actions.removeAllViews();status.setText(message);
        int count=0;
        for(int i=0;i<rows.length();i++){
            JSONObject r=rows.optJSONObject(i);if(r==null||!applies(r))continue;count++;
            if(selection.isEmpty())selection=r.optString("id");
            LinearLayout row=horizontal();row.setPadding(dp(6),dp(1),dp(4),dp(1));
            boolean chosen=selection.equals(r.optString("id"));
            if(chosen)row.setBackground(new ColorDrawable(theme.panel));
            TextView t=label(r.optString("name")+"\n"+state(r),14,chosen?theme.foreground:theme.foreground);row.addView(t,new LinearLayout.LayoutParams(0,-2,1));
            Switch toggle=themedSwitch();toggle.setContentDescription("Activar "+r.optString("name"));toggle.setChecked("trucos".equals(r.optString("type"))?drinkState==1:r.optBoolean("enabled"));
            toggle.setEnabled(!r.optString("type").equals("codigo")&&(!"trucos".equals(r.optString("type"))||drinkState>=0));row.addView(toggle);list.addView(row);
            row.setOnClickListener(v->{selection=r.optString("id");render();});
            toggle.setOnCheckedChangeListener((v,enabled)->mutate(r.optString("id"),enabled?"on":"off"));
        }
        if(count==0)list.addView(label(textures?"Elige una carpeta, un ZIP o una textura PNG de MH4U.":"Sin mods. Con «+ Añadir mod» eliges el ZIP de un mod del port, una carpeta o ZIP de RomFS, o un PNG del HUD como zax-gs-confirmar.png.",14,theme.secondary));
        JSONObject r=selected();if(r==null||!applies(r)){detail.setText("");return;}
        String type=r.optString("type");
        String info=type.equals("trucos")?ZaxDrinkMod.INFO:type.equals("codigo")?"Contiene código. Requiere una recompilación compatible.":
            type.equals("hud")?"Pictogramas del port · Se aplican en vivo":
            type.equals("romfs")?"Recursos RomFS · El juego los lee al volver a abrirlos":
            ZaxModKit.handles(type)?ZaxModKit.describe(getActivity(),r):
            ZaxPackStore.legacyCompact(r)?"Textura original · resolución completa":
            "Sin pérdida · "+size(r.optLong("before"))+" → "+size(r.optLong("after"));
        // (0.4.47, Zax) the cheat pack's origin names the port alone (its rows saved before carried one more name)
        detail.setText(info+"\n"+(type.equals("trucos")?"MH4U-Project Zax · v1.0":r.optString("source"))+conflicts(r));
        detail.setOnClickListener(v->sheet(r.optString("name"),detail.getText().toString(),null,null,null));
        if(textures)actions.addView(button("Comparar con lupa",v->preview(r)));
        else {actions.addView(button("↑ Subir",v->mutate(r.optString("id"),"up")));actions.addView(button("↓ Bajar",v->mutate(r.optString("id"),"down")));}
        actions.addView(button("Quitar",v->sheet("Quitar "+r.optString("name"),
            "Se retirará del listado. Se conserva el archivo original.",null,"Quitar",()->mutate(r.optString("id"),"remove"))));
    }
    private String conflicts(JSONObject r){
        JSONArray keys=r.optJSONArray("keys");if(keys==null||keys.length()==0||!r.optBoolean("enabled"))return "";
        HashSet<String> own=new HashSet<>();for(int k=0;k<keys.length();k++)own.add(keys.optString(k));
        StringBuilder msg=new StringBuilder();boolean after=false;
        for(int j=0;j<rows.length();j++){
            JSONObject other=rows.optJSONObject(j);if(other==null)continue;if(other==r){after=true;continue;}
            if(!other.optBoolean("enabled")||!other.optString("type").equals(r.optString("type")))continue;
            JSONArray list=other.optJSONArray("keys");if(list==null)continue;
            for(int k=0;k<list.length();k++)if(own.contains(list.optString(k))){
                msg.append("\nConflicto con ").append(other.optString("name")).append(" · prevalece ").append(after?other.optString("name"):r.optString("name"));break;}
        }
        return msg.toString();
    }
    private static String size(long bytes){return String.format(Locale.ROOT,"%.2f MB",bytes/1048576d);}
    private void mutate(String id,String op){
        selection=id;
        perform(op.equals("on")?"Cargando…":"Aplicando…",a->{
            JSONArray old=ZaxPackStore.read(a),next=new JSONArray(old.toString());int i=0;while(i<next.length()&&!id.equals(next.getJSONObject(i).getString("id")))i++;
            if(i==next.length())throw new IOException("El paquete ya no existe.");
            JSONObject r=next.getJSONObject(i);String type=r.getString("type");
            if("trucos".equals(type)){
                if(op.equals("on")||op.equals("off")){
                    ZaxDrinkMod.apply(ZaxPackStore.content(a,r),op.equals("on"));
                    return op.equals("on")?"Trago rápido activo en esta sesión.":"Trago rápido desactivado.";
                }
                if(op.equals("remove") && ZaxDrinkMod.state()==1)ZaxDrinkMod.apply(ZaxPackStore.content(a,r),false);
            }
            if(op.equals("on")&&type.equals("codigo"))throw new IOException("Este paquete trae code.ips, que solo aplican los emuladores. Añade la versión del mod para este port (la que trae mod.json).");
            String said=null;
            if(ZaxModKit.handles(type)){
                if(op.equals("on")||op.equals("off"))said=ZaxModKit.set(a,r,ZaxPackStore.content(a,r),op.equals("on"));
                else if(op.equals("remove"))ZaxModKit.retire(a,r,ZaxPackStore.content(a,r));
            }
            if(op.equals("remove")){next.remove(i);selection="";}
            else if(op.equals("up")||op.equals("down")){
                int other=i+(op.equals("up")?-1:1);
                while(other>=0&&other<next.length()&&next.getJSONObject(other).getString("type").equals("textura"))other+=op.equals("up")?-1:1;
                if(other<0||other>=next.length())return "Ya está en ese extremo de la lista.";
                JSONObject prev=next.getJSONObject(other);next.put(other,r);next.put(i,prev);
            }else{
                if(type.equals("textura")&&op.equals("on"))for(int k=0;k<next.length();k++)if(next.getJSONObject(k).getString("type").equals("textura"))next.getJSONObject(k).put("enabled",false);
                r.put("enabled",op.equals("on"));
            }
            if(type.equals("romfs")||type.equals("textura"))ZaxLivePacks.update(a,old,next,type.equals("textura"));
            // (0.0.7 prueba 427, Zax: «un aviso para que cargue… también con las texturas»)
            if(type.equals("textura")&&!op.equals("remove"))ZaxPregunta.avisarReinicio(a,ZaxLang.english()?"Textures ready":"Texturas listas",
                    ZaxLang.english()?"Restart the game so the texture pack loads completely.":"Reinicia el juego para que el paquete de texturas cargue por completo.");
            else ZaxPackStore.update(a,old,next,type.equals("hud"));
            if(op.equals("remove"))ZaxPackStore.markForRemoval(a,id);
            if(said!=null)return said;
            return op.equals("remove")?"Entrada retirada del listado.":type.equals("romfs")?"RomFS actualizado. Los recursos en memoria cambian cuando el juego los vuelve a cargar.":type.equals("textura")?"Texturas aplicadas en esta sesión.":type.equals("hud")?"HUD actualizado.":"Selección guardada.";
        });
    }
    private void preview(JSONObject r){
        try{
            File output=ZaxPackStore.content(getActivity(),r);
            String sample=r.getString("sample");File src=new File(ZaxPackStore.original(getActivity(),r),sample),dst=new File(output,sample);
            LinearLayout pair=horizontal();
            for(File file:new File[]{src,dst}){
                BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;BitmapFactory.decodeFile(file.getPath(),o);
                if(o.outWidth<1||o.outHeight<1)throw new IOException("No se pudo abrir la muestra.");
                // Compare the same central quarter in each resolution.
                BitmapRegionDecoder decoder=BitmapRegionDecoder.newInstance(file.getPath(),false);
                int w=decoder.getWidth(),h=decoder.getHeight(),x=w/4,y=h/4;
                Rect crop=new Rect(x,y,Math.max(x+1,w-x),Math.max(y+1,h-y));
                o.inJustDecodeBounds=false;o.inSampleSize=1;while(Math.max(crop.width(),crop.height())/o.inSampleSize>768)o.inSampleSize*=2;
                Bitmap bmp;try{bmp=decoder.decodeRegion(crop,o);}finally{decoder.recycle();}
                ImageView image=new ImageView(getActivity());image.setImageBitmap(bmp);pair.addView(image,new LinearLayout.LayoutParams(0,dp(130),1));
            }
            sheet("Original · Optimizada","",pair,null,null);
        }catch(Exception e){status.setText("No se pudo comparar la muestra: "+e.getMessage());}
    }
}
