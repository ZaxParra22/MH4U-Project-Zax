// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
// Motor Zax: the phone as the engine sees it, and what the engine sizes by it (zax_device.c, Motor Zax 0.4.61).
// Read at each start, before the game's runtime: the memory (the RAM, the size the phone is sold as, its virtual RAM),
// the chip (maker and model), the cores and the GPU. The profile it gives sizes only memory and threads: no option of the
// player's changes and no effect is turned off, on a 2 GB phone as on a 16 GB one.
#pragma once

#include <stdbool.h>
#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

enum { ZAX_SWAP_NONE, ZAX_SWAP_RAM, ZAX_SWAP_STORAGE };  // virtual RAM: none, compressed in RAM (zram), on storage
enum { ZAX_GPU_OTHER, ZAX_GPU_ADRENO, ZAX_GPU_MALI, ZAX_GPU_IMMORTALIS, ZAX_GPU_POWERVR, ZAX_GPU_XCLIPSE };

typedef struct {
    // memory
    int64_t ram_mb;        // the RAM the system has (MemTotal)
    int ram_class_gb;      // the size the phone is sold as: 2, 3, 4, 6, 8, 12...
    int64_t swap_mb;       // virtual RAM (swap)
    int swap_kind;         // ZAX_SWAP_*
    bool low_ram;          // an Android Go phone (ro.config.low_ram)
    // chip
    char maker[24];        // "MediaTek", "Qualcomm", "Samsung", "Unisoc", "Google", ... ("" when unknown)
    char model[40];        // "MT6789", "SM7325", ... (the system's word for it)
    char name[40];         // "Helio G99", "Snapdragon 778G", ... where the engine knows it ("" else)
    int cores;
    char clusters[96];     // "2 x 2.20 + 6 x 2.00 GHz"
    char gpu[64];          // the Vulkan device's name
    int gpu_family;        // ZAX_GPU_*
    int api_level;
    // the profile (0: the runtime's own)
    int tier;              // 0: 2 GB or less, 1: 3 GB, 2: 4 GB, 3: 6 GB, 4: 8 GB, 5: 12 GB or more
    int trim_mb;           // the renderer lets go of what it does not use below this much of the system's memory
    int decode_threads;    // texture decoding
    int pipeline_workers;  // GPU pipeline building
    int vma_block_mb;      // the GPU allocator's blocks
    bool decay;            // freed memory back to the system within a second
    bool read_ahead;       // the game's code read into memory at its first picture
} ZaxDevice;

// Once, on the app's main thread before the game's runtime starts (after launch.txt's env=): reads the phone, sets the
// runtime's sizes (each only where launch.txt's env= did not), starts the memory guard and logs the [device] lines.
// gpu: the Vulkan device's name (zax_gpu_nombre), "" when none.
void zax_device_start(const char* gpu);
// What it read and chose (zeroed before zax_device_start)
const ZaxDevice* zax_device(void);
// (zax_pace_threads.c) the game showed its first picture: the code library is mapped by now
void zax_device_game_shown(void);

#ifdef __cplusplus
}
#endif
