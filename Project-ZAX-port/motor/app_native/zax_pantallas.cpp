// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
// MH4U-Project Zax (Zax, 0.4.73): the game's two screens into the window (zax_pantallas.h); with what we added since
// 0.4.43 (the smooth Catmull-Rom
// scaling, the averaged texels of a 3D resolution above the screen's, the sharpness) are in here as they were.
//
// How a buffer becomes something SDL draws: SDL's OpenGL ES renderer makes a texture the usual way, then the buffer's
// EGLImage is given to it as its storage (glEGLImageTargetTexture2DOES on its GL_TEXTURE_2D, after SDL made it: SDL's own
// glTexImage2D would cut it loose again). A driver that refuses an RGBA buffer as a GL_TEXTURE_2D gets
// GL_TEXTURE_EXTERNAL_OES instead, which SDL draws as it is. A render target's buffer is a GL texture of ours, drawn by
// our own programs (it has to be turned). Raw GL here runs after SDL's queue (SDL_FlushRenderer) and leaves SDL's state as
// SDL expects it.
//
// Every program is one GLSL source with its variants chosen by #define (ZAX_FILTRO: the player's colour; ZAX_PS1 1: the
// sharp or smooth scaling, 2: the PS1 look; ZAX_EXTERNO: the buffer as GL_TEXTURE_EXTERNAL_OES), made the first time
// it's needed, again after the context was lost.
#include "zax_pantallas.h"

#include <EGL/egl.h>
#include <EGL/eglext.h>
#include <GLES2/gl2.h>
#include <GLES2/gl2ext.h>
#include <android/hardware_buffer.h>
#include <poll.h>
#include <unistd.h>

#include <algorithm>
#include <atomic>
#include <chrono>
#include <cmath>
#include <cstdarg>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <deque>
#include <map>
#include <string>

#include "mh4n/pacing_trace.h"
#include "mh4n/stereo_depth.h"
#include "zax_image_calibration.h"
#include "zax_pantallas_glsl.h"

