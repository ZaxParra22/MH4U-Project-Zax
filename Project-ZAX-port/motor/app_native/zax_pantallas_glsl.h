// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
// MH4U-Project Zax (Zax, 0.4.73): the GLSL ES 1.00 of the screens' programs (zax_pantallas.cpp), apart from the GL that
// makes them so that a test can build the same sources (tests-cpp/zax_pantallas_prueba.cpp runs them on Mesa and checks
// them against the programs before 0.4.73). One source a kind, its variants by #define: ZAX_SAMPLER (sampler2D or samplerExternalOES),
// ZAX_PS1 (0, 1 the sharp or smooth scaling, 2 the PS1 look), ZAX_FILTRO (the player's colour), ZAX_PROMEDIO (the
// averaged texels of a picture larger than its place: a render target's, not with the PS1 look).
#pragma once

#include <string>

namespace zax_glsl {

constexpr const char* kVertice = R"(attribute vec2 a_esquina;
uniform vec4 u_rect;  // the quad's corners in clip space: x0, y0, x1, y1
uniform vec4 u_uv;    // the texture's coordinates at them (the programs that sample SDL's textures)
varying vec2 v_uv;
void main() {
    gl_Position = vec4(mix(u_rect.x, u_rect.z, a_esquina.x), mix(u_rect.y, u_rect.w, a_esquina.y), 0.0, 1.0);
    v_uv = vec2(mix(u_uv.x, u_uv.z, a_esquina.x), mix(u_uv.y, u_uv.w, a_esquina.y));
}
)";

// What every fragment program may use; each function is only compiled in where its #if says
constexpr const char* kComun = R"(uniform ZAX_SAMPLER u_textura;
uniform float u_alfa;
varying vec2 v_uv;

#ifdef ZAX_FILTRO
// the player's colour (zax_color.h): the gamma first, then each output channel as one row (three weights and, in .w, what
// it adds), kept between black and white
uniform vec4 u_f0, u_f1, u_f2;
uniform float u_fg;
vec3 Filtro(vec3 c) {
    vec4 lineal = vec4(pow(max(c, 0.0), vec3(u_fg)), 1.0);
    vec3 salida = vec3(dot(lineal, u_f0), dot(lineal, u_f1), dot(lineal, u_f2));
    return clamp(salida, vec3(0.0), vec3(1.0));
}
#endif

#if ZAX_PS1 == 1
// sharp pixels: a coordinate in texels moved so that one bilinear sample gives the nearest texel's colour, but for the
// window's last pixel before the next texel (s: the window's pixels a texel), as much as u_nitidez says
uniform float u_nitidez;
float nitidez = 1.0;  // (less where the smooth scaling takes over)
float Nitido(float x, float s) {
    float k = max(s, 1.0), i = floor(x), f = x - i - 0.5, r = 0.5 - 0.5 / k;
    return mix(x, i + 0.5 + (f - clamp(f, -r, r)) * k, u_nitidez * nitidez);
}
// (0.4.43, Zax: «que la resolución más baja no sea pixeleada») where a texel covers many of the window's pixels, Catmull-
// Rom instead (smooth and still crisp): none up to 2.5 pixels a texel, all of it from 3.5; only with the smooth scaling on
float Suavidad(float k) {
    return u_nitidez < 0.995 ? clamp(k - 2.5, 0.0, 1.0) : 0.0;
}
vec3 Toma(vec2 p);
vec3 CatmullRom(vec2 p) {  // (nine bilinear taps; Toma: one bilinear sample at a place in texels)
    vec2 s = p - 0.5, i = floor(s), f = s - i;
    vec2 w0 = f * (-0.5 + f * (1.0 - 0.5 * f)), w1 = 1.0 + f * f * (-2.5 + 1.5 * f);
    vec2 w2 = f * (0.5 + f * (2.0 - 1.5 * f)), w3 = f * f * (-0.5 + 0.5 * f);
    vec2 w12 = w1 + w2, c0 = i - 0.5, c12 = i + 0.5 + w2 / w12, c3 = i + 2.5;
    vec3 r = (Toma(vec2(c0.x, c0.y)) * w0.x + Toma(vec2(c12.x, c0.y)) * w12.x + Toma(vec2(c3.x, c0.y)) * w3.x) * w0.y +
             (Toma(vec2(c0.x, c12.y)) * w0.x + Toma(vec2(c12.x, c12.y)) * w12.x + Toma(vec2(c3.x, c12.y)) * w3.x) * w12.y +
             (Toma(vec2(c0.x, c3.y)) * w0.x + Toma(vec2(c12.x, c3.y)) * w12.x + Toma(vec2(c3.x, c3.y)) * w3.x) * w3.y;
    return clamp(r, 0.0, 1.0);
}
#endif

