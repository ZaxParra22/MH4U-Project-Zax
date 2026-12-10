// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

/** A single finite, touch-through pulse clipped to the selected row. */
final class ZaxFocusBurst extends Drawable {
    private static final int TAG = 0x5a4100bf;
    private static final float[] ANGLES = {-2.55f,-2.09f,-1.2f,-.52f,.54f,1.22f,2.43f};
    private final Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final View row;
    private final int color;
    private final float unit;
    private ValueAnimator timer;
    private float t;
    private int alpha=255;
    private ZaxFocusBurst(View row,int color){
        this.row=row;this.color=color;
        unit=row.getResources().getDisplayMetrics().density;
    }
    static void emit(View row,int color){
        if(!row.isAttachedToWindow() || !ValueAnimator.areAnimatorsEnabled() || row.getWidth()==0)return;
        Object last=row.getTag(TAG);
        if(last instanceof ZaxFocusBurst)((ZaxFocusBurst)last).timer.cancel();
        ZaxFocusBurst burst=new ZaxFocusBurst(row,color);
        burst.setBounds(0,0,row.getWidth(),row.getHeight());
        row.setTag(TAG,burst);
        row.getOverlay().add(burst);
        burst.timer=ValueAnimator.ofFloat(0f,1f);
        burst.timer.setDuration(280);
        burst.timer.setInterpolator(new DecelerateInterpolator());
        burst.timer.addUpdateListener(a->{burst.t=(float)a.getAnimatedValue();burst.invalidateSelf();});
        burst.timer.addListener(new AnimatorListenerAdapter(){
            @Override public void onAnimationEnd(Animator a){
                row.getOverlay().remove(burst);
                if(row.getTag(TAG)==burst)row.setTag(TAG,null);
            }
        });
        burst.timer.start();
    }
    @Override public void draw(Canvas c){
        float x=Math.min(getBounds().height()*.5f,20*unit);
        if(row.getLayoutDirection()==View.LAYOUT_DIRECTION_RTL)x=getBounds().width()-x;
        float y=getBounds().exactCenterY();
        ink.setColor(color);
        ink.setAlpha(Math.round(Color.alpha(color)*(alpha/255f)*.68f*(1-t)));
        for(int i=0;i<ANGLES.length;i++){
            double a=ANGLES[i];
            float r=unit*(6+(9+(i%3)*2)*t);
            float px=x+(float)Math.cos(a)*r,py=y+(float)Math.sin(a)*r;
            c.drawCircle(px,py,unit*(i%2==0?1.15f:.85f)*(1f-.45f*t),ink);
        }
    }
    @Override public void setAlpha(int value){alpha=value;invalidateSelf();}
    @Override public void setColorFilter(ColorFilter f){ink.setColorFilter(f);invalidateSelf();}
    @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
}
