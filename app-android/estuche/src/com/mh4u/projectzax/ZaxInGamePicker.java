// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.app.Activity;
import android.content.Intent;
import android.os.CancellationSignal;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import java.io.File;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Native in-game browser. File access and persisted roots are shared with the launcher.
 * Modes: "texturas" and "mods" (a folder, a ZIP or a PNG), "partidas" (a folder or a ZIP with a save), "destino" (a
 * folder to export into) and "marcar-texturas" (0.4.35: a box on each folder of the device's storage; "Usar marcadas"
 * gives their paths, "marked", for the textures read where they are).
 */
public final class ZaxInGamePicker extends LinearLayout {
    public interface Listener { void close(Intent choice); }
    private record Row(ZaxFileLocations.Entry entry,String trail,String info) {
        Row(ZaxFileLocations.Entry entry,String trail){this(entry,trail,"");}
    }
    private record Folder(ZaxFileLocations.Entry entry,String path) {}
    private record Page(Folder folder,String search) {}
    private static final int MAX_RESULTS=250;
    private final Activity activity;
    private final String mode;
    private final LinkedHashSet<String> marked=new LinkedHashSet<>();
    private final Listener listener;
    private final ZaxMenuTheme theme;
    private final ZaxFileLocations locations;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final ArrayDeque<Page> history=new ArrayDeque<>();
    private final ArrayList<Row> rows=new ArrayList<>();
    private final ListView files;
    private final EditText query;
    private final TextView route,status;
    private final Button use,up;
    private final RowAdapter adapter=new RowAdapter();
    private CancellationSignal request;
    private Page page=new Page(null,"");
    private Row selected;
    private boolean closed;

