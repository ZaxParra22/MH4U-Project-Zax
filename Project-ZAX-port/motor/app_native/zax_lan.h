// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
// MH4U-Project Zax (Zax, 0.4.73): rooms on the same Wi-Fi without typing an address (zax_lan.cpp). A room this phone
// hosts answers the searches on UDP port kZaxLanPuerto, and the network menu's search asks the whole network. The
// packets are those of the MH4R search (version 1), which the other MH4U apps for Android and PC use too, so their
// players find our rooms and we find theirs.
//
// The search sends a probe every half second for a second and a half, to 255.255.255.255, to each network's own
// broadcast address (255.255.255.255 follows the default route, which on a phone can be mobile data) and to this phone
// itself: a sleeping phone's Wi-Fi hears broadcasts only at the router's next beacon, so once isn't enough. Android
// drops broadcasts unless the app holds a Wi-Fi multicast lock (ZaxJuego.buscandoEnLan): held while a search runs and
// while this phone hosts a room.
#pragma once

#include <cstdint>
#include <string>
#include <vector>

inline constexpr std::uint16_t kZaxLanPuerto = 24871;  // (beside the rooms' 24872)

struct ZaxSalaLan {
    std::string direccion;  // where its answer came from (IPv4)
    std::uint16_t puerto = 0;
    std::string nombre;
    int cazadores = 0, plazas = 0;
    bool clave = false;     // it has a password
    bool propia = false;    // this phone's
};

struct ZaxBusquedaLan {
    bool buscando = false, hecha = false;
    bool sin_red = false;   // no network to search (no Wi-Fi, no hotspot)
    std::vector<ZaxSalaLan> salas;
};

// Each turn of the main loop: the answers start and stop with the room this phone hosts, and the multicast lock is held
// while anything needs it
void zax_lan_cuadro();
// The room hosted here has a password (the room itself doesn't say)
void zax_lan_con_clave(bool clave);
void zax_lan_buscar();
ZaxBusquedaLan zax_lan_resultado();
