// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
// MH4U-Project Zax 135: Red (zax_red.cpp), as Zax approved it on 1-12-2026 (docs/propuestas/2026-12-01-red-*.jpg): the
// network's switch, its servers with their people and ping (public lobbies of Azahar's rooms, the port's hub servers,
// the Wi-Fi), «Jugar en línea» (the best room by itself) and the line the indicator over the game shows.
//
// SDL's thread (the main loop's), but for the JNI, which goes through a lock; the servers are asked on a thread of its own.
#pragma once

#include <string>

// Each turn of the main loop (zax_sala_cuadro): «Jugar en línea», entering by itself, the network's switch
void zax_red_cuadro();
// The network is on (its switch: Network/Online)
bool zax_red_encendida();
// The network page is open: the servers are asked while it shows
void zax_red_observar(bool abierta);
// What the page asked (ZaxNetworkPanel.submit, ops 6 and up); false for one this file doesn't take
bool zax_red_pedido(int que, int numero, const std::string& texto, const std::string& nick);
// What the page shows of the network (its servers, the search), as JSON members: ,"online":…,"servers":[…]
std::string zax_red_json();
// The room's chat lines go to the button's bubble, not to the notices (Network/ChatButton)
bool zax_red_boton_charla();
// The indicator over the game: «on|in a room|members|slots|ping» (ZaxDeviceSettings on the phone, the time's block on PC)
std::string zax_red_indicador();
