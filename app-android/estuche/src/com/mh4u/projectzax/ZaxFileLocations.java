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
    private java.io.File ownFolder() {
        return activity.getExternalFilesDir(null);
    }
    java.io.File checkedFile(java.io.File f) throws IOException {
        java.io.File file=f.getCanonicalFile();
        java.io.File root=ownFolder();
        boolean own=root!=null && (file.equals(root.getCanonicalFile()) ||
            file.getPath().startsWith(root.getCanonicalPath()+java.io.File.separator));
        if(own)return file;
        java.io.File shared=android.os.Environment.getExternalStorageDirectory();
        if(shared==null||!storageEnabled())throw new IOException("Ubicación sin acceso.");
        shared=shared.getCanonicalFile();
        boolean inShared=file.equals(shared)||file.getPath().startsWith(shared.getPath()+java.io.File.separator);
        if(!inShared) throw new IOException("Ubicación sin acceso.");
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
                java.io.File shared = android.os.Environment.getExternalStorageDirectory();
                java.io.File raiz = shared == null ? null : shared.getCanonicalFile();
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
                    Entry e = local(pasos.get(i), padre, i == 0 ? "Almacenamiento interno" : pasos.get(i).getName());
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
