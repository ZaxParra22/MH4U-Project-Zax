// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import android.text.Layout;

/** Soft contrast is painted only under the currently visible labels and controls. */
final class ZaxOptionMist {
    private final RadialGradient gradient=new RadialGradient(0,0,1,
        new int[]{0xea000000,0xdc000000,0x6a000000,0x00000000},
        new float[]{0,.58f,.84f,1},Shader.TileMode.CLAMP);
    private final Matrix placement=new Matrix();
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    void draw(Canvas c,View view){
        if(view.getVisibility()!=View.VISIBLE || view.getAlpha()<=0)return;
        int save=c.save();
        c.translate(view.getX(),view.getY());
        c.clipRect(0,0,view.getWidth(),view.getHeight());
        if(view instanceof ViewGroup){
            ViewGroup group=(ViewGroup)view;
            c.translate(-group.getScrollX(),-group.getScrollY());
            for(int i=0;i<group.getChildCount();i++)draw(c,group.getChildAt(i));
        }else if(view instanceof SeekBar || view instanceof Switch){
            fog(c,0,view.getWidth(),view.getHeight()/2f,view.getHeight()/2f);
        }else if(view instanceof TextView){
            TextView label=(TextView)view;
            Layout layout=label.getLayout();
            if(layout!=null && label.length()>0){
                float ink=0,margin=8*view.getResources().getDisplayMetrics().density;
                for(int i=0;i<layout.getLineCount();i++)ink=Math.max(ink,layout.getLineWidth(i));
                float w=view.getWidth(),h=view.getHeight();
                float width=Math.min(w,ink+label.getCompoundPaddingLeft()+label.getCompoundPaddingRight()+2*margin);
                int gravity=Gravity.getAbsoluteGravity(label.getGravity(),view.getLayoutDirection()) & Gravity.HORIZONTAL_GRAVITY_MASK;
                float left=gravity==Gravity.CENTER_HORIZONTAL?(w-width)/2:gravity==Gravity.RIGHT?w-width:0;
                fog(c,left,left+width,h/2,Math.min(h/2,layout.getHeight()/2f+margin));
            }
        }
        c.restoreToCount(save);
    }
    private void fog(Canvas c,float left,float right,float y,float ry){
        float rx=(right-left)/2;
        if(rx<=0 || ry<=0)return;
        placement.setScale(rx,ry);
        placement.postTranslate(left+rx,y);
        gradient.setLocalMatrix(placement);
        paint.setShader(gradient);
        c.drawOval(left,y-ry,right,y+ry,paint);
    }
}
