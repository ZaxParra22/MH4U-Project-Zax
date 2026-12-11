// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.app.Activity;
import android.graphics.*;
import android.view.*;
import android.widget.FrameLayout;
import android.widget.TextView;
import org.json.JSONObject;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;

/** Finger controls above the game surface. Unoccupied regions remain available to the lower screen. */
public final class ZaxMotorControls extends FrameLayout {
    private static native boolean huntMode();
    private static native boolean onMap(float x,float y);
    private static native boolean onPiece(float x,float y);  // (0.0.5c: a brought piece of the touch screen there)
    /** (0.4.38) The touch screen's own panel, where shown (its stylus, never a menu's touch). */
    private static native boolean onLowerPanel(float x,float y);
    private static native boolean itemBar(float[] rect);
    private static native void stepItem(int direction);
    private ZaxBoxTouch boxTouch;
    private int boxKey;
    private Runnable hintPlace;private View hintKeys;  // (0.0.6 prueba 364) the X and Y keys beside the game's own hint
    private int hintHeld;private long hintSince;  // (0.0.5c) the game's button hint under a finger, and since when
    private final float[] barBounds = new float[4];
    private static native int beltSlot();
    private final ArrayList<ItemZone> itemZones=new ArrayList<>(3);
    private ItemZone heldItemZone;
    private boolean beltUsePressed;
    private SurfaceView beltSurface;
    private final Matrix beltToRoot=new Matrix(),controlsToRoot=new Matrix(),beltToControls=new Matrix();
    private final RectF beltArea=new RectF();

    private boolean alignItemZones(){
        if(beltSurface==null || !beltSurface.isAttachedToWindow())
            beltSurface=ZaxBoxTouch.surface(getRootView());
        if(beltSurface==null || beltSurface.getWidth()==0 || beltSurface.getHeight()==0)return false;
        beltToRoot.reset();controlsToRoot.reset();
        ZaxGameSurfaceRelay.toRoot(beltSurface,beltToRoot);
        ZaxGameSurfaceRelay.toRoot(this,controlsToRoot);
        if(!controlsToRoot.invert(beltToControls))return false;
        beltToControls.preConcat(beltToRoot);
        return true;
    }

    private void updateItemZones(){
        boolean shown = editor==null && hunt && isShown() &&
                (worldFlags & (ZaxWorldActions.DIALOG|ZaxWorldActions.CINEMATIC))==0 && itemBar(barBounds);
        if(shown)shown=alignItemZones();
        for(ItemZone zone:itemZones)zone.place(shown);
    }
    /** Input only. The game draws the selected item and its neighbouring frames. */
    private final class ItemZone extends View {
        final int direction;
        int finger=-1,slotAtDown=-1;
        // (0.2.0-beta, Zax: «la barra que se despliega, que sea mediante gestos en sus cantos») on the bar's two ends a
        // slide opens the MHXX bar (openXXBar); a tap still steps one item (now as the finger lifts) and a finger held
        // still steps again and again, as before
        float downX;
        boolean strip,repeated,xxMode;  // xxMode: the mod «Selección de objetos MHXX» is on (ZaxModKit.uiOn)
        final Runnable repeat=new Runnable(){
            public void run(){
                if(heldItemZone!=ItemZone.this || !isShown() || strip)return;
                repeated=true;
                performClick();
                postDelayed(this,150);
            }
        };
        ItemZone(Activity a,int side){
            super(a);direction=side;
            setClickable(true);
            setContentDescription(side<0?"Objeto anterior":side>0?"Objeto siguiente":"Usar objeto seleccionado");
            setVisibility(GONE);
        }
        void stop(){
            if(strip){strip=false;closeXXBar(false);}
            if(heldItemZone==this)heldItemZone=null;
            removeCallbacks(repeat);finger=-1;slotAtDown=-1;repeated=false;
        }
        void place(boolean shown){
            int width=ZaxMotorControls.this.getWidth(),height=ZaxMotorControls.this.getHeight();
            int sw=beltSurface==null?width:beltSurface.getWidth(),sh=beltSurface==null?height:beltSurface.getHeight();
            float bw=(barBounds[2]-barBounds[0])*sw,bh=(barBounds[3]-barBounds[1])*sh;
            if(!shown || bw<=0 || bh<=0){stop();setVisibility(GONE);return;}
            float start=direction<0?.19f:direction==0?.405f:.65f;
            float end=direction<0?.405f:direction==0?.65f:.88f;
            float x=barBounds[0]*sw,y=barBounds[1]*sh;
            beltArea.set(x+bw*start,y,x+bw*end,y+bh*.67f);
            beltToControls.mapRect(beltArea);
            if(!beltArea.intersect(0,0,width,height)){stop();setVisibility(GONE);return;}
            int left=Math.round(beltArea.left),top=Math.round(beltArea.top);
            int w=Math.max(1,Math.round(beltArea.right)-left),h=Math.max(1,Math.round(beltArea.bottom)-top);
            LayoutParams params=(LayoutParams)getLayoutParams();
            if(params.width!=w || params.height!=h){
                stop();params.width=w;params.height=h;setLayoutParams(params);
            }
            if(left!=getX() || top!=getY())stop();
            setX(left);setY(top);setVisibility(VISIBLE);
        }
        @Override public boolean performClick(){
            if(!ready || !hunt || editor!=null || !isShown() ||
                    (heldItemZone!=null && heldItemZone!=this))return false;
            if(direction==0){
                int slot=beltSlot();
                if(slot<0 || (finger>=0 && slot!=slotAtDown))return false;
                // (0.0.5c, Zax: «cuando se aplica el bloqueo de correr… que pueda consumir sin dramas») with «Beber en
                // marcha» on, an item keeps the run: the hunter drinks at a run's pace and runs on when it ends
                if(!bebeEnMarcha()){sprint.cancelButton();invalidateSprint();}
                beltUsePressed=true;submit();beltUsePressed=false;submit();
            } else stepItem(direction);
            performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            super.performClick();return true;
        }
        private boolean inside(MotionEvent e,int i){
            return i>=0 && e.getX(i)>=0 && e.getX(i)<getWidth() && e.getY(i)>=0 && e.getY(i)<getHeight();
        }
        @Override public boolean onTouchEvent(MotionEvent e){
            int action=e.getActionMasked(),i=e.getActionIndex();
            switch(action){
            case MotionEvent.ACTION_DOWN:
                if(heldItemZone!=null || !ready)return true;
                heldItemZone=this;finger=e.getPointerId(i);downX=e.getX(i);strip=false;repeated=false;
                xxMode=ZaxModKit.barOn(getContext());
                if(direction==0)slotAtDown=beltSlot();
                else if(xxMode)postDelayed(repeat,370);    // (with the mod: a tap steps as the finger lifts)
                else {performClick();postDelayed(repeat,370);}  // (without it, as always)
                return true;
            case MotionEvent.ACTION_MOVE: {
                int j=e.findPointerIndex(finger);
                if(xxMode && direction!=0 && j>=0){
                    float dx=e.getX(j)-downX;
                    if(!strip && !repeated && Math.abs(dx)>getResources().getDisplayMetrics().density*14f){
                        removeCallbacks(repeat);
                        strip=openXXBar();
                    }
                    if(strip){dragXXBar(dx);return true;}
                }
                if(!inside(e,j))stop();
                return true;
            }
            case MotionEvent.ACTION_POINTER_UP: case MotionEvent.ACTION_UP:
                if(e.getPointerId(i)==finger){
                    if(strip){strip=false;closeXXBar(true);}
                    else if(inside(e,i) && (direction==0 || (xxMode && !repeated)))performClick();
                    stop();
                }
                return true;
            case MotionEvent.ACTION_CANCEL: stop();return true;
            default:return true;
            }
        }
        @Override protected void onDetachedFromWindow(){stop();super.onDetachedFromWindow();}
    }
    private static native int contextActions();
    /** (0.2.0-beta) A quest's touch panel from our own button: 0 the Signal (false: the player's panels have none),
     *  1 the target camera. */
    private static native boolean panelTap(int which);
    /** (0.2.0-beta, Zax: «considera a todos los monstruos») The target camera's monster: its number in the game's list of
     *  its monsters (GameState::target_kind), -1 none. The «Cámara de objetivo» button shows its icon (ZaxPackIcons). */
    private static native int targetKind();
    /** (0.2.0-beta, Zax: «que se marque y se desmarque con su mira») The button's picture as the panel's: the marked
     *  monster with 0x10000 (its sight), or, none marked, the one a tap would mark; 0xffff none found yet. It works with
     *  the target camera's panel out of the player's layout too (hooks.cpp, FreeTargetStep). */
    private static native int targetCamera();
    private int targetKindNow=-1;
    private boolean targetMarked;
    private long targetMarkedAt;
    private boolean targetKindLinked=true,targetCameraLinked=true;
    /** (0.2.0-beta, Zax: «al mantener [Fijar]… cabeza, cola, cuerpo, ala, piernas, algo así tipo Outlanders») The wheel of
     *  parts of «Fijar monstruo» (ZaxLockParts): what the monster has (bit n the part n, bit 8 arms, bits 12-14 the part
     *  now, bit 15 a monster known), and the part chosen, which turns the lock-on on (its state, as targetLock's). */
    private static native int lockParts();
    private static native int lockPart(int part);
    private final ZaxLockParts parts=new ZaxLockParts();
    private boolean partsLinked=true;
    private final Runnable partsHold=this::openParts;
    private static native void skipCinematic();
    // (0.0.5c, Zax: «cuando se ponga pause que los botones ya no se encuentre presente solo para quitar el pause») the
    // game paused from its menu: the press that takes the pause away (0 START, then A, then B if it is still paused)
    private static native void resumeGame(int step);
    private final ZaxWorldActions world=new ZaxWorldActions(ZaxMotorControls::contextActions);
    private int worldFlags=ZaxWorldActions.FRONT;  // (171: the start is the front end before the engine's first word: no pad)
    private static native int targetLock(boolean toggle);
    private static final int OVERLAY_TAG = 0x5a414301;
    private static final int NO_INPUT = -1;
    private final ZaxGameKeyboard keyboard;
    private int targetState;
    private final ZaxGsState swordState;
    // (0.2.0-beta, Zax: «los botones que hemos mejorado ponlo a la versión alpha») «Botones vivos»: the rules are ZaxVivos'
    // (what each combat key is this instant), the strokes around a key ZaxVivosDibujo's; here they meet the keys. If
    // anything of it ever fails on a phone, it turns itself off for the session and the alpha's keys go on as they are.
    private final ZaxVivos vivos=new ZaxVivos();
    // (the weapon's state as the game itself keeps it, read by the engine: ZaxArma; with an engine that does not read
    // it the rules go on as before, from what the app knows by itself)
    private final ZaxArma armaViva=new ZaxArma();
    // (129, Zax: «el botón de sujetarse… solo aparece cuando estás encima del monstruo, no en toda la partida») the
    // game's own word that the hunter rides a monster (pw->mEmRideFlag), read every poll of a hunt
    private final ZaxArma montura=new ZaxArma();
    private final int[] monturaNumeros=new int[ZaxArma.CAMPOS];
    private boolean montado;
    private final int[] armaNumeros=new int[ZaxArma.CAMPOS];
    private boolean vivosOn=true,vivosRoto,cargaVibra=true;
    private int vivosAnimaciones,vivosFirma;
    private final Paint vivoPaint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private Canvas vivoCanvas;
    private boolean vivoTenue;
    static boolean liveButtons(android.content.Context a){return a.getSharedPreferences("radial",0).getBoolean("liveButtons",true);}
    /** (Zax: «los botones de disparo se van a mover como joystick para acomodar los disparos») the shot key dragged
     *  aims through the C-stick (the game's aim in its sight; with the mod «Apuntado libre» it turns the hunter out of
     *  it, the camera still); off, the key is as it always was. */
    static boolean aimDrag(android.content.Context a){return a.getSharedPreferences("radial",0).getBoolean("aimDrag",true);}
    /** (148, Zax: «cuando precargues el mod lo probaré con interruptor») «Apuntado libre», built into the engine: the shot
     *  key's drag turns the hunter out of the sight and (171) the camera with him; in the sight it moves the sight. Off (as it
     *  comes), the drag only moves the key. */
    static boolean freeAim(android.content.Context a){return a.getSharedPreferences("radial",0).getBoolean("freeAim",false);}
    /** (148, Zax: «con arco hay una acción para regresar hacia atrás… se puede implementar?») «Paso atrás del arco»: with
     *  the bow out and the stick let be, the evade key rolls him backward and turns him back to his aim. Off as it comes. */
    static boolean bowBackstep(android.content.Context a){return a.getSharedPreferences("radial",0).getBoolean("bowBackstep",false);}
    /** (Zax: «en arco hay una función que pone una línea de apuntado… al igual que las otras en modo mira») the
     *  bowguns' sight with a guide from the hunter to its centre. */
    static boolean aimLine(android.content.Context a){return a.getSharedPreferences("radial",0).getBoolean("aimLine",true);}
    // (0.2.0-beta 122) the great sword's new chain (Menú › Controles › Ataques, ZaxAtaques; port/src/zax_cadena.h): on
    // or off and the slash held, each poll; a slash let go; the absolute's impact (ms since it, -1 none). An engine
    // without them: asked once, the chain still works on the keys, without the added damage, the halo or the flash.
    private static native void gsCadena(boolean on,int held);
    private static native void gsCadenaGolpe(int step);
    private static native int gsCadenaDestello();
    // (122) the step the finger asks for in a chain's window: the engine asks the game itself for the strong charge
    // (port/src/zax_cadena.h), straight from the slash with no kick; an engine without it gets the kick by the key
    private static native void gsCadenaPedir(int step);
    private boolean cadenaPideLinked=true;
    private boolean cadenaOn,cadenaRamas,cadenaLinked=true;
    private int cadenaTicket,cadenaVisto=-1;
    /** The kick the key gives itself before a chain's hold: pressed this long, then let go this long, then held. */
    private static final int CADENA_PATADA_MS=90,CADENA_HUECO_MS=70;
    private boolean cadenaActiva(){return cadenaOn && hunt && editor==null && lastWeapon==0 && lastDrawn==1;}
    /** (122) The Ataque key pressed in a window of the chain: the game's kick first (the game's own way to the strong
     *  charged slash), then its hold for as long as the finger stays: the player only holds the key again. */
    private void cadenaPatada(Key k){
        final int ticket=++cadenaTicket;final long at=k.pressedAt;
        k.pressedMask=ZaxMotorControls.X;
        postDelayed(()->{if(ticket==cadenaTicket && k.pointer>=0 && k.pressedAt==at){k.pressedMask=0;submit();}},CADENA_PATADA_MS);
        postDelayed(()->{if(ticket==cadenaTicket && k.pointer>=0 && k.pressedAt==at){k.pressedMask=ZaxMotorControls.X;submit();}},
                CADENA_PATADA_MS+CADENA_HUECO_MS);
    }
    private void cadenaAlMotor(){
        if(!cadenaLinked)return;
        try{
            boolean on=cadenaActiva();
            gsCadena(on,on?vivos.pasoMantenido():0);
            int ms=on?gsCadenaDestello():-1;
            // the absolute's impact: a firm vibration with the engine's flash (once each)
            if(ms>=0 && ms<400 && cadenaVisto<0 && cargaVibra)impactoAbsoluto();
            cadenaVisto=ms>=0 && ms<400?ms:-1;
        }catch(UnsatisfiedLinkError older){cadenaLinked=false;}
    }
    /** (128, Zax: «más vibración, que le quede algo bien fuerte») The absolute's impact: a heavy blow, a rumble and its
     *  echo (the phone's motor at full strength where it can), and the controller's too. */
    private void impactoAbsoluto(){
        boolean hecho=false;
        try{
            android.os.Vibrator vb=(android.os.Vibrator)getContext().getSystemService(android.content.Context.VIBRATOR_SERVICE);
            if(vb!=null && vb.hasVibrator()){
                long[] tiempos={0,90,30,220,60,120};
                if(android.os.Build.VERSION.SDK_INT>=26){
                    int[] fuerza={0,255,0,200,0,140};
                    vb.vibrate(vb.hasAmplitudeControl()?android.os.VibrationEffect.createWaveform(tiempos,fuerza,-1)
                                                       :android.os.VibrationEffect.createWaveform(tiempos,-1));
                }else vb.vibrate(tiempos,-1);
                hecho=true;
            }
        }catch(RuntimeException sinPermiso){hecho=false;}
        if(!hecho)performHapticFeedback(android.os.Build.VERSION.SDK_INT>=30?HapticFeedbackConstants.CONFIRM:HapticFeedbackConstants.LONG_PRESS);
        ZaxMandos.vibrar(450);
    }
    static int liveMotion(android.content.Context a){return Math.max(0,Math.min(2,a.getSharedPreferences("radial",0).getInt("liveMotion",0)));}
    static boolean chargeHaptics(android.content.Context a){return a.getSharedPreferences("radial",0).getBoolean("chargeHaptics",true);}
    private boolean vivosActivos(){return vivosOn && hunt && editor==null && lastDrawn==1;}
    private void vivosFallo(RuntimeException e){
        if(!vivosRoto)android.util.Log.e("ZaxVivos","Botones vivos: se apagan en esta sesión",e);
        vivosRoto=true;vivosOn=false;vivoCanvas=null;vivoTenue=false;
    }
    /** What ZaxVivos says the key is now, or null: the alpha's key as it is. */
    private ZaxVivos.Vista vista(Key k){
        if(k.mode!=2 || !vivosActivos())return null;
        int t=ZaxVivos.tecla(k.id);
        if(t<0)return null;
        try{return vivos.ver(android.os.SystemClock.uptimeMillis(),moving())[t];}
        catch(RuntimeException e){vivosFallo(e);return null;}
    }
    private void vivosPulsar(Key k,long cuando){
        int t=k.mode==2?ZaxVivos.tecla(k.id):-1;
        if(t<0 || vivosRoto)return;
        try{vivos.pulsar(t,cuando,moving());}catch(RuntimeException e){vivosFallo(e);}
        invalidate();
    }
    private void vivosSoltar(Key k,long cuando){
        int t=k.mode==2?ZaxVivos.tecla(k.id):-1;
        if(t<0 || vivosRoto)return;
        try{vivos.soltar(t,cuando,moving());}catch(RuntimeException e){vivosFallo(e);}
        invalidateWeaponKeys();invalidate();
    }
    private void vivosCancelar(Key k){
        int t=k.mode==2?ZaxVivos.tecla(k.id):-1;
        if(t>=0 && !vivosRoto)vivos.cancelar(t);
    }
    /** Every poll: the switches, the weapon and the hunter's action for the rules; the keys drawn again when what any
     *  of them is has changed. */
    private void vivosAlDia(int weapon,int drawn){
        if(vivosRoto)return;
        try{
            android.content.Context c=getContext();
            cadenaOn=ZaxAtaques.cadenaGs(c);cadenaRamas=ZaxAtaques.botonesGs(c);
            // (122) «Ajustar los botones» on: the great sword's keys follow the chain even with the live buttons off
            vivosOn=liveButtons(c) || (cadenaOn && cadenaRamas && weapon==0);
            vivosAnimaciones=liveMotion(c);cargaVibra=chargeHaptics(c);
            vivos.arma(hunt?weapon:-1,drawn==1);
            vivos.cadena(cadenaOn,cadenaRamas);
            cadenaAlMotor();
            vivos.accion(swordState.action());vivos.espiritual(spiritStep);
            if(hunt && drawn==1 && (vivosOn || aimLine(c)))ZaxGsState.arma(armaViva,armaNumeros);else armaViva.olvidar();
            boolean mira=lineaDeMira();   // (the bowguns' sight guide: drawn again as the sight comes and goes)
            if(mira!=miraDibujada){miraDibujada=mira;invalidate();}
            vivos.juego(armaViva);
            if(!vivosActivos()){vivos.pulso();if(vivosFirma!=0){vivosFirma=0;invalidateWeaponKeys();invalidate();}return;}
            ZaxVivos.Vista[] k=vivos.ver(android.os.SystemClock.uptimeMillis(),moving());
            int firma=1+vivos.tinte()+(lineaDeMira()?977:0);
            boolean late=false;
            for(ZaxVivos.Vista v:k){
                firma=firma*31+(v.icono==null?0:v.icono.hashCode())+v.estado*7+v.aro*3+v.nivel+v.gesto*11+(v.nombre==null?0:v.nombre.hashCode());
                // (what the game's state adds: the meter by hundredths, the count, the wait, the glow)
                firma=firma*31+Math.round(v.medidor*100)+v.medidorColor*3+Math.round(v.marca*100)*5+v.puntos*7+v.puntosLlenos*13
                        +v.cuenta*17+Math.round(v.espera*200)*19+v.brillo*23+(v.late?29:0);
                late|=ZaxVivosDibujo.late(v,vivosAnimaciones);
            }
            if(firma!=vivosFirma){vivosFirma=firma;invalidateWeaponKeys();invalidate();}
            else if(vivos.animando() || late)invalidate();   // (what beats is drawn at this poll's pace: enough for it)
            vivosVibrar(vivos.pulso());
            // (145) what the effects saw, every half minute while it changes: blows that came out with the game's move
            // and blows the game never began (its action did not move): to tune them on the player's own phone
            long ahora=android.os.SystemClock.uptimeMillis();
            if(ahora-golpesLog>30000 && vivos.golpesVistos+vivos.golpesPerdidos!=golpesAntes){
                golpesLog=ahora;golpesAntes=vivos.golpesVistos+vivos.golpesPerdidos;
                android.util.Log.i("ZaxVivos","vivos: golpes con efecto "+vivos.golpesVistos+", sin movimiento del juego "+vivos.golpesPerdidos
                        +", acción "+swordState.action()+", arma "+lastWeapon+", animaciones "+vivosAnimaciones);
            }
        }catch(RuntimeException e){vivosFallo(e);}
    }
    /** What the keys ask the phone to say with a vibration, as the first sheet has it: short at each level of a charge,
     *  a confirmation at its last one, double at a change of the weapon's mode. With «Vibración en la carga». */
    private void vivosVibrar(int pulso){
        if(pulso==ZaxVivos.SIN_PULSO || !cargaVibra)return;
        if(pulso==ZaxVivos.PULSO_JUSTO){
            performHapticFeedback(android.os.Build.VERSION.SDK_INT>=30?HapticFeedbackConstants.CONFIRM:HapticFeedbackConstants.LONG_PRESS);
        }else{
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            if(pulso==ZaxVivos.PULSO_MODO)postDelayed(()->{
                if(vivosActivos())performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            },110);
        }
    }
    private final ZaxVivosDibujo.Lapiz lapiz=new ZaxVivosDibujo.Lapiz(){
        private void trazo(float grosor,int argb,Paint.Cap punta){
            vivoPaint.setStyle(Paint.Style.STROKE);vivoPaint.setStrokeWidth(grosor);vivoPaint.setStrokeCap(punta);vivoPaint.setColor(argb);
        }
        public void disco(float cx,float cy,float r,int argb){
            vivoPaint.setStyle(Paint.Style.FILL);vivoPaint.setColor(argb);vivoCanvas.drawCircle(cx,cy,r,vivoPaint);
        }
        public void aro(float cx,float cy,float r,float grosor,int argb){
            trazo(grosor,argb,Paint.Cap.BUTT);vivoCanvas.drawCircle(cx,cy,r,vivoPaint);
        }
        public void arco(float cx,float cy,float r,float desde,float barrido,float grosor,int argb){
            trazo(grosor,argb,Paint.Cap.BUTT);vivoCanvas.drawArc(cx-r,cy-r,cx+r,cy+r,desde,barrido,false,vivoPaint);
        }
        public void linea(float x0,float y0,float x1,float y1,float grosor,int argb){
            trazo(grosor,argb,Paint.Cap.ROUND);vivoCanvas.drawLine(x0,y0,x1,y1,vivoPaint);
        }
        public float ancho(String s,float alto){vivoPaint.setTextSize(alto);return vivoPaint.measureText(s);}
        public void texto(String s,float x,float base,float alto,int argb){
            vivoPaint.setStyle(Paint.Style.FILL);vivoPaint.setTextSize(alto);vivoPaint.setTextAlign(Paint.Align.LEFT);vivoPaint.setColor(argb);
            vivoPaint.setShadowLayer(Math.max(1f,alto*.12f),0,Math.max(1f,alto*.07f),(((argb>>>24)*200/255)<<24));
            vivoCanvas.drawText(s,x,base,vivoPaint);vivoPaint.clearShadowLayer();
        }
        public void sector(float cx,float cy,float r,float desde,float barrido,int argb){
            vivoPaint.setStyle(Paint.Style.FILL);vivoPaint.setColor(argb);
            vivoCanvas.drawArc(cx-r,cy-r,cx+r,cy+r,desde,barrido,true,vivoPaint);
        }
        // (a light is the same from one frame to the next but for how strong it is: its gradient is kept, and its
        // strength is the paint's)
        private final HashMap<Long,android.graphics.RadialGradient> luces=new HashMap<>();
        public void halo(float cx,float cy,float r,int argb){
            if(r<=0 || (argb>>>24)==0)return;
            long clave=((long)Math.round(cx)<<44)^((long)Math.round(cy)<<28)^((long)Math.round(r)<<16)^(argb&0xffffffL)*0x9E3779B1L;
            android.graphics.RadialGradient luz=luces.get(clave);
            if(luz==null){
                if(luces.size()>48)luces.clear();
                int color=argb|0xff000000;
                luz=new android.graphics.RadialGradient(cx,cy,r,new int[]{color,color,color&0xffffff},
                        new float[]{0f,.52f,1f},android.graphics.Shader.TileMode.CLAMP);
                luces.put(clave,luz);
            }
            vivoPaint.setStyle(Paint.Style.FILL);vivoPaint.setColor(0xff000000);vivoPaint.setShader(luz);
            vivoPaint.setAlpha(argb>>>24);
            vivoCanvas.drawCircle(cx,cy,r,vivoPaint);vivoPaint.setShader(null);vivoPaint.setAlpha(255);
        }
        // (candidate 95) the light around a key that shines: kept like the others, by its place, its two radii and its colour
        public void aura(float cx,float cy,float r0,float r1,int argb){
            if(r1<=0 || r0<=0 || r0>=r1 || (argb>>>24)==0)return;
            long clave=(((long)Math.round(cx)<<44)^((long)Math.round(cy)<<28)^((long)Math.round(r1)<<16)^(argb&0xffffffL)*0x9E3779B1L)
                    *31L+Math.round(r0)+0x5A5AL;
            android.graphics.RadialGradient luz=luces.get(clave);
            if(luz==null){
                if(luces.size()>48)luces.clear();
                int color=argb|0xff000000,nada=color&0xffffff;
                float f=r0/r1;
                luz=new android.graphics.RadialGradient(cx,cy,r1,new int[]{nada,nada,color,nada},
                        new float[]{0f,f*.8f,f,1f},android.graphics.Shader.TileMode.CLAMP);
                luces.put(clave,luz);
            }
            vivoPaint.setStyle(Paint.Style.FILL);vivoPaint.setColor(0xff000000);vivoPaint.setShader(luz);
            vivoPaint.setAlpha(argb>>>24);
            vivoCanvas.drawCircle(cx,cy,r1,vivoPaint);vivoPaint.setShader(null);vivoPaint.setAlpha(255);
        }
        // (142) the effects' shapes (ZaxVivosEfectos): one path, emptied for each
        private final android.graphics.Path forma=new android.graphics.Path();
        public void poligono(float[] xy,int argb){
            if(xy.length<6 || (argb>>>24)==0)return;
            forma.rewind();forma.moveTo(xy[0],xy[1]);
            for(int i=2;i+1<xy.length;i+=2)forma.lineTo(xy[i],xy[i+1]);
            forma.close();
            vivoPaint.setStyle(Paint.Style.FILL);vivoPaint.setColor(argb);vivoCanvas.drawPath(forma,vivoPaint);
        }
    };
    /** Behind the combat keys, before they are drawn: the mode's colour the group takes and the glow of an action that
     *  is ready (ZaxVivosDibujo.fondo). */
    private void dibujarFondoVivos(Canvas canvas){
        try{
            long now=android.os.SystemClock.uptimeMillis();
            ZaxVivos.Vista[] k=vivos.ver(now,moving());
            int tinte=vivos.tinte();
            vivoCanvas=canvas;
            for(Key key:all){
                int t=key.mode==2?ZaxVivos.tecla(key.id):-1;
                if(t<0 || key.getVisibility()!=VISIBLE || key.actionArt()!=null)continue;
                if(tinte==0 && k[t].brillo==0 && !(vivosAnimaciones==ZaxVivosDibujo.COMPLETAS && (k[t].aro==ZaxVivos.ARO_CARGA || k[t].golpe>=0)))continue;
                float cx=key.getLeft()+key.getTranslationX()+key.getWidth()*.5f,cy=key.getTop()+key.getTranslationY()+key.touchSize*.5f;
                ZaxVivosDibujo.fondo(lapiz,k[t],cx,cy,key.artSize*.5f,key.opacity/100f,tinte,now,vivosAnimaciones);
            }
            vivoCanvas=null;
        }catch(RuntimeException e){vivosFallo(e);}
    }
    /** (Zax, approved on 2026-12-03-vivos-rafagas-v2-3.png) A shot key dragged as a stick: its base stays where the
     *  key lives (a ring and four marks) and a trail goes from it the way it is aimed. And in the bowguns' sight, the
     *  guide from the hunter to the sight's centre (the game draws the sight itself). */
    private void dibujarApuntado(Canvas canvas){
        try{
            vivoCanvas=canvas;
            for(Key key:all){
                if(!key.apuntando || key.getVisibility()!=VISIBLE)continue;
                float bx=key.getLeft()+key.getWidth()*.5f,by=key.getTop()+key.touchSize*.5f,r=key.artSize*.5f,rb=r*1.1f;
                lapiz.aro(bx,by,rb,Math.max(2f,r*.05f),0x8c463f36);
                lapiz.aro(bx,by,rb*.98f,Math.max(1f,r*.02f),0x40ffffff);
                for(int i=0;i<4;i++){
                    double q=Math.toRadians(45+90*i);float c=(float)Math.cos(q),sn=(float)Math.sin(q);
                    lapiz.linea(bx+c*rb*.84f,by+sn*rb*.84f,bx+c*rb*1.0f,by+sn*rb*1.0f,Math.max(1.5f,r*.05f),0xa05a564c);
                }
                float len=(float)Math.hypot(key.apX,key.apY);
                if(len>.05f){
                    float ux=key.apX/len,uy=key.apY/len;
                    int col=aimColor();
                    for(int i=0;i<12;i++){
                        float u=i/11f,d=r*(1.15f+.7f*u)+len*r*.76f;
                        lapiz.disco(bx+ux*d,by+uy*d,Math.max(1.2f,r*(.07f-.045f*u)),(Math.round(230*(1f-.75f*u))<<24)|(col&0xffffff));
                    }
                }
            }
            if(lineaDeMira()){
                // the guide: from the hunter's weapon (low, a little right of the middle) to the sight, dots that grow
                // fainter toward it, and a small light at its end; the game's own sight stays as it is
                float w=getWidth(),h=getHeight(),x0=w*.555f,y0=h*.69f,x1=w*.5f,y1=h*.5f;
                int col=aimColor();
                for(int i=0;i<18;i++){
                    float u=i/17f,x=x0+(x1-x0)*u,y=y0+(y1-y0)*u-(float)Math.sin(Math.PI*u)*h*.018f;
                    lapiz.disco(x,y,Math.max(1.3f,h*.0055f*(1f-.55f*u)),(Math.round(200*(1f-.6f*u))<<24)|(col&0xffffff));
                }
                lapiz.halo(x1,y1,h*.03f,(0x90<<24)|(col&0xffffff));
            }
            vivoCanvas=null;
        }catch(RuntimeException e){vivoCanvas=null;}
    }
    /** The shots' colour: the bow's gold, the bowguns' fire. */
    private int aimColor(){return lastWeapon==10||lastWeapon==15?0xffff9600:0xffff6e00;}
    /** The bowguns' sight is up (the game says so) and its guide is on. */
    private boolean lineaDeMira(){
        return hunt && lastDrawn==1 && (lastWeapon==4||lastWeapon==6) && armaViva.conocida && armaViva.mira && aimLine(getContext());
    }

