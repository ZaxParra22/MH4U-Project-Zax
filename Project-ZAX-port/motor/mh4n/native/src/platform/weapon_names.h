// The weapons' names for the Smithy's weapon tree (1.0.2, port/src/weapon_tree.h), in the language the game shows its
// texts in: read once per language, on a thread of their own, from the game's RomFS as monster_names.h reads the
// monsters' (the update's first, then the game's, with the mods that are on laid over them): one lmd message file a
// class, <language>\msg\<class>Name_<language> (LswordName, SwordName, ... GaxeName: one text per weapon id) in
// <language>/data/core_common.arc. From the same file, the items' names (the recipes' materials: itemName_<language>) and
// the weapons' icons of the game's icon sheet (cmn_icon_GSM_NOMIP), for the tree's panel: the player's own files, read
// as the game runs (none of it is in the app).
#pragma once

#include <cstdint>
#include <string>
#include <vector>

namespace mh4n::platform::weapon_names {

// The name of weapon `id` of equipment `type` (7 the great sword ... 20 the charge blade) in the game's `language`
// (UTF-8, trimmed); empty while they are being read, or with none. Any thread.
std::string Name(int language, int type, int id);

// The name of item `id` in the game's `language` (empty while being read, or with none). Any thread.
std::string Item(int language, int id);

// The weapons' icons in the game's `language`: one cell a class (weapon_tree_panel.h's WeaponClass order), `cell`
// pixels a side, side by side, RGBA; false while being read or with none. Any thread.
bool Icons(int language, std::vector<std::uint8_t>* rgba, int* cell);

// (0.4.55, Motor Zax) The items' pictures of the same sheet, for the port's own item wheel and lists: its item area whole
// (ten cells of 24 pixels a row, twelve rows: 240 x 288), RGBA, each texel's intensity as its three colours and its own
// alpha (the game tints a cell with the item's colour); false while being read or with none. Any thread.
bool ItemSheet(int language, std::vector<std::uint8_t>* rgba, int* width, int* height);

// (0.4.55, Motor Zax) Any texture of the player's game as RGBA (rows from the top), for the port's wheel, which is drawn
// with the pieces of the game's own item bar: `arc` the archive's path in the RomFS and `name` the texture's name in it,
// as the game names them ("%L/data/core_quest.arc", "%L\\lyt\\quest\\texture\\qst00_ID": %L is the folder of `language`).
// Read and decoded (zax_tex_decode.h) once, on a thread of its own: the first call starts it; a later one that finds it
// read gives it and forgets it (the caller keeps it). False while being read, or with none. Any thread.
bool GameTexture(int language, const std::string& arc, const std::string& name, std::vector<std::uint8_t>* rgba,
                 int* width, int* height);
// The game's text font (loc\lyt\font\font_loc of <language>/data/core_common.arc, and its page's texture), the same
// way: its glyphs, six numbers each (code, x, y, width, height of its cell in the page, advance), the page's alpha
// (width x height, a byte a texel) and the font's size in texels (the advances and the cells are for that size).
bool GameFont(int language, std::vector<std::int32_t>* glyphs, std::vector<std::uint8_t>* alpha, int* width, int* height,
              int* size);

// Starts reading the names of `language`, once (nothing for -1 or a language the game has no texts in). Any thread.
void Prepare(int language);

// (tests) the names of every class in `language` read now through the game's RomFS (by type - 7, then by id): false,
// and why, when they could not be.
bool Read(int language, std::vector<std::vector<std::string>>* names, std::string* why);

}  // namespace mh4n::platform::weapon_names
