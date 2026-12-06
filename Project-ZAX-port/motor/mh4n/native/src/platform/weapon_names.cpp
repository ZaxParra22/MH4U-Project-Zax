// The weapons' names for the weapon tree, from the game's RomFS (weapon_names.h).
#include "platform/weapon_names.h"

#include <algorithm>
#include <chrono>
#include <cstdlib>
#include <cstring>
#include <map>
#include <memory>
#include <mutex>
#include <thread>

#include "gpu/native/hd_textures.h"
#include "gpu/texture/cityhash.h"
#include "gpu/texture/formats.h"
#include "mh4n/log.h"
#include "mh4n/registry.h"
#include "mh4n/runtime.h"
#include "platform/monster_names.h"
#include "platform/zax_tex_decode.h"
#include "services/fs/game_romfs.h"
#include "weapon_tree.h"

namespace mh4n::platform::weapon_names {

namespace {

constexpr const char* kLog = "Frontend";
// each class's message file, in equipment type order (7 ... 20)
constexpr const char* kFiles[] = {"LswordName", "SwordName", "HammerName", "LanceName", "LightName", "HeavyName",
                                  "Lsword2Name", "AxeName", "Lance2Name", "BowName", "WswordName", "Hammer2Name",
                                  "RodName", "GaxeName"};
constexpr int kFirstType = 7, kClasses = 14;
// the weapons' cells of the icon sheet's large icons, in weapon_tree_panel.h's WeaponClass order (the game's table at
// 0x00fb811b, by equipment type 7 ... 20: 55 57 59 61 63 65 56 67 62 66 58 60 68 69)
constexpr int kIconCells[kClasses] = {55, 56, 57, 58, 59, 60, 61, 62, 63, 65, 66, 67, 68, 69};
constexpr int kIconSide = 96;  // a cell as the app gets it (the sheet's 24 pixels, each made 4 x 4)

std::mutex g_mutex;
std::map<int, std::vector<std::vector<std::string>>> g_names;  // (a language read; empty while being read, or none)
std::map<int, std::vector<std::string>> g_items;               // (the items' names, by id)
std::map<int, std::vector<std::uint8_t>> g_icons;              // (the classes' icons, kIconSide a side, side by side)
std::map<int, std::vector<std::uint8_t>> g_sheet;              // (0.4.55: the sheet's item area, kSheetW x kSheetH)
std::map<int, bool> g_started;
constexpr int kSheetW = 240, kSheetH = 288, kSheetTop = 208;

std::string Trim(std::string s) {
    while (!s.empty() && (s.back() == ' ' || s.back() == '\n' || s.back() == '\r')) s.pop_back();
    std::size_t i = 0;
    while (i < s.size() && s[i] == ' ') ++i;
    return s.substr(i);
}

// The weapons' icons of the game's icon sheet <language>\lyt\common\texture\cmn_icon_GSM_NOMIP (a TEX: +8 the
// levels in bits 0-5, the width in 6-18 and the height in 19-31, +12 the format in bits 8-15, 0x10 the console's IA4;
// one level, its texels the last width x height bytes): its large icons from y 208, 24 pixels a cell, ten a row, which
// the game tints by rarity. Each weapon's cell, made kIconSide a side with whole pixels, side by side, RGBA.
bool ReadIcons(const fs::GameRomFsFile& arc, const char* lang, std::vector<std::uint8_t>* out,
               std::vector<std::uint8_t>* sheet = nullptr) {
    std::vector<unsigned char> t;
    if (!monster_names::ArcFile(arc, std::string(lang) + "\\lyt\\common\\texture\\cmn_icon_GSM_NOMIP", &t) || t.size() < 20 ||
        std::memcmp(t.data(), "TEX", 4) != 0)
        return false;
    auto le32 = [&](std::size_t at) { return std::uint32_t{t[at]} | t[at + 1] << 8 | t[at + 2] << 16 | std::uint32_t{t[at + 3]} << 24; };
    const std::uint32_t b = le32(8), c = le32(12);
    const std::uint32_t w = (b >> 6) & 0x1fff, h = (b >> 19) & 0x1fff;
    if ((b & 0x3f) != 1 || ((c >> 8) & 0xff) != 0x10 || w != 256 || h != 512 || t.size() < 16 + std::size_t{w} * h) return false;
    // (IA4: a byte a texel, its intensity in the high four bits and its alpha in the low four; 8 x 8 tiles in rows, the
    // texels of a tile in Morton order)
    const unsigned char* texels = t.data() + t.size() - std::size_t{w} * h;
    auto texel = [&](std::uint32_t x, std::uint32_t y, std::uint8_t* out) {
        std::uint32_t m = 0;
        for (int bit = 0; bit < 3; ++bit) m |= ((x >> bit) & 1) << (2 * bit) | ((y >> bit) & 1) << (2 * bit + 1);
        const unsigned char v = texels[((y / 8) * (w / 8) + x / 8) * 64 + m];
        out[0] = out[1] = out[2] = static_cast<std::uint8_t>((v >> 4) * 17), out[3] = static_cast<std::uint8_t>((v & 15) * 17);
    };
    constexpr int cell = 24, top = 208, k = kIconSide / cell;
    out->assign(std::size_t{kIconSide} * kIconSide * kClasses * 4, 0);
    for (int j = 0; j < kClasses; ++j) {
        const int cx = kIconCells[j] % 10 * cell, cy = top + kIconCells[j] / 10 * cell;
        for (int y = 0; y < kIconSide; ++y)
            for (int x = 0; x < kIconSide; ++x)
                texel(cx + x / k, cy + y / k, &(*out)[(std::size_t(y) * kIconSide * kClasses + j * kIconSide + x) * 4]);
    }
    if (sheet != nullptr) {  // (0.4.55) the item area as it is, a texel a pixel
        sheet->assign(std::size_t{kSheetW} * kSheetH * 4, 0);
        for (int y = 0; y < kSheetH; ++y)
            for (int x = 0; x < kSheetW; ++x) texel(x, kSheetTop + y, &(*sheet)[(std::size_t(y) * kSheetW + x) * 4]);
    }
    return true;
}

// The items' names (the recipes' materials), one text an id: <language>\msg\itemName_<language>
bool ReadItems(const fs::GameRomFsFile& arc, const char* lang, std::vector<std::string>* out) {
    std::vector<unsigned char> lmd;
    if (!monster_names::ArcFile(arc, std::string(lang) + "\\msg\\itemName_" + lang, &lmd)) return false;
    if (!monster_names::LmdTexts(lmd, out)) return false;
    for (std::string& s : *out) s = Trim(s);
    return true;
}

}  // namespace

bool Read(int language, std::vector<std::vector<std::string>>* names, std::string* why) {
    const char* lang = monster_names::Folder(language);
    if (!lang) return *why = "no texts in that language", false;
    const std::string arc_path = std::string(lang) + "/data/core_common.arc";
    fs::GameRomFsFile arc;
    if (!fs::OpenGameRomFsFile(arc_path, &arc, why)) return false;
    const char* where = arc.update ? "the update's RomFS" : "the game's RomFS";
    names->assign(kClasses, {});
    for (int c = 0; c < kClasses; ++c) {
        const std::string file = std::string(lang) + "\\msg\\" + kFiles[c] + "_" + lang;
        std::vector<unsigned char> lmd;
        if (!monster_names::ArcFile(arc, file, &lmd)) return *why = arc_path + " of " + where + " has no " + file, false;
        if (!monster_names::LmdTexts(lmd, &(*names)[c])) return *why = file + " of " + where + " can't be read", false;
        for (std::string& s : (*names)[c]) s = Trim(s);
    }
    *why = arc_path + " of " + where;
    return true;
}

void Prepare(int language) {
    if (!monster_names::Folder(language)) return;
    {
        std::lock_guard lock(g_mutex);
        if (g_started[language]) return;
        g_started[language] = true;
    }
    std::thread([language]() {
        std::vector<std::vector<std::string>> names;
        std::vector<std::string> items;
        std::vector<std::uint8_t> icons, sheet;
        std::string why;
        const auto t0 = std::chrono::steady_clock::now();
        const bool ok = Read(language, &names, &why);
        if (ok) {  // (the recipes' items and the classes' icons, from the same file)
            const char* lang = monster_names::Folder(language);
            fs::GameRomFsFile arc;
            std::string why2;
            if (fs::OpenGameRomFsFile(std::string(lang) + "/data/core_common.arc", &arc, &why2)) {
                if (!ReadItems(arc, lang, &items)) items.clear();
                if (!ReadIcons(arc, lang, &icons, &sheet)) icons.clear(), sheet.clear();
            }
        }
        if (!ok && why == "no game runs") {  // (too early: again on a later call)
            std::lock_guard lock(g_mutex);
            g_started.erase(language);
            return;
        }
        const double ms = std::chrono::duration<double, std::milli>(std::chrono::steady_clock::now() - t0).count();
        if (ok) {
            std::size_t count = 0;
            for (const auto& c : names) count += c.size();
            MH4N_LOG(Info, kLog, "weapon names: {} in {}, from {} ({:.1f} ms): {} ... {}; {} items, {}", count,
                     monster_names::Folder(language), why, ms, names[0].size() > 1 ? names[0][1] : std::string(),
                     names.back().empty() ? std::string() : names.back().back(), items.size(),
                     icons.empty() ? "no icons (drawn ones)" : "the game's icons");
        } else {
            MH4N_LOG(Warning, kLog, "weapon names: none in {} ({})", monster_names::Folder(language), why);
        }
        std::lock_guard lock(g_mutex);
        g_names[language] = std::move(names);
        g_items[language] = std::move(items);
        g_icons[language] = std::move(icons);
        g_sheet[language] = std::move(sheet);
    }).detach();
}

std::string Item(int language, int id) {
    std::lock_guard lock(g_mutex);
    const auto it = g_items.find(language);
    if (it == g_items.end() || id <= 0 || id >= static_cast<int>(it->second.size())) return {};
    return it->second[id];
}

bool Icons(int language, std::vector<std::uint8_t>* rgba, int* cell) {
    std::lock_guard lock(g_mutex);
    const auto it = g_icons.find(language);
    if (it == g_icons.end() || it->second.empty()) return false;
    *rgba = it->second;
    *cell = kIconSide;
    return true;
}

bool ItemSheet(int language, std::vector<std::uint8_t>* rgba, int* width, int* height) {
    std::lock_guard lock(g_mutex);
    const auto it = g_sheet.find(language);
    if (it == g_sheet.end() || it->second.empty()) return false;
    *rgba = it->second;
    *width = kSheetW, *height = kSheetH;
    return true;
}

// ── (0.4.55, Motor Zax) any texture of the game, and its text font (weapon_names.h) ───────────────────────────────────
namespace {

struct GameArt {
    int state = 0;  // 0 being read, 1 read, 2 none
    std::vector<std::uint8_t> pixels;
    std::vector<std::int32_t> glyphs;
    int width = 0, height = 0, size = 0;
    int game_width = 0, game_height = 0;  // (0.4.56) the game's own size of it: `width` is the pack's when it has it
};
std::map<std::string, GameArt> g_art;  // (g_mutex) by "archive|name"; "font|<language>" the font

std::string WithLanguage(std::string text, const char* lang) {
    for (std::size_t at = text.find("%L"); at != std::string::npos; at = text.find("%L", at)) text.replace(at, 2, lang);
    return text;
}

// What `key` has: false while it is being read (the first call starts `read` on a thread of its own) or with none; a
// reading that found no game running is forgotten, to be tried again.
template <typename Read>
bool TakeArt(const std::string& key, GameArt* out, Read read) {
    {
        std::lock_guard lock(g_mutex);
        const auto it = g_art.find(key);
        if (it != g_art.end()) {
            if (it->second.state != 1) return false;
            *out = std::move(it->second);
            g_art.erase(it);
            return true;
        }
        g_art[key];
    }
    std::thread([key, read]() {
        GameArt art;
        std::string why;
        const auto t0 = std::chrono::steady_clock::now();
        art.state = read(&art, &why) ? 1 : 2;
        const double ms = std::chrono::duration<double, std::milli>(std::chrono::steady_clock::now() - t0).count();
        if (art.state == 1) {
            MH4N_LOG(Info, kLog, "game art: {} read from the game ({} x {}, {:.1f} ms)", key, art.width, art.height, ms);
        } else {
            art = GameArt{};  // (all of it let go: none, state 2)
            art.state = 2;
            MH4N_LOG(Warning, kLog, "game art: no {} ({})", key, why);
        }
        std::lock_guard lock(g_mutex);
        if (art.state == 2 && why == "no game runs") g_art.erase(key);  // (too early: again on a later call)
        else g_art[key] = std::move(art);
    }).detach();
    return false;
}

// ── (0.4.56, Motor Zax) what the port itself draws with the game's pieces, from the player's texture pack when it has
// them: the same packs, parts and rules as the game's own textures (gpu/native/hd_textures.h), looked up by the same
// number (the pack's file name), read in place. The packs are those chosen when the game started.
// (never destroyed: a reading's own thread may still hold them when the process ends)
std::mutex& g_hd_mutex = *new std::mutex;
gpu::native::HdTextures* g_hd = nullptr;  // (g_hd_mutex)
bool g_hd_asked = false;                  // (g_hd_mutex)
// the most pixels of a pack's image handed to the app: a sheet's, and the font's page (whose letters gain the most)
constexpr std::size_t kMostSheetPixels = 1024u * 2048u, kMostPagePixels = 2048u * 2048u;

bool PicaFormat(std::uint32_t tex_format, gpu::texture::Format* out) {
    using gpu::texture::Format;
    switch (tex_format) {
    case 1: *out = Format::RGBA4; return true;
    case 2: *out = Format::RGB5A1; return true;
    case 3: *out = Format::RGBA8; return true;
    case 11: *out = Format::ETC1; return true;
    case 12: *out = Format::ETC1A4; return true;
    case 14: *out = Format::A4; return true;
    case 15: *out = Format::I4; return true;
    case 16: *out = Format::IA4; return true;
    default: return false;
    }
}

// Half the size: each pixel the mean of four (the colour weighed by its alpha, so an edge keeps its colour).
void Halve(std::vector<std::uint8_t>* rgba, std::uint32_t* width, std::uint32_t* height) {
    const std::uint32_t w = *width / 2, h = *height / 2;
    std::vector<std::uint8_t> out(static_cast<std::size_t>(w) * h * 4);
    for (std::uint32_t y = 0; y < h; ++y) {
        for (std::uint32_t x = 0; x < w; ++x) {
            std::uint32_t sum[3] = {0, 0, 0}, alpha = 0;
            for (std::uint32_t k = 0; k < 4; ++k) {
                const std::uint8_t* p = &(*rgba)[((2 * y + k / 2) * static_cast<std::size_t>(*width) + 2 * x + k % 2) * 4];
                for (int c = 0; c < 3; ++c) sum[c] += std::uint32_t{p[c]} * p[3];
                alpha += p[3];
            }
            std::uint8_t* o = &out[(static_cast<std::size_t>(y) * w + x) * 4];
            for (int c = 0; c < 3; ++c) o[c] = static_cast<std::uint8_t>(alpha ? (sum[c] + alpha / 2) / alpha : 0);
            o[3] = static_cast<std::uint8_t>((alpha + 2) / 4);
        }
    }
    *rgba = std::move(out);
    *width = w, *height = h;
}

// The pack's image of the texture `tex` (a TEX file), RGBA upright, a whole number of pixels a texel and `most`
// pixels at most (halved until it is); false: no pack has it, or it is no larger than the game's.
bool PackImage(const std::vector<unsigned char>& tex, const std::string& name, std::size_t most,
               std::vector<std::uint8_t>* rgba, int* width, int* height) {
    if (tex.size() < 0x14) return false;
    auto le32 = [&](std::size_t at) { return std::uint32_t{tex[at]} | tex[at + 1] << 8 | tex[at + 2] << 16 | std::uint32_t{tex[at + 3]} << 24; };
    const std::uint32_t b = le32(8), c = le32(12);
    const std::uint32_t levels = b & 0x3f, w = b >> 6 & 0x1fff, h = b >> 19 & 0x1fff;
    gpu::texture::Format format;
    if (levels == 0 || w == 0 || h == 0 || !PicaFormat(c >> 8 & 0xff, &format) || !gpu::texture::IsValidSize(w, h)) return false;
    const std::size_t start = 0x10 + 4 * static_cast<std::size_t>(levels), size = gpu::texture::EncodedBytes(format, w, h);
    if (start + size > tex.size()) return false;
    std::vector<std::uint8_t> pixels;
    std::uint32_t pw = 0, ph = 0;
    {
        std::lock_guard lock(g_hd_mutex);
        if (!g_hd_asked) {
            g_hd_asked = true;
            const char* packs = std::getenv("MH4N_TEXTURE_PACKS");
            const char* off = std::getenv("MH4N_HD_TEXTURES");
            if (packs != nullptr && *packs != '\0' && !(off != nullptr && *off == '0')) {
                g_hd = new gpu::native::HdTextures();
                g_hd->Load(packs, true, false, false);
            }
        }
        if (g_hd == nullptr || !g_hd->has_color_maps()) return false;
        const gpu::native::HdTextures::Replacement* r =
            g_hd->Find(gpu::texture::CityHash64(&tex[start], size), &tex[start], size, w, h, format);
        if (r == nullptr || r->format != gpu::native::HdFormat::Rgba8) return false;
        // (a whole number of pixels a texel, more than one, and not so large that reading it is a risk)
        if (r->width <= w || r->width % w != 0 || r->height % h != 0 || r->width / w != r->height / h ||
            static_cast<std::uint64_t>(r->width) * r->height > 4096ull * 4096ull)
            return false;
        if (!g_hd->Pixels(*r, pixels)) return false;
        pw = r->width, ph = r->height;
    }
    if (pixels.size() != static_cast<std::size_t>(pw) * ph * 4) return false;
    const std::uint32_t file_width = pw;
    while (static_cast<std::size_t>(pw) * ph > most && pw / 2 > w && pw / 2 % w == 0 && pw % 2 == 0 && ph % 2 == 0) Halve(&pixels, &pw, &ph);
    if (static_cast<std::size_t>(pw) * ph > most) return false;
    MH4N_LOG(Info, kLog, "game art: {} ({} x {}) from the player's texture pack, {} pixels a texel{}", name, w, h, pw / w,
             pw != file_width ? " (the file's halved)" : "");
    *rgba = std::move(pixels);
    *width = static_cast<int>(pw), *height = static_cast<int>(ph);
    return true;
}

bool ReadTexture(const std::string& arc_path, const std::string& name, GameArt* art, std::string* why,
                 std::size_t most = kMostSheetPixels) {
    fs::GameRomFsFile arc;
    if (!fs::OpenGameRomFsFile(arc_path, &arc, why)) return false;
    std::vector<unsigned char> tex;
    if (!monster_names::ArcFile(arc, name, &tex)) return *why = arc_path + " has no " + name, false;
    if (!zax_tex::Decode(tex, &art->pixels, &art->width, &art->height)) return *why = name + " is not a texture this reads", false;
    art->game_width = art->width, art->game_height = art->height;
    PackImage(tex, name, most, &art->pixels, &art->width, &art->height);  // (the pack's, when the player has it)
    return true;
}

}  // namespace

bool GameTexture(int language, const std::string& arc, const std::string& name, std::vector<std::uint8_t>* rgba,
                 int* width, int* height) {
    const char* lang = monster_names::Folder(language);
    if (!lang) return false;
    const std::string arc_path = WithLanguage(arc, lang), entry = WithLanguage(name, lang);
    GameArt art;
    if (!TakeArt(arc_path + "|" + entry, &art, [arc_path, entry](GameArt* a, std::string* why) {
            return ReadTexture(arc_path, entry, a, why);
        }))
        return false;
    *rgba = std::move(art.pixels);
    *width = art.width, *height = art.height;
    return true;
}

bool GameFont(int language, std::vector<std::int32_t>* glyphs, std::vector<std::uint8_t>* alpha, int* width, int* height,
              int* size) {
    const char* lang = monster_names::Folder(language);
    if (!lang) return false;
    const std::string arc_path = std::string(lang) + "/data/core_common.arc";
    GameArt art;
    if (!TakeArt(std::string("font|") + lang, &art, [arc_path](GameArt* a, std::string* why) {
            fs::GameRomFsFile arc;
            if (!fs::OpenGameRomFsFile(arc_path, &arc, why)) return false;
            std::vector<unsigned char> lfd;
            std::string page;
            if (!monster_names::ArcFile(arc, "loc\\lyt\\font\\font_loc", &lfd) || !zax_tex::Font(lfd, &a->glyphs, &page, &a->size))
                return *why = arc_path + " has no font this reads", false;
            GameArt texture;
            if (!ReadTexture(arc_path, page, &texture, why, kMostPagePixels)) return false;
            // (the page is alpha alone: a byte a texel is all of it; a glyph's cell has to lie inside it)
            a->width = texture.width, a->height = texture.height;
            a->pixels.resize(static_cast<std::size_t>(a->width) * a->height);
            for (std::size_t i = 0; i < a->pixels.size(); ++i) a->pixels[i] = texture.pixels[4 * i + 3];
            // (a glyph's cell is in the game's own texels; a pack's page is that many pixels a texel)
            for (std::size_t g = 0; g + 5 < a->glyphs.size(); g += 6) {
                if (a->glyphs[g + 1] + a->glyphs[g + 3] > texture.game_width || a->glyphs[g + 2] + a->glyphs[g + 4] > texture.game_height)
                    return *why = "a glyph of the font lies outside its page", false;
            }
            return true;
        }))
        return false;
    *glyphs = std::move(art.glyphs);
    *alpha = std::move(art.pixels);
    *width = art.width, *height = art.height, *size = art.size;
    return true;
}

std::string Name(int language, int type, int id) {
    std::lock_guard lock(g_mutex);
    const auto it = g_names.find(language);
    const int c = type - kFirstType;
    if (it == g_names.end() || c < 0 || c >= static_cast<int>(it->second.size())) return {};
    const auto& list = it->second[c];
    if (id <= 0 || id >= static_cast<int>(list.size())) return {};
    return list[id];
}

namespace {

// Phase `started`: the weapon tree (port/src/weapon_tree.cpp) takes its names from here; it asks for a language's when
// the Smithy first opens.
void StartedStep(Runtime&) {
    Port::WeaponTree::SetNames(&Name, &Prepare, &Item, &Icons);
}

MH4N_REGISTER(BootStep, "platform.weapon_names", BootStep{Phase::Started, StartedStep});

}  // namespace

}  // namespace mh4n::platform::weapon_names
