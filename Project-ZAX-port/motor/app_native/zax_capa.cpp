// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
// MH4U-Project Zax (Zax): the layer over the game on Android, the port's own (zax_capa.h). The settings are the port's
// own menu (ZaxRadial, Java); what goes over the game while it is closed is done here: the notices (the GPU driver, the
// screens' slower path, the room), the chat column's lines (zax_charla.cpp) and, outside a private test build, the
// credits that the additional terms of khorne-hub (GPL-3.0 section 7, for his changes to the runtime, mh4n) ask for.
//
// (0.4.66) Also a fix: the old settings panel set the screens' colour, PS1 style, adaptive scaling and fast scaling every
// frame from the options it read at the start, so a change made in the port's menu (Brillo, Contraste, Saturación) was
// put back at the next frame. Here they are set once at the start, and the menu's changes stay (zax_radial_settings.h).
//
// (0.4.71) A fix of ours: until now this layer was called the way the old panel was, from the old interface over
// the game, which the phone never starts (scripts/zax_vivo.py), so neither the notices nor the chat column's
// lines (0.4.68) ever came. Now the main loop calls it (zax_capa_frame) and it draws in the overlay's own frame.
#ifdef __ANDROID__

#include <SDL3/SDL.h>
#include <jni.h>
#include <strings.h>

#include <algorithm>
#include <atomic>
#include <cfloat>
#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <mutex>
#include <string>
#include <vector>

#include "zax_ajustes.h"
#include "zax_opciones.h"
#include "zax_driver.h"
#include "imgui.h"
#include "zax_red.h"
#include "zax_sala.h"
#include "zax_pantallas.h"
#include "zax_capa.h"
#include "zax_fps.h"
#include "zax_version.h"
#include "zax_voz.h"

extern "C" volatile uint64_t g_zax_cuadros;  // (zax_main.cpp: the game's frames shown)
void zax_charla_frame();  // (zax_charla.cpp)
bool zax_charla_open();

