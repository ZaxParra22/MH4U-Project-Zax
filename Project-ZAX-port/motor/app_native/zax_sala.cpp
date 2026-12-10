// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
// MH4U-Project Zax (Zax, 0.4.73): the room (zax_sala.h), with what was our zax_network.inc (the menu's requests, its
// state as JSON, the net sync): joining by address, hosting, the LAN search, the chat.
#include "zax_sala.h"

#include "zax_red_plataforma.h"  // (the addresses: POSIX on the phone, Windows' on the PC)

#include <SDL3/SDL.h>
#ifdef __ANDROID__
#include <jni.h>
#endif

#include <algorithm>
#include <cctype>
#include <cstdint>
#include <cstdio>
#include <cstdlib>
#include <mutex>
#include <optional>

#include "mh4n/hubs.h"
#include "mh4n/rooms.h"
#include "zax_ajustes.h"
#include "zax_json.h"
#include "zax_lan.h"
#include "zax_red.h"
#include "zax_room_sync.h"

namespace rooms = mh4n::rooms;

namespace {

// ---- the lines

std::vector<ZaxSalaLinea> g_lineas;
unsigned g_serie = 0;
rooms::State g_estado = rooms::State::Idle;  // the state the lines last told of

bool Dentro(rooms::State e) { return e == rooms::State::Joined || e == rooms::State::Moderator; }

void Linea(ZaxSalaLinea::Tipo tipo, std::string nick = {}, std::string texto = {}) {
    g_lineas.push_back(ZaxSalaLinea{tipo, std::move(nick), std::move(texto), ++g_serie});
    if (g_lineas.size() > 60) g_lineas.erase(g_lineas.begin(), g_lineas.end() - 60);
}

// The room's events since the last turn, as lines
void Eventos() {
    const std::vector<rooms::Event> eventos = rooms::TakeEvents();
    if (eventos.empty()) return;
    const rooms::Status st = rooms::GetStatus();  // (this phone's nickname, the room's name)
    bool fallo = false, salio = false;            // (a room lost or refused says so, not "you left")
    for (const rooms::Event& e : eventos) {
        using K = rooms::Event::Kind;
        switch (e.kind) {
        case K::StateChanged:
            if (Dentro(e.state) && !Dentro(g_estado)) Linea(ZaxSalaLinea::EntreYo, {}, st.room.name);
            else if (e.state == rooms::State::Idle && Dentro(g_estado)) salio = true;
            g_estado = e.state;
            break;
        case K::Failed:
            fallo = true;
            Linea(ZaxSalaLinea::Fallo);
            break;
        case K::Chat:
            Linea(ZaxSalaLinea::Charla, e.nickname, e.message);
            break;
        case K::MemberJoined:
            if (e.nickname != st.nickname) Linea(ZaxSalaLinea::Entro, e.nickname);  // (not this phone's own)
            break;
        case K::MemberLeft: Linea(ZaxSalaLinea::Salio, e.nickname); break;
        case K::MemberKicked: Linea(ZaxSalaLinea::Sacado, e.nickname); break;
        case K::MemberBanned: Linea(ZaxSalaLinea::Vetado, e.nickname); break;
        default: break;
        }
    }
    if (salio && !fallo) Linea(ZaxSalaLinea::SaliYo);
}

// ---- addresses

// "1".."65535"
bool Puerto(const std::string& texto, std::uint16_t* puerto) {
    if (texto.empty() || texto.size() > 5 || !std::all_of(texto.begin(), texto.end(), [](char c) { return c >= '0' && c <= '9'; }))
        return false;
    const long n = std::strtol(texto.c_str(), nullptr, 10);
    if (n < 1 || n > 65535) return false;
    *puerto = static_cast<std::uint16_t>(n);
    return true;
}

// "host" or "host:port" (the rooms' 24872 without one); rooms are IPv4: an address or a name
bool Direccion(std::string texto, std::string* host, std::uint16_t* puerto) {
    const size_t a = texto.find_first_not_of(' ');
    texto = a == std::string::npos ? std::string() : texto.substr(a, texto.find_last_not_of(' ') - a + 1);
    *puerto = rooms::kDefaultPort;
    if (const size_t dos_puntos = texto.rfind(':'); dos_puntos != std::string::npos) {
        if (!Puerto(texto.substr(dos_puntos + 1), puerto)) return false;
        texto.resize(dos_puntos);
    }
    if (texto.empty() || texto.size() > 253) return false;
    for (const char c : texto)
        if (!std::isalnum(static_cast<unsigned char>(c)) && c != '.' && c != '-') return false;
    *host = texto;
    return true;
}

// This phone's IPv4 addresses, the ones others join a room it hosts at: Wi-Fi's first, then a hotspot it makes, then
// the rest. Asked again at most every 3 s (the menu asks for them while it shows)
std::vector<std::string> MisDirecciones() {
    static std::vector<std::string> guardadas;
    static Uint64 cuando = 0;
    const Uint64 ahora = SDL_GetTicks();
    if (cuando != 0 && ahora - cuando < 3000) return guardadas;
    cuando = ahora;
    guardadas.clear();
    std::vector<std::pair<int, std::string>> halladas;
#ifdef _WIN32
    for (const ZaxInterfaz& i : zax_interfaces()) {  // (the PC: in Windows' own order, its default network first)
        char texto[INET_ADDRSTRLEN] = {};
        inet_ntop(AF_INET, &i.direccion, texto, sizeof texto);
        halladas.emplace_back(0, texto);
    }
#else
    ifaddrs* todas = nullptr;
    if (getifaddrs(&todas) != 0) return guardadas;
    for (ifaddrs* i = todas; i != nullptr; i = i->ifa_next) {
        if (i->ifa_addr == nullptr || i->ifa_addr->sa_family != AF_INET) continue;
        if ((i->ifa_flags & IFF_LOOPBACK) || !(i->ifa_flags & IFF_UP)) continue;
        char texto[INET_ADDRSTRLEN] = {};
        inet_ntop(AF_INET, &reinterpret_cast<sockaddr_in*>(i->ifa_addr)->sin_addr, texto, sizeof texto);
        const std::string nombre = i->ifa_name != nullptr ? i->ifa_name : "";
        const int orden = nombre.rfind("wlan", 0) == 0 ? 0 : nombre.rfind("ap", 0) == 0 || nombre.rfind("swlan", 0) == 0 ? 1 : 2;
        halladas.emplace_back(orden, texto);
    }
    freeifaddrs(todas);
#endif
    std::stable_sort(halladas.begin(), halladas.end(), [](const auto& a, const auto& b) { return a.first < b.first; });
    for (auto& h : halladas) guardadas.push_back(std::move(h.second));
    return guardadas;
}

// ---- joining and hosting

enum class Problema { Ninguno, Nombre, Direccion, Puerto, PuertoOcupado };

Problema Entrar(const std::string& direccion, const std::string& nick, const std::string& clave) {
    if (!rooms::ValidNickname(nick)) return Problema::Nombre;
    rooms::JoinRequest pedido;
    if (!Direccion(direccion, &pedido.host, &pedido.port)) return Problema::Direccion;
    const rooms::Status st = rooms::GetStatus();
    if (st.hosting) {  // (one room at a time: this phone's own is left open only to join it)
        const std::vector<std::string> mias = MisDirecciones();
        const bool la_mia = (pedido.host == "127.0.0.1" || pedido.host == "localhost" ||
                             std::find(mias.begin(), mias.end(), pedido.host) != mias.end()) &&
                            pedido.port == st.hosted_port;
        if (!la_mia) rooms::Leave(), rooms::CloseRoom();
    }
    pedido.nickname = nick;
    pedido.password = clave;
    std::string error;  // (no console ID: the running game's, which the runtime publishes at boot)
    if (!rooms::Join(pedido, &error)) {
        std::fprintf(stderr, "[Info] Zax: room: %s\n", error.c_str());
        return Problema::Direccion;
    }
    std::fprintf(stderr, "[Info] Zax: room: joining %s:%u as %s\n", pedido.host.c_str(), static_cast<unsigned>(pedido.port),
                 nick.c_str());
    return Problema::Ninguno;
}

Problema Abrir(const std::string& puerto_texto, int plazas, const std::string& nick, const std::string& clave) {
    if (!rooms::ValidNickname(nick)) return Problema::Nombre;
    std::uint16_t puerto = 0;
    if (!Puerto(puerto_texto, &puerto)) return Problema::Puerto;
    rooms::Leave();
    rooms::CloseRoom();
    rooms::HostRequest pedido;
    pedido.port = puerto;
    pedido.name = "MH4U - " + nick;
    pedido.password = clave;
    pedido.slots = static_cast<std::uint32_t>(std::clamp(plazas, 2, 16));
    pedido.host_username = nick;  // (this phone joins it as its moderator)
    std::string error;
    if (!rooms::Host(pedido, &error)) {
        std::fprintf(stderr, "[Info] Zax: room: UDP %u can't be opened: %s\n", static_cast<unsigned>(puerto), error.c_str());
        return Problema::PuertoOcupado;
    }
    std::fprintf(stderr, "[Info] Zax: room: hosting on UDP %u, %u hunters\n", static_cast<unsigned>(puerto), pedido.slots);
    return Entrar("127.0.0.1:" + std::to_string(puerto), nick, clave);
}

void Salir() {
    // (135: a hub's tunnel, or this phone's hub on a hub server, goes with the room)
    if (mh4n::hubs::GetHostStatus().active) mh4n::hubs::StopHosting();
    if (mh4n::hubs::GetJoinStatus().state != mh4n::hubs::JoinState::Idle) mh4n::hubs::Leave();
    if (rooms::IsHosting()) {
        rooms::Leave();
        rooms::CloseRoom();
        std::fprintf(stderr, "[Info] Zax: room: closed\n");
    } else {
        rooms::Leave();
    }
}

// ---- the net sync: the game's clock waits for the room's slowest (the PC port's packets, zax_room_sync.h)

struct Sincronia {
    std::mutex cerrojo;
    mh4n::GameClock* reloj = nullptr;
    zax_room_sync::Mac yo{};
    zax_room_sync::Session pares;
    bool retenido = false, escuchando = false;
} g_sincro;
bool g_sincro_activa = false, g_sincro_leida = false;
std::uint64_t g_oyente = 0, g_ultimo_envio = 0;

void Soltar() {  // (with g_sincro.cerrojo)
    if (g_sincro.retenido && g_sincro.reloj != nullptr) g_sincro.reloj->ReleaseHold();
    g_sincro.retenido = false;
}

void Oido(const rooms::WifiPacket& p) {
    const Uint64 ahora = SDL_GetTicks();
    std::lock_guard<std::mutex> l(g_sincro.cerrojo);
    if (!g_sincro.escuchando || p.transmitter == g_sincro.yo) return;
    if (p.type == rooms::WifiPacket::Type::Data && p.destination == g_sincro.yo) {
        g_sincro.pares.contact(p.transmitter, ahora);
    } else if (static_cast<std::uint8_t>(p.type) == zax_room_sync::packet_type) {
        zax_room_sync::Report informe;
        if (zax_room_sync::decode(p.data.data(), p.data.size(), informe)) g_sincro.pares.receive(p.transmitter, informe, ahora);
    }
}

void Sincronizar(std::uint64_t ahora) {
    const std::optional<rooms::MacAddress> mia = g_sincro_activa ? rooms::Default().RoomMac() : std::nullopt;
    if (!mia) {
        if (g_oyente != 0) {
            rooms::Default().RemoveWifiListener(g_oyente);
            g_oyente = 0;
            std::lock_guard<std::mutex> l(g_sincro.cerrojo);
            g_sincro.escuchando = false;
            Soltar();
            g_sincro.pares.clear();
        }
        return;
    }
    if (g_oyente == 0) g_oyente = rooms::Default().AddWifiListener(Oido);
    zax_room_sync::Mac espera{};
    double ms = 0;
    {
        std::lock_guard<std::mutex> l(g_sincro.cerrojo);
        if (g_sincro.reloj == nullptr) return;
        if (g_sincro.yo != *mia) g_sincro.pares.clear(), Soltar();
        g_sincro.yo = *mia;
        g_sincro.escuchando = true;
        const std::uint64_t ticks = g_sincro.reloj->Now();
        ms = static_cast<double>(mh4n::TicksToNs(ticks)) / 1e6;
        espera = g_sincro.pares.waiting(g_sincro.yo, ms, ahora);
        if (espera != zax_room_sync::Mac{}) {
            if (!g_sincro.retenido) g_sincro.reloj->Hold(ticks), g_sincro.retenido = true;
        } else {
            Soltar();
        }
    }
    if (ahora - g_ultimo_envio < 50) return;  // (20 reports a second)
    g_ultimo_envio = ahora;
    rooms::WifiPacket p;
    p.type = static_cast<rooms::WifiPacket::Type>(zax_room_sync::packet_type);
    p.destination = rooms::kBroadcastMac;
    const auto bytes = zax_room_sync::encode(ms, espera);
    p.data.assign(bytes.begin(), bytes.end());
    rooms::Default().SendWifi(std::move(p));
}

// ---- the network menu (ZaxNetworkPanel.java): it asks through the JNI below, SDL's thread does it

struct Pedido {
    int que, plazas;  // 1 host, 2 join, 3 search the Wi-Fi, 4 leave (closing this phone's room), 5 net sync on/off
    std::string direccion, nick, clave, puerto;
};
struct Menu {
    std::mutex cerrojo;
    bool abierto = false, ocupado = false;
    std::optional<Pedido> pendiente;
    std::string estado;  // its last state, as JSON
} g_menu;
std::string g_mensaje;  // what to tell about the last request ("" when it went well)

void Atender(const Pedido& p) {
    g_mensaje.clear();
    if ((p.que == 1 || p.que == 2) && !zax_red_encendida()) {  // (135: the network is off: no room)
        g_mensaje = "La red está apagada. Enciéndela arriba para jugar en línea.";
        return;
    }
    Problema problema = Problema::Ninguno;
    switch (p.que) {
    case 1: problema = Abrir(p.puerto, p.plazas, p.nick, p.clave); break;
    case 2: problema = Entrar(p.direccion, p.nick, p.clave); break;
    case 3: if (zax_red_encendida()) zax_lan_buscar(); return;
    case 4: Salir(); zax_red_pedido(16, 0, {}, {}); return;  // (left by hand: «Entrar solo» waits)
    case 5:
        g_sincro_activa = p.plazas != 0;
        zax_ajuste_poner("Network", "ClockSync", g_sincro_activa ? "on" : "off");
        if (!zax_ajustes_guardar()) g_mensaje = "El cambio se aplicó, pero no se pudo guardar.";
        return;
    default: zax_red_pedido(p.que, p.plazas, p.direccion, p.nick); return;  // (135: the network page's, zax_red.cpp)
    }
    switch (problema) {
    case Problema::Ninguno: break;
    case Problema::Nombre:
        g_mensaje = "El nombre admite de 4 a 20 caracteres: letras latinas sin tilde, números, espacios, punto, guion y guion bajo.";
        return;
    case Problema::Direccion: g_mensaje = "Comprueba la dirección de la sala y su puerto."; return;
    case Problema::Puerto: g_mensaje = "El puerto debe estar entre 1 y 65535."; return;
    case Problema::PuertoOcupado: g_mensaje = "No se pudo abrir ese puerto. Prueba otro."; return;
    }
    if (p.que == 1) {
        zax_lan_con_clave(!p.clave.empty());
        zax_ajuste_poner("Network", "HostPort", p.puerto);
        zax_ajuste_poner_int("Network", "Slots", p.plazas);
    } else {
        zax_ajuste_poner("Network", "Address", p.direccion);
    }
    zax_ajuste_poner("Network", "Nickname", p.nick);
    if (!zax_ajustes_guardar()) g_mensaje = "La conexión se inició, pero no se pudo guardar la configuración.";
}

std::string Estado() {
    const rooms::Status st = rooms::GetStatus();
    const ZaxBusquedaLan lan = zax_lan_resultado();
    const auto q = zax_json_text;
    std::string j = "{\"state\":" + std::to_string(static_cast<int>(st.state)) + ",\"error\":" +
                    std::to_string(static_cast<int>(st.error)) + ",\"hosting\":" + (st.hosting ? "true" : "false") +
                    ",\"sync\":" + (g_sincro_activa ? "true" : "false") +
                    ",\"waiting\":" + (st.waiting_for_console ? "true" : "false") +
                    ",\"room\":" + q(st.hosting ? st.hosted_name : st.room.name) + ",\"message\":" + q(g_mensaje) +
                    ",\"nick\":" + q(zax_ajuste("Network", "Nickname")) + ",\"address\":" + q(zax_ajuste("Network", "Address")) +
                    ",\"port\":" + q(zax_ajuste("Network", "HostPort", "24872")) +
                    ",\"slots\":" + std::to_string(zax_ajuste_int("Network", "Slots", 4)) +
                    ",\"lan\":" + q(lan.buscando ? "busy" : !lan.hecha ? "idle" : lan.sin_red ? "offline" : "done");
    std::string invitacion;  // (what to tell others to join: this phone's Wi-Fi address, or the room's)
    if (st.hosting) {
        const std::vector<std::string> mias = MisDirecciones();
        if (!mias.empty()) invitacion = mias[0] + ":" + std::to_string(st.hosted_port);
    } else if (Dentro(st.state) && !st.host.empty()) {
        invitacion = st.host + ":" + std::to_string(st.port);
    }
    j += ",\"invite\":" + q(invitacion) + ",\"members\":[";
    for (size_t i = 0; i < st.members.size(); ++i) j += (i ? "," : "") + q(st.members[i].nickname);
    j += "],\"rooms\":[";
    if (!lan.buscando) {
        for (size_t i = 0; i < lan.salas.size(); ++i) {
            const ZaxSalaLan& s = lan.salas[i];
            j += std::string(i ? "," : "") + "{\"name\":" + q(s.nombre) + ",\"addr\":" + q(s.direccion + ":" + std::to_string(s.puerto)) +
                 ",\"slots\":" + std::to_string(s.plazas) + ",\"count\":" + std::to_string(s.cazadores) +
                 ",\"lock\":" + (s.clave ? "true" : "false") + "}";
        }
    }
    return j + "]" + zax_red_json() + "}";
}

#ifdef __ANDROID__
std::string Bytes(JNIEnv* env, jbyteArray a) {
    if (a == nullptr) return {};
    const jsize n = env->GetArrayLength(a);
    std::string t(static_cast<size_t>(n), '\0');
    if (n > 0) env->GetByteArrayRegion(a, 0, n, reinterpret_cast<jbyte*>(t.data()));
    return t;
}
#endif

}  // namespace

