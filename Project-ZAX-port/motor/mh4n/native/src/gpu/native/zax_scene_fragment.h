#pragma once

// The scene pass (zax_scene_pass.inc): the depth of field and the glow, from the world's colour and depth before the
// HUD; and the 3D relief's probe, the subject's depth for its eye (the relief itself moves the game's own geometry in
// its vertex stage: gpu/shader/zax_eye.h). Nothing here warps, sharpens, saturates or outlines the picture.
//
// The depth of field: one triangle over the world's picture, from a copy of it and its depth.
constexpr const char* kZaxSceneFragment = R"(#version 450
#extension GL_EXT_samplerless_texture_functions : require
layout(set=0,binding=0) uniform texture2D sceneColor;
layout(set=0,binding=1) uniform texture2D sceneDepth;
layout(std140,set=0,binding=2) uniform Params {
    ivec4 rect;   // inclusive scene bounds inside an optionally shared atlas
    vec4 effect;  // (unused), quality tier, reversed depth, raster scale
    vec4 extra;   // (unused), depth of field (0-1, 0 off), the subject's depth as the probe measured it (0: none yet)
} p;
layout(location=0) out vec4 color;
float nearZ(ivec2 q){
    float z=texelFetch(sceneDepth,clamp(q,p.rect.xy,p.rect.zw),0).r;
    return p.effect.z>0.5 ? z : 1.0-z;
}
void main(){
    ivec2 q=ivec2(gl_FragCoord.xy);
    color=texelFetch(sceneColor,q,0);
    float dof=clamp(p.extra.y,0.0,1.0);
    float d=sqrt(dof);   // (half the bar is already plainly visible)
    float z=nearZ(q);
    if(dof<=0.0 || z<0.00001) return;
    // Planes measured against the subject: the average depth of 25 points over the middle of the picture (not the
    // sky). The relief's probe measures it once a frame for every pixel (zax_scene_pass.inc, smoothed over a quarter
    // of a second: nothing pulses); until its first answer arrives each pixel measures it here, as before.
    float focus=p.extra.z;
    if(focus<=0.0){
        ivec2 mid0=(p.rect.xy+p.rect.zw)/2, cell=max(ivec2(1),(p.rect.zw-p.rect.xy)/10);
        float num=0.0, den=0.0;
        for(int j=-2;j<=2;j++)for(int i=-2;i<=2;i++){ float v=nearZ(mid0+ivec2(i,j)*cell); if(v>0.00001){ num+=v; den+=1.0; } }
        focus=den>0.0 ? num/den : 0.0;
    }
    int stepPx=max(1,int(round(p.effect.w)));
    ivec2 dx=ivec2(stepPx,0),dy=ivec2(0,stepPx);
    float ratio=focus>0.00001 ? z/focus : 1.0;   // (reversed depth: 1 at the subject, smaller behind it)
    float far=1.0-smoothstep(0.20,0.45,ratio);
    float mid=(1.0-smoothstep(0.55,0.85,ratio))-far;
    float zl=nearZ(q-dx),zr=nearZ(q+dx),zu=nearZ(q-dy),zd=nearZ(q+dy);

    // ---- Depth of field (its own switch and bar): flat and distant surfaces soften, bodies stay sharp.
    {
        // Shape: a body (monster, hunter, tree, rock) curves or stands out from what is behind it; ground, walls and
        // sky are flat (a flat surface's reversed depth is linear on screen, so its second difference is zero).
        int reach=stepPx*2;
        float curve=(abs(nearZ(q+ivec2(reach,0))+nearZ(q-ivec2(reach,0))-2.0*z)+
                     abs(nearZ(q+ivec2(0,reach))+nearZ(q-ivec2(0,reach))-2.0*z))/z;
        float edge=(abs(zl+zr-2.0*z)+abs(zu+zd-2.0*z))/z;
        float body=max(smoothstep(0.004,0.02,curve),smoothstep(0.02,0.08,edge));
        float soft=d*(0.6*mid+1.0*far)*(1.0-0.85*body);
        if(soft>0.02){
            float radius=mix(1.5,4.0+float(p.effect.y),far/(far+mid+0.0001))*float(stepPx)*(0.6+2.2*dof);
            vec3 sum=color.rgb*2.0; float weights=2.0;
            // A golden-angle spiral spreads the samples evenly over the disc: no rings or doubled edges.
            int count=p.effect.y>0.5?12:6;
            for(int i=0;i<12;i++){
                if(i>=count)break;
                float ang=2.39996*float(i), r=radius*sqrt((float(i)+0.5)/float(count));
                ivec2 tap=clamp(q+ivec2(round(vec2(cos(ang),sin(ang))*r)),p.rect.xy,p.rect.zw);
                float tz=nearZ(tap);
                float w=tz<0.00001?1.0:1.0-smoothstep(1.05,1.30,tz/z);
                sum+=texelFetch(sceneColor,tap,0).rgb*w; weights+=w;
            }
            color.rgb=mix(color.rgb,sum/weights,min(soft,1.0));
        }
    }
}
)";

