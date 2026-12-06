package com.mh4u.projectzax;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/** Read-only metadata recognition; does not extract game data or load native libraries.
 * MH4U title IDs and regional update versions follow Project ZAX's game_file.cpp table.
 */
final class CartridgeIdentity {
    interface Source { InputStream open() throws IOException; }
    final String kind, status, message, region, version;
    CartridgeIdentity(String k,String s,String m,String r,String v) {
        kind=k; status=s; message=m; region=r; version=v;
    }
    static CartridgeIdentity unknown(String why) {
        return new CartridgeIdentity("unknown","no_comprobable",why,"","");
    }
    private static int count(InputStream input,byte[] b) throws IOException {
        int n=0;
        while(n<b.length) {
            if(Thread.currentThread().isInterrupted()) throw new IOException();
            int k=input.read(b,n,b.length-n);
            if(k<0) break;
            if(k==0) throw new IOException();
            n+=k;
        }
        return n;
    }
    private static byte[] slice(Source src,long offset,int size) throws IOException {
        return boundedSlice(src,offset,size,16L*1024*1024,1024*1024);
    }
    private static byte[] boundedSlice(Source src,long offset,int size,long maxOffset,int maxSize) throws IOException {
        // Providers may implement a pipe. Bound sequential skipping even when sizes are unavailable.
        if(offset<0 || offset>maxOffset || size<0 || size>maxSize) throw new IOException();
        try(InputStream input=src.open()) {
            if(input==null) throw new IOException();
            while(offset>0) {
                if(Thread.currentThread().isInterrupted()) throw new IOException();
                long n=input.skip(offset);
                if(n>0) offset-=n;
                else if(input.read()<0) throw new EOFException();
                else offset--;
            }
            byte[] b=new byte[size];
            if(count(input,b)!=size) throw new EOFException();
            return b;
        }
    }
    static CartridgeIdentity inspect(String name,Source source) {
        byte[] head=new byte[512];
        try {
            int n;
            try(InputStream input=source.open()) {
                if(input==null) throw new IOException();
                n=count(input,head);
            }
            if(n>0 && n<=80) {
                String id=new String(head,0,n,StandardCharsets.US_ASCII).trim();
                // (0.2.0-beta 135, Zax: «solo acepte el nuevo .so y el .id») the .id by its name of now, or refused
                boolean hexadecimal=id.matches("[a-fA-F0-9]{16}"), herramientas=id.matches("mh4dc-[a-f0-9]{6,40}-android[0-9]{2}-o[0-3sz]");
                if((hexadecimal||herramientas) && !ValHabarRuntime.ID.equalsIgnoreCase(name))
                    return new CartridgeIdentity("identity","incompatible",ValHabarRuntime.RECHAZADO,"","");
                if(hexadecimal) return new CartridgeIdentity("identity","reconocido",
                        "Identificador de compilación "+id+". Falta cotejarlo con la biblioteca.","",id);
                // (beta 0.1.0) the .id of MH4UltimateDC's tools (prepared on the PC): «mh4dc-<commit>-android<API>-o<opt>»
                if(id.matches("mh4dc-[a-f0-9]{6,40}-android[0-9]{2}-o[0-3sz]")) return new CartridgeIdentity("identity","reconocido",
                        "Identificador de las herramientas de MH4UltimateDC: "+id+".","",id);
                if(name.toLowerCase(Locale.ROOT).endsWith(".id")) return unknown("El identificador no tiene el formato hexadecimal esperado.");
            }
            if(n>=4 && head[0]==0x7f && head[1]=='E' && head[2]=='L' && head[3]=='F') {
                if(n<64) return unknown("Cabecera ELF incompleta.");
                ByteBuffer elf=ByteBuffer.wrap(head).order(ByteOrder.LITTLE_ENDIAN);
                if(head[4]!=2 || head[5]!=1 || head[6]!=1 || elf.getShort(16)!=3 || elf.getShort(18)!=183
                        || elf.getInt(20)!=1 || elf.getShort(52)!=64)
                    return new CartridgeIdentity("library","incompatible","No es una biblioteca compartida ELF64 para ARM64 de Android.","","");
                // (0.2.0-beta 135) the library by its name of now, or refused
                if(!ValHabarRuntime.SO.equalsIgnoreCase(name))
                    return new CartridgeIdentity("library","incompatible",ValHabarRuntime.RECHAZADO,"","");
                return new CartridgeIdentity("library","no_comprobable","Biblioteca ELF64 ARM64. La cabecera no acredita que sea de MH4U ni que corresponda a esta compilación.","","");
            }
            if(n>=4 && head[0]=='P' && head[1]=='K' && head[2]==3 && head[3]==4) {
                // A ZIP: a code mod as the emulators lay it out (CodeModZip). Only its names are read here.
                String root=CodeModZip.find(source::open);
                if(root==null) return unknown("El ZIP no contiene un mod de código (una carpeta con exefs/code.bin).");
                String mod=CodeModZip.folderName(root,name);
                return new CartridgeIdentity("mod","reconocido","Mod de código «"+mod+"». Solo funciona con una biblioteca hecha con él.","",mod);
            }
            if(n<512) return unknown("Archivo demasiado corto para identificar una copia de MH4U.");
            ByteBuffer h=ByteBuffer.wrap(head).order(ByteOrder.LITTLE_ENDIAN);
            if(magic(head,"NCCH")) return ncch(head,0,-1);
            if(magic(head,"NCSD")) {
                long partition=Integer.toUnsignedLong(h.getInt(0x120))*512;
                if(partition<512 || h.getInt(0x124)==0) return unknown("La tabla de particiones está incompleta.");
                return ncch(slice(source,partition,512),0,-1);
            }
            if(h.getInt(0)==0x2020) return cia(source,h);
            return unknown("Ninguna cabecera reconocida.");
        } catch(IOException | RuntimeException ex) {
            return unknown("No se pudo comprobar la cabecera completa con este documento.");
        }
    }
    private static boolean magic(byte[] h,String expected) {
        return new String(h,0x100,4,StandardCharsets.US_ASCII).equals(expected);
    }
    private static long aligned(long size) {return (size+63)&~63L;}
    private static CartridgeIdentity cia(Source source,ByteBuffer header) throws IOException {
        long cert=Integer.toUnsignedLong(header.getInt(8)),ticket=Integer.toUnsignedLong(header.getInt(12));
        long tmdSize=Integer.toUnsignedLong(header.getInt(16));
        if(cert>1048576 || ticket>1048576 || tmdSize<0x100 || tmdSize>1048576) throw new IOException();
        long offset=aligned(0x2020)+aligned(cert)+aligned(ticket);
        ByteBuffer t=ByteBuffer.wrap(slice(source,offset,(int)tmdSize)).order(ByteOrder.BIG_ENDIAN);
        int sig=t.getInt(0), body;
        switch(sig) {
            case 0x10000: case 0x10003: body=0x240; break;
            case 0x10001: case 0x10004: body=0x140; break;
            case 0x10002: case 0x10005: body=0x80; break;
            default: return unknown("Tipo de firma TMD desconocido.");
        }
        long id=t.getLong(body+0x4c);
        int ver=Short.toUnsignedInt(t.getShort(body+0x9c));
        int items=Short.toUnsignedInt(t.getShort(body+0x9e));
        long pos=offset+aligned(tmdSize);
        long contentBytes=header.getLong(0x18);
        byte[] present=slice(source,0x20,0x2000);
        int record=body+0xc4+64*0x24;
        if(items==0 || record+items*0x30L>t.limit() || contentBytes<512) return unknown("Tabla de contenidos CIA incompleta.");
        for(int i=0;i<items;i++,record+=0x30) {
            int index=Short.toUnsignedInt(t.getShort(record+4));
            if((present[index/8] & (0x80 >>> (index%8)))==0) continue;
            long size=t.getLong(record+8);
            if(size<0 || size>contentBytes) return unknown("Tamaño de contenido CIA incoherente.");
            if(index==0) {
                if((t.getShort(record+6)&1)!=0) return classify(id,ver,true);
                if(size<512) return unknown("Contenido principal demasiado corto.");
                byte[] block=slice(source,pos,512);
                CartridgeIdentity meta=ncch(block,id,ver);
                if ("update".equals(meta.kind) && (block[0x18f]&4)!=0)
                    return verifyCode(source,pos,size,block,meta,ver);
                return meta;
            }
            contentBytes-=size;
            pos+=size;
        }
        return unknown("No se encontró el contenido principal de la CIA.");
    }
    private static final int CODE_SIZE = 0xF82000;
    private static final long UPDATE_LIMIT = 128L*1024*1024;
    private static byte[] updateRead(Source src,long base,long length,long relative,int bytes) throws IOException {
        if (base<0 || length<=0 || length>UPDATE_LIMIT || relative<0 || relative>length-bytes)
            throw new IOException("Rango fuera del contenido principal");
        return boundedSlice(src,base+relative,bytes,UPDATE_LIMIT+16L*1024*1024,CODE_SIZE);
    }
    private static long u32(byte[] b,int off) {
        return Integer.toUnsignedLong(ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).getInt(off));
    }
    // ExeFS backwards LZ, decoded only when the declared output has the known MH4U code size.
    static byte[] unpack(byte[] data) throws IOException {
        int size=data.length;
        if(size<8 || size>CODE_SIZE || size+u32(data,size-4)!=CODE_SIZE) throw new IOException("Tamaño BLZ");
        long footer=u32(data,size-8);
        int skip=(int)(footer>>>24), encoded=(int)(footer&0xffffff);
        if(skip<8 || skip>11 || encoded<skip || encoded>size)throw new IOException("Cabecera BLZ");
        byte[] out=new byte[CODE_SIZE];
        int src=size-skip, dst=out.length, end=size-encoded;
        System.arraycopy(data,0,out,0,end);
        while(src>end) {
            if(Thread.currentThread().isInterrupted())throw new IOException("Interrumpido");
            int flags=data[--src]&255;
            for(int bit=128;bit!=0 && src>end;bit>>=1){
                if((flags&bit)==0) {
                    if(dst<=end)throw new IOException("Literal BLZ");
                    out[--dst]=data[--src];
                }else{
                    if(src-end<2)throw new IOException("Referencia BLZ");
                    int hi=data[--src]&255, lo=data[--src]&255;
                    int count=(hi>>>4)+3, distance=((hi&15)<<8)+lo+3;
                    if(count>dst-end || distance>out.length-dst)throw new IOException("Distancia BLZ");
                    for(int k=0;k<count;k++){--dst;out[dst]=out[dst+distance];}
                }
            }
        }
        if(dst!=end)throw new IOException("Salida BLZ incompleta");
        return out;
    }
    private static CartridgeIdentity verifyCode(Source src,long base,long size,byte[] header,CartridgeIdentity meta,int tmd){
        try {
            int exponent=header[0x18e]&255;
            if(exponent>8 || u32(header,0x180)<0x400)throw new IOException("Exheader no válido");
            long unit=512L<<exponent;
            long area=u32(header,0x1a0)*unit, length=u32(header,0x1a4)*unit;
            if(area<0xa00 || length<512 || area>size-length)throw new IOException("Límites ExeFS");
            byte[] flags=updateRead(src,base,size,512+13,1);
            byte[] index=updateRead(src,base,size,area,512);
            for(int slot=0;slot<10;slot++){
                int entry=slot*16;
                if(!new String(index,entry,8,StandardCharsets.US_ASCII).equals(".code\0\0\0"))continue;
                long off=512+u32(index,entry+8),len=u32(index,entry+12);
                if(len<1 || len>CODE_SIZE || off>length-len)throw new IOException("Límites de .code");
                byte[] code=updateRead(src,base,size,area+off,(int)len);
                if((flags[0]&1)!=0)code=unpack(code);
                boolean usa="USA".equals(meta.region);
                String expected=usa?"c9225f87ca3f65e8537484d029b08b8b04c3717d":"0a927cb1a59d90c8c806fed091b3755cd518b3f8";
                StringBuilder hash=new StringBuilder(40);
                for(byte b:MessageDigest.getInstance("SHA-1").digest(code))hash.append(String.format(Locale.ROOT,"%02x",b&255));
                if(code.length!=CODE_SIZE || !expected.contentEquals(hash))
                    return new CartridgeIdentity("update","incompatible","El código de la actualización no coincide con el admitido para "+meta.region+" (TMD "+tmd+").",meta.region,meta.version);
                updateRead(src,base,size,size-1,1); // Reject a truncated content even if its .code was complete.
                String v=usa?"1.3.0":"1.1.0";
                return new CartridgeIdentity("update","reconocido","Código de "+meta.region+" v"+v+" verificado. Metadatos del contenedor: TMD "+tmd+".",meta.region,v);
            }
        } catch(IOException | NoSuchAlgorithmException ex) { /* report unverified, never accept the TMD alone */ }
        return new CartridgeIdentity("update","no_comprobable","No se pudo verificar el código de la actualización (TMD "+tmd+"). Revisa que la copia esté completa.",meta.region,meta.version);
    }
    private static CartridgeIdentity ncch(byte[] data,long tmdId,int ver) {
        if(!magic(data,"NCCH")) return unknown("No hay un contenido NCCH en la posición declarada.");
        long program=ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN).getLong(0x118);
        if(tmdId!=0 && tmdId!=program && !((tmdId>>>32)==0x0004000eL && (program>>>32)==0x00040000L
                && (int)tmdId==(int)program)) return unknown("Los títulos del contenido y del manifiesto CIA son distintos.");
        return classify(tmdId!=0?tmdId:program,ver,(data[0x18f]&4)==0);
    }
    private static CartridgeIdentity classify(long id,int ver,boolean encrypted) {
        long family=id>>>32;
        int unique=(int)id;
        if((family!=0x00040000L && family!=0x0004000eL) || (unique!=0x126300 && unique!=0x126100))
            return new CartridgeIdentity("unknown","incompatible","El ID de título no corresponde a MH4U USA o EUR.","","");
        String region=unique==0x126300?"USA":"EUR";
        boolean update=family==0x0004000eL;
        String kind=update?"update":"base";
        String version=ver<0?"":(ver>>>10)+"."+((ver>>>4)&63)+"."+(ver&15);
        if(encrypted) return new CartridgeIdentity(kind,"incompatible","La cabecera indica que la copia está cifrada.",region,version);
        if(update && ver<0) return new CartridgeIdentity(kind,"no_comprobable","La actualización carece de una versión TMD comprobable.",region,"");
        if(update && ver!=(unique==0x126300?1072:1040)) return new CartridgeIdentity(kind,"incompatible","Se leyó " + version + " (TMD " + ver + "). Elige la actualización " + (unique == 0x126300 ? "USA 1.3.0 (TMD 1072)." : "EUR 1.1.0 (TMD 1040)."),region,version);
        return new CartridgeIdentity(kind,"reconocido",update?"Cabecera de actualización MH4U reconocida.":"Cabecera del juego base MH4U reconocida.",region,version);
    }
}
