// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.PixelCopy;
import android.view.SurfaceView;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

/** The image describes where the board is drawn. The live guest controller owns its selection. */
final class ZaxBoxTouch {
    // (0.0.6 prueba 353) each finger on a menu and what it did, in Android's log («registro-app» of the bridge)
    private static void L(String m){if(ZaxBuild.depurable)android.util.Log.i("ZaxToque",m);}  // (only in a test build)
    private static native int readCursor(int[] geometry);
    private static native boolean pick(int ticket,int cell);
    /** The lit cell of a 10x10 board as seen on screen; a negative column says a move of ours was not followed. */
    private static native void observe(int col,int row);
    // (0.0.6 prueba 373) the engine says the Smithy is up (Zax: «quita eventos táctiles en la herrería de los recuadros,
    // pero de R, L no, o las crucetas izquierda o derecha»): its rows take no finger here; the page arrows still do
    private static native boolean smithy();
    private static boolean smithyKnown=true;
    private static boolean atSmithy(){
        if(!smithyKnown)return false;
        try{return smithy();}catch(UnsatisfiedLinkError olderEngine){smithyKnown=false;return false;}
    }
    private static boolean observes=true;
    interface Input {
        int state(int[] geometry);
        boolean choose(int ticket,int cell);
        default void seen(int col,int row){}
        float[] viewport();
    }
    private static final Input GAME=new Input(){
        public int state(int[] geometry){return readCursor(geometry);}
        public boolean choose(int ticket,int cell){return pick(ticket,cell);}
        public void seen(int col,int row){
            if(!observes)return;
            try{observe(col,row);}catch(UnsatisfiedLinkError olderEngine){observes=false;}
        }
        public float[] viewport(){return ZaxHudLayoutPanel.viewport();}
    };
    // (0.4.63) the looks at the picture on a thread of the background's priority: Android keeps such a thread on the
    // phone's efficient cores, away from the game's and the renderer's (the logs had it among the busiest of the process)
    private static final ExecutorService scanner=Executors.newSingleThreadExecutor(r->{
        Thread thread=new Thread(()->{
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
            r.run();
        },"ZaxMenuTouch");
        thread.setDaemon(true);return thread;
    });
    private final View owner;
    private final Input input;
    private final IntSupplier live;
    interface Capture {
        void request(SurfaceView source,Rect region,Bitmap bitmap,PixelCopy.OnPixelCopyFinishedListener done,Handler handler);
    }
    private final Capture capture;
    private final IntConsumer pad;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final Handler pageHandler=new Handler(Looper.getMainLooper());
    private final int slop;
    private final int[] geometry=new int[4];
    private final float[] point=new float[2];
    private final Matrix from=new Matrix(),to=new Matrix(),inverse=new Matrix();
    private SurfaceView surface;
    private ZaxBoxGrid grid;
    private Bitmap bitmap;
    private int[] pixels;
    private final Rect frame=new Rect(),crop=new Rect(),sampledCrop=new Rect(),sampledFrame=new Rect();
    private int generation,boardTicket,fingerTicket,touchId=-1,mode;
    private float downX,downY,upX,upY;
    private boolean busy,released,pagePressed,lifted=true;
    private long deadline,seen;
    private float projectedHeight;
    private final Rect nativeViewport=new Rect(),sampledViewport=new Rect(),touchViewport=new Rect(),touchFrame=new Rect();
    private final Matrix touchTransform=new Matrix();
    private SurfaceView touchedSurface,gridSurface;
    // (0.4.63) a look a tap asks for (a picture that did not take, the board's confirm, the way's last look): at most
    // LOOKS_A_TAP a tap, then nothing more until the next finger
    private final Runnable retryLook=()->{if(this.looksLeft>0){this.looksLeft--;sample();}};
    private int touchWidth,touchHeight;
    // (0.4.63, Zax: «un toque, una muestra directa, sin recorridos de cuadro por cuadro») no looks of its own while a
    // menu stays as it is: one when a menu opens or changes its board (its kind or its size: never for the cursor), the
    // others when a finger asks, LOOKS_A_TAP at most. Before, a look every half second while a menu was open (0.4.61:
    // every 0.3 to 1.2 s), and the phone's logs had this thread among the busiest of the app (0.3 to 0.8 of a core).
    private int menuKey,boardKey,looksLeft;
    private static final int LOOKS_A_TAP=4;
    /** How long a board only the picture shows (no cursor from the game) stays good for a tap at once; older, the tap
     *  takes a look first. A direct menu's board stays good while the menu keeps its kind and size. */
    private static final long CACHE_MS=700;

