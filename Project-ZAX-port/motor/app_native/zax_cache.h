// MH4U-Project Zax (Zax, 0.4.73): the shader cache cleared at a start, when it was asked for (zax_cache.cpp)
#pragma once

#include <string>

// Before the runtime starts (zax_main.cpp): with <user>/cache/clear_at_start there, the compiled shaders (spirv.bin)
// and the GPU driver's own cache (driver*.bin) in <user>/cache/pipelines go, and the mark with them. The list of the
// pipelines earlier sessions drew and their vertex sources stay: this start compiles all of them again from it.
void zax_cache_al_iniciar(const std::string& user);
