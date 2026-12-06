package com.mh4u.projectzax;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

final class ZaxMenuSurface extends Drawable {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final boolean active;
    private int alpha=255;
    ZaxMenuSurface(boolean active){ this.active=active; }
    @Override protected void onBoundsChange(Rect r){
        if(r.isEmpty())return;
        paint.setShader(new LinearGradient(r.left,0,r.right,0,
            new int[]{0x00000000,active?0xd9000000:0x88000000,active?0xb0000000:0x62000000,0x00000000},
            new float[]{0,.08f,.78f,1},Shader.TileMode.CLAMP));
    }
    @Override public void draw(Canvas c){
        Rect r=getBounds();paint.setAlpha(alpha);
        c.drawRoundRect(r.left,r.top+r.height()*.07f,r.right,r.bottom-r.height()*.07f,
            r.height()*.34f,r.height()*.34f,paint);
    }
    @Override public void setAlpha(int n){alpha=n;invalidateSelf();}
    @Override public void setColorFilter(ColorFilter f){paint.setColorFilter(f);invalidateSelf();}
    @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
}
