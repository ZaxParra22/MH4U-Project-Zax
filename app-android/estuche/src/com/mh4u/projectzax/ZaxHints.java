// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

/**
 * (0.0.5c, Zax: «donde haya símbolos, donde dice por ejemplo cámara, ordenar, etc., hace un botón: en el cofre, con START
 * cámara, ese botón que haga esa función») The game's own button hints on the picture («START Cámara», «X Ordenar»,
 * «X Señal», «Y Mapa cerca/lejos», «A Abrir caja objetos»): each line found is a key, and a touch on it is that button.
 *
 * Read from a copy of the top screen 480 pixels high, whatever the phone's screen: the glyph (a white disc with its letter
 * cut out, or START's white plate), its letter told by its shape against the game's own glyphs (taken from Zax's phone,
 * scale aside), and the line's text after it on the hint's dark box. Only X, Y, A and START are known glyphs; any other
 * (the Circle Pad's, the D-pad's) is left alone.
 */
final class ZaxHints {
    private ZaxHints() {}
    static final int A=1,START=8,X=1024,Y=2048,L=512,R=256;
    private static final String[] NAMES={"X","Y","A","START","L","R","X"};
    private static final int[] MASKS={X,Y,A,START,L,R,X};
    private static final String[] SHAPES={
        "111110001111110000000011100100001001100010011001000000000000000001100000000001100000000001100000000110010001100110001001110000000001111100000111",
        "111100001111110000000011110000000001100100001001000110001000000001100000000001100000000001100000000001100001100001100001110000000001111100000111",
        "111100001111111000000011110000000001100001100001000001100000000010010000000011110000000110001000000100001001100000000001110000000011111000000111",
        "000000000000000000000000001110111000100110111100001000011001100101111000001110010001100111001000000111010011111111001000000011010011111111001000001111010011111101001000000100000000000000000000",
        // (L and R: the shoulders' white plates of the pages' headings, «L 1/2 R», taken from Zax's phone)
        "110000000000110000000000110000000000100110000000100110000000100110000000100110000001100110000001000110000001000111110001000000000001000000000001",
        "000000000011000000000011000111100001000111110001000100010001100111110001100111110001100100110000100100010000100100010000100000000000100000000000",
        // (prueba 369, Zax's Smithy: «X Ver pantalla» on a copy 714 high, its cross wider than the first X's)
        "110000000011100010001001100010011001000001100000000001110000000001110000000001100000000000000001100110011001110000001001110000000011111000000111"};

    private static int luma(int c){return ((c>>16&255)*77+(c>>8&255)*150+(c&255)*29)>>8;}
    private static boolean white(int c){
        int r=c>>16&255,g=c>>8&255,b=c&255;
        return luma(c)>=150 && Math.max(r,Math.max(g,b))-Math.min(r,Math.min(g,b))<=55;
    }

