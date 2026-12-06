// MH4U-Project Zax (Zax): the port's own layer over the game on the phone (zax_capa.cpp). The settings are the port's
// own menu (ZaxRadial, Java); what goes over the game while that menu is closed is here, called from the main loop
// (zax_main.cpp) and drawn
// in the overlay's own frame of Dear ImGui (zax_hunt_overlay.h, zax_hunt::DrawNotes).
#pragma once

#include <string>

// The texts in Spanish? The app's [Interface] Language: es, en, or auto (the phone's language)
bool settings_spanish();

// Each turn of the main loop, on SDL's thread, after the room's events (zax_sala_cuadro): the options that act from
// the start (once), what came to be said, and the chat column's lines in and out (zax_charla.cpp)
void zax_capa_frame();
// Something to draw over the game now: a notice on the line at the top, or the credits (outside a private test build).
// The overlay's frame is made only then.
bool zax_capa_wants_draw();
// In that frame: the line of notices (Zax's «visor C») and the credits
void zax_capa_draw();
// A finger came down on the game's window: the credits close at a tap
void zax_capa_tap();
// Something to say over the game, from any thread: one line, in English and in Spanish, for `seconds`
void zax_capa_notice(const std::string& english, const std::string& spanish, double seconds);
