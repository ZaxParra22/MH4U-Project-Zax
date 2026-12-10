// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
// MH4U-Project Zax (Zax, 0.4.73): rooms on the same Wi-Fi (zax_lan.h); the packets are the MH4R search's, so the other
// MH4U apps and this one find each other's rooms. Little-endian, UDP kZaxLanPuerto:
//   search  "MH4R" 1 1 <u16 0> <u32 nonce>
//   answer  "MH4R" 1 2 <u16 room's port> <u32 nonce> <u32 room id> <u8 hunters> <u8 slots> <u8 flags: 1 password>
//           <u8 name's length> <name> <u8 nicknames> (<u8 length> <nickname>)...
// The room id is drawn when this phone starts answering: the broadcast and the probe to the phone itself reach the
// same room, which the search lists once.
#include "zax_lan.h"

#include "zax_red_plataforma.h"  // (sockets and addresses: POSIX on the phone, Winsock on the PC)

#include <SDL3/SDL.h>
#include <errno.h>

#include <algorithm>
#include <atomic>
#include <chrono>
#include <cstdarg>
#include <cstdio>
#include <cstring>
#include <mutex>
#include <random>
#include <thread>

#include "mh4n/rooms.h"
#ifdef __ANDROID__
#include "zax_jni.h"
#endif

namespace rooms = mh4n::rooms;