    /** The hints in the picture `p` (w × h, 480 high): {left, top, right, bottom, button} each, in its pixels. */
    static int[] find(int[] p,int w,int h){
        int[] label=new int[w*h];
        int[] stack=new int[4096];
        int[] out=new int[0];
        int next=0;
        int[][] small=new int[16][];int nSmall=0;
        for(int y0=0;y0<h;y0++)for(int x0=0;x0<w;x0++){
            int at=y0*w+x0;
            if(label[at]!=0 || !white(p[at]))continue;
            // the white piece: flood-filled, given up past 64 pixels across (no glyph is that big)
            int id=++next,sp=0,count=0,minX=x0,maxX=x0,minY=y0,maxY=y0;
            boolean big=false;
            label[at]=id;stack[sp++]=at;
            while(sp>0){
                int q=stack[--sp],qx=q%w,qy=q/w;count++;
                if(qx<minX)minX=qx;if(qx>maxX)maxX=qx;if(qy<minY)minY=qy;if(qy>maxY)maxY=qy;
                if(maxX-minX>64 || maxY-minY>64)big=true;
                for(int k=0;k<4;k++){
                    int nx=qx+(k==0?1:k==1?-1:0),ny=qy+(k==2?1:k==3?-1:0);
                    if(nx<0||ny<0||nx>=w||ny>=h)continue;
                    int n=ny*w+nx;
                    if(label[n]!=0 || !white(p[n]))continue;
                    label[n]=id;
                    if(sp==stack.length)stack=java.util.Arrays.copyOf(stack,sp*2);
                    stack[sp++]=n;
                }
            }
            if(big)continue;
            int bw=maxX-minX+1,bh=maxY-minY+1;
            // (prueba 369) a small piece: kept for the split discs (an X glyph whose dark cross parts its white in four
            // at some sizes of the copy: Zax's Smithy, «X Ver pantalla»)
            if(bh<11 || bw<11){
                if(count>=2 && bw<=30 && bh<=30){
                    if(nSmall==small.length)small=java.util.Arrays.copyOf(small,small.length*2);
                    small[nSmall++]=new int[]{id,minX,minY,maxX,maxY,count};
                }
                continue;
            }
            out=glyph(p,w,h,label,new int[]{id},minX,minY,maxX,maxY,count,out);
        }
        // the split discs: small pieces whose boxes touch, taken together as one glyph
        int[] group=new int[nSmall];
        for(int i=0;i<nSmall;i++)group[i]=i;
        for(int i=0;i<nSmall;i++)for(int j=i+1;j<nSmall;j++){
            int[] u=small[i],v=small[j];
            if(u[1]>v[3]+2 || v[1]>u[3]+2 || u[2]>v[4]+2 || v[2]>u[4]+2)continue;
            int gi=root(group,i),gj=root(group,j);
            if(gi!=gj)group[gj]=gi;
        }
        boolean[] done=new boolean[nSmall];
        for(int i=0;i<nSmall;i++){
            int g=root(group,i);
            if(done[g])continue;
            done[g]=true;
            int minX=Integer.MAX_VALUE,minY=Integer.MAX_VALUE,maxX=-1,maxY=-1,count=0,n=0;
            int[] ids=new int[0];
            for(int j=0;j<nSmall;j++){
                if(root(group,j)!=g)continue;
                int[] u=small[j];
                minX=Math.min(minX,u[1]);minY=Math.min(minY,u[2]);maxX=Math.max(maxX,u[3]);maxY=Math.max(maxY,u[4]);
                count+=u[5];ids=java.util.Arrays.copyOf(ids,++n);ids[n-1]=u[0];
            }
            if(n<2)continue;
            out=glyph(p,w,h,label,ids,minX,minY,maxX,maxY,count,out);
        }
        return out;
    }
    private static int root(int[] g,int i){while(g[i]!=i)i=g[i]=g[g[i]];return i;}
    private static boolean of(int[] ids,int v){for(int i:ids)if(i==v)return true;return false;}
    /** One glyph (its white pieces `ids`, their box and count): its hint added to `out` when it is one. */
    private static int[] glyph(int[] p,int w,int h,int[] label,int[] ids,int minX,int minY,int maxX,int maxY,int count,int[] out){
            int bw=maxX-minX+1,bh=maxY-minY+1;
            if(bh<11 || bh>60)return out;
            float ratio=bw/(float)bh;
            float fill=count/(float)(bw*bh);
            boolean circle=ratio>=.8f && ratio<=1.25f,plate=ratio>=2.2f && ratio<=3.8f;
            // (the shoulders' plates: square, filled but for their letter, their corners white)
            boolean square=false;
            if(ratio>=.75f && ratio<=1.3f && bw>=14 && bh>=14 && fill>=.65f && fill<=.95f){
                int corners=0;
                for(int k=0;k<4;k++){
                    int cx0=k%2==0?minX:maxX-2,cy0=k<2?minY:maxY-2;boolean any=false;
                    for(int yy=cy0;yy<cy0+3 && !any;yy++)for(int xx=cx0;xx<cx0+3 && !any;xx++)any=of(ids,label[yy*w+xx]);
                    if(any)corners++;
                }
                square=corners>=3;
            }
            if(square)circle=false;
            if(!circle && !plate && !square)return out;
            if(circle){
                if(of(ids,label[minY*w+minX]) || of(ids,label[maxY*w+maxX]) || of(ids,label[minY*w+maxX]) || of(ids,label[maxY*w+minX]))return out;
                if(fill<.40f || fill>.80f)return out;
            }else if(plate && (fill<.30f || fill>.90f))return out;
            // the letter: the dark inside the glyph's box, not of the glyph
            int dark=0;
            boolean[] in=new boolean[bw*bh];
            for(int y=0;y<bh;y++)for(int x=0;x<bw;x++){
                int q=(minY+y)*w+minX+x;
                if(!of(ids,label[q]) && luma(p[q])<110){in[y*bw+x]=true;dark++;}
            }
            if(dark<(square?.05f:.08f)*bw*bh)return out;
            int fw=circle||square?12:24,fh=circle||square?12:8;
            StringBuilder shape=new StringBuilder(fw*fh);
            for(int j=0;j<fh;j++){
                int ya=j*bh/fh,yb=Math.max(ya+1,(j+1)*bh/fh);
                for(int i=0;i<fw;i++){
                    int xa=i*bw/fw,xb=Math.max(xa+1,(i+1)*bw/fw),n=0,d=0;
                    for(int y=ya;y<yb;y++)for(int x=xa;x<xb;x++){n++;if(in[y*bw+x])d++;}
                    shape.append(d>.4f*n?'1':'0');
                }
            }
            int best=-1,bestD=999,second=999;
            for(int t=0;t<SHAPES.length;t++){
                if(SHAPES[t].length()!=shape.length())continue;
                int d=0;
                for(int i=0;i<shape.length();i++)if(SHAPES[t].charAt(i)!=shape.charAt(i))d++;
                if(d<bestD){second=bestD;bestD=d;best=t;}else if(d<second)second=d;
            }
            if(best<0 || bestD>22 || second-bestD<5)return out;
            // a square is only L or R, a disc only a letter, START's plate only START
            if(square != (MASKS[best]==L || MASKS[best]==R))return out;
            if(square){
                int k=out.length;out=java.util.Arrays.copyOf(out,k+5);
                out[k]=minX-bw/3;out[k+1]=minY-bh/3;out[k+2]=maxX+bw/3;out[k+3]=maxY+bh/3;out[k+4]=MASKS[best];
                return out;
            }
            // the line after it: the hint's dark box with light letters, not a picture or a coloured icon
            int ya=(int)(minY+bh*.2f),yb=(int)(minY+bh*.8f),xa=maxX+2,xb=Math.min(w,xa+3*bh);
            if(xb-xa<bh)return out;
            int n=0,darkN=0,lightN=0,colour=0;
            for(int y=ya;y<yb;y++)for(int x=xa;x<xb;x++){
                int c=p[y*w+x],l=luma(c),r=c>>16&255,g=c>>8&255,b=c&255;
                n++;if(l<80)darkN++;else if(l>=150)lightN++;
                if(Math.max(r,Math.max(g,b))-Math.min(r,Math.min(g,b))>60)colour++;
            }
            if(n==0 || darkN<.38f*n || lightN<.15f*n || lightN>.45f*n || colour>=.12f*n)return out;
            // its end: the last light letter before a gap of two glyphs' width
            int end=xa,gap=0;
            for(int x=xa;x<Math.min(w,xa+14*bh) && gap<2*bh;x++){
                boolean ink=false;
                for(int y=ya;y<yb && !ink;y++)ink=luma(p[y*w+x])>=150;
                if(ink){end=x;gap=0;}else gap++;
            }
            int k=out.length;
            out=java.util.Arrays.copyOf(out,k+5);
            out[k]=minX-2;out[k+1]=(int)(minY-bh*.25f);out[k+2]=end+3;out[k+3]=(int)(maxY+bh*.25f);out[k+4]=MASKS[best];
            return out;
    }
    static String name(int mask){
        for(int i=0;i<MASKS.length;i++)if(MASKS[i]==mask)return NAMES[i];
        return "?";
    }
}