namespace {

using mh4n::present::SharedPicture;
using Imagen = std::shared_ptr<const SharedPicture>;

SDL_Renderer* g_sdl = nullptr;
bool g_posible = false;      // EGL images and fences: the renderer's pictures can be shown here
bool g_rechazo = false;      // a buffer was refused before any was shown: the renderer was asked for pixels
bool g_destino_visto = false;  // a render target's picture has been shown (its buffers were sampled: no going back)
unsigned g_rechazos = 0;
bool g_descrito[2] = {};     // (the first buffer of each kind described in the log: a screen's, a render target's)
bool g_prueba_rechazo = false;  // MH4U_TEST_IMPORT_FAIL=1
bool g_externa = false;      // GL_TEXTURE_2D was refused: GL_TEXTURE_EXTERNAL_OES from then on
bool g_hay_externa = false;  // GL_OES_EGL_image_external
std::uint64_t g_cuadro = 0;

PFNEGLGETNATIVECLIENTBUFFERANDROIDPROC egl_cliente = nullptr;
PFNEGLCREATEIMAGEKHRPROC egl_crear_imagen = nullptr;
PFNEGLDESTROYIMAGEKHRPROC egl_borrar_imagen = nullptr;
PFNEGLCREATESYNCKHRPROC egl_crear_valla = nullptr;
PFNEGLDESTROYSYNCKHRPROC egl_borrar_valla = nullptr;
PFNEGLCLIENTWAITSYNCKHRPROC egl_esperar_valla = nullptr;
PFNGLEGLIMAGETARGETTEXTURE2DOESPROC gl_imagen_a_textura = nullptr;

bool Tiene(const char* lista, const char* nombre) {
    if (lista == nullptr) return false;
    const size_t n = std::strlen(nombre);
    for (const char* p = lista; (p = std::strstr(p, nombre)) != nullptr; p += n)
        if ((p == lista || p[-1] == ' ') && (p[n] == ' ' || p[n] == '\0')) return true;
    return false;
}

EGLDisplay Pantalla() { return eglGetCurrentDisplay(); }

// ======== the programs (their GLSL: zax_pantallas_glsl.h)

struct Programa {
    GLuint id = 0;
    GLint textura = -1, rect = -1, uv = -1, alfa = -1;
    GLint afin = -1, yinv = -1, tam = -1, inv = -1, forma = -1, volteo = -1, corte = -1;
    GLint e_sube = -1, e_baja = -1, e_resto = -1, s_sube = -1, s_baja = -1, s_resto = -1;
    GLint f0 = -1, f1 = -1, f2 = -1, fg = -1, nitidez = -1, ps1f = -1, ps1 = -1, ps1b = -1;
};

enum class Clase { Destino, Textura, Precorte, PrecorteLineal };  // (zax_glsl::Fragmento's order)

// The vertex arrays a draw of ours touches: our quad's corner (a_esquina, bound to it before linking), and the two SDL's GLES2
// renderer keeps for itself (its colour, always on as far as it knows; its texture coordinates, which it sets again after
// SDL_FlushRenderer)
constexpr GLuint kEsquina = 0, kColorSdl = 1, kUvSdl = 2;

GLuint Sombreador(GLenum tipo, const std::string& fuente, const char* que) {
    const GLuint s = glCreateShader(tipo);
    const char* texto = fuente.c_str();
    glShaderSource(s, 1, &texto, nullptr);
    glCompileShader(s);
    GLint bien = 0;
    glGetShaderiv(s, GL_COMPILE_STATUS, &bien);
    if (bien) return s;
    char registro[1024] = {};
    glGetShaderInfoLog(s, sizeof registro, nullptr, registro);
    std::fprintf(stderr, "[Error] Zax: screens: the %s shader: %s\n", que, registro);
    glDeleteShader(s);
    return 0;
}

// The program of a vertex and a fragment shader, linked; 0 (logged) when the driver refuses it. (The shaders stay attached:
// deleted by the caller, they go with the program. Taking them out after linking is legal, but some older Android drivers
// have misbehaved with it, and it would save next to nothing.)
GLuint Enlazar(const GLuint (&partes)[2], const char* que) {
    const GLuint id = glCreateProgram();
    for (const GLuint s : partes) glAttachShader(id, s);
    glBindAttribLocation(id, kEsquina, "a_esquina");
    glLinkProgram(id);
    GLint enlazado = GL_FALSE;
    glGetProgramiv(id, GL_LINK_STATUS, &enlazado);
    if (enlazado == GL_TRUE) return id;
    char motivo[1024] = {};
    glGetProgramInfoLog(id, sizeof motivo, nullptr, motivo);
    std::fprintf(stderr, "[Error] Zax: screens: the %s program: %s\n", que, motivo);
    glDeleteProgram(id);
    return 0;
}

// One program of `clase`; 0 in its id when it can't be made (logged)
Programa Hacer(Clase clase, bool externo, bool filtro, int ps1) {
    const std::string f = zax_glsl::Fragmento(static_cast<int>(clase), externo, filtro, ps1);
    const char* que = clase == Clase::Destino ? "target picture's" : clase == Clase::Textura ? "screen's" : "top screen's cut";
    Programa p;
    const GLuint partes[2] = {Sombreador(GL_VERTEX_SHADER, zax_glsl::kVertice, que), Sombreador(GL_FRAGMENT_SHADER, f, que)};
    if (partes[0] != 0 && partes[1] != 0) p.id = Enlazar(partes, que);
    for (const GLuint s : partes)
        if (s != 0) glDeleteShader(s);
    if (p.id == 0) return p;
    const auto u = [&](const char* nombre) { return glGetUniformLocation(p.id, nombre); };
    p.textura = u("u_textura"), p.rect = u("u_rect"), p.uv = u("u_uv"), p.alfa = u("u_alfa");
    p.afin = u("u_afin"), p.yinv = u("u_yinv"), p.tam = u("u_tam"), p.inv = u("u_inv"), p.forma = u("u_forma");
    p.volteo = u("u_volteo"), p.corte = u("u_corte");
    p.e_sube = u("u_e_sube"), p.e_baja = u("u_e_baja"), p.e_resto = u("u_e_resto");
    p.s_sube = u("u_s_sube"), p.s_baja = u("u_s_baja"), p.s_resto = u("u_s_resto");
    p.f0 = u("u_f0"), p.f1 = u("u_f1"), p.f2 = u("u_f2"), p.fg = u("u_fg");
    p.nitidez = u("u_nitidez"), p.ps1f = u("u_ps1f"), p.ps1 = u("u_ps1"), p.ps1b = u("u_ps1b");
    return p;
}

// The programs by their variant, made the first time each is asked for (none again after one failed, until the context
// is lost); [clase][externo][filtro][ps1]
struct Programas {
    Programa p[4][2][2][3];
    bool intentado[4][2][2][3] = {};
    GLuint esquinas = 0;  // a buffer of the quad's corners (0, 0), (1, 0), (0, 1), (1, 1)
} g_prog;

const Programa* Prog(Clase clase, bool externo, bool filtro, int ps1) {
    const int c = static_cast<int>(clase), e = externo ? 1 : 0, f = filtro ? 1 : 0;
    if (externo && !g_hay_externa) return nullptr;
    if (!g_prog.intentado[c][e][f][ps1]) {
        g_prog.intentado[c][e][f][ps1] = true;
        SDL_FlushRenderer(g_sdl);
        GLint antes = 0, buffer = 0;
        glGetIntegerv(GL_CURRENT_PROGRAM, &antes);
        glGetIntegerv(GL_ARRAY_BUFFER_BINDING, &buffer);
        g_prog.p[c][e][f][ps1] = Hacer(clase, externo, filtro, ps1);
        if (g_prog.esquinas == 0) {
            const float esquinas[] = {0, 0, 1, 0, 0, 1, 1, 1};
            glGenBuffers(1, &g_prog.esquinas);
            glBindBuffer(GL_ARRAY_BUFFER, g_prog.esquinas);
            glBufferData(GL_ARRAY_BUFFER, sizeof esquinas, esquinas, GL_STATIC_DRAW);
        }
        glBindBuffer(GL_ARRAY_BUFFER, static_cast<GLuint>(buffer));
        glUseProgram(static_cast<GLuint>(antes));
        std::fprintf(stderr, "[Info] Zax: screens: program %d/%d%s%s%s: %s\n", c, e, f ? " colour" : "",
                     ps1 == 1 ? " scaling" : ps1 == 2 ? " PS1" : "", e ? " (external)" : "",
                     g_prog.p[c][e][f][ps1].id != 0 ? "made" : "failed");
    }
    const Programa& p = g_prog.p[c][e][f][ps1];
    return p.id != 0 ? &p : nullptr;
}

// ======== the player's colour and the scaling

ZaxColor g_color{};
bool g_con_color = false;
ZaxMatrizColor g_matriz{};
std::atomic<int> g_nitidez{0};  // [Graphics] Sharpness with SmoothScale on; 100 with it off
int g_ps1 = 0;                  // 0 none, 1 sharp pixels (Brick), 2 the PS1 look
unsigned g_ps1_cuadros = 0;     // (the flicker's phase)
bool g_rapida = false;          // FastTopScreen

void UniformesColor(const Programa& p) {
    glUniform4fv(p.f0, 1, g_matriz.fila[0]);
    glUniform4fv(p.f1, 1, g_matriz.fila[1]);
    glUniform4fv(p.f2, 1, g_matriz.fila[2]);
    glUniform1f(p.fg, g_matriz.gamma);
}

// ======== the buffers imported

struct Importado {
    EGLImageKHR imagen = EGL_NO_IMAGE_KHR;
    SDL_Texture* textura = nullptr;  // SDL's, over it (a screen's buffer)
    GLuint nombre = 0;               // a GL texture of ours (a render target's, or GL_TEXTURE_EXTERNAL_OES): SDL won't delete it
    GLenum tipo = 0;
    int ancho = 0, alto = 0;
    std::uint64_t usado = 0;
    std::weak_ptr<const SharedPicture> mostrado;  // while it lives (a screen still shows it) the import stays
};
std::map<std::uint64_t, Importado> g_importados;  // by SharedPicture::BufferId

// A buffer GL refused: the first 3 logged, then the count at 10, 100, 1000... (a driver that refuses them all would log
// one a picture)
void Rechazo(const char* formato, ...) __attribute__((format(printf, 1, 2)));
void Rechazo(const char* formato, ...) {
    ++g_rechazos;
    if (g_rechazos <= 3) {
        va_list args;
        va_start(args, formato);
        std::vfprintf(stderr, formato, args);
        va_end(args);
        if (g_rechazos == 3) std::fprintf(stderr, "[Info] Zax: screens: the next refusals are counted, not logged\n");
        return;
    }
    unsigned decena = 10;
    while (decena < g_rechazos && decena <= 100000000u) decena *= 10;
    if (decena == g_rechazos) std::fprintf(stderr, "[Warning] Zax: screens: %u buffers refused so far\n", g_rechazos);
}

void Soltar(Importado& im) {
    if (im.textura != nullptr) SDL_DestroyTexture(im.textura);
    if (im.nombre != 0) glDeleteTextures(1, &im.nombre);
    if (im.imagen != EGL_NO_IMAGE_KHR) egl_borrar_imagen(Pantalla(), im.imagen);
    im = Importado{};
}

// How every picture of ours is read: bilinear, and nothing past its edges (as SDL sets its own with SDL_SCALEMODE_LINEAR)
void Lineal(GLenum tipo) {
    static constexpr GLenum kLectura[][2] = {{GL_TEXTURE_MIN_FILTER, GL_LINEAR}, {GL_TEXTURE_MAG_FILTER, GL_LINEAR},
                                             {GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE}, {GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE}};
    for (const auto& ajuste : kLectura) glTexParameteri(tipo, ajuste[0], static_cast<GLint>(ajuste[1]));
}

// The EGLImage given to a texture of ours of `tipo` (bound to unit 0 meanwhile, its binding put back); false: refused
bool Atar(GLenum tipo, GLuint nombre, EGLImageKHR imagen) {
    GLint antes = 0;
    glGetIntegerv(tipo == GL_TEXTURE_2D ? GL_TEXTURE_BINDING_2D : GL_TEXTURE_BINDING_EXTERNAL_OES, &antes);
    glBindTexture(tipo, nombre);
    while (glGetError() != GL_NO_ERROR) {
    }
    gl_imagen_a_textura(tipo, imagen);
    const bool bien = glGetError() == GL_NO_ERROR;
    if (bien) Lineal(tipo);
    glBindTexture(tipo, static_cast<GLuint>(antes));
    return bien;
}

// `imagen`'s buffer imported, the first time it's seen; null when it can't be
Importado* Importar(const SharedPicture& imagen) {
    const std::uint64_t id = imagen.BufferId();
    if (const auto it = g_importados.find(id); it != g_importados.end()) {
        it->second.usado = g_cuadro;
        return &it->second;
    }
    const bool destino = imagen.Target() != nullptr;
    const auto* buffer = static_cast<const AHardwareBuffer*>(imagen.HardwareBuffer());
    if (!g_descrito[destino ? 1 : 0]) {  // (what GL is given to import, in the log: when the screens stay black)
        g_descrito[destino ? 1 : 0] = true;
        AHardwareBuffer_Desc d{};
        AHardwareBuffer_describe(buffer, &d);
        std::fprintf(stderr, "[Info] Zax: screens: the first %s buffer: %ux%u, %u layer(s), format %u, stride %u, usage 0x%llx\n",
                     destino ? "render target's" : "screen", d.width, d.height, d.layers, d.format, d.stride,
                     static_cast<unsigned long long>(d.usage));
    }
    if (g_prueba_rechazo) {
        Rechazo("[Error] Zax: screens: MH4U_TEST_IMPORT_FAIL: a buffer refused (a test)\n");
        return nullptr;
    }
    SDL_FlushRenderer(g_sdl);
    Importado im;
    im.ancho = static_cast<int>(imagen.BufferWidth());
    im.alto = static_cast<int>(imagen.BufferHeight());
    const EGLClientBuffer cliente = egl_cliente(buffer);
    const EGLint atributos[] = {EGL_IMAGE_PRESERVED_KHR, EGL_TRUE, EGL_NONE};
    im.imagen = cliente != nullptr ? egl_crear_imagen(Pantalla(), EGL_NO_CONTEXT, EGL_NATIVE_BUFFER_ANDROID, cliente, atributos)
                                   : EGL_NO_IMAGE_KHR;
    if (im.imagen == EGL_NO_IMAGE_KHR) {
        Rechazo("[Error] Zax: screens: eglCreateImageKHR of a buffer failed (0x%x%s)\n", eglGetError(),
                cliente == nullptr ? "; the buffer had no client handle" : "");
        return nullptr;
    }
    GLint unidad = 0;
    glGetIntegerv(GL_ACTIVE_TEXTURE, &unidad);
    glActiveTexture(GL_TEXTURE0);
    if (destino) {  // a GL texture of ours, GL_TEXTURE_2D or else GL_TEXTURE_EXTERNAL_OES (each with its program)
        for (const GLenum tipo : {GLenum(GL_TEXTURE_2D), GLenum(GL_TEXTURE_EXTERNAL_OES)}) {
            if (im.nombre != 0 || (tipo == GL_TEXTURE_2D && g_externa)) continue;
            if (Prog(Clase::Destino, tipo != GL_TEXTURE_2D, false, 0) == nullptr) continue;
            GLuint nombre = 0;
            glGenTextures(1, &nombre);
            if (Atar(tipo, nombre, im.imagen)) {
                im.nombre = nombre, im.tipo = tipo;
            } else {
                glDeleteTextures(1, &nombre);
                Rechazo("[Info] Zax: screens: a render target's buffer as %s refused\n",
                        tipo == GL_TEXTURE_2D ? "GL_TEXTURE_2D" : "GL_TEXTURE_EXTERNAL_OES");
            }
        }
        glActiveTexture(static_cast<GLenum>(unidad));
        if (im.nombre == 0) {
            Soltar(im);
            return nullptr;
        }
        static bool dicho = false;
        if (!dicho) {
            dicho = true;
            std::fprintf(stderr, "[Info] Zax: screens: the top screen's render targets are shown (%s)\n",
                         im.tipo == GL_TEXTURE_2D ? "GL_TEXTURE_2D" : "GL_TEXTURE_EXTERNAL_OES");
        }
    } else {
        if (!g_externa) {  // SDL's texture, its storage the buffer from now on
            im.textura = SDL_CreateTexture(g_sdl, SDL_PIXELFORMAT_RGBA32, SDL_TEXTUREACCESS_STATIC, im.ancho, im.alto);
            if (im.textura != nullptr) {
                SDL_FlushRenderer(g_sdl);
                const GLuint nombre = static_cast<GLuint>(
                    SDL_GetNumberProperty(SDL_GetTextureProperties(im.textura), SDL_PROP_TEXTURE_OPENGLES2_TEXTURE_NUMBER, 0));
                GLint antes = 0;
                glGetIntegerv(GL_TEXTURE_BINDING_2D, &antes);
                glBindTexture(GL_TEXTURE_2D, nombre);
                while (glGetError() != GL_NO_ERROR) {
                }
                gl_imagen_a_textura(GL_TEXTURE_2D, im.imagen);
                const GLenum error = glGetError();
                glBindTexture(GL_TEXTURE_2D, static_cast<GLuint>(antes));
                if (nombre == 0 || error != GL_NO_ERROR) {
                    std::fprintf(stderr, "[Info] Zax: screens: a buffer as GL_TEXTURE_2D refused (0x%x): GL_TEXTURE_EXTERNAL_OES\n",
                                 error);
                    SDL_DestroyTexture(im.textura);
                    im.textura = nullptr;
                    g_externa = true;
                }
            }
        }
        if (im.textura == nullptr && g_externa) {  // ours as GL_TEXTURE_EXTERNAL_OES, and SDL's over it
            glGenTextures(1, &im.nombre);
            im.tipo = GL_TEXTURE_EXTERNAL_OES;
            GLint antes = 0;
            glGetIntegerv(GL_TEXTURE_BINDING_EXTERNAL_OES, &antes);
            glBindTexture(GL_TEXTURE_EXTERNAL_OES, im.nombre);
            while (glGetError() != GL_NO_ERROR) {
            }
            gl_imagen_a_textura(GL_TEXTURE_EXTERNAL_OES, im.imagen);
            const GLenum error = glGetError();
            glBindTexture(GL_TEXTURE_EXTERNAL_OES, static_cast<GLuint>(antes));
            if (error == GL_NO_ERROR) {
                const SDL_PropertiesID props = SDL_CreateProperties();
                SDL_SetNumberProperty(props, SDL_PROP_TEXTURE_CREATE_FORMAT_NUMBER, SDL_PIXELFORMAT_EXTERNAL_OES);
                SDL_SetNumberProperty(props, SDL_PROP_TEXTURE_CREATE_ACCESS_NUMBER, SDL_TEXTUREACCESS_STATIC);
                SDL_SetNumberProperty(props, SDL_PROP_TEXTURE_CREATE_WIDTH_NUMBER, im.ancho);
                SDL_SetNumberProperty(props, SDL_PROP_TEXTURE_CREATE_HEIGHT_NUMBER, im.alto);
                SDL_SetNumberProperty(props, SDL_PROP_TEXTURE_CREATE_OPENGLES2_TEXTURE_NUMBER, im.nombre);
                im.textura = SDL_CreateTextureWithProperties(g_sdl, props);
                SDL_DestroyProperties(props);
            } else {
                Rechazo("[Error] Zax: screens: a buffer as GL_TEXTURE_EXTERNAL_OES refused too (0x%x)\n", error);
            }
        }
        glActiveTexture(static_cast<GLenum>(unidad));
        if (im.textura == nullptr) {
            Soltar(im);
            return nullptr;
        }
        SDL_SetTextureScaleMode(im.textura, SDL_SCALEMODE_LINEAR);
        SDL_SetTextureBlendMode(im.textura, SDL_BLENDMODE_BLEND);
        static bool dicho = false;
        if (!dicho) {
            dicho = true;
            std::fprintf(stderr, "[Info] Zax: screens: shown from the renderer's buffers (%s)\n",
                         g_externa ? "GL_TEXTURE_EXTERNAL_OES" : "GL_TEXTURE_2D");
        }
    }
    im.usado = g_cuadro;
    return &g_importados.emplace(id, im).first->second;
}

// ======== the pictures' way: waiting for the GPU, shown, given back

// Pictures no longer shown, kept until the GL work queued before their fence (the work that read them) is done
struct Devuelta {
    Imagen imagen;
    EGLSyncKHR valla = EGL_NO_SYNC_KHR;
};
std::deque<Devuelta> g_devueltas;

struct Cifras {  // MH4U_PRESENT_STATS=1, every 5 s
    unsigned listas = 0, aplazadas = 0, presentes = 0;
    std::uint64_t presente_us = 0, presente_max = 0;
} g_cifras;
bool g_con_cifras = false;
std::chrono::steady_clock::time_point g_cifras_desde;

// Whether a sync file (an Android fence) has signalled, without waiting; none means there is nothing to wait for
bool Listo(int fd) {
    if (fd < 0) return true;
    pollfd vigia{};
    vigia.fd = fd;
    vigia.events = POLLIN;
    return poll(&vigia, 1, /*no wait*/ 0) > 0;  // (any event counts: an fd in error must not hold the picture back forever)
}

// Drops the waiting pictures [0, hasta) with their sync files, the newer ones kept in order
void Descartar(ZaxPantalla& p, int hasta) {
    hasta = std::min(hasta, p.esperando);
    for (int i = 0; i < hasta; ++i)
        if (p.espera_fd[i] >= 0) close(p.espera_fd[i]);
    for (int i = hasta; i < p.esperando; ++i) {
        p.espera[i - hasta] = std::move(p.espera[i]);
        p.espera_region[i - hasta] = p.espera_region[i];
        p.espera_fd[i - hasta] = p.espera_fd[i];
    }
    for (int i = p.esperando - hasta; i < p.esperando; ++i) {
        p.espera[i].reset();
        p.espera_fd[i] = -1;
    }
    p.esperando -= hasta;
}

// `imagen` isn't finished: it waits after the others (the main loop wakes when one is)
void Esperar(ZaxPantalla& p, const Imagen& imagen, const mh4n::present::ImageRegion& region) {
    for (int i = 0; i < p.esperando; ++i)
        if (p.espera[i] == imagen) return;
    ++g_cifras.aplazadas;
    if (p.esperando == ZaxPantalla::kEsperando) {  // (the oldest is the next one done: the second goes)
        if (p.espera_fd[1] >= 0) close(p.espera_fd[1]);
        for (int i = 2; i < p.esperando; ++i) {
            p.espera[i - 1] = std::move(p.espera[i]);
            p.espera_region[i - 1] = p.espera_region[i];
            p.espera_fd[i - 1] = p.espera_fd[i];
        }
        --p.esperando;
        p.espera[p.esperando].reset();
        p.espera_fd[p.esperando] = -1;
    }
    const int i = p.esperando++;
    p.espera[i] = imagen;
    p.espera_region[i] = region;
    p.espera_fd[i] = imagen->TakeSyncFd();
    mh4n::pacing::Mark(mh4n::pacing::kAppPending, p.espera_fd[i] >= 0 ? 1u : 0u);
}

// The picture no longer shown goes back to the renderer once the GL work queued so far (every frame that read it) is done
void Devolver(Imagen imagen) {
    if (imagen == nullptr) return;
    SDL_FlushRenderer(g_sdl);
    const EGLSyncKHR valla = egl_crear_valla(Pantalla(), EGL_SYNC_FENCE_KHR, nullptr);
    if (valla == EGL_NO_SYNC_KHR) {
        glFinish();  // (no fence: the GL work waited for here, once)
        return;
    }
    egl_esperar_valla(Pantalla(), valla, EGL_SYNC_FLUSH_COMMANDS_BIT_KHR, 0);  // (flushed, so the fence signals)
    g_devueltas.push_back(Devuelta{std::move(imagen), valla});
}

void SinCpu(ZaxPantalla& p) {
    if (p.textura_cpu != nullptr) SDL_DestroyTexture(p.textura_cpu);
    p.textura_cpu = nullptr;
    p.cpu_ancho = p.cpu_alto = 0;
    p.subidos.reset();
}

bool Mostrar(ZaxPantalla& p, const Imagen& imagen, const mh4n::present::ImageRegion& region, bool la_nueva) {
    if (!g_posible || imagen == nullptr) return false;
    if (imagen == p.imagen) return true;
    if (!imagen->Ready()) {  // its GPU work isn't done: it waits; an older one done meanwhile is newer than what's shown
        Esperar(p, imagen, region);
        for (int i = p.esperando - 1; i >= 0; --i) {
            if (!p.espera[i]->Ready()) continue;
            const Imagen hecha = p.espera[i];
            const mh4n::present::ImageRegion su_region = p.espera_region[i];
            Descartar(p, i + 1);
            return Mostrar(p, hecha, su_region, false);
        }
        return false;
    }
    if (la_nueva) Descartar(p, p.esperando);  // (this one or an older one is shown: none waits any more)
    const bool destino = imagen->Target() != nullptr;
    Importado* im = Importar(*imagen);
    if (im == nullptr || (!destino && im->textura == nullptr)) {
        // refused: before any of the renderer's buffers has been shown here, the renderer is asked for pixels instead
        // (the display reads it at its next VBlank, before more of its buffers come); after that what's shown stays
        if (!g_rechazo && !p.mostro_compartida && !g_destino_visto) {
            g_rechazo = true;
            mh4n::present::SetSharedPicturesRefused(true);
            std::fprintf(stderr, "[Warning] Zax: screens: this phone's GL refused the renderer's buffers: they come as pixels "
                                 "from now on\n");
        }
        return false;
    }
    ++g_cifras.listas;
    Devolver(std::move(p.imagen));
    im->mostrado = imagen;
    p.imagen = imagen;
    p.mostro_compartida = true;
    g_destino_visto = g_destino_visto || destino;
    p.textura = im->textura;  // (a render target's: none, we draw it)
    p.destino = destino;
    if (destino) {
        p.forma = *imagen->Target();
        p.gl_nombre = im->nombre;
        p.gl_tipo = im->tipo;
        p.buffer_ancho = im->ancho;
        p.buffer_alto = im->alto;
    }
    p.fuente = SDL_FRect{static_cast<float>(region.x), static_cast<float>(region.y), static_cast<float>(region.width),
                         static_cast<float>(region.height)};
    p.ancho = static_cast<int>(region.width);
    p.alto = static_cast<int>(region.height);
    SinCpu(p);
    return true;
}

// ======== drawing

// The layout's and the colour depths' uniforms of a target's program
void UniformesForma(const Programa& g, const ZaxPantalla& p) {
    const mh4n::present::TargetLayout& f = p.forma;
    glUniform4f(g.tam, static_cast<float>(f.UprightWidth()), static_cast<float>(f.UprightHeight()),
                static_cast<float>(p.buffer_ancho), static_cast<float>(p.buffer_alto));
    glUniform4f(g.forma, static_cast<float>(f.scale), static_cast<float>(f.row_pixels), static_cast<float>(f.rows),
                static_cast<float>(f.first));
    glUniform1f(g.volteo, f.flip ? 1.0f : 0.0f);
    glUniform2f(g.inv, 1.0f / static_cast<float>(p.buffer_ancho), 1.0f / static_cast<float>(p.buffer_alto));
    // each depth b (4 to 8 bits): 2^(8 - b), 2^(b - 8), 2^(8 - 2b), all exact; 8 bits: nothing cut
    bool corta_e = false, corta_s = false;
    float e[3][3], s[3][3];
    for (int c = 0; c < 3; ++c) {
        const int be = std::clamp<int>(f.bits_in[c], 4, 8), bs = std::clamp<int>(f.bits_out[c], 4, 8);
        corta_e |= be < 8;
        corta_s |= bs < 8;
        e[0][c] = std::ldexp(1.0f, 8 - be), e[1][c] = std::ldexp(1.0f, be - 8), e[2][c] = std::ldexp(1.0f, 8 - 2 * be);
        s[0][c] = std::ldexp(1.0f, 8 - bs), s[1][c] = std::ldexp(1.0f, bs - 8), s[2][c] = std::ldexp(1.0f, 8 - 2 * bs);
    }
    glUniform2f(g.corte, corta_e ? 1.0f : 0.0f, corta_e || corta_s ? 1.0f : 0.0f);
    glUniform3fv(g.e_sube, 1, e[0]);
    glUniform3fv(g.e_baja, 1, e[1]);
    glUniform3fv(g.e_resto, 1, e[2]);
    glUniform3fv(g.s_sube, 1, s[0]);
    glUniform3fv(g.s_baja, 1, s[1]);
    glUniform3fv(g.s_resto, 1, s[2]);
}

// The quad into `dst` of what's bound now (the window: y down; an SDL render target, `en_textura`: y up)
void UniformesQuad(const Programa& g, const SDL_FRect& dst, int w, int h, bool en_textura) {
    const float x0 = 2.0f * dst.x / w - 1.0f, x1 = 2.0f * (dst.x + dst.w) / w - 1.0f;
    const float y0 = en_textura ? 2.0f * dst.y / h - 1.0f : 1.0f - 2.0f * dst.y / h;
    const float y1 = en_textura ? 2.0f * (dst.y + dst.h) / h - 1.0f : 1.0f - 2.0f * (dst.y + dst.h) / h;
    glUniform4f(g.rect, x0, y0, x1, y1);
}

// What every draw of ours sets first: the program, with its picture on unit 0; the whole w x h target without a cut; and
// SDL's own blend (the picture's alpha over what's there, as SDL_BLENDMODE_BLEND) or none
void Preparar(const Programa& g, GLenum tipo, GLuint textura, int w, int h, bool mezcla) {
    glUseProgram(g.id);
    glActiveTexture(GL_TEXTURE0);
    glBindTexture(tipo, textura);
    glUniform1i(g.textura, 0);
    glViewport(0, 0, w, h);
    glDisable(GL_SCISSOR_TEST);
    if (!mezcla) {
        glDisable(GL_BLEND);
        return;
    }
    glEnable(GL_BLEND);
    glBlendEquation(GL_FUNC_ADD);
    glBlendFuncSeparate(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA, GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
}

// Our quad over the whole target (two triangles from our corners' buffer), with SDL's two arrays off while it draws
void Cuadro() {
    glDisableVertexAttribArray(kColorSdl);
    glDisableVertexAttribArray(kUvSdl);
    glBindBuffer(GL_ARRAY_BUFFER, g_prog.esquinas);
    glVertexAttribPointer(kEsquina, 2, GL_FLOAT, GL_FALSE, 0, nullptr);
    glEnableVertexAttribArray(kEsquina);
    glDrawArrays(GL_TRIANGLE_STRIP, 0, 4);
}

// One draw of a program of ours in SDL's order: its queue to GL first, then ours, and SDL's state left as it believes it
// is: no buffer of ours bound, its colour array on, no texture of ours on unit 0. `uniformes` sets the program's own.
template <typename F>
void Dibujar(const Programa& g, GLenum tipo, GLuint textura, int w, int h, bool mezcla, F&& uniformes) {
    SDL_FlushRenderer(g_sdl);
    Preparar(g, tipo, textura, w, h, mezcla);
    uniformes();
    Cuadro();
    glBindBuffer(GL_ARRAY_BUFFER, 0);
    glEnableVertexAttribArray(kColorSdl);
    glBindTexture(tipo, 0);
}

// ---- FastTopScreen's cut picture (the top screen's and the touch screen's: a frame draws both without waiting)
struct Cortada {
    GLuint fbo = 0, textura = 0;
    int ancho = 0, alto = 0;
} g_cortada[2];
bool g_cortada_mal = false;

// Every GL state the cut's own pass changes, put back afterwards (SDL's cache of them stays true)
struct EstadoGl {
    GLint fbo = 0, vista[4] = {}, programa = 0, unidad = 0, t2d = 0, text = 0, buffer = 0;
    GLboolean recorte = GL_FALSE, mezcla = GL_FALSE;
    GLfloat borrado[4] = {};
    GLint activos[3] = {}, a0_buffer = 0, a0_tam = 4, a0_tipo = GL_FLOAT, a0_norm = 0, a0_paso = 0;
    void* a0_dato = nullptr;
    bool externa = false;
    explicit EstadoGl(bool ext) : externa(ext) {
        glGetIntegerv(GL_FRAMEBUFFER_BINDING, &fbo);
        glGetIntegerv(GL_VIEWPORT, vista);
        glGetIntegerv(GL_CURRENT_PROGRAM, &programa);
        glGetIntegerv(GL_ACTIVE_TEXTURE, &unidad);
        glActiveTexture(GL_TEXTURE0);
        glGetIntegerv(GL_TEXTURE_BINDING_2D, &t2d);
        if (externa) glGetIntegerv(GL_TEXTURE_BINDING_EXTERNAL_OES, &text);
        glGetIntegerv(GL_ARRAY_BUFFER_BINDING, &buffer);
        recorte = glIsEnabled(GL_SCISSOR_TEST);
        mezcla = glIsEnabled(GL_BLEND);
        glGetFloatv(GL_COLOR_CLEAR_VALUE, borrado);
        for (GLuint i = 0; i < 3; ++i) glGetVertexAttribiv(i, GL_VERTEX_ATTRIB_ARRAY_ENABLED, &activos[i]);
        glGetVertexAttribiv(0, GL_VERTEX_ATTRIB_ARRAY_BUFFER_BINDING, &a0_buffer);
        glGetVertexAttribiv(0, GL_VERTEX_ATTRIB_ARRAY_SIZE, &a0_tam);
        glGetVertexAttribiv(0, GL_VERTEX_ATTRIB_ARRAY_TYPE, &a0_tipo);
        glGetVertexAttribiv(0, GL_VERTEX_ATTRIB_ARRAY_NORMALIZED, &a0_norm);
        glGetVertexAttribiv(0, GL_VERTEX_ATTRIB_ARRAY_STRIDE, &a0_paso);
        glGetVertexAttribPointerv(0, GL_VERTEX_ATTRIB_ARRAY_POINTER, &a0_dato);
    }
    ~EstadoGl() {
        glBindFramebuffer(GL_FRAMEBUFFER, static_cast<GLuint>(fbo));
        glViewport(vista[0], vista[1], vista[2], vista[3]);
        glUseProgram(static_cast<GLuint>(programa));
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D, static_cast<GLuint>(t2d));
        if (externa) glBindTexture(GL_TEXTURE_EXTERNAL_OES, static_cast<GLuint>(text));
        glActiveTexture(static_cast<GLenum>(unidad));
        glBindBuffer(GL_ARRAY_BUFFER, static_cast<GLuint>(a0_buffer));
        glVertexAttribPointer(0, a0_tam, static_cast<GLenum>(a0_tipo), a0_norm ? GL_TRUE : GL_FALSE, a0_paso, a0_dato);
        glBindBuffer(GL_ARRAY_BUFFER, static_cast<GLuint>(buffer));
        for (GLuint i = 0; i < 3; ++i) {
            if (activos[i]) glEnableVertexAttribArray(i);
            else glDisableVertexAttribArray(i);
        }
        if (recorte) glEnable(GL_SCISSOR_TEST);
        else glDisable(GL_SCISSOR_TEST);
        if (mezcla) glEnable(GL_BLEND);
        else glDisable(GL_BLEND);
        glClearColor(borrado[0], borrado[1], borrado[2], borrado[3]);
    }
};

// The cut picture of `p` (its upright size, each texel turned and cut once) into g_cortada[cual]; false: not made
bool Cortar(const ZaxPantalla& p, int cual) {
    const bool ext = p.gl_tipo == GL_TEXTURE_EXTERNAL_OES;
    const Programa* g = g_cortada_mal ? nullptr : Prog(Clase::Precorte, ext, false, 0);
    const Programa* lineal = g != nullptr ? Prog(Clase::PrecorteLineal, false, false, 0) : nullptr;
    const int w = static_cast<int>(p.forma.UprightWidth()), h = static_cast<int>(p.forma.UprightHeight());
    if (lineal == nullptr || w <= 0 || h <= 0 || p.buffer_ancho <= 0 || p.buffer_alto <= 0) return false;
    const EstadoGl guardado(ext);  // (put back when this returns)
    Cortada& c = g_cortada[cual];
    if (c.textura == 0 || c.ancho != w || c.alto != h) {
        if (c.textura == 0) glGenTextures(1, &c.textura);
        if (c.fbo == 0) glGenFramebuffers(1, &c.fbo);
        glBindTexture(GL_TEXTURE_2D, c.textura);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA, w, h, 0, GL_RGBA, GL_UNSIGNED_BYTE, nullptr);
        Lineal(GL_TEXTURE_2D);
        glBindFramebuffer(GL_FRAMEBUFFER, c.fbo);
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, c.textura, 0);
        const bool bien = glCheckFramebufferStatus(GL_FRAMEBUFFER) == GL_FRAMEBUFFER_COMPLETE;
        c.ancho = w, c.alto = h;
        std::fprintf(stderr, "[Info] Zax: screens: the top screen's cut picture %dx%d %s\n", w, h,
                     bien ? "is ready" : "was refused by the driver: not tried again");
        if (!bien) {
            g_cortada_mal = true;
            return false;
        }
    }
    glBindFramebuffer(GL_FRAMEBUFFER, c.fbo);
    Preparar(*g, p.gl_tipo, p.gl_nombre, w, h, /*mezcla*/ false);
    glClearColor(0.0f, 0.0f, 0.0f, 1.0f);
    glClear(GL_COLOR_BUFFER_BIT);  // (all of it is drawn: nothing to load on a tiler)
    glUniform4f(g->rect, -1.0f, -1.0f, 1.0f, 1.0f);  // (the whole cut picture)
    UniformesForma(*g, p);
    Cuadro();
    glBindTexture(p.gl_tipo, 0);
    return true;
}

