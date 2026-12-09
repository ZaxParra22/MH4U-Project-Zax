// MH4U-Project Zax (Zax, 0.4.73; Motor Zax 0.1): the app's native side, ours. SDL3 gives
// the window, the events, the controllers and the sound; the game runs on the native runtime (mh4n, CompaLarios18's and
// khorne-hub's) on a thread of its own with its native renderer, and its two screens come back here as pictures that
// this file puts in the window (zax_pantallas.h: straight from the renderer's buffers where the phone can).
//
// The Java side (ZaxJuego) gives this side the app's engine folder (files/motor, ZaxCarpetas.java) in ZAX_CARPETA, and
// writes launch.txt there (ValHabarRuntime.java):
//   game=<the game folder>  code=<the game's code library>  user=<the user folder: saves, extdata, mh4u.ini>
//   env=NAME=value ...      settings=<another mh4u-app.ini's folder>  args=<more for the runtime>  (test runs)
// save_folder.txt beside it (the Save folder setting): the folder whose sdmc/ holds the save, given to the runtime as
// --saves, marked in use while the game is open (.mh4u-in-use). The code library is copied into the app's internal
// storage first: Android runs no code from shared storage.
#include <dlfcn.h>
#include <signal.h>
#include <sys/prctl.h>
#include <ucontext.h>
#include <unistd.h>
#include <SDL3/SDL.h>
#include <SDL3/SDL_main.h>

#include <android/log.h>
#include <jni.h>
#include <poll.h>
#include <strings.h>
#include <sys/eventfd.h>
#include <sys/mman.h>
#include <sys/resource.h>
#include <sys/stat.h>
#include <unistd.h>

#include <algorithm>
#include <atomic>
#include <cctype>
#include <cmath>
#include <cstdarg>
#include <cstdio>
#include <cstring>
#include <functional>
#include <ctime>
#include <fstream>
#include <iterator>
#include <map>
#include <memory>
#include <mutex>
#include <optional>
#include <sstream>
#include <string>
#include <thread>
#include <vector>

#include "../mh4n/native/src/gpu/native/zax_raster_scale.h"
#include "gpu/queue/queue_gpu.h"
#include "hooks.h"
#include "hunt_aids.h"
#include "input_live/live_input.h"
#include "mh4n/host.h"
#include "mh4n/host_thread_name.h"
#include "mh4n/log.h"
#include "mh4n/options.h"
#include "mh4n/pacing_trace.h"
#include "mh4n/present.h"
#include "mh4n/registry.h"
#include "mh4n/rooms.h"
#include "mh4n/runtime.h"
#include "mh4n/stereo_depth.h"
#include "mods/mod_list.h"
#include "onescreen.h"
#include "zax_jni.h"
#include "zax_ajustes.h"
#include "zax_cache.h"
#include "zax_capa.h"
#include "zax_contenido.h"
#include "zax_device.h"
#include "zax_driver.h"
#include "zax_en_vivo.h"
#include "zax_fps.h"
#include "zax_gpu.h"
#include "zax_heat.h"
#include "zax_hunt_overlay.h"
#include "zax_opciones.h"
#include "zax_pace.h"
#include "zax_pantallas.h"
#include "zax_registro.h"
#include "zax_sala.h"
#include "zax_upscale.h"
#include "zax_arranque.h"  // (0.2.0-beta: the safe start)
#include "zax_version.h"

#include "val_habar_input.h"
#define ZAX_LOCK_FOLLOW_GAME
#include "zax_lock_follow.h"  // (0.4.37: the lock-on that follows the whole hunt)
#include "zax_vsync.h"

extern "C" {
volatile uint64_t g_zax_cuadros = 0;  // the game's frames shown (zax_capa.cpp, zax_driver.cpp, zax_shader_load.h read it)
}

