// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
// MH4U-Project Zax (0.2.0-beta): the safe start (zax_arranque.h).
#include "zax_arranque.h"

#include <elf.h>
#include <fcntl.h>
#include <link.h>
#include <signal.h>
#include <unistd.h>

#include <algorithm>
#include <atomic>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <fstream>
#include <map>

namespace {

constexpr std::uint64_t kCuadrosBuenos = 90;  // the game's frames that make a start a good one (1.5 to 3 s of them)

std::string g_archivo;                     // arranque_seguro.txt
char g_ruta[640] = {};                     // the same, for the crash handler (no allocation there)
volatile sig_atomic_t g_en_curso = 0;      // the start is under way: a crash now counts
int g_nivel = 0;
std::string g_motor;
int g_sin_cuadros = 0;
std::atomic<int> g_etapa{0};               // 0 under way, 1 a frame seen, 2 a good start

// The engine's identity: its library's GNU build id (each build has its own), found among the loaded objects by the
// address of this very function
struct Busca {
    std::uintptr_t donde;
    std::string id;
};
int Visita(dl_phdr_info* info, size_t, void* datos) {
    auto* b = static_cast<Busca*>(datos);
    bool mio = false;
    for (int k = 0; k < info->dlpi_phnum && !mio; ++k) {
        const ElfW(Phdr)& p = info->dlpi_phdr[k];
        const std::uintptr_t de = info->dlpi_addr + p.p_vaddr;
        mio = p.p_type == PT_LOAD && b->donde >= de && b->donde < de + p.p_memsz;
    }
    if (!mio) return 0;
    for (int k = 0; k < info->dlpi_phnum; ++k) {
        const ElfW(Phdr)& p = info->dlpi_phdr[k];
        if (p.p_type != PT_NOTE) continue;
        const auto* n = reinterpret_cast<const unsigned char*>(info->dlpi_addr + p.p_vaddr);
        const unsigned char* fin = n + p.p_memsz;
        while (n + sizeof(ElfW(Nhdr)) <= fin) {
            const auto* h = reinterpret_cast<const ElfW(Nhdr)*>(n);
            const unsigned char* nombre = n + sizeof(ElfW(Nhdr));
            const unsigned char* desc = nombre + ((h->n_namesz + 3u) & ~3u);
            if (desc > fin) break;
            if (h->n_type == NT_GNU_BUILD_ID && h->n_namesz == 4 && std::memcmp(nombre, "GNU", 4) == 0) {
                for (unsigned i = 0; i < h->n_descsz && desc + i < fin; ++i) {
                    char x[3];
                    std::snprintf(x, sizeof x, "%02x", desc[i]);
                    b->id += x;
                }
                return 1;
            }
            n = desc + ((h->n_descsz + 3u) & ~3u);
        }
    }
    return 1;
}
std::string IdDelMotor() {
    Busca b{reinterpret_cast<std::uintptr_t>(&IdDelMotor), {}};
    dl_iterate_phdr(Visita, &b);
    return b.id.empty() ? std::string("sin-id") : b.id;
}

void Escribir(bool en_curso) {
    if (g_archivo.empty()) return;
    if (FILE* f = std::fopen(g_archivo.c_str(), "w")) {
        std::fprintf(f, "motor=%s\nnivel=%d\nen_curso=%d\nsin_cuadros=%d\n", g_motor.c_str(), g_nivel, en_curso ? 1 : 0,
                     g_sin_cuadros);
        std::fclose(f);
    }
}

void Anadir(const char* linea) {
    if (g_archivo.empty()) return;
    if (FILE* f = std::fopen(g_archivo.c_str(), "a")) {
        std::fputs(linea, f);
        std::fclose(f);
    }
}

void Poner(const char* clave, const char* valor) { setenv(clave, valor, 0); }  // (launch.txt's own value kept)

void Mascara(const char* mas) {
    const char* ya = std::getenv("MH4N_RHI_MASK");
    const std::string m = ya != nullptr && *ya != 0 ? std::string(ya) + "," + mas : std::string(mas);
    setenv("MH4N_RHI_MASK", m.c_str(), 1);
}

const char* QueHace(int nivel) {
    switch (nivel) {
    case 1: return "the optional device features and the driver's pipeline feedback off, one pipeline built at a time on "
                   "the renderer's thread, no ubershader, the driver's own pipeline cache not used";
    case 2: return "level 1's, and no timeline semaphores, the screens to the app as pixels, the renderer on the game's "
                   "thread, the 3D at 2x at most";
    case 3: return "every optional device capability off and the 3D at the console's resolution";
    default: return "the normal start";
    }
}

}  // namespace

