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