const std::vector<ZaxSalaLinea>& zax_sala_lineas() { return g_lineas; }

// (135, zax_red.cpp) a room by address, and out of every room: what the page's buttons do
bool zax_sala_entrar(const std::string& direccion, const std::string& nick, const std::string& clave) {
    if (!zax_red_encendida()) return false;
    if (direccion.rfind("127.0.0.1:", 0) != 0) {  // (another room: a hub's tunnel or this phone's hub go; its own room stays)
        if (mh4n::hubs::GetHostStatus().active) mh4n::hubs::StopHosting();
        if (mh4n::hubs::GetJoinStatus().state != mh4n::hubs::JoinState::Idle) mh4n::hubs::Leave();
    }
    return Entrar(direccion, nick, clave) == Problema::Ninguno;
}
void zax_sala_salir() { Salir(); }

bool zax_sala_decir(const std::string& texto) {
    if (texto.empty() || !rooms::SendChat(texto)) return false;
    Linea(ZaxSalaLinea::Mia, rooms::GetStatus().nickname, texto.substr(0, rooms::kMaxMessageSize));  // (the room
    return true;                                                                                      //  echoes it to no one)
}

void zax_sala_reloj(mh4n::GameClock* reloj) {
    std::lock_guard<std::mutex> l(g_sincro.cerrojo);
    Soltar();
    g_sincro.pares.clear();
    g_sincro.escuchando = false;
    g_sincro.reloj = reloj;
}

