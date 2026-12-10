// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.view.Display;
import android.view.Surface;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/**
 * Where the eyes are against the screen, from the phone's own motion sensor, for the 3D relief: what the console's 3D
 * does, without its screen or its infrared camera. Turning the phone moves the planes as a window would; the way the
 * phone is held is always the middle, since a held angle drifts back to it in a few seconds. The sensor only runs
 * while the relief is on and the game is on screen.
 *
 * A phone with a gyroscope takes its rotation (unchanged since 0.4.26). One without (0.4.32) takes gravity from its
 * accelerometer: tipping the top edge away moves the eyes down, as with the gyroscope, and tilting the phone like a
 * steering wheel moves them sideways (turning about the vertical, which the gyroscope sees, cannot be told from gravity).
 * A sensor the phone offers but that sends nothing is given up for the next one.
 */
final class ZaxTilt implements SensorEventListener {
    private static final float FULL=(float)(1.0/Math.sin(Math.toRadians(8)));   // eight degrees give the full shift
    private static final float SETTLE=5f;     // seconds for a held angle to become the middle
    // The one-euro filter (Casiez, Roussel and Vogel): smooths hard while the hand is still, so its tremor cannot make
    // the planes shimmer, and hardly at all while the phone turns, so the picture follows without lag.
    private static final float CALM_HZ=1.0f, SPEED=1.5f, SPEED_HZ=1.0f;
    // Gravity from an accelerometer: a tap on the screen pushes the phone for one or two readings (at the game rate,
    // fifty a second), which the middle of the last five leaves out; what changes faster than GRAVITY_HZ is the sensor's
    // noise; and a reading whose size is this far from the usual one is a jolt (a step, a bump), not gravity.
    private static final float GRAVITY_HZ=5f, JOLT=0.2f;
    private static final int MEDIAN=5;
    private static final int SILENT_CHECKS=3;   // (half a second each: a sensor quiet this long after it was turned on is dead)
    private final SensorManager sensors;
    private final List<Sensor> choices=new ArrayList<>();   // in the order they are tried
    private int choice;
    private Sensor sensor;
    private boolean full;   // a rotation sensor; otherwise gravity alone (phones without a gyroscope)
    private final float[] values=new float[4], r=new float[9], rest=new float[3], low=new float[3];
    private final float[][] recent=new float[3][MEDIAN];
    private final float[] sorted=new float[MEDIAN];
    private int recentCount, recentAt;
    private boolean listening, started, broken, heard;
    private long last;
    private float x, y, vx, vy, size;
    private int display=Surface.ROTATION_0, countdown, silent;

    ZaxTilt(Context context){
        sensors=(SensorManager)context.getSystemService(Context.SENSOR_SERVICE);
        if(sensors!=null){
            // A rotation vector without a gyroscope is the accelerometer and the compass together: slow, and jumpy near
            // metal. Without a gyroscope gravity is taken as it is, from the accelerometer first (a gravity sensor
            // there is the accelerometer smoothed by the phone, later than this smoothing).
            boolean gyroscope=sensors.getDefaultSensor(Sensor.TYPE_GYROSCOPE)!=null;
            int[] order=gyroscope
                ? new int[]{Sensor.TYPE_GAME_ROTATION_VECTOR,Sensor.TYPE_ROTATION_VECTOR,Sensor.TYPE_GRAVITY,Sensor.TYPE_ACCELEROMETER}
                : new int[]{Sensor.TYPE_ACCELEROMETER,Sensor.TYPE_GRAVITY};
            for(int type:order){Sensor s=sensors.getDefaultSensor(type); if(s!=null)choices.add(s);}
        }
        choose(0);
    }

    private void choose(int index){
        choice=index;
        sensor=index<choices.size()?choices.get(index):null;
        full=sensor!=null && (sensor.getType()==Sensor.TYPE_GAME_ROTATION_VECTOR || sensor.getType()==Sensor.TYPE_ROTATION_VECTOR);
    }

