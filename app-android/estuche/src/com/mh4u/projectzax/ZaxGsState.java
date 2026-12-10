// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.system.ErrnoException;
import android.system.Os;
import android.system.StructStat;
import org.libsdl.app.SDLActivity;
import java.io.File;
import java.io.FileDescriptor;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

final class ZaxGsState {
    private final File ownLog;
    private volatile ZaxGsTrace.State current=ZaxGsTrace.UNKNOWN;
    private ScheduledExecutorService worker;
    private long generation;
    private static native long nativeState();
    // (0.2.0-beta) the weapon's state as the game itself keeps it, for «Botones vivos» (ZaxArma); an engine from
    // before it has no such read: asked once, never again
    private static native int nativeWeapon(int[] out);
    private static volatile boolean sinArma;
    /** The hunter's weapon as the game keeps it this frame, into `estado` (`numeros`: ZaxArma.CAMPOS long, the
     *  caller's own). False, and nothing known in `estado`: no hunt, an engine without the read, or a reading the game
     *  could not hold. */
    static boolean arma(ZaxArma estado,int[] numeros){
        if(!sinArma){
            try{return estado.leer(numeros,nativeWeapon(numeros));}
            catch(UnsatisfiedLinkError older){sinArma=true;}
        }
        estado.olvidar();
        return false;
    }

    ZaxGsState(ZaxJuego game){ownLog=new File(ZaxCarpetas.motor(game),"log.txt");}

    /** ZaxJuego.getArguments runs after loading libmain but before its native main reads the options. */
    static void beforeGame() {
        try {nativeState();}
        catch(UnsatisfiedLinkError older) {SDLActivity.nativeSetenv("MH4U_TRACE_STATE","actions");}
    }

    int weapon(){return current.weapon;}
    int drawn(){return current.drawn;}
    int action(){return current.action;}
    int targetAvailable(){return current.candidate;}
    // LocalHunter reports uWeaponNN, not equipment/save IDs. wp00 uses the first two-handed sword layout.
    boolean greatSword(){return current.weapon==0;}

    synchronized void start(){
        if(worker!=null)return;
        final long token=++generation;
        final ZaxGsTrace trace=new ZaxGsTrace();
        worker=Executors.newSingleThreadScheduledExecutor(r->{
            Thread t=new Thread(r,"ZaxGreatSword");t.setDaemon(true);return t;
        });
        worker.scheduleWithFixedDelay(new Runnable(){
            boolean direct=true;
            public void run() {
                ZaxGsTrace.State state;
                if(direct) {
                    try {publish(token,decode(nativeState()));return;}
                    catch(UnsatisfiedLinkError older){direct=false;}
                }
                try {
                    StructStat stderr=Os.fstat(FileDescriptor.err), path=Os.stat(ownLog.getPath());
                    state=ZaxGsTrace.UNKNOWN;
                    if(path.st_dev==stderr.st_dev && path.st_ino==stderr.st_ino) {
                        try(RandomAccessFile in=new RandomAccessFile(ownLog,"r")){
                            StructStat opened=Os.fstat(in.getFD());
                            if(opened.st_dev==stderr.st_dev && opened.st_ino==stderr.st_ino)
                                state=trace.read(in,opened.st_dev,opened.st_ino);
                        }
                    }
                }catch(IOException | ErrnoException e){state=ZaxGsTrace.UNKNOWN;}
                publish(token,state);
            }
        },0,100,TimeUnit.MILLISECONDS);
    }

    // (0.2.0-beta 130) the same reading as last time: the same object (no new one ten times a second for the collector)
    private static long lastPacket=Long.MIN_VALUE;
    private static ZaxGsTrace.State lastState=ZaxGsTrace.UNKNOWN;
    private static ZaxGsTrace.State decode(long packet){
        if(packet<0)return ZaxGsTrace.UNKNOWN;
        if(packet==lastPacket)return lastState;
        ZaxGsTrace.State s=new ZaxGsTrace.State((int)(packet&31)-1,(int)((packet>>>5)&3)-1,
                (int)((packet>>>7)&0x1ffff)-1,(int)((packet>>>24)&3)-1);
        lastPacket=packet;lastState=s;
        return s;
    }
    private synchronized void publish(long token,ZaxGsTrace.State state){
        if(generation==token)current=state;
    }
    synchronized void stop(){
        ++generation;
        if(worker!=null){worker.shutdownNow();worker=null;}
        current=ZaxGsTrace.UNKNOWN;
    }
}
