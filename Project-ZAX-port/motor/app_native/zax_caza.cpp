// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
// MH4U-Project Zax (Zax, 0.4.73): the hunt's aids over the top screen (zax_caza.h). Ours: the look is 0.4.33's (the
// thread of life, the numbers' figures and sparks); since 0.4.73 the rest is too (the old plates and plain numbers, which
// the phone never showed, are gone).
// Where the bars go keeps the rules players know: the top right corner, beside the hunter's own bars or under them when
// there's no room, under the area map or the target camera when those sit in that corner; or where the editor put them.
#include "zax_caza.h"

#include <algorithm>
#include <chrono>
#include <cmath>
#include <cstdint>
#include <cstdio>
#include <string>
#include <vector>

#include "hooks.h"
#include "hunt_aids.h"
#include "imgui.h"
#include "platform/monster_names.h"  // (the names: the runtime reads them from the game's RomFS)
#include "zax_ajustes.h"
#include "zax_capa.h"  // (settings_spanish)

namespace aids = Port::HuntAids;

namespace {

ImFont* g_cifras = nullptr;

std::int64_t Ahora() {
    return std::chrono::duration_cast<std::chrono::nanoseconds>(std::chrono::steady_clock::now().time_since_epoch()).count();
}

ImU32 Color(float r, float g, float b, float a) {
    return IM_COL32(static_cast<int>(std::clamp(r, 0.f, 255.f)), static_cast<int>(std::clamp(g, 0.f, 255.f)),
                    static_cast<int>(std::clamp(b, 0.f, 255.f)), static_cast<int>(255 * std::clamp(a, 0.f, 1.f)));
}

struct Rgb {
    float r, g, b;
};
Rgb Mezcla(Rgb a, Rgb b, float t) {
    t = std::clamp(t, 0.f, 1.f);
    return {a.r + (b.r - a.r) * t, a.g + (b.g - a.g) * t, a.b + (b.b - a.b) * t};
}

// A steady number in 0..1 for a spark or an ember, from its seeds
float Semilla(std::uint32_t x) {
    x ^= x >> 16, x *= 0x7feb352du, x ^= x >> 15, x *= 0x846ca68bu, x ^= x >> 16;
    return static_cast<float>(x & 0xffffff) / 16777216.f;
}

// ---- the numbers

// Their size, of the top screen's height ([Graphics] DamageNumberSize: small, medium or large), read twice a second
float Tamano(std::int64_t ahora) {
    static float tamano = .075f;
    static std::int64_t luego = 0;
    if (ahora >= luego) {
        luego = ahora + 500000000;
        const std::string v = zax_ajuste("Graphics", "DamageNumberSize", "medium");
        tamano = v == "small" ? .04f : v == "large" ? .1f : .075f;
    }
    return tamano;
}

// How a hit compares with the hunt's last ones (up to 30): 2 strong (twice their mean or more), 0 soft (half or less),
// 1 the rest, and the first three. A hunt starts again after 90 s without a hit.
int Peso(int valor, std::int64_t cuando) {
    static int ultimos[30];
    static int cuantos = 0, sig = 0;
    static std::int64_t antes = 0;
    if (antes == 0 || cuando - antes > 90000000000ll) cuantos = sig = 0;
    antes = cuando;
    int peso = 1;
    if (cuantos >= 3) {
        double suma = 0;
        for (int i = 0; i < cuantos; ++i) suma += ultimos[i];
        const double media = suma / cuantos;
        peso = valor >= 2.0 * media ? 2 : valor <= 0.5 * media ? 0 : 1;
    }
    ultimos[sig] = valor;
    sig = (sig + 1) % 30;
    cuantos = std::min(cuantos + 1, 30);
    return peso;
}

// One number at `edad` seconds of its life: where it landed, rising (fast at first, easing off) and fading at the end
void Numero(ImDrawList* dl, const SDL_FRect& arriba, const aids::Number& n, float edad, float alto, int peso) {
    const float vida = std::clamp(edad / static_cast<float>(aids::kNumberSeconds), 0.f, 1.f);
    const float sube = .085f * arriba.h * (1 - (1 - vida) * (1 - vida) * (1 - vida));
    const float lado = (Semilla(n.id * 2246822519u) - .5f) * .05f * arriba.w;  // (side by side ones apart)
    const float x = arriba.x + n.x * arriba.w + lado, y = arriba.y + n.y * arriba.h - sube;
    const float a = vida < .62f ? 1.f : 1.f - (vida - .62f) / .38f;
    static const float R[3] = {246, 250, 236}, G[3] = {244, 206, 46}, B[3] = {236, 52, 38};  // white, yellow, red
    const float base = std::max(8.f, std::floor(alto * arriba.h + .5f)) * (peso == 2 ? 1.45f : peso == 0 ? .72f : 1.f);
    // the sparks: more the stronger the hit, flying out fast and slowing, a little gravity, gone by 0.55 s
    if (edad < .55f) {
        const int chispas = peso == 2 ? 22 : peso == 1 ? 12 : 5;
        const float tt = std::min(edad, .5f), e = 1 - (1 - tt / .5f) * (1 - tt / .5f), apaga = 1 - edad / .55f;
        static const float CR[3] = {255, 255, 255}, CG[3] = {252, 236, 196}, CB[3] = {240, 120, 90};  // (hot cores)
        for (int k = 0; k < chispas; ++k) {
            const float ang = 6.2831853f * Semilla(n.id * 131u + k * 7u);
            const float vel = base * 1.9f * (.8f + .5f * Semilla(n.id * 977u + k));
            const float cx = std::cos(ang), sy = std::sin(ang), largo = base * (.26f + .26f * Semilla(n.id + k * 31u));
            const float px = x + cx * (base * .45f + vel * e), py = y + sy * (base * .3f + vel * e) * .7f + base * .7f * tt * tt;
            const float w = std::max(2.f, base * (.05f + .035f * Semilla(n.id * 53u + k)));
            const ImVec2 p0(px, py), p1(px - cx * largo, py - sy * largo * .7f);
            dl->AddLine(p0, p1, Color(R[peso], G[peso], B[peso], .5f * apaga * a), w * 2.8f);  // (its glow)
            dl->AddLine(p0, p1, Color(CR[peso], CG[peso], CB[peso], apaga * a), w);
        }
    }
    if (peso == 2 && edad < .4f) {  // the shock ring of a strong hit
        const float k = edad / .4f, r = base * (.5f + 2.2f * k);
        dl->AddEllipse(ImVec2(x, y), ImVec2(r, r * .6f), Color(255, 210, 150, (1 - k) * a), 0, 48, std::max(2.f, base * .06f));
    }
    // the figures: popping in from 1.45 times their size in 0.1 s (in steps, so Dear ImGui bakes few sizes); a strong
    // one shakes for its first quarter of a second
    const float salto = edad < .1f ? 1.45f - .45f * (edad / .1f) : 1.f;
    const float tam = std::floor(base * std::round(salto / .15f) * .15f + .5f);
    const float temblor = peso == 2 ? std::sin(edad * 70.f) * base * .04f * std::max(0.f, 1 - edad / .25f) : 0.f;
    char texto[16];
    std::snprintf(texto, sizeof texto, "%d", n.value);
    const ImVec2 mide = g_cifras->CalcTextSizeA(tam, 1e9f, 0, texto);
    const ImVec2 en(x - mide.x * .5f + temblor, y - mide.y * .5f);
    const float o = std::max(1.5f, tam * .08f);
    dl->AddText(g_cifras, tam, ImVec2(en.x + o * .9f, en.y + o * 1.3f), Color(0, 0, 0, .55f * a), texto);  // (shadow)
    static const float DX[8] = {-1, 0, 1, -1, 1, -1, 0, 1}, DY[8] = {-1, -1, -1, 0, 0, 1, 1, 1};
    for (int k = 0; k < 8; ++k)  // (an edge of dark ink)
        dl->AddText(g_cifras, tam, ImVec2(en.x + DX[k] * o, en.y + DY[k] * o), Color(30, 14, 10, a), texto);
    dl->AddText(g_cifras, tam, en, Color(R[peso], G[peso], B[peso], a), texto);
}

// ---- the bars: where they go

constexpr float kLargo = .46f, kMasCorto = .32f, kAlto = .03f, kMargen = .02f, kEntre = .3f, kLejos = .55f;

// One plate for each monster, from the top right corner (or where the editor put them), one under the other
std::vector<SDL_FRect> Lugares(const SDL_FRect& arriba, size_t cuantos, const Port::Hooks::GameState& juego, float k,
                               float px, float py) {
    std::vector<SDL_FRect> sitios;
    if (arriba.w <= 0 || arriba.h <= 0 || cuantos == 0) return sitios;
    k = std::clamp(k, .5f, 2.f);
    const float h = std::max(5.f, std::floor(kAlto * k * arriba.h + .5f)), m = kMargen * arriba.h;
    const float entre = std::max(2.f, std::floor(kEntre * h + .5f)), largo = kLargo * k * arriba.h;
    const float bloque = cuantos * h + (cuantos - 1) * entre;
    float derecha = arriba.x + arriba.w - m, ancho, y;
    if (px >= 0 && py >= 0) {  // (where the player put them: whole, on the picture)
        ancho = std::min(largo, arriba.w);
        derecha = std::clamp(arriba.x + px * arriba.w, arriba.x + ancho, arriba.x + arriba.w);
        // (0.2.0-beta 130, Zax: the name cut at the top) the name and the numbers stand a little over the plate's own
        // place: never so high that their top leaves the picture
        const float techo = arriba.y + std::ceil(h * .3f) + 1.f;
        y = std::clamp(arriba.y + py * arriba.h, techo, std::max(techo, arriba.y + arriba.h - bloque));
    } else {
        // the hunter's own bars (the HUD's part 1) when they're up there: beside them, or under them without room
        float desde = arriba.x, debajo = arriba.y, abajo = arriba.y + m;
        if (const auto& p = juego.hud[1]; p.shown && p.rect[1] < .34f)
            desde = arriba.x + p.rect[2] * arriba.w, debajo = arriba.y + p.rect[3] * arriba.h;
        // the area map and the target camera (parts 4 and 5) when they sit in the top right corner: under them
        const float esquina = 1 - (kLargo * k + kMargen) * arriba.h / arriba.w;
        for (const int parte : {4, 5})
            if (const auto& p = juego.hud[parte]; p.shown && p.rect[2] > esquina && p.rect[1] < .34f)
                abajo = std::max(abajo, arriba.y + p.rect[3] * arriba.h + m);
        ancho = std::min(largo, derecha - std::max(desde + m, arriba.x + m));
        y = abajo;
        if (ancho < kMasCorto * k * arriba.h) {
            ancho = std::min(largo, arriba.w - 2 * m);
            y = std::max(y, debajo + m);
        }
    }
    for (size_t i = 0; i < cuantos; ++i, y += h + entre) sitios.push_back(SDL_FRect{derecha - ancho, std::floor(y), ancho, h});
    return sitios;
}

// ---- the bars: the thread of life

// The name in capitals (ASCII and the Latin-1 letters: the game's languages)
std::string Mayusculas(std::string s) {
    for (size_t i = 0; i < s.size(); ++i) {
        const unsigned char c = static_cast<unsigned char>(s[i]);
        if (c >= 'a' && c <= 'z') {
            s[i] = static_cast<char>(c - 32);
        } else if (c == 0xC3 && i + 1 < s.size()) {
            const unsigned char n = static_cast<unsigned char>(s[i + 1]);
            if (n >= 0xA0 && n <= 0xBE && n != 0xB7) s[i + 1] = static_cast<char>(n - 0x20);
            ++i;
        }
    }
    return s;
}

// Letter by letter, `aire` apart; the width it takes. Draws only with `dl`.
float Espaciado(ImDrawList* dl, ImFont* f, float tam, ImVec2 en, const std::string& t, float aire, ImU32 color) {
    float x = en.x;
    for (size_t i = 0; i < t.size();) {
        const unsigned char b = static_cast<unsigned char>(t[i]);
        const size_t n = b < 0x80 ? 1 : b >= 0xf0 ? 4 : b >= 0xe0 ? 3 : 2;
        const char* p = t.c_str() + i;
        if (dl != nullptr) dl->AddText(f, tam, ImVec2(x, en.y), color, p, p + n);
        x += f->CalcTextSizeA(tam, 1e9f, 0, p, p + n).x + aire;
        i += n;
    }
    return x - en.x - aire;
}

// Text with a dark edge and a soft shadow, to read on any part of the picture with nothing behind it
void Entintado(ImDrawList* dl, ImFont* f, float tam, ImVec2 en, const std::string& t, float aire, float a) {
    const float o = std::max(1.f, tam * .07f);
    Espaciado(dl, f, tam, ImVec2(en.x + o, en.y + o * 1.6f), t, aire, Color(0, 0, 0, .45f * a));
    static const float DX[4] = {-1, 1, 0, 0}, DY[4] = {0, 0, -1, 1};
    for (int k = 0; k < 4; ++k) Espaciado(dl, f, tam, ImVec2(en.x + DX[k] * o, en.y + DY[k] * o), t, aire, Color(20, 14, 10, .8f * a));
    Espaciado(dl, f, tam, en, t, aire, Color(255, 248, 223, a));
}

// The line's colour at this much health: green above 60 %, towards yellow at 35 %, towards red at 15 %
Rgb ColorDeVida(float vida) {
    const Rgb verde{70, 186, 84}, amarillo{240, 194, 44}, rojo{222, 44, 34};
    return vida >= .6f ? verde : vida >= .35f ? Mezcla(amarillo, verde, (vida - .35f) / .25f)
                     : vida >= .15f ? Mezcla(rojo, amarillo, (vida - .15f) / .2f) : rojo;
}

// What each place remembers from one frame to the next: the health shown, the trail of what was lost and its embers
struct Brasa {
    float donde, sube, deriva, vida, tam;
};
struct Hilo {
    int max = -1;
    std::uint8_t tipo = 0;
    float vista = 1, rastro = 1, espera = 0, edad_perdida = 9;
    std::vector<Brasa> brasas;
};
Hilo g_hilos[8];

void HiloDeVida(ImDrawList* dl, ImFont* f, const SDL_FRect& sitio, float a, const aids::Health& h, const std::string& nombre,
                int cual, float dt, double ahora) {
    Hilo& t = g_hilos[std::clamp(cual, 0, 7)];
    const float vida = h.max > 0 ? std::clamp(static_cast<float>(h.health) / static_cast<float>(h.max), 0.f, 1.f) : 0.f;
    if (t.max != h.max || t.tipo != h.kind) {  // (another monster in this place)
        t = Hilo{};
        t.max = h.max, t.tipo = h.kind, t.vista = t.rastro = vida;
    }
    if (vida < t.vista - 1e-4f) {  // a hit: the line drops at once; the part lost stays lit, then drains, giving embers
        const float perdida = t.vista - vida;
        const int n = std::clamp(static_cast<int>(perdida * 260.f), 3, 16);
        for (int k = 0; k < n; ++k) {
            const float u = Semilla(static_cast<std::uint32_t>(ahora * 1000) * 31u + static_cast<std::uint32_t>(k));
            t.brasas.push_back(Brasa{vida + perdida * u, 0.f, (u - .5f) * .6f, .7f + .4f * u, .7f + .6f * ((k * 7) % 5) / 4.f});
        }
        t.espera = .35f;
        t.edad_perdida = 0;
    }
    t.rastro = std::max(t.rastro, vida);
    t.vista = vida;
    t.edad_perdida += dt;
    if (t.espera > 0) t.espera -= dt;
    else t.rastro = std::max(vida, t.rastro - std::max(.12f * dt, (t.rastro - vida) * 3.f * dt));
    const float x0 = sitio.x, x1 = sitio.x + sitio.w, y = sitio.y, alto = sitio.h;
    // the name in spaced capitals and the health, with nothing behind them
    const float tam = std::max(8.f, std::floor(alto * .82f)), chico = std::max(7.f, std::floor(alto * .7f));
    char cifras[32];
    std::snprintf(cifras, sizeof cifras, "%d / %d", h.health, h.max);
    const ImVec2 mide = f->CalcTextSizeA(chico, 1e9f, 0, cifras);
    const float aire = tam * .16f, sitio_nombre = sitio.w - mide.x - tam;
    std::string letras = Mayusculas(nombre);
    while (!letras.empty() && Espaciado(nullptr, f, tam, ImVec2(0, 0), letras, aire, 0) > sitio_nombre) {
        size_t n = letras.size() - 1;  // (back a whole character)
        while (n > 0 && (static_cast<unsigned char>(letras[n]) & 0xC0) == 0x80) --n;
        letras.erase(n);
    }
    Entintado(dl, f, tam, ImVec2(x0, y + alto * .3f - tam * .5f), letras, aire, a);
    Entintado(dl, f, chico, ImVec2(x1 - mide.x, y + alto * .3f - chico * .5f), cifras, 0, a);
    // the line: dark under it, its colour glowing; the part lost lit from cream to ember orange as it drains
    Rgb c = ColorDeVida(vida);
    if (vida <= .25f && vida > 0) {  // (little left: it beats, twice a second)
        const float latido = .5f + .5f * std::sin(static_cast<float>(ahora * 6.2831853 * 2));
        c = Mezcla(c, Rgb{255, 130, 110}, .55f * latido);
    }
    const float ly = y + alto * .95f, lw = std::max(2.f, std::floor(alto * .12f + .5f));
    const float fx = x0 + (x1 - x0) * vida, tx = x0 + (x1 - x0) * t.rastro;
    dl->AddLine(ImVec2(x0, ly + 1), ImVec2(x1, ly + 1), Color(0, 0, 0, .35f * a), lw + 2);
    dl->AddLine(ImVec2(x0, ly), ImVec2(x1, ly), Color(20, 14, 10, .55f * a), lw);
    if (fx > x0) {
        dl->AddLine(ImVec2(x0, ly), ImVec2(fx, ly), Color(c.r, c.g, c.b, .16f * a), lw * 5);  // (its glow)
        dl->AddLine(ImVec2(x0, ly), ImVec2(fx, ly), Color(c.r, c.g, c.b, .30f * a), lw * 2.6f);
        const Rgb claro = Mezcla(c, Rgb{255, 255, 255}, .35f);
        dl->AddLine(ImVec2(x0, ly), ImVec2(fx, ly), Color(claro.r, claro.g, claro.b, a), lw);
    }
    if (tx > fx + .5f) {
        const Rgb lit = Mezcla(Rgb{255, 232, 160}, Rgb{255, 118, 40}, t.edad_perdida / .9f);
        dl->AddLine(ImVec2(fx, ly), ImVec2(tx, ly), Color(lit.r, lit.g, lit.b, .35f * a), lw * 3);
        dl->AddLine(ImVec2(fx, ly), ImVec2(tx, ly), Color(lit.r, lit.g, lit.b, a), lw);
    }
    // the embers: rising from where the health was lost, drifting, cooling from cream to red, gone
    for (Brasa& e : t.brasas) {
        e.vida -= dt;
        e.sube += dt * alto * 1.6f;
        const float k = std::clamp(e.vida / 1.1f, 0.f, 1.f);
        const Rgb ec = Mezcla(Rgb{230, 70, 20}, Rgb{255, 236, 170}, k);
        const ImVec2 p(x0 + (x1 - x0) * e.donde + e.deriva * e.sube, ly - lw - e.sube);
        dl->AddCircleFilled(p, std::max(1.f, lw * .55f * e.tam) * 2.2f, Color(ec.r, ec.g, ec.b, .25f * k * a));
        dl->AddCircleFilled(p, std::max(1.f, lw * .55f * e.tam), Color(ec.r, ec.g, ec.b, k * a));
    }
    t.brasas.erase(std::remove_if(t.brasas.begin(), t.brasas.end(), [](const Brasa& e) { return e.vida <= 0; }), t.brasas.end());
}

}  // namespace