    /** From the overlay's loop: follows the relief's switch, the screen's turn and whether the game is visible. */
    void follow(View host){
        if(--countdown>0)return;
        countdown=10;   // (every half second)
        Display d=host.getDisplay();
        display=d!=null?d.getRotation():Surface.ROTATION_0;
        int relief;
        try{relief=ZaxRender.read("depth_focus");}catch(Throwable t){relief=0;}
        if(listening){
            // A sensor the phone lists but that sends nothing (some phones list one they do not have): the next one.
            silent=heard?0:silent+1;
            heard=false;
            if(silent>=SILENT_CHECKS){
                Sensor quiet=sensor;
                listen(false);
                choose(choice+1);
                silent=0;
                note(sensor!=null?sensor.getType():0,quiet.getType());
            }
        }
        listen(relief>0 && host.getWindowVisibility()==View.VISIBLE);
    }

    void listen(boolean on){
        on&=!broken && sensor!=null;
        if(on==listening)return;
        if(on){
            started=false;
            heard=false;
            silent=0;
            listening=sensors.registerListener(this,sensor,SensorManager.SENSOR_DELAY_GAME);
            if(listening && choice==0 && !said){said=true;note(sensor.getType(),0);}
        }else{
            sensors.unregisterListener(this);
            listening=false;
            x=y=0f;
            send(0f,0f);
        }
    }
    private boolean said;

    /** Into log.txt (the engine writes the line): the sensor used, and the one given up for it (0: none). */
    private static void note(int type,int quiet){
        try{ZaxRender.write("tilt_sensor",type+100*quiet);}catch(Throwable ignored){}   // (an engine from before 0.4.32: nothing)
    }

    @Override public void onSensorChanged(SensorEvent event){
        heard=true;
        float dt=started?Math.min((event.timestamp-last)*1e-9f,0.2f):0f;
        float ex, ey;   // the eyes in the phone's own axes: x right and y up in its natural orientation
        if(full){
            last=event.timestamp;
            // (only four values: some phones send more and the conversion rejects them)
            System.arraycopy(event.values,0,values,0,Math.min(4,event.values.length));
            SensorManager.getRotationMatrixFromVector(r,values);
            // The eyes stay where the screen pointed and follow slowly where it points now.
            settle(r[2],r[5],r[8],dt);
            ex=r[0]*rest[0]+r[3]*rest[1]+r[6]*rest[2];
            ey=r[1]*rest[0]+r[4]*rest[1]+r[7]*rest[2];
        }else{
            if(event.values.length<3)return;
            float rx=event.values[0], ry=event.values[1], rz=event.values[2];
            if(!Float.isFinite(rx) || !Float.isFinite(ry) || !Float.isFinite(rz))return;
            if(!started)recentCount=0;
            recent[0][recentAt]=rx; recent[1][recentAt]=ry; recent[2][recentAt]=rz;
            recentAt=(recentAt+1)%MEDIAN;
            recentCount=Math.min(recentCount+1,MEDIAN);
            float ax=middle(recent[0]), ay=middle(recent[1]), az=middle(recent[2]);
            float n=(float)Math.sqrt(ax*ax+ay*ay+az*az);
            if(n<1e-3f)return;
            if(!started){size=n; low[0]=ax; low[1]=ay; low[2]=az;}
            else{
                // A jolt says nothing about the angle: left out (the usual size follows a sensor that reads high or
                // low all the time, so one never stays left out).
                size+=(n-size)*alpha(dt,0.2f);
                if(Math.abs(n-size)>JOLT*size)return;
                float k=alpha(dt,GRAVITY_HZ);
                low[0]+=(ax-low[0])*k; low[1]+=(ay-low[1])*k; low[2]+=(az-low[2])*k;
            }
            last=event.timestamp;
            float m=(float)Math.sqrt(low[0]*low[0]+low[1]*low[1]+low[2]*low[2]);
            if(m<1e-3f)return;
            float gx=low[0]/m, gy=low[1]/m, gz=low[2]/m;   // up, in the phone's axes
            settle(gx,gy,gz,dt);
            // Held up (the usual way): up falls on the screen, and its direction there at rest is the screen's up.
            // Tipping the top edge away raises the screen's face; tilting the phone like a steering wheel turns up within
            // the screen's plane. Each by its own angle, so the phone held at any slope moves the planes alike.
            float c=(float)Math.hypot(gx,gy), cr=(float)Math.hypot(rest[0],rest[1]);
            float hx=0f, hy=0f;
            float w=smooth(0.20f,0.45f,Math.min(c,cr));
            if(w>0f){
                float ux=rest[0]/cr, uy=rest[1]/cr;
                float tip=(float)(Math.atan2(gz,c)-Math.atan2(rest[2],cr));
                float roll=(float)Math.atan2(rest[0]*gy-rest[1]*gx,rest[0]*gx+rest[1]*gy);
                float v=-(float)Math.sin(tip), h=-(float)Math.sin(roll);   // (the eyes down, and to the left)
                hx=v*ux+h*uy; hy=v*uy-h*ux;
            }
            // Lying nearly flat, up hardly falls on the screen: the turn that brought it from where it rested to where
            // it is now moves the eyes the same way, whichever edge rose.
            float fx=rest[2]*gx-rest[0]*gz, fy=-(rest[1]*gz-rest[2]*gy);
            ex=w*hx+(1f-w)*fx;
            ey=w*hy+(1f-w)*fy;
        }
        float sx, sy;   // on the screen as it is turned: right and down
        switch(display){
            case Surface.ROTATION_90: sx=-ey; sy=-ex; break;
            case Surface.ROTATION_180: sx=-ex; sy=ey; break;
            case Surface.ROTATION_270: sx=ey; sy=ex; break;
            default: sx=ex; sy=-ey;
        }
        sx=Math.max(-1f,Math.min(1f,sx*FULL));
        sy=Math.max(-1f,Math.min(1f,sy*FULL));
        if(dt>0f){
            float d=alpha(dt,SPEED_HZ);
            vx+=((sx-x)/dt-vx)*d; vy+=((sy-y)/dt-vy)*d;
            x+=(sx-x)*alpha(dt,CALM_HZ+SPEED*Math.abs(vx));
            y+=(sy-y)*alpha(dt,CALM_HZ+SPEED*Math.abs(vy));
        }else{x=sx; y=sy; vx=vy=0f;}
        send(x,y);   // (log.txt shows what the engine received: FocusReport's lines)
    }

