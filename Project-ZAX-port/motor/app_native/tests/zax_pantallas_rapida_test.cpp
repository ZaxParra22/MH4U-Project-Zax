// Motor Zax (0.2.0-beta 135): the top screen drawn both ways on a Linux PC with Mesa (its software GL ES, no GPU needed),
// pixel by pixel: the window's own program (zax_glsl::Fragmento clase 0: four texels read and cut for each window
// pixel) against FastTopScreen's two passes (clase 2: the texels cut once into a picture of their own; clase 3: one
// bilinear read of it), with the player's colour and the sharp scaling on, as zax_pantallas.cpp's DibujarDestino sets
// their uniforms. A render target laid out as MH4U's top screen (240 x 400 framebuffer rows at N x, RGB565 framebuffer,
// RGBA8 target), random texels; the window as the POCO X5 Pro shows the top screen (1800 x 1080).
//   sh tests/run_zax_pantallas_rapida_test.sh
#include <EGL/egl.h>
#include <EGL/eglext.h>
#include <GLES3/gl3.h>

#include <algorithm>
#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <random>
#include <string>
#include <vector>

#include "zax_pantallas_glsl.h"

namespace {

bool MakeContext() {
    auto gpd = reinterpret_cast<PFNEGLGETPLATFORMDISPLAYEXTPROC>(eglGetProcAddress("eglGetPlatformDisplayEXT"));
    EGLDisplay d = gpd ? gpd(EGL_PLATFORM_SURFACELESS_MESA, EGL_DEFAULT_DISPLAY, nullptr) : eglGetDisplay(EGL_DEFAULT_DISPLAY);
    EGLint ma, mi;
    if (!eglInitialize(d, &ma, &mi)) return false;
    eglBindAPI(EGL_OPENGL_ES_API);
    const EGLint xa[] = {EGL_CONTEXT_MAJOR_VERSION, 3, EGL_NONE};
    EGLContext x = eglCreateContext(d, EGL_NO_CONFIG_KHR, EGL_NO_CONTEXT, xa);
    return x != EGL_NO_CONTEXT && eglMakeCurrent(d, EGL_NO_SURFACE, EGL_NO_SURFACE, x);
}

GLuint Shader(GLenum type, const std::string& src) {
    GLuint s = glCreateShader(type);
    const char* t = src.c_str();
    glShaderSource(s, 1, &t, nullptr);
    glCompileShader(s);
    GLint ok = 0;
    glGetShaderiv(s, GL_COMPILE_STATUS, &ok);
    if (!ok) {
        char log[2048] = {};
        glGetShaderInfoLog(s, sizeof log, nullptr, log);
        std::fprintf(stderr, "shader: %s\n", log);
        std::exit(1);
    }
    return s;
}

GLuint Program(int clase, bool filtro, int ps1) {
    GLuint p = glCreateProgram();
    glAttachShader(p, Shader(GL_VERTEX_SHADER, zax_glsl::kVertice));
    glAttachShader(p, Shader(GL_FRAGMENT_SHADER, zax_glsl::Fragmento(clase, false, filtro, ps1)));
    glBindAttribLocation(p, 0, "a_esquina");
    glLinkProgram(p);
    GLint ok = 0;
    glGetProgramiv(p, GL_LINK_STATUS, &ok);
    if (!ok) {
        char log[2048] = {};
        glGetProgramInfoLog(p, sizeof log, nullptr, log);
        std::fprintf(stderr, "link (clase %d): %s\n", clase, log);
        std::exit(1);
    }
    return p;
}

GLuint Tex(int w, int h, const void* px) {
    GLuint t = 0;
    glGenTextures(1, &t);
    glBindTexture(GL_TEXTURE_2D, t);
    glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, w, h, 0, GL_RGBA, GL_UNSIGNED_BYTE, px);
    // (zax_pantallas.cpp's Lineal: as the screens' buffers and the cut picture are read)
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
    return t;
}

struct Layout {
    int n, row_pixels, rows, first, bw, bh;
    bool flip;
    int bits_in[3], bits_out[3];
};

GLint U(GLuint p, const char* n) { return glGetUniformLocation(p, n); }

