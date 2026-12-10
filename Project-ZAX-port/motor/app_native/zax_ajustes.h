// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
// MH4U-Project Zax (Zax, 0.4.73): the app's own options, mh4u-app.ini (zax_ajustes.cpp), in the app's folder (the
// external files folder, the one launch.txt is in): what the port decides and the game's mh4u.ini doesn't hold. The
// port's menu (Java) and the engine read and write them. An INI file of [Sections] and `Key = value` lines; when it is
// written again, its comments, its order and the keys this build doesn't know stay as they are. Any thread (one lock).
//
// Some of its keys, as the phone's engine reads them:
//   [Graphics]  RenderScale (a percent of the phone's resolution; 0: the 3DS's), LowEnd (off|on|toaster|brick),
//               AdrenoFix (auto|off), SmoothScale, Sharpness, Shadows, Ps1Filter, TextOutline, FastTopScreen, Upscale,
//               MonsterBars*, FrameGen, SceneTier, EdgeSmooth...
//   [Audio]     Volume (0..100), Reverb
//   [Colour]    Hue (-180..180), Temperature, Tint, Brightness, Contrast, Saturation, Gamma (-100..100)
//   [Display]   TouchScreen, ...
//   [Interface] Language (auto|es|en), PauseInBackground, ...
//   [Network]   Nickname, Address, Password, HostPort, Slots, Notices, ...
#pragma once

#include <string>

#include "zax_color.h"


// The folder of mh4u-app.ini (zax_main.cpp); without it, the app's external files folder. Reads the file.
void zax_ajustes_iniciar(const std::string& folder);
std::string zax_ajustes_ruta();
// Reads the file again (after something else wrote it: the port's menu)
void zax_ajustes_releer();

// A value as the file has it (sections and keys in any case; the last one if a key is there twice), else `fallback`
std::string zax_ajuste(const char* section, const char* key, const std::string& fallback = "");
int zax_ajuste_int(const char* section, const char* key, int fallback);
// on, 1, true, yes, shown: true; off, 0, false, no, hidden: false; anything else: `fallback`
bool zax_ajuste_bool(const char* section, const char* key, bool fallback);
// A value, in memory (zax_ajustes_guardar writes it): where the key was, else at its section's end, else in a new section
void zax_ajuste_poner(const char* section, const char* key, const std::string& value);
void zax_ajuste_poner_int(const char* section, const char* key, int value);
// (0.2.0-beta 133) A key taken out of the file (every line of it), in memory (zax_ajustes_guardar writes it); false if it
// was not there
bool zax_ajuste_quitar(const char* section, const char* key);

// Writes the file (a temporary file renamed over it); false, with *error, when it can't
bool zax_ajustes_guardar(std::string* error = nullptr);
// For a value that changes many times a second (a bar being dragged): in memory at once, the file written once, 0.3 s
// after the last change (1 s after the first at most), by a thread of its own. Always true.
bool zax_ajustes_guardar_pronto();
// What zax_ajustes_guardar_pronto left to write, now (the app goes to the background); nothing if nothing
void zax_ajustes_volcar();

// The 3D resolution. The renderer draws at whole multiples of the 3DS's top screen (400x240, --scale N); the player picks a
// percent of the phone's own lines: at 100 % the multiple that reaches the screen's lines (720: 3x, 1080: 5x, 1440: 6x),
// below it the nearest one, 0 the 3DS's (1x). The window's size is zax_main's, given once.
inline constexpr int kZaxEscalaInicial = 100;
void zax_ventana_tamano(int w, int h);
int zax_escala_veces(int percent);
// What the renderer draws a percent at: the Adreno fix's floor (zax_gpu.h; `adreno_fix`: AdrenoFix is auto) and the
// GPU's own limit taken in
int zax_escala_usada(int percent, bool adreno_fix);
// [Graphics] AdrenoFix: auto (true) unless off
bool zax_adreno_arreglo_pedido();

// [Graphics] LowEnd: the frames before the looks (on), the battery and the heat before everything (toaster), and brick:
// toaster's, with the 3D textures at a sixteenth of their size and the top screen's pixels sharp
enum { ZAX_GAMA_NORMAL, ZAX_GAMA_BAJA, ZAX_GAMA_TOSTADORA, ZAX_GAMA_LADRILLO };
// LowEnd's text (off|on|toaster|brick, or an older file's 0/1/true/false) as ZAX_GAMA_*
int zax_gama(const std::string& text);

// [Colour]: the player's colour (zax_color.h), each 0 when the file doesn't have it, each within its range
void zax_ajustes_color(ZaxColor* out);