namespace {

// (the runtime's integer types by their short names: the guest's are the same sizes)
using u8 = mh4n::u8;
using u16 = mh4n::u16;
using u32 = mh4n::u32;
using u64 = mh4n::u64;
using s16 = mh4n::s16;

// A line in Android's log (logcat); log.txt has its own lines
void Anotar(const char* formato, ...) __attribute__((format(printf, 1, 2)));
void Anotar(const char* formato, ...) {
    va_list args;
    va_start(args, formato);
    __android_log_vprint(ANDROID_LOG_INFO, "MH4U-Zax", formato, args);
    va_end(args);
}

// (the activity's static methods: zax_jni.h)
std::int64_t LlamarActividadLargo(const char* metodo) {
    return zax_jni_actividad(metodo, "()J", [](JNIEnv* env, jclass clase, jmethodID id) {
        return static_cast<std::int64_t>(env->CallStaticLongMethod(clase, id));
    });
}

// ---- back from the background

long MegasResidentes() {
    long kb = 0;
    if (std::FILE* f = std::fopen("/proc/self/status", "r")) {
        char linea[256];
        while (std::fgets(linea, sizeof linea, f) != nullptr)
            if (std::sscanf(linea, "VmRSS: %ld kB", &kb) == 1) break;
        std::fclose(f);
    }
    return kb / 1024;
}

// After a long time away Android has often swapped the app's memory out, and the next load pages it back one fault at a
// time (an area took 26 s instead of 2 on a Galaxy back after an hour). A thread of low priority asks for all of it back
// at once (MADV_WILLNEED on each private writable mapping and on the game's code library) while the player looks at the
// screen. ZAX_RECALENTAR_TRAS=<s> in launch.txt's env=: after how long away (60 as it comes; 0 never)
double RecalentarTras() {
    const char* pedido = std::getenv("ZAX_RECALENTAR_TRAS");
    char* fin = nullptr;
    const double s = pedido != nullptr ? std::strtod(pedido, &fin) : 0.0;
    return pedido != nullptr && fin != pedido ? s : 60.0;  // (a number that can't be read: as it comes)
}
void Recalentar(double fuera_s) {
    static const double desde = RecalentarTras();
    if (desde <= 0 || fuera_s < desde) return;
    std::thread([fuera_s] {
        setpriority(PRIO_PROCESS, 0, 10);  // (this thread: the game and the renderer first)
        const Uint64 t0 = SDL_GetTicksNS();
        const long antes = MegasResidentes();
        double pedido = 0;
        int zonas = 0;
        if (std::FILE* f = std::fopen("/proc/self/maps", "r")) {
            char linea[512];
            while (std::fgets(linea, sizeof linea, f) != nullptr) {
                unsigned long desde_dir = 0, hasta = 0;
                char permisos[8] = "";
                if (std::sscanf(linea, "%lx-%lx %7s", &desde_dir, &hasta, permisos) != 3 || hasta <= desde_dir || permisos[0] != 'r')
                    continue;
                const bool propia = permisos[1] == 'w' && permisos[3] == 'p';
                if (!propia && std::strstr(linea, "libmh4u_code") == nullptr) continue;
                if (madvise(reinterpret_cast<void*>(desde_dir), hasta - desde_dir, MADV_WILLNEED) == 0)
                    pedido += static_cast<double>(hasta - desde_dir), ++zonas;
            }
            std::fclose(f);
        }
        std::fprintf(stderr, "[app] back after %.0f s away: %d mappings (%.0f MB) asked back from the swap in %.0f ms, resident "
                             "%ld MB before, %ld after\n",
                     fuera_s, zonas, pedido / 1048576.0, static_cast<double>(SDL_GetTicksNS() - t0) / 1e6, antes, MegasResidentes());
    }).detach();
}

// The window's events a log's timeline wants, with the session's time (zax_reloj): the background and back, the focus
// (the notification shade, a dialog over the game), a new size (split screen; 40 at most) and the system's low memory
void LineaDeTiempo(const SDL_Event& e) {
    static Uint64 fuera_ns = 0;
    static int tamanos = 0, ultimo_w = 0, ultimo_h = 0;
    switch (e.type) {
    case SDL_EVENT_DID_ENTER_BACKGROUND:
        fuera_ns = SDL_GetTicksNS();
        std::fprintf(stderr, "[app] %s: in the background: the game waits\n", zax_reloj());
        break;
    case SDL_EVENT_DID_ENTER_FOREGROUND: {
        zax_fps_resume();
        const double fuera = fuera_ns ? (SDL_GetTicksNS() - fuera_ns) / 1e9 : 0.0;
        std::fprintf(stderr, "[app] %s: back from the background, %.0f s away\n", zax_reloj(), fuera);
        if (fuera_ns) Recalentar(fuera);
        break;
    }
    case SDL_EVENT_WINDOW_FOCUS_LOST: std::fprintf(stderr, "[app] %s: focus away (a panel of the system over it)\n", zax_reloj()); break;
    case SDL_EVENT_WINDOW_FOCUS_GAINED: std::fprintf(stderr, "[app] %s: focus on the game again\n", zax_reloj()); break;
    case SDL_EVENT_WINDOW_PIXEL_SIZE_CHANGED:
        if ((e.window.data1 != ultimo_w || e.window.data2 != ultimo_h) && tamanos++ < 40)
            std::fprintf(stderr, "[app] %s: drawing at %dx%d\n", zax_reloj(), static_cast<int>(e.window.data1),
                         static_cast<int>(e.window.data2));
        ultimo_w = e.window.data1, ultimo_h = e.window.data2;
        break;
    case SDL_EVENT_LOW_MEMORY: std::fprintf(stderr, "[app] %s: Android warns that memory is short\n", zax_reloj()); break;
    default: break;
    }
}

// ---- the game's pictures, from the renderer's thread to the window

// The newest picture of a screen: the renderer's buffer or CPU pixels, whichever came last
struct ImagenJuego {
    std::shared_ptr<const std::vector<u8>> pixeles;
    std::shared_ptr<const mh4n::present::SharedPicture> compartida;
    mh4n::present::ImageRegion region;  // (the screen in its buffer)
    u32 ancho = 0, alto = 0;
};
struct Publicado {
    std::mutex cerrojo;
    u64 serie = 0;      // one more with each publication
    ImagenJuego arriba, abajo;
    u32 cuadro_juego = 0;  // the game's frame they are of
    u64 cuadro_ns = 0;     // when that frame's first picture was published (SDL_GetTicksNS)
} g_publicado;

std::atomic<uint32_t> g_cuadro_us{33333};  // (171) the time of the game's last frame, for a touch's button press
int g_despertador = -1;       // an eventfd: a publication or any event SDL takes wakes the main loop's wait at once
bool g_compartidas = false;   // the renderer's buffers are shown as they are (zax_pantallas.h)
// (0.0.4, Zax: «quiero sin demoras el mando, quiero directo») a controller's press goes to the game from its own thread,
// woken by the event itself: it no longer waits for the main loop's turn, which may be in a present waiting on a vsync
int g_mando_fd = -1;          // an eventfd: a controller's button or stick moved
std::mutex g_envio_m;         // one sender at a time: the main loop's and the controller's thread
std::atomic<bool> g_tactil_oculta{true};  // the touch screen isn't shown: the renderer may leave its draws out

void Despertar() {
    if (g_despertador < 0) return;
    const uint64_t uno = 1;
    (void)!write(g_despertador, &uno, sizeof uno);
}

// The renderer's publisher (the window is its screens' sink). When the touch screen is shown again after being hidden,
// its first pictures are of turns whose draws were left out (the top screen in small, still in the target both share):
// its pictures are taken only once it has been drawn 8 frames in a row.
class Sumidero final : public mh4n::present::ScreenSink {
public:
    void Publish(const mh4n::present::DisplayFrame& f) override {
        {
            std::lock_guard<std::mutex> l(g_publicado.cerrojo);
            Tomar(f.top, g_publicado.arriba);
            if (seguidos_ >= kSeguidos) Tomar(f.bottom, g_publicado.abajo);
            ++g_publicado.serie;
            if (f.game_frame != g_publicado.cuadro_juego || g_publicado.cuadro_ns == 0) g_publicado.cuadro_ns = SDL_GetTicksNS();
            g_publicado.cuadro_juego = f.game_frame;
        }
        Despertar();
    }
    bool WantsSharedPictures() const override { return g_compartidas; }
    bool ScreenHidden(u32 pantalla) const override {  // (once a frame, before it's published)
        if (pantalla != 1) return false;
        const bool oculta = g_tactil_oculta.load(std::memory_order_relaxed);
        seguidos_ = oculta ? 0 : std::min(seguidos_ + 1, kSeguidos);
        return oculta;
    }

private:
    static constexpr int kSeguidos = 8;
    mutable int seguidos_ = kSeguidos;  // (never hidden yet: taken from the first frame)
    static void Tomar(const std::optional<mh4n::present::ScreenImage>& im, ImagenJuego& a) {
        if (!im) return;
        if (im->IsCpu()) {
            a.pixeles = im->pixels, a.compartida.reset(), a.ancho = im->width, a.alto = im->height;
        } else if (im->IsShared() && im->Valid()) {
            a.compartida = im->shared, a.pixeles.reset(), a.region = im->region, a.ancho = im->region.width, a.alto = im->region.height;
        }
    }
} g_sumidero;

bool SDLCALL AlEvento(void*, SDL_Event* ev) {  // (on the thread that adds the event)
    Despertar();
    if (g_mando_fd >= 0 && ev != nullptr) {
        switch (ev->type) {
        case SDL_EVENT_GAMEPAD_BUTTON_DOWN: case SDL_EVENT_GAMEPAD_BUTTON_UP: case SDL_EVENT_GAMEPAD_AXIS_MOTION:
        case SDL_EVENT_JOYSTICK_BUTTON_DOWN: case SDL_EVENT_JOYSTICK_BUTTON_UP: case SDL_EVENT_JOYSTICK_AXIS_MOTION:
        case SDL_EVENT_JOYSTICK_HAT_MOTION: {
            const uint64_t uno = 1;
            (void)!write(g_mando_fd, &uno, sizeof uno);
            break;
        }
        default: break;
        }
    }
    return true;
}

std::atomic<mh4n::Runtime*> g_juego{nullptr};
std::atomic<bool> g_juego_acabo{false};
std::atomic<int> g_estado_juego{0};
std::atomic<bool> g_panel_original{false};  // (0.4.52, Zax: the touch screen hidden unless the player shows it)
bool g_disposicion_propia = true;            // the port lays the screens out (no code mod that does it itself)

// After the runtime's `devices` phase: the window becomes the display's sink, the touch screen's menus follow the panel,
// and the runtime is kept for the input
void Enganchar(mh4n::Runtime& rt) {
    if (auto* pantalla = mh4n::present::FindDisplay(rt.Interfaces().gpu)) pantalla->AddScreenSink(&g_sumidero);
    else std::fprintf(stderr, "[Info] Zax: the GPU shows no screens: nothing will be drawn\n");
    if (g_disposicion_propia) {
        // (0.2.0-beta 171, Zax: «que la pantalla inferior deje de estar tapada de negro») from the first frame: with the
        // panel shown from the start, the game went on drawing the touch screen's menus on the top one too, and the panel
        // was left black (`antes` began as «shown», so that first state was never given)
        rt.OnFrame([antes = -1](u32, u64) mutable {
            const bool panel = g_panel_original.load(std::memory_order_relaxed);
            if (antes == (panel ? 1 : 0)) return;
            Port::Hooks::SetOption("single_screen", panel ? "off" : "on");
            antes = panel ? 1 : 0;
        });
    }
    zax_sala_reloj(&rt.Clock());
    g_juego.store(&rt);
}
MH4N_REGISTER(mh4n::BootStep, "zz.zax.ventana", mh4n::BootStep{mh4n::Phase::Started, Enganchar});

// ---- files

// A file of `key=value` lines (launch.txt, device.txt, mh4u.ini): # comments and lines without '=' left out
std::map<std::string, std::string> Claves(const std::string& ruta) {
    std::map<std::string, std::string> claves;
    std::ifstream entrada(ruta);
    for (std::string linea; std::getline(entrada, linea);) {
        linea.erase(linea.find_last_not_of("\r ") + 1);
        const size_t igual = linea.find('=');
        if (linea.empty() || linea[0] == '#' || igual == std::string::npos) continue;
        claves[linea.substr(0, igual)] = linea.substr(igual + 1);
    }
    return claves;
}
// A key of mh4u.ini as the game reads it (spaces round it), "" when it isn't there
std::string ClaveIni(const std::map<std::string, std::string>& ini, const char* clave) {
    std::string valor;
    for (const auto& [k, v] : ini) {
        std::string nombre = k;
        nombre.erase(nombre.find_last_not_of(' ') + 1);
        if (nombre == clave) valor = v;
    }
    const size_t a = valor.find_first_not_of(' ');
    return a == std::string::npos ? std::string() : valor.substr(a, valor.find_last_not_of(" \r") - a + 1);
}

bool Existe(const std::string& ruta) {
    struct stat st{};
    return stat(ruta.c_str(), &st) == 0;
}

// Two paths of the same folder (through /sdcard's links, a slash at the end); while one isn't there, as written
bool MismaCarpeta(std::string a, std::string b) {
    struct stat sa{}, sb{};
    if (stat(a.c_str(), &sa) == 0 && stat(b.c_str(), &sb) == 0) return sa.st_dev == sb.st_dev && sa.st_ino == sb.st_ino;
    while (a.size() > 1 && a.back() == '/') a.pop_back();
    while (b.size() > 1 && b.back() == '/') b.pop_back();
    return a == b;
}

std::string PrimeraLinea(const std::string& ruta) {
    std::ifstream entrada(ruta);
    std::string linea;
    std::getline(entrada, linea);
    linea.erase(linea.find_last_not_of("\r\n ") + 1);
    return linea;
}

// The save folder's mark (SaveFolder.java's): this phone has the game open with that save. Written at the start and
// every 5 minutes, taken away at a clean exit; another phone's start warns while it's younger than 15.
struct MarcaPartida {
    std::string carpeta, id, nombre;
    u64 proxima_ms = 0;
    std::string Ruta() const { return carpeta + "/.mh4u-in-use"; }
    void Pulso(u64 ahora_ms) {
        if (carpeta.empty() || id.empty() || (proxima_ms != 0 && ahora_ms < proxima_ms)) return;
        std::ofstream(Ruta(), std::ios::trunc) << "id=" << id << "\nname=" << nombre
                                               << "\ntime=" << static_cast<long long>(std::time(nullptr)) << "\n";
        proxima_ms = ahora_ms + 5 * 60 * 1000;
    }
    void Quitar() {
        if (!carpeta.empty() && !id.empty() && Claves(Ruta())["id"] == id) std::remove(Ruta().c_str());
    }
};

// `de` copied to `a` unless `a` is already as big and not older
bool CopiarSiCambio(const std::string& de, const std::string& a) {
    struct stat origen{}, destino{};
    if (stat(de.c_str(), &origen) != 0) return false;
    if (stat(a.c_str(), &destino) == 0 && origen.st_size == destino.st_size && destino.st_mtime >= origen.st_mtime) return true;
    {
        std::ifstream entrada(de, std::ios::binary);
        std::ofstream salida(a + ".tmp", std::ios::binary | std::ios::trunc);
        salida << entrada.rdbuf();
        if (!salida.flush() || std::rename((a + ".tmp").c_str(), a.c_str()) != 0) return false;
    }
    chmod(a.c_str(), 0700);
    return true;
}

// ---- where the screens go

struct Disposicion {
    SDL_FRect arriba{}, abajo{};
    bool abajo_visible = true;
    u8 abajo_alfa = 255;
};

// [Display]: the touch screen's corner (0 bottom right, 1 bottom left, 2 top right, 3 top left), its height (a share of
// the window's) and its opacity
struct Panel {
    int esquina = 2;
    float tamano = 0.32f;
    u8 opacidad = 255;
};
Panel LeerPanel() {
    Panel p;
    const std::string e = zax_ajuste("Display", "Corner", "");
    p.esquina = e == "bottom-left" ? 1 : e == "top-right" ? 2 : e == "top-left" ? 3 : e.empty() ? 2 : 0;
    if (const int t = zax_ajuste_int("Display", "Size", 0); t > 0) p.tamano = std::clamp(t, 20, 60) / 100.0f;
    if (const int o = zax_ajuste_int("Display", "Opacity", 0); o > 0) p.opacidad = static_cast<u8>(std::clamp(o, 30, 100) * 255 / 100);
    return p;
}

// The top screen's shape with a code mod that draws it wide (mh4u.ini's widescreen, as the hooks read it: match is the
// window's own); 0: the picture's own. A screen narrower than 5:3 gets the picture squeezed to it, not black bars.
float g_forma_arriba = 0.0f;
float FormaArriba(const std::map<std::string, std::string>& ini, int w, int h) {
    const std::string v = ClaveIni(ini, "widescreen");
    const int largo = std::max(w, h), corto = std::min(w, h);
    if (v == "match" || v == "auto" || v == "screen") return corto > 0 ? static_cast<float>(largo) / corto : 0.0f;
    if (const size_t dos = v.find(':'); dos != std::string::npos) {
        const float a = std::strtof(v.c_str(), nullptr), b = std::strtof(v.c_str() + dos + 1, nullptr);
        return b > 0 ? a / b : 0.0f;
    }
    return std::max(0.0f, std::strtof(v.c_str(), nullptr));
}

// The top screen in the window: covering it (the picture's sides past the window's), or with the game's fixed menus
// whole when its shape isn't the window's; its first rows may hold stale pixels, so the bottom edge stays where it is
// and the picture overscans by them
SDL_FRect VistaArriba(int w, int h, float pw, float ph, bool menu) {
    if (w <= 0 || h <= 0 || pw <= 0 || ph <= 0) return {};
    const bool menu_fijo = menu && std::fabs(pw / ph - static_cast<float>(w) / h) > 8.0f / 240;
    float k = menu_fijo ? std::min(w / pw, h / ph) : std::max(w / pw, h / ph);
    const float y = (h - ph * k) * 0.5f, abajo = y + ph * k;
    if (!menu_fijo && y <= 0.5f && abajo > 0.0f) k = std::max(k, abajo / (ph * (238.0f / 240.0f)));
    return {(w - pw * k) * 0.5f, abajo - ph * k, pw * k, ph * k};
}

Disposicion Disponer(int w, int h, u32 arriba_w, u32 arriba_h, u32 abajo_w, u32 abajo_h, bool abajo, const Panel& panel,
                     bool menu) {
    Disposicion d;
    d.abajo_visible = abajo;
    d.abajo_alfa = panel.opacidad;
    const float th = arriba_h ? static_cast<float>(arriba_h) : 240.0f;
    const float tw = g_forma_arriba > 0 ? th * g_forma_arriba : arriba_w ? static_cast<float>(arriba_w) : 400.0f;
    const float bw = abajo_w ? static_cast<float>(abajo_w) : 320.0f, bh = abajo_h ? static_cast<float>(abajo_h) : 240.0f;
    d.arriba = VistaArriba(w, h, tw, th, menu);
    if (abajo) {  // (the whole 320x240 touch area on screen, after a turn or a new size too)
        const float m = std::min(8.0f, 0.05f * std::max(0, std::min(w, h)));
        const float k = std::max(0.0f, std::min({h * panel.tamano / bh, (w - 2 * m) / bw, (h - 2 * m) / bh}));
        const bool derecha = panel.esquina == 0 || panel.esquina == 2, debajo = panel.esquina == 0 || panel.esquina == 1;
        d.abajo = {derecha ? w - bw * k - m : m, debajo ? h - bh * k - m : m, bw * k, bh * k};
    }
    return d;
}

// (Project ZAX) The lock-on's light: a point of light on the monster the camera follows (Port::HuntAids::LockMark: the
// middle of its body, or (0.2.0-beta) the part chosen on the wheel of parts), only with the lock_light option a mod turns
// on. Over the top screen's picture and under the touch screen's panel and the controls. Three fans of rings: a faint
// dark seat that keeps it readable on snow and sky, the glow (added, as light is) and the bright point. (0.2.0-beta, Zax:
// «que el punto blanco sea más pequeño, pequeño y sutil») about half its old size, and fainter: the point 1 of the
// 3DS's pixels across its middle, its glow gone by 4.
void LuzDeFijado(SDL_Renderer* r, const SDL_FRect& arriba) {
    float fx = 0, fy = 0;
    if (arriba.w <= 0 || arriba.h <= 0 || !Port::HuntAids::LockMark(&fx, &fy)) return;
    const float u = std::clamp(arriba.h / 240.f, .75f, 8.f);  // (one of the 3DS's pixels on this window)
    const float cx = arriba.x + fx * arriba.w, cy = arriba.y + fy * arriba.h;
    struct Anillo {
        float radio, alfa;  // (the radius in 3DS pixels)
    };
    constexpr int kLados = 36, kMax = 5;
    const auto abanico = [&](const Anillo* anillos, int n, float rr, float gg, float bb, SDL_BlendMode modo) {
        SDL_Vertex v[kMax * kLados + 1];
        int idx[3 * kLados + 6 * kLados * (kMax - 1)];
        v[0] = SDL_Vertex{SDL_FPoint{cx, cy}, SDL_FColor{rr, gg, bb, anillos[0].alfa}, SDL_FPoint{0, 0}};
        for (int a = 1; a < n; ++a)
            for (int k = 0; k < kLados; ++k) {
                const float ang = 6.28318531f * k / kLados, radio = anillos[a].radio * u;
                v[1 + (a - 1) * kLados + k] = SDL_Vertex{SDL_FPoint{cx + radio * std::cos(ang), cy + radio * std::sin(ang)},
                                                         SDL_FColor{rr, gg, bb, anillos[a].alfa}, SDL_FPoint{0, 0}};
            }
        int m = 0;
        for (int k = 0; k < kLados; ++k) {
            const int sig = (k + 1) % kLados;
            idx[m++] = 0, idx[m++] = 1 + k, idx[m++] = 1 + sig;
            for (int a = 1; a + 1 < n; ++a) {
                const int p = 1 + (a - 1) * kLados + k, q = 1 + (a - 1) * kLados + sig;
                idx[m++] = p, idx[m++] = p + kLados, idx[m++] = q;
                idx[m++] = q, idx[m++] = p + kLados, idx[m++] = q + kLados;
            }
        }
        SDL_SetRenderDrawBlendMode(r, modo);
        SDL_RenderGeometry(r, nullptr, v, 1 + (n - 1) * kLados, idx, m);
    };
    static constexpr Anillo kAsiento[] = {{0, .24f}, {1.9f, .20f}, {3.6f, 0}};
    static constexpr Anillo kBrillo[] = {{0, .50f}, {1.2f, .36f}, {2.4f, .12f}, {3.9f, 0}};
    static constexpr Anillo kPunto[] = {{0, .92f}, {.95f, .92f}, {1.55f, 0}};
    SDL_BlendMode antes = SDL_BLENDMODE_NONE;
    SDL_GetRenderDrawBlendMode(r, &antes);
    abanico(kAsiento, 3, .03f, .03f, .04f, SDL_BLENDMODE_BLEND);
    abanico(kBrillo, 4, 1.f, .98f, .92f, SDL_BLENDMODE_ADD);
    abanico(kPunto, 3, 1.f, 1.f, 1.f, SDL_BLENDMODE_BLEND);
    SDL_SetRenderDrawBlendMode(r, antes);
}

// (0.2.0-beta 122, Zax approved docs/propuestas/2026-11-30-gran-espada-cadena.png: «el cazador brilla según la carga»)
// The great sword's new chain («Ataques»): a soft halo around the hunter while he charges, its colour by the level
// (white, yellow, orange; red for the absolute slash), and the absolute's impact: the top screen's picture flashes white
// to red and fades in a fifth of a second. Over the picture, under the panel and the controls, as the lock-on's light.
void HaloDeCadena(SDL_Renderer* r, const SDL_FRect& arriba) {
    if (arriba.w <= 0 || arriba.h <= 0) return;
    SDL_BlendMode antes = SDL_BLENDMODE_NONE;
    SDL_GetRenderDrawBlendMode(r, &antes);
    const int nivel = Port::Hooks::GsChainGlow();
    float fx = 0, fy = 0;
    static float ultimo_x = .5f, ultimo_y = .55f;  // (128) where the hunter last was on the picture: the impact's rings
    if (nivel > 0 && Port::HuntAids::HunterMark(&fx, &fy)) {
        ultimo_x = fx, ultimo_y = fy;
        static constexpr float kColor[5][3] = {{0, 0, 0}, {1.f, 1.f, 1.f}, {1.f, .84f, .31f}, {1.f, .55f, .16f},
                                               {.94f, .20f, .18f}};
        const float u = std::clamp(arriba.h / 240.f, .75f, 8.f);
        const float cx = arriba.x + fx * arriba.w, cy = arriba.y + fy * arriba.h;
        const float latido = .82f + .18f * std::sin(SDL_GetTicks() * (.006f + .002f * nivel));
        constexpr int kLados = 40;
        // three rings: the bright middle fading out to nothing at 26 of the 3DS's pixels (a little taller than wide)
        // (128, Zax: «el golpe absoluto tenga un color… dorado, rojo fuego o morado… que quede como ataque definitivo»)
        // the absolute's halo is fire: a gold heart, a flickering red-orange body and a purple edge, wider
        const bool fuego = nivel >= 4;
        const float llama = fuego ? .5f + .5f * std::sin(SDL_GetTicks() * .021f) * std::sin(SDL_GetTicks() * .013f + 1.f) : 0.f;
        const float radios[3] = {0.f, (fuego ? 16.f : 13.f) * u, (fuego ? 36.f : 26.f) * u},
                    alfas[3] = {(fuego ? .46f : .34f) * latido, (fuego ? .30f : .20f) * latido, 0.f};
        SDL_Vertex v[1 + 2 * kLados];
        int idx[3 * kLados + 6 * kLados];
        const float* c = kColor[std::min(nivel, 4)];
        const float tonos[3][3] = {{fuego ? 1.f : c[0], fuego ? .82f : c[1], fuego ? .34f : c[2]},
                                   {fuego ? .98f : c[0], fuego ? .22f + .30f * llama : c[1], fuego ? .06f : c[2]},
                                   {fuego ? .62f : c[0], fuego ? .14f : c[1], fuego ? .90f : c[2]}};
        v[0] = SDL_Vertex{SDL_FPoint{cx, cy}, SDL_FColor{tonos[0][0], tonos[0][1], tonos[0][2], alfas[0]}, SDL_FPoint{0, 0}};
        for (int a = 1; a < 3; ++a)
            for (int k = 0; k < kLados; ++k) {
                const float ang = 6.28318531f * k / kLados;
                // (fire licks: the absolute's edge wavers)
                const float borde = fuego ? 1.f + .10f * std::sin(ang * 5.f + SDL_GetTicks() * .012f) * a : 1.f;
                v[1 + (a - 1) * kLados + k] = SDL_Vertex{
                    SDL_FPoint{cx + radios[a] * borde * std::cos(ang), cy + radios[a] * borde * 1.25f * std::sin(ang)},
                    SDL_FColor{tonos[a][0], tonos[a][1], tonos[a][2], alfas[a]}, SDL_FPoint{0, 0}};
            }
        int m = 0;
        for (int k = 0; k < kLados; ++k) {
            const int sig = (k + 1) % kLados, p = 1 + k, q = 1 + sig;
            idx[m++] = 0, idx[m++] = p, idx[m++] = q;
            idx[m++] = p, idx[m++] = p + kLados, idx[m++] = q;
            idx[m++] = q, idx[m++] = p + kLados, idx[m++] = q + kLados;
        }
        SDL_SetRenderDrawBlendMode(r, SDL_BLENDMODE_ADD);
        SDL_RenderGeometry(r, nullptr, v, 1 + 2 * kLados, idx, m);
    }
    // (128) the absolute's impact, the finishing blow's: the picture flashes white, then gold, orange, fire red and a
    // purple fading out over 0.7 s, while three shock rings of fire run out from where the hunter is
    const int ms = Port::Hooks::GsChainFlashMs();
    if (ms >= 0 && ms < 700) {
        const float t = ms / 700.f;
        static constexpr float kRampa[6][3] = {{1.f, 1.f, 1.f}, {1.f, .84f, .30f}, {1.f, .52f, .10f},
                                               {.96f, .16f, .07f}, {.62f, .12f, .88f}, {.30f, .04f, .50f}};
        const float pos = std::min(t * 5.f, 4.999f);
        const int i = static_cast<int>(pos);
        const float f = pos - i;
        float col[3];
        for (int k = 0; k < 3; ++k) col[k] = kRampa[i][k] + (kRampa[i + 1][k] - kRampa[i][k]) * f;
        SDL_SetRenderDrawBlendMode(r, SDL_BLENDMODE_ADD);
        SDL_SetRenderDrawColorFloat(r, col[0], col[1], col[2], .55f * (1.f - t) * (1.f - t));
        SDL_RenderFillRect(r, &arriba);
        const float u = std::clamp(arriba.h / 240.f, .75f, 8.f);
        const float cx = arriba.x + ultimo_x * arriba.w, cy = arriba.y + ultimo_y * arriba.h;
        constexpr int kLados = 48;
        for (int anillo = 0; anillo < 3; ++anillo) {
            const float ta = std::clamp((ms - anillo * 90) / 520.f, 0.f, 1.f);
            if (ta <= 0.f || ta >= 1.f) continue;
            const float rad = (12.f + 150.f * (1.f - (1.f - ta) * (1.f - ta))) * u, grueso = (9.f - 6.f * ta) * u;
            const float* c = kRampa[1 + std::min(anillo + static_cast<int>(ta * 2.f), 3)];
            const float alfa = .70f * (1.f - ta);
            SDL_Vertex v[2 * kLados];
            int idx[6 * kLados];
            for (int k = 0; k < kLados; ++k) {
                const float ang = 6.28318531f * k / kLados, cs = std::cos(ang), sn = std::sin(ang) * 1.25f;
                v[k] = SDL_Vertex{SDL_FPoint{cx + (rad - grueso) * cs, cy + (rad - grueso) * sn}, SDL_FColor{c[0], c[1], c[2], 0.f},
                                  SDL_FPoint{0, 0}};
                v[kLados + k] = SDL_Vertex{SDL_FPoint{cx + rad * cs, cy + rad * sn}, SDL_FColor{c[0], c[1], c[2], alfa}, SDL_FPoint{0, 0}};
            }
            int m = 0;
            for (int k = 0; k < kLados; ++k) {
                const int sig = (k + 1) % kLados;
                idx[m++] = k, idx[m++] = kLados + k, idx[m++] = sig;
                idx[m++] = sig, idx[m++] = kLados + k, idx[m++] = kLados + sig;
            }
            SDL_RenderGeometry(r, nullptr, v, 2 * kLados, idx, m);
        }
    }
    SDL_SetRenderDrawBlendMode(r, antes);
}

// ---- what the port's Java panels ask of the screens' places (ZaxHudLayoutPanel, ZaxMotorControls, ZaxMenuPlaces):
// written by the main loop each turn, read by the JNI below on the app's thread
struct Geometria {
    std::mutex cerrojo;
    float barra[4]{};             // the item bar on the top screen (fractions of the window)
    bool barra_visible = false;
    SDL_FRect mapa{}, panel{};    // the map the game draws on the top screen; the touch screen's panel (fractions)
    SDL_FRect vista{0, 0, 1, 1};  // the top screen's picture (fractions of the window)
    float ventana_w = 0, ventana_h = 0;
    float menu_ancho = 400;       // the game's top screen in its pixels across (wider with wide rendering)
} g_geo;

}  // namespace

