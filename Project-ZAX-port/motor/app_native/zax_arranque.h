// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
// MH4U-Project Zax (0.2.0-beta, Zax: «el arranque en toda cpu de android que se mejore… no priorices un solo móvil»): the
// safe start. A phone whose GPU driver crashed while the game was starting starts the next time with the optional parts
// of the GPU's work turned off, one level more each time it happens again, until the game shows its frames; the level
// that worked stays for that phone until the engine changes (an update tries the normal start again).
//   level 0  the normal start
//   level 1  the device features no path needs turned off (fragment interlock, custom border colours, 8-bit indices,
//            logic ops, geometry shaders, present waits, triangle fans) and the driver's pipeline feedback; one shader
//            or pipeline built at a time and on the renderer's thread; no ubershader; the driver's own pipeline cache
//            neither read nor written (a damaged one is a known way to crash a driver)
//   level 2  level 1, and timeline semaphores off, the screens shared with the app as pixels (no hardware buffers),
//            the renderer on the game's thread, the 3D at most 2x
//   level 3  every optional device capability off and the 3D at the console's resolution
// What decides it: the last start's file (arranque_seguro.txt beside log.txt): a native crash (zax_main.cpp's handler)
// before the game drew its first frames raises the level; three starts in a row that never drew a frame do too (a
// driver that hung); a start that drew them keeps it. Each start says in log.txt which level it took and why.
#pragma once

#include <cstdint>
#include <string>
#include <vector>

// Before the engine starts (after the log is open): the last start's outcome read, the level chosen and its variables
// set (a variable launch.txt set is kept as it is), this start marked as under way. motor: the engine's identity.
void zax_arranque_iniciar(const std::string& carpeta);
// The level this start took (0 the normal one)
int zax_arranque_nivel();
// The engine's arguments of the level (only those not given already)
void zax_arranque_argumentos(std::vector<std::string>& args);
// The most quarters of the console's resolution the level allows (0: no limit of its own)
int zax_arranque_tope_cuartos();
// The game's frames shown so far (the main loop, each new frame): from enough of them on, this start is a good one
void zax_arranque_cuadros(std::uint64_t cuadros);
// A start that ends well without frames of its own (the shaders' preload, done)
void zax_arranque_bien();
// From the native crash handler (async-signal-safe: open, write, close): the crash noted while the start is under way
extern "C" void zax_arranque_caida(int senal);