#if ZAX_PS1 == 2
// the PS1 look (the MHGU port's amounts): its colours (saturation x1.35 round Rec. 601 luma, contrast x1.15 round 0.5),
// cut to 5 bits a channel through the 4x4 ordered dither by the cell (one 3DS pixel), and scanlines between the cells'
// rows, 18 % darker at most, a quarter less of it every other picture (the flicker)
uniform float u_ps1f;
float Bayer2(vec2 a) { return 2.0 * a.x + 3.0 * a.y - 4.0 * a.x * a.y; }  // (0 2 / 3 1)
vec3 Ps1(vec3 c, vec2 celda) {
    float l = dot(c, vec3(0.299, 0.587, 0.114));
    c = clamp(mix(vec3(l), c, 1.35), 0.0, 1.0);
    c = clamp((c - 0.5) * 1.15 + 0.5, 0.0, 1.0);
    vec2 p = mod(floor(celda), 4.0);
    float umbral = (4.0 * Bayer2(mod(p, 2.0)) + Bayer2(floor(p * 0.5)) + 0.5) / 16.0;
    vec3 o = floor(c * 31.0 + umbral) / 31.0;
    float linea = 0.5 + 0.5 * cos(6.2831853 * fract(celda.y));
    return o * (1.0 - 0.18 * (1.0 - 0.25 * u_ps1f) * linea);
}
#endif
)";

// A render target's picture, turned upright where it's drawn. Each fragment works out the upright picture's coordinates
// of its centre (as SDL_RenderTexture would), and reads the target where the console's display transfer and display
// would have put that point: a turn and a flip that take texel centres to texel centres, so one bilinear sample of the
// target is the bilinear sample of the upright picture. Only the top rows (v < N + 1/2: the display's one-pixel shift
// moves the first column's top pixel to the next framebuffer row, and puts black past the last one) and a picture whose
// colours are cut to the framebuffer's depths take their texels one by one.
constexpr const char* kDestino = R"(uniform vec4 u_afin;   // upright u = x * u_afin.x + u_afin.y, v = y * u_afin.z + u_afin.w (y down)
uniform vec2 u_yinv;   // y down = gl_FragCoord.y * u_yinv.x + u_yinv.y
uniform vec4 u_tam;    // the upright picture's width and height, the target's
uniform vec2 u_inv;    // 1 / the target's width and height
uniform vec4 u_forma;  // N (the scale), a framebuffer row's pixels at N x, its rows at N x, the target row of input row 0
uniform float u_volteo;  // the transfer flipped its input
uniform vec2 u_corte;  // the colours cut: x to the target's depths, y to any (the framebuffer's)
uniform vec3 u_e_sube, u_e_baja, u_e_resto;  // 2^(8 - b), 2^(b - 8), 2^(8 - 2b) of each of the target's depths
uniform vec3 u_s_sube, u_s_baja, u_s_resto;  // the same of the framebuffer's

