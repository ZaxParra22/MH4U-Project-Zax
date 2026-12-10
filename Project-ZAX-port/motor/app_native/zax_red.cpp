// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
// MH4U-Project Zax 135: Red (zax_red.h). The servers come from a thread of their own (Explorar): every public lobby's
// Monster Hunter rooms (mh4n/rooms.h FetchLobby), a server per machine (zax_red_core.h Agrupar), each pinged by ENet's
// handshake (PingRooms); the port's hub servers' hubs of this game's region (mh4n/hubs.h List, with its round trip).
// They are asked while the page shows, or «Jugar en línea» waits for them, every 15 s at most; and the room the phone is
// in is pinged every 10 s for the indicator.
//
// «Jugar en línea» (SDL's thread, Paso): the rooms Elegir gives, one after another (a room that doesn't take the phone in
// 10 s, or refuses it, gives way to the next), and when none does, a hub of the phone's own on the first hub server that
// answers: the room on 127.0.0.1, the phone in it, then listed (as the engine's runner does: nwm_uds.cpp, --hub-host).
// «Entrar solo» does the same by itself once the game is in a town or a hunt, and again 30 s after the room is lost;
// leaving by hand stops it until the switch is touched again.
#include "zax_red.h"

#include <SDL3/SDL.h>
#ifdef __ANDROID__
#include <jni.h>
#endif

#include <algorithm>
#include <atomic>
#include <condition_variable>
#include <cstdio>
#include <map>
#include <mutex>
#include <random>
#include <set>
#include <thread>
#include <vector>

#include "hooks.h"
#include "mh4n/hubs.h"
#include "mh4n/rooms.h"
#include "zax_ajustes.h"
#include "zax_json.h"
#include "zax_red_core.h"

namespace rooms = mh4n::rooms;
namespace hubs = mh4n::hubs;

// (zax_sala.cpp)
bool zax_sala_entrar(const std::string& direccion, const std::string& nick, const std::string& clave);
void zax_sala_salir();

