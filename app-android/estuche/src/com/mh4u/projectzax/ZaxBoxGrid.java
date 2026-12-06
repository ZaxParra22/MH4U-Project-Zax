package com.mh4u.projectzax;

/** Finds a highlighted square and the adjacent rows of inset inventory slots in the game image. */
final class ZaxBoxGrid {
    final int x,y,pitch,cols,rows,col,row;
    private final float cellWidth,cellHeight;
    private int previousPage=-1,nextPage=-1,valueLeft=-1,valueRight=-1;
    private boolean shoulderPages;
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
    /** (0.4.38) The same board with another cell lit: what the last look at it showed, with the cell the game says now. */
    ZaxBoxGrid lit(int col,int row){
        ZaxBoxGrid g=new ZaxBoxGrid(x,y,cellWidth,cellHeight,cols,rows,col,row);
        g.previousPage=previousPage;g.nextPage=nextPage;g.shoulderPages=shoulderPages;g.promptWidth=promptWidth;g.titleInk=titleInk;
        return g;
    }
    int cell(float px,float py){
        if(py<y && py>=y-cellHeight*1.1f){
            float radius=cellHeight*.52f;
            if(previousPage>=0 && Math.abs(px-previousPage)<=radius)return PREVIOUS;
            if(nextPage>=0 && Math.abs(px-nextPage)<=radius)return NEXT;
        }
        if(px<x || py<y || px>=x+cellWidth*cols || py>=y+cellHeight*rows)return -1;
        if(promptWidth>0 && Math.abs((px-x)%cellWidth-cellWidth*.5f)>promptWidth*.5f)return -1;
        return (int)((py-y)/cellHeight)*cols+(int)((px-x)/cellWidth);
    }
    void locateValueArrows(int[] p,int w,int h){
        int cy=Math.round(y+(row+.5f)*cellHeight),length=(int)cellWidth;
        if(cy<0 || cy>=h || x<0 || x+length>w)return;
        valueLeft=greenArrow(p,w,x,cy,length/2);
        valueRight=greenArrow(p,w,x+length/2,cy,length-length/2);
    }
    int valueAction(float px,float py){
        if(cell(px,py)!=row)return -1;
        float radius=cellHeight*.5f;
        if(valueLeft>=0 && Math.abs(px-valueLeft)<radius)return -2;
        if(valueRight>=0 && Math.abs(px-valueRight)<radius)return -3;
        return row;
    }
    int pageKey(int target){
        if(target==PREVIOUS && previousPage>=0)return shoulderPages?512:32;
        if(target==NEXT && nextPage>=0)return shoulderPages?256:16;
        return 0;
    }
    boolean sameBoard(ZaxBoxGrid b){
        return b!=null && cols==b.cols && rows==b.rows && Math.abs(x-b.x)<=2 &&
                Math.abs(y-b.y)<=2 && Math.abs(cellWidth-b.cellWidth)<=2 && Math.abs(cellHeight-b.cellHeight)<=1 &&
                sameTitle(b);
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
                    if(hits*4<run || borderSides(p,w,x,end,y,height)<height/2)continue;
                    ZaxBoxGrid rows=list(p,w,h,x,y,run,height);
                    if(rows!=null){title(rows,p,w);return rows;}
                }
            }
            x=end-1;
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
        ZaxBoxGrid g=findList(p,w,h);
        if(g==null){
            if(L==null)L=Look.of(p,w,h);
            g=squares(L,p);
        }
        if(g!=null && g.cols==cols && g.rows==rows)return g.col+g.row*cols==cursor?g:null;
        // For a short list or a clipped/disabled row the authoritative slot count comes
        // from the live controller. Recover the row pitch from its own selected border.
        if(cols!=1 || rows<1 || rows>32 || cursor<0 || cursor>=rows)return null;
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
                    while(up<8 && tile(L,cx,cy-(up+1)*step,step))up++;
                    while(down<8 && tile(L,cx,cy+(down+1)*step,step))down++;
                    int cols=1+left+right,rows=1+up+down;
                    if(cols<3 || rows<2 || cols>12 || rows>8)continue;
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