// ---- The glow. The light of the picture's bright parts, spread around them and laid over the picture so that nothing
// passes white: what is already bright stays as the game drew it (a sunlit arm does not burn out) and what is next to
// a light takes some of it. Three steps on a small image, one texel for each four by four pixels of the console's
// screen whatever the internal resolution (the top screen's is 60 by 100), and one over the picture:
//
//   1. the bright parts, every pixel of the picture counted once (kZaxGlowBrightFragment);
//   2. a gaussian along the rows, then along the columns (kZaxGlowSpreadFragment, twice);
//   3. the light over the picture, by the blend out = picture + light * (1 - picture) (kZaxGlowLayFragment).
//
// Before, each pixel of the picture took 16 or 24 single texels around it, up to 24 pixels away: a bright shape came
// back as that many shifted copies of itself, and the sum was added to the picture, which sent a sunlit skin or a
// pale floor to flat white.
constexpr const char* kZaxGlowBrightFragment = R"(#version 450
#extension GL_EXT_samplerless_texture_functions : require
layout(set=0,binding=0) uniform texture2D source;   // the world's picture
layout(set=0,binding=1) uniform texture2D unused;
layout(std140,set=0,binding=2) uniform Params {
    ivec4 rect;   // the picture's inclusive bounds in the source
    vec4 effect;  // pixels of the picture for each texel here (a side), samples taken along that side
    vec4 extra;
} p;
layout(location=0) out vec4 color;
void main(){
    ivec2 o=ivec2(gl_FragCoord.xy);
    int cell=int(p.effect.x), n=int(p.effect.y);
    ivec2 base=p.rect.xy+o*cell;
    float stride=p.effect.x/p.effect.y;
    vec3 sum=vec3(0.0);
    for(int j=0;j<n;j++)for(int i=0;i<n;i++){
        ivec2 tap=clamp(base+ivec2((vec2(i,j)+0.5)*stride),p.rect.xy,p.rect.zw);
        vec3 c=texelFetch(source,tap,0).rgb;
        // What shines: as light as a sky, a flame or a white stone under the sun (by its luminance, so a strong
        // colour that is not light does not count), rising smoothly from nothing so no edge appears where it starts.
        float l=dot(c,vec3(0.2126,0.7152,0.0722));
        sum+=c*smoothstep(0.70,1.0,l);
    }
    color=vec4(sum/float(n*n),1.0);
}
)";

constexpr const char* kZaxGlowSpreadFragment = R"(#version 450
#extension GL_EXT_samplerless_texture_functions : require
layout(set=0,binding=0) uniform texture2D source;   // the small image's other half
layout(set=0,binding=1) uniform texture2D unused;
layout(std140,set=0,binding=2) uniform Params {
    ivec4 rect;   // the small image's inclusive bounds
    vec4 effect;  // the direction (1, 0 or 0, 1), the gaussian's sigma in texels
    vec4 extra;
} p;
layout(location=0) out vec4 color;
void main(){
    ivec2 o=ivec2(gl_FragCoord.xy), dir=ivec2(p.effect.xy);
    float k=0.5/(p.effect.z*p.effect.z);
    vec3 sum=texelFetch(source,o,0).rgb;
    float total=1.0;
    for(int i=1;i<=7;i++){
        float w=exp(-float(i*i)*k);
        sum+=(texelFetch(source,clamp(o+dir*i,p.rect.xy,p.rect.zw),0).rgb+
              texelFetch(source,clamp(o-dir*i,p.rect.xy,p.rect.zw),0).rgb)*w;
        total+=2.0*w;
    }
    color=vec4(sum/total,1.0);
}
)";

