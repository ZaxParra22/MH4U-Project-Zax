// Motor Zax: zax_upscale_gl.cpp on a Linux PC with Mesa (its software GL ES 3.2): a picture scaled up by the adaptive
// scaling (EASU, then RCAS) and written back, for run_zax_upscale_test.sh to measure against the truth.
//   zax_upscale_test in.ppm out_w out_h sharpness easu.ppm both.ppm
#include <EGL/egl.h>
#include <EGL/eglext.h>
#include <GLES3/gl31.h>

#include <chrono>
#include <cstdio>
#include <cstdlib>
#include <string>
#include <vector>

#include "zax_upscale_gl.h"

namespace {

bool MakeContext() {
    auto gpd = reinterpret_cast<PFNEGLGETPLATFORMDISPLAYEXTPROC>(eglGetProcAddress("eglGetPlatformDisplayEXT"));
    EGLDisplay d = gpd ? gpd(EGL_PLATFORM_SURFACELESS_MESA, EGL_DEFAULT_DISPLAY, nullptr) : eglGetDisplay(EGL_DEFAULT_DISPLAY);
    EGLint ma, mi;
    if (!eglInitialize(d, &ma, &mi)) return false;
    eglBindAPI(EGL_OPENGL_ES_API);
    const EGLint xa[] = {EGL_CONTEXT_MAJOR_VERSION, 3, EGL_CONTEXT_MINOR_VERSION, 1, EGL_NONE};
    EGLContext x = eglCreateContext(d, EGL_NO_CONFIG_KHR, EGL_NO_CONTEXT, xa);
    return x != EGL_NO_CONTEXT && eglMakeCurrent(d, EGL_NO_SURFACE, EGL_NO_SURFACE, x);
}

bool LoadPpm(const char* path, std::vector<unsigned char>& rgba, int& w, int& h) {
    FILE* f = std::fopen(path, "rb");
    if (!f) return false;
    int max = 0;
    if (std::fscanf(f, "P6 %d %d %d", &w, &h, &max) != 3 || max != 255) return std::fclose(f), false;
    std::fgetc(f);
    std::vector<unsigned char> rgb(static_cast<size_t>(w) * h * 3);
    const bool ok = std::fread(rgb.data(), 1, rgb.size(), f) == rgb.size();
    std::fclose(f);
    rgba.resize(static_cast<size_t>(w) * h * 4);
    for (size_t i = 0, j = 0; i < rgb.size(); i += 3, j += 4)
        rgba[j] = rgb[i], rgba[j + 1] = rgb[i + 1], rgba[j + 2] = rgb[i + 2], rgba[j + 3] = 255;
    return ok;
}

void SavePpm(const char* path, const std::vector<unsigned char>& px, int w, int h) {
    FILE* f = std::fopen(path, "wb");
    if (!f) return;
    std::fprintf(f, "P6\n%d %d\n255\n", w, h);
    for (size_t i = 0; i < px.size(); i += 4) std::fwrite(&px[i], 1, 3, f);
    std::fclose(f);
}

unsigned Texture(int w, int h, const void* px) {
    unsigned t = 0;
    glGenTextures(1, &t);
    glBindTexture(GL_TEXTURE_2D, t);
    glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, w, h, 0, GL_RGBA, GL_UNSIGNED_BYTE, px);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
    return t;
}

std::vector<unsigned char> Read(unsigned fbo, unsigned tex, int w, int h) {
    glBindFramebuffer(GL_FRAMEBUFFER, fbo);
    glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, tex, 0);
    std::vector<unsigned char> px(static_cast<size_t>(w) * h * 4);
    glReadPixels(0, 0, w, h, GL_RGBA, GL_UNSIGNED_BYTE, px.data());
    return px;
}

}  // namespace

int main(int argc, char** argv) {
    if (argc < 7) {
        std::fprintf(stderr, "usage: %s in.ppm out_w out_h sharpness easu.ppm both.ppm\n", argv[0]);
        return 2;
    }
    if (!MakeContext()) return std::fprintf(stderr, "no GL ES 3.1 context\n"), 1;
    std::vector<unsigned char> in;
    int sw = 0, sh = 0;
    if (!LoadPpm(argv[1], in, sw, sh)) return std::fprintf(stderr, "cannot read %s\n", argv[1]), 1;
    const int dw = std::atoi(argv[2]), dh = std::atoi(argv[3]);
    const float sharp = static_cast<float>(std::atof(argv[4]));
    zax_upscale::Core core;
    char why[512] = {};
    if (!core.Init(why, sizeof why)) return std::fprintf(stderr, "init: %s\n", why), 1;
    const unsigned src = Texture(sw, sh, in.data()), mid = Texture(dw, dh, nullptr), out = Texture(dw, dh, nullptr);
    unsigned fbo = 0;
    glGenFramebuffers(1, &fbo);
    // (rows: the texture's row 0 is the picture's top, as SDL keeps them; RCAS into a picture, not a window)
    const auto t0 = std::chrono::steady_clock::now();
    const int reps = 5;
    for (int r = 0; r < reps; ++r) {
        core.Scale(src, sw, sh, mid, dw, dh);
        glBindFramebuffer(GL_FRAMEBUFFER, fbo);
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, out, 0);
        core.Sharpen(mid, dw, dh, sharp, fbo, 0, 0, false);
    }
    glFinish();
    const double ms = std::chrono::duration<double, std::milli>(std::chrono::steady_clock::now() - t0).count() / reps;
    GLenum err = glGetError();
    SavePpm(argv[5], Read(fbo, mid, dw, dh), dw, dh);
    const std::vector<unsigned char> both = Read(fbo, out, dw, dh);
    SavePpm(argv[6], both, dw, dh);
    // the window's way (its rows up from the bottom, the picture at a corner of a larger framebuffer): the same pixels,
    // turned over
    const int ox = 10, oy = 20, ww = dw + 30, wh = dh + 40;
    const unsigned window = Texture(ww, wh, nullptr);
    glBindFramebuffer(GL_FRAMEBUFFER, fbo);
    glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, window, 0);
    core.Sharpen(mid, dw, dh, sharp, fbo, ox, oy, true);
    const std::vector<unsigned char> all = Read(fbo, window, ww, wh);
    long differ = 0;
    for (int y = 0; y < dh; ++y)
        for (int x = 0; x < dw; ++x)
            for (int c = 0; c < 3; ++c)
                differ += all[((static_cast<size_t>(oy) + dh - 1 - y) * ww + ox + x) * 4 + c] !=
                          both[(static_cast<size_t>(y) * dw + x) * 4 + c];
    std::printf("window way: %ld values differ; ", differ);
    err = err != GL_NO_ERROR ? err : glGetError();
    std::printf("%dx%d -> %dx%d sharpness %.2f: %.2f ms a picture on this CPU's software GL, GL error 0x%x\n", sw, sh, dw, dh,
                sharp, ms, err);
    core.Release();
    return err == GL_NO_ERROR && differ == 0 ? 0 : 1;
}
