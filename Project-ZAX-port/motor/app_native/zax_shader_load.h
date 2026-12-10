// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
#pragma once
// (Project Zax, 0.4.41) The loading screen after Play (Java's ZaxShaderLoad, the screen in the style of «Archivos del
// juego»; the proposal: docs/propuestas/2026-11-24-carga-de-shaders.png). Included only by zax_main.cpp.
//
// The pipeline provider compiles, from its first draw on, the list of the pipelines the earlier sessions drew (mh4n
// pipeline_progress.h). While it does, a draw whose pipeline is not built yet is left out: after an update or a cleared
// cache the first minutes stutter and repeat frames. So the game waits for it once, at the start: once the list is known
// and still compiling, the Java screen comes up over the game, and while it is up the game's clock stands still (the game
// does not run, nothing to draw); it goes on when the list is done, the player taps «Jugar ya» (or the back key), or the
// screen goes away for any other reason (the rest then compiles behind the game, as before). The screen shows how far it
// is: the list's keys built of its total, and the shaders the builds found compiled in the SPIR-V store (loaded) or
// compiled now (generated). Once done, nothing more is held for the rest of the session.
// (0.4.41 r3) The game is held only while the screen says it is up (screenShown): the screen no longer covers the start
// before the game's first draw (nothing of the engine's is hidden behind it), and without the screen nothing waits.
// (0.4.53, Zax: «donde aparece el botón jugar que se añada un botón precargar shaders y se haga el proceso sin ejecutar
// el juego, no al ejecutar») The launcher's «Precargar shaders» starts this app with the argument "precarga-shaders":
// then no game is started at all (no code library, no runtime), only the renderer's Vulkan device and its pipeline
// provider (mh4n gpu/native/warm_list.h), which compiles its list on every worker while the same Java screen shows how
// far it is; its button stops it. At the end the provider writes its files and a mark is left beside them
// (precarga.txt: this app's version, the system's build, the list's size, the driver's blob's size). A start of the game
// that finds the mark good (the same version and system, the blob still there) does not wait for the list nor show the
// screen: its pipelines come out of the driver's blob behind the game. Without a good mark the start is 0.4.41's.
#include <jni.h>
#include <sys/system_properties.h>

#include <atomic>
#include <chrono>
#include <cstdarg>
#include <cstdint>
#include <cstdio>
#include <filesystem>
#include <fstream>
#include <string>

#include "gpu/native/warm_list.h"
#include "mh4n/options.h"
#include "mh4n/pipeline_progress.h"
#include "zax_version.h"

