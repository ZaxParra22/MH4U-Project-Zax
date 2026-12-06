#pragma once

#include <algorithm>
#include <cmath>
#include <limits>

namespace QuestMap {
struct Point { float x,y; };
struct Bounds {
    float l=std::numeric_limits<float>::max(),t=l,r=-l,b=-l;
    bool valid() const { return r>l && b>t; }
    void add(Point p) {
        if (!std::isfinite(p.x) || !std::isfinite(p.y)) return;
        l=std::min(l,p.x); t=std::min(t,p.y); r=std::max(r,p.x); b=std::max(b,p.y);
    }
};
struct Affine {
    float xx=1,xy=0,yx=0,yy=1,tx=0,ty=0;
    Point point(float x,float y) const { return {xx*x+xy*y+tx,yx*x+yy*y+ty}; }
    Affine child(float x,float y,float sx,float sy,float angle) const {
        const float a=-angle*(6.28318530718f/65536.f),c=std::cos(a),s=std::sin(a);
        const Point q=point(x,y);
        return {(xx*c+xy*s)*sx,(-xx*s+xy*c)*sy,(yx*c+yy*s)*sx,(-yx*s+yy*c)*sy,q.x,q.y};
    }
};
struct Camera {
    float width;
    float ortho[16]{};
    bool active=false;
    Point project(Point q,float z) const {
        if (!active) return {width*.5f-q.x,120.f-q.y};
        // Layout2D uses fLayoutViewProjOrtho and the sideways PICA target (x up, y left).
        // Group + sprite positions are guest coordinates; the HUD offset is outside this pass.
        const auto row=[&](int i){return ortho[i]*q.y+ortho[4+i]*q.x+ortho[8+i]*z+ortho[12+i];};
        const float w=row(3);
        if (!std::isfinite(w) || std::abs(w)<1.e-6f) return {NAN,NAN};
        return {width*.5f*(1-row(1)/w),120.f*(1-row(0)/w)};
    }
};
struct Placement { Bounds bounds; float scale,dx,dy; };
// Keep the complete tile, its outer frame and the game's cropped top row on the LCD.
inline Placement place(const Bounds& rect,const Bounds& viewport,float scale,float dx,float dy) {
    constexpr float gutter=3.f;
    const float w=rect.r-rect.l,h=rect.b-rect.t;
    scale=std::min(scale,std::min((viewport.r-viewport.l-2*gutter)/w,(viewport.b-viewport.t-2*gutter)/h));
    const float left=std::clamp(rect.l+dx,viewport.l+gutter,std::max(viewport.l+gutter,viewport.r-gutter-w*scale));
    const float top=std::clamp(rect.t+dy,viewport.t+gutter,std::max(viewport.t+gutter,viewport.b-gutter-h*scale));
    return {{left,top,left+w*scale,top+h*scale},scale,left-rect.l,top-rect.t};
}
} // namespace QuestMap
