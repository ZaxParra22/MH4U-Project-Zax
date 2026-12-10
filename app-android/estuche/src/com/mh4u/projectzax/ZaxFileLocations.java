// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.app.Activity;
import android.database.Cursor;
import android.net.Uri;
import android.os.CancellationSignal;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;

import org.json.JSONException;
import org.json.JSONObject;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Files and persisted document roots available to both the launcher and in-game browser. */
final class ZaxFileLocations {
    static final String LOCATIONS="@ubicaciones";
    private final Activity activity;
    ZaxFileLocations(Activity activity){this.activity=activity;}
    private static final String[] COLUMNS = {Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE};
    private final String sessionKey = UUID.randomUUID().toString();
    final class Entry {
        final String token;
        final Uri uri, tree;
        final String parent, name;
        final boolean directory;
        final long size;
        Entry(Uri uri, Uri tree, String parent, String name, boolean directory, long size) {
            // Re-visiting a page reuses the same session handle without discarding earlier selections.
            String identity = sessionKey + "\n" + parent + "\n" + uri;
            token = UUID.nameUUIDFromBytes(identity.getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
            this.uri = uri; this.tree = tree; this.parent = parent;
            this.name = name; this.directory = directory; this.size = size;
        }
        JSONObject json() throws JSONException {
            return new JSONObject().put("id", token).put("nombre", name)
                    .put("carpeta", directory).put("tamano", size);
        }
    }
    boolean storageEnabled() {
        if(android.os.Build.VERSION.SDK_INT>=30){
            try {return android.os.Environment.isExternalStorageManager();}
            catch(RuntimeException unavailable){return false;} // No mounted shared volume; SAF roots remain available.
        }
        return activity.checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE)==android.content.pm.PackageManager.PERMISSION_GRANTED;
    }
    /** (0.0.5c, Zax: «darle la capacidad de acceder a tarjetas sd, memoria externa; vi que solo accede al de sistema»)
     *  Every mounted volume besides the phone's own storage: a microSD card, a USB memory. Its root and its name. */
    static final class Volume {
        final java.io.File root; final String label; final android.os.storage.StorageVolume system;
        Volume(java.io.File r,String l,android.os.storage.StorageVolume v){root=r;label=l;system=v;}
    }
    // (a card can come and go: the list is read again after a few seconds, never once per file of a listing)
    private List<Volume> volumesCache;private long volumesAt;
    List<Volume> volumes() {
        long now=android.os.SystemClock.uptimeMillis();
        if(volumesCache!=null && now-volumesAt<4000)return volumesCache;
        volumesCache=readVolumes();volumesAt=now;return volumesCache;
    }
    private List<Volume> readVolumes() {
        List<Volume> out=new ArrayList<>();
        java.io.File primary=android.os.Environment.getExternalStorageDirectory();
        String primaryPath=null;
        try{primaryPath=primary==null?null:primary.getCanonicalPath();}catch(IOException ignored){}
        java.util.Set<String> seen=new java.util.HashSet<>();
        if(primaryPath!=null)seen.add(primaryPath);
        int sd=0,usb=0;
        try{
            android.os.storage.StorageManager sm=(android.os.storage.StorageManager)activity.getSystemService(android.content.Context.STORAGE_SERVICE);
            for(android.os.storage.StorageVolume v:sm.getStorageVolumes()){
                if(v.isPrimary()||!android.os.Environment.MEDIA_MOUNTED.equals(v.getState()))continue;
                java.io.File root=null;
                if(android.os.Build.VERSION.SDK_INT>=30)root=v.getDirectory();
                else if(v.getUuid()!=null)root=new java.io.File("/storage/"+v.getUuid());
                if(root==null)continue;
                String path;try{path=root.getCanonicalPath();}catch(IOException e){continue;}
                if(!seen.add(path))continue;
                String what=v.getDescription(activity);
                boolean card=v.isRemovable()&&(what==null||!what.toLowerCase(java.util.Locale.ROOT).contains("usb"));
                String label=card?"Tarjeta SD":"Memoria USB";
                int n=card?++sd:++usb;
                out.add(new Volume(new java.io.File(path),n>1?label+" "+n:label,v));
            }
        }catch(RuntimeException ignored){}
        // (older ones, or a phone whose list is short: the app's own folders on each volume tell their roots)
        for(java.io.File own:activity.getExternalFilesDirs(null)){
            if(own==null)continue;
            String p=own.getAbsolutePath();int cut=p.indexOf("/Android/data/");
            if(cut<=0)continue;
            String path;try{path=new java.io.File(p.substring(0,cut)).getCanonicalPath();}catch(IOException e){continue;}
            if(!seen.add(path))continue;
            out.add(new Volume(new java.io.File(path),++sd>1?"Tarjeta SD "+sd:"Tarjeta SD",null));
        }
        return out;
    }
    /** (0.0.5c) Android's folder picker, opened on that volume when the phone can (Android 10 and later). */
    android.content.Intent accesoVolumen(int i){
        List<Volume> vols=volumes();
        android.content.Intent pick=null;
        if(i>=0 && i<vols.size() && vols.get(i).system!=null && android.os.Build.VERSION.SDK_INT>=29)
            pick=vols.get(i).system.createOpenDocumentTreeIntent();
        if(pick==null)pick=new android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT_TREE);
        return pick.addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION|android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                |android.content.Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
    }
    /** The volume (the phone's own, a card, a USB memory) that holds this file, or null. */
    private java.io.File volumeOf(java.io.File file) throws IOException {
        java.util.List<java.io.File> roots=new ArrayList<>();
        java.io.File shared=android.os.Environment.getExternalStorageDirectory();
        if(shared!=null)roots.add(shared.getCanonicalFile());
        for(Volume v:volumes())roots.add(v.root);
        for(java.io.File r:roots)
            if(file.equals(r)||file.getPath().startsWith(r.getPath()+java.io.File.separator))return r;
        return null;
    }
    private java.io.File ownFolder() {
        return activity.getExternalFilesDir(null);
    }
    java.io.File checkedFile(java.io.File f) throws IOException {
        java.io.File file=f.getCanonicalFile();
        java.io.File root=ownFolder();
        boolean own=root!=null && (file.equals(root.getCanonicalFile()) ||
            file.getPath().startsWith(root.getCanonicalPath()+java.io.File.separator));
        if(own)return file;
        // (0.0.5c) the phone's storage or a card / USB memory, all with the files access granted
        if(!storageEnabled() || volumeOf(file)==null) throw new IOException("Ubicación sin acceso.");
        return file;
    }
    private Entry local(java.io.File f,String parent,String label) throws IOException {
        java.io.File file=checkedFile(f);
        return new Entry(Uri.fromFile(file),null,parent,label,file.isDirectory(),file.isFile()?file.length():-1);
    }
    List<Entry> roots(CancellationSignal signal) throws Exception {
        List<Entry> dirs=new ArrayList<>();
        if(storageEnabled()) dirs.add(local(android.os.Environment.getExternalStorageDirectory(),LOCATIONS,"Almacenamiento interno"));
        else dirs.add(new Entry(Uri.parse("zax://acceso-almacenamiento"),null,LOCATIONS,"Almacenamiento interno",true,-1));
        // (0.0.5c) the microSD card and USB memories, beside the phone's storage
        // (0.0.5c, Zax: «no reconoce unidad de almacenamiento externo, como memoria SD») a volume the files access
        // cannot read (a USB memory on Android 11 and later, a card some phones keep apart): Android's own picker opened on
        // it, once; what it grants stays among the locations (and this one is not listed twice)
        List<Volume> vols=volumes();
        StringBuilder said=new StringBuilder("Ubicaciones: acceso="+storageEnabled()+" volúmenes="+vols.size());
        try{
            android.os.storage.StorageManager sm=(android.os.storage.StorageManager)activity.getSystemService(android.content.Context.STORAGE_SERVICE);
            for(android.os.storage.StorageVolume v:sm.getStorageVolumes())
                said.append(" | ").append(v.getDescription(activity)).append(" ").append(v.getState()).append(v.isPrimary()?" primario":"")
                    .append(v.isRemovable()?" extraíble":"").append(" uuid=").append(v.getUuid())
                    .append(android.os.Build.VERSION.SDK_INT>=30&&v.getDirectory()!=null?" "+v.getDirectory():"");
        }catch(RuntimeException ignored){}
        java.util.Set<String> concedidos=new java.util.HashSet<>();
        for(android.content.UriPermission g:activity.getContentResolver().getPersistedUriPermissions()){
            try{if(DocumentsContract.isTreeUri(g.getUri()))concedidos.add(DocumentsContract.getTreeDocumentId(g.getUri()).split(":",2)[0]);}
            catch(RuntimeException ignored){}
        }
        for(int i=0;i<vols.size();i++){
            Volume v=vols.get(i);
            java.io.File[] dentro=storageEnabled()?v.root.listFiles():null;
            said.append(" || ").append(v.label).append(" ").append(v.root).append(dentro!=null?" legible":" sin lectura");
            if(dentro!=null){try{dirs.add(local(v.root,LOCATIONS,v.label));continue;}catch(IOException unreadable){}}
            if(concedidos.contains(v.root.getName()))continue;  // (granted before: listed below with its own name)
            dirs.add(new Entry(Uri.parse("zax://acceso-volumen/"+i),null,LOCATIONS,v.label,true,-1));
        }
        android.util.Log.i("MH4U-Zax",said.toString());
        java.io.File own=ownFolder();
        if(own!=null) dirs.add(local(own,LOCATIONS,"Carpeta de la app"));
        for(android.content.UriPermission grant:activity.getContentResolver().getPersistedUriPermissions()) {
            Uri tree=grant.getUri();
            if(!grant.isReadPermission() || !DocumentsContract.isTreeUri(tree)) continue;
            try {
                Uri doc=DocumentsContract.buildDocumentUriUsingTree(tree,DocumentsContract.getTreeDocumentId(tree));
                try(Cursor c=activity.getContentResolver().query(doc,new String[]{Document.COLUMN_DISPLAY_NAME},null,null,null,signal)) {
                    if(c!=null && c.moveToFirst()) dirs.add(new Entry(doc,tree,LOCATIONS,name(c,0),true,-1));
                }
            } catch(SecurityException ignored) { /* revoked */ }
        }
        for(String uriText:activity.getSharedPreferences("MainActivity", Activity.MODE_PRIVATE).getStringSet("zax_tree_bookmarks",java.util.Collections.emptySet())){
            Uri doc=Uri.parse(uriText);
            if(dirs.stream().anyMatch(d->d.uri.equals(doc)))continue;
            try{
                Uri tree=DocumentsContract.buildTreeDocumentUri(doc.getAuthority(),DocumentsContract.getTreeDocumentId(doc));
                try(Cursor c=activity.getContentResolver().query(doc,new String[]{Document.COLUMN_DISPLAY_NAME},null,null,null,signal)){
                    if(c!=null && c.moveToFirst())dirs.add(new Entry(doc,tree,LOCATIONS,name(c,0),true,-1));
                }
            }catch(RuntimeException ignored){ /* A provider can revoke an old bookmark. */ }
        }
        for(String path:activity.getSharedPreferences("MainActivity", Activity.MODE_PRIVATE).getStringSet("zax_folder_bookmarks",java.util.Collections.emptySet())) {
            try {
                java.io.File f=checkedFile(new java.io.File(path));
                if(f.isDirectory())dirs.add(local(f,LOCATIONS,f.getName()));
            }catch(IOException ignored) { /* permission can change */ }
        }
        return dirs;
    }
    /** (APK 102, Zax: «por qué no aparecen añadidos al volver a entrar al launcher») The folder of an earlier session
     *  (ZaxExportarBiblioteca.destinoDeCarpeta): its entries from the storage's root down to it, the folder the last, so
     *  «↑» still climbs; null when it is gone or no longer reachable. */
    List<Entry> volverA(String destino) {
        try {
            if (destino.startsWith("file:")) {
                java.io.File carpeta = checkedFile(new java.io.File(destino.substring(5)));
                if (!carpeta.isDirectory()) return null;
                // (0.0.5c) the volume that holds it: the phone's own, or a card / USB memory
                java.io.File raiz = volumeOf(carpeta);
                java.io.File shared = android.os.Environment.getExternalStorageDirectory();
                String nombreRaiz = "Almacenamiento interno";
                if (raiz != null && (shared == null || !raiz.equals(shared.getCanonicalFile())))
                    for (Volume v : volumes()) if (v.root.equals(raiz)) nombreRaiz = v.label;
                List<java.io.File> pasos = new ArrayList<>();
                for (java.io.File f = carpeta; f != null; f = f.getParentFile()) {
                    pasos.add(0, f);
                    if (f.equals(raiz)) break;
                }
                List<Entry> cadena = new ArrayList<>();
                if (raiz == null || !pasos.get(0).equals(raiz)) {  // (the app's own folder: by itself)
                    cadena.add(local(carpeta, LOCATIONS, carpeta.getName()));
                    return cadena;
                }
                String padre = LOCATIONS;
                for (int i = 0; i < pasos.size(); i++) {
                    Entry e = local(pasos.get(i), padre, i == 0 ? nombreRaiz : pasos.get(i).getName());
                    cadena.add(e);
                    padre = e.token;
                }
                return cadena;
            }
            if (destino.startsWith("tree:")) {
                int corte = destino.indexOf('\n');
                if (corte < 0) return null;
                Uri tree = Uri.parse(destino.substring(5, corte)), doc = Uri.parse(destino.substring(corte + 1));
                boolean concedido = false;
                for (android.content.UriPermission p : activity.getContentResolver().getPersistedUriPermissions())
                    concedido |= p.isReadPermission() && p.getUri().equals(tree);
                if (!concedido) return null;
                String nombre;
                try (Cursor c = activity.getContentResolver().query(doc,
                        new String[]{Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE}, null, null, null)) {
                    if (c == null || !c.moveToFirst() || !Document.MIME_TYPE_DIR.equals(c.getString(1))) return null;
                    nombre = name(c, 0);
                }
                List<Entry> cadena = new ArrayList<>();
                cadena.add(new Entry(doc, tree, LOCATIONS, nombre, true, -1));
                return cadena;
            }
        } catch (Exception perdida) {
            // moved, deleted, or the access was taken back: Ubicaciones, as before
        }
        return null;
    }
    List<Entry> children(CancellationSignal signal,Entry dir) throws Exception {
        return dir.tree==null ? readLocal(signal,dir) : readDirectory(signal,dir);
    }
    private List<Entry> readLocal(CancellationSignal signal,Entry dir) throws Exception {
        java.io.File folder=checkedFile(new java.io.File(dir.uri.getPath()));
        java.io.File[] children=folder.listFiles();
        if(children==null)throw new IOException("No se puede leer esta carpeta.");
        List<Entry> list=new ArrayList<>();
        for(java.io.File f:children){
            signal.throwIfCanceled();
            if(f.isHidden()||java.nio.file.Files.isSymbolicLink(f.toPath()))continue;
            if(f.isFile()||f.isDirectory()) list.add(local(f,dir.token,f.getName()));
        }
        list.sort((a,b)->a.directory==b.directory?a.name.compareToIgnoreCase(b.name):(a.directory?-1:1));
        return list;
    }
    private static String name(Cursor c, int col) { return c.isNull(col) ? "Sin nombre" : c.getString(col); }
    private static long size(Cursor c, int col) { return c.isNull(col) ? -1 : c.getLong(col); }

    private List<Entry> readDirectory(CancellationSignal signal, Entry parent) throws Exception {
        Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(parent.tree, DocumentsContract.getDocumentId(parent.uri));
        List<Entry> files = new ArrayList<>();
        try (Cursor c = activity.getContentResolver().query(children,COLUMNS,null,null,null,signal)) {
            if (c == null) throw new IOException();
            while (c.moveToNext()) {
                signal.throwIfCanceled();
                Uri uri = DocumentsContract.buildDocumentUriUsingTree(parent.tree,c.getString(0));
                boolean directory = Document.MIME_TYPE_DIR.equals(c.getString(2));
                files.add(new Entry(uri,parent.tree,parent.token,name(c,1),directory,size(c,3)));
            }
        }
        files.sort((a,b) -> a.directory != b.directory ? (a.directory ? -1 : 1) : a.name.compareToIgnoreCase(b.name));
        return files;
    }
}
