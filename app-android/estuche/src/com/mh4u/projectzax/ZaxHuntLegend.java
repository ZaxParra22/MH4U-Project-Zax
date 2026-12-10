// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import java.text.Normalizer;
import java.util.Locale;

/** Raised lettering and original miniature hunt stamps on a 16-unit grid. */
final class ZaxHuntLegend {
    private static final String LETTERS="abcdefghijklmnñopqrstuvwxyz";
    private static final Path[] MARKS=new Path[LETTERS.length()];
    private static final Paint PEN=new Paint(Paint.ANTI_ALIAS_FLAG);
    static {
        MARKS[0]=new Path();
        line(MARKS[0],2,12,6,3,8,8,12,2,11,10,14,7,12,13,5,14,2,12);
        MARKS[1]=new Path();
        line(MARKS[1],3,14,6,9,4,6,6,3,9,7,13,4,12,8,7,12,3,14);
        MARKS[2]=new Path();
        line(MARKS[2],2,13,3,8,8,3,14,2,13,8,8,13,2,13);
        line(MARKS[2],3,12,10,6);
        MARKS[3]=new Path();
        line(MARKS[3],3,4,11,4,13,7,11,10,8,10,8,14,6,14,6,10,3,8,3,4);
        MARKS[4]=new Path();
        line(MARKS[4],2,7,6,3,11,3,14,7,11,11,6,11,2,7);
        line(MARKS[4],5,7,8,5,11,7,8,9,5,7);
        MARKS[5]=new Path();
        line(MARKS[5],3,3,12,3,9,8,11,11,8,14,5,11,7,8,3,3);
        MARKS[6]=new Path();
        line(MARKS[6],2,13,8,3,13,13,2,13);
        line(MARKS[6],6,13,8,9,10,13);
        MARKS[7]=new Path();
        line(MARKS[7],2,11,6,5,8,8,13,3,12,9,8,13,2,11);
        MARKS[8]=new Path();
        line(MARKS[8],3,12,6,6,8,2,11,6,13,12,8,14,3,12);
        line(MARKS[8],8,6,8,10);
        MARKS[9]=new Path();
        line(MARKS[9],2,4,7,6,8,10,10,5,14,3,12,10,8,14,4,10,2,4);
        MARKS[10]=new Path();
        line(MARKS[10],3,13,4,8,9,4,13,3,12,8,7,12,3,13);
        line(MARKS[10],4,8,7,9,9,5);
        MARKS[11]=new Path();
        line(MARKS[11],2,7,6,5,9,2,12,4,9,8,6,9,4,14,3,12,4,8,2,7);
        MARKS[12]=new Path();
        line(MARKS[12],2,13,5,7,8,10,11,4,14,13,2,13);
        MARKS[13]=new Path();
        line(MARKS[13],3,11,3,6,6,3,9,4,7,7,10,7,12,10,10,13,5,13,3,11);
        MARKS[14]=new Path();
        line(MARKS[14],2,8,4,5,7,6,10,2,14,4,12,6);
        line(MARKS[14],3,12,7,9,10,10,13,7);
        MARKS[15]=new Path();
        line(MARKS[15],3,12,4,6,8,2,12,6,13,12,9,14,6,14,3,12);
        line(MARKS[15],6,6,10,6);
        MARKS[16]=new Path();
        line(MARKS[16],3,3,7,3,7,6,11,7,13,11,11,14,5,14,3,11,4,8,5,6,5,3);
        MARKS[17]=new Path();
        line(MARKS[17],2,9,5,5,10,4,13,7,12,11,9,13,5,12,2,9);
        line(MARKS[17],8,7,9,9,7,10);
        MARKS[18]=new Path();
        line(MARKS[18],3,13,11,3,14,2,13,6,6,13,3,13);
        line(MARKS[18],3,9,8,14);
        MARKS[19]=new Path();
        line(MARKS[19],2,12,6,9,4,7,8,5,6,4,13,2,11,7,9,11,4,14);
        MARKS[20]=new Path();
        line(MARKS[20],3,3,13,3,11,8,9,10,8,14,6,10,4,8,3,3);
        line(MARKS[20],5,5,11,5);
        MARKS[21]=new Path();
        line(MARKS[21],2,4,6,7,8,13,10,7,14,4,12,11,8,15,4,11,2,4);
        MARKS[22]=new Path();
        line(MARKS[22],2,3,5,10,7,8,8,14,10,8,12,10,14,3);
        MARKS[23]=new Path();
        line(MARKS[23],3,3,7,6,8,9,5,13);
        line(MARKS[23],13,3,9,6,8,9,11,13);
        MARKS[24]=new Path();
        line(MARKS[24],2,13,4,7,7,9,10,3,13,4,11,9,7,13,2,13);
        MARKS[25]=new Path();
        line(MARKS[25],2,4,12,4,8,8,13,8,6,14,8,10,3,10,6,6,2,4);
        MARKS[26]=new Path();
        line(MARKS[26],3,4,7,2,11,4,12,7,8,10,5,9,3,6,3,4);
        line(MARKS[26],8,10,8,14);
        line(MARKS[26],5,12,11,12);
    }
    private static void line(Path path,float... p){
        path.moveTo(p[0],p[1]);
        for(int i=2;i<p.length;i+=2)path.lineTo(p[i],p[i+1]);
    }
    static void drawStamp(Canvas c,String label,float width,float height,int color){
        if(label.isEmpty()||width<1||height<1)return;
        String lower=label.toLowerCase(Locale.ROOT);
        int index=LETTERS.indexOf(lower);
        if(index<0) index=LETTERS.indexOf(Normalizer.normalize(lower,Normalizer.Form.NFD).substring(0,1));
        if(index<0)index=label.codePointAt(0)%MARKS.length;
        float unit=Math.min(width,height),stamp=unit*.25f;
        PEN.setColor(color);
        int saved=c.save();c.translate(width-stamp-width*.08f,height*.08f);c.scale(stamp/16,stamp/16);
        PEN.setStyle(Paint.Style.STROKE);PEN.setStrokeWidth(1.4f);
        PEN.setStrokeJoin(Paint.Join.ROUND);PEN.setStrokeCap(Paint.Cap.ROUND);
        PEN.setAlpha(Color.alpha(color)*3/4);c.drawPath(MARKS[index],PEN);c.restoreToCount(saved);
    }
    private ZaxHuntLegend(){}
}