// a colour as the console holds it: cut to the target's bits, then the framebuffer's, each widened back by repeating them
vec3 Profundidad(vec3 c) {
    if (u_corte.y < 0.5) return c;
    vec3 v = floor(c * 255.0 + 0.5);
    if (u_corte.x > 0.5) {
        vec3 q = floor(v * u_e_baja);
        v = q * u_e_sube + floor(q * u_e_resto);
    }
    vec3 q = floor(v * u_s_baja);
    return (q * u_s_sube + floor(q * u_s_resto)) * (1.0 / 255.0);
}
// the upright picture's texel o (whole numbers), anywhere: the top rows shifted as the display shifts them
vec3 Pixel(vec2 o) {
    float n = u_forma.x;
    float arriba = o.y < n ? 1.0 : 0.0;
    float fila = o.x + arriba;
    if (fila >= u_forma.z) return vec3(0.0);
    float col = u_forma.y + n - 1.0 - o.y - arriba * u_forma.y;
    float r = u_volteo > 0.5 ? u_forma.z - 1.0 - fila : fila;
    return Profundidad(texture2D(u_textura, vec2(col + 0.5, u_forma.w - r + 0.5) * u_inv).rgb);
}
// one bilinear sample of the target at the upright place p (texel centres at .5)
vec3 Una(vec2 p) {
    float x = u_forma.y + u_forma.x - p.y;
    float y = u_volteo > 0.5 ? u_forma.w - u_forma.z + 1.0 + p.x : u_forma.w + 1.0 - p.x;
    return texture2D(u_textura, vec2(x, y) * u_inv).rgb;
}
// the four texels round p one by one, cut, and weighed as GL_LINEAR would (those of weight 0 left out)
vec3 Cuatro(vec2 p) {
    vec2 q = p - 0.5, i = floor(q), f = q - i;
    vec2 t = vec2(u_forma.y + u_forma.x - 0.5 - i.y, u_volteo > 0.5 ? u_forma.w - u_forma.z + 1.5 + i.x : u_forma.w + 0.5 - i.x);
    vec2 dx = vec2(0.0, i.x + 1.0 < u_tam.x ? (u_volteo > 0.5 ? 1.0 : -1.0) : 0.0);
    vec2 dy = vec2(i.y + 1.0 < u_tam.y ? -1.0 : 0.0, 0.0);
    vec3 c = Profundidad(texture2D(u_textura, t * u_inv).rgb);
    if (f.x > 0.0) c = mix(c, Profundidad(texture2D(u_textura, (t + dx) * u_inv).rgb), f.x);
    if (f.y > 0.0) {
        vec3 d = Profundidad(texture2D(u_textura, (t + dy) * u_inv).rgb);
        if (f.x > 0.0) d = mix(d, Profundidad(texture2D(u_textura, (t + dx + dy) * u_inv).rgb), f.x);
        c = mix(c, d, f.y);
    }
    return c;
}
// the same with Pixel, for the top rows
vec3 Borde(vec2 p) {
    vec2 q = p - 0.5, i = floor(q), f = q - i, j = min(i + 1.0, u_tam.xy - 1.0);
    vec3 c = Pixel(i);
    if (f.x > 0.0) c = mix(c, Pixel(vec2(j.x, i.y)), f.x);
    if (f.y > 0.0) {
        vec3 d = Pixel(vec2(i.x, j.y));
        if (f.x > 0.0) d = mix(d, Pixel(j), f.x);
        c = mix(c, d, f.y);
    }
    return c;
}
#ifdef ZAX_PROMEDIO
// (0.4.48, Zax: each step up of the resolution has to show) a picture larger than its place in the window: each window
// pixel the mean of a grid of the texels under it (2x2 to 4x4), not one bilinear sample of the 3 or more it covers.
// pie: upright texels a window pixel, across and down
vec3 Promedio(vec2 p, vec2 pie) {
    vec2 g = clamp(ceil(pie), 2.0, 4.0), paso = pie / g;
    vec2 lo = vec2(0.5, u_forma.x + 0.5), hi = u_tam.xy - 0.5;
    vec3 suma = vec3(0.0);
    for (int j = 0; j < 4; j++) {
        if (float(j) >= g.y) break;
        for (int i = 0; i < 4; i++) {
            if (float(i) >= g.x) break;
            suma += Pixel(floor(clamp(p + (vec2(float(i), float(j)) + 0.5 - 0.5 * g) * paso, lo, hi)));
        }
    }
    return suma / (g.x * g.y);
}
#endif
#if ZAX_PS1 == 1
vec3 Toma(vec2 p) { return Una(clamp(p, vec2(0.5, u_forma.x + 0.5), u_tam.xy - 0.5)); }
#endif

