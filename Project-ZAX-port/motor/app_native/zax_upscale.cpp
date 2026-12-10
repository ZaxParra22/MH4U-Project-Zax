// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
// Motor Zax: the top screen scaled up sharply, the app's side (zax_upscale.h; the GL work: zax_upscale_gl.cpp).
//   1. the picture upright at its own size (the window's own pass for it: zax_pantalla_derecha)
//   2. scaled to the size it is shown at (EASU, into a texture of that size)
//   3. sharpened straight into the window where the top screen goes (RCAS); while the colour filter is on, or while an
//      SDL render target is bound (the PC's HDR pictures), into a picture of that size instead, drawn then as the game's
//      own (the colour filter goes on it)
#include "zax_upscale.h"

#include <GLES3/gl31.h>

#include <algorithm>
#include <atomic>
#include <cmath>
#include <cstdio>

#include "zax_pantallas.h"
#include "zax_gl_kit.h"
#include "zax_sdl_kit.h"
#include "zax_upscale_gl.h"

namespace {

struct Picture {
    SDL_Texture* sdl = nullptr;
    unsigned gl = 0;
    int w = 0, h = 0;
};

// the settings (any thread: the menu's)
std::atomic<bool> g_on{false};
std::atomic<bool> g_rebuild{false};  // (0.2.0-beta: [Graphics] EdgeRebuild)
std::atomic<int> g_sharp{80};  // percent

struct State {
    int tried = 0;  // 1 ready, -1 not possible on this GPU (said once)
    int rec_tried = 0;  // (0.2.0-beta) the same of the reconstruction
    bool told_ps1 = false;
    zax_upscale::Core core;
    zax_upscale::Reconstruct rec;  // (0.2.0-beta: the top screen's own, zax_upscale.h)
    unsigned rec_drawn = 0;
    int rec_w = 0, rec_h = 0, rec_pw = 0;
    float rec_steep = 0;
    Picture up, out;   // the upright picture; the sharpened one (through the colour filter)
    unsigned mid = 0;  // the scaled one (a texture of our own)
    int mid_w = 0, mid_h = 0;
    unsigned drawn = 0;
    int shown_w = 0, shown_h = 0;
} g;

void Free(Picture& p) {
    if (p.sdl) SDL_DestroyTexture(p.sdl);
    p = Picture{};
}

bool Sized(SDL_Renderer* r, Picture& p, int w, int h) {
    if (p.sdl && p.w == w && p.h == h) return true;
    Free(p);
    p.sdl = SDL_CreateTexture(r, SDL_PIXELFORMAT_RGBA32, SDL_TEXTUREACCESS_TARGET, w, h);
    if (!p.sdl) return false;
    SDL_SetTextureScaleMode(p.sdl, SDL_SCALEMODE_LINEAR);
    p.gl = static_cast<unsigned>(SDL_GetNumberProperty(SDL_GetTextureProperties(p.sdl), SDL_PROP_TEXTURE_OPENGLES2_TEXTURE_NUMBER, 0));
    p.w = w, p.h = h;
    return p.gl != 0;
}

bool MidSized(int w, int h) {
    if (g.mid && g.mid_w == w && g.mid_h == h) return true;
    if (g.mid) glDeleteTextures(1, &g.mid);
    glGenTextures(1, &g.mid);
    glBindTexture(GL_TEXTURE_2D, g.mid);
    glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, w, h, 0, GL_RGBA, GL_UNSIGNED_BYTE, nullptr);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
    g.mid_w = w, g.mid_h = h;
    return glGetError() == GL_NO_ERROR;
}

}  // namespace

void zax_upscale_rebuild_set(bool on) {
    if (g_rebuild.exchange(on) != on) std::fprintf(stderr, "[Info] App: the top screen's reconstruction %s\n", on ? "on" : "off");
}
bool zax_upscale_rebuild() { return g_rebuild.load(std::memory_order_relaxed); }

void zax_upscale_set(bool on, float sharpness) {
    if (g_on.exchange(on) != on)
        std::fprintf(stderr, "[Info] App: adaptive scaling %s\n",
                     on ? "on (the top screen, where it is shown larger than its picture)" : "off");
    g_sharp.store(static_cast<int>(std::lround(std::clamp(sharpness, 0.0f, 1.0f) * 100)));
}