void zax_caza_cifras(ImFont* fuente) { g_cifras = fuente; }

bool zax_caza_caja_barras(const SDL_FRect& arriba, SDL_FRect* caja) {
    float px = -1, py = -1, k = 1;
    if (!zax_bars_place(&px, &py, &k)) px = py = -1;
    const std::vector<SDL_FRect> sitios = Lugares(arriba, 1, Port::Hooks::CurrentGameState(), k, px, py);
    if (sitios.empty()) return false;
    *caja = sitios[0];
    const float sobre = std::ceil(caja->h * .3f) + 1.f;  // (its name and numbers stand a little over the plate)
    caja->y -= sobre, caja->h += sobre;
    return true;
}

void zax_caza_numeros(const SDL_FRect& arriba) {
    if (!aids::DamageNumbersOn() || g_cifras == nullptr || arriba.w <= 0 || arriba.h <= 0) return;
    const std::int64_t ahora = Ahora();
    const float alto = Tamano(ahora);
    static int pesos[64];
    static std::uint32_t de_quien[64] = {};  // (the id + 1 each weight is of: 0 none)
    ImDrawList* dl = ImGui::GetBackgroundDrawList();  // (under the touch controls and the menus)
    dl->PushClipRect(ImVec2(arriba.x, arriba.y), ImVec2(arriba.x + arriba.w, arriba.y + arriba.h), true);
    for (const aids::Number& n : aids::Numbers()) {
        if (!n.shown) continue;
        const float edad = static_cast<float>(static_cast<double>(ahora - n.born_ns) / 1e9);
        if (edad > aids::kNumberSeconds) continue;
        if (de_quien[n.id % 64] != n.id + 1) {  // (its weight, decided when it's first seen: ids only grow)
            pesos[n.id % 64] = Peso(n.value, n.born_ns);
            de_quien[n.id % 64] = n.id + 1;
        }
        Numero(dl, arriba, n, edad, alto, pesos[n.id % 64]);
    }
    dl->PopClipRect();
}