void main() {
    float y = gl_FragCoord.y * u_yinv.x + u_yinv.y;
    vec2 uv = vec2(clamp(gl_FragCoord.x * u_afin.x + u_afin.y, 0.5, u_tam.x - 0.5), clamp(y * u_afin.z + u_afin.w, 0.5, u_tam.y - 0.5));
#if ZAX_PS1 == 2
    vec2 celda = uv * (240.0 / u_tam.y);  // (the 3DS's pixel it falls in: its centre is read)
    uv = (floor(celda) + 0.5) * (u_tam.y / 240.0);
#elif ZAX_PS1 == 1
    vec2 liso = uv;
    float suave = Suavidad(min(1.0 / abs(u_afin.x), 1.0 / abs(u_afin.z)));
    nitidez = 1.0 - suave;
    uv = vec2(Nitido(uv.x, 1.0 / abs(u_afin.x)), Nitido(uv.y, 1.0 / abs(u_afin.z)));
#endif
    vec2 pie = abs(u_afin.xz);
    vec3 c;
    if (uv.y >= u_forma.x + 0.5) {
#ifdef ZAX_PROMEDIO
        if (max(pie.x, pie.y) > 1.25) c = Promedio(uv, pie); else
#endif
        if (u_corte.y < 0.5) c = Una(uv);
        else c = Cuatro(uv);
    } else {
        c = Borde(uv);
    }
#if ZAX_PS1 == 1
    if (suave > 0.0 && liso.y >= u_forma.x + 0.5 && u_corte.y < 0.5) c = mix(c, CatmullRom(liso), suave);
#endif
#ifdef ZAX_FILTRO
    c = Filtro(c);
#endif
#if ZAX_PS1 == 2
    c = Ps1(c, celda);
#endif
    gl_FragColor = vec4(c, u_alfa);
}
)";

// A screen SDL would draw (one of its textures: an imported buffer or the CPU form's), drawn by us instead with the
// player's colour or the top screen's scaling: sampled where SDL_RenderTexture samples it
constexpr const char* kTextura = R"(#if ZAX_PS1 != 0
uniform vec4 u_ps1;   // the texture's width and height (texels), the picture's texels a 3DS pixel
uniform vec4 u_ps1b;  // the picture's corner in the texture (texels), the window's pixels a texel across and down
#endif
#if ZAX_PS1 == 1
vec3 Toma(vec2 p) { return texture2D(u_textura, p / u_ps1.xy).rgb; }
// (0.4.48) a texture larger than its place: each window pixel the mean of the texels under it (2x2 to 4x4)
vec3 PromedioTextura(vec2 p, vec2 pie) {
    vec2 g = clamp(ceil(pie), 2.0, 4.0), paso = pie / g;
    vec3 suma = vec3(0.0);
    for (int j = 0; j < 4; j++) {
        if (float(j) >= g.y) break;
        for (int i = 0; i < 4; i++) {
            if (float(i) >= g.x) break;
            suma += Toma(floor(p + (vec2(float(i), float(j)) + 0.5 - 0.5 * g) * paso) + 0.5);
        }
    }
    return suma / (g.x * g.y);
}
#endif
void main() {
#if ZAX_PS1 == 0
    vec4 t = texture2D(u_textura, v_uv);
    vec3 c = t.rgb;
#else
    vec2 texel = v_uv * u_ps1.xy;
    vec2 celda = (texel - u_ps1b.xy) / u_ps1.z;
#if ZAX_PS1 == 2
    vec2 en = u_ps1b.xy + (floor(celda) + 0.5) * u_ps1.z;
#else
    float suave = Suavidad(min(u_ps1b.z, u_ps1b.w));
    nitidez = 1.0 - suave;
    vec2 en = vec2(Nitido(texel.x, u_ps1b.z), Nitido(texel.y, u_ps1b.w));
#endif
    vec4 t = texture2D(u_textura, en / u_ps1.xy);
    vec3 c = t.rgb;
#if ZAX_PS1 == 1
    if (max(u_ps1b.z, u_ps1b.w) > 0.0 && min(u_ps1b.z, u_ps1b.w) < 0.8)
        c = PromedioTextura(texel, 1.0 / max(u_ps1b.zw, vec2(0.0625)));
    if (suave > 0.0) c = mix(c, CatmullRom(texel), suave);
#endif
#endif
#ifdef ZAX_FILTRO
    c = Filtro(c);
#endif
#if ZAX_PS1 == 2
    c = Ps1(c, celda);
#endif
    gl_FragColor = vec4(c, t.a * u_alfa);
}
)";

