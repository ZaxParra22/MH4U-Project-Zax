// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.content.Context;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;

/** Mirrors the accepted native generation and the launch selection under the package I/O executor. */
final class ZaxLivePacks {
    private static native boolean replace(boolean textures,String resources);
    private static final class Selection {
        String path="", id="";
        Selection(Context context,JSONArray rows,boolean textures)throws Exception{
            if(textures){  // (0.4.35: every texture pack switched on, read where it is, in the list's order)
                path=ZaxPackStore.textureSelection(context,rows);id=ZaxPackStore.textureIds(rows);return;
            }
            StringBuilder folders=new StringBuilder();
            for(int i=0;i<rows.length();i++){
                JSONObject row=rows.getJSONObject(i);
                if(!row.optBoolean("enabled")||!(textures?"textura":"romfs").equals(row.optString("type")))continue;
                File folder=ZaxPackStore.content(context,row);
                if(!folder.isDirectory())throw new IOException("Falta "+row.getString("name")+".");
                if(textures){id=row.getString("id");path=folder.getCanonicalPath();}
                else folders.append(folder.getCanonicalPath()).append('\n');
            }
            if(!textures)path=folders.toString();
        }
        void record(File root,boolean textures)throws IOException{
            if(textures){
                ZaxPackFiles.writeAtomic(new File(root,"textura-inicio.txt"),id);
                ZaxPackFiles.writeAtomic(new File(root,"texturas.txt"),path);
                ZaxPackFiles.writeAtomic(new File(root,"textura.estado"),"ok");
            }else{
                ZaxPackFiles.writeAtomic(new File(root,"romfs.txt"),path);
                ZaxPackFiles.writeAtomic(new File(root,"romfs.txt.estado"),"ok");
            }
        }
    }
    static void update(Context context,JSONArray before,JSONArray after,boolean textures)throws Exception{
        Selection previous=new Selection(context,before,textures), next=new Selection(context,after,textures);
        ZaxPackStore.write(context,after);
        if(previous.path.equals(next.path))return;
        boolean swapped=false;
        try{
            if(!replace(textures,next.path))throw new IOException(textures?
                "El motor no aceptó el paquete de texturas en esta sesión.":
                "El motor no pudo montar los recursos RomFS.");
            swapped=true;
            next.record(ZaxPackStore.root(context),textures);
        }catch(Exception failure){
            if(swapped){
                if(!replace(textures,previous.path))throw new IOException("El motor aceptó el cambio pero falló su registro y reversión.",failure);
                previous.record(ZaxPackStore.root(context),textures);
            }
            ZaxPackStore.write(context,before);
            throw failure;
        }
    }
    private ZaxLivePacks(){}
}