// zax_pantallas.cpp's UniformesForma
void Forma(GLuint p, const Layout& f) {
    glUniform4f(U(p, "u_tam"), float(f.rows), float(f.row_pixels), float(f.bw), float(f.bh));
    glUniform4f(U(p, "u_forma"), float(f.n), float(f.row_pixels), float(f.rows), float(f.first));
    glUniform1f(U(p, "u_volteo"), f.flip ? 1.0f : 0.0f);
    glUniform2f(U(p, "u_inv"), 1.0f / float(f.bw), 1.0f / float(f.bh));
    bool ce = false, cs = false;
    float e[3][3], s[3][3];
    for (int c = 0; c < 3; ++c) {
        const int be = std::clamp(f.bits_in[c], 4, 8), bs = std::clamp(f.bits_out[c], 4, 8);
        ce |= be < 8, cs |= bs < 8;
        e[0][c] = std::ldexp(1.0f, 8 - be), e[1][c] = std::ldexp(1.0f, be - 8), e[2][c] = std::ldexp(1.0f, 8 - 2 * be);
        s[0][c] = std::ldexp(1.0f, 8 - bs), s[1][c] = std::ldexp(1.0f, bs - 8), s[2][c] = std::ldexp(1.0f, 8 - 2 * bs);
    }
    glUniform2f(U(p, "u_corte"), ce ? 1.0f : 0.0f, ce || cs ? 1.0f : 0.0f);
    glUniform3fv(U(p, "u_e_sube"), 1, e[0]);
    glUniform3fv(U(p, "u_e_baja"), 1, e[1]);
    glUniform3fv(U(p, "u_e_resto"), 1, e[2]);
    glUniform3fv(U(p, "u_s_sube"), 1, s[0]);
    glUniform3fv(U(p, "u_s_baja"), 1, s[1]);
    glUniform3fv(U(p, "u_s_resto"), 1, s[2]);
}

// The colour (a white point of 241 and a slight gamma: the POCO's settings' kind) and the sharp scaling's sharpness
void ColorYNitidez(GLuint p, float nitidez) {
    const float k = 255.0f / 241.0f;
    const float f0[4] = {k, 0, 0, 0}, f1[4] = {0, k, 0, 0}, f2[4] = {0, 0, k, 0};
    glUniform4fv(U(p, "u_f0"), 1, f0);
    glUniform4fv(U(p, "u_f1"), 1, f1);
    glUniform4fv(U(p, "u_f2"), 1, f2);
    glUniform1f(U(p, "u_fg"), 1.0f);
    glUniform1f(U(p, "u_nitidez"), nitidez);
}

void Quad(GLuint corners) {
    glBindBuffer(GL_ARRAY_BUFFER, corners);
    glVertexAttribPointer(0, 2, GL_FLOAT, GL_FALSE, 0, nullptr);
    glEnableVertexAttribArray(0);
    glDrawArrays(GL_TRIANGLE_STRIP, 0, 4);
}

std::vector<unsigned char> ReadBack(int w, int h) {
    std::vector<unsigned char> px(size_t(w) * h * 4);
    glReadPixels(0, 0, w, h, GL_RGBA, GL_UNSIGNED_BYTE, px.data());
    return px;
}