// FastTopScreen: the top screen's texels turned and cut once a picture, into a picture of their own (each value a
// quarter up, so that a store that rounds and one that truncates both keep it) ...
constexpr const char* kPrecorte = R"(void main() {
    vec3 k = floor(Pixel(floor(gl_FragCoord.xy)) * 255.0 + 0.5);
    gl_FragColor = vec4((k + 0.25) * (1.0 / 255.0), 1.0);
}
)";
// ... then that picture into the window with the GPU's own bilinear filter, one sample a pixel. (0.2.0-beta 135, Zax:
// «consigamos menos ms») With the player's colour (ZAX_FILTRO) and the sharp scaling (ZAX_PS1 1) too, as the window's own
// program does them: the cut picture holds the same texels Cuatro and Borde read and cut for each window pixel (four
// reads, four cuts), so one bilinear read of it is their bilinear mix (the filter's weights to 1/256: half a level at
// most on a hard edge). The Catmull-Rom part never goes with cut colours, as in the window's own program.
constexpr const char* kPrecorteLineal = R"(uniform vec4 u_afin;
uniform vec2 u_yinv;
uniform vec4 u_tam;
uniform vec2 u_inv;
#if ZAX_PS1 == 1
vec3 Toma(vec2 p) { return texture2D(u_textura, p * u_inv).rgb; }  // (CatmullRom's, not called: cut colours)
#endif
void main() {
    float y = gl_FragCoord.y * u_yinv.x + u_yinv.y;
    vec2 uv = vec2(clamp(gl_FragCoord.x * u_afin.x + u_afin.y, 0.5, u_tam.x - 0.5), clamp(y * u_afin.z + u_afin.w, 0.5, u_tam.y - 0.5));
#if ZAX_PS1 == 1
    nitidez = 1.0 - Suavidad(min(1.0 / abs(u_afin.x), 1.0 / abs(u_afin.z)));
    uv = vec2(Nitido(uv.x, 1.0 / abs(u_afin.x)), Nitido(uv.y, 1.0 / abs(u_afin.z)));
#endif
    vec3 c = texture2D(u_textura, uv * u_inv).rgb;
#ifdef ZAX_FILTRO
    c = Filtro(c);
#endif
    gl_FragColor = vec4(c, u_alfa);
}
)";

// The fragment source of a program: clase 0 a render target's picture, 1 one of SDL's textures, 2 FastTopScreen's cut,
// 3 the cut picture into the window
inline std::string Fragmento(int clase, bool externo, bool filtro, int ps1) {
    const bool ext = externo && clase != 3;
    std::string f;
    if (ext) f += "#extension GL_OES_EGL_image_external : require\n";
    f += "#ifdef GL_FRAGMENT_PRECISION_HIGH\nprecision highp float;\n#else\nprecision mediump float;\n#endif\n";
    f += ext ? "#define ZAX_SAMPLER samplerExternalOES\n" : "#define ZAX_SAMPLER sampler2D\n";
    f += "#define ZAX_PS1 " + std::to_string(ps1) + "\n";
    if (filtro) f += "#define ZAX_FILTRO 1\n";
    if (clase == 0 && ps1 != 2) f += "#define ZAX_PROMEDIO 1\n";  // (not with the PS1 look's blocks)
    f += kComun;
    const std::string destino = kDestino;
    switch (clase) {
    case 0: f += destino; break;
    case 1: f += kTextura; break;
    case 2: f += destino.substr(0, destino.find("#ifdef ZAX_PROMEDIO")) + kPrecorte; break;
    default: f += kPrecorteLineal; break;
    }
    return f;
}

}  // namespace zax_glsl
