// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

/** Finds a highlighted square and the adjacent rows of inset inventory slots in the game image. */
final class ZaxBoxGrid {
    final int x,y,pitch,cols,rows,col,row;
    private final float cellWidth,cellHeight;
    private int previousPage=-1,nextPage=-1,valueLeft=-1,valueRight=-1;
    private boolean shoulderPages;
    /** (0.0.6 prueba 353) a list of plates apart: each plate's own top (row 0's) and height; a finger in a gap is no row */
    private int plateTop=-1,plateHeight=-1;
    private float promptWidth;
    private int[] titleInk;
    static final int PREVIOUS=1000,NEXT=1001;

    ZaxBoxGrid(int x,int y,int pitch,int cols,int rows,int col,int row){
        this(x,y,pitch,pitch,cols,rows,col,row);
    }
    private ZaxBoxGrid(int x,int y,float sx,float sy,int cols,int rows,int col,int row){
        this.x=x;this.y=y;this.cellWidth=sx;this.cellHeight=sy;this.pitch=Math.round(sy);
        this.cols=cols;this.rows=rows;this.col=col;this.row=row;
    }
    /** (0.0.5c) Row r's top and a row's height, in the picture's pixels. */
    float rowTop(int r){return y+r*cellHeight;}
    float rowHeight(){return cellHeight;}
    float cellW(){return cellWidth;}  // (0.0.7 prueba 393)
    /** (0.0.6 prueba 356) found by its own plates, all of them on the picture: a plate's index is the game's row */
    boolean plated(){return plateHeight>0;}
    /** (0.4.38) The same board with another cell lit: what the last look at it showed, with the cell the game says now. */
    ZaxBoxGrid lit(int col,int row){
        ZaxBoxGrid g=new ZaxBoxGrid(x,y,cellWidth,cellHeight,cols,rows,col,row);
        g.previousPage=previousPage;g.nextPage=nextPage;g.shoulderPages=shoulderPages;g.promptWidth=promptWidth;g.titleInk=titleInk;
        g.plateTop=plateTop;g.plateHeight=plateHeight;
        return g;
    }
    int cell(float px,float py){
        if(py<y && py>=y-cellHeight*1.1f){
            // (0.0.5c, Zax: «que respondan al touch») a finger's width around each arrow, never past the middle between them
            float radius=cellHeight*.9f;
            if(previousPage>=0 && nextPage>=0)radius=Math.min(radius,Math.abs(nextPage-previousPage)*.45f);
            if(previousPage>=0 && Math.abs(px-previousPage)<=radius)return PREVIOUS;
            if(nextPage>=0 && Math.abs(px-nextPage)<=radius)return NEXT;
        }
        // (0.0.6, Zax: «cuando tocas un apartado no reconoce hasta que le des en el medio») a list of one column: its
        // rows answer a finger a good way past the lit bar's sides too (the bar is often only as wide as the words), and
        // from half a row above the first one to half a row under the last
        // (0.0.6 prueba 353, Zax: «que se separen respetando las separaciones de esos rectángulos») plates apart: only a
        // finger on a plate (a little past its rim, never into the gap's middle) is that plate's row
        if(cols==1 && promptWidth<=0 && plateHeight>0){
            if(px<x-cellHeight*.5f || px>=x+cellWidth+cellHeight*.5f)return -1;
            int r=Math.round((py-plateTop-plateHeight*.5f)/cellHeight);
            if(r<0 || r>=rows)return -1;
            float top=plateTop+r*cellHeight,gap=cellHeight-plateHeight,edge=Math.min(3f,gap*.35f);
            return py>=top-edge && py<top+plateHeight+edge?r:-1;
        }
        if(cols==1 && promptWidth<=0){
            float side=Math.max(cellWidth*.35f,cellHeight);
            if(px<x-side || px>=x+cellWidth+side || py<y-cellHeight*.5f || py>=y+cellHeight*(rows+.5f))return -1;
            int r=(int)Math.floor((py-y)/cellHeight);
            return Math.max(0,Math.min(rows-1,r));
        }
        // (0.0.6, Zax: «considera todos los eventos táctiles») a board of several cells and the «Sí / No» plates: a third of
        // a cell's margin round the board, the finger taken to the nearest cell; a plate answers a little past its face
        float mx=cellWidth*.33f,my=cellHeight*.33f;
        if(px<x-mx || py<y-my || px>=x+cellWidth*cols+mx || py>=y+cellHeight*rows+my)return -1;
        if(promptWidth>0 && Math.abs((Math.max(x,Math.min(px,x+cellWidth*cols-1))-x)%cellWidth-cellWidth*.5f)>promptWidth*.65f)return -1;
        int c=Math.max(0,Math.min(cols-1,(int)Math.floor((px-x)/cellWidth)));
        int r=Math.max(0,Math.min(rows-1,(int)Math.floor((py-y)/cellHeight)));
        return r*cols+c;
    }
    void locateValueArrows(int[] p,int w,int h){
        int cy=Math.round(y+(row+.5f)*cellHeight),length=(int)cellWidth;
        if(cy<0 || cy>=h || x<0 || x+length>w)return;
        valueLeft=greenArrow(p,w,x,cy,length/2);
        valueRight=greenArrow(p,w,x+length/2,cy,length-length/2);
        // (0.0.5c, Zax: «hay opciones dentro de opción para poner sí, no o cambiar los demás», the hunt's Menú › Opciones)
        // its value's arrows are yellow, both on the row's right half («◄ Sí ►»): the first and the last yellow mark
        if(valueLeft<0 || valueRight<0){
            int first=-1,last=-1,run=0;
            for(int i=2;i<length-2;i++){
                if(yellow(p[cy*w+x+i])){if(++run==3){int c=x+i-1;if(first<0)first=c;last=c;}}
                else run=0;
            }
            if(first>=0 && last-first>=cellHeight){valueLeft=first;valueRight=last;}
            // one arrow only (the value at its end, «◄ Máximo»): the right one sits at the row's end, the left one before
            // the value
            else if(first>=0 && x+length-first<cellHeight*1.4f)valueRight=first;
            else if(first>=0)valueLeft=first;
        }
    }
    private static boolean yellow(int c){
        int r=c>>16&255,g=c>>8&255,b=c&255;
        return r>200 && g>120 && b<70 && r-b>150;
    }
    int valueAction(float px,float py){
        if(cell(px,py)!=row)return -1;
        float radius=cellHeight*.5f;
        if(valueLeft>=0 && Math.abs(px-valueLeft)<radius)return -2;
        if(valueRight>=0 && Math.abs(px-valueRight)<radius)return -3;
        return row;
    }
    /** (0.0.5c) Page arrows with the Circle Pad's glyph beside them («◄● 1/2 ●►», the forge's): the pad's stick turns them. */
    boolean stickPages;
    static final int STICK_LEFT=0x10000000,STICK_RIGHT=0x20000000;
    int pageKey(int target){
        if(target==PREVIOUS && previousPage>=0)return stickPages?STICK_LEFT:shoulderPages?512:32;
        if(target==NEXT && nextPage>=0)return stickPages?STICK_RIGHT:shoulderPages?256:16;
        return 0;
    }
    boolean sameBoard(ZaxBoxGrid b){
        return b!=null && cols==b.cols && rows==b.rows && Math.abs(x-b.x)<=2 &&
                Math.abs(y-b.y)<=2 && Math.abs(cellWidth-b.cellWidth)<=2 && Math.abs(cellHeight-b.cellHeight)<=1 &&
                sameTitle(b);
    }
    /**
     * (0.0.6 prueba 357, Zax: «que se separen respetando las separaciones de esos rectángulos», the Smithy) A list of
     * plates apart, read straight down the finger's column of this look: the plates (cream or lit) and their gaps. Returns
     * {plates from the lit one to the finger's (negative above), the finger's plate top, bottom, the lit plate's index},
     * {Integer.MIN_VALUE} for a finger in a gap between plates (no row), or null where no such list is under the finger.
     */
    static int[] plateUnder(int[] p,int w,int h,int fx,int fy,int rows){
        if(fx<0 || fx>=w || fy<0 || fy>=h)return null;
        // each pixel row across 81 pixels round the finger: how much of it is plate (cream or lit), how much lit
        final int x0=Math.max(0,fx-40),x1=Math.min(w-1,fx+40),n=x1-x0+1;
        final float[] on=new float[h],lit=new float[h];
        for(int y=0;y<h;y++){
            int c=0,f=0;
            for(int x=x0;x<=x1;x++){int v=p[y*w+x];if(focus(v))f++;else if(cream(v))c++;}
            on[y]=(c+f)/(float)n;lit[y]=f/(float)n;
        }
        // the plates: between the dark lines that rim them (a row with almost no plate in it), their edges trimmed to
        // the rows that are mostly plate; a line of letters inside a plate still has plenty of it
        java.util.List<int[]> plates=new java.util.ArrayList<>();
        int y=0;
        while(y<h){
            while(y<h && on[y]<.1f)y++;
            int s0=y;
            while(y<h && on[y]>=.1f)y++;
            int e0=y-1;
            while(s0<=e0 && on[s0]<.5f)s0++;
            while(e0>=s0 && on[e0]<.5f)e0--;
            if(e0-s0+1>=8 && e0-s0+1<=32){
                int l=0;for(int k=s0;k<=e0;k++)if(lit[k]>=.5f)l++;
                plates.add(new int[]{s0,e0,l*2>=e0-s0+1?1:0});
            }
        }
        // a plate the rim does not part from what is above or under it (the list's first under the menu's title): one pitch
        // past its fellows, where the picture is mostly plate there, up to the game's count of rows
        if(plates.size()>=2){
            int pitch=plates.get(1)[0]-plates.get(0)[0];
            if(pitch>=10 && pitch<=44){
                while(plates.size()<rows){
                    int[] f=plates.get(0);
                    int t=f[0]-pitch,b=f[1]-pitch;
                    if(t<0 || !mostly(on,lit,t,b))break;
                    plates.add(0,new int[]{t,b,litRows(lit,t,b)});
                }
                while(plates.size()<rows){
                    int[] l=plates.get(plates.size()-1);
                    int t=l[0]+pitch,b=l[1]+pitch;
                    if(b>=h || !mostly(on,lit,t,b))break;
                    plates.add(new int[]{t,b,litRows(lit,t,b)});
                }
            }
        }
        int mine=-1,litOne=-1;
        for(int i=0;i<plates.size();i++){
            int[] r=plates.get(i);
            if(fy>=r[0] && fy<=r[1])mine=i;
            if(r[2]==1 && litOne<0)litOne=i;
        }
        if(litOne<0)return null;
        if(mine<0){
            // between two plates of the list: no row
            for(int i=0;i+1<plates.size();i++)
                if(fy>plates.get(i)[1] && fy<plates.get(i+1)[0] && plates.get(i+1)[0]-plates.get(i)[1]<=16)return new int[]{Integer.MIN_VALUE};
            return null;
        }
        int a=Math.min(mine,litOne),b=Math.max(mine,litOne);
        for(int i=a;i<b;i++){
            int step=plates.get(i+1)[0]-plates.get(i)[0];
            if(step<10 || step>44)return null;
        }
        return new int[]{mine-litOne,plates.get(mine)[0],plates.get(mine)[1],litOne};
    }
    /**
     * (0.0.7 prueba 386, Zax at the Arena's counter: «tocar cada opción directo») a column of wide plates stacked one under
     * another (the Arena's Arena Quests / Challenge Quests / Leaderboards) that no board finder takes: each row's light
     * across a band around the finger, the plates as its bright stretches, the lit one the brightest. Tried at a few
     * levels between the dark around and the plate under the finger; the longest stack wins. Returns {rows from the lit
     * plate to the finger's, the plates' pitch}, or null with no such stack under the finger.
     */
    static int[] barTap(int[] p,int w,int h,int fx,int fy){
        if(fx<0||fy<0||fx>=w||fy>=h)return null;
        int half=Math.max(20,(int)(w*0.075f)),x0=Math.max(0,fx-half),x1=Math.min(w,fx+half);
        float[] row=new float[h];
        for(int y=0;y<h;y++){long s=0;for(int x=x0;x<x1;x++)s+=luma(p[y*w+x]);row[y]=s/(float)(x1-x0);}
        int win=(int)(h*0.12f),a=Math.max(0,fy-win),b=Math.min(h,fy+win),na=Math.max(0,fy-(int)(h*0.04f)),nb=Math.min(h,fy+(int)(h*0.04f));
        float lo=Float.MAX_VALUE,hi=0;
        for(int y=a;y<b;y++)lo=Math.min(lo,row[y]);
        for(int y=na;y<nb;y++)hi=Math.max(hi,row[y]);
        int[] best=null;int bestLen=0;
        for(float k=0.3f;k<0.62f;k+=0.05f){
            int[] r=barStack(row,h,fy,lo+(hi-lo)*k);
            if(r!=null && r[2]>bestLen){best=r;bestLen=r[2];}
        }
        return best==null?null:new int[]{best[0],best[1]};
    }
    /** barTap at one level: {rows from the lit plate to the finger's, pitch, plates in the stack}, or null. */
    private static int[] barStack(float[] row,int h,int fy,float t){
        java.util.ArrayList<int[]> runs=new java.util.ArrayList<>();java.util.ArrayList<Float> peaks=new java.util.ArrayList<>();
        int gapMax=Math.max(2,(int)(h*0.006f));
        for(int y=0;y<h;){
            if(row[y]<t){y++;continue;}
            int s=y;float peak=0;
            while(y<h){
                if(row[y]>=t){peak=Math.max(peak,row[y]);y++;continue;}
                int g=y;while(g<h && row[g]<t && g-y<gapMax)g++;
                if(g<h && row[g]>=t && g-y<gapMax){y=g;continue;}
                break;
            }
            int len=y-s;
            if(len>=h*0.035f && len<=h*0.16f){runs.add(new int[]{s,y});peaks.add(peak);}
        }
        int m=-1;for(int i=0;i<runs.size();i++)if(runs.get(i)[0]<=fy && fy<runs.get(i)[1]){m=i;break;}
        if(m<0)return null;
        int first=m,last=m;
        while(first>0 && near(runs.get(first-1),runs.get(first),h))first--;
        while(last<runs.size()-1 && near(runs.get(last),runs.get(last+1),h))last++;
        if(last-first<1)return null;
        int lit=first;for(int i=first;i<=last;i++)if(peaks.get(i)>peaks.get(lit))lit=i;
        float[] others=new float[last-first];int o=0;
        for(int i=first;i<=last;i++)if(i!=lit)others[o++]=peaks.get(i);
        java.util.Arrays.sort(others);
        if(peaks.get(lit)<1.12f*others[others.length/2])return null;  // (no plate lit apart from the others: not this)
        int pitch=(runs.get(last)[0]-runs.get(first)[0])/(last-first);
        return new int[]{m-lit,pitch,last-first+1};
    }
    private static boolean near(int[] up,int[] down,int h){
        int lu=up[1]-up[0],ld=down[1]-down[0];
        return down[0]-up[1]<=h*0.06f && Math.abs(lu-ld)<=0.4f*Math.max(lu,ld);
    }
    /**
     * (0.0.6 prueba 358, the Smithy's «Caja de equipo»: a dark board the other finders do not take) The lit cell nearest the
     * finger (its square rim in the lit colour) and the board's pitch read from the picture along its row and its column.
     * Returns {columns, rows from the lit cell to the finger's}, or {MIN_VALUE} for a finger on a seam between two cells,
     * or null with no such board under the finger.
     */
    static int[] litCellTap(int[] p,int w,int h,int fx,int fy){
        int bx0=-1,by0=-1,bx1=-1,by1=-1;long best=Long.MAX_VALUE;
        for(int y=1;y<h-12;y++)for(int x=1;x<w-12;x++){
            if(!focus(p[y*w+x]) || focus(p[y*w+x-1]))continue;
            int end=x+1;while(end<w && focus(p[y*w+end]))end++;
            int run=end-x;
            if(run<12 || run>32){x=end-1;continue;}
            for(int d=run-3;d<=run+3;d++){
                if(y+d>=h)break;
                int bottom=0,left=0,right=0;
                for(int k=x+2;k<end-2;k++)if(focus(p[(y+d)*w+k]))bottom++;
                for(int k=y+2;k<y+d-2;k++){if(focus(p[k*w+x])||focus(p[k*w+x+1]))left++;if(focus(p[k*w+end-1])||focus(p[k*w+end-2]))right++;}
                if(bottom*3<(run-4)*2 || left*3<(d-4)*2 || right*3<(d-4)*2)continue;
                long cx=x+run/2,cy=y+d/2,dist=(cx-fx)*(cx-fx)+(cy-fy)*(cy-fy);
                if(dist<best){best=dist;bx0=x;by0=y;bx1=end-1;by1=y+d;}
                break;
            }
            x=end-1;
        }
        if(bx0<0)return null;
        final int cx=(bx0+bx1)/2,cy=(by0+by1)/2,size=bx1-bx0+1;
        int px=period(p,w,h,cx,cy,true,size),py=period(p,w,h,cx,cy,false,size);
        if(px<=0 && py<=0)return null;
        if(px<=0)px=py;if(py<=0)py=px;
        if(Math.abs(py-px)>px*.2f)py=px;  // (square cells: a column read through the icons' own detail gives way to the row's)
        float dx=(fx-cx)/(float)px,dy=(fy-cy)/(float)py;
        int c=Math.round(dx),r=Math.round(dy);
        if(Math.abs(c)>11 || Math.abs(r)>11)return null;
        // a finger on the seam between two cells: none of them
        if(Math.abs(dx-c)>.42f || Math.abs(dy-r)>.42f)return new int[]{Integer.MIN_VALUE};
        return new int[]{c,r,px,py,cx,cy};
    }
    /** The repeat of the board's cells along a row (or a column) through (cx, cy), 0.6 to 1.3 times the rim's size. */
    private static int period(int[] p,int w,int h,int cx,int cy,boolean across,int size){
        int lo=Math.max(8,Math.round(size*.6f)),hi=Math.round(size*1.3f);
        int n=across?w:h,from=Math.max(0,(across?cx:cy)-hi*5),to=Math.min(n-1,(across?cx:cy)+hi*5);
        if(to-from<hi*3)return 0;
        float[] l=new float[to-from+1];
        for(int i=from;i<=to;i++){
            float sum=0;
            for(int k=-1;k<=1;k++){
                int x=across?i:Math.max(0,Math.min(w-1,cx+k*3)),y=across?Math.max(0,Math.min(h-1,cy+k*3)):i;
                int v=p[y*w+x];sum+=(v>>16&255)+(v>>8&255)+(v&255);
            }
            l[i-from]=sum;
        }
        int bestT=0;float bestE=Float.MAX_VALUE;
        for(int t=lo;t<=hi;t++){
            float e=0;int m=0;
            for(int i=0;i+t<l.length;i++){e+=Math.abs(l[i]-l[i+t]);m++;}
            if(m<t*2)continue;
            e/=m;
            if(e<bestE*.97f){bestE=e;bestT=t;}
        }
        return bestT;
    }
    private static boolean mostly(float[] on,float[] lit,int t,int b){
        float sum=0;for(int y=t;y<=b;y++)sum+=on[y];
        return sum/(b-t+1)>=.6f;
    }
    private static int litRows(float[] lit,int t,int b){
        int l=0;for(int y=t;y<=b;y++)if(lit[y]>=.5f)l++;
        return l*2>=b-t+1?1:0;
    }
    private static boolean focus(int c){
        int r=c>>16&255,g=c>>8&255,b=c&255;
        return r>95 && g>90 && Math.min(r,g)-b>50 && Math.abs(r-g)<95;
    }
    /**
     * (0.4.63, Motor Zax) One look's picture, read once. The phone's logs had the menu scanner's thread (ZaxMenuTouch) at
     * 0.3 to 0.8 of a core while a menu was open, and a look at a busy picture took a second or more there: the finders
     * asked the same pixels the same questions thousands of times. Here each question is asked once a pixel, in a few
     * passes, and kept: the lit rim's colour (and each row's running count of it, so a stretch's share is one
     * subtraction), the slots' blue, the dark of a seam (three pixels) and of a gutter (five) across both ways, each
     * pixel's brightest channel, and the white columns of the item box's shoulder badges. The finders below give the
     * same answers as before, pixel for pixel (TestZaxBoxGridSame over the phone's own pictures); a look takes
     * milliseconds. The arrays are the scanner thread's own and kept between looks (no garbage every look).
     */
    private static final class Look {
        int w,h;
        private int[] p;
        byte[] focus,tile,chan,seamV,seamH,gutterV,gutterH,white;
        int[] focusRow;            // per row, w+1 entries: the rim-coloured pixels left of x
        int[] nextBadge,prevBadge;  // per row: the nearest badge column (3 white of the 7 pixels around) at or after / at or before x; -1 none
        private boolean haveTile,haveChan,haveSeam,haveGutter,haveBadge;
        private static final ThreadLocal<Look> MINE=new ThreadLocal<Look>(){
            @Override protected Look initialValue(){return new Look();}
        };
        /** The picture's rim colour read now; the rest when a finder first asks for it (a list found at once costs one pass) */
        static Look of(int[] p,int w,int h){Look l=MINE.get();l.fill(p,w,h);return l;}
        private void fill(int[] p,int w,int h){
            final int n=w*h;
            if(focus==null || focus.length!=n){
                focus=new byte[n];tile=null;chan=null;white=null;seamV=seamH=gutterV=gutterH=null;nextBadge=prevBadge=null;
            }
            if(focusRow==null || focusRow.length!=(w+1)*h)focusRow=new int[(w+1)*h];
            this.p=p;this.w=w;this.h=h;
            haveTile=haveChan=haveSeam=haveGutter=haveBadge=false;
            for(int y=0;y<h;y++){
                final int row=y*w,base=y*(w+1);
                int sum=0;
                focusRow[base]=0;
                for(int x=0;x<w;x++){
                    int c=p[row+x],r=c>>16&255,g=c>>8&255,b=c&255;
                    byte f=(byte)(r>95 && g>90 && Math.min(r,g)-b>50 && Math.abs(r-g)<95?1:0);
                    focus[row+x]=f;sum+=f;focusRow[base+x+1]=sum;
                }
            }
        }
        void needTile(){
            if(haveTile)return;
            final int n=w*h;
            if(tile==null || tile.length!=n)tile=new byte[n];
            for(int i=0;i<n;i++){
                int c=p[i],r=c>>16&255,g=c>>8&255,b=c&255;
                tile[i]=(byte)(b>=r+3 && g>=r && r<75 && b<125?1:0);
            }
            haveTile=true;
        }
        void needChan(){
            if(haveChan)return;
            final int n=w*h;
            if(chan==null || chan.length!=n)chan=new byte[n];
            for(int i=0;i<n;i++){int c=p[i];chan[i]=(byte)Math.max(c>>16&255,Math.max(c>>8&255,c&255));}
            haveChan=true;
        }
        /** the dark across a seam (three pixels under 40), each way; 0 where it would leave the picture */
        void needSeam(){
            if(haveSeam)return;
            needChan();
            final int n=w*h;
            if(seamV==null || seamV.length!=n){seamV=new byte[n];seamH=new byte[n];}
            java.util.Arrays.fill(seamV,(byte)0);java.util.Arrays.fill(seamH,(byte)0);
            for(int y=0;y<h;y++){
                final int row=y*w;
                for(int x=1;x+1<w;x++)seamV[row+x]=(byte)(Math.min(c(row+x-1),Math.min(c(row+x),c(row+x+1)))<40?1:0);
                if(y>=1 && y+1<h)for(int x=0;x<w;x++)seamH[row+x]=(byte)(Math.min(c(row+x-w),Math.min(c(row+x),c(row+x+w)))<40?1:0);
            }
            haveSeam=true;
        }
        /** the dark across a gutter (five pixels under 22), each way; 0 where it would leave the picture */
        void needGutter(){
            if(haveGutter)return;
            needChan();
            final int n=w*h;
            if(gutterV==null || gutterV.length!=n){gutterV=new byte[n];gutterH=new byte[n];}
            java.util.Arrays.fill(gutterV,(byte)0);java.util.Arrays.fill(gutterH,(byte)0);
            for(int y=0;y<h;y++){
                final int row=y*w;
                for(int x=2;x+2<w;x++){
                    final int i=row+x;
                    gutterV[i]=(byte)(Math.min(Math.min(c(i-2),c(i-1)),Math.min(c(i),Math.min(c(i+1),c(i+2))))<22?1:0);
                }
                if(y>=2 && y+2<h)for(int x=0;x<w;x++){
                    final int i=row+x;
                    gutterH[i]=(byte)(Math.min(Math.min(c(i-2*w),c(i-w)),Math.min(c(i),Math.min(c(i+w),c(i+2*w))))<22?1:0);
                }
            }
            haveGutter=true;
        }
        /** the badges' white columns: 3 of the 7 pixels from y-3 to y+3 white (rows where those 7 are all in the picture) */
        void needBadge(){
            if(haveBadge)return;
            final int n=w*h;
            if(white==null || white.length!=n){white=new byte[n];nextBadge=new int[n];prevBadge=new int[n];}
            for(int i=0;i<n;i++){int c=p[i];white[i]=(byte)((c>>16&255)>160 && (c>>8&255)>160 && (c&255)>150?1:0);}
            int[] count=new int[w];  // (each column's white pixels in the 7 rows round y)
            for(int y=0;y<h;y++){
                final int row=y*w;
                // the window y-3 .. y+3: add row y+3, drop row y-4
                if(y==0){java.util.Arrays.fill(count,0);for(int k=0;k<=3 && k<h;k++)for(int x=0;x<w;x++)count[x]+=white[k*w+x];}
                else{
                    if(y+3<h)for(int x=0;x<w;x++)count[x]+=white[(y+3)*w+x];
                    if(y-4>=0)for(int x=0;x<w;x++)count[x]-=white[(y-4)*w+x];
                }
                final boolean whole=y>=3 && y+3<h;
                int last=-1;
                for(int x=0;x<w;x++){
                    if(whole && count[x]>=3)last=x;
                    prevBadge[row+x]=last;
                }
                int next=-1;
                for(int x=w-1;x>=0;x--){
                    if(prevBadge[row+x]==x)next=x;
                    nextBadge[row+x]=next;
                }
            }
            haveBadge=true;
        }
        int c(int i){return chan[i]&255;}
        boolean focusAt(int x,int y){return focus[y*w+x]!=0;}
        /** The rim-coloured pixels of row y from x0 to x1 (x1 not included) */
        int focusCount(int y,int x0,int x1){int base=y*(w+1);return focusRow[base+x1]-focusRow[base+x0];}
    }
    private static boolean tile(Look L,int cx,int cy,int step){
        if(cx-step/2<0 || cy-step/2<0 || cx+step/2>=L.w || cy+step/2>=L.h)return false;
        int hits=0;
        for(int dx=-1;dx<=1;dx+=2)for(int dy=-1;dy<=1;dy+=2)hits+=L.tile[(cy+dy*step/3)*L.w+cx+dx*step/3];
        return hits>=2;
    }
    private static int channel(int c){return Math.max(c>>16&255,Math.max(c>>8&255,c&255));}
    // Every pair of slots shares a dark gutter. Test both axes so four fragments of a single
    // icon cannot masquerade as a smaller grid on top of the actual one.
    private static int gutter(Look L,int x,int y,int step,boolean vertical){
        final int third=step/3,by=Math.max(1,step/6),last=-third+(2*third/by)*by;
        // (a sample out of the picture: none, as before)
        if(vertical ? x-2<0 || x+2>=L.w || y-third<0 || y+last>=L.h : y-2<0 || y+2>=L.h || x-third<0 || x+last>=L.w)return 0;
        int votes=0;
        for(int lateral=-third;lateral<=third;lateral+=by)
            votes+=vertical?L.gutterV[(y+lateral)*L.w+x]:L.gutterH[y*L.w+x+lateral];
        return votes>=3?1:0;
    }
    // The warm item box has ten rows of dark brown cells. Its first row can be full of icons.
    // Measure both gutters in all ten rows and columns independently of the selected slot's contents.
    // (0.4.63) `need`: the count the caller looks for; once it cannot be reached the count so far is returned (below it:
    // the caller's answer is the same)
    private static int brownFit(Look L,int x,int y,float step,int need){
        final int w=L.w,inset=Math.max(2,(int)(step*.26f));
        int good=0,cells=0;
        for(int row=0;row<10;row++){
            int cy=(int)(y+(row+.5f)*step),edgeY=Math.round(y+row*step);
            for(int col=0;col<10;col++){
                int cx=(int)(x+(col+.5f)*step),edgeX=Math.round(x+col*step);
                int votes=0;
                for(int k=-inset;k<=inset;k+=inset){
                    int interior=L.c((cy+k)*w+cx+k);
                    int v=255,h=255;
                    for(int d=-1;d<=1;d++){
                        v=Math.min(v,L.c((cy+k)*w+edgeX+d));
                        h=Math.min(h,L.c((edgeY+d)*w+cx+k));
                    }
                    if(v<16 && h<16 && interior-Math.max(v,h)>=7)votes++;
                }
                if(votes>=2)good++;
                if(good+100-(++cells)<need)return good;
            }
        }
        return good;
    }
    private static ZaxBoxGrid brownBoard(Look L,int cx,int cy,int span){
        final int w=L.w,h=L.h;
        int best=64;
        ZaxBoxGrid result=null;
        for(float step=Math.max(12,span-2);step<=Math.min(24,span+1);step+=.25f){
            for(int row=0;row<10;row++){
                int y=Math.round(cy-(row+.5f)*step);
                if(y<step || y+10*step>=h)continue;
                for(int col=0;col<10;col++){
                    int x=Math.round(cx-(col+.5f)*step);
                    if(x<2 || x+10*step>=w-1)continue;
                    // Four corners alone can lie in a larger dark scene. The item-box header
                    // has two white shoulder-button badges above the last few columns.
                    int rightBadge=badge(L,x+Math.round(9.65f*step),Math.round(y-step*.48f),step);
                    if(rightBadge<0)continue;
                    int leftBadge=badge(L,x+Math.round(6.9f*step),Math.round(y-step*.48f),step);
                    if(leftBadge<0)continue;
                    if(brownFit(L,x,y,step,44)<44)continue;
                    // The highlighted rim is rounded on the native display. Its measured
                    // centre can be one pixel away from the centre of the tiled cells.
                    for(int oy=-1;oy<=1;oy++)for(int ox=-1;ox<=1;ox++){
                        int score=brownFit(L,x+ox,y+oy,step,best+1);
                        if(score<=best)continue;
                        best=score;result=new ZaxBoxGrid(x+ox,y+oy,step,step,10,10,col,row);
                        result.previousPage=leftBadge;result.nextPage=rightBadge;result.shoulderPages=true;
                    }
                }
            }
        }
        return result;
    }
    private static int badge(Look L,int at,int y,float step){
        // the white columns from at-0.43 step to at+0.43 step (and inside the picture's edge columns), as before
        final int from=Math.max(1,(int)(at-step*.43f));
        final float limit=at+step*.43f;
        final int to=Math.min(L.w-2,(int)Math.floor(limit));
        if(from>to || y<0 || y>=L.h)return -1;
        final int start=L.nextBadge[y*L.w+from];
        if(start<0 || start>to)return -1;
        final int stop=L.prevBadge[y*L.w+to];
        return stop-start>=step*.40f?(start+stop)/2:-1;
    }
    private static int rowSeam(int[] p,int w,int h,int x,int length,float fy){
        int score=0;
        for(int y=Math.max(0,Math.round(fy)-1);y<h && y<=Math.round(fy)+1;y++){
            int sum=0;
            for(int i=4;i<length-4;i+=3)if(channel(p[y*w+x+i])<15)sum++;
            score=Math.max(sum,score);
        }
        return score;
    }
    private static boolean rowBody(int[] p,int w,int h,int x,int length,float fy){
        int y=Math.round(fy);
        if(y<1 || y>=h-1)return false;
        int ink=0,letters=0;
        for(int i=3;i<length-3;i++){
            int c=p[y*w+x+i],r=c>>16&255,g=c>>8&255,b=c&255;
            if(r>=11 && r<=36 && g<=14 && r-g>=9 && b<=17)ink++;
            if(r>48 && g>37 && b>29 && Math.abs(r-g)<45)letters++;
        }
        return ink>=length/8 && letters>=3;
    }
    private static int greenArrow(int[] p,int w,int x,int y,int length){
        int best=-1,run=0;
        for(int i=2;i<length-2;i++){
            int c=p[y*w+x+i],r=c>>16&255,g=c>>8&255,b=c&255;
            if(g>65 && g>r+40 && g>b+30){if(++run>=3)best=x+i-run/2;}
            else if(best>=0)break;
            else run=0;
        }
        return best;
    }
    private static ZaxBoxGrid list(int[] p,int w,int h,int x,int y,int length,int height){
        ZaxBoxGrid best=null;float bestScore=-1;
        for(float step=height-2;step<=height+1;step+=.25f){
            int above=0,below=0,totalSeams=0;
            for(int sign=-1;sign<=1;sign+=2){
                for(int d=1;d<=12;d++){
                    float center=y+height*.5f+sign*d*step;
                    float farEdge=center+sign*step*.5f;
                    if(!rowBody(p,w,h,x,length,center))break;
                    int seams=rowSeam(p,w,h,x,length,farEdge);
                    if(seams<length*.13f)break;
                    totalSeams+=seams;
                    if(sign<0)above++;else below++;
                }
            }
            if(above+below<2)continue;
            float score=(above+below)*100+totalSeams/(float)length-Math.abs(step-18.2f)*.12f;
            if(score<=bestScore)continue;
            int top=Math.round(y+height*.5f-(above+.5f)*step);
            if(top<step*.8f || top+(1+above+below)*step>h+1)continue;
            bestScore=score;
            best=new ZaxBoxGrid(x,top,length,step,1,1+above+below,0,above);
            best.findPageArrows(p,w);
        }
        return best;
    }
    private void findPageArrows(int[] pixels,int width){
        int mid=Math.round(y-cellHeight*.5f),length=(int)cellWidth;
        if(mid<0 || mid>=pixels.length/width)return;
        previousPage=greenArrow(pixels,width,x+length/2,mid,length/3);
        nextPage=greenArrow(pixels,width,x+length*5/6,mid,length-length*5/6);
    }
    private boolean sameTitle(ZaxBoxGrid other){
        if(titleInk==null || other.titleInk==null)return titleInk==other.titleInk;
        int total=0,difference=0;
        for(int i=0;i<titleInk.length;i++){
            total+=Math.max(titleInk[i],other.titleInk[i]);
            difference+=Math.abs(titleInk[i]-other.titleInk[i]);
        }
        return difference<=10+total/3;
    }
    private static void title(ZaxBoxGrid board,int[] p,int w){
        int header=board.y-board.pitch;
        if(header<0)return;
        int width=(int)(board.cellWidth*board.cols*.53f);
        int[] ink=new int[12];
        for(int y=header+2;y<board.y-2;y++)
            for(int dx=0;dx<width;dx++){
                int c=p[y*w+board.x+dx],r=c>>16&255,g=c>>8&255,b=c&255;
                if(r>=96 && g>=55 && r>b+32)ink[dx*ink.length/width]++;
            }
        board.titleInk=ink;
    }
    private static int borderSides(int[] p,int w,int x,int end,int y,int height){
        int sides=0;
        for(int k=2;k<height-2;k++){
            boolean l=false,r=false;
            for(int j=-2;j<=2;j++){
                if(x+j>=0)l|=focus(p[(y+k)*w+x+j]);
                if(end+j<w)r|=focus(p[(y+k)*w+end+j]);
            }
            if(l && r)sides++;
        }
        return sides;
    }
    private static int borderSides(Look L,int x,int end,int y,int height){
        int sides=0;
        final int l0=Math.max(0,x-2),l1=x+3,r0=end-2,r1=Math.min(L.w,end+3);
        for(int k=2;k<height-2;k++)if(L.focusCount(y+k,l0,l1)>0 && L.focusCount(y+k,r0,r1)>0)sides++;
        return sides;
    }
    private static int rimSides(Look L,int x,int end,int y,int height){
        int sides=0;
        final int l0=Math.max(0,x-2),l1=x+3,r0=end-2,r1=Math.min(L.w,end+3);
        for(int k=2;k<height-2;k++)if(L.focusCount(y+k,l0,l1)>0 || L.focusCount(y+k,r0,r1)>0)sides++;
        return sides;
    }
    private static int rimSides(int[] p,int w,int x,int end,int y,int height){
        int sides=0;
        for(int k=2;k<height-2;k++){
            boolean l=false,r=false;
            for(int j=-2;j<=2;j++){
                if(x+j>=0)l|=focus(p[(y+k)*w+x+j]);
                if(end+j<w)r|=focus(p[(y+k)*w+end+j]);
            }
            if(l || r)sides++;
        }
        return sides;
    }
    /** gutter()'s test, a little looser: the slots' dark seam between two cells (dark, not black); how many of its
     *  samples along it are dark, 0 when fewer than half are. */
    private static int seam(Look L,int x,int y,int step,boolean vertical){
        final int third=step/3,by=Math.max(1,step/6),last=-third+(2*third/by)*by;
        // (a sample out of the picture: none, as before)
        if(vertical ? x-1<0 || x+1>=L.w || y-third<0 || y+last>=L.h : y-1<0 || y+1>=L.h || x-third<0 || x+last>=L.w)return 0;
        int votes=0,tries=0;
        for(int lateral=-third;lateral<=third;lateral+=by){
            tries++;
            votes+=vertical?L.seamV[(y+lateral)*L.w+x]:L.seamH[y*L.w+x+lateral];
        }
        return votes*2>=tries?votes:0;  // (how many of its samples are dark; 0: not a seam)
    }
    /**
     * (0.4.40) A list the game gives no cursor for (the quest counter's quests, Zax's video of 24/11): its lit row and
     * the rows around it, three at least, one column. Null when the picture shows none.
     */
    static ZaxBoxGrid visualList(int[] p,int w,int h){
        ZaxBoxGrid l=findList(p,w,h);
        if(l!=null && l.cols==1 && l.rows>=3 && l.row>=0 && l.row<l.rows)return l;
        return litList(p,w,h);
    }
    /**
     * (0.0.7 prueba 393, Zax at the Arena's quest list: «no respetas esos botones verdes, lo toco y el tablero se pone
     * loco») a green page arrow alone under the finger (the list's «« »» at its sides, with no page number between them,
     * which pageArrows does not take): the pad's left (32) for one pointing left, right (16) for one pointing right, by
     * which end of it is the narrow tip; 0 with no such arrow there.
     */
    static int sideArrow(int[] p,int w,int h,int fx,int fy){
        int r=Math.max(8,(int)(h*0.03f));
        int x0=w,y0=h,x1=-1,y1=-1,n=0;
        for(int y=Math.max(0,fy-r);y<=Math.min(h-1,fy+r);y++)
            for(int x=Math.max(0,fx-r);x<=Math.min(w-1,fx+r);x++)
                if(green(p[y*w+x])){n++;x0=Math.min(x0,x);x1=Math.max(x1,x);y0=Math.min(y0,y);y1=Math.max(y1,y);}
        if(n<12 || x1-x0<4 || x1-x0>h*0.09f || y1-y0>h*0.11f || y1-y0<5)return 0;
        int q=Math.max(1,(x1-x0+1)/4),left=0,right=0;
        for(int x=x0;x<x0+q;x++)left=Math.max(left,span(p,w,x,y0,y1));
        for(int x=x1-q+1;x<=x1;x++)right=Math.max(right,span(p,w,x,y0,y1));
        if(left==right)return 0;
        return left<right?32:16;
    }
    /**
     * (0.0.7, Zax: «el R y L que están para ver más información de los monstruos») The game's «L 1/3 R» marks over a page
     * (the quest counter's details, its monsters' pages): a white square with a dark letter under the finger, and another
     * one level with it. The one with its partner to the right is L (512), the one with its partner to the left is R
     * (256); 0 where there is no such mark.
     */
    static int shoulderBox(int[] p,int w,int h,int fx,int fy){
        int[] box=whiteBox(p,w,h,fx,fy);
        if(box==null)return 0;
        int bw=box[2]-box[0]+1,bh=box[3]-box[1]+1,cy=(box[1]+box[3])/2;
        // a partner: a white run as wide as this box, on the same row, within six boxes either side
        for(int dir=1;dir>=-1;dir-=2){
            int x=dir>0?box[2]+2:box[0]-2,limit=8*bw;
            for(int d=0;d<limit && x>=0 && x<w;d++,x+=dir){
                if(!markWhite(p[cy*w+x]))continue;
                int[] other=whiteBox(p,w,h,x,cy);
                if(other==null){
                    // (skip the rest of this white run)
                    while(x>=0 && x<w && markWhite(p[cy*w+x])){x+=dir;d++;}
                    continue;
                }
                int ow=other[2]-other[0]+1,oh=other[3]-other[1]+1;
                if(Math.abs(ow-bw)<=Math.max(2,bw/4) && Math.abs(oh-bh)<=Math.max(2,bh/4) && Math.abs((other[1]+other[3])/2-cy)<=bh/3)
                    return dir>0?512:256;
                break;
            }
        }
        return 0;
    }
    private static boolean markWhite(int c){int r=c>>16&255,g=c>>8&255,b=c&255;return r>180 && g>180 && b>180;}
    private static boolean markDark(int c){int r=c>>16&255,g=c>>8&255,b=c&255;return r<150 && g<150 && b<150;}
    /** The white square (its left, top, right, bottom) the point is on or beside: a square of a mark's size (3-13 % of the
     *  picture's height) with a dark letter inside, or null. */
    private static int[] whiteBox(int[] p,int w,int h,int fx,int fy){
        int sx=-1,sy=-1,reach=Math.max(3,(int)(h*0.02f));
        for(int r=0;r<=reach && sx<0;r++)
            for(int y=fy-r;y<=fy+r && sx<0;y++)for(int x=fx-r;x<=fx+r;x++){
                if(x<0||y<0||x>=w||y>=h)continue;
                if(markWhite(p[y*w+x])){sx=x;sy=y;break;}
            }
        if(sx<0)return null;
        int max=(int)(h*0.13f)+2,x0=sx,y0=sy,x1=sx,y1=sy,n=0;
        int[] stack=new int[4096];int top=0;stack[top++]=sy*w+sx;
        java.util.BitSet seen=new java.util.BitSet(w*h);seen.set(sy*w+sx);
        while(top>0){
            int i=stack[--top],x=i%w,y=i/w;n++;
            x0=Math.min(x0,x);x1=Math.max(x1,x);y0=Math.min(y0,y);y1=Math.max(y1,y);
            if(x1-x0>max||y1-y0>max)return null;
            // (a step of up to two pixels: on the game's 240-high copy the letter's strokes split the white)
            for(int dy=-2;dy<=2;dy++)for(int dx=-2;dx<=2;dx++){
                if(dx==0&&dy==0)continue;
                int nx=x+dx,ny=y+dy;if(nx<0||ny<0||nx>=w||ny>=h)continue;
                int j=ny*w+nx;if(seen.get(j)||!markWhite(p[j]))continue;
                seen.set(j);if(top<stack.length)stack[top++]=j;
            }
        }
        int bw=x1-x0+1,bh=y1-y0+1;
        if(bh<h*0.025f||bw<h*0.025f||bw>bh*1.6f||bh>bw*1.6f||n<bw*bh*0.3f)return null;
        int letter=0;
        for(int y=y0;y<=y1;y++)for(int x=x0;x<=x1;x++)if(markDark(p[y*w+x]))letter++;
        if(letter<bw*bh*0.03f||letter>bw*bh*0.6f)return null;
        return new int[]{x0,y0,x1,y1};
    }
    private static int span(int[] p,int w,int x,int y0,int y1){
        int a=-1,b=-1;
        for(int y=y0;y<=y1;y++)if(green(p[y*w+x])){if(a<0)a=y;b=y;}
        return a<0?0:b-a+1;
    }
    private static boolean green(int c){
        int r=c>>16&255,g=c>>8&255,b=c&255;
        return g>65 && g>r+40 && g>b+30;
    }
    /** The rows (from y0 down or up, `dir`) that still have green between x0 and x1: the arrow's height on that side. */
    private static int greenRows(int[] p,int w,int h,int x0,int x1,int y0,int dir){
        int n=0;
        for(int y=y0+dir;y>=0 && y<h && n<20;y+=dir){
            boolean any=false;
            for(int x=Math.max(0,x0);x<=Math.min(w-1,x1) && !any;x++)any=green(p[y*w+x]);
            if(!any)break;
            n++;
        }
        return n;
    }
    /** A green triangle pointing `dir` (-1 left, 1 right) around row y, x0 to x1: its back edge straight, its point's side
     *  narrowing above and below the middle row. */
    private static boolean arrowPoints(int[] p,int w,int h,int x0,int x1,int y,int dir){
        int backMin=Integer.MAX_VALUE,backMax=Integer.MIN_VALUE,tipMid=-1,tipFar=-1,rows=0;
        // (0.0.5c, the forge's weapon list: a greenish frame two rows under the arrow spoilt its back) only the rows joined
        // to the arrow's middle count: the walk up and the walk down each stop at the first row with no green
        boolean[] gone=new boolean[2];
        for(int k=0;k<=16;k++){
            int dy=k==0?0:((k&1)==1?-(k+1)/2:k/2);
            int side=dy<0?0:1;if(dy!=0 && gone[side])continue;
            int yy=y+dy;if(yy<0 || yy>=h){if(dy!=0)gone[side]=true;continue;}
            int lo=-1,hi=-1;
            for(int x=Math.max(0,x0-3);x<=Math.min(w-1,x1+3);x++)if(green(p[yy*w+x])){if(lo<0)lo=x;hi=x;}
            if(lo<0){if(dy!=0)gone[side]=true;continue;}
            rows++;
            int back=dir<0?hi:lo,tip=dir<0?lo:hi;
            backMin=Math.min(backMin,back);backMax=Math.max(backMax,back);
            if(dy==0)tipMid=tip;
            if(Math.abs(dy)>=3 && (tipFar<0 || (dir<0?tip>tipFar:tip<tipFar)))tipFar=tip;
        }
        if(rows<7 || tipMid<0 || tipFar<0 || backMax-backMin>2)return false;
        return dir<0?tipFar-tipMid>=2:tipMid-tipFar>=2;
    }
    /** Between the two arrows: a dark heading with light figures on it (the page, «2/4»). */
    private static boolean pageNumber(int[] p,int w,int h,int x0,int x1,int y){
        int dark=0,light=0,n=0;
        for(int yy=Math.max(0,y-3);yy<=Math.min(h-1,y+3);yy++)
            for(int x=x0;x<x1;x++){int l=luma(p[yy*w+x]);n++;if(l<75)dark++;else if(l>165)light++;}
        return n>0 && dark*100>=n*40 && light>=4 && light*100<=n*45;
    }
    /**
     * (0.0.5c, Zax: «habilitar respuesta por touch… cada opción», the hunt's Menú › Información de misión) a page with no
     * list, only its heading's two green page arrows («◄ 2/4 ►»): a board of no rows under the heading, whose arrows
     * answer the finger (the pad's left and right, as a list's arrows). Each arrow 5 to 12 pixels wide at its middle and
     * 7 to 16 high, the two 24 to 110 apart on one row, nothing else green on that row between them. Null when none.
     */
    static ZaxBoxGrid pageArrows(int[] p,int w,int h){
        for(int y=3;y<h*2/3;y++){
            int prevEnd=-1,prevStart=-1;
            for(int x=1;x<w-1;x++){
                if(!green(p[y*w+x]) || green(p[y*w+x-1]))continue;
                int end=x;while(end<w-1 && green(p[y*w+end+1]))end++;
                int run=end-x+1;
                if(run<5 || run>12){prevStart=prevEnd=-1;x=end;continue;}
                if(prevEnd>=0){
                    int gap=x-prevEnd;
                    if(gap>=24 && gap<=110){
                        int hl=1+greenRows(p,w,h,prevStart,prevEnd,y,-1)+greenRows(p,w,h,prevStart,prevEnd,y,1);
                        int hr=1+greenRows(p,w,h,x,end,y,-1)+greenRows(p,w,h,x,end,y,1);
                        if(hl>=7 && hl<=16 && hr>=7 && hr<=16 && Math.abs(hl-hr)<=3 &&
                           arrowPoints(p,w,h,prevStart,prevEnd,y,-1) && arrowPoints(p,w,h,x,end,y,1) &&
                           pageNumber(p,w,h,prevEnd+2,x-2,y)){
                            int pitch=Math.max(hl,hr)+6;
                            ZaxBoxGrid g=new ZaxBoxGrid(prevStart,Math.round(y+pitch*.5f),pitch,1,0,0,0);
                            g.previousPage=(prevStart+prevEnd)/2;g.nextPage=(x+end)/2;
                            // (0.0.5c, Zax: «que respondan al touch», the forge's «◄● 1/2 ●►») a white disc right after
                            // the left arrow: the Circle Pad's glyph, the stick turns these pages
                            int disc=0;
                            for(int dx=1;dx<=10 && prevEnd+dx<w;dx++){int c=p[y*w+prevEnd+dx];if(luma(c)>200)disc++;}
                            g.stickPages=disc>=3;
                            return g;
                        }
                    }
                }
                prevStart=x;prevEnd=end;x=end;
            }
        }
        return null;
    }
    private static int luma(int c){return ((c>>16&255)*77+(c>>8&255)*150+(c&255)*29)>>8;}
    private static boolean white(int c){
        int r=c>>16&255,g=c>>8&255,b=c&255;
        return luma(c)>=228 && Math.max(r,Math.max(g,b))-Math.min(r,Math.min(g,b))<=60;
    }
    /** The share (0 to 100) of the row's pixels from x0 to x1 that are white. */
    private static int whiteShare(int[] p,int w,int y,int x0,int x1){
        int n=0,hit=0;
        for(int x=x0;x<x1;x+=2){n++;if(white(p[y*w+x]))hit++;}
        return n==0?0:hit*100/n;
    }
    private static int meanLuma(int[] p,int w,int y,int x0,int x1){
        long sum=0;int n=0;
        for(int x=x0;x<x1;x+=2){sum+=luma(p[y*w+x]);n++;}
        return n==0?0:(int)(sum/n);
    }
    /**
     * (0.4.40) The quest counter's list (and others of its kind): rows of parchment between thin dark lines, the chosen
     * one filled white. Found from the white band (60 pixels wide at least, 8 to 26 high), the dark lines below and above
     * it (the rows' pitch), and the rows that follow at that pitch while they look like rows (no dark middle, no white).
     */
    static ZaxBoxGrid litList(int[] p,int w,int h){
        for(int y=2;y<h-30;y++){
            for(int x=2;x<w-62;x++){
                if(!white(p[y*w+x]))continue;
                int end=x;while(end<w-2 && white(p[y*w+end]))end++;
                if(end-x<60){x=end;continue;}
                // the band: the white rows under this one, as wide (its text aside)
                final int x0=x+4,x1=end-4;
                int y1=y;while(y1<h-2 && whiteShare(p,w,y1+1,x0,x1)>=25)y1++;
                int bandH=y1-y+1;
                if(bandH<8 || bandH>26){x=end;continue;}
                ZaxBoxGrid g=rowsAround(p,w,h,x0,x1,y,y1);
                if(g!=null)return g;
                x=end;
            }
        }
        return null;
    }
    /** The darkest row of the profile `m` within [from, to] if darker than `limit`, else -1 (the middle of a line). */
    private static int line(int[] m,int from,int to,int limit){
        int best=-1;
        for(int y=Math.max(0,from);y<=Math.min(m.length-1,to);y++)if(m[y]<limit && (best<0 || m[y]<m[best]))best=y;
        return best;
    }
    /**
     * The rows around a white band from y0 to y1 (x0 to x1): the dark lines between rows found one by one, each about a
     * pitch from the last (the pitch: from the line under the band to the next), rows kept while they look like rows.
     */
    private static ZaxBoxGrid rowsAround(int[] p,int w,int h,int x0,int x1,int y0,int y1){
        int[] m=new int[h];
        for(int y=0;y<h;y++)m[y]=meanLuma(p,w,y,x0,x1);
        int under=line(m,y1+1,y1+5,160),over=line(m,y0-5,y0-1,160);
        if(under<0 && over<0)return null;
        // (the pitch: the white band's height and the lines' few pixels; from the line under the band to the next, else
        // from the one over it to the one before: whichever is a row's height)
        final int band=y1-y0+1,least=Math.max(12,band+1),most=Math.min(32,band+9);
        int pitch=-1;
        if(under>=0){int next=line(m,under+least,under+most,140);if(next>=0)pitch=next-under;}
        if(pitch<0 && over>=0){int prev=line(m,over-most,over-least,140);if(prev>=0)pitch=over-prev;}
        if(pitch<0 && under>=0 && over>=0 && under-over>=least && under-over<=most)pitch=under-over;  // (a list of one row)
        if(pitch<least || pitch>most)return null;
        int top=over>=0?over:under-pitch, bottom=under>=0?under:over+pitch;
        java.util.ArrayList<Integer> lines=new java.util.ArrayList<>();
        lines.add(top);lines.add(bottom);
        int fill=-1,above=0;
        for(int at=top;;){
            int prev=line(m,at-pitch-3,at-pitch+3,160);
            if(prev<0)break;
            int f=rowFill(p,w,prev,at-prev,x0,x1);
            if(f<0 || (fill>=0 && Math.abs(f-fill)>18))break;
            if(fill<0)fill=f;
            lines.add(0,prev);above++;at=prev;
        }
        for(int at=bottom;;){
            int next=line(m,at+pitch-3,at+pitch+3,160);
            if(next<0)break;
            int f=rowFill(p,w,at,next-at,x0,x1);
            if(f<0 || (fill>=0 && Math.abs(f-fill)>18))break;
            if(fill<0)fill=f;
            lines.add(next);at=next;
        }
        int rows=lines.size()-1;
        if(rows<2)return null;
        float step=(lines.get(rows)-lines.get(0))/(float)rows;
        return new ZaxBoxGrid(x0-4,lines.get(0),(float)(x1-x0+8),step,1,rows,0,above);
    }
    /**
     * A row of the list from `top`, `pitch` high: its fill's level (the median of its middle's parchment pixels), or -1
     * when it is no such row: most of its middle parchment (text aside, not white, not dark) and a dark line at each edge.
     */
    private static int rowFill(int[] p,int w,int top,int pitch,int x0,int x1){
        int[] hist=new int[256];int n=0,parchment=0,whites=0;
        for(int yy=top+pitch/2-1;yy<=top+pitch/2+1;yy++){
            if(yy<0 || yy*w>=p.length)return -1;
            for(int x=x0;x<x1;x+=2){
                int c=p[yy*w+x],l=luma(c);n++;
                if(white(c))whites++;
                if(l>=150 && l<228){parchment++;hist[l]++;}
            }
        }
        if(n==0 || parchment*100<n*55 || whites*100>n*30)return -1;
        int half=parchment/2,seen=0;
        for(int l=150;l<228;l++){seen+=hist[l];if(seen>=half)return l;}
        return -1;
    }
    private static ZaxBoxGrid findList(int[] p,int w,int h){
        for(int y=1;y<h-10;y++)for(int x=1;x<w-10;x++){
            if(!focus(p[y*w+x]) || focus(p[y*w+x-1]))continue;
            int end=x+1;
            while(end<w && focus(p[y*w+end]))end++;
            int run=end-x;
            if(run>=80 && run<=245){
                for(int height=14;height<=25 && y+height+1<h;height++){
                    int hits=0;
                    for(int i=2;i<run-2;i+=3)if(focus(p[(y+height)*w+x+i]))hits++;
                    // (0.0.5c, Zax: «habilitar respuesta por touch», the hunt's Menú → Combinar → Fórmulas) the lit row's
                    // rim on both sides, or on one side most of its height: the rows around it (list) still have to agree
                    if(hits*4<run || (borderSides(p,w,x,end,y,height)<height/2 && rimSides(p,w,x,end,y,height)<height*.65f))continue;
                    ZaxBoxGrid rows=list(p,w,h,x,y,run,height);
                    if(rows!=null){title(rows,p,w);return rows;}
                }
            }
            x=end-1;
        }
        return null;
    }
    private static boolean cream(int c){
        int r=c>>16&255,g=c>>8&255,b=c&255;
        return r>170 && g>160 && b>110 && !focus(c);
    }
    /** The row y's plate span (cream, its letters aside): {x0, x1}, or null under 60 pixels or under half cream. */
    private static int[] creamSpan(int[] p,int w,int y){
        int best0=-1,best1=-1,start=-1,last=-1;
        for(int x=0;x<w;x++){
            if(!cream(p[y*w+x]))continue;
            if(start<0 || x-last>12){
                if(start>=0 && last-start>best1-best0){best0=start;best1=last;}
                start=x;
            }
            last=x;
        }
        if(start>=0 && last-start>best1-best0){best0=start;best1=last;}
        if(best0<0 || best1-best0<60)return null;
        int n=0;for(int x=best0;x<=best1;x++)if(cream(p[y*w+x]))n++;
        return n*2>=best1-best0+1?new int[]{best0,best1}:null;
    }
    /**
     * (0.0.5c, Zax at the market: «Comprar / Vender / Comprar (a la caja)») a list of plates apart, the cream ones and the
     * chosen one filled with the lit colour: the plates found by their cream rows, the same left edge and width, at one
     * pitch; the lit one where a plate is missing and the lit colour fills it. `rows` the engine's count, -1 unknown.
     */
    static ZaxBoxGrid plates(int[] p,int w,int h,int rows){
        // the cream bands: runs of plate rows, each {top, bottom, x0, x1}
        // (a row of letters inside a plate breaks its cream: the band goes on over up to four such rows, its left edge the
        // same, its right the widest seen)
        java.util.List<int[]> bands=new java.util.ArrayList<>();
        int[] open=null;int miss=0;
        for(int y=0;y<h;y++){
            int[] sp=creamSpan(p,w,y);
            if(open!=null){
                // (the same plate: its left edge, or just right of an icon at its left, the forge's weapons)
                if(sp!=null && ((Math.abs(sp[0]-open[2])<=6) || (sp[0]>open[2] && sp[0]<=open[2]+40 && Math.abs(sp[1]-open[3])<=10))){
                    open[1]=y;if(Math.abs(sp[1]-open[3])<=4)open[3]=Math.max(open[3],sp[1]);miss=0;continue;
                }
                // a row of letters: the plate's left or right margin is still cream
                int m=0,mr=0;
                for(int x=open[2]+1;x<=open[2]+12 && x<w;x++)if(cream(p[y*w+x]))m++;
                for(int x=open[3]-12;x<open[3] && x>=0;x++)if(cream(p[y*w+x]))mr++;
                if(m>=7 || mr>=7){open[1]=y;miss=0;continue;}
                if(++miss<=2)continue;
                if(open[1]-open[0]>=8 && open[1]-open[0]<=28)bands.add(open);
                open=null;
            }
            if(sp!=null){open=new int[]{y,y,sp[0],sp[1]};miss=0;}
        }
        if(open!=null && open[1]-open[0]>=8 && open[1]-open[0]<=28)bands.add(open);
        for(int i=0;i<bands.size();i++){
            int[] a=bands.get(i);
            // its fellows: the same left edge and width, below it
            java.util.List<int[]> same=new java.util.ArrayList<>();
            same.add(a);
            for(int j=i+1;j<bands.size();j++){
                int[] b=bands.get(j);
                // (the same left edge: a plate's right end can be under the touch screen's picture, the forge's)
                if(Math.abs(b[2]-a[2])<=6)same.add(b);
            }
            int pitch=same.size()>1?same.get(1)[0]-a[0]:-1;
            if(pitch<12 || pitch>40)continue;
            boolean even=true;
            for(int k=1;k<same.size() && even;k++){
                int d=same.get(k)[0]-same.get(k-1)[0];
                even=Math.abs(d-pitch)<=2 || Math.abs(d-2*pitch)<=3;
            }
            if(!even)continue;
            int widest=a[3];
            for(int[] b:same)widest=Math.max(widest,b[3]);
            final int x0=a[2],x1=widest,bh=a[1]-a[0];
            // the slots from the lit plate above or below them to the last cream one
            int first=a[0],last=same.get(same.size()-1)[0],lit=-1;
            for(int dir=-1;dir<=1;dir+=2){
                int t=dir<0?first-pitch:last+pitch;
                if(t<0 || t+bh>=h)continue;
                int f=0,n=0;
                // (its left part: the chosen plate stands out to the left, and its right end may be covered)
                for(int y=t+2;y<=t+bh-2;y+=2)for(int x=x0+4;x<=x0+(x1-x0)*3/5;x+=2){n++;if(focus(p[y*w+x]))f++;}
                if(n>0 && f>=n*.6f){lit=t;if(dir<0)first=t;else last=t;break;}
            }
            // a lit plate between cream ones: a gap of one pitch
            for(int k=1;k<same.size() && lit<0;k++)
                if(same.get(k)[0]-same.get(k-1)[0]>pitch+pitch/2)lit=same.get(k-1)[0]+pitch;
            if(lit<0)continue;
            int count=Math.round((last-first)/(float)pitch)+1;
            if(rows>0 && count!=rows)continue;
            int gap=pitch-bh;
            ZaxBoxGrid g=new ZaxBoxGrid(x0,first-gap/2,x1-x0+1,pitch,1,count,0,Math.round((lit-first)/(float)pitch));
            g.plateTop=first;g.plateHeight=bh+1;
            return g;
        }
        return null;
    }
    static ZaxBoxGrid find(int[] p,int w,int h,int cols,int rows,int cursor){
        Look L=null;  // (0.4.63: the picture read once, when a finder below first needs it)
        // (0.4.38) A board the game tells the size and the lit cell of: its highlighted square alone places it, with
        // each of its two pitches. The neighbours' look is not needed (a row full of item icons, the corner cell, a
        // compressed picture made the tiles' test fail there), nor taken for square (the reward box's columns are
        // wider apart than its rows: the square board read there put the finger a column off).
        if(cols>1 && rows>1 && cursor>=0 && cursor<cols*rows){
            L=Look.of(p,w,h);
            ZaxBoxGrid anchored=anchored(L,cols,rows,cursor%cols,cursor/cols);
            if(anchored!=null)return anchored;
        }
        // (0.0.6 prueba 353) a list of plates apart (the Smithy's, the market's): its own plates first, gaps and all
        if(cols==1 && rows>1 && cursor>=0 && cursor<rows){
            ZaxBoxGrid plated=plates(p,w,h,rows);
            if(plated!=null)return plated;
        }
        ZaxBoxGrid g=findList(p,w,h);
        if(g==null){
            if(L==null)L=Look.of(p,w,h);
            g=squares(L,p);
        }
        // (0.0.5c, found on Zax's phone: the Menú's second page lit on «Estado» while the game's word said row 4) a list of
        // one column is the list whatever row it shows lit: a tap names its row to the game, which takes the cursor there
        if(g!=null && g.cols==cols && g.rows==rows)return g.col+g.row*cols==cursor || cols==1?g:null;
        // For a short list or a clipped/disabled row the authoritative slot count comes
        // from the live controller. Recover the row pitch from its own selected border.
        if(cols!=1 || rows<1 || rows>32 || cursor<0 || cursor>=rows)return null;
        // (0.0.5c) a list of plates apart (the market's): found by its cream plates, before a lit rim anywhere
        ZaxBoxGrid plated=plates(p,w,h,rows);
        if(plated!=null)return plated;
        if(L==null)L=Look.of(p,w,h);
        for(int y=1;y<h-12;y++)for(int x=1;x<w-70;x++){
            if(!L.focusAt(x,y) || L.focusAt(x-1,y))continue;
            int end=x+1;while(end<w && L.focusAt(end,y))end++;
            int length=end-x;
            if(length>=70 && length<=285){
                for(int rh=14;rh<=24 && y+rh<h;rh++){
                    int hits=0;
                    for(int j=2;j<length-2;j+=3)if(L.focusAt(x+j,y+rh))hits++;
                    // (0.4.38) either side of the lit row: the touch panel shown over the screen can hide its right end
                    if(hits*4<length || rimSides(L,x,end,y,rh)<rh*.65f)continue;
                    float pitch=Math.abs(rh-18.2f)<2.5f?18.2f:rh;
                    int top=Math.round(y+rh*.5f-(cursor+.5f)*pitch);
                    g=new ZaxBoxGrid(x,top,length,pitch,1,rows,0,cursor);
                    g.findPageArrows(p,w);
                    return g;
                }
            }
            x=end-1;
        }
        return null;
    }
    /**
     * The board of `cols` x `rows` square cells whose cell (col,row) is the one lit: the lit square found by its rim
     * (the same rim squares() looks for), the board laid out from it. Of the squares that fit, the one whose whole board
     * lies in the picture and whose rim is the most complete.
     */
    /**
     * (0.4.63) A board's cells stand out from the seams between them: most cells' middles are brighter than the seams
     * are on average. A dark panel or a dark corner of the picture is dark seams everywhere and no cells, and had more
     * dark samples than the real board: on the equipment box (Zax's captures, «Caja de equipo»), whose lit cell sits
     * beside the weapon's dark panel, the board was laid over that panel and a tap went to the wrong cell. On the real
     * boards 9 in 10 cells stand out, on the panel fewer than 4 in 10.
     */
    private static boolean cellsStandOut(Look L,int left,int top,float stepX,float stepY,int cols,int rows){
        L.needChan();
        final int w=L.w,h=L.h;
        long seamSum=0;int seamN=0;
        for(int r=0;r<rows;r++)for(int c=0;c<cols;c++){
            int px=Math.round(left+(c+.5f)*stepX),py=Math.round(top+(r+.5f)*stepY);
            if(px<0 || py<0 || px>=w || py>=h)continue;
            if(c>0){int sx=Math.round(left+c*stepX);if(sx>=0 && sx<w){seamSum+=L.c(py*w+sx);seamN++;}}
            if(r>0){int sy=Math.round(top+r*stepY);if(sy>=0 && sy<h){seamSum+=L.c(sy*w+px);seamN++;}}
        }
        if(seamN==0)return true;
        final float bar=seamSum/(float)seamN+6;
        int bright=0,cells=0;
        for(int r=0;r<rows;r++)for(int c=0;c<cols;c++){
            int px=Math.round(left+(c+.5f)*stepX),py=Math.round(top+(r+.5f)*stepY);
            if(px<0 || py<0 || px>=w || py>=h)continue;
            cells++;
            if(L.c(py*w+px)>bar)bright++;
        }
        return bright*10>=cells*6;
    }
    static ZaxBoxGrid anchored(int[] p,int w,int h,int cols,int rows,int col,int row){
        return anchored(Look.of(p,w,h),cols,rows,col,row);
    }
    private static ZaxBoxGrid anchored(Look L,int cols,int rows,int col,int row){
        final int w=L.w,h=L.h;
        L.needSeam();
        ZaxBoxGrid best=null;
        int bestSides=0;
        float bestOff=Float.MAX_VALUE;
        // (0.4.63) the board's seams, all of them, and the 70 % of them it needs: a board that can no longer reach them
        // is left at once (the same boards pass, sooner)
        final int pairs=(cols-1)*rows+cols*(rows-1);
        for(int y=1;y<h-10;y++)for(int x=1;x<w-10;x++){
            if(!L.focusAt(x,y) || L.focusAt(x-1,y))continue;
            int end=x+1;
            while(end<w && L.focusAt(end,y))end++;
            int run=end-x;
            if(run<10 || run>38){x=end-1;continue;}
            for(int d=Math.max(10,run-3);d<=Math.min(40,run+5) && y+d<h;d++){
                int endHits=L.focusCount(y+d,x+2,x+run-2);
                if(endHits<Math.max(4,run/2))continue;
                int sides=rimSides(L,x,end,y,d);  // (either side: a picture's compression can wash one out)
                if(sides<d*.6f)continue;
                float guess=(run+d)*.5f;
                if(guess<14)continue;  // (a slot of a board is never this small in the 240 lines of the picture)
                // the pitch that lays the board's dark seams best, from the lit square's middle (its rim is a pixel or two
                // off the cell's own size, which over eight columns is half a cell)
                float cx=x+run*.5f,cy=y+d*.5f;
                // (the reward box spaces its columns wider than its rows: the two pitches are looked for apart)
                for(float stepY=guess-1.5f;stepY<=guess+1.5f;stepY+=.25f)
                for(float stepX=guess-1.5f;stepX<=guess*1.45f;stepX+=.25f){
                    int left=Math.round(cx-(col+.5f)*stepX),top=Math.round(cy-(row+.5f)*stepY);
                    if(left<0 || top<0 || left+cols*stepX>w || top+rows*stepY>h)continue;
                    // the board around it: the dark seams between its slots, most of them, in both directions (a lit
                    // square elsewhere in the picture, a name or a counter, has no board of this size around it)
                    int seams=0,votes=0,looked=0;
                    boolean short_=false;
                    final int sy=Math.round(stepY),sx=Math.round(stepX);
                    board:
                    for(int r=0;r<rows;r++)for(int c=0;c<cols;c++){
                        int px=Math.round(left+(c+.5f)*stepX),py=Math.round(top+(r+.5f)*stepY);
                        if(c>0){int v=seam(L,Math.round(left+c*stepX),py,sy,true);votes+=v;seams+=v>0?1:0;looked++;}
                        if(r>0){int v=seam(L,px,Math.round(top+r*stepY),sx,false);votes+=v;seams+=v>0?1:0;looked++;}
                        if(100*(seams+pairs-looked)<70*pairs){short_=true;break board;}
                    }
                    if(short_ || 100*seams<70*pairs)continue;
                    if(!cellsStandOut(L,left,top,stepX,stepY,cols,rows))continue;
                    int score=votes*8+sides;  // (the pitches whose seams are darkest along their whole length win;
                    float off=Math.abs(stepY-run)+Math.abs(stepX-stepY)*.25f;  // of equals, the squarest near the rim)
                    if(score>bestSides || (score==bestSides && off<bestOff)){
                        bestSides=score;bestOff=off;
                        best=new ZaxBoxGrid(left,top,stepX,stepY,cols,rows,col,row);
                    }
                }
            }
            x=end-1;
        }
        return best;
    }
    static ZaxBoxGrid find(int[] p,int w,int h){
        ZaxBoxGrid best=findList(p,w,h);
        if(best!=null)return best;
        return squares(Look.of(p,w,h),p);
    }