namespace {

constexpr const char* kLobbies = "88.198.47.46:5000";  // (the lobby Monster Hunter's players use: MH Oldschool's guide)
constexpr const char* kHubs = "hunterhubid-gu-hub.duckdns.org morerokk-mhgurecomp-ldnserver.duckdns.org";
constexpr Uint64 kCada = 15000, kPingSala = 10000, kProbar = 10000, kReintento = 30000;

std::vector<std::string> Lista(const std::string& texto) {
    std::vector<std::string> out;
    std::string w;
    for (char c : texto + " ") {
        if (c == ' ' || c == ',' || c == ';' || c == '\n') {
            if (!w.empty() && std::find(out.begin(), out.end(), w) == out.end()) out.push_back(w);
            w.clear();
        } else {
            w += c;
        }
    }
    return out;
}

// (171, Zax, 6-12-2026: «servidores está vacío») The servers the page shows: the port's own first, always, then the ones
// the player added. A long press on a server's row takes it out of the saved list (zax_red_pedido 14), and with the
// only public list taken out the page stayed empty for good: the port's own can no longer be lost.
std::vector<std::string> Todos(const char* clave, const char* de_fabrica) {
    std::vector<std::string> v = Lista(de_fabrica);
    for (const std::string& suyo : Lista(zax_ajuste("Network", clave, "")))
        if (std::find(v.begin(), v.end(), suyo) == v.end()) v.push_back(suyo);
    return v;
}
std::string Unir(const std::vector<std::string>& v) {
    std::string out;
    for (const std::string& s : v) out += (out.empty() ? "" : " ") + s;
    return out;
}

// ---- what the thread found --------------------------------------------------------------------------------------

struct ServidorHub {
    std::string servidor, nombre;
    bool responde = false;
    int ping = -1, gente = 0;
    std::vector<hubs::Hub> hubs;
};
struct ServidorLobby {
    std::string direccion;
    bool responde = false;
};
struct Hallado {
    Uint64 cuando = 0;  // 0: nothing yet
    std::vector<ServidorLobby> lobbies;
    std::vector<zax_red::Servidor> servidores;
    std::vector<ServidorHub> hubs;
};

struct Hilo {
    std::mutex cerrojo;
    std::condition_variable despertar;
    std::thread hilo;
    bool vivo = false, mirando = false, buscar = false, cerrar = false;
    std::vector<std::string> lobbies, servidores_hub;
    std::uint64_t juego = 0;
    Hallado hallado;
    // the room the phone is in, pinged for the indicator
    std::string sala_host;
    std::uint16_t sala_puerto = 0;
    int sala_ping = -1;
} g_hilo;

void Explorar(const std::vector<std::string>& lobbies, const std::vector<std::string>& servidores_hub, std::uint64_t juego,
              Hallado* out) {
    const std::uint64_t de_juego = juego != 0 ? juego : rooms::kMh4uUsa;
    // the hub servers, each on a thread of its own while the lobbies are read
    std::vector<ServidorHub> hs(servidores_hub.size());
    std::vector<std::thread> hilos;
    const hubs::Region region = hubs::RegionOfProgram(de_juego);
    for (std::size_t i = 0; i < servidores_hub.size(); ++i) {
        hs[i].servidor = servidores_hub[i];
        hs[i].nombre = zax_red::NombreDeHub(servidores_hub[i]);
        hilos.emplace_back([&hs, i, region] {
            const hubs::ListResult r = hubs::List(hs[i].servidor, region, {}, 3000);
            hs[i].responde = r.state == hubs::ServerState::Online;
            hs[i].ping = r.ms;
            hs[i].hubs = r.hubs;
            for (const hubs::Hub& h : r.hubs) hs[i].gente += static_cast<int>(h.players);
        });
    }
    std::vector<rooms::LobbyRoom> salas;
    std::vector<ServidorLobby> ls;
    std::map<std::string, std::string> de_lobby;  // (a machine's lobby)
    for (const std::string& l : lobbies) {
        const rooms::LobbyList lista = rooms::FetchLobby(l, de_juego, 5000);
        ls.push_back(ServidorLobby{l, lista.ok});
        for (const rooms::LobbyRoom& r : lista.rooms) {
            if (!de_lobby.count(r.address)) de_lobby[r.address] = l;
            salas.push_back(r);
        }
    }
    // a ping to one room of each machine with Monster Hunter rooms; (171) then of the other 3DS games' machines, those
    // with people first, 120 machines at most in all
    std::vector<std::pair<std::string, std::uint16_t>> a_medir;
    std::set<std::string> vistas;
    for (const rooms::LobbyRoom& r : salas)
        if (zax_red::EsDeMonsterHunter(r, de_juego) && vistas.insert(r.address).second) a_medir.emplace_back(r.address, r.port);
    for (int con_gente = 1; con_gente >= 0; --con_gente)
        for (const rooms::LobbyRoom& r : salas)
            if (a_medir.size() < 120 && !r.address.empty() && r.port != 0 && (r.players.empty() ? 0 : 1) == con_gente &&
                vistas.insert(r.address).second)
                a_medir.emplace_back(r.address, r.port);
    const std::vector<int> ms = rooms::PingRooms(a_medir, 1500);
    std::map<std::string, int> pings;
    for (std::size_t i = 0; i < a_medir.size(); ++i) pings[a_medir[i].first] = ms[i];
    for (std::thread& t : hilos) t.join();
    out->servidores.clear();
    for (const std::string& l : lobbies) {  // (each lobby's machines, as that lobby lists them)
        std::vector<rooms::LobbyRoom> suyas;
        for (const rooms::LobbyRoom& r : salas)
            if (de_lobby[r.address] == l) suyas.push_back(r);
        // (171, Zax: «mete más servidores de 3ds, no solo mh4u o mh») the list's other games' servers too
        for (zax_red::Servidor& s : zax_red::Agrupar(suyas, de_juego, l, pings, true)) out->servidores.push_back(std::move(s));
    }
    std::stable_sort(out->servidores.begin(), out->servidores.end(), [](const zax_red::Servidor& a, const zax_red::Servidor& b) {
        if (a.mh != b.mh) return a.mh;
        if (a.nuestros != b.nuestros) return a.nuestros > b.nuestros;
        if (a.gente != b.gente) return a.gente > b.gente;
        if ((a.ping >= 0) != (b.ping >= 0)) return a.ping >= 0;
        return a.ping < b.ping;
    });
    {   // (171) what each source answered, in the log when it changes: an empty page explains itself there
        std::string resumen;
        for (const ServidorLobby& l : ls) resumen += " list " + l.direccion + (l.responde ? " ok" : " NO ANSWER");
        for (const ServidorHub& h : hs) resumen += " hub " + h.servidor + (h.responde ? " ok (" + std::to_string(h.hubs.size()) + ")" : " NO ANSWER");
        std::size_t de_mh = 0;
        for (const zax_red::Servidor& s : out->servidores) de_mh += s.mh ? 1 : 0;
        resumen += "; rooms listed " + std::to_string(salas.size()) + ", servers " + std::to_string(de_mh) + " of Monster Hunter and " +
                   std::to_string(out->servidores.size() - de_mh) + " of other games";
        static std::string dicho;
        if (resumen != dicho) {
            dicho = resumen;
            std::fprintf(stderr, "[Info] Zax net:%s\n", resumen.c_str());
        }
    }
    out->lobbies = std::move(ls);
    out->hubs = std::move(hs);
    out->cuando = SDL_GetTicks();
    if (out->cuando == 0) out->cuando = 1;
}

void Bucle() {
    Uint64 ultima = 0, ultimo_ping = 0;
    std::unique_lock<std::mutex> l(g_hilo.cerrojo);
    while (!g_hilo.cerrar) {
        const Uint64 ahora = SDL_GetTicks();
        const bool toca = (g_hilo.mirando && (ultima == 0 || ahora - ultima >= kCada)) || g_hilo.buscar;
        const bool ping = !g_hilo.sala_host.empty() && (ultimo_ping == 0 || ahora - ultimo_ping >= kPingSala);
        if (toca) {
            g_hilo.buscar = false;
            const auto lobbies = g_hilo.lobbies;
            const auto hs = g_hilo.servidores_hub;
            const auto juego = g_hilo.juego;
            l.unlock();
            Hallado h;
            Explorar(lobbies, hs, juego, &h);
            l.lock();
            g_hilo.hallado = std::move(h);
            ultima = SDL_GetTicks();
            continue;
        }
        if (ping) {
            const auto destino = std::make_pair(g_hilo.sala_host, g_hilo.sala_puerto);
            l.unlock();
            const int ms = rooms::PingRooms({destino}, 1500)[0];
            l.lock();
            if (g_hilo.sala_host == destino.first && g_hilo.sala_puerto == destino.second) g_hilo.sala_ping = ms;
            ultimo_ping = SDL_GetTicks();
            continue;
        }
        g_hilo.despertar.wait_for(l, std::chrono::milliseconds(500));
    }
}

void Arrancar() {  // (g_hilo.cerrojo held)
    if (g_hilo.vivo) return;
    g_hilo.vivo = true;
    g_hilo.hilo = std::thread(Bucle);
    g_hilo.hilo.detach();  // (it lives as long as the app: it sleeps while nothing is asked)
}

// ---- «Jugar en línea» --------------------------------------------------------------------------------------------

enum class Paso { Quieto, Esperando, Probando, AbriendoHub, Dentro, SinSalas };
struct Auto {
    Paso paso = Paso::Quieto;
    Uint64 pedido_en = 0, desde = 0;
    std::vector<zax_red::Opcion> opciones;
    std::size_t cual = 0;
    std::string servidor_hub;  // (the hub server the phone's own hub goes to)
    std::uint16_t puerto_hub = 0;
    std::string texto;         // what the page says of it
    bool solo = false;         // started by «Entrar solo»
} g_auto;

bool g_leida = false, g_solo = false, g_boton = true;
std::atomic<bool> g_encendida{true};  // (the indicator reads it from Java's thread)
std::atomic<bool> g_boton_atomico{true};  // (and the chat's button this one)
bool g_pausa_solo = false;       // (left by hand: «Entrar solo» waits for its switch)
Uint64 g_perdida_en = 0;         // (the room was lost: «Entrar solo» tries again 30 s later)
rooms::State g_antes = rooms::State::Idle;

void Leer() {
    if (g_leida) return;
    g_leida = true;
    g_encendida = zax_ajuste_bool("Network", "Online", true);
    g_solo = zax_ajuste_bool("Network", "AutoJoin", false);
    g_boton = zax_ajuste_bool("Network", "ChatButton", true);
    g_boton_atomico = g_boton;
}

std::string Nick() {
    std::string n = zax_ajuste("Network", "Nickname");
    if (rooms::ValidNickname(n)) return n;
    std::mt19937 r(static_cast<unsigned>(SDL_GetTicks() ^ reinterpret_cast<std::uintptr_t>(&n)));
    n = "Cazador" + std::to_string(1000 + r() % 9000);  // (a name of its own until the player gives one)
    zax_ajuste_poner("Network", "Nickname", n);
    zax_ajustes_guardar();
    return n;
}

bool Dentro(rooms::State e) { return e == rooms::State::Joined || e == rooms::State::Moderator; }

void Terminar(Paso paso, std::string texto) {
    g_auto.paso = paso;
    g_auto.desde = SDL_GetTicks();
    g_auto.texto = std::move(texto);
    g_auto.opciones.clear();
}

void ProbarSiguiente() {
    while (g_auto.cual < g_auto.opciones.size()) {
        const zax_red::Opcion& o = g_auto.opciones[g_auto.cual];
        g_auto.desde = SDL_GetTicks();
        g_auto.paso = Paso::Probando;
        g_auto.texto = "Entrando en " + o.nombre + "…";
        if (o.tipo == zax_red::Opcion::Lobby) {
            if (zax_sala_entrar(o.direccion + ":" + std::to_string(o.puerto), Nick(), "")) return;
        } else {
            zax_sala_salir();
            hubs::JoinRequest j;
            j.server = o.servidor;
            j.program_id = hubs::GameProgram();
            j.hub_id = o.hub;
            j.hub_name = o.nombre;
            j.room.nickname = Nick();
            std::string error;
            if (hubs::Join(j, &error)) return;
            std::fprintf(stderr, "[Info] Zax: red: hub %s: %s\n", o.nombre.c_str(), error.c_str());
        }
        ++g_auto.cual;
    }
    // none took the phone: a hub of its own, on the first hub server that answered
    std::string servidor;
    {
        std::lock_guard<std::mutex> l(g_hilo.cerrojo);
        for (const ServidorHub& h : g_hilo.hallado.hubs)
            if (h.responde) { servidor = h.servidor; break; }
    }
    if (servidor.empty() || hubs::GameProgram() == 0) {
        Terminar(Paso::SinSalas, "No hay salas libres ni servidores que respondan. Vuelve a intentarlo en un momento.");
        return;
    }
    zax_sala_salir();
    const std::string nick = Nick();
    for (std::uint16_t puerto = 24880; puerto < 24890; ++puerto) {
        rooms::HostRequest sala;
        sala.port = puerto;
        sala.bind_address = "127.0.0.1";  // (only through the hub server)
        sala.name = "MH4U · " + nick;
        sala.slots = 4;
        sala.host_username = nick;
        sala.preferred_game_id = hubs::GameProgram();
        std::string error;
        if (!rooms::Host(sala, &error)) continue;
        if (!zax_sala_entrar("127.0.0.1:" + std::to_string(puerto), nick, "")) {
            rooms::CloseRoom();
            break;
        }
        g_auto.paso = Paso::AbriendoHub;
        g_auto.servidor_hub = servidor;
        g_auto.puerto_hub = puerto;
        g_auto.desde = SDL_GetTicks();
        g_auto.texto = "Abriendo tu sala en " + zax_red::NombreDeHub(servidor) + "…";
        return;
    }
    Terminar(Paso::SinSalas, "No se pudo abrir una sala propia. Vuelve a intentarlo en un momento.");
}

void Empezar(bool solo) {
    Leer();
    if (!g_encendida) return;
    g_auto = Auto{};
    g_auto.paso = Paso::Esperando;
    g_auto.pedido_en = SDL_GetTicks();
    g_auto.solo = solo;
    g_auto.texto = "Buscando la mejor sala…";
    std::lock_guard<std::mutex> l(g_hilo.cerrojo);
    Arrancar();
    g_hilo.buscar = true;
    g_hilo.despertar.notify_all();
}

void Paso_() {
    const Uint64 ahora = SDL_GetTicks();
    const rooms::Status st = rooms::GetStatus();
    switch (g_auto.paso) {
    case Paso::Esperando: {
        Hallado h;
        {
            std::lock_guard<std::mutex> l(g_hilo.cerrojo);
            if (g_hilo.hallado.cuando < g_auto.pedido_en) return;  // (a fresh search: the one asked for)
            h = g_hilo.hallado;
        }
        std::vector<zax_red::Opcion> de_hubs;
        for (const ServidorHub& s : h.hubs)
            for (const hubs::Hub& hub : s.hubs) {
                if (hub.password || hub.players >= hub.slots || (hub.program_id != 0 && hub.program_id != hubs::GameProgram())) continue;
                zax_red::Opcion o;
                o.tipo = zax_red::Opcion::Hub;
                o.servidor = s.servidor;
                o.hub = hub.id;
                o.nombre = hub.name;
                o.nuestros = static_cast<int>(hub.players);
                o.ping = s.ping;
                de_hubs.push_back(o);
            }
        g_auto.opciones = zax_red::Elegir(h.servidores, de_hubs);
        g_auto.cual = 0;
        ProbarSiguiente();
        return;
    }
    case Paso::Probando: {
        const zax_red::Opcion& o = g_auto.opciones[g_auto.cual];
        if (Dentro(st.state) && (o.tipo == zax_red::Opcion::Lobby || hubs::InHub(st))) {
            Terminar(Paso::Dentro, "En " + o.nombre);
            return;
        }
        const bool fallo = st.state == rooms::State::Idle && ahora - g_auto.desde > 1500 &&
                           (o.tipo == zax_red::Opcion::Lobby || hubs::GetJoinStatus().state == hubs::JoinState::Idle);
        if (fallo || ahora - g_auto.desde > kProbar) {
            if (!fallo) zax_sala_salir();
            ++g_auto.cual;
            ProbarSiguiente();
        }
        return;
    }
    case Paso::AbriendoHub:
        if (Dentro(st.state)) {
            hubs::HostRequest hub;
            hub.server = g_auto.servidor_hub;
            hub.program_id = hubs::GameProgram();
            hub.room_port = g_auto.puerto_hub;
            hub.name = "MH4U · " + st.nickname;
            hub.app_version = "Project Zax";
            std::string error;
            if (hubs::Host(hub, &error)) {
                Terminar(Paso::Dentro, "Tu sala está abierta en " + zax_red::NombreDeHub(g_auto.servidor_hub) +
                                           ". Los jugadores del port la ven y entran.");
            } else {
                zax_sala_salir();
                Terminar(Paso::SinSalas, "No se pudo abrir una sala propia. Vuelve a intentarlo en un momento.");
            }
        } else if (ahora - g_auto.desde > kProbar) {
            zax_sala_salir();
            Terminar(Paso::SinSalas, "No se pudo abrir una sala propia. Vuelve a intentarlo en un momento.");
        }
        return;
    default: return;
    }
}

}  // namespace