namespace zax_shader_load {
inline std::atomic<bool> play_now{false};   // the player's «Jugar ya»
inline std::atomic<bool> finished{false};   // the hold is over (done, let go, or never needed)
inline std::atomic<bool> screen_up{false};  // the Java screen is shown over the game (only then the game waits)
inline bool holding = false;                // (the app's thread) the game's clock is stopped by it
inline uint64_t next_note_ms = 0;           // (the app's thread) the next line of how far it is, while it waits
/// A line in log.txt (stderr, as the app's other "[Info] App:" lines) and in Android's log (Anotar).
inline void Note(const char* fmt, ...) __attribute__((format(printf, 1, 2)));
inline void Note(const char* fmt, ...) {
    char line[256];
    va_list ap;
    va_start(ap, fmt);
    std::vsnprintf(line, sizeof line, fmt, ap);
    va_end(ap);
    std::fprintf(stderr, "[Info] App: Shaders: %s\n", line);
    Anotar("Shaders: %s", line);
}
inline uint64_t NowMs() {
    return static_cast<uint64_t>(std::chrono::duration_cast<std::chrono::milliseconds>(
                                     std::chrono::steady_clock::now().time_since_epoch()).count());
}

/// Each turn of the app's loop. `background`: the app is away and the clock stopped for that (the foreground puts it
/// back): this one then neither stops nor starts it.
inline void Step(mh4n::Runtime* rt, bool background) {
    if (finished.load(std::memory_order_relaxed) || rt == nullptr) return;
    const mh4n::pipeline_progress::State p = mh4n::pipeline_progress::Get();
    const bool let_go = play_now.load(std::memory_order_relaxed);
    const bool gone = holding && !screen_up.load(std::memory_order_relaxed);  // (the screen went away)
    if (let_go || gone || (p.started && !p.compiling)) {
        if (holding && !background) rt->Clock().Resume();
        if (holding) mh4n::pipeline_progress::SetHurry(false);
        holding = false;
        finished.store(true, std::memory_order_relaxed);
        Note("%s (%u of %u from the list; %u loaded, %u generated)",
             let_go ? "the player went on before the list was done"
             : gone ? "the screen went away before the list was done"
                    : "the list is ready",
             p.done, p.total, p.loaded, p.generated);
        return;
    }
    if (p.started && p.compiling && !holding && !background && screen_up.load(std::memory_order_relaxed)) {
        rt->Clock().Pause();
        mh4n::pipeline_progress::SetHurry(true);  // (nothing drawn meanwhile: the list may take every worker)
        holding = true;
        next_note_ms = NowMs() + 5000;
        Note("the game waits while the list compiles (%u of %u keys, %u of %u ubershaders; %u loaded, %u generated)",
             p.done, p.total, p.fallbacks_done, p.fallbacks, p.loaded, p.generated);
    } else if (holding && NowMs() >= next_note_ms) {
        next_note_ms = NowMs() + 5000;
        Note("%u of %u keys, %u of %u ubershaders (%u loaded, %u generated, %u building)", p.done, p.total,
             p.fallbacks_done, p.fallbacks, p.loaded, p.generated, p.building);
    }
}
/// The foreground's resume must not start the game while the list holds it.
inline bool Holding() { return holding; }

// ---- (0.4.53) «Precargar shaders»: the list alone, with no game ----
inline std::atomic<int> preload_mode{0};    // 1: this run compiles the list alone (no game is started)
// 0 under way, 1 the list is compiled and written, 2 stopped before its end, 3 no list yet (the game was never played),
// 4 no Vulkan device
inline std::atomic<int> preload_result{0};

inline std::filesystem::path MarkPath(const std::string& user) {
    return std::filesystem::path(user) / "cache" / "pipelines" / "precarga.txt";
}
/// The system's build (a system update brings another driver, whose blob is another).
inline std::string SystemBuild() {
    char value[PROP_VALUE_MAX] = {};
    __system_property_get("ro.build.fingerprint", value);
    return value;
}
/// The bytes of the driver's blobs in the provider's folder (driver-*.bin), 0 without one.
inline std::uintmax_t BlobBytes(const std::string& user) {
    std::uintmax_t bytes = 0;
    std::error_code ec;
    for (const auto& e : std::filesystem::directory_iterator(MarkPath(user).parent_path(), ec)) {
        const std::string name = e.path().filename().string();
        if (name.rfind("driver-", 0) != 0) continue;
        std::error_code fe;
        const std::uintmax_t size = std::filesystem::file_size(e.path(), fe);
        if (!fe) bytes += size;
    }
    return bytes;
}
/// The mark's value of `key` ("" without the mark or the key).
inline std::string MarkValue(const std::string& user, const std::string& key) {
    std::ifstream in(MarkPath(user));
    std::string line;
    while (std::getline(in, line)) {
        if (!line.empty() && line.back() == '\r') line.pop_back();
        if (line.rfind(key + "=", 0) == 0) return line.substr(key.size() + 1);
    }
    return {};
}
/// The list was compiled alone by this version on this system and the driver's blob it left is still there: the keys it
/// had, 0 when not.
inline unsigned Preloaded(const std::string& user) {
    if (MarkValue(user, "version") != ZAX_APP_VERSION || MarkValue(user, "sistema") != SystemBuild()) return 0;
    const std::string keys = MarkValue(user, "claves"), blob = MarkValue(user, "blob");
    const unsigned long long recorded = blob.empty() ? 0 : std::strtoull(blob.c_str(), nullptr, 10);
    if (recorded == 0 || BlobBytes(user) < recorded) return 0;  // (the cache was cleared, or the driver keeps no blob)
    return keys.empty() ? 0 : static_cast<unsigned>(std::strtoul(keys.c_str(), nullptr, 10));
}
/// The game's start: with a good mark nothing waits for the list and the screen never comes up.
/// (0.2.0-beta 132, Zax: «carga de shaders dorada: ya no aparece. Restáurala») The mark no longer ends the watch: it set
/// `finished`, and Java's golden bar (ZaxShaderLoad, since 0.4.64-65) never came up after a «Precargar shaders», though
/// the list is still built at the start, out of the driver's blob. Nothing waits for it, as before (nothing holds the
/// game since 0.4.64: the hold needs the screen up, screenShown, which the bar never says), and the bar shows how far it
/// is until it is done, quicker than before.
inline std::atomic<unsigned> preloaded_keys{0};  // (135) the keys of a good «Precargar shaders» mark, 0 without one
inline void StartOfGame(const std::string& user) {
    const unsigned keys = Preloaded(user);
    preloaded_keys.store(keys, std::memory_order_relaxed);
    if (keys == 0) return;
    Note("precargados con esta versión (%u claves): la lista sale del blob del controlador, detrás del juego; la barra "
         "dorada dice cuánto falta",
         keys);
}
/// «Precargar shaders», on the thread that would run the game: the list alone until it is done or the screen's button
/// (playNow) stops it. The app ends after it (status 0: nothing to report as a failure of the game).
inline int Preload(const mh4n::Options& options, const std::string& user) {
    Note("precarga: la lista sola, sin iniciar el juego");
    const mh4n::gpu::native::WarmedList w = mh4n::gpu::native::WarmPipelineList(
        options, [] { return play_now.load(std::memory_order_relaxed); });
    const int result = !w.device ? 4 : !w.listed ? 3 : w.stopped ? 2 : 1;
    std::error_code ec;
    std::filesystem::create_directories(MarkPath(user).parent_path(), ec);
    // (a run stopped half-way leaves an earlier whole run's mark as it is: the driver's blob still holds that run)
    if (result == 1) {
        const std::uintmax_t blob = BlobBytes(user);
        std::ofstream out(MarkPath(user), std::ios::trunc);
        out << "version=" << ZAX_APP_VERSION << "\nsistema=" << SystemBuild() << "\nclaves=" << w.total << "\nhechas="
            << w.done << "\nblob=" << blob << "\nsegundos=" << static_cast<long long>(w.seconds) << "\n";
        Note("precarga terminada: %u de %u claves en %.0f s (%u shaders cargados, %u generados); el blob del controlador, %llu KiB%s",
             w.done, w.total, w.seconds, w.loaded, w.generated, static_cast<unsigned long long>(blob / 1024),
             blob == 0 ? " (este controlador no guarda ninguno: el próximo inicio compila igual)" : "");
    } else {
        Note("precarga: %s (%u de %u claves)", result == 4 ? "sin dispositivo Vulkan" : result == 3 ? "aún no hay lista (el juego no se ha jugado)"
                                               : "detenida antes de terminar; lo compilado queda guardado", w.done, w.total);
    }
    {   // (how this run ended, for the launcher: Java's ZaxShaderMark.outcome)
        std::ofstream last(MarkPath(user).parent_path() / "precarga-ultimo.txt", std::ios::trunc);
        last << "resultado=" << result << "\nhechas=" << w.done << "\nclaves=" << w.total << "\nsegundos="
             << static_cast<long long>(w.seconds) << "\n";
    }
    preload_result.store(result, std::memory_order_relaxed);
    finished.store(true, std::memory_order_relaxed);
    return 0;
}
}  // namespace zax_shader_load

