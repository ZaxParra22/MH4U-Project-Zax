// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.view.View;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** A running game applies a complete verified atlas to the native HUD in one UI turn. */
public final class ZaxHudMods {
    static final ExecutorService io=Executors.newSingleThreadExecutor();
    static final Set<String> names=Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
        "zax-gs-confirmar","zax-gs-volver","zax-gs-ajustes","zax-gs-talk","zax-gs-gather","zax-gs-carve","zax-gs-honey",
        "zax-gs-mushroom","zax-gs-mine","zax-gs-bugnet","zax-gs-use","zax-gs-interact")));
    private static Map<String,Bitmap> live,base;
    private static Runnable notify;
    private static Object owner;
    static String lastError="";
    private static List<String> active=new ArrayList<>();

    public static void attach(Activity activity,Map<String,Bitmap> images,Runnable invalidate){
        Object token=new Object();owner=token;live=images;base=new HashMap<>();
        for(String name:names)if(images.containsKey(name))base.put(name,images.get(name));
        notify=invalidate;active=new ArrayList<>();lastError="";
        View decor=activity.getWindow().getDecorView();
        decor.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener(){
            public void onViewAttachedToWindow(View view){}
            public void onViewDetachedFromWindow(View view){
                decor.removeOnAttachStateChangeListener(this);
                if(owner==token){owner=null;live=null;base=null;notify=null;active=new ArrayList<>();}
            }
        });
        io.execute(()->{
            try{
                JSONArray settings=ZaxPackStore.read(activity);
                Plan plan=plan(activity,settings);
                activity.runOnUiThread(()->{if(owner==token)try{apply(plan);}catch(IOException e){lastError=e.getMessage();}});
            }catch(Exception e){activity.runOnUiThread(()->{if(owner==token)lastError=e.getMessage();});}
        });
    }
    static final class Plan {
        final Map<String,Bitmap> sprites=new HashMap<>();
        final List<String> ids=new ArrayList<>();
    }
    static Plan plan(Activity a,JSONArray entries)throws Exception{
        Plan p=new Plan();
        Map<String,File> files=new HashMap<>();
        for(int i=0;i<entries.length();i++){
            JSONObject r=entries.getJSONObject(i);
            if(!r.getBoolean("enabled")||!r.getString("type").equals("hud"))continue;
            File dir=ZaxPackStore.content(a,r);
            for(String name:names){File file=new File(dir,name+".png");if(file.isFile())files.put(name,file);}
            p.ids.add(r.getString("id"));
        }
        for(Map.Entry<String,File> entry:files.entrySet()){
            File f=entry.getValue();BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;
            BitmapFactory.decodeFile(f.getPath(),o);
            try(DataInputStream header=new DataInputStream(new FileInputStream(f))){
                if(header.readLong()!=0x89504e470d0a1a0aL)throw new IOException("El pictograma no es PNG: "+f.getName());
            }
            if(o.outWidth<=0||o.outHeight<=0||o.outWidth>1024||o.outHeight>1024)
                throw new IOException("Pictograma inválido o superior a 1024 px: "+f.getName());
            Bitmap b=BitmapFactory.decodeFile(f.getPath());
            if(b==null)throw new IOException("No se pudo cargar "+f.getName());
            p.sprites.put(entry.getKey(),b);
        }
        return p;
    }
    static void apply(Plan p)throws IOException{
        if(live==null||base==null)throw new IOException("El HUD todavía no está conectado.");
        for(String key:p.sprites.keySet())if(!base.containsKey(key))throw new IOException("El HUD no admite "+key);
        live.putAll(base);live.putAll(p.sprites);active=new ArrayList<>(p.ids);lastError="";notify.run();
    }
    static boolean active(String id){return active.contains(id);}
    private ZaxHudMods(){}
}
