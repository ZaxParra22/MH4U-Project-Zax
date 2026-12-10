// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Imports only the selected tree or archive, into a newly allocated private directory. */
final class ZaxPackFiles {
    private final File root;
    private int count;
    private long bytes;
    private final long capacity;
    private final Set<String> documents=new HashSet<>();
    private final byte[] buffer=new byte[65536];
    private ZaxPackFiles(File root){this.root=root;long free=root.getUsableSpace();capacity=free>0?Math.max(0,free-(16L<<20)):Long.MAX_VALUE;}

    static String name(String value) throws IOException {
        if(value==null || value.isEmpty() || value.equals(".") || value.equals("..") ||
                value.length()>240 || java.util.regex.Pattern.compile("[\\p{Cntrl}/\\\\:]").matcher(value).find())
            throw new IOException("Nombre de archivo no admitido.");
        return value;
    }
    static void copy(Context c,Intent choice,File root) throws Exception {
        ZaxPackFiles op=new ZaxPackFiles(root);
        Uri uri=Uri.parse(choice.getStringExtra("uri"));
        File local=null;
        if("file".equals(uri.getScheme())){
            String path=choice.getStringExtra("localPath");
            if(path==null||path.isEmpty()||!new File(path).isAbsolute())throw new IOException("Ruta de archivo inválida.");
            local=new File(path).getCanonicalFile();
            if(root.getCanonicalFile().toPath().startsWith(local.toPath()))throw new IOException("Elige la carpeta de un paquete.");
        }
        if(choice.getBooleanExtra("directory",false)){
            if("file".equals(uri.getScheme())){
                op.directory(local.toPath(),root,0);
            }else{
                String tree=choice.getStringExtra("tree");
                if(!"content".equals(uri.getScheme())||tree==null||tree.isEmpty())throw new IOException("Carpeta sin acceso.");
                op.directory(c.getContentResolver(),Uri.parse(tree),uri,root,0);
            }
        }else {
            String filename=name(choice.getStringExtra("name")),lower=filename.toLowerCase(Locale.ROOT);
            if(!lower.endsWith(".zip")&&!lower.endsWith(".png"))throw new IOException("Selecciona una carpeta, un ZIP o un PNG compatible.");
            try(InputStream raw=local!=null?new FileInputStream(local):c.getContentResolver().openInputStream(uri)){
                if(raw==null)throw new IOException("No se pudo abrir el archivo.");
                if(lower.endsWith(".zip"))op.archive(raw);
                else{op.entry(1);op.write(raw,new File(root,filename));}
            }
        }
        if(op.count==0)throw new IOException("La selección está vacía.");
    }
    private void entry(int depth)throws IOException{
        if(++count>120000 || depth>48)throw new IOException("El paquete supera el límite de archivos o niveles.");
    }
    private void write(InputStream in,File target)throws IOException{
        if(!target.createNewFile())throw new IOException("Recurso duplicado: "+target.getName());
        try(OutputStream out=new BufferedOutputStream(new FileOutputStream(target))){
            for(int n;(n=in.read(buffer))!=-1;){
                bytes+=n;
                if(bytes>capacity)throw new IOException("El almacenamiento disponible es insuficiente para el paquete.");
                out.write(buffer,0,n);
            }
        }
    }
    private void directory(Path source,File into,int depth)throws IOException{
        entry(depth);
        if(Files.isSymbolicLink(source))throw new IOException("El paquete contiene un enlace.");
        try(DirectoryStream<Path> children=Files.newDirectoryStream(source)){
            for(Path path:children){
                File dest=new File(into,name(path.getFileName().toString()));
                if(Files.isSymbolicLink(path))throw new IOException("El paquete contiene un enlace.");
                if(Files.isDirectory(path,LinkOption.NOFOLLOW_LINKS)){mkdir(dest);directory(path,dest,depth+1);}
                else if(Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)){entry(depth+1);try(InputStream in=Files.newInputStream(path)){write(in,dest);}}
            }
        }
    }
    private void directory(ContentResolver resolver,Uri tree,Uri parent,File dest,int depth)throws IOException{
        entry(depth);
        String parentId=DocumentsContract.getDocumentId(parent);
        if(!documents.add(parentId))throw new IOException("La carpeta tiene referencias circulares.");
        Uri children=DocumentsContract.buildChildDocumentsUriUsingTree(tree,parentId);
        String[] columns={Document.COLUMN_DOCUMENT_ID,Document.COLUMN_DISPLAY_NAME,Document.COLUMN_MIME_TYPE};
        try(Cursor rows=resolver.query(children,columns,null,null,null)){
            if(rows==null)throw new IOException("No se pudo listar la carpeta.");
            while(rows.moveToNext()){
                Uri item=DocumentsContract.buildDocumentUriUsingTree(tree,rows.getString(0));
                File file=new File(dest,name(rows.getString(1)));
                if(Document.MIME_TYPE_DIR.equals(rows.getString(2))){mkdir(file);directory(resolver,tree,item,file,depth+1);}
                else{entry(depth+1);try(InputStream in=resolver.openInputStream(item)){
                    if(in==null)throw new IOException("No se pudo leer "+file.getName());write(in,file);
                }}
            }
        }
    }
    private void archive(InputStream source)throws IOException {
        try(ZipInputStream in=new ZipInputStream(new BufferedInputStream(source))){
            for(ZipEntry e;(e=in.getNextEntry())!=null;in.closeEntry()){
                String path=e.getName();
                if(e.isDirectory()&&path.endsWith("/"))path=path.substring(0,path.length()-1);
                String[] parts=path.split("/",-1);entry(parts.length);
                File dest=root;
                for(String part:parts)dest=new File(dest,name(part));
                mkdir(e.isDirectory()?dest:dest.getParentFile());
                if(!e.isDirectory())write(in,dest);
            }
        }
    }
    static void writeAtomic(File target,String text)throws IOException{
        File parent=target.getParentFile();mkdir(parent);
        Path temporary=Files.createTempFile(parent.toPath(),".lista-",".tmp");
        try{
            try(FileOutputStream out=new FileOutputStream(temporary.toFile())){
                out.write(text.getBytes(java.nio.charset.StandardCharsets.UTF_8));out.getFD().sync();
            }
            try{Files.move(temporary,target.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
            catch(AtomicMoveNotSupportedException other){Files.move(temporary,target.toPath(),StandardCopyOption.REPLACE_EXISTING);}
        }finally{Files.deleteIfExists(temporary);}
    }
    static void mkdir(File dir)throws IOException {if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("No se pudo crear "+dir.getName());}
    static File[] children(File dir)throws IOException{
        File[] files=dir.listFiles();if(files==null)throw new IOException("No se pudo leer "+dir.getName());
        Arrays.sort(files,Comparator.comparing(File::getName));return files;
    }
    interface Visitor{void file(File file,String relative)throws IOException;}
    static void visit(File root, File dir, Visitor visitor)throws IOException{
        for(File file:children(dir)){
            if(Files.isSymbolicLink(file.toPath()))throw new IOException("Enlace inesperado.");
            if(file.isDirectory())visit(root,file,visitor);
            else visitor.file(file,root.toPath().relativize(file.toPath()).toString().replace(File.separatorChar,'/'));
        }
    }
    /** Only the private UUID folders and temporary directories created by this importer. */
    static void discard(File root, File dir)throws IOException{
        if(!dir.getCanonicalFile().getParentFile().equals(root.getCanonicalFile())||
            !dir.getName().matches("(tmp-)?[a-f0-9-]{36}"))throw new IOException("Directorio de limpieza inválido.");
        deleteOwned(dir);
    }
    private static void deleteOwned(File file)throws IOException{
        if(!file.exists())return;
        if(!Files.isSymbolicLink(file.toPath())&&file.isDirectory())for(File child:children(file))deleteOwned(child);
        Files.delete(file.toPath());
    }
}