// A render target's picture into `dst` of what's bound now (`w` x `h`: the window, or with `en_textura` an SDL render
// target, whose rows SDL keeps the other way up)
void DibujarDestino(const ZaxPantalla& p, const SDL_FRect& dst, int w, int h, bool en_textura, Uint8 alfa, bool color, int ps1,
                    float fase) {
    if (p.gl_nombre == 0 || dst.w <= 0 || dst.h <= 0 || w <= 0 || h <= 0) return;
    const bool ext = p.gl_tipo == GL_TEXTURE_EXTERNAL_OES;
    if (color && Prog(Clase::Destino, ext, true, 0) == nullptr) color = false;  // (then without it)
    if (ps1 != 0 && Prog(Clase::Destino, ext, color, ps1) == nullptr) ps1 = 0;
    // FastTopScreen: its colours are cut (MH4U's framebuffer is RGB565: always), and it isn't one texel a pixel (then the
    // window's own program reads one texel a pixel anyway). (0.2.0-beta 135, Zax: «consigamos menos ms») with the player's
    // colour and the sharp scaling too, and on as it comes: the window's own program read and cut four texels for each
    // of its pixels (the POCO X5 Pro: 4.8 ms of its GPU a frame, the same at ×2 and ×3); the cut picture takes them once a
    // picture, at the picture's size. Not with the PS1 look's blocks, nor where a window pixel averages several texels
    // (Promedio: over 1.25 texels a pixel), where the window's own program stays. [Graphics] FastTopScreen=off: always it.
    // The top screen only: it is the frame's first draw, so its cut picture's pass comes before the window's own (SDL's
    // clear still waits in its queue); the touch screen's, drawn later, would split the window's pass on a tiled GPU
    // (its tiles written out and read back), which would cost more than it saves.
    bool cortada = false;
    const int cual = p.arriba ? 0 : 1;
    const float pie = std::max(std::fabs(p.fuente.w / dst.w), std::fabs(p.fuente.h / dst.h));
    if (p.arriba && g_rapida && ps1 != 2 && pie <= 1.25f && !g_cortada_mal && !(p.fuente.w == dst.w && p.fuente.h == dst.h) &&
        Prog(Clase::PrecorteLineal, false, color, ps1) != nullptr) {
        bool cortes = false;
        for (int c = 0; c < 3; ++c) cortes |= p.forma.bits_in[c] < 8 || p.forma.bits_out[c] < 8;
        cortada = cortes && Cortar(p, cual);
    }
    const Programa* g = cortada ? Prog(Clase::PrecorteLineal, false, color, ps1) : Prog(Clase::Destino, ext, color, ps1);
    if (g == nullptr) return;
    Dibujar(*g, cortada ? GLenum(GL_TEXTURE_2D) : GLenum(p.gl_tipo), cortada ? g_cortada[cual].textura : p.gl_nombre, w, h,
            alfa < 255, [&] {
                UniformesQuad(*g, dst, w, h, en_textura);
                // the upright picture's texel coordinates at a fragment's centre, as SDL interpolates them over the quad
                const float ax = p.fuente.w / dst.w, ay = p.fuente.h / dst.h;
                glUniform4f(g->afin, ax, p.fuente.x - dst.x * ax, ay, p.fuente.y - dst.y * ay);
                glUniform2f(g->yinv, en_textura ? 1.0f : -1.0f, en_textura ? 0.0f : static_cast<float>(h));
                glUniform1f(g->alfa, alfa / 255.0f);
                UniformesForma(*g, p);
                if (cortada)  // (the cut picture's texels: its own size)
                    glUniform2f(g->inv, 1.0f / static_cast<float>(g_cortada[cual].ancho), 1.0f / static_cast<float>(g_cortada[cual].alto));
                if (color) UniformesColor(*g);
                if (ps1 == 1) glUniform1f(g->nitidez, g_ps1 == 1 ? 1.0f : g_nitidez.load() * 0.01f);
                if (ps1 == 2) glUniform1f(g->ps1f, fase);
            });
}

