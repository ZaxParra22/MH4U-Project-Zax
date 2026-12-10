// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
// MH4U-Project Zax (Zax, 0.4.73): the Vulkan driver the game runs on (zax_driver.cpp): the phone's own, or one the
// player installed (Turnip for an Adreno, PanVK for a Mali...), at the player's own risk, opened through libadrenotools'
// loader (third_party/libadrenotools). A chosen driver that doesn't work never leaves the game unable to start: before
// it is opened a trial file is written, and it goes once the game has shown frames drawn with it; a start that finds it
// still there knows the last one never got that far, and the phone's driver comes back. So does a driver that can't be
// opened, or one that opened the phone's own in its place.
//
// Its files, files/gpu_drivers/ (the layout every earlier version of the app used, so a choice made there still holds):
//   <folder>/driver.txt  its name, its library and a description, a line each, and the library beside it
//   selected             the folder chosen and its library, a line each
//   trial                the folder being tried (see above)
//   failed               the name of the one that didn't work (the notice says it once, then it goes)
#pragma once

#include <string>

// zax_main.cpp, before the game starts: reads the choice and gives the renderer its hooks
void zax_driver_iniciar();

// The game's GPU device is made: what runs is known
bool zax_driver_listo();
// A driver of the player's is chosen for this start (and hasn't been given up)
bool zax_driver_propio();
// The player's driver that didn't work, at this start or the last one (its name); "" when none
std::string zax_driver_fallido();
// The player was told (zax_capa.cpp): not again at the next start
void zax_driver_fallo_visto();
// Every frame (zax_capa.cpp): the trial ends once the game has shown enough frames drawn with the player's driver
void zax_driver_cuadro();