namespace {

// (0.2.0-beta) The top screen's own reconstruction (zax_upscale.h): the picture upright at its size, its shape, then each
// pixel of the window from them. False: nothing drawn (the sharp squares chosen, a GPU without GL ES 3.0, a picture
// that could not be made), and the screen is drawn as before.
bool Rebuild(SDL_Renderer* renderer, ZaxPantalla& view, int pw, int ph, const SDL_FRect& dst, int win_w, int win_h) {
    const int nitidez = zax_pantallas_nitidez();
    if (g.rec_tried < 0 || nitidez >= 100) return false;
    const int dw = static_cast<int>(std::lround(dst.w)), dh = static_cast<int>(std::lround(dst.h));
    SDL_FlushRenderer(renderer);
    if (g.rec_tried == 0) {
        char why[512] = {};
        {
            zax_gl::SdlState kept(2);
            g.rec_tried = g.rec.Init(why, sizeof why) ? 1 : -1;
        }
        if (g.rec_tried < 0) {
            std::fprintf(stderr, "[Info] App: the top screen's reconstruction is not possible here (%s): it is scaled as before\n", why);
            return false;
        }
        std::fprintf(stderr, "[Info] App: the top screen's reconstruction ready (%s)\n", reinterpret_cast<const char*>(glGetString(GL_VERSION)));
    }
    const bool to_window = SDL_GetRenderTarget(renderer) == nullptr && !zax_pantallas_con_color();
    if (!Sized(renderer, g.up, pw, ph) || (!to_window && !Sized(renderer, g.out, dw, dh))) {
        std::fprintf(stderr, "[Warning] App: the reconstruction's pictures (%dx%d to %dx%d) could not be made: scaled as before\n",
                     pw, ph, dw, dh);
        Free(g.up), Free(g.out);
        g.rec_tried = -1;
        return false;
    }
    zax_sdl::DrawUprightInto(renderer, g.up.sdl, view, pw, ph);
    // a picture shown 3 or more times its size goes in two stages: twice its size first (a small picture), then the rest
    // (the steps of the lowest resolutions come out as clean as those of the next ones)
    unsigned src = g.up.gl;
    int sw = pw, sh = ph;
    float k = std::min(static_cast<float>(dw) / sw, static_cast<float>(dh) / sh);
    int stages = 1;
    {
        zax_gl::SdlState kept(2);
        if (k >= 3.0f) {
            if (const unsigned twice = g.rec.Twice(src, sw, sh)) {
                src = twice, sw *= 2, sh *= 2, stages = 2;
                k = std::min(static_cast<float>(dw) / sw, static_cast<float>(dh) / sh);
            }
        }
        if (!g.rec.Shape(src, sw, sh, 1)) {
            std::fprintf(stderr, "[Warning] App: the reconstruction's %dx%d shape could not be made: scaled as before\n", sw, sh);
            g.rec_tried = -1;
            return false;
        }
        // how steep its edges are made: more the larger each texel is shown (its own transition is that wide), and up
        // to twice that with the Sharpness slider
        const float steep = std::clamp(0.25f * k + 0.25f, 0.5f, 1.5f) * (1.0f + nitidez / 100.0f);
        g.rec_steep = steep;
        if (to_window) {
            const int x = static_cast<int>(std::lround(dst.x)), y = win_h - static_cast<int>(std::lround(dst.y)) - dh;
            g.rec.Draw(src, sw, sh, dw, dh, steep, kept.Framebuffer(), x, y, true, 1);
        } else {
            glBindFramebuffer(GL_FRAMEBUFFER, g.rec.Framebuffer());
            glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, g.out.gl, 0);
            g.rec.Draw(src, sw, sh, dw, dh, steep, g.rec.Framebuffer(), 0, 0, false, 1);
        }
    }
    if (!to_window) zax_sdl::ShowAsTopScreen(g.out.sdl, dw, dh, dst, win_w, win_h);
    if (g.rec_drawn++ == 0 || dw != g.rec_w || dh != g.rec_h || pw != g.rec_pw)
        std::fprintf(stderr, "[Info] App: the top screen %dx%d reconstructed at %dx%d (%d stage%s, edges x%.2f, %s)\n", pw, ph, dw,
                     dh, stages, stages > 1 ? "s" : "", g.rec_steep, to_window ? "straight into the window" : "through the colour filter");
    g.rec_w = dw, g.rec_h = dh, g.rec_pw = pw;
    return true;
}

}  // namespace

namespace {

// (0.2.0-beta 117, Zax: «que esté para activar como opción pero apagado por defecto, y que en el motor no se dibuje esa
// función, consume bastante») With both off nothing of them runs, and what they had made is let go once: their pictures,
// the scaled one, the reconstruction's programs and textures (made again only if one is switched on again).
void Rest() {
    Free(g.up), Free(g.out);
    {
        zax_gl::SdlState kept(2);
        if (g.mid) glDeleteTextures(1, &g.mid), g.mid = 0, g.mid_w = g.mid_h = 0;
        if (g.rec_tried > 0) g.rec.Release();
    }
    if (g.rec_tried > 0) g.rec_tried = 0;
    g.rec_drawn = 0, g.drawn = 0;
    std::fprintf(stderr, "[Info] App: the top screen's reconstruction and adaptive scaling are off: their pictures let go\n");
}

}  // namespace