// One of SDL's textures (`p.textura`) drawn by us: with the player's colour, the scaling or PS1 style, sampled as SDL
// would (the same quad and part, linear, clamped, its blend mode and alpha). False: not drawn (SDL draws it as it is).
bool DibujarTextura(const ZaxPantalla& p, const SDL_FRect& dst, int w, int h, Uint8 alfa, int ps1, float fase) {
    if (dst.w <= 0 || dst.h <= 0 || w <= 0 || h <= 0 || p.fuente.w <= 0 || p.fuente.h <= 0) return false;
    const SDL_PropertiesID props = SDL_GetTextureProperties(p.textura);
    const GLuint nombre = static_cast<GLuint>(SDL_GetNumberProperty(props, SDL_PROP_TEXTURE_OPENGLES2_TEXTURE_NUMBER, 0));
    const GLenum tipo =
        static_cast<GLenum>(SDL_GetNumberProperty(props, SDL_PROP_TEXTURE_OPENGLES2_TEXTURE_TARGET_NUMBER, GL_TEXTURE_2D));
    float tw = 0, th = 0;
    if (nombre == 0 || !SDL_GetTextureSize(p.textura, &tw, &th) || tw <= 0 || th <= 0) return false;
    const bool ext = tipo == GL_TEXTURE_EXTERNAL_OES;
    bool color = g_con_color && Prog(Clase::Textura, ext, true, 0) != nullptr;
    const Programa* g = Prog(Clase::Textura, ext, color, ps1);
    if (g == nullptr && color) g = Prog(Clase::Textura, ext, color = false, ps1);
    if (g == nullptr || (!color && ps1 == 0)) return false;
    SDL_BlendMode modo = SDL_BLENDMODE_NONE;
    SDL_GetTextureBlendMode(p.textura, &modo);
    SDL_FlushRenderer(g_sdl);
    glActiveTexture(GL_TEXTURE0);
    glBindTexture(tipo, nombre);
    Lineal(tipo);  // (SDL's texture: read as SDL itself sets every screen texture)
    Dibujar(*g, tipo, nombre, w, h, modo == SDL_BLENDMODE_BLEND, [&] {
        UniformesQuad(*g, dst, w, h, false);
        glUniform4f(g->uv, p.fuente.x / tw, p.fuente.y / th, (p.fuente.x + p.fuente.w) / tw, (p.fuente.y + p.fuente.h) / th);
        glUniform1f(g->alfa, alfa / 255.0f);
        glUniform4f(g->ps1, tw, th, p.fuente.h / 240.0f, 0.0f);
        glUniform4f(g->ps1b, p.fuente.x, p.fuente.y, dst.w / p.fuente.w, dst.h / p.fuente.h);
        if (ps1 == 1) glUniform1f(g->nitidez, g_ps1 == 1 ? 1.0f : g_nitidez.load() * 0.01f);
        if (ps1 == 2) glUniform1f(g->ps1f, fase);
        if (color) UniformesColor(*g);
    });
    return true;
}