namespace {

constexpr std::uint8_t kFirma[4] = {'M', 'H', '4', 'R'};
constexpr std::uint8_t kVersion = 1, kPregunta = 1, kRespuesta = 2;

// A packet being made
class Escritor {
public:
    Escritor(std::uint8_t tipo) : b_(kFirma, kFirma + 4) { b_.push_back(kVersion), b_.push_back(tipo); }
    Escritor& u8(unsigned v) { return b_.push_back(static_cast<std::uint8_t>(v)), *this; }
    Escritor& u16(unsigned v) { return u8(v & 0xff).u8((v >> 8) & 0xff); }
    Escritor& u32(std::uint32_t v) { return u16(v & 0xffff).u16(v >> 16); }
    Escritor& texto(const std::string& t, size_t tope) {
        const size_t n = std::min(t.size(), tope);
        u8(static_cast<unsigned>(n));
        b_.insert(b_.end(), t.begin(), t.begin() + static_cast<long>(n));
        return *this;
    }
    const std::vector<std::uint8_t>& bytes() const { return b_; }

private:
    std::vector<std::uint8_t> b_;
};

// A packet being read: once something is missing, every read gives 0 or "" and ok() says false
class Lector {
public:
    Lector(const std::uint8_t* p, size_t n) : p_(p), n_(n) {}
    bool es(std::uint8_t tipo) {  // its header: our packets, this version, this kind
        if (n_ < 6 || std::memcmp(p_, kFirma, 4) != 0 || p_[4] != kVersion || p_[5] != tipo) return false;
        i_ = 6;
        return true;
    }
    unsigned u8() { return i_ < n_ ? p_[i_++] : (falta_ = true, 0u); }
    unsigned u16() { const unsigned a = u8(); return a | u8() << 8; }
    std::uint32_t u32() { const std::uint32_t a = u16(); return a | static_cast<std::uint32_t>(u16()) << 16; }
    std::string texto() {
        const unsigned n = u8();
        if (falta_ || i_ + n > n_) return falta_ = true, std::string();
        std::string t(reinterpret_cast<const char*>(p_ + i_), n);
        i_ += n;
        return t;
    }
    bool ok() const { return !falta_; }

private:
    const std::uint8_t* p_;
    size_t n_, i_ = 0;
    bool falta_ = false;
};

std::uint32_t Azar() {
    static std::mt19937 motor{std::random_device{}()};
    return motor();
}

#ifdef __GNUC__
void Anotar(const char* formato, ...) __attribute__((format(printf, 1, 2)));
#endif
void Anotar(const char* formato, ...) {
    char texto[300];
    va_list args;
    va_start(args, formato);
    std::vsnprintf(texto, sizeof texto, formato, args);
    va_end(args);
    std::fprintf(stderr, "[Info] Zax: LAN: %s\n", texto);
}

// ---- the answers, while this phone hosts a room: a thread of their own

struct Contestador {
    zax_socket_t socket = kZaxSinSocket;
    std::uint32_t id = 0;
    std::atomic<bool> parar{false}, clave{false};
    std::thread hilo;
};
Contestador* g_contestador = nullptr;
bool g_clave = false;
bool g_no_se_pudo = false;  // (the port was taken: not tried again until this room closes)

void Contestar(Contestador* c) {
    std::uint8_t entrada[512];
    while (!c->parar.load()) {
        pollfd espera{c->socket, POLLIN, 0};
        if (zax_poll(&espera, 1, 200) <= 0) continue;
        sockaddr_in de{};
        socklen_t largo = sizeof de;
        const ssize_t_zax n = recvfrom(c->socket, reinterpret_cast<char*>(entrada), sizeof entrada, 0, reinterpret_cast<sockaddr*>(&de), &largo);
        if (n < 12 || !rooms::IsHosting()) continue;
        Lector pregunta(entrada, static_cast<size_t>(n));
        if (!pregunta.es(kPregunta)) continue;
        pregunta.u16();
        const std::uint32_t nonce = pregunta.u32();
        const rooms::RoomInformation sala = rooms::DefaultServer().Information();
        const std::vector<rooms::Member> miembros = rooms::DefaultServer().Members();
        Escritor r(kRespuesta);
        r.u16(sala.port).u32(nonce).u32(c->id);
        r.u8(static_cast<unsigned>(std::min<size_t>(miembros.size(), 255)));
        r.u8(std::min<unsigned>(sala.member_slots, 255)).u8(c->clave.load() ? 1 : 0).texto(sala.name, 64);
        const size_t listados = std::min<size_t>(miembros.size(), 16);
        r.u8(static_cast<unsigned>(listados));
        for (size_t i = 0; i < listados; ++i) r.texto(miembros[i].nickname, 32);
        sendto(c->socket, reinterpret_cast<const char*>(r.bytes().data()), static_cast<int>(r.bytes().size()), 0, reinterpret_cast<sockaddr*>(&de), largo);
    }
}

void EmpezarARespuestas() {
    if (g_contestador != nullptr || g_no_se_pudo) return;
    g_no_se_pudo = true;
    if (rooms::DefaultServer().Information().port == kZaxLanPuerto) {
        Anotar("the room is on UDP %u, the searches' own: it answers none", static_cast<unsigned>(kZaxLanPuerto));
        return;
    }
    // (a socket of its own, not handed on to anything the process starts)
    zax_red_iniciar();
    const zax_socket_t s = socket(AF_INET, SOCK_DGRAM | ZAX_SOCK_CLOEXEC, IPPROTO_UDP);
    if (s == kZaxSinSocket) return;
    const int si = 1;
    setsockopt(s, SOL_SOCKET, SO_REUSEADDR, reinterpret_cast<const char*>(&si), sizeof si);
    sockaddr_in aqui{};
    aqui.sin_family = AF_INET;
    aqui.sin_port = htons(kZaxLanPuerto);
    aqui.sin_addr.s_addr = htonl(INADDR_ANY);
    if (bind(s, reinterpret_cast<sockaddr*>(&aqui), sizeof aqui) != 0) {
        Anotar("UDP %u is in use: the room answers no search (%s)", static_cast<unsigned>(kZaxLanPuerto), std::strerror(errno));
        zax_cerrar_socket(s);
        return;
    }
    auto* c = new Contestador;
    c->socket = s;
    c->id = Azar();
    c->clave = g_clave;
    c->hilo = std::thread(Contestar, c);
    g_contestador = c;
    g_no_se_pudo = false;
    Anotar("the room answers searches on UDP %u", static_cast<unsigned>(kZaxLanPuerto));
}

void DejarDeResponder() {
    if (g_contestador == nullptr) return;
    g_contestador->parar = true;
    g_contestador->hilo.join();
    zax_cerrar_socket(g_contestador->socket);
    delete g_contestador;
    g_contestador = nullptr;
    Anotar("no more answers: the room closed");
}

// ---- the search: a thread of its own each time

struct Busqueda {
    std::mutex cerrojo;
    ZaxBusquedaLan estado;
};
Busqueda& g_busqueda = *new Busqueda;  // (never destroyed: a search's thread may end after everything else)

void Buscar() {
    // each network's broadcast address (Wi-Fi, a hotspot this phone makes) and this phone's own addresses
    std::vector<in_addr> difusion, mias;
    for (const ZaxInterfaz& i : zax_interfaces()) {
        mias.push_back(i.direccion);
        if (i.difusion.s_addr != 0) difusion.push_back(i.difusion);
    }
    std::vector<ZaxSalaLan> salas;
    std::vector<std::uint32_t> ids;
    int veces = 0;
    zax_red_iniciar();
    if (const zax_socket_t s = socket(AF_INET, SOCK_DGRAM, IPPROTO_UDP); s != kZaxSinSocket) {
        const int si = 1;
        setsockopt(s, SOL_SOCKET, SO_BROADCAST, reinterpret_cast<const char*>(&si), sizeof si);
        const std::uint32_t nonce = Azar();
        Escritor pregunta(kPregunta);
        pregunta.u16(0).u32(nonce);
        const auto ip = [](std::uint32_t v) { in_addr a{}; a.s_addr = htonl(v); return a; };
        const auto enviar = [&](in_addr a) {
            sockaddr_in a_quien{};
            a_quien.sin_family = AF_INET;
            a_quien.sin_port = htons(kZaxLanPuerto);
            a_quien.sin_addr = a;
            sendto(s, reinterpret_cast<const char*>(pregunta.bytes().data()), static_cast<int>(pregunta.bytes().size()), 0, reinterpret_cast<sockaddr*>(&a_quien),
                   sizeof a_quien);
        };
        using reloj = std::chrono::steady_clock;
        const auto fin = reloj::now() + std::chrono::milliseconds(1500);
        auto proxima = reloj::now();
        for (auto ahora = reloj::now(); ahora < fin; ahora = reloj::now()) {
            if (ahora >= proxima) {
                proxima = ahora + std::chrono::milliseconds(500);
                enviar(ip(INADDR_BROADCAST));
                for (const in_addr a : difusion) enviar(a);
                enviar(ip(INADDR_LOOPBACK));
                ++veces;
            }
            const auto espera_ms = std::chrono::duration_cast<std::chrono::milliseconds>(std::min(proxima, fin) - ahora);
            pollfd espera{s, POLLIN, 0};
            if (zax_poll(&espera, 1, std::max(1, static_cast<int>(espera_ms.count()))) <= 0) continue;
            std::uint8_t entrada[1500];
            sockaddr_in de{};
            socklen_t largo = sizeof de;
            const ssize_t_zax n = recvfrom(s, reinterpret_cast<char*>(entrada), sizeof entrada, 0, reinterpret_cast<sockaddr*>(&de), &largo);
            if (n <= 0) continue;
            Lector r(entrada, static_cast<size_t>(n));
            if (!r.es(kRespuesta)) continue;
            ZaxSalaLan sala;
            sala.puerto = static_cast<std::uint16_t>(r.u16());
            if (r.u32() != nonce) continue;  // (an answer to someone else's search)
            const std::uint32_t id = r.u32();
            sala.cazadores = static_cast<int>(r.u8());
            sala.plazas = static_cast<int>(r.u8());
            sala.clave = (r.u8() & 1) != 0;
            sala.nombre = r.texto();
            if (!r.ok() || sala.puerto == 0) continue;
            char texto[INET_ADDRSTRLEN] = {};
            inet_ntop(AF_INET, &de.sin_addr, texto, sizeof texto);
            sala.direccion = texto;
            sala.propia = de.sin_addr.s_addr == htonl(INADDR_LOOPBACK) ||
                          std::any_of(mias.begin(), mias.end(), [&](in_addr a) { return a.s_addr == de.sin_addr.s_addr; });
            if (const auto vista = std::find(ids.begin(), ids.end(), id); vista != ids.end()) {
                // (this phone's room, by its loopback and by its Wi-Fi: the Wi-Fi's address is the one to give)
                ZaxSalaLan& ya = salas[static_cast<size_t>(vista - ids.begin())];
                if (ya.direccion == "127.0.0.1" && sala.direccion != "127.0.0.1") ya.direccion = sala.direccion;
                continue;
            }
            ids.push_back(id);
            salas.push_back(std::move(sala));
        }
        zax_cerrar_socket(s);
    }
    Anotar("searched %zu network(s) %d times: %zu room(s)", difusion.size(), veces, salas.size());
    std::stable_partition(salas.begin(), salas.end(), [](const ZaxSalaLan& s) { return !s.propia; });  // (ours last)
    std::lock_guard<std::mutex> l(g_busqueda.cerrojo);
    g_busqueda.estado.salas = std::move(salas);
    g_busqueda.estado.sin_red = difusion.empty();
    g_busqueda.estado.buscando = false;
    g_busqueda.estado.hecha = true;
}

// ---- the Wi-Fi multicast lock (ZaxJuego.buscandoEnLan), from SDL's thread
void Candado(bool tener) {
    static bool tengo = false;
    if (tener == tengo) return;
    tengo = tener;
#ifdef __ANDROID__
    zax_jni_llamar("buscandoEnLan", "(Z)V", static_cast<int>(tener));  // (a jboolean goes through "..." as an int)
#endif
}

}  // namespace

void zax_lan_con_clave(bool clave) {
    g_clave = clave;
    if (g_contestador != nullptr) g_contestador->clave = clave;
}

void zax_lan_cuadro() {
    const bool anfitrion = rooms::IsHosting();
    if (anfitrion) {
        EmpezarARespuestas();
    } else {
        DejarDeResponder();
        g_no_se_pudo = false;
    }
    bool buscando;
    {
        std::lock_guard<std::mutex> l(g_busqueda.cerrojo);
        buscando = g_busqueda.estado.buscando;
    }
    Candado(anfitrion || buscando);
}

void zax_lan_buscar() {
    {
        std::lock_guard<std::mutex> l(g_busqueda.cerrojo);
        if (g_busqueda.estado.buscando) return;
        g_busqueda.estado.buscando = true;
        g_busqueda.estado.hecha = false;
    }
    Candado(true);  // (before the first probe: the answers to a broadcast are what the lock lets in)
    std::thread(Buscar).detach();
}

ZaxBusquedaLan zax_lan_resultado() {
    std::lock_guard<std::mutex> l(g_busqueda.cerrojo);
    return g_busqueda.estado;
}