    private static float alpha(float dt,float hz){return dt/(dt+1f/(2f*(float)Math.PI*hz));}

    /** The middle of the last readings of one axis (all of them until there are five). */
    private float middle(float[] axis){
        int n=recentCount;
        for(int i=0;i<n;i++){
            float v=axis[(recentAt-n+i+MEDIAN)%MEDIAN];
            int j=i;
            while(j>0 && sorted[j-1]>v){sorted[j]=sorted[j-1];j--;}
            sorted[j]=v;
        }
        return n%2==1?sorted[n/2]:(sorted[n/2-1]+sorted[n/2])*0.5f;
    }
    private static float smooth(float a,float b,float v){float t=Math.max(0f,Math.min(1f,(v-a)/(b-a)));return t*t*(3f-2f*t);}

    private void settle(float ax,float ay,float az,float dt){
        if(!started){rest[0]=ax; rest[1]=ay; rest[2]=az; started=true; return;}
        float k=dt/(SETTLE+dt);
        rest[0]+=(ax-rest[0])*k; rest[1]+=(ay-rest[1])*k; rest[2]+=(az-rest[2])*k;
        float n=(float)Math.sqrt(rest[0]*rest[0]+rest[1]*rest[1]+rest[2]*rest[2]);
        if(n>1e-6f){rest[0]/=n; rest[1]/=n; rest[2]/=n;}
    }

    private void send(float sx,float sy){
        try{ZaxRender.tilt(sx,sy);}
        catch(UnsatisfiedLinkError e){
            // An engine from before 0.4.26: the relief works, only still.
            broken=true;
            if(listening){sensors.unregisterListener(this); listening=false;}
        }
    }

    @Override public void onAccuracyChanged(Sensor sensor,int accuracy){}
}
