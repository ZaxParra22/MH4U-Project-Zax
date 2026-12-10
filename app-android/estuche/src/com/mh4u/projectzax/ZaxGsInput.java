// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.function.LongSupplier;

/** Adapter for one local Great Sword controller. The web controller owns its contacts and key levels. */
final class ZaxGsInput {
    interface Motor {
        void snapshot(int buttons, int x, int y, boolean cancelled);
        int target(boolean toggle);
        void later(Runnable callback,long milliseconds);
    }
    static final int A=1, B=2, R=256, X=1024, Y=2048;
    private static final int ALLOWED=A|B|R|X|Y;
    private final Motor motor;
    private boolean enabled;
    private int bits, desired, x, y;
    private final LongSupplier clock;
    private final ArrayDeque<Integer> changes=new ArrayDeque<>();
    private final long[] rose=new long[12], fell=new long[12];
    private long generation;
    private boolean scheduled;
    // The distributed native bridge holds a newly pressed bit for 65 ms so the game can sample it.
    // A subsequent press of the same key must leave a released 30 Hz HID sample between them.
    private static final int MIN_NATIVE_PRESS_MS=65, RELEASE_SAMPLE_MS=35;
    private int contexts;

    ZaxGsInput(Motor motor) { this(motor,()->System.nanoTime()/1_000_000L); }
    ZaxGsInput(Motor motor,LongSupplier clock) {
        this.motor=motor;this.clock=clock;
        Arrays.fill(rose,Long.MIN_VALUE);
    }

    void active(boolean value) {
        if (enabled==value) return;
        if (!value) cancel();
        enabled=value;
    }

    /** The stick is already dead-zoned by the reference controller. Positive Y means forward. */
    void frame(int buttons, int axisX, int axisY) {
        if (!enabled) return;
        int next=buttons & ALLOWED;
        double length=Math.hypot((double)axisX,(double)axisY);
        double scale=length>156 ? 156.0/length : 1.0;
        int dx=(int)Math.round(axisX*scale), dy=(int)Math.round(axisY*scale);
        if (dx*dx+dy*dy>156*156) {
            if (Math.abs(dx)>=Math.abs(dy)) dx-=Integer.signum(dx); else dy-=Integer.signum(dy);
        }
        boolean moved=dx!=x || dy!=y;
        x=dx;y=dy;
        if(next!=desired) {changes.addLast(next);desired=next;}
        if(!drain() && moved) motor.snapshot(bits,x,y,false);
    }

    private boolean drain() {
        boolean sent=false;
        long now=clock.getAsLong();
        while(!changes.isEmpty()) {
            int next=changes.peekFirst(), rise=next&~bits, fall=bits&~next;
            long earliest=now;
            for(int i=0;i<12;i++) if((rise&(1<<i))!=0 && rose[i]!=Long.MIN_VALUE)
                earliest=Math.max(earliest,Math.max(rose[i]+MIN_NATIVE_PRESS_MS,fell[i])+RELEASE_SAMPLE_MS);
            if(earliest>now) {
                if(!scheduled) {
                    scheduled=true;
                    long ticket=generation;
                    motor.later(()->{if(ticket==generation){scheduled=false;drain();}},earliest-now);
                }
                break;
            }
            for(int i=0;i<12;i++) {
                if((rise&(1<<i))!=0) rose[i]=now;
                if((fall&(1<<i))!=0) fell[i]=now;
            }
            bits=changes.removeFirst();
            motor.snapshot(bits,x,y,false);sent=true;
        }
        return sent;
    }

    void resend(){if(enabled)motor.snapshot(bits,x,y,false);}

    int targetState() { return enabled ? motor.target(false) : 0; }

    /** A second report of the same intention must never toggle the camera twice. */
    int target(boolean desired) {
        int current=targetState();
        if (current==0 || (current>=2)==desired) return current;
        return motor.target(true);
    }

    boolean context(String id, boolean down, boolean cancelled) {
        if (!enabled || id==null) return false;
        int channel;
        switch(id) {
            case "impulso": channel=1;break;
            case "evasionSuperior": channel=2;break;
            case "evasionInferior": channel=4;break;
            default:return false;
        }
        if (down && !cancelled) contexts|=channel;
        else contexts&=~channel;
        // These independent channels have no verified MH4U action binding.
        return true;
    }

    int contextLevels() { return contexts; }

    void cancel() {
        ++generation;scheduled=false;changes.clear();
        Arrays.fill(rose,Long.MIN_VALUE);
        bits=desired=x=y=contexts=0;
        if (enabled) motor.snapshot(0,0,0,true);
    }
}
