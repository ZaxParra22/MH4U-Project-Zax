// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.app.Activity;
import android.graphics.Color;
import android.view.MotionEvent;
import android.view.View;
import android.webkit.JavascriptInterface;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.util.HashMap;
import java.util.HashSet;

/** Transparent local reference renderer; individual native children own the fingers.
 * Empty pixels pass through to the joystick, game touch surface and application menu. */
final class ZaxGreatSwordHud extends FrameLayout {
    private static final String PAGE="file:///android_asset/gran-espada/hud.html";
    private final ZaxGsInput input;
    private FrameLayout hitParent;
    void hostPads(FrameLayout parent){hitParent=parent;}
    private final HashMap<String,Pad> pads=new HashMap<>();
    private WebView web;
    private int epoch,drawn=-2,aim=-2;
    private boolean ready,active,failed;
    ZaxGreatSwordHud(Activity game,ZaxGsInput input){
        super(game);this.input=input;
        setMotionEventSplittingEnabled(true);setClickable(false);setFocusable(false);
        setVisibility(GONE);
    }
    boolean active(){return active;}
    private void load(){
        if(web!=null||failed)return;
        try{
            web=new WebView(getContext()){
                @Override public boolean dispatchTouchEvent(MotionEvent event){return false;}
            };
            web.setBackgroundColor(Color.TRANSPARENT);
            web.setFocusable(false);web.setFocusableInTouchMode(false);
            web.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            web.setVerticalScrollBarEnabled(false);web.setHorizontalScrollBarEnabled(false);
            web.getSettings().setJavaScriptEnabled(true);
            web.getSettings().setBlockNetworkLoads(true);
            web.getSettings().setAllowContentAccess(false);web.getSettings().setAllowFileAccess(false);
            web.getSettings().setAllowFileAccessFromFileURLs(false);web.getSettings().setAllowUniversalAccessFromFileURLs(false);
            web.setWebViewClient(new WebViewClient(){
                @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest r){return true;}
                @Override public boolean onRenderProcessGone(WebView v,RenderProcessGoneDetail detail){
                    failed=true;stop();removeView(v);v.destroy();web=null;ready=false;return true;
                }
            });
            web.addJavascriptInterface(new Bridge(),"GSHost");addView(web,0,new LayoutParams(-1,-1));web.loadUrl(PAGE);
        } catch(RuntimeException failure){
            failed=true;android.util.Log.w("ZaxGS","Visor de Gran Espada no disponible",failure);
            if(web!=null){removeView(web);web.destroy();web=null;}
        }
    }
    void scene(boolean wanted,int drawnNow,int aimNow,JSONObject profile){
        if(!wanted){stop();return;}
        load();
        if(!ready)return;
        if(!active){
            epoch++;active=true;drawn=-2;aim=-2;input.active(true);
            setVisibility(VISIBLE);js("nativeStart("+epoch+","+profile.toString()+")");
        }
        if(drawn!=drawnNow||aim!=aimNow){
            drawn=drawnNow;aim=aimNow;js("nativeState("+epoch+","+drawn+","+aim+")");
        }
    }
    void axis(int x,int y){if(active)js("nativeAxis("+epoch+","+x+","+y+")");}
    void stop(){
        if(!active)return;
        active=false;epoch++;input.active(false);
        for(Pad pad:pads.values()){pad.owner=-1;pad.setVisibility(GONE);}
        js("nativeStop()");setVisibility(GONE);
    }
    private void js(String code){if(web!=null&&ready)web.evaluateJavascript(code,null);}
    private boolean current(int token){return active&&token==epoch&&isAttachedToWindow();}
    private final class Bridge {
        @JavascriptInterface public void loaded(){post(()->{if(web!=null&&!failed)ready=true;});}
        @JavascriptInterface public void frame(int token,int bits,int x,int y){
            post(()->{if(current(token))input.frame(bits,x,y);});
        }
        @JavascriptInterface public void aim(int token,boolean wanted){
            post(()->{if(current(token))input.target(wanted);});
        }
        @JavascriptInterface public void context(int token,String id,boolean held,boolean cancel){
            post(()->{if(current(token))input.context(id,held,cancel);});
        }
        @JavascriptInterface public void boxes(int token,String json){
            post(()->{if(current(token))applyBoxes(json);});
        }
    }
    private void applyBoxes(String json){
        if(json==null||json.length()>8192)return;
        try{
            JSONArray boxes=new JSONArray(json);
            HashSet<String> shown=new HashSet<>();
            for(int i=0;i<boxes.length();i++){
                JSONArray box=boxes.getJSONArray(i);String id=box.getString(0);
                if(!valid(id)||!shown.add(id))continue;
                Pad pad=pads.get(id);
                if(pad==null){
                    pad=new Pad(id);pads.put(id,pad);
                    // As siblings of the stick and the free touch surface, each pad owns only
                    // its own finger. Android otherwise reuses this full-screen container.
                    if(hitParent==null)addView(pad);
                    else hitParent.addView(pad,hitParent.indexOfChild(this)+1);
                }
                pad.x=(float)box.getDouble(1);pad.y=(float)box.getDouble(2);
                pad.w=(float)box.getDouble(3);pad.h=(float)box.getDouble(4);
                pad.setContentDescription(box.getString(5));pad.setVisibility(VISIBLE);
            }
            for(Pad p:pads.values())if(!shown.contains(p.id)){
                // If the drawn state changes while a finger is down, keep its eventual release.
                if(p.owner<0)p.setVisibility(GONE);
                p.retired=true;
            }else p.retired=false;
            requestLayout();
        }catch(JSONException bad){android.util.Log.w("ZaxGS","Geometría del visor no válida",bad);}
    }
    private static boolean valid(String id){
        switch(id){
            case "principal":case "horizontal":case "doble":case "guardia":case "impulso":case "evasionSuperior":
            case "evasionInferior":case "envainar":case "esquiva":case "mira":case "carrera":return true;
            default:return false;
        }
    }
    private String command(String id,String owner,boolean down,boolean cancelled,long heldMs){
        return "nativeTouch("+epoch+","+JSONObject.quote(id)+","+JSONObject.quote(owner)+","+down+","+cancelled+","+heldMs+")";
    }
    private final class Pad extends View{
        final String id;float x,y,w,h;int owner=-1;boolean retired;
        Pad(String id){super(ZaxGreatSwordHud.this.getContext());this.id=id;setClickable(true);setFocusable(true);}
        @Override public boolean onTouchEvent(MotionEvent e){
            int action=e.getActionMasked();
            if(!active)return false;
            if(action==MotionEvent.ACTION_DOWN){
                if(retired)return false;
                owner=e.getPointerId(0);js(command(id,"p"+owner,true,false,0));return true;
            }
            if(action==MotionEvent.ACTION_CANCEL || ((action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_POINTER_UP)
                    && owner==e.getPointerId(e.getActionIndex()))){
                if(owner>=0)js(command(id,"p"+owner,false,action==MotionEvent.ACTION_CANCEL,e.getEventTime()-e.getDownTime()));
                owner=-1;if(retired)setVisibility(GONE);
                if(action!=MotionEvent.ACTION_CANCEL)super.performClick();
            }
            return true;
        }
        @Override public boolean performClick(){
            if(!active||retired)return false;
            super.performClick();js(command(id,"ac",true,false,0));
            final int start=epoch;
            // Keep a short accessible press distinct from its release at the game input boundary.
            postDelayed(()->{if(current(start))js(command(id,"ac",false,false,45));},45);
            return true;
        }
    }
    @Override protected void onMeasure(int ws,int hs){
        int w=MeasureSpec.getSize(ws),h=MeasureSpec.getSize(hs);setMeasuredDimension(w,h);
        if(web!=null)web.measure(MeasureSpec.makeMeasureSpec(w,MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(h,MeasureSpec.EXACTLY));
        for(Pad p:pads.values()){
            int minimum=Math.round(44*getResources().getDisplayMetrics().density);
            int pw=Math.min(w,Math.max(minimum,Math.round(p.w*w)));
            int ph=Math.min(h,Math.max(minimum,Math.round(p.h*h)));
            p.measure(MeasureSpec.makeMeasureSpec(pw,MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(ph,MeasureSpec.EXACTLY));
        }
    }
    @Override protected void onLayout(boolean changed,int l,int t,int r,int b){
        int w=r-l,h=b-t;if(web!=null)web.layout(0,0,w,h);
        for(Pad p:pads.values()){
            int x=Math.max(0,Math.min(w-p.getMeasuredWidth(),Math.round((p.x+p.w*.5f)*w-p.getMeasuredWidth()*.5f)));
            int y=Math.max(0,Math.min(h-p.getMeasuredHeight(),Math.round((p.y+p.h*.5f)*h-p.getMeasuredHeight()*.5f)));
            p.layout(x,y,x+p.getMeasuredWidth(),y+p.getMeasuredHeight());
        }
    }
    @Override protected void onDetachedFromWindow(){
        stop();if(web!=null){removeView(web);web.removeJavascriptInterface("GSHost");web.destroy();web=null;ready=false;}
        super.onDetachedFromWindow();
    }
}