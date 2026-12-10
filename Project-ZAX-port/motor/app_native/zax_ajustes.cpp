// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
// MH4U-Project Zax (Zax, 0.4.73): mh4u-app.ini (zax_ajustes.h): the app's options file, read and written so that a
// player's options from any earlier version carry over as they are. How it works:
//   - a value is found through an index (section and key in lower case -> its line), not by walking the file's lines
//     with a case-blind compare each time: the input, the overlay and the menus ask for some every frame;
//   - a value set to what it already was changes nothing, and a save with nothing new doesn't write the file again
//     (fewer writes to the phone's storage, and a file the port's menu wrote meanwhile isn't overwritten for nothing);
//   - the log's list of what changed comes from memory, not from reading back the file just written, and a reload says
//     what came from outside (the port's menu).
#include "zax_reemplazar.h"
#include "zax_ajustes.h"

#include <SDL3/SDL.h>
#include <sys/stat.h>

#include <algorithm>
#include <atomic>
#include <cctype>
#include <chrono>
#include <cmath>
#include <condition_variable>
#include <cstdio>
#include <cstdlib>
#include <fstream>
#include <mutex>
#include <thread>
#include <unordered_map>
#include <vector>

#include "zax_gpu.h"
#include "zax_registro.h"
#include "zax_version.h"

namespace {

// A line of the file: written back as `texto`; a `Key = value` line knows its section, key and value
struct Renglon {
    std::string texto, seccion, clave, valor;
    bool cabecera = false;
};

struct Archivo {
    std::mutex cerrojo;
    std::string ruta;
    std::vector<Renglon> renglones;
    std::unordered_map<std::string, size_t> valores;   // "section\nkey" (lower case) -> its line: the file's last one
    std::unordered_map<std::string, size_t> secciones;  // "section" (lower case) -> its last header or value line
    ZaxIni escrito;          // the values as last read or written (what a save's log compares with)
    bool leido = false;      // (read the first time something asks)
    bool pendiente = false;  // a value set since then
};
Archivo& g_ini = *new Archivo;  // (never destroyed: the saving thread may still use it while the process ends)

std::string Bajo(const std::string& s) {
    std::string b = s;
    for (char& c : b) c = static_cast<char>(std::tolower(static_cast<unsigned char>(c)));
    return b;
}

std::string Llave(const std::string& seccion, const std::string& clave) { return Bajo(seccion) + '\n' + Bajo(clave); }

std::string Recorte(const std::string& s) {
    const size_t a = s.find_first_not_of(" \t");
    return a == std::string::npos ? std::string() : s.substr(a, s.find_last_not_of(" \t\r\n") - a + 1);
}

// (all of the following with g_ini.cerrojo held)

void Indexar() {
    g_ini.valores.clear();
    g_ini.secciones.clear();
    for (size_t i = 0; i < g_ini.renglones.size(); ++i) {
        const Renglon& r = g_ini.renglones[i];
        if (r.cabecera || !r.clave.empty()) g_ini.secciones[Bajo(r.seccion)] = i;
        if (!r.clave.empty()) g_ini.valores[Llave(r.seccion, r.clave)] = i;
    }
}

// As zax_ini_leer would read the file if it were written now
ZaxIni Valores() {
    ZaxIni v;
    for (const Renglon& r : g_ini.renglones)
        if (!r.clave.empty()) v[r.seccion.empty() ? r.clave : r.seccion + "." + r.clave] = Recorte(r.valor);
    return v;
}

void Leer() {
    if (g_ini.ruta.empty()) {
#ifdef __ANDROID__
        const char* carpeta = SDL_GetAndroidExternalStoragePath();
        if (carpeta == nullptr) carpeta = SDL_GetAndroidInternalStoragePath();  // (as zax_main.cpp's)
#else
        const char* carpeta = nullptr;  // (the PC's: zax_ajustes_iniciar gives the data folder before any read)
#endif
        g_ini.ruta = std::string(carpeta != nullptr ? carpeta : ".") + "/mh4u-app.ini";
    }
    g_ini.renglones.clear();
    std::ifstream entrada(g_ini.ruta);
    std::string crudo, seccion;
    while (std::getline(entrada, crudo)) {
        Renglon r;
        r.texto = crudo;
        const std::string t = Recorte(crudo);
        if (t.size() >= 2 && t.front() == '[' && t.back() == ']') {
            seccion = Recorte(t.substr(1, t.size() - 2));
            r.seccion = seccion;
            r.cabecera = true;
        } else if (!t.empty() && t[0] != '#' && t[0] != ';') {
            if (const size_t igual = t.find('='); igual != std::string::npos) {
                r.seccion = seccion;
                r.clave = Recorte(t.substr(0, igual));
                r.valor = Recorte(t.substr(igual + 1));
            }
        }
        g_ini.renglones.push_back(std::move(r));
    }
    Indexar();
    g_ini.escrito = Valores();
    g_ini.leido = true;
    g_ini.pendiente = false;
}

void Asegurar() {
    if (!g_ini.leido) Leer();
}

const Renglon* Buscar(const char* seccion, const char* clave) {
    Asegurar();
    const auto it = g_ini.valores.find(Llave(seccion, clave));
    return it == g_ini.valores.end() ? nullptr : &g_ini.renglones[it->second];
}

// zax_ajustes_guardar_pronto's writer: a thread that sleeps until a save is due
struct Pronto {
    std::mutex cerrojo;
    std::condition_variable aviso;
    bool debe = false, hilo = false;
    std::chrono::steady_clock::time_point primero, ultimo;
};
Pronto& g_pronto = *new Pronto;  // (never destroyed either: its thread waits on it for as long as the process lives)

std::atomic<int> g_lado_largo{0}, g_lado_corto{0};

}  // namespace