// ======== MH4U_GL_TIMER=1: the window's GL time a frame (GL_EXT_disjoint_timer_query), read a few frames later
struct Reloj {
    bool activo = false, abierto = false;
    PFNGLGENQUERIESEXTPROC hacer = nullptr;
    PFNGLBEGINQUERYEXTPROC empezar = nullptr;
    PFNGLENDQUERYEXTPROC acabar = nullptr;
    PFNGLGETQUERYOBJECTIVEXTPROC listo = nullptr;
    PFNGLGETQUERYOBJECTUI64VEXTPROC valor = nullptr;
    static constexpr int kN = 8;
    GLuint q[kN] = {};
    int siguiente = 0, viejo = 0, pendientes = 0;
    std::uint64_t suma_ns = 0, cuadros = 0;
} g_reloj;

void RelojIniciar() {
    const char* v = std::getenv("MH4U_GL_TIMER");
    if (v == nullptr || *v != '1') return;
    if (!Tiene(reinterpret_cast<const char*>(glGetString(GL_EXTENSIONS)), "GL_EXT_disjoint_timer_query")) {
        std::fprintf(stderr, "[Info] Zax: screens: MH4U_GL_TIMER: no GL_EXT_disjoint_timer_query\n");
        return;
    }
    Reloj& r = g_reloj;
    r.hacer = reinterpret_cast<PFNGLGENQUERIESEXTPROC>(eglGetProcAddress("glGenQueriesEXT"));
    r.empezar = reinterpret_cast<PFNGLBEGINQUERYEXTPROC>(eglGetProcAddress("glBeginQueryEXT"));
    r.acabar = reinterpret_cast<PFNGLENDQUERYEXTPROC>(eglGetProcAddress("glEndQueryEXT"));
    r.listo = reinterpret_cast<PFNGLGETQUERYOBJECTIVEXTPROC>(eglGetProcAddress("glGetQueryObjectivEXT"));
    r.valor = reinterpret_cast<PFNGLGETQUERYOBJECTUI64VEXTPROC>(eglGetProcAddress("glGetQueryObjectui64vEXT"));
    if (!r.hacer || !r.empezar || !r.acabar || !r.listo || !r.valor) return;
    r.hacer(Reloj::kN, r.q);
    r.activo = true;
    std::fprintf(stderr, "[Info] Zax: screens: MH4U_GL_TIMER: the window's frames timed on the GPU\n");
}

