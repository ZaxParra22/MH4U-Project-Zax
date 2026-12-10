// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
// MH4U-Project Zax (Zax, 0.4.73): the game's options while it runs (zax_opciones.cpp): mh4u.ini, the port's options of
// the game itself (fps, widescreen, the HUD's parts, the screen filters, kick and target...). A change is written to the
// file at once and, when the game can take it while it runs, handed to the game's own thread at its next frame.
#pragma once

#include <string>
#include <vector>

// The user folder (mh4u.ini's), before the game starts
void zax_opciones_iniciar(const std::string& carpeta_usuario);
// `clave = valor` for the game, and kept in mh4u.ini; false for a key the game can't change while it runs (saved: it
// applies at the next start)
bool zax_opcion_poner(const std::string& clave, const std::string& valor);
// The value in mh4u.ini (or `si_no`)
std::string zax_opcion(const std::string& clave, const std::string& si_no = "");
// Keys the game reads only when it starts
bool zax_opcion_al_reiniciar(const std::string& clave);
// (0.2.0-beta 135) A measurement's `clave = valor` for the game while it runs, NOT kept in mh4u.ini (the next start has
// the player's own again); false for a key the game can't change while it runs
bool zax_opcion_solo_ahora(const std::string& clave, const std::string& valor);

// The HUD layout editor's engine side (zax_opciones.cpp): the parts' boxes and offsets now, their hidden ones, those
// the game has drawn here, the map's state, and the parts' places and sizes (live, or kept with `save`)
bool zax_hud_foto(std::vector<float>& datos);
int zax_hud_ocultos();
bool zax_hud_ocultar(int mascara, bool guardar);
int zax_hud_dibujados();
int zax_hud_mapa();
void zax_hud_restaurar(int cambiados);
bool zax_hud_aplicar(const float* posiciones, int cambiados, bool guardar);