namespace {

// ---- the language ---------------------------------------------------------------------------------------------------

// The phone's first language, asked once (and once only, whichever thread asks first)
bool phone_is_spanish() {
    static const bool espanol = [] {
        int cuantos = 0;
        SDL_Locale** idiomas = SDL_GetPreferredLocales(&cuantos);
        const char* primero = idiomas != nullptr && cuantos > 0 ? idiomas[0]->language : nullptr;
        const bool es = primero != nullptr && SDL_strncasecmp(primero, "es", 2) == 0;
        SDL_free(idiomas);
        return es;
    }();
    return espanol;
}

const char* say(const char* english, const char* spanish) { return settings_spanish() ? spanish : english; }

std::string format(const char* pattern, const std::string& value) {
    char text[512];
    std::snprintf(text, sizeof text, pattern, value.c_str());
    return text;
}

// ---- the colours of the port's menus (ZaxRadial: ivory on black, sage for what is said around it) -------------------

constexpr ImU32 kIvory = IM_COL32(0xff, 0xf8, 0xdf, 0xff);
constexpr ImU32 kSage = IM_COL32(0xe1, 0xe0, 0xb9, 0xff);
constexpr ImU32 kAmber = IM_COL32(0xf1, 0xcf, 0x72, 0xff);
constexpr ImU32 kGreen = IM_COL32(0x9f, 0xe3, 0xb1, 0xff);

ImU32 faded(ImU32 colour, float a) {
    const unsigned alpha = (unsigned)std::lround(((colour >> IM_COL32_A_SHIFT) & 0xff) * std::clamp(a, 0.f, 1.f));
    return (colour & ~IM_COL32_A_MASK) | (alpha << IM_COL32_A_SHIFT);
}

// zax_capa_notice's, handed to the SDL thread (any thread may ask)
std::mutex g_notice_lock;
std::string g_notice_en, g_notice_es;
double g_notice_seconds = 8;

// ---- the notices over the game: Zax's «visor C» ------------------------------------------------------------------------
// One line across the top, as the menu's description bar: an icon by the kind of notice, who said it in ivory, the text in
// sage, and at the right «+2» when more wait their turn. One at a time, each for its seconds, then the next. Where the
// FPS counter (ZaxPerf.java, a view over the game) stands on the line, the line starts after it.
enum class Mark { Info, Warn, Joined, Left, Chat, Voice };
struct Notice {
    std::string who, text;
    Mark mark = Mark::Info;
    double seconds = 6;
};
std::vector<Notice> g_queue;     // (the SDL thread's: the first one shows)
double g_shown_since = -1;       // (when the first one came up; -1: not yet)
std::atomic<float> g_meter_l{-1}, g_meter_t{-1}, g_meter_r{-1}, g_meter_b{-1};  // (the counter's, fractions; -1: none)

void push(Notice n) {
    if (n.text.empty()) return;
    if (g_queue.size() >= 12) g_queue.erase(g_queue.begin() + 1);  // (a flood: the oldest waiting goes)
    g_queue.push_back(std::move(n));
}

// The kind's mark at the line's left: lines as the menu's icons (ivory or sage, amber for a warning)
void icon(ImDrawList* dl, Mark m, ImVec2 c, float r, ImU32 ink) {
    const float t = std::max(1.5f, r * .2f);
    switch (m) {
    case Mark::Warn: {  // (a triangle with its stroke)
        dl->AddTriangle(ImVec2(c.x, c.y - r), ImVec2(c.x + r * .95f, c.y + r * .75f), ImVec2(c.x - r * .95f, c.y + r * .75f), ink, t);
        dl->AddLine(ImVec2(c.x, c.y - r * .35f), ImVec2(c.x, c.y + r * .2f), ink, t);
        dl->AddCircleFilled(ImVec2(c.x, c.y + r * .48f), t * .6f, ink);
        break;
    }
    case Mark::Joined:
    case Mark::Left: {  // (a hunter with a plus or a minus)
        const ImVec2 h(c.x - r * .3f, c.y - r * .45f);
        dl->AddCircle(h, r * .32f, ink, 0, t);
        dl->PathArcTo(ImVec2(h.x, c.y + r * .75f), r * .62f, 3.14159f * 1.05f, 3.14159f * 1.95f);
        dl->PathStroke(ink, t);
        const ImVec2 p(c.x + r * .62f, c.y - r * .1f);
        dl->AddLine(ImVec2(p.x - r * .3f, p.y), ImVec2(p.x + r * .3f, p.y), ink, t);
        if (m == Mark::Joined) dl->AddLine(ImVec2(p.x, p.y - r * .3f), ImVec2(p.x, p.y + r * .3f), ink, t);
        break;
    }
    case Mark::Voice: {  // (0.4.72: the voice's waves, moving while it is heard)
        const double now = SDL_GetTicks() / 1000.0;
        for (int i = 0; i < 5; ++i) {
            const float h = r * (.35f + .65f * (float)std::fabs(std::sin(now * 7.0 + i * 1.3))) * (i == 2 ? 1.f : i == 1 || i == 3 ? .8f : .55f);
            const float x = c.x + (i - 2) * r * .42f;
            dl->AddLine(ImVec2(x, c.y - h), ImVec2(x, c.y + h), ink, t * 1.1f);
        }
        break;
    }
    case Mark::Chat: {  // (a speech bubble)
        dl->AddRect(ImVec2(c.x - r, c.y - r * .72f), ImVec2(c.x + r, c.y + r * .45f), ink, r * .35f, t);
        dl->AddTriangleFilled(ImVec2(c.x - r * .5f, c.y + r * .4f), ImVec2(c.x - r * .1f, c.y + r * .4f), ImVec2(c.x - r * .55f, c.y + r * .85f), ink);
        break;
    }
    default:  // (a ring with its dot: something to know)
        dl->AddCircle(c, r * .85f, ink, 0, t);
        dl->AddCircleFilled(ImVec2(c.x, c.y - r * .35f), t * .6f, ink);
        dl->AddLine(ImVec2(c.x, c.y - r * .05f), ImVec2(c.x, c.y + r * .45f), ink, t);
    }
}

// The line's geometry: the strip at the top, after the FPS counter where it stands on it (false: no room for it)
bool line_box(float f, float* x0, float* x1, float* y0, float* y1) {
    ImGuiViewport* vp = ImGui::GetMainViewport();
    const float W = vp->Size.x, H = vp->Size.y, h = f * 1.75f;
    *x0 = vp->Pos.x + W * .012f, *x1 = vp->Pos.x + W * .988f;
    *y0 = vp->Pos.y + H * .012f, *y1 = *y0 + h;
    const float ml = g_meter_l.load(), mt = g_meter_t.load(), mr = g_meter_r.load(), mb = g_meter_b.load();
    if (ml >= 0 && mt * H < *y1 && mb * H > *y0) {
        if (ml * W < W * .5f) *x0 = std::max(*x0, vp->Pos.x + mr * W + f * .4f);
        else *x1 = std::min(*x1, vp->Pos.x + ml * W - f * .4f);
    }
    return *x1 - *x0 >= W * .25f;
}

// (0.4.72) Who speaks in the room's voice, live, while no notice waits: the waves, the name in ivory, «está hablando»
void draw_voice(const std::string& who) {
    ImGuiViewport* vp = ImGui::GetMainViewport();
    ImDrawList* dl = ImGui::GetForegroundDrawList();
    ImFont* font = ImGui::GetFont();
    const float f = std::max(12.f, std::floor(.032f * vp->Size.y));
    float x0, x1, y0, y1;
    if (!line_box(f, &x0, &x1, &y0, &y1)) return;
    dl->AddRectFilled(ImVec2(x0, y0), ImVec2(x1, y1), IM_COL32(0, 0, 0, 0xa6), f * .22f);
    const float r = f * .42f;
    icon(dl, Mark::Voice, ImVec2(x0 + f * .55f + r, (y0 + y1) * .5f), r, kGreen);
    float x = x0 + f * .55f + r * 2 + f * .45f;
    const float ty = (y0 + y1) * .5f - f * .55f;
    dl->PushClipRect(ImVec2(x0, y0), ImVec2(x1, y1), true);
    dl->AddText(font, f, ImVec2(x + .6f, ty), kIvory, who.c_str());
    dl->AddText(font, f, ImVec2(x, ty), kIvory, who.c_str());
    x += font->CalcTextSizeA(f, FLT_MAX, 0, who.c_str()).x + f * .35f;
    dl->AddText(font, f, ImVec2(x, ty), kSage, say("is talking", "está hablando"));
    dl->PopClipRect();
}

void draw_line() {
    if (g_zax_cuadros < 30) return;  // (until the game shows its first frames)
    std::string speaker;
    if (g_queue.empty() && zax_voz_talker(&speaker)) {  // (0.4.72: someone speaks in the room's voice, zax_voz.h)
        draw_voice(speaker);
        return;
    }
    if (g_queue.empty()) return;
    const double now = SDL_GetTicks() / 1000.0;
    if (g_shown_since < 0) g_shown_since = now;
    Notice& n = g_queue.front();
    // (with others waiting, each gives way sooner, but stays at least three seconds)
    const double total = g_queue.size() > 1 ? std::max(3.0, std::min(n.seconds, 4.5)) : n.seconds;
    const double shown = now - g_shown_since;
    if (shown > total) {
        g_queue.erase(g_queue.begin());
        g_shown_since = g_queue.empty() ? -1 : now;
        return;
    }
    const float a = (float)std::clamp(std::min(shown / .2, (total - shown) / .45), 0.0, 1.0);
    ImDrawList* dl = ImGui::GetForegroundDrawList();
    ImFont* font = ImGui::GetFont();
    const float f = std::max(12.f, std::floor(.032f * ImGui::GetMainViewport()->Size.y));
    float x0, x1, y0, y1;
    if (!line_box(f, &x0, &x1, &y0, &y1)) return;  // (the FPS counter where it stands on the line: the line starts after it)
    dl->AddRectFilled(ImVec2(x0, y0), ImVec2(x1, y1), faded(IM_COL32(0, 0, 0, 0xa6), a), f * .22f);
    const ImU32 mark_ink = n.mark == Mark::Warn ? kAmber : n.mark == Mark::Joined ? kGreen : kSage;
    const float r = f * .42f;
    icon(dl, n.mark, ImVec2(x0 + f * .55f + r, (y0 + y1) * .5f), r, faded(mark_ink, a));
    float x = x0 + f * .55f + r * 2 + f * .45f;
    const float ty = (y0 + y1) * .5f - f * .55f;
    std::string more;
    if (g_queue.size() > 1) more = "+" + std::to_string(g_queue.size() - 1);
    const float more_w = more.empty() ? 0 : font->CalcTextSizeA(f, FLT_MAX, 0, more.c_str()).x + f * .7f;
    dl->PushClipRect(ImVec2(x0, y0), ImVec2(x1 - more_w, y1), true);
    if (!n.who.empty()) {
        dl->AddText(font, f, ImVec2(x + .6f, ty), faded(kIvory, a), n.who.c_str());  // (its name a little heavier)
        dl->AddText(font, f, ImVec2(x, ty), faded(kIvory, a), n.who.c_str());
        x += font->CalcTextSizeA(f, FLT_MAX, 0, n.who.c_str()).x + f * .35f;
    }
    dl->AddText(font, f, ImVec2(x, ty), faded(kSage, a), n.text.c_str());
    dl->PopClipRect();
    if (!more.empty()) {
        const float mx = x1 - more_w + f * .2f;
        dl->AddText(font, f, ImVec2(mx + .6f, ty), faded(kIvory, a), more.c_str());
        dl->AddText(font, f, ImVec2(mx, ty), faded(kIvory, a), more.c_str());
    }
}

// What the engine asked to say (zax_capa_notice), as it comes
void engine_notice(const std::string& english, const std::string& spanish, double seconds) {
    push(Notice{"", settings_spanish() ? spanish : english, Mark::Warn, seconds});
}

// A GPU driver of the player's that did not work at this start: said once, and not again at the next start
void driver_failed() {
    static bool done = false;
    if (done) return;
    if (!zax_driver_listo()) return;  // (the game's GPU device is not made yet: asked again at the next turn)
    done = true;                      // (0.4.71: then once, failed or not; it was asked at every turn of the loop)
    const std::string failed = zax_driver_fallido();
    if (failed.empty()) return;
    push(Notice{"", format(say("GPU driver: %s did not work; the phone's own is in use.",
                               "Driver de GPU: %s no funcionó; se usa el del teléfono."), failed), Mark::Warn, 8});
    zax_driver_fallo_visto();
}

// The screens' slower path when a GPU's driver runs out of memory maps (zax_pantallas.cpp): why the frames dropped
void memory_maps_notice() {
    if (!zax_pantallas_aviso_mapas()) return;
    engine_notice(
        "The phone's GPU driver was about to run out of memory mappings. The screens switched to a slower way to keep the "
        "game open: a few frames less until the next start.",
        "Al driver de la GPU del teléfono casi no le quedaban mapas de memoria. Las pantallas pasaron a un camino más "
        "lento para que el juego siga abierto: algunos cuadros menos hasta el próximo inicio.",
        12);
}

// The room's events while playing (zax_sala.h): each one as it comes, someone's chat line too unless the chat column is
// open (zax_charla.cpp: then they are its)
std::string room_line(const ZaxSalaLinea& l) {
    switch (l.tipo) {
    case ZaxSalaLinea::Entro: return say("joined the room.", "entró a la sala.");
    case ZaxSalaLinea::Salio: return say("left the room.", "salió de la sala.");
    case ZaxSalaLinea::Sacado: return say("was removed from the room.", "fue sacado de la sala.");
    case ZaxSalaLinea::Vetado: return say("can't come back to the room.", "ya no puede volver a la sala.");
    case ZaxSalaLinea::Fallo: return say("Couldn't get into the room.", "No se pudo entrar a la sala.");
    case ZaxSalaLinea::EntreYo:
        return l.texto.empty() ? say("You're in the room.", "Estás en la sala.") : format(say("You're in %s.", "Estás en %s."), l.texto);
    case ZaxSalaLinea::SaliYo: return say("You're out of the room.", "Ya no estás en la sala.");
    default: return l.texto;
    }
}
Mark room_mark(const ZaxSalaLinea& l) {
    switch (l.tipo) {
    case ZaxSalaLinea::Entro: case ZaxSalaLinea::EntreYo: return Mark::Joined;
    case ZaxSalaLinea::Salio: case ZaxSalaLinea::SaliYo: return Mark::Left;
    case ZaxSalaLinea::Fallo: case ZaxSalaLinea::Sacado: case ZaxSalaLinea::Vetado: return Mark::Warn;
    case ZaxSalaLinea::Charla: return Mark::Chat;
    default: return Mark::Info;
    }
}
unsigned g_seen_line = 0;

void room_lines() {
    const std::vector<ZaxSalaLinea>& lines = zax_sala_lineas();
    if (lines.empty() || lines.back().serie <= g_seen_line) return;  // (nothing new: most turns of the loop)
    const bool notices = zax_ajuste_bool("Network", "Notices", true);
    for (const ZaxSalaLinea& l : lines) {
        if (l.serie <= g_seen_line) continue;
        g_seen_line = l.serie;
        // (135) with the chat's button over the game, its bubble shows the room's lines (ZaxChatBoton.java)
        if (!notices || l.tipo == ZaxSalaLinea::Mia || (l.tipo == ZaxSalaLinea::Charla && (zax_charla_open() || zax_red_boton_charla())))
            continue;
        if (l.tipo == ZaxSalaLinea::Charla && zax_sala_linea_oculta(l.texto)) continue;  // (137: a friend's request or message)
        const bool named = l.tipo == ZaxSalaLinea::Charla || l.tipo == ZaxSalaLinea::Entro || l.tipo == ZaxSalaLinea::Salio ||
                           l.tipo == ZaxSalaLinea::Sacado || l.tipo == ZaxSalaLinea::Vetado;
        push(Notice{named ? l.nick : "", room_line(l), room_mark(l), l.tipo == ZaxSalaLinea::Charla ? 7.0 : 5.0});
    }
}

// ---- the credits (any build but a private test: khorne-hub's additional terms ask for these lines, as they are) ------
#ifndef ZAX_PRIVATE_TEST
// (khorne-hub's app, MH4U for Android, its name and version as its own credits give them: they stay as they are)
#define ZAX_BASE_NOMBRE "MH4U for Android"
#define ZAX_BASE_VERSION "1.0.2"
float fade_of(double shown, double total, double fade = .6) {
    return (float)std::clamp(std::min(shown / .25, (total - shown) / fade), 0.0, 1.0);
}
double g_credits_at = -1, g_credits_until = 8;
std::atomic<bool> g_credits_tap{false};

// The credits are on the screen, or due: from the game's first frames, eight seconds, less at a tap
bool credits_showing() {
    if (g_credits_at < 0) return g_zax_cuadros >= 30;
    return SDL_GetTicks() / 1000.0 - g_credits_at <= g_credits_until;
}

void credits() {
    const double now = SDL_GetTicks() / 1000.0;
    if (g_credits_at < 0) g_credits_at = now;
    const double t = now - g_credits_at;
    if (g_credits_tap.exchange(false) && t > .4 && t < g_credits_until - .25) g_credits_until = t + .25;  // (a tap closes them)
    if (t > g_credits_until) return;
    const float a = fade_of(t, g_credits_until, g_credits_until < 8 ? .25 : .9);
    const bool es = settings_spanish();
    const std::string lines[] = {
        std::string(ZAX_APP_NAME " " ZAX_APP_VERSION "  \xC2\xB7  ") +
            (es ? "versi\xC3\xB3n modificada por " ZAX_AUTHOR " (no es la oficial)" : "modified version by " ZAX_AUTHOR " (not the official one)"),
        std::string(es ? "Versi\xC3\xB3n " : "Version ") + ZAX_BASE_VERSION "  \xC2\xB7  " + (es ? "por" : "by") + " khorne-hub",
        es ? "Gratis y de c\xC3\xB3" "digo abierto (GPL-3.0)" : "Free and open source (GPL-3.0)",
        std::string(es ? "Descarga oficial:" : "Official download:") + " github.com/khorne-hub/4u-native",
        es ? "Basado en MH4UltimateDC de CompaLarios18" : "Based on MH4UltimateDC by CompaLarios18",
        es ? "Solo los links que da khorne-hub son oficiales." : "Only the links khorne-hub gives are official.",
        es ? "\xC2\xBFLa bajaste de otro lado, pagaste o tiene publicidad? No es la oficial."
           : "Got it elsewhere, paid for it or it has ads? It is not the official one.",
    };
    ImGuiViewport* vp = ImGui::GetMainViewport();
    ImDrawList* dl = ImGui::GetForegroundDrawList();
    ImFont* font = ImGui::GetFont();
    const float H = vp->Size.y, f = std::max(12.f, std::floor(.036f * H)), pad = f;
    float w = font->CalcTextSizeA(f * 1.3f, FLT_MAX, 0, ZAX_BASE_NOMBRE).x;
    for (const std::string& l : lines) w = std::max(w, font->CalcTextSizeA(f, FLT_MAX, 0, l.c_str()).x);
    w += pad * 2;
    const float h = f * 1.3f + f * 1.35f * 7 + pad * 2.4f;
    const ImVec2 p0(vp->Pos.x + (vp->Size.x - w) * .5f, vp->Pos.y + (H - h) * .5f), p1(p0.x + w, p0.y + h);
    dl->AddRectFilled(p0, p1, faded(IM_COL32(0x0b, 0x0c, 0x0a, 0xf0), a), f * .6f);
    float y = p0.y + pad;
    dl->AddText(font, f * 1.3f, ImVec2(p0.x + pad, y), faded(kIvory, a), ZAX_BASE_NOMBRE);
    y += f * 1.3f + f * .5f;
    for (int i = 0; i < 7; i++, y += f * 1.35f)
        dl->AddText(font, f, ImVec2(p0.x + pad, y), faded(i < 5 ? (i == 0 ? kIvory : kSage) : kAmber, a), lines[i].c_str());
}
#endif

// ---- the options that act from the start (the port's menu changes them as they change: zax_radial_settings.h) ---------
// (0.4.71) The FPS limit as the frames' pacing and the frame generation take it (zax_fps_cap): the game's option «fps» as
// the menu's Límite de FPS keeps it, 0 the game's own 30 and «Sin límite» the screen's own rate. (Until now it was set
// only here, and here was never called: they always took 30, whatever the limit.) The adaptive scaling is set at the
// start by zax_main.cpp, as the menu's «Escalado adaptativo» leaves it.
void start() {
    const int limit = std::atoi(zax_opcion("fps", "0").c_str());
    zax_fps_set(true, zax_fps_limit_cap(limit), settings_spanish());
    // (0.2.0-beta 135) on as it comes: the same picture for less of the GPU (zax_pantallas.cpp's DibujarDestino)
    zax_pantallas_rapida(zax_ajuste_bool("Graphics", "FastTopScreen", true));
    std::fprintf(stderr, "[Info] App: the layer over the game is the port's own (zax_capa.cpp), FPS limit %d\n", limit);
}

}  // namespace

