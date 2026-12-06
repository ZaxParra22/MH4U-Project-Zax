// THE PIPELINE LIST WITH NO GAME RUNNING (Project Zax, 0.4.53; Zax: «un botón precargar shaders y se haga el proceso sin
// ejecutar el juego»). Written for this package: nothing is copied from Azahar here.
//
// The renderer's device and its pipeline provider made exactly as a game's first draw makes them (NativeGpu's
// MakeRendererNow, with the same options: the same folder, workers and list), and nothing else: no guest memory, no code
// library, no draw. The provider compiles its list on its workers, every one of them (pipeline_progress.h says how far
// it is). When the list is done, or `stop` says so (asked ten times a second; may be empty), everything is let go and the
// provider writes its files as at the end of any session (the list, the SPIR-V store, the driver's blob): the game's next
// start finds them and makes its pipelines from the driver's blob.
//
// Header-only: it takes the renderer (gpu/native) and the provider's progress (gpu/pipeline), which the renderer's own
// library never links; the app and the tests, which link both, include it. Blocks until the end. Any thread; never while
// a renderer of a game lives in the process.
#pragma once

#include <algorithm>
#include <chrono>
#include <functional>
#include <memory>
#include <optional>
#include <thread>

#include "gpu/native/native_gpu.h"
#include "mh4n/log.h"
#include "mh4n/pipeline_progress.h"

namespace mh4n::gpu::native {

struct WarmedList {
    bool device = false;   // a Vulkan device was made, and the renderer on it
    bool listed = false;   // the provider had a list (an earlier session's draws) to compile
    bool stopped = false;  // `stop` ended it before the list was done
    u32 total = 0;         // keys in the list
    u32 done = 0;          // of them, built (or refused by the driver)
    u32 loaded = 0;        // shaders the builds found in the SPIR-V store
    u32 generated = 0;     // shaders compiled now
    double seconds = 0.0;  // how long the list took
};

inline WarmedList WarmPipelineList(const Options& options, const std::function<bool()>& stop) {
    // No game: no guest memory to give, no interrupt to take.
    struct NoGuest final : Host {
        u8* PhysicalPointer(u32, u32) override { return nullptr; }
        std::optional<u32> VirtualToPhysical(u32) override { return std::nullopt; }
        void SignalInterrupt(Interrupt, u64) override {}
        void Post(std::function<void()> work) override {
            if (work) work();
        }
    } host;
    NativeOptions native;  // (as the runner's factory fills them, of what the device and the provider take)
    native.options = options;
    native.register_write_log = false;
    native.force_ubershader = options.Has("--force-ubershader");
    native.lighting_fixup = options.GetString("--lighting-fixup", "auto");
    WarmedList out;
    const pipeline_progress::State before = pipeline_progress::Get();
    std::unique_ptr<NativeGpu> gpu = MakeNativeGpu(host, native);
    if (!gpu->MakeRendererNow()) {
        return out;
    }
    out.device = true;
    const pipeline_progress::State first = pipeline_progress::Get();
    if (!first.started) {  // (another provider than the caching one: it keeps no list)
        MH4N_LOG(Info, "NativeGpu", "the pipeline list alone: this provider keeps no list");
        return out;
    }
    MH4N_LOG(Info, "NativeGpu", "the pipeline list alone (no game): {} keys, {} of them ubershaders", first.total, first.fallbacks);
    const auto t0 = std::chrono::steady_clock::now();
    pipeline_progress::SetHurry(true);  // (nothing is drawn: the list may take every worker)
    for (;;) {
        const pipeline_progress::State p = pipeline_progress::Get();
        out.total = p.total;
        out.done = std::min(p.done, p.total);
        out.listed = p.total != 0;
        out.loaded = p.loaded - std::min(p.loaded, before.loaded);
        out.generated = p.generated - std::min(p.generated, before.generated);
        if (!p.compiling) {
            break;
        }
        if (stop && stop()) {
            out.stopped = true;
            break;
        }
        std::this_thread::sleep_for(std::chrono::milliseconds(100));
    }
    pipeline_progress::SetHurry(false);
    out.seconds = std::chrono::duration<double>(std::chrono::steady_clock::now() - t0).count();
    MH4N_LOG(Info, "NativeGpu", "the pipeline list alone: {} of {} keys {} in {:.1f} s ({} shaders loaded, {} generated)", out.done,
             out.total, out.stopped ? "when it was stopped" : "built", out.seconds, out.loaded, out.generated);
    gpu.reset();  // (the renderer goes away: its provider writes the list, the SPIR-V store and the driver's blob)
    return out;
}

}  // namespace mh4n::gpu::native