void zax_sala_cuadro() {
    static Uint64 ultimo = 0, ultimo_estado = 0;
    const Uint64 ahora = SDL_GetTicks();
    if (ahora - ultimo < 25) return;  // (40 times a second is plenty)
    ultimo = ahora;
    if (!g_sincro_leida) g_sincro_activa = zax_ajuste_bool("Network", "ClockSync", false), g_sincro_leida = true;
    std::optional<Pedido> pedido;
    bool abierto;
    {
        std::lock_guard<std::mutex> l(g_menu.cerrojo);
        abierto = g_menu.abierto;
        pedido.swap(g_menu.pendiente);
    }
    if (pedido) Atender(*pedido);
    zax_red_cuadro();  // (135: «Jugar en línea», «Entrar solo», the network's switch)
    Sincronizar(ahora);
    zax_lan_cuadro();  // (the answers to searches and the Wi-Fi lock, with the menu closed too)
    Eventos();
    if (pedido || (abierto && ahora - ultimo_estado >= 180)) {
        std::string estado = Estado();
        ultimo_estado = ahora;
        std::lock_guard<std::mutex> l(g_menu.cerrojo);
        g_menu.estado = std::move(estado);
        if (pedido) g_menu.ocupado = false;
    }
}

// The network page (ZaxNetworkPanel on the phone, zax_pc_red on the PC): open or closed, what it shows, what it asks
void zax_sala_observar(bool abierto) {
    std::lock_guard<std::mutex> l(g_menu.cerrojo);
    g_menu.abierto = abierto;
    if (abierto) g_menu.estado.clear();
    zax_red_observar(abierto);  // (135: the servers are asked while the page shows)
}

