// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
// MH4U-Project Zax (PC): a file written beside its place takes it, the old one gone. POSIX's rename() replaces the file
// that is there; Windows' rename() refuses when one is there, so on the PC every setting the menu wrote was lost
// (mh4u.ini and mh4u-app.ini stayed as they were): MoveFileExW replaces it there.
#pragma once

#include <cstdio>
#include <string>

#ifdef _WIN32
#ifndef NOMINMAX
#define NOMINMAX
#endif
#ifndef WIN32_LEAN_AND_MEAN
#define WIN32_LEAN_AND_MEAN
#endif
#include <windows.h>
#endif

// `de` (UTF-8) in the place of `a` (UTF-8): 0 when done, as rename()
inline int zax_reemplazar(const char* de, const char* a) {
#ifdef _WIN32
    const auto ancho = [](const char* s) {
        const int n = MultiByteToWideChar(CP_UTF8, 0, s, -1, nullptr, 0);
        std::wstring w(n > 0 ? static_cast<size_t>(n - 1) : 0, L'\0');
        if (n > 1) MultiByteToWideChar(CP_UTF8, 0, s, -1, w.data(), n);
        return w;
    };
    return MoveFileExW(ancho(de).c_str(), ancho(a).c_str(), MOVEFILE_REPLACE_EXISTING | MOVEFILE_WRITE_THROUGH) ? 0 : -1;
#else
    return std::rename(de, a);
#endif
}
