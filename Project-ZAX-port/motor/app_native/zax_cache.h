// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
// MH4U-Project Zax (Zax, 0.4.73): the shader cache cleared at a start, when it was asked for (zax_cache.cpp)
#pragma once

#include <string>

// Before the runtime starts (zax_main.cpp): with <user>/cache/clear_at_start there, the compiled shaders (spirv.bin)
// and the GPU driver's own cache (driver*.bin) in <user>/cache/pipelines go, and the mark with them. The list of the
// pipelines earlier sessions drew and their vertex sources stay: this start compiles all of them again from it.
void zax_cache_al_iniciar(const std::string& user);
