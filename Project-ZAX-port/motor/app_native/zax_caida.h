// MH4U-Project Zax (Zax, 0.4.73): when the GPU stops answering (zax_caida.cpp)
#pragma once

// The GPU's device is lost (the renderer's driver hook, on whichever thread saw it; `where`: what said so): the line in
// the log, and the process ends at once instead of freezing on its last picture
[[noreturn]] void zax_gpu_perdida(const char* where);