// Blended over the picture with the factors (1 - destination, 1): out = picture + light * (1 - picture).
constexpr const char* kZaxGlowLayFragment = R"(#version 450
layout(set=0,binding=0) uniform texture2D light;    // the small image, spread
layout(set=0,binding=1) uniform sampler smooth_;    // linear, clamped to the edge
layout(std140,set=0,binding=2) uniform Params {
    ivec4 rect;   // the picture's inclusive bounds in the target
    vec4 effect;  // 1 / (the small image's size in the picture's pixels), the strength
    vec4 extra;
} p;
layout(location=0) out vec4 color;
void main(){
    vec2 uv=(gl_FragCoord.xy-vec2(p.rect.xy))*p.effect.xy;
    color=vec4(textureLod(sampler2D(light,smooth_),uv,0.0).rgb*p.effect.z,0.0);
}
)";

// The 3D relief's probe (zax_scene_pass.inc, RecordFocusProbe): one texel, the subject's depth for the eye. The average
// of 25 points over the middle of the world's picture (not the sky), nearer-is-higher, in three bytes the engine reads
// back (red the highest).
constexpr const char* kZaxFocusProbeFragment = R"(#version 450
#extension GL_EXT_samplerless_texture_functions : require
layout(set=0,binding=0) uniform texture2D sceneColor;   // (the depth again: the probe reads only depth)
layout(set=0,binding=1) uniform texture2D sceneDepth;
layout(std140,set=0,binding=2) uniform Params {
    ivec4 rect;   // the world's picture
    vec4 effect;  // (unused), (unused), reversed depth, (unused)
    vec4 extra;
} p;
layout(location=0) out vec4 color;
void main(){
    ivec2 mid0=(p.rect.xy+p.rect.zw)/2, cell=max(ivec2(1),(p.rect.zw-p.rect.xy)/10);
    float num=0.0, den=0.0;
    for(int j=-2;j<=2;j++)for(int i=-2;i<=2;i++){
        float z=texelFetch(sceneDepth,clamp(mid0+ivec2(i,j)*cell,p.rect.xy,p.rect.zw),0).r;
        float v=p.effect.z>0.5 ? z : 1.0-z;
        if(v>0.00001){ num+=v; den+=1.0; }
    }
    uint u=uint(clamp(den>0.0 ? num/den : 0.0,0.0,1.0)*16777215.0+0.5);
    color=vec4(float((u>>16)&255u),float((u>>8)&255u),float(u&255u),255.0)/255.0;
}
)";

