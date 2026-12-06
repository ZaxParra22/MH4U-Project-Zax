// MH4U-Project Zax (Zax, 0.4.73): the shader cache cleared at a start (zax_cache.h). The runtime has the files open
// while it runs, so whatever asks for the clearing
// only leaves the mark; the next start deletes them before the runtime reads any.
#include "zax_cache.h"

#include <cstdint>
#include <cstdio>
#include <filesystem>
#include <system_error>

namespace fs = std::filesystem;

void zax_cache_al_iniciar(const std::string& user) {
    if (user.empty()) return;
    const fs::path cache = fs::path(user) / "cache", mark = cache / "clear_at_start";
    std::error_code ec;
    if (!fs::exists(mark, ec)) return;
    int files = 0;
    std::uintmax_t bytes = 0;
    for (const auto& entry : fs::directory_iterator(cache / "pipelines", ec)) {
        const std::string name = entry.path().filename().string();
        std::error_code fe;
        if (!entry.is_regular_file(fe) || (name != "spirv.bin" && name.rfind("driver", 0) != 0)) continue;
        const std::uintmax_t size = entry.file_size(fe);
        if (fs::remove(entry.path(), fe)) ++files, bytes += size;
    }
    fs::remove(mark, ec);
    std::fprintf(stderr, "[Info] App: the shader cache cleared, as asked: %d files (the SPIR-V and the driver's cache), "
                         "%.1f MB; every pipeline of the list is compiled again this time\n", files, bytes / 1048576.0);
}
