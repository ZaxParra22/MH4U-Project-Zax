// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
// MH4U-Project Zax (Zax, 0.4.73): the game's two screens into the window (zax_pantallas.cpp), straight from the
// renderer's own buffers (mh4n present::SharedPicture: AHardwareBuffers its Vulkan draws into), with no copy through the
// CPU: each buffer is imported once into SDL's OpenGL ES renderer as an EGLImage and drawn from there. A picture is
// drawn once the renderer's GPU has finished it (the main loop sleeps on its sync file meanwhile), and given back to the
// renderer only once the GL work that read it is done (an EGL fence). A phone whose GL can't take the buffers gets the
// screens as pixels instead.
//
// The top screen's render target comes as the game drew it, sideways (the 3DS's screens are portrait panels): the
// shader that puts it into the window turns it, reading each pixel where the console's display transfer would have put
// it, with the framebuffer's colour depths and the display's one-pixel shift of its top rows, and while at it applies
// the player's colour (zax_color.h), the sharp or smooth scaling and PS1 style.
//
// SDL's thread only (the renderer's).
#pragma once

#include <SDL3/SDL.h>

#include <cstdint>
#include <memory>
#include <vector>

#include "mh4n/present.h"
#include "zax_color.h"

// One screen as the window shows it: one of the renderer's pictures, or CPU pixels, whichever came last
struct ZaxPantalla {
    SDL_Texture* textura = nullptr;  // what SDL draws (null: nothing yet, or a render target's picture: `destino`)
    SDL_FRect fuente{};              // the part of `textura` that holds the screen (a target's: its upright pixels)
    int ancho = 0, alto = 0;         // the screen's pixels
    std::shared_ptr<const mh4n::present::SharedPicture> imagen;  // the renderer's picture shown, if it's one
    // a render target's picture: its buffer as a GL texture of ours, turned upright where it's drawn
    bool destino = false;
    mh4n::present::TargetLayout forma{};
    unsigned gl_nombre = 0, gl_tipo = 0;
    int buffer_ancho = 0, buffer_alto = 0;
    bool mostro_compartida = false;  // one of the renderer's buffers has been shown here (so GL took them)
    bool arriba = false;             // the top screen (PS1 style and the sharp scaling go on it alone)
    // the pictures newer than the one shown that the renderer's GPU hasn't finished, oldest first, each with its sync
    // file (the main loop wakes when one is readable): the GPU finishes them in order, so the newest finished is shown
    // and the older ones dropped. At most kEsperando: past that the second oldest goes (the oldest is the next done).
    static constexpr int kEsperando = 3;
    std::shared_ptr<const mh4n::present::SharedPicture> espera[kEsperando];
    mh4n::present::ImageRegion espera_region[kEsperando]{};
    int espera_fd[kEsperando] = {-1, -1, -1};
    int esperando = 0;
    // the CPU form: its own texture and the pixels last put in it
    SDL_Texture* textura_cpu = nullptr;
    int cpu_ancho = 0, cpu_alto = 0;
    std::shared_ptr<const std::vector<std::uint8_t>> subidos;
};

// What this phone's EGL and GL can do; false: the renderer's pictures can't be shown here (the screens come as pixels)
bool zax_pantallas_iniciar(SDL_Renderer* renderer);

// Shows `imagen` (`region` of its buffer) from now on, unless its GPU work isn't done (false: tried again when
// zax_pantallas_esperas says). The picture shown before goes back once the GL work that read it is done. A buffer GL
// refuses, before any of them has been shown, asks the renderer for pixels instead (MH4U_TEST_IMPORT_FAIL=1 refuses all).
bool zax_pantalla_mostrar(ZaxPantalla& p, const std::shared_ptr<const mh4n::present::SharedPicture>& imagen,
                          const mh4n::present::ImageRegion& region);
// CPU pixels (RGBA8) from now on
void zax_pantalla_pixeles(ZaxPantalla& p, const std::shared_ptr<const std::vector<std::uint8_t>>& pixeles, int ancho, int alto);

// Draws what `p` shows into `dst` of the window (`win_w` x `win_h`), in SDL's order (its queue goes to GL first)
void zax_pantalla_dibujar(ZaxPantalla& p, const SDL_FRect& dst, int win_w, int win_h, Uint8 alfa = 255);
// (0.2.0-beta) The same, a part of it: `l`, `t`, `r`, `b` in fractions of its picture (the quest's map panel)
void zax_pantalla_dibujar_parte(ZaxPantalla& p, float l, float t, float r, float b, const SDL_FRect& dst, int win_w,
                                int win_h, Uint8 alfa = 255);
// The screen upright, the whole of what is bound now (an SDL render target of `w` x `h`), with nothing added to its
// colours (frame generation and the adaptive scaling keep the top screen's pictures so: zax_sdl_kit.h)
void zax_pantalla_derecha(ZaxPantalla& p, int w, int h);

// The player's colour from now on (and the image calibration's state: zax_image_calibration.h)
void zax_pantallas_color(const ZaxColor& color);
// [Graphics] SmoothScale and Sharpness: how the top screen is scaled
void zax_pantallas_muestreo(bool suave, int nitidez);
// PS1 style on the top screen: `filtro` (Ps1Filter: the PS1 look) or `nitido` (Low-end mode's Brick: sharp pixels)
void zax_pantallas_ps1(bool filtro, bool nitido);
// FastTopScreen: the top screen's colours cut once a picture into a picture of its own, then scaled by the GPU's filter
void zax_pantallas_rapida(bool si);
bool zax_pantallas_con_color();  // (the adaptive scaling asks: zax_upscale.cpp)
bool zax_pantallas_con_ps1();
// (0.2.0-beta) [Graphics] Sharpness with SmoothScale on (0..99); 100: SmoothScale off, the texels as sharp squares
int zax_pantallas_nitidez();

// (zax_pace_watch.c, any thread) the process's memory maps keep growing: the screens as pixels from the renderer's next
// VBlank on, and the player told why the frame rate drops (zax_capa.cpp takes the notice, once)
extern "C" void zax_pantallas_sin_compartir(void);
bool zax_pantallas_aviso_mapas();

// MH4U_GL_TIMER=1: the window's GL time between these two, each frame, into the pacing trace and the 5 s stats
void zax_pantallas_cuadro_empieza();
void zax_pantallas_cuadro_acaba();
// SDL_RenderPresent took `us` (MH4U_PRESENT_STATS=1 logs it with the rest every 5 s)
void zax_pantallas_presentado(std::uint64_t us);
// Once a frame, after SDL_RenderPresent: pictures whose reads are done go back; imports unused for a while dropped
void zax_pantallas_cuadro_hecho();
// The sync files the main loop's wait ends on (a picture a screen waits for, or the one the window's GPU waits on): up to
// `max` into `fds`; how many
int zax_pantallas_esperas(const ZaxPantalla* p, int n, int* fds, int max);
// The GL context was lost (SDL_EVENT_RENDER_DEVICE_RESET): every import, texture and program is made again when needed
void zax_pantallas_reiniciar(ZaxPantalla* p, int n);
// Before the game stops: every picture back (once the GPU is done with it), every import dropped
void zax_pantallas_cerrar(ZaxPantalla* p, int n);
