// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
// MH4U-Project Zax (Zax, 0.4.73): the Vulkan driver the game runs on (zax_driver.h), with the same files every earlier
// version used (a choice made with any of them still holds). What changed in 0.4.73: the trial ends from the frame loop (zax_driver_cuadro) instead of a thread of its own that woke four times a
// second until it could; and only what the engine uses is here: the phone's port installs and picks drivers elsewhere.
#include "zax_driver.h"

#include <SDL3/SDL.h>
#include <dlfcn.h>
#include <link.h>
#include <sys/stat.h>
#include <unistd.h>

#include <atomic>
#include <cstdarg>
#include <cstdint>
#include <cstdio>
#include <cstring>
#include <fstream>
#include <mutex>
#include <vector>

#include "adrenotools/driver.h"
#include "gpu/backend/driver_hooks.h"
#include "zax_caida.h"

extern "C" volatile uint64_t g_zax_cuadros;  // (zax_main.cpp: the game's frames shown)

namespace {

namespace rhi = mh4n::gpu::rhi;

constexpr uint64_t kCuadrosDeConfianza = 120;  // (the game's frames shown with it before it's trusted: the logos' seconds)

std::string g_carpeta;  // files/gpu_drivers

// What this start tries: set by zax_driver_iniciar, before the game's thread exists, and only read afterwards
struct Intento {
    std::string carpeta, biblioteca, nombre;
} g_intento;

std::mutex g_cerrojo;           // (the game's thread writes these, the frame loop reads them)
bool g_listo = false;           // the game's device is made
bool g_propio = false;          // the player's driver is what this start goes with
std::string g_fallido;          // the name of the player's driver that didn't work
std::atomic<bool> g_a_prueba{false};  // its trial file is there, to go once the frames come (zax_driver_cuadro)

bool g_abierto = false;                     // (the loader is asked once: a second instance gets the same answer)
PFN_vkGetInstanceProcAddr g_entrada = nullptr;  // the player's driver's; null: the phone's

void Anotar(const char* formato, ...) __attribute__((format(printf, 1, 2)));
void Anotar(const char* formato, ...) {
    char texto[768];
    va_list args;
    va_start(args, formato);
    std::vsnprintf(texto, sizeof texto, formato, args);
    va_end(args);
    std::fprintf(stderr, "[Info] Zax: GPU driver: %s\n", texto);
}

std::string Ruta(const std::string& nombre) { return g_carpeta + "/" + nombre; }

bool Existe(const std::string& ruta) {
    struct stat st{};
    return stat(ruta.c_str(), &st) == 0;
}

// The first `n` lines of a file, without the ends a phone's editor may leave ('\r', spaces)
std::vector<std::string> Renglones(const std::string& ruta, size_t n) {
    std::vector<std::string> salida;
    std::ifstream entrada(ruta);
    std::string r;
    while (salida.size() < n && std::getline(entrada, r)) {
        r.erase(r.find_last_not_of("\r ") + 1);
        salida.push_back(r);
    }
    return salida;
}

void Escribir(const std::string& ruta, const std::string& texto) {
    const std::string temporal = ruta + ".tmp";
    {
        std::ofstream salida(temporal, std::ios::trunc);
        salida << texto;
        if (!salida) return;
    }
    std::rename(temporal.c_str(), ruta.c_str());
}

void Borrar(const char* nombre) { unlink(Ruta(nombre).c_str()); }

// The player's driver is out for this start (and the next ones, until chosen again): `failed` names it for the notice,
// the choice and the trial go, and the phone's driver runs
void Renunciar(const std::string& motivo) {
    Anotar("%s didn't work (%s): the phone's own runs instead", g_intento.nombre.c_str(), motivo.c_str());
    Escribir(Ruta("failed"), g_intento.nombre + "\n");
    Borrar("selected");
    Borrar("trial");
    g_a_prueba = false;
    std::lock_guard<std::mutex> l(g_cerrojo);
    g_fallido = g_intento.nombre;
    g_propio = false;
}

// ---- the renderer's hooks (gpu/backend/driver_hooks.h), on the game's thread

// libadrenotools' hook libraries: beside this one, in the app's nativeLibraryDir
std::string CarpetaDeGanchos() {
    Dl_info yo{};
    if (dladdr(reinterpret_cast<void*>(&zax_driver_iniciar), &yo) == 0 || yo.dli_fname == nullptr) return "";
    const std::string ruta = yo.dli_fname;
    return ruta.substr(0, ruta.rfind('/') + 1);
}

PFN_vkGetInstanceProcAddr Cargador() {
    if (!g_propio || g_abierto) return g_entrada;
    g_abierto = true;
    const std::string ganchos = CarpetaDeGanchos(), suya = Ruta(g_intento.carpeta) + "/";
    Escribir(Ruta("trial"), g_intento.carpeta + "\n");  // (it goes once frames are shown with it: zax_driver_cuadro)
    g_a_prueba = true;
    void* vulkan = adrenotools_open_libvulkan(RTLD_NOW, ADRENOTOOLS_DRIVER_CUSTOM, nullptr, ganchos.c_str(), suya.c_str(),
                                              g_intento.biblioteca.c_str(), nullptr, nullptr);
    if (vulkan == nullptr) {
        const char* por_que = dlerror();
        Renunciar(std::string("it couldn't be opened: ") + (por_que != nullptr ? por_que : "no reason given"));
        return nullptr;
    }
    g_entrada = reinterpret_cast<PFN_vkGetInstanceProcAddr>(dlsym(vulkan, "vkGetInstanceProcAddr"));
    if (g_entrada == nullptr) {
        Renunciar("its loader has no vkGetInstanceProcAddr");
        return nullptr;
    }
    Anotar("%s (%s) opened through libadrenotools, its hooks in %s", g_intento.nombre.c_str(), g_intento.biblioteca.c_str(),
           ganchos.c_str());
    return g_entrada;
}

void Fallo(const std::string& motivo) {
    g_entrada = nullptr;
    Renunciar(motivo);
}

// A library from the driver's own folder among those loaded? (Matched by the folder's end of the path: the linker keeps
// /data/data/... where SDL gave /data/user/0/...)
int DeSuCarpeta(struct dl_phdr_info* info, size_t, void* carpeta) {
    return info->dlpi_name != nullptr && std::strstr(info->dlpi_name, static_cast<const char*>(carpeta)) != nullptr;
}

void DispositivoHecho(const rhi::MadeDevice& d) {
    char version[40];
    std::snprintf(version, sizeof version, "Vulkan %u.%u.%u", (d.api_version >> 22) & 0x7f, (d.api_version >> 12) & 0x3ff,
                  d.api_version & 0xfff);
    std::string driver = d.driver_name;
    for (const std::string& parte : {d.driver_info, std::string(version)})
        if (!parte.empty()) driver += (driver.empty() ? "" : ", ") + parte;
    bool suyo = g_entrada != nullptr;
    if (suyo) {
        // A library that couldn't be opened, or one named as the phone's (Android has that one loaded already), leaves
        // the phone's driver in its place without an error: one of its own folder must be loaded
        std::string carpeta = "/gpu_drivers/" + g_intento.carpeta + "/";
        if (dl_iterate_phdr(DeSuCarpeta, carpeta.data()) == 0) {
            Renunciar("no library of its folder is loaded: the phone's own opened in its place");
            suyo = false;
        }
    }
    Anotar("device \"%s\", driver %s: %s", d.device_name.c_str(), driver.c_str(),
           suyo ? ("the player's, " + g_intento.nombre).c_str() : "the phone's own");
    std::lock_guard<std::mutex> l(g_cerrojo);
    g_listo = true;
}

}  // namespace

