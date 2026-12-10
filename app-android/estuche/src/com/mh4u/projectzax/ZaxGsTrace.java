// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Decodes the engine's state transition records from the current run only. */
final class ZaxGsTrace {
    static final class State {
        final int weapon, drawn, action, candidate;
        State(int weapon,int drawn,int action,int candidate) {
            this.weapon=weapon;this.drawn=drawn;this.action=action;this.candidate=candidate;
        }
    }
    static final State UNKNOWN=new State(-1,-1,-1,-1);
    private static final String PREFIX="[Info] Frontend: state: frame ";
    private static final Pattern FIELDS=Pattern.compile(
        "[0-9]+ place (quest|town|other|-)"+ "( \\(the front end\\))? menu (-?[0-9]+) weapon (-?[0-9]+) drawn (-?[0-9]+) action ([0-9A-F]{4}) ranged [0-9]+.*");
    private final byte[] block=new byte[8192];
    private final StringBuilder record=new StringBuilder(120);
    private long dev=-1,ino=-1,pos;
    private int prefixPosition;
    private boolean skip;
    private State latest=UNKNOWN;

    State read(RandomAccessFile file,long device,long inode) throws IOException {
        long end=file.length();
        if(dev!=device || ino!=inode || end<pos) {
            dev=device;ino=inode;pos=0;latest=UNKNOWN;newline();
        }
        file.seek(pos);
        long limit=Math.min(end,pos+262144L);
        while(pos<limit) {
            int n=file.read(block,0,(int)Math.min(block.length,limit-pos));
            if(n<=0)return UNKNOWN;
            for(int i=0;i<n;i++) feed(block[i]&255);
            pos+=n;
        }
        return pos<end ? UNKNOWN : latest;
    }

    private void newline(){prefixPosition=0;skip=false;record.setLength(0);}
    private void feed(int c) {
        if(c=='\n') {
            if(!skip && prefixPosition==PREFIX.length()) latest=parse(record);
            newline();return;
        }
        if(skip || c=='\r') return;
        if(prefixPosition<PREFIX.length()) {skip=c!=PREFIX.charAt(prefixPosition++);return;}
        if(record.length()<320) record.append((char)c);
        else skip=true;
    }

    private static State parse(CharSequence message) {
        Matcher m=FIELDS.matcher(message);
        if(!m.matches() || !m.group(1).equals("quest") || m.group(2)!=null || !m.group(3).equals("0")) return UNKNOWN;
        try {
            int w=Integer.parseInt(m.group(4)),drawn=Integer.parseInt(m.group(5)),action=Integer.parseInt(m.group(6),16);
            if(w<0 || w>14)return UNKNOWN;
            return new State(w,drawn==0||drawn==1?drawn:-1,action==65535?-1:action,-1);
        } catch(NumberFormatException invalid){return UNKNOWN;}
    }
}
