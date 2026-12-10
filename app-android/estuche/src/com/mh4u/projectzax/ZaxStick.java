// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
package com.mh4u.projectzax;

/** Owns exactly one moving finger. Coordinates use screen pixels and the game receives -156..156. */
final class ZaxStick {
    String mode="fijo";
    int deadZone=12;
    int owner=-1, axisX, axisY;
    float centerX,centerY;
    /** Last finger position. The axes stop at the ring; the run gesture reads how far the finger went past it. */
    float touchX,touchY;
    boolean relocated;

    void configure(String value, int percent) {
        mode="flotante".equals(value)||"hibrido".equals(value)?value:"fijo";
        deadZone=Math.max(0,Math.min(45,percent));
        release();
    }
    boolean begin(int id,float x,float y,float homeX,float homeY,float radius,
                  float width,float height) {
        return begin(id,x,y,homeX,homeY,radius,width,height,1f);
    }
    boolean begin(int id,float x,float y,float homeX,float homeY,float radius,float width,float height,float area){
        if(owner!=-1 || radius<=0 || x<0 || x>=width*.5f)return false;
        boolean atHome=Math.hypot(x-homeX,y-homeY)<=radius*1.2f*area;
        boolean floating=!"fijo".equals(mode);
        if (!atHome && (!floating || x>width*.48f || y<height*.32f)) return false;
        relocated=floating && ("flotante".equals(mode)||!atHome);
        centerX=relocated?x:homeX;centerY=relocated?y:homeY;
        owner=id;
        move(id,x,y,radius);
        return true;
    }
    void move(int id,float x,float y,float radius) {
        if(id!=owner || radius<=0)return;
        touchX=x;touchY=y;
        double dx=(x-centerX)/radius,dy=(centerY-y)/radius;
        double length=Math.hypot(dx,dy), dead=deadZone/100.0;
        if(length<=dead){axisX=axisY=0;return;}
        double multiplier=156*(Math.min(1,length)-dead)/((1-dead)*length);
        axisX=(int)Math.round(dx*multiplier);axisY=(int)Math.round(dy*multiplier);
    }
    void end(int id){if(owner==id)release();}
    void release(){owner=-1;relocated=false;axisX=axisY=0;}
}
