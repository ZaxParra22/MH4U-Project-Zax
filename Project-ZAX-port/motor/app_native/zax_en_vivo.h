// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
// MH4U-Project Zax (Zax, 0.4.73): the options the game takes while it runs, at once, with no restart (zax_en_vivo.cpp)
#pragma once

// At the start, before the game (zax_main.cpp), as mh4u-app.ini has them: the screens' sampling, the reverb, the
// shadows, PS1 style ([Graphics] Ps1Filter, LowEnd = brick) and the text's outline ([Graphics] TextOutline)
void zax_en_vivo_inicio();
// The volume, 0 to 100, from the game's next frame (its SDL audio device lives while frames come)
void zax_volumen(int percent);
// (171, Zax, 6-12-2026: «que el audio del juego baje a un 50 % cuando se ocupe el chat de voz») the part of that volume
// the game sounds at while someone speaks in the room's voice (100: all of it); zax_voz.cpp moves it
void zax_volumen_voz(int percent_of_it);
// The HLE DSP's reverb sends
void zax_reverb(bool on);
// The native renderer's shadows
void zax_sombras(bool on);