void RelojRecoger() {
    Reloj& r = g_reloj;
    while (r.pendientes > 0) {
        GLint hay = 0;
        r.listo(r.q[r.viejo], GL_QUERY_RESULT_AVAILABLE_EXT, &hay);
        if (!hay) break;
        GLuint64 ns = 0;
        r.valor(r.q[r.viejo], GL_QUERY_RESULT_EXT, &ns);
        GLint roto = 0;
        glGetIntegerv(GL_GPU_DISJOINT_EXT, &roto);
        if (!roto) {
            r.suma_ns += ns, ++r.cuadros;
            mh4n::pacing::Mark(mh4n::pacing::kAppTopGpu, static_cast<std::uint32_t>(std::min<GLuint64>(ns, 0xFFFFFFFFu)));
        }
        r.viejo = (r.viejo + 1) % Reloj::kN;
        --r.pendientes;
    }
}

}  // namespace

bool zax_pantallas_iniciar(SDL_Renderer* renderer) {
    g_sdl = renderer;
    g_posible = g_rechazo = g_destino_visto = false;
    g_rechazos = 0;
    g_descrito[0] = g_descrito[1] = false;
    mh4n::present::SetSharedPicturesRefused(false);
    const char* prueba = std::getenv("MH4U_TEST_IMPORT_FAIL");
    g_prueba_rechazo = prueba != nullptr && *prueba == '1';
    const char* nombre = SDL_GetRendererName(renderer);
    if (nombre == nullptr || std::strcmp(nombre, "opengles2") != 0) {
        std::fprintf(stderr, "[Info] Zax: screens: SDL's renderer is %s: the screens come as pixels\n", nombre ? nombre : "?");
        return false;
    }
    SDL_FlushRenderer(renderer);
    const EGLDisplay d = eglGetCurrentDisplay();
    const auto gl = [](GLenum que) {
        const char* s = reinterpret_cast<const char*>(glGetString(que));
        return s != nullptr ? s : "?";
    };
    const auto egl = [d](EGLint que) {
        const char* s = d != EGL_NO_DISPLAY ? eglQueryString(d, que) : nullptr;
        return s != nullptr ? s : "?";
    };
    std::fprintf(stderr, "[Info] Zax: screens: SDL's %s: GL \"%s\" on \"%s\", GLSL \"%s\"; EGL \"%s\" of \"%s\"\n", nombre,
                 gl(GL_VERSION), gl(GL_RENDERER), gl(GL_SHADING_LANGUAGE_VERSION), egl(EGL_VERSION), egl(EGL_VENDOR));
    if (g_prueba_rechazo) std::fprintf(stderr, "[Warning] Zax: screens: MH4U_TEST_IMPORT_FAIL=1: every buffer refused (a test)\n");
    if (d == EGL_NO_DISPLAY) {
        std::fprintf(stderr, "[Info] Zax: screens: no EGL display: the screens come as pixels\n");
        return false;
    }
    const char* egl_ext = eglQueryString(d, EGL_EXTENSIONS);
    const char* gl_ext = reinterpret_cast<const char*>(glGetString(GL_EXTENSIONS));
    const bool imagenes = Tiene(egl_ext, "EGL_KHR_image_base") && Tiene(egl_ext, "EGL_ANDROID_image_native_buffer") &&
                          Tiene(egl_ext, "EGL_ANDROID_get_native_client_buffer") && Tiene(gl_ext, "GL_OES_EGL_image");
    const bool vallas = Tiene(egl_ext, "EGL_KHR_fence_sync");
    g_hay_externa = Tiene(gl_ext, "GL_OES_EGL_image_external");
    const auto proc = [](const char* n) { return eglGetProcAddress(n); };
    egl_cliente = reinterpret_cast<PFNEGLGETNATIVECLIENTBUFFERANDROIDPROC>(proc("eglGetNativeClientBufferANDROID"));
    egl_crear_imagen = reinterpret_cast<PFNEGLCREATEIMAGEKHRPROC>(proc("eglCreateImageKHR"));
    egl_borrar_imagen = reinterpret_cast<PFNEGLDESTROYIMAGEKHRPROC>(proc("eglDestroyImageKHR"));
    egl_crear_valla = reinterpret_cast<PFNEGLCREATESYNCKHRPROC>(proc("eglCreateSyncKHR"));
    egl_borrar_valla = reinterpret_cast<PFNEGLDESTROYSYNCKHRPROC>(proc("eglDestroySyncKHR"));
    egl_esperar_valla = reinterpret_cast<PFNEGLCLIENTWAITSYNCKHRPROC>(proc("eglClientWaitSyncKHR"));
    gl_imagen_a_textura = reinterpret_cast<PFNGLEGLIMAGETARGETTEXTURE2DOESPROC>(proc("glEGLImageTargetTexture2DOES"));
    g_posible = imagenes && vallas && egl_cliente && egl_crear_imagen && egl_borrar_imagen && egl_crear_valla &&
                egl_borrar_valla && egl_esperar_valla && gl_imagen_a_textura;
    const char* cifras = std::getenv("MH4U_PRESENT_STATS");
    g_con_cifras = cifras != nullptr && *cifras == '1';
    g_cifras_desde = std::chrono::steady_clock::now();
    if (g_posible) {
        RelojIniciar();
        // the render targets' pictures are ours to turn: without that program the renderer turns them itself (it reads
        // MH4N_TARGET_SCREENS once, when the game starts, after this)
        if (Prog(Clase::Destino, false, false, 0) == nullptr) {
            setenv("MH4N_TARGET_SCREENS", "0", 1);
            std::fprintf(stderr, "[Info] Zax: screens: no program for the render targets: the renderer turns them (MH4N_TARGET_SCREENS=0)\n");
        }
    }
    std::fprintf(stderr, "[Info] Zax: screens: the renderer's pictures %s (EGL images %s, fences %s)\n",
                 g_posible ? "shown as they are" : "can't be shown: pixels instead", imagenes ? "yes" : "no", vallas ? "yes" : "no");
    return g_posible;
}

