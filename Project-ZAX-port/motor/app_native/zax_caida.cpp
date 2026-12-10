// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
// MH4U-Project Zax (Zax, 0.4.73; its crash test 0.4.75): the GPU lost (zax_caida.h); and, to try what follows a crash, one
// on purpose: ZAX_PRUEBA_CAIDA=<clase>[@segundos] in launch.txt's env= (20 s after the game starts unless said). <clase>:
// juego (a write the guest can't make), motor (one the app can't), abortar, gpu (the GPU lost) or memoria (a block freed
// twice). Any other word is logged and nothing happens.
#include "zax_caida.h"

#include <android/log.h>
#include <unistd.h>

#include <atomic>
#include <charconv>
#include <chrono>
#include <cstdint>
#include <cstdio>
#include <cstdlib>
#include <string_view>
#include <thread>

#include "mh4n/registry.h"
#include "mh4n/runtime.h"
#include "zax_registro.h"

namespace {

std::atomic<bool> g_ending{false};

struct Caida {
    const char* nombre;
    void (*hacer)(mh4n::u8* invitado);
};
constexpr Caida kCaidas[] = {
    // past the end of the guest's 4 GiB there is only the runtime's guard: the fault is reported at the guest's 0x40
    {"juego", [](mh4n::u8* invitado) { *reinterpret_cast<volatile mh4n::u32*>(invitado + (std::uint64_t{1} << 32) + 0x40) = 0; }},
    {"motor", [](mh4n::u8*) { *reinterpret_cast<volatile std::uint64_t*>(std::uintptr_t{0x40}) = 0; }},
    {"abortar", [](mh4n::u8*) { std::abort(); }},
    {"gpu", [](mh4n::u8*) { zax_gpu_perdida("ZAX_PRUEBA_CAIDA, a test"); }},
    {"memoria",
     [](mh4n::u8*) {
         void* volatile bloque = std::malloc(32);
         for (int vez = 0; vez < 2; ++vez) std::free(bloque);
     }},
};

void Probar(mh4n::Runtime& rt) {
    const char* pedido = std::getenv("ZAX_PRUEBA_CAIDA");
    if (pedido == nullptr || *pedido == '\0') return;
    const std::string_view texto(pedido);
    const size_t arroba = texto.find('@');
    const std::string_view nombre = texto.substr(0, arroba);
    int segundos = 20;
    if (arroba != std::string_view::npos) std::from_chars(texto.data() + arroba + 1, texto.data() + texto.size(), segundos);
    const Caida* caida = nullptr;
    for (const Caida& c : kCaidas)
        if (nombre == c.nombre) caida = &c;
    if (caida == nullptr) {
        std::fprintf(stderr, "[Warning] Zax: ZAX_PRUEBA_CAIDA: \"%.*s\" isn't one (juego, motor, abortar, gpu, memoria)\n",
                     static_cast<int>(nombre.size()), nombre.data());
        return;
    }
    std::fprintf(stderr, "[Warning] Zax: crash test: \"%s\" in %d s\n", caida->nombre, segundos);
    std::thread([caida, segundos, invitado = rt.Memory().Base()] {
        std::this_thread::sleep_for(std::chrono::seconds(segundos));
        std::fprintf(stderr, "[Warning] Zax: crash test: \"%s\" now\n", caida->nombre);
        std::fflush(stderr);  // (before it: the line must be in log.txt)
        caida->hacer(invitado);
    }).detach();
}
MH4N_REGISTER(mh4n::BootStep, "zz.zax.prueba_caida", mh4n::BootStep{mh4n::Phase::Started, Probar});

}  // namespace

void zax_gpu_perdida(const char* where) {
    if (g_ending.exchange(true)) {
        for (;;) pause();  // (one says it: another thread that sees it waits for the end)
    }
    char when[24], line[512];
    zax_reloj_en(when, sizeof when);
    const int n = std::snprintf(line, sizeof line, "\n*** MH4U: the game stopped at %s into the session: the GPU stopped "
                                                   "answering (Vulkan device lost: %s).\n", when, where);
    if (n > 0) (void)!write(2, line, static_cast<size_t>(n) < sizeof line ? static_cast<size_t>(n) : sizeof line - 1);
    __android_log_print(ANDROID_LOG_ERROR, "MH4U-Zax", "the GPU stopped answering (%s): the game ends here", where);
    _exit(1);
}
