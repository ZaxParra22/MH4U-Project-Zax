// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
// MH4U-Project Zax (Zax, 0.4.73): when the GPU stops answering (zax_caida.cpp)
#pragma once

// The GPU's device is lost (the renderer's driver hook, on whichever thread saw it; `where`: what said so): the line in
// the log, and the process ends at once instead of freezing on its last picture
[[noreturn]] void zax_gpu_perdida(const char* where);
