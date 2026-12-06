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
    private static native int readCursor(int[] geometry);
    private static native boolean pick(int ticket,int cell);
    /** The lit cell of a 10x10 board as seen on screen; a negative column says a move of ours was not followed. */
    private static native void observe(int col,int row);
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
    private boolean busy,released,pagePressed;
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
        targetSlot=expectedSlot=-1;targetBoard=null;confirmCell=-1;
        ui.removeCallbacks(retryLook);gridSurface=null;
        generation++;mode=0;grid=null;boardTicket=0;fingerTicket=0;touchId=-1;released=false;
        menuKey=0;boardKey=0;looksLeft=0;
        pageHandler.removeCallbacksAndMessages(null);
        if(pagePressed){pad.accept(0);pagePressed=false;}
    }
    void update(int next){
        if(next!=mode){reset();mode=next;}
        if(mode==0 || busy)return;
        int key=menuKey(ticket());
        if(key!=menuKey){menuKey=key;if(key!=0)sample();}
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
        if(confirmCell<0 && targetSlot<0 && !released && cached(ticket) && SystemClock.uptimeMillis()-seen<150)return;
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
                    ZaxBoxGrid candidate=ticket==VISUAL_PROMPT?ZaxBoxGrid.prompt(pixels,width,height):ticket==VISUAL_GRID?ZaxBoxGrid.squares(pixels,width,height):ZaxBoxGrid.find(pixels,width,height,cols,rows,cursor);
                    ZaxBoxGrid seenNow=ticket==VISUAL_GRID && candidate!=null && (candidate.cols!=10 || candidate.rows!=10)?null:candidate;
                    // (0.4.40) no board: a list with its lit row (the quest counter's): a tap goes to the row and confirms it
                    if(seenNow==null && ticket==VISUAL_GRID)seenNow=ZaxBoxGrid.visualList(pixels,width,height);
                    // (0.4.38) not found in this picture: the board last seen whole, with the cell the game says now (not the
                    // storage board: there the picture itself confirms each cell)
                    if(seenNow==null && ticket>0 && cols>1 && kind!=9 && kind!=BOARD && lastBoard!=null && lastKind==kind &&
                       lastBoard.cols==cols && lastBoard.rows==rows && lastCrop.equals(source) &&
                       SystemClock.uptimeMillis()-lastBoardAt<BOARD_KEPT_MS && cursor>=0 && cursor<cols*rows)
                        seenNow=lastBoard.lit(cursor%cols,cursor/cols);
                    else if(seenNow!=null && ticket>0 && cols>1){
                        lastBoard=seenNow;lastKind=kind;lastCrop.set(source);lastBoardAt=SystemClock.uptimeMillis();
                    }
                    final ZaxBoxGrid observed=seenNow;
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
                            seen=SystemClock.uptimeMillis();
                            if(!same){if(released)finish();}
                            else{
                            if(ticket==VISUAL_GRID && observed!=null && observed.cols==10 && observed.rows==10 && !pagePressed)
                                input.seen(observed.col,observed.row);
                            if(confirmCell>=0 && ticket>0 && kind==BOARD && observed!=null && cursor==confirmCell && !pagePressed){
                                confirmCell=-1;pagePressed=true;pad.accept(1);
                                pageHandler.postDelayed(()->{pad.accept(0);pagePressed=false;},65);
                            }
                            if(targetSlot>=0)advanceGrid();
                            else if(released)finish();
                            }
                        }
                        retry();
                        if(confirmCell>=0)ui.postDelayed(retryLook,30);
                    });
                });
            },ui);
        }catch(IllegalArgumentException invalid){busy=false;grid=null;retry();}
    }
    private void retry(){
        if(fingerTicket==0 || SystemClock.uptimeMillis()>deadline){fingerTicket=0;released=false;return;}
        if(released){
            ui.removeCallbacks(retryLook);
            if(!viewport() || ticket()!=fingerTicket){released=false;fingerTicket=0;return;}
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
            pagePressed=true;pad.accept(1);
            pageHandler.postDelayed(()->{pad.accept(0);pagePressed=false;},55);
            return;
        }
        final int across=col-grid.col,down=row-grid.row;
        final int[] keys=new int[Math.abs(across)+Math.abs(down)];
        int k=0;
        for(int i=0;i<Math.abs(across);i++)keys[k++]=across>0?16:32;
        for(int i=0;i<Math.abs(down);i++)keys[k++]=down>0?128:64;
        press(keys,0,++route);
    }
    private int route;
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
    private void finish(){
        if(!released || !viewport() || !cached(fingerTicket))return;
        int token=fingerTicket;fingerTicket=0;released=false;
        if(ticket()!=token || SystemClock.uptimeMillis()>deadline ||
           surface!=touchedSurface || surface.getWidth()!=touchWidth || surface.getHeight()!=touchHeight ||
           !frame.equals(touchFrame) || !nativeViewport.equals(touchViewport) ||
           !locate(downX,downY) || !inverse.equals(touchTransform))return;
        int target=cell(downX,downY);
        if(target==-1 || target!=cell(upX,upY))return;
        int page=grid.pageKey(target);
        if(page!=0){
            if(pagePressed)return;
            pagePressed=true;pad.accept(page);
            pageHandler.postDelayed(()->{pad.accept(0);pagePressed=false;},65);
        }else if(token<0){
            targetSlot=target;expectedSlot=-1;targetBoard=grid;navigationDeadline=SystemClock.uptimeMillis()+4000;
            advanceGrid();
        }else{
            final boolean moveOnly=geometry[3]==BOARD;
            if(!input.choose(token,target))return;
            if(moveOnly){confirmCell=target;confirmDeadline=SystemClock.uptimeMillis()+900;ui.postDelayed(retryLook,45);}
        }
        owner.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
        // (0.4.38) the port's touch effect where the finger chose, as on its buttons
        ZaxTouchBurst.emit(owner,downX,downY,Math.max(owner.getResources().getDisplayMetrics().density*22f,owner.getHeight()*.055f));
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
            if(token==0 || !viewport() || !locate(e.getX(),e.getY()))return false;
            boolean ready=cached(token),known=held(token);
            looksLeft=LOOKS_A_TAP;
            // (0.4.63) a board only the picture shows and none seen in this menu yet: the finger goes on to the game, and a
            // look is taken now (the menu's own look comes as it opens); a board seen in this menu but not under the
            // finger: the finger goes on. A board seen a while ago: a look first, the tap acts on it.
            if(token<0 && !known){sample();return false;}
            if(known && cell(e.getX(),e.getY())==-1)return false;
            touchViewport.set(nativeViewport);touchFrame.set(frame);touchTransform.set(inverse);
            touchedSurface=surface;touchWidth=surface.getWidth();touchHeight=surface.getHeight();
            downX=e.getX();downY=e.getY();touchId=e.getPointerId(0);fingerTicket=token;
            released=false;deadline=SystemClock.uptimeMillis()+900;
            if(!ready)sample();
            return true;
        }
        if(touchId<0)return false;
        if(action==MotionEvent.ACTION_MOVE){
            int i=e.findPointerIndex(touchId);
            if(i<0 || Math.hypot(e.getX(i)-downX,e.getY(i)-downY)>slop)fingerTicket=0;
        }else if(action==MotionEvent.ACTION_POINTER_DOWN || action==MotionEvent.ACTION_CANCEL)fingerTicket=0;
        if(action==MotionEvent.ACTION_CANCEL || action==MotionEvent.ACTION_UP){
            if(action==MotionEvent.ACTION_UP && fingerTicket!=0 && mode==live.getAsInt()){
                upX=e.getX();upY=e.getY();
                released=Math.hypot(upX-downX,upY-downY)<=slop;
                if(released){finish();if(released)sample();}
            }
            touchId=-1;
        }
        return true;
    }
}
