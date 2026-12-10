// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
// MH4U-Project Zax (Zax, 0.4.73): the room (zax_sala.cpp): joining, hosting and leaving Azahar's multiplayer rooms
// (mh4n/rooms.h) from the port's network menu (ZaxNetworkPanel.java), the room's events as lines for the chat column
// and the notices, rooms on the same Wi-Fi (zax_lan.h), and the game's clock kept together with the room's (net sync,
// the PC port's packets: zax_room_sync.h). The game's own local play reaches the room through the runtime's
// local-wireless service by itself: nothing is handed to the game.
//
// SDL's thread only (the main loop's), but for the JNI the menu calls, which goes through a lock.
#pragma once

#include <string>
#include <vector>

#include "mh4n/clock.h"

// Something the room said, or this phone did in it
struct ZaxSalaLinea {
    enum Tipo { Charla, Mia, Entro, Salio, Sacado, Vetado, Fallo, EntreYo, SaliYo } tipo = Charla;
    std::string nick, texto;  // who; what they said (Charla, Mia), or the room's name (EntreYo)
    unsigned serie = 0;       // one more with each line
};

// (137, Zax's online: friends' requests and messages) A line the port's players send each other through the room's chat,
// marked by its start (U+2063 "zx:"): the chat column, its button and the notices leave it out; Amigos reads it.
inline bool zax_sala_linea_oculta(const std::string& t) { return t.rfind("\xE2\x81\xA3zx:", 0) == 0; }

// The last 60 lines, as the last turn of the loop left them
const std::vector<ZaxSalaLinea>& zax_sala_lineas();
// A chat line to the room (kept as this phone's): false outside a room
bool zax_sala_decir(const std::string& texto);

// The game's clock for the net sync (zax_main.cpp); nullptr when the game stops
void zax_sala_reloj(mh4n::GameClock* reloj);
// Each turn of the main loop: what the menu asked, the net sync, the LAN answers and the room's events
void zax_sala_cuadro();

// (PC, and the phone's JNI through them) The network page: open or closed; what it shows (JSON, "" while a request is
// being done); what it asks (ZaxNetworkPanel.submit's ops), false when another is still being done or the page is closed
void zax_sala_observar(bool abierto);
std::string zax_sala_estado();
bool zax_sala_pedir(int que, int plazas, const std::string& direccion, const std::string& nick, const std::string& clave,
                    const std::string& puerto);
