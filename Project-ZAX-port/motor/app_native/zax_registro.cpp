// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
// MH4U-Project Zax (Zax, 0.4.73): the log's own helpers (zax_registro.h). The game's frame intervals go into a histogram of tenths of a millisecond up to 200 ms, a lock taken
// once a frame; the minute's percentiles are read from it once a minute. The options' files come into the log as
// «[settings] title: Key=value, ...» lines of about 220 characters.
#include "zax_registro.h"

#include <time.h>

#include <map>
#include <mutex>
#include <vector>

#include "mh4n/log.h"

#include <time.h>
#include <unistd.h>

#include <algorithm>
#include <atomic>
#include <cctype>
#include <cstdio>
#include <cstring>
#include <fstream>
#include <iterator>
#include <mutex>
#include <string>

extern char** environ;

namespace {

std::atomic<int64_t> g_start{0};

int64_t Now() {
    timespec t{};
    clock_gettime(CLOCK_MONOTONIC, &t);
    return static_cast<int64_t>(t.tv_sec) * 1000000000 + t.tv_nsec;
}

// ---- the frame intervals --------------------------------------------------------------------------------------------
constexpr int kSteps = 2000;  // 0.1 ms each, up to 200 ms; the last one holds the longer ones
std::mutex g_frames;
uint32_t g_histogram[kSteps + 1];
uint64_t g_count = 0, g_over100 = 0, g_longest = 0;

// The interval (ms) under which `fraction` of the minute's fall
double Under(double fraction) {
    const uint64_t rank = std::min<uint64_t>(g_count - 1, static_cast<uint64_t>(fraction * static_cast<double>(g_count)));
    uint64_t seen = 0;
    for (int i = 0; i <= kSteps; ++i) {
        seen += g_histogram[i];
        if (seen > rank) return i == kSteps ? static_cast<double>(g_longest) / 1e6 : (i + .5) / 10.0;
    }
    return static_cast<double>(g_longest) / 1e6;
}

// ---- the options' files ---------------------------------------------------------------------------------------------
std::string Trimmed(const std::string& s) {
    const size_t a = s.find_first_not_of(" \t");
    if (a == std::string::npos) return {};
    const size_t b = s.find_last_not_of(" \t\r\n");
    return s.substr(a, b - a + 1);
}

// A key whose value is a name, a password or a key (the room's address and the lobby's are masked, not hidden)
bool Secret(const std::string& key) {
    std::string k(key.size(), ' ');
    std::transform(key.begin(), key.end(), k.begin(), [](unsigned char c) { return static_cast<char>(std::tolower(c)); });
    if (k.find("lobby") != std::string::npos || k.find("address") != std::string::npos) return false;
    for (const char* word : {"password", "passphrase", "secret", "token", "nickname", "name", "key"})
        if (k.find(word) != std::string::npos) return true;
    return false;
}

std::string Shown(const std::string& key, const std::string& value) {
    const size_t dot = key.rfind('.');
    if (Secret(dot == std::string::npos ? key : key.substr(dot + 1))) return value.empty() ? "(none)" : "(set)";
    return zax_ocultar(value);
}

// «[settings] <head>: a, b, c» lines, each under about 220 characters; written as they fill and at the end
class Block {
public:
    explicit Block(std::string head) : head_(std::move(head)) {}
    ~Block() { Flush(); }
    void Add(const std::string& item) {
        if (items_ > 0 && line_.size() + item.size() > 220) Flush();
        line_ += items_++ == 0 ? "[settings] " + head_ + ": " + item : ", " + item;
    }
    int Items() const { return total_ + items_; }

private:
    void Flush() {
        if (items_ == 0) return;
        std::fprintf(stderr, "%s\n", line_.c_str());
        total_ += items_;
        items_ = 0;
        line_.clear();
    }
    std::string head_, line_;
    int items_ = 0, total_ = 0;
};

}  // namespace

