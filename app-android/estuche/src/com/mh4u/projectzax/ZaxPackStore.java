// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.FutureTask;
import java.util.regex.*;

final class ZaxPackStore {
    static final Pattern TEX=Pattern.compile("tex1_(\\d+)x(\\d+)_(?:0x)?[0-9a-f]{1,16}_\\d+(?:_mip\\d+)?\\.png",Pattern.CASE_INSENSITIVE);
    static File root(Context c){return new File(ZaxCarpetas.motor(c),"contenido-zax");}
    private static File packs(Context c){return new File(root(c),"paquetes");}
    private static File index(Context c){return new File(root(c),"lista.json");}
    static JSONArray read(Context c)throws Exception {
        try{return new JSONArray(new String(Files.readAllBytes(index(c).toPath()),StandardCharsets.UTF_8));}
        catch(NoSuchFileException absent){return new JSONArray();}
    }
    static void write(Context c,JSONArray settings)throws IOException {
        ZaxPackFiles.writeAtomic(index(c),settings.toString());
    }
    static boolean legacyCompact(JSONObject entry) {
        return "textura".equals(entry.optString("type")) && entry.optBoolean("compact")
            && !entry.optBoolean("fullResolution");
    }
    static File original(Context c,JSONObject entry)throws Exception {
        return packagePath(c,entry,"original");
    }
    static File content(Context c,JSONObject entry)throws Exception {
        if(FOLDER.equals(entry.optString("type")))return new File(entry.getString("path"));
        return packagePath(c,entry,legacyCompact(entry)?"original":"relative");
    }
    /** (0.4.35) A texture pack read where it is: its folder on the device's storage, nothing copied. */
    static final String FOLDER="texturas-carpeta";
    static boolean texture(JSONObject r){String t=r.optString("type");return "textura".equals(t)||FOLDER.equals(t);}
    static List<String> parts(JSONObject r){
        JSONArray a=r.optJSONArray("parts");if(a==null)return null;
        List<String> out=new ArrayList<>();for(int i=0;i<a.length();i++)out.add(a.optString(i));return out;
    }
    /** The engine's selection (hd_textures.h): the texture packs switched on, in the list's order (the first wins). */
    static String textureSelection(Context c,JSONArray rows)throws Exception{return textureSelection(c,rows,false);}
    /** `starting`: a pack's folder that isn't there (a card taken out) is left out, not a reason to stop the game. */
    static String textureSelection(Context c,JSONArray rows,boolean starting)throws Exception{
        StringBuilder out=new StringBuilder();
        for(int i=0;i<rows.length();i++){
            JSONObject r=rows.getJSONObject(i);
            if(!r.optBoolean("enabled")||!texture(r))continue;
            File folder=content(c,r);
            if(!folder.isDirectory()&&starting&&FOLDER.equals(r.optString("type"))){
                android.util.Log.w("ZaxMods","Sin la carpeta de texturas "+folder+": se empieza sin ella");continue;
            }
            if(!folder.isDirectory())throw new IOException("Falta la carpeta de "+r.getString("name")+".");
            out.append(ZaxTextureFolders.line(folder.getCanonicalPath(),FOLDER.equals(r.optString("type"))?parts(r):null)).append('\n');
        }
        return out.toString();
    }
    /** The ids of the texture packs switched on, one a line (textura-inicio.txt: what the engine took). */
    static String textureIds(JSONArray rows)throws Exception{
        StringBuilder out=new StringBuilder();
        for(int i=0;i<rows.length();i++){JSONObject r=rows.getJSONObject(i);if(r.optBoolean("enabled")&&texture(r))out.append(r.getString("id")).append('\n');}
        return out.toString().trim();
    }
    /**
     * The folders marked with the browser, as packs read where they are: a mark inside a pack (a folder under one with a
     * pack.json) is that pack with that part marked; a folder already in the list gets the new part. Each must have PNG
     * textures. They start switched on, after the packs already there.
     */
    static String addFolders(Context c,List<String> marked)throws Exception{
        JSONArray all=read(c);
        File top=new File("/storage");
        LinkedHashMap<String,List<String>> wanted=new LinkedHashMap<>();
        LinkedHashSet<String> whole=new LinkedHashSet<>();
        for(String m:marked){
            File f=new File(m).getCanonicalFile();
            if(!f.isDirectory())throw new IOException("La carpeta "+f.getName()+" ya no está.");
            String[] src=ZaxTextureFolders.sourceFor(f,top);
            if(src[1]==null)whole.add(src[0]);
            wanted.put(src[0],ZaxTextureFolders.union(wanted.containsKey(src[0])?wanted.get(src[0]):new ArrayList<>(),src[1]==null?null:Collections.singletonList(src[1])));
        }
        int added=0,joined=0;
        for(Map.Entry<String,List<String>> w:wanted.entrySet()){
            List<String> parts=whole.contains(w.getKey())?null:w.getValue();
            File folder=new File(w.getKey());
            int count=ZaxTextureFolders.count(folder,0);
            if(count==0)throw new IOException(folder.getName()+" no tiene texturas PNG.");
            JSONObject same=null;
            for(int i=0;i<all.length();i++){JSONObject r=all.getJSONObject(i);if(FOLDER.equals(r.optString("type"))&&w.getKey().equals(r.optString("path")))same=r;}
            if(same!=null){
                List<String> next=ZaxTextureFolders.union(parts(same),parts);
                if(next==null)same.remove("parts");else same.put("parts",new JSONArray(next));
                same.put("enabled",true);joined++;continue;
            }
            JSONObject row=new JSONObject().put("id",UUID.randomUUID().toString()).put("name",folder.getName()).put("type",FOLDER)
                .put("path",w.getKey()).put("source",w.getKey()).put("enabled",true).put("count",count);
            if(parts!=null)row.put("parts",new JSONArray(parts));
            all.put(row);added++;
        }
        write(c,all);
        return (added==1?"1 paquete añadido":added+" paquetes añadidos")+(joined>0?(joined==1?", 1 ampliado":", "+joined+" ampliados"):"")+".";
    }
    private static File packagePath(Context c,JSONObject entry,String field)throws Exception {
        String id=entry.getString("id");if(!id.matches("[a-f0-9-]{36}"))throw new IOException("Identificador inválido.");
        File dir=new File(packs(c),id), selected=new File(dir,entry.getString(field)).getCanonicalFile();
        if(!selected.equals(dir.getCanonicalFile())&&!selected.getPath().startsWith(dir.getCanonicalPath()+File.separator))
            throw new IOException("Ruta privada inválida.");
        return selected;
    }
    private static boolean hasCode(File dir){
        for(String path:new String[]{"exheader.bin","exefs","code.bin","code.ips","code.bps"})
            if(new File(dir,path).exists())return true;
        return false;
    }
    private static boolean hasHud(File dir){for(String key:ZaxHudMods.names)if(new File(dir,key+".png").isFile())return true;return false;}
    private static File locate(File dir,boolean texture)throws IOException{
        for(int depth=0;depth<32;depth++){
            File[] children=ZaxPackFiles.children(dir);
            if(texture){
                if(new File(dir,"pack.json").isFile())return dir;
                for(File item:children)if(TEX.matcher(item.getName()).matches())return dir;
            }else{
                if(ZaxModKit.is(dir))return dir;
                if(new File(dir,"mod.json").isFile() && new File(dir,"trucos.txt").isFile())return dir;
                if(hasCode(dir)||new File(dir,"romfs").isDirectory()||new File(dir,"romfs_ext").isDirectory()||hasHud(dir))return dir;
                if(hasHud(new File(dir,"hud")))return new File(dir,"hud");
            }
            File child=null;
            for(File entry:children)if(entry.isDirectory()&&!entry.getName().startsWith(".")&&!entry.getName().equals("__MACOSX")){
                if(child!=null)throw new IOException("Selecciona la carpeta de un solo paquete.");child=entry;
            }
            if(child==null)break;dir=child;
        }
        throw new IOException(texture?"Falta un paquete de texturas PNG de MH4U.":"Se esperaba romfs, romfs_ext o pictogramas PNG del HUD.");
    }
    private static Set<String> mapped(File pack)throws Exception{
        Set<String> result=new HashSet<>();File json=new File(pack,"pack.json");
        if(!json.isFile())return result;
        if(json.length()>(16<<20))throw new IOException("pack.json es demasiado grande.");
        JSONObject config=new JSONObject(new String(Files.readAllBytes(json.toPath()),StandardCharsets.UTF_8));
        JSONObject options=config.getJSONObject("options");
        for(String key:new String[]{"skip_mipmap","flip_png_files","use_new_hash"})
            if(!(options.opt(key) instanceof Boolean))throw new IOException("Falta un valor lógico en options."+key);
        JSONObject map=config.optJSONObject("textures");if(map==null)return result;
        for(Iterator<String> keys=map.keys();keys.hasNext();){
            String hash=keys.next();if(!hash.trim().matches("(?i)(?:0x)?[0-9a-f]{1,16}"))continue;
            Object values=map.get(hash);JSONArray names=values instanceof JSONArray?(JSONArray)values:new JSONArray().put(values);
            for(int i=0;i<names.length();i++)if(names.opt(i) instanceof String){
                String name=names.getString(i).replace((char)92,'/');result.add(name.substring(name.lastIndexOf('/')+1));
            }
        }
        return result;
    }
    /** Each row has a stable UUID even if two source packages share the same filename. */
    static JSONObject add(Context c,Intent choice,boolean texture,boolean compact)throws Exception{
        String id=UUID.randomUUID().toString(),name=choice.getStringExtra("name");
        ZaxPackFiles.mkdir(packs(c));File staging=new File(packs(c),"tmp-"+id),finalDir=new File(packs(c),id);
        ZaxPackFiles.mkdir(staging);
        boolean moved=false,committed=false;
        try{
            File original=new File(staging,"original");ZaxPackFiles.mkdir(original);ZaxPackFiles.copy(c,choice,original);
            File in=locate(original,texture),out=in;
            String kind=texture?"textura":hasCode(in)?"codigo":hasHud(in)?"hud":"romfs";
            if(!texture && new File(in,"mod.json").isFile() && new File(in,"trucos.txt").isFile()){
                ZaxDrinkMod.verify(in);
                JSONArray existing=read(c);
                for(int k=0;k<existing.length();k++)
                    if("trucos".equals(existing.getJSONObject(k).optString("type")))return existing.getJSONObject(k);
                kind="trucos";name=ZaxDrinkMod.NAME;
            }
            // Mods kept apart from the app: engine switches or an ARM64 library, described by their own mod.json.
            JSONObject kit=!texture && ZaxModKit.is(in)?ZaxModKit.verify(in):null;
            if(kit!=null&&ZaxModKit.builtIn(kit))
                throw new IOException("«"+kit.getString("nombre").trim()+"» ya forma parte del port: funciona siempre, no hace falta añadirlo.");
            if(kit!=null){kind=kit.getString("tipo");name=kit.getString("nombre").trim();}
            JSONObject row=new JSONObject().put("id",id).put("name",name).put("type",kind).put("enabled",false)
                .put("source",kind.equals("trucos")?"MH4U-project Zax · v1.0":android.net.Uri.decode(choice.getStringExtra("uri")));  // (0.4.47, Zax) the port's name alone
            List<String> keys=new ArrayList<>();
            if(texture){
                out=new File(staging,"optimizado");ZaxPackFiles.mkdir(out);
                Set<String> mapped=mapped(in);File dest=out;long[] totals={0,0,0};String[] preview={""};
                ZaxPackFiles.visit(in,in,(f,rel)->{
                    File target=new File(dest,rel);ZaxPackFiles.mkdir(target.getParentFile());totals[0]+=f.length();
                    boolean png=f.getName().toLowerCase(Locale.ROOT).endsWith(".png");
                    if(png){
                        boolean standard=TEX.matcher(f.getName()).matches();
                        ZaxPng.optimize(f,target,compact);
                        if((standard||mapped.contains(f.getName()))&&!f.getName().endsWith(".norm.png")){totals[2]++;if(preview[0].isEmpty())preview[0]=rel;}
                    }else Files.copy(f.toPath(),target.toPath());
                    totals[1]+=target.length();
                });
                if(totals[2]==0)throw new IOException("Faltan texturas tex1_*.png o mapas de color registrados en pack.json.");
                row.put("original",staging.toPath().relativize(in.toPath()).toString())
                   .put("sample",preview[0]).put("before",totals[0]).put("after",totals[1]).put("compact",compact).put("fullResolution",true);
            }else if(kind.equals("hud")){
                for(String key:ZaxHudMods.names)if(new File(in,key+".png").isFile())keys.add(key);
            }else if(kind.equals("romfs")){
                for(String sub:new String[]{"romfs","romfs_ext"}){
                    File part=new File(in,sub);
                    if(part.isDirectory())ZaxPackFiles.visit(part,part,(f,rel)->keys.add(
                        (sub.equals("romfs_ext")?rel.replaceFirst("(?i)\\.(ips|bps|stub)$",""):rel).toLowerCase(Locale.ROOT)));
                }
                if(keys.isEmpty())throw new IOException("El mod RomFS no contiene recursos.");
            }
            row.put("relative",staging.toPath().relativize(out.toPath()).toString()).put("keys",new JSONArray(keys));
            Files.move(staging.toPath(),finalDir.toPath());moved=true;
            JSONArray all=read(c);all.put(row);write(c,all);committed=true;return row;
        }finally{
            if(!committed)ZaxPackFiles.discard(packs(c),moved?finalDir:staging);
        }
    }
    static void update(Activity a,JSONArray before,JSONArray after,boolean live)throws Exception {
        if(!live){write(a,after);return;}
        ZaxHudMods.Plan next=ZaxHudMods.plan(a,after);
        write(a,after);
        FutureTask<Void> change=new FutureTask<>(()->{ZaxHudMods.apply(next);return null;});
        a.runOnUiThread(change);
        try{change.get();}catch(Exception ex){write(a,before);throw new IOException("No se pudo activar el HUD: "+
            (ex.getCause()==null?ex:ex.getCause()).getMessage(),ex);}
    }
    static void markForRemoval(Context c,String id)throws IOException{
        if(!id.matches("[a-f0-9-]{36}"))throw new IOException("Identificador inválido.");
        File queue=new File(root(c),"retirar");ZaxPackFiles.mkdir(queue);
        ZaxPackFiles.writeAtomic(new File(queue,id),"");
    }
    static String launch(Context c)throws Exception{
        JSONArray entries=read(c);Set<String> used=new HashSet<>();StringBuilder romfs=new StringBuilder();
        for(int i=0;i<entries.length();i++){
            JSONObject r=entries.getJSONObject(i);String id=r.getString("id");used.add(id);
            if(!r.optBoolean("enabled"))continue;
            if(texture(r))continue;  // (textureSelection)
            File content=content(c,r);if(!content.isDirectory())throw new IOException("Falta el paquete "+r.getString("name"));
            if(r.getString("type").equals("romfs"))romfs.append(content.getCanonicalPath()).append('\n');
        }
        String selection=textureSelection(c,entries,true),textureIds=textureIds(entries);
        File root=root(c);ZaxPackFiles.mkdir(root);
        File manifest=new File(root,"romfs.txt");
        ZaxPackFiles.writeAtomic(manifest,romfs.toString());ZaxPackFiles.writeAtomic(new File(root,"romfs.txt.estado"),"");
        ZaxPackFiles.writeAtomic(new File(root,"textura-inicio.txt"),textureIds);
        File textureList=new File(root,"texturas.txt");ZaxPackFiles.writeAtomic(textureList,selection);
        File textureStatus=new File(root,"textura.estado");ZaxPackFiles.writeAtomic(textureStatus,"");
        File queue=new File(root,"retirar");
        if(queue.isDirectory())for(File marker:ZaxPackFiles.children(queue)){
            String id=marker.getName();
            if(!id.matches("[a-f0-9-]{36}"))continue;
            try{
                if(!used.contains(id))ZaxPackFiles.discard(packs(c),new File(packs(c),id));
                Files.deleteIfExists(marker.toPath());
            }catch(IOException e){android.util.Log.w("ZaxMods","Se volverá a intentar retirar la copia privada",e);}
        }
        // (the packs read where they are may have spaces in their paths: the launch line gets the file of the selection)
        if(textureList.getCanonicalPath().matches(".*\\s.*"))throw new IOException("La carpeta privada de la app tiene espacios en su ruta.");
        return " ZAX_ROMFS_LIST="+manifest.getCanonicalPath()+(selection.isEmpty()?"":" MH4N_TEXTURE_PACKS=@"+textureList.getCanonicalPath()+" ZAX_TEXTURE_STATUS="+textureStatus.getCanonicalPath());
    }
    private ZaxPackStore(){}
}
