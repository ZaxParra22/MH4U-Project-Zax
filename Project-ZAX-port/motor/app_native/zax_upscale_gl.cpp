// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
// Motor Zax: the sharp scaling's GL ES 3.1 part (zax_upscale_gl.h). The steps are AMD FidelityFX Super Resolution 1.0's
// (EASU and RCAS, MIT), their numbers as AMD gives them; the code is the Motor Zax's own.
#include "zax_upscale_gl.h"

#include "zax_gl_kit.h"

#include <EGL/egl.h>

#include <cmath>
#include <cstdio>
#include <cstring>

namespace zax_upscale {
namespace {

PFNGLGENSAMPLERSPROC zGenSamplers;
PFNGLDELETESAMPLERSPROC zDeleteSamplers;
PFNGLBINDSAMPLERPROC zBindSampler;
PFNGLSAMPLERPARAMETERIPROC zSamplerParameteri;

template <typename F>
bool Find(F& f, const char* name) {
    f = reinterpret_cast<F>(eglGetProcAddress(name));
    return f != nullptr;
}

constexpr const char* kWhole =
    "#version 310 es\n"
    "void main() { gl_Position = vec4(gl_VertexID == 1 ? 3.0 : -1.0, gl_VertexID == 2 ? 3.0 : -1.0, 0.0, 1.0); }\n";

// EASU. For an output pixel: where it falls in the picture (pp), the texel f at or before it and its 12 neighbours
//      b c
//    e f g h
//    i j k l
//      n o
// read as four gathers a colour (each gather the 2x2 texels round a corner: b c above; i j f e; k l h g; n o below).
// From their luma (times two: b/2 + (r/2 + g)) the edge's direction and how much of an edge there is (bilinear over the
// four 2x2 groups round the point); then the 12 taps weighted by a lanczos-2 like window stretched along the edge, and
// the result held within the four nearest texels' colours (no ringing).
constexpr const char* kEasu =
    "#version 310 es\n"
    "precision mediump float;\n"
    "precision highp int;\n"
    "uniform mediump sampler2D src;\n"
    "uniform highp vec4 c0;  // the picture's size over the output's (xy), half of it less a half (zw)\n"
    "uniform highp vec4 c1;  // 1 / the picture's size (xy)\n"
    "out mediump vec4 o;\n"
    "mediump vec4 luma(mediump vec4 r, mediump vec4 g, mediump vec4 b) { return b * 0.5 + (r * 0.5 + g); }\n"
    "void edge(inout highp vec2 dir, inout highp float len, highp float w, highp float la, highp float lb,\n"
    "          highp float lc, highp float ld, highp float le) {\n"
    "  highp float dc = ld - lc, cb = lc - lb, ec = le - lc, ca = lc - la;\n"
    "  highp float dx = ld - lb, dy = le - la;\n"
    "  dir += vec2(dx, dy) * w;\n"
    "  highp float lx = clamp(abs(dx) / max(max(abs(dc), abs(cb)), 1e-5), 0.0, 1.0);\n"
    "  highp float ly = clamp(abs(dy) / max(max(abs(ec), abs(ca)), 1e-5), 0.0, 1.0);\n"
    "  len += (lx * lx + ly * ly) * w;\n"
    "}\n"
    "void tap(inout mediump vec3 ac, inout mediump float aw, mediump vec2 off, mediump vec2 dir, mediump vec2 l2,\n"
    "         mediump float lob, mediump float clp, mediump vec3 c) {\n"
    "  mediump vec2 v = vec2(off.x * dir.x + off.y * dir.y, off.y * dir.x - off.x * dir.y) * l2;\n"
    "  mediump float d2 = min(dot(v, v), clp);\n"
    "  mediump float wb = 0.4 * d2 - 1.0, wa = lob * d2 - 1.0;\n"
    "  wb *= wb;\n"
    "  wa *= wa;\n"
    "  mediump float w = (1.5625 * wb - 0.5625) * wa;\n"
    "  ac += c * w;\n"
    "  aw += w;\n"
    "}\n"
    "void main() {\n"
    "  highp vec2 pp = floor(gl_FragCoord.xy) * c0.xy + c0.zw;\n"
    "  highp vec2 fp = floor(pp);\n"
    "  highp vec2 f = pp - fp;\n"
    "  highp vec2 p0 = (fp + vec2(1.0, -1.0)) * c1.xy, p1 = p0 + vec2(-1.0, 2.0) * c1.xy;\n"
    "  highp vec2 p2 = p0 + vec2(1.0, 2.0) * c1.xy, p3 = p0 + vec2(0.0, 4.0) * c1.xy;\n"
    "  mediump vec4 bcR = textureGather(src, p0, 0), bcG = textureGather(src, p0, 1), bcB = textureGather(src, p0, 2);\n"
    "  mediump vec4 ijR = textureGather(src, p1, 0), ijG = textureGather(src, p1, 1), ijB = textureGather(src, p1, 2);\n"
    "  mediump vec4 klR = textureGather(src, p2, 0), klG = textureGather(src, p2, 1), klB = textureGather(src, p2, 2);\n"
    "  mediump vec4 noR = textureGather(src, p3, 0), noG = textureGather(src, p3, 1), noB = textureGather(src, p3, 2);\n"
    "  highp vec4 bcL = luma(bcR, bcG, bcB), ijL = luma(ijR, ijG, ijB), klL = luma(klR, klG, klB), noL = luma(noR, noG, noB);\n"
    "  // (b c from the first; i j f e; k l h g; and o n from the last's z w)\n"
    "  highp vec2 dir = vec2(0.0);\n"
    "  highp float len = 0.0;\n"
    "  edge(dir, len, (1.0 - f.x) * (1.0 - f.y), bcL.x, ijL.w, ijL.z, klL.w, ijL.y);\n"
    "  edge(dir, len, f.x * (1.0 - f.y), bcL.y, ijL.z, klL.w, klL.z, klL.x);\n"
    "  edge(dir, len, (1.0 - f.x) * f.y, ijL.z, ijL.x, ijL.y, klL.x, noL.w);\n"
    "  edge(dir, len, f.x * f.y, klL.w, ijL.y, klL.x, klL.y, noL.z);\n"
    "  highp float dd = dot(dir, dir);\n"
    "  bool flat_ = dd < 1.0 / 32768.0;\n"
    "  dir = flat_ ? vec2(1.0, dir.y) : dir * inversesqrt(dd);\n"
    "  len = 0.25 * len * len;\n"
    "  highp float stretch = dot(dir, dir) / max(abs(dir.x), abs(dir.y));\n"
    "  mediump vec2 l2 = vec2(1.0 + (stretch - 1.0) * len, 1.0 - 0.5 * len);\n"
    "  mediump float lob = 0.5 - 0.29 * len;\n"
    "  mediump float clp = 1.0 / lob;\n"
    "  mediump vec3 cf = vec3(ijR.z, ijG.z, ijB.z), cg = vec3(klR.w, klG.w, klB.w);\n"
    "  mediump vec3 cj = vec3(ijR.y, ijG.y, ijB.y), ck = vec3(klR.x, klG.x, klB.x);\n"
    "  mediump vec3 lo = min(min(cf, cg), min(cj, ck)), hi = max(max(cf, cg), max(cj, ck));\n"
    "  mediump vec3 ac = vec3(0.0);\n"
    "  mediump float aw = 0.0;\n"
    "  mediump vec2 fm = vec2(f), dm = vec2(dir);\n"
    "  tap(ac, aw, vec2(0.0, -1.0) - fm, dm, l2, lob, clp, vec3(bcR.x, bcG.x, bcB.x));\n"
    "  tap(ac, aw, vec2(1.0, -1.0) - fm, dm, l2, lob, clp, vec3(bcR.y, bcG.y, bcB.y));\n"
    "  tap(ac, aw, vec2(-1.0, 1.0) - fm, dm, l2, lob, clp, vec3(ijR.x, ijG.x, ijB.x));\n"
    "  tap(ac, aw, vec2(0.0, 1.0) - fm, dm, l2, lob, clp, cj);\n"
    "  tap(ac, aw, vec2(0.0, 0.0) - fm, dm, l2, lob, clp, cf);\n"
    "  tap(ac, aw, vec2(-1.0, 0.0) - fm, dm, l2, lob, clp, vec3(ijR.w, ijG.w, ijB.w));\n"
    "  tap(ac, aw, vec2(1.0, 1.0) - fm, dm, l2, lob, clp, ck);\n"
    "  tap(ac, aw, vec2(2.0, 1.0) - fm, dm, l2, lob, clp, vec3(klR.y, klG.y, klB.y));\n"
    "  tap(ac, aw, vec2(2.0, 0.0) - fm, dm, l2, lob, clp, vec3(klR.z, klG.z, klB.z));\n"
    "  tap(ac, aw, vec2(1.0, 0.0) - fm, dm, l2, lob, clp, cg);\n"
    "  tap(ac, aw, vec2(1.0, 2.0) - fm, dm, l2, lob, clp, vec3(noR.z, noG.z, noB.z));\n"
    "  tap(ac, aw, vec2(0.0, 2.0) - fm, dm, l2, lob, clp, vec3(noR.w, noG.w, noB.w));\n"
    "  o = vec4(min(hi, max(lo, ac / aw)), 1.0);\n"
    "}\n";

// RCAS: each pixel against its four neighbours (above, left, right, below): the most sharpening that keeps it within
// what they span (no clipping), times the sharpness; a negative lobe of the cross, normalised
constexpr const char* kRcas =
    "#version 310 es\n"
    "precision mediump float;\n"
    "precision highp int;\n"
    "uniform mediump sampler2D src;\n"
    "uniform highp vec4 rc;  // the sharpness (x: 2 to the minus stops), 1 to turn the rows for a window (y), the\n"
    "                        // output's corner in its framebuffer (zw)\n"
    "out mediump vec4 o;\n"
    "void main() {\n"
    "  ivec2 size = textureSize(src, 0), m = size - 1;\n"
    "  ivec2 p = ivec2(gl_FragCoord.xy - rc.zw);\n"
    "  if (rc.y > 0.5) p.y = m.y - p.y;\n"
    "  mediump vec3 b = texelFetch(src, clamp(p + ivec2(0, -1), ivec2(0), m), 0).rgb;\n"
    "  mediump vec3 d = texelFetch(src, clamp(p + ivec2(-1, 0), ivec2(0), m), 0).rgb;\n"
    "  mediump vec3 e = texelFetch(src, clamp(p, ivec2(0), m), 0).rgb;\n"
    "  mediump vec3 f = texelFetch(src, clamp(p + ivec2(1, 0), ivec2(0), m), 0).rgb;\n"
    "  mediump vec3 h = texelFetch(src, clamp(p + ivec2(0, 1), ivec2(0), m), 0).rgb;\n"
    "  mediump vec3 lo = min(min(b, d), min(f, h)), hi = max(max(b, d), max(f, h));\n"
    "  mediump vec3 from_lo = min(lo, e) / max(4.0 * hi, vec3(1.0 / 256.0));\n"
    "  mediump vec3 from_hi = (1.0 - max(hi, e)) / min(4.0 * lo - 4.0, vec3(-1.0 / 256.0));\n"
    "  mediump vec3 lobes = max(-from_lo, from_hi);\n"
    "  mediump float lobe = max(-0.1875, min(max(lobes.r, max(lobes.g, lobes.b)), 0.0)) * rc.x;\n"
    "  o = vec4((lobe * (b + d + f + h) + e) / (4.0 * lobe + 1.0), 1.0);\n"
    "}\n";

// (0.2.0-beta, Zax: «nativamente mejorar la resolución en x0.5 x1 x2 x3… nada de opciones de pulido o suavizado») The
// top screen's own reconstruction, on whenever the picture is shown larger than it is drawn: GL ES 3.0, so every phone
// that runs the game has it. Two passes:
//   1. at the picture's size, the shape of what is round each corner of its texels: the structure tensor of the luma
//      over the 4x4 texels round it (the 3x3 cells' differences, weighed 1 2 1), kept as its doubled-angle vector over
//      its energy (its length the coherence: 1 a clean edge, 0 none or a corner) and the energy's root (how much edge);
//   2. at the window's size, each pixel from the picture with the GPU's own bilinear taps: where there is an edge, taps
//      along it (as far as its steps are long: a shallow edge's steps are long) and two across it, the transition made
//      as steep as the picture allows, and the result kept within the colours of the four texels round the point (no
//      halo, no streak at a corner); elsewhere the one bilinear tap of before (so flat parts cost what they cost).
// The steps of a low resolution become the straight or curved edge they stand for, without blurring the picture.
constexpr const char* kWhole300 =
    "#version 300 es\n"
    "void main() { gl_Position = vec4(gl_VertexID == 1 ? 3.0 : -1.0, gl_VertexID == 2 ? 3.0 : -1.0, 0.0, 1.0); }\n";
constexpr const char* kShape =
    "#version 300 es\n"
    "precision highp float;\n"
    "precision highp int;\n"
    "uniform highp sampler2D src;\n"
    "out highp vec4 o;\n"
    "float l[16];\n"
    "void main() {\n"
    "  ivec2 m = textureSize(src, 0) - 1;\n"
    "  ivec2 b = ivec2(gl_FragCoord.xy) - 1;  // the 4x4 block round the texels' corner this pixel stands for\n"
    "  for (int y = 0; y < 4; ++y)\n"
    "    for (int x = 0; x < 4; ++x)\n"
    "      l[y * 4 + x] = dot(texelFetch(src, clamp(b + ivec2(x, y), ivec2(0), m), 0).rgb, vec3(0.299, 0.587, 0.114));\n"
    "  float jxx = 0.0, jyy = 0.0, jxy = 0.0;\n"
    "  for (int y = 0; y < 3; ++y)\n"
    "    for (int x = 0; x < 3; ++x) {\n"
    "      float a = l[y * 4 + x], c = l[y * 4 + x + 1], d = l[y * 4 + x + 4], e = l[y * 4 + x + 5];\n"
    "      float gx = 0.5 * ((c + e) - (a + d)), gy = 0.5 * ((d + e) - (a + c));\n"
    "      float w = (x == 1 ? 2.0 : 1.0) * (y == 1 ? 2.0 : 1.0);\n"
    "      jxx += w * gx * gx;\n"
    "      jyy += w * gy * gy;\n"
    "      jxy += w * gx * gy;\n"
    "    }\n"
    "  float tr = (jxx + jyy) * (1.0 / 16.0);\n"
    "  vec2 v = vec2(jxx - jyy, 2.0 * jxy) * (1.0 / 16.0) / (tr + 1e-5);\n"
    "  o = vec4(v * 0.5 + 0.5, clamp(sqrt(tr) * 2.0, 0.0, 1.0), 1.0);\n"
    "}\n";
constexpr const char* kRebuild =
    "#version 300 es\n"
    "precision highp float;\n"
    "precision highp int;\n"
    "uniform highp sampler2D src;  // the picture (bilinear)\n"
    "uniform highp sampler2D ana;  // its shape (bilinear)\n"
    "uniform highp vec4 at;    // the output's corner in its framebuffer (xy), its height (z), 1 to turn its rows (w)\n"
    "uniform highp vec4 size;  // the picture's size over the output's (xy), 1 / the picture's size (zw)\n"
    "uniform highp vec4 par;   // how steep the edges are made (x)\n"
    "out highp vec4 o;\n"
    "vec3 B(vec2 p) { return texture(src, p * size.zw).rgb; }\n"
    "void main() {\n"
    "  vec2 q = gl_FragCoord.xy - at.xy;\n"
    "  if (at.w > 0.5) q.y = at.z - q.y;\n"
    "  vec2 p = q * size.xy;  // in texels, their centres at .5\n"
    "  vec3 c0 = B(p);\n"
    "  vec4 a = texture(ana, (p - 0.5) * size.zw);\n"
    "  vec2 v = a.rg * 2.0 - 1.0;\n"
    "  float coh = length(v);\n"
    "  float beta = smoothstep(0.03, 0.10, a.b) * smoothstep(0.15, 0.5, coh);\n"
    "  if (beta < 1.0 / 256.0) {\n"
    "    o = vec4(c0, 1.0);\n"
    "    return;\n"
    "  }\n"
    "  vec2 g = vec2(coh + v.x, v.y);  // across the edge: the half angle of the doubled one\n"
    "  float n = length(g);\n"
    "  g = n > 1e-4 ? g / n : vec2(0.0, 1.0);\n"
    "  vec2 e = vec2(-g.y, g.x);\n"
    "  float r = clamp(0.5 / max(min(abs(e.x), abs(e.y)), 0.12), 0.6, 2.0);\n"
    "  vec3 along = (0.3 * c0 + B(p + 0.5 * r * e) + B(p - 0.5 * r * e) + 0.75 * (B(p + r * e) + B(p - r * e))) / 3.8;\n"
    "  vec3 c = mix(c0, along, beta);\n"
    "  vec3 sp = B(p + 0.5 * g), sm = B(p - 0.5 * g);\n"
    "  c = clamp(c + par.x * beta * (c - 0.5 * (sp + sm)), min(min(sp, sm), c), max(max(sp, sm), c));\n"
    "  ivec2 m = textureSize(src, 0) - 1, i0 = ivec2(floor(p - 0.5));\n"
    "  vec3 t0 = texelFetch(src, clamp(i0, ivec2(0), m), 0).rgb;\n"
    "  vec3 t1 = texelFetch(src, clamp(i0 + ivec2(1, 0), ivec2(0), m), 0).rgb;\n"
    "  vec3 t2 = texelFetch(src, clamp(i0 + ivec2(0, 1), ivec2(0), m), 0).rgb;\n"
    "  vec3 t3 = texelFetch(src, clamp(i0 + ivec2(1, 1), ivec2(0), m), 0).rgb;\n"
    "  o = vec4(clamp(c, min(min(t0, t1), min(t2, t3)), max(max(t0, t1), max(t2, t3))), 1.0);\n"
    "}\n";

unsigned Program(const char* frag, const char* name, char* why, int why_size) {
    static const char* const kSource[] = {"src"};
    return zax_gl::Build(kWhole, frag, name, kSource, 1, why, why_size);
}

}  // namespace

bool Core::Init(char* why, int why_size) {
    if (ready_) return true;
    if (zax_gl::Version() < 31) {
        const char* has = reinterpret_cast<const char*>(glGetString(GL_VERSION));
        std::snprintf(why, why_size, "it needs OpenGL ES 3.1 (this context: %s)", has != nullptr ? has : "?");
        return false;
    }
    if (!Find(zGenSamplers, "glGenSamplers") || !Find(zDeleteSamplers, "glDeleteSamplers") ||
        !Find(zBindSampler, "glBindSampler") || !Find(zSamplerParameteri, "glSamplerParameteri")) {
        std::snprintf(why, why_size, "the GL ES 3 calls are missing");
        return false;
    }
    easu_ = Program(kEasu, "scaling", why, why_size);
    rcas_ = easu_ ? Program(kRcas, "sharpening", why, why_size) : 0;
    if (!easu_ || !rcas_) {
        Release();
        return false;
    }
    easu_c0_ = glGetUniformLocation(easu_, "c0"), easu_c1_ = glGetUniformLocation(easu_, "c1");
    rcas_rc_ = glGetUniformLocation(rcas_, "rc");
    glGenFramebuffers(1, &fbo_);
    zGenSamplers(1, &sampler_);
    zSamplerParameteri(sampler_, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
    zSamplerParameteri(sampler_, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
    zSamplerParameteri(sampler_, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
    zSamplerParameteri(sampler_, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
    ready_ = true;
    return true;
}

void Core::Scale(unsigned src, int sw, int sh, unsigned dst, int dw, int dh) {
    glBindFramebuffer(GL_FRAMEBUFFER, fbo_);
    glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, dst, 0);
    glViewport(0, 0, dw, dh);
    glUseProgram(easu_);
    const float sx = static_cast<float>(sw) / dw, sy = static_cast<float>(sh) / dh;
    glUniform4f(easu_c0_, sx, sy, 0.5f * sx - 0.5f, 0.5f * sy - 0.5f);
    glUniform4f(easu_c1_, 1.0f / sw, 1.0f / sh, 0, 0);
    glActiveTexture(GL_TEXTURE0);
    glBindTexture(GL_TEXTURE_2D, src);
    zBindSampler(0, sampler_);
    glDrawArrays(GL_TRIANGLES, 0, 3);
    zBindSampler(0, 0);
}

void Core::Sharpen(unsigned src, int w, int h, float sharpness, unsigned fbo, int x, int y, bool to_window) {
    glBindFramebuffer(GL_FRAMEBUFFER, fbo);
    glViewport(x, y, w, h);
    glUseProgram(rcas_);
    // (AMD's: the stops below full sharpness are 2 - 2 x sharpness; the lobe's weight 2 to the minus that)
    const float s = sharpness < 0 ? 0 : sharpness > 1 ? 1 : sharpness;
    glUniform4f(rcas_rc_, std::exp2(-(2.0f - 2.0f * s)), to_window ? 1.0f : 0.0f, static_cast<float>(x), static_cast<float>(y));
    glActiveTexture(GL_TEXTURE0);
    glBindTexture(GL_TEXTURE_2D, src);
    zBindSampler(0, sampler_);
    glDrawArrays(GL_TRIANGLES, 0, 3);
    zBindSampler(0, 0);
}

void Core::Release() {
    if (easu_) glDeleteProgram(easu_);
    if (rcas_) glDeleteProgram(rcas_);
    if (fbo_) glDeleteFramebuffers(1, &fbo_);
    if (sampler_ && zDeleteSamplers) zDeleteSamplers(1, &sampler_);
    Forget();
}

void Core::Forget() { *this = Core{}; }

bool Reconstruct::Init(char* why, int why_size) {
    if (ready_) return true;
    if (zax_gl::Version() < 30) {
        const char* has = reinterpret_cast<const char*>(glGetString(GL_VERSION));
        std::snprintf(why, why_size, "it needs OpenGL ES 3.0 (this context: %s)", has != nullptr ? has : "?");
        return false;
    }
    if (!Find(zGenSamplers, "glGenSamplers") || !Find(zDeleteSamplers, "glDeleteSamplers") ||
        !Find(zBindSampler, "glBindSampler") || !Find(zSamplerParameteri, "glSamplerParameteri")) {
        std::snprintf(why, why_size, "the GL ES 3 calls are missing");
        return false;
    }
    static const char* const kOne[] = {"src"};
    static const char* const kTwo[] = {"src", "ana"};
    shape_ = zax_gl::Build(kWhole300, kShape, "shape", kOne, 1, why, why_size);
    rebuild_ = shape_ ? zax_gl::Build(kWhole300, kRebuild, "reconstruction", kTwo, 2, why, why_size) : 0;
    if (!shape_ || !rebuild_) {
        Release();
        return false;
    }
    at_ = glGetUniformLocation(rebuild_, "at"), size_ = glGetUniformLocation(rebuild_, "size");
    par_ = glGetUniformLocation(rebuild_, "par");
    glGenFramebuffers(1, &fbo_);
    zGenSamplers(1, &linear_);
    zSamplerParameteri(linear_, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
    zSamplerParameteri(linear_, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
    zSamplerParameteri(linear_, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
    zSamplerParameteri(linear_, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
    ready_ = true;
    return true;
}

bool Reconstruct::Sized(unsigned& tex, int& w, int& h, int want_w, int want_h) {
    if (tex && w == want_w && h == want_h) return true;
    if (tex) glDeleteTextures(1, &tex);
    glGenTextures(1, &tex);
    glBindTexture(GL_TEXTURE_2D, tex);
    glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, want_w, want_h, 0, GL_RGBA, GL_UNSIGNED_BYTE, nullptr);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
    w = want_w, h = want_h;
    if (glGetError() != GL_NO_ERROR) {
        glDeleteTextures(1, &tex);
        tex = 0, w = h = 0;
        return false;
    }
    return true;
}

bool Reconstruct::Shape(unsigned src, int sw, int sh, int slot) {
    slot = slot != 0 ? 1 : 0;
    if (!Sized(shape_tex_[slot], shape_w_[slot], shape_h_[slot], sw, sh)) return false;
    glBindFramebuffer(GL_FRAMEBUFFER, fbo_);
    glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, shape_tex_[slot], 0);
    if (glCheckFramebufferStatus(GL_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE) return false;
    glViewport(0, 0, sw, sh);
    glUseProgram(shape_);
    glActiveTexture(GL_TEXTURE0);
    glBindTexture(GL_TEXTURE_2D, src);
    zBindSampler(0, linear_);
    glDrawArrays(GL_TRIANGLES, 0, 3);
    zBindSampler(0, 0);
    return true;
}

void Reconstruct::Draw(unsigned src, int sw, int sh, int dw, int dh, float steep, unsigned fbo, int x, int y, bool to_window,
                       int slot) {
    slot = slot != 0 ? 1 : 0;
    glBindFramebuffer(GL_FRAMEBUFFER, fbo);
    glViewport(x, y, dw, dh);
    glUseProgram(rebuild_);
    glUniform4f(at_, static_cast<float>(x), static_cast<float>(y), static_cast<float>(dh), to_window ? 1.0f : 0.0f);
    glUniform4f(size_, static_cast<float>(sw) / dw, static_cast<float>(sh) / dh, 1.0f / sw, 1.0f / sh);
    glUniform4f(par_, steep, 0, 0, 0);
    glActiveTexture(GL_TEXTURE1);
    glBindTexture(GL_TEXTURE_2D, shape_tex_[slot]);
    zBindSampler(1, linear_);
    glActiveTexture(GL_TEXTURE0);
    glBindTexture(GL_TEXTURE_2D, src);
    zBindSampler(0, linear_);
    glDrawArrays(GL_TRIANGLES, 0, 3);
    zBindSampler(0, 0);
    zBindSampler(1, 0);
}

unsigned Reconstruct::Twice(unsigned src, int sw, int sh) {
    if (!Shape(src, sw, sh, 0) || !Sized(mid_tex_, mid_w_, mid_h_, 2 * sw, 2 * sh)) return 0;
    glBindFramebuffer(GL_FRAMEBUFFER, fbo_);
    glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, mid_tex_, 0);
    if (glCheckFramebufferStatus(GL_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE) return 0;
    Draw(src, sw, sh, 2 * sw, 2 * sh, 0.75f, fbo_, 0, 0, false, 0);  // (twice: the steepness of a texel shown 2 pixels wide)
    return mid_tex_;
}

void Reconstruct::Release() {
    if (shape_) glDeleteProgram(shape_);
    if (rebuild_) glDeleteProgram(rebuild_);
    if (fbo_) glDeleteFramebuffers(1, &fbo_);
    for (unsigned& t : shape_tex_)
        if (t) glDeleteTextures(1, &t);
    if (mid_tex_) glDeleteTextures(1, &mid_tex_);
    if (linear_ && zDeleteSamplers) zDeleteSamplers(1, &linear_);
    Forget();
}

void Reconstruct::Forget() { *this = Reconstruct{}; }

}  // namespace zax_upscale