int Case(int n, bool flip, int ww, int wh, float nitidez, GLuint exact, GLuint cut, GLuint lin, GLuint corners) {
    Layout f{n, 240 * n, 400 * n, 0, 256 * n, 0, flip, {8, 8, 8}, {5, 6, 5}};
    f.first = f.rows + 3 * n;
    f.bh = f.first + 5 * n;
    // a target with random texels and, here and there, flat areas and hard edges (as a game's picture has)
    std::mt19937 rng(1234 + n);
    std::vector<unsigned char> src(size_t(f.bw) * f.bh * 4);
    for (int y = 0; y < f.bh; ++y)
        for (int x = 0; x < f.bw; ++x) {
            unsigned char* p = &src[(size_t(y) * f.bw + x) * 4];
            const bool flat = ((x / (7 * n)) + (y / (5 * n))) % 3 == 0;
            for (int c = 0; c < 3; ++c) p[c] = flat ? static_cast<unsigned char>((x / (7 * n) * 37 + c * 80) & 255) : rng() & 255;
            p[3] = 255;
        }
    const GLuint target = Tex(f.bw, f.bh, src.data());
    const int uw = f.rows, uh = f.row_pixels;  // (upright)
    // the window: an FBO of ww x wh, the top screen over all of it (dst = the window), drawn as the window is (y down)
    GLuint fbo[2], out[2];
    glGenFramebuffers(2, fbo);
    for (int i = 0; i < 2; ++i) {
        out[i] = Tex(ww, wh, nullptr);
        glBindFramebuffer(GL_FRAMEBUFFER, fbo[i]);
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, out[i], 0);
    }
    const float ax = float(uw) / float(ww), ay = float(uh) / float(wh);
    const auto window_uniforms = [&](GLuint p) {
        glUniform4f(U(p, "u_rect"), -1.0f, 1.0f, 1.0f, -1.0f);  // (UniformesQuad for the window: y down)
        glUniform4f(U(p, "u_afin"), ax, 0.0f, ay, 0.0f);
        glUniform2f(U(p, "u_yinv"), -1.0f, float(wh));
        glUniform1f(U(p, "u_alfa"), 1.0f);
        glUniform1i(U(p, "u_textura"), 0);
    };
    // 1. the window's own program
    glBindFramebuffer(GL_FRAMEBUFFER, fbo[0]);
    glViewport(0, 0, ww, wh);
    glUseProgram(exact);
    glActiveTexture(GL_TEXTURE0);
    glBindTexture(GL_TEXTURE_2D, target);
    window_uniforms(exact);
    Forma(exact, f);
    ColorYNitidez(exact, nitidez);
    Quad(corners);
    const auto a = ReadBack(ww, wh);
    // 2. FastTopScreen: the cut picture (Cortar), then one bilinear read of it a window pixel
    GLuint cfbo = 0;
    const GLuint ctex = Tex(uw, uh, nullptr);
    glGenFramebuffers(1, &cfbo);
    glBindFramebuffer(GL_FRAMEBUFFER, cfbo);
    glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, ctex, 0);
    glViewport(0, 0, uw, uh);
    glUseProgram(cut);
    glBindTexture(GL_TEXTURE_2D, target);
    glUniform4f(U(cut, "u_rect"), -1.0f, -1.0f, 1.0f, 1.0f);
    glUniform1f(U(cut, "u_alfa"), 1.0f);
    glUniform1i(U(cut, "u_textura"), 0);
    Forma(cut, f);
    Quad(corners);
    glBindFramebuffer(GL_FRAMEBUFFER, fbo[1]);
    glViewport(0, 0, ww, wh);
    glUseProgram(lin);
    glBindTexture(GL_TEXTURE_2D, ctex);
    window_uniforms(lin);
    Forma(lin, f);
    glUniform2f(U(lin, "u_inv"), 1.0f / float(uw), 1.0f / float(uh));  // (the cut picture's texels: its own size)
    ColorYNitidez(lin, nitidez);
    Quad(corners);
    const auto b = ReadBack(ww, wh);
    // compare
    int worst = 0;
    size_t off = 0, off2 = 0;
    double se = 0;
    for (size_t i = 0; i < a.size(); i += 4)
        for (int c = 0; c < 3; ++c) {
            const int d = std::abs(int(a[i + c]) - int(b[i + c]));
            worst = std::max(worst, d);
            off += d > 0;
            off2 += d > 1;
            se += double(d) * d;
        }
    const double values = double(a.size() / 4 * 3);
    const double psnr = se > 0 ? 10 * std::log10(255.0 * 255.0 / (se / values)) : 999;
    std::printf("x%d%s %4dx%-4d -> %4dx%-4d (%.2f texels a pixel), sharpness %.2f: %.3f %% of the values differ, %.4f %% by more "
                "than 1, at most %d; PSNR %.1f dB\n",
                n, flip ? " flipped" : "        ", uw, uh, ww, wh, ax, nitidez, 100.0 * off / values, 100.0 * off2 / values, worst,
                psnr);
    glDeleteTextures(1, &target);
    glDeleteTextures(2, out);
    glDeleteTextures(1, &ctex);
    glDeleteFramebuffers(2, fbo);
    glDeleteFramebuffers(1, &cfbo);
    return worst;
}

}  // namespace

int main() {
    if (!MakeContext()) return std::fprintf(stderr, "no GL ES context\n"), 1;
    std::printf("GL: %s\n", reinterpret_cast<const char*>(glGetString(GL_RENDERER)));
    const GLuint exact = Program(0, true, 1), cut = Program(2, false, 0), lin = Program(3, true, 1);
    GLuint corners = 0;
    const float c[] = {0, 0, 1, 0, 0, 1, 1, 1};
    glGenBuffers(1, &corners);
    glBindBuffer(GL_ARRAY_BUFFER, corners);
    glBufferData(GL_ARRAY_BUFFER, sizeof c, c, GL_STATIC_DRAW);
    int worst = 0;
    worst = std::max(worst, Case(2, false, 1800, 1080, 0.60f, exact, cut, lin, corners));  // (×2 on the POCO)
    worst = std::max(worst, Case(3, false, 1800, 1080, 0.60f, exact, cut, lin, corners));  // (×3)
    worst = std::max(worst, Case(3, true, 1800, 1080, 0.60f, exact, cut, lin, corners));
    worst = std::max(worst, Case(1, false, 1800, 1080, 0.60f, exact, cut, lin, corners));  // (×1: 4.5 pixels a texel)
    worst = std::max(worst, Case(4, false, 1800, 1080, 1.00f, exact, cut, lin, corners));  // (sharp pixels)
    worst = std::max(worst, Case(2, false, 1333, 800, 0.00f, exact, cut, lin, corners));   // (a smaller window, plain)
    std::printf("%s: the most any value differs is %d of 255\n", worst <= 2 ? "same picture" : "DIFFERENT", worst);
    return worst <= 2 ? 0 : 1;
}