// [0] 1 the provider has read its files, [1] 1 it still compiles the list, [2] keys built, [3] keys in the list,
// [4] shaders loaded, [5] shaders generated, [6] 1 the hold is over, [7] the game's frames shown so far,
// (0.4.41 r3) [8] the list's ubershaders, [9] those built, [10] builds under way on the workers.
// (0.4.53) [11] 1 this run is «Precargar shaders» (the list alone, no game), [12] how it ended (preload_result).
// (135) [13] the keys a good «Precargar shaders» left (0: none): the bar then waits before it shows.
extern "C" JNIEXPORT jintArray JNICALL Java_com_mh4u_projectzax_ZaxShaderLoad_state(JNIEnv* env, jclass) {
    const mh4n::pipeline_progress::State p = mh4n::pipeline_progress::Get();
    // (the background queue also carries the fallbacks the game asked for meanwhile: the count can pass the list's size)
    const uint32_t done = p.total != 0 && p.done > p.total ? p.total : p.done;
    const uint32_t ubers_done = p.fallbacks_done > p.fallbacks ? p.fallbacks : p.fallbacks_done;
    const jint out[14] = {p.started ? 1 : 0, p.compiling ? 1 : 0, static_cast<jint>(done), static_cast<jint>(p.total),
                          static_cast<jint>(p.loaded), static_cast<jint>(p.generated),
                          zax_shader_load::finished.load(std::memory_order_relaxed) ? 1 : 0,
                          static_cast<jint>(g_zax_cuadros & 0x7fffffff), static_cast<jint>(p.fallbacks),
                          static_cast<jint>(ubers_done), static_cast<jint>(p.building),
                          zax_shader_load::preload_mode.load(std::memory_order_relaxed),
                          zax_shader_load::preload_result.load(std::memory_order_relaxed),
                          static_cast<jint>(zax_shader_load::preloaded_keys.load(std::memory_order_relaxed))};
    jintArray array = env->NewIntArray(14);
    if (array != nullptr) env->SetIntArrayRegion(array, 0, 14, out);
    return array;
}
extern "C" JNIEXPORT void JNICALL Java_com_mh4u_projectzax_ZaxShaderLoad_playNow(JNIEnv*, jclass) {
    zax_shader_load::play_now.store(true, std::memory_order_relaxed);
}
// (0.4.41 r3) The screen is up over the game (its page drawn) or gone: the game waits only while it is up.
extern "C" JNIEXPORT void JNICALL Java_com_mh4u_projectzax_ZaxShaderLoad_screenShown(JNIEnv*, jclass, jboolean up) {
    zax_shader_load::screen_up.store(up == JNI_TRUE, std::memory_order_relaxed);
    zax_shader_load::Note("the loading screen %s", up == JNI_TRUE ? "is up" : "is gone");
}
