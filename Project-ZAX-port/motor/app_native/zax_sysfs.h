// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
// Motor Zax: the small files of /proc and /sys that the watch (zax_pace_watch.c) and the threads' placing
// (zax_pace_threads.c) read: a whole file as text, the number it holds, how many lines it has, the value under a key.
// All of them answer -1 (or false) when the file is not there or not readable by an app: nothing here is required.
#pragma once

#include <errno.h>
#include <stdbool.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/types.h>

// The file into buf (NUL-ended, at most size - 1 bytes); its length, or -1
static inline ssize_t zax_sys_text(const char *path, char *buf, size_t size) {
    FILE *f = fopen(path, "re");
    buf[0] = 0;
    if (f == NULL) return -1;
    const size_t got = fread(buf, 1, size - 1, f);
    const bool failed = ferror(f) != 0;
    fclose(f);
    buf[got] = 0;
    return failed && got == 0 ? -1 : (ssize_t)got;
}

// The number in the file; for "index, value" files the one after the comma. -1 when there is none.
static inline long zax_sys_number(const char *path) {
    char text[64];
    if (zax_sys_text(path, text, sizeof text) <= 0) return -1;
    const char *comma = strrchr(text, ','), *from = comma != NULL ? comma + 1 : text;
    char *end = NULL;
    errno = 0;
    const long value = strtol(from, &end, 10);
    return end == from || errno != 0 ? -1 : value;
}

// How many lines the file has (/proc/self/maps: one per mapping); -1 when it cannot be read
static inline long zax_sys_lines(const char *path) {
    FILE *f = fopen(path, "re");
    if (f == NULL) return -1;
    char chunk[1 << 13];
    long lines = 0;
    for (size_t got; (got = fread(chunk, 1, sizeof chunk, f)) > 0;)
        for (const char *at = chunk, *end = chunk + got; (at = memchr(at, '\n', (size_t)(end - at))) != NULL; at++) lines++;
    fclose(f);
    return lines;
}

// The number after "key:" on its line ("VmRSS:   81234 kB" gives 81234); -1 when the key is not there
static inline long zax_sys_field(const char *path, const char *key) {
    FILE *f = fopen(path, "re");
    if (f == NULL) return -1;
    char line[256], name[64];
    long value = -1, v = 0;
    while (value < 0 && fgets(line, sizeof line, f) != NULL)
        if (sscanf(line, "%63[^:]: %ld", name, &v) == 2 && strcmp(name, key) == 0) value = v;
    fclose(f);
    return value;
}
