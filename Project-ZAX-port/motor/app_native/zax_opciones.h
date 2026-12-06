// MH4U-Project Zax (Zax, 0.4.73): the game's options while it runs (zax_opciones.cpp): mh4u.ini, the port's options of
// the game itself (fps, widescreen, the HUD's parts, the screen filters, kick and target...). A change is written to the
// file at once and, when the game can take it while it runs, handed to the game's own thread at its next frame.
#pragma once

#include <string>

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