    public ZaxInGamePicker(Activity activity,String mode,Listener listener){
        super(activity);
        this.activity=activity;this.listener=listener;this.theme=ZaxMenuTheme.from(activity);this.mode=mode==null?"":mode;
        locations=new ZaxFileLocations(activity);setOrientation(VERTICAL);setClickable(true);
        setFocusableInTouchMode(true);setBackgroundColor(theme.background);setPadding(dp(8),dp(4),dp(8),dp(4));
        LinearLayout header=line();addView(header);
        up=button("Subir",v->back());header.addView(up);
        route=label("",13);header.addView(route,new LayoutParams(0,-2,1));
        header.addView(button("Volver",v->listener.close(null)));
        LinearLayout search=line();addView(search);
        query=new EditText(activity);query.setSingleLine(true);query.setTextColor(theme.foreground);
        query.setHintTextColor(theme.secondary);query.setTextSize(14);query.setHint(marking()||"texturas".equals(mode)?"Buscar texturas":"partidas".equals(mode)?"Buscar partidas":"contenido".equals(mode)?"Buscar DLC y misiones":"destino".equals(mode)?"Buscar carpetas":"Buscar mods");
        query.setBackgroundTintList(android.content.res.ColorStateList.valueOf(theme.secondary));
        query.setImeOptions(EditorInfo.IME_ACTION_SEARCH|EditorInfo.IME_FLAG_NO_EXTRACT_UI|EditorInfo.IME_FLAG_NO_FULLSCREEN);
        search.addView(query,new LayoutParams(0,-2,1));search.addView(button("Buscar",v->search()));
        query.setOnEditorActionListener((v,action,event)->{
            if(action!=EditorInfo.IME_ACTION_SEARCH&&(event==null||event.getKeyCode()!=KeyEvent.KEYCODE_ENTER||event.getAction()!=KeyEvent.ACTION_DOWN))return false;
            search();return true;
        });
        files=new ListView(activity);files.setCacheColorHint(0);files.setDivider(new android.graphics.drawable.ColorDrawable(theme.line));
        files.setDividerHeight(dp(1));files.setAdapter(adapter);addView(files,new LayoutParams(-1,0,1));
        files.setOnItemClickListener((parent,v,position,id)->select(rows.get(position)));
        LinearLayout footer=line();addView(footer);status=label("",12);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        footer.addView(status,new LayoutParams(0,-2,1));
        use=button("Usar carpeta",v->accept());footer.addView(use);
        requestFocus();load(page);
    }
    private int dp(int v){return Math.round(getResources().getDisplayMetrics().density*v);}
    private LinearLayout line(){LinearLayout row=new LinearLayout(activity);row.setGravity(Gravity.CENTER_VERTICAL);return row;}
    private TextView label(String text,int size){TextView view=new TextView(activity);view.setTextColor(theme.foreground);view.setText(text);view.setTextSize(size);return view;}
    private Button button(String title,OnClickListener action){
        Button b=new Button(activity,null,android.R.attr.borderlessButtonStyle);b.setMinWidth(0);b.setMinimumWidth(0);
        b.setPadding(dp(7),0,dp(7),0);b.setTextSize(13);b.setTextColor(theme.foreground);
        b.setAllCaps(false);b.setText(title);b.setOnClickListener(action);return b;
    }
    private final class RowAdapter extends BaseAdapter {
        public int getCount(){return rows.size();}
        public Row getItem(int i){return rows.get(i);}
        public long getItemId(int i){return i;}
        public View getView(int i,View recycled,ViewGroup group){
            Row row=rows.get(i);boolean chosen=selected==row;
            String text=(row.entry.directory?"›  ":"")+row.entry.name+(row.trail.isEmpty()?"":"\n"+row.trail)+(row.info.isEmpty()?"":"\n"+row.info);
            if(!marking()){
                TextView item=recycled instanceof TextView?(TextView)recycled:label("",14);
                item.setText(text);
                item.setPadding(dp(8),dp(7),dp(8),dp(7));item.setMinHeight(dp(38));
                item.setTextColor(chosen?theme.background:theme.foreground);item.setBackgroundColor(chosen?theme.foreground:theme.panel);
                return item;
            }
            // (marking: a box for each folder of the device's storage, the row itself opens the folder)
            LinearLayout line=recycled instanceof LinearLayout?(LinearLayout)recycled:line();
            line.removeAllViews();line.setPadding(dp(4),dp(4),dp(8),dp(4));line.setMinimumHeight(dp(42));
            String path=markPath(row.entry);
            boolean on=path!=null&&marked.contains(path);
            line.setBackgroundColor(on?theme.panel:theme.background);
            CheckBox box=new CheckBox(activity);box.setButtonTintList(android.content.res.ColorStateList.valueOf(theme.foreground));
            box.setChecked(on);box.setEnabled(path!=null);box.setFocusable(false);
            box.setContentDescription("Marcar "+row.entry.name);
            box.setVisibility(row.entry.directory?VISIBLE:INVISIBLE);
            box.setOnClickListener(v->{if(path==null)return;if(!marked.add(path))marked.remove(path);markStatus();adapter.notifyDataSetChanged();});
            line.addView(box);
            TextView name=label(text,14);name.setTextColor(path!=null||!row.entry.directory?theme.foreground:theme.secondary);
            line.addView(name,new LayoutParams(0,-2,1));
            if(row.entry.directory)line.addView(label("Abrir ›",13));
            return line;
        }
    }
    private boolean marking(){return "marcar-texturas".equals(mode);}
    /** A folder that can be marked: one of the device's storage (its path), not one granted through Android's documents. */
    private String markPath(ZaxFileLocations.Entry e){
        if(!e.directory||!"file".equals(e.uri.getScheme()))return null;
        try{return locations.checkedFile(new File(e.uri.getPath())).getPath();}catch(Exception gone){return null;}
    }
    private void markStatus(){
        use.setEnabled(!marked.isEmpty());
        status.setText(marked.isEmpty()?"Marca uno o varios paquetes. Toca el nombre para entrar en una carpeta.":
            marked.size()==1?"1 marcada":marked.size()+" marcadas");
    }
    private void select(Row row){
        if("zax".equals(row.entry.uri.getScheme())){
            status.setText("Autoriza una carpeta en el gestor de inicio. Las ubicaciones disponibles se pueden usar ahora.");return;
        }
        if(row.entry.directory){
            String base=row.trail.isEmpty()?folderName(page.folder):row.trail;
            String path=base.isEmpty()?row.entry.name:base+" / "+row.entry.name;
            history.push(page);load(new Page(new Folder(row.entry,path),""));return;
        }
        if(marking()||"destino".equals(mode))return;
        selected=row;use.setText("Añadir archivo");use.setEnabled(true);status.setText(row.entry.name);adapter.notifyDataSetChanged();
    }
    private static String folderName(Folder folder){return folder==null?"":folder.path;}
    private void accept(){
        if(marking()){
            if(marked.isEmpty()||closed)return;
            listener.close(new Intent().putStringArrayListExtra("marked",new ArrayList<>(marked)));return;
        }
        ZaxFileLocations.Entry entry=selected!=null?selected.entry:page.folder!=null&&page.search.isEmpty()?page.folder.entry:null;
        if(entry==null||closed)return;
        Intent choice=new Intent().putExtra("uri",entry.uri.toString()).putExtra("directory",entry.directory)
            .putExtra("name",entry.name).putExtra("tree",entry.tree==null?"":entry.tree.toString());
        try{
            if("file".equals(entry.uri.getScheme())){
                File file=locations.checkedFile(new File(entry.uri.getPath()));
                if(!file.exists())throw new java.io.IOException();
                choice.putExtra("localPath",file.getPath());
            }
            listener.close(choice);
        }catch(Exception changed){status.setText("La selección ya no está disponible.");}
    }
    public void back(){if(history.isEmpty())listener.close(null);else load(history.pop());}
    private void search(){
        String value=query.getText().toString().trim();
        InputMethodManager keyboard=(InputMethodManager)activity.getSystemService(Activity.INPUT_METHOD_SERVICE);
        if(keyboard!=null)keyboard.hideSoftInputFromWindow(query.getWindowToken(),0);
        requestFocus();
        if(page.search.isEmpty()&&!value.isEmpty())history.push(page);
        if(value.isEmpty()&&!page.search.isEmpty()&&!history.isEmpty()){load(history.pop());return;}
        load(new Page(page.folder,value));
    }
    public void release(){
        closed=true;if(request!=null)request.cancel();
        worker.shutdownNow();
        if(query.hasFocus()){
            InputMethodManager keyboard=(InputMethodManager)activity.getSystemService(Activity.INPUT_METHOD_SERVICE);
            if(keyboard!=null)keyboard.hideSoftInputFromWindow(query.getWindowToken(),0);
        }
    }
    private boolean supported(ZaxFileLocations.Entry e){
        String name=e.name.toLowerCase(Locale.ROOT);
        if(marking()||"destino".equals(mode))return e.directory;
        if("partidas".equals(mode))return e.directory||name.endsWith(".zip");
        if("contenido".equals(mode))return e.directory||name.endsWith(".zip")||name.endsWith(".cia");  // (148: DLC y eventos)
        // (0.0.5c) the report's own picture: an image of the phone's
        if("imagen".equals(mode))return e.directory||name.endsWith(".png")||name.endsWith(".jpg")||name.endsWith(".jpeg")||name.endsWith(".webp");
        return e.directory||name.endsWith(".png")||name.endsWith(".zip");
    }
    /** (marking) What a folder of the device's storage holds: a pack.json, how many tex1_ files right in it. */
    private String textureInfo(ZaxFileLocations.Entry e){
        String path=markPath(e);
        if(path==null)return e.directory&&e.tree!=null?"carpeta autorizada: se puede copiar, no leer en su sitio":"";
        File dir=new File(path);
        String[] names=dir.list();
        if(names==null)return "sin acceso";
        int tex=0,folders=0;boolean json=false;
        for(String n:names){
            String l=n.toLowerCase(Locale.ROOT);
            if(l.equals("pack.json"))json=true;
            else if(l.startsWith("tex1_")&&l.endsWith(".png"))tex++;
            else if(new File(dir,n).isDirectory())folders++;
        }
        StringBuilder out=new StringBuilder();
        if(json)out.append("pack.json");
        if(tex>0)out.append(out.length()>0?" · ":"").append(tex).append(" texturas aquí");
        if(folders>0)out.append(out.length()>0?" · ":"").append(folders==1?"1 carpeta":folders+" carpetas");
        return out.length()==0?"vacía":out.toString();
    }
    private List<ZaxFileLocations.Entry> children(Folder folder,CancellationSignal signal)throws Exception{
        return folder==null?locations.roots(signal):locations.children(signal,folder.entry);
    }
    private void load(Page target){
        if(closed)return;
        if(request!=null)request.cancel();
        CancellationSignal token=new CancellationSignal();request=token;page=target;selected=null;
        rows.clear();adapter.notifyDataSetChanged();use.setEnabled(false);up.setEnabled(!history.isEmpty());
        route.setText(target.folder==null?"Ubicaciones":target.folder.path);
        query.setText(target.search);status.setText(target.search.isEmpty()?"Leyendo carpeta…":"Buscando…");
        use.setText(marking()?"Usar marcadas":"destino".equals(mode)?"Exportar aquí":"Usar carpeta");
        worker.execute(()->{
            ArrayList<Row> result=new ArrayList<>();
            boolean capped=false;int unreadable=0;
            try{
                if(target.search.isEmpty()){
                    for(ZaxFileLocations.Entry e:children(target.folder,token))if(supported(e))
                        result.add(new Row(e,"",marking()?textureInfo(e):""));
                }else{
                    String pattern=target.search.toLowerCase(Locale.ROOT);
                    ArrayDeque<Folder> directories=new ArrayDeque<>();HashSet<String> seen=new HashSet<>();
                    if(target.folder!=null)directories.add(target.folder);
                    else for(ZaxFileLocations.Entry root:locations.roots(token))
                        if(root.directory&&!"zax".equals(root.uri.getScheme()))directories.add(new Folder(root,root.name));
                    while(!directories.isEmpty()){
                        token.throwIfCanceled();Folder folder=directories.removeFirst();
                        if(!seen.add(folder.entry.uri.toString()))continue;
                        List<ZaxFileLocations.Entry> entries;
                        try{entries=locations.children(token,folder.entry);}catch(java.io.IOException|SecurityException unavailable){unreadable++;continue;}
                        for(ZaxFileLocations.Entry e:entries){
                            token.throwIfCanceled();
                            if(!supported(e))continue;
                            if(e.name.toLowerCase(Locale.ROOT).contains(pattern))result.add(new Row(e,folder.path));
                            if(result.size()==MAX_RESULTS){capped=true;break;}
                            if(e.directory)directories.addLast(new Folder(e,folder.path+" / "+e.name));
                        }
                        if(capped)break;
                    }
                }
                String note=capped?"Primeros "+MAX_RESULTS+" resultados. Precisa el nombre.":
                    result.isEmpty()?(target.search.isEmpty()?"Carpeta sin archivos compatibles.":"Sin coincidencias."):"";
                if(unreadable>0)note+=(note.isEmpty()?"":" ")+"Hay carpetas sin acceso.";
                String message=note;
                activity.runOnUiThread(()->{if(closed||request!=token)return;
                    rows.addAll(result);adapter.notifyDataSetChanged();files.setSelection(0);
                    if(marking()){markStatus();if(!message.isEmpty())status.setText(message);}
                    else{status.setText(message);use.setEnabled(target.folder!=null&&target.search.isEmpty());}
                });
            }catch(Exception e){
                activity.runOnUiThread(()->{if(!closed&&request==token)status.setText("No se pudo leer la ubicación. Puedes volver y elegir otra.");});
            }
        });
    }
}