    ZaxBoxTouch(View owner,IntSupplier live,IntConsumer pad){this(owner,live,pad,GAME,PixelCopy::request);}
    ZaxBoxTouch(View owner,IntSupplier live,IntConsumer pad,Input input,Capture capture){
        this.owner=owner;this.live=live;this.pad=pad;this.input=input;this.capture=capture;
        slop=ViewConfiguration.get(owner.getContext()).getScaledTouchSlop();
    }
    static SurfaceView surface(View view){
        if(view instanceof SurfaceView)return (SurfaceView)view;
        if(view instanceof ViewGroup){
            ViewGroup group=(ViewGroup)view;
            for(int i=0;i<group.getChildCount();i++){
                SurfaceView child=surface(group.getChildAt(i));if(child!=null)return child;
            }
        }
        return null;
    }
    private static final int VISUAL_GRID=-10,VISUAL_PROMPT=-11;
    /** The engine's kind for a board it only moves the cursor of: the cell is confirmed here once the image shows it. */
    private static final int BOARD=14;
    private int confirmCell=-1;
    // (0.4.38) The board last seen whole, for the moves after it: the game says where the cursor is, the board stays
    // where it was. Kept for a board of the same size and kind, on the same picture, for a while.
    private ZaxBoxGrid lastBoard;
    private int lastKind=-1;
    private long lastBoardAt;
    private final Rect lastCrop=new Rect();
    private static final long BOARD_KEPT_MS=15000;
    private long confirmDeadline;
    private int targetSlot=-1, expectedSlot=-1;
    private ZaxBoxGrid targetBoard;
    private long navigationDeadline;
    private int ticket(){
        if((mode&0x200000)!=0)return VISUAL_PROMPT;
        int value=input.state(geometry);
        return value==0 && (mode & 0x1000)!=0 ? VISUAL_GRID : value;
    }
    void reset(){
        targetSlot=expectedSlot=-1;targetBoard=null;confirmCell=-1;walkTarget=-1;walkRoute++;seekY=-1;seekRoute++;arrows=null;arrowHeld=0;
        ui.removeCallbacks(retryLook);gridSurface=null;
        generation++;mode=0;grid=null;boardTicket=0;fingerTicket=0;touchId=-1;released=false;lifted=true;confirmOnLift=false;dropBlind();forwarding=false;
        menuKey=0;boardKey=0;looksLeft=0;
        pageHandler.removeCallbacksAndMessages(null);
        if(pagePressed){pad.accept(0);pagePressed=false;}
    }
    void update(int next){
        if(next!=mode){reset();mode=next;}
        if(mode==0 || busy)return;
        int key=menuKey(ticket());
        if(key!=menuKey){menuKey=key;menuSince=SystemClock.uptimeMillis();if(key!=0)sample();}
        // (0.0.5c, Zax: «aunque salga y entres al baúl o vendedor»: the box sliding in, the first looks find no board and
        // the first taps went by) while this menu's board is not found yet, in its first 4 s: a look every 120 ms
        else if(key!=0 && !busy && fingerTicket==0 && !held(ticket()) && SystemClock.uptimeMillis()-menuSince<4000 &&
                SystemClock.uptimeMillis()-lastRefresh>=120){lastRefresh=SystemClock.uptimeMillis();sample();}
        // (0.0.5c, found on Zax's phone: Notas de cazador's own list opened over the Menú, and a finger on it went by: the
        // look was the Menú's, taken before the new list was drawn) a menu only the picture shows: looked at again while
        // it is up, every 0.4 s, so the board under a finger is the one on the screen
        // (and found on his phone again: the item box's own list looked at while it slid in, its rows a little off for good)
        // a menu the engine follows too, every 0.5 s
        else if(key!=0 && !busy && fingerTicket==0 && targetSlot<0 && walkTarget<0 && seekY<0 && confirmCell<0 &&
                SystemClock.uptimeMillis()-seen>(key<0?400:500))refresh();
    }
    /** The menu as the board goes: a direct menu's kind and size (its cursor and the game's serial aside), or the kind of
     *  board only the picture shows. `ticket` the one just read (it fills `geometry`). */
    private int menuKey(int ticket){
        if(ticket<=0)return ticket;
        return ((geometry[3]*31+geometry[0])*31+geometry[1])|0x40000000;
    }
    private boolean viewport(){
        if(surface==null || !surface.isAttachedToWindow())surface=surface(owner.getRootView());
        if(surface==null || surface.getWidth()==0 || surface.getHeight()==0)return false;
        Rect surfaceFrame=surface.getHolder().getSurfaceFrame();
        if(surfaceFrame==null)return false;
        frame.set(surfaceFrame);
        float[] r=input.viewport();
        if(frame.isEmpty() || r==null || r.length<4 || !(r[2]>0) || !(r[3]>0))return false;
        projectedHeight=frame.height()*r[3];
        crop.set(Math.round(frame.width()*r[0]),Math.round(frame.height()*r[1]),
                 Math.round(frame.width()*(r[0]+r[2])),Math.round(frame.height()*(r[1]+r[3])));
        nativeViewport.set(crop);
        return crop.intersect(0,0,frame.width(),frame.height());
    }
    private void sample(){
        if(busy || mode==0 || !owner.isShown() || mode!=live.getAsInt() || !viewport())return;
        int ticket=ticket();
        if(ticket==0){grid=null;return;}
        if(confirmCell>=0 && SystemClock.uptimeMillis()>confirmDeadline){confirmCell=-1;input.seen(-1,0);}
        if(confirmCell<0 && targetSlot<0 && seekY<0 && !released && cached(ticket) && SystemClock.uptimeMillis()-seen<150)return;
        final int cols=geometry[0],rows=geometry[1],cursor=geometry[2],kind=geometry[3];
        int height=Math.round(240f*crop.height()/projectedHeight);
        int width=Math.round(height*crop.width()/(float)crop.height());
        if(width<36 || width>1800 || height<14 || height>242)return;
        if(bitmap==null || bitmap.getWidth()!=width || bitmap.getHeight()!=height){
            grid=null;
            bitmap=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);pixels=new int[width*height];
        }
        final Rect source=new Rect(crop),entire=new Rect(frame),projection=new Rect(nativeViewport);
        final SurfaceView sampledSurface=surface;
        final int epoch=generation;
        busy=true;
        final int key=menuKey(ticket);
        try{
            capture.request(surface,source,bitmap,result->{
                if(epoch!=generation || result!=PixelCopy.SUCCESS){busy=false;retry();return;}
                bitmap.getPixels(pixels,0,width,0,0,width,height);
                scanner.execute(()->{
                    // (0.0.5c, Zax: «el touch debe estar siempre presente aunque salga y entres al baúl o vendedor») a look
                    // that throws (an odd picture mid-slide) left `busy` set for good: no look ever again, the touch gone
                    // until the game was opened anew; now it gives the look up and the next one comes
                    try{look(pixels,width,height,ticket,cols,rows,cursor,kind,source,entire,projection,sampledSurface,epoch,key);}
                    catch(RuntimeException odd){ui.post(()->{busy=false;if(epoch==generation)grid=null;retry();});}
                });
            },ui);
        }catch(IllegalArgumentException invalid){busy=false;grid=null;retry();}
    }
    private void look(int[] pixels,int width,int height,int ticket,int cols,int rows,int cursor,int kind,Rect source,Rect entire,
                      Rect projection,SurfaceView sampledSurface,int epoch,int key){
                    ZaxBoxGrid candidate=ticket==VISUAL_PROMPT?ZaxBoxGrid.prompt(pixels,width,height):ticket==VISUAL_GRID?ZaxBoxGrid.squares(pixels,width,height):ZaxBoxGrid.find(pixels,width,height,cols,rows,cursor);
                    ZaxBoxGrid seenNow=ticket==VISUAL_GRID && candidate!=null && (candidate.cols!=10 || candidate.rows!=10)?null:candidate;
                    // (0.4.40) no board: a list with its lit row (the quest counter's): a tap goes to the row and confirms it
                    // (0.0.5c, Zax's pouch: «X Ordenar» asks yes / no inside its own window) a question's plates first:
                    // while one is up, it is the one the finger answers
                    if(seenNow==null && ticket==VISUAL_GRID)seenNow=ZaxBoxGrid.promptAnywhere(pixels,width,height);
                    if(seenNow==null && ticket==VISUAL_GRID)seenNow=ZaxBoxGrid.visualList(pixels,width,height);
                    // (0.0.5c) no list either: a page with only its heading's arrows (the hunt's Información de misión)
                    if(seenNow==null && ticket==VISUAL_GRID)seenNow=ZaxBoxGrid.pageArrows(pixels,width,height);
                    // (0.4.38) not found in this picture: the board last seen whole, with the cell the game says now (not the
                    // storage board: there the picture itself confirms each cell)
                    if(seenNow==null && ticket>0 && cols>1 && kind!=9 && kind!=BOARD && lastBoard!=null && lastKind==kind &&
                       lastBoard.cols==cols && lastBoard.rows==rows && lastCrop.equals(source) &&
                       SystemClock.uptimeMillis()-lastBoardAt<BOARD_KEPT_MS && cursor>=0 && cursor<cols*rows)
                        seenNow=lastBoard.lit(cursor%cols,cursor/cols);
                    // (0.0.5c) a value being changed (Opciones › «◄ Sí ►»: its row grey, no lit rim): the options' list
                    // last seen, with the row the game says
                    else if(seenNow==null && ticket>0 && kind==9 && lastBoard!=null && lastKind==8 && lastBoard.cols==1 &&
                       lastBoard.rows==rows && lastCrop.equals(source) && SystemClock.uptimeMillis()-lastBoardAt<BOARD_KEPT_MS &&
                       cursor>=0 && cursor<rows)
                        seenNow=lastBoard.lit(0,cursor);
                    else if(seenNow!=null && ticket>0 && (cols>1 || kind==8)){
                        lastBoard=seenNow;lastKind=kind;lastCrop.set(source);lastBoardAt=SystemClock.uptimeMillis();
                    }
                    final ZaxBoxGrid observed=seenNow;
                    // (0.0.5c) page arrows beside the board (the forge's «◄● 1/2 ●►» over its equipment box): their own
                    final ZaxBoxGrid pageArrows=observed!=null && observed.rows>0?ZaxBoxGrid.pageArrows(pixels,width,height):null;

                    if(observed!=null && kind==9)observed.locateValueArrows(pixels,width,height);
                    // A board the engine follows but the image shows lit elsewhere: tell it, so it stops trusting the pair.
                    final ZaxBoxGrid stray=ticket>0 && kind==BOARD && observed==null?ZaxBoxGrid.squares(pixels,width,height):null;
                    ui.post(()->{
                        busy=false;
                        if(stray!=null && stray.cols==10 && stray.rows==10 && !pagePressed && epoch==generation)input.seen(stray.col,stray.row);
                        // (0.4.63) the look is this menu's board even when the game's cursor moved meanwhile (a direct menu's
                        // board stays where it is); what the look says of the cursor counts only when it has not moved
                        final int now=ticket();
                        final boolean same=now==ticket,sameMenu=same || (ticket>0 && now>0 && menuKey(now)==key);
                        if(epoch==generation && mode==live.getAsInt() && owner.isShown() &&
                           sameMenu && viewport() && crop.equals(source) && frame.equals(entire) &&
                           surface==sampledSurface && nativeViewport.equals(projection)){
                            grid=observed;gridSurface=sampledSurface;boardTicket=ticket;boardKey=key;sampledCrop.set(source);sampledFrame.set(entire);sampledViewport.set(projection);
                            // (0.0.6) a menu whose looks find no board: counted, so its fingers go on to the game (touch)
                            if(observed==null){if(noBoardKey!=key){noBoardKey=key;noBoardLooks=0;}noBoardLooks++;}
                            else if(noBoardKey==key){noBoardKey=0;noBoardLooks=0;}
                            if(observed==null && blindDown!=null && fingerTicket!=0 && !(fingerTicket>0 && cols==1) && (fingerTicket==ticket || menuKey(fingerTicket)==key)){
                                // (0.0.7 prueba 387, found on his phone at the Arena: the kept tap went to the game before the
                                // stack of plates was looked for) a stack of plates under the finger first (the Arena's options)
                                if(fingerTicket<0 && released && locate(downX,downY) && stackUnder()){seen=SystemClock.uptimeMillis();finish();return;}
                                giveToGame();return;  // (no board: the kept tap is the game's)
                            }
                            seen=SystemClock.uptimeMillis();
                            arrows=pageArrows;
                            if(seekY>=0 && observed!=null)ui.post(this::seekStep);
                            if(!same){if(released)finish();}
                            else{
                            if(ticket==VISUAL_GRID && observed!=null && observed.cols==10 && observed.rows==10 && !pagePressed)
                                input.seen(observed.col,observed.row);
                            if(confirmCell>=0 && ticket>0 && kind==BOARD && observed!=null && cursor==confirmCell && !pagePressed){
                                confirmCell=-1;pulse(1);
                            }
                            if(targetSlot>=0)advanceGrid();
                            else if(released)finish();
                            }
                        }
                        retry();
                        if(confirmCell>=0)ui.postDelayed(retryLook,30);
                    });
    }
    /** A look again at the menu that is up (sample() keeps a fresh look of an engine's menu as it is). */
    private long lastRefresh,menuSince;
    private int noBoardKey,noBoardLooks;  // (0.0.6) the menu whose looks found no board, and how many times in a row
    // (0.0.6, Zax: «el touch de la herrería no funciona») a finger kept while no board of its menu was known yet: if the
    // look finds none, or not under the finger, the tap is the game's after all (the Smithy's menus, the engine's own
    // touch): its press is handed on as it was (toGame, ZaxMotorControls: the game's surface), and the rest of the finger
    // with it. Never a tap lost.
    java.util.function.Consumer<MotionEvent> toGame;
    private MotionEvent blindDown;
    private boolean forwarding;
    private void giveToGame(){giveToGame(false);}
    /** (0.0.7 prueba 396, Zax: «un toque es un toque, como una pulsación, aunque esté presionado mucho tiempo») the finger
     *  handed to the game is one tap (down, then up 70 ms later) however long it stays on the glass; only a finger that
     *  slid (a drag) goes on to the game as it moves */
    private void giveToGame(boolean drag){
        L("al juego (sin tablero bajo el dedo) levantado="+lifted+(drag?" arrastre":" toque"));
        final MotionEvent down=blindDown;
        blindDown=null;
        if(down==null)return;
        final boolean up=lifted || !drag;  // (0.0.6 prueba 352: the finger itself, lifted or still down)
        fingerTicket=0;released=false;
        if(toGame==null){down.recycle();return;}
        toGame.accept(down);
        if(up){
            ui.postDelayed(()->{  // (not pageHandler: reset() clears that one, and the game must get its lift)
                MotionEvent end=MotionEvent.obtain(down.getDownTime(),SystemClock.uptimeMillis(),MotionEvent.ACTION_UP,
                        down.getX(),down.getY(),down.getMetaState());
                end.setSource(down.getSource());
                toGame.accept(end);end.recycle();down.recycle();
            },70);
        }else{forwarding=true;down.recycle();}
    }
    /** (prueba 397, Zax: «un toque es un toque… aunque esté presionado mucho tiempo») a finger in a menu that is the game's
     *  goes to it as one tap (down, up 70 ms later); the rest of the finger is kept from it */
    private boolean tapToGame(MotionEvent e){
        if(toGame==null)return false;
        dropBlind();blindDown=MotionEvent.obtain(e);lifted=false;forwarding=false;touchId=e.getPointerId(0);
        giveToGame(false);
        return true;
    }
    private void dropBlind(){if(blindDown!=null){blindDown.recycle();blindDown=null;}}
    private void refresh(){
        long now=SystemClock.uptimeMillis();
        if(now-lastRefresh<300)return;
        lastRefresh=now;sample();
    }
    private void retry(){
        if(fingerTicket==0 || SystemClock.uptimeMillis()>deadline){
            if(fingerTicket!=0 && blindDown!=null){giveToGame();return;}
            fingerTicket=0;released=false;return;
        }
        if(released){
            ui.removeCallbacks(retryLook);
            if(!viewport() || !sameMenu()){if(blindDown!=null){giveToGame();return;}released=false;fingerTicket=0;return;}
            if(cached(fingerTicket))finish();
            else ui.postDelayed(retryLook,16);
        }
    }
    private boolean locate(float x,float y){
        if(surface==null)return false;
        from.reset();to.reset();ZaxGameSurfaceRelay.toRoot(owner,from);ZaxGameSurfaceRelay.toRoot(surface,to);
        if(!to.invert(inverse))return false;
        inverse.preConcat(from);
        point[0]=x;point[1]=y;inverse.mapPoints(point);
        if(point[0]<0 || point[0]>=surface.getWidth() || point[1]<0 || point[1]>=surface.getHeight())return false;
        point[0]=point[0]*frame.width()/surface.getWidth();
        point[1]=point[1]*frame.height()/surface.getHeight();
        return crop.contains((int)point[0],(int)point[1]);
    }
    private boolean cached(int ticket){
        return held(ticket) && (ticket>0 || SystemClock.uptimeMillis()-seen<CACHE_MS);
    }
    /** (0.4.63) The board last seen is this menu's as it is now (a direct menu: its kind and size, wherever its cursor is;
     *  a board only the picture shows: the same kind), at the same place of the picture. */
    private boolean held(int ticket){
        if(ticket==0 || gridSurface!=surface || grid==null || bitmap==null || !sampledCrop.equals(crop) ||
           !sampledFrame.equals(frame) || !sampledViewport.equals(nativeViewport))return false;
        return ticket>0 ? boardTicket>0 && boardKey==menuKey(ticket) : ticket==boardTicket;
    }
    private int cell(float x,float y){
        if(!locate(x,y))return -1;
        float imageX=(point[0]-crop.left)*bitmap.getWidth()/crop.width();
        float imageY=(point[1]-crop.top)*bitmap.getHeight()/crop.height();
        return boardTicket>0 && geometry[3]==9?grid.valueAction(imageX,imageY):grid.cell(imageX,imageY);
    }
    private boolean controlAt(float x,float y){
        if(!(owner instanceof ViewGroup))return false;
        ViewGroup group=(ViewGroup)owner;
        for(int i=0;i<group.getChildCount();i++){
            View v=group.getChildAt(i);
            // Every button on screen (confirm, back, settings, the stick) keeps its presses.
            if(v.getVisibility()!=View.VISIBLE || v.getContentDescription()==null)continue;
            if(x>=v.getLeft() && x<v.getRight() && y>=v.getTop() && y<v.getBottom())return true;
        }
        return false;
    }
    /**
     * A board the game gives no cursor for (only the picture shows it): the cursor is taken to the cell asked for with the
     * game's own arrows. (0.4.63, Zax: «sin ruta o pasos… sin recorridos de cuadro por cuadro») the whole way is worked
     * out from the one look and pressed in one go, with no look between the presses; then one look: on the cell, the
     * confirm; elsewhere (an arrow the game did not take) the way again from there, within the tap's looks. Before, a
     * look after every single press.
     */
    private void advanceGrid(){
        if(pagePressed)return;
        if(grid==null || !grid.sameBoard(targetBoard) || ticket()!=boardTicket || boardTicket>=0 ||
           !nativeViewport.equals(touchViewport) || surface!=touchedSurface ||
           !frame.equals(touchFrame) || SystemClock.uptimeMillis()>navigationDeadline){
            targetSlot=-1;return;
        }
        final int col=targetSlot%grid.cols,row=targetSlot/grid.cols;
        if(col==grid.col && row==grid.row){  // (the look shows the cursor on the cell: confirmed)
            targetSlot=-1;
            if(!TWO_TAPS || !gridMoved)pulse(1);  // (prueba 396: a cell reached by this tap is only chosen)
            return;
        }
        gridMoved=true;
        final int across=col-grid.col,down=row-grid.row;
        final int[] keys=new int[Math.abs(across)+Math.abs(down)];
        int k=0;
        for(int i=0;i<Math.abs(across);i++)keys[k++]=across>0?16:32;
        for(int i=0;i<Math.abs(down);i++)keys[k++]=down>0?128:64;
        press(keys,0,++route);
    }
    private int route;
    // (0.0.5c) the list's seek: the finger's height in the picture, until when, and what was seen of the lit row
    private ZaxBoxGrid arrows;  // (0.0.5c) the page arrows seen beside the board in the last look
    private int arrowHeld;private long arrowSince;
    /** (prueba 396, Zax: «un toque es un toque») a page arrow: one press of 70 ms, however long the finger stays; the rest
     *  of the finger is kept (arrowHeld) so nothing else takes it */
    private void tapKey(int key){tapKey(key,70);}
    private void tapKey(int key,long ms){
        arrowHeld=key;arrowSince=SystemClock.uptimeMillis();pagePressed=true;pad.accept(key);
        L("pulsa "+key+" ("+ms+" ms)");
        pageHandler.postDelayed(()->{pad.accept(0);pagePressed=false;},ms);
    }
    /** (prueba 396, Zax: «si quiero avanzar toco 2 veces, al igual con la selección») a tap on what is not chosen yet only
     *  chooses it; a tap on what is already chosen goes ahead (the game's confirm) */
    private static final boolean TWO_TAPS=true;
    /** (prueba 398) the green arrows turn the page with the shoulders (found once on the phone) */
    private boolean greenShoulders;
    /** (prueba 398) a sum of the list's picture, to see whether a page turned */
    private long listSum(ZaxBoxGrid g){
        final int[] p=pixels;final Bitmap b=bitmap;
        if(g==null || p==null || b==null)return 0;
        int w=b.getWidth(),h=b.getHeight();
        int x0=Math.max(0,Math.round(g.x)),x1=Math.min(w-1,Math.round(g.x+g.cols*g.cellW()));
        int y0=Math.max(0,Math.round(g.y)),y1=Math.min(h-1,Math.round(g.y+g.rows*g.pitch));
        long sum=0;
        for(int y=y0;y<=y1;y+=2)for(int x=x0;x<=x1;x+=2)sum=sum*31+(p[y*w+x]&0xF0F0F0);
        return sum;
    }
    private float seekY=-1,lastLitTop=-999;
    private int lastLitRow=-1,seekLooks;
    private int seekToken,seekTries,seekStuck,seekRoute;
    private long seekDeadline;
    private void seek(float y,int token){
        L("lista: buscar fila en y="+y+" ficha="+token);
        // (0.0.5c, Zax: «se pasa y no le da exacto», the forge and the options) a list the game's cursor follows: the rows
        // from the lit one to the finger are counted once, in this look, and the cursor is walked there by the game's own
        // count, each step read back from the game, never from a later picture that may not have been drawn yet
        final ZaxBoxGrid g=grid;
        if(token>0 && g!=null && g.cols==1 && geometry[1]>0){
            float top=g.rowTop(g.row),height=g.rowHeight();
            int k=Math.round((y-(top+height*.5f))/height);
            int target=Math.max(0,Math.min(geometry[1]-1,geometry[2]+k));

            if(target==geometry[2]){pulse(1);return;}
            direct(token,target);return;
        }
        seekY=y;seekToken=token;seekTries=0;seekStuck=0;lastLitTop=-999;lastLitRow=-1;seekLooks=0;seekDeadline=SystemClock.uptimeMillis()+3000;
        ++seekRoute;seekStep();
    }
    private void seekStep(){
        if(seekY<0 || pagePressed)return;
        final ZaxBoxGrid g=grid;
        int now=ticket();
        if(g==null || g.cols!=1 || now==0 || (now<0)!=(seekToken<0) || SystemClock.uptimeMillis()>seekDeadline){seekY=-1;return;}
        final float top=g.rowTop(g.row),height=g.rowHeight(),bottom=top+height;

        if(seekY>=top-1 && seekY<=bottom+1){seekY=-1;if(TWO_TAPS && seekTries>0){L("lista: en la fila, elegida");return;}L("lista: en la fila, confirma");pulse(1);return;}
        // (0.0.5c, Zax: «se pasa y no le da exacto», found on his phone: a board taken from the wrong place, its lit row
        // said to move while the picture's stayed) the lit row must move in the picture as the cursor does: if it does
        // not, the board is not this list's, and nothing more is pressed
        // a picture not yet redrawn after the presses: looked at again (three times at most) before anything is pressed
        if(lastLitTop>-999 && Math.abs(top-lastLitTop)<1 && ++seekLooks<=3){
            final int which=seekRoute;
            ui.postDelayed(()->{if(which==seekRoute && seekY>=0){lastRefresh=0;seen=0;sample();}},110);
            return;
        }
        seekLooks=0;
        lastLitRow=g.row;
        if(Math.abs(top-lastLitTop)<1){
            if(++seekStuck>=2){
                // the arrows do not move it (a row the cursor skips, or a menu that does not take the pad): the engine's
                // own way, for a menu it follows; else nothing
                final float y=seekY;seekY=-1;
                if(now>0){
                    int target=(int)Math.floor((y-g.y)/height);
                    if(target>=0 && target<g.rows)input.choose(now,target);
                }
                return;
            }
        }else seekStuck=0;
        lastLitTop=top;
        if(++seekTries>10){seekY=-1;return;}
        int steps=Math.round((seekY-(top+bottom)*.5f)/height);
        if(steps==0)steps=seekY>bottom?1:-1;
        steps=Math.max(-g.rows,Math.min(g.rows,steps));
        // (0.0.5c, Zax: «se pasa») the first move goes the whole way the look counted; after it, only one row at a time,
        // each seen, so a look taken while the game was still drawing can never send it past the finger
        if(seekTries>1)steps=Integer.signum(steps);
        L("lista: fila encendida "+g.row+" arriba="+top+" alto="+height+" dedo="+seekY+" pasos="+steps+" intento="+seekTries);
        final int[] keys=new int[Math.abs(steps)];
        java.util.Arrays.fill(keys,steps>0?128:64);
        seekPress(keys,0,seekRoute);
    }
    private void seekPress(int[] keys,int i,int which){
        if(which!=seekRoute || seekY<0)return;
        if(i>=keys.length){
            // a look once the game has drawn the move
            ui.postDelayed(()->{if(which==seekRoute && seekY>=0){lastRefresh=0;seen=0;sample();}},150);
            return;
        }
        pagePressed=true;pad.accept(keys[i]);
        pageHandler.postDelayed(()->{
            pad.accept(0);pagePressed=false;
            pageHandler.postDelayed(()->seekPress(keys,i+1,which),55);
        },55);
    }
    // (0.0.5c) a list the engine follows but whose tap did not take: one arrow at a time, the game's cursor read after
    // each, until it is on the row; then the confirm. A row the cursor skips (greyed out) is never confirmed
    private int walkTarget=-1,walkSteps,walkRoute;
    private boolean gridMoved;
    /** (0.0.6 prueba 358) the game's arrows one after another (55 ms each, 80 ms apart), then the confirm */
    /** (0.0.7 prueba 386) a stack of plates (the Arena's options) under the finger in the last look: the finger is kept for it. */
    private boolean stackUnder(){
        if(pixels==null || bitmap==null || crop.width()<=0 || crop.height()<=0)return false;
        int ix=Math.round((point[0]-crop.left)*bitmap.getWidth()/crop.width()),iy=Math.round((point[1]-crop.top)*bitmap.getHeight()/crop.height());
        return ZaxBoxGrid.barTap(pixels,bitmap.getWidth(),bitmap.getHeight(),ix,iy)!=null;
    }
    private void stepTo(int[] keys,int i,int which){
        if(which!=walkRoute)return;
        if(pagePressed){pageHandler.postDelayed(()->stepTo(keys,i,which),40);return;}
        if(i>=keys.length){if(TWO_TAPS){L("en la casilla: elegida (otro toque avanza)");return;}L("en la casilla: confirma en 110 ms");pageHandler.postDelayed(()->{if(walkRoute==which)pulse(1);},110);return;}
        pagePressed=true;pad.accept(keys[i]);
        pageHandler.postDelayed(()->{pad.accept(0);pagePressed=false;pageHandler.postDelayed(()->stepTo(keys,i+1,which),45);},50);
    }
    /** (0.0.7 prueba 388, Zax: «la idea es pulsación directa, donde se toque que responda, no que haga un camino») the row
     *  under the finger set at once by the engine where it can (the game's own cursor, MenuCursorRequest), then chosen;
     *  only where the engine cannot is the cursor walked there, and faster than before */
    private void direct(int token,int target){
        if(token>0 && input.choose(token,target)){
            L("directo a "+target);
            final int sent=token;
            ui.postDelayed(()->{if(ticket()!=sent)return;if(geometry[2]==target){if(!TWO_TAPS)pulse(1);}else walk(target);},90);
            return;
        }
        walk(target);
    }
    private int fingerTicketOr(int ignored){return ticket();}
    private void walk(int target){L("camina a "+target+" desde "+geometry[2]);walkTarget=target;walkSteps=0;walkStep(++walkRoute);}
    private void walkStep(int which){
        if(which!=walkRoute || walkTarget<0)return;
        if(pagePressed){pageHandler.postDelayed(()->walkStep(which),40);return;}
        if(ticket()<=0){walkTarget=-1;return;}
        final int cols=Math.max(1,geometry[0]),now=geometry[2];
        if(now==walkTarget){walkTarget=-1;if(TWO_TAPS){L("en la fila: elegida (otro toque avanza)");return;}L("en la fila: confirma en 110 ms");pageHandler.postDelayed(()->{if(walkRoute==which)pulse(1);},110);return;}
        if(++walkSteps>geometry[1]*2+4){walkTarget=-1;return;}
        final int down=walkTarget/cols-now/cols,across=walkTarget%cols-now%cols;
        final int key=down>0?128:down<0?64:across>0?16:32;
        L("paso "+key+" (cursor "+now+" -> "+walkTarget+")");

        pagePressed=true;pad.accept(key);
        pageHandler.postDelayed(()->{pad.accept(0);pagePressed=false;pageHandler.postDelayed(()->walkStep(which),45);},50);
    }
    /** One press of the game's button (`mask`: 1 confirm, 16 / 32 right / left), held 55 ms. */
    private boolean confirmOnLift;
    private long downAt;
    private void pulse(int mask){
        // (0.0.6 prueba 353: found on Zax's phone, the Smithy's rows moved to but never chosen) the game takes no confirm
        // while the finger is still on the glass: it goes the moment the finger lifts, however long it stayed
        if(mask==1 && !lifted){confirmOnLift=true;L("confirma al soltar");return;}
        L("pulsa "+mask+(pagePressed?" (ocupado)":""));
        if(mask==1){final int antes=ticket();final int filas=geometry[1],cur=geometry[2];
            ui.postDelayed(()->{int t=ticket();L("tras confirmar: ficha "+antes+" -> "+t+", filas "+filas+" -> "+geometry[1]+", cursor "+cur+" -> "+geometry[2]);},350);}
        if(pagePressed)return;
        pagePressed=true;pad.accept(mask);
        pageHandler.postDelayed(()->{pad.accept(0);pagePressed=false;},55);
    }
    /** The way's presses, one after another (each held 55 ms and let go 55 ms: a game frame each at 20 FPS); then a look */
    private void press(int[] keys,int i,int which){
        if(which!=route || targetSlot<0)return;
        if(i>=keys.length){ui.postDelayed(retryLook,45);return;}
        pagePressed=true;pad.accept(keys[i]);
        pageHandler.postDelayed(()->{
            pad.accept(0);pagePressed=false;
            pageHandler.postDelayed(()->press(keys,i+1,which),55);
        },55);
    }
    /** (0.0.6 prueba 353, Zax: «cuando vuelvo a tocar después de salir… ni funciona») the menu under the finger is still
     *  the one it went down on although the game's word for it moved on (the menu sliding in, its cursor that just
     *  moved): the finger follows it, never dropped for that alone. */
    private boolean sameMenu(){
        int now=ticket();
        if(now==fingerTicket)return true;
        if(fingerTicket>0 && now>0 && boardKey!=0 && menuKey(now)==boardKey){fingerTicket=now;return true;}
        return false;
    }
    private void finish(){
        if(!released || !viewport()){return;}
        if(!sameMenu()){L("el menú cambió bajo el dedo (ficha "+fingerTicket+" -> "+ticket()+")");if(blindDown!=null){giveToGame();return;}fingerTicket=0;released=false;return;}
        // (0.0.6 prueba 357) a list the game follows: the plate under the finger, read in this look down its column
        if(fingerTicket>0 && geometry[0]==1 && pixels!=null && bitmap!=null && seen>=downAt && locate(downX,downY)){
            final int token=fingerTicket;
            int ix=Math.round((point[0]-crop.left)*bitmap.getWidth()/crop.width()),iy=Math.round((point[1]-crop.top)*bitmap.getHeight()/crop.height());
            int[] pl=ZaxBoxGrid.plateUnder(pixels,bitmap.getWidth(),bitmap.getHeight(),ix,iy,geometry[1]);
            if(pl!=null){
                fingerTicket=0;released=false;dropBlind();
                if(pl[0]==Integer.MIN_VALUE){L("entre dos placas ("+ix+","+iy+"): ninguna fila");return;}
                int to=Math.max(0,Math.min(geometry[1]-1,geometry[2]+pl[0]));
                L("placa bajo el dedo ("+ix+","+iy+") "+pl[1]+"-"+pl[2]+", "+pl[0]+" desde la encendida: cursor "+geometry[2]+" -> "+to);
                if(to==geometry[2])pulse(1);else direct(fingerTicketOr(to),to);
                owner.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                ZaxTouchBurst.emit(owner,downX,downY,Math.max(owner.getResources().getDisplayMetrics().density*22f,owner.getHeight()*.055f));
                return;
            }
            L("sin placas bajo el dedo ("+ix+","+iy+")");
        }
        if(fingerTicket<0 && seen>=downAt && pixels!=null && bitmap!=null && locate(downX,downY) &&
           !(held(fingerTicket) && cell(downX,downY)!=-1)){
            int ix=Math.round((point[0]-crop.left)*bitmap.getWidth()/crop.width()),iy=Math.round((point[1]-crop.top)*bitmap.getHeight()/crop.height());
            int[] c=ZaxBoxGrid.litCellTap(pixels,bitmap.getWidth(),bitmap.getHeight(),ix,iy);
            // (0.0.7 prueba 388, found at the Arena: the cell finder took the finger on a plate of the stack for a seam and
            // kept it) a seam there that is a plate of a stack: the stack's
            if(c!=null && c[0]==Integer.MIN_VALUE && ZaxBoxGrid.barTap(pixels,bitmap.getWidth(),bitmap.getHeight(),ix,iy)!=null)c=null;
            if(c!=null){
                fingerTicket=0;released=false;dropBlind();
                if(c[0]==Integer.MIN_VALUE){L("entre dos casillas ("+ix+","+iy+"): ninguna");return;}
                L("casilla bajo el dedo ("+ix+","+iy+"): "+c[0]+" columnas, "+c[1]+" filas desde la encendida (paso "+c[2]+")");
                final int[] keys=new int[Math.abs(c[0])+Math.abs(c[1])];
                int k=0;
                for(int i=0;i<Math.abs(c[0]);i++)keys[k++]=c[0]>0?16:32;
                for(int i=0;i<Math.abs(c[1]);i++)keys[k++]=c[1]>0?128:64;
                stepTo(keys,0,++walkRoute);
                owner.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                ZaxTouchBurst.emit(owner,downX,downY,Math.max(owner.getResources().getDisplayMetrics().density*22f,owner.getHeight()*.055f));
                return;
            }
        }
        // (0.0.7 prueba 386, Zax at the Arena: «tocar cada opción directo») a stack of wide plates no board finder takes (the
        // Arena's three options): the plate under the finger, counted from the lit one; the lit one itself is confirmed
        if(fingerTicket<0 && seen>=downAt && pixels!=null && bitmap!=null && locate(downX,downY) && !(held(fingerTicket) && cell(downX,downY)!=-1)){
            int ix=Math.round((point[0]-crop.left)*bitmap.getWidth()/crop.width()),iy=Math.round((point[1]-crop.top)*bitmap.getHeight()/crop.height());
            int[] b=ZaxBoxGrid.barTap(pixels,bitmap.getWidth(),bitmap.getHeight(),ix,iy);
            if(b!=null){
                fingerTicket=0;released=false;dropBlind();
                L("placa de una pila bajo el dedo ("+ix+","+iy+"): "+b[0]+" desde la encendida (paso "+b[1]+")");
                if(b[0]==0)pulse(1);
                else{
                    final int[] keys=new int[Math.abs(b[0])];
                    for(int i=0;i<keys.length;i++)keys[i]=b[0]>0?128:64;
                    stepTo(keys,0,++walkRoute);
                }
                owner.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                ZaxTouchBurst.emit(owner,downX,downY,Math.max(owner.getResources().getDisplayMetrics().density*22f,owner.getHeight()*.055f));
                return;
            }
        }
        if(fingerTicket>0 && geometry[0]==1 && seen<downAt){ui.postDelayed(retryLook,16);return;}  // (its look of now first)
        if(!cached(fingerTicket)){ui.postDelayed(retryLook,16);return;}
        int token=fingerTicket;
        if(SystemClock.uptimeMillis()>deadline ||
           surface!=touchedSurface || surface.getWidth()!=touchWidth || surface.getHeight()!=touchHeight ||
           !frame.equals(touchFrame) || !nativeViewport.equals(touchViewport) ||
           !locate(downX,downY) || !inverse.equals(touchTransform)){
            L("toque fuera de tiempo o de lugar");
            if(blindDown!=null){giveToGame();return;}
            fingerTicket=0;released=false;return;
        }
        int target=cell(downX,downY);
        L("elige: ficha="+token+" tipo="+geometry[3]+" cols="+(grid==null?-1:grid.cols)+" filas="+(grid==null?-1:grid.rows)+" cursor="+geometry[2]+" celda="+target);
        if(target==-1 && blindDown!=null){giveToGame();return;}  // (a board, but not under the finger: the game's)
        fingerTicket=0;released=false;dropBlind();

        // (0.0.6, Zax: «considera todos los eventos táctiles») a finger that slid a little before it lifted (into the
        // next cell, or out of the board) is still a tap on the cell it went down on
        if(target==-1)return;
        if(target!=cell(upX,upY) && Math.hypot(upX-downX,upY-downY)>slop*2.5f)return;
        int page=grid.pageKey(target);
        if(page!=0){
            if(pagePressed)return;
            pagePressed=true;pad.accept(page);
            pageHandler.postDelayed(()->{pad.accept(0);pagePressed=false;},65);
        }else if(grid.cols==1 && grid.rows>1 && geometry[3]!=9 && geometry[3]!=BOARD){
            // (0.0.5c, Zax: «cuando se toca un cuadro se selecciona otro, no está alineado… hazlo fijo, directo») a list: the
            // game's own cursor taken to the row under the finger, each step seen in the picture, and confirmed only once
            // the lit row is the one under the finger, whatever the list's pitch was taken to be
            // (0.0.6 prueba 353, Zax: «que se separen respetando las separaciones de esos rectángulos… sigue mezclándose»)
            // a list the game follows: the row is the plate under the finger (ZaxBoxGrid.cell: a gap between plates is no
            // row), counted from the lit plate of this look; the game's cursor taken there and confirmed
            if(token>0 && grid.row>=0 && target>=0 && target<grid.rows){
                // (0.0.6 prueba 356: found on the phone, the look's lit plate one behind the game's cursor) every plate on the
                // picture: the plate's own index is the row; else counted from the lit one
                int to=grid.plated() && grid.rows==geometry[1]?target:Math.max(0,Math.min(geometry[1]-1,geometry[2]+target-grid.row));
                L("lista: fila "+target+" (encendida en la imagen "+grid.row+", cursor "+geometry[2]+") -> "+to);
                if(to==geometry[2])pulse(1);else direct(fingerTicketOr(to),to);
            }else seek((point[1]-crop.top)*bitmap.getHeight()/crop.height(),token);
        }else if(token<0){
            targetSlot=target;expectedSlot=-1;targetBoard=grid;navigationDeadline=SystemClock.uptimeMillis()+4000;gridMoved=false;
            advanceGrid();
        }else{
            final boolean moveOnly=geometry[3]==BOARD;
            final int kindNow=geometry[3];
            // (prueba 396) a tap on the cell already chosen goes ahead; any other only chooses it
            if(TWO_TAPS && target>=0 && target==geometry[2] && kindNow!=9){L("ya elegida: avanza");pulse(1);
                owner.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                ZaxTouchBurst.emit(owner,downX,downY,Math.max(owner.getResources().getDisplayMetrics().density*22f,owner.getHeight()*.055f));
                return;}
            final boolean took=input.choose(token,target);
            L("motor elige celda "+target+": "+(took?"tomado":"no tomado"));

            if(!took){
                // (0.0.5c, Zax: «cada opción, cada asunto», found on his phone: the town's Menú answered no tap, though its
                // rows were found) the game's own arrows to the row, then the confirm
                if(moveOnly)return;
                if(kindNow==9){if(target==-2||target==-3)pulse(target==-2?32:16);else return;}
                else walk(target);
            }else if(kindNow!=9 && !moveOnly){
                // the engine took the tap but the menu did not move: the arrows' way, from where the game says it is
                final int sent=token;
                ui.postDelayed(()->{if(walkTarget<0 && ticket()==sent && geometry[2]!=target)walk(target);
                    else if(walkTarget<0 && ticket()==sent && !TWO_TAPS)pulse(1);},260);
            }
            if(moveOnly && !TWO_TAPS){confirmCell=target;confirmDeadline=SystemClock.uptimeMillis()+900;ui.postDelayed(retryLook,45);}
        }
        owner.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        // (0.4.38) the port's touch effect where the finger chose, as on its buttons
        ZaxTouchBurst.emit(owner,downX,downY,Math.max(owner.getResources().getDisplayMetrics().density*22f,owner.getHeight()*.055f));
    }
    // (0.0.5c, Zax: «donde haya símbolos… hace un botón: en el cofre, con START cámara, ese botón que haga esa función»)
    // the game's button hints on the picture (ZaxHints), looked for twice a second on a copy 480 pixels high
    private Bitmap hintBitmap;private int[] hintPixels;
    private volatile int[] hintBoxes=new int[0];
    private boolean hintBusy;private long hintSeen;private int hintW,hintH;
    private final Rect hintCrop=new Rect();private SurfaceView hintSurface;
    void hints(boolean on){
        if(!on){hintBoxes=new int[0];return;}
        long now=SystemClock.uptimeMillis();
        // (prueba 368, Zax: «demoran al aparecer») a look every 0.3 s (0.7 before)
        if(hintBusy || now-hintSeen<300 || !owner.isShown() || !viewport())return;
        // (0.0.6 prueba 365: the Smithy's «X Ver pantalla / Y Habilidades», a small piece, had its X and Y under 11 pixels
        // on a copy 480 high, and none was found) a copy 600 pixels high
        // (prueba 366) the whole picture, not only the game's: a piece the player moved past it is looked for too
        final Rect whole=new Rect(0,0,frame.width(),frame.height());
        // (prueba 368, found on the phone: at 595 the Smithy's X was still missed) 720 high
        final int height=Math.round(720f*whole.height()/projectedHeight);
        final int width=Math.round(height*whole.width()/(float)whole.height());
        if(width<72 || width>4500 || height<28 || height>1400)return;
        if(hintBitmap==null || hintBitmap.getWidth()!=width || hintBitmap.getHeight()!=height){
            hintBitmap=Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888);hintPixels=new int[width*height];
        }
        final Rect source=whole;final SurfaceView from=surface;final Bitmap into=hintBitmap;final int[] pixels=hintPixels;
        hintBusy=true;hintSeen=now;
        try{
            capture.request(from,source,into,result->{
                if(result!=PixelCopy.SUCCESS){hintBusy=false;return;}
                into.getPixels(pixels,0,width,0,0,width,height);
                scanner.execute(()->{
                    int[] found;
                    try{found=ZaxHints.find(pixels,width,height);}catch(RuntimeException e){found=new int[0];}
                    final int[] boxes=found;
                    ui.post(()->{
                        if(boxes.length!=hintBoxes.length)L("avisos del juego: "+boxes.length/5+" en la copia "+width+"x"+height+" de "+source.toShortString()+" (superficie "+frame.width()+"x"+frame.height()+")");
                        hintBoxes=boxes;hintCrop.set(source);hintSurface=from;hintW=width;hintH=height;
                        hintBusy=false;hintSeen=SystemClock.uptimeMillis();});
                });
            },ui);
        }catch(IllegalArgumentException invalid){hintBusy=false;}
    }
    /** (0.0.6 prueba 364) The game's hint of `button` (ZaxHints' mask) on the screen now, in the owner view's pixels:
     *  {left, top, right, bottom}, or null when the game does not show it. */
    float[] hintRect(int button){
        int[] b=hintBoxes;
        if(b.length==0 || SystemClock.uptimeMillis()-hintSeen>1500 || !viewport() || surface!=hintSurface ||
           hintCrop.width()!=frame.width() || hintCrop.height()!=frame.height())return null;
        for(int i=0;i+4<b.length;i+=5){
            if(b[i+4]!=button)continue;
            from.reset();to.reset();ZaxGameSurfaceRelay.toRoot(owner,from);ZaxGameSurfaceRelay.toRoot(surface,to);
            Matrix back=new Matrix();
            if(!from.invert(back))return null;
            back.preConcat(to);  // (the surface's pixels to the owner's)
            float sx=surface.getWidth()/(float)frame.width(),sy=surface.getHeight()/(float)frame.height();
            float[] pts={b[i]*frame.width()/(float)hintW*sx,b[i+1]*frame.height()/(float)hintH*sy,
                         b[i+2]*frame.width()/(float)hintW*sx,b[i+3]*frame.height()/(float)hintH*sy};
            back.mapPoints(pts);
            return new float[]{Math.min(pts[0],pts[2]),Math.min(pts[1],pts[3]),Math.max(pts[0],pts[2]),Math.max(pts[1],pts[3])};
        }
        return null;
    }
    /** The button of the hint under the finger (ZaxHints' masks), or 0. */
    int hintAt(float x,float y){
        int[] b=hintBoxes;
        if(b.length==0 || SystemClock.uptimeMillis()-hintSeen>1500 || !viewport() || surface!=hintSurface ||
           hintCrop.width()!=frame.width() || hintCrop.height()!=frame.height())return 0;
        locate(x,y);  // (its point on the surface, inside the game's picture or not)
        if(point[0]<0 || point[1]<0 || point[0]>=frame.width() || point[1]>=frame.height())return 0;
        float ix=point[0]*hintW/frame.width(),iy=point[1]*hintH/frame.height();
        int best=0;float near=Float.MAX_VALUE;
        for(int i=0;i+4<b.length;i+=5){
            if(ix<b[i] || ix>b[i+2] || iy<b[i+1] || iy>b[i+3])continue;
            // (the shoulders' plates only in a menu: in a hunt, the item bar's «L» is not a page)
            if(mode==0 && (b[i+4]==ZaxHints.L || b[i+4]==ZaxHints.R))continue;
            float d=Math.abs(iy-(b[i+1]+b[i+3])*.5f);
            if(d<near){near=d;best=b[i+4];}
        }
        return best;
    }
    /** (0.0.5c, Zax's item box in his house: its list is drawn over the corner where the touch screen's picture is, and
     *  the finger went to that picture) a menu's row under the finger, on the board last seen: the menu keeps it. */
    boolean wants(float x,float y){
        if(mode==0 || grid==null || bitmap==null)return false;
        int t=ticket();
        if(t==0 || !held(t) || !viewport() || !locate(x,y))return false;
        return cell(x,y)!=-1;
    }
    boolean touch(MotionEvent e){
        int action=e.getActionMasked();
        if(action==MotionEvent.ACTION_DOWN){
            int now=live.getAsInt();
            if(now!=mode){reset();mode=now;}
            if(now==0)return false;
            if(controlAt(e.getX(),e.getY()))return false;
            targetSlot=expectedSlot=-1;
            int token=ticket();
            // (0.0.5c) a page arrow beside the board: its page, at once (held while the finger is down)
            if(token!=0 && arrows!=null && gridSurface==surface && viewport() && locate(e.getX(),e.getY()) && bitmap!=null){
                float ix=(point[0]-crop.left)*bitmap.getWidth()/crop.width(),iy=(point[1]-crop.top)*bitmap.getHeight()/crop.height();
                int key=arrows.pageKey(arrows.cell(ix,iy));
                if(key!=0 && !pagePressed){
                    tapKey(key);touchId=e.getPointerId(0);
                    owner.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                    return true;
                }
            }
            // (0.0.7, Zax: «el R y L que están para ver más inf de los monstruos») the game's «L n/m R» marks: L or R
            if(token!=0 && viewport() && locate(e.getX(),e.getY()) && bitmap!=null && pixels!=null && !pagePressed){
                int ix=Math.round((point[0]-crop.left)*bitmap.getWidth()/crop.width()),iy=Math.round((point[1]-crop.top)*bitmap.getHeight()/crop.height());
                int key=ZaxBoxGrid.shoulderBox(pixels,bitmap.getWidth(),bitmap.getHeight(),ix,iy);
                if(key!=0){
                    L("marca de hombro bajo el dedo ("+ix+","+iy+"): "+(key==512?"L":"R"));
                    tapKey(key,150);
                    touchId=e.getPointerId(0);
                    owner.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                    return true;
                }
            }
            // (0.0.7 prueba 393) a green page arrow alone under the finger (the Arena's list): its page, held while the finger stays
            if(token!=0 && viewport() && locate(e.getX(),e.getY()) && bitmap!=null && pixels!=null && !pagePressed){
                int ix=Math.round((point[0]-crop.left)*bitmap.getWidth()/crop.width()),iy=Math.round((point[1]-crop.top)*bitmap.getHeight()/crop.height());
                // (only beside a list seen in this menu, level with it: a feather or a leaf of the scene is no arrow)
                final ZaxBoxGrid g=grid;
                boolean beside=g!=null && g.rows>1 && iy>=g.y-g.rowHeight() && iy<=g.y+g.rows*g.pitch+g.rowHeight() &&
                               (ix<g.x || ix>g.x+g.cols*g.cellW());
                // (0.0.7, Zax: «las crucetas izquierda y derecha de la encargada, las de color verde, son pad derecha y pad
                // izquierdo») the arrows of a list's heading too (the Guildmarm's «◄ ★ ►» over her quests): above the list,
                // within its width and a row's either side
                boolean heading=g!=null && g.rows>1 && iy<g.y && iy>=g.y-3*g.rowHeight() &&
                                ix>=g.x-g.cellW() && ix<=g.x+(g.cols+1)*g.cellW();
                // (0.0.7, Zax: «las flechas derechas no funcionan») the Quest Counter's right arrow lies over the list's
                // right edge: an arrow on either edge of the list (within 8 % of the picture's height) counts too
                float band=bitmap.getHeight()*0.08f;
                boolean edge=g!=null && g.rows>1 && iy>=g.y-g.rowHeight() && iy<=g.y+g.rows*g.pitch+g.rowHeight() &&
                             (ix<g.x+band || ix>g.x+g.cols*g.cellW()-band);
                beside=beside||heading||edge;
                int key=beside?ZaxBoxGrid.sideArrow(pixels,bitmap.getWidth(),bitmap.getHeight(),ix,iy):0;
                if(key!=0){
                    L("flecha verde bajo el dedo ("+ix+","+iy+"): "+(key==32?"página anterior":"página siguiente"));
                    // (prueba 399, Zax: «las crucetas verdes no son R o L, son pad derecha o pad izquierda») the cross's left /
                    // right, held 150 ms as a finger's press is (398 learnt the shoulders from a look taken too soon)
                    tapKey(key,150);
                    touchId=e.getPointerId(0);
                    owner.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                    return true;
                }
            }
            if(atSmithy()){L("herrería: las filas no toman el dedo (ficha="+token+")");return false;}
            if(token==0 || !viewport() || !locate(e.getX(),e.getY())){L("dedo fuera del menú (ficha="+token+")");return false;}
            boolean ready=cached(token),known=held(token);
            L("dedo abajo: ficha="+token+" visto="+known+" listo="+ready+" modo=0x"+Integer.toHexString(mode));
            looksLeft=LOOKS_A_TAP;
            // (0.4.63) a board only the picture shows and none seen in this menu yet: the finger goes on to the game, and a
            // look is taken now (the menu's own look comes as it opens); a board seen in this menu but not under the
            // finger: the finger goes on. A board seen a while ago: a look first, the tap acts on it.
            // (0.0.5c, Zax: «el touch en los interfaces solo es de un paso… cuando entro y salgo ya no funciona»; found on his
            // phone: the item box's sets, a menu the engine named but whose board no look could find, kept every finger
            // and gave none to the game) no board seen for this menu: the finger goes on to the game, and a look is taken
            // (0.0.6, Zax: «no me responde como se debe en un principio… sólo un toque, al segundo deja de funcionar… que
            // permita muchos toques, incluso saliendo o entrando al panel») a menu just opened or come back to, whose board
            // no look has found yet: the finger is kept and a look taken now; the tap acts on the board as the look finds
            // it (finish, from the look's end). Only a menu whose looks keep finding no board gives the finger to the game.
            if(!known){
                // (a menu sliding in shows no board for its first looks: only after four empty looks, or two once the
                // menu's first 4 s are over, is it taken for a menu with no board)
                if(noBoardKey==menuKey(token) && (noBoardLooks>=4 || (noBoardLooks>=2 && SystemClock.uptimeMillis()-menuSince>=4000)) && !stackUnder()){sample();return tapToGame(e);}
                touchViewport.set(nativeViewport);touchFrame.set(frame);touchTransform.set(inverse);
                touchedSurface=surface;touchWidth=surface.getWidth();touchHeight=surface.getHeight();
                downX=e.getX();downY=e.getY();touchId=e.getPointerId(0);fingerTicket=token;
                // (0.0.6 prueba 352, Zax: «solo es un touch sensible o un touch permanente, sea cual sea debe de dar la
                // respuesta… la sensibilidad debe de ser al toque») the tap is the finger going down: it acts as soon as
                // the look lands, whether the finger is still on the glass or already lifted, however long it stays
                upX=downX;upY=downY;released=true;lifted=false;deadline=SystemClock.uptimeMillis()+1500;downAt=SystemClock.uptimeMillis();
                dropBlind();blindDown=MotionEvent.obtain(e);forwarding=false;
                sample();
                // (0.0.6 prueba 353: found on the phone, a finger held 3 s for a look that never came) 350 ms at most
                final int kept=token;
                if(!(kept>0 && geometry[0]==1))ui.postDelayed(()->{if(fingerTicket==kept && blindDown!=null && released && grid==null)giveToGame();},350);
                return true;
            }
            dropBlind();forwarding=false;
            final boolean listaDelJuego=token>0 && geometry[0]==1;
            downAt=SystemClock.uptimeMillis();
            if(known && !listaDelJuego && cell(e.getX(),e.getY())==-1){
                if(token<0){
                    // (0.0.6 prueba 358) a board only the picture shows: the look of now decides (a dark box the board
                    // finders miss: its lit cell and pitch), else the finger is the game's
                    touchViewport.set(nativeViewport);touchFrame.set(frame);touchTransform.set(inverse);
                    touchedSurface=surface;touchWidth=surface.getWidth();touchHeight=surface.getHeight();
                    downX=e.getX();downY=e.getY();upX=downX;upY=downY;touchId=e.getPointerId(0);fingerTicket=token;
                    released=true;lifted=false;deadline=SystemClock.uptimeMillis()+1500;
                    dropBlind();blindDown=MotionEvent.obtain(e);forwarding=false;
                    lastRefresh=0;seen=0;sample();
                    return true;
                }
                L("fuera de las filas: dedo en la imagen "+Math.round((point[0]-crop.left)*bitmap.getWidth()/crop.width())+","+Math.round((point[1]-crop.top)*bitmap.getHeight()/crop.height())+
                  " tablero x="+grid.x+" y="+grid.y+" alto="+grid.rowHeight()+" filas="+grid.rows+" paso="+grid.pitch+" (imagen "+bitmap.getWidth()+"x"+bitmap.getHeight()+") -> al juego");
                return tapToGame(e);
            }
            touchViewport.set(nativeViewport);touchFrame.set(frame);touchTransform.set(inverse);
            touchedSurface=surface;touchWidth=surface.getWidth();touchHeight=surface.getHeight();
            downX=e.getX();downY=e.getY();touchId=e.getPointerId(0);fingerTicket=token;
            // (0.0.6 prueba 352) the board's cell under the finger: chosen at once, as the finger goes down (a light touch
            // or one that stays); a board seen a while ago: chosen the moment its fresh look lands
            upX=downX;upY=downY;released=true;lifted=false;deadline=SystemClock.uptimeMillis()+1500;
            if(ready && !(token>0 && geometry[0]==1)){finish();}
            else{lastRefresh=0;seen=0;sample();}  // (0.0.6 prueba 353: a list the game follows: a look of now first)
            return true;
        }
        if(action==MotionEvent.ACTION_UP || action==MotionEvent.ACTION_CANCEL){
            lifted=true;
            if(confirmOnLift){confirmOnLift=false;if(action==MotionEvent.ACTION_UP)ui.post(()->{if(pagePressed)pageHandler.postDelayed(()->pulse(1),70);else pulse(1);});}
        }
        if(forwarding){
            if(toGame!=null)toGame.accept(e);
            if(action==MotionEvent.ACTION_UP || action==MotionEvent.ACTION_CANCEL){forwarding=false;touchId=-1;}
            return true;
        }
        if(touchId<0)return false;
        if(arrowHeld!=0){
            if(action==MotionEvent.ACTION_UP || action==MotionEvent.ACTION_CANCEL){arrowHeld=0;touchId=-1;}
            return true;
        }
        if(action==MotionEvent.ACTION_MOVE){
            int i=e.findPointerIndex(touchId);
            // (0.0.6) a finger that moves a little is still a tap: up to three times the system's slop
            if(i<0 || Math.hypot(e.getX(i)-downX,e.getY(i)-downY)>slop*3){
                // (prueba 397, Zax: «todo sigue igual»: found on his phone, a finger that barely moved went to the game held,
                // as a drag) the game gets a tap here too; the rest of the finger is kept from it
                if(blindDown!=null){giveToGame(false);return true;}
                fingerTicket=0;
            }
        }else if(action==MotionEvent.ACTION_POINTER_DOWN || action==MotionEvent.ACTION_CANCEL){fingerTicket=0;dropBlind();}
        if(action==MotionEvent.ACTION_CANCEL || action==MotionEvent.ACTION_UP){

            lifted=true;
            // (0.0.6 prueba 352) the tap already counted as the finger went down: the lift only ends the finger (a finger
            // still kept for a look that has not landed: its look decides, the lift goes with it)
            if(action==MotionEvent.ACTION_UP && fingerTicket!=0 && mode==live.getAsInt() && blindDown!=null &&
               Math.hypot(e.getX()-downX,e.getY()-downY)>slop*3)giveToGame();  // (moved away and lifted: the game's)
            touchId=-1;
        }
        return true;
    }
}