    // In the stock two-choice prompt the equal brown buttons are mirrored about
    // the centre; only the selected button has a continuous gold outline.
    private static boolean plateFace(int c){
        int r=c>>16&255,g=c>>8&255,b=c&255;
        return r>=g && g>=b && r>30;
    }
    /**
     * (0.0.5c, Zax's pouch: «X Ordenar» asks «¿Quieres ordenar los objetos?» inside its own window, its «Sí» and «No» at the
     * window's foot, not about the picture's middle) the yes / no plates anywhere: the lit one, and the other beside it
     * at its own pitch, a dark gap between them.
     */
    private static boolean plateWithWord(int[] p,int w,int cx,int mid,int width){
        int face=0,light=0,n=0;
        for(int dy=-2;dy<=2;dy++)for(int dx=-width*2/5;dx<=width*2/5;dx++){
            int c=p[(mid+dy)*w+cx+dx];n++;
            int l=((c>>16&255)*77+(c>>8&255)*150+(c&255)*29)>>8;
            if(l>165)light++;else if(plateFace(c))face++;
        }
        return face>=n*.45f && light>=4 && light<=n*.4f;
    }
    private static boolean darkish(int c){return (((c>>16&255)*77+(c>>8&255)*150+(c&255)*29)>>8)<14;}
    private static boolean darkAround(int[] p,int w,int h,int cx,int top,int height){
        int dark=0,n=0;
        for(int dx=-6;dx<=6;dx+=2)for(int yy:new int[]{top-3,top-4,top+height+3,top+height+4}){
            if(yy<0 || yy>=h)continue;
            int c=p[yy*w+cx+dx];n++;
            if((((c>>16&255)*77+(c>>8&255)*150+(c&255)*29)>>8)<70)dark++;
        }
        return n>0 && dark>=n*.7f;
    }
    static ZaxBoxGrid promptAnywhere(int[] p,int w,int h){
        for(int y=h-14;y>=h/3;y--)for(int x=2;x<w-1;x++){  // (from the foot up: the question sits low)
            if(!focus(p[y*w+x]) || focus(p[y*w+x-1]))continue;
            int end=x+1;while(end<w-1 && focus(p[y*w+end]))end++;
            int width=end-x;
            if(width<34 || width>92 || (y>0 && focus(p[(y-1)*w+(x+end)/2]))){x=end;continue;}
            int cx=(x+end)/2;
            for(int height=13;height<=32 && y+height<h;height++){
                int bottom=0;
                for(int i=x+3;i<end-3;i++)if(focus(p[(y+height)*w+i]))bottom++;
                if(bottom<width*.75f || borderSides(p,w,x,end,y,height)<height*.6f)continue;
                int mid=y+height/2;
                boolean face=true;
                for(int yy=y+3;yy<=y+height-3 && face;yy+=2)
                    face=plateFace(p[yy*w+cx-width/3]) && plateFace(p[yy*w+cx+width/3]);
                if(!face)continue;
                for(int dir=-1;dir<=1;dir+=2)
                    for(int pitch=width+3;pitch<=width*1.8f;pitch++){
                        int other=cx+dir*pitch;
                        if(other-width/2<1 || other+width/2>=w-1)break;
                        int gap=p[mid*w+cx+dir*pitch/2];
                        if(((gap>>16&255)*77+(gap>>8&255)*150+(gap&255)*29>>8)>40)continue;
                        boolean otherFace=true;
                        for(int yy=y+3;yy<=y+height-3 && otherFace;yy+=2)
                            otherFace=plateFace(p[yy*w+other-width/3]) && plateFace(p[yy*w+other+width/3]);
                        if(!otherFace)continue;
                        // both plates: mostly their face across, with light letters on it («Sí», «No»)
                        if(!plateWithWord(p,w,cx,mid,width) || !plateWithWord(p,w,other,mid,width))continue;
                        // on the question's dark window: dark just above and below both plates
                        if(!darkAround(p,w,h,cx,y,height) || !darkAround(p,w,h,other,y,height))continue;
                        // the other plate's own middle (its face across the row), so the board is the same whichever
                        // plate is lit
                        int l=other,r=other;
                        while(l>1 && !darkish(p[(mid)*w+l-1]))l--;
                        while(r<w-2 && !darkish(p[(mid)*w+r+1]))r++;
                        if(r-l>=width*.7f && r-l<=width*1.4f)other=(l+r)/2;
                        pitch=Math.abs(other-cx);
                        ZaxBoxGrid grid=new ZaxBoxGrid(Math.min(cx,other)-pitch/2,y,pitch,height+1,2,1,cx<other?0:1,0);
                        grid.promptWidth=width;
                        return grid;
                    }
            }
            x=end;
        }
        return null;
    }
    static ZaxBoxGrid prompt(int[] p,int w,int h){
        for(int y=h/2;y<h*4/5;y++)for(int x=Math.max(2,w/2-110);x<w/2+80 && x<w-1;x++){
            if(!focus(p[y*w+x]) || focus(p[y*w+x-1]))continue;
            int end=x+1;while(end<w-1 && focus(p[y*w+end]))end++;
            int width=end-x;
            if(width<34 || width>92)continue;  // (0.4.38: up to the game's question drawn larger, as the panel editor's)
            int cx=(x+end)/2, other=w-1-cx, pitch=Math.abs(other-cx);
            if(pitch<width+3 || pitch>width*1.8f || other-width/2<1 || other+width/2>=w-1)continue;
            for(int height=13;height<=32 && y+height<h; height++){
                int bottom=0;
                for(int i=x+3;i<end-3;i++)if(focus(p[(y+height)*w+i]))bottom++;
                if(bottom<width*.75f || borderSides(p,w,x,end,y,height)<height*.6f)continue;
                int brown=0;
                for(int sign:new int[]{-1,1}){
                    for(int center:new int[]{cx,other}){
                        int c=p[(y+height/2)*w+center+sign*width/3];
                        int r=c>>16&255,g=c>>8&255,b=c&255;
                        // (the plates' warm face: brown, or the panel editor's cream and lit yellow ones)
                        if(r>=g && g>b && r>18)brown++;
                    }
                }
                if(brown!=4)continue;
                ZaxBoxGrid grid=new ZaxBoxGrid(Math.min(cx,other)-pitch/2,y,pitch,height+1,2,1,cx<other?0:1,0);
                grid.promptWidth=width;
                return grid;
            }
        }
        return null;
    }
    static ZaxBoxGrid squares(int[] p,int w,int h){
        return squares(Look.of(p,w,h),p);
    }
    private static ZaxBoxGrid squares(Look L,int[] p){
        final int w=L.w,h=L.h;
        L.needTile();L.needGutter();L.needChan();L.needBadge();
        ZaxBoxGrid best=null;
        int bestScore=0;
        for(int y=1;y<h-10;y++)for(int x=1;x<w-10;x++){
            if(!L.focusAt(x,y) || L.focusAt(x-1,y))continue;
            int end=x+1;
            while(end<w && L.focusAt(end,y))end++;
            int run=end-x;
            if(run<8 || run>38)continue;
            int cx=x+run/2;
            for(int d=Math.max(10,run-3);d<=Math.min(40,run+7) && y+d<h;d++){
                int endHits=L.focusCount(y+d,x+2,x+run-2);
                if(endHits<Math.max(4,run/2))continue;
                int sides=borderSides(L,x,end,y,d),cy=y+d/2;
                if(sides<d/2)continue;
                if(d>=14 && d<=23){
                    ZaxBoxGrid warm=brownBoard(L,cx,cy,d);
                    if(warm!=null){title(warm,p,w);return warm;}
                }
                for(int step=Math.max(10,d-2);step<=d+3;step++){
                    int left=0,right=0,up=0,down=0;
                    while(left<12 && tile(L,cx-(left+1)*step,cy,step))left++;
                    while(right<12 && tile(L,cx+(right+1)*step,cy,step))right++;
                    while(up<10 && tile(L,cx,cy-(up+1)*step,step))up++;
                    while(down<10 && tile(L,cx,cy+(down+1)*step,step))down++;
                    int cols=1+left+right,rows=1+up+down;
                    if(cols<3 || rows<2 || cols>12 || rows>11)continue;
                    int valid=1,seams=0,vertical=0,horizontal=0;
                    for(int r=-up;r<=down;r++)for(int c=-left;c<=right;c++){
                        int px=cx+c*step,py=cy+r*step;
                        if((r!=0 || c!=0) && tile(L,px,py,step))valid++;
                        int edge=p[py*w+px-step/2], inside=p[py*w+px-step/3];
                        if((edge&255)+4<(inside&255))seams++;
                        if(c> -left)vertical+=gutter(L,px-step/2,py,step,true);
                        if(r> -up)horizontal+=gutter(L,px,py-step/2,step,false);
                    }
                    if(valid*5<cols*rows*4 || seams*4<cols*rows)continue;
                    if(vertical*100<80*(cols-1)*rows || horizontal*100<80*cols*(rows-1))continue;
                    int score=300*(horizontal+vertical)/((cols-1)*rows+cols*(rows-1))
                            +200*seams/(cols*rows)+4*sides+valid;
                    if(score>bestScore){
                        bestScore=score;
                        best=new ZaxBoxGrid(cx-left*step-step/2,cy-up*step-step/2,step,cols,rows,left,up);
                    }
                }
            }
        }
        return best;
    }
}
