// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;
import java.util.Locale;

/** Always-expanded Android frame meter. The HUD editor uses the same footprint. */
public final class ZaxPerf extends View {
    private static native void nativeRead(float[] values);
    /** (0.0.5b) The frames a second of the last half second, 0 with nothing recent (a load): «Automático» measures with it. */
    static float fpsNow() {
        float[] values = new float[68];
        try { nativeRead(values); } catch (Throwable unlinked) { return 0f; }
        return values[0];
    }
    private final FrameLayout host;
    private final SharedPreferences prefs;
    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path line = new Path();
    private final float[] frame = new float[68];
    // One point per quarter second. The trace covers sixteen seconds at any game rate.
    private final float[] trace = new float[64];
    private int traceCount, traceHead, shownFps;
    private long sampledAt;
    private void sample(long now) {
        if (now - sampledAt < 250) return;
        if (sampledAt == 0 || now - sampledAt > 1500) {
            traceCount = traceHead = shownFps = 0;
        }
        sampledAt = now;
        // (171, Zax, after trying the calm figure and the held high one: «que el contador de FPS se comporte como el
        // antiguo que tenía, sin el low, mejor») as it always was: the figure and the trace are each quarter second's
        // own reading, with no mean of the second, no held value and no easing
        shownFps = Math.round(frame[0]);
        if (frame[1] > 0) {
            trace[traceHead] = frame[1];
            traceHead = (traceHead + 1) % trace.length;
            traceCount = Math.min(traceCount + 1, trace.length);
        }
    }
    private float point(int i) { return trace[(traceHead - traceCount + i + trace.length) % trace.length]; }
    private final float density;
    private final int slop;
    private float nx, ny, startX, startY, downX, downY;
    private boolean dragging, editingHud;
    private int finger = -1;
    private static final int GREEN = 0xff79ee86;