bool settings_spanish() {
    const std::string language = zax_ajuste("Interface", "Language", "auto");
    if (!strcasecmp(language.c_str(), "es")) return true;
    if (!strcasecmp(language.c_str(), "en")) return false;
    return phone_is_spanish();
}

void zax_capa_frame() {
    static bool started = false;
    if (!started) {
        started = true;
        start();
    }
    zax_charla_frame();  // (the chat column's lines and what it sent: zax_charla.cpp; the room's events came just before)
    zax_voz_frame();     // (0.4.72: the room's voice, zax_voz.h)
    memory_maps_notice();
    driver_failed();
    zax_driver_cuadro();  // (0.4.73: a driver of the player's on trial is trusted once frames are shown with it)
    room_lines();
    std::lock_guard<std::mutex> l(g_notice_lock);
    if (!g_notice_en.empty() || !g_notice_es.empty()) {  // (zax_capa_notice, from any thread)
        engine_notice(g_notice_en, g_notice_es, g_notice_seconds);
        g_notice_en.clear(), g_notice_es.clear();
    }
}

bool zax_capa_wants_draw() {
#ifndef ZAX_PRIVATE_TEST
    if (credits_showing()) return true;
#endif
    return g_zax_cuadros >= 30 && (!g_queue.empty() || zax_voz_talker(nullptr));
}