std::string zax_sala_estado() {
    std::lock_guard<std::mutex> l(g_menu.cerrojo);
    if (g_menu.ocupado) return {};
    return g_menu.estado;
}

bool zax_sala_pedir(int que, int plazas, const std::string& direccion, const std::string& nick, const std::string& clave,
                    const std::string& puerto) {
    Pedido p{que, plazas, direccion, nick, clave, puerto};
    std::lock_guard<std::mutex> l(g_menu.cerrojo);
    if (g_menu.ocupado || !g_menu.abierto) return false;
    g_menu.pendiente = std::move(p);
    g_menu.ocupado = true;
    return true;
}

#ifdef __ANDROID__
extern "C" JNIEXPORT void JNICALL Java_com_mh4u_projectzax_ZaxNetworkPanel_observe(JNIEnv*, jclass, jboolean abierto) {
    zax_sala_observar(abierto);
}

extern "C" JNIEXPORT jbyteArray JNICALL Java_com_mh4u_projectzax_ZaxNetworkPanel_snapshot(JNIEnv* env, jclass) {
    const std::string estado = zax_sala_estado();
    if (estado.empty()) return nullptr;
    jbyteArray salida = env->NewByteArray(static_cast<jsize>(estado.size()));
    if (salida != nullptr) env->SetByteArrayRegion(salida, 0, static_cast<jsize>(estado.size()), reinterpret_cast<const jbyte*>(estado.data()));
    return salida;
}

extern "C" JNIEXPORT jboolean JNICALL Java_com_mh4u_projectzax_ZaxNetworkPanel_submit(JNIEnv* env, jclass, jint que, jint plazas,
                                                                              jbyteArray direccion, jbyteArray nick,
                                                                              jbyteArray clave, jbyteArray puerto) {
    return zax_sala_pedir(que, plazas, Bytes(env, direccion), Bytes(env, nick), Bytes(env, clave), Bytes(env, puerto)) ? JNI_TRUE : JNI_FALSE;
}
#endif
