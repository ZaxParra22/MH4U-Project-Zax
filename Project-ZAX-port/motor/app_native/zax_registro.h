// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
// MH4U-Project Zax (Zax, 0.4.73): what the log a player sends says besides each part's own lines (zax_registro.cpp):
// the session's clock, the game's frame intervals minute by minute, log.txt kept small, the variables a test run
// starts with, and the options' files with names and passwords hidden and the network's addresses half masked.
#pragma once

#include <stddef.h>
#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

// The session's clock: started by its first use (zax_main.cpp asks for it first thing)
void zax_reloj_inicio(void);
// "h:mm:ss" since then, in a buffer of the calling thread's (good until its next call)
const char* zax_reloj(void);
// The same into `out`, with no thread-local buffer (for a crash's report)
void zax_reloj_en(char* out, size_t size);

// (0.0.6, Zax: «que no esté presente el seguimiento de recursos o de actividades, que esté apagado en la versión
// pública») The tracking: off unless the app turns it on ([Log] Tracking, written only by a test build). Off: no minute
// lines ([perf], [mem], the frame intervals, the build ids), no frame intervals kept and only warnings and errors in
// log.txt; the memory valve (zax_pace_watch.c) still runs, silently.
void zax_seguimiento_poner(int on);
int zax_seguimiento(void);
// One of the game's frame intervals, as the presenting loop sees it (zax_main.cpp)
void zax_registro_intervalo(uint64_t ns);
// Once a minute (zax_pace_watch.c): «frame intervals p50 33.4, p90 33.6, p99 50.1, the longest 120.3 ms; 2 over 100 ms»
// for the minute just ended ("" without any), and the next minute counts from zero
void zax_registro_minuto(char* out, size_t size);
// Once a minute: log.txt past 32 MB goes back to its first 4 MB, and a line says what was left out
void zax_registro_tope(void);
// The MH4U_ and MH4N_ variables this start has (a test run's launch.txt env=), into the log
void zax_registro_entorno(void);

#ifdef __cplusplus
}

#include <map>
#include <string>

// (135, Zax: «el registro que tenga interruptor… para evitar sobrecargas») The log's detail: off (the default), the
// engine's lines from Warning up, and each part's own summaries; on, every line as before. Either way a line repeated
// within a few seconds is written three times and then counted («N lines like it left out»). Taken at once.
void zax_registro_detalle(bool detallado);

// An options file's values: "Section.Key" -> value (a key before any section: just "Key")
using ZaxIni = std::map<std::string, std::string>;
ZaxIni zax_ini_leer(const std::string& path);
// A text with each IPv4 address as its first two numbers and x.x («192.168.x.x»)
std::string zax_ocultar(const std::string& text);
// [settings] <title>: each Key=value of the file, a few to a line; a name, a password or a key as «(set)»
void zax_registro_ini(const char* title, const std::string& path);
// [settings] h:mm:ss <title> changed: what differs between two readings of it
void zax_registro_cambios(const char* title, const ZaxIni& before, const ZaxIni& after);
#endif