extern "C" {

void zax_reloj_inicio(void) {
    int64_t none = 0;
    g_start.compare_exchange_strong(none, Now());
}

void zax_reloj_en(char* out, size_t size) {
    zax_reloj_inicio();
    const long long s = (Now() - g_start.load()) / 1000000000;
    std::snprintf(out, size, "%lld:%02lld:%02lld", s / 3600, s / 60 % 60, s % 60);
}

const char* zax_reloj(void) {
    thread_local char text[24];
    zax_reloj_en(text, sizeof text);
    return text;
}

static std::atomic<int> g_seguimiento{0};
void zax_seguimiento_poner(int on) { g_seguimiento.store(on ? 1 : 0, std::memory_order_relaxed); }
int zax_seguimiento(void) { return g_seguimiento.load(std::memory_order_relaxed); }

void zax_registro_intervalo(uint64_t ns) {
    if (!zax_seguimiento()) return;  // (0.0.6: no tracking, nothing kept)
    const uint64_t step = ns / 100000;
    std::lock_guard<std::mutex> l(g_frames);
    ++g_histogram[step < static_cast<uint64_t>(kSteps) ? step : kSteps];
    ++g_count;
    if (ns > 100000000) ++g_over100;
    g_longest = std::max(g_longest, ns);
}

void zax_registro_minuto(char* out, size_t size) {
    std::lock_guard<std::mutex> l(g_frames);
    if (size > 0) out[0] = 0;
    if (g_count > 0)
        std::snprintf(out, size, "between frames: half under %.1f ms, 90 %% under %.1f, 99 %% under %.1f, at most %.1f; %llu over 100 ms",
                      Under(.5), Under(.9), Under(.99), static_cast<double>(g_longest) / 1e6,
                      static_cast<unsigned long long>(g_over100));
    std::fill(std::begin(g_histogram), std::end(g_histogram), 0u);
    g_count = g_over100 = g_longest = 0;
}

void zax_registro_tope(void) {
    constexpr long kMost = 32L << 20, kKept = 4L << 20;
    static int cuts = 0;
#ifdef _WIN32
    _lock_file(stderr);  // (the PC's: the C library's own lock)
#else
    flockfile(stderr);
#endif
    if (std::ftell(stderr) > kMost) {
        std::fflush(stderr);
        if (ftruncate(fileno(stderr), kKept) == 0 && std::fseek(stderr, kKept, SEEK_SET) == 0)
            std::fprintf(stderr, "\n[log] (cut %d) what came after the first 4 MB up to here was left out: log.txt stays "
                                 "under 32 MB\n", ++cuts);
    }
#ifdef _WIN32
    _unlock_file(stderr);
#else
    funlockfile(stderr);
#endif
}

void zax_registro_entorno(void) {
    Block block("the environment's MH4U_ and MH4N_ variables");
    for (char** v = environ; v != nullptr && *v != nullptr; ++v)
        if (std::strncmp(*v, "MH4U_", 5) == 0 || std::strncmp(*v, "MH4N_", 5) == 0) block.Add(zax_ocultar(*v));
    if (block.Items() == 0) std::fprintf(stderr, "[settings] the environment's MH4U_ and MH4N_ variables: none\n");
}

}  // extern "C"

std::string zax_ocultar(const std::string& text) {
    std::string s = text;
    const auto digit = [&s](size_t k) { return k < s.size() && std::isdigit(static_cast<unsigned char>(s[k])) != 0; };
    size_t i = 0;
    while (i < s.size()) {
        // (an address starts at a number that doesn't continue another number or address)
        if (!digit(i) || (i > 0 && (digit(i - 1) || s[i - 1] == '.'))) {
            ++i;
            continue;
        }
        size_t k = i, third = 0;
        int parts = 0;
        bool address = true;
        for (;;) {
            const size_t start = k;
            while (digit(k) && k - start < 4) ++k;
            if (k == start || k - start > 3) { address = false; break; }
            if (++parts == 4) break;
            if (k >= s.size() || s[k] != '.') { address = false; break; }
            ++k;
            if (parts == 2) third = k;
        }
        if (address && !(k < s.size() && (digit(k) || s[k] == '.'))) {
            s.replace(third, k - third, "x.x");
            i = third + 3;
        } else {
            ++i;
        }
    }
    return s;
}

ZaxIni zax_ini_leer(const std::string& path) {
    ZaxIni values;
    std::ifstream archivo(path);
    std::string section;  // ("" before the first [section]: its keys go without a prefix)
    for (std::string renglon; std::getline(archivo, renglon);) {
        const std::string line = Trimmed(renglon);
        if (line.empty() || line[0] == '#' || line[0] == ';') continue;
        if (line.front() == '[' && line.back() == ']') {
            section = Trimmed(line.substr(1, line.size() - 2));
            continue;
        }
        const size_t eq = line.find('=');
        if (eq == std::string::npos) continue;
        const std::string key = Trimmed(line.substr(0, eq));
        values[section.empty() ? key : section + "." + key] = Trimmed(line.substr(eq + 1));
    }
    return values;
}

void zax_registro_ini(const char* title, const std::string& path) {
    const ZaxIni values = zax_ini_leer(path);
    if (values.empty()) {
        std::fprintf(stderr, "[settings] %s: empty, or not written yet\n", title);
        return;
    }
    Block block(title);
    for (const auto& [key, value] : values) block.Add(key + "=" + Shown(key, value));
}

