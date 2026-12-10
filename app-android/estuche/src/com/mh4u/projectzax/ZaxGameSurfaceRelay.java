// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.content.Context;
import android.graphics.Matrix;
import android.view.MotionEvent;
import android.view.View;

/** Routes free fingers to the panorama camera or SDL's stylus. Button and joystick
 * regions are direct siblings, so Android splits their pointers before this step. */
final class ZaxGameSurfaceRelay extends View {
    interface Surface { View get(); }
    interface Camera {boolean owns(float x,float y);float slop();void drag(float dx,float dy);}
    private final Surface surface;
    private final Camera camera;
    private final Matrix sourceToRoot=new Matrix(), targetToRoot=new Matrix(), sourceToTarget=new Matrix();
    private final MotionEvent.PointerProperties[] props={new MotionEvent.PointerProperties()};
    private final MotionEvent.PointerCoords[] coords={new MotionEvent.PointerCoords()};
    private MotionEvent last;
    private View target;
    private int cameraId=-1;
    private float lastX,lastY;
    private boolean moving;

    ZaxGameSurfaceRelay(Context c,Surface surface,Camera camera){
        super(c);this.surface=surface;this.camera=camera;
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }
    // Both views belong to the SDL window. Include ancestor scrolling, pivots and scale
    // so a tap follows the displayed content during viewport animations and resizing.
    static void toRoot(View view, Matrix matrix) {
        if (!(view.getParent() instanceof View)) return;
        View parent=(View)view.getParent();
        toRoot(parent,matrix);
        matrix.preTranslate(view.getLeft()-parent.getScrollX(),view.getTop()-parent.getScrollY());
        matrix.preConcat(view.getMatrix());
    }
    @Override public boolean onTouchEvent(MotionEvent event){
        int action=event.getActionMasked(),index=event.getActionIndex(),id=event.getPointerId(index);
        if(action==MotionEvent.ACTION_DOWN)cancel();
        if(action==MotionEvent.ACTION_CANCEL){cancel();return true;}
        if(action==MotionEvent.ACTION_DOWN || action==MotionEvent.ACTION_POINTER_DOWN){
            if(cameraId<0 && camera!=null && camera.owns(event.getX(index),event.getY(index))){
                cameraId=id;lastX=event.getX(index);lastY=event.getY(index);moving=false;return true;
            }
        }else if(action==MotionEvent.ACTION_MOVE && cameraId>=0){
            int at=event.findPointerIndex(cameraId);
            if(at>=0){
                float x=event.getX(at),y=event.getY(at),dx=x-lastX,dy=y-lastY;
                if(moving || Math.hypot(dx,dy)>=camera.slop()){
                    moving=true;lastX=x;lastY=y;camera.drag(dx,dy);
                }
            }
        }else if((action==MotionEvent.ACTION_UP || action==MotionEvent.ACTION_POINTER_UP) && id==cameraId){
            cameraId=-1;moving=false;return true;
        }
        int cameraIndex=cameraId<0?-1:event.findPointerIndex(cameraId);
        int count=event.getPointerCount()-(cameraIndex>=0?1:0);
        if(count==0)return true;
        if(target==null){
            if(action!=MotionEvent.ACTION_DOWN && action!=MotionEvent.ACTION_POINTER_DOWN)return true;
            target=surface.get();
            if(target==null || !target.isShown()){target=null;return false;}
        }
        // SDL's unchanged motion handler sees the original finger IDs. Its stylus hit test
        // accepts just the lower LCD or an explicitly mapped unified-screen region.
        MotionEvent.PointerProperties[] ps=count==1?props:new MotionEvent.PointerProperties[count];
        MotionEvent.PointerCoords[] cs=count==1?coords:new MotionEvent.PointerCoords[count];
        sourceToRoot.reset();targetToRoot.reset();
        toRoot(this,sourceToRoot);toRoot(target,targetToRoot);
        if (!targetToRoot.invert(sourceToTarget)) { cancel();return true; }
        sourceToTarget.preConcat(sourceToRoot);
        int actionIndex=0;
        for(int i=0,j=0;i<event.getPointerCount();i++){
            if(i==cameraIndex)continue;
            if(count!=1){ps[j]=new MotionEvent.PointerProperties();cs[j]=new MotionEvent.PointerCoords();}
            event.getPointerProperties(i,ps[j]);event.getPointerCoords(i,cs[j]);
            if(i==index)actionIndex=j;
            j++;
        }
        if(action==MotionEvent.ACTION_POINTER_DOWN||action==MotionEvent.ACTION_POINTER_UP){
            if(count==1)action=action==MotionEvent.ACTION_POINTER_DOWN?MotionEvent.ACTION_DOWN:MotionEvent.ACTION_UP;
            else action|=actionIndex<<MotionEvent.ACTION_POINTER_INDEX_SHIFT;
        }
        MotionEvent mapped=MotionEvent.obtain(event.getDownTime(),event.getEventTime(),action,count,ps,cs,
                event.getMetaState(),event.getButtonState(),event.getXPrecision(),event.getYPrecision(),
                event.getDeviceId(),event.getEdgeFlags(),event.getSource(),event.getFlags());
        mapped.transform(sourceToTarget);
        if(last!=null)last.recycle();
        last=MotionEvent.obtain(mapped);target.dispatchTouchEvent(mapped);mapped.recycle();
        if(action==MotionEvent.ACTION_UP)clearSurface();
        return true;
    }
    private void clearSurface(){
        if(last!=null){last.recycle();last=null;}target=null;
    }
    void cancel(){
        cameraId=-1;moving=false;
        if(target!=null&&last!=null){
            MotionEvent end=MotionEvent.obtain(last);
            end.setAction(MotionEvent.ACTION_CANCEL);target.dispatchTouchEvent(end);end.recycle();
        }
        clearSurface();
    }
    @Override protected void onDetachedFromWindow(){cancel();super.onDetachedFromWindow();}
}