void zax_arranque_iniciar(const std::string& carpeta) {
    if (carpeta.empty()) return;
    g_archivo = carpeta + "/arranque_seguro.txt";
    std::snprintf(g_ruta, sizeof g_ruta, "%s", g_archivo.c_str());
    g_motor = IdDelMotor();
    std::map<std::string, std::string> antes;
    int caida = 0;
    bool visto = false;
    {
        std::ifstream f(g_archivo);
        for (std::string linea; std::getline(f, linea);) {
            const size_t igual = linea.find('=');
            if (igual == std::string::npos) continue;
            const std::string clave = linea.substr(0, igual), valor = linea.substr(igual + 1);
            if (clave == "caida") caida = std::atoi(valor.c_str());
            else if (clave == "visto") visto = true;
            else antes[clave] = valor;
        }
    }
    const int nivel_antes = std::clamp(antes.count("nivel") ? std::atoi(antes["nivel"].c_str()) : 0, 0, 3);
    const bool en_curso = antes.count("en_curso") && antes["en_curso"] == "1";
    const int sin_cuadros = antes.count("sin_cuadros") ? std::max(0, std::atoi(antes["sin_cuadros"].c_str())) : 0;
    char razon[256] = "";
    if (antes.empty() || antes["motor"] != g_motor) {
        g_nivel = 0, g_sin_cuadros = 0;
        if (!antes.empty() && nivel_antes > 0)
            std::snprintf(razon, sizeof razon, "a new engine: the normal start is tried again (level %d before)", nivel_antes);
    } else if (en_curso && caida != 0) {
        g_nivel = std::min(nivel_antes + 1, 3), g_sin_cuadros = 0;
        std::snprintf(razon, sizeof razon, "the last start ended in a native crash (signal %d) before the game had drawn %llu frames",
                      caida, static_cast<unsigned long long>(kCuadrosBuenos));
    } else if (en_curso && !visto) {
        g_sin_cuadros = sin_cuadros + 1;
        g_nivel = nivel_antes;
        if (g_sin_cuadros >= 3) {  // (three: a player who left twice while it loaded is not a hung driver)
            g_nivel = std::min(nivel_antes + 1, 3), g_sin_cuadros = 0;
            std::snprintf(razon, sizeof razon, "three starts in a row ended before the game drew a frame");
        }
    } else {
        g_nivel = nivel_antes, g_sin_cuadros = 0;
    }
    if (const char* forzado = std::getenv("ZAX_ARRANQUE_NIVEL"); forzado != nullptr && *forzado >= '0' && *forzado <= '3') {
        g_nivel = *forzado - '0';
        std::snprintf(razon, sizeof razon, "ZAX_ARRANQUE_NIVEL (a test)");
    }
    if (g_nivel >= 1) {
        Mascara(g_nivel >= 3 ? "all" : g_nivel >= 2 ? "interlock,custom_border_color,index_uint8,logic_op,geometry_shader,"
                                                      "present_wait,triangle_fans,timeline"
                                                    : "interlock,custom_border_color,index_uint8,logic_op,geometry_shader,"
                                                      "present_wait,triangle_fans");
        Poner("MH4N_PIPELINE_FEEDBACK", "0");
        Poner("MH4N_ONE_COMPILE", "1");
        Poner("MH4N_CHECK_INLINE", "1");
    }
    if (g_nivel >= 2) {
        Poner("MH4N_NO_SHARED_IMAGES", "1");
        Poner("MH4U_PRESENT_CPU", "1");
        Poner("MH4N_TARGET_SCREENS", "0");
    }
    std::fprintf(stderr, "[Info] App: start level %d (%s)%s%s\n", g_nivel, QueHace(g_nivel), razon[0] ? ": " : "", razon);
    g_etapa.store(0);
    Escribir(true);
    g_en_curso = 1;
}

int zax_arranque_nivel() { return g_nivel; }

void zax_arranque_argumentos(std::vector<std::string>& args) {
    if (g_nivel < 1) return;
    const auto tiene = [&](const char* x) { return std::find(args.begin(), args.end(), x) != args.end(); };
    if (!tiene("--no-ubershader")) args.push_back("--no-ubershader");
    if (!tiene("--pipeline-workers")) args.insert(args.end(), {"--pipeline-workers", "1"});
    if (!tiene("--no-driver-cache")) args.push_back("--no-driver-cache");
    if (g_nivel >= 2) {
        const auto hilo = std::find(args.begin(), args.end(), "--render-thread");
        if (hilo != args.end() && hilo + 1 != args.end()) *(hilo + 1) = "off";
        else args.insert(args.end(), {"--render-thread", "off"});
    }
}

int zax_arranque_tope_cuartos() { return g_nivel >= 3 ? 4 : g_nivel >= 2 ? 8 : 0; }

void zax_arranque_cuadros(std::uint64_t cuadros) {
    const int etapa = g_etapa.load(std::memory_order_relaxed);
    if (etapa >= 2 || cuadros == 0) return;
    if (etapa == 0) {
        g_etapa.store(1);
        Anadir("visto=1\n");
    }
    if (cuadros >= kCuadrosBuenos) zax_arranque_bien();
}

void zax_arranque_bien() {
    if (g_etapa.exchange(2) == 2) return;
    g_en_curso = 0;
    g_sin_cuadros = 0;
    Escribir(false);
    std::fprintf(stderr, "[Info] App: the start went well at level %d: kept for this engine\n", g_nivel);
}

extern "C" void zax_arranque_caida(int senal) {
    if (!g_en_curso || g_ruta[0] == 0) return;
    const int fd = open(g_ruta, O_WRONLY | O_APPEND | O_CLOEXEC);
    if (fd < 0) return;
    char linea[24] = "caida=";
    int n = 6, k = 0;
    char d[12];
    unsigned v = static_cast<unsigned>(senal);
    do d[k++] = static_cast<char>('0' + v % 10), v /= 10; while (v != 0 && k < 12);
    while (k > 0) linea[n++] = d[--k];
    linea[n++] = '\n';
    [[maybe_unused]] const ssize_t escrito = write(fd, linea, static_cast<size_t>(n));
    close(fd);
}