// ---- The edge smoothing (Project Zax, 0.4.52; Zax: «que no haya diente de sierra o pixelado sin necesidad de subir la
// resolución»). The steps a slanted edge leaves at the picture's own resolution, blended along their length, in the
// world's picture before the HUD (the game's letters and its HUD are drawn after it, untouched). One triangle over the
// picture, from a copy of it:
//
//   1. a pixel whose four neighbours are about as light as it is stays as it is (most of the picture: five reads);
//   2. where they are not, which way the edge runs (along the rows or along the columns) and on which side of the pixel
//      it lies, from the eight pixels around;
//   3. along the edge, both ways, to where the two pixels across it are no longer one on each side: the ends of the step;
//   4. the pixel takes its neighbour across the edge by the part of it the true edge leaves on that side: half at the
//      end of the step where the edge crosses over to it, none from the middle of the step on;
//   5. a pixel alone among its neighbours (a thin line, a sparkle) gives part of itself to them, so it does not flicker.
//
// The method is the known one of edge-directed post-process anti-aliasing (FXAA, Timothy Lottes); this code is written
// for this renderer and reads whole texels (no sampler, as the other passes here).
constexpr const char* kZaxEdgeFragment = R"(#version 450
#extension GL_EXT_samplerless_texture_functions : require
layout(set=0,binding=0) uniform texture2D scene;    // a copy of the world's picture
layout(set=0,binding=1) uniform texture2D unused;
layout(std140,set=0,binding=2) uniform Params {
    ivec4 rect;   // the picture's inclusive bounds
    vec4 effect;  // the strength (0-1), how much of a lone pixel is spread (0-1)
    vec4 extra;
} p;
layout(location=0) out vec4 color;
vec3 at(ivec2 q){ return texelFetch(scene,clamp(q,p.rect.xy,p.rect.zw),0).rgb; }
float light(vec3 c){ return dot(c,vec3(0.299,0.587,0.114)); }
void main(){
    ivec2 q=ivec2(gl_FragCoord.xy);
    vec4 here=texelFetch(scene,q,0);
    color=here;
    float m=light(here.rgb);
    vec3 cn=at(q+ivec2(0,-1)), cs=at(q+ivec2(0,1)), cw=at(q+ivec2(-1,0)), ce=at(q+ivec2(1,0));
    float n=light(cn), s=light(cs), w=light(cw), e=light(ce);
    float hi=max(m,max(max(n,s),max(w,e))), lo=min(m,min(min(n,s),min(w,e)));
    float range=hi-lo;
    if(range<max(0.04,hi*0.125)) return;   // (most of the picture: nothing a step could show)
    float nw=light(at(q+ivec2(-1,-1))), ne=light(at(q+ivec2(1,-1)));
    float sw=light(at(q+ivec2(-1,1))), se=light(at(q+ivec2(1,1)));
    // Which way the edge runs: along the rows (the light changes down the columns) or along the columns.
    float rows=abs(nw+sw-2.0*w)+2.0*abs(n+s-2.0*m)+abs(ne+se-2.0*e);
    float cols=abs(nw+ne-2.0*n)+2.0*abs(w+e-2.0*m)+abs(sw+se-2.0*s);
    bool level=rows>=cols;
    float a=level?n:w, b=level?s:e;           // the two neighbours across the edge
    float ga=abs(a-m), gb=abs(b-m);
    bool first=ga>=gb;                         // the edge lies between this pixel and the first of them
    ivec2 across=level?ivec2(0,first?-1:1):ivec2(first?-1:1,0);
    ivec2 along=level?ivec2(1,0):ivec2(0,1);
    vec3 beyond=level?(first?cn:cs):(first?cw:ce);
    float mean=0.5*(m+(first?a:b));            // the light on the edge
    float limit=0.25*max(ga,gb);
    // Along the edge, both ways, to where the two pixels across it stop standing one on each side: the step's ends.
    float endBack=0.0, endOn=0.0;
    int back=0, on=0;
    bool backDone=false, onDone=false;
    for(int i=0;i<10;i++){
        int stride=i<5?1:(i<8?2:4);
        if(!backDone){
            back+=stride;
            ivec2 t=q-along*back;
            endBack=0.5*(light(at(t))+light(at(t+across)))-mean;
            backDone=abs(endBack)>=limit;
        }
        if(!onDone){
            on+=stride;
            ivec2 t=q+along*on;
            endOn=0.5*(light(at(t))+light(at(t+across)))-mean;
            onDone=abs(endOn)>=limit;
        }
        if(backDone&&onDone) break;
    }
    // The nearer end says how much of this pixel the true edge leaves on the other side: half of it at the end, none
    // by the middle of the step; and only at the end where the edge crosses to this pixel's side.
    bool nearBack=back<=on;
    float nearEnd=nearBack?endBack:endOn;
    bool nearDone=nearBack?backDone:onDone;
    float span=float(back+on-1);
    float cover=0.5-(float(nearBack?back:on)-0.5)/span;
    bool crosses=(nearEnd<0.0)!=(m<mean);
    float blend=nearDone&&crosses?max(cover,0.0):0.0;
    // A pixel alone among its neighbours (thin lines, sparkles): some of it spread over them.
    float around=(2.0*(n+s+w+e)+nw+ne+sw+se)/12.0;
    float lone=clamp(abs(around-m)/range,0.0,1.0);
    lone=lone*lone*(3.0-2.0*lone);
    blend=max(blend,lone*lone*p.effect.y);
    color.rgb=mix(here.rgb,beyond,blend*p.effect.x);
}
)";
