// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
// MH4U-Project Zax (Zax, 0.4.72): the room's voice, Zax's choice «B: micro abierto» (zax_voz.cpp). The voice of each one
// goes, while it is heard, to the others of the room who also play MH4U-Project Zax, inside the room's own frames; the
// microphone, its permission and the chips over the game are Java's (ZaxVoz.java).
#pragma once

#include <string>

// Each turn of the main loop, on SDL's thread (zax_capa_frame): who is in the voice, the greetings that find the others,
// and the sound of their voices
void zax_voz_frame();
// Someone in the voice speaks now: their name (the line at the top, zax_capa.cpp)
bool zax_voz_talker(std::string* name);
