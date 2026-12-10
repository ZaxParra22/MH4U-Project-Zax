// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
// MH4U-Project Zax (Zax, 0.4.73): the game's own things the engine settles before it starts (zax_contenido.cpp): which
// game it is (its title, by which its mods and cheats are named) and the port's own cheats, added once to its cheats file.
// The packages and mods are the port's own (Java).
#pragma once

#include <string>

// The title of the game in a game folder, from its exheader.bin (an update's is its base game's): USA 0004000000126300,
// EUR 0004000000126100; the USA one when the folder doesn't say
unsigned long long zax_juego_titulo(const std::string& game_folder);

// The port's own cheats (the APK's assets/cheats/comer_rapido.txt: faster eating and drinking) added, off, to the game's
// cheats file in the user folder; once per folder (a note beside the file), so the ones a player takes out stay out.
// Each [Name] block of `text` the file doesn't have yet is added. Before the game starts (its cheats load then).
void zax_trucos_propios(const std::string& user_dir, unsigned long long title, const std::string& text);