void zax_registro_cambios(const char* title, const ZaxIni& before, const ZaxIni& after) {
    Block block(std::string(zax_reloj()) + " " + title + " changed");
    for (const auto& [key, value] : after) {
        const auto was = before.find(key);
        if (was == before.end()) block.Add(key + " (new) " + Shown(key, value));
        else if (was->second != value) block.Add(key + " " + Shown(key, was->second) + " -> " + Shown(key, value));
    }
    for (const auto& [key, value] : before)
        if (after.find(key) == after.end()) block.Add(key + " (taken out)");
}

// ---- (135) the log's detail and the repeated lines ----------------------------------------------------------------

namespace {
struct Repetidas {
    std::mutex cerrojo;
    std::string ultima;            // the last line's category and message
    int veces = 0;                 // how many times in a row it came
    long long desde_ms = 0;        // since when
    std::map<std::string, std::pair<long long, int>> recientes;  // a line: when first seen in its window, how many
    long long ventana_desde = 0;
};
Repetidas g_rep;
constexpr long long kVentanaMs = 10000;  // a line counts again after 10 s
constexpr int kMaximo = 3;               // written at most three times a window

long long AhoraMs() {
    timespec t{};
    clock_gettime(CLOCK_MONOTONIC, &t);
    return static_cast<long long>(t.tv_sec) * 1000 + t.tv_nsec / 1000000;
}

void Escribir(const mh4n::LogRecord& r) {
    std::string line;
    line.reserve(r.message.size() + 48);
    line += '[';
    line += mh4n::LogLevelName(r.level);
    line += "] ";
    line += r.category;
    line += ": ";
    line += r.message;
    if (r.level >= mh4n::LogLevel::Error && !r.file.empty()) {
        line += " (";
        line += r.file;
        line += ':';
        line += std::to_string(r.line);
        line += ')';
    }
    line += '\n';
    std::fwrite(line.data(), 1, line.size(), stderr);
}

// A line of the engine: written, unless it came kMaximo times already in its 10 s (then counted, and said once the
// window ends: the next line of any kind writes «N lines like "..." left out»)
void Sumidero(const mh4n::LogRecord& r) {
    std::string clave(r.category);
    clave += '|';
    clave.append(r.message.substr(0, 120));
    const long long ahora = AhoraMs();
    std::vector<std::string> dichas;
    bool escribir = true;
    {
        std::lock_guard<std::mutex> l(g_rep.cerrojo);
        for (auto it = g_rep.recientes.begin(); it != g_rep.recientes.end();) {
            if (ahora - it->second.first >= kVentanaMs) {
                if (it->second.second > kMaximo)
                    dichas.push_back(std::to_string(it->second.second - kMaximo) + " lines like \"" + it->first.substr(0, 80) +
                                     "\" left out (the same within 10 s)");
                it = g_rep.recientes.erase(it);
            } else {
                ++it;
            }
        }
        auto& [desde, cuantas] = g_rep.recientes.try_emplace(clave, ahora, 0).first->second;
        (void)desde;
        escribir = ++cuantas <= kMaximo || (r.level >= mh4n::LogLevel::Error && cuantas <= kMaximo * 2);
        if (g_rep.recientes.size() > 512) g_rep.recientes.clear();  // (a flood of different lines: counted again)
    }
    for (const std::string& d : dichas) std::fprintf(stderr, "[log] %s\n", d.c_str());
    if (escribir) Escribir(r);
}
}  // namespace

namespace mh4n { void SetPerfMinute(bool on); }  // (display_mem.cpp: the renderer's minute, in the detailed log)

void zax_registro_detalle(bool detallado) {
    mh4n::SetPerfMinute(detallado);
    static bool puesto = false;
    if (!puesto) {
        puesto = true;
        mh4n::SetLogSink(Sumidero);
    }
    mh4n::LogFilter filtro(mh4n::LogLevel::Info);
    if (!detallado && !zax_seguimiento()) {
        filtro.Parse("*:Warning");  // (0.0.6, the public build: no summaries, only warnings and errors)
    } else if (!detallado) {
        // (off) Warning and up, but the parts whose Info lines are the start's and the minute's summaries
        filtro.Parse("*:Warning Runtime:Info Perf:Info Present:Info Frontend:Info Memory:Info Pipelines:Info Network.Room:Info App:Info");  // (rules apart by spaces)
    }
    mh4n::SetLogFilter(filtro);
    std::fprintf(stderr, "[log] the detailed log %s\n", detallado ? "on: every line, and the renderer's time a frame once a minute" : "off: warnings, errors and the summaries");
}
