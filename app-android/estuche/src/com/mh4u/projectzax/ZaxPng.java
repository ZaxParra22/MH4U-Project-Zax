// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.zip.*;

/** Re-deflates PNG scanlines without decoding, changing a pixel or discarding colour/alpha metadata. */
final class ZaxPng {
    private static final byte[] MAGIC={(byte)137,80,78,71,13,10,26,10};
    private static final int IDAT=0x49444154,IEND=0x49454e44;
    private interface Chunks {void data(int type,byte[] data,int n)throws IOException;}
    private static void parse(File file,Chunks visitor)throws IOException {
        try(DataInputStream in=new DataInputStream(new BufferedInputStream(new FileInputStream(file)))){
            byte[] magic=new byte[8];in.readFully(magic);
            if(!Arrays.equals(magic,MAGIC))throw new IOException("Cabecera PNG inválida: "+file.getName());
            long bytes=8;
            while(true){
                int length=in.readInt(),tag=in.readInt();
                if(length<0||length>(128<<20)||bytes+12L+length>file.length())throw new IOException("Longitud PNG inválida.");
                CRC32 crc=new CRC32();type(crc,tag);
                visitor.data(tag,null,length);
                byte[] buffer=new byte[Math.min(65536,length)];
                for(int left=length;left>0;){
                    int n=Math.min(buffer.length,left);in.readFully(buffer,0,n);crc.update(buffer,0,n);
                    visitor.data(tag,buffer,n);left-=n;
                }
                if((int)crc.getValue()!=in.readInt())throw new IOException("CRC incorrecto en "+file.getName());
                visitor.data(tag,null,-1);
                bytes+=length+12L;
                if(tag==IEND){if(length!=0||in.read()!=-1)throw new IOException("Final PNG inválido.");return;}
            }
        }
    }
    private static void type(CRC32 crc,int tag){
        crc.update(tag>>>24);crc.update(tag>>>16);crc.update(tag>>>8);crc.update(tag);
    }
    private static void compressedChunks(DataOutputStream out,File file)throws IOException{
        byte[] data=new byte[65536];
        try(InputStream in=new BufferedInputStream(new FileInputStream(file))){
            for(int n;(n=in.read(data))!=-1;){
                CRC32 crc=new CRC32();type(crc,IDAT);crc.update(data,0,n);
                out.writeInt(n);out.writeInt(IDAT);out.write(data,0,n);out.writeInt((int)crc.getValue());
            }
        }
    }
    static void optimize(File source,File target,boolean maximum)throws IOException {
        File idat=File.createTempFile("pixeles-",".tmp",target.getParentFile());
        Deflater deflater=new Deflater(maximum ? Deflater.BEST_COMPRESSION : Deflater.DEFAULT_COMPRESSION);
        Inflater inflater=new Inflater();
        try{
            try(OutputStream stream=new DeflaterOutputStream(new BufferedOutputStream(new FileOutputStream(idat)),deflater,65536)){
                byte[] raw=new byte[65536];long[] total={0};
                parse(source,(tag,bytes,n)->{
                    if(tag!=IDAT||bytes==null)return;
                    if(inflater.finished())throw new IOException("Datos sobrantes en PNG.");
                    inflater.setInput(bytes,0,n);
                    try{
                        while(!inflater.needsInput()&&!inflater.finished()){
                            int size=inflater.inflate(raw);
                            if(size==0){
                                if(inflater.needsDictionary()||(!inflater.needsInput()&&!inflater.finished()))throw new IOException("Stream PNG inválido.");
                                break;
                            }
                            total[0]+=size;
                            if(total[0]>(512L<<20))throw new IOException("Textura demasiado grande.");
                            stream.write(raw,0,size);
                        }
                        if(inflater.finished()&&inflater.getRemaining()!=0)throw new IOException("Datos PNG sobrantes.");
                    }catch(DataFormatException e){throw new IOException("Textura dañada.",e);}
                });
                if(!inflater.finished())throw new IOException("Textura PNG truncada.");
            }
            try(DataOutputStream out=new DataOutputStream(new BufferedOutputStream(new FileOutputStream(target)))){
                out.write(MAGIC);
                boolean[] wrote={false};
                CRC32 crc=new CRC32();
                parse(source,(tag,bytes,n)->{
                    if(tag==IDAT){
                        if(!wrote[0]){compressedChunks(out,idat);wrote[0]=true;}
                    }else if(bytes!=null){out.write(bytes,0,n);crc.update(bytes,0,n);}
                    else if(n>=0){out.writeInt(n);out.writeInt(tag);crc.reset();type(crc,tag);}
                    else out.writeInt((int)crc.getValue());
                });
            }
            if(target.length()>=source.length())Files.copy(source.toPath(),target.toPath(),StandardCopyOption.REPLACE_EXISTING);
        }finally{inflater.end();deflater.end();Files.deleteIfExists(idat.toPath());}
    }
    private ZaxPng(){}
}