    /** The ammunition's keys: the slide's badge with the live buttons on, and while a finger is on one, the two marks of
     *  where it can go. */
    private void dibujarSelector(Canvas canvas){
        try{
            vivoCanvas=canvas;
            for(Key key:all){
                if(key.getVisibility()!=VISIBLE || !key.selector())continue;
                float cx=key.getLeft()+key.getWidth()*.5f,cy=key.getTop()+key.touchSize*.5f,r=key.artSize*.5f;
                if(key==ammo && vivosActivos())ZaxVivosDibujo.insignia(lapiz,ZaxVivos.DESLIZAR,cx,cy,r,key.opacity/100f);
                if(key.pointer>=0)ZaxVivosDibujo.deslizando(lapiz,cx,cy,r,key.opacity/100f,key.selHacia);
            }
            vivoCanvas=null;
        }catch(RuntimeException e){vivosFallo(e);}
    }
    /** Around each combat key in sight: its ring, its marks and its name (ZaxVivosDibujo), over the keys. */
    private void dibujarVivos(Canvas canvas){
        try{
            long now=android.os.SystemClock.uptimeMillis();
            ZaxVivos.Vista[] k=vivos.ver(now,moving());
            float mx=0,my=0;int n=0;
            for(Key key:all){
                if(key.mode!=2 || ZaxVivos.tecla(key.id)<0 || key.getVisibility()!=VISIBLE)continue;
                mx+=key.getLeft()+key.getWidth()*.5f;my+=key.getTop()+key.touchSize*.5f;n++;
            }
            if(n==0)return;
            mx/=n;my/=n;
            vivoCanvas=canvas;
            String nivel=ZaxLang.t("nivel");
            float texto=Math.min(getWidth(),getHeight())*.0205f;
            boolean sigue=vivos.animando();
            for(Key key:all){
                int t=key.mode==2?ZaxVivos.tecla(key.id):-1;
                if(t<0 || key.getVisibility()!=VISIBLE || key.actionArt()!=null)continue;
                float cx=key.getLeft()+key.getTranslationX()+key.getWidth()*.5f,cy=key.getTop()+key.getTranslationY()+key.touchSize*.5f;
                ZaxVivos.Vista v=k[t];
                long desde=now-vivos.cambio(t);
                if(v.nombre!=null && desde<ZaxVivosDibujo.NOMBRE_MS)sigue=true;
                ZaxVivosDibujo.tecla(lapiz,v,cx,cy,key.artSize*.5f,key.opacity/100f,desde,v.nombre==null?null:ZaxLang.t(v.nombre),
                        nivel,vivosAnimaciones,texto,cx-mx,cy-my,getWidth(),getHeight(),now);
            }
            vivoCanvas=null;
            if(sigue)postInvalidateDelayed(FRAME_MS);
        }catch(RuntimeException e){vivosFallo(e);}
    }
    private final ZaxGsInput combatInput;
    private int otherButtons;
    private boolean miraDibujada;
    private long golpesLog;
    private int golpesAntes;
    private boolean moving(){return cx!=0 || cy!=0 || sprint.running();}
    private Key posture;
    private Key target;
    // (0.4.40) the mod's buttons (ZaxMod): the kick, the item wheel (L and the C-stick), the town's minimap (L)
    // and the world map (X); each only with the mod and its switch, and only where it acts
    private Key kick,wheel,townMap,worldMap;
    private Key senal,objetivo;  // (0.2.0-beta: the touch screen's Signal and target camera, as our own buttons)
    private boolean modKick,modWheel,modMaps,modLock;
    // (0.4.44) the mod's fast text in the port's own code: its button, in conversations, while its switch is on
    private Key fastTalk;
    private Key questUp;             // (0.4.60) the quest counter's board; (0.2.0-beta, 95) its one key: the page (X)
    private Key boxLeft,boxRight;    // (0.2.0-beta, 95) the item box's pages: L and R
    // (0.2.0-beta, the sheets' «Munición» and «Revestimientos», new) the heavy bowgun's ammunition and the bow's coatings,
    // picked as the game picks them: L held and X (the next) or B (the one before). The finger on the key holds L; each
    // notch it slides up is an X, each notch down a B; a touch alone is the next. The light bowgun's own key («Siguiente
    // munición», L + X as it comes down) takes the same slide.
    private Key ammo;
    private Key selTecla;
    private int selCola;
    private boolean selEnCurso;
    private void selectorPaso(Key k,int hacia){
        selTecla=k;selCola+=hacia;
        if(selEnCurso)return;
        if(k.pressedMask!=L){
            // (the light bowgun's key came down as L + X: X up first, or the next X would not be a new press)
            k.pressedMask=L;selEnCurso=true;submit();
            postDelayed(this::selectorSigue,70);
        }else selectorSigue();
    }
    private void selectorSigue(){
        Key k=selTecla;
        if(selCola==0 || k==null || k.pointer<0 || !ready || editor!=null){selCola=0;selEnCurso=false;return;}
        selEnCurso=true;
        final int tecla=selCola>0?X:B;
        selCola-=Integer.signum(selCola);
        final int ticket=++pulseGeneration;
        pulseBits=tecla;submit();
        k.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        postDelayed(()->{
            if(ticket==pulseGeneration){pulseBits=0;submit();}
            postDelayed(this::selectorSigue,70);
        },85);
    }
    /** A touch on the ammunition's key with no slide: the next one (L and X together, for a moment). */
    private void selectorToque(){
        if(!ready || editor!=null)return;
        final int ticket=++pulseGeneration;
        pulseBits=L|X;submit();
        postDelayed(()->{if(ticket==pulseGeneration){pulseBits=0;submit();}},110);
    }
    private boolean treeUp;   // (0.0.2) the Smithy's weapon tree is on the screen
    private Key padUp,padDown,padLeft,padRight;  // (0.2.0-beta) the menus' pad, over Confirmar and Volver
    private View rankZone;           // (0.4.60) over its rank's switch («X Bajo»): a tap is X
    private boolean modFastTalk;
    private boolean fijarClasico;  // (171) the lock key the console's way: a tap is a pulse of L (ZaxMod.lockClassic)
    // (0.4.44) the mod's item wheel in the port's own code (without the mod): its button in the hunt, the eight items
    // chosen in Ajustes › Mods › Gestionar mods around the finger, the one under it used when the finger lifts
    private Key portWheel;
    private boolean modPortWheel,wheelOpen;
    // (0.4.59, Zax: «Brújula», docs/encargos/radial) the wheel alive: it opens small with a ring of sparks, grows when the
    // finger slides, its needle is three strands from the centre as the health's, the chosen slot lifts, and on letting
    // go a flash and sparks fly to the centre while it closes
    private boolean wheelClosing,wheelUsed;
    private long wheelOpenAt,wheelGrowAt,wheelCloseAt,wheelLastFrame;
    private float wheelAng=Float.NaN;
    private long wheelSectorAt;  // (when the finger reached the slot it is on: its brief pop)
    private int wheelClosedSector=-1;
    private final java.util.ArrayList<float[]> wheelSparks=new java.util.ArrayList<>();  // x y vx vy age life size amber
    private final java.util.Random wheelRnd=new java.util.Random(7);
    // (0.4.44) the rare materials' exchange, the weapon tree and layered gear: their buttons in the town's top row
    private Key exchangeKey,layeredKey;
    private boolean modExchange,modLayered;
    private float wheelCx,wheelCy,wheelR;
    private float wheelPx,wheelPy,wheelDead;  // (0.4.55) where the finger went down on its button, and how far a slide chooses
    private int wheelSector=-1,wheelTicket;
    private int[] wheelIds=new int[ZaxMod.WHEEL_SLOTS];
    private String[] wheelNames=new String[ZaxMod.WHEEL_SLOTS];
    private final java.util.Map<Integer,Integer> wheelCounts=new java.util.HashMap<>();
    // (0.0.7, Zax: «un aviso de que se está ocupando ítems del baúl en el menú radial») the slots whose item is not in
    // the pouch and would come out of the item box
    private final boolean[] wheelFromBox=new boolean[8];
    // (0.4.44) the Hunting Horn's songs, as the engine read them last (ZaxMod.hornRows), drawn at the right
    private java.util.List<ZaxMod.HornRow> hornRows=new java.util.ArrayList<>();
    private String hornKey="";
    private int modPoll;
    private int pulseBits,pulseGeneration;  // (the lock-on with the mod's L + Up, a short press of both)
    private static native void snapshot(int buttons,int x,int y,boolean hunt,boolean cancel);
    // (0.2.0-beta, candidate 96) «Tipo de control» and «Mandos»
    private int tipoActivo=ZaxTipoControl.ZAX,baseActiva=ZaxTipoControl.BASE_ZAX;
    private JSONObject perfilActivo;
    private String prefijo="";
    private final ArrayList<Key> clasicas=new ArrayList<>(),propias=new ArrayList<>();
    private int propiasBits;
    private long ultimoToque;
    private boolean ocultoPorMando,tragando,ruedaMando;
    /** (0.0.1) The wheel opened from the controller while the touch buttons are hidden: only the wheel is drawn. */
    private boolean soloRueda;
    /** (0.0.1) The item box asked for in this hunt (for the wheel, with «Usar objetos del baúl» on). */
    private boolean baulPedido;
    private final java.util.ArrayList<View> cleanHidden=new java.util.ArrayList<>();
    private int menuVisto=Integer.MIN_VALUE;
    private Key sujetarse;
    private static final int A=1,B=2,START=8,R=256,X=1024,Y=2048;
    private static final int L=512,UP=64;  // (0.4.40: the mod's buttons)
    private static final int DOWN=128;     // (0.4.60: the quest counter's board, its down key)
    private static final int LEFT=32,RIGHT=16;  // (0.2.0-beta: the menus' pad)
    /** (0.2.0-beta) A borderless arrow under the finger: its ivory to gold; its shadow stays. */
    private static final android.graphics.ColorFilter BARE_HELD=new android.graphics.LightingColorFilter(0xffffcf70,0);
    private static native boolean canTurnHere(float x,float y);
    private static native void turnCamera(float yaw,float pitch);
    private final ZaxRunLatch sprint=new ZaxRunLatch();
    /** «Beber en marcha» (the engine's qol_drink_walk): an item used on the run keeps the run (the padlock too). */
    private static boolean bebeEnMarcha(){try{return ZaxRadial.nativeRead("drink_walk")==1;}catch(Throwable older){return false;}}
    private ZaxWeaponProfile weaponProfile;
    private int spiritStep,spiritFrom=-1;
    private long spiritDeadline,chainDeadline;
    private void observeSpirit(int action,long now){
        if(lastWeapon!=7 || lastDrawn!=1 || !hunt || now>chainDeadline)spiritStep=0;
        if(spiritFrom<0)return;
        if(lastWeapon!=7 || lastDrawn!=1 || now>spiritDeadline){spiritFrom=-1;return;}
        if(action>=0 && action!=spiritFrom){
            spiritStep=(spiritStep+1)%5;spiritFrom=-1;chainDeadline=now+2800;
            invalidateWeaponKeys();
        }
    }
    private void invalidateWeaponKeys(){
        for(Key k:all)if(k.mode==2)k.invalidate();
    }
    private int lastWeapon=-2,lastDrawn=-2;
    private int cameraX=100,cameraY=100,cameraSlop=5;
    private final ArrayList<Key> all=new ArrayList<>();
    private final HashMap<String,Bitmap> images=new HashMap<>();
    private final HashMap<String,Bitmap> estiloBase=new HashMap<>();  // (135: the port's drawings a style replaced)
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
    private JSONObject layout=new JSONObject();
    private boolean hunt=false, ready=false;
    private final ZaxStick motion=new ZaxStick();
    private final View moveArea,boardArea;
    private boolean lowerVisible;
    private final ZaxGameSurfaceRelay gameSurface;
    private Key runKey,joystick,selected,dragging,radial;
    private ZaxHudScene editor;
    private String editOriginal;
    private float[] protectedHud;
    private float grabX,grabY;
    // (0.0.5c, Zax: «al mover los botones, que tenga un recuadro con centros guías para alinear bien», in every type)
    private float guiaX=-1,guiaY=-1;
    /** The dragged button's centre drawn to the screen's centre lines and to the other buttons' centres when it comes
     *  near them (8 dp); the lines it holds to are drawn while it moves. */
    private void guiar(Key k){
        guiaX=guiaY=-1;
        float w=getWidth(),h=getHeight();if(w<=0||h<=0)return;
        float cx=k.x*w,cy=k.y*h,snap=8*getResources().getDisplayMetrics().density,bx=snap,by=snap;
        java.util.List<Float> xs=new java.util.ArrayList<>(),ys=new java.util.ArrayList<>();
        xs.add(w/2f);ys.add(h/2f);
        for(Key o:all){if(o==k||o.getVisibility()!=VISIBLE||o.getWidth()==0)continue;xs.add(o.x*w);ys.add(o.y*h);}
        for(float x:xs)if(Math.abs(x-cx)<bx){bx=Math.abs(x-cx);guiaX=x;}
        for(float y:ys)if(Math.abs(y-cy)<by){by=Math.abs(y-cy);guiaY=y;}
        if(guiaX>=0)k.x=guiaX/w;
        if(guiaY>=0)k.y=guiaY/h;
    }
    private android.graphics.DashPathEffect guiaTrazo;
    private void dibujarGuias(Canvas c){
        if(dragging==null)return;
        float w=getWidth(),h=getHeight(),d=getResources().getDisplayMetrics().density;
        if(guiaTrazo==null)guiaTrazo=new android.graphics.DashPathEffect(new float[]{8*d,6*d},0);
        Paint p=paint;p.setStyle(Paint.Style.STROKE);
        // the screen's centre lines, faint; the ones held to, bright and dashed
        p.setStrokeWidth(1*d);p.setColor(0x40ffffff);c.drawLine(w/2,0,w/2,h,p);c.drawLine(0,h/2,w,h/2,p);
        p.setPathEffect(guiaTrazo);p.setStrokeWidth(1.6f*d);p.setColor(0xffffffff);
        if(guiaX>=0)c.drawLine(guiaX,0,guiaX,h,p);
        if(guiaY>=0)c.drawLine(0,guiaY,w,guiaY,p);
        p.setPathEffect(null);
        // the button's box with its centre lines
        Key k=dragging;float mx=k.getLeft()+k.getWidth()*.5f,my=k.getTop()+k.touchSize*.5f,r=Math.max(k.artSize*.5f,k.touchSize*.5f);
        p.setStrokeWidth(1.5f*d);p.setColor(0xffffffff);c.drawRect(mx-r,my-r,mx+r,my+r,p);
        p.setColor(0xa0ffffff);c.drawLine(mx-r,my,mx+r,my,p);c.drawLine(mx,my-r,mx,my+r,p);
        p.setStyle(Paint.Style.FILL);
    }
    private int cx,cy;
    private static ZaxMotorControls overlay(Activity a) {return a.findViewById(OVERLAY_TAG);}
    static boolean panelOwnsTouches(Activity activity) {
        ZaxMotorControls controls=overlay(activity);
        if(controls==null)return false;
        if(!controls.ready || !controls.isShown() || controls.editor!=null || controls.keyboard.showing() || cleanView(activity))return true;
        int flags=contextActions();
        return (flags & (ZaxWorldActions.DIALOG | 0x1f00))!=0 || (!huntMode() && (flags & ZaxWorldActions.TOWN)==0);
    }
    static boolean cleanView(Activity a){
        return a.getSharedPreferences("radial",0).getBoolean("cleanView",false);
    }
    static void syncVisibility(Activity a,boolean menuOpen){
        ZaxMotorControls controls=overlay(a);
        if(controls==null)return;
        // (162) with the port's keyboard up the controls stay, the gear alone (refresh): Zax wants it at hand
        // (0.2.0-beta 171, Zax: «que el botón del engranaje que da el menú no se bloquee ni con la función de ocultar
        // botones»; he was left at the game's first question with no button and no way back) with the buttons hidden
        // the controls stay, the gear alone (refresh)
        boolean hide=controls.editor==null && menuOpen;
        if((hide || controls.keyboard.showing()) && controls.getVisibility()==VISIBLE)controls.reset();
        controls.setVisibility(hide?View.INVISIBLE:View.VISIBLE);
        if(!hide)controls.refresh();
    }
    /** (162) The gear's place on screen while the keyboard is up (left, top, right, bottom in raw pixels), or null. */
    static int[] gearBox(Activity a){
        ZaxMotorControls v=overlay(a);
        if(v==null)return null;
        for(Key k:v.all){
            if(!k.id.equals("ajustes") || k.getVisibility()!=VISIBLE)continue;
            int[] at=new int[2];k.getLocationOnScreen(at);
            return new int[]{at[0],at[1],at[0]+k.getWidth(),at[1]+k.getHeight()};
        }
        return null;
    }
    public static float[] origenRadial(Activity a){
        ZaxMotorControls v=overlay(a);
        if(v==null || v.radial==null || v.radial.artSize<=0)return null;
        int[] at=new int[2];v.radial.getLocationOnScreen(at);
        return new float[]{at[0]+v.radial.getWidth()/2f,at[1]+v.radial.touchSize/2f};
    }
    public static String perfilActual(Activity a) {
        ZaxMotorControls v=overlay(a);
        return v==null?"{}":v.editor!=null?v.editOriginal:v.completeProfile();
    }
    public static void editarHud(Activity a){editarHud(a,null);}
    public static void editarHud(Activity a,String id){
        ZaxMotorControls v=overlay(a);if(v!=null)v.beginEdit(id);
    }
    public static void suspenderEntrada(Activity a){
        ZaxMotorControls v=overlay(a);if(v!=null)v.reset();
    }
    static void abrirTeclado(Activity a) {
        ZaxMotorControls v=overlay(a); if(v!=null)v.keyboard.manual();
    }
    static boolean volverTeclado(Activity a) {
        ZaxMotorControls v=overlay(a); return v!=null && v.keyboard.back();
    }
    public static boolean cerrarEditor(Activity a) {
        ZaxMotorControls v=overlay(a);
        if(v==null||v.editor==null)return false;
        // (0.0.5c review) back with a button chosen hides its panel first; with none chosen, it leaves without saving
        if(v.editor.panelShown()){v.selected=null;v.editor.target(-1,false);v.requestLayout();v.invalidate();return true;}
        v.finishEdit(false);return true;
    }
    private final ZaxTilt tilt=new ZaxTilt(getContext());
    private final Runnable check=new Runnable(){
        public void run(){
            if(!isAttachedToWindow())return;
            try{
                boolean next=huntMode();
                boolean panel=((ZaxJuego)getContext()).panelOriginalVisible();
                if(panel!=lowerVisible){lowerVisible=panel;positionStick();}
                ready=true;
                ZaxModKit.poll(getContext());
                ZaxRadial.applyAutoQuality(getContext());
                ZaxLang.engineSync();  // (0.4.65: the engine's own texts in the launcher's language, once it runs)
                ZaxRadial.learnAutoQuality(getContext(),hunt && editor==null);  // (0.4.40: the automatic level learns in hunts)
                tilt.follow(ZaxMotorControls.this);
                if(editor!=null){postDelayed(this,150);return;}
                pollMando();
                keyboard.update();
                if(hunt!=next){reset();hunt=next;refresh();}
                int nextFlags=world.poll();
                ZaxTouchBurst.white=(nextFlags&ZaxWorldActions.QUEST_BOARD)!=0;   // (0.4.60: the board's white flash)
                placeRankZone(nextFlags);
                if(nextFlags!=worldFlags){
                    if((nextFlags&ZaxWorldActions.CINEMATIC)!=0 && (worldFlags&ZaxWorldActions.CINEMATIC)==0)reset();
                    // (0.4.65) a menu opened under a finger on the stick: the stick lets it go (no ring, no move left held)
                    if(menuWorld(nextFlags) && !menuWorld(worldFlags) && motion.owner>=0){
                        motion.release();cx=cy=0;sprint.steer(0,0,0);positionStick();
                    }
                    worldFlags=nextFlags;refresh();submit();
                }
                int weapon=swordState.weapon(),drawn=swordState.drawn();
                if(weapon!=lastWeapon || drawn!=lastDrawn){
                    if(weapon!=lastWeapon){
                        clearPosture();combatInput.active(false);
                        for(Key k:all)if(k.mode==2)k.releasePointer();
                        setWeapon(weapon);
                    }
                    lastWeapon=weapon;lastDrawn=drawn;refresh();submit();
                }
                int oldStep=spiritStep;
                observeSpirit(swordState.action(),android.os.SystemClock.uptimeMillis());
                if(oldStep!=spiritStep)invalidateWeaponKeys();
                vivosAlDia(weapon,drawn);
                boolean monta=hunt && ZaxGsState.arma(montura,monturaNumeros) && montura.montado;
                if(monta!=montado){montado=monta;refresh();}
                if(hunt)updateTarget(targetLock(false));
                updateTargetKind();
                ZaxPackIcons.ready(getContext());
                if(modPoll++%10==0)pollMods();
                // (0.0.1) the wheel shows only what the hunter has: the pouch read again every so often (a few
                // numbers), so the wheel opens with what he has now. The item box, with its switch, is a long read for
                // the game (some eight frames of it): once as the hunt begins, every thirty seconds, and at each opening
                if(!hunt)baulPedido=false;
                else if(modPortWheel && !wheelOpen && modPoll%12==0){
                    ZaxMod.pouch();
                    if(ZaxMod.wheelBox(getContext()) && (!baulPedido || modPoll%600==0)){baulPedido=true;ZaxMod.box();}
                }
                // (0.4.57) the weapon tree is the Smithy's own screen: up when a class is chosen in «Crear arma»
                ZaxSmithyTree.poll((ZaxJuego)getContext(),false);  // (0.0.6: the layered gear's line and looks; no tree)
                // (0.0.2, Zax: «quiero el pad direccional aquí con el botón de confirmar y volver», «las crucetas de R L
                // falta», chose docs/propuestas option B) while the tree is up: the menus' pad, Confirmar, Volver and the two
                // page keys over it, all on the right; the keys are the game's own, which the Smithy reads (zax_smithy_tree.h Keys)
                boolean tree=ZaxSmithyTree.up();
                if(tree!=treeUp){treeUp=tree;refresh();}
                if(modPoll%4==0)pollHorn();
                checkPosture();
                updateItemZones();
                // (0.4.38) the touch screen's panel shown or not: the menus on the top screen answer the finger
                boxTouch.update(isShown() && editor==null ? nextFlags & 0x201f00 : 0);
                boxTouch.hints(isShown() && editor==null && !keyboard.showing() && (nextFlags&ZaxWorldActions.CINEMATIC)==0);
                if(hintPlace!=null)hintPlace.run();
            }catch(UnsatisfiedLinkError e){ready=false;}
            postDelayed(this,POLL_MS);
        }
    };
    /** How often the overlay asks the game for its context: prompts, weapon, lock-on and menu cursors. */
    private static final int POLL_MS=50;
    /** (0.2.0-beta 133, Zax: «siguen los tirones») What moves on the controls (the wheel, the item bar, a key's glow) is
     *  drawn at most 60 times a second: at every vsync, 120 on a 120 Hz screen, the window over the game took Android's
     *  RenderThread and the app's thread from the fast cores the game runs on. */
    private static final long FRAME_MS=16;
    public static void attach(Activity activity){
        if(activity.isFinishing())return;
        ZaxMotorControls overlay=new ZaxMotorControls(activity);
        overlay.setId(OVERLAY_TAG);
        activity.addContentView(overlay,new android.view.ViewGroup.LayoutParams(-1,-1));
        syncVisibility(activity,false);
        ZaxDeviceSettings.attach(activity);
        ZaxMandos.enviar(activity);  // (0.2.0-beta 96: the controllers' table and calibration, from the start)
    }
    public static void aplicarPerfil(Activity activity, String perfilJson) {
        ZaxMotorControls overlay=activity.findViewById(OVERLAY_TAG);
        if (overlay==null || overlay.editor!=null || perfilJson==null) return;
        try {
            overlay.layout=new JSONObject(perfilJson);
            overlay.applyLayout();
        } catch (org.json.JSONException ignored) {}
    }
    private float aspectoAhora=ZaxFormato.ASPECTO_BASE;
    private static String sinAspecto(String json){
        try{JSONObject o=new JSONObject(json);o.remove("aspecto");return o.toString();}catch(Exception e){return json;}
    }
    private ZaxMotorControls(Activity a){
        super(a);
        keyboard=new ZaxGameKeyboard((ZaxJuego)a);
        setMotionEventSplittingEnabled(true);
        setClickable(false);
        aspectoAhora=ZaxFormato.aspecto(a);
        try{
            String guardado=a.getSharedPreferences("val_habar",0).getString("perfilControles","{}");
            layout=new JSONObject(guardado);
            // (ZaxFormato) the base's buttons as an older version put them (no shape kept): Zax's phone's
            if(!layout.has("aspecto")){
                org.json.JSONObject base=ZaxBaseDeFabrica.leer(a).optJSONObject("prefs");
                base=base==null?null:base.optJSONObject("val_habar");
                base=base==null?null:base.optJSONObject("perfilControles");
                if(base!=null && sinAspecto(base.optString("v")).equals(sinAspecto(guardado)))layout.put("aspecto",(double)ZaxFormato.ASPECTO_BASE);
            }
        }catch(Exception ignored){}
        for (String n : new String[]{"ataque_basico","carga","impulso","evasion_superior","evasion_inferior",
                "envainar","rodar","mira_libre","mira_fijada","correr","correr_flechas"}) {
            loadSprite(a, "gran-espada/Materiales/", n);
        }
        for (String n : new String[]{"confirmar","volver","ajustes","interact","talk","gather","carve","honey","mushroom","mine","bugnet","use","casa","ascendente","guardia","horizontal","candado","saltar","reanudar","rueda","mapa","mundo","dialogo-rapido","materiales","capas","subir","bajar","izquierda","derecha","municion","pagina","pagina-izquierda","pagina-derecha"}) {
            loadSprite(a, "gran-espada/portada/", "zax-gs-" + n);
        }
        for(String n:new String[]{"ataque_basico","carga","explosion","impulso","evasion_superior","evasion_inferior",
                "envainar","agacharse","rodar","mira_libre","mira_fijada","patada","sujetarse","senal","objetivo"}){
            try(InputStream in=a.getAssets().open("gran-espada/combate/"+n+".png")){
                images.put("combat_"+n,BitmapFactory.decodeStream(in));
            }catch(java.io.IOException e){throw new IllegalStateException("Falta el botón de combate "+n,e);}
        }
        // (142, Zax: «agrega ese botón: se puede saltar siempre y cuando esté la guardada y el cazador corra») the dive,
        // the posture button's third face: the port's own MH4U icon (armas/14/dive.png)
        try(InputStream in=a.getAssets().open("armas/14/dive.png")){
            images.put("combat_lanzarse",BitmapFactory.decodeStream(in));
        }catch(java.io.IOException e){android.util.Log.w("ZaxHUD","Falta el icono de Lanzarse",e);}
        // (148) the bow's step back, the posture button's face with the bow out and the stick let be (armas/10/backstep.png)
        try(InputStream in=a.getAssets().open("armas/10/backstep.png")){
            images.put("combat_paso_atras",BitmapFactory.decodeStream(in));
        }catch(java.io.IOException e){android.util.Log.w("ZaxHUD","Falta el icono de Paso atrás",e);}
        gameSurface=new ZaxGameSurfaceRelay(a,org.libsdl.app.SDLActivity::getContentView,new ZaxGameSurfaceRelay.Camera(){
            public boolean owns(float x,float y){
                if(!ready || editor!=null)return false;
                if(onMap(x/getWidth(),y/getHeight())){
                    // (0.4.38) the game's own touch (its map, its questions, the touch screen's panel): the port's
                    // touch effect where the finger went, as on the menus it chooses in itself
                    ZaxTouchBurst.emit(gameSurface,x,y,getResources().getDisplayMetrics().density*22f);
                    return false;
                }
                return (worldFlags&ZaxWorldActions.CINEMATIC)==0 && canTurnHere(x/getWidth(),y/getHeight());
            }
            public float slop(){return cameraSlop*getResources().getDisplayMetrics().density;}
            public void drag(float dx,float dy){
                // (0.0.7a, Zax: «sube un poco la sensibilidad de la cámara cuando mueves al personaje en las misiones»)
                // in a quest with the hunter moving, the drag turns the camera a quarter more
                final float mas=moving() && (worldFlags&ZaxWorldActions.TOWN)==0?1.25f:1f;
                turnCamera(dx/getWidth()*180f*cameraX/100f*mas,-dy/getHeight()*90f*cameraY/100f*mas);
            }
        });
        addView(gameSurface);
        moveArea=new View(a){
            @Override public boolean onTouchEvent(MotionEvent e){return moveFinger(e);}
        };
        moveArea.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        addView(moveArea);
        swordState=new ZaxGsState((ZaxJuego)a);
        combatInput=new ZaxGsInput(new ZaxGsInput.Motor(){
            public void snapshot(int bits,int x,int y,boolean cancelled){
                if(ready)ZaxMotorControls.snapshot(bits|otherButtons,x,y,hunt,cancelled);
            }
            public int target(boolean toggle){return targetLock(toggle);}
            public void later(Runnable task,long ms){postDelayed(task,ms);}
        });
        for(String name:new String[]{"joystick_base","joystick_cursor"}){
            try(InputStream in=a.getAssets().open("gran-espada/Materiales/"+name+".png")){
                images.put("gs_"+name,BitmapFactory.decodeStream(in));
            }catch(java.io.IOException ex){android.util.Log.w("ZaxGS","Falta "+name,ex);}
        }
        joystick=key("stick","Mover","joystick_base",0,.195f,.745f,.134f,0);
        key("confirmar","Confirmar","zax-gs-confirmar",A,.82f,.66f,.14f,1);
        key("volver","Volver","zax-gs-volver",B,.92f,.83f,.12f,1);
        key("ataque","Ataque","ataque_basico",X,.8325f,.78f,.1742f,2);
        key("impulso","Tajo ascendente","zax-gs-ascendente",X|A,.8325f,.584f,.10f,2);
        key("superior","Tajo horizontal","evasion_superior",A,.7575f,.693f,.10f,2);
        key("inferior","Guardia","evasion_inferior",R,.7575f,.877f,.10f,2);
        // (0.2.0-beta 99, Zax: «integrar el botón de sujetarse cuando montas al monstruo… con un icono como nuestros otros
        // botones», docs/propuestas/2026-11-29-sujetarse-final.png) holding on while riding a monster is the game's R. It
        // takes Guardia's place, which is empty while the weapon is sheathed (and a hunter rides with it sheathed). The
        // (129) shown only while the hunter rides a monster: the game's own pw->mEmRideFlag (zax_vivos.h, WORK_RIDE).
        sujetarse=key("sujetarse","Sujetarse","combat_sujetarse",R,.7575f,.877f,.10f,2);
        key("envainar","Envainar","envainar",Y,.904f,.693f,.1111f,2);
        posture=key("rodar","Agacharse","rodar",B,.904f,.877f,.1111f,2);
        target=key("fijar","Fijar monstruo","zax-fijar",NO_INPUT,.78f,.37f,.105f,2);
        key("ajustes","Ajustes del juego","zax-gs-ajustes",NO_INPUT,.07f,.12f,.09f,0);
        key("cinematica","Saltar cinemática","zax-gs-saltar",NO_INPUT,.91f,.18f,.105f,0);
        key("casa","Menú del juego","zax-gs-casa",START,.07f,.92f,.095f,0);
        runKey=key("carrera","Correr","correr",NO_INPUT,.195f,.43f,.11f,2);
        // (0.4.40) in places free for every weapon (the four slots are the same for all) and in the town's top row
        kick=key("patada","Patada","combat_patada",NO_INPUT,.665f,.62f,.10f,2);
        // (0.2.0-beta, Zax: «extraigas la función como iconos de esos sin depender de la pantalla inferior… mover dentro
        // del HUD») the quest's Signal and target camera, the touch screen's panels, as buttons of ours in the hunt
        senal=key("senal","Señal","combat_senal",NO_INPUT,.60f,.90f,.085f,2);
        objetivo=key("objetivo","Cámara de objetivo","combat_objetivo",NO_INPUT,.665f,.37f,.085f,2);
        // (0.2.0-beta, Zax: «para los iconos utiliza los que te di mediante texturas del xx y mh4u») their pictures and the
        // lock-on's from the player's own MH4U pack on the phone, when it is there (ZaxPackIcons; never in the APK)
        ZaxPackIcons.watch(this);
        wheel=key("rueda","Rueda de objetos","zax-gs-rueda",L,.915f,.47f,.10f,2);
        townMap=key("mapa","Mapa del pueblo","zax-gs-mapa",L,.175f,.13f,.09f,1);
        worldMap=key("mundo","Mapa del mundo","zax-gs-mundo",X,.265f,.13f,.09f,1);
        // (0.4.44) to the left of Confirmar and Volver, which a conversation shows
        fastTalk=key("dialogo","Diálogo rápido","zax-gs-dialogo-rapido",NO_INPUT,.695f,.80f,.10f,1);
        portWheel=key("ruedaport","Rueda de objetos","zax-gs-rueda",NO_INPUT,.915f,.47f,.10f,2);
        // (0.2.0-beta) over the item wheel's place, which the sheets gave it: the wheel may be there
        ammo=key("municion","Munición y revestimientos","zax-gs-municion",L,.915f,.33f,.10f,2);
        exchangeKey=key("materiales","Materiales raros","zax-gs-materiales",NO_INPUT,.355f,.13f,.09f,1);
        layeredKey=key("capas","Armadura superpuesta","zax-gs-capas",NO_INPUT,.535f,.13f,.09f,1);
        // (0.4.60, Zax: «más 2 botones de subir y bajar que solo aparezcan aquí… para poder seleccionar misiones») only on
        // the quest counter's board: the pad's up and down, held as long as the finger is on them
        // (0.2.0-beta, Zax: «la flecha arriba es X y la flecha abajo es B cuando nos encontramos con la encargada») the
        // counter's two arrows are the game's X and B there, not the pad's up and down
        // (0.2.0-beta, candidate 95, Zax: «la cazadora solo botón arriba pero con el icono de voltear página; su botón
        // abajo queda descartado») one key there: the upper one, the game's X (it turns the board's page), with a page
        // being turned for its picture. The lower one (B, which Volver already is) is gone; a layout that kept a place for
        // it («misionbaja») simply has no key to give it to.
        questUp=key("misionsube","Pasar página en el puesto de misión","zax-gs-pagina",X,.845f,.28f,.10f,1);
        // (0.2.0-beta, Zax: «el baúl no nos permite seleccionar, añade pad direccional encima de check y volver»; «al decir
        // pad me refiero arriba abajo izquierda derecha… de la encargada es X, B») the cursor of the game's menus by hand:
        // the pad's four directions over Confirmar and Volver, held as long as the finger is on them, wherever a menu of
        // the game has the controls (the box, the game's own menu, the title's); on the quest counter's board its two
        // arrows stand instead
        // (their place is padPlace's, worked out from Confirmar and Volver; these numbers only stand if those two are missing)
        padUp=key("padsube","Arriba en los menús","zax-gs-subir",UP,.853f,.394f,.10f,1);
        padDown=key("padbaja","Abajo en los menús","zax-gs-bajar",DOWN,.853f,.606f,.10f,1);
        padLeft=key("padizquierda","Izquierda en los menús","zax-gs-izquierda",LEFT,.805f,.50f,.10f,1);
        padRight=key("padderecha","Derecha en los menús","zax-gs-derecha",RIGHT,.901f,.50f,.10f,1);
        // (0.2.0-beta, candidate 95, Zax: «en el cofre agregar flecha derecha R, flecha izquierda L») the item box's pages:
        // two more arrows without a border, a pair of points each so they are not taken for the pad's, at the pad's
        // upper corners (where a controller's shoulder buttons would be): the left one is L, the right one R. Only while
        // the box's grid is on the screen (the engine's 0x200).
        boxLeft=key("baulizquierda","Página anterior del baúl","zax-gs-pagina-izquierda",L,.805f,.394f,.085f,1);
        boxRight=key("baulderecha","Página siguiente del baúl","zax-gs-pagina-derecha",R,.901f,.394f,.085f,1);
        // (0.2.0-beta, candidate 96, Zax approved docs/propuestas/2026-11-29-tipo-de-control-*.png) «Clásico 3DS»: the
        // console's buttons in their usual places, always the same (mode 3: shown only with that type, or a Custom
        // profile born from it). Their letters are drawn: the one place, with the lab's picker, where the port shows them.
        float[][] cl={{.08f,.30f,.11f},{.92f,.30f,.11f},{.205f,.30f,.09f},{.795f,.30f,.09f},
                      {.935f,.62f,.10f},{.87f,.765f,.10f},{.87f,.475f,.10f},{.805f,.62f,.10f},
                      {.565f,.935f,.07f},{.435f,.935f,.07f},
                      {.345f,.70f,.085f},{.345f,.90f,.085f},{.30f,.80f,.085f},{.39f,.80f,.085f},{.705f,.42f,.09f}};
        String[] clId={"c_l","c_r","c_zl","c_zr","c_a","c_b","c_x","c_y","c_start","c_select","c_arriba","c_abajo","c_izquierda","c_derecha","c_palancac"};
        String[] clLetra={"L","R","ZL","ZR","A","B","X","Y","START","SELECT","▲","▼","◀","▶","C"};
        int[] clMask={L,R,ZaxTipoControl.ZL,ZaxTipoControl.ZR,A,B,X,Y,START,ZaxTipoControl.SELECT,UP,DOWN,LEFT,RIGHT,NO_INPUT};
        for(int i=0;i<clId.length;i++){
            Key k=key(clId[i],i==14?"Palanca C":"Botón "+clLetra[i]+" de la consola",null,clMask[i],cl[i][0],cl[i][1],cl[i][2],3);
            k.letra=clLetra[i];clasicas.add(k);
        }
        boxTouch=new ZaxBoxTouch(this,()->isShown() && editor==null && !keyboard.showing() ? contextActions() & 0x201f00 : 0,
                button->{boxKey=button;submit();});
        boardArea=new View(a){
            @Override public boolean onTouchEvent(MotionEvent e){
                if(editor!=null || keyboard.showing())return false;
                // (0.0.5c, Zax: «donde haya símbolos… hace un botón») a touch on one of the game's button hints («START
                // Cámara», «X Ordenar»…) is that button, held while the finger is down
                int action=e.getActionMasked();
                if(action==MotionEvent.ACTION_DOWN){
                    int hint=boxTouch.hintAt(e.getX(),e.getY());
                    if(hint!=0){
                        hintHeld=hint;hintSince=android.os.SystemClock.uptimeMillis();boxKey=hint;submit();
                        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                        ZaxTouchBurst.emit(this,e.getX(),e.getY(),Math.max(getResources().getDisplayMetrics().density*22f,getHeight()*.055f));
                        return true;
                    }
                }
                if(hintHeld!=0){
                    if(action==MotionEvent.ACTION_UP || action==MotionEvent.ACTION_CANCEL){
                        final int held=hintHeld;hintHeld=0;
                        long left=Math.max(0,70-(android.os.SystemClock.uptimeMillis()-hintSince));
                        postDelayed(()->{if(boxKey==held){boxKey=0;submit();}},left);
                    }
                    return true;
                }
                // (0.0.5c, found on Zax's phone: the item box's «Cámara» over its list) a piece of the game's touch screen
                // brought to the main one keeps its finger: the game's touch, not the list under it
                if(action==MotionEvent.ACTION_DOWN && getWidth()>0 && getHeight()>0){
                    boolean piece=false;
                    try{piece=onPiece(e.getX()/getWidth(),e.getY()/getHeight());}catch(UnsatisfiedLinkError old){}
                    if(piece)return false;
                }
                // With the lower screen shown its panel keeps the finger (the game's own touch screen); the rest of the
                // picture is the top screen, whose menus (the game's list, its boxes, its questions) are still drawn
                // there and answer the finger as without the panel (0.4.38: they answered nothing).
                if(lowerVisible && e.getActionMasked()==MotionEvent.ACTION_DOWN && getWidth()>0 && getHeight()>0 &&
                   onLowerPanel(e.getX()/getWidth(),e.getY()/getHeight()) && !boxTouch.wants(e.getX(),e.getY()))return false;
                return boxTouch.touch(e);
            }
        };
        boardArea.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        addView(boardArea);
        // (0.0.6 prueba 364, Zax at the Smithy, circling «X Ver pantalla / Y Habilidades»: «agrégales iconos, una X arriba
        // de esa X y una Y debajo, que solo aparezca cuando eso aparezca») two keys of the port beside the game's own
        // hint, only while the game shows it: the X just above its X line, the Y just under its Y line; a touch is
        // that button of the game, held while the finger is down
        hintKeys=new View(a){
            private final android.graphics.Paint fill=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG),
                ring=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG),
                text=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            private final android.graphics.RectF[] at={new android.graphics.RectF(),new android.graphics.RectF()};
            private final boolean[] on=new boolean[2];
            private final int[] masks={ZaxMotorControls.X,ZaxMotorControls.Y};
            private int held=-1;
            {fill.setColor(0xCC101010);ring.setStyle(android.graphics.Paint.Style.STROKE);ring.setColor(0xE6FFFFFF);
             text.setColor(0xFFFFFFFF);text.setTextAlign(android.graphics.Paint.Align.CENTER);text.setFakeBoldText(true);
             hintPlace=this::place;}
            void place(){
                boolean any=false;
                float d=getResources().getDisplayMetrics().density;
                for(int k=0;k<2;k++){
                    float[] r=boxTouch==null || editor!=null?null:boxTouch.hintRect(masks[k]);
                    on[k]=r!=null;
                    if(r==null)continue;
                    any=true;
                    float size=Math.max(34*d,(r[3]-r[1])*1.7f),cx=r[0]+(r[3]-r[1])*.5f;
                    float cy=k==0?r[1]-size*.55f:r[3]+size*.55f;
                    at[k].set(cx-size/2,cy-size/2,cx+size/2,cy+size/2);
                }
                setVisibility(any?VISIBLE:GONE);
                invalidate();
            }
            @Override protected void onDraw(android.graphics.Canvas c){
                for(int k=0;k<2;k++){
                    if(!on[k])continue;
                    android.graphics.RectF r=at[k];
                    float rad=r.width()/2;
                    fill.setColor(held==k?0xF0303030:0xCC101010);
                    c.drawCircle(r.centerX(),r.centerY(),rad,fill);
                    ring.setStrokeWidth(Math.max(1.5f,rad*.08f));
                    c.drawCircle(r.centerX(),r.centerY(),rad-ring.getStrokeWidth(),ring);
                    text.setTextSize(rad*1.05f);
                    c.drawText(k==0?"X":"Y",r.centerX(),r.centerY()-(text.ascent()+text.descent())/2,text);
                }
            }
            @Override public boolean onTouchEvent(MotionEvent e){
                int action=e.getActionMasked();
                if(action==MotionEvent.ACTION_DOWN){
                    for(int k=0;k<2;k++){
                        if(!on[k])continue;
                        android.graphics.RectF r=at[k];
                        float grow=r.width()*.25f;
                        if(e.getX()<r.left-grow || e.getX()>r.right+grow || e.getY()<r.top-grow || e.getY()>r.bottom+grow)continue;
                        held=k;hintSince=android.os.SystemClock.uptimeMillis();boxKey=masks[k];submit();
                        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                        ZaxTouchBurst.emit(this,r.centerX(),r.centerY(),r.width()*.7f);
                        invalidate();
                        return true;
                    }
                    return false;
                }
                if(held<0)return false;
                if(action==MotionEvent.ACTION_UP || action==MotionEvent.ACTION_CANCEL){
                    final int mask=masks[held];held=-1;invalidate();
                    long left=Math.max(0,90-(android.os.SystemClock.uptimeMillis()-hintSince));
                    postDelayed(()->{if(boxKey==mask){boxKey=0;submit();}},left);
                }
                return true;
            }
        };
        hintKeys.setVisibility(GONE);
        hintKeys.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        addView(hintKeys);
        // (0.0.6, Zax: «el touch de la herrería no funciona») a tap the board's look kept and then found to be the game's
        // goes on to the game's surface, as if it had never been kept (from the board's view to the relay's)
        boxTouch.toGame=ev->{
            if(gameSurface==null)return;
            android.graphics.Matrix from=new android.graphics.Matrix(),to=new android.graphics.Matrix(),back=new android.graphics.Matrix();
            ZaxGameSurfaceRelay.toRoot(boardArea,from);ZaxGameSurfaceRelay.toRoot(gameSurface,to);
            if(!to.invert(back))return;
            back.preConcat(from);
            MotionEvent mapped=MotionEvent.obtain(ev);mapped.transform(back);
            gameSurface.dispatchTouchEvent(mapped);mapped.recycle();
        };
        // (0.4.60, Zax circled it) the quest counter's rank's switch, «X Bajo» / «X Alto» beside the board's heading: a tap
        // is the game's X there, with the board's white flash
        rankZone=new View(a){
            @Override public boolean onTouchEvent(MotionEvent e){
                if(editor!=null)return false;
                int action=e.getActionMasked();
                if(action==MotionEvent.ACTION_DOWN)return true;
                if(action==MotionEvent.ACTION_UP && e.getX()>=0 && e.getY()>=0 && e.getX()<getWidth() && e.getY()<getHeight()){
                    pulseRank();
                    ZaxTouchBurst.emit(this,e.getX(),e.getY(),getResources().getDisplayMetrics().density*22f);
                    performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                }
                return action!=MotionEvent.ACTION_CANCEL;
            }
        };
        rankZone.setContentDescription("Cambiar el rango de las misiones");
        rankZone.setVisibility(GONE);
        addView(rankZone,new LayoutParams(1,1));
        for(int side=-1;side<=1;side++){
            ItemZone zone=new ItemZone(a,side);
            itemZones.add(zone);addView(zone,new LayoutParams(1,1));
        }
        applyLayout();
        aplicarTipo();  // (0.2.0-beta 96: the type of controls chosen, and a Custom profile's lab buttons)
        ZaxEstiloBotones.aplicar(a,images,estiloBase);  // (135: the buttons' style the player loaded, ZaxEstiloBotones)
        ZaxHudMods.attach(a,images,()->{for(Key key:all)key.invalidate();});
    }
    private void setWeapon(int id){
        spiritStep=0;spiritFrom=-1;
        images.keySet().removeIf(key->key.startsWith("weapon_"));
        weaponProfile=ZaxWeaponProfile.forWeapon(id);
        if(weaponProfile==null)return;
        cargarArma();
    }
    /** The live buttons' pictures of the weapon in hand, and the player's style over them (142: ZaxEstiloBotones). */
    private void cargarArma(){
        images.keySet().removeIf(key->key.startsWith("weapon_"));
        if(weaponProfile==null)return;
        BitmapFactory.Options options=new BitmapFactory.Options();
        options.inSampleSize=2;
        String directory="armas/"+weaponProfile.directory+"/";
        String[] files;
        try{files=getContext().getAssets().list(directory.substring(0,directory.length()-1));}
        catch(java.io.IOException e){android.util.Log.e("ZaxHUD",directory,e);return;}
        if(files==null)return;
        for(String file:files){
            if(!file.endsWith(".png"))continue;
            String icon=file.substring(0,file.length()-4);
            try(InputStream in=getContext().getAssets().open(directory+file)){
                images.put("weapon_"+icon,BitmapFactory.decodeStream(in,null,options));
            }catch(java.io.IOException e){android.util.Log.e("ZaxHUD",icon,e);}
        }
        ZaxEstiloBotones.aplicarArma(getContext(),images,weaponProfile.directory);
    }
    private void loadSprite(Activity activity, String directory, String name) {
        try (InputStream in = activity.getAssets().open(directory + name + ".png")) {
            images.put(name, BitmapFactory.decodeStream(in));
        } catch (java.io.IOException missing) {
            android.util.Log.e("ZaxHUD", "Falta el pictograma " + name, missing);
        }
    }
    private void applyLayout(){
        reset();
        JSONObject settings=layout.optJSONObject("joystick");
        configurarPalanca(settings);
        if(settings==null)settings=new JSONObject();
        configurarCarrera(settings);
        cameraX=Math.round(setting(settings,"camaraX",100,25,300));
        cameraY=Math.round(setting(settings,"camaraY",100,25,300));
        cameraSlop=Math.round(setting(settings,"camaraZona",5,0,24));
        for(Key k:all)k.readPosition();
        refresh();
    }
    /** (171, Zax: «este es nuevo joystick, nada de residuos del otro; cuando se ponga el otro se restablece el otro,
     *  cuando se pone este se restablece a este») The run by the type in use: Zax Control's as its settings say (the
     *  stick's pull, its key, its lock); a console base's always its own lock key, whatever Zax Control's settings. */
    /** (171, Zax, 6-12: «al correr el joystick se va a otro lugar; este joystick de 3DS funciona diferente al del port,
     *  su bloqueo de velocidad etc. es diferente, no comparte») The stick by the type in use: Zax Control's as its
     *  settings say (fixed, floating or hybrid, its dead zone); a console base's stays where it is drawn, always fixed,
     *  with its own dead zone, whatever Zax Control's stick is set to. */
    private void configurarPalanca(JSONObject settings){
        if(baseActiva==ZaxTipoControl.BASE_CLASICO)motion.configure("fijo",12);
        else motion.configure(settings==null?"fijo":settings.optString("modo","fijo"),settings==null?12:settings.optInt("zonaMuerta",12));
    }
    private void configurarCarrera(JSONObject settings){
        if(settings==null)settings=new JSONObject();
        if(baseActiva==ZaxTipoControl.BASE_CLASICO)sprint.configure("boton",true,80,96);
        else sprint.configure(settings.optString("carreraModo","mixto"),settings.optBoolean("carreraEnganche",true),
                              settings.optInt("carreraUmbral",80),settings.optInt("engancheUmbral",96));
    }
    private String completeProfile(){
        try {
            JSONObject copy=new JSONObject(layout.toString());
            copy.put("aspecto",(double)aspectoAhora);  // (ZaxFormato: the places below are this screen's)
            for(Key k:all){
                JSONObject piece=copy.optJSONObject(k.posId());
                if(piece==null){piece=new JSONObject();copy.put(k.posId(),piece);}
                piece.put("x",(double)k.x).put("y",(double)k.y).put("s",k.scale).put("o",k.opacity).put("toque",k.touchPercent);
            }
            if(editor!=null){copy.put("hudEscala",todosEscala);copy.put("hudOpacidad",todosOpacidad);}
            JSONObject stick=copy.optJSONObject("joystick");
            if(stick==null){stick=new JSONObject();copy.put("joystick",stick);}
            // (171: a console base's stick is fixed by itself: Zax Control's mode and dead zone stay as they were)
            if(baseActiva!=ZaxTipoControl.BASE_CLASICO)stick.put("modo",motion.mode).put("zonaMuerta",motion.deadZone);
            return copy.toString();
        } catch(org.json.JSONException e){throw new IllegalStateException(e);}
    }
    /** (0.2.0-beta) «Señal» or «Cámara de objetivo» pressed: the tap goes to the game; without a Signal panel in the
     *  player's touch-screen layout, a line says where to add it. */
    private long senalAviso;
    private void panelKey(Key k){
        boolean done;
        try{done=panelTap(k==objetivo?1:0);}catch(UnsatisfiedLinkError older){done=true;}
        if(!done && k==senal && android.os.SystemClock.uptimeMillis()-senalAviso>4000){
            senalAviso=android.os.SystemClock.uptimeMillis();
            android.widget.Toast.makeText(getContext(),ZaxLang.t("Añade el panel Señal a la pantalla táctil del juego (Menú › Personalizar paneles) para usar este botón"),
                android.widget.Toast.LENGTH_LONG).show();
        }
    }
    private Key key(String id,String label,String art,int mask,float x,float y,float diameter,int mode){
        Key k=new Key(id,label,art,mask,x,y,diameter,mode);
        all.add(k);addView(k);return k;
    }
    /** (0.2.0-beta, Zax: «añade pad direccional encima de check y volver») Where a key of the menus' pad goes while the
     *  player has not placed it: over Confirmar and Volver wherever the player's own layout has them, centred between
     *  the two, its lower arrow a gap above the higher of them, the four at the same distance on the screen (a cross,
     *  whatever the screen's shape). Null for any other key. */
    private float[] padPlace(String id){
        int which=id.equals("padsube")?0:id.equals("padbaja")?1:id.equals("padizquierda")?2:id.equals("padderecha")?3
                :id.equals("baulizquierda")?4:id.equals("baulderecha")?5:-1;
        if(which<0)return null;
        Key ok=null,back=null;
        for(Key k:all){if(k.id.equals("confirmar"))ok=k;else if(k.id.equals("volver"))back=k;}
        if(ok==null || back==null)return null;
        final float arrow=.10f,step=.106f,gap=.04f;  // (of the screen's height: an arrow, centre to arrow, to the keys below)
        float w=getWidth(),h=getHeight();
        if(!(w>0 && h>0)){
            android.util.DisplayMetrics m=getResources().getDisplayMetrics();
            w=Math.max(m.widthPixels,m.heightPixels);h=Math.min(m.widthPixels,m.heightPixels);
        }
        float ratio=h>0 && w>h?w/h:16f/9f;
        float top=Math.min(ok.y-ok.diameter*.5f,back.y-back.diameter*.5f);
        float cy=Math.max(step+arrow*.5f+.01f,top-gap-arrow*.5f-step);
        float reach=(step+arrow*.5f)/ratio;
        float cx=Math.max(reach+.004f,Math.min(1-reach-.004f,(ok.x+back.x)*.5f));
        switch(which){
            case 0:return new float[]{cx,cy-step};
            case 1:return new float[]{cx,cy+step};
            case 2:return new float[]{cx-step/ratio,cy};
            case 3:return new float[]{cx+step/ratio,cy};
            // (the box's pages: the cross's two upper corners)
            case 4:return new float[]{cx-step/ratio,cy-step};
            default:return new float[]{cx+step/ratio,cy-step};
        }
    }
    private void updatePosture(){
        posture.setContentDescription(lanzarse()?"Lanzarse":pasoAtrasArco()?"Paso atrás":moving()?"Rodar":"Agacharse");
        posture.invalidate();
    }
    private long crouchDeadline;
    private int postureKey, postureGeneration;
    private void clearPosture(){crouchDeadline=0;postureKey=0;postureGeneration++;}
    /** (0.4.60) The game's X for a moment (the quest counter's rank's switch). */
    private void pulseRank(){
        int ticket=++pulseGeneration;
        pulseBits=X;submit();
        postDelayed(()->{if(ticket==pulseGeneration){pulseBits=0;submit();}},90);
    }
    /** (0.4.60) Over the rank's switch of the board's levels' page, where the game draws it on the top screen (its 400 by
     *  240: «X Bajo» right of the heading, about 116 to 190 across and 36 to 62 down), only while that page is up. */
    private void placeRankZone(int flags){
        if(rankZone==null)return;
        int[] area=(flags&ZaxWorldActions.QUEST_LEVELS)!=0 && (flags&ZaxWorldActions.PROMPT)==0 && editor==null?ZaxMenuPlaces.area():null;
        if(area==null){if(rankZone.getVisibility()!=GONE)rankZone.setVisibility(GONE);return;}
        float kx=area[0]/1000f,ky=area[1]/1000f;
        int left=Math.round(area[2]+116*kx),top=Math.round(area[3]+36*ky);
        int width=Math.max(1,Math.round(74*kx)),height=Math.max(1,Math.round(26*ky));
        LayoutParams lp=(LayoutParams)rankZone.getLayoutParams();
        if(lp.width!=width || lp.height!=height || rankZone.getX()!=left || rankZone.getY()!=top){
            lp.width=width;lp.height=height;rankZone.setLayoutParams(lp);
            rankZone.setX(left);rankZone.setY(top);
        }
        if(rankZone.getVisibility()!=VISIBLE)rankZone.setVisibility(VISIBLE);
    }
    private void pulsePosture(int key){
        int ticket=++postureGeneration;
        postureKey=key;submit();
        postDelayed(()->{if(ticket==postureGeneration){postureKey=0;submit();}},85);
    }
    /** (148, «Paso atrás del arco») the bow out, the stick let be and the switch on: the posture button steps back. */
    private boolean pasoAtrasArco(){
        return hunt && lastDrawn==1 && lastWeapon==10 && !moving() && (worldFlags&ZaxWorldActions.SHEATHED)==0
            && images.containsKey("combat_paso_atras") && bowBackstep(getContext());
    }
    /** The circle pad pushed toward the hunter's back (the engine's angle off the camera's look) and, a moment after,
     *  the evade: the game rolls him backward; the engine turns him back to his aim as the roll ends. */
    private int backX,backY;private long backUntil;
    private boolean pasoAtras(){
        int dir=ZaxMod.pasoAtras();
        if(dir<0)return false;
        double rad=dir*Math.PI*2/65536.0;
        backX=(int)Math.round(-Math.sin(rad)*156);backY=(int)Math.round(Math.cos(rad)*156);
        backUntil=android.os.SystemClock.uptimeMillis()+260;
        submit();
        postDelayed(()->pulsePosture(B),45);
        postDelayed(this::submit,280);
        return true;
    }
    private void requestPosture(){
        clearPosture();
        if(pasoAtrasArco() && pasoAtras())return;
        if(!moving() && hunt && lastDrawn==1 && (worldFlags&ZaxWorldActions.SHEATHED)==0){
            crouchDeadline=android.os.SystemClock.uptimeMillis()+2200;
            pulsePosture(Y);
        }else pulsePosture(B);
    }
    private void checkPosture(){
        if(crouchDeadline==0)return;
        if(!hunt || editor!=null || moving() || (worldFlags&(ZaxWorldActions.CINEMATIC|ZaxWorldActions.DIALOG))!=0 ||
                android.os.SystemClock.uptimeMillis()>crouchDeadline){clearPosture();submit();return;}
        if(postureKey==0 && (lastDrawn==0 || (worldFlags&ZaxWorldActions.SHEATHED)!=0)){
            crouchDeadline=0;pulsePosture(B);
        }
    }
    /** (0.0.5c) The pause's key: START takes the game's pause away; if it is still paused a little later, A, then B. */
    private void resume(int step){
        try{resumeGame(step);}catch(UnsatisfiedLinkError oldRuntime){return;}
        if(step<2)postDelayed(()->{if((worldFlags&ZaxWorldActions.PAUSED)!=0)resume(step+1);},550);
    }
    private void refresh(){
        boolean combat=editor!=null && selected!=null && selected.mode!=0?selected.mode==2:
                       hunt && (editor!=null || (worldFlags&ZaxWorldActions.DIALOG)==0);
        boolean sheathed=(worldFlags&ZaxWorldActions.SHEATHED)!=0 || (hunt && lastDrawn==0);
        boolean field=combat && (worldFlags&(ZaxWorldActions.TOWN|ZaxWorldActions.DIALOG|ZaxWorldActions.CINEMATIC|0x1f00))==0;
        // The hunter also runs with R in the village and the gathering hall, so the same control is offered there.
        boolean lobby=!hunt && (worldFlags&ZaxWorldActions.TOWN)!=0 &&
                      (worldFlags&(ZaxWorldActions.DIALOG|ZaxWorldActions.CINEMATIC|0x201f00))==0;
        // (0.0.6, Zax's phone: the run key over «¿Quieres guardar tu progreso?» at the end of the hunt) never over one of the
        // game's yes / no questions, a talk that asks, a loading, the pause or the start's screens
        boolean asks=(worldFlags&(ZaxWorldActions.PROMPT|ZaxWorldActions.ASKS|ZaxWorldActions.LOADING|ZaxWorldActions.PAUSED|
                                  ZaxWorldActions.FRONT|ZaxWorldActions.PLATES))!=0;
        sprint.eligible(editor==null && !asks && (worldFlags&ZaxWorldActions.CINEMATIC)==0 && ((field && sheathed) || lobby));
        // (0.4.60) the quest counter's board is up, and not under the game's yes / no
        boolean boardKeys=(worldFlags&ZaxWorldActions.QUEST_BOARD)!=0 && (worldFlags&ZaxWorldActions.PROMPT)==0;
        boolean boardEdit=editor!=null && selected==questUp;
        boolean clean=editor==null && getContext() instanceof Activity && cleanView((Activity)getContext());
        if(!clean && !cleanHidden.isEmpty()){   // (171) what the hidden buttons took away, back before it is laid out
            for(View c:cleanHidden)c.setVisibility(VISIBLE);
            cleanHidden.clear();
        }
        for(Key k:all){
            boolean visible=k.mode==0 || (combat?k.mode==2:k.mode==1);
            if(editor==null && ZaxWorldActions.hide(k.id,worldFlags))visible=false;
            if(editor==null && k==posture)visible=field;
            if(editor==null && combat){
                if(k.id.equals("ataque") && lastWeapon<0)visible=false;
                if(k.id.equals("envainar") && sheathed)visible=false;
                if(k.id.equals("inferior") && sheathed && k.actionArt()==null)visible=false;
                if((k.id.equals("impulso")||k.id.equals("superior")) && (sheathed||lastWeapon<0))visible=false;
                if(k.id.equals("carrera"))visible=sprint.buttonVisible();
            }
            if(k.id.equals("carrera")&&editor==null)visible=sprint.buttonVisible();
            // (171, Zax, 6-12-2026: «en el HUD de ajuste no se ve ese botón; recuerda que es ligado a 3DS, no al
            // principal») a console base's run lock is a key of that base: the editor shows it wherever it is opened,
            // in the town too (it showed only with the hunt's keys, as Zax Control's run key does)
            if(k.id.equals("carrera")&&editor!=null&&baseActiva==ZaxTipoControl.BASE_CLASICO)visible=true;
            // (0.2.0-beta 155, Zax: «sin botones en el caso de fijar: extraer del mismo juego y traerlo a la principal»)
            // the game's own target camera panel is on the main screen now (the HUD's «Fijar monstruo»): no key of ours
            // (171, Zax, 6-12: «el icono de enfocar vi que lo quitaste, lo puedes traer de nuevo, ese tipo Dark Souls»)
            // the round lock key is back, in the hunt, with every type of controls; the game's panel stays as well
            if(k==exchangeKey||k==layeredKey){
                // (0.4.44) only with their switches on; in play, in the town with nothing else up
                if(!(k==exchangeKey?modExchange:modLayered))visible=false;
                else if(editor==null)visible=lobby;
            }
            if(k==portWheel){
                // (0.4.44) ours, only without the mod's own wheel in the game; in play, in the hunt's field
                if(!modPortWheel)visible=false;  // (0.4.59: also with the mod's wheel: ours stands for it)
                else if(editor==null)visible=field;
            }
            if(k==sujetarse){
                if(editor==null)visible=combat && montado && ZaxTipoControl.prefs(getContext()).getBoolean("sujetarse",true);
            }
            if(k==ammo){
                // (0.2.0-beta) in the hunt, with the heavy bowgun (its ammunition) or the bow (its coatings)
                boolean arco=lastWeapon==10 || lastWeapon==15;
                if(editor==null)visible=combat && (lastWeapon==4 || arco);
                k.setContentDescription(lastWeapon==4?"Munición":arco?"Revestimientos":k.label);
            }
            if(k==questUp){
                // (0.4.60) only on the quest counter's board, and not under the game's yes / no
                // (0.2.0-beta) in the editor, as in play, one set at a time: the board's key while it is the piece chosen
                // (from the list), the menus' pad otherwise
                // (0.0.7, Zax, 10-12-2026: «sí funciona, quita ese icono ahora») the board's green arrows and L/R answer
                // the touch now: the page key is gone, in play and in the editor
                visible=false;
            }
            if(k==padUp||k==padDown||k==padLeft||k==padRight){
                // (0.2.0-beta) while a menu of the game has the controls: not in the hunt, not walking in a town, not
                // over a scene, and under a conversation only when it asks (the game's yes / no); on the quest counter's
                // board its two arrows are shown, not the pad
                // (172, Zax, with the Caravaneer's «Yes / No» in the prologue: «aquí sí voy a querer cruceta izquierda y
                // derecha… solo con ese sujeto») a conversation that asks inside its own window is not the game's yes / no
                // box, so no pad came up and the answer could not be changed: left and right alone
                // (0.0.1, Zax: «ese caravanero con pad izquierda y derecha, encargada de gremio no nada de pad») and only
                // while the engine says the talk asks (ZaxWorldActions.ASKS): 172 took any talk left waiting 1.5 s for
                // a question, and the two keys came up over anyone's lines
                // (0.0.5a, Zax, with the supply box of a quest: «quitarlo, recuerda que es por respuesta táctil») while an
                // item box's grid is on the screen (ZaxWorldActions.BOX) the finger picks in it: no pad over it. Its
                // yes / no takes that flag down, so the pad still comes up there
                // (0.0.5b, Zax, with the quest counter's «Sí / No», the travel map, Gestures, Friends, the Guild Card, a
                // quest's supply box and the rewards: «no quiero pad en estos apartados») the game's menus answer the
                // finger now: the pad no longer comes up in any of them. Only the left and right keys stay, in a talk
                // that asks (ZaxWorldActions.ASKS: the Caravaneer's «Sí / No»); the weapon tree keeps its own (below)
                if(editor==null)visible=(k==padLeft||k==padRight) && !combat && (worldFlags&ZaxWorldActions.CINEMATIC)==0 &&
                        (worldFlags&ZaxWorldActions.FRONT)==0 && (worldFlags&ZaxWorldActions.LOADING)==0 &&
                        (worldFlags&ZaxWorldActions.DIALOG)!=0 && (worldFlags&ZaxWorldActions.ASKS)!=0;
                else if(boardEdit)visible=false;
            }
            if(k==boxLeft||k==boxRight){
                // (0.2.0-beta, 95) the item box's pages: with the pad, and only while the box's grid is on the screen
                // (ZaxWorldActions.BOX: not under the game's yes / no, which takes that flag down); in the editor, with the pad
                // (152, Zax: «en el inicio, crear personaje y todo este paso de jugar añade esas 2 flechas izquierda y
                // derecha») also before the game is played: the title's, the saves' and the new hunter's screens (no town,
                // no hunt), where L and R turn their pages and tabs
                // (171) not in the front end any more: there the game's own «L R» sign answers the finger
                boolean start=!hunt && (worldFlags&ZaxWorldActions.TOWN)==0 && (worldFlags&ZaxWorldActions.FRONT)==0 &&
                        (worldFlags&ZaxWorldActions.LOADING)==0;
                // (0.0.5b) only the item box's pages in a town (BOX): no other menu shows them, as the pad
                if(editor==null)visible=!boardKeys && !combat && !lobby && (worldFlags&ZaxWorldActions.CINEMATIC)==0 &&
                        (worldFlags&ZaxWorldActions.DIALOG)==0 && (worldFlags&ZaxWorldActions.BOX)!=0;
                if(editor==null)k.setContentDescription(start||treeUp?(k==boxLeft?"Página o pestaña anterior":"Página o pestaña siguiente"):k.label);
                else if(boardEdit)visible=false;
            }
            if(k==fastTalk){
                // (0.4.44) only with its switch on, and in play only while a conversation is up
                if(!modFastTalk)visible=false;
                else if(editor==null)visible=(worldFlags&ZaxWorldActions.DIALOG)!=0 && (worldFlags&ZaxWorldActions.CINEMATIC)==0;
            }
            if(k==senal||k==objetivo){
                if(editor==null)visible=field;  // (in the hunt's field, weapon out or away)
            }
            // (0.2.0-beta 160, Zax: «quita el icono de fijar círculo que hicimos, se queda este nuevo»; his capture of 159
            // still showed it) the round «Cámara de objetivo» key with the monster's icon: the game's own target camera
            // panel, on the main screen, is the one; the key is not shown, in the editor neither
            if(k==objetivo)visible=false;
            // (0.0.5c, Zax: «quita el botón de señal que tenemos por defecto») the round «Señal» key of ours goes the same
            // way: the game's own Signal panel is on the main screen (and in its menus, in pieces); the key is not shown
            if(k==senal)visible=false;
            if(k==kick||k==wheel||k==townMap||k==worldMap){
                // (0.4.40) the mod's: with the mod and its switch only, also in the editor; in play, where it acts
                // ((0.4.44) the kick: also without the mod, with its switch in our mods panel)
                if(!(k==kick?modKick:k==wheel?false:modMaps))visible=false;  // (0.4.59, Zax: «quita todo de la rueda anterior»: only the «Brújula»)
                else if(editor==null)visible=k==kick?field && sheathed && lastWeapon>=0:k==wheel?field:lobby;
            }
            if(editor==null && (worldFlags&ZaxWorldActions.PLATES)!=0 && (k.id.equals("confirmar")||k.id.equals("volver")))visible=false;
            if(editor==null && treeUp && (worldFlags&ZaxWorldActions.CINEMATIC)==0)   // (0.0.2) the weapon tree's keys
                visible=k==padUp||k==padDown||k==padLeft||k==padRight||k==boxLeft||k==boxRight||clasicas.contains(k)||
                        k.id.equals("confirmar")||k.id.equals("volver")||k.id.equals("ajustes");
            if(editor==null && keyboard!=null && keyboard.showing())
                visible=k.id.equals("ajustes");  // (162, Zax: «cuando aparezca el teclado, que el icono de ajustes no desaparezca»)
            else if(editor==null && (worldFlags&ZaxWorldActions.CINEMATIC)!=0)
                visible=k.id.equals("cinematica") || k.id.equals("ajustes");
            else if(editor==null && k.id.equals("cinematica"))visible=false;
            visible=filtroTipo(k,visible,combat,sheathed);
            // (171) the gear is never taken away in play: not by the buttons' type, not with the buttons hidden
            // (Zax, the same night: «el salto de cinemática no aparece… cuando hay cinemática») nor the scene's skip, while
            // the game offers it
            if(editor==null && clean)visible=k.id.equals("cinematica") && (worldFlags&ZaxWorldActions.CINEMATIC)!=0;
            if(editor==null && k.id.equals("ajustes"))visible=true;
            // (0.2.0-beta 135, Zax: «los botones no se pueden mover pero sí seleccionar, tanto modo consola o nuestro») in
            // the editor a key's finger is the drag's, not a press of the game's: it was let go here (its pressed mask is a
            // press's), so the key was chosen and never moved
            if(editor==null && k.pointer>=0 && (!visible || k.pressedMask!=k.effectiveMask()))k.releasePointer();
            if(k.id.equals("cinematica"))k.setContentDescription(editor==null && (worldFlags&ZaxWorldActions.PAUSED)!=0?"Reanudar":k.label);
            k.setVisibility(visible?VISIBLE:GONE);
            int slot=ZaxWeaponProfile.slot(k.id);
            if(slot>=0)k.setContentDescription(weaponProfile==null?k.label:weaponProfile.labels[slot]);
            if(k.id.equals("confirmar")||k.id.equals("inferior")||k.id.equals("envainar")){
                k.setContentDescription(ZaxWorldActions.description(k.actionArt(),slot>=0 && weaponProfile!=null?weaponProfile.labels[slot]:k.label));
                k.invalidate();
            }
        }
        // Always at hand during the hunt: without a monster to follow a tap simply leaves it free.
        // (0.2.0-beta 158, Zax: «quita el icono de fijar círculo que hicimos, se queda este nuevo») the port's round
        // «Fijar» key is gone for good: the game's own target camera panel, on the top screen, is the one to touch
        // (171, Zax, 6-12: «lo puedes traer de nuevo») back: shown as the keys' loop above left it (in the hunt)
        boolean freeTouch=editor==null && !clean && (worldFlags&ZaxWorldActions.CINEMATIC)==0 && !(keyboard!=null && keyboard.showing());
        moveArea.setVisibility(freeTouch && !treeUp?VISIBLE:GONE);
        // (0.0.2) with the weapon tree up the keys are drawn over it, and a finger off them goes to the tree under them
        // (and off the tree, to the game): the relay to the game, which took every finger, steps aside meanwhile
        gameSurface.setVisibility(treeUp && editor==null?GONE:VISIBLE);

        updatePosture();positionStick();
        if(clean){   // (171) with the buttons hidden: nothing of ours on the screen but the gear
            for(int i=0;i<getChildCount();i++){
                View c=getChildAt(i);
                if(c instanceof Key && (((Key)c).id.equals("ajustes") || ((Key)c).id.equals("cinematica")))continue;
                if(c.getVisibility()!=VISIBLE)continue;
                if(!(c instanceof Key) && c!=moveArea)cleanHidden.add(c);
                c.setVisibility(GONE);
            }
        }
        requestLayout();invalidate();
    }
    /** (0.4.40) the mod: which of its buttons are on (the mod found, its switches), every half second. */
    private void pollMods(){
        // (0.2.0-beta 159, seen on Zax's phone: the town's pieces stood where the table puts them until the gear's menu
        // was first opened) the player's places for the game's menus, given to the engine as soon as it is there to take
        // them, not when the menu (ZaxRadial) is first built (once given, this returns at once)
        ZaxMenuPlaces.load(getContext());
        ZaxMod.State s=ZaxMod.read();
        ZaxMod.retireWorldGauge();  // (171)
        // (0.4.44) the kick is the game's own (the touch panel's, SetKickHeld): without the mod too, with the port's own
        // switch in Ajustes › Mods › the mod (off until the player turns it on)
        boolean nextKick=ZaxMod.kickButton(getContext(),s);
        boolean nextFastTalk=ZaxMod.fastTalkButton(getContext());
        fijarClasico=ZaxMod.lockClassic(getContext());
        boolean nextPortWheel=ZaxMod.portWheel(getContext());  // (0.4.59: the «Brújula», with or without the mod)
        // (0.4.55) the wheel's pieces, letters and pictures of the game asked for before it is first opened (the engine
        // reads them on threads of its own; once here, these calls cost nothing)
        if(nextPortWheel){ZaxGameArt.ready();ZaxItemArt.icon(1);}
        boolean nextExchange=!s.found && ZaxMod.exchangeOn(getContext());
        boolean nextLayered=!s.found && ZaxMod.layeredOn(getContext());
        ZaxMod.pushLooksOnce(getContext(),s.found);
        boolean nextWheel=s.qol() && s.wheelOn();
        boolean nextMaps=s.town() && ZaxMod.button(getContext(),ZaxMod.PREF_MAPS);
        // its lock-on (L + Up) chosen over the port's in its panel: the Fijar button presses it
        boolean nextLock=s.on(ZaxMod.LOCK) && ZaxMod.port(0)==0;
        if(nextKick==modKick && nextWheel==modWheel && nextMaps==modMaps && nextLock==modLock && nextFastTalk==modFastTalk &&
           nextPortWheel==modPortWheel && nextExchange==modExchange && nextLayered==modLayered)return;
        modKick=nextKick;modWheel=nextWheel;modMaps=nextMaps;modLock=nextLock;modFastTalk=nextFastTalk;modPortWheel=nextPortWheel;
        modExchange=nextExchange;modLayered=nextLayered;
        if(!modFastTalk)ZaxMod.holdFastTalk(false);
        target.invalidate();refresh();submit();
    }
    /** the mod's lock-on: L, then Up while L is held, both let go a moment later (one press of each, as by hand). */
    private void pressModLock(){
        int ticket=++pulseGeneration;
        pulseBits=L;submit();
        postDelayed(()->{if(ticket==pulseGeneration){pulseBits=L|UP;submit();}},70);
        postDelayed(()->{if(ticket==pulseGeneration){pulseBits=0;submit();}},220);
    }
    /** (0.2.0-beta) The target camera's monster now (-1 none, out of a hunt too): its key shows that monster's icon,
     *  with the sight while it is marked (and, unmarked, the monster a tap would mark, as the game's panel shows it). */
    private void updateTargetKind(){
        int kind=-1;
        boolean marked=false;
        if(hunt && targetCameraLinked){
            try{
                int v=targetCamera();
                marked=(v&0x10000)!=0;
                kind=(v&0xffff)==0xffff?-1:v&0xffff;
            }catch(UnsatisfiedLinkError older){targetCameraLinked=false;}
        }
        if(hunt && !targetCameraLinked && targetKindLinked){
            try{kind=targetKind();marked=kind>=0;}catch(UnsatisfiedLinkError older){targetKindLinked=false;}
        }
        if(kind==targetKindNow && marked==targetMarked)return;
        if(marked && !targetMarked)targetMarkedAt=android.os.SystemClock.uptimeMillis();
        targetKindNow=kind;
        targetMarked=marked;
        if(objetivo!=null){
            objetivo.setContentDescription(ZaxLang.t(marked?"Cámara de objetivo: monstruo marcado, toca para desmarcar":
                kind>=0?"Cámara de objetivo: toca para marcar al monstruo":"Cámara de objetivo"));
            objetivo.invalidate();
        }
    }
    /** (0.2.0-beta 120) «Fijar monstruo» held: the wheel of parts around it, when there is a monster to aim at. */
    private void openParts(){
        if(target==null || target.pointer<0 || editor!=null || !hunt || modLock || !partsLinked || parts.open)return;
        int info;
        try{info=lockParts();}catch(UnsatisfiedLinkError older){partsLinked=false;return;}
        if((info&0x8000)==0)return;  // (no monster: the finger's lift is a tap)
        parts.open(target.getLeft()+target.getWidth()*.5f,target.getTop()+target.touchSize*.5f,target.artSize,getWidth(),getHeight(),info);
        target.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        invalidate();
    }
    /** The part chosen on the wheel: the lock-on aims there (and is turned on if it was off). */
    private void choosePart(int part){
        int state;
        try{state=lockPart(part);}catch(UnsatisfiedLinkError older){partsLinked=false;return;}
        updateTarget(state);
    }
    private void updateTarget(int value) {
        if (value==targetState) return;
        targetState=value;
        target.setSelected(value>=2);
        target.setContentDescription(modLock?"Fijar monstruo, el del mod de tu juego":
            value>=2?"Dejar de fijar monstruo · mantén para elegir la parte":value==1?"Fijar monstruo · mantén para elegir la parte":
            "Fijar monstruo, no disponible ahora");
        target.invalidate();
    }
    private int pressedKeys(){
        int bits=0;
        for(Key k:all)if(k!=posture && k.mask>0 && k.pointer>=0 && k.getVisibility()==VISIBLE){
            bits|=k.pressedMask;
            // (0.4.40) the finger slid on to a second button: both held, as the game's two-button moves want
            if(k.slide!=null && k.slide.getVisibility()==VISIBLE)bits|=k.slideMask;
        }
        return bits;
    }
    private void submit(){
        if(!ready || editor!=null)return;
        int bits=pressedKeys()|boxKey;
        if(beltUsePressed)bits|=Y;
        if(sprint.running())bits|=R;
        bits|=postureKey|pulseBits|propiasBits;
        if(weaponProfile!=null && hunt)invalidateWeaponKeys();
        if(!hunt && (worldFlags&ZaxWorldActions.TOWN)==0){
            if(cx>70)bits|=16;if(cx< -70)bits|=32;
            if(cy>70)bits|=64;if(cy< -70)bits|=128;
        }
        final boolean back=android.os.SystemClock.uptimeMillis()<backUntil;  // (148: the bow's step back)
        // (0.0.5c) a page arrow of the game's that the Circle Pad turns (ZaxBoxGrid.STICK_LEFT / _RIGHT, through boxKey)
        final int stickPage=(boxKey&ZaxBoxGrid.STICK_LEFT)!=0?-156:(boxKey&ZaxBoxGrid.STICK_RIGHT)!=0?156:0;
        bits&=~(ZaxBoxGrid.STICK_LEFT|ZaxBoxGrid.STICK_RIGHT);
        final int x=stickPage!=0?stickPage:back?backX:sprint.running()?sprint.horizontal():cx;
        final int y=back?backY:sprint.running()?sprint.forward():cy;
        if(hunt){
            final int combatMask=A|B|R|X|Y;
            int previous=otherButtons;otherButtons=bits&~combatMask;
            combatInput.active(true);combatInput.frame(bits&combatMask,x,y);
            if(previous!=otherButtons)combatInput.resend();
        }else snapshot(bits,x,y,false,false);
    }
    private void reset(){
        vivos.olvidar();
        if(boxTouch!=null)boxTouch.reset();
        for(ItemZone zone:itemZones)zone.place(false);
        beltUsePressed=false;
        otherButtons=0;clearPosture();
        pulseBits=0;pulseGeneration++;
        for(Key k:propias)if(k.propio!=null)k.propio.soltarTodo();
        propiasBits=0;
        ZaxMod.holdKick(false);ZaxMod.stick(0,0);ZaxMod.apuntarLibre(0);
        if(combatInput!=null)combatInput.active(false);
        sprint.reset();
        if(gameSurface!=null)gameSurface.cancel();
        dragging=null;for(Key k:all)k.releasePointer();
        motion.release();positionStick();
        cx=0;cy=0;
        if(ready && editor==null)snapshot(0,0,0,hunt,true);
    }
    protected void onAttachedToWindow(){super.onAttachedToWindow();swordState.start();post(check);}
    protected void onDetachedFromWindow(){removeCallbacks(check);tilt.listen(false);swordState.stop();keyboard.stop();reset();super.onDetachedFromWindow();}
    public void onWindowFocusChanged(boolean focused){super.onWindowFocusChanged(focused);if(!focused)reset();}
    protected void onMeasure(int ws,int hs){
        int w=MeasureSpec.getSize(ws),h=MeasureSpec.getSize(hs);setMeasuredDimension(w,h);
        int side=Math.min(w,h);
        int fullW=MeasureSpec.makeMeasureSpec(w,MeasureSpec.EXACTLY),fullH=MeasureSpec.makeMeasureSpec(h,MeasureSpec.EXACTLY);
        gameSurface.measure(fullW,fullH);
        boardArea.measure(fullW,fullH);
        if(hintKeys!=null)hintKeys.measure(fullW,fullH);
        int half=w/2;
        moveArea.measure(MeasureSpec.makeMeasureSpec(half,MeasureSpec.EXACTLY),fullH);
        for(ItemZone zone:itemZones){
            LayoutParams params=(LayoutParams)zone.getLayoutParams();
            zone.measure(MeasureSpec.makeMeasureSpec(params.width,MeasureSpec.EXACTLY),
                         MeasureSpec.makeMeasureSpec(params.height,MeasureSpec.EXACTLY));
        }
        if(editor!=null){
            // (0.0.5c) a strip on top with nothing chosen; with a button chosen, a column up to 42 % of the width
            float d=getResources().getDisplayMetrics().density;
            int panelWidth,panelHeight;
            if(editor.panelShown()){
                panelWidth=Math.min(Math.round(w*.42f),Math.round(360*d));panelWidth=Math.max(Math.min(w,Math.round(250*d)),panelWidth);
                panelHeight=h-Math.round(12*d);
            }else{
                panelWidth=Math.min(w-Math.round(16*d),Math.round(560*d));panelHeight=Math.round(46*d);
            }
            editor.measure(MeasureSpec.makeMeasureSpec(panelWidth,MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(panelHeight,MeasureSpec.EXACTLY));
        }
        for(Key k:all){
            int size=Math.max(30,Math.round((k==joystick?Math.min(w,side*2.5f):side)*k.diameter));
            int caption=editor==null||k.iconOnly()?0:Math.max(14,Math.round(side*.030f));
            k.touchSize=ZaxTouchGeometry.touchDiameter(size,k.touchPercent);
            k.measure(MeasureSpec.makeMeasureSpec(Math.max(k.touchSize,caption*4),MeasureSpec.EXACTLY),
                      MeasureSpec.makeMeasureSpec(k.touchSize+caption,MeasureSpec.EXACTLY));
            k.artSize=size;k.caption=caption;
        }
    }
    protected void onLayout(boolean changed,int x1,int y1,int x2,int y2){
        int w=x2-x1,h=y2-y1;
        gameSurface.layout(0,0,w,h);
        boardArea.layout(0,0,w,h);
        if(hintKeys!=null)hintKeys.layout(0,0,w,h);
        for(ItemZone zone:itemZones)zone.layout(0,0,zone.getMeasuredWidth(),zone.getMeasuredHeight());
        moveArea.layout(0,0,w/2,h);
        if(editor!=null){
            // (0.0.5c, Zax: «mientras no tape el ajuste») the panel on the side away from the chosen button; Todos in the
            // middle, where the buttons are not
            int pw=editor.getMeasuredWidth(),ph=editor.getMeasuredHeight(),m=Math.round(6*getResources().getDisplayMetrics().density);
            int left=(w-pw)/2,top=editor.panelShown()?(h-ph)/2:m;
            if(editor.panelShown() && !editor.everyone() && selected!=null){
                float cx=ZaxTouchGeometry.center(selected.x*w,selected.artSize,selected==joystick?w*.5f:w);
                left=cx<w*.5f?w-pw-m:m;
            }
            editor.layout(left,top,left+pw,top+ph);
        }
        for(Key k:all){
            int width=k.getMeasuredWidth(),height=k.getMeasuredHeight();
            float centerX=ZaxTouchGeometry.center(k.x*w,k.artSize,k==joystick?w*.5f:w);
            float centerY=ZaxTouchGeometry.center(k.y*h,k.artSize,h);
            int x=Math.round(centerX-width/2f),y=Math.round(centerY-k.touchSize/2f);
            k.layout(x,y,x+width,y+height);
        }
        positionStick();
        updateEditorWarning();
    }
    private static final String[] PROTECTED={"reloj","vida y resistencia","afilado","compañeros","mapa","objetivo","cinturón"};
    private void updateEditorWarning(){
        if(editor==null||selected==null)return;
        float x=selected.getLeft()+selected.getWidth()*.5f, y=selected.getTop()+selected.touchSize*.5f;
        int part=ZaxTouchGeometry.overlap(protectedHud,getWidth(),getHeight(),x,y,selected.touchSize*.5f,hunt);
        editor.proximity(part>=0 ? "Posible solape con "+PROTECTED[part]+" · mueve el control para despejarlo."
            : protectedHud==null ? "Borrador · zonas del juego aún no disponibles." : "Borrador · el marco indica el área táctil.");
    }
    @Override protected void onSizeChanged(int w,int h,int oldW,int oldH){
        super.onSizeChanged(w,h,oldW,oldH);
        if(dragging!=null){dragging.releasePointer();dragging=null;}
    }
    private void positionStick(){
        if(joystick==null)return;
        float tx=0,ty=0;
        if(motion.relocated && editor==null){
            tx=motion.centerX-joystick.getLeft()-joystick.getWidth()/2f;
            ty=motion.centerY-joystick.getTop()-joystick.touchSize/2f;
        }
        joystick.setTranslationX(tx);joystick.setTranslationY(ty);
        if(editor==null && (worldFlags&ZaxWorldActions.CINEMATIC)!=0){joystick.animate().cancel();stickShown=false;joystick.setVisibility(GONE);return;}
        // (0.2.0-beta 154, Zax: «el joystick aparece siempre mostrado y no gusta… solo que desaparezca y aparezca»)
        // out of sight while no finger moves the hunter, in every mode (fijo: where it is; flotante: under the finger);
        // it comes in when a finger takes it and goes out when it leaves, with a short fade. The editor shows it.
        // (171: a console base's stick is a key like the others: always there, never under the finger)
        boolean show=editor!=null || motion.owner>=0 || baseActiva==ZaxTipoControl.BASE_CLASICO;
        if(show!=stickShown){
            stickShown=show;
            joystick.animate().cancel();
            if(show){
                joystick.setVisibility(VISIBLE);
                if(editor!=null)joystick.setAlpha(1f);
                else{joystick.setAlpha(0f);joystick.animate().alpha(1f).setDuration(90).start();}
            }else{
                joystick.animate().alpha(0f).setDuration(160).withEndAction(()->{if(!stickShown)joystick.setVisibility(INVISIBLE);}).start();
            }
        }else if(show && joystick.getVisibility()!=VISIBLE){joystick.setVisibility(VISIBLE);joystick.setAlpha(1f);}
        joystick.invalidate();
    }
    private boolean stickShown=true;
    /** (0.4.65) A menu or a talk has the game's buttons (the world's flags as panelOwnsTouches reads them): no stick. */
    private boolean menuWorld(int flags){
        return (flags&(ZaxWorldActions.DIALOG|0x1f00))!=0 || (!hunt && (flags&ZaxWorldActions.TOWN)==0);
    }
    private boolean insideStick(float x,float y){
        return Math.hypot(x-joystick.getX()-joystick.getWidth()*.5f,
                          y-joystick.getY()-joystick.touchSize*.5f)<=joystick.artSize*.5f;
    }
    private boolean moveFinger(MotionEvent e){
        if(editor!=null || joystick.artSize<=0)return false;
        int action=e.getActionMasked(),index=e.getActionIndex();
        float radius=joystick.artSize*.47f;
        if(action==MotionEvent.ACTION_DOWN){
            if(ready && !(lowerVisible && insideStick(e.getX(index),e.getY(index))) && onMap(e.getX(index)/getWidth(),e.getY(index)/getHeight())){
                // (0.4.38) the game's own touch (its map, its questions, the touch screen's panel): the port's touch
                // effect where the finger went, as on the menus it chooses in itself
                ZaxTouchBurst.emit(moveArea,e.getX(index),e.getY(index),getResources().getDisplayMetrics().density*22f);
                return false;
            }
            if(sprint.locked() && sprint.stickEnabled()){
                // The padlock drawn above the stick is released with a tap, like the run button.
                placeRunIcon();
                if(!runOnKey && Math.hypot(e.getX(index)-runX,e.getY(index)-runY)<=runRadius*1.15f){
                    sprint.cancelButton();submit();invalidateSprint();
                    performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                    return true;
                }
            }
            // (0.4.65, Zax's video: «por alguna razón el joystick se habilita, corregir eso») in a menu or a talk the stick
            // takes no finger: its ring showed where the finger went and its moves walked the menu's cursor (the looks'
            // list ran down under a finger that only meant to turn the preview)
            if(menuWorld(worldFlags))return false;
            if(!motion.begin(e.getPointerId(index),e.getX(index),e.getY(index),
                joystick.getLeft()+joystick.getWidth()/2f,joystick.getTop()+joystick.touchSize/2f,
                radius,getWidth(),getHeight(),joystick.touchPercent/100f))return false;
            ZaxTouchBurst.emit(moveArea,e.getX(index),e.getY(index),radius);
        }else if(action==MotionEvent.ACTION_MOVE){
            int finger=e.findPointerIndex(motion.owner);
            if(finger>=0)motion.move(motion.owner,e.getX(finger),e.getY(finger),radius);
        }else if(action==MotionEvent.ACTION_UP || action==MotionEvent.ACTION_POINTER_UP)motion.end(e.getPointerId(index));
        else if(action==MotionEvent.ACTION_CANCEL)motion.release();
        cx=motion.axisX;cy=motion.axisY;
        if(action==MotionEvent.ACTION_CANCEL)sprint.cancelButton();
        sprint.steer(cx,cy,runReach());positionStick();
        updatePosture();checkPosture();
        submit();invalidateSprint();
        return true;
    }
    // Run gesture geometry: stick centre, the icon the finger is pulled towards and its radius.
    private float stickX,stickY,runX,runY,runRadius;
    private boolean runOnKey;
    /**
     * The run icon of the stick. It is the run button while that button sits next to the stick;
     * otherwise (button hidden or placed elsewhere) the icon is drawn right above the stick.
     */
    private void placeRunIcon(){
        boolean moved=motion.relocated && editor==null;
        stickX=moved?motion.centerX:joystick.getLeft()+joystick.getWidth()/2f;
        stickY=moved?motion.centerY:joystick.getTop()+joystick.touchSize/2f;
        float ring=joystick.artSize*.5f;
        float keyX=runKey.getLeft()+runKey.getWidth()/2f, keyY=runKey.getTop()+runKey.touchSize/2f;
        runRadius=runKey.artSize*.5f;
        float gap=(float)Math.hypot(keyX-stickX,keyY-stickY)-ring-runRadius;
        runOnKey=runKey.getVisibility()==VISIBLE && gap>=ring*.2f && gap<=ring*2.25f;
        if(runOnKey){runX=keyX;runY=keyY;return;}
        runX=stickX;
        runY=Math.max(runRadius+2,stickY-ring*1.75f-runRadius);
    }
    /** 0 at the stick centre or off the path, ZaxRunLatch.RING on the ring and 1 once the finger touches the run icon. */
    private float runReach(){
        if(motion.owner<0 || !sprint.stickEnabled() || baseActiva==ZaxTipoControl.BASE_CLASICO)return 0;  // (171: its key only)
        placeRunIcon();
        float dx=runX-stickX,dy=runY-stickY,dist=(float)Math.hypot(dx,dy);
        float ring=joystick.artSize*.52f, edge=dist-runRadius;
        if(dist<=0 || edge<=ring)return 0;
        float fx=motion.touchX-stickX,fy=motion.touchY-stickY;
        float along=(fx*dx+fy*dy)/dist, across=Math.abs(fx*dy-fy*dx)/dist;
        if(along<=0 || across>Math.max(runRadius*1.8f,joystick.artSize*.35f))return 0;
        return along<=ring?ZaxRunLatch.RING*along/ring:ZaxRunLatch.RING+(1-ZaxRunLatch.RING)*(along-ring)/(edge-ring);
    }
    private void stamp(Canvas canvas,String key,float x,float y,float size,float alpha,float degrees){
        Bitmap image=images.get(key);
        if(image==null || alpha<=0 || size<=0)return;
        float half=size*.5f;
        paint.setStyle(Paint.Style.FILL);paint.setColor(Color.WHITE);paint.setColorFilter(null);
        paint.setAlpha(Math.round(255*Math.min(1f,alpha)));
        int save=canvas.save();canvas.rotate(degrees,x,y);
        canvas.drawBitmap(image,null,new RectF(x-half,y-half,x+half,y+half),paint);
        canvas.restoreToCount(save);paint.setAlpha(255);
    }
    /** Chevrons between the stick and its run icon; the icon itself and the padlock when the button is not there. */
    private void drawRunGesture(Canvas canvas){
        boolean gesture=sprint.stickEnabled();
        if(baseActiva==ZaxTipoControl.BASE_CLASICO)return;  // (171: Clásico 3DS's lock is its own key, no pictures)
        if(editor!=null || joystick==null || runKey==null || !(gesture || sprint.buttonVisible()))return;
        boolean running=sprint.running(), locked=sprint.locked();
        float pull=motion.owner>=0?sprint.pull():0;
        if(!running && pull<=0)return;
        placeRunIcon();
        if(!gesture && !runOnKey)return; // button only: the chevrons belong to a button that sits by the stick
        float dx=runX-stickX,dy=runY-stickY,dist=(float)Math.hypot(dx,dy);
        if(dist<=0)return;
        float ring=joystick.artSize*.5f, gap=dist-ring-runRadius, opacity=runKey.opacity/100f;
        float strength=running?1f:.3f+.7f*pull;
        if(gap>4 && joystick.getVisibility()==VISIBLE){
            float middle=(ring+gap*.5f)/dist;
            stamp(canvas,"correr_flechas",stickX+dx*middle,stickY+dy*middle,Math.min(ring*.65f,gap*.85f),
                  strength*joystick.opacity/100f,(float)Math.toDegrees(Math.atan2(dx,-dy)));
        }
        if(runOnKey || !gesture)return;
        stamp(canvas,"correr",runX,runY,runRadius*2,strength*opacity,0);
        if(locked)stamp(canvas,"zax-gs-candado",runX+runRadius*.57f,runY-runRadius*.57f,runRadius*.78f,opacity,0);
    }
    /** (142) Running with the weapon put away: the posture button is the dive (the game's own: B while running). */
    private boolean lanzarse(){
        return sprint.running() && lastDrawn!=1 && images.containsKey("combat_lanzarse");
    }
    private void invalidateSprint(){
        invalidate();
        if(posture!=null)updatePosture();
        for(Key k:all)if(k.id.equals("carrera")||k==joystick)k.invalidate();
    }
    // (0.0.5c) «Todos» in «Ajustar botones»: the value shown (the profile's hudEscala / hudOpacidad) and each button's
    // own when Todos was chosen, so that each keeps its proportion
    private int todosEscala=100,todosOpacidad=100,todos0S=100,todos0O=100;
    private int[] baseEscala,baseOpacidad;
    private void beginEdit(String id){
        if(editor!=null)return;
        setVisibility(VISIBLE);
        reset();editOriginal=completeProfile();
        try{protectedHud=ZaxHudLayoutPanel.snapshot();}catch(UnsatisfiedLinkError e){protectedHud=null;}
        todosEscala=layout.optInt("hudEscala",100);todosOpacidad=layout.optInt("hudOpacidad",100);
        ArrayList<String> names=new ArrayList<>();
        // (0.0.5c, Zax: «cuando no se seleccione ninguno estén escondidos») it opens with nothing chosen unless a button
        // was asked for by name
        Key first=null;for(Key k:all){names.add(k.label);if(id!=null&&k.id.equals(id))first=k;}
        editor=new ZaxHudScene((Activity)getContext(),names,new ZaxHudScene.Listener(){
            public void choose(int index){selectForEdit(all.get(index));}
            public void adjust(int property,int value){
                if(editor.everyone()){ajustarTodos(property,value);return;}
                if(selected==null)return;
                if(property==ZaxHudScene.TOUCH)selected.touchPercent=value;
                else if(property==ZaxHudScene.OPACITY){selected.opacity=value;selected.setAlpha(value/100f);}
                else {selected.scale=value;selected.diameter=selected.defaultDiameter*value/100f;}
                editor.show(selected.scale,selected.opacity,selected.touchPercent);requestLayout();
            }
            public void nudge(int dx,int dy){
                if(selected==null)return;
                selected.x=Math.max(0f,Math.min(1f,(Math.round(selected.x*100)+dx)/100f));
                selected.y=Math.max(0f,Math.min(1f,(Math.round(selected.y*100)+dy)/100f));
                editor.place(selected.x,selected.y);requestLayout();invalidate();
            }
            public void all(boolean on){
                selected=null;
                if(on){
                    baseEscala=new int[all.size()];baseOpacidad=new int[all.size()];
                    for(int i=0;i<all.size();i++){baseEscala[i]=all.get(i).scale;baseOpacidad[i]=all.get(i).opacity;}
                    todos0S=Math.max(1,todosEscala);todos0O=Math.max(1,todosOpacidad);
                    editor.target(-1,true);editor.show(todosEscala,todosOpacidad,100);
                }else editor.target(-1,false);
                requestLayout();invalidate();
            }
            public void deselect(){selected=null;editor.target(-1,false);requestLayout();invalidate();}
            public void defaults(){
                for (Key k : all) {
                    k.scale=100; k.opacity=100; k.touchPercent=100;
                    k.diameter=k.defaultDiameter; k.setAlpha(1f);
                    float[] own=padPlace(k.id);  // (the pad's: over Confirmar and Volver, which are back in place before it)
                    float[] lock=seguroClasico(k.id);
                    if(lock!=null){own=lock;k.scale=70;k.diameter=k.defaultDiameter*.70f;}
                    k.x=own!=null?own[0]:k.defaultX; k.y=own!=null?own[1]:k.defaultY;
                }
                todosEscala=todosOpacidad=100;
                if(editor.everyone())all(true);
                else if (selected!=null){editor.show(selected.scale,selected.opacity,selected.touchPercent);editor.place(selected.x,selected.y);}
                requestLayout(); invalidate();
            }
            public void close(boolean save){finishEdit(save);}
        });
        addView(editor);
        if(first!=null)selectForEdit(first);
        refresh();
    }
    /** Todos: size and opacity of every button at once, each in its own proportion to what it had. */
    private void ajustarTodos(int property,int value){
        if(baseEscala==null||baseEscala.length!=all.size())return;
        for(int i=0;i<all.size();i++){
            Key k=all.get(i);
            if(property==ZaxHudScene.SCALE){
                k.scale=Math.max(60,Math.min(ZaxHudScene.SCALE_MAX,Math.round(baseEscala[i]*value/(float)todos0S)));
                k.diameter=k.defaultDiameter*k.scale/100f;
            }else if(property==ZaxHudScene.OPACITY){
                k.opacity=Math.max(25,Math.min(100,Math.round(baseOpacidad[i]*value/(float)todos0O)));k.setAlpha(k.opacity/100f);
            }
        }
        if(property==ZaxHudScene.SCALE)todosEscala=value;else if(property==ZaxHudScene.OPACITY)todosOpacidad=value;
        editor.show(todosEscala,todosOpacidad,100);requestLayout();invalidate();
    }
    private void selectForEdit(Key k){
        if(editor==null)return;
        selected=k;editor.target(all.indexOf(k),false);editor.show(k.scale,k.opacity,k.touchPercent);editor.place(k.x,k.y);
        refresh();requestLayout();invalidate();
    }
    private void finishEdit(boolean save){
        if(editor==null)return;
        String result=save?completeProfile():editOriginal;
        if(save&&!((ZaxJuego)getContext()).guardarPerfilHud(result)){
            android.widget.Toast.makeText(getContext(),ZaxLang.t("No se pudo guardar el HUD"),android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        removeView(editor);editor=null;selected=null;editOriginal=null;protectedHud=null;
        aplicarPerfil((Activity)getContext(),result);
        syncVisibility((Activity)getContext(),false);invalidate();
    }
    private boolean movePiece(Key k,MotionEvent e){
        int action=e.getActionMasked();
        if(dragging!=null&&dragging!=k)return true;
        if(action==MotionEvent.ACTION_DOWN){
            selectForEdit(k);  // (135: chosen first; then the drag's finger, which nothing lets go of while it moves)
            dragging=k;k.pointer=e.getPointerId(0);
            grabX=e.getRawX()-k.getLeft()-k.getWidth()/2f;
            grabY=e.getRawY()-k.getTop()-k.touchSize/2f;
        }else if(action==MotionEvent.ACTION_MOVE && k.pointer==e.getPointerId(0)){
            float mx=e.getRawX()-grabX,my=e.getRawY()-grabY;
            k.x=ZaxTouchGeometry.center(mx,k.artSize,k==joystick?getWidth()*.5f:getWidth())/getWidth();
            k.y=ZaxTouchGeometry.center(my,k.artSize,getHeight())/getHeight();
            guiar(k);
            if(editor!=null && k==selected)editor.place(k.x,k.y);
            requestLayout();invalidate();
        }else if(action==MotionEvent.ACTION_CANCEL||action==MotionEvent.ACTION_UP){
            k.releasePointer();dragging=null;guiaX=guiaY=-1;invalidate();
        }
        return true;
    }
    @Override public boolean onTouchEvent(MotionEvent e){
        if(editor!=null){
            // (0.0.5c) a tap on the scene, away from every button, lets go of the chosen one: the panel hides
            if(e.getActionMasked()==MotionEvent.ACTION_DOWN && editor.panelShown()){selected=null;editor.target(-1,false);requestLayout();invalidate();}
            return true;
        }
        return super.onTouchEvent(e);
    }
    @Override public boolean dispatchTouchEvent(MotionEvent e){
        // (0.4.32, as Azahar 2127.0 does, #2706) A finger's moves on the controls and the camera as they come, not
        // gathered until the screen's next frame: the stick and the camera take them up to a frame sooner.
        if(android.os.Build.VERSION.SDK_INT>=30 && e.getAction()==MotionEvent.ACTION_DOWN)requestUnbufferedDispatch(e);
        if(editor!=null && pellizco(e))return true;
        if(volverDelMando(e))return true;
        return super.dispatchTouchEvent(e);
    }
    @Override protected void dispatchDraw(Canvas canvas){
        // (0.0.1, Zax: «que sirva para activar el menú radial… es con L1 o LB») with a controller the touch buttons are hidden,
        // and the wheel is this view's too: it is seen alone, nothing else of the overlay with it
        if(soloRueda){if(wheelOpen||wheelClosing)drawPortWheel(canvas);return;}
        boolean vivosALaVista=vivosActivos() && (worldFlags&(ZaxWorldActions.DIALOG|ZaxWorldActions.CINEMATIC))==0;
        if(vivosALaVista)dibujarFondoVivos(canvas);
        if(hunt && editor==null && (worldFlags&(ZaxWorldActions.DIALOG|ZaxWorldActions.CINEMATIC))==0)dibujarApuntado(canvas);
        super.dispatchDraw(canvas);
        if(vivosALaVista && vivosActivos())dibujarVivos(canvas);
        if(hunt && editor==null && !vivosRoto)dibujarSelector(canvas);
        drawRunGesture(canvas);
        if(wheelOpen||wheelClosing)drawPortWheel(canvas);
        if(parts.open && parts.draw(canvas))postInvalidateDelayed(FRAME_MS);
        if(xxBar)drawXXBar(canvas);
        if(!hornRows.isEmpty() && hunt && editor==null && (worldFlags&(ZaxWorldActions.DIALOG|ZaxWorldActions.CINEMATIC))==0)
            drawHorn(canvas);
        if(editor!=null)drawWheelGhost(canvas,portWheel);  // (0.4.59: the wheel's place and size, a ghost)
        if(editor!=null)dibujarGuias(canvas);
        if(editor!=null&&selected!=null){
            float r=selected.artSize*.5f;
            paint.setColor(Color.WHITE);paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(2,r*.035f));
            float mx=selected.getLeft()+selected.getWidth()*.5f, my=selected.getTop()+selected.touchSize*.5f;
            canvas.drawCircle(mx,my,r,paint);
            float touch=selected.touchSize*.5f;
            paint.setColor(0xa2c3cd6b);canvas.drawRect(mx-touch,my-touch,mx+touch,my+touch,paint);
            paint.setStyle(Paint.Style.FILL);
        }
    }
    // ── (0.4.44) the Hunting Horn's songs ────────────────────────────────────────────────────────────────────────
    private void pollHorn(){
        java.util.List<ZaxMod.HornRow> rows=ZaxMod.hornRows();
        StringBuilder key=new StringBuilder();
        for(ZaxMod.HornRow r:rows)key.append(r.name).append(r.lit).append(r.state).append(r.effect).append(r.seconds<=5?r.seconds:6).append('|');
        if(key.toString().equals(hornKey))return;
        hornKey=key.toString();hornRows=rows;invalidate();
    }
    // the notes' colours: 1 white, 2 purple, 3 red, 4 blue, 5 green, 6 yellow, 7 aqua, 8 orange
    private static final int[] HORN_NOTE_COLOURS={0xff808080,0xfff2f2f2,0xffa45ce8,0xffe64848,0xff4a7cf0,0xff3cc864,
        0xfff0d23c,0xff4cd6e6,0xfff0943c};
    private void drawHorn(Canvas c){
        float w=getWidth(),h=getHeight();
        float rowH=Math.max(h*.048f,20f*getResources().getDisplayMetrics().density),width=Math.min(w*.24f,rowH*9.5f);
        float right=w-rowH*.4f,top=h*.34f,note=rowH*.30f;
        android.text.TextPaint text=new android.text.TextPaint(Paint.ANTI_ALIAS_FLAG);
        text.setTextSize(rowH*.46f);
        long now=android.os.SystemClock.uptimeMillis();
        for(int i=0;i<hornRows.size();i++){
            ZaxMod.HornRow r=hornRows.get(i);
            float y=top+i*rowH*1.08f,left=right-width;
            boolean blink=r.effect!=0 && r.seconds<=5 && (now/400)%2==1;
            int band=r.effect==2 && !blink?0xcc6a2a9a:r.effect==1 && !blink?0xcc23803c:r.state==2?0xdd3a3a3a:0xb3101010;
            paint.setStyle(Paint.Style.FILL);paint.setColorFilter(null);paint.setColor(band);
            c.drawRoundRect(left,y,right,y+rowH,rowH*.22f,rowH*.22f,paint);
            for(int n=0;n<r.count && n<4;n++){
                float cx=left+rowH*.45f+n*note*2.15f,cy=y+rowH*.5f;
                int colour=HORN_NOTE_COLOURS[Math.max(0,Math.min(8,r.notes[n]))];
                boolean lit=n<r.lit;
                paint.setStyle(Paint.Style.FILL);paint.setColor(lit?colour:(colour&0x00ffffff)|0x8c000000);
                c.drawCircle(cx,cy,note*(lit?1.0f:.8f),paint);
                if(lit){paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(Math.max(1.5f,note*.22f));paint.setColor(0xffffffff);
                    c.drawCircle(cx,cy,note*1.05f,paint);}
            }
            paint.setStyle(Paint.Style.FILL);
            float textLeft=left+rowH*.45f+4*note*2.15f;
            text.setColor(r.state==0?0xd9ffffff:0xffffffff);
            text.setFakeBoldText(r.state==2);
            CharSequence shown=android.text.TextUtils.ellipsize(r.name,text,right-textLeft-rowH*.2f,android.text.TextUtils.TruncateAt.END);
            c.drawText(shown,0,shown.length(),textLeft,y+rowH*.66f,text);
        }
        if(hornRows.stream().anyMatch(r->r.effect!=0 && r.seconds<=5))postInvalidateDelayed(200);
    }

    // ── (0.4.44) the item wheel of ours ─────────────────────────────────────────────────────────────────────────
    /** The eight items of the wheel in use (of the four) and what the pouch has of each. */
    /**
     * The wheel's eight as the hunt shows them. (0.0.1, Zax: «que solo tenga items que el jugador tiene, no generarlo si
     * no tiene nada: está vacío; si tiene se muestra») Only what the hunter has: a slot whose item is not in the pouch
     * (nor in the item box, with the box's switch on) is an empty slot, with no picture and nothing to choose; it shows
     * again when he has the item. An item of the box alone shows the box's count. A preset with nothing chosen is empty
     * (0.0.4): only what the hunter assigns.
     */
    private void loadWheelItems(){
        ZaxMod.WheelChoice[] chosen=ZaxMod.wheelItems(getContext());
        java.util.List<ZaxMod.PouchEntry> bag=ZaxMod.pouch();
        wheelCounts.clear();
        for(ZaxMod.PouchEntry p:bag)if(p.item>0 && p.count>0)wheelCounts.merge(p.item,p.count,Integer::sum);
        java.util.Map<Integer,Integer> inBox=new java.util.HashMap<>();
        if(ZaxMod.wheelBox(getContext()))for(ZaxMod.PouchEntry p:ZaxMod.box())if(p.item>0 && p.count>0)inBox.merge(p.item,p.count,Integer::sum);
        for(int i=0;i<wheelIds.length;i++){
            int item=chosen[i].item;
            int own=item>0?wheelCounts.getOrDefault(item,0):0,boxed=item>0?inBox.getOrDefault(item,0):0;
            boolean has=own>0 || boxed>0;
            wheelIds[i]=has?item:0;wheelNames[i]=has?chosen[i].name:"";
            if(i<wheelFromBox.length)wheelFromBox[i]=has && own==0;
            if(has && own==0)wheelCounts.put(item,boxed);
        }
        // (0.0.4, Zax: «el menú radial también muestra ítems: que esté vacío, que el jugador lo asigne») no stand-ins: a
        // preset with nothing chosen is an empty wheel until the hunter assigns its items in the wheel's page
    }
    private void openPortWheel(Key k){
        loadWheelItems();
        colorRueda();
        if(ZaxModKit.wheelOn(getContext()))ZaxXXArt.ready(getContext());
        // (0.4.55, the proposal: «sale en el centro de la pantalla; el objeto hacia donde deslizas brilla») the wheel at
        // the middle of the screen, with room for its names; the finger chooses by the way it slides from the button
        wheelPx=k.getLeft()+k.getWidth()*.5f;wheelPy=k.getTop()+k.touchSize*.5f;
        wheelDead=Math.max(k.touchSize*.3f,getResources().getDisplayMetrics().density*22f);
        // (0.4.59, Zax: «que aparezca en el lugar donde está ubicado el botón») the «Brújula» opens on its button,
        // moved in only as much as it needs to stay whole on the screen (its slots and their counts included)
        wheelR=wheelRadius(k);
        float reach=wheelR*1.8f;
        wheelCx=Math.max(reach,Math.min(getWidth()-reach,wheelPx));
        wheelCy=Math.max(reach,Math.min(getHeight()-reach,wheelPy));
        wheelSector=-1;wheelOpen=true;
        wheelOpenAt=android.os.SystemClock.uptimeMillis();wheelGrowAt=wheelOpenAt+110;wheelLastFrame=0;wheelClosing=false;wheelAng=Float.NaN;
        // (0.0.1) the pouch and the box as the engine reads them now, a moment later: what was just spent or picked up
        final long abierta=wheelOpenAt;
        postDelayed(()->{if(wheelOpen && wheelOpenAt==abierta){loadWheelItems();invalidate();}},300);
        wheelSparks.clear();
        float u=wheelR/150f,r0=wheelR*.62f*.5f;
        for(int i=0;i<46;i++){  // (a ring of sparks as it opens)
            double a=wheelRnd.nextDouble()*Math.PI*2;float v=(30+wheelRnd.nextFloat()*60)*u;
            wheelSparks.add(new float[]{wheelCx+(float)Math.cos(a)*r0,wheelCy+(float)Math.sin(a)*r0,(float)Math.cos(a)*v,(float)Math.sin(a)*v,
                0,.35f+wheelRnd.nextFloat()*.45f,1.2f+wheelRnd.nextFloat()*1.4f,0});
        }
        invalidate();
    }
    private void dragPortWheel(float px,float py){
        // (0.2.0-beta) with the MHXX wheel, the finger on one of its four rhombi above it changes the wheel
        if(xxTabsShown){
            for(int k=0;k<ZaxMod.WHEEL_PAGES;k++){
                if(Math.hypot(px-xxTabX[k],py-xxTabY)<xxTabR*1.5f && k!=ZaxMod.wheelPage(getContext())){
                    ZaxMod.wheelPage(getContext(),k);
                    loadWheelItems();
                    wheelSector=-1;wheelPageAt=android.os.SystemClock.uptimeMillis();
                    performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                    invalidate();
                    return;
                }
            }
        }
        float dx=px-wheelPx,dy=py-wheelPy;
        int sector=-1;
        if(Math.hypot(dx,dy)>=wheelDead){
            double a=Math.toDegrees(Math.atan2(dx,-dy));  // 0 up, clockwise
            sector=(int)Math.floor(((a+360+22.5)%360)/45);
            wheelAng=(float)((a+360)%360);  // (the needle follows the finger itself, not only its slot)
        }
        if(sector!=wheelSector){
            wheelSector=sector;wheelSectorAt=android.os.SystemClock.uptimeMillis();
            if(sector>=0)performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            invalidate();
        }
    }
    private void closePortWheel(boolean use){
        int sector=wheelSector;
        wheelClosing=true;wheelCloseAt=android.os.SystemClock.uptimeMillis();wheelClosedSector=sector;
        wheelUsed=use && sector>=0 && wheelIds[sector]>0;
        if(wheelUsed){  // (sparks from the slot to the centre)
            double a=Math.toRadians(sector*45);float u=wheelR/150f,px=wheelCx+(float)Math.sin(a)*203*u,py=wheelCy-(float)Math.cos(a)*203*u;
            for(int i=0;i<40;i++){
                float x=px+(wheelRnd.nextFloat()-.5f)*28*u,y=py+(wheelRnd.nextFloat()-.5f)*28*u;
                wheelSparks.add(new float[]{x,y,(wheelCx-x)*3.2f,(wheelCy-y)*3.2f,0,.25f+wheelRnd.nextFloat()*.15f,1.5f+wheelRnd.nextFloat()*1.3f,1});
            }
        }
        wheelOpen=false;wheelSector=-1;invalidate();
        if(!use || sector<0 || wheelIds[sector]<=0)return;
        usePortWheel(wheelIds[sector],wheelNames[sector]);
    }
    /** The item on the bar (the engine puts it there), then the button that uses the bar's item; with the weapon out
     *  (but the sword and shield's, which uses items drawn) that button sheathes it first, and the item goes once it is
     *  away, as the mod's wheel does. */
    private void usePortWheel(int item,String name){
        int ticket=++wheelTicket;
        ZaxMod.wheelSelect(getContext(),item);  // (171: with the box's switch on, it may come out of the item box)
        boolean fromBox=false;
        for(int i=0;i<wheelIds.length && i<wheelFromBox.length;i++)if(wheelIds[i]==item && wheelFromBox[i])fromBox=true;
        final boolean boxed=fromBox;
        long start=android.os.SystemClock.uptimeMillis();
        post(new Runnable(){
            boolean sheathing;
            long sheathedAt;
            public void run(){
                if(ticket!=wheelTicket || !hunt)return;
                long now=android.os.SystemClock.uptimeMillis();
                int result=ZaxMod.wheelResult();
                if(result==0){if(now-start<1000)postDelayed(this,40);return;}
                if(result==2){
                    android.widget.Toast.makeText(getContext(),ZaxLang.t(ZaxMod.wheelBox(getContext())?"No queda en el baúl o la bolsa está llena":
                        "No llevas "+(name==null||name.isEmpty()?"ese objeto":name)),android.widget.Toast.LENGTH_SHORT).show();
                    return;
                }
                if(result!=1)return;
                if(boxed && !sheathing){  // (0.0.7) the notice: this one comes out of the item box
                    String n=name==null||name.isEmpty()?(ZaxLang.english()?"the item":"el objeto"):name;
                    android.widget.Toast.makeText(getContext(),ZaxLang.english()?"Taken from the item box: "+n:"Sacado del baúl: "+n,android.widget.Toast.LENGTH_SHORT).show();
                }
                boolean drawn=lastDrawn==1 && (worldFlags&ZaxWorldActions.SHEATHED)==0;
                if(drawn && lastWeapon!=1){
                    if(!sheathing){sheathing=true;sheathedAt=now;pulsePosture(ZaxMotorControls.Y);}
                    if(now-sheathedAt<1800)postDelayed(this,60);
                    return;
                }
                pulsePosture(ZaxMotorControls.Y);
            }
        });
    }
    // ── (0.2.0-beta, Zax: «los 2 pero en lugares diferentes») the item selection made of MHXX's HUD pieces (ZaxXXArt,
    // read from the player's MHXX texture pack): the bar that unfolds from the item bar's two ends, and the wheel of
    // eight on its own button. Without the pack, the bar is drawn by the app in the same shapes and the wheel is the
    // «Brújula» as before. Approved: docs/propuestas/2026-11-29-seleccion-objetos-xx.png.
    private static final int XX_GOLD=0xffd9b04a,XX_GOLD_HI=0xffffe08a,XX_INK=0xff221a0e,XX_IVORY=0xffefe9da,XX_DARK=0xff12100c;
    private boolean xxBar,xxBarClosing;
    private long xxBarAt,xxBarCloseAt,xxBarStepAt;
    private final java.util.ArrayList<ZaxMod.PouchEntry> xxBarItems=new java.util.ArrayList<>();
    private int xxBarStart,xxBarIndex;
    private float xxBarPos,xxBarCell;
    private final RectF xxBarRect=new RectF(),xxRect=new RectF();
    private boolean xxTabsShown;
    private final float[] xxTabX=new float[ZaxMod.WHEEL_PAGES];
    private float xxTabY,xxTabR;
    private long wheelPageAt;

    /** The bar unfolds over the game's item bar with the pouch's items, the one on the bar in the middle. False with an
     *  empty pouch (nothing to unfold). */
    private boolean openXXBar(){
        xxBarItems.clear();
        for(ZaxMod.PouchEntry p:ZaxMod.pouch())if(p.item>0 && p.count>0)xxBarItems.add(p);
        if(xxBarItems.isEmpty())return false;
        int slot=beltSlot();
        xxBarStart=0;
        for(int i=0;i<xxBarItems.size();i++)if(xxBarItems.get(i).slot==slot){xxBarStart=i;break;}
        int sw=beltSurface==null?getWidth():beltSurface.getWidth(),sh=beltSurface==null?getHeight():beltSurface.getHeight();
        xxBarRect.set(barBounds[0]*sw,barBounds[1]*sh,barBounds[2]*sw,barBounds[3]*sh);
        beltToControls.mapRect(xxBarRect);
        float density=getResources().getDisplayMetrics().density;
        xxBarCell=Math.max(density*46f,Math.min(density*70f,xxBarRect.height()*.62f));
        xxBarIndex=xxBarStart;xxBarPos=xxBarStart;
        xxBar=true;xxBarClosing=false;xxBarAt=android.os.SystemClock.uptimeMillis();xxBarStepAt=xxBarAt;
        ZaxXXArt.ready(getContext());
        performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        invalidate();
        return true;
    }
    /** The finger's slide since it went down: an item a cell (the strip follows it smoothly, the middle one snaps). */
    private void dragXXBar(float dx){
        if(!xxBar || xxBarClosing || xxBarItems.isEmpty())return;
        xxBarPos=xxBarStart-dx/(xxBarCell*.9f);
        int n=xxBarItems.size(),index=Math.floorMod(Math.round(xxBarPos),n);
        if(index!=xxBarIndex){
            xxBarIndex=index;xxBarStepAt=android.os.SystemClock.uptimeMillis();
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        }
        invalidate();
    }
    /** Lifting the finger: the middle item goes on the game's bar (the engine puts it there, as for the wheel); the bar
     *  stays a moment with its name and folds away. */
    private void closeXXBar(boolean choose){
        if(!xxBar || xxBarClosing)return;
        xxBarClosing=true;xxBarCloseAt=android.os.SystemClock.uptimeMillis();
        xxBarPos=Math.round(xxBarPos);
        if(choose && xxBarIndex!=xxBarStart && xxBarIndex<xxBarItems.size())ZaxMod.wheelSelect(xxBarItems.get(xxBarIndex).item);
        invalidate();
    }
    private void xxCount(Canvas c,int count,float x,float y,float size,int alpha){
        if(wheelText==null)wheelText=new android.text.TextPaint(Paint.ANTI_ALIAS_FLAG);
        wheelText.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);wheelText.setTextSize(size);
        wheelText.setTextAlign(Paint.Align.RIGHT);
        wheelWrite(c,Integer.toString(count),x,y,wheelAlpha(count>=10?0xffff5a46:0xffffffff,alpha/255f));
    }
    /** The gold name plate (the game's, or one drawn like it) with a name on it. */
    private void xxPlate(Canvas c,boolean xx,String name,float cx,float top,float h,float minW,int alpha){
        if(wheelText==null)wheelText=new android.text.TextPaint(Paint.ANTI_ALIAS_FLAG);
        wheelText.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);wheelText.setTextSize(h*.5f);wheelText.setTextAlign(Paint.Align.CENTER);
        float w=Math.max(minW,wheelText.measureText(name)+h*2f);
        xxRect.set(cx-w/2,top,cx+w/2,top+h);
        if(xx)ZaxXXArt.drawWide(c,ZaxXXArt.NAMEPLATE,xxRect,alpha);
        else{
            paint.setShader(null);paint.setStyle(Paint.Style.FILL);paint.setColor(wheelAlpha(0xffd8cc8a,alpha/255f));
            c.drawRoundRect(xxRect,h*.12f,h*.12f,paint);
            paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(Math.max(1.5f,h*.06f));paint.setColor(wheelAlpha(XX_GOLD,alpha/255f));
            c.drawRoundRect(xxRect,h*.12f,h*.12f,paint);
        }
        wheelText.setStyle(Paint.Style.FILL);wheelText.setColor(wheelAlpha(XX_INK,alpha/255f));
        c.drawText(name,cx,top+h*.68f,wheelText);
    }
    private void drawXXBar(Canvas c){
        if(xxBarItems.isEmpty()){xxBar=false;return;}
        long now=android.os.SystemClock.uptimeMillis();
        float open=wheelEase((now-xxBarAt)/170f),fade=1f;
        if(xxBarClosing){
            float t=(now-xxBarCloseAt-900)/260f;
            if(t>=1){xxBar=false;xxBarClosing=false;return;}
            if(t>0)fade=1-t;
        }
        boolean xx=ZaxXXArt.ready(getContext());
        int n=xxBarItems.size(),a=(int)(255*fade);
        float cell=xxBarCell,half=cell*2.75f*open;
        float cx=Math.max(cell*3.4f,Math.min(getWidth()-cell*3.4f,xxBarRect.centerX()));  // (its chevrons on the screen too)
        float cy=Math.max(cell*1.2f,Math.min(getHeight()-cell*1.4f,xxBarRect.centerY()-cell*.15f));
        paint.setColorFilter(null);paint.setShader(null);
        // the strip
        xxRect.set(cx-half,cy-cell*.42f,cx+half,cy+cell*.42f);
        if(xx)ZaxXXArt.drawWide(c,ZaxXXArt.PLAQUE,xxRect,a);
        else{
            paint.setStyle(Paint.Style.FILL);paint.setColor(wheelAlpha(XX_DARK,.88f*fade));c.drawRoundRect(xxRect,cell*.12f,cell*.12f,paint);
            paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(Math.max(1.5f,cell*.04f));paint.setColor(wheelAlpha(XX_GOLD,.8f*fade));
            c.drawRoundRect(xxRect,cell*.12f,cell*.12f,paint);
        }
        // the items under it, sliding with the finger; the farther from the middle, the dimmer
        float pos=xxBarClosing?Math.round(xxBarPos):xxBarPos;
        c.save();c.clipRect(xxRect);
        for(int k=(int)Math.floor(pos)-3;k<=(int)Math.floor(pos)+4;k++){
            float off=(k-pos)*cell*.9f*open;
            if(Math.abs(off)>half+cell*.4f)continue;
            ZaxMod.PouchEntry p=xxBarItems.get(Math.floorMod(k,n));
            float far=Math.min(1f,Math.abs(off)/(cell*1.9f));
            int al=(int)(a*(1-.6f*far));
            if(Math.abs(off)>cell*.45f){
                ZaxItemArt.draw(c,p.item,cx+off,cy,cell*.66f,al);
                xxCount(c,p.count,cx+off+cell*.36f,cy+cell*.34f,cell*.24f,al);
            }
        }
        c.restore();
        // the chevrons at its two ends
        float chH=cell*.5f;
        if(xx){
            ZaxXXArt.drawCentred(c,ZaxXXArt.CHEVRON,cx+half+chH*.55f,cy,chH,a);
            ZaxXXArt.drawMirrored(c,ZaxXXArt.CHEVRON,cx-half-chH*.55f,cy,chH,a);
        }else{
            paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(Math.max(2f,cell*.06f));paint.setColor(wheelAlpha(XX_IVORY,fade));
            for(int s2=-1;s2<=1;s2+=2){
                float ex=cx+s2*(half+chH*.35f);
                for(int j=0;j<2;j++){float bx=ex+s2*j*chH*.3f;c.drawLine(bx-s2*chH*.2f,cy-chH*.3f,bx,cy,paint);c.drawLine(bx,cy,bx-s2*chH*.2f,cy+chH*.3f,paint);}
            }
        }
        // the middle: the item box with the gold frame, the item that would go on the bar, its count
        ZaxMod.PouchEntry chosen=xxBarItems.get(Math.floorMod(xxBarIndex,n));
        float pop=1f+.12f*(float)Math.sin(Math.PI*Math.min(1f,(now-xxBarStepAt)/180f));
        float bh=cell*1.5f*pop,bw=bh*ZaxXXArt.BOX.width()/(float)ZaxXXArt.BOX.height(),by=cy-cell*.16f;
        xxRect.set(cx-bw/2,by-bh/2,cx+bw/2,by+bh/2);
        paint.setStyle(Paint.Style.FILL);paint.setColor(wheelAlpha(XX_DARK,.92f*fade));
        c.drawRoundRect(cx-bw*.36f,by-bh*.38f,cx+bw*.36f,by+bh*.2f,bw*.08f,bw*.08f,paint);
        if(xx)ZaxXXArt.draw(c,ZaxXXArt.BOX,xxRect,a);
        else{
            paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(Math.max(2f,cell*.07f));paint.setColor(wheelAlpha(XX_GOLD,fade));
            c.drawRoundRect(cx-bw*.42f,by-bh*.44f,cx+bw*.42f,by+bh*.26f,bw*.1f,bw*.1f,paint);
            wheelDiamond(cx,by+bh*.36f,bh*.09f);paint.setStyle(Paint.Style.FILL);c.drawPath(wheelPath,paint);
        }
        ZaxItemArt.draw(c,chosen.item,cx,by-bh*.1f,bh*.5f,a);
        xxCount(c,chosen.count,cx+bw*.4f,by+bh*.24f,cell*.3f,a);
        // its name on the plate under the strip
        String name=chosen.name==null||chosen.name.isEmpty()?"#"+chosen.item:chosen.name;
        xxPlate(c,xx,name,cx,cy+cell*.5f,cell*.44f,cell*2.6f,a);
        postInvalidateDelayed(FRAME_MS);
    }

    /** The wheel of eight with MHXX's pieces: the ring with two claws at the centre, the eight items on dark discs with a
     *  gold edge, the chosen one in the gold corners with a gold beam from the centre, the four wheels as four rhombi
     *  above (the finger slid onto one changes the wheel) and the chosen item's name on the gold plate below. */
    private void drawXXWheel(Canvas c){
        long now=android.os.SystemClock.uptimeMillis();
        float t=(now-wheelOpenAt)/1000f;
        float open=wheelEase(t/.2f),grow=wheelGrowAt==0?0:wheelEase((now-wheelGrowAt)/180f);
        float close=wheelClosing?wheelEase((now-wheelCloseAt)/200f):0;
        if(wheelClosing && close>=1){wheelClosing=false;wheelSparks.clear();xxTabsShown=false;return;}
        float scale=(.7f+.3f*grow)*open*(1-close),fade=Math.min(1f,open)*(1-close);
        // (the slots a fingertip wide at least: a third of the wheel's size, never under 24 dp)
        float slot=Math.max(wheelR*.3f,getResources().getDisplayMetrics().density*24f)*scale;
        float R=wheelR*1.15f*scale,cx=wheelCx,cy=wheelCy;
        int sector=wheelClosing?wheelClosedSector:wheelSector;
        int a=(int)(255*fade);
        paint.setColorFilter(null);paint.setShader(null);paint.setStrokeCap(Paint.Cap.ROUND);
        if(scale<=.01f){postInvalidateDelayed(FRAME_MS);return;}
        // a soft dark veil behind it
        paint.setStyle(Paint.Style.FILL);
        for(int j=4;j>=1;j--){paint.setColor(wheelAlpha(0xff000000,.12f*fade));c.drawCircle(cx,cy,R+slot*(1f+j*.45f),paint);}
        // the gold beam to the chosen item
        if(sector>=0){
            double ang=Math.toRadians(sector*45);
            float ex=cx+(float)Math.sin(ang)*R,ey=cy-(float)Math.cos(ang)*R;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(slot*.55f);paint.setColor(wheelAlpha(XX_GOLD,.18f*fade));c.drawLine(cx,cy,ex,ey,paint);
            paint.setStrokeWidth(slot*.28f);paint.setColor(wheelAlpha(XX_GOLD,.45f*fade));c.drawLine(cx,cy,ex,ey,paint);
            paint.setStrokeWidth(Math.max(2f,slot*.08f));paint.setColor(wheelAlpha(XX_GOLD_HI,fade));c.drawLine(cx,cy,ex,ey,paint);
        }
        // the eight
        for(int i=0;i<wheelIds.length;i++){
            double ang=Math.toRadians(i*45);
            boolean on=i==sector;
            float pop=on?1f+.2f*(float)Math.sin(Math.PI*Math.min(1f,(now-wheelSectorAt)/220f)):1f;
            float x=cx+(float)Math.sin(ang)*R,y=cy-(float)Math.cos(ang)*R,r=slot*(on?1.12f:1f)*pop;
            boolean empty=wheelIds[i]<=0;
            int count=empty?0:wheelCounts.getOrDefault(wheelIds[i],0);
            paint.setStyle(Paint.Style.FILL);paint.setColor(wheelAlpha(XX_DARK,.9f*fade));c.drawCircle(x,y,r,paint);
            paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(Math.max(1.5f,r*.06f));
            paint.setColor(wheelAlpha(empty||count==0?0xff6a6a6a:XX_GOLD,(on?1f:.75f)*fade));c.drawCircle(x,y,r,paint);
            if(!empty){
                ZaxItemArt.draw(c,wheelIds[i],x,y,r*1.45f,(int)(a*(count>0?1f:.4f)));
                if(count==0){
                    paint.setStrokeWidth(Math.max(2f,r*.12f));paint.setColor(wheelAlpha(0xffdc3228,.9f*fade));
                    c.drawLine(x-r*.55f,y-r*.55f,x+r*.55f,y+r*.55f,paint);c.drawLine(x+r*.55f,y-r*.55f,x-r*.55f,y+r*.55f,paint);
                }else xxCount(c,count,x+r*.85f,y+r*.75f,r*.42f,a);
            }
            if(on){
                float g=r*1.45f;
                xxRect.set(x-g,y-g,x+g,y+g);
                if(ZaxXXArt.ready(getContext()))ZaxXXArt.draw(c,ZaxXXArt.CORNERS,xxRect,a);
            }
        }
        // the ring at the centre
        ZaxXXArt.drawCentred(c,ZaxXXArt.RING,cx,cy,R*.62f,a);
        // the four wheels
        android.content.Context ctx=getContext();
        int page=ZaxMod.wheelPage(ctx);
        xxTabR=Math.max(getResources().getDisplayMetrics().density*13f,slot*.42f);
        xxTabY=cy-R-slot-xxTabR*2.1f;
        if(wheelText==null)wheelText=new android.text.TextPaint(Paint.ANTI_ALIAS_FLAG);
        wheelText.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);wheelText.setTextSize(xxTabR*.9f);wheelText.setTextAlign(Paint.Align.CENTER);
        float flash=1f-Math.min(1f,(now-wheelPageAt)/300f);
        for(int k=0;k<ZaxMod.WHEEL_PAGES;k++){
            float tx=cx+(k-1.5f)*xxTabR*2.7f;
            xxTabX[k]=tx;
            boolean cur=k==page;
            float h=xxTabR*2f*(cur?1f+.25f*flash:1f);
            ZaxXXArt.drawCentred(c,ZaxXXArt.RHOMBUS,tx,xxTabY,h,(int)(a*(cur?1f:.45f)));
            wheelText.setStyle(Paint.Style.FILL);wheelText.setColor(wheelAlpha(cur?XX_INK:XX_IVORY,fade));
            c.drawText(Integer.toString(k+1),tx,xxTabY+xxTabR*.32f,wheelText);
        }
        xxTabsShown=!wheelClosing;
        // the chosen item's name
        if(sector>=0 && wheelIds[sector]>0){
            String name=wheelNames[sector]==null||wheelNames[sector].isEmpty()?"#"+wheelIds[sector]:wheelNames[sector];
            xxPlate(c,true,name,cx,cy+R+slot*1.35f,slot*.8f,R*1.3f,a);
        }
        // where it was used, a short gold flash
        if(wheelClosing && wheelUsed){
            float k=(now-wheelCloseAt)/300f;
            if(k<1){paint.setStyle(Paint.Style.FILL);paint.setColor(wheelAlpha(XX_GOLD_HI,(1-k)*.3f));c.drawCircle(cx,cy,(.2f+.6f*k)*wheelR,paint);}
        }
        paint.setStrokeCap(Paint.Cap.BUTT);
        postInvalidateDelayed(FRAME_MS);
    }
    private android.text.TextPaint wheelText;
    private final android.graphics.Path wheelPath=new android.graphics.Path();
    private void wheelDiamond(float x,float y,float d){
        wheelPath.rewind();wheelPath.moveTo(x,y-d);wheelPath.lineTo(x+d,y);wheelPath.lineTo(x,y+d);wheelPath.lineTo(x-d,y);wheelPath.close();
    }
    /** A text with a dark edge, as the game writes over its picture. */
    private void wheelWrite(Canvas c,CharSequence s,float x,float y,int ink){
        android.text.TextPaint text=wheelText;
        text.setStyle(Paint.Style.STROKE);text.setStrokeWidth(Math.max(2f,text.getTextSize()*.2f));text.setStrokeJoin(Paint.Join.ROUND);
        text.setColor(0xe6000000);c.drawText(s,0,s.length(),x,y,text);
        text.setStyle(Paint.Style.FILL);text.setColor(ink);c.drawText(s,0,s.length(),x,y,text);
    }
    // (0.4.55, Zax: «lo que no entra, haz que entre») The wheel made of the game's own item bar (ZaxGameArt: the pieces
    // of its layout ui205 and its text font, read from the player's game as it runs; ZaxItemArt: the items' pictures),
    // each piece where the game's layout puts it about an item's picture: a slot is a neighbour of the bar (its plate,
    // mirrored on the right half as the bar's right side is, and the item at 22 pixels of the game's screen); the chosen
    // one is the bar's own middle (its plate with its two wings, the item at 24); every slot has the bar's count box
    // with its number in the game's letters, the game's red cross over an item that is not carried, and the chosen
    // item's name is on the bar's name plate, in the middle of the wheel. Nothing here is drawn by the app.
    // Until the game has given its pieces (or in a game whose files are not as measured), the wheel the app draws.
    private static final int W_GREEN0=0xff57e389,W_HIGH0=0xffd2ffdc,W_IVORY=0xffefe9da,W_LINE=0xffb9ae94,W_AMBER=0xffffc845;
    /** (171, Zax: «color del menú radial») The wheel's colour and its light: the player's (ZaxMod.wheelColor), or its green. */
    private int W_GREEN=W_GREEN0,W_HIGH=W_HIGH0;
    /** (171, Zax: «su rayo, el que parece línea, su color poder cambiar también») The needle's colour and its light: the
     *  player's (ZaxMod.wheelRayColor), or the wheel's. */
    private int W_RAY=W_GREEN0,W_RAY_HIGH=W_HIGH0;
    private static int claro(int c){
        int r=Color.red(c),g=Color.green(c),b=Color.blue(c);
        return Color.rgb(r+(255-r)*7/10,g+(255-g)*7/10,b+(255-b)*7/10);
    }
    private void colorRueda(){
        int c=ZaxMod.wheelColor(getContext());
        if(c==0){W_GREEN=W_GREEN0;W_HIGH=W_HIGH0;}
        else{W_GREEN=0xff000000|c;W_HIGH=claro(c);}
        int rayo=ZaxMod.wheelRayColor(getContext());
        if(rayo==0){W_RAY=W_GREEN;W_RAY_HIGH=W_HIGH;}
        else{W_RAY=0xff000000|rayo;W_RAY_HIGH=claro(rayo);}
    }
    private final android.graphics.Path wheelStrand=new android.graphics.Path();
    private final android.graphics.RectF wheelBox=new android.graphics.RectF();
    /** (0.4.59, Zax chose «D · Anillo trenzado») The wheel's button: a ring made of two strands braided around it, as the
     *  health's, with eight small rhombus knots for the eight slots and a ring with a dot at its middle; held, it all
     *  turns green and the strands run around. True while it should be drawn again (held). */
    private boolean drawWheelKey(Canvas c,float cx,float cy,float r,boolean on){
        float R=r*.76f,t=on?(android.os.SystemClock.uptimeMillis()%100000)/1000f:.6f;
        int ink=on?W_GREEN:W_IVORY;
        paint.setColorFilter(null);paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);paint.setColor(0xa8121110);c.drawCircle(cx,cy,R*1.14f,paint);
        if(on){paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(r*.2f);paint.setColor(wheelAlpha(W_GREEN,.22f));c.drawCircle(cx,cy,R,paint);}
        final int N=96;
        for(int pass=0;pass<2;pass++){   // two strands, half a turn apart, swelling and thinning as they twist
            float ph=pass==0?0f:(float)Math.PI;
            wheelStrand.rewind();
            for(int i=0;i<=N;i++){
                float q=(float)(i*2*Math.PI/N),rr=R+R*.07f*(float)Math.sin(8*q+ph+t*6),w=(.8f+2.4f*Math.abs((float)Math.cos(4*q+ph)))*r*.018f;
                float x=cx+(float)Math.cos(q)*(rr+w),y=cy+(float)Math.sin(q)*(rr+w);
                if(i==0)wheelStrand.moveTo(x,y);else wheelStrand.lineTo(x,y);
            }
            for(int i=N;i>=0;i--){
                float q=(float)(i*2*Math.PI/N),rr=R+R*.07f*(float)Math.sin(8*q+ph+t*6),w=(.8f+2.4f*Math.abs((float)Math.cos(4*q+ph)))*r*.018f;
                wheelStrand.lineTo(cx+(float)Math.cos(q)*(rr-w),cy+(float)Math.sin(q)*(rr-w));
            }
            wheelStrand.close();
            paint.setStyle(Paint.Style.FILL);paint.setColor(wheelAlpha(ink,pass==0?1f:.67f));c.drawPath(wheelStrand,paint);
        }
        paint.setStyle(Paint.Style.FILL);
        for(int k=0;k<8;k++){   // the eight knots: the slots; the top one larger and green while held
            double a=Math.toRadians(-90+45*k);float s0=R*.07f*(on && k==0?1.6f:1f);
            wheelDiamond(cx+(float)Math.cos(a)*R,cy+(float)Math.sin(a)*R,s0);
            paint.setColor(on && k==0?W_GREEN:W_IVORY);c.drawPath(wheelPath,paint);
        }
        paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(Math.max(1f,r*.035f));paint.setColor(W_IVORY);
        c.drawCircle(cx,cy,R*.14f,paint);
        paint.setStyle(Paint.Style.FILL);paint.setColor(ink);c.drawCircle(cx,cy,R*.065f,paint);
        return on;
    }
    /** (0.4.59, Zax: «que no sea muy grande», «se pueda ajustar su tamaño») the wheel's size follows its button's, the size
     *  the controls' editor gives it (its scale, 60 to 150 %), within the screen. */
    private float wheelRadius(Key k){
        float least=Math.min(getWidth(),getHeight());
        // (171, Zax: «una barra para que calibre el menú radial») its size, the player's per cent of its own
        return Math.max(least*.13f,Math.min(least*.3f,k.artSize*1.3f))*ZaxMod.wheelScale(getContext())/100f;
    }
    /** (0.4.59) In the controls' editor, a ghost of the wheel around its button: where it opens and how large. */
    private void drawWheelGhost(Canvas c,Key k){
        if(k==null || k.getVisibility()!=VISIBLE)return;
        float R=wheelRadius(k),u=R/150f,reach=R*1.8f;
        float cx=Math.max(reach,Math.min(getWidth()-reach,k.getLeft()+k.getWidth()*.5f));
        float cy=Math.max(reach,Math.min(getHeight()-reach,k.getTop()+k.touchSize*.5f));
        paint.setColorFilter(null);paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);paint.setColor(0x40161512);c.drawCircle(cx,cy,R,paint);
        paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(Math.max(1.5f,2*u));paint.setColor(0x80efe9da);c.drawCircle(cx,cy,R,paint);
        for(int i=0;i<8;i++){
            double a=Math.toRadians(i*45);float rr=R+45*u;
            wheelDiamond(cx+(float)Math.sin(a)*rr,cy-(float)Math.cos(a)*rr,36*u);
            paint.setColor(0x66efe9da);c.drawPath(wheelPath,paint);
        }
    }
    private static float wheelEase(float t){t=Math.max(0f,Math.min(1f,t));return 1-(1-t)*(1-t)*(1-t);}
    private static int wheelAlpha(int colour,float a){return ((int)(Math.max(0f,Math.min(1f,a))*((colour>>>24)&255))<<24)|(colour&0xffffff);}
    /** (0.4.59) The «Brújula»: the items' pictures read from the player's game (ZaxItemArt), everything else drawn here. */
    private void drawPortWheel(Canvas c){
        if(ZaxModKit.wheelOn(getContext()) && ZaxXXArt.ready(getContext())){drawXXWheel(c);return;}
        xxTabsShown=false;
        long now=android.os.SystemClock.uptimeMillis();
        float dt=wheelLastFrame==0?.016f:Math.min(.05f,(now-wheelLastFrame)/1000f);wheelLastFrame=now;
        float t=(now-wheelOpenAt)/1000f,u=wheelR/150f;
        float open=wheelEase(t/.22f),grow=wheelGrowAt==0?0:wheelEase((now-wheelGrowAt)/200f);
        float close=wheelClosing?wheelEase((now-wheelCloseAt)/220f):0;
        if(wheelClosing && close>=1 && wheelSparks.isEmpty()){wheelClosing=false;return;}
        float scale=(.62f+.38f*grow)*open*(1-close),R=wheelR*scale,cx=wheelCx,cy=wheelCy,fade=Math.min(1f,open)*(1-close);
        int sector=wheelClosing?wheelClosedSector:wheelSector;
        paint.setColorFilter(null);paint.setShader(null);paint.setStrokeCap(Paint.Cap.ROUND);
        if(scale>.01f){
            // the disc, its two rings and the rules between the slots, each with a small rhombus
            paint.setStyle(Paint.Style.FILL);paint.setColor(wheelAlpha(0xff161512,.86f*fade));c.drawCircle(cx,cy,R,paint);
            paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(2*u);paint.setColor(wheelAlpha(W_LINE,.85f*fade));c.drawCircle(cx,cy,R,paint);
            paint.setStrokeWidth(u);paint.setColor(wheelAlpha(W_LINE,.3f*fade));c.drawCircle(cx,cy,R*.9f,paint);
            for(int k=0;k<8;k++){
                double a=Math.toRadians(22.5+45*k);float sx=(float)Math.sin(a),sy=-(float)Math.cos(a);
                paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(2*u);paint.setColor(wheelAlpha(W_LINE,.7f*fade));
                c.drawLine(cx+sx*R*.78f,cy+sy*R*.78f,cx+sx*(R+10*u*scale),cy+sy*(R+10*u*scale),paint);
                wheelDiamond(cx+sx*R*.78f,cy+sy*R*.78f,3*u*scale);paint.setStyle(Paint.Style.FILL);paint.setColor(wheelAlpha(W_LINE,fade));c.drawPath(wheelPath,paint);
            }
            if(sector>=0 && grow>0){
                // the chosen slot's arc, glowing, with a light running along it
                float a0=sector*45-90,glow=grow*fade;
                wheelBox.set(cx-R-6*u,cy-R-6*u,cx+R+6*u,cy+R+6*u);
                paint.setStyle(Paint.Style.STROKE);paint.setStrokeCap(Paint.Cap.BUTT);
                paint.setStrokeWidth(24*u);paint.setColor(wheelAlpha(W_GREEN,.14f*glow));c.drawArc(wheelBox,a0-21,42,false,paint);
                paint.setStrokeWidth(16*u);paint.setColor(wheelAlpha(W_GREEN,.28f*glow));c.drawArc(wheelBox,a0-21,42,false,paint);
                paint.setStrokeWidth(10*u);paint.setColor(wheelAlpha(W_GREEN,glow));c.drawArc(wheelBox,a0-21,42,false,paint);
                float run=(t*1.5f)%1f;paint.setColor(wheelAlpha(W_HIGH,glow));c.drawArc(wheelBox,a0-21+42*run-4,8,false,paint);
                paint.setStrokeCap(Paint.Cap.ROUND);
                // the needle: three strands from the centre, still at both ends, swinging and twisting between
                float ang=(float)Math.toRadians(wheelClosing||Float.isNaN(wheelAng)?sector*45:wheelAng);
                // (Zax: «que su barra toque el icono y haga brillar el rombo») as long as to the chosen rhombus's inner tip
                float ux=(float)Math.sin(ang),uy=-(float)Math.cos(ang),nx=-uy,ny=ux;
                float popNow=1f+.28f*(float)Math.sin(Math.PI*Math.min(1f,(now-wheelSectorAt)/260f));
                float L=R+(45+8*grow)*u*scale-(36+7*grow)*u*scale*popNow*.95f;
                final float[][] strands={{1f,1.6f,7f,0f,5.5f,1f},{.75f,2.1f,-5.5f,2.1f,4f,.75f},{.5f,1.2f,9f,4f,3f,.6f}};
                float[] tx=new float[25],ty=new float[25],bx=new float[25],by=new float[25];
                for(float[] st:strands){
                    for(int i=0;i<25;i++){
                        float q=i/24f,env=(float)Math.pow(Math.sin(Math.PI*q),.9);
                        float off=7*u*scale*st[0]*env*(float)Math.sin(2*Math.PI*st[1]*q-t*st[2]+st[3]);
                        float tw=Math.abs((float)Math.cos(2*Math.PI*st[1]*.6f*q-t*st[2]*.7f+st[3]*1.7f));
                        float w=(.6f+st[4]*(.3f+.7f*tw))*(.35f+.65f*(float)Math.pow(env,.4))*(1-.6f*q)*.5f*u*scale;
                        float x=cx+ux*L*q+nx*off,y=cy+uy*L*q+ny*off;
                        tx[i]=x+nx*w;ty[i]=y+ny*w;bx[i]=x-nx*w;by[i]=y-ny*w;
                    }
                    wheelStrand.rewind();wheelStrand.moveTo(tx[0],ty[0]);
                    for(int i=1;i<25;i++)wheelStrand.lineTo(tx[i],ty[i]);
                    for(int i=24;i>=0;i--)wheelStrand.lineTo(bx[i],by[i]);
                    wheelStrand.close();
                    paint.setStyle(Paint.Style.FILL);paint.setColor(wheelAlpha(W_RAY,st[5]*glow));c.drawPath(wheelStrand,paint);
                    wheelStrand.rewind();wheelStrand.moveTo((tx[0]+bx[0])/2,(ty[0]+by[0])/2);
                    for(int i=1;i<25;i++)wheelStrand.lineTo((tx[i]+bx[i])/2,(ty[i]+by[i])/2);
                    paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(Math.max(1f,u));paint.setColor(wheelAlpha(W_RAY_HIGH,.8f*st[5]*glow));c.drawPath(wheelStrand,paint);
                }
                // its tip, a small lance that pulses, and sparks trailing from it
                float pulse=.8f+.2f*(float)Math.sin(t*9),ex=cx+ux*L,ey=cy+uy*L,s0=7*u*scale*pulse;
                wheelStrand.rewind();wheelStrand.moveTo(ex+ux*s0*1.4f,ey+uy*s0*1.4f);wheelStrand.lineTo(ex+nx*s0*.5f,ey+ny*s0*.5f);
                wheelStrand.lineTo(ex-ux*s0*.6f,ey-uy*s0*.6f);wheelStrand.lineTo(ex-nx*s0*.5f,ey-ny*s0*.5f);wheelStrand.close();
                paint.setStyle(Paint.Style.FILL);paint.setColor(wheelAlpha(W_RAY_HIGH,glow));c.drawPath(wheelStrand,paint);
                if(!wheelClosing)for(int i=0;i<2;i++){
                    double a=wheelRnd.nextDouble()*Math.PI*2;float v=(8+wheelRnd.nextFloat()*32)*u;
                    wheelSparks.add(new float[]{ex+(wheelRnd.nextFloat()-.5f)*12*u,ey+(wheelRnd.nextFloat()-.5f)*12*u,(float)Math.cos(a)*v,
                        (float)Math.sin(a)*v-15*u,0,.3f+wheelRnd.nextFloat()*.3f,1f+wheelRnd.nextFloat(),0});
                }
            }
            // the slots: a rhombus with the item's picture from the game, its count, and the game's red cross over one
            // not carried; the chosen one lifts outward, larger, green
            if(wheelText==null)wheelText=new android.text.TextPaint(Paint.ANTI_ALIAS_FLAG);
            for(int pass=0;pass<2;pass++){
                for(int i=0;i<wheelIds.length;i++){
                    boolean on=i==sector && grow>0;
                    if(on!=(pass==1))continue;
                    double a=Math.toRadians(i*45);float sx=(float)Math.sin(a),sy=-(float)Math.cos(a);
                    // (Zax: larger, the pictures fill them; the one chosen pops, a quarter larger for an instant, as the finger reaches it)
                    float pop=on?1f+.28f*(float)Math.sin(Math.PI*Math.min(1f,(now-wheelSectorAt)/260f)):1f;
                    float rr=R+(45+(on?8*grow:0))*u*scale,x=cx+sx*rr,y=cy+sy*rr,half=(36+(on?7*grow:0))*u*scale*pop;
                    boolean empty=wheelIds[i]<=0;
                    int count=empty?0:wheelCounts.getOrDefault(wheelIds[i],0);
                    wheelDiamond(x,y,half);
                    if(on){  // (it shines where the needle touches it: a wide soft glow, then a brighter one)
                        float beat=.75f+.25f*(float)Math.sin(t*8);
                        paint.setStyle(Paint.Style.STROKE);
                        paint.setStrokeWidth(18*u);paint.setColor(wheelAlpha(W_GREEN,.16f*fade*beat));c.drawPath(wheelPath,paint);
                        paint.setStrokeWidth(10*u);paint.setColor(wheelAlpha(W_GREEN,.34f*fade*beat));c.drawPath(wheelPath,paint);
                    }
                    paint.setStyle(Paint.Style.FILL);paint.setColor(wheelAlpha(on?0xff2f6b44:0xff161512,.95f*fade));c.drawPath(wheelPath,paint);
                    if(on){paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(3*u);paint.setColor(wheelAlpha(W_HIGH,.9f*fade));c.drawPath(wheelPath,paint);}
                    paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(2*u);paint.setColor(wheelAlpha(on?W_GREEN:W_LINE,(empty?.45f:1f)*fade));c.drawPath(wheelPath,paint);
                    if(empty)continue;
                    ZaxItemArt.draw(c,wheelIds[i],x,y,half*1.85f,(int)(255*fade*(count>0?1f:.45f)));
                    if(count==0)ZaxItemArt.draw(c,ZaxItemArt.sheetPiece(1,217,22,22,0xffff0000),x,y,half*1.6f,(int)(255*fade));
                    if(grow>.5f){
                        wheelText.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);wheelText.setTextSize(Math.max(9f,half*.62f));
                        wheelText.setTextAlign(Paint.Align.CENTER);
                        wheelWrite(c,Integer.toString(count),x+half*.62f,y+half*.86f,wheelAlpha(count>0?W_AMBER:0xffb0b0b0,fade));
                    }
                }
            }
            // the hub, a dot that beats where the strands begin, and the chosen item's name with what is left of it
            paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(2*u);paint.setColor(wheelAlpha(W_IVORY,fade));c.drawCircle(cx,cy,10*u*scale,paint);
            if(sector>=0 && grow>0){
                paint.setStyle(Paint.Style.FILL);paint.setColor(wheelAlpha(W_HIGH,grow*fade));
                c.drawCircle(cx,cy,(3.5f+.8f*(float)Math.sin(t*9))*u*scale,paint);
            }
            if(sector>=0 && grow>.3f && wheelIds[sector]>0){
                String name=wheelNames[sector]==null||wheelNames[sector].isEmpty()?"#"+wheelIds[sector]:wheelNames[sector];
                int count=wheelCounts.getOrDefault(wheelIds[sector],0);
                wheelText.setTypeface(android.graphics.Typeface.DEFAULT);wheelText.setTextAlign(Paint.Align.CENTER);
                wheelText.setTextSize(17*u*scale);
                CharSequence shown=android.text.TextUtils.ellipsize(name,wheelText,R*1.5f,android.text.TextUtils.TruncateAt.END);
                wheelWrite(c,shown,cx,cy+44*u*scale,wheelAlpha(W_IVORY,fade));
                wheelText.setTextSize(14*u*scale);
                boolean boxed=sector<wheelFromBox.length && wheelFromBox[sector];
                boolean en=ZaxLang.english();
                wheelWrite(c,count>0?(boxed?(en?"From the item box · "+count+" left":"Del baúl · quedan "+count):(en?count+" left":"Quedan "+count)):(en?"You don't carry it":"No llevas"),
                    cx,cy+64*u*scale,wheelAlpha(count>0?W_AMBER:0xffff5046,fade));
            }
        }
        // the flash where it was used
        if(wheelClosing && wheelUsed){
            float k=(now-wheelCloseAt)/300f;
            if(k<1){
                paint.setStyle(Paint.Style.FILL);
                for(int j=3;j>=1;j--){paint.setColor(wheelAlpha(W_AMBER,(1-k)*.22f));c.drawCircle(cx,cy,(20+60*k)*u*j/3f,paint);}
            }
        }
        // the sparks
        paint.setStyle(Paint.Style.FILL);
        for(int i=wheelSparks.size()-1;i>=0;i--){
            float[] p=wheelSparks.get(i);
            p[4]+=dt;
            if(p[4]>=p[5]){wheelSparks.remove(i);continue;}
            p[0]+=p[2]*dt;p[1]+=p[3]*dt;p[2]*=.96f;p[3]*=.96f;
            float life=1-p[4]/p[5];int col=p[7]>0?W_AMBER:W_GREEN;
            paint.setColor(wheelAlpha(col,.25f*life));c.drawCircle(p[0],p[1],p[6]*2.4f*u,paint);
            paint.setColor(wheelAlpha(col,life));c.drawCircle(p[0],p[1],p[6]*u,paint);
        }
        paint.setStrokeCap(Paint.Cap.BUTT);
        postInvalidateDelayed(FRAME_MS);
    }
    // ---- (0.2.0-beta, candidate 96) «Tipo de control» and «Mandos»
    /** Which keys the type in use shows: Zax Control's as always; Clásico 3DS the console's; a Custom profile its base's
     *  and its own lab buttons (when theirs «Cuándo sale» says). The gear and «skip the scene» stay with every type. */
    private boolean filtroTipo(Key k,boolean visible,boolean combat,boolean sheathed){
        // (171, Zax, 6-12: «el tema de añadir el botón no se figura en el mapa principal») the buttons made in the lab
        // show with the type they were made in: Zax Control's, Clásico 3DS's or a Custom profile's (aplicarTipo)
        if(k.mode==4)return k.def!=null &&
                (editor!=null || ZaxTipoControl.visible(k.def,hunt,combat,sheathed,lastWeapon,worldFlags));
        if(k.mode==3)return baseActiva==ZaxTipoControl.BASE_CLASICO && (editor!=null || (worldFlags&ZaxWorldActions.CINEMATIC)==0);
        if(baseActiva==ZaxTipoControl.BASE_ZAX)return visible;
        // (171, Zax chose proposal B: «…y haya el bloqueo para correr con dicho estilo») Clásico 3DS has the run's lock
        // too: a key of its own by the stick, in the console keys' style
        if(k.id.equals("carrera") && baseActiva==ZaxTipoControl.BASE_CLASICO)return visible;
        // (171: the lock key too; and the fast talk's key, in every conversation with every type)
        if(k.id.equals("ajustes")||k.id.equals("cinematica")||k==joystick||k==target||k==fastTalk)return visible;
        if(k.id.equals("casa"))return baseActiva==ZaxTipoControl.BASE_BLANCO && visible;
        return false;
    }
    /** The type (and the Custom profile) chosen in the menu: its keys made, every key to its type's place. */
    private void aplicarTipo(){
        android.content.Context c=getContext();
        reset();
        tipoActivo=ZaxTipoControl.tipo(c);
        perfilActivo=tipoActivo==ZaxTipoControl.CUSTOM?ZaxTipoControl.perfil(c):null;
        baseActiva=tipoActivo==ZaxTipoControl.CLASICO?ZaxTipoControl.BASE_CLASICO:
                   perfilActivo!=null?perfilActivo.optInt("base",ZaxTipoControl.BASE_ZAX):ZaxTipoControl.BASE_ZAX;
        prefijo=perfilActivo!=null?ZaxTipoControl.prefijo(perfilActivo):"";
        for(Key k:propias){if(k.propio!=null)k.propio.soltarTodo();all.remove(k);removeView(k);}
        propias.clear();propiasBits=0;
        // (171, Zax: «los botones creados en 3DS se quedan en 3DS, no figuran en el otro tipo») each type its own
        JSONObject conBotones=perfilActivo!=null?perfilActivo:ZaxTipoControl.portador(c,tipoActivo);
        org.json.JSONArray botones=conBotones==null?null:conBotones.optJSONArray("botones");
        for(int i=0;botones!=null && i<botones.length();i++){
            JSONObject b=botones.optJSONObject(i);if(b==null)continue;
            float d=.10f*Math.max(60,Math.min(ZaxHudScene.SCALE_MAX,b.optInt("tam",100)))/100f;
            Key k=key("p_"+b.optInt("id",i),ZaxTipoControl.nombre(b),null,NO_INPUT,.60f+.085f*(i%4),.28f+.16f*((i/4)%4),d,4);
            k.def=b;
            k.propio=new ZaxTipoControl.Ejecucion(b,new ZaxTipoControl.Ejecucion.Salida(){
                public void cambio(int bits){
                    int t=0;for(Key q:propias)if(q.propio!=null)t|=q.propio.bits();
                    propiasBits=t;submit();k.invalidate();
                }
                public void funcion(int f,boolean abajo){funcionPropia(f,abajo);k.invalidate();}
            });
            propias.add(k);
        }
        for(Key k:all)k.readPosition();
        configurarPalanca(layout.optJSONObject("joystick"));   // (171: the stick is the type's own)
        configurarCarrera(layout.optJSONObject("joystick"));  // (171: the run is the type's own)
        aplicarColor();
        refresh();submit();requestLayout();invalidate();
    }
    /** (98, Zax: «que se pueda calibrar color el tema de botones… pero que tenga coherencia») One colour for every key:
     *  each key's picture multiplied by it (its ivory takes the colour, its dark disc stays dark); 0 leaves them as drawn. */
    private void aplicarColor(){
        int c=ZaxTipoControl.colorBotones(getContext());
        Paint capa=null;
        if(c!=0){capa=new Paint();capa.setColorFilter(new LightingColorFilter(0xff000000|c,0));}
        for(Key k:all)k.setLayerType(c!=0?LAYER_TYPE_HARDWARE:LAYER_TYPE_NONE,capa);
        invalidate();
    }
    public static void aplicarColorEn(Activity a){ZaxMotorControls v=overlay(a);if(v!=null)v.aplicarColor();}
    /** The controls' own size, for a preview of the same shape; null before they are laid out. */
    static float[] medida(Activity a){
        ZaxMotorControls v=overlay(a);
        return v==null||v.getWidth()<=0||v.getHeight()<=0?null:new float[]{v.getWidth(),v.getHeight()};
    }
    /** The keys as they are now, drawn into a preview's canvas (already scaled to the controls' size). */
    static void dibujarVista(Activity a,Canvas c){
        ZaxMotorControls v=overlay(a);
        if(v==null||v.getWidth()<=0)return;
        for(Key k:v.all){
            if(k.getVisibility()!=VISIBLE)continue;
            c.save();c.translate(k.getLeft(),k.getTop());
            int capa=c.saveLayerAlpha(0,0,k.getWidth(),k.getHeight(),Math.round(k.getAlpha()*255));
            int color=ZaxTipoControl.colorBotones(a);
            if(color!=0){
                Paint p=new Paint();p.setColorFilter(new LightingColorFilter(0xff000000|color,0));
                c.restoreToCount(capa);capa=c.saveLayer(0,0,k.getWidth(),k.getHeight(),p);
            }
            k.draw(c);
            c.restoreToCount(capa);c.restore();
        }
    }
    // (98) in the editor: two fingers anywhere change the chosen key's size, on the game itself
    private boolean pellizcando;
    private float pellizco0;
    private int escala0;
    private boolean pellizco(MotionEvent e){
        int a=e.getActionMasked();
        if(!pellizcando){
            if(a!=MotionEvent.ACTION_POINTER_DOWN || e.getPointerCount()!=2 || selected==null)return false;
            pellizcando=true;escala0=selected.scale;
            pellizco0=Math.max(1f,(float)Math.hypot(e.getX(0)-e.getX(1),e.getY(0)-e.getY(1)));
            if(dragging!=null){dragging.releasePointer();dragging=null;}
            return true;
        }
        if(a==MotionEvent.ACTION_MOVE && e.getPointerCount()>=2 && selected!=null){
            float d=(float)Math.hypot(e.getX(0)-e.getX(1),e.getY(0)-e.getY(1));
            int s=Math.max(60,Math.min(ZaxHudScene.SCALE_MAX,Math.round(escala0*d/pellizco0)));
            if(s!=selected.scale){
                selected.scale=s;selected.diameter=selected.defaultDiameter*s/100f;
                editor.show(selected.scale,selected.opacity,selected.touchPercent);requestLayout();
            }
        }else if(a==MotionEvent.ACTION_UP||a==MotionEvent.ACTION_CANCEL)pellizcando=false;
        return true;
    }
    private void funcionPropia(int f,boolean abajo){
        if(!ready)return;
        switch(f){
            case 0:if(abajo && hunt){if(modLock)pressModLock();else updateTarget(targetLock(true));}break;
            case 1:if(abajo && (worldFlags&ZaxWorldActions.CINEMATIC)!=0)skipCinematic();break;
            case 2:if(abajo){reset();((ZaxJuego)getContext()).abrirAjustes();}break;
            case 3:ZaxMod.holdKick(abajo);break;
            case 4:ZaxMod.holdFastTalk(abajo);break;
            default:break;
        }
    }
    /** A lab button's finger, and the C stick of «Clásico 3DS» (dragged from its centre, let go back to rest). */
    private boolean toqueTipo(Key k,MotionEvent e){
        int a=e.getActionMasked();
        if(a==MotionEvent.ACTION_DOWN){
            k.pointer=e.getPointerId(0);k.pressedMask=NO_INPUT;k.pressedAt=e.getEventTime();
            ZaxTouchBurst.emit(k,e.getX(),e.getY(),k.artSize*.5f);
            k.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            k.cAbajoX=e.getRawX();k.cAbajoY=e.getRawY();
            if(k.propio!=null)k.propio.abajo(e.getRawX(),e.getRawY());
            k.invalidate();
        }else if(a==MotionEvent.ACTION_MOVE && k.pointer>=0){
            if(k.propio!=null)k.propio.mover(e.getRawX(),e.getRawY(),k.artSize*.45f);
            else {
                float r=Math.max(1,k.artSize*.9f);
                float dx=Math.max(-1,Math.min(1,(e.getRawX()-k.cAbajoX)/r)),dy=Math.max(-1,Math.min(1,(e.getRawY()-k.cAbajoY)/r));
                if(ready)ZaxMod.cstick(Math.round(dx*156),Math.round(-dy*156));
            }
        }else if(a==MotionEvent.ACTION_UP||a==MotionEvent.ACTION_CANCEL||
                (a==MotionEvent.ACTION_POINTER_UP && e.getPointerId(e.getActionIndex())==k.pointer)){
            k.releasePointer();
        }
        return true;
    }
    private final Paint tipoPaint=new Paint(Paint.ANTI_ALIAS_FLAG);
    /** (171) Clásico 3DS's run lock before the player places it: on the stick's rim, up and to the right. */
    private float[] seguroClasico(String id){
        if(!id.equals("carrera") || baseActiva!=ZaxTipoControl.BASE_CLASICO || joystick==null || getWidth()<=0 || getHeight()<=0)
            return id.equals("carrera") && baseActiva==ZaxTipoControl.BASE_CLASICO?new float[]{.197f,.675f}:null;
        float ring=joystick.artSize*.5f;
        if(ring<=0)return new float[]{.197f,.675f};
        return new float[]{Math.min(1f,joystick.x+ring*.71f/getWidth()),Math.max(0f,joystick.y-ring*.71f/getHeight())};
    }
    private android.graphics.DashPathEffect trazoPalanca;
    private float trazoPalancaRadio;
    /** (171, Zax, proposal B «pero sin iconos, ese círculo que sea oscuro y ya») Clásico 3DS's stick, one more of its keys:
     *  a dark disc with their pale rim, no picture; its base a thin broken ring, faint until the finger is on it; a
     *  second rim while the run is locked. */
    private void dibujoPalancaClasica(Canvas c,float mid,float rad){
        float x=cx/156f,y=cy/156f;
        float m=Math.min(1f,(float)Math.hypot(x,y));
        boolean tocada=motion.owner>=0 || m>0 || editor!=null;
        Paint p=tipoPaint;p.setShader(null);
        if(trazoPalanca==null || trazoPalancaRadio!=rad){
            trazoPalanca=new android.graphics.DashPathEffect(new float[]{rad*.11f,rad*.075f},0);trazoPalancaRadio=rad;
        }
        p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(Math.max(1.5f,rad*.022f));p.setColor(tocada?0xd0f2ece0:0x40f2ece0);
        p.setPathEffect(trazoPalanca);c.drawCircle(mid,rad,rad*.97f,p);p.setPathEffect(null);
        float kr=rad*.50f,tx=mid+x*rad*.47f,ty=rad-y*rad*.47f;
        p.setStyle(Paint.Style.FILL);p.setColor(0xc41c1c20);c.drawCircle(tx,ty,kr,p);
        p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(Math.max(2,kr*.07f));p.setColor(0xfff2ece0);c.drawCircle(tx,ty,kr*.97f,p);
        if(sprint.locked()){p.setStrokeWidth(Math.max(1.5f,kr*.045f));c.drawCircle(tx,ty,kr*.84f,p);}
        p.setStyle(Paint.Style.FILL);
    }
    /** (171) Its run lock: a small dark key, no picture; pale all over while the run is locked. */
    private void dibujoSeguroClasico(Key k,Canvas c,float mid,float rad){
        boolean on=sprint.locked() && editor==null,abajo=k.pointer>=0;
        Paint p=tipoPaint;p.setShader(null);p.setPathEffect(null);
        p.setStyle(Paint.Style.FILL);p.setColor(on?0xfff2ece0:abajo?0xcc5a5a60:0xc41c1c20);c.drawCircle(mid,rad,rad*.94f,p);
        p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(Math.max(2,rad*.08f));p.setColor(0xfff2ece0);c.drawCircle(mid,rad,rad*.94f,p);
        p.setStyle(Paint.Style.FILL);
    }
    /** «Clásico 3DS»'s keys (a letter, a pill for the shoulders and START / SELECT) and the lab's buttons. */
    private void dibujoTipo(Key k,Canvas c,float mid,float rad){
        Paint p=tipoPaint;
        boolean abajo=k.pointer>=0 || (k.propio!=null && (k.propio.bits()!=0 || k.propio.encendido()));
        // (142, Zax: «como en Citra… ocupa esas skin de controles») a classic key the player's style draws: its picture,
        // a little smaller and lit while pressed, instead of the port's letter
        Bitmap skin=k.letra!=null && k.id.startsWith("c_")?images.get("clasico_"+k.id.substring(2)):null;
        if(skin!=null){
            float h=rad*(abajo?.90f:.98f);
            android.graphics.RectF caja=new android.graphics.RectF(mid-h,rad-h,mid+h,rad+h);
            if(abajo){p.setStyle(Paint.Style.FILL);p.setColor(0x40ffffff);c.drawCircle(mid,rad,rad*.98f,p);}
            c.drawBitmap(skin,null,caja,paint);
            return;
        }
        int borde=k.def!=null?ZaxTipoControl.borde(k.def):0xffd8cfb0;
        int forma=k.def!=null?k.def.optInt("forma",0):(k.letra.length()>1 && !k.letra.equals("ZL") && !k.letra.equals("ZR")?1:
                   k.letra.equals("L")||k.letra.equals("R")||k.letra.equals("ZL")||k.letra.equals("ZR")?1:0);
        android.graphics.RectF r=new android.graphics.RectF(mid-rad*.96f,rad-(forma==1?rad*.52f:rad*.96f),mid+rad*.96f,rad+(forma==1?rad*.52f:rad*.96f));
        float esquina=forma==0?rad:forma==1?rad*.52f:rad*.24f;
        p.setStyle(Paint.Style.FILL);p.setColor(abajo?0xcc6a4a1c:0x9c1c1c20);
        c.drawRoundRect(r,esquina,esquina,p);
        p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(Math.max(2,rad*(abajo?.09f:.06f)));p.setColor(abajo?0xffffb347:borde);
        c.drawRoundRect(r,esquina,esquina,p);
        p.setStyle(Paint.Style.FILL);
        if(k.letra!=null){
            if(k.id.equals("c_palancac")){
                p.setColor(0xffd8cfb0);c.drawCircle(mid,rad,rad*.34f,p);
                p.setColor(0xff1c1c20);p.setTextSize(rad*.42f);p.setTextAlign(Paint.Align.CENTER);
                c.drawText("C",mid,rad+rad*.15f,p);return;
            }
            p.setColor(abajo?0xffffe2a8:0xfff2ece0);p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            p.setTextSize(rad*(k.letra.length()>2?.40f:k.letra.length()==2?.62f:.80f));
            c.drawText(k.letra,mid,rad-(p.descent()+p.ascent())/2,p);
            return;
        }
        // (171, Zax: «no quiero iconos, solo que sea A + B, o Y+A, A+B+Y…») its face: the letters of what it sends, as
        // large as fit in it
        String cara=ZaxTipoControl.cara(k.def);
        p.setColor(abajo?0xffffe2a8:0xfff2ece0);p.setTextAlign(Paint.Align.CENTER);
        p.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        float tam=rad*.72f,ancho=r.width()*.82f;
        p.setTextSize(tam);
        while(tam>rad*.20f && p.measureText(cara)>ancho){tam*=.92f;p.setTextSize(tam);}
        c.drawText(cara,mid,rad-(p.descent()+p.ascent())/2,p);
        if(k.def.optBoolean("verNombre",true)){
            String n=ZaxTipoControl.nombre(k.def);
            if(n.equals(cara))n="";  // (0.0.5c: a name that is only its letters is not drawn twice)
            p.setTextAlign(Paint.Align.CENTER);p.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);p.setTextSize(Math.max(9,rad*.26f));
            p.setColor(0xd0000000);c.drawText(n,mid+1,rad*1.74f+1,p);
            p.setColor(0xfff2ece0);c.drawText(n,mid,rad*1.74f,p);
        }
    }
    /** (Zax approved «Cambio rápido») The gear held a second: the types (and the Custom profiles) to switch to. */
    private void cambioRapido(View ancla){
        android.content.Context c=getContext();
        android.widget.PopupMenu m=new android.widget.PopupMenu(c,ancla);
        int tipo=ZaxTipoControl.tipo(c);
        m.getMenu().add(0,0,0,(tipo==ZaxTipoControl.ZAX?"✓ ":"")+"Zax Control");
        m.getMenu().add(0,1,1,(tipo==ZaxTipoControl.CLASICO?"✓ ":"")+ZaxLang.t("Control básico"));  // (0.0.5c: Custom is gone)
        m.setOnMenuItemClickListener(item->{
            int id=item.getItemId();
            if(id>=10){ZaxTipoControl.actual(c,id-10);ZaxTipoControl.tipo(c,ZaxTipoControl.CUSTOM);}
            else ZaxTipoControl.tipo(c,id);
            aplicarTipo();
            return true;
        });
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        reset();m.show();
    }
    public static void aplicarTipoEn(Activity a){ZaxMotorControls v=overlay(a);if(v!=null)v.aplicarTipo();}
    /** (135) A new style of the buttons, or the port's again (ZaxEstiloBotones): drawn at once. */
    static void recargarEstilo(Activity a){
        ZaxMotorControls v=overlay(a);
        if(v==null)return;
        ZaxEstiloBotones.aplicar(a,v.images,v.estiloBase);
        v.cargarArma();  // (142: the weapon's live buttons, with the new style or without it)
        for(Key key:v.all)key.invalidate();
        v.invalidate();
    }
    private void avisoMando(float[] v){
        Activity a=(Activity)getContext();
        FrameLayout host=a.findViewById(android.R.id.content);
        if(host==null)return;
        int fam=ZaxMandos.familia(a,v);
        String n=ZaxMandos.nombre();if(n.isEmpty())n=ZaxLang.english()?"Controller":"Mando";
        String par=ZaxMandos.nombreEntrada(fam,ZaxMandos.ATRAS)+" + "+ZaxMandos.nombreEntrada(fam,ZaxMandos.INICIO);
        TextView t=new TextView(a);
        t.setText(ZaxLang.english()?n+" connected\nPort menu: hold "+par+" together":n+" conectado\nMenú del port: pulsa "+par+" a la vez");
        t.setTextColor(0xff000000);t.setTextSize(15);t.setTypeface(Typeface.DEFAULT_BOLD);t.setGravity(Gravity.CENTER);
        float d=getResources().getDisplayMetrics().density;
        t.setPadding(Math.round(18*d),Math.round(10*d),Math.round(18*d),Math.round(10*d));
        android.graphics.drawable.GradientDrawable g=new android.graphics.drawable.GradientDrawable();g.setCornerRadius(0);
        g.setColor(0xffffffff);g.setStroke(Math.round(2*d),0xff000000);t.setBackground(g);
        FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(-2,-2,Gravity.TOP|Gravity.CENTER_HORIZONTAL);lp.topMargin=Math.round(28*d);
        host.addView(t,lp);
        t.setAlpha(0f);t.setTranslationY(-20*d);
        t.animate().alpha(1f).translationY(0).setDuration(220).start();
        t.postDelayed(()->t.animate().alpha(0f).setDuration(400).withEndAction(()->{if(t.getParent() instanceof ViewGroup)((ViewGroup)t.getParent()).removeView(t);}).start(),5500);
    }
    /** The controller: the touch controls step aside while it is used, its button opens the port's menu, its wheel. */
    private int mandosAntes=-1;
    private void pollMando(){
        float[] v=ZaxMandos.vivo();
        if(v==null)return;
        // (0.0.5c, Zax: «cuando se conecte el mando, que salga una notificación… para acceder al menú del port pulsa
        // tal») a controller arrives: who it is and how its pair opens the port's menu, in its own names
        int ahora=(int)v[0];
        if(mandosAntes>=0 && ahora>mandosAntes)avisoMando(v);
        mandosAntes=ahora;
        ZaxMandos.autoAjuste(getContext(),v);
        int menu=(int)v[44];
        if(menuVisto==Integer.MIN_VALUE)menuVisto=menu;
        else if(menu!=menuVisto){menuVisto=menu;reset();((ZaxJuego)getContext()).abrirAjustes();}
        boolean usa=ZaxMandos.get(getContext(),"ocultar",1)==1 &&
                ZaxMandos.enUso(v,android.os.SystemClock.uptimeMillis()-ultimoToque);
        if(usa!=ocultoPorMando){
            ocultoPorMando=usa;
            animate().cancel();animate().alpha(usa?0f:1f).setDuration(usa?220:150).start();
            if(usa)reset();
        }
        boolean rueda=v[41]>0 && modPortWheel;
        if(rueda && !ruedaMando && portWheel!=null){
            ruedaMando=true;
            if(ocultoPorMando && editor==null){soloRueda=true;animate().cancel();setAlpha(1f);}
            openPortWheel(portWheel);
        }
        if(ruedaMando){
            if(rueda){
                if(v[43]>.35f){
                    float r=wheelDead*2.5f;
                    dragPortWheel(wheelPx+(float)Math.cos(v[42])*r,wheelPy+(float)Math.sin(v[42])*r);
                }
            }else {ruedaMando=false;closePortWheel(true);}
        }
        if(soloRueda && !ruedaMando && !wheelOpen && !wheelClosing){  // (closed: the buttons hidden again, as they were)
            soloRueda=false;
            if(ocultoPorMando){animate().cancel();setAlpha(0f);}
            invalidate();
        }
    }
    private boolean volverDelMando(MotionEvent e){
        int a=e.getActionMasked();
        if(a==MotionEvent.ACTION_DOWN){
            ultimoToque=android.os.SystemClock.uptimeMillis();
            tragando=false;
            // (Zax: «al ocupar mando desaparecen los botones que están en la pantalla») back at the first touch, which
            // only brings them back (no button is pressed by it)
            if(ocultoPorMando && editor==null){
                ocultoPorMando=false;tragando=true;
                animate().cancel();animate().alpha(1f).setDuration(150).start();
            }
        }
        if(tragando){
            if(a==MotionEvent.ACTION_UP||a==MotionEvent.ACTION_CANCEL)tragando=false;
            return true;
        }
        return false;
    }
    private final class Key extends View{
        final String id,label,art;
        final int mask,mode;
        final float defaultX,defaultY,defaultDiameter;
        float x,y,diameter,rawDownX,rawDownY;
        int scale,opacity;

        int artSize,caption,touchSize,touchPercent,pointer=-1;
        // (0.2.0-beta 96) a key of «Clásico 3DS» draws its letter; a lab button has its definition and runs it
        String letra;
        JSONObject def;
        ZaxTipoControl.Ejecucion propio;
        float cAbajoX,cAbajoY;
        boolean rapidoHecho;
        final Runnable rapido=()->{
            if(pointer<0 || editor!=null)return;
            rapidoHecho=true;cambioRapido(this);
        };
        /** Where its place is kept: a Custom profile keeps its own (under the profile's prefix). */
        String posId(){
            if(tipoActivo==ZaxTipoControl.CUSTOM)return prefijo+id;
            // (171: the console base's stick and run lock have their own places, apart from Zax Control's; and a lab
            // button its own place in each type)
            return baseActiva==ZaxTipoControl.BASE_CLASICO && (id.equals("carrera")||id.equals("stick")||mode==4)?"c_"+id:id;
        }

        Key(String id,String label,String art,int mask,float x,float y,float d,int mode){
            super(ZaxMotorControls.this.getContext());
            this.id=id;this.label=label;this.art=art;this.mask=mask;this.mode=mode;
            defaultX=x;defaultY=y;defaultDiameter=d;
            readPosition();
            setContentDescription(label);setClickable(true);
        }
        void readPosition() {
            JSONObject p=layout.optJSONObject(posId());
            // (171: Clásico 3DS's stick starts where the stick was, and is its own from the first time it is placed)
            if(p==null && id.equals("stick") && tipoActivo!=ZaxTipoControl.CUSTOM && baseActiva==ZaxTipoControl.BASE_CLASICO)p=layout.optJSONObject("stick");
            // (a copy starts where the original is; 171: not the run's key on a console base: Zax Control's place for it is
            // nowhere near the stick, where this base's lock begins)
            if(p==null && tipoActivo==ZaxTipoControl.CUSTOM && baseActiva!=ZaxTipoControl.BASE_BLANCO &&
               !(baseActiva==ZaxTipoControl.BASE_CLASICO && id.equals("carrera")))p=layout.optJSONObject(id);
            // (171, Zax, with a picture: the lock, at the right, should be by the stick) a Custom profile on a console base
            // took Zax Control's place for the run key as its lock's (a copy made before the lock had a place of its
            // own): that place is not one the player chose, so the lock begins on the stick's rim
            if(p!=null && id.equals("carrera") && tipoActivo==ZaxTipoControl.CUSTOM && baseActiva==ZaxTipoControl.BASE_CLASICO){
                JSONObject z=layout.optJSONObject("carrera");
                if(z!=null && Math.abs(z.optDouble("x",-1)-p.optDouble("x",-2))<.002 && Math.abs(z.optDouble("y",-1)-p.optDouble("y",-2))<.002)p=null;
            }
            float[] own=padPlace(id);  // (0.2.0-beta: the menus' pad, over Confirmar and Volver until the player places it)
            float[] lock=seguroClasico(id);  // (171: Clásico 3DS's run lock, on the stick's rim until the player places it)
            if(lock!=null)own=lock;
            x=setting(p,"x",own!=null?own[0]:defaultX,0,id.equals("stick")?.5f:1);y=setting(p,"y",own!=null?own[1]:defaultY,0,1);
            // (ZaxFormato, Zax: «preparar mi base para cualquier formato manteniendo las ubicaciones») a place made on a
            // screen of another shape (the base's, Zax's 2400 x 1080): the same distance from its side on this one
            final float antes=p!=null?(float)layout.optDouble("aspecto",0):0;
            if(p!=null){x=ZaxFormato.x(x,antes,aspectoAhora);y=ZaxFormato.y(y,antes,aspectoAhora);}
            scale=Math.round(setting(p,"s",lock!=null?70:100,60,ZaxHudScene.SCALE_MAX)*(p!=null&&Math.abs(antes-aspectoAhora)>=.005f?ZaxFormato.k(antes,aspectoAhora):1f));opacity=Math.round(setting(p,"o",100,25,100));
            touchPercent=Math.round(setting(p,"toque",100,100,160));
            diameter=defaultDiameter*scale/100f;setAlpha(opacity/100f);
        }
        int pressedMask;
        int effectiveMask(){
            // (0.2.0-beta) a key whose ammunition is being picked holds what the slide left it holding
            if(selActivo && pointer>=0)return pressedMask;
            // In reach of an interaction the same lower slot shows the hand and is A.
            if(id.equals("inferior") && actionArt()!=null)return A;
            int slot=ZaxWeaponProfile.slot(id);
            if(editor==null && lastWeapon==7 && lastDrawn==1 && ((slot==1 && spiritStep==3) || (slot==0 && spiritStep==4)))return R;
            if(slot>=0 && editor==null && weaponProfile!=null){
                // (0.2.0-beta) «Botones vivos»: in a mode the game itself reports, the key presses that mode's buttons
                // (the charge blade's axe: the strong discharge is two buttons, not the sword's transformation)
                ZaxVivos.Vista viva=lastDrawn==1?vista(this):null;
                if(viva!=null && viva.teclas!=0)return viva.teclas;
                return slot==0 && lastDrawn==0 ? ZaxMotorControls.X : weaponProfile.keys[slot];
            }
            return mask;
        }
        String actionArt(){return editor==null?ZaxWorldActions.art(id,worldFlags):null;}
        boolean iconOnly() {
            return id.equals("confirmar") || id.equals("volver") || mask==NO_INPUT;
        }
        /** (0.2.0-beta, Zax: «que no tengan borde en ambos casos») The menus' pad and the quest counter's two arrows are
         *  the arrow alone: no disc and no ring around it, neither at rest nor under the finger (held, the arrow itself
         *  turns gold and grows a little). */
        boolean bare(){
            return this==padUp||this==padDown||this==padLeft||this==padRight||this==questUp||this==boxLeft||this==boxRight;
        }
        long pressedAt, releasedAt=-10000;
        int combo, lastStage=1;
        // (0.2.0-beta) «Botones vivos»: the live picture last seen on this key, the face it showed, and its turn
        String vivoClave,vivoCara,vivoAntes;
        long vivoGiro=-10000;
        // (0.2.0-beta) the ammunition's slide: where the finger came down, the notches given, whether it slid at all
        float selY;
        int selDado,selHacia;
        boolean selMovio,selActivo;
        boolean selector(){
            return editor==null && (this==ammo || (lastWeapon==6 && lastDrawn==1 && id.equals("impulso")));
        }
        private void selectorEn(float y){
            float paso=Math.max(24f,artSize*.42f);
            int quiere=Math.round((selY-y)/paso);   // (up is the next)
            while(selDado!=quiere){
                int hacia=quiere>selDado?1:-1;
                selDado+=hacia;selHacia=hacia;selMovio=true;selActivo=true;
                selectorPaso(this,hacia);
            }
        }
        private static final int HOLD_MS = 330;
        // (0.2.0-beta, Zax: «las velocidades de las armas vivas están muy adelantadas, que coordinen con el juego») the
        // hold's second and third marks at the game's own pace for the weapons that charge (the great sword's levels at
        // 50, 100 and 140 of its ticks, the hammer's and the bow's every 60: ZaxVivos.tiempoDeNivel); before, 0.95 s and
        // 1.6 s for every weapon
        private int chargeMs(){return ZaxVivos.tiempoDeNivel(lastWeapon,2);}
        private int fullChargeMs(){return ZaxVivos.tiempoDeNivel(lastWeapon,3);}
        private boolean feedbackActive(){
            return mode==2 && pointer>=0 && isShown() && editor==null && actionArt()==null && cargaVibra;
        }
        private final Runnable heldFeedback = () -> {
            if (feedbackActive()) performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
        };
        // (0.2.0-beta) with the live buttons on, a charge's vibrations come at its own levels (vivosVibrar: the game's
        // level, or the hold's time at the game's pace), not at these two marks
        private final Runnable chargedFeedback = () -> {
            if (feedbackActive() && !(vivosActivos() && vivos.cargaConPulsos())) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        };
        private final Runnable fullChargeFeedback = () -> {
            if (feedbackActive() && !(vivosActivos() && vivos.cargaConPulsos())) performHapticFeedback(android.os.Build.VERSION.SDK_INT>=30
                    ? HapticFeedbackConstants.CONFIRM : HapticFeedbackConstants.LONG_PRESS);
        };
        private void cancelFeedback(){
            removeCallbacks(heldFeedback);
            removeCallbacks(chargedFeedback);
            removeCallbacks(fullChargeFeedback);
        }
        void releasePointer() {
            cancelFeedback();
            if(propio!=null && pointer>=0)propio.arriba();
            if(id.equals("c_palancac") && pointer>=0)ZaxMod.cstick(0,0);
            if(id.equals("ajustes"))removeCallbacks(rapido);
            if(pointer>=0)vivosCancelar(this);
            selActivo=false;selHacia=0;
            if(this==kick && pointer>=0)ZaxMod.holdKick(false);
            if(this==fastTalk && pointer>=0)ZaxMod.holdFastTalk(false);
            if(this==portWheel && wheelOpen)closePortWheel(false);
            if(id.equals("ataque") && pointer>=0 && cadenaOn && cadenaPideLinked){   // (122) nothing more asked of the chain
                try{gsCadenaPedir(0);}catch(UnsatisfiedLinkError older){cadenaPideLinked=false;}
            }
            if(this==target){  // (0.2.0-beta 120: the wheel of parts closes without choosing)
                ZaxMotorControls.this.removeCallbacks(partsHold);
                if(parts.open){parts.close();ZaxMotorControls.this.invalidate();}
            }
            if(this==wheel && pointer>=0)ZaxMod.stick(0,0);
            soltarApunte();
            pointer=-1;combo=0;releasedAt=-10000;slide=null;slideMask=0;invalidate();
        }
        // (Zax) the shot key dragged as a stick: whether it is aiming, and where to (-1 to 1, from where it went down)
        boolean apuntando;
        float apX,apY,apDownX,apDownY;
        private boolean apuntaArrastrando(){
            return mode==2 && id.equals("ataque") && hunt && ready && lastDrawn==1 && editor==null
                    && (lastWeapon==4||lastWeapon==6||lastWeapon==10||lastWeapon==15) && aimDrag(getContext());
        }
        /** The finger's way from where it went down: past a small slip, the C-stick, and the key goes with it. */
        private void apuntarHacia(float px,float py){
            float dx=px-apDownX,dy=py-apDownY;
            if(!apuntando){
                if(Math.hypot(dx,dy)<ViewConfiguration.get(getContext()).getScaledTouchSlop())return;
                apuntando=true;performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            }
            float reach=Math.max(1f,artSize*.75f),nx=dx/reach,ny=dy/reach,len=(float)Math.hypot(nx,ny);
            if(len>1f){nx/=len;ny/=len;len=1f;}
            apX=nx;apY=ny;
            // (148, Zax: «quitamos el que ajustaste al botón, que solo se pueda mover como joystick pero sin función») the
            // drag moves the key and nothing else; with «Apuntado libre» on, the engine turns the hunter by it out of the
            // sight (the camera still), and in the sight it is the C-stick, the sight's own (ZaxMod.apuntarLibre).
            enviarApunte();
            setTranslationX(nx*artSize*.38f);setTranslationY(ny*artSize*.38f);
            int t=ZaxVivos.tecla(id);
            if(t>=0 && len>.05f && !vivosRoto)vivos.apuntar(t,(float)Math.toDegrees(Math.atan2(ny,nx)));
            ZaxMotorControls.this.invalidate();
        }
        /** The finger lifted: the aim lets go and the key goes back to its place. */
        /** (148) «Apuntado libre»: the drag's left and right to the engine (again every 100 ms while held, as an ask
         *  older than 250 ms is let go there); in the sight, the C-stick. */
        private boolean miraPorStick;
        private final Runnable reenviarApunte=()->{if(apuntando)enviarApunte();};
        private void enviarApunte(){
            ZaxMotorControls.this.removeCallbacks(reenviarApunte);
            if(!freeAim(getContext()))return;
            float len=(float)Math.hypot(apX,apY);
            // (171, Zax: «cuando deslizo hacia arriba va hacia abajo y a veces no funciona arriba abajo») the finger's up
            // and down go too: out of the sight the engine tilts the view by them, and in the sight the finger up aims
            // up (the game's stick up is its «camera up», which lowers the aim: the stick the other way)
            int lugar=ZaxMod.apuntarLibre(len<.15f?0:Math.round(apX*1000),len<.15f?0:Math.round(-apY*1000));
            // (0.0.6, Zax: «sigue invertido: arriba mira abajo») in the sight the finger up aims up: the C-stick up
            if(lugar==2){ZaxMod.stick(len<.15f?0:Math.round(apX*156),len<.15f?0:Math.round(-apY*156));miraPorStick=true;}
            else if(miraPorStick){ZaxMod.stick(0,0);miraPorStick=false;}
            ZaxMotorControls.this.postDelayed(reenviarApunte,100);
        }
        private void soltarApunte(){
            if(!apuntando)return;
            apuntando=false;apX=0;apY=0;
            ZaxMotorControls.this.removeCallbacks(reenviarApunte);
            if(freeAim(getContext()))ZaxMod.apuntarLibre(0);
            if(miraPorStick){ZaxMod.stick(0,0);miraPorStick=false;}
            animate().translationX(0f).translationY(0f).setDuration(120).start();
            ZaxMotorControls.this.invalidate();
        }
        // (0.4.40) A finger that went down on this button and slid on to another combat button: that one is held too
        // (X+A and the like), until the finger leaves it or lifts. Only between the hunt's combat buttons.
        Key slide;
        int slideMask;
        private void slideAt(float px,float py){
            Key over=null;
            if(hunt && mode==2 && editor==null)
                for(Key k:all){
                    if(k==this || k.mode!=2 || k.mask<=0 || k.stick() || k==posture || k==wheel || k==ammo || k.getVisibility()!=VISIBLE)continue;
                    if(px>=k.getLeft() && px<k.getRight() && py>=k.getTop() && py<k.getTop()+Math.max(k.touchSize,1)){over=k;break;}
                }
            if(over==slide)return;
            slide=over;slideMask=over==null?0:over.effectiveMask();
            if(over!=null){
                ZaxTouchBurst.emit(over,over.getWidth()*.5f,over.touchSize*.5f,over.artSize*.5f);
                performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            }
        }
        // (0.4.40) The item wheel's button: L while held, and the finger's way from where it went down is the C-stick
        // (a full tilt at about the button's size; a small slip in the middle is no direction)
        float wheelX,wheelY;
        private void wheelDrag(float x,float y){
            float reach=Math.max(1f,artSize*.6f),dx=(x-wheelX)/reach,dy=(wheelY-y)/reach;
            float length=(float)Math.hypot(dx,dy);
            if(length<.18f){ZaxMod.stick(0,0);return;}
            float k=Math.min(1f,length)/length;
            ZaxMod.stick(Math.round(dx*k*156),Math.round(dy*k*156));
        }
        private boolean stick(){return mask==0;}
        private void drawReferenceStick(Canvas c,float mid,float rad){
            float x=cx/156f,y=cy/156f;
            float magnitude=Math.min(1f,(float)Math.hypot(x,y));
            if(magnitude<=0 && editor==null && !lowerVisible)return;
            float reveal=magnitude==0?.45f:(float)Math.sqrt(magnitude);
            Bitmap direction=images.get("gs_joystick_base"),thumb=images.get("gs_joystick_cursor");
            paint.setStyle(Paint.Style.FILL);paint.setColor(Color.WHITE);paint.setColorFilter(null);
            if(direction!=null){
                int save=c.save();c.rotate((float)Math.toDegrees(Math.atan2(x,y)),mid,rad);paint.setAlpha(Math.round(255*reveal));
                c.drawBitmap(direction,null,new RectF(mid-rad,0,mid+rad,2*rad),paint);c.restoreToCount(save);
            }
            if(thumb!=null){
                float half=rad*.26f,tx=mid+x*rad*.76f,ty=rad-y*rad*.76f;
                paint.setAlpha(Math.round(255*(magnitude==0?.50f:Math.min(1f,.54f+magnitude))));
                c.drawBitmap(thumb,null,new RectF(tx-half,ty-half,tx+half,ty+half),paint);
            }
            paint.setAlpha(255);
        }
        @Override public boolean onTouchEvent(MotionEvent e){
            if(editor!=null)return movePiece(this,e);
            if(stick())return false; // The movement region owns this pointer, also when its art moves.
            if(propio!=null || id.equals("c_palancac"))return toqueTipo(this,e);
            int action=e.getActionMasked();
            if(action==MotionEvent.ACTION_CANCEL){
                if(id.equals("carrera"))sprint.cancelButton();
                if(this==posture)clearPosture();
                releasePointer();submit();return true;
            }
            if((action==MotionEvent.ACTION_DOWN || action==MotionEvent.ACTION_POINTER_DOWN) && !(this==target && targetState==0)){
                int index=e.getActionIndex();
                ZaxTouchBurst.emit(this,e.getX(index),e.getY(index),artSize*.5f);
            }
            if(action==MotionEvent.ACTION_DOWN){
                pointer=e.getPointerId(0);pressedMask=effectiveMask();pressedAt=e.getEventTime();
                if(id.equals("ajustes")){rapidoHecho=false;if(ZaxTipoControl.cambioRapido(getContext()))postDelayed(rapido,1000);}
                // (122) the great sword's new chain: Ataque in its window gives the game's kick first, then holds
                // (123, Zax: «que siga [la patada] como botón independiente») every press of Ataque with the chain on is the
                // engine's to judge: it keeps the press from the game during a slash (no kick from Ataque) and asks for
                // the strong charge when the slash ends, the step its own (port/src/zax_cadena.h). The key's window only
                // draws; it no longer decides. An engine without it: the key gives the kick, as before.
                if(id.equals("ataque") && cadenaActiva()){
                    int paso=Math.max(2,vivos.pasoDeCadena(pressedAt));
                    boolean pedido=false;
                    if(cadenaPideLinked){try{gsCadenaPedir(paso);pedido=true;}catch(UnsatisfiedLinkError older){cadenaPideLinked=false;}}
                    if(!pedido && vivos.pasoDeCadena(pressedAt)>0)cadenaPatada(this);
                }
                vivosPulsar(this,pressedAt);
                selY=e.getY();selDado=0;selHacia=0;selMovio=false;selActivo=false;
                if(lastWeapon==7 && lastDrawn==1 && pressedMask==R){
                    spiritFrom=swordState.action();spiritDeadline=pressedAt+650;
                }
                if(id.equals("ataque"))combo=pressedAt-releasedAt<=1150?combo%3+1:1;
                if(this==posture)requestPosture();
                else if(crouchDeadline!=0)clearPosture();
                // (145, Zax: «el botón de saltar no hace saltar») Lanzarse is the game's own: B while still running. The
                // run is let go only after the press has reached the game; before, it stopped first and the hunter rolled.
                boolean lanza=this==posture && lanzarse();
                if(lanza)ZaxMotorControls.this.postDelayed(()->{sprint.cancelButton();invalidateSprint();submit();},260);
                else if(pressedMask>0 && ((pressedMask&(ZaxMotorControls.X|A|B|START))!=0 ||
                        ((pressedMask&ZaxMotorControls.Y)!=0 && !bebeEnMarcha()))){sprint.cancelButton();invalidateSprint();}
                rawDownX=e.getRawX();rawDownY=e.getRawY();
                apDownX=e.getX()+getLeft()+getTranslationX();apDownY=e.getY()+getTop()+getTranslationY();

                boolean inert=false;
                if(id.equals("fijar")){
                    // (0.2.0-beta 120) a tap fixes or lets go as the finger lifts; held a moment, the wheel of parts opens
                    // (the mod's own lock-on, as before: at once)
                    if(modLock)runAction();
                    else if(!fijarClasico && targetState!=0 && partsLinked)ZaxMotorControls.this.postDelayed(partsHold,ZaxLockParts.HOLD_MS);
                    inert=targetState==0 && !modLock && !fijarClasico;  // (171: the console's way answers always)
                }
                if(this==kick)ZaxMod.holdKick(true);
                if(this==senal||this==objetivo)panelKey(this);
                if(this==fastTalk)ZaxMod.holdFastTalk(true);
                if(this==portWheel)openPortWheel(this);
                if(this==wheel){wheelX=e.getX();wheelY=e.getY();ZaxMod.stick(0,0);}
                if(id.equals("carrera")){sprint.button(true);invalidateSprint();}
                // The lock key answers only when the game took the lock or released it.
                if(inert){pointer=-1;return true;}
                performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                if (mode == 2 && actionArt() == null && combatArt(pressedAt) != null) {
                    postDelayed(heldFeedback, HOLD_MS);
                    if (id.equals("ataque") || (lastWeapon==2 && id.equals("inferior"))) {
                        postDelayed(chargedFeedback, chargeMs());
                        postDelayed(fullChargeFeedback, fullChargeMs());
                    }
                }
            }else if(action==MotionEvent.ACTION_MOVE && pointer>=0){
                if(id.equals("ajustes") && Math.hypot(e.getRawX()-rawDownX,e.getRawY()-rawDownY)>ViewConfiguration.get(getContext()).getScaledTouchSlop())
                    removeCallbacks(rapido);
                int i=e.findPointerIndex(pointer);
                if(i>=0 && this==wheel)wheelDrag(e.getX(i),e.getY(i));
                else if(i>=0 && this==portWheel)dragPortWheel(e.getX(i)+getLeft(),e.getY(i)+getTop());
                else if(i>=0 && this==target && parts.open){
                    if(parts.drag(e.getX(i)+getLeft(),e.getY(i)+getTop()))performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                    ZaxMotorControls.this.invalidate();
                }
                else if(i>=0 && selector()){selectorEn(e.getY(i));ZaxMotorControls.this.invalidate();}
                else if(i>=0 && apuntaArrastrando()){  // (Zax: the shot key as a stick; in the controls' own space, as the key moves)
                    apuntarHacia(e.getX(i)+getLeft()+getTranslationX(),e.getY(i)+getTop()+getTranslationY());
                    // (0.0.6, Zax: «que permita utilizar botones combinados deslizándose incluso apuntando o disparando») the
                    // aim goes on, and the finger over another combat key holds it too, as with every other key
                    slideAt(e.getX(i)+getLeft()+getTranslationX(),e.getY(i)+getTop()+getTranslationY());
                }
                else if(i>=0 && this!=kick && this!=fastTalk)slideAt(e.getX(i)+getLeft(),e.getY(i)+getTop());
            }else if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_POINTER_UP){
                if(e.getPointerId(e.getActionIndex())==pointer){
                    slide=null;slideMask=0;
                    if(this==kick)ZaxMod.holdKick(false);
                    if(this==fastTalk)ZaxMod.holdFastTalk(false);
                    if(this==portWheel)closePortWheel(true);
                    if(this==wheel)ZaxMod.stick(0,0);
                    soltarApunte();
                    if(id.equals("carrera")){sprint.button(false);invalidateSprint();}
                    cancelFeedback();
                    long up=e.getEventTime();
                    lastStage=stage(up);
                    if(up-pressedAt>=HOLD_MS)combo=0;
                    boolean siguiente=this==ammo && editor==null && !selMovio && up-pressedAt<320;
                    pointer=-1;releasedAt=up;vivosSoltar(this,up);super.performClick();
                    if(id.equals("ataque") && cadenaPideLinked && cadenaOn){   // (122) the finger is off: nothing more asked
                        try{gsCadenaPedir(0);}catch(UnsatisfiedLinkError older){cadenaPideLinked=false;}
                    }
                    if(id.equals("ataque") && !vivosRoto){   // (122) a slash of the chain let go: the engine's part
                        int golpe=vivos.golpe();
                        if(golpe>0 && cadenaActiva() && cadenaLinked){try{gsCadenaGolpe(golpe);}catch(UnsatisfiedLinkError older){cadenaLinked=false;}}
                    }
                    if(this==target && !modLock){
                        // (0.2.0-beta 120) the wheel of parts open: the part let go on; else a tap: fix or let go
                        ZaxMotorControls.this.removeCallbacks(partsHold);
                        if(fijarClasico){  // (171) the console's way: a short press of L, nothing of the port's lock
                            if(hunt && ready){
                                final int ticket=++pulseGeneration;
                                pulseBits=L;submit();
                                ZaxMotorControls.this.postDelayed(()->{if(ticket==pulseGeneration){pulseBits=0;submit();}},90);
                            }
                        }else if(parts.open){
                            int part=parts.close();
                            if(part>=0 && hunt && ready)choosePart(part);
                            ZaxMotorControls.this.invalidate();
                        }else if(hunt && ready)updateTarget(targetLock(true));
                    }
                    selActivo=false;selHacia=0;
                    if(siguiente)selectorToque();
                    ZaxMotorControls.this.invalidate();
                    if(id.equals("cinematica"))runAction();
                    if(this==exchangeKey)ZaxPanel.showExchange((ZaxJuego)getContext());
                    if(this==layeredKey)ZaxPanel.showLayered((ZaxJuego)getContext());
                    if(id.equals("ajustes") && rapidoHecho){removeCallbacks(rapido);rapidoHecho=false;}
                    else if(id.equals("ajustes")){
                        removeCallbacks(rapido);
                        reset();
                        if(Math.hypot(e.getRawX()-rawDownX,e.getRawY()-rawDownY)>ViewConfiguration.get(getContext()).getScaledTouchSlop()*2)
                            ((ZaxJuego)getContext()).abrirAjustesEn(e.getRawX(),e.getRawY());
                        else runAction();
                    }
                }
            }
            submit();invalidate();return true;
        }
        private void runAction() {
            if (id.equals("cinematica") && (worldFlags&ZaxWorldActions.PAUSED)!=0){resume(0);return;}
            if (id.equals("cinematica") && (worldFlags&ZaxWorldActions.CINEMATIC)!=0)skipCinematic();
            if (id.equals("fijar") && hunt && ready) {
                if (modLock) pressModLock(); else updateTarget(targetLock(true));
            }
            if ((this==senal||this==objetivo) && ready && pointer<0) panelKey(this);
            if (this==kick && ready) {  // (an activation without a finger: one kick)
                ZaxMod.holdKick(true);postDelayed(()->{if(pointer<0)ZaxMod.holdKick(false);},150);
            }
            if (id.equals("ajustes")) {reset();((ZaxJuego)getContext()).abrirAjustes();}
        }
        @Override public boolean performClick(){
            ZaxTouchBurst.emit(this,getWidth()/2f,touchSize/2f,artSize/2f);
            super.performClick();
            if(id.equals("carrera")){sprint.button(true);submit();sprint.button(false);submit();invalidateSprint();}
            else if(mask==NO_INPUT)runAction();
            else if(this==posture && ready)requestPosture();
            else if(mask>0 && ready) {
                // Accessibility activation has no MotionEvent pair. Feed one real press and release.
                pointer=0;pressedMask=effectiveMask();submit();releasePointer();submit();
            }
            return true;
        }
        private void sprite(Canvas c,String key,float centerX,float centerY,float size){
            if(!packSprite(c,centerX,centerY,size)){
                Bitmap image=images.get(key);
                if(image==null)return;
                float half=size*.5f;
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(Color.WHITE);
                // The lock key stays in place and is drawn faint while the game has nothing it can lock on.
                if(this==target && targetState==0 && editor==null && !modLock && !fijarClasico)paint.setAlpha(96);
                if(vivoTenue)paint.setAlpha(Math.round(255*ZaxVivosDibujo.ATENUADA));  // (a live key that waits)
                c.drawBitmap(image,null,new RectF(centerX-half,centerY-half,centerX+half,centerY+half),paint);
                paint.setAlpha(255);
            }
            // (0.2.0-beta, Zax: «que se marque y se desmarque con su mira») the marked monster under the Target Cam's
            // sight, our own drawing, which closes in on it for a moment when it is marked
            if(this==objetivo && targetMarked && editor==null){
                long since=android.os.SystemClock.uptimeMillis()-targetMarkedAt;
                float closing=since<ZaxPackIcons.SIGHT_CLOSE_MS?1f-since/(float)ZaxPackIcons.SIGHT_CLOSE_MS:0f;
                ZaxPackIcons.drawSight(c,centerX,centerY,size,closing,vivoTenue?Math.round(255*ZaxVivosDibujo.ATENUADA):255);
                if(closing>0f)postInvalidateDelayed(FRAME_MS);
            }
        }

        /** (0.2.0-beta) «Señal» and «Cámara de objetivo» drawn with the player's own MH4U pack when it is on the phone
         *  (ZaxPackIcons): its picture on the key's own disc. False: the app's own picture. (Zax, 120: «restaura este
         *  botón, que no choque con los nuevos») «Fijar monstruo» keeps its own pictures (mira libre, mira fijada). */
        private boolean packSprite(Canvas c,float centerX,float centerY,float size){
            if(this!=senal && this!=objetivo)return false;
            if(!ZaxPackIcons.ready(getContext()))return false;
            Bitmap art=this==senal?ZaxPackIcons.signal():ZaxPackIcons.target(targetKindNow);
            if(art==null)return false;
            int alpha=vivoTenue?Math.round(255*ZaxVivosDibujo.ATENUADA):255;
            ZaxPackIcons.drawOnDisc(c,art,this==senal?ZaxPackIcons.SIGNAL:ZaxPackIcons.MONSTER,
                centerX,centerY,size,this==objetivo && targetMarked,alpha);
            return true;
        }
        private int stage(long time){
            long held=time-pressedAt;
            return held>=fullChargeMs()?3:held>=HOLD_MS?Math.max(2,combo):Math.max(1,combo);
        }
        private String combatArt(long now){
            switch(id){
            case "ataque":
                int level=pointer>=0?stage(now):now-releasedAt<390?lastStage:1;
                return level==3?"explosion":level==2?"carga":"ataque_basico";
            case "impulso":return "impulso";
            case "superior":return "evasion_superior";
            case "inferior":return "evasion_inferior";
            case "envainar":return "envainar";
            case "rodar":return lanzarse()?"lanzarse":pasoAtrasArco()?"paso_atras":moving()?"rodar":"agacharse";
            case "fijar":return targetState>=2?"mira_fijada":"mira_libre";
            default:return null;
            }
        }
        @Override protected void onDraw(Canvas c){
            float mid=getWidth()/2f, rad=artSize/2f;
            c.save();c.translate(0,(touchSize-artSize)*.5f);
            if(letra!=null||propio!=null){dibujoTipo(this,c,mid,rad);c.restore();return;}
            if(baseActiva==ZaxTipoControl.BASE_CLASICO && (stick() || id.equals("carrera"))){
                if(stick())dibujoPalancaClasica(c,mid,rad);else dibujoSeguroClasico(this,c,mid,rad);
                c.restore();return;
            }
            if(stick()){
                drawReferenceStick(c,mid,rad);
            }else{
                String context=actionArt();
                String name=art;
                if(context!=null)name="zax-gs-"+context;

                else if(id.equals("fijar"))name=targetState>=2?"mira_fijada":"mira_libre";
                else if(this==ammo && editor==null)  // (the heavy bowgun's own picture for it, the bow's coating)
                    name=lastWeapon==4 && images.containsKey("weapon_cambio")?"weapon_cambio":images.containsKey("weapon_vial")?"weapon_vial":art;

                boolean bare=bare();
                if(pointer>=0 && !bare){
                    paint.setStyle(Paint.Style.FILL);paint.setColor(0x44b07e18);
                    c.drawCircle(mid,rad,rad*.97f,paint);
                }
                long now=android.os.SystemClock.uptimeMillis();
                String glyph=context==null?combatArt(now):null;
                if(glyph!=null)name="combat_"+glyph;
                int slot=ZaxWeaponProfile.slot(id);
                if(context==null && editor==null && slot>=0 && weaponProfile!=null){
                    String icon=weaponProfile.icons[slot];
                    boolean guard=(pressedKeys()&R)!=0;
                    if(lastDrawn==1){
                        switch(lastWeapon){
                        case 1: if(slot==2 && moving())icon="bash";break;
                        case 2: if(slot==3 && pointer>=0)icon="charge"+stage(now);break;
                        case 7:
                            if(slot==3)icon=spiritStep==1?"espiritual_intermedio":spiritStep==2?"espiritual_final":"espiritual_inicio";
                            if(slot==1 && spiritStep==3)icon="explosion";
                            if(slot==0 && spiritStep==4)icon="remate";
                            break;
                        case 9: if(guard && slot==1)icon="wyvern";else if(guard && slot==2)icon="recarga";break;
                        case 12: if(slot==2 && moving())icon="flourish";break;
                        case 13: if(guard && slot==0)icon="send";else if(guard && slot==2)icon="recall";break;
                        case 14: if(guard && slot==2)icon="load";break;
                        default:break;
                        }
                    }
                    name="weapon_"+icon;
                }
                float size=artSize;
                if((mode==2 && !id.equals("carrera") && !id.equals("rueda") && !id.equals("ruedaport")) && editor==null){
                    long held=now-pressedAt;
                    float u=Math.min(1f,(now-releasedAt)/300f);
                    if(pointer>=0){
                        int grade=held>=fullChargeMs()?3:held>=chargeMs()?2:held>=HOLD_MS?1:0;
                        float wave=(float)(.5+.5*Math.cos(held*(.006+grade*.0024)));
                        size*=.91f+.04f*Math.min(1,held/130f)+.026f*wave;
                        paint.setStyle(Paint.Style.FILL);
                        paint.setColor(Color.argb((int)(28+grade*15+wave*22),255,199,87));
                        c.drawCircle(mid,rad,rad*.97f,paint);
                    }else if(u<1){
                        paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(Math.max(1,rad*.05f));
                        paint.setColor(Color.argb((int)(215*(1-u)),255,223,158));
                        c.drawCircle(mid,rad,rad*(.82f+.17f*u),paint);paint.setStyle(Paint.Style.FILL);
                    }
                    if("carga".equals(glyph)||"explosion".equals(glyph))size*=.81f;
                    if(pointer>=0 || u<1 || now-releasedAt<400)postInvalidateDelayed(FRAME_MS);
                }
                // (0.4.59, Zax chose «D · Anillo trenzado») the wheel's button: drawn here, not a picture
                if(id.equals("ruedaport")||id.equals("rueda")){
                    if(drawWheelKey(c,mid,rad,rad,pointer>=0))postInvalidateDelayed(FRAME_MS);
                    name=null;
                }
                // (0.2.0-beta) «Botones vivos»: the action the key is now has its own picture; a key that waits is drawn
                // faint; and as the key becomes another action it turns like a card, the old face first
                ZaxVivos.Vista viva=context==null && name!=null?vista(this):null;
                float giro=1f;
                if(viva!=null){
                    if(viva.icono!=null && images.containsKey(viva.icono)){
                        // (the great sword's two charge pictures are drawn smaller, as the alpha draws them)
                        boolean era="combat_carga".equals(name)||"combat_explosion".equals(name);
                        name=viva.icono;
                        boolean es="combat_carga".equals(name)||"combat_explosion".equals(name);
                        if(es!=era)size*=es?.81f:1f/.81f;
                    }
                    if(!java.util.Objects.equals(viva.icono,vivoClave)){
                        // (a charge's own steps change at once, as they always did: only a new action turns)
                        if(vivosAnimaciones==ZaxVivosDibujo.COMPLETAS && viva.aro!=ZaxVivos.ARO_CARGA && !viva.sinGiro && vivoCara!=null && !vivoCara.equals(name)){vivoGiro=now;vivoAntes=vivoCara;}
                        vivoClave=viva.icono;
                    }
                    long t=now-vivoGiro;
                    if(t>=0 && t<ZaxVivosDibujo.GIRO_MS && vivoAntes!=null){
                        giro=ZaxVivosDibujo.anchoDelGiro(t);
                        if(!ZaxVivosDibujo.caraNueva(t) && images.containsKey(vivoAntes))name=vivoAntes;
                        postInvalidateDelayed(FRAME_MS);
                    }else vivoCara=name;
                    vivoTenue=viva.estado==ZaxVivos.ATENUADO;
                }else{vivoClave=null;vivoCara=name;}
                if(name!=null && bare && pointer>=0 && editor==null){
                    paint.setColorFilter(BARE_HELD);sprite(c,name,mid,rad,size*1.1f);paint.setColorFilter(null);
                }else if(name!=null && giro<1f){
                    int antes=c.save();c.scale(giro,1f,mid,rad);sprite(c,name,mid,rad,size);c.restoreToCount(antes);
                }else if(name!=null) sprite(c,name,mid,rad,size);
                vivoTenue=false;
                if(id.equals("carrera")&&sprint.locked())sprite(c,"zax-gs-candado",mid+rad*.57f,rad*.43f,rad*.78f);
                if(pointer>=0 && !bare && !id.equals("rueda") && !id.equals("ruedaport")){
                    paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(Math.max(1,rad*.055f));
                    paint.setColor(0xbcebbe60);
                    c.drawCircle(mid,rad,rad*.975f,paint);paint.setStyle(Paint.Style.FILL);
                }
            }
            if(caption>0)text(c,label,mid,(touchSize+artSize)*.5f+caption*.83f,caption*.85f);
            c.restore();
        }
        private void text(Canvas c,String text,float x,float baseline,float size){
            paint.setColor(0xe6e4e3db);paint.setTextAlign(Paint.Align.CENTER);paint.setTextSize(size);paint.setShadowLayer(2,0,1,0xa0000000);
            // (0.0.6) the name fits its own button: in English the long ones («Item box's previous») went out of it and were
            // cut at its edges over the next buttons. Smaller down to 70 %, then cut with «…»
            String s=ZaxLang.t(text);float room=getWidth()*.96f,t=size;
            while(t>size*.7f && paint.measureText(s)>room){t*=.94f;paint.setTextSize(t);}
            if(paint.measureText(s)>room){
                int n=s.length();
                while(n>1 && paint.measureText(s,0,n)+paint.measureText("…")>room)n--;
                s=s.substring(0,n).trim()+"…";
            }
            c.drawText(s,x,baseline,paint);paint.clearShadowLayer();
        }
    }
    private static float setting(JSONObject p,String key,float fallback,float min,float max){
        if(p==null)return fallback; double v=p.optDouble(key,fallback);
        return Double.isFinite(v)?(float)Math.max(min,Math.min(max,v)):fallback;
    }
}

