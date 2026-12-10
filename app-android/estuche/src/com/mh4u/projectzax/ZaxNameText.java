// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import java.text.BreakIterator;
import java.util.Locale;
import java.util.Arrays;

/** Single-line text for the game. The limit is in UTF-16 units, the cursor follows character boundaries. */
final class ZaxNameText {
    private final int maximum;
    private final BreakIterator graphemes = BreakIterator.getCharacterInstance(Locale.ROOT);
    private int[] boundaries={0};
    private int boundaryCount=1;
    private String value="";
    private int caret;
    private boolean numeric;
    private int filters, maxDigits;

    ZaxNameText(String initial,int maxUtf16){
        maximum=Math.max(0, Math.min(65535,maxUtf16));
        replaceFromGame(initial);
    }
    String value(){return value;}
    int length(){return value.length();}
    int maximum(){return maximum;}
    int caret(){return caret;}
    void numeric(boolean on){numeric=on;}
    void filters(int mask,int digits){filters=mask;maxDigits=Math.max(0,digits);}

    boolean replaceFromGame(String text){
        if(text==null)text="";
        StringBuilder out=new StringBuilder();
        for(int i=0;i<text.length();){
            int cp=text.codePointAt(i);
            i+=Character.charCount(cp);
            if(!printable(cp))continue;
            if(out.length()+Character.charCount(cp)>maximum)break;
            out.appendCodePoint(cp);
        }
        String next=out.toString();if(next.equals(value))return false;
        boolean atEnd=caret==value.length();int previous=caret;
        value=next;reindex();moveTo(atEnd?value.length():previous);return true;
    }
    private static boolean printable(int cp){
        return Character.isValidCodePoint(cp) && !(cp>=0xd800 && cp<=0xdfff) && !Character.isISOControl(cp)
                && cp!=0x2028 && cp!=0x2029;
    }
    static boolean digit(int cp){return cp>='0' && cp<='9';}
    boolean allows(String adding){
        if(adding==null||adding.isEmpty()||adding.length()>maximum-value.length())return false;
        int digits=0;
        if((filters&1)!=0)for(int i=0;i<value.length();i++)if(digit(value.charAt(i)))digits++;
        for(int i=0;i<adding.length();){
            int cp=adding.codePointAt(i);i+=Character.charCount(cp);
            if(!printable(cp) || (numeric&&!digit(cp)))return false;
            if(((filters&2)!=0&&cp=='@')||((filters&4)!=0&&cp=='%')||((filters&8)!=0&&cp==92))return false;
            if((filters&1)!=0&&digit(cp)&&++digits>maxDigits)return false;
        }
        return true;
    }
    boolean insert(String text){
        if(!allows(text))return false;
        int end=caret+text.length();
        value=value.substring(0,caret)+text+value.substring(caret);
        reindex();
        int at=boundary(end);caret=boundaries[at>=0?at:-at-1];
        return true;
    }
    boolean erase(){
        if(caret<=0)return false;
        int start=boundaries[boundary(caret)-1];
        value=value.substring(0,start)+value.substring(caret);reindex();moveTo(start);return true;
    }
    void moveTo(int offset){
        int valueAt=Math.max(0,Math.min(value.length(),offset));
        int at=boundary(valueAt);caret=boundaries[at>=0?at:-at-2];
    }
    private void reindex(){
        if(boundaries.length<=value.length())boundaries=new int[value.length()+1];
        graphemes.setText(value);boundaryCount=0;
        for(int index=graphemes.first();index!=BreakIterator.DONE;index=graphemes.next()){
            boundaries[boundaryCount++]=index;
        }
    }
    private int boundary(int offset){return Arrays.binarySearch(boundaries,0,boundaryCount,offset);}
    void left(){if(caret>0)caret=boundaries[boundary(caret)-1];}
    void right(){if(caret<value.length())caret=boundaries[boundary(caret)+1];}
}