bool zax_upscale_draw(SDL_Renderer* renderer, ZaxPantalla& view, const SDL_FRect& dst, int win_w, int win_h) {
    if (!g_on.load(std::memory_order_relaxed) && !g_rebuild.load(std::memory_order_relaxed)) {
        if (g.up.sdl || g.out.sdl || g.mid || g.rec_tried > 0) Rest();
        return false;
    }
    if (!g_on.load(std::memory_order_relaxed) && (view.textura != nullptr || view.destino) && !zax_pantallas_con_ps1()) {
        int pw = 0, ph = 0;
        zax_sdl::UprightSize(view, &pw, &ph);
        const int dw = static_cast<int>(std::lround(dst.w)), dh = static_cast<int>(std::lround(dst.h));
        // (only larger, as FSR: at its size or smaller it is averaged as before)
        if (pw > 0 && ph > 0 && (dw > pw || dh > ph) && dw <= 8192 && dh <= 8192) return Rebuild(renderer, view, pw, ph, dst, win_w, win_h);
        return false;
    }
    if (!g_on.load(std::memory_order_relaxed) || g.tried < 0 || (view.textura == nullptr && !view.destino)) return false;
    if (zax_pantallas_con_ps1()) {  // (PS1 style: its pixels are meant to be blocks)
        if (!g.told_ps1) std::fprintf(stderr, "[Info] App: adaptive scaling waits while PS1 style is on\n");
        g.told_ps1 = true;
        return false;
    }
    g.told_ps1 = false;
    int pw = 0, ph = 0;
    zax_sdl::UprightSize(view, &pw, &ph);
    const int dw = static_cast<int>(std::lround(dst.w)), dh = static_cast<int>(std::lround(dst.h));
    // (only larger: at its size or smaller, or a size no GPU target takes, it is drawn as before)
    if (pw <= 0 || ph <= 0 || (dw <= pw && dh <= ph) || dw > 8192 || dh > 8192) return false;
    SDL_FlushRenderer(renderer);
    if (g.tried == 0) {
        char why[512] = {};
        {
            zax_gl::SdlState kept(1);
            g.tried = g.core.Init(why, sizeof why) ? 1 : -1;
        }
        if (g.tried < 0) {
            std::fprintf(stderr, "[Info] App: adaptive scaling is not possible here (%s): the top screen is scaled as before\n", why);
            return false;
        }
        std::fprintf(stderr, "[Info] App: adaptive scaling ready (%s)\n", reinterpret_cast<const char*>(glGetString(GL_VERSION)));
    }
    const bool to_window = SDL_GetRenderTarget(renderer) == nullptr && !zax_pantallas_con_color();
    if (!Sized(renderer, g.up, pw, ph) || (!to_window && !Sized(renderer, g.out, dw, dh))) {
        std::fprintf(stderr, "[Warning] App: adaptive scaling's pictures (%dx%d to %dx%d) could not be made: scaled as before\n",
                     pw, ph, dw, dh);
        Free(g.up), Free(g.out);
        g.tried = -1;
        return false;
    }
    // 1. the picture upright, at its own size
    zax_sdl::DrawUprightInto(renderer, g.up.sdl, view, pw, ph);
    {
        zax_gl::SdlState kept(1);
        if (!MidSized(dw, dh)) {
            std::fprintf(stderr, "[Warning] App: adaptive scaling's %dx%d picture could not be made: scaled as before\n", dw, dh);
            g.tried = -1;
            return false;
        }
        // 2. scaled; 3. sharpened, into the window (its rows go up from the bottom) or into the picture for the filter
        const float sharpness = g_sharp.load(std::memory_order_relaxed) / 100.0f;
        g.core.Scale(g.up.gl, pw, ph, g.mid, dw, dh);
        if (to_window) {
            const int x = static_cast<int>(std::lround(dst.x)), y = win_h - static_cast<int>(std::lround(dst.y)) - dh;
            g.core.Sharpen(g.mid, dw, dh, sharpness, kept.Framebuffer(), x, y, true);
        } else {
            glBindFramebuffer(GL_FRAMEBUFFER, g.core.Framebuffer());
            glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, g.out.gl, 0);
            g.core.Sharpen(g.mid, dw, dh, sharpness, g.core.Framebuffer(), 0, 0, false);
        }
    }
    if (!to_window) zax_sdl::ShowAsTopScreen(g.out.sdl, dw, dh, dst, win_w, win_h);
    if (g.drawn++ == 0 || dw != g.shown_w || dh != g.shown_h)
        std::fprintf(stderr, "[Info] App: adaptive scaling: the top screen %dx%d shown at %dx%d (%s)\n", pw, ph, dw, dh,
                     to_window ? "straight into the window" : "through the colour filter");
    g.shown_w = dw, g.shown_h = dh;
    return true;
}

void zax_upscale_reset() {
    g.up = g.out = Picture{};  // (the textures went with the context)
    g.mid = 0, g.mid_w = g.mid_h = 0;
    g.core.Forget();
    g.tried = 0;
    g.rec.Forget();
    g.rec_tried = 0;
}