// ---- zax_red.h ---------------------------------------------------------------------------------------------------

bool zax_red_encendida() {
    Leer();
    return g_encendida.load();
}

bool zax_red_boton_charla() {
    Leer();
    return g_boton;
}

void zax_red_observar(bool abierta) {
    std::lock_guard<std::mutex> l(g_hilo.cerrojo);
    g_hilo.mirando = abierta;
    if (abierta) Arrancar();
    g_hilo.despertar.notify_all();
}

void zax_red_cuadro() {
    Leer();
    const Uint64 ahora = SDL_GetTicks();
    const rooms::Status st = rooms::GetStatus();
    {
        std::lock_guard<std::mutex> l(g_hilo.cerrojo);
        g_hilo.lobbies = Todos("Lobbies", kLobbies);
        g_hilo.servidores_hub = Todos("HubServers", kHubs);
        g_hilo.juego = hubs::GameProgram();
        if (!g_encendida) g_hilo.mirando = false;
        // the room to ping for the indicator: a room over the internet (not this phone's, nor a hub's tunnel)
        const bool lejos = Dentro(st.state) && !st.hosting && !hubs::InHub(st) && st.host != "127.0.0.1";
        const std::string host = lejos ? st.host : std::string();
        if (host != g_hilo.sala_host || (lejos && st.port != g_hilo.sala_puerto)) {
            g_hilo.sala_host = host;
            g_hilo.sala_puerto = lejos ? st.port : 0;
            g_hilo.sala_ping = -1;
            if (lejos) Arrancar(), g_hilo.despertar.notify_all();
        }
    }
    if (!g_encendida) {
        if (st.state != rooms::State::Idle || st.hosting || hubs::GetJoinStatus().state != hubs::JoinState::Idle) zax_sala_salir();
        g_auto = Auto{};
        return;
    }
    // the room lost (not left by hand): «Entrar solo» tries again later
    if (Dentro(g_antes) && st.state == rooms::State::Idle && st.error != rooms::Error::None) g_perdida_en = ahora;
    g_antes = st.state;
    if (g_auto.paso == Paso::Esperando || g_auto.paso == Paso::Probando || g_auto.paso == Paso::AbriendoHub) {
        Paso_();
        return;
    }
    if (g_auto.paso == Paso::Dentro && st.state == rooms::State::Idle) g_auto = Auto{};
    // «Entrar solo»: the game in a town or a hunt, outside a room, not left by hand, not just tried
    if (!g_solo || g_pausa_solo || st.state != rooms::State::Idle || st.hosting || hubs::GameProgram() == 0) return;
    if (g_perdida_en != 0 && ahora - g_perdida_en < kReintento) return;
    if (g_auto.paso == Paso::SinSalas && ahora - g_auto.desde < kReintento && g_auto.desde != 0) return;
    const auto juego = Port::Hooks::CurrentGameState();
    if (juego.front_end || (juego.place != Port::Hooks::GameState::PLACE_TOWN && juego.place != Port::Hooks::GameState::PLACE_QUEST))
        return;
    g_perdida_en = 0;
    Empezar(true);
}