#include "zax_radial_settings.h"
#include "zax_render_settings.h"
#include "zax_image_calibration_jni.h"
#include "zax_mod_jni.h"  // (0.4.40: the mod's panel and buttons)
#include "zax_mandos.h"  // (0.2.0-beta 96: the controllers, «Mandos»)
#include "zax_shader_load.h"     // (0.4.41: the loading screen after Play: the game waits for the shaders once)

namespace mh4n::fs { bool ReplaceGameLayers(const std::string&); }
namespace mh4n::gpu::native { bool ReplaceTexturePack(const std::string&); }

extern "C" JNIEXPORT jboolean JNICALL Java_com_mh4u_projectzax_ZaxLivePacks_replace(JNIEnv* env, jclass, jboolean textura,
                                                                            jstring seleccion) {
    if (seleccion == nullptr) return JNI_FALSE;
    const char* letras = env->GetStringUTFChars(seleccion, nullptr);
    if (letras == nullptr) return JNI_FALSE;
    const std::string ruta(letras);
    env->ReleaseStringUTFChars(seleccion, letras);
    try {
        return textura ? mh4n::gpu::native::ReplaceTexturePack(ruta) : mh4n::fs::ReplaceGameLayers(ruta);
    } catch (const std::exception& e) {
        SDL_Log("ZAX packs: %s", e.what());
        return JNI_FALSE;
    }
}