/** World prompts only from observations published by the game. A baseline host without the extension keeps its normal inputs. */
final class ZaxWorldActions {
    static final int TOWN=1,DIALOG=2,GATHER=4,ITEM=8,SHEATHED=16,CINEMATIC=32;
    static final int CARVE=64,HONEY=128,MUSHROOM=0x10000,MINE=0x20000,BUGNET=0x40000;
    // (0.4.60) the game's yes / no over a menu; the quest counter's board on the top screen, and its levels' page
    static final int PROMPT=0x200000,QUEST_BOARD=0x400000,QUEST_LEVELS=0x800000;
    // (0.2.0-beta 152) on the levels' page, which rank button the game shows on its touch screen (ui409_button_que00,
    // blue «Bajo», on the high rank's page; ui409_button_que01, red «Alto», on the low rank's): the key draws the same
    static final int RANK_HIGH=0x1000000,RANK_LOW=0x2000000;
    // (0.2.0-beta 171, Zax: «cuando se dialoga, que el botón de mano se convierta en nube de diálogo hasta terminar») a
    // line said during the hunt itself (hooks.cpp: the hunt's controls stay): the hand key is the speech bubble meanwhile
    static final int LINE=0x4000000;
    // (0.0.1) a talk that asks (hooks.cpp's TalkAsks: the yes / no plates bound, or the message waiting on its own choice):
    // the menus' pad shows its left and right keys in it, and in no other talk
    static final int ASKS=0x40000000;
    // (0.2.0-beta 171, Zax: «que respondan al tacto desde el inicio, quitemos la cruceta») the front end: the title, the
    // saves and the new hunter's screens answer the finger, so the menus' pad and its page arrows are not shown there
    static final int FRONT=0x8000000;
    // (171, Zax: «check y volver… en new game no») the new hunter's screens show the game's own Accept / Back plates,
    // which answer the finger: the port's ✓ and ↶ are not shown over them
    static final int PLATES=0x10000000;
    // (171, Zax's video: the menu pad over the loading picture on the way into the house) the game is loading: no pad
    static final int LOADING=0x20000000;
    // (0.2.0-beta, 95) the item box's grid is on the screen, in a town with a menu of the game up (hooks.cpp: the layout
    // object ui400_boxwaku00 drawn in the last frame); one of the engine's menu bits (0x1f00)
    static final int BOX=0x200;
    // (0.0.5c, Zax: «cuando se ponga pause que los botones ya no se encuentre presente solo para quitar el pause») the game
    // paused from its menu (Menú › Pausa; hooks.cpp): as over a scene, the gear and one key alone, the scene's key, which
    // takes the pause away then (its own picture: a play mark)
    static final int PAUSED=0x80000;
    interface Reader {int get();}
    private final Reader reader;
    private boolean supported=true;
    ZaxWorldActions(Reader reader){this.reader=reader;}
    int poll(){
        if(!supported)return 0;
        try{int bits=reader.get();return (bits&PAUSED)!=0?bits|CINEMATIC:bits;}
        catch(UnsatisfiedLinkError oldRuntime){supported=false;return 0;}
    }
    static String art(String id,int bits){
        if(id.equals("cinematica"))return (bits&PAUSED)!=0?"reanudar":null;
        if(id.equals("confirmar")){
            if((bits&DIALOG)!=0)return "talk";
            if((bits&TOWN)!=0)return "interact";
        }
        if((bits&SHEATHED)==0 || (bits&DIALOG)!=0)return null;
        if(id.equals("inferior")){
            if((bits&CARVE)!=0)return "carve";
            if((bits&MINE)!=0)return "mine";
            if((bits&BUGNET)!=0)return "bugnet";
            if((bits&MUSHROOM)!=0)return "mushroom";
            if((bits&HONEY)!=0)return "honey";
            return (bits&GATHER)!=0?"gather":(bits&LINE)!=0?"talk":"interact";
        }
        return null;
    }
    static boolean hide(String id,int bits){
        return id.equals("envainar") && (bits&SHEATHED)!=0;
    }
    static String description(String art,String fallback){
        if(art==null)return fallback;
        switch(art){
            case "talk":return "Avanzar conversación";
            case "gather":return "Recoger material";
            case "carve":return "Tallar monstruo";
            case "honey":return "Recoger miel";
            case "mushroom":return "Recoger hongos";
            case "mine":return "Minar mineral";
            case "bugnet":return "Capturar insectos";
            default:return "Interactuar";
        }
    }
}