    private static final String TAG = "zax.game.frame.meter";
    private static ZaxPerf meter(ZaxJuego game) {
        return game.getWindow().getDecorView().findViewWithTag(TAG);
    }
    static ZaxHudDraft layoutDraft(ZaxJuego game,float[] nativeHud) {
        FrameLayout host=game.findViewById(android.R.id.content);
        android.util.DisplayMetrics dm=game.getResources().getDisplayMetrics();
        int w=Math.max(1,host.getWidth()>0?host.getWidth():dm.widthPixels);
        int h=Math.max(1,host.getHeight()>0?host.getHeight():dm.heightPixels);
        SharedPreferences settings=game.getSharedPreferences("zax-frame-meter",0);
        ZaxPerf view=meter(game);
        float x=view!=null?view.nx:settings.getFloat("x",ZaxHudDraft.DEFAULT_METER_X);
        float y=view!=null?view.ny:settings.getFloat("y",ZaxHudDraft.DEFAULT_METER_Y);
        ZaxHudDraft draft = new ZaxHudDraft(nativeHud,240f*w/h,x,y,
                Math.round(dm.density*TAMANO*WIDTH_DP)/(float)w,
                Math.round(dm.density*TAMANO*HEIGHT_DP)/(float)h);
        ZaxDeviceSettings.capturePosition(game,draft,w,h);
        // (0.4.33) the monsters' bars where the engine keeps them. (0.4.38) Always offered: since 0.4.37 they are part of
        // the port, always on, and the old mod's switch (monster_health_bar) is no longer written, so asking it hid them
        // from the editor.
        try{
            if(draft.hasGame){
                int size=ZaxRender.read("monster_bars_size");
                int bx=ZaxRender.read("monster_bars_x"),by=ZaxRender.read("monster_bars_y");
                if(size<50 || size>200)size=100;
                if(bx<-1 || bx>1000 || by<-1 || by>1000){bx=-1;by=-1;}
                draft.monster(bx,by,size);
            }
        }catch(UnsatisfiedLinkError ignored){}
        return draft;
    }
    /** (0.4.72) Where the counter stands on the screen while it shows (ZaxVoz: «Micro abierto» goes under it). */
    static boolean area(ZaxJuego game, RectF out) {
        ZaxPerf view = meter(game);
        if (view == null || view.getVisibility() != VISIBLE || view.getWidth() <= 0) return false;
        out.set(view.getTranslationX(), view.getTranslationY(), view.getTranslationX() + view.getWidth(),
                view.getTranslationY() + view.getHeight());
        return true;
    }
    static void editing(ZaxJuego game, boolean active) {
        ZaxPerf view=meter(game);
        if(view!=null){ view.editingHud=active; view.refresh(); }
    }
    static void drawPreview(ZaxJuego game, Canvas canvas, RectF bounds) {
        ZaxPerf view = meter(game);
        if (view == null || view.getWidth() <= 0 || view.getHeight() <= 0) return;
        int saved = canvas.save();
        canvas.clipRect(bounds);
        canvas.translate(bounds.left, bounds.top);
        canvas.scale(bounds.width() / view.getWidth(), bounds.height() / view.getHeight());
        view.onDraw(canvas);
        canvas.restoreToCount(saved);
    }
    static void applyPosition(ZaxJuego game, float x, float y) {
        game.getSharedPreferences("zax-frame-meter",0).edit().putFloat("x",x).putFloat("y",y).apply();
        ZaxPerf view=meter(game);
        if(view!=null){view.nx=x;view.ny=y;view.place();}
    }
    private static final int WIDTH_DP = 171, HEIGHT_DP = 81;
    // (0.0.7, Zax, 10-12-2026: «disminuye el contador de fps un poco, está muy grande») the whole meter at 75 %
    private static final float TAMANO = .75f;
    static void attach(ZaxJuego game) {
        FrameLayout host = game.findViewById(android.R.id.content);
        if (host.findViewWithTag(TAG) == null) host.addView(new ZaxPerf(game, host));
    }
    private ZaxPerf(ZaxJuego game, FrameLayout parent) {
        super(game);
        host = parent;
        setTag(TAG);
        setContentDescription("Contador de FPS. Arrastra para mover. Toca para dejar solo el número.");
        setClickable(true);
        density = getResources().getDisplayMetrics().density * TAMANO;
        slop = ViewConfiguration.get(game).getScaledTouchSlop();
        prefs = game.getSharedPreferences("zax-frame-meter", 0);
        nx = prefs.getFloat("x", ZaxHudDraft.DEFAULT_METER_X);
        ny = prefs.getFloat("y", ZaxHudDraft.DEFAULT_METER_Y);
        ink.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        setLayoutParams(new FrameLayout.LayoutParams(dp(WIDTH_DP), dp(HEIGHT_DP)));
    }
    private final OnLayoutChangeListener layout = (v,l,t,r,b,ol,ot,or,ob) -> place();
    private final Runnable clearOfMenu = this::place;  // (0.4.65b: the menu opened, moved or closed: ZaxMenuArea)
    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        host.addOnLayoutChangeListener(layout);
        ZaxMenuArea.watch(clearOfMenu);
        post(tick);
    }
    @Override protected void onDetachedFromWindow() {
        host.removeOnLayoutChangeListener(layout);
        ZaxMenuArea.unwatch(this, clearOfMenu);
        removeCallbacks(tick);
        super.onDetachedFromWindow();
    }
    private final Runnable tick = new Runnable() {
        public void run() {
            if (!isAttachedToWindow()) return;
            if (getWindowVisibility() == VISIBLE) refresh();
            postDelayed(this, getWindowVisibility() == VISIBLE ? 250 : 600);
        }
    };
    /** (0.4.38) Hidden in the HUD layout editor: the counter is not shown in the game. */
    static boolean hidden(android.app.Activity a) { return a.getSharedPreferences("zax-frame-meter",0).getBoolean("hidden",false); }
    static void setHidden(ZaxJuego game, boolean on) {
        game.getSharedPreferences("zax-frame-meter",0).edit().putBoolean("hidden",on).apply();
        ZaxPerf view=meter(game);
        if(view!=null)view.refresh();
    }
    private void refresh() {
        boolean active = !editingHud && !prefs.getBoolean("hidden",false);
        if (active != (getVisibility() == VISIBLE)) { setVisibility(active ? VISIBLE : INVISIBLE); tellEngine(); }
        nativeRead(frame);
        sample(android.os.SystemClock.elapsedRealtime());
        if (active) invalidate();
    }
    private int dp(float v) {return Math.round(v*density);}
    private void place() {
        float x = nx * Math.max(0, host.getWidth()-getMeasuredWidth()), y = ny * Math.max(0, host.getHeight()-getMeasuredHeight());
        setTranslationX(x);
        // (0.4.65b) over the menu's rows it stood on them («Red», «Mods»): while the menu shows, under it
        setTranslationY(ZaxMenuArea.clearY(this, x, y, getMeasuredWidth(), getMeasuredHeight(), host.getHeight(), dp(6)));
        tellEngine();
    }
    /** (0.4.68) Where the counter stands, for the line of the notices over the game (zax_capa.cpp): it starts after it. */
    private static native void nativeMeterArea(float l, float t, float r, float b, boolean visible);
    private void tellEngine() {
        float w = Math.max(1, host.getWidth()), h = Math.max(1, host.getHeight());
        float x = getTranslationX(), y = getTranslationY();
        try {
            nativeMeterArea(x / w, y / h, (x + getMeasuredWidth()) / w, (y + getMeasuredHeight()) / h, getVisibility() == VISIBLE);
        } catch (UnsatisfiedLinkError engineNotLoaded) {}
    }
    @Override protected void onSizeChanged(int w,int h,int oldW,int oldH) {
        super.onSizeChanged(w,h,oldW,oldH);
        place();
    }
    /** (171, Zax chose «A · Placa fina», «así pero sin su marco, que cuando lo toques se vuelva solo número») The figure
     *  in white with its unit in green, the frame time at the right, and under them the last sixteen seconds as FPS: a
     *  trace between its own lowest and highest, a fine grid under it (mesh), and a dot on the newest. No plate and no frame. A tap
     *  leaves the number alone, and another brings the rest back. */
    private final Path fill = new Path();
    private static final Typeface FIGURES = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD);
    private final Typeface words = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    @Override protected void onDraw(Canvas c) {
        c.save();
        c.scale(density,density);
        float w=getWidth()/density, h=getHeight()/density;
        boolean solo=prefs.getBoolean("solo",false);
        ink.setStyle(Paint.Style.FILL);
        ink.setShadowLayer(2.2f, 0f, .8f, 0xf0000000);
        ink.setTypeface(FIGURES); ink.setColor(0xffffffff); ink.setTextSize(24);
        String value = shownFps > 0 ? Integer.toString(shownFps) : "—";
        c.drawText(value, 6, 27, ink);
        float unitX = 10 + ink.measureText(value);
        ink.setTypeface(words); ink.setColor(GREEN); ink.setTextSize(10.5f); c.drawText("FPS", unitX, 27, ink);
        if(!solo){
            String ms = frame[1] > 0 ? String.format(Locale.getDefault(),"%.1f ms",frame[1]) : "— ms";
            ink.setTypeface(FIGURES); ink.setColor(0xffdfe8df); ink.setTextSize(11.5f);
            c.drawText(ms, w-6-ink.measureText(ms), 27, ink);
            int n = traceCount;
            if (n>1) {
                // (171, Zax: «no pongas límites, que sea libre; quita la línea y el limitante») the trace between its own
                // lowest and highest of these sixteen seconds, whatever they are: no line of a limit and no floor of
                // ours (only a least span, a tenth of the best, so a steady rate is a calm line and not noise)
                float best=1f, worst=Float.MAX_VALUE;
                for (int i=0;i<n;i++){float v=fps(i);best=Math.max(best,v);if(v>0f)worst=Math.min(worst,v);}
                if(worst>best)worst=best;
                float left=6, right=w-6, top=38, base=h-6, span=base-top;
                float floor=best-Math.max(best-worst,best*.10f);
                line.reset(); fill.reset();
                float x=left, y=base;
                for(int i=0;i<n;i++){
                    x=left+(right-left)*(64-n+i)/63f;
                    y=base-span*Math.max(0f,Math.min(1f,(fps(i)-floor)/(best-floor)));
                    if(i==0){line.moveTo(x,y);fill.moveTo(x,base);fill.lineTo(x,y);} else {line.lineTo(x,y);fill.lineTo(x,y);}
                }
                fill.lineTo(x,base);fill.close();
                ink.clearShadowLayer();
                mesh(c,left,top,right,base);
                // the trace, a fine edge: a dark line under it (to read over a bright scene), its green glow and a thin
                // light line on top
                ink.setStyle(Paint.Style.STROKE);ink.setStrokeJoin(Paint.Join.ROUND);
                ink.setColor(0x80000000);ink.setStrokeWidth(2.8f);c.drawPath(line,ink);
                ink.setColor(0x9079ee86);ink.setStrokeWidth(2.2f);c.drawPath(line,ink);
                ink.setColor(0xffeafff0);ink.setStrokeWidth(1.0f);c.drawPath(line,ink);
                ink.setStyle(Paint.Style.FILL);
                ink.setShadowLayer(1.6f, 0f, .6f, 0xe0000000);
                ink.setColor(0xffffffff);c.drawCircle(x,y,2.4f,ink);
            }
        }
        ink.setTypeface(words);
        c.restore();
    }
    /** A point of the trace as FPS (it keeps frame times). */
    /** (171, Zax: «el color verde de FPS que sea tipo plasma de mallas, que aparezca como cortado con bordes finos»;
     *  of the three drawn, «rejilla pero con bordes degradados») Under the trace, in place of the flat green: a fine
     *  grid cut by the trace itself, over a faint plasma tint, and its borders fade out: to the sides and down to the
     *  base. Each line with its own alpha and one gradient (no shader made of two: older phones do not draw those). */
    private final Paint grid = new Paint(Paint.ANTI_ALIAS_FLAG);
    private Shader meshDown, meshAcross;
    private float meshLeft, meshTop, meshRight, meshBase;
    private static final float MESH_STEP = 4.4f, MESH_EDGE = .16f;
    private void mesh(Canvas c, float left, float top, float right, float base) {
        if (meshDown == null || meshLeft != left || meshTop != top || meshRight != right || meshBase != base) {
            meshLeft = left; meshTop = top; meshRight = right; meshBase = base;
            meshDown = new LinearGradient(0, top, 0, base, new int[]{0xe6d2ffea, 0x78a8f5d2, 0x00a8f5d2},
                    new float[]{0f, .55f, 1f}, Shader.TileMode.CLAMP);
            meshAcross = new LinearGradient(left, 0, right, 0, new int[]{0x00d2ffea, 0xffd2ffea, 0xffd2ffea, 0x00d2ffea},
                    new float[]{0f, MESH_EDGE, 1f - MESH_EDGE, 1f}, Shader.TileMode.CLAMP);
        }
        float width = right - left, height = base - top, edge = Math.max(1f, width * MESH_EDGE);
        int saved = c.save();
        c.clipPath(fill);
        // the tint: in strips, each as strong as its place between the sides allows, fading down
        grid.setStyle(Paint.Style.FILL); grid.setShader(meshDown);
        for (float gx = left; gx < right; gx += 2f) {
            float e = clamp(Math.min(gx + 1f - left, right - gx - 1f) / edge);
            grid.setAlpha(Math.round(70 * e));
            c.drawRect(gx, top, Math.min(right, gx + 2f), base, grid);
        }
        grid.setStyle(Paint.Style.STROKE); grid.setStrokeWidth(.5f);
        for (float gx = left; gx <= right + .01f; gx += MESH_STEP) {
            grid.setAlpha(Math.round(255 * clamp(Math.min(gx - left, right - gx) / edge)));
            c.drawLine(gx, top, gx, base, grid);
        }
        grid.setShader(meshAcross);
        for (float gy = base; gy >= top - .01f; gy -= MESH_STEP) {
            float d = (gy - top) / Math.max(1f, height);  // 0 at the top, 1 at the base
            grid.setAlpha(Math.round(255 * (d < .55f ? .90f - .43f * d / .55f : .47f * (1f - d) / .45f)));
            c.drawLine(left, gy, right, gy, grid);
        }
        grid.setShader(null);
        c.restoreToCount(saved);
    }
    private float fps(int i){float ms=point(i);return ms>0?1000f/ms:0f;}
    private static float clamp(float v){return Math.max(0,Math.min(1,v));}
    @Override public boolean performClick() {
        super.performClick();
        prefs.edit().putBoolean("solo",!prefs.getBoolean("solo",false)).apply();  // (171) a tap: the number alone, or all of it
        invalidate();
        return true;
    }
    /** (171, Zax: «que el contador de FPS no se pueda mover cuando se juega, solo mediante su HUD») It is not dragged in
     *  the game any more: its place is set in «Editar elementos del juego» (ZaxHudLayoutPanel, applyPosition). A tap on
     *  it still leaves the number alone or brings the rest back. */
    @Override public boolean onTouchEvent(MotionEvent e) {
        int a=e.getActionMasked(), i=e.getActionIndex();
        if(a==MotionEvent.ACTION_DOWN){
            if(ZaxMotorControls.panelOwnsTouches((ZaxJuego)getContext()))return false;
            finger=e.getPointerId(0);downX=e.getRawX();downY=e.getRawY();dragging=false;return true;
        }
        if(a==MotionEvent.ACTION_CANCEL){finger=-1;dragging=false;return true;}
        if(finger<0)return true;
        if(a==MotionEvent.ACTION_MOVE){
            int at=e.findPointerIndex(finger);
            if(at<0)return true;
            float dx=e.getRawX()+e.getX(at)-e.getX(0)-downX;
            float dy=e.getRawY()+e.getY(at)-e.getY(0)-downY;
            if(dx*dx+dy*dy>slop*slop)dragging=true;  // (a slide over it: not a tap, and it moves nothing)
        }else if((a==MotionEvent.ACTION_UP||a==MotionEvent.ACTION_POINTER_UP) && e.getPointerId(i)==finger){
            if(!dragging)performClick();
            finger=-1;
        }
        return true;
    }
}
