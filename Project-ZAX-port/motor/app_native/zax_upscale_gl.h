// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
// Motor Zax: the sharp scaling's GL ES 3.1 part (zax_upscale.h is the app's side; no SDL here, so the tests on a PC
// run it too: tests/run_zax_upscale_test.sh). AMD FidelityFX Super Resolution 1.0's two steps (MIT: THIRD_PARTY_NOTICES),
// written for the Motor Zax: EASU (the edge-adaptive scaling: 12 gathers, its weights and colours in half precision,
// the edge's direction in full) and RCAS (the sharpening: 5 reads), the second straight into a window when asked.
#pragma once

#include <GLES3/gl31.h>

namespace zax_upscale {

class Core {
public:
    bool Init(char* why, int why_size);  // the programs (once a context); false with the reason
    bool Ready() const { return ready_; }
    // `src` (sw x sh, row 0 the top) scaled to dw x dh into `dst` (a texture of that size)
    void Scale(unsigned src, int sw, int sh, unsigned dst, int dw, int dh);
    // `src` (w x h) sharpened into the framebuffer `fbo` at (x, y) of it, w x h; sharpness 0..1. to_window: the
    // framebuffer's rows go up from the bottom (a window), so the picture is turned for it
    void Sharpen(unsigned src, int w, int h, float sharpness, unsigned fbo, int x, int y, bool to_window);
    unsigned Framebuffer() const { return fbo_; }
    void Release();  // (the context is current)
    void Forget();   // (the context is gone)

private:
    bool ready_ = false;
    unsigned easu_ = 0, rcas_ = 0, fbo_ = 0, sampler_ = 0;
    int easu_c0_ = -1, easu_c1_ = -1, rcas_rc_ = -1;
};

// (0.2.0-beta) The top screen's own reconstruction (zax_upscale_gl.cpp, kShape and kRebuild): GL ES 3.0. Shape() first
// (the picture's edges at its own size), then Draw() into the output at its size: the steps of a low resolution drawn
// as the edges they stand for, kept within the picture's own colours.
class Reconstruct {
public:
    bool Init(char* why, int why_size);  // the programs (once a context); false with the reason
    bool Ready() const { return ready_; }
    // the shape of `src` (sw x sh, row 0 the top) in its slot (0 or 1: one for each stage of two); false: its texture or
    // framebuffer could not be made
    bool Shape(unsigned src, int sw, int sh, int slot = 0);
    // `src` at dw x dh into the framebuffer `fbo` at (x, y), with the shape of its slot; steep: how steep the edges are
    // made (0.5 to 3). to_window: the framebuffer's rows go up from the bottom (a window), so the picture is turned for it
    void Draw(unsigned src, int sw, int sh, int dw, int dh, float steep, unsigned fbo, int x, int y, bool to_window,
              int slot = 0);
    // The first of two stages, for a picture shown 3 or more times its size: `src` reconstructed at twice its size into a
    // texture of its own (slot 0's shape), which the second stage then takes (slot 1). 0: it could not be made
    unsigned Twice(unsigned src, int sw, int sh);
    unsigned Framebuffer() const { return fbo_; }  // (its own: the caller attaches a picture to draw into)
    void Release();  // (the context is current)
    void Forget();   // (the context is gone)

private:
    static bool Sized(unsigned& tex, int& w, int& h, int want_w, int want_h);
    bool ready_ = false;
    unsigned shape_ = 0, rebuild_ = 0, fbo_ = 0, linear_ = 0, shape_tex_[2] = {0, 0}, mid_tex_ = 0;
    int shape_w_[2] = {0, 0}, shape_h_[2] = {0, 0}, mid_w_ = 0, mid_h_ = 0;
    int at_ = -1, size_ = -1, par_ = -1;
};

}  // namespace zax_upscale