bool zax_red_pedido(int que, int numero, const std::string& texto, const std::string& nick) {
    Leer();
    auto guardar_lista = [](const char* clave, const char* defecto, const std::string& t, bool poner) {
        std::vector<std::string> v = Lista(zax_ajuste("Network", clave, ""));  // (171: only the player's own are saved)
        (void)defecto;
        std::string limpio = t;
        limpio.erase(std::remove_if(limpio.begin(), limpio.end(), [](char c) { return c == ' ' || c == ','; }), limpio.end());
        if (limpio.rfind("http://", 0) == 0) limpio.erase(0, 7);
        while (!limpio.empty() && limpio.back() == '/') limpio.pop_back();
        if (limpio.empty()) return;
        v.erase(std::remove(v.begin(), v.end(), limpio), v.end());
        if (poner) v.push_back(limpio);
        zax_ajuste_poner("Network", clave, Unir(v));
    };
    if (!nick.empty() && rooms::ValidNickname(nick) && nick != zax_ajuste("Network", "Nickname"))
        zax_ajuste_poner("Network", "Nickname", nick);
    switch (que) {
    case 6:  // the network's switch
        g_encendida = numero != 0;
        zax_ajuste_poner("Network", "Online", g_encendida ? "on" : "off");
        if (!g_encendida) zax_sala_salir(), g_auto = Auto{};
        break;
    case 7:  // «Jugar en línea»
        g_pausa_solo = false;
        Empezar(false);
        break;
    case 8:  // «Entrar solo»
        g_solo = numero != 0;
        g_pausa_solo = false;
        zax_ajuste_poner("Network", "AutoJoin", g_solo ? "on" : "off");
        break;
    case 9: {  // a lobby's room, by hand: "address:port"
        if (!g_encendida) return true;
        g_auto = Auto{};
        if (!zax_sala_entrar(texto, nick.empty() ? Nick() : nick, "")) g_auto.texto = "Comprueba tu nombre: de 4 a 20 letras sin tilde, números, espacios, punto o guion.";
        break;
    }
    case 10: {  // a hub, by hand: texto "server", numero: the hub's index in the last list
        if (!g_encendida) return true;
        hubs::Hub elegido;
        {
            std::lock_guard<std::mutex> l(g_hilo.cerrojo);
            for (const ServidorHub& s : g_hilo.hallado.hubs)
                if (s.servidor == texto && numero >= 0 && numero < static_cast<int>(s.hubs.size())) elegido = s.hubs[numero];
        }
        if (elegido.id == 0) break;
        g_auto = Auto{};
        zax_red::Opcion o;
        o.tipo = zax_red::Opcion::Hub;
        o.servidor = texto;
        o.hub = elegido.id;
        o.nombre = elegido.name;
        g_auto.opciones = {o};
        g_auto.cual = 0;
        ProbarSiguiente();
        if (g_auto.paso == Paso::AbriendoHub) zax_sala_salir(), g_auto = Auto{};  // (by hand: no hub of its own instead)
        break;
    }
    case 11: {  // look again now
        std::lock_guard<std::mutex> l(g_hilo.cerrojo);
        Arrancar();
        g_hilo.buscar = true;
        g_hilo.despertar.notify_all();
        return true;
    }
    case 12: guardar_lista("Lobbies", kLobbies, texto, true); break;       // a lobby of one's own
    case 13: guardar_lista("HubServers", kHubs, texto, true); break;       // a hub server of one's own
    case 14:                                                               // a server out of the list
        guardar_lista("Lobbies", kLobbies, texto, false);
        guardar_lista("HubServers", kHubs, texto, false);
        break;
    case 15:  // the chat's button over the game
        g_boton = numero != 0;
        g_boton_atomico = g_boton;
        zax_ajuste_poner("Network", "ChatButton", g_boton ? "on" : "off");
        break;
    case 16:  // left by hand (zax_sala.cpp's «Salir»): «Entrar solo» waits
        g_pausa_solo = true;
        g_auto = Auto{};
        return true;
    default: return false;
    }
    zax_ajustes_guardar();
    if (que == 12 || que == 13 || que == 14) {
        std::lock_guard<std::mutex> l(g_hilo.cerrojo);
        Arrancar();
        g_hilo.buscar = true;
        g_hilo.despertar.notify_all();
    }
    return true;
}