extern "C" JNIEXPORT void JNICALL Java_com_mh4u_projectzax_ZaxJuego_nativoPanelOriginal(JNIEnv*, jclass, jboolean visible) {
    const bool panel = visible == JNI_TRUE;
    g_panel_original.store(panel, std::memory_order_relaxed);
    zax_ajuste_poner("Display", "TouchScreen", panel ? "shown" : "hidden");
    std::string error;
    if (!zax_ajustes_guardar(&error)) Anotar("the touch panel's setting: %s", error.c_str());
}
extern "C" JNIEXPORT jboolean JNICALL Java_com_mh4u_projectzax_ZaxJuego_nativoPanelOriginalVisible(JNIEnv*, jclass) {
    return g_panel_original.load(std::memory_order_relaxed) ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jboolean JNICALL Java_com_mh4u_projectzax_ZaxHudLayoutPanel_visibleMap(JNIEnv* env, jclass, jfloatArray rect) {
    if (rect == nullptr || env->GetArrayLength(rect) != 4) return JNI_FALSE;
    std::lock_guard<std::mutex> l(g_geo.cerrojo);
    if (g_geo.mapa.w <= 0 || g_geo.mapa.h <= 0) return JNI_FALSE;
    const jfloat bordes[] = {g_geo.mapa.x, g_geo.mapa.y, g_geo.mapa.x + g_geo.mapa.w, g_geo.mapa.y + g_geo.mapa.h};
    env->SetFloatArrayRegion(rect, 0, 4, bordes);
    return env->ExceptionCheck() ? JNI_FALSE : JNI_TRUE;
}

extern "C" JNIEXPORT jfloatArray JNICALL Java_com_mh4u_projectzax_ZaxHudLayoutPanel_viewport(JNIEnv* env, jclass) {
    std::lock_guard<std::mutex> l(g_geo.cerrojo);
    const jfloat datos[] = {g_geo.vista.x, g_geo.vista.y, g_geo.vista.w, g_geo.vista.h};
    jfloatArray r = env->NewFloatArray(4);
    if (r != nullptr) env->SetFloatArrayRegion(r, 0, 4, datos);
    return r;
}

extern "C" JNIEXPORT jint JNICALL Java_com_mh4u_projectzax_ZaxBoxTouch_readCursor(JNIEnv* env, jclass, jintArray resultado) {
    if (resultado == nullptr || env->GetArrayLength(resultado) < 4) return 0;
    int datos[4]{};
    const int ticket = Port::Hooks::ReadDirectMenu(datos);
    if (ticket != 0) env->SetIntArrayRegion(resultado, 0, 4, datos);
    return ticket;
}
// (0.0.6 prueba 373) the Smithy is up: ZaxBoxTouch leaves its rows alone (Zax: no touch on its list's rows, the rest as it was)
extern "C" JNIEXPORT jboolean JNICALL Java_com_mh4u_projectzax_ZaxBoxTouch_smithy(JNIEnv*, jclass) {
    return Port::OneScreen::SmithyShown() ? JNI_TRUE : JNI_FALSE;
}
extern "C" JNIEXPORT jboolean JNICALL Java_com_mh4u_projectzax_ZaxBoxTouch_pick(JNIEnv*, jclass, jint serie, jint destino) {
    return Port::Hooks::QueueDirectMenu(serie, destino);
}
extern "C" JNIEXPORT void JNICALL Java_com_mh4u_projectzax_ZaxBoxTouch_observe(JNIEnv*, jclass, jint col, jint fila) {
    if (col < 0) Port::Hooks::RefuseBoard();
    else Port::Hooks::ObserveBoard(col, fila);
}

// (0.4.51) «Colocar los menús del juego» (ZaxMenuPlaces): the player's places for the menus the game draws on the top
// screen (Port::OneScreen::SetUserPlace), and where they are, in the view's pixels
extern "C" JNIEXPORT void JNICALL Java_com_mh4u_projectzax_ZaxMenuPlaces_nativeSet(JNIEnv*, jclass, jint clave, jint modo, jfloat dx,
                                                                           jfloat dy, jfloat escala) {
    Port::OneScreen::SetUserPlace(static_cast<std::uint32_t>(clave),
                                  static_cast<Port::OneScreen::UserMode>(std::clamp<jint>(modo, 0, 2)), dx, dy, escala);
}
extern "C" JNIEXPORT void JNICALL Java_com_mh4u_projectzax_ZaxMenuPlaces_nativeClear(JNIEnv*, jclass) {
    Port::OneScreen::ClearUserPlaces();
}
extern "C" JNIEXPORT void JNICALL Java_com_mh4u_projectzax_ZaxMenuPlaces_nativeEdit(JNIEnv*, jclass, jboolean si) {
    Port::OneScreen::EditUserPlaces(si == JNI_TRUE);
}
// {the view's pixels a pixel of the game's screen x 1000 (across, down), the view's place of the game's 400 x 240 (left,
// top, right, bottom), then for each block: key, state, left, top, right, bottom in the view's pixels}
extern "C" JNIEXPORT jintArray JNICALL Java_com_mh4u_projectzax_ZaxMenuPlaces_nativeBlocks(JNIEnv* env, jclass) {
    SDL_FRect v;
    float ancho, vw, vh;
    {
        std::lock_guard<std::mutex> l(g_geo.cerrojo);
        v = g_geo.vista, ancho = g_geo.menu_ancho, vw = g_geo.ventana_w, vh = g_geo.ventana_h;
    }
    if (ancho <= 0) ancho = 400;
    if (vw > 0 && vh > 0) v.x *= vw, v.w *= vw, v.y *= vh, v.h *= vh;  // (fractions of the window into its pixels)
    const float kx = v.w / ancho, ky = v.h / 240;
    const auto px = [&](float x) { return static_cast<jint>(v.x + ((x - 200) / ancho + .5f) * v.w + .5f); };
    const auto py = [&](float y) { return static_cast<jint>(v.y + y * ky + .5f); };
    // (0.2.0-beta 132, Zax: «todos los elementos deben poder moverse») the area is the whole picture, the wider one too:
    // a block's cut goes with it now (onescreen.cpp, CutMove), and the town's pieces were out at its right edge already,
    // outside the console's 400 pixels that were the area. Seven numbers a block: its key, its state, its box, and its
    // block in the table (for its name). The first: 2, this layout's mark.
    std::vector<jint> datos{static_cast<jint>(kx * 1000 + .5f), static_cast<jint>(ky * 1000 + .5f), px(200 - ancho / 2),
                            py(0), px(200 + ancho / 2), py(240), 2};
    for (const Port::OneScreen::UserBlock& b : Port::OneScreen::UserBlocks())
        datos.insert(datos.end(), {static_cast<jint>(b.key), b.state, px(b.left), py(b.top), px(b.right), py(b.bottom), b.block});
    jintArray r = env->NewIntArray(static_cast<jsize>(datos.size()));
    if (r != nullptr) env->SetIntArrayRegion(r, 0, static_cast<jsize>(datos.size()), datos.data());
    return r;
}

// (0.2.0-beta 132) a block's id in the table (onescreen.json's), for its name on the placing screen
extern "C" JNIEXPORT jstring JNICALL Java_com_mh4u_projectzax_ZaxMenuPlaces_nativeBlockId(JNIEnv* env, jclass, jint bloque) {
    return env->NewStringUTF(Port::OneScreen::BlockId(bloque));
}

extern "C" JNIEXPORT jboolean JNICALL Java_com_mh4u_projectzax_ZaxMotorControls_onMap(JNIEnv*, jclass, jfloat x, jfloat y) {
    SDL_FRect v;
    float ancho;
    {
        std::lock_guard<std::mutex> l(g_geo.cerrojo);
        const auto dentro = [&](const SDL_FRect& r) { return x >= r.x && y >= r.y && x < r.x + r.w && y < r.y + r.h; };
        if (dentro(g_geo.panel)) return JNI_TRUE;
        // (0.4.38) with the touch screen's panel shown, the menus the game draws on the top screen stay touchable
        if (!dentro(g_geo.vista)) return JNI_FALSE;
        v = g_geo.vista, ancho = g_geo.menu_ancho;
    }
    float sx = 0, sy = 0;
    u32 grupo = 0;
    return Port::OneScreen::MapMenuTouch(((x - v.x) / v.w - .5f) * ancho + 200, (y - v.y) * 240 / v.h, sx, sy, &grupo);
}
// (0.0.5c, found on Zax's phone: the item box's «Cámara» piece lay over its own list, and the list took the finger) a
// brought piece under the finger: the game's touch has it, not a list under it
extern "C" JNIEXPORT jboolean JNICALL Java_com_mh4u_projectzax_ZaxMotorControls_onPiece(JNIEnv*, jclass, jfloat x, jfloat y) {
    SDL_FRect v;
    float ancho;
    {
        std::lock_guard<std::mutex> l(g_geo.cerrojo);
        if (!(x >= g_geo.vista.x && y >= g_geo.vista.y && x < g_geo.vista.x + g_geo.vista.w && y < g_geo.vista.y + g_geo.vista.h))
            return JNI_FALSE;
        v = g_geo.vista, ancho = g_geo.menu_ancho;
    }
    return Port::OneScreen::PieceTouch(((x - v.x) / v.w - .5f) * ancho + 200, (y - v.y) * 240 / v.h) ? JNI_TRUE : JNI_FALSE;
}
// (0.4.38) the touch screen's own panel: a finger there is the game's stylus, never a menu's touch
// (0.2.0-beta, Zax: «extraigas la función como iconos de esos sin depender de la pantalla inferior») The touch controls'
// own buttons for two of the quest's touch panels. 0 «Señal»: a tap of the stylus on the Signal's panel where the
// player's layout has it (GameState::signal_slot), made by the main loop; false: this layout has no such panel, or the
// panels are not up. 1 «Cámara de objetivo»: the target camera's own tap (it needs no panel).
std::atomic<int> g_toque_panel{-1};  // the slot asked for, -1 none
extern "C" JNIEXPORT jboolean JNICALL Java_com_mh4u_projectzax_ZaxMotorControls_panelTap(JNIEnv*, jclass, jint cual) {
    if (cual == 1) {
        Port::Hooks::TapTargetCamera();
        return JNI_TRUE;
    }
    const auto juego = Port::Hooks::CurrentGameState();
    if (juego.signal_slot < 0 || juego.signal_slot > 5) return JNI_FALSE;
    g_toque_panel.store(juego.signal_slot);
    Despertar();
    return JNI_TRUE;
}
// (0.2.0-beta, Zax: «considera a todos los monstruos ya que eso se cambia según el monstruo») the Target Cam's monster,
// for the «Cámara de objetivo» button's picture: its row of the game's monster table (GameState::target_kind), -1 none
extern "C" JNIEXPORT jint JNICALL Java_com_mh4u_projectzax_ZaxMotorControls_targetKind(JNIEnv*, jclass) {
    return Port::Hooks::CurrentGameState().target_kind;
}
// (0.2.0-beta, Zax: «que se marque y se desmarque con su mira») the button's picture as the panel's: the monster marked,
// with 0x10000 (its sight), or, none marked, the one a tap would mark (the first found); 0xffff none found yet
extern "C" JNIEXPORT jint JNICALL Java_com_mh4u_projectzax_ZaxMotorControls_targetCamera(JNIEnv*, jclass) {
    const auto juego = Port::Hooks::CurrentGameState();
    if (juego.target_kind >= 0) return 0x10000 | (juego.target_kind & 0xffff);
    return juego.target_next_kind >= 0 ? (juego.target_next_kind & 0xffff) : 0xffff;
}
extern "C" JNIEXPORT jboolean JNICALL Java_com_mh4u_projectzax_ZaxMotorControls_onLowerPanel(JNIEnv*, jclass, jfloat x, jfloat y) {
    std::lock_guard<std::mutex> l(g_geo.cerrojo);
    const SDL_FRect& p = g_geo.panel;
    return p.w > 0 && p.h > 0 && x >= p.x && y >= p.y && x < p.x + p.w && y < p.y + p.h ? JNI_TRUE : JNI_FALSE;
}
extern "C" JNIEXPORT jboolean JNICALL Java_com_mh4u_projectzax_ZaxMotorControls_itemBar(JNIEnv* env, jclass, jfloatArray rect) {
    std::lock_guard<std::mutex> l(g_geo.cerrojo);
    if (!g_geo.barra_visible || rect == nullptr || env->GetArrayLength(rect) != 4) return JNI_FALSE;
    env->SetFloatArrayRegion(rect, 0, 4, g_geo.barra);
    return JNI_TRUE;
}
extern "C" JNIEXPORT void JNICALL Java_com_mh4u_projectzax_ZaxMotorControls_stepItem(JNIEnv*, jclass, jint sentido) {
    const auto s = Port::Hooks::CurrentGameState();
    if ((sentido == -1 || sentido == 1) && !s.front_end && s.menu == 0 && s.item_bar_shown == 1) Port::Hooks::ScrollItemBar(sentido);
}

namespace {

// ---- the start: folders, the log, launch.txt, the options

struct Arranque {
    std::string interna, carpeta;  // the app's internal folder, and its own (launch.txt's)
    std::map<std::string, std::string> lanzar;  // launch.txt
    std::string juego, codigo_origen, codigo, usuario, partidas;
    bool mod_de_codigo = false;
    bool solo_shaders = false;  // (0.4.53: «Precargar shaders», the pipelines' list alone)
};

// (0.4.74) The engine's folder: the one ZaxJuego gives in ZAX_CARPETA (files/motor, ZaxCarpetas.java), and without
// it (a run not started by the app) the same place, files/motor
void Carpetas(Arranque& a) {
    a.interna = SDL_GetAndroidInternalStoragePath() ? SDL_GetAndroidInternalStoragePath() : "";
    const char* dada = std::getenv("ZAX_CARPETA");
    a.carpeta = dada != nullptr && *dada != 0 ? dada : a.interna.empty() ? "" : a.interna + "/motor";
    if (!a.carpeta.empty()) mkdir(a.carpeta.c_str(), 0700);  // (EEXIST the usual answer)
}

// (0.2.0-beta, Zax: «es otro dispositivo que no tengo acceso… corrige el motor») A native crash's own lines in log.txt,
// so a log sent from a phone we cannot reach says where it died: the signal, the address, and the code's place (the
// library and the offset in it) of the instruction and of its caller, with the thread's name. Written with write() to
// stderr (log.txt), nothing allocated; then the handler that was there before (Android's own report) goes on.
namespace {
constexpr int kSenales[] = {SIGSEGV, SIGBUS, SIGABRT, SIGILL, SIGFPE};
struct sigaction g_senal_antes[5];
void PonTexto(char*& p, char* fin, const char* t) {
    while (t != nullptr && *t != 0 && p < fin) *p++ = *t++;
}
void PonHex(char*& p, char* fin, std::uint64_t v) {
    char d[16];
    int n = 0;
    do d[n++] = "0123456789abcdef"[v & 15], v >>= 4; while (v != 0 && n < 16);
    PonTexto(p, fin, "0x");
    while (n > 0 && p < fin) *p++ = d[--n];
}
void PonLugar(char*& p, char* fin, std::uint64_t pc) {
    PonHex(p, fin, pc);
    Dl_info donde{};
    if (pc != 0 && dladdr(reinterpret_cast<void*>(pc), &donde) != 0 && donde.dli_fname != nullptr) {
        const char* nombre = donde.dli_fname;
        for (const char* c = nombre; *c != 0; ++c)
            if (*c == '/') nombre = c + 1;
        PonTexto(p, fin, " (");
        PonTexto(p, fin, nombre);
        PonTexto(p, fin, "+");
        PonHex(p, fin, pc - reinterpret_cast<std::uint64_t>(donde.dli_fbase));
        if (donde.dli_sname != nullptr) PonTexto(p, fin, " "), PonTexto(p, fin, donde.dli_sname);
        PonTexto(p, fin, ")");
    }
}
void CaidaNativa(int senal, siginfo_t* info, void* contexto) {
    static volatile sig_atomic_t dentro = 0;
    int cual = 0;
    for (int i = 0; i < 5; ++i)
        if (kSenales[i] == senal) cual = i;
    if (!dentro) {
        dentro = 1;
        char texto[900];
        char* p = texto;
        char* fin = texto + sizeof(texto) - 2;
        char hilo[17] = {};
        prctl(PR_GET_NAME, hilo, 0, 0, 0);
        PonTexto(p, fin, "\n[crash] native crash: signal ");
        PonHex(p, fin, static_cast<std::uint64_t>(senal));
        PonTexto(p, fin, senal == SIGSEGV ? " (SIGSEGV)" : senal == SIGABRT ? " (SIGABRT)" : senal == SIGBUS ? " (SIGBUS)"
                         : senal == SIGILL ? " (SIGILL)" : " (SIGFPE)");
        PonTexto(p, fin, ", code ");
        PonHex(p, fin, info != nullptr ? static_cast<std::uint64_t>(static_cast<std::uint32_t>(info->si_code)) : 0);
        PonTexto(p, fin, ", address ");
        PonHex(p, fin, info != nullptr ? reinterpret_cast<std::uint64_t>(info->si_addr) : 0);
        PonTexto(p, fin, ", thread \"");
        PonTexto(p, fin, hilo);
        PonTexto(p, fin, "\"\n[crash] at ");
#if defined(__aarch64__)
        const auto* uc = static_cast<const ucontext_t*>(contexto);
        if (uc != nullptr) {
            PonLugar(p, fin, uc->uc_mcontext.pc);
            PonTexto(p, fin, "\n[crash] called from ");
            PonLugar(p, fin, uc->uc_mcontext.regs[30]);
            // a few return addresses up the stack, by the frame pointers (each one checked to stay in the stack's reach)
            std::uint64_t fp = uc->uc_mcontext.regs[29];
            const std::uint64_t sp = uc->uc_mcontext.sp;
            for (int k = 0; k < 6 && fp >= sp && fp < sp + (1u << 20) && (fp & 15) == 0; ++k) {
                const auto* par = reinterpret_cast<const std::uint64_t*>(fp);
                const std::uint64_t sig = par[0], ret = par[1];
                if (ret == 0) break;
                PonTexto(p, fin, "\n[crash]   <- ");
                PonLugar(p, fin, ret);
                if (sig <= fp) break;
                fp = sig;
            }
        }
#else
        (void)contexto;
        PonTexto(p, fin, "?");
#endif
        *p++ = '\n';
        [[maybe_unused]] const ssize_t escrito = write(2, texto, static_cast<size_t>(p - texto));
        fsync(2);
        zax_arranque_caida(senal);  // (a crash while the game starts: the next start takes a safer level, zax_arranque.h)
    }
    const struct sigaction& antes = g_senal_antes[cual];
    if ((antes.sa_flags & SA_SIGINFO) != 0 && antes.sa_sigaction != nullptr) {
        antes.sa_sigaction(senal, info, contexto);
        return;
    }
    if (antes.sa_handler != SIG_DFL && antes.sa_handler != SIG_IGN) {
        antes.sa_handler(senal);
        return;
    }
    struct sigaction defecto{};
    defecto.sa_handler = SIG_DFL;
    sigaction(senal, &defecto, nullptr);  // (the instruction faults again and the process ends as it would have)
}
void zax_caida_nativa_instalar() {
    for (int i = 0; i < 5; ++i) {
        struct sigaction a{};
        a.sa_sigaction = CaidaNativa;
        a.sa_flags = SA_SIGINFO | SA_ONSTACK;
        sigemptyset(&a.sa_mask);
        sigaction(kSenales[i], &a, &g_senal_antes[i]);
    }
}
}  // namespace

// stderr into log.txt (what Share log sends), the last two sessions' kept as log_prev.txt and log_prev2.txt
void Registro(const Arranque& a) {
    if (a.carpeta.empty()) return;
    std::rename((a.carpeta + "/log_prev.txt").c_str(), (a.carpeta + "/log_prev2.txt").c_str());
    std::rename((a.carpeta + "/log.txt").c_str(), (a.carpeta + "/log_prev.txt").c_str());
    std::freopen((a.carpeta + "/log.txt").c_str(), "w", stderr);
    zax_caida_nativa_instalar();  // (0.2.0-beta: a native crash leaves its own line in log.txt)
    // (0.2.0-beta 130, Zax: «quita el rastreador que ocupa carga… optimízalo») the log no longer goes to the file line by
    // line (a write to storage for each one, from the game's thread too): a 64 KB buffer, written out by the main loop
    // twice a second (VolcarRegistro), before the app goes to the background, and at a crash (the crash's own line is
    // written straight to the file, as before)
    static char buffer[64 * 1024];
    std::setvbuf(stderr, buffer, _IOFBF, sizeof buffer);
}

// (130) the log out to its file, and kept under 32 MB (zax_registro_tope: it was never called), twice a second at most
void VolcarRegistro(bool ya) {
    static Uint64 ultimo = 0;
    const Uint64 ahora = SDL_GetTicks();
    if (!ya && ahora - ultimo < 500) return;
    ultimo = ahora;
    zax_registro_tope();
    std::fflush(stderr);
}

// The engine's switches as mh4u-app.ini has them (each at the start; the menus change them live afterwards)
void Interruptores() {
    const auto n = [](const char* clave, int si_no, int lo, int hi) { return std::clamp(zax_ajuste_int("Graphics", clave, si_no), lo, hi); };
    mh4n::stereo_depth.store(0);  // (the single-view effects use the world's colour and depth before the HUD)
    mh4n::scene_focus.store(n("SceneFocus", 0, 0, 100));
    mh4n::glow_radius.store(n("GlowRadius", 0, 0, 100));
    mh4n::shadow_strength.store(n("ShadowStrength", 50, 0, 100));  // (0.4.40)
    mh4n::shadow_edges.store(n("ShadowEdges", 0, 0, 4));            // (0.4.42; 0.4.64: 3 detailed, 4 procedural)
    mh4n::shadow_scale.store(n("ShadowScale", 1, 1, mh4n::kShadowScaleMax));  // (0.4.65)
    mh4n::blur_radius.store(n("BlurRadius", 0, 0, 100));
    mh4n::facet_strength.store(n("FacetStrength", zax_ajuste_bool("Graphics", "SceneFacets", false) ? 100 : 0, 0, 100));
    mh4n::scene_tier.store(n("SceneTier", 1, 0, 2));
    mh4n::edge_smooth.store(n("EdgeSmooth", 0, 0, 1));  // (0.4.52: the engine's own edge smoothing)
    // (0.2.0-beta 133, Zax: «quitar la función pantalla sobre el juego desde la raíz») its switch out of the file too
    if (zax_ajuste_quitar("Display", "TouchScreenOnTop")) zax_ajustes_guardar();
    // (0.2.0-beta 135, Zax: «que los ajustes se reflejen según el usuario lo haga; nosotros nos encargamos de mejorar la
    // reproducción») the quality levels and the automatic level turned the dynamic resolution on, and it took the scale
    // the player chose down by itself (×3 to ×2 on the POCO X5 Pro): once, it goes off; from here only its own switch
    // (Gráficos › Resolución dinámica) turns it on, and the 3D is drawn at the scale chosen, as it is
    if (zax_ajuste("Graphics", "DynamicOwnSwitch", "") != "on") {
        zax_ajuste_poner("Graphics", "DynamicScale", "off");
        zax_ajuste_poner("Graphics", "DynamicOwnSwitch", "on");
        zax_ajustes_guardar();
        std::fprintf(stderr, "[Info] App: the dynamic resolution only by its own switch now: off, the 3D at the scale chosen\n");
    }
}

void Guardar(const char* que) {
    std::string error;
    if (!zax_ajustes_guardar(&error)) Anotar("%s: %s", que, error.c_str());
}

// The touch screen's panel at the start: hidden unless the player showed it (0.4.52); 0.4.29's one-screen change undone
// once; a code mod that draws the touch screen's menus itself starts with it hidden, once
bool PanelAlEmpezar(bool mod_de_codigo) {
    bool panel = zax_ajuste_bool("Display", "TouchScreen", false);
    if (zax_ajuste("Display", "PanelRule", "") == "own") {
        zax_ajuste_poner("Display", "PanelRule", "menu");
        zax_ajuste_poner("Display", "TouchScreen", "hidden");
        panel = false;
        Guardar("the touch panel's setting");
    }
    const bool preparado = zax_ajuste("Display", "CodeModSetup", "") == "done";
    if (mod_de_codigo && !preparado) {
        zax_ajuste_poner("Display", "CodeModSetup", "done");
        zax_ajuste_poner("Display", "TouchScreen", "hidden");
        panel = false;
        Guardar("the code mod's first setup");
    } else if (!mod_de_codigo && preparado) {
        zax_ajuste_poner("Display", "CodeModSetup", "");  // (the mod is gone: one put back later is set up again)
        Guardar("the code mod's first setup");
    }
    return panel;
}

// 0.4.32: one switch for each effect, the game's own and the engine's together. Whoever had the engine's glow or depth
// of field on with the game's off keeps seeing it: that switch goes on, once.
void UnInterruptor() {
    if (zax_ajuste_bool("Graphics", "OneSwitchEffects", false)) return;
    const auto apagado = [](std::string v) {
        for (char& c : v) c = static_cast<char>(std::tolower(static_cast<unsigned char>(c)));
        return v == "off" || v == "false" || v == "no" || v == "0";
    };
    for (const auto& [motor, juego] : {std::pair<const char*, const char*>{"GlowRadius", "bloom"}, {"BlurRadius", "depth_of_field"}}) {
        if (zax_ajuste_int("Graphics", motor, 0) > 0 && apagado(zax_opcion(juego))) {
            Anotar("one switch for %s: the game's was off with the engine's on, now on", juego);
            zax_opcion_poner(juego, "on");
        }
    }
    zax_ajuste_poner("Graphics", "OneSwitchEffects", "on");
    if (!zax_ajustes_guardar()) zax_ajustes_releer();
}

// (0.2.0-beta 135, Zax: «dame medidas reales de FPS antes y después, por resolución») A measurement's live probe: the
// phone bridge writes motor/sonda-viva.txt (its «escribir»), and every 2 s the app looks at it: «escala=<quarters>» fixes
// the resolution, «parejo=0|1» turns the even pacing off or on and «pases=N» has the renderer time each of its passes on
// the GPU for the next N display transfers (log.txt's «PT» lines), for this run only (nothing is kept in the player's
// settings, and a file older than this run is not read). Each phase goes to log.txt and, with the pacing trace on, as a
// mark (kMeasure). No file, or nothing in it: nothing changes.
const time_t g_inicio_proceso = time(nullptr);
void SondaViva(const std::string& carpeta) {
    static uint64_t siguiente = 0;
    static struct timespec visto {};
    const uint64_t ahora = SDL_GetTicks();
    if (ahora < siguiente) return;
    siguiente = ahora + 2000;
    const std::string ruta = carpeta + "/sonda-viva.txt";
    struct stat st {};
    if (stat(ruta.c_str(), &st) != 0 || st.st_mtim.tv_sec < g_inicio_proceso) return;
    if (st.st_mtim.tv_sec == visto.tv_sec && st.st_mtim.tv_nsec == visto.tv_nsec) return;
    visto = st.st_mtim;
    const auto claves = Claves(ruta);
    int q = 0, parejo = -1, pases = 0;
    bool suelta = false;  // (escala=0: the probe lets go, the player's own resolution again, in this same session)
    if (const auto it = claves.find("escala"); it != claves.end()) {
        q = std::atoi(it->second.c_str());
        suelta = q == 0 && zax_render::probe_q.load() > 0;
    }
    if (suelta) {
        zax_render::probe_q.store(0);
        {
            std::lock_guard lock(zax_render::settings_mutex);
            zax_render::configure();
        }
        mh4n::pacing::Mark(mh4n::pacing::kMeasure, 0u);
        std::fprintf(stderr, "[Info] App: a measurement's phase over (sonda-viva.txt): the player's own resolution, x%.2f\n",
                     mh4n::zaxRequestedScale.load() / 4.0);
    }
    if (const auto it = claves.find("parejo"); it != claves.end()) parejo = it->second == "1" ? 1 : it->second == "0" ? 0 : -1;
    if (const auto it = claves.find("pases"); it != claves.end()) pases = std::clamp(std::atoi(it->second.c_str()), 0, 64);
    if (pases > 0) mh4n::zaxPassTraceRequest.store(static_cast<unsigned>(pases));
    if (q <= 0 && parejo < 0) return;
    if (q > 0) {
        zax_render::probe_q.store(q);
        std::lock_guard lock(zax_render::settings_mutex);
        zax_render::configure();
    }
    if (parejo >= 0) zax_opcion_solo_ahora("even_pace", parejo ? "on" : "off");
    const int usada = static_cast<int>(zax_render::measured());
    mh4n::pacing::Mark(mh4n::pacing::kMeasure,
                       static_cast<uint32_t>(usada) + (parejo == 1 ? 256u : parejo == 0 ? 512u : 0u));
    std::fprintf(stderr, "[Info] App: a measurement's phase (sonda-viva.txt): x%.2f%s\n", usada / 4.0,
                 parejo == 1 ? ", even pacing on" : parejo == 0 ? ", even pacing off" : "");
}

// mh4u.ini's fps as a cap for the screen ("Sin límite": its fastest mode, a vote of 240)
float FpsDelIni(const std::string& usuario) {
    const float fps = static_cast<float>(std::atof(ClaveIni(Claves(usuario + "/mh4u.ini"), "fps").c_str()));
    return fps > 0 ? fps : 30.0f;
}

// What the runtime is started with (the game folder, the code, the user folder, the settings that apply at start, this
// phone's workarounds and launch.txt's own)
std::vector<std::string> Argumentos(const Arranque& a, int pantalla_w, int pantalla_h) {
    std::vector<std::string> args = {"mh4u", a.juego, "--code", a.codigo, "--user", a.usuario, "--gpu", "native-display",
                                     "--input-source", "live", "--audio", "sdl", "--frames", "4000000000"};  // (no end)
    if (!a.partidas.empty()) args.insert(args.end(), {"--saves", a.partidas + "/sdmc"});
    if (const std::string v = zax_ajuste("Audio", "Volume", ""); !v.empty())
        args.insert(args.end(), {"--volume", std::to_string(std::clamp(std::atoi(v.c_str()), 0, 100))});
    // the 3D resolution: a percent of the phone's own (0: the 3DS's), the Adreno fix's floor and the GPU's limit taken in
    const int porcentaje = std::clamp(zax_ajuste_int("Graphics", "RenderScale", kZaxEscalaInicial), 0, 100);
    zax_ventana_tamano(pantalla_w, pantalla_h);
    const bool arreglo = zax_adreno_arreglo_pedido();
    const int pedidas = zax_escala_veces(porcentaje);
    int veces = zax_escala_usada(porcentaje, arreglo);
    if (const int tope = zax_arranque_tope_cuartos(); tope > 0 && veces > tope / 4) {  // (0.2.0-beta: a safe start's level)
        std::fprintf(stderr, "[Info] App: the safe start's level %d draws the 3D at %dx at most\n", zax_arranque_nivel(), tope / 4);
        veces = tope / 4;
    }
    zax_render::configure();  // (older percent-only presets kept until the new slider is used)
    std::fprintf(stderr, "[Info] App: the 3D at %d %% of the %dx%d screen: %d times the console's\n", porcentaje, pantalla_w,
                 pantalla_h, pedidas);
    if (zax_adreno_bandas()) {
        const uint32_t api = zax_gpu_api();
        std::fprintf(stderr, "[Info] App: %s, Vulkan %u.%u.%u: the Adreno fix %s%s\n", zax_gpu_nombre().c_str(),
                     (api >> 22) & 0x7Fu, (api >> 12) & 0x3FFu, api & 0xFFFu, arreglo ? "on its own" : "off",
                     veces != pedidas ? "; 3 times the console's at least (fewer than 720 lines come out wrong there)" : "");
    }
    if (const int tope = zax_gpu_escala_max(); tope > 0 && zax_adreno_escala(pedidas, arreglo) > tope)
        std::fprintf(stderr, "[Info] App: 3D resolution: drawn at %dx, the most this GPU can (its images go up to %u pixels, "
                             "the render targets are 1024 of the 3DS's rows times it)\n",
                     veces, zax_gpu_imagen_max());
    args.insert(args.end(), {"--scale", std::to_string(veces)});
    // the game's dither is a fine grid over everything above 1x: off there unless mh4u.ini has the key
    if (veces > 1) {
        bool dicho = false;
        for (const auto& par : Claves(a.usuario + "/mh4u.ini")) {
            std::string nombre = par.first;
            nombre.erase(nombre.find_last_not_of(' ') + 1);
            dicho |= nombre == "dither";
        }
        if (!dicho) setenv("MH4U_DITHER", "0", 1);
    }
    args.insert(args.end(), {"--render-thread", zax_ajuste("Graphics", "RenderThread", "on") == "off" ? "off" : "on"});
    // PowerVR: its compiler crashes building the ubershader, and a Rogue's also with the saved list on a worker while
    // the renderer builds its own (a SIGSEGV in libusc.so): no ubershader; the list on one worker (a B-Series), or none at
    // all (a Rogue: every pipeline built when first drawn). MH4U_POWERVR_LIST=1|0 decides it on any PowerVR (a test).
    if (const std::string gpu = zax_gpu_nombre(); gpu.find("PowerVR") != std::string::npos) {
        const char* v = std::getenv("MH4U_POWERVR_LIST");
        const bool rogue = gpu.find("Rogue") != std::string::npos;
        const bool lista = v != nullptr && (*v == '0' || *v == '1') ? *v == '1' : !rogue;
        args.push_back("--no-ubershader");
        if (lista) args.insert(args.end(), {"--pipeline-workers", "1"});
        else args.push_back("--no-pipeline-list");
        std::fprintf(stderr, "[Info] App: PowerVR (%s): pipelines built one at a time, no ubershader, %s\n", gpu.c_str(),
                     lista ? "the saved list on one worker from the start" : "no list at start: each one when first drawn");
    }
    if (a.lanzar.count("args")) {
        std::istringstream mas(a.lanzar.at("args"));
        for (std::string x; mas >> x;) args.push_back(x);
    }
    const auto tiene = [&](const char* x) { return std::find(args.begin(), args.end(), x) != args.end(); };
    // in a Gathering Hall the game's clock waits for a host that sent nothing for half a second (a frame lost on a slow
    // link holds the rest back about a second, which the game takes for a host that left); launch.txt's args may say
    if (!tiene("--link-hold")) args.insert(args.end(), {"--link-hold", "500"});
    // the controls reach the game at its next HID update, not at the next boundary of a game frame (one to two frames
    // sooner); not with a recording or a latch of launch.txt's, nor with MH4U_INPUT_LATCH=frame
    if (!tiene("--input-latch") && !tiene("--record-input")) {
        const char* v = std::getenv("MH4U_INPUT_LATCH");
        args.insert(args.end(), {"--input-latch", v != nullptr && std::strcmp(v, "frame") == 0 ? "frame" : "none"});
    }
    zax_arranque_argumentos(args);  // (0.2.0-beta: the safe start's level, zax_arranque.h)
    // (0.4.61) the pipelines' builders as the phone's profile sizes them (zax_device.c)
    if (zax_device()->pipeline_workers > 0 && !tiene("--pipeline-workers"))
        args.insert(args.end(), {"--pipeline-workers", std::to_string(zax_device()->pipeline_workers)});
    return args;
}

}  // namespace

int main(int argc, char* argv[]) {
    Arranque a;
    // (0.4.53) the launcher's «Precargar shaders» (ZaxJuego.getArguments): the pipelines' list alone, no game
    a.solo_shaders = argc > 1 && argv[1] != nullptr && std::strcmp(argv[1], "precarga-shaders") == 0;
    zax_shader_load::preload_mode.store(a.solo_shaders ? 1 : 0);
    // (137, Zax: «los shaders en segundo plano consumen: que se use lo cargado, y si algo nuevo aparece se genere ahí, sin
    // mostrar barras») in the game the list is not compiled at the start (caching_provider.cpp: each key is built when a
    // draw asks for it, out of the driver's blob «Precargar shaders» left); the preload compiles all of it
    setenv("MH4N_PIPELINE_LIST_AT_START", a.solo_shaders ? "1" : "0", 1);
    Anotar(ZAX_ENGINE_NAME " " ZAX_ENGINE_VERSION " (" ZAX_APP_NAME " " ZAX_APP_VERSION ")");
    zax_reloj_inicio();
    SDL_SetHint(SDL_HINT_ORIENTATIONS, "LandscapeLeft LandscapeRight");
    SDL_SetHint(SDL_HINT_ANDROID_TRAP_BACK_BUTTON, "1");
    if (!SDL_Init(SDL_INIT_VIDEO | SDL_INIT_GAMEPAD | SDL_INIT_AUDIO | SDL_INIT_EVENTS | SDL_INIT_SENSOR)) {  // (the gyro)
        Anotar("SDL_Init: %s", SDL_GetError());
        return 1;
    }
    Carpetas(a);
    Registro(a);
    std::fprintf(stderr, "[Info] App: " ZAX_APP_NAME " " ZAX_APP_VERSION ", " ZAX_ENGINE_NAME " " ZAX_ENGINE_VERSION "\n");
    a.lanzar = Claves(a.carpeta + "/launch.txt");
    if (a.lanzar.count("env")) {  // (a test run's variables: MH4U_ADPF=0, MH4N_GPU_COUNTERS=1...)
        std::istringstream vars(a.lanzar["env"]);
        for (std::string v; vars >> v;)
            if (const size_t igual = v.find('='); igual != std::string::npos && igual > 0)
                setenv(v.substr(0, igual).c_str(), v.substr(igual + 1).c_str(), 1);
    }
    // (0.2.0-beta 135, Zax: «dame medidas reales de FPS antes y después, por resolución») Measurement aids, asked for from
    // the PC through the phone bridge (sonda.txt's MH4U_TRACE_ words, ValHabarRuntime.sonda), for this run only; nothing
    // of the player's settings changes: MH4U_TRACE_PACING=1 the pacing trace (mh4n pacing_trace.h) to motor/pacing.bin,
    // (=2: with the renderer's own clock on each part of its frame, MH4N_GPU_COUNTERS, which costs it a little),
    // MH4U_TRACE_EVEN=0|1 the even pacing off or on, MH4U_TRACE_SCALE=<quarters> a fixed resolution (zax_render_settings.h)
    if (const char* v = std::getenv("MH4U_TRACE_PACING"); v != nullptr && (v[0] == '1' || v[0] == '2') && v[1] == 0) {
        setenv("MH4N_PACING_TRACE", (a.carpeta + "/pacing.bin").c_str(), 1);
        setenv("MH4N_PACING_TRACE_MB", "64", 0);  // (the scheduler's idle marks alone fill 16 MB in under 3 minutes)
        if (v[0] == '2') setenv("MH4N_GPU_COUNTERS", "1", 1);
        std::fprintf(stderr, "[Info] App: a measurement: the pacing trace to motor/pacing.bin%s\n",
                     v[0] == '2' ? ", with the renderer's own clock on each part of its frame" : "");
    }
    if (const char* v = std::getenv("MH4U_TRACE_GL"); v != nullptr && v[0] == '1' && v[1] == 0) {
        setenv("MH4U_GL_TIMER", "1", 1);  // (the app's own GL time drawing the top screen into the window: kAppTopGpu)
        std::fprintf(stderr, "[Info] App: a measurement: the app's GL time on the trace\n");
    }
    if (const char* v = std::getenv("MH4U_TRACE_EVEN"); v != nullptr && (v[0] == '0' || v[0] == '1') && v[1] == 0) {
        setenv("MH4U_EVEN_PACE", v[0] == '1' ? "on" : "off", 1);
        std::fprintf(stderr, "[Info] App: a measurement: the even pacing %s\n", v[0] == '1' ? "on" : "off");
    }
    zax_arranque_iniciar(a.carpeta);  // (0.2.0-beta: the safe start's level, its variables set: zax_arranque.h)
    zax_registro_entorno();
    const auto de_lanzar = [&](const char* clave, const std::string& si_no) { return a.lanzar.count(clave) ? a.lanzar[clave] : si_no; };
    a.juego = de_lanzar("game", a.carpeta + "/game");
    a.codigo_origen = de_lanzar("code", a.carpeta + "/libmh4u_code_projectzax.so");
    a.usuario = de_lanzar("user", a.carpeta + "/user");
    a.codigo = a.interna + "/libmh4u_code_projectzax.so";
    // the save folder: only with the app's own user folder (a test run's user folder plays with its own copy, never with
    // the player's save; its save_folder= may name a copy of one)
    const bool usuario_propio = MismaCarpeta(a.usuario, a.carpeta + "/user");
    a.partidas = usuario_propio ? PrimeraLinea(a.carpeta + "/save_folder.txt") : de_lanzar("save_folder", "");
    if (!usuario_propio && Existe(a.carpeta + "/save_folder.txt"))
        Anotar("a test run's user folder (%s): the player's save folder isn't used", a.usuario.c_str());
    MarcaPartida marca;
    if (!a.partidas.empty()) {
        auto equipo = Claves(a.carpeta + "/device.txt");
        marca = MarcaPartida{a.partidas, equipo["id"], equipo["name"]};
        Anotar("saves in %s%s", a.partidas.c_str(), Existe(a.partidas + "/sdmc") ? "" : " (with no sdmc folder in it yet)");
    }
    zax_ajustes_iniciar(de_lanzar("settings", a.carpeta));
    zax_seguimiento_poner(zax_ajuste_bool("Log", "Tracking", false));  // (0.0.6: on only in a test build; before the log's detail)
    zax_registro_detalle(zax_ajuste_bool("Log", "Detailed", false));  // (135: the log's detail, its switch in Sistema)
    zax_image::restore();
    Interruptores();
    zax_hunt::LoadPlace();  // (the monsters' bars where the layout editor put them)
    zax_registro_ini("the app's settings, mh4u-app.ini (without names or passwords)", zax_ajustes_ruta());
    zax_cache_al_iniciar(a.usuario);  // (a cleared shader cache, when asked: before the runtime reads any of it)
    // HD texture packs: the game folder's textures/ (the emulators' packs as they come), never shipped
    setenv("ZAX_DEFAULT_TEXTURES", (a.usuario + "/load/textures").c_str(), 1);
    if (const std::string carpeta_juego = PrimeraLinea(a.carpeta + "/game_folder.txt"); !carpeta_juego.empty()) {
        const std::string packs = carpeta_juego + "/textures";
        struct stat st{};
        if (stat(packs.c_str(), &st) == 0 && S_ISDIR(st.st_mode)) {
            setenv("ZAX_DEFAULT_TEXTURES", packs.c_str(), 1);
            setenv("MH4N_TEXTURE_PACKS", packs.c_str(), 0);
            std::fprintf(stderr, "[Info] App: HD textures read from %s\n", packs.c_str());
        }
    }
    if (std::getenv("ZAX_MOD_PACKAGE")) setenv("MH4N_HD_SCALE", "full", 1);  // (our imports keep every texel)
    else if (zax_ajuste("Graphics", "HdPackSize", "full") == "half") setenv("MH4N_HD_SCALE", "half", 0);
    const auto mods = mh4n::mods::Enabled(mh4n::mods::Folder(a.usuario), zax_juego_titulo(a.juego));
    a.mod_de_codigo = std::any_of(mods.begin(), mods.end(), [](const mh4n::mods::Mod& m) { return m.code; });
    g_disposicion_propia = !a.mod_de_codigo;
    const bool panel = PanelAlEmpezar(a.mod_de_codigo);
    g_panel_original.store(panel, std::memory_order_relaxed);
    g_tactil_oculta.store(!panel, std::memory_order_relaxed);
    // the touch screen's menus on the top screen while it's hidden (a code mod that draws them itself keeps ours off)
    setenv("MH4U_SINGLE_SCREEN", !panel && g_disposicion_propia ? "on" : "off", 1);
    if (!a.mod_de_codigo) {
        setenv("MH4U_WIDESCREEN", "match", 0);
        setenv("MH4U_WIDE_RENDER", "on", 0);
    }
    mkdir(a.usuario.c_str(), 0770);
    zax_opciones_iniciar(a.usuario);
    UnInterruptor();
    zax_registro_ini("the game's own settings, mh4u.ini", a.usuario + "/mh4u.ini");
    {  // the port's own cheats (faster eating and drinking), off, the first time (zax_contenido.h)
        const unsigned long long titulo = zax_juego_titulo(a.juego);
        Anotar("the game's title: %016llX", titulo);
        size_t n = 0;
        if (void* datos = SDL_LoadFile("cheats/comer_rapido.txt", &n)) {  // (the APK's assets)
            zax_trucos_propios(a.usuario, titulo, std::string(static_cast<const char*>(datos), n));
            SDL_free(datos);
        }
    }
    Anotar("the game from %s, its code from %s, the player's files in %s", a.juego.c_str(), a.codigo_origen.c_str(), a.usuario.c_str());
    const float fps = FpsDelIni(a.usuario);
    const bool sin_limite = fps >= zax_radial::kFpsUnlimited;  // (0.4.48: "Sin límite")
    zax_jni_llamar("topeDeCuadros", "(F)V", static_cast<double>(sin_limite ? 240.f : fps));  // (a float goes as a double)
    zax_pace_set_fps(sin_limite ? 120.f : fps);

    SDL_Window* ventana = SDL_CreateWindow("MH4U", 0, 0, SDL_WINDOW_FULLSCREEN | SDL_WINDOW_HIGH_PIXEL_DENSITY);
    if (ventana == nullptr) {
        Anotar("SDL_CreateWindow: %s", SDL_GetError());
        return 1;
    }
    SDL_Renderer* sdl = SDL_CreateRenderer(ventana, nullptr);
    if (sdl == nullptr) {
        Anotar("SDL_CreateRenderer: %s", SDL_GetError());
        return 1;
    }
    zax_vsync::apply(sdl, true);
    zax_pace_vote(ventana, sin_limite ? 240.f : fps);
    int win_w = 0, win_h = 0;
    SDL_GetRenderOutputSize(sdl, &win_w, &win_h);
    int pantalla_w = win_w, pantalla_h = win_h;  // (a display mode only before SDL knows the drawable's size)
    if (const SDL_DisplayMode* modo = SDL_GetDesktopDisplayMode(SDL_GetDisplayForWindow(ventana));
        modo != nullptr && (win_w <= 0 || win_h <= 0) && modo->w > 0 && modo->h > 0) {
        pantalla_w = std::max(modo->w, modo->h);
        pantalla_h = std::min(modo->w, modo->h);
    }
    std::fprintf(stderr, "[Info] App: window %dx%d (%s), screen %dx%d\n", win_w, win_h, SDL_GetRendererName(sdl), pantalla_w, pantalla_h);
    g_forma_arriba = a.mod_de_codigo ? FormaArriba(Claves(a.usuario + "/mh4u.ini"), pantalla_w, pantalla_h) : 0.0f;
    {
        const char* cpu = std::getenv("MH4U_PRESENT_CPU");  // (=1: the pixels read back and uploaded, a test)
        g_compartidas = zax_pantallas_iniciar(sdl) && !(cpu != nullptr && *cpu == '1');
        g_despertador = eventfd(0, EFD_NONBLOCK | EFD_CLOEXEC);
        g_mando_fd = eventfd(0, EFD_NONBLOCK | EFD_CLOEXEC);
        if (g_despertador >= 0) SDL_AddEventWatch(AlEvento, nullptr);
        std::fprintf(stderr, "[Info] App: the screens reach the window %s\n",
                     g_compartidas ? "without a copy (the renderer's own buffers)" : "through a copy of their pixels");
    }
    zax_pace_thread(ZAX_PACE_PRESENT);  // (0.4.61: Motor Zax's own frame pace, zax_pace.h)
    // the game's frames on its VBlank, the VBlank on the display's vsync; the cartridge's file delays at a quarter; the
    // job workers polled every 200 us above 60 FPS (launch.txt's env= can set each back)
    setenv("MH4U_PACE", "vblank", 0);
    setenv("MH4U_LIMITER_SLEEP", "1", 0);
    setenv("MH4N_IO_LATENCY_SCALE", "25", 0);
    setenv("MH4U_JOB_POLL_US", "200", 0);
    zax_device_start(zax_gpu_nombre().c_str());  // (the phone as the engine sees it: zax_device.c)
    zax_pace_start([] { return static_cast<int64_t>(LlamarActividadLargo("plazoDePresentacionNs")); });
    zax_heat_start();      // (0.4.63)
    zax_driver_iniciar();  // (the Vulkan driver the game runs on)
    zax_en_vivo_inicio();  // (the shadows, the reverb as mh4u-app.ini has them)
    {
        ZaxColor color;
        zax_ajustes_color(&color);
        zax_pantallas_color(color);
        zax_pantallas_ps1(zax_ajuste_bool("Graphics", "Ps1Filter", false), zax_gama(zax_ajuste("Graphics", "LowEnd", "off")) == ZAX_GAMA_LADRILLO);
        zax_upscale_set(!strcasecmp(zax_ajuste("Graphics", "Upscale", "smooth").c_str(), "fsr1"),
                        std::clamp(zax_ajuste_int("Graphics", "Fsr1Sharpness", 80), 0, 100) / 100.0f);
        // (0.2.0-beta 117, Zax: «que esté para activar como opción pero apagado por defecto») a switch an earlier build
        // turned on is put back off once; from then on it is what the player chooses in Gráficos › Calidad
        if (zax_ajuste_int("Graphics", "EdgeRebuildDefault", 0) < 117) {
            zax_ajuste_poner_int("Graphics", "EdgeRebuild", 0);
            zax_ajuste_poner_int("Graphics", "EdgeRebuildDefault", 117);
        }
        zax_upscale_rebuild_set(zax_ajuste_bool("Graphics", "EdgeRebuild", false));  // (0.2.0-beta: off as it comes)
    }

    std::string problema;
    if (!Existe(a.juego + "/exheader.bin")) problema = "The game isn't prepared in " + a.juego;
    else if (!CopiarSiCambio(a.codigo_origen, a.codigo)) problema = "The game's code library isn't in " + a.codigo_origen;
    if (problema.empty()) {  // (its .id beside it, always: the runtime checks the two come from the same build)
        const auto sin_so = [](const std::string& so) { return so.substr(0, so.size() - 3); };
        std::ifstream entrada(sin_so(a.codigo_origen) + ".id", std::ios::binary);
        const std::string id((std::istreambuf_iterator<char>(entrada)), std::istreambuf_iterator<char>());
        if (entrada.is_open() && !id.empty()) std::ofstream(sin_so(a.codigo) + ".id", std::ios::binary | std::ios::trunc) << id;
        else unlink((sin_so(a.codigo) + ".id").c_str());
    }

    std::thread hilo_juego;
    if (problema.empty()) {
        Port::Hooks::SetWindowSize(static_cast<std::uint32_t>(std::max(pantalla_w, pantalla_h)),
                                   static_cast<std::uint32_t>(std::min(pantalla_w, pantalla_h)));
        const std::vector<std::string> args = Argumentos(a, pantalla_w, pantalla_h);
        mh4n::gpu::queue::SetRendererThreadStartHook([] { zax_pace_thread(ZAX_PACE_RENDER); });
        if (!a.solo_shaders) zax_shader_load::StartOfGame(a.usuario);  // (0.4.53)
        hilo_juego = std::thread([args, solo = a.solo_shaders, usuario = a.usuario] {
            mh4n::SetHostThreadName(solo ? "mh4u-shaders" : "mh4u-game");
            zax_pace_thread(ZAX_PACE_GAME);
            std::vector<const char*> argv;
            for (const std::string& x : args) argv.push_back(x.c_str());
            const mh4n::Options opciones = mh4n::ParseOptions("runner", static_cast<int>(argv.size()), argv.data());
            int estado = 2;
            if (opciones.ok() && solo) {
                estado = zax_shader_load::Preload(opciones, usuario);  // (the list alone; no runtime, no game)
                if (estado == 0) zax_arranque_bien();                    // (0.2.0-beta: its pipelines all built)
            } else if (opciones.ok()) {
                mh4n::Runtime runtime;
                estado = runtime.Boot(opciones);
                zax_sala_reloj(nullptr);
            }
            const char* que = solo ? "the shaders' preload" : "the game";
            Anotar("%s is over (status %d)", que, estado);
            std::fprintf(stderr, "[Info] App: %s is over (status %d)\n", que, estado);
            g_estado_juego.store(estado);
            g_juego.store(nullptr);
            g_juego_acabo.store(true);
        });
    } else {
        Anotar("%s", problema.c_str());
        std::fprintf(stderr, "[Error] App: %s\n", problema.c_str());
    }

    // ---- the main loop: the events and the controls, the game's newest pictures, and a present when there's
    // something to show (a new picture, an input, a menu): otherwise a wait on the next publication, event or picture
    ZaxPantalla pantallas[2];
    ZaxPantalla& arriba = pantallas[0];
    ZaxPantalla& abajo = pantallas[1];
    arriba.arriba = true;
    u64 serie_vista = 0;
    u32 cuadro_visto = 0;
    bool abajo_visible = g_panel_original.load(std::memory_order_relaxed);
    bool mapa_propio = false;  // (0.2.0-beta: the quest's map panel drawn by the app, GameState::map_slot)
    bool sigue = problema.empty(), cerrando = false, pausa_fuera = false;
    const Panel panel_opciones = LeerPanel();
    Disposicion disp = Disponer(win_w, win_h, 400, 240, 320, 240, abajo_visible, panel_opciones, true);
    mh4n::InputState enviado;

    // the finger on the game's touch screen: on its panel, or on the menus the game draws on the top screen
    enum class Sitio { Nada, Tactil, Menu };
    struct Ruta {
        Sitio sitio = Sitio::Nada;
        u32 grupo = 0;
        SDL_FRect caja{};
    } tomada;
    SDL_FingerID dedo = 0;
    bool tocando = false;
    float dedo_x = 0, dedo_y = 0;
    const auto en = [](float x, float y, const SDL_FRect& r) { return r.w > 0 && r.h > 0 && x >= r.x && x < r.x + r.w && y >= r.y && y < r.y + r.h; };
    const auto ruta_en = [&](float x, float y, float& sx, float& sy) -> Ruta {
        if (disp.abajo_visible && en(x, y, disp.abajo)) {
            sx = (x - disp.abajo.x) / disp.abajo.w * 320, sy = (y - disp.abajo.y) / disp.abajo.h * 240;
            return {Sitio::Tactil, 0, disp.abajo};
        }
        // (0.4.38) the game's touch menus it draws on the top screen answer the finger where they are, panel or not
        if (en(x, y, disp.arriba) && arriba.ancho > 0 && arriba.alto > 0) {
            const float ancho = 240.f * arriba.ancho / arriba.alto;
            const float tx = ((x - disp.arriba.x) / disp.arriba.w - .5f) * ancho + 200, ty = (y - disp.arriba.y) * 240 / disp.arriba.h;
            u32 grupo = 0;
            if (Port::OneScreen::MapMenuTouch(tx, ty, sx, sy, &grupo)) return {Sitio::Menu, grupo, disp.arriba};
        }
        return {};
    };
    const auto tocar = [&](float x, float y, bool abajo_dedo, bool empieza = false) {
        auto* rt = g_juego.load();
        if (rt == nullptr) return;
        auto vivo = mh4n::input_live::Find(*rt);
        if (!vivo) return;
        float sx = 0, sy = 0;
        const Ruta ahora = abajo_dedo ? ruta_en(x, y, sx, sy) : Ruta{};
        if (empieza) tomada = ahora;
        const SDL_FRect &p = tomada.caja, &q = ahora.caja;
        // (the finger's surface and its group stay what it began on: off them, the stylus lets go)
        if (ahora.sitio == Sitio::Nada || ahora.sitio != tomada.sitio || ahora.grupo != tomada.grupo || p.x != q.x ||
            p.y != q.y || p.w != q.w || p.h != q.h || sx < 0 || sx >= 320 || sy < 0 || sy >= 240) {
            vivo->SetTouch(std::nullopt);
            tomada = {};
            tocando = false;
            return;
        }
        dedo_x = x, dedo_y = y, tocando = true;
        // (171, a measure for the new hunter's pieces: where a finger on the main screen lands on the game's touch screen)
        if (empieza && ahora.sitio == Sitio::Menu && Port::Hooks::CurrentGameState().front_end != 0)
            std::fprintf(stderr, "[app] touch at %.0f,%.0f: group %08X, stylus %.0f,%.0f\n", x, y, ahora.grupo, sx, sy);
        vivo->SetTouch(mh4n::input_live::TouchPoint{static_cast<u16>(sx), static_cast<u16>(sy)});
    };
    const auto soltar = [&] {
        if (!tocando) return;
        tocando = false;
        tocar(0, 0, false);
    };

    // the controls to the game: a controller's buttons and sticks (the touch controls go by Java), Val Habar's own
    const auto enviar_cuerpo = [&] {
        mh4n::InputState in{};
        // (0.2.0-beta 96) the controllers through «Mandos» (zax_mandos.h): its table, its dead zones, its own actions
        bool fijar = false;
        const bool hay_mando = zax_mandos::Leer(in, fijar);
        val_habar_controller_lock(hay_mando && fijar);
        val_habar_apply(in);
        Port::Hooks::SetHostTriggers(in.zl, in.zr);
        if (auto* rt = g_juego.load(); rt != nullptr && !(in == enviado)) {
            if (auto vivo = mh4n::input_live::Find(*rt)) {
                vivo->Set(in);
                enviado = in;
                mh4n::pacing::Mark(mh4n::pacing::kInputSet, in.buttons);  // (a press's way to the screen)
            }
        }
    };
    const auto enviar = [&] {
        std::lock_guard<std::mutex> l(g_envio_m);
        enviar_cuerpo();
    };
    // (0.0.4) the controller's own sender: asleep until a press or a stick's move wakes it (and every 4 ms while a
    // controller is connected, in case the system sends one without an event); nothing at all without a controller
    std::atomic<bool> mando_sigue{true};
    std::thread hilo_mando;
    if (g_mando_fd >= 0) {
        hilo_mando = std::thread([&] {
            prctl(PR_SET_NAME, "zax-mando", 0, 0, 0);
            pollfd f{g_mando_fd, POLLIN, 0};
            while (mando_sigue.load(std::memory_order_relaxed)) {
                const bool hay = zax_mandos::Conectado();
                if (poll(&f, 1, hay ? 4 : 250) > 0) {
                    uint64_t cuenta = 0;
                    (void)!read(g_mando_fd, &cuenta, sizeof cuenta);
                }
                if (!mando_sigue.load(std::memory_order_relaxed)) break;
                if (!hay && !zax_mandos::Conectado()) continue;
                enviar();
            }
        });
    }

    u64 ultimo_presente = 0, ultima_entrada = 0, ultimo_cuadro_presente = 0;
    bool nueva = false;        // something new to show
    bool cuadro_nuevo = false;  // the top screen has a new game frame since the last present
    bool abajo_pendiente = false;  // (the touch screen changed and isn't presented yet)
    while (sigue) {
        VolcarRegistro(false);
        zax_vsync::apply(sdl, false);
        zax_radial::update_colour();
        zax_sala_cuadro();
        zax_capa_frame();
        zax_shader_load::Step(g_juego.load(), pausa_fuera);  // (0.4.41)
        marca.Pulso(SDL_GetTicks());
        bool hubo_eventos = false;
        for (SDL_Event e; SDL_PollEvent(&e);) {
            hubo_eventos = true;
            ultima_entrada = SDL_GetTicks();
            LineaDeTiempo(e);
            if (mh4n::pacing::Trace::Get().On()) {  // (when an input came, and how long SDL had it)
                switch (e.type) {
                case SDL_EVENT_KEY_DOWN: case SDL_EVENT_KEY_UP: case SDL_EVENT_GAMEPAD_BUTTON_DOWN: case SDL_EVENT_GAMEPAD_BUTTON_UP:
                case SDL_EVENT_GAMEPAD_AXIS_MOTION: case SDL_EVENT_JOYSTICK_BUTTON_DOWN: case SDL_EVENT_JOYSTICK_BUTTON_UP:
                case SDL_EVENT_JOYSTICK_AXIS_MOTION: case SDL_EVENT_JOYSTICK_HAT_MOTION: case SDL_EVENT_FINGER_DOWN:
                case SDL_EVENT_FINGER_UP: case SDL_EVENT_FINGER_MOTION: {
                    const Uint64 t = SDL_GetTicksNS();
                    mh4n::pacing::Mark(mh4n::pacing::kAppInput, static_cast<std::uint32_t>(t > e.common.timestamp ? (t - e.common.timestamp) / 1000 : 0));
                    break;
                }
                default: break;
                }
            }
            switch (e.type) {
            case SDL_EVENT_GAMEPAD_ADDED:
                zax_mandos::Agregado(e.gdevice.which);
                break;
            case SDL_EVENT_JOYSTICK_ADDED:  // (0.0.5) a pad SDL has no mapping for: it gets one (then GAMEPAD_ADDED)
                zax_mandos::JoystickAgregado(e.jdevice.which);
                break;
            case SDL_EVENT_GAMEPAD_REMOVED:
                zax_mandos::Quitado(e.gdevice.which);
                break;
            case SDL_EVENT_GAMEPAD_BUTTON_DOWN: case SDL_EVENT_GAMEPAD_AXIS_MOTION: case SDL_EVENT_GAMEPAD_SENSOR_UPDATE:
                zax_mandos::Evento(e);
                break;
            case SDL_EVENT_QUIT:
            case SDL_EVENT_TERMINATING:
                zax_ajustes_volcar();  // (what a bar's last steps left to write)
                VolcarRegistro(true);
                sigue = false;
                cerrando = true;
                break;
            case SDL_EVENT_WINDOW_FOCUS_LOST:
            case SDL_EVENT_WILL_ENTER_BACKGROUND:
            case SDL_EVENT_DID_ENTER_BACKGROUND:
                zax_ajustes_volcar();
                VolcarRegistro(true);
                if (tocando) {  // (its finger's up won't come: the game would keep the stylus pressed where it was)
                    soltar();
                    std::fprintf(stderr, "[app] the touch screen's stylus let go (the app lost the screen)\n");
                }
                // the game stops where it is while the app is away, unless the player wants it to go on
                // ([Interface] PauseInBackground off: a hunt with others online)
                if (e.type == SDL_EVENT_DID_ENTER_BACKGROUND) {
                    if (auto* rt = g_juego.load(); rt != nullptr && zax_ajuste_bool("Interface", "PauseInBackground", true)) {
                        rt->Clock().Pause();
                        pausa_fuera = true;
                    }
                }
                break;
            case SDL_EVENT_DID_ENTER_FOREGROUND:
                zax_pace_resume();  // (maybe a new surface; Android gave the threads their cores back)
                if (auto* rt = g_juego.load(); rt != nullptr && pausa_fuera && !zax_shader_load::Holding()) rt->Clock().Resume();
                pausa_fuera = false;
                break;
            case SDL_EVENT_FINGER_DOWN:
                zax_capa_tap();  // (the credits close at a tap)
                if (tocando && e.tfinger.fingerID == dedo) soltar();  // (its up was lost: it starts anew)
                if (!tocando) {
                    // (0.2.0-beta 171, Zax: «no responden el R y L… que respondan al tacto desde el inicio») a touch that
                    // is a button's press (Port::OneScreen::TouchButton): the «L R Category» sign's halves, and anywhere
                    // while the front end waits for a button with nothing on its touch screen (not over a film: its
                    // «Saltar» is the way out of it)
                    const float x = e.tfinger.x * win_w, y = e.tfinger.y * win_h;
                    float tx = -1e6f, ty = -1e6f;
                    if (en(x, y, disp.arriba) && arriba.ancho > 0 && arriba.alto > 0) {
                        const float ancho = 240.f * arriba.ancho / arriba.alto;
                        tx = ((x - disp.arriba.x) / disp.arriba.w - .5f) * ancho + 200, ty = (y - disp.arriba.y) * 240 / disp.arriba.h;
                    }
                    const bool espera = Port::Hooks::CurrentGameState().front_end != 0 && !Port::Hooks::MoviePlaying() &&
                                        !(disp.abajo_visible && en(x, y, disp.abajo));
                    if (const int boton = Port::OneScreen::TouchButton(tx, ty, espera); boton >= 0) {
                        // (171) one button, or two one after the other (the second's bit + 1 from the eighth bit up: «Yes»
                        // on a question of the title's pages is left and then A)
                        const int primero = boton & 0xFF, segundo = (boton >> 8) - 1;
                        const int pulso = static_cast<int>(g_cuadro_us.load(std::memory_order_relaxed) * 3 / 1000);
                        std::fprintf(stderr, "[app] touch at %.0f,%.0f: button %d%s\n", x, y, primero,
                                     segundo >= 0 ? (" then " + std::to_string(segundo)).c_str() : "");
                        val_habar_pulse(primero, pulso);
                        if (segundo >= 0) val_habar_pulse(segundo, pulso, std::clamp(pulso, 10, 90) + 220);
                        break;
                    }
                    dedo = e.tfinger.fingerID;
                    tocar(x, y, true, true);
                }
                break;
            case SDL_EVENT_FINGER_MOTION:
                if (tocando && e.tfinger.fingerID == dedo) tocar(e.tfinger.x * win_w, e.tfinger.y * win_h, true);
                break;
            case SDL_EVENT_FINGER_CANCELED:  // (the system took the touch away, a gesture of its own: as if lifted)
            case SDL_EVENT_FINGER_UP:
                if (tocando && e.tfinger.fingerID == dedo) soltar();
                break;
            case SDL_EVENT_WINDOW_PIXEL_SIZE_CHANGED:
                zax_pace_vote_again();
                SDL_GetRenderOutputSize(sdl, &win_w, &win_h);
                break;
            case SDL_EVENT_RENDER_DEVICE_RESET:  // the GL context was lost: every texture made again from the next picture
                zax_vsync::apply(sdl, true);
                zax_pantallas_reiniciar(pantallas, 2);
                zax_upscale_reset();
                zax_hunt::DeviceReset();
                serie_vista = 0;
                std::fprintf(stderr, "[Info] App: the renderer's device was reset: the screens' textures are made again\n");
                break;
            default: break;
            }
        }
        if (g_juego_acabo.load()) sigue = false;
        zax_mandos::Tick();
        {   // (0.2.0-beta) «Señal»: the stylus down on its panel's middle for 150 ms, then up (not over a real finger)
            static Uint64 toque_hasta = 0;
            if (const int slot = g_toque_panel.exchange(-1); slot >= 0 && !tocando && toque_hasta == 0) {
                if (auto* rt = g_juego.load()) {
                    if (auto vivo = mh4n::input_live::Find(*rt)) {
                        vivo->SetTouch(mh4n::input_live::TouchPoint{static_cast<u16>(slot / 3 * 160 + 80),
                                                                    static_cast<u16>(36 + slot % 3 * 68 + 34)});
                        toque_hasta = SDL_GetTicks() + 150;
                    }
                }
            }
            if (toque_hasta != 0 && SDL_GetTicks() >= toque_hasta) {
                toque_hasta = 0;
                if (!tocando)
                    if (auto* rt = g_juego.load())
                        if (auto vivo = mh4n::input_live::Find(*rt)) vivo->SetTouch(std::nullopt);
            }
        }
        if (hubo_eventos || zax_mandos::Pendiente()) enviar();  // (before this turn draws and presents: a present can wait for a buffer)

        // the newest pictures (taken under the lock, shown outside it while the renderer publishes the next)
        {
            ImagenJuego img_arriba, img_abajo;
            {
                std::lock_guard<std::mutex> l(g_publicado.cerrojo);
                if (g_publicado.serie != serie_vista) {
                    serie_vista = g_publicado.serie;
                    if (g_publicado.cuadro_juego != cuadro_visto) {  // (a new game frame: its interval, for the log's
                        //  minute line, the FPS counter and the scaling)
                        // (0.2.0-beta 171, Zax: «solo se limita a 120 fps») the game's frames since the one last seen
                        // here: this loop goes round once a vsync at the most (its present waits for one), so with the
                        // game faster than the screen it sees one publication in two or three, and the counter stood at
                        // the screen's rate whatever the game made. Each of those frames is counted, over the time
                        // between their publications (the renderer's own clock, not this loop's turn).
                        const u32 pasos = g_publicado.cuadro_juego - cuadro_visto;
                        cuadro_visto = g_publicado.cuadro_juego;
                        g_zax_cuadros = g_zax_cuadros + 1;
                        zax_arranque_cuadros(g_zax_cuadros);  // (0.2.0-beta: enough of them, a good start)
                        static Uint64 antes_ns = 0, antes_publicado_ns = 0;
                        const Uint64 ahora_ns = SDL_GetTicksNS(), publicado_ns = g_publicado.cuadro_ns;
                        if (antes_ns != 0) {
                            const u32 n = pasos >= 1 && pasos <= 16 ? pasos : 1;
                            const Uint64 entre = antes_publicado_ns != 0 && publicado_ns > antes_publicado_ns
                                                     ? publicado_ns - antes_publicado_ns : ahora_ns - antes_ns;
                            for (u32 i = 0; i < n; ++i) {
                                zax_registro_intervalo(entre / n);
                                zax_fps_frame(entre / n);
                            }
                            g_cuadro_us.store(static_cast<uint32_t>(std::min<Uint64>(entre / n / 1000, 200000)), std::memory_order_relaxed);
                            zax_render::observe(ahora_ns - antes_ns);
                        }
                        antes_ns = ahora_ns, antes_publicado_ns = publicado_ns;
                    }
                }
                img_arriba = g_publicado.arriba;
                img_abajo = g_publicado.abajo;
            }
            const auto tomar = [&](ZaxPantalla& p, const ImagenJuego& im) {
                if (im.compartida != nullptr) {
                    return im.compartida != p.imagen && zax_pantalla_mostrar(p, im.compartida, im.region);
                }
                if (im.pixeles != nullptr && im.pixeles != p.subidos) {
                    zax_pantalla_pixeles(p, im.pixeles, static_cast<int>(im.ancho), static_cast<int>(im.alto));
                    return true;
                }
                return false;
            };
            // (a new picture of the top screen is a new game frame, the renderer's buffer or CPU pixels alike: before
            // 0.4.73 only the buffers counted, so where the screens came as pixels the frames were never paced as frames)
            const void* antes = arriba.imagen.get();
            const void* antes_cpu = arriba.subidos.get();
            nueva |= tomar(arriba, img_arriba);
            if (arriba.imagen.get() != antes || arriba.subidos.get() != antes_cpu) {
                mh4n::pacing::Mark(mh4n::pacing::kAppPicture, cuadro_visto);
                cuadro_nuevo = true;
            }
            // the touch screen's new picture waits for the top screen's of the same game frame while that one is still
            // on the GPU (it's smaller and comes first): one present a game frame, not two
            if (abajo_visible || abajo.textura == nullptr || mapa_propio) abajo_pendiente |= tomar(abajo, img_abajo);
            if (abajo_pendiente && (nueva || arriba.esperando == 0)) nueva = true, abajo_pendiente = false;
        }
        const auto juego = Port::Hooks::CurrentGameState();
        zax_render::tick(juego.place);  // (0.4.42: the town's own scale, the step down while hot)
        SondaViva(a.carpeta);           // (0.2.0-beta 135: a measurement's live probe, from the phone bridge)
        val_habar_mode(juego.place == Port::Hooks::GameState::PLACE_QUEST && juego.menu == 0 && juego.front_end == 0);
        // (0.2.0-beta 130, Zax: «que cada cosa esté en un cuadro independiente, que no haya material de la pantalla
        // inferior») in a town the game's own pieces are on the top screen (port/src/onescreen.cpp, town_panel): the
        // touch screen's corner picture goes while they are
        // (0.2.0-beta 132, Zax: «tirones… parpadeos») the town's pieces count once they have stayed on the top screen (or
        // stayed away) for a quarter of a second, and never change under a finger: a frame or two of the game's own
        // (a talk, a menu coming and going) no longer moves the picture back and forth, nor lets go of a touch
        static bool pueblo_arriba = false;
        static Uint64 pueblo_desde = 0;
        if (const bool ahora = Port::OneScreen::TownPanelOnTop(); ahora == pueblo_arriba) {
            pueblo_desde = 0;
        } else {
            const Uint64 t = SDL_GetTicks();
            if (pueblo_desde == 0) pueblo_desde = t;
            if (!tocando && t - pueblo_desde >= 250) pueblo_arriba = ahora, pueblo_desde = 0;
        }
        if (const bool visible = g_panel_original.load(std::memory_order_relaxed) && !pueblo_arriba;
            visible != abajo_visible) {
            soltar();
            abajo_visible = visible;
            nueva = true;
        }
        disp = Disponer(win_w, win_h, static_cast<u32>(arriba.ancho), static_cast<u32>(arriba.alto), static_cast<u32>(abajo.ancho),
                        static_cast<u32>(abajo.alto), abajo_visible, panel_opciones, juego.front_end == 1 || juego.menu == 1);
        if (disp.arriba.w > 0 && disp.arriba.h > 0)
            Port::Hooks::SetMapVisibleViewport(std::clamp(-disp.arriba.x / disp.arriba.w, 0.f, 1.f),
                                               std::clamp(-disp.arriba.y / disp.arriba.h, 0.f, 1.f),
                                               std::clamp((win_w - disp.arriba.x) / disp.arriba.w, 0.f, 1.f),
                                               std::clamp((win_h - disp.arriba.y) / disp.arriba.h, 0.f, 1.f));
        if (win_w > 0 && win_h > 0) {
            const float W = static_cast<float>(win_w), H = static_cast<float>(win_h);
            const SDL_FRect& t = disp.arriba;
            {
                std::lock_guard<std::mutex> l(g_geo.cerrojo);
                g_geo.vista = {t.x / W, t.y / H, t.w / W, t.h / H};
                g_geo.ventana_w = W, g_geo.ventana_h = H;
                g_geo.panel = abajo_visible ? SDL_FRect{disp.abajo.x / W, disp.abajo.y / H, disp.abajo.w / W, disp.abajo.h / H} : SDL_FRect{};
                g_geo.menu_ancho = arriba.alto > 0 ? 240.f * arriba.ancho / arriba.alto : 400.f;
                const float* m = juego.hud[4].rect;  // (the map the game draws on the top screen, for the HUD editor)
                g_geo.mapa = juego.quest_map_measured ? SDL_FRect{(t.x + m[0] * t.w) / W, (t.y + m[1] * t.h) / H, (m[2] - m[0]) * t.w / W,
                                                                  (m[3] - m[1]) * t.h / H}
                                                      : SDL_FRect{};
                g_geo.barra_visible = juego.item_bar_shown == 1 && juego.menu == 0 && !juego.front_end;
                if (g_geo.barra_visible)
                    for (int i = 0; i < 4; i += 2)
                        g_geo.barra[i] = (t.x + juego.item_bar[i] * t.w) / W, g_geo.barra[i + 1] = (t.y + juego.item_bar[i + 1] * t.h) / H;
            }
            const bool mira = !juego.front_end && juego.menu == 0 &&
                              (juego.place == Port::Hooks::GameState::PLACE_QUEST || juego.place == Port::Hooks::GameState::PLACE_TOWN);
            const SDL_FRect& b = disp.abajo;
            val_habar_camera_surface(mira, abajo_visible, b.x / W, b.y / H, (b.x + b.w) / W, (b.y + b.h) / H);
        }
        if (tocando) tocar(dedo_x, dedo_y, true);  // (the scene or the layout may change under a still finger)
        g_tactil_oculta.store(!abajo_visible, std::memory_order_relaxed);
        {
            // a present with nothing new while the game's frames come (one presented in the last 40 ms, or one waiting
            // for its vsync) would only take another of the window's buffers: the controls' look goes with the next
            // frame's within a frame, and their input is taken now. Otherwise a wait: it ends at a publication, at the
            // end of the GPU work a picture waits on, or at an event; else after 4 ms for a moment after an input (the
            // touch controls' timed presses end on time) and 16 ms otherwise.
            const u64 ahora = SDL_GetTicks();
            const bool reciente = ahora - ultima_entrada < 400;
            const bool toca = ahora - ultimo_presente >= (reciente ? 33u : 250u);
            const bool nada = !nueva && problema.empty();
            const bool vienen = ahora - ultimo_cuadro_presente < 40 || zax_pace_frame_pending();
            if (nada && ((!hubo_eventos && !toca) || vienen)) {
                enviar();
                if (g_despertador < 0) {
                    SDL_Delay(3);
                } else {
                    int esperas[3];
                    const int n = zax_pantallas_esperas(pantallas, 2, esperas, 3);
                    pollfd fds[4] = {{g_despertador, POLLIN, 0}};
                    for (int i = 0; i < n; ++i) fds[1 + i] = pollfd{esperas[i], POLLIN, 0};
                    // (0.0.4) a controller's presses no longer wait for this loop: its own thread sends them (zax-mando)
                    const int espera = reciente ? 4 : 16;
                    if (poll(fds, static_cast<nfds_t>(1 + n), espera) > 0 && (fds[0].revents & POLLIN) != 0) {
                        uint64_t cuenta = 0;
                        (void)!read(g_despertador, &cuenta, sizeof cuenta);
                    }
                }
                continue;
            }
            ultimo_presente = ahora;
            nueva = false;
        }
        zax_lock_follow::Tick();  // (0.4.37)
        const bool en_caza = juego.place == Port::Hooks::GameState::PLACE_QUEST && !juego.front_end;
        const auto sobre_arriba = [&] {  // the lock-on's light (the hunt's own picture only), the bars and the numbers
            if (en_caza && juego.menu == 0) LuzDeFijado(sdl, disp.arriba);
            if (en_caza && juego.menu == 0) HaloDeCadena(sdl, disp.arriba);  // (0.2.0-beta 122)
            if (en_caza || zax_hunt::g_editing.load()) zax_hunt::Draw(sdl, disp.arriba, win_w, win_h);
        };
        // (0.2.0-beta, Zax: «trae el mapa, que sea ajustable») the quest's map panel cut from the touch screen, where the
        // HUD editor's «Mapa» puts it (hud[4]), when the touch screen itself is not shown
        mapa_propio = !disp.abajo_visible && juego.map_slot >= 0 && juego.menu == 0 && en_caza;
        const auto mapa = [&] {
            if (!mapa_propio || (abajo.textura == nullptr && !abajo.destino)) return;
            const int col = juego.map_slot / 3, fila = juego.map_slot % 3;
            constexpr float kW = 320.0f, kH = 240.0f, kSlotW = 160.0f, kSlotH = 68.0f, kArriba = 36.0f;
            const float* q = juego.hud[4].rect;
            const SDL_FRect& t = disp.arriba;
            const SDL_FRect dst{t.x + q[0] * t.w, t.y + q[1] * t.h, (q[2] - q[0]) * t.w, (q[3] - q[1]) * t.h};
            if (dst.w <= 1 || dst.h <= 1) return;
            SDL_SetRenderDrawBlendMode(sdl, SDL_BLENDMODE_BLEND);
            SDL_SetRenderDrawColor(sdl, 0, 0, 0, 110);
            const SDL_FRect sombra{dst.x - 2, dst.y - 2, dst.w + 4, dst.h + 4};
            SDL_RenderFillRect(sdl, &sombra);
            zax_pantalla_dibujar_parte(abajo, col * kSlotW / kW, (kArriba + fila * kSlotH) / kH, (col + 1) * kSlotW / kW,
                                       (kArriba + (fila + 2) * kSlotH) / kH, dst, win_w, win_h, 235);
        };
        const auto encima = [&] {  // the touch screen's panel, and our line of notices over both screens
            if (disp.abajo_visible) zax_pantalla_dibujar(abajo, disp.abajo, win_w, win_h, disp.abajo_alfa);
            zax_hunt::DrawNotes(sdl, win_w, win_h);
        };
        zax_pantallas_cuadro_empieza();
        SDL_SetRenderDrawColor(sdl, 0, 0, 0, 255);
        SDL_RenderClear(sdl);
        if (!zax_upscale_draw(sdl, arriba, disp.arriba, win_w, win_h)) zax_pantalla_dibujar(arriba, disp.arriba, win_w, win_h);
        sobre_arriba();
        mapa();
        encima();
        enviar();
        const bool presento_cuadro = cuadro_nuevo;
        {
            const u64 t0 = SDL_GetTicksNS();
            zax_pantallas_cuadro_acaba();
            zax_pace_before_present(cuadro_nuevo, zax_fps_cap());
            if (cuadro_nuevo) ultimo_cuadro_presente = SDL_GetTicks();
            cuadro_nuevo = false;
            mh4n::pacing::Mark(mh4n::pacing::kAppPresentIn);
            SDL_RenderPresent(sdl);
            mh4n::pacing::Mark(mh4n::pacing::kAppPresentOut);
            zax_pantallas_presentado((SDL_GetTicksNS() - t0) / 1000);
        }
        zax_pantallas_cuadro_hecho();
        zax_pace_after_present(presento_cuadro);
        zax_fps_poll();
        enviar();
    }

    if (auto* rt = g_juego.load()) rt->RequestExit(0, "closed from the app");
    if (a.solo_shaders) zax_shader_load::play_now.store(true, std::memory_order_relaxed);  // (what it compiled is kept)
    zax_pantallas_cerrar(pantallas, 2);  // (the pictures go before the game does: the renderer's buffers are its own)
    {
        std::lock_guard<std::mutex> l(g_publicado.cerrojo);
        g_publicado.arriba = ImagenJuego{};
        g_publicado.abajo = ImagenJuego{};
    }
    mando_sigue.store(false);
    if (g_mando_fd >= 0) {
        const uint64_t uno = 1;
        (void)!write(g_mando_fd, &uno, sizeof uno);
    }
    if (hilo_mando.joinable()) hilo_mando.join();
    if (hilo_juego.joinable()) hilo_juego.join();
    marca.Quitar();
    if (!cerrando && (g_estado_juego.load() != 0 || !problema.empty())) {  // (the game stopped with an error: the screen
        std::fflush(stderr);                                               //  that shares the log, in its own process)
        zax_jni_llamar("caidaDelMotor", "()V");
    }
    zax_mandos::Cerrar();
    zax_vsync::close();
    SDL_DestroyRenderer(sdl);
    SDL_DestroyWindow(ventana);
    SDL_Quit();
    return g_estado_juego.load();
}