void zax_driver_iniciar() {
    const char* interna = SDL_GetAndroidInternalStoragePath();
    g_carpeta = std::string(interna != nullptr ? interna : ".") + "/gpu_drivers";
    mkdir(g_carpeta.c_str(), 0700);
    if (const std::vector<std::string> f = Renglones(Ruta("failed"), 1); !f.empty() && !f[0].empty()) {
        std::lock_guard<std::mutex> l(g_cerrojo);
        g_fallido = f[0];
    }
    const std::vector<std::string> elegido = Renglones(Ruta("selected"), 2);
    if (elegido.size() == 2 && !elegido[0].empty() && !elegido[1].empty()) {
        const std::vector<std::string> datos = Renglones(Ruta(elegido[0] + "/driver.txt"), 1);
        g_intento = {elegido[0], elegido[1], !datos.empty() && !datos[0].empty() ? datos[0] : elegido[0]};
        if (Existe(Ruta("trial"))) {
            Renunciar("with it, the start before this one didn't get to show the game");
        } else if (!Existe(Ruta(elegido[0] + "/" + elegido[1]))) {
            Renunciar("its library " + elegido[1] + " isn't in its folder");
        } else {
            std::lock_guard<std::mutex> l(g_cerrojo);
            g_propio = true;
            Anotar("%s (%s) chosen: trying it", g_intento.nombre.c_str(), g_intento.biblioteca.c_str());
        }
    } else {
        Borrar("trial");  // (nothing chosen: a trial left by an older version means nothing)
    }
    rhi::DriverHooks ganchos;
    ganchos.loader = Cargador;
    ganchos.failed = Fallo;
    ganchos.device_made = DispositivoHecho;
    ganchos.device_lost = [](const std::string& donde) { zax_gpu_perdida(donde.c_str()); };
    rhi::SetDriverHooks(std::move(ganchos));
}

bool zax_driver_listo() {
    std::lock_guard<std::mutex> l(g_cerrojo);
    return g_listo;
}

bool zax_driver_propio() {
    std::lock_guard<std::mutex> l(g_cerrojo);
    return g_propio;
}

std::string zax_driver_fallido() {
    std::lock_guard<std::mutex> l(g_cerrojo);
    return g_fallido;
}

void zax_driver_fallo_visto() {
    Borrar("failed");
    std::lock_guard<std::mutex> l(g_cerrojo);
    g_fallido.clear();
}

void zax_driver_cuadro() {
    if (!g_a_prueba.load(std::memory_order_relaxed) || g_zax_cuadros < kCuadrosDeConfianza) return;
    if (!g_a_prueba.exchange(false)) return;
    Borrar("trial");
    Anotar("%s is good: the game drew %llu frames with it", g_intento.nombre.c_str(), static_cast<unsigned long long>(g_zax_cuadros));
}