void zax_ajustes_iniciar(const std::string& carpeta) {
    std::lock_guard<std::mutex> l(g_ini.cerrojo);
    g_ini.ruta = carpeta + "/mh4u-app.ini";
    Leer();
}

std::string zax_ajustes_ruta() {
    std::lock_guard<std::mutex> l(g_ini.cerrojo);
    Asegurar();
    return g_ini.ruta;
}

void zax_ajustes_releer() {
    std::lock_guard<std::mutex> l(g_ini.cerrojo);
    const bool antes_leido = g_ini.leido;
    const ZaxIni antes = g_ini.escrito;
    Leer();
    if (antes_leido) zax_registro_cambios("mh4u-app.ini (read again)", antes, g_ini.escrito);
}

std::string zax_ajuste(const char* seccion, const char* clave, const std::string& si_no) {
    std::lock_guard<std::mutex> l(g_ini.cerrojo);
    const Renglon* r = Buscar(seccion, clave);
    return r != nullptr && !r->valor.empty() ? r->valor : si_no;
}

int zax_ajuste_int(const char* seccion, const char* clave, int si_no) {
    const std::string v = zax_ajuste(seccion, clave);
    char* fin = nullptr;
    const long n = std::strtol(v.c_str(), &fin, 10);
    return v.empty() || fin == v.c_str() ? si_no : static_cast<int>(n);
}

bool zax_ajuste_bool(const char* seccion, const char* clave, bool si_no) {
    const std::string v = Bajo(zax_ajuste(seccion, clave));
    if (v == "on" || v == "1" || v == "true" || v == "yes" || v == "shown") return true;
    if (v == "off" || v == "0" || v == "false" || v == "no" || v == "hidden") return false;
    return si_no;
}

void zax_ajuste_poner(const char* seccion, const char* clave, const std::string& valor) {
    std::lock_guard<std::mutex> l(g_ini.cerrojo);
    Asegurar();
    if (const auto it = g_ini.valores.find(Llave(seccion, clave)); it != g_ini.valores.end()) {
        Renglon& r = g_ini.renglones[it->second];
        if (r.valor == valor) return;  // (what it already was: nothing to write)
        r.valor = valor;
        r.texto = r.clave + " = " + valor;
        g_ini.pendiente = true;
        return;
    }
    Renglon nuevo;
    nuevo.seccion = seccion, nuevo.clave = clave, nuevo.valor = valor, nuevo.texto = std::string(clave) + " = " + valor;
    if (const auto it = g_ini.secciones.find(Bajo(seccion)); it != g_ini.secciones.end()) {
        g_ini.renglones.insert(g_ini.renglones.begin() + static_cast<long>(it->second) + 1, std::move(nuevo));  // (at its end)
    } else {  // a section of its own at the file's end (a blank line before it), and a first line for a new file
        if (g_ini.renglones.empty()) {
            Renglon nota;
            nota.texto = "# " ZAX_APP_NAME ": the app's own options (its menus write them; the game's are in mh4u.ini)";
            g_ini.renglones.push_back(std::move(nota));
        }
        if (!Recorte(g_ini.renglones.back().texto).empty()) g_ini.renglones.emplace_back();
        Renglon cabecera;
        cabecera.texto = std::string("[") + seccion + "]", cabecera.seccion = seccion, cabecera.cabecera = true;
        g_ini.renglones.push_back(std::move(cabecera));
        g_ini.renglones.push_back(std::move(nuevo));
    }
    Indexar();  // (the lines after it moved)
    g_ini.pendiente = true;
}

void zax_ajuste_poner_int(const char* seccion, const char* clave, int valor) {
    zax_ajuste_poner(seccion, clave, std::to_string(valor));
}

bool zax_ajuste_quitar(const char* seccion, const char* clave) {
    std::lock_guard<std::mutex> l(g_ini.cerrojo);
    Asegurar();
    const std::string llave = Llave(seccion, clave);
    const size_t antes = g_ini.renglones.size();
    g_ini.renglones.erase(std::remove_if(g_ini.renglones.begin(), g_ini.renglones.end(),
                                         [&](const Renglon& r) { return !r.clave.empty() && Llave(r.seccion, r.clave) == llave; }),
                          g_ini.renglones.end());
    if (g_ini.renglones.size() == antes) return false;
    Indexar();
    g_ini.pendiente = true;
    return true;
}

