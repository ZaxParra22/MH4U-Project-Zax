// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
// MH4U-Project Zax (Zax, 0.4.73): the phone's GPU as the system's Vulkan driver reports it (zax_gpu.cpp), asked once,
// the first time something needs it, from an instance of our own made and destroyed for that (the game makes its own
// later): its name, its Vulkan version and the largest image it allows. What the engine decides from that is here too:
// the most times the 3DS's resolution it can draw at, and whether the bands of the older Adreno drivers below 720 lines
// call for 3x at least.
//
// A test run stands in for the phone with launch.txt's env=: MH4U_GPU_NAME ('_' for a space: "Adreno_(TM)_619"),
// MH4U_GPU_API ("1.1.87") and MH4U_GPU_MAX_IMAGE (a number).
#pragma once

#include <cstdint>
#include <string>

std::string zax_gpu_nombre();     // "" when no Vulkan device could be asked
uint32_t zax_gpu_api();           // VK_MAKE_API_VERSION's number, 0 when none
uint32_t zax_gpu_imagen_max();    // the largest side of a 2D image and of a framebuffer, 0 when none

// The most times the 3DS's resolution this GPU can draw at; 0: no limit known. The renderer's targets are up to 1024 of
// the 3DS's rows times it (the top screen's, 256x1024): a GPU whose images stop at 4096 (an old PowerVR Rogue: GE8320,
// GM9446) gets 4, where 5x left every frame failing out of device memory, a black screen with sound.
int zax_gpu_escala_max();

// The Adreno fix: an Adreno on a system driver older than Vulkan 1.1.128, and the Adreno 619 on any 1.1 one, draw
// coloured streaks over the 3D picture below 3x (seen by players; the 610s on 1.1.128 don't, and keep their 1x).
// Never with a driver of the player's own for this start (zax_driver.h): what was seen is the system's.
bool zax_adreno_bandas();
// The --scale for `veces` (the 3D resolution's): at least 3 where zax_adreno_bandas() and `pedido` (AdrenoFix auto)
int zax_adreno_escala(int veces, bool pedido);

// (0.0.6, Zax: «con todas las GPU haz la corrección, sea de MediaTek, T606… con todos») The highest of the app's eight
// quality levels (0 Mínimo … 7 Máximo) this GPU holds, by its family and model: Adreno, Mali (MediaTek, Unisoc, Exynos,
// Kirin), Immortalis, PowerVR, Xclipse, Maleoon. The largest image (zax_gpu_escala_max) says nothing of a GPU's power:
// a Mali-G57 MP1 allows the images a Mali-G710 does. 7: no cap known (another GPU, or none answered).
int zax_gpu_nivel_tope();