namespace {
std::atomic<bool> g_aviso_mapas{false};
}

extern "C" void zax_pantallas_sin_compartir(void) {
    if (!g_posible || mh4n::present::SharedPicturesRefused()) return;
    mh4n::present::SetSharedPicturesRefused(true);
    g_aviso_mapas.store(true);
}

bool zax_pantallas_aviso_mapas() { return g_aviso_mapas.exchange(false); }

bool zax_pantalla_mostrar(ZaxPantalla& p, const Imagen& imagen, const mh4n::present::ImageRegion& region) {
    return Mostrar(p, imagen, region, true);
}

void zax_pantalla_pixeles(ZaxPantalla& p, const std::shared_ptr<const std::vector<std::uint8_t>>& pixeles, int ancho, int alto) {
    if (pixeles == nullptr || pixeles == p.subidos) return;
    if (p.textura_cpu == nullptr || p.cpu_ancho != ancho || p.cpu_alto != alto) {
        if (p.textura_cpu != nullptr) SDL_DestroyTexture(p.textura_cpu);
        p.textura_cpu = SDL_CreateTexture(g_sdl, SDL_PIXELFORMAT_RGBA32, SDL_TEXTUREACCESS_STREAMING, ancho, alto);
        if (p.textura_cpu == nullptr) return;
        SDL_SetTextureScaleMode(p.textura_cpu, SDL_SCALEMODE_LINEAR);
        p.cpu_ancho = ancho, p.cpu_alto = alto;
    }
    SDL_UpdateTexture(p.textura_cpu, nullptr, pixeles->data(), ancho * 4);
    Descartar(p, p.esperando);
    p.subidos = pixeles;
    p.textura = p.textura_cpu;
    p.destino = false;
    p.fuente = SDL_FRect{0, 0, static_cast<float>(ancho), static_cast<float>(alto)};
    p.ancho = ancho, p.alto = alto;
    if (p.imagen != nullptr && g_posible) Devolver(std::move(p.imagen));
    p.imagen.reset();
}

void zax_pantalla_dibujar(ZaxPantalla& p, const SDL_FRect& dst, int win_w, int win_h, Uint8 alfa) {
    // PS1 style and the scaling go on the top screen alone, and not while the 3D's facets effect draws its own
    const bool facetas = mh4n::facet_strength.load(std::memory_order_relaxed) != 0;
    const int ps1 = p.arriba && !facetas ? (g_ps1 != 0 ? g_ps1 : g_nitidez.load() > 0 ? 1 : 0) : 0;
    const float fase = ps1 == 2 && (g_ps1_cuadros++ & 1) != 0 ? 1.0f : 0.0f;
    if (p.destino) {
        DibujarDestino(p, dst, win_w, win_h, false, alfa, g_con_color, ps1, fase);
    } else if (p.textura != nullptr) {
        if ((g_con_color || ps1 != 0) && DibujarTextura(p, dst, win_w, win_h, alfa, ps1, fase)) return;
        SDL_SetTextureAlphaMod(p.textura, alfa);
        SDL_RenderTexture(g_sdl, p.textura, &p.fuente, &dst);
    }
}