void zax_caza_barras(const SDL_FRect& arriba) {
    if (!aids::HealthBarOn() || zax_bars_hidden()) return;
    std::vector<aids::Health> vidas = aids::Healths();
    std::vector<std::string> nombres;
    const bool editando = zax_bars_editing();
    if (vidas.empty() && editando) {  // (a stand-in to place, named in the menus' language)
        aids::Health h;
        h.health = 1900, h.max = 2546, h.here = true;
        vidas.push_back(h);
        nombres.push_back(settings_spanish() ? "Monstruo" : "Monster");
    } else {
        const int idioma = aids::GameLanguage();  // (the names in the game's language)
        for (const aids::Health& h : vidas) nombres.push_back(mh4n::platform::monster_names::Name(idioma, h.kind));
    }
    if (vidas.empty()) return;
    const Port::Hooks::GameState juego = Port::Hooks::CurrentGameState();
    if (juego.menu == 1 && !editando) return;  // (the START menu, a talk, the map: the game's own window comes first)
    float px = -1, py = -1, k = 1;
    if (!zax_bars_place(&px, &py, &k)) px = py = -1;
    const std::vector<SDL_FRect> sitios = Lugares(arriba, vidas.size(), juego, k, px, py);
    if (sitios.empty()) return;
    ImFont* fuente = ImGui::GetFont();
    ImDrawList* dl = ImGui::GetBackgroundDrawList();
    dl->PushClipRect(ImVec2(arriba.x, arriba.y), ImVec2(arriba.x + arriba.w, arriba.y + arriba.h), true);
    const float dt = std::clamp(ImGui::GetIO().DeltaTime, 0.f, .1f);
    const double ahora = static_cast<double>(SDL_GetTicksNS()) / 1e9;
    for (size_t i = 0; i < sitios.size(); ++i)
        HiloDeVida(dl, fuente, sitios[i], vidas[i].here ? 1.f : kLejos, vidas[i], nombres[i], static_cast<int>(i), dt, ahora);
    dl->PopClipRect();
}