bool zax_ajustes_guardar(std::string* error) {
    {
        std::lock_guard<std::mutex> p(g_pronto.cerrojo);
        g_pronto.debe = false;  // (what zax_ajustes_guardar_pronto left goes now)
    }
    std::lock_guard<std::mutex> l(g_ini.cerrojo);
    Asegurar();
    struct stat st{};
    if (!g_ini.pendiente && stat(g_ini.ruta.c_str(), &st) == 0) return true;  // (the file already says all of it)
    const std::string temporal = g_ini.ruta + ".tmp";
    bool escrito = false;
    {
        std::ofstream salida(temporal, std::ios::trunc);
        for (const Renglon& r : g_ini.renglones) salida << r.texto << '\n';
        salida.flush();
        escrito = static_cast<bool>(salida);
    }
    if (!escrito || zax_reemplazar(temporal.c_str(), g_ini.ruta.c_str()) != 0) {
        std::remove(temporal.c_str());
        if (error != nullptr) *error = "Could not write " + g_ini.ruta;
        std::fprintf(stderr, "[Info] Zax: could not write %s\n", g_ini.ruta.c_str());
        return false;
    }
    g_ini.pendiente = false;
    std::fprintf(stderr, "[Info] Zax: settings saved (%s)\n", g_ini.ruta.c_str());
    ZaxIni ahora = Valores();
    zax_registro_cambios("mh4u-app.ini", g_ini.escrito, ahora);
    g_ini.escrito = std::move(ahora);
    return true;
}

bool zax_ajustes_guardar_pronto() {
    using namespace std::chrono;
    std::lock_guard<std::mutex> p(g_pronto.cerrojo);
    const auto ahora = steady_clock::now();
    if (!g_pronto.debe) g_pronto.debe = true, g_pronto.primero = ahora;
    g_pronto.ultimo = ahora;
    if (!g_pronto.hilo) {
        g_pronto.hilo = true;
        std::thread([] {
            std::unique_lock<std::mutex> espera(g_pronto.cerrojo);
            for (;;) {
                g_pronto.aviso.wait(espera, [] { return g_pronto.debe; });
                // 0.3 s after the last change, and 1 s after the first at most (a bar dragged on and on still saves)
                for (;;) {
                    const auto cuando = std::min(g_pronto.ultimo + milliseconds(300), g_pronto.primero + seconds(1));
                    if (!g_pronto.debe || steady_clock::now() >= cuando) break;
                    g_pronto.aviso.wait_until(espera, cuando);
                }
                if (!g_pronto.debe) continue;  // (a save meanwhile took it)
                espera.unlock();
                zax_ajustes_guardar();
                espera.lock();
            }
        }).detach();
    }
    g_pronto.aviso.notify_one();
    return true;
}

void zax_ajustes_volcar() {
    {
        std::lock_guard<std::mutex> p(g_pronto.cerrojo);
        if (!g_pronto.debe) return;
    }
    zax_ajustes_guardar();
}

void zax_ventana_tamano(int w, int h) {
    g_lado_largo = std::max(w, h);
    g_lado_corto = std::min(w, h);
}

int zax_escala_veces(int percent) {
    const int largo = g_lado_largo.load(), corto = g_lado_corto.load();
    if (percent <= 0 || largo <= 0 || corto <= 0) return 1;
    // the top screen's lines: the window's short side, or less on a screen narrower than the 3DS's 5:3
    const double veces = std::min<double>(corto, largo * 3.0 / 5.0) / 240.0;
    const double quiere = percent >= 100 ? std::ceil(veces * percent / 100.0 - 0.05) : std::round(veces * percent / 100.0);
    return std::clamp(static_cast<int>(quiere), 1, 10);  // (10: the renderer's most)
}

int zax_escala_usada(int percent, bool adreno_fix) {
    const int veces = zax_adreno_escala(zax_escala_veces(percent), adreno_fix), tope = zax_gpu_escala_max();
    return tope > 0 ? std::min(veces, tope) : veces;
}

bool zax_adreno_arreglo_pedido() { return Bajo(zax_ajuste("Graphics", "AdrenoFix", "auto")) != "off"; }

int zax_gama(const std::string& texto) {
    const std::string t = Bajo(texto);
    if (t == "brick" || t == "3") return ZAX_GAMA_LADRILLO;
    if (t == "toaster" || t == "2") return ZAX_GAMA_TOSTADORA;
    if (t == "on" || t == "1" || t == "true" || t == "yes") return ZAX_GAMA_BAJA;
    return ZAX_GAMA_NORMAL;
}

void zax_ajustes_color(ZaxColor* out) {
    const auto uno = [](const char* clave, int tope) { return std::clamp(zax_ajuste_int("Colour", clave, 0), -tope, tope); };
    out->tono = uno("Hue", kZaxTonoMax);
    out->temperatura = uno("Temperature", kZaxColorMax);
    out->matiz = uno("Tint", kZaxColorMax);
    out->brillo = uno("Brightness", kZaxColorMax);
    out->contraste = uno("Contrast", kZaxColorMax);
    out->saturacion = uno("Saturation", kZaxColorMax);
    out->gamma = uno("Gamma", kZaxColorMax);
}