std::string zax_red_json() {
    Leer();
    const auto q = zax_json_text;
    const rooms::Status st = rooms::GetStatus();
    Hallado h;
    int sala_ping;
    {
        std::lock_guard<std::mutex> l(g_hilo.cerrojo);
        h = g_hilo.hallado;
        sala_ping = g_hilo.sala_ping;
    }
    const bool buscando = g_auto.paso == Paso::Esperando || g_auto.paso == Paso::Probando || g_auto.paso == Paso::AbriendoHub;
    std::string j = std::string(",\"online\":") + (g_encendida ? "true" : "false") + ",\"autostay\":" + (g_solo ? "true" : "false") +
                    ",\"chatbtn\":" + (g_boton ? "true" : "false") + ",\"searching\":" + (buscando ? "true" : "false") +
                    ",\"autotext\":" + q(g_auto.texto) + ",\"fresh\":" + (h.cuando != 0 ? "true" : "false") +
                    ",\"roomping\":" + std::to_string(sala_ping) + ",\"roomslots\":" + std::to_string(st.room.member_slots) +
                    ",\"hub\":" + (hubs::InHub(st) || hubs::GetHostStatus().active ? "true" : "false") + ",\"servers\":[";
    bool primero = true;
    for (const zax_red::Servidor& s : h.servidores) {
        j += std::string(primero ? "" : ",") + "{\"id\":" + q(s.id) + ",\"name\":" + q(s.nombre) +
             ",\"generic\":" + (s.generico ? "true" : "false") + ",\"mh\":" + (s.mh ? "true" : "false") + ",\"lobby\":" + q(s.lobby) +
             ",\"people\":" + std::to_string(s.gente) +
             ",\"ours\":" + std::to_string(s.nuestros) + ",\"ping\":" + std::to_string(s.ping) + ",\"rooms\":[";
        primero = false;
        for (std::size_t i = 0; i < s.salas.size(); ++i) {
            const zax_red::Sala& r = s.salas[i];
            j += std::string(i ? "," : "") + "{\"name\":" + q(r.nombre) + ",\"addr\":" + q(r.direccion + ":" + std::to_string(r.puerto)) +
                 ",\"people\":" + std::to_string(r.gente) + ",\"slots\":" + std::to_string(r.plazas) +
                 ",\"ours\":" + std::to_string(r.nuestros) + ",\"lock\":" + (r.clave ? "true" : "false") +
                 ",\"ok\":" + (r.compatible ? "true" : "false") + ",\"game\":" + q(r.juego) + ",\"players\":[";
            for (size_t k = 0; k < r.jugadores.size(); ++k) j += std::string(k ? "," : "") + q(r.jugadores[k]);
            j += "]}";
        }
        j += "]}";
    }
    j += "],\"hubservers\":[";
    for (std::size_t i = 0; i < h.hubs.size(); ++i) {
        const ServidorHub& s = h.hubs[i];
        j += std::string(i ? "," : "") + "{\"id\":" + q(s.servidor) + ",\"name\":" + q(s.nombre) + ",\"up\":" + (s.responde ? "true" : "false") +
             ",\"ping\":" + std::to_string(s.ping) + ",\"people\":" + std::to_string(s.gente) + ",\"hubs\":[";
        for (std::size_t k = 0; k < s.hubs.size(); ++k) {
            const hubs::Hub& hub = s.hubs[k];
            j += std::string(k ? "," : "") + "{\"name\":" + q(hub.name) + ",\"host\":" + q(hub.host) + ",\"people\":" + std::to_string(hub.players) +
                 ",\"slots\":" + std::to_string(hub.slots) + ",\"lock\":" + (hub.password ? "true" : "false") + "}";
        }
        j += "]}";
    }
    j += "],\"lobbies\":[";
    for (std::size_t i = 0; i < h.lobbies.size(); ++i)
        j += std::string(i ? "," : "") + "{\"id\":" + q(h.lobbies[i].direccion) + ",\"up\":" + (h.lobbies[i].responde ? "true" : "false") + "}";
    return j + "]";
}