void zax_pantalla_dibujar_parte(ZaxPantalla& p, float l, float t, float r, float b, const SDL_FRect& dst, int win_w,
                                int win_h, Uint8 alfa) {
    const SDL_FRect todo = p.fuente;
    if (todo.w <= 0 || todo.h <= 0 || r <= l || b <= t) return;
    p.fuente = SDL_FRect{todo.x + todo.w * l, todo.y + todo.h * t, todo.w * (r - l), todo.h * (b - t)};
    zax_pantalla_dibujar(p, dst, win_w, win_h, alfa);
    p.fuente = todo;
}

void zax_pantalla_derecha(ZaxPantalla& p, int w, int h) {
    const SDL_FRect todo{0, 0, static_cast<float>(w), static_cast<float>(h)};
    if (p.destino) {
        DibujarDestino(p, todo, w, h, true, 255, false, 0, 0.0f);
    } else if (p.textura != nullptr) {
        SDL_SetTextureAlphaMod(p.textura, 255);
        SDL_RenderTexture(g_sdl, p.textura, &p.fuente, &todo);
    }
}

void zax_pantallas_color(const ZaxColor& color) {
    static unsigned aplicado = ~0u;
    const unsigned calibracion = zax_image::state.load(std::memory_order_relaxed);
    if (calibracion == aplicado && std::memcmp(&color, &g_color, sizeof color) == 0) return;
    aplicado = calibracion;
    g_color = color;
    g_con_color = zax_image::matrix(color, calibracion, &g_matriz);
}

void zax_pantallas_muestreo(bool suave, int nitidez) { g_nitidez.store(suave ? std::clamp(nitidez, 0, 100) : 100); }

void zax_pantallas_ps1(bool filtro, bool nitido) {
    const int modo = filtro ? 2 : nitido ? 1 : 0;
    if (modo != g_ps1)
        std::fprintf(stderr, "[Info] Zax: screens: the top screen %s\n",
                     modo == 2 ? "in the PS1 look" : modo == 1 ? "with crisp pixels (the Brick profile)" : "untouched");
    g_ps1 = modo;
}

void zax_pantallas_rapida(bool si) {
    if (si != g_rapida) std::fprintf(stderr, "[Info] Zax: screens: the top screen's scaling %s\n", si ? "fast (FastTopScreen)" : "exact");
    g_rapida = si;
}

bool zax_pantallas_con_color() { return g_con_color; }
bool zax_pantallas_con_ps1() { return g_ps1 != 0; }
int zax_pantallas_nitidez() { return g_nitidez.load(); }

void zax_pantallas_cuadro_empieza() {
    Reloj& r = g_reloj;
    if (!r.activo || r.abierto) return;
    RelojRecoger();
    if (r.pendientes == Reloj::kN) return;  // (all still on the GPU: this frame goes untimed)
    SDL_FlushRenderer(g_sdl);
    r.empezar(GL_TIME_ELAPSED_EXT, r.q[r.siguiente]);
    r.abierto = true;
}

void zax_pantallas_cuadro_acaba() {
    Reloj& r = g_reloj;
    if (!r.activo || !r.abierto) return;
    SDL_FlushRenderer(g_sdl);
    r.acabar(GL_TIME_ELAPSED_EXT);
    r.abierto = false;
    r.siguiente = (r.siguiente + 1) % Reloj::kN;
    ++r.pendientes;
}

void zax_pantallas_presentado(std::uint64_t us) {
    ++g_cifras.presentes;
    g_cifras.presente_us += us;
    g_cifras.presente_max = std::max(g_cifras.presente_max, us);
}

void zax_pantallas_cuadro_hecho() {
    if (!g_posible) return;
    ++g_cuadro;
    if (g_con_cifras && std::chrono::steady_clock::now() - g_cifras_desde >= std::chrono::seconds(5)) {
        const Cifras& c = g_cifras;
        std::fprintf(stderr, "[Info] Zax: screens in 5 s: %u shown, %u waited for the GPU; %u presents, %llu us each, %llu at most\n",
                     c.listas, c.aplazadas, c.presentes,
                     static_cast<unsigned long long>(c.presentes ? c.presente_us / c.presentes : 0),
                     static_cast<unsigned long long>(c.presente_max));
        if (g_reloj.cuadros > 0) {
            std::fprintf(stderr, "[Info] Zax: screens: the window's GL time %.3f ms a frame over %llu frames\n",
                         g_reloj.suma_ns / 1e6 / g_reloj.cuadros, static_cast<unsigned long long>(g_reloj.cuadros));
            g_reloj.suma_ns = g_reloj.cuadros = 0;
        }
        g_cifras = Cifras{};
        g_cifras_desde = std::chrono::steady_clock::now();
    }
    while (!g_devueltas.empty()) {  // (in order: the GPU finishes them so)
        Devuelta& d = g_devueltas.front();
        if (egl_esperar_valla(Pantalla(), d.valla, 0, 0) != EGL_CONDITION_SATISFIED_KHR) break;
        egl_borrar_valla(Pantalla(), d.valla);
        g_devueltas.pop_front();  // the picture goes: the renderer may draw into its buffer again
    }
    // imports of buffers not shown for 600 frames (the renderer made others: a new size), but never one whose picture a
    // screen still shows: while the game waits behind a menu the window keeps presenting the same picture
    if (g_cuadro % 120 == 0) {
        for (auto it = g_importados.begin(); it != g_importados.end();) {
            if (g_cuadro - it->second.usado > 600 && it->second.mostrado.expired()) {
                SDL_FlushRenderer(g_sdl);
                Soltar(it->second);
                it = g_importados.erase(it);
            } else {
                ++it;
            }
        }
    }
}

int zax_pantallas_esperas(const ZaxPantalla* p, int n, int* fds, int max) {
    int k = 0;
    for (int i = 0; i < n && k < max; ++i) {  // (a screen's oldest unfinished picture is the next one done)
        for (int j = 0; j < p[i].esperando; ++j) {
            if (p[i].espera_fd[j] >= 0 && !Listo(p[i].espera_fd[j])) {
                fds[k++] = p[i].espera_fd[j];
                break;
            }
        }
    }
    return k;
}

void zax_pantallas_reiniciar(ZaxPantalla* p, int n) {
    // the textures, the programs and the buffers went with the context: SDL's objects destroyed, ours forgotten
    for (int i = 0; i < n; ++i) {
        SinCpu(p[i]);
        Descartar(p[i], p[i].esperando);
        p[i].textura = nullptr;
        p[i].destino = false;
        p[i].imagen.reset();
    }
    for (auto& [id, im] : g_importados) {
        if (im.textura != nullptr) SDL_DestroyTexture(im.textura);
        if (im.imagen != EGL_NO_IMAGE_KHR && egl_borrar_imagen != nullptr) egl_borrar_imagen(Pantalla(), im.imagen);
    }
    g_importados.clear();
    for (Devuelta& d : g_devueltas)
        if (d.valla != EGL_NO_SYNC_KHR && egl_borrar_valla != nullptr) egl_borrar_valla(Pantalla(), d.valla);
    g_devueltas.clear();
    g_prog = Programas{};  // (every program, with the colour's and the scaling's, made again when asked for)
    for (Cortada& c : g_cortada) c = Cortada{};
    g_cortada_mal = false;
}

void zax_pantallas_cerrar(ZaxPantalla* p, int n) {
    if (g_posible) {
        SDL_FlushRenderer(g_sdl);
        glFinish();
    }
    for (int i = 0; i < n; ++i) {
        SinCpu(p[i]);
        Descartar(p[i], p[i].esperando);
        p[i].textura = nullptr;
        p[i].imagen.reset();
    }
    for (Devuelta& d : g_devueltas)
        if (d.valla != EGL_NO_SYNC_KHR) egl_borrar_valla(Pantalla(), d.valla);
    g_devueltas.clear();
    for (auto& [id, im] : g_importados) Soltar(im);
    g_importados.clear();
}
