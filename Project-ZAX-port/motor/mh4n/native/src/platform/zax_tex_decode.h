// (0.4.55, Motor Zax) The game's own textures as RGBA, for the port's wheel and lists (platform/weapon_names.h's
// GameTexture and GameFont): an MT Framework "TEX" file of the game's RomFS, its first level, in the formats the
// game's layouts use. Header-only and with nothing of the engine, so that tools/pruebas/texturas-juego tests it alone.
//
// The file: "TEX\0"; +8 the levels (bits 0-5), the width (6-18) and the height (19-31); +12 the format (bits 8-15);
// +0x10 a word a level; then the texels, as the console's GPU keeps them: tiles of 8 x 8 left to right and top to
// bottom, a tile's texels in Morton order (x's bits at the even places, y's at the odd ones).
//    1  RGBA4444, a little-endian u16: R in bits 12-15, G 8-11, B 4-7, A 0-3
//    2  RGBA5551, a u16: R 11-15, G 6-10, B 1-5, A bit 0
//    3  RGBA8888, a u32: R 24-31, G 16-23, B 8-15, A 0-7
//   11  ETC1: 8 bytes a 4 x 4 block (a little-endian u64), the four blocks of a tile in Z order
//   12  ETC1A4: 16 bytes a block, its alpha first (a u64: four bits a texel, column by column), then its ETC1 word
//   14  A4: half a byte a texel, the low half first: alpha only (white)
//   15  L4: the same, its intensity (opaque)
//   16  LA4: a byte a texel, its intensity in the high half and its alpha in the low one
#pragma once

#include <cstddef>
#include <cstdint>
#include <string>
#include <vector>

