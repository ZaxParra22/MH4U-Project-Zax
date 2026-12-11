package com.mh4u.projectzax;

import android.app.Activity;
import android.content.Context;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import org.json.*;

/** Launcher-side configuration, read by the rendering engine at its next start. */
public final class MotorSettings {
    private static final String[] BUTTONS={"stick","ataque","impulso","superior","inferior","envainar","rodar","fijar","confirmar","volver","inicio","ajustes","casa","carrera","cinematica"};
    private MotorSettings() {}
    private static Path file(Activity a){return a.getFilesDir().toPath().resolve("motor/mh4u-app.ini");}
    static List<String> load(Path file) throws IOException {
        if(!Files.exists(file))return new ArrayList<>();
        if(Files.size(file)>2*1024*1024)throw new IOException("Fichero de ajustes demasiado grande");
        return Files.readAllLines(file,StandardCharsets.UTF_8);
    }
    static int find(List<String> lines,String key){
        boolean graphics=false;int index=-1;
        for(int i=0;i<lines.size();i++){
            String t=lines.get(i).trim();
            if(t.startsWith("[")&&t.endsWith("]"))graphics=t.substring(1,t.length()-1).trim().equalsIgnoreCase("Graphics");
            else if(graphics && !t.startsWith("#")&&!t.startsWith(";")){
                int eq=t.indexOf('=');
                if(eq>=0 && t.substring(0,eq).trim().equalsIgnoreCase(key))index=i;
            }
        }
        return index;
    }
    static String get(List<String> lines,String key,String fallback){
        int i=find(lines,key);
        if(i<0)return fallback;
        String line=lines.get(i);return line.substring(line.indexOf('=')+1).trim();
    }
    static void set(List<String> lines,String key,String value){
        int i=find(lines,key);String line=key+" = "+value;
        if(i>=0){lines.set(i,line);return;}
        for(int k=lines.size()-1;k>=0;k--){
            String s=lines.get(k).trim();
            if(s.startsWith("[")&&s.endsWith("]")&&s.substring(1,s.length()-1).trim().equalsIgnoreCase("Graphics")){
                lines.add(k+1,line);return;
            }
        }
        lines.add("[Graphics]");lines.add(line);
    }
    static synchronized String read(Activity a){
        try {
            List<String> lines=load(file(a));
            int scale=100;
            try{scale=Integer.parseInt(get(lines,"RenderScale","100"));}catch(NumberFormatException ignored){}
            JSONObject v=new JSONObject().put("escala",Math.max(0,Math.min(100,scale))).put("mostrarFps",true);
            return new JSONObject().put("ok",true).put("valores",v).put("automatico",find(lines,"RenderScale")<0).toString();
        }catch(Exception e){return fail("No se pudieron leer los ajustes del motor.");}
    }
    static synchronized String write(Activity a,int scale,boolean showFps){
        if(scale<0||scale>100)return fail("Resolución fuera de rango.");
        try {
            Path dest=file(a);Files.createDirectories(dest.getParent());
            List<String> lines=load(dest);set(lines,"RenderScale",Integer.toString(scale));set(lines,"FpsCounter","on");
            // (beta 0.1.0, APK 98) the in-game menu's scale (RenderQuarters and its profile and percentage) came before
            // RenderScale in the engine: the launcher's choice is now the one it reads (the menu sets them again)
            for(String key:new String[]{"RenderQuarters","RenderProfileQuarters","RenderPercent"}){
                int i;while((i=find(lines,key))>=0)lines.remove(i);
            }
            Path tmp=Files.createTempFile(dest.getParent(),"ajustes-",".tmp");
            try{Files.write(tmp,lines,StandardCharsets.UTF_8);Files.move(tmp,dest,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
            finally{Files.deleteIfExists(tmp);}
            return read(a);
        } catch(Exception e){return fail("No se pudieron guardar los ajustes del motor.");}
    }
    public static String readControls(Activity a){
        try{
            return new JSONObject().put("ok",true).put("perfil",new JSONObject(a.getSharedPreferences("val_habar",Context.MODE_PRIVATE).getString("perfilControles","{}"))).toString();
        }catch(Exception e){return fail("No se pudo leer el perfil.");}
    }
    public static String writeControls(Activity a,String raw){
        // (171, Zax, 6-12: «los botones, al ajustarlo y salir del juego, se restablece todo») every piece of the profile
        // is kept, not only the first fifteen buttons' own names: the buttons added since (the pad, the item wheel, the
        // map, the Signal, the kick…) and every button of a control type of the player's own (saved under its prefix)
        // were dropped here on each save, so they were back at their first place the next time the game was opened. A
        // value out of its range is brought into it, not a reason to refuse the whole profile.
        if(raw==null || raw.length()>262144)return fail("Perfil no válido.");
        try{
            JSONObject obj=new JSONObject(raw),clean=new JSONObject();
            for(java.util.Iterator<String> it=obj.keys();it.hasNext();){
                String id=it.next();
                JSONObject p=obj.optJSONObject(id);
                if(p==null || id.equals("joystick") || !id.matches("[A-Za-z0-9_]{1,64}") || !p.has("x") || !p.has("y"))continue;
                JSONObject c=new JSONObject();
                boolean good=true;
                for(String key:new String[]{"x","y","s","o"}){
                    double n=p.optDouble(key,"s".equals(key)||"o".equals(key)?100:Double.NaN);
                    double min="s".equals(key)?60:"o".equals(key)?25:0;
                    double max="s".equals(key)?200:"o".equals(key)?100:1;
                    if(!Double.isFinite(n)){good=false;break;}
                    c.put(key,Math.max(min,Math.min(max,n)));
                }
                if(!good)continue;
                double touch=p.optDouble("toque",100);
                c.put("toque",Double.isFinite(touch)?Math.max(100,Math.min(160,touch)):100);clean.put(id,c);
            }
            // (171: a type has its own names for its keys, the console base's stick too: no fixed list of them is asked for)
            if(clean.length()==0)return fail("Perfil incompleto.");
            JSONObject joy=obj.optJSONObject("joystick");
            if(joy!=null){
                String mode=joy.getString("modo");
                int dead=joy.getInt("zonaMuerta");
                if(!Arrays.asList("fijo","flotante","hibrido").contains(mode)||dead<0||dead>45)return fail("Joystick fuera de rango.");
                String runMode=joy.optString("carreraModo","mixto");
                if(!Arrays.asList("mixto","palanca","boton").contains(runMode))return fail("Modo de carrera fuera de rango.");
                int start=joy.optInt("carreraUmbral",80),lock=joy.optInt("engancheUmbral",96);
                int horizontal=joy.optInt("camaraX",100),vertical=joy.optInt("camaraY",100),slop=joy.optInt("camaraZona",5);
                if(start<60||start>99||lock<60||lock>100||horizontal<25||horizontal>300||
                   vertical<25||vertical>300||slop<0||slop>24)return fail("Ajustes de carrera o cámara fuera de rango.");
                clean.put("joystick",new JSONObject().put("modo",mode).put("zonaMuerta",dead)
                        .put("carreraModo",runMode).put("carreraEnganche",joy.optBoolean("carreraEnganche",true))
                        .put("carreraUmbral",start).put("engancheUmbral",Math.max(start,lock))
                        .put("camaraX",horizontal).put("camaraY",vertical).put("camaraZona",slop));
            }
            for(String key:new String[]{"hudEscala","hudOpacidad"}){
                if(!obj.has(key))continue;
                int value=obj.getInt(key);
                int min=key.equals("hudEscala")?60:25,max=key.equals("hudEscala")?200:100;
                if(value<min||value>max)return fail("HUD fuera de rango.");
                clean.put(key,value);
            }
            // (ZaxFormato) the shape of the screen the places were made on goes with them
            double aspecto=obj.optDouble("aspecto",0);
            if(aspecto>1 && aspecto<4)clean.put("aspecto",aspecto);
            boolean ok=a.getSharedPreferences("val_habar",Context.MODE_PRIVATE).edit().putString("perfilControles",clean.toString()).commit();
            return ok?readControls(a):fail("No se pudo guardar el perfil de controles.");
        }catch(Exception e){return fail("Perfil de controles no válido.");}
    }
    private static String fail(String message){return "{\"ok\":false,\"mensaje\":"+JSONObject.quote(message)+"}";}
}