// The indicator over the game (ZaxDeviceSettings): «on|in a room|members|slots|ping», "0" with the network off
std::string zax_red_indicador() {
    const rooms::Status st = rooms::GetStatus();
    int ping;
    {
        std::lock_guard<std::mutex> l(g_hilo.cerrojo);
        ping = g_hilo.sala_ping;
    }
    const bool dentro = Dentro(st.state);
    return std::string(g_encendida.load() ? "1" : "0") + "|" + (dentro ? "1" : "0") + "|" +
           std::to_string(dentro ? st.members.size() : 0) + "|" + std::to_string(st.room.member_slots) + "|" + std::to_string(ping);
}

#ifdef __ANDROID__
extern "C" JNIEXPORT jstring JNICALL Java_com_mh4u_projectzax_ZaxDeviceSettings_nativeRed(JNIEnv* env, jclass) {
    return env->NewStringUTF(zax_red_indicador().c_str());
}

// The chat's button over the game (ZaxChatBoton): «in a room|members|button on»
extern "C" JNIEXPORT jstring JNICALL Java_com_mh4u_projectzax_ZaxChatBoton_nativeEstado(JNIEnv* env, jclass) {
    const rooms::Status st = rooms::GetStatus();
    const bool dentro = Dentro(st.state);
    const std::string s = std::string(dentro ? "1" : "0") + "|" + std::to_string(dentro ? st.members.size() : 0) + "|" +
                          (g_boton_atomico.load() ? "1" : "0");
    return env->NewStringUTF(s.c_str());
}
#endif
