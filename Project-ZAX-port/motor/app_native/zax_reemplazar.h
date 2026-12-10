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
