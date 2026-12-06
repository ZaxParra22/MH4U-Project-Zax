// Motor Zax: host test of the phone's profile (zax_device.c) with made-up phones (run_zax_device_test.sh builds each one's
// files: meminfo, swaps, the cores' clocks; their system properties come as PROP_<name> variables).
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>
#include "zax_device.h"

int __system_property_get(const char *name, char *value) {
    char key[128] = "PROP_";
    size_t o = strlen(key);
    for (const char *c = name; *c && o < sizeof key - 1; c++) key[o++] = *c == '.' ? '_' : *c;
    key[o] = 0;
    const char *v = getenv(key);
    snprintf(value, 92, "%s", v ? v : "");
    return (int)strlen(value);
}
int android_get_device_api_level(void) { return getenv("TEST_API") ? atoi(getenv("TEST_API")) : 34; }
int64_t zax_now_ns(void) {
    struct timespec ts;
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return (int64_t)ts.tv_sec * 1000000000ll + ts.tv_nsec;
}
const char *zax_env(const char *name, const char *old_name) {
    const char *v = getenv(name);
    return v || !old_name ? v : getenv(old_name);
}

int main(void) {
    zax_device_start(getenv("TEST_GPU") ? getenv("TEST_GPU") : "");
    const ZaxDevice *d = zax_device();
    printf("class=%d tier=%d trim=%d decode=%d workers=%d vma=%d decay=%d readahead=%d swap=%d gpu=%d maker=%s model=%s name=%s "
           "clusters=%s env_lowmem=%s env_decode=%s env_vma=%s\n",
           d->ram_class_gb, d->tier, d->trim_mb, d->decode_threads, d->pipeline_workers, d->vma_block_mb, d->decay, d->read_ahead,
           d->swap_kind, d->gpu_family, d->maker, d->model, d->name, d->clusters, getenv("MH4N_LOWMEM_MB") ?: "-",
           getenv("MH4N_DECODE_THREADS") ?: "-", getenv("MH4N_VMA_BLOCK_MB") ?: "-");
    return 0;
}