namespace zax_tex {

inline std::uint32_t Le32(const unsigned char* p) {
    return std::uint32_t{p[0]} | std::uint32_t{p[1]} << 8 | std::uint32_t{p[2]} << 16 | std::uint32_t{p[3]} << 24;
}
inline std::uint64_t Le64(const unsigned char* p) { return std::uint64_t{Le32(p)} | std::uint64_t{Le32(p + 4)} << 32; }

/// The 16 texels of an ETC1 word, RGB each, at x * 4 + y (column by column).
inline void Etc1Block(std::uint64_t word, std::uint8_t (*rgb)[3]) {
    static const int kModifiers[8][2] = {{2, 8}, {5, 17}, {9, 29}, {13, 42}, {18, 60}, {24, 80}, {33, 106}, {47, 183}};
    const bool flip = (word >> 32 & 1) != 0;
    int colours[2][3];
    if (word >> 33 & 1) {  // differential: a base of five bits and a signed step of three a channel
        const int shifts[3] = {59, 51, 43};
        for (int c = 0; c < 3; ++c) {
            const int base = static_cast<int>(word >> shifts[c] & 31);
            int step = static_cast<int>(word >> (shifts[c] - 3) & 7);
            if (step > 3) step -= 8;
            const int second = (base + step) & 31;
            colours[0][c] = base << 3 | base >> 2;
            colours[1][c] = second << 3 | second >> 2;
        }
    } else {  // two colours of four bits a channel
        const int first[3] = {60, 52, 44}, second[3] = {56, 48, 40};
        for (int c = 0; c < 3; ++c) {
            colours[0][c] = static_cast<int>(word >> first[c] & 15) * 17;
            colours[1][c] = static_cast<int>(word >> second[c] & 15) * 17;
        }
    }
    const int* tables[2] = {kModifiers[word >> 37 & 7], kModifiers[word >> 34 & 7]};
    for (int i = 0; i < 16; ++i) {
        const int x = i / 4, y = i % 4;
        const int part = flip ? (y >= 2) : (x >= 2);
        const int index = static_cast<int>(word >> (16 + i) & 1) << 1 | static_cast<int>(word >> i & 1);
        const int modifier = tables[part][index & 1] * (index >= 2 ? -1 : 1);
        for (int c = 0; c < 3; ++c) {
            const int v = colours[part][c] + modifier;
            rgb[i][c] = static_cast<std::uint8_t>(v < 0 ? 0 : v > 255 ? 255 : v);
        }
    }
}

/// The first level of `tex` as RGBA, rows from the top. False for a file that is not one of these, or cut short.
inline bool Decode(const std::vector<unsigned char>& tex, std::vector<std::uint8_t>* rgba, int* width, int* height) {
    if (tex.size() < 0x14 || tex[0] != 'T' || tex[1] != 'E' || tex[2] != 'X' || tex[3] != 0) return false;
    const std::uint32_t b = Le32(tex.data() + 8), c = Le32(tex.data() + 12);
    const std::uint32_t levels = b & 0x3f, w = b >> 6 & 0x1fff, h = b >> 19 & 0x1fff, format = c >> 8 & 0xff;
    if (levels == 0 || w == 0 || h == 0 || w % 8 != 0 || h % 8 != 0 || w > 2048 || h > 2048) return false;
    std::uint32_t bits = 0;
    switch (format) {
    case 1: case 2: bits = 16; break;
    case 3: bits = 32; break;
    case 11: case 14: case 15: bits = 4; break;
    case 12: case 16: bits = 8; break;
    default: return false;
    }
    const std::size_t start = 0x10 + 4 * std::size_t{levels}, count = std::size_t{w} * h, size = count * bits / 8;
    if (start + size > tex.size()) return false;
    const unsigned char* d = tex.data() + start;
    rgba->assign(count * 4, 0);
    for (std::uint32_t y = 0; y < h; ++y) {
        for (std::uint32_t x = 0; x < w; ++x) {
            std::uint8_t* out = rgba->data() + (std::size_t{y} * w + x) * 4;
            const std::size_t tile = std::size_t{y / 8} * (w / 8) + x / 8;
            if (format == 11 || format == 12) {
                const std::size_t block = tile * 4 + (y % 8 / 4) * 2 + x % 8 / 4, bytes = format == 12 ? 16 : 8;
                const unsigned char* at = d + block * bytes;
                // (a block is decoded at its first texel and its other fifteen are filled from it)
                if (x % 4 != 0 || y % 4 != 0) continue;
                std::uint8_t rgb[16][3];
                Etc1Block(Le64(at + (format == 12 ? 8 : 0)), rgb);
                const std::uint64_t alpha = format == 12 ? Le64(at) : ~std::uint64_t{0};
                for (int i = 0; i < 16; ++i) {
                    std::uint8_t* o = rgba->data() + ((std::size_t{y} + i % 4) * w + x + i / 4) * 4;
                    o[0] = rgb[i][0], o[1] = rgb[i][1], o[2] = rgb[i][2];
                    o[3] = static_cast<std::uint8_t>((alpha >> (4 * i) & 15) * 17);
                }
                continue;
            }
            std::uint32_t morton = 0;
            for (int bit = 0; bit < 3; ++bit) morton |= (x >> bit & 1) << (2 * bit) | (y >> bit & 1) << (2 * bit + 1);
            const std::size_t texel = tile * 64 + morton;
            switch (format) {
            case 1: {
                const std::uint32_t v = d[texel * 2] | d[texel * 2 + 1] << 8;
                out[0] = static_cast<std::uint8_t>((v >> 12 & 15) * 17), out[1] = static_cast<std::uint8_t>((v >> 8 & 15) * 17);
                out[2] = static_cast<std::uint8_t>((v >> 4 & 15) * 17), out[3] = static_cast<std::uint8_t>((v & 15) * 17);
                break;
            }
            case 2: {
                const std::uint32_t v = d[texel * 2] | d[texel * 2 + 1] << 8;
                const std::uint32_t r = v >> 11 & 31, g = v >> 6 & 31, bl = v >> 1 & 31;
                out[0] = static_cast<std::uint8_t>(r << 3 | r >> 2), out[1] = static_cast<std::uint8_t>(g << 3 | g >> 2);
                out[2] = static_cast<std::uint8_t>(bl << 3 | bl >> 2), out[3] = (v & 1) ? 255 : 0;
                break;
            }
            case 3:
                out[0] = d[texel * 4 + 3], out[1] = d[texel * 4 + 2], out[2] = d[texel * 4 + 1], out[3] = d[texel * 4];
                break;
            case 14: case 15: {
                const std::uint8_t v = static_cast<std::uint8_t>((d[texel / 2] >> (texel % 2 ? 4 : 0) & 15) * 17);
                if (format == 14) out[0] = out[1] = out[2] = 255, out[3] = v;
                else out[0] = out[1] = out[2] = v, out[3] = 255;
                break;
            }
            default: {  // 16
                const unsigned char v = d[texel];
                out[0] = out[1] = out[2] = static_cast<std::uint8_t>((v >> 4) * 17);
                out[3] = static_cast<std::uint8_t>((v & 15) * 17);
            }
            }
        }
    }
    *width = static_cast<int>(w), *height = static_cast<int>(h);
    return true;
}

/// The game's layout font ("lfd\0", version 3: +8 how many glyphs, +0xc how many pages, +0x14 its size in texels,
/// +0x1c where the glyphs are, +0x20 where the pages are). A glyph, 0x14 bytes, in the order of its code: +0 its code
/// (UTF-16), +4 its page (bits 0-7) and its cell's x (8-19) and y (20-31) in the page, +8 the cell's width (bits 0-11)
/// and height (12-23), +0xc its advance (bits 0-11). A page, 0x24 bytes: +4 where its texture's name is. Gives the
/// glyphs of the first page, six numbers each (code, x, y, width, height, advance), that page's texture and the size.
inline bool Font(const std::vector<unsigned char>& lfd, std::vector<std::int32_t>* glyphs, std::string* page, int* size) {
    if (lfd.size() < 0x28 || lfd[0] != 'l' || lfd[1] != 'f' || lfd[2] != 'd' || lfd[3] != 0) return false;
    const std::uint32_t count = Le32(lfd.data() + 8), pages = Le32(lfd.data() + 0xc), texels = Le32(lfd.data() + 0x14);
    const std::uint32_t table = Le32(lfd.data() + 0x1c), page_table = Le32(lfd.data() + 0x20);
    if (count == 0 || count > 20000 || pages == 0 || pages > 64 || texels == 0 || texels > 256) return false;
    if (table > lfd.size() || std::uint64_t{table} + std::uint64_t{count} * 0x14 > lfd.size()) return false;
    if (page_table > lfd.size() || std::uint64_t{page_table} + std::uint64_t{pages} * 0x24 > lfd.size()) return false;
    const std::uint32_t name = Le32(lfd.data() + page_table + 4);
    if (name >= lfd.size()) return false;
    page->clear();
    for (std::size_t i = name; i < lfd.size() && lfd[i] != 0; ++i) page->push_back(static_cast<char>(lfd[i]));
    if (page->empty() || name + page->size() >= lfd.size()) return false;  // (no name, or one with no end)
    glyphs->clear();
    glyphs->reserve(std::size_t{count} * 6);
    for (std::uint32_t i = 0; i < count; ++i) {
        const unsigned char* g = lfd.data() + table + std::size_t{i} * 0x14;
        const std::uint32_t cell = Le32(g + 4), box = Le32(g + 8);
        if ((cell & 0xff) != 0) continue;  // (another page's)
        glyphs->push_back(static_cast<std::int32_t>(Le32(g)));
        glyphs->push_back(static_cast<std::int32_t>(cell >> 8 & 0xfff));
        glyphs->push_back(static_cast<std::int32_t>(cell >> 20 & 0xfff));
        glyphs->push_back(static_cast<std::int32_t>(box & 0xfff));
        glyphs->push_back(static_cast<std::int32_t>(box >> 12 & 0xfff));
        glyphs->push_back(static_cast<std::int32_t>(Le32(g + 0xc) & 0xfff));
    }
    *size = static_cast<int>(texels);
    return !glyphs->empty();
}

}  // namespace zax_tex
