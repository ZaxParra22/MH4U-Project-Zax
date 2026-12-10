// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
// MH4U-Project Zax 135: the network page's servers, without SDL, Java or threads (zax_red.cpp), tested on a PC
// (tests-cpp/zax_red_prueba.cpp).
//
// A public lobby (Azahar's web API: mh4n/rooms.h FetchLobby) lists every room of every game; the rooms one machine hosts
// are one "server" here, with a name of its own (what its rooms' names share: "[BRA] Monster Hunter Brasil" for
// "[BRA] #1 Monster Hunter Brasil - discord.gg/…", "[BRA] #2 …"), the people in its Monster Hunter rooms, how many of
// them run this very game (its region: they are the ones the game's local play reaches) and its ping. Only servers with
// a Monster Hunter room show. The best room to enter by itself (Elegir): a public one, with room for one more, of this
// game, the most hunters of this game first, then the nearest; then empty ones of this game by ping.
#pragma once

#include <algorithm>
#include <cctype>
#include <cstdint>
#include <map>
#include <string>
#include <vector>

#include "mh4n/rooms.h"

namespace zax_red {

using u64 = std::uint64_t;

inline std::string Minusculas(std::string s) {
    for (char& c : s) c = static_cast<char>(std::tolower(static_cast<unsigned char>(c)));
    return s;
}

// A room of Monster Hunter (any of the series' games, by its name, its game or what its players run)
inline bool EsDeMonsterHunter(const mh4n::rooms::LobbyRoom& r, u64 juego) {
    if (r.game_id == mh4n::rooms::kMh4uUsa || r.game_id == mh4n::rooms::kMh4uEurope || (juego != 0 && r.game_id == juego))
        return true;
    for (u64 g : r.player_games)
        if (g == mh4n::rooms::kMh4uUsa || g == mh4n::rooms::kMh4uEurope || (juego != 0 && g == juego)) return true;
    const std::string t = Minusculas(r.name + " " + r.game + " " + r.description);
    for (const char* k : {"monster hunter", "mh4", "mh3", "mhxx", "mhgu", "mhx ", "gathering hall"})
        if (t.find(k) != std::string::npos) return true;
    return false;
}

// Its players who run this very game
inline int DeEsteJuego(const mh4n::rooms::LobbyRoom& r, u64 juego) {
    return static_cast<int>(std::count(r.player_games.begin(), r.player_games.end(), juego));
}

// The game's local play reaches it: its players run this game, or nobody is in it yet and it is set up for this game
inline bool Compatible(const mh4n::rooms::LobbyRoom& r, u64 juego) {
    if (DeEsteJuego(r, juego) > 0) return true;
    return r.players.empty() && r.game_id == juego;
}

// ---- a server's name: what its rooms' names share --------------------------------------------------------------------

inline std::vector<std::string> Palabras(const std::string& s) {
    std::vector<std::string> out;
    std::string w;
    for (char c : s) {
        if (c == ' ' || c == '\t' || c == '\n') {
            if (!w.empty()) out.push_back(w), w.clear();
        } else {
            w += c;
        }
    }
    if (!w.empty()) out.push_back(w);
    return out;
}

// A word that numbers a room ("#4", "4", "#", "-", "|", "---") and goes when comparing names
inline bool Numeracion(const std::string& w) {
    std::string t = w;
    if (!t.empty() && t[0] == '#') t.erase(0, 1);
    if (t.empty()) return true;
    if (std::all_of(t.begin(), t.end(), [](char c) { return std::isdigit(static_cast<unsigned char>(c)); })) return true;
    return std::all_of(w.begin(), w.end(), [](char c) { return c == '-' || c == '|' || c == ':' || c == '~' || c == '#'; });
}

// A word without a letter or a digit of ours ("✦", "≽(•⩊"): an ornament, no part of a name
inline bool Adorno(const std::string& w) {
    return std::none_of(w.begin(), w.end(), [](char c) { return std::isalnum(static_cast<unsigned char>(c)) != 0; });
}

// A link or an invitation ("discord.gg/…", "<https://…>"): no part of a name
inline bool Enlace(const std::string& w) {
    const std::string t = Minusculas(w);
    return t.find("discord.gg") != std::string::npos || t.find("http") != std::string::npos || t.find("www.") != std::string::npos ||
           (!t.empty() && t[0] == '<');
}

// The bracketed tags at the start of a name ("[SG][PUB]" "(ANTHENA #1 US)"): each group apart, its numbers out
inline std::vector<std::string> Etiquetas(const std::vector<std::string>& palabras, std::size_t* resto) {
    std::vector<std::string> grupos;
    std::size_t i = 0;
    std::string actual;
    char cierre = 0;
    for (; i < palabras.size(); ++i) {
        const std::string& w = palabras[i];
        if (cierre == 0 && (w.empty() || (w[0] != '[' && w[0] != '('))) break;
        for (char c : w) {
            if (cierre == 0) {
                if (c == '[' || c == '(') cierre = c == '[' ? ']' : ')', actual = std::string(1, c);
                continue;
            }
            actual += c;
            if (c == cierre) grupos.push_back(actual), actual.clear(), cierre = 0;
        }
        if (cierre != 0) actual += ' ';
    }
    *resto = i;
    for (std::string& g : grupos) {  // ("(ANTHENA #1 US)" → "(ANTHENA US)")
        std::vector<std::string> ws = Palabras(g.substr(1, g.size() - 2));
        std::string limpio;
        for (const std::string& w : ws)
            if (!Numeracion(w)) limpio += (limpio.empty() ? "" : " ") + w;
        g = std::string(1, g.front()) + limpio + std::string(1, g.back());
    }
    return grupos;
}

inline int Letras(const std::string& s) {
    return static_cast<int>(std::count_if(s.begin(), s.end(), [](char c) { return std::isalpha(static_cast<unsigned char>(c)); }));
}

// What the names share. `generico`: too little in common to be a name (the page adds «Salas de Monster Hunter»)
inline std::string NombreComun(const std::vector<std::string>& nombres, bool* generico) {
    *generico = false;
    if (nombres.empty()) {
        *generico = true;
        return {};
    }
    std::vector<std::vector<std::string>> etiquetas, restos;
    for (const std::string& n : nombres) {
        const std::vector<std::string> ws = Palabras(n);
        std::size_t desde = 0;
        etiquetas.push_back(Etiquetas(ws, &desde));
        std::vector<std::string> resto;
        for (std::size_t i = desde; i < ws.size(); ++i) {
            if (Enlace(ws[i])) break;  // (what comes after a link is the link's)
            if (!Numeracion(ws[i]) && !Adorno(ws[i])) resto.push_back(ws[i]);
        }
        restos.push_back(resto);
    }
    std::string nombre;
    for (const std::string& e : etiquetas[0])  // (the tags every name has, in the first one's order)
        if (std::all_of(etiquetas.begin(), etiquetas.end(), [&](const auto& v) { return std::find(v.begin(), v.end(), e) != v.end(); }))
            nombre += e;
    std::size_t comunes = restos[0].size();
    for (const auto& r : restos) {
        std::size_t k = 0;
        while (k < comunes && k < r.size() && r[k] == restos[0][k]) ++k;
        comunes = k;
    }
    while (comunes > 0) {  // (no dangling "-", "of", "|")
        const std::string& w = restos[0][comunes - 1];
        if (Letras(w) == 0 || w == "of" || w == "de" || w == "the" || w == "-") --comunes;
        else break;
    }
    std::string texto;
    for (std::size_t k = 0; k < comunes; ++k) texto += (k ? " " : "") + restos[0][k];
    while (!texto.empty() && (texto.back() == '-' || texto.back() == ',' || texto.back() == '|' || texto.back() == ':'))
        texto.pop_back();
    if (!texto.empty()) nombre += (nombre.empty() ? "" : " ") + texto;
    if (Letras(texto) < 4 && Letras(nombre) < 4) *generico = true;
    if (texto.empty() && nombres.size() == 1 && !*generico) return nombre;
    if (Letras(nombre) < 4) *generico = true;
    return nombre;
}

// ---- servers ------------------------------------------------------------------------------------------------------

struct Sala {
    std::string nombre, direccion;
    std::vector<std::string> jugadores;  // (137) the nicknames the list gives (Amigos: where a friend is)
    std::uint16_t puerto = 0;
    int gente = 0, plazas = 0, nuestros = 0;
    bool clave = false, compatible = false;
    int ping = -1;
    std::string juego;  // (171) the game the room is set up for, as the list says ("Pokémon X"): shown for other games' rooms
};

struct Servidor {
    std::string id;        // the machine's address
    std::string nombre;    // its name (see NombreComun), or its first room's when they share too little
    bool generico = false; // (then: its first room's name was too short as well; the page adds «Salas de Monster Hunter»)
    std::string lobby;     // the lobby that lists it
    int gente = 0, nuestros = 0;
    int ping = -1;
    std::vector<Sala> salas;  // its Monster Hunter rooms: this game's with people first
    bool mh = true;        // (171) Monster Hunter rooms; false: the machine's rooms of other 3DS games (a server of their own)
};

// (171, Zax, 6-12-2026: «mete más servidores de 3ds, no solo mh4u o mh») how many of the other games' servers, and of
// each one's rooms, the page is given: the list has hundreds, the page shows the ones with the most people
constexpr std::size_t kOtrosServidores = 40, kOtrasSalas = 12;

// The lobby's Monster Hunter rooms, a server per machine; `pings` by address (-1: no answer), as PingRooms gave them.
// (171) `todas`: the other 3DS games' rooms too, as servers of their own (`mh` false, after Monster Hunter's; a machine
// with rooms of both gives two servers, so Monster Hunter's keeps its name and its counts), the kOtrosServidores with
// the most people and kOtrasSalas rooms of each.
inline std::vector<Servidor> Agrupar(const std::vector<mh4n::rooms::LobbyRoom>& salas, u64 juego, const std::string& lobby,
                                     const std::map<std::string, int>& pings, bool todas = false) {
    std::map<std::string, Servidor> por_maquina;
    std::map<std::string, std::vector<std::string>> nombres;
    for (const auto& r : salas) {
        const bool de_mh = EsDeMonsterHunter(r, juego);
        if ((!de_mh && !todas) || r.address.empty() || r.port == 0) continue;
        const std::string clave_maquina = de_mh ? r.address : r.address + "#3ds";
        Servidor& s = por_maquina[clave_maquina];
        s.id = clave_maquina;
        s.mh = de_mh;
        s.lobby = lobby;
        Sala sala;
        sala.juego = r.game;
        sala.nombre = r.name;
        sala.direccion = r.address;
        sala.puerto = r.port;
        sala.gente = static_cast<int>(r.players.size());
        sala.jugadores = r.players;
        sala.plazas = static_cast<int>(r.max_players);
        sala.nuestros = DeEsteJuego(r, juego);
        sala.clave = r.password;
        sala.compatible = Compatible(r, juego);
        const auto p = pings.find(r.address);
        sala.ping = p == pings.end() ? -1 : p->second;
        s.ping = sala.ping;
        s.gente += sala.gente;
        s.nuestros += sala.nuestros;
        s.salas.push_back(sala);
        nombres[clave_maquina].push_back(r.name);
    }
    std::vector<Servidor> out;
    for (auto& [id, s] : por_maquina) {
        std::stable_sort(s.salas.begin(), s.salas.end(), [](const Sala& a, const Sala& b) {
            if (a.compatible != b.compatible) return a.compatible;
            if (a.nuestros != b.nuestros) return a.nuestros > b.nuestros;
            return a.gente > b.gente;
        });
        s.nombre = NombreComun(nombres[id], &s.generico);
        if (s.generico) {  // (its rooms' names share too little: it goes by its first room's, cleaned)
            bool otra = false;
            const std::string propio = NombreComun({s.salas.front().nombre}, &otra);
            if (!otra) s.nombre = propio, s.generico = false;
        }
        if (!s.mh && s.salas.size() > kOtrasSalas) s.salas.resize(kOtrasSalas);
        out.push_back(std::move(s));
    }
    std::stable_sort(out.begin(), out.end(), [](const Servidor& a, const Servidor& b) {
        if (a.mh != b.mh) return a.mh;
        if (a.nuestros != b.nuestros) return a.nuestros > b.nuestros;
        if (a.gente != b.gente) return a.gente > b.gente;
        if ((a.ping >= 0) != (b.ping >= 0)) return a.ping >= 0;
        return a.ping < b.ping;
    });
    std::size_t otros = 0;
    for (std::size_t i = 0; i < out.size();) {
        if (!out[i].mh && ++otros > kOtrosServidores) out.erase(out.begin() + static_cast<std::ptrdiff_t>(i));
        else ++i;
    }
    return out;
}

// ---- the room to enter by itself ---------------------------------------------------------------------------------

struct Opcion {
    enum Tipo { Lobby, Hub } tipo = Lobby;
    std::string servidor;  // a lobby room's address, or the hub server
    std::string direccion;
    std::uint16_t puerto = 0;
    u64 hub = 0;
    std::string nombre;
    int nuestros = 0, ping = -1;
};

constexpr int kPingMaximo = 350;  // (ms: farther, the game's local play drops players)

inline bool Entra(const Sala& s) { return !s.clave && s.compatible && (s.plazas <= 0 || s.gente < s.plazas) && s.ping >= 0 && s.ping <= kPingMaximo; }

// The rooms to try, in order: those with hunters of this game (most first, then the nearest), then empty ones of this
// game (the nearest first). `hubs`: the port's own rooms on hub servers, already of this game's region.
inline std::vector<Opcion> Elegir(const std::vector<Servidor>& servidores, const std::vector<Opcion>& hubs) {
    std::vector<Opcion> con_gente, vacias;
    for (const Servidor& s : servidores)
        for (const Sala& sala : s.salas) {
            if (!Entra(sala)) continue;
            Opcion o;
            o.servidor = s.id;
            o.direccion = sala.direccion;
            o.puerto = sala.puerto;
            o.nombre = sala.nombre;
            o.nuestros = sala.nuestros;
            o.ping = sala.ping;
            (o.nuestros > 0 ? con_gente : vacias).push_back(o);
        }
    for (const Opcion& h : hubs) {
        if (h.ping > kPingMaximo) continue;
        (h.nuestros > 0 ? con_gente : vacias).push_back(h);
    }
    std::stable_sort(con_gente.begin(), con_gente.end(), [](const Opcion& a, const Opcion& b) {
        if (a.nuestros != b.nuestros) return a.nuestros > b.nuestros;
        return a.ping < b.ping;
    });
    std::stable_sort(vacias.begin(), vacias.end(), [](const Opcion& a, const Opcion& b) { return a.ping < b.ping; });
    con_gente.insert(con_gente.end(), vacias.begin(), vacias.end());
    return con_gente;
}

// A hub server's name on the page: the community's two known by their names, any other by its host
inline std::string NombreDeHub(const std::string& servidor) {
    const std::string t = Minusculas(servidor);
    if (t.find("hunterhubid") != std::string::npos) return "HunterHub";
    if (t.find("mhgurecomp") != std::string::npos) return "MHGU Recomp LDN";
    const std::size_t dos = servidor.find(':');
    return dos == std::string::npos ? servidor : servidor.substr(0, dos);
}

}  // namespace zax_red
