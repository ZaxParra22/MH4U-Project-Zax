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
