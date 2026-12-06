// How far the start's pipeline list is compiled (gpu/pipeline/caching_provider.cpp), for the app's plate "Building
// shaders" (1.0's S30): the list is the pipelines the earlier sessions drew, compiled on the workers from the start so a
// draw finds its own pipeline ready; a session whose list is long or whose driver cache is cold (a first start, a cleared
// cache, a new driver) compiles for seconds or minutes, and its draws without a pipeline yet are left out meanwhile.
#pragma once

#include <cstdint>

namespace mh4n::pipeline_progress {

struct State {
    uint32_t done = 0;       // keys of the list built (or refused by the driver) so far
    uint32_t total = 0;      // keys in the list
    bool compiling = false;  // the list is still being compiled
    // (Project Zax, 0.4.41: the loading screen after Play, Java's ZaxShaderLoad) the shaders (stages) the builds found
    // already compiled in the SPIR-V store, and those compiled now (glslang): since the provider was made
    uint32_t loaded = 0;
    uint32_t generated = 0;
    bool started = false;    // the provider has read its files (the list's size is known; 0 without one)
    // (0.4.41 r3) The list's fallbacks (its ubershaders: first in the list) and how many of them are built: after an
    // update that changed the shaders, a phone's driver can take a minute over the first of them, with nothing else of
    // the list moving meanwhile (an Adreno 642L: 50 s). And the builds under way on the workers now.
    uint32_t fallbacks = 0;
    uint32_t fallbacks_done = 0;
    uint32_t building = 0;
};

// Any thread.
State Get();

// (Project Zax, 0.4.41 r3) While the loading screen after Play holds the game (nothing is drawn, nothing urgent), the
// list may take every worker instead of all but one. Any thread.
void SetHurry(bool on);

}  // namespace mh4n::pipeline_progress