void zax_capa_draw() {
    draw_line();
#ifndef ZAX_PRIVATE_TEST
    credits();
#endif
}

void zax_capa_tap() {
#ifndef ZAX_PRIVATE_TEST
    g_credits_tap = true;
#endif
}

void zax_capa_notice(const std::string& english, const std::string& spanish, double seconds) {
    std::lock_guard<std::mutex> l(g_notice_lock);
    g_notice_en = english, g_notice_es = spanish;
    g_notice_seconds = seconds;
}

// (0.4.68) The FPS counter's place (ZaxPerf.java, a view over the game), as fractions of the screen, so the line of the
// notices starts after it where it stands on it; visible false: no counter
extern "C" JNIEXPORT void JNICALL Java_com_mh4u_projectzax_ZaxPerf_nativeMeterArea(JNIEnv*, jclass, jfloat l, jfloat t, jfloat r,
                                                                             jfloat b, jboolean visible) {
    if (!visible) l = t = r = b = -1;
    g_meter_l = l, g_meter_t = t, g_meter_r = r, g_meter_b = b;
}

#endif  // __ANDROID__

// (135, after a Samsung's log; 137, Zax: «que el sistema no frene nada»: nothing on the screen, nothing changed) The
// system holds the processor far under its clock and the game falls short of its limit: a line in the log, nothing else
// (zax_pace_watch.c: two minutes running)
extern "C" void zax_aviso_cpu_limitada(double share, double fps, double limit) {
    std::fprintf(stderr, "[perf] the system holds the CPU at %.0f %% of its clock; %.1f FPS of %.0f\n", share * 100, fps, limit);
}

