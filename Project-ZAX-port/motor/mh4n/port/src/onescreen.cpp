// One screen (single_screen in mh4u.ini): the game's touch-screen menus drawn on the top screen, by the game.
//
// The game draws both screens with one GUI manager (sMhLayout's uLayout): each root group of a layout carries the
// screen it is drawn on (bits 14-17 of group + 0x44: 0 the top one, 7 the touch one), and the layout pass of each
// screen draws the groups of its own. So a group of a touch-screen menu sent to the top screen is drawn there, at the
// game's own resolution, by the game's own code; this file only says where (docs/research/onescreen.md):
//
//  * once a frame, before the game's frame (Frame), it walks the manager's groups, finds the screen of Heavenfall's
//    arrangement in force from the groups shown (port/src/onescreen_table.h, made by tools/onescreen_table.py from
//    config/onescreen.json and the layouts of the player's game), and writes each placed group's screen (and its draw
//    priority); what it changes it keeps a note of, and gives back as the game had it when the group is no longer
//    placed or the option goes off;
//  * as each group is drawn on the top screen (ObjectConstants, from nLayout::objectConstants), a placed group gets a
//    copy of the layout pass's constants whose projection scales and moves it: the group's every pane, animated or set
//    by the game's code, follows, and nothing of the game's own state (positions, layouts, files) changes.
//
// Nothing is read from or written to the game's files: the layouts are the player's own, in any language, as the game
// loads them. The arrangement is Heavenfall's (popzol and BlitzWOLF, GPL-3.0), without its gameplay changes.
#include "onescreen.h"

#include "game_addr.h"
#include "swkbd_bridge.h"  // (160: the game's keyboard open: no Yes / Back plates over ours)

#include <chrono>
#include <algorithm>
#include <array>
#include <cmath>
#include <atomic>
#include <cstdint>
#include <cstdlib>
#include <cstring>
#include <iterator>
#include <mutex>
#include <string>
#include <unordered_map>
#include <unordered_set>
#include <utility>
#include <vector>
#include <fmt/format.h>

extern "C" {
#include "recomp.h"
}

namespace Port::Hooks { int ContextActions(); }  // (0.0.5c: the town walked or not, hooks.cpp)
namespace Port::OneScreen {

namespace Table {
struct Name {
    u32 hash;
    u16 block;
};
struct Place {
    u8 flags;
    s16 priority;  // set, or added to the game's (a negative one sends a group back)
    float scale;
    float tx[2];  // by the group's own screen (0 the top one, 1 the touch one)
    float ty;
};
struct Screen {
    u8 channel;
    u16 all_first, all_count, any_first, any_count, none_first, none_count, entry_first, entry_count;
};
struct Entry {
    u16 block;
    Place place;
};
struct Hide {
    u32 group, pane;  // name hashes
};
}  // namespace Table
}  // namespace Port::OneScreen

#include "onescreen_table.h"

namespace Port::OneScreen {

namespace {

using Table::Place;
std::mutex menu_input_mutex;
struct Bounds { u32 hash; float left, top, right, bottom; };
constexpr Bounds eligible[] = {
#include "zax_touch_groups.inc"
};
struct RoutedGroup { const Bounds* bounds; MenuTouch touch; bool first = false; bool last = false; };  // (153: first, a piece's: it wins; 0.0.5c: last, only when nothing else took the touch)
std::vector<RoutedGroup> menu_groups;
MenuTouch menu_input;
// (171) the pieces whose touch is a button's press (TouchButton), and whether the touch screen is bare
struct ButtonZone { MenuTouch touch; float left, top, right, bottom; int bit; };
std::vector<ButtonZone> button_zones;  // (under menu_input_mutex)
std::atomic<bool> bare_touch_screen{false};
std::atomic<bool> save_window{false};  // (0.0.6) SaveWindowShown(), Frame's
// (0.0.6 prueba 375, Zax: «apaga los eventos táctiles de herrería, solo herrería») the Smithy is up (Frame's smithy_now):
// ZaxBoxTouch leaves its list's rows alone; nothing else changes (no place, no piece, no other touch)
std::atomic<bool> smithy_shown{false};
std::atomic<bool> creation_plates{false};  // (171) CreationPlatesOnTop(), Frame's
/// (132) `groups` is swapped with the published ones: the caller gets the last list back, to fill again (no new memory)
void PublishMenuTouch(const MenuTouch& input, std::vector<RoutedGroup>& groups) {
    std::lock_guard lock(menu_input_mutex);
    menu_input = input;
    menu_groups.swap(groups);
}
void PublishMenuTouch(const MenuTouch& input) {
    std::vector<RoutedGroup> none;
    PublishMenuTouch(input, none);
    std::lock_guard lock(menu_input_mutex);  // (171: nothing placed, no button's piece either)
    button_zones.clear();
    bare_touch_screen.store(false, std::memory_order_relaxed);
    creation_plates.store(false, std::memory_order_relaxed);
}

std::atomic<u32> quest_board_bits{0};
std::atomic<bool> town_on_top{false};  // (130) TownPanelOnTop(), Frame's
std::atomic<bool> hunt_start_panel{false};  // (0.0.5c) HuntStartPanelShown(), Frame's
constexpr u32 UI420_TABS = 0x725B1FEAu;  // ui420_PL_4button: the town's tabs (Guild Card, Gestures, Friends)  // (0.4.60) QuestBoardBits(), Frame's
// the quest counter's board, lyt\lobby\ui409 (its root groups' name hashes)
constexpr u32 UI409_TICKET = 0x350E5851u, UI409_LIST = 0xA98B3F04u, UI409_Q_MENU = 0x351037A0u;
constexpr u32 UI409_RANK_HIGH_BUTTON = 0x7C6AF51Eu, UI409_RANK_LOW_BUTTON = 0x0B6DC588u;  // (152) que00 «Bajo», que01 «Alto»

// (0.4.51, Project Zax) the player's own places (onescreen.h)
struct UserPlace {
    UserMode mode = UserMode::Table;
    float dx = 0, dy = 0, scale = 1;
};
std::mutex user_mutex;
std::unordered_map<u32, UserPlace> user_places;  // (user_mutex) by key
std::vector<UserBlock> user_blocks;              // (user_mutex) the last frame's, while the placing screen is open
std::atomic<bool> user_editing{false};
std::atomic<u32> user_count{0};                  // (none: Frame takes no lock)

/// A table block's key: the least name hash of its groups (kNames is in hash order).
u32 BlockKey(int block) {
    static const std::vector<u32> keys = [] {
        std::vector<u32> k(Table::kBlockCount, 0);
        for (const Table::Name& n : Table::kNames) {
            if (n.block != 0xFFFF && n.block < Table::kBlockCount && k[n.block] == 0) k[n.block] = n.hash;
        }
        return k;
    }();
    return block >= 0 && block < static_cast<int>(keys.size()) ? keys[block] : 0;
}
/// (130) lyt\common\ui032's root groups: ui032_kami, ui032_kami_1, ui032_fusen1, ui032_fusen2, ui032_line, ui032_ver1,
/// ui032_ver2 (onescreen_table.h's hashes)
bool HunterCards(u32 hash) {
    switch (hash) {
    case 0x526DE1A7u: case 0x5AB6EB0Cu: case 0x0CC917EAu: case 0x95C04650u: case 0xE332974Eu: case 0x5FFD1161u:
    case 0xC6F440DBu: return true;
    default: return false;
    }
}

const Bounds* BoundsOf(u32 hash) {
    const auto* it = std::lower_bound(std::begin(eligible), std::end(eligible), hash,
                                      [](const Bounds& b, u32 h) { return b.hash < h; });
    return it != std::end(eligible) && it->hash == hash ? it : nullptr;
}

/// (0.2.0-beta 133, Zax: «todas deben tener su cuadro y poder moverse») What each group of the table shows as its layout
/// loads, in its own screen's pixels (tools/onescreen_table.py measures it in the player's game with the table): the
/// placing screen frames every block by what it draws, touched or not (the town's name, its online mark...).
/// `frame` 0: a mark the game moves by itself over another group (the hunter's on the town's map): not framed alone.
struct VisualBox {
    u32 hash;
    float left, top, right, bottom;
    u8 frame;
};
constexpr VisualBox kVisualBoxes[] = {
#include "onescreen_boxes.inc"
};
/// A group's frame for the placing screen, in its screen's pixels: what it shows, or (a group the tool did not see) its
/// touch bounds. False: none (a moving mark, or nothing known).
bool FrameBox(u32 hash, float& left, float& top, float& right, float& bottom) {
    const auto* it = std::lower_bound(std::begin(kVisualBoxes), std::end(kVisualBoxes), hash,
                                      [](const VisualBox& v, u32 h) { return v.hash < h; });
    if (it != std::end(kVisualBoxes) && it->hash == hash) {
        if (it->frame == 0 || it->right <= it->left || it->bottom <= it->top) return false;
        left = it->left, top = it->top, right = it->right, bottom = it->bottom;
        return true;
    }
    if (const Bounds* box = BoundsOf(hash)) {
        left = box->left, top = box->top, right = box->right, bottom = box->bottom;
        return true;
    }
    return false;
}

// (132) the blocks' ids, by number (tools/onescreen_block_ids.py, from the table's own comments)
constexpr const char* kBlockIds[] = {
#include "onescreen_block_ids.inc"
};
static_assert(std::size(kBlockIds) == Table::kBlockCount, "run tools/onescreen_block_ids.py after onescreen_table.py");
int BlockOfId(const char* id) {
    for (int i = 0; i < static_cast<int>(std::size(kBlockIds)); ++i) {
        if (std::strcmp(kBlockIds[i], id) == 0) return i;
    }
    return -1;
}
/// (133) The town's blocks: its bar, its tabs, its map (with the hunter's mark and the map's own marks), its name and
/// location labels, its online mark and its buttons.
struct TownBlocks {
    std::vector<bool> town;
    int map = -1, labels = -1;
};
const TownBlocks& Town() {
    static const TownBlocks blocks = [] {
        TownBlocks t;
        t.town.assign(Table::kBlockCount, false);
        for (const char* id : {"town.bar", "town.tabs", "ui422.map", "town.name", "town.online", "town.buttons"}) {
            if (const int b = BlockOfId(id); b >= 0) t.town[b] = true;
        }
        t.map = BlockOfId("ui422.map");
        t.labels = BlockOfId("town.name");
        return t;
    }();
    return blocks;
}
bool TownBlock(int block) {
    const TownBlocks& t = Town();
    return block >= 0 && block < static_cast<int>(t.town.size()) && t.town[block];
}
/// (133, Zax: «el icono del jugador va fijado y centrado con el mapa, los 2 son uno solo») The block whose place a block
/// takes. The town's labels (lyt\common\ui421_midasi_mura: the town's name at the map's top left corner, a location's
/// plate at its foot) are the map's on the console: they go with it, its place and the player's, as one piece.
// (0.2.0-beta 152, Zax: «vi que quitaste el letrero rosado como también el medio de abajo, antes se podía mover: que
// todo sea independiente y no aparezca cortado») the labels are their own block again: with the map's place they took
// its draw priority too (the map's 88, not their own 91), and the map's picture covered the town's name and the
// location's plate; on their own they keep theirs (above the map) and move by themselves, as before 133.
int Leader(int block) {
    // (0.2.0-beta 153) the quest counter's two rank buttons (ui409_button_que00 «Bajo», que01 «Alto": one shows at a
    // time, in the same spot) are one piece for the player: que01 takes que00's place and the player's
    static const int que00 = BlockOfId("ui409:ui409_button_que00"), que01 = BlockOfId("ui409:ui409_button_que01");
    return block >= 0 && block == que01 && que00 >= 0 ? que00 : block;
}

// Place flags (tools/onescreen_table.py)
constexpr u8 F_TOP = 1, F_HIDDEN = 2, F_KEEP = 4, F_PRIORITY_SET = 8, F_PRIORITY_ADD = 16, F_COMPOSE = 32, F_BOTTOM = 64;
constexpr int kChannels = 3;
constexpr u32 PSEUDO_PROMPT = 1, PSEUDO_QUEST = 2;  // kNames' pseudo names: a yes / no prompt is open, a quest's scene

// (game addresses: GameAddr, port/src/game_addr.h and config/port_addresses.txt; USA v1.3.0's values)
GameAddr SMHLAYOUT_INSTANCE{0x01057534};        // sMhLayout*
constexpr u32 SMHLAYOUT_MAIN = 0x100;           // uLayout*: the one that holds every loaded layout
constexpr u32 ULAYOUT_GROUPS = 0x154;           // group*[]
constexpr u32 ULAYOUT_GROUP_COUNT = 0x160;
constexpr u32 GROUP_ORDER = 0x18;               // bits 19-26 the draw priority
constexpr u32 GROUP_FLAGS = 0x44;               // 0x400 shown, bits 14-17 the screen (view)
constexpr u32 GROUP_SHOWN = 0x400;
constexpr u32 VIEW_SHIFT = 14, VIEW_MASK = 0xFu << VIEW_SHIFT;
constexpr u32 VIEW_TOP = 0, VIEW_TOUCH = 7, VIEW_NONE = 15;  // (15: a view no camera draws)
constexpr u32 PRIORITY_SHIFT = 19, PRIORITY_MASK = 0xFFu << PRIORITY_SHIFT;
GameAddr FN_GROUP_CHANGED{0x00ae655c};          // (group): the draw list and its caches follow a new priority
// The yes / no box: ui006's owner (static), its button slots' kinds (u8, two apart; 3 "Yes", 6 "No") and whether its
// groups are bound (Heavenfall's single_screen_prompt.s, FUN_002921cc)
GameAddr PROMPT_OWNER{0x0109cdc8};
constexpr u32 PROMPT_KIND0 = 0x1f8, PROMPT_KIND1 = 0x1fa, PROMPT_BOUND = 0x21f;
GameAddr GAME_CONTROL{0x00fb6b7c};              // sGameControl*
constexpr u32 GAME_CONTROL_MODE = 0x2b;           // u8: 1 a quest, 5 its results
// The layout pass's constants (sLayout::beginViewport 0x00af3d60 makes them, cDraw + 0x824 points at them): its view
// and projection matrices, column by column; the projection's first two rows map layout units to the rotated target's
// x (the screen's height) and y (its width). The draw's constant room: cDraw + 0x14 the next free byte, + 0x18 the end.
constexpr u32 CDRAW_SHADER = 0x08, CDRAW_ROOM = 0x14, CDRAW_ROOM_END = 0x18, CDRAW_VIEWPORT = 0x824,
              CDRAW_DIRTY = 0x188;
// (draw, size): a new room for the draw's constants when its own has less than size bytes left, from the game's frame
// allocator (nLayout::objectConstants calls it so for the object's own constants before it takes them)
GameAddr FN_ROOM_MORE{0x005deb68};
constexpr u32 SHADER_VIEWPORT_LAYOUT = 0x614;   // the shader's description of that block: its size in words at + 0x14
constexpr u32 PROJ = 16;                        // the projection's first float in the block
// The draw's render state (0x005e560c copies cDraw + 0x120 .. + 0x15f into the draw's packet when + 0x128 has bit 3,
// and clears it): + 0x12c the viewport, + 0x13c the scissor, each (x0, y0, x1, y1) in the rotated target's pixels
// (x the screen's height, y its width, from its right edge). uLayout::draw's 0x00b048b8 sets the scissor to the
// viewport at the start of each pass.
constexpr u32 CDRAW_STATE = 0x128, CDRAW_STATE_SCISSOR = 8, CDRAW_VIEWPORT_RECT = 0x12c, CDRAW_SCISSOR = 0x13c;
constexpr u32 CONSOLE_ROWS = 400;               // the console's top screen: 400 pixels wide (the target's rows)
// A group's panes (Heavenfall's game_gui.h): + 0x08 the group's first; a pane's + 0x00 name hash, + 0x08 its kind's data,
// + 0x0C its draw node (+ 0x12 = 3 redraws it), + 0x10 its kind (0 sprite, 1 null, 2 text), + 0x14 the next, + 0x20 its
// first child. Shown: a sprite's data + 0x58 bit 7, a null's + 0x24 bit 0, a text's + 0x5C bit 28.
constexpr u32 GROUP_FIRST_PANE = 0x08, PANE_DATA = 0x08, PANE_NODE = 0x0c, PANE_KIND = 0x10, PANE_NEXT = 0x14,
              PANE_CHILD = 0x20;
GameAddr FN_PANE_REDRAW{0x00ae6b78};            // (group, pane): a pane with no draw node redrawn

float F(RCtx* ctx, u32 a) {
    const u32 v = rd32(ctx, a);
    float f;
    std::memcpy(&f, &v, 4);
    return f;
}
void WF(RCtx* ctx, u32 a, float f) {
    u32 v;
    std::memcpy(&v, &f, 4);
    wr32(ctx, a, v);
}

/// A game function, called from the hook's context (as hooks.cpp's CallGame).
u32 CallGame(RCtx* ctx, u32 function, u32 arg, u32 arg1 = 0) {
    u32 regs[16];
    std::copy(std::begin(ctx->r), std::end(ctx->r), regs);
    const u32 flags[4] = {ctx->fn, ctx->fz, ctx->fc, ctx->fv};
    const u32 expect_next = ctx->expect_next;
    ctx->expect_next = 0;
    ctx->r[0] = arg;
    ctx->r[1] = arg1;
    ctx->r[14] = function;
    rc_call(ctx, function);
    const u32 result = ctx->r[0];
    std::copy(std::begin(regs), std::end(regs), ctx->r);
    ctx->fn = flags[0];
    ctx->fz = flags[1];
    ctx->fc = flags[2];
    ctx->fv = flags[3];
    ctx->expect_next = expect_next;
    return result;
}

/// What this file changed of a group: its screen and priority as the game last had them, and what was written.
struct Note {
    u32 hash = 0;  // the group's name: another layout's group at the same address starts a note of its own
    u32 game_view = 0, written_view = 0;
    u32 game_priority = 0, written_priority = 0;
    bool view = false, priority = false;
};
std::unordered_map<u32, Note> notes;  // group address -> note

/// The move of a group drawn on the top screen this frame.
struct Move {
    float scale, tx, ty;
};
std::unordered_map<u32, Move> moves;  // group address -> move (this frame's)

/// The layout pass's constants a moved group was given (ObjectConstants), to be given back for the next group.
struct Swap {
    u32 draw = 0, game = 0, ours = 0;
} swap;

/// This frame's copies of the pass's constants, one per (draw, pass constants, move): the groups that share a place
/// (a layout's groups, a frame's, ui006's) share one copy. Each copy takes 0xa0 bytes of the draw's constant room,
/// which the game fills with its own; with a copy a group, the room ran out in a full menu (the quest counter with its
/// yes / no box: seen on the PC runner and the phones) and the groups after were drawn where the game puts them
/// (unscaled, unmoved: the quest card at the game's size under the yes / no plates).
struct Copy {
    u32 draw, game, end;  // (end: the room's end when it was made; another room, another copy)
    float scale, tx, ty, map_width;
    u32 at, check;        // where it is, and the xor of its words (still ours: nothing wrote over it)
};
std::vector<Copy> copies;  // (this frame's)

/// In a picture wider than the console's screen, the groups placed on the top screen this frame: each is drawn with the
/// scissor cut to the console's 400 pixels (the game parks some panels just off the screen it made them for, and a
/// wider picture showed them at its sides), and the next group gets the game's scissor back.
/// (0.2.0-beta 132) with the player's own place for its block: the console's 400 pixels go with it (scaled about the
/// screen's centre and moved as the block is), so a block placed out in the wider picture is whole there and what the
/// game parks just off its screen stays out of sight
struct CutMove {
    float scale = 1.0f, dx = 0.0f;
};
std::unordered_map<u32, CutMove> cuts;  // group addresses (this frame's)
/// (0.2.0-beta 130) the town's pieces (town_panel): not cut to the console's 400 pixels, and in a wider picture moved
/// right by its extra half, so they stand at its right edge as they do on the console's
std::unordered_set<u32> right_edge;  // group addresses (this frame's)
std::atomic<u32> picture_rows{400};  // the top screen's picture across, in its pixels (SetPictureRows)
/// (0.0.7a, Zax: «que esté como la principal», «sin que ninguno se desajuste, se agrande o se mueva de posición») on a
/// screen showing less than the base's picture (536 pixels across: Zax's phone), the game's menus are drawn as on his,
/// the whole of them made smaller about the middle: the same places, the same distances, nothing past an edge
constexpr u32 kBaseRows = 536;
std::atomic<float> menu_shrink{1.0f};
/// (0.2.0-beta 132, Zax: «todos los elementos deben quedar dentro de los márgenes seguros») the town's pieces keep a
/// margin from the picture's edges (a phone's rounded corners and its cut-out): 6 pixels from the right edge of a wider
/// picture, 4 from the top
constexpr float kTownMarginX = 6.0f, kTownMarginY = 4.0f;
/// How far right the town's pieces go in a picture `rows` pixels across: its extra half, less the margin.
float TownDx(u32 rows) {
    return rows > CONSOLE_ROWS ? std::max(0.0f, (static_cast<float>(rows) - CONSOLE_ROWS) * 0.5f - kTownMarginX) : 0.0f;
}
struct ScissorSwap {
    u32 draw = 0;
    u32 game[4] = {}, ours[4] = {};
    bool on = false;
} scissor;

bool was_on = false;
bool was_creating = false;
u32 frames_on = 0;
std::string last_screens;
bool cut_logged = false;  // (the first cut goes to the log, from the next Frame)
std::string cut_line;
std::unordered_set<u32> unmoved;  // groups once drawn unmoved (for the log)
std::string unmoved_line;

int NameIndex(u32 hash) {
    const auto* begin = std::begin(Table::kNames);
    const auto* end = std::end(Table::kNames);
    const auto* it = std::lower_bound(begin, end, hash, [](const Table::Name& n, u32 h) { return n.hash < h; });
    return it != end && it->hash == hash ? static_cast<int>(it - begin) : -1;
}

bool Has(const std::vector<bool>& shown, u16 first, u16 count, bool all) {
    for (u16 i = 0; i < count; ++i) {
        const bool on = shown[Table::kTerms[first + i]];
        if (all && !on) return false;
        if (!all && on) return true;
    }
    return all;
}

/// `entry` on top of `base`: the entry's map after the base's (a frame or a shift of a place already placed).
Place Compose(const Place& entry, const Place& base) {
    Place p = base;
    if (entry.flags & (F_TOP | F_HIDDEN | F_BOTTOM)) {
        p.flags = static_cast<u8>((p.flags & ~(F_TOP | F_HIDDEN | F_BOTTOM | F_KEEP)) | (entry.flags & (F_TOP | F_HIDDEN | F_BOTTOM)));
    }
    if (entry.flags & (F_PRIORITY_SET | F_PRIORITY_ADD)) {
        p.flags = static_cast<u8>((p.flags & ~(F_PRIORITY_SET | F_PRIORITY_ADD)) |
                                  (entry.flags & (F_PRIORITY_SET | F_PRIORITY_ADD)));
        p.priority = entry.priority;
    }
    p.scale = entry.scale * base.scale;
    for (int own = 0; own < 2; ++own) p.tx[own] = entry.scale * base.tx[own] + entry.tx[own];
    p.ty = entry.scale * base.ty + entry.ty;
    return p;
}

/// Gives back `group`'s screen as the game last had it, if it is still what was written.
void GiveBackView(RCtx* ctx, u32 group, Note& note) {
    if (!note.view) return;
    const u32 flags = rd32(ctx, group + GROUP_FLAGS);
    if ((flags & VIEW_MASK) == note.written_view << VIEW_SHIFT) {
        wr32(ctx, group + GROUP_FLAGS, (flags & ~VIEW_MASK) | note.game_view << VIEW_SHIFT);
        wr8(ctx, group + 0x42, 3);
    }
    note.view = false;
}

/// The same for its draw priority.
void GiveBackPriority(RCtx* ctx, u32 group, Note& note) {
    if (!note.priority) return;
    const u32 order = rd32(ctx, group + GROUP_ORDER);
    if ((order & PRIORITY_MASK) >> PRIORITY_SHIFT == note.written_priority) {
        wr32(ctx, group + GROUP_ORDER, (order & ~PRIORITY_MASK) | note.game_priority << PRIORITY_SHIFT);
        CallGame(ctx, FN_GROUP_CHANGED, group);
    }
    note.priority = false;
}

/// A pane hidden while its group is placed (kHides), to be shown again after.
struct Hidden {
    u32 group = 0, hash = 0;
    bool seen = false;  // its group was walked this frame
    bool kept = false;  // and it is still to be hidden
};
std::unordered_map<u32, Hidden> hidden;  // pane address -> note

/// A pane's "shown" bit: where it is in its data, and the bit (0: a kind that has none).
u32 ShownBit(RCtx* ctx, u32 pane, u32* at) {
    const u32 data = rd32(ctx, pane + PANE_DATA);
    if (data == 0) return 0;
    switch (rd8(ctx, pane + PANE_KIND)) {
    case 0: *at = data + 0x58; return 0x80;        // a sprite
    case 1: *at = data + 0x28; return 0x80;        // a null (158, from the phone's log: its flags, bit 7 shown, as a sprite's)
    case 2: *at = data + 0x5c; return 1u << 28;    // a text
    default: return 0;
    }
}

void Redraw(RCtx* ctx, u32 group, u32 pane) {
    if (const u32 node = rd32(ctx, pane + PANE_NODE)) {
        wr8(ctx, node + 0x12, 3);
    } else {
        CallGame(ctx, FN_PANE_REDRAW, group, pane);
    }
}

void ShowAgain(RCtx* ctx, u32 pane, const Hidden& h) {
    u32 at = 0;
    if (rd32(ctx, pane) != h.hash) return;
    if (const u32 bit = ShownBit(ctx, pane, &at); bit != 0 && !(rd32(ctx, at) & bit)) {
        wr32(ctx, at, rd32(ctx, at) | bit);
        Redraw(ctx, h.group, pane);
    }
}

/// The panes of `group` the table hides while it is placed: hidden (each frame: the game may show one again).
void HidePanes(RCtx* ctx, u32 group) {
    const u32 hash = rd32(ctx, group);
    const auto* first = std::lower_bound(std::begin(Table::kHides), std::end(Table::kHides), hash,
                                         [](const Table::Hide& h, u32 g) { return h.group < g; });
    if (first == std::end(Table::kHides) || first->group != hash) return;
    u32 stack[8];
    int depth = 0;
    u32 pane = rd32(ctx, group + GROUP_FIRST_PANE);
    for (int walked = 0; pane != 0 && walked < 4096; ++walked) {
        const u32 name = rd32(ctx, pane);
        for (const auto* h = first; h != std::end(Table::kHides) && h->group == hash; ++h) {
            if (h->pane != name) continue;
            u32 at = 0;
            const u32 bit = ShownBit(ctx, pane, &at);
            if (bit == 0) break;
            Hidden& note = hidden[pane];
            note.group = group, note.hash = name, note.seen = note.kept = true;
            if (rd32(ctx, at) & bit) {
                wr32(ctx, at, rd32(ctx, at) & ~bit);
                Redraw(ctx, group, pane);
            }
            break;
        }
        // depth first: its children, then the next pane, then the next of a parent
        if (const u32 child = rd32(ctx, pane + PANE_CHILD); child != 0 && depth < 8) {
            stack[depth++] = rd32(ctx, pane + PANE_NEXT);
            pane = child;
            continue;
        }
        pane = rd32(ctx, pane + PANE_NEXT);
        while (pane == 0 && depth > 0) pane = stack[--depth];
    }
}

/// (0.2.0-beta 153, Zax: «el panel rosado y la placa inferior no son independientes; quiero que se puedan mover y
/// redimensionar, y los verdes, Cazadores a sueldo y Mapa del mundo, también libres»; «el Alto / Bajo: utiliza el del
/// juego, como lo que hiciste con el mapa») Pieces of a root group placed by themselves: a few of its panes (a null with
/// what hangs from it, the boundary the game hit-tests for it) moved in the group's own layout so that, drawn with the
/// group's place, they stand where their own place says. The pane's data is its record of the layout file from + 8
/// (the shown bits above: a sprite's + 0x60 is its data's + 0x58), so a null's position is its data's + 0x04 and its
/// scale + 0x10, a boundary's position + 0x04 and its scale + 0x14 (tools/onescreen_table.py's Pane). What is written
/// is noted and given back as the game had it when the piece is no longer placed; a value the game set again is taken
/// as the game's.
struct PartDef {
    const char* id;    // its id for the placing screen (BlockId: kBlockCount + its index)
    u32 group;         // its root group's name hash
    u32 key;           // the player's place's key (0: it has none, it follows `follow`)
    const char* follow;  // the block whose place it takes (no key), or nullptr
    u32 pane;          // the null moved (0: none, the group is moved by its own place)
    bool touched;      // the game hit-tests it (a touch on it goes to its boundary, which stays where the game put it)
    float left, top, right, bottom;  // what it shows as its layout loads, in its touch screen's pixels
    u32 more[3] = {};  // (0.0.5c) other nulls moved with `pane`, as one piece
};
constexpr PartDef kParts[] = {
    // lyt\lobby\ui421: the town's place sign at the foot of its touch screen, apart from the town's name
    {"town.plate", 0x85DD9D71u, 0x7FB85AA5u, nullptr, 0x7FB85AA5u, false, 67, 225, 194, 240},
    // its world map button (ui421_world, hit-tested at ui421_boundary_001), apart from the hunters for hire
    {"town.world", 0xF64D8AF5u, 0x8D53A85Cu, nullptr, 0x8D53A85Cu, true, 258, 165, 320, 237},
    // lyt\lobby\ui409: the game's rank button, hit-tested at ui409_hit_area_v's ui409_v_n under it
    {"ui409.rank_hit", 0x1B97A275u, 0, "ui409:ui409_button_que00", 0, true, 262, 170, 318, 203},
    // (0.2.0-beta 158, Zax: «sigue pegado esos verdes de menú y búsqueda de cazador») lyt\common\ui002_up_bar00: its
    // Menu button (ui002_bar02: its green plate, its icon and its word, hit-tested where the game put it) apart from the
    // hunter search's bar (ui002_bar01)
    {"town.menu", 0x0FC2D1CBu, 0x7FAB6DE8u, nullptr, 0x7FAB6DE8u, true, 252, 0, 320, 30},
    // (0.0.5c, Zax: «Solo multijugador… y el botón de Ayuda en el principal») its Ayuda button (ui002_bar00, at the
    // bar's left: shown while the world map's menu or the game's menus are open) apart from the bar
    {"town.help", 0x0FC2D1CBu, 0x91A50CC4u, nullptr, 0x91A50CC4u, true, 0, 0, 66, 30},
    // (0.0.5c, Zax: «que sea independiente: cuando lo muevo se mueve el botón de búsqueda de cazador») the same bar with the
    // world map's menu open is «Solo/multijugador»: a place of its own then (kSoloKey; its name only here, no group)
    {"town.solo", 0u, 0u, nullptr, 0u, false, 66, 0, 252, 30},
    // (0.0.5c, Zax: «el botón de Solo/multijugador se mueve cuando se pone el Chat y Teclado… funcionan diferente, no
    // ligados a posición») in the local and online modes the same bar is «Chat», and its left button «Teclado»: places of
    // their own too (kChatKey, kKeysKey; their names only here)
    {"town.chat", 0u, 0u, nullptr, 0u, false, 66, 0, 252, 30},
    {"town.keys", 0u, 0u, nullptr, 0u, false, 0, 0, 66, 30},
    // (0.0.5c, Zax, with a picture of the local mode's «Info de jugador»: «desfragmenta esta nota») lyt\...\ui500_PL_list
    // in three: its title strip (the null 26135EA0), the players' cards (the four nulls of the hunters in the room, one
    // piece: the game answers a touch on them where it put them) and its board (the null C3BF6F7A): each with its own
    // place over the group's, which has no box of its own on the placing screen
    {"info.board", 0xF5D23813u, 0xC3BF6F7Au, nullptr, 0xC3BF6F7Au, false, 3, 74, 261, 238},
    {"info.title", 0xF5D23813u, 0x26135EA0u, nullptr, 0x26135EA0u, false, 3, 74, 261, 100},
    {"info.cards", 0xF5D23813u, 0xD59593DCu, nullptr, 0xD59593DCu, true, 3, 100, 261, 234,
     {0x4C9CC266u, 0x3B9BF2F0u, 0xA5FF6753u}},
    // (0.0.7 prueba 392, Zax at the Arena's choice of equipment: «desfragmenta ese cuadro con iconos… yo lo ajusto»; prueba
    // 391's measure of lyt ui497) its four big buttons (the nulls of a 2 × 2 grid, 62 apart) and its row of weapons, each
    // with its own place over the board's; the game answers a touch on them where it put them
    // (prueba 395, from prueba 394's measure, Zax: «no se mueven libremente… esos iconos que sean independientes»: 392
    // read the layout's x as the screen's and swapped the columns; the layout's x runs against the screen's) its four
    // big buttons by their words (Items 5 letters, Equipment 9, Status 6, Skill Info 10): each frame 60 × 60
    {"arena.items", 0xADFBD5A1u, 0x6E4A871Au, nullptr, 0x6E4A871Au, true, 197, 32, 257, 92},
    {"arena.equipment", 0xADFBD5A1u, 0xF743D6A0u, nullptr, 0xF743D6A0u, true, 259, 32, 319, 92},
    {"arena.status", 0xADFBD5A1u, 0x8044E636u, nullptr, 0x8044E636u, true, 197, 94, 257, 154},
    {"arena.skills", 0xADFBD5A1u, 0x1E207395u, nullptr, 0x1E207395u, true, 259, 94, 319, 154},
    // its five weapons one by one: the slot's frame (a null of ui497's slot row, 38 apart) with its icon (a sprite of
    // the icons' row); the lit frame (8CB6F178) goes with the weapon it lights (PlaceParts)
    {"arena.weapon1", 0xADFBD5A1u, 0x5DF20656u, nullptr, 0x5DF20656u, true, 9, 157, 45, 187, {0x91BBEF31u}},
    {"arena.weapon2", 0xADFBD5A1u, 0xC4FB57ECu, nullptr, 0xC4FB57ECu, true, 47, 157, 83, 187, {0x08B2BE8Bu}},
    {"arena.weapon3", 0xADFBD5A1u, 0xB3FC677Au, nullptr, 0xB3FC677Au, true, 85, 157, 121, 187, {0x7FB58E1Du}},
    {"arena.weapon4", 0xADFBD5A1u, 0x2D98F2D9u, nullptr, 0x2D98F2D9u, true, 123, 157, 159, 187, {0xE1D11BBEu}},
    {"arena.weapon5", 0xADFBD5A1u, 0x5A9FC24Fu, nullptr, 0x5A9FC24Fu, true, 161, 157, 197, 187, {0x96D62B28u}},
};
constexpr u32 kSoloKey = 0x0FC2D1CBu ^ 0x5A4D0000u;
constexpr u32 kChatKey = 0x0FC2D1CBu ^ 0x5A4E0000u, kKeysKey = 0x91A50CC4u ^ 0x5A4E0000u;
constexpr int kPartSolo = 5, kPartChat = 6, kPartKeys = 7;  // (their numbers in kParts)
bool bar_online = false;  // (Frame's, for PlaceParts: the town's bar is the local / online mode's «Teclado · Chat»)
constexpr int kPartCount = static_cast<int>(std::size(kParts));
/// (prueba 398) a group cut into pieces of its own (kParts)
bool HasParts(u32 hash) {
    return hash != 0 && std::any_of(std::begin(kParts), std::end(kParts), [&](const PartDef& p) { return p.group == hash; });
}
/// (153) what the town's name and its buttons frame on the placing screen without their pieces (onescreen_boxes.inc's
/// boxes are the whole groups')
bool RestBox(u32 hash, float& left, float& top, float& right, float& bottom) {
    switch (hash) {
    case 0x85DD9D71u: left = 0, top = 71, right = 86, bottom = 89; return true;      // ui421_midasi_mura: the name
    case 0xF64D8AF5u: left = 258, top = 94, right = 320, bottom = 166; return true;  // ui421_button_icon: for hire
    case 0x0FC2D1CBu: left = 66, top = 0, right = 252, bottom = 30; return true;     // ui002_up_bar00: the search (158), Solo / multijugador (0.0.5c: Ayuda apart)
    default: return false;
    }
}
/// A group placed this frame, as Frame placed it: its block, the table's place, the one drawn, its own screen.
struct PlacedGroup {
    u32 group = 0, hash = 0;
    int ruled = -1;
    Place table, drawn;
    float ex = 0, ey = 0;  // the town's edge (TownDx, kTownMarginY)
    int own = 1;
    bool top = false, shown = false;
    bool rest_hidden = false;  // (prueba 398) hidden by the player: only its pieces are drawn
};
/// A null a piece moved: the game's values and what was written (its scale at its data's + 0x10).
constexpr u32 NULL_SCALE = 0x10;
std::string touch_log;  // (158: the diagnosis's lines, taken by TakeTouchLog)
struct PartNote {
    u32 group = 0, hash = 0, scale_at = NULL_SCALE, pos_at = 0;  // (395: a sprite's place at + 0x10, its scale + 0x28)
    float game[4]{}, wrote[4]{};  // x, y, scale x, scale y
};
std::unordered_map<u32, PartNote> part_notes;  // pane address -> note
std::unordered_set<u32> part_moved;  // (the panes the pieces moved this frame)
std::unordered_set<u32> rest_hidden_groups;  // (prueba 398: this frame's groups hidden but for their pieces)
constexpr int kArenaWeapon1 = kPartCount - 5;  // (prueba 395: the Arena's five weapons, the last pieces)
// (the routing bounds of the moved pieces, two lists: the published one is read while the next is filled)
Bounds part_bounds[2][kPartCount];
std::vector<Bounds> creation_bounds[2];  // (161: the creation's pieces, each by its frame, double: one is published)
int creation_side = 0;
int part_side = 0;

u32 FindPane(RCtx* ctx, u32 group, u32 name) {
    u32 stack[8];
    int depth = 0;
    u32 pane = rd32(ctx, group + GROUP_FIRST_PANE);
    for (int walked = 0; pane != 0 && walked < 4096; ++walked) {
        if (rd32(ctx, pane) == name) return pane;
        if (const u32 child = rd32(ctx, pane + PANE_CHILD); child != 0 && depth < 8) {
            stack[depth++] = rd32(ctx, pane + PANE_NEXT);
            pane = child;
            continue;
        }
        pane = rd32(ctx, pane + PANE_NEXT);
        while (pane == 0 && depth > 0) pane = stack[--depth];
    }
    return 0;
}
/// A pane and every pane under it drawn again (their draw nodes follow the new values).
void RedrawTree(RCtx* ctx, u32 group, u32 top) {
    Redraw(ctx, group, top);
    u32 stack[8];
    int depth = 0;
    u32 pane = rd32(ctx, top + PANE_CHILD);
    for (int walked = 0; pane != 0 && walked < 512; ++walked) {
        if (rd8(ctx, pane + PANE_KIND) <= 2) Redraw(ctx, group, pane);
        if (const u32 child = rd32(ctx, pane + PANE_CHILD); child != 0 && depth < 8) {
            stack[depth++] = rd32(ctx, pane + PANE_NEXT);
            pane = child;
            continue;
        }
        pane = rd32(ctx, pane + PANE_NEXT);
        while (pane == 0 && depth > 0) pane = stack[--depth];
    }
}
void WriteFloat(RCtx* ctx, u32 at, float v) {
    u32 w;
    std::memcpy(&w, &v, 4);
    wr32(ctx, at, w);
}
float ReadFloat(RCtx* ctx, u32 at) {
    const u32 w = rd32(ctx, at);
    float v;
    std::memcpy(&v, &w, 4);
    return v;
}
/// The pane's four values (x, y, scale x, scale y) at its data.
// (0.2.0-beta 158, from the phone's log: a null's data: x at +0, y at +4, its turns at +8 and +0xC, its scale at +0x10
// and +0x14, its colour at +0x18, its flags at +0x28 (bit 7 shown). 153–157 wrote y and a turn as x and y, and the
// pieces never left their groups)
void PaneValues(RCtx* ctx, u32 data, u32 scale_at, float (&v)[4], u32 pos_at = 0) {
    v[0] = ReadFloat(ctx, data + pos_at), v[1] = ReadFloat(ctx, data + pos_at + 4);
    v[2] = ReadFloat(ctx, data + scale_at), v[3] = ReadFloat(ctx, data + scale_at + 4);
}
void SetPaneValues(RCtx* ctx, u32 group, u32 pane, u32 data, u32 scale_at, const float (&v)[4], u32 pos_at = 0) {
    WriteFloat(ctx, data + pos_at, v[0]), WriteFloat(ctx, data + pos_at + 4, v[1]);
    WriteFloat(ctx, data + scale_at, v[2]), WriteFloat(ctx, data + scale_at + 4, v[3]);
    RedrawTree(ctx, group, pane);
}
/// A piece's pane back as the game had it (unless the game set it since).
void GivePaneBack(RCtx* ctx, u32 pane, const PartNote& n) {
    if (rd32(ctx, pane) != n.hash) return;
    const u32 data = rd32(ctx, pane + PANE_DATA);
    if (data == 0) return;
    float now[4];
    PaneValues(ctx, data, n.scale_at, now, n.pos_at);
    if (std::memcmp(now, n.wrote, sizeof now) == 0) SetPaneValues(ctx, n.group, pane, data, n.scale_at, n.game, n.pos_at);
}
void HideNamed(RCtx* ctx, u32 group, const u32* names, int count);
/// (prueba 395) A pane of a piece moved in its group's layout, L' = k L - d, its own scale times k; a null's place is its
/// data's + 0, a sprite's + 0x10 (its scale + 0x28: prueba 394's measure); the game's values are noted and given back.
void MovePane(RCtx* ctx, u32 group, u32 pane, u32 name, float k, float dx, float dy, bool hide, bool moved) {
    const u32 data = pane ? rd32(ctx, pane + PANE_DATA) : 0;
    if (data == 0 || !moved) return;
    const u32 kind = rd8(ctx, pane + PANE_KIND);
    if (kind > 1) return;  // (a null or a sprite only)
    const u32 pos_at = kind == 0 ? 0x10u : 0u, scale_at = kind == 0 ? 0x28u : NULL_SCALE;
    float now[4];
    PaneValues(ctx, data, scale_at, now, pos_at);
    const auto it = part_notes.find(pane);
    PartNote& n = part_notes[pane];
    if (it == part_notes.end() || n.hash != name || std::memcmp(now, n.wrote, sizeof now) != 0) {
        n = PartNote{group, name, scale_at, pos_at};
        std::memcpy(n.game, now, sizeof now);  // (the game's, new or set again)
    }
    float want[4] = {k * n.game[0] - dx, k * n.game[1] - dy, k * n.game[2], k * n.game[3]};
    if (hide) want[0] += 20000.0f;  // (hidden by the player: far out of sight)
    if (std::memcmp(now, want, sizeof now) != 0) SetPaneValues(ctx, group, pane, data, scale_at, want, pos_at);
    std::memcpy(n.wrote, want, sizeof want);
    part_moved.insert(pane);
}
struct WeaponMove {
    u32 group = 0;
    float k = 1, dx = 0, dy = 0;
    bool hide = false, moved = false;
};
/// (153) The pieces of the groups placed this frame: where each is, for the placing screen and the touch.
void PlaceParts(RCtx* ctx, const std::vector<PlacedGroup>& groups, const std::unordered_map<u32, UserPlace>& users,
                bool editing, std::unordered_map<u32, UserBlock>& edit_blocks, std::vector<RoutedGroup>& input_groups) {
    std::unordered_set<u32>& touched = part_moved;
    touched.clear();
    part_side ^= 1;
    WeaponMove weapon_move[5];
    // (prueba 398) a group the player hid that has pieces: its root panes that hold none of its pieces are hidden
    for (const PlacedGroup& g : groups) {
        if (!g.rest_hidden || !g.top) continue;
        u32 names[64];
        int count = 0;
        for (u32 root = rd32(ctx, g.group + GROUP_FIRST_PANE); root != 0 && count < 63; root = rd32(ctx, root + PANE_NEXT)) {
            bool holds = rd32(ctx, root) == 0x8CB6F178u;  // (the Arena's lit weapon frame goes with its weapons)
            for (const PartDef& p : kParts) {
                if (p.group != g.hash || holds) continue;
                for (int m = 0; m < 4 && !holds; ++m) {
                    const u32 name = m == 0 ? p.pane : p.more[m - 1];
                    if (name == 0) continue;
                    if (rd32(ctx, root) == name) { holds = true; break; }
                    u32 stack[8];
                    int depth = 0;
                    u32 pane = rd32(ctx, root + PANE_CHILD);
                    for (int walked = 0; pane != 0 && walked < 512 && !holds; ++walked) {
                        if (rd32(ctx, pane) == name) holds = true;
                        if (const u32 child = rd32(ctx, pane + PANE_CHILD); child != 0 && depth < 8) {
                            stack[depth++] = rd32(ctx, pane + PANE_NEXT);
                            pane = child;
                            continue;
                        }
                        pane = rd32(ctx, pane + PANE_NEXT);
                        while (pane == 0 && depth > 0) pane = stack[--depth];
                    }
                }
            }
            // (prueba 399, Zax: «se puede ocultar pero no desaparece»: a root null's shown bit hid nothing) far out of
            // sight, as a hidden piece is, and given back when it is shown again
            if (!holds && rd32(ctx, root) != 0) MovePane(ctx, g.group, root, rd32(ctx, root), 1.0f, 0.0f, 0.0f, true, true);
        }
        (void)names; (void)count;
    }
    for (int i = 0; i < kPartCount; ++i) {
        const PartDef& part = kParts[i];
        const PlacedGroup* g = nullptr;
        // (0.0.5c, found on the phone: «Info de jugador» is a block of the table and a piece the touch screen brings, two
        // entries; the last is where it is drawn) the last one placed
        for (const PlacedGroup& p : groups) {
            if (p.hash == part.group && p.top && p.shown) g = &p;
        }
        if (g == nullptr || g->drawn.scale <= 0) continue;
        // (0.0.5c, found on Zax's phone: in the local and online modes «Teclado» is the left end of the Chat's own bar, not
        // the Ayuda button's pane, which the game leaves out of sight there) no piece of its own there yet: Teclado goes
        // with Chat, and no box on the placing screen moves a pane nobody sees
        if (bar_online && part.key == 0x91A50CC4u) continue;
        // where the group is drawn: touch pixels p to scale * (p - (160, 120)) + (200, 120) + t
        const float S = g->drawn.scale, tx = g->drawn.tx[g->own] + g->ex, ty = g->drawn.ty + g->ey;
        // where the piece is to be: its own place over the table's (the player's key), or another block's
        float S2 = S, tx2 = tx, ty2 = ty;
        bool hide = false, found = false;
        if (part.follow != nullptr) {
            const int block = BlockOfId(part.follow);
            for (const PlacedGroup& p : groups) {
                if (p.ruled == block && p.top && p.shown) {
                    S2 = p.drawn.scale, tx2 = p.drawn.tx[p.own] + p.ex, ty2 = p.drawn.ty + p.ey;
                    found = true;
                    break;
                }
            }
            if (!found) continue;
        } else {
            S2 = g->table.scale, tx2 = g->table.tx[g->own], ty2 = g->table.ty;
            // (0.0.5c, found on the phone: the table's place of «Info de jugador» is the whole touch screen, and its pieces
            // went out of sight) its pieces start where the player had the whole of it: the group has no box of its own
            // on the placing screen any more, so its place no longer moves them
            if (part.group == 0xF5D23813u) S2 = g->drawn.scale, tx2 = g->drawn.tx[g->own], ty2 = g->drawn.ty;
            const u32 own_key = bar_online && part.key == 0x91A50CC4u ? kKeysKey : part.key;  // (0.0.5c: Teclado apart)
            if (const auto u = users.find(own_key); u != users.end() && u->second.scale > 0) {
                S2 *= u->second.scale;
                tx2 = u->second.scale * tx2 + u->second.dx;
                ty2 = u->second.scale * ty2 + u->second.dy;
                hide = u->second.mode == UserMode::Hidden;
            }
            tx2 += g->ex, ty2 += g->ey;
        }
        // the move in the group's layout: L' = k L - d (the layout's x and y run against the screen's)
        const float k = S2 / S, dx = (tx2 - tx) / S, dy = (ty2 - ty) / S;
        const bool moved = k != 1.0f || dx != 0 || dy != 0 || hide;
        for (int m = 0; m < 4; ++m) {  // (0.0.5c: its pane and the ones moved with it)
            const u32 name = m == 0 ? part.pane : part.more[m - 1];
            if (name == 0) continue;
            const u32 pane = FindPane(ctx, g->group, name);
            MovePane(ctx, g->group, pane, name, k, dx, dy, hide, moved);
        }
        // (prueba 395) the Arena's lit weapon frame goes with the weapon it lights
        if (part.group == 0xADFBD5A1u && part.more[0] != 0) {
            const int slot = i - kArenaWeapon1;
            if (slot >= 0 && slot < 5) weapon_move[slot] = WeaponMove{g->group, k, dx, dy, hide, moved};
        }
        // touch: a touch on the piece where it is drawn goes to the game's touch screen where the game put it (its
        // boundary is not moved), before any group under it
        if (part.touched && !hide) {
            Bounds& b = part_bounds[part_side][i];
            b = Bounds{part.group, part.left, part.top, part.right, part.bottom};
            RoutedGroup r{&b, {true, S2, tx2, ty2}};
            r.first = true;
            // (0.0.5c) before its own group's route: a piece over its group (the cards over «Info de jugador») wins
            input_groups.insert(input_groups.begin(), r);
        }
        // the placing screen: the piece by itself, while the game shows it (155: no empty frame for a sign it hides)
        bool part_shown = true;
        if (part.pane != 0) {
            u32 at = 0;
            const u32 pane = FindPane(ctx, g->group, part.pane);
            const u32 bit = pane ? ShownBit(ctx, pane, &at) : 0;
            part_shown = bit == 0 || (rd32(ctx, at) & bit) != 0;
        }
        if (editing && part.key != 0 && part_shown) {
            const bool keys = bar_online && part.key == 0x91A50CC4u;
            const u32 own_key = keys ? kKeysKey : part.key;
            UserBlock& e = edit_blocks[own_key];
            e = UserBlock{own_key, hide ? 4 : 1, (part.left - 160) * S2 + 200 + tx2, (part.top - 120) * S2 + 120 + ty2,
                          (part.right - 160) * S2 + 200 + tx2, (part.bottom - 120) * S2 + 120 + ty2,
                          static_cast<int>(Table::kBlockCount) + (keys ? kPartKeys : i)};
        }
    }
    // (prueba 395) the lit frame of the Arena's weapons (8CB6F178, moved by the game 38 apart, slot by slot): with the
    // weapon it stands on
    if (weapon_move[0].group != 0) {
        const u32 group = weapon_move[0].group;
        const u32 lit = FindPane(ctx, group, 0x8CB6F178u);
        const u32 data = lit ? rd32(ctx, lit + PANE_DATA) : 0;
        if (data != 0) {
            float x = ReadFloat(ctx, data);
            if (const auto it = part_notes.find(lit); it != part_notes.end() && it->second.wrote[0] == x) x = it->second.game[0];
            const int slot = std::clamp(static_cast<int>(std::lround(-x / 38.0f)), 0, 4);
            const WeaponMove& w = weapon_move[slot];
            if (w.group != 0) MovePane(ctx, group, lit, 0x8CB6F178u, w.k, w.dx, w.dy, w.hide, w.moved);
        }
    }
    // the panes no piece moves this frame: back as the game had them
    for (auto it = part_notes.begin(); it != part_notes.end();) {
        if (touched.count(it->first) != 0) {
            ++it;
            continue;
        }
        GivePaneBack(ctx, it->first, it->second);
        it = part_notes.erase(it);
    }
}

/// (155) The panes of `group` named in `names` (0 ends it) hidden as HidePanes hides the table's, for this frame.
void HideNamed(RCtx* ctx, u32 group, const u32* names, int count) {
    u32 stack[8];
    int depth = 0;
    u32 pane = rd32(ctx, group + GROUP_FIRST_PANE);
    for (int walked = 0; pane != 0 && walked < 4096; ++walked) {
        const u32 name = rd32(ctx, pane);
        for (int k = 0; k < count && names[k] != 0; ++k) {
            if (names[k] != name) continue;
            u32 at = 0;
            const u32 bit = ShownBit(ctx, pane, &at);
            if (bit == 0) break;
            Hidden& note = hidden[pane];
            note.group = group, note.hash = name, note.seen = note.kept = true;
            if (rd32(ctx, at) & bit) {
                wr32(ctx, at, rd32(ctx, at) & ~bit);
                Redraw(ctx, group, pane);
            }
            break;
        }
        if (const u32 child = rd32(ctx, pane + PANE_CHILD); child != 0 && depth < 8) {
            stack[depth++] = rd32(ctx, pane + PANE_NEXT);
            pane = child;
            continue;
        }
        pane = rd32(ctx, pane + PANE_NEXT);
        while (pane == 0 && depth > 0) pane = stack[--depth];
    }
}

/// (0.2.0-beta 154, Zax: «presta atención a la pantalla inferior: esos datos no se plasman en la principal, quiero que
/// lo haga») The touch screen's menus the arrangement leaves on the touch screen (the world map, the Guild Card, the
/// gestures, friends, the hunter search's choice, the panels' groups and shortcuts, the hunters for hire's buttons):
/// in the town, while one of them is open, every one of them that shows is drawn on the top screen too, together, as
/// one piece («Menús de la pantalla inferior» on the placing screen: centred, at 85 %, movable and sizable), and a
/// touch on it is the game's own under it. The common page marks and buttons (ui006's «« 1/2 »», its arrows, Aceptar,
/// Atrás) go with that piece, or with the quest list where it is open: they are its page and its buttons.
struct PanelName {
    u32 hash;
    u8 role;  // PANEL_MEMBER, PANEL_TRIGGER (its showing opens the piece), PANEL_PAGE (ui006's, with the list too)
};
constexpr u8 PANEL_TRIGGER = 1, PANEL_PAGE = 2;  // (0: a member only)
constexpr PanelName kPanelNames[] = {
    {0x0A4A3626u, 1},  // ui430_l_worldmap
    {0x13F46927u, 0},  // ui501_furatto_irai_2
    {0x1B2BBF04u, 0},  // ui504_arrow_red
    {0x1EDAA111u, 1},  // ui004_set_window
    {0x1F0E36B4u, 1},  // ui501_furatto_list
    {0x20C0CBBDu, 0},  // ui007_short_s
    {0x21F24AD9u, 0},  // ui501_button_idou
    {0x2240EC42u, 2},  // ui006_button01
    {0x285C518Du, 0},  // ui002_down_bar00
    {0x2C7D6173u, 0},  // ui430_l_kami_big
    {0x31AB5314u, 1},  // ui503_syogo_window
    {0x31E7A2CAu, 0},  // ui002_myset
    {0x3FAE0D3Eu, 0},  // ui004_button11
    {0x40ACC65Eu, 1},  // ui503_hensyu_window
    {0x43A4FD52u, 0},  // ui007_cross_base
    {0x48A93DA8u, 0},  // ui004_button10
    {0x4DCD4A94u, 1},  // ui004_customize
    {0x4F70A658u, 0},  // ui504_red_line
    {0x523797F0u, 1},  // ui004_myset
    {0x54923B47u, 0},  // ui060_PL_buki_bougu
    {0x5547DCD4u, 2},  // ui006_button00
    {0x5581EFC4u, 0},  // ui007_button0
    {0x58F49C97u, 2},  // ui006_right00
    {0x592289C3u, 0},  // ui060_online
    {0x5969BF97u, 2},  // ui006_left00
    {0x5B40D801u, 0},  // ui060_ita_1
    {0x5F094D4Cu, 1},  // ui060_player
    {0x6413CF00u, 1},  // ui420_guild
    {0x65840B89u, 0},  // ui430_l_kami_small
    {0x67D67E95u, 1},  // ui430_l_botan_3
    {0x694473E1u, 1},  // ui007_set_window
    {0x6BDC7967u, 0},  // ui007_waku
    {0x70741515u, 0},  // ui430_ad_hoc_icon
    {0x76BCA286u, 0},  // ui430_l_genzai
    {0x7C90987Du, 1},  // ui004_set_window01
    {0x84C9EB87u, 0},  // ui007_button
    {0x8AFD389Du, 0},  // ui501_furatto_irai_1
    {0x8C3540D8u, 0},  // ui430_l_cursor
    {0x8C55CD13u, 2},  // ui006_page
    {0x8D1D570Bu, 0},  // ui430_l_online_icon
    {0x950F29DDu, 0},  // ui430_l_uraita
    {0x96B39AE9u, 0},  // ui501_button_kakutei
    {0x972B3408u, 0},  // ui501_button_q_irai
    {0x99B301ADu, 1},  // ui007_shortcut
    {0x9BB7ADB8u, 0},  // ui060_midasi
    {0x9F6E82D2u, 0},  // ui004_help01
    {0xA65BF649u, 1},  // ui430_l_tansaku
    {0xA901EFD9u, 0},  // ui002_seach
    {0xADC8C648u, 0},  // ui007_short_l
    {0xB386A59Eu, 0},  // ui002_custum
    {0xBB49BDF8u, 2},  // ui006_button02
    {0xC24989BBu, 0},  // ui060_ita_2
    {0xC7781A31u, 1},  // ui504_guildcard_list
    {0xD4DB4ACDu, 1},  // ui420_action
    {0xD8E3F5EDu, 0},  // ui060_yajirusi
    {0xE88621F3u, 0},  // ui060_midasi_1
    {0xEC4402B6u, 0},  // ui430_l_kyoten
    {0xEC74676Bu, 0},  // ui430_offline_icon
    {0xEF868990u, 1},  // ui430_l_botan
    {0xF2F513BDu, 0},  // ui060_caravan
    {0xF5D23813u, 1},  // ui500_PL_list
    {0xFF8845EFu, 1},  // ui420_frend
};
/// (160) ui006's Yes / No / Back plates.
bool IsPlate(u32 hash) { return hash == 0x5547DCD4u || hash == 0x2240EC42u || hash == 0xBB49BDF8u; }
/// The role of a group in the piece, or -1.
int PanelRole(u32 hash) {
    const auto* it = std::lower_bound(std::begin(kPanelNames), std::end(kPanelNames), hash,
                                      [](const PanelName& n, u32 h) { return n.hash < h; });
    return it != std::end(kPanelNames) && it->hash == hash ? it->role : -1;
}
/// The piece's key for the player's place, and its default: the touch screen centred on the top screen, at 85 %.
constexpr u32 PANEL_KEY = 0x5A415802u;
constexpr float kPanelScale = 0.85f;
// (the town's own menus that close its pieces on the touch screen, kept open on the top one: ui420_guild, _action,
// _frend, the Guild Card's, the gestures' and the friends' buttons)
constexpr u32 kTownMenus[] = {0x6413CF00u, 0xD4DB4ACDu, 0xFF8845EFu};
std::unordered_set<u32> panel_groups;  // (the groups the piece put on the top screen, last frame)
/// (0.2.0-beta 158, Zax: «quisiera poder mover sus iconos, el mapa, el fondo, el botón atrás, eso nomás») the world
/// map's menu in pieces of its own over the piece's place: its back board, its map, its marks (the places' medallions
/// and papers, where the hunter is, the cursor) and the Yes / No / Back buttons. Each has its own place on the placing
/// screen (the player's, over the piece's) and can be hidden by itself (the board, say). Their frames, in the touch
/// screen's pixels.
struct PanelPiece {
    const char* id;
    u32 key;                 // the player's place's key (its own: the groups' hashes are the table's blocks' keys)
    u32 groups[5];
    float left, top, right, bottom;
};
constexpr PanelPiece kPanelPieces[] = {
    {"panel.board", 0x5A415810u, {0x950F29DDu}, 0, 0, 320, 240},                                    // ui430_l_uraita
    {"panel.map", 0x5A415811u, {0x0A4A3626u}, 8, 22, 312, 222},                                     // ui430_l_worldmap
    {"panel.marks", 0x5A415812u, {0xEC4402B6u, 0x65840B89u, 0x2C7D6173u, 0x76BCA286u, 0x8C3540D8u},  // _kyoten, _kami_small,
     15, 42, 303, 187},                                                                             // _kami_big, _genzai, _cursor
    {"panel.buttons", 0x5A415813u, {0x5547DCD4u, 0x2240EC42u, 0xBB49BDF8u}, 262, 135, 318, 238},    // ui006_button00, 01, 02
};
constexpr int kPanelPieceCount = static_cast<int>(std::size(kPanelPieces));
/// (0.2.0-beta 161, Zax: «asegúrate de desfragmentarlo») the character creation's groups (lyt\title ui800, ui802,
/// ui811), which the table does not name: each a piece of its own on the placing screen, framed by what it draws (from
/// their layouts, in the touch screen's pixels)
struct CreationBox { u32 hash; float left, top, right, bottom; const char* id; };
constexpr CreationBox kCreationBoxes[] = {
    {0xC5443915u, 0, 0, 163, 31, "ui800:ui800_l_midashi"},
    {0xAA4CB539u, 1, 187, 257, 237, "ui006:ui006_help00"},  // (162: the black bar of the creation's message)
    // (169) the game's «Aceptar» / «Atrás» plates (and the third one some screens use), each a piece
    {0x5547DCD4u, 262, 170, 318, 203, "ui006:ui006_button00"},
    {0x2240EC42u, 262, 205, 318, 238, "ui006:ui006_button01"},
    {0xBB49BDF8u, 262, 135, 318, 168, "ui006:ui006_button02"},
    {0x33D0ED97u, 35, 66, 279, 114, "ui800:ui800_l_hadairo"},  // (166: measured on the phone; it was 31 px off)
    {0x46C14348u, 234, 5, 311, 33, "ui800:ui800_l_kirikae"},   // (166: the L R «Categoría» only, as drawn)
    // (166, Zax: «hay botones que no se pueden seleccionar») the creation's other screens: their lists, colours and buttons
    // (onescreen_boxes.inc's boundaries)
    {0x64DED9EBu, 8, 34, 313, 126, "ui415:ui415_l_botan_4"},
    {0x13D9E97Du, 8, 34, 314, 150, "ui415:ui415_l_botan_5"},
    {0xE6E5FED7u, 106, 162, 202, 181, "ui415:ui415_l_botan_iro"},  // (167: measured on the phone)
    // (171, Zax: «page 1 page 2 no responde al tacto»; measured on his phone: with the piece moved, a finger on the tabs
    // landed at the stylus's y 159 to 179, under this frame as it was (132 to 158), so no piece took it)
    {0xDE21B86Au, 179, 154, 320, 184, "ui415:ui415_l_botan_page"},
    {0x1EA5F3AFu, 134, 138, 185, 165, "ui415:ui415_l_sentaku_color"},  // (167: measured)
    {0x1FFFA3C8u, 132, 82, 310, 135, "ui415:ui415_l_colorscale"},
    {0xFDEE9B2Bu, 10, 148, 62, 179, "ui415:ui415_l_syoki"},  // (167: measured)
    {0xCC13B6D6u, 10, 160, 66, 197, "ui415:ui415_l_camera"},
    {0x8C3D7B75u, 0, 0, 320, 240, "ui800:ui800_l_uraita_p"},
    {0x01357680u, 0, 0, 320, 240, "ui800:ui800_l_uraita_o"},
    {0x9414AFF6u, 181, 174, 303, 204, "ui802:ui802_l_otomo"},
    {0x494EAB8Eu, 170, 152, 292, 181, "ui802:ui802_l_player"},
    {0xE0B258EBu, 0, 4, 127, 123, "ui802:ui802_l_kanban"},
    {0x205D88D2u, 241, 218, 320, 240, "ui802:ui802_l_botan"},
    {0xFB9E0A44u, 0, 22, 320, 159, "ui811:ui811_setumei"},
    {0xDDD6A0E6u, 0, 4, 256, 185, "ui811:ui811_system_button"},
};
constexpr int kCreationCount = static_cast<int>(std::size(kCreationBoxes));
/// (0.2.0-beta 162, Zax: «quiero mover cada recuadro; los iconos van en los recuadros, no separados») each choice of the
/// creation (lyt\lobby\ui415_l_botan_2's boxes, its icon from ui800_l_top_icon over it) a piece of its own: its box and
/// its icon moved together (their nulls / sprites, by the same amount), the choice's cursor with it while it is the one
/// chosen, and a touch on it given to the game where the game hit-tests it. Frames in the touch screen's pixels.
struct OptionPiece { u32 box, icon_player, icon_otomo; float left, top; };
constexpr OptionPiece kOptions[] = {
    {0xE59A0487u, 0x3C0D2A5Au, 0x32D6A268u, 8, 40},   {0x7C93553Du, 0xA5047BE0u, 0x52112B8Du, 163, 40},
    {0x0B9465ABu, 0xD2034B76u, 0x25161B1Bu, 8, 64},   {0x95F0F008u, 0x4C67DED5u, 0xBC1F4AA1u, 163, 64},
    {0xE2F7C09Eu, 0x3B60EE43u, 0xCB187A37u, 8, 88},   {0x7BFE9124u, 0xA269BFF9u, 0x557CEF94u, 163, 88},
    {0x0CF9A1B2u, 0xD56E8F6Fu, 0xBB728EB8u, 8, 112},  {0x9C46BC23u, 0x45D192FEu, 0, 163, 112},
    {0xEB418CB5u, 0x227BDF02u, 0, 8, 136},
};
constexpr int kOptionCount = static_cast<int>(std::size(kOptions));
constexpr u32 OPTION_KEY = 0x5A4158A0u;  // (+ its number: the player's place's key)
// (166, Zax: «cuando se va a ese apartado se distorsiona… que respeten orden diferente por cada nuevo») the same boxes are
// the other screens' lists (Ropa's «Tipo 1…6»): there, places of their own (the L R «Categoría» shown), not the main's
constexpr u32 OPTION_KEY_SUB = 0x5A4158B0u, UI800_SWITCH = 0x46C14348u;
constexpr u32 UI415_BOXES = 0x8DBD7CDEu, UI800_ICONS = 0x24CB4A41u, UI415_CURSOR = 0xCAD6AB05u;
struct Moved {
    u32 hash = 0;
    float game[2] = {}, wrote[2] = {};
    bool scaled = false;  // (168: a null's scale too, at its data + 0x10 / + 0x14)
    float game_scale[2] = {1, 1}, wrote_scale[2] = {1, 1};
};
/// (168, Zax: «que se separe el sexo, varón y mujer») the Sexo screen's two cards (lyt ui800_l_seibetsu: a null each,
/// with its frame and symbol under it, and the cursor's frame), each a piece of its own. Touch pixels: left, top.
struct SexCard { u32 root; float left, top; };
constexpr SexCard kSexCards[] = {{0xACEA26EDu, 16, 47}, {0x1A80419Fu, 166, 47}};  // Varón (layout x 144), Mujer (-6)
constexpr int kSexCount = 2;
constexpr u32 SEX_KEY = 0x5A4158C0u, UI800_SEX = 0xC8BBAD8Eu, UI800_SEX_CURSOR = 0xD69DBB1Du;
constexpr float kSexW = 140, kSexH = 128;
/// (171, Zax: «quiero que también hagas el mismo proceso con estos») the creation's other touch-screen groups (its
/// dialogs and messages, lyt\common\ui015, and the screens after the hunter's) are pieces of their own too, framed by
/// their boundaries (FrameBox), each noted the first time it is seen, with its layout's name for the placing screen
constexpr u32 UI015_BG = 0x0BF501DDu;  // (the dialogs' dark backdrop: it stays on the touch screen)
constexpr int kDynCount = 160;  // (0.0.5c: the touch screen's pieces brought to the top one too)
std::array<u32, kDynCount> dyn_hash{};
std::array<std::array<char, 48>, kDynCount> dyn_id{};
std::atomic<int> dyn_count{0};
std::unordered_map<u32, Moved> option_moved;  // (by pane: as the game had it, what we wrote)
std::vector<Bounds> option_bounds[2];
int option_side = 0;
int CreationIndex(u32 hash) {
    for (int i = 0; i < kCreationCount; ++i) if (kCreationBoxes[i].hash == hash) return i;
    return -1;
}
int PanelPieceOf(u32 hash) {
    for (int i = 0; i < kPanelPieceCount; ++i)
        for (const u32 g : kPanelPieces[i].groups)
            if (g != 0 && g == hash) return i;
    return -1;
}

/// (0.2.0-beta 155) The panels of a hunt's touch screen taken to the top one (SetExtract): the target camera's
/// (lyt\quest\ui601) and the Signal's (a one slot panel of ui610 whose ui610_sign shows). Each is drawn on the top
/// screen with its slot's centre at its HUD part's box's (hooks.cpp: 318, 70 and 318, 140), moved and sized as the part
/// is, and a touch on it is the game's on its slot.
struct Extract {
    int slot = -1;
    float scale = 1, tx = 0, ty = 0;
    bool hidden = false;
};
Extract extracts[2];
constexpr float kExtractAt[2][2] = {{318, 70}, {318, 140}};
std::unordered_map<u32, int> extracted;  // group address -> which (this frame's)
Bounds extract_bounds[2][2];
int extract_side = 0;
// ui601_panel00, ui601_panel01, ui601_target00
constexpr u32 kTargetGroups[] = {0x42A3E03Du, 0x35A4D0ABu, 0xFEF62AB1u};
// ui610_panel_1x1 … _6, and their ui610_sign … _6
constexpr u32 kSignalGroups[6] = {0x4476056Cu, 0x4CD68449u, 0x3BD1B4DFu, 0xA5B5217Cu, 0xD2B211EAu, 0x4BBB4050u};
constexpr u32 kSignalPanes[6] = {0xB1600BE3u, 0x1775D8DCu, 0x6072E84Au, 0xFE167DE9u, 0x89114D7Fu, 0x10181CC5u};
// (155, Zax: «que no tenga ese recuadro amarillo ni símbolos cremas: que esté solo el recuadro del monstruo y de la
// señal») their panel's cream plate and its tap's cream flash, hidden while they are on the top screen: ui601's base00 /
// kouka00 (one monster), base01, base02, kouka10, kouka11 (two); ui610's base and kouka of each one slot panel
// (158, Zax: «quiero que el borde no sea rojo y largo, que se limite al icono central») the plates' and the effect
// frames' sprites too, not only their nulls: with one monster (ui601_panel00) its long plate still showed, tinted red
constexpr int kTargetPlateCount = 20;
constexpr u32 kTargetPlates[3][kTargetPlateCount] = {
    {0xEB1B6F93u, 0xE2470B8Au, 0xDD20E446u, 0x092AD714u, 0x7E2DE782u, 0xE724B638u, 0x44D79B27u, 0x33D0ABB1u, 0xAAD9FA0Bu,
     0x5DCCAA66u, 0x2ACB9AF0u, 0xB3C2CB4Au, 0x76E1F9A5u, 0, 0, 0, 0, 0, 0, 0},
    {0x9C1C5F05u, 0x05150EBFu, 0xFB5C3ACBu, 0x8C5B0A5Du, 0xAA27D4D0u, 0x332E856Au, 0xB196B071u, 0xA3231F9Fu, 0x79B7B297u,
     0x0EB08201u, 0x97B9D3BBu, 0xE0BEE32Du, 0x7EDA768Eu, 0x09DD4618u, 0x90D417A2u, 0xC10BD5F2u, 0xB60CE564u, 0x2F05B4DEu,
     0xD810E4B3u, 0xAF17D425u},
    {0}};
constexpr u32 kTargetPlatesMore[2] = {0x361E859Fu, 0xF33DB770u};  // (panel01's last two effect sprites)
// (158, Zax: «el de señal se descarta de sacar del panel, que esté ese botón clásico») the Signal's panel is taken to
// the top screen whole, as the game draws it: nothing of it hidden (155–157 hid its plate, its name and its square)

/// Every group back as the game had it (the option went off).
void GiveAllBack(RCtx* ctx) {
    const u32 layout = rd32(ctx, SMHLAYOUT_INSTANCE);
    const u32 main = layout ? rd32(ctx, layout + SMHLAYOUT_MAIN) : 0;
    const u32 list = main ? rd32(ctx, main + ULAYOUT_GROUPS) : 0;
    const u32 count = main ? std::min<u32>(rd32(ctx, main + ULAYOUT_GROUP_COUNT), 0x2000) : 0;
    for (u32 i = 0; list != 0 && i < count; ++i) {
        const u32 group = rd32(ctx, list + 4 * i);
        auto it = notes.find(group);
        if (it != notes.end() && rd32(ctx, group) == it->second.hash) {
            GiveBackView(ctx, group, it->second);
            GiveBackPriority(ctx, group, it->second);
        }
        for (const auto& [pane, h] : hidden) {
            if (h.group == group) ShowAgain(ctx, pane, h);
        }
    }
    for (const auto& [pane, n] : part_notes) GivePaneBack(ctx, pane, n);  // (153)
    part_notes.clear();
    panel_groups.clear();  // (154: their notes are given back above)
    notes.clear();
    smithy_shown.store(false, std::memory_order_relaxed);  // (prueba 375)
    moves.clear();
    cuts.clear();
    right_edge.clear();
    copies.clear();
    hidden.clear();
}

/// The scissor of the draw's next group: the console's 400 pixels in the middle of a wider picture (`cut`), or the
/// game's own back after a group that had them. What the game set in between (a list's own scissor) is left as it is.
/// (132) `move`: the player's place for the group's block: the window goes with it.
void Cut(RCtx* ctx, u32 draw, bool cut, CutMove move = {}) {
    u32 now[4];
    for (u32 i = 0; i < 4; ++i) now[i] = rd32(ctx, draw + CDRAW_SCISSOR + 4 * i);
    const bool ours = scissor.on && scissor.draw == draw && std::equal(now, now + 4, scissor.ours);
    if (!cut) {
        if (ours) {
            for (u32 i = 0; i < 4; ++i) wr32(ctx, draw + CDRAW_SCISSOR + 4 * i, scissor.game[i]);
            wr32(ctx, draw + CDRAW_STATE, rd32(ctx, draw + CDRAW_STATE) | CDRAW_STATE_SCISSOR);
        }
        if (scissor.draw == draw) scissor.on = false;
        return;
    }
    if (!ours) std::copy(now, now + 4, scissor.game);  // (the game's: kept while the next groups are cut too)
    const u32* game = scissor.game;
    // the console's rows: centred in the viewport's (the picture's width), within the game's scissor
    const u32 v0 = rd32(ctx, draw + CDRAW_VIEWPORT_RECT + 4), v1 = rd32(ctx, draw + CDRAW_VIEWPORT_RECT + 12);
    if (v1 <= v0 + CONSOLE_ROWS || v1 > 0x1000) {
        scissor.on = false;
        return;
    }
    u32 first = v0 + (v1 - v0 - CONSOLE_ROWS) / 2, last = first + CONSOLE_ROWS;
    const float shrink = menu_shrink.load(std::memory_order_relaxed);  // (the menus made smaller: their cut too)
    move.scale *= shrink, move.dx *= shrink;
    if (move.scale != 1.0f || move.dx != 0.0f) {
        // (132) the rows run along the screen's width one way or the other: the projection's row for it says which, as
        // it says where a move to the right goes (ObjectConstants: clip y less tx times m11; the viewport's rows grow
        // with clip y)
        float m[16];
        const float way = MapOrtho(ctx, draw, m) && m[5] < 0.0f ? 1.0f : -1.0f;
        const float half = 0.5f * CONSOLE_ROWS * std::clamp(move.scale, 0.25f, 4.0f);
        const float mid = 0.5f * static_cast<float>(v0 + v1) + way * move.dx;
        first = static_cast<u32>(std::clamp(std::floor(mid - half), static_cast<float>(v0), static_cast<float>(v1)));
        last = static_cast<u32>(std::clamp(std::ceil(mid + half), static_cast<float>(first), static_cast<float>(v1)));
    }
    const u32 lo = std::max(game[1], first), hi = std::max(lo, std::min(game[3], last));
    const u32 want[4] = {game[0], lo, game[2], hi};
    scissor.draw = draw;
    scissor.on = true;
    std::copy(want, want + 4, scissor.ours);
    if (!std::equal(now, now + 4, want)) {
        for (u32 i = 0; i < 4; ++i) wr32(ctx, draw + CDRAW_SCISSOR + 4 * i, want[i]);
        wr32(ctx, draw + CDRAW_STATE, rd32(ctx, draw + CDRAW_STATE) | CDRAW_STATE_SCISSOR);
    }
    if (!cut_logged) {
        cut_logged = true;
        cut_line = fmt::format("one screen: the menus cut to the console's {} pixels of a {}-pixel picture",
                               CONSOLE_ROWS, v1 - v0);
    }
}

}  // namespace

// (0.4.51, Project Zax) the player's own places (onescreen.h)
void SetUserPlace(std::uint32_t key, UserMode mode, float dx, float dy, float scale) {
    if (key == 0) return;
    std::lock_guard lock(user_mutex);
    if (mode == UserMode::Table && dx == 0 && dy == 0 && scale == 1) {
        user_places.erase(key);
    } else {
        user_places[key] = UserPlace{mode, dx, dy, std::clamp(scale, 0.4f, 2.5f)};
    }
    user_count.store(static_cast<u32>(user_places.size()), std::memory_order_relaxed);
}
void ClearUserPlaces() {
    std::lock_guard lock(user_mutex);
    user_places.clear();
    user_count.store(0, std::memory_order_relaxed);
}
std::uint32_t QuestBoardBits() { return quest_board_bits.load(std::memory_order_relaxed); }
bool TownPanelOnTop() { return town_on_top.load(std::memory_order_relaxed); }
bool HuntStartPanelShown() { return hunt_start_panel.load(std::memory_order_relaxed); }
void SetMenuShrink(float k) { menu_shrink.store(std::clamp(k, 0.4f, 1.0f), std::memory_order_relaxed); }
void SetPictureRows(std::uint32_t rows) { picture_rows.store(rows ? rows : CONSOLE_ROWS, std::memory_order_relaxed); }
void SetExtract(int which, int slot, float scale, float tx, float ty, bool hidden) {
    if (which < 0 || which > 1) return;
    extracts[which] = Extract{slot >= 0 && slot < 6 ? slot : -1, scale > 0 ? scale : 1.0f, tx, ty, hidden};
}
int ExtractedPart(std::uint32_t object) {
    const auto it = extracted.find(object);
    return it != extracted.end() ? it->second : -1;
}
void EditUserPlaces(bool on) {
    user_editing.store(on, std::memory_order_relaxed);
    if (!on) {
        std::lock_guard lock(user_mutex);
        user_blocks.clear();
    }
}
std::vector<UserBlock> UserBlocks() {
    std::lock_guard lock(user_mutex);
    return user_blocks;
}

const char* BlockId(int block) {
    if (block >= static_cast<int>(std::size(kBlockIds)) && block - static_cast<int>(std::size(kBlockIds)) < kPartCount)
        return kParts[block - static_cast<int>(std::size(kBlockIds))].id;  // (153) a piece of a group
    if (block == static_cast<int>(std::size(kBlockIds)) + kPartCount) return "bottom.panel";  // (154)
    if (const int piece = block - static_cast<int>(std::size(kBlockIds)) - kPartCount - 1; piece >= 0 && piece < kPanelPieceCount)
        return kPanelPieces[piece].id;  // (158) the world map's menu's pieces
    if (const int c = block - static_cast<int>(std::size(kBlockIds)) - kPartCount - 1 - kPanelPieceCount; c >= 0 && c < kCreationCount)
        return kCreationBoxes[c].id;  // (161) the character creation's
    if (const int o = block - static_cast<int>(std::size(kBlockIds)) - kPartCount - 1 - kPanelPieceCount - kCreationCount;
        o >= 0 && o < 2 * kOptionCount) {
        static const char* const kIds[] = {"create.opt1", "create.opt2", "create.opt3", "create.opt4", "create.opt5",
                                           "create.opt6", "create.opt7", "create.opt8", "create.opt9",
                                           "create.sub1", "create.sub2", "create.sub3", "create.sub4", "create.sub5",
                                           "create.sub6", "create.sub7", "create.sub8", "create.sub9"};
        return kIds[o];
    }
    if (const int x = block - static_cast<int>(std::size(kBlockIds)) - kPartCount - 1 - kPanelPieceCount - kCreationCount -
                      2 * kOptionCount;
        x >= 0 && x < kSexCount)
        return x == 0 ? "create.male" : "create.female";
    if (const int d = block - static_cast<int>(std::size(kBlockIds)) - kPartCount - 1 - kPanelPieceCount - kCreationCount -
                      2 * kOptionCount - kSexCount;
        d >= 0 && d < dyn_count.load(std::memory_order_acquire))
        return dyn_id[d].data();
    return block >= 0 && block < static_cast<int>(std::size(kBlockIds)) ? kBlockIds[block] : "";
}

/// (171) A creation group's number among the pieces noted by themselves (dyn_*), noting it if `add`; -1 if none.
int DynIndex(u32 hash, bool add) {
    const int n = dyn_count.load(std::memory_order_acquire);
    for (int i = 0; i < n; ++i) if (dyn_hash[i] == hash) return i;
    if (!add || n >= kDynCount || hash == UI415_BOXES || hash == UI800_ICONS || hash == UI800_SEX || hash == UI015_BG) return -1;
    const int name = NameIndex(hash);
    const int block = name >= 0 && Table::kNames[name].block != 0xFFFF ? Table::kNames[name].block : -1;
    // (0.0.5c) a group the table does not name: its layout's name where it is known (onescreen_piece_names.inc)
    struct PieceName { u32 hash; const char* id; };
    static constexpr PieceName kPieceNames[] = {
#include "onescreen_piece_names.inc"
    };
    const auto* known = std::lower_bound(std::begin(kPieceNames), std::end(kPieceNames), hash,
                                         [](const PieceName& p, u32 h) { return p.hash < h; });
    const std::string id = block >= 0 ? std::string(BlockId(block))
                           : known != std::end(kPieceNames) && known->hash == hash ? std::string(known->id)
                                                                                 : fmt::format("group:{:08X}", hash);
    std::snprintf(dyn_id[n].data(), dyn_id[n].size(), "%s", id.c_str());
    dyn_hash[n] = hash;
    dyn_count.store(n + 1, std::memory_order_release);
    return n;
}

/// (171, found on the phone: the creation's black bar, moved by Zax, took the title's description out of sight) the
/// common layouts' groups (ui006's plates and message bars, ui015's dialogs) are the town's and the title's blocks too:
/// in the creation their place is a key of its own
u32 CreationKey(u32 hash) {
    const bool common = IsPlate(hash) || hash == 0xAA4CB539u || hash == 0xDD4B85AFu || DynIndex(hash, false) >= 0;
    return common ? hash ^ 0x5A0C0000u : hash;
}

bool ConfirmationOpen(RCtx* ctx) {
    return PROMPT_OWNER.Known() && rd8(ctx,PROMPT_OWNER+PROMPT_BOUND)!=0 &&
        rd8(ctx,PROMPT_OWNER+PROMPT_KIND0)==3 && rd8(ctx,PROMPT_OWNER+PROMPT_KIND1)==6;
}

std::uint32_t PromptKinds(RCtx* ctx) {
    if (!PROMPT_OWNER.Known()) return 0;
    std::uint32_t kinds = 0;
    for (u32 i = 0; i < 4; ++i) kinds = kinds << 8 | rd8(ctx, PROMPT_OWNER + PROMPT_KIND0 + 2 * i);
    return kinds;
}
std::uint32_t AnswerPlates(RCtx* ctx) {
    if (!PROMPT_OWNER.Known() || rd8(ctx, PROMPT_OWNER + PROMPT_BOUND) == 0) return 0;
    bool yes = false, no = false;
    for (u32 i = 0; i < 4; ++i) {
        const u8 kind = rd8(ctx, PROMPT_OWNER + PROMPT_KIND0 + 2 * i);
        yes |= kind == 3, no |= kind == 6;
    }
    return 0x200u | (yes && no ? 0x100u : 0u);
}

std::string TakeTouchLog() {
    std::lock_guard lock(menu_input_mutex);
    std::string out;
    out.swap(touch_log);
    return out;
}
bool CreationPlatesOnTop() { return creation_plates.load(std::memory_order_relaxed); }
bool SaveWindowShown() { return save_window.load(std::memory_order_relaxed); }
bool SmithyShown() { return smithy_shown.load(std::memory_order_relaxed); }
// (prueba 382) the top screen's width on the phone (hooks' WideRows, 0 when not wide): how far past 0-400 a piece is seen
std::atomic<std::uint32_t> wide_rows{0};
void SetWideRows(std::uint32_t rows) { wide_rows.store(rows, std::memory_order_relaxed); }
int TouchButton(float x, float y, bool waiting) {
    {
        std::lock_guard lock(menu_input_mutex);
        for (const ButtonZone& z : button_zones) {
            float px, py;
            if (!z.touch.Map(x, y, px, py)) continue;
            // (0.0.6) a fingertip's margin round each word (6 pixels): the two zones never come that close
            if (px >= z.left - 6 && px < z.right + 6 && py >= z.top - 6 && py < z.bottom + 6) return z.bit;
        }
    }
    return waiting && bare_touch_screen.load(std::memory_order_relaxed) ? 0 : -1;
}
static bool MapMenuTouchInner(float x, float y, float& sx, float& sy, std::uint32_t* route);
// (prueba 385, a measure: Zax at the Arena's counter, «tocar cada opción directo») where each touch of the game's menus
// went: the finger, the piece that took it and where on the guest's screen, or none with the pieces there were; for the log
std::mutex touch_said_mutex;
std::string touch_said;
bool MapMenuTouch(float x, float y, float& sx, float& sy, std::uint32_t* route) {
    std::uint32_t r = 0;
    const bool found = MapMenuTouchInner(x, y, sx, sy, &r);
    if (route) *route = r;
    static int said = 0;
    if (said < 300) {
        ++said;
        std::string what = found ? fmt::format("one screen: touch {:.0f},{:.0f} went to {:08X} at {:.0f},{:.0f}", x, y, r, sx, sy)
                                 : fmt::format("one screen: touch {:.0f},{:.0f} taken by no piece; there were", x, y);
        if (!found) {
            std::lock_guard lock(menu_input_mutex);
            for (const RoutedGroup& g : menu_groups)
                what += fmt::format(" {:08X}[{:.0f},{:.0f}-{:.0f},{:.0f}]{}", g.bounds->hash, g.bounds->left, g.bounds->top,
                                    g.bounds->right, g.bounds->bottom, g.first ? "f" : g.last ? "l" : "");
        }
        std::lock_guard lock(touch_said_mutex);
        touch_said += (touch_said.empty() ? "" : "; ") + what;
    }
    return found;
}
static bool MapMenuTouchInner(float x, float y, float& sx, float& sy, std::uint32_t* route) {
    std::lock_guard lock(menu_input_mutex);
    // Title, save slots and their modals have independent hit groups and an explicit transform.
    if (menu_input.visible) { if(route)*route=menu_input.route; return menu_input.Map(x, y, sx, sy); }
    // (0.2.0-beta 158, Zax: «mapa del mundo y otros botones tampoco responden al touch») the pieces moved by themselves
    // (first) are looked at before the rest: a touch on one that lay over another block's picture was dropped there, as
    // two layouts giving different guest pixels, before the piece was reached
    for (const RoutedGroup& group : menu_groups) {
        if (!group.first) continue;
        float px, py;
        if (!group.touch.Map(x, y, px, py)) continue;
        const Bounds& rect = *group.bounds;
        if (px < rect.left || px >= rect.right || py < rect.top || py >= rect.bottom) continue;
        if (route) *route = rect.hash;
        sx = px, sy = py;
        return true;
    }
    bool found = false;
    // (0.0.5c, Zax: «Mapa del pueblo no responde al touch, al igual que Cazadores a sueldo») with every piece moved by
    // itself, two of them giving different guest pixels under one finger is common now: the smallest of them on the
    // screen (the most precise one, a button over a board) takes the touch, where the touch was dropped before
    float best = 0;
    for (const RoutedGroup& group : menu_groups) {
        if (group.first || group.last) continue;
        float px, py;
        if (!group.touch.Map(x, y, px, py)) continue;
        const Bounds& rect = *group.bounds;
        if (px < rect.left || px >= rect.right || py < rect.top || py >= rect.bottom) continue;
        const float area = (rect.right - rect.left) * (rect.bottom - rect.top) * group.touch.scale * group.touch.scale;
        if (found && area >= best) continue;
        if (route) *route = group.bounds->hash;
        sx = px; sy = py; found = true; best = area;
    }
    // (0.0.6, Zax: «considera todos los eventos táctiles… no reconoce hasta que le des en el medio») a finger just
    // outside a button or a piece: the nearest one within a fingertip (10 of the top screen's pixels, as drawn), the
    // touch taken to its nearest edge, before the loose page takes it
    if (!found) {
        float best = 10.0f * 10.0f;
        for (const RoutedGroup& group : menu_groups) {
            if (group.last) continue;
            float px, py;
            if (!group.touch.Map(x, y, px, py)) continue;
            const Bounds& rect = *group.bounds;
            if (rect.right <= rect.left || rect.bottom <= rect.top) continue;
            const float cx = std::clamp(px, rect.left, rect.right - 0.5f), cy = std::clamp(py, rect.top, rect.bottom - 0.5f);
            const float k = group.touch.scale;  // (the touch screen's pixels to the top screen's)
            const float d = ((cx - px) * (cx - px) + (cy - py) * (cy - py)) * k * k;
            if (d >= best) continue;
            best = d;
            if (route) *route = rect.hash;
            sx = cx, sy = cy;
            found = true;
        }
    }
    // (0.0.5c) the rest of the touch screen brought to the top one (the loose page, Frame): only where no piece took it
    for (const RoutedGroup& group : menu_groups) {
        if (found || !group.last) continue;
        float px, py;
        if (!group.touch.Map(x, y, px, py)) continue;
        if (route) *route = group.bounds->hash;
        sx = px, sy = py;
        found = true;
    }
    return found;
}
bool PieceTouch(float x, float y) {
    std::lock_guard lock(menu_input_mutex);
    if (menu_input.visible) return false;
    for (const RoutedGroup& group : menu_groups) {
        if (group.last) continue;
        float px, py;
        if (!group.touch.Map(x, y, px, py)) continue;
        const Bounds& rect = *group.bounds;
        if (px >= rect.left && px < rect.right && py >= rect.top && py < rect.bottom) return true;
    }
    return false;
}

/// A pane's x and y (nulls and sprites alike: their data's first two floats) at the game's plus (dx, dy) in the touch
/// screen's pixels (the layout's axes run against the screen's), or back as the game had it (dx = dy = 0).
// (163, Zax: «los iconos no están fijados en sus cuadros») a sprite's x and y are not at its data's start as a null's:
// measured on the phone (164): a sprite's data + 0x10 x, + 0x14 y (+ 0x20 its width and height)
constexpr int sprite_xy = 0x10;
void MovePane(RCtx* ctx, u32 group, u32 pane, float dx, float dy, std::unordered_set<u32>& touched) {
    u32 data = pane ? rd32(ctx, pane + PANE_DATA) : 0;
    if (data == 0) return;
    if (rd8(ctx, pane + PANE_KIND) == 0) {  // a sprite
        data += static_cast<u32>(sprite_xy);
    }
    const float now[2] = {ReadFloat(ctx, data), ReadFloat(ctx, data + 4)};
    Moved& m = option_moved[pane];
    if (m.hash != rd32(ctx, pane) || now[0] != m.wrote[0] || now[1] != m.wrote[1]) {  // (the game's, new or set again)
        m.hash = rd32(ctx, pane);
        m.game[0] = now[0], m.game[1] = now[1];
    }
    const float want[2] = {m.game[0] - dx, m.game[1] - dy};
    if (want[0] != now[0] || want[1] != now[1]) {
        WriteFloat(ctx, data, want[0]), WriteFloat(ctx, data + 4, want[1]);
        RedrawTree(ctx, group, pane);
    }
    m.wrote[0] = want[0], m.wrote[1] = want[1];
    touched.insert(pane);
}
/// (168) A null at the game's place scaled by `s` about the touch screen's middle (the layout's origin), then moved by
/// (dx, dy) touch pixels: its x, y and its scale (data + 0x10 / + 0x14). Its children follow it.
void MoveScaleNull(RCtx* ctx, u32 group, u32 pane, float s, float dx, float dy, std::unordered_set<u32>& touched) {
    const u32 data = pane ? rd32(ctx, pane + PANE_DATA) : 0;
    if (data == 0 || rd8(ctx, pane + PANE_KIND) != 1) return;
    const float now[2] = {ReadFloat(ctx, data), ReadFloat(ctx, data + 4)};
    const float now_scale[2] = {ReadFloat(ctx, data + NULL_SCALE), ReadFloat(ctx, data + NULL_SCALE + 4)};
    Moved& m = option_moved[pane];
    if (m.hash != rd32(ctx, pane) || now[0] != m.wrote[0] || now[1] != m.wrote[1]) {
        m.hash = rd32(ctx, pane);
        m.game[0] = now[0], m.game[1] = now[1];
    }
    if (!m.scaled || now_scale[0] != m.wrote_scale[0] || now_scale[1] != m.wrote_scale[1])
        m.game_scale[0] = now_scale[0], m.game_scale[1] = now_scale[1];
    m.scaled = true;
    const float want[2] = {m.game[0] * s - dx, m.game[1] * s - dy};
    const float want_scale[2] = {m.game_scale[0] * s, m.game_scale[1] * s};
    if (want[0] != now[0] || want[1] != now[1] || want_scale[0] != now_scale[0] || want_scale[1] != now_scale[1]) {
        WriteFloat(ctx, data, want[0]), WriteFloat(ctx, data + 4, want[1]);
        WriteFloat(ctx, data + NULL_SCALE, want_scale[0]), WriteFloat(ctx, data + NULL_SCALE + 4, want_scale[1]);
        RedrawTree(ctx, group, pane);
    }
    m.wrote[0] = want[0], m.wrote[1] = want[1];
    m.wrote_scale[0] = want_scale[0], m.wrote_scale[1] = want_scale[1];
    touched.insert(pane);
}
/// A moved pane back as the game had it, where nothing else set it since.
void GiveMovedBack(RCtx* ctx, u32 pane, const Moved& m) {
    if (rd32(ctx, pane) != m.hash) return;
    u32 data = rd32(ctx, pane + PANE_DATA);
    if (data == 0) return;
    if (m.scaled && ReadFloat(ctx, data + NULL_SCALE) == m.wrote_scale[0] && ReadFloat(ctx, data + NULL_SCALE + 4) == m.wrote_scale[1])
        WriteFloat(ctx, data + NULL_SCALE, m.game_scale[0]), WriteFloat(ctx, data + NULL_SCALE + 4, m.game_scale[1]);
    if (rd8(ctx, pane + PANE_KIND) == 0) data += static_cast<u32>(sprite_xy);
    if (ReadFloat(ctx, data) == m.wrote[0] && ReadFloat(ctx, data + 4) == m.wrote[1])
        WriteFloat(ctx, data, m.game[0]), WriteFloat(ctx, data + 4, m.game[1]);
}

/// (168) The Sexo screen's two cards, each where the player put it, at its size (as a block: about the middle).
bool PlaceSexCards(RCtx* ctx, u32 list, u32 count, const std::unordered_map<u32, UserPlace>& users, bool editing,
                   std::unordered_map<u32, UserBlock>& edit_blocks, std::vector<RoutedGroup>& input_groups,
                   std::vector<Bounds>& store, std::unordered_set<u32>& touched) {
    u32 group = 0;
    for (u32 i = 0; i < count && group == 0; ++i) {
        const u32 g = rd32(ctx, list + 4 * i);
        if (g != 0 && rd32(ctx, g) == UI800_SEX && (rd32(ctx, g + GROUP_FLAGS) & GROUP_SHOWN)) group = g;
    }
    if (group == 0) return false;
    constexpr MenuTouch place = CreationPlacement();
    float s[kSexCount], d[kSexCount][2];
    bool hidden[kSexCount], any = false;
    for (int c = 0; c < kSexCount; ++c) {
        s[c] = 1, d[c][0] = d[c][1] = 0, hidden[c] = false;
        if (const auto u = users.find(SEX_KEY + static_cast<u32>(c)); u != users.end()) {
            s[c] = u->second.scale > 0 ? u->second.scale : 1;
            // (as a block: the top screen's place scaled about its middle, then moved; in touch pixels)
            d[c][0] = ((s[c] - 1) * place.tx + u->second.dx) / place.scale;
            d[c][1] = ((s[c] - 1) * place.ty + u->second.dy) / place.scale;
            hidden[c] = u->second.mode == UserMode::Hidden;
        }
        if (hidden[c]) d[c][0] += 20000.0f;
        any = any || s[c] != 1 || d[c][0] != 0 || d[c][1] != 0;
    }
    // the cursor's frame with the card it is on (layout x 144 Varón, -6 Mujer; between them as it slides)
    const u32 cursor = FindPane(ctx, group, UI800_SEX_CURSOR);
    float cs = 1, cd[2] = {0, 0};
    if (cursor) {
        const u32 cdata = rd32(ctx, cursor + PANE_DATA);
        float cx = cdata ? ReadFloat(ctx, cdata) : 144;
        if (const auto it = option_moved.find(cursor); it != option_moved.end() && it->second.wrote[0] == cx) cx = it->second.game[0];
        const float t = std::clamp((144.0f - cx) / 150.0f, 0.0f, 1.0f);
        cs = s[0] + t * (s[1] - s[0]);
        cd[0] = d[0][0] + t * (d[1][0] - d[0][0]), cd[1] = d[0][1] + t * (d[1][1] - d[0][1]);
        if (hidden[0] != hidden[1]) cd[0] = hidden[0] ? d[1][0] : d[0][0], cd[1] = hidden[0] ? d[1][1] : d[0][1],
                                     cs = hidden[0] ? s[1] : s[0];
    }
    for (int c = 0; c < kSexCount; ++c) {
        const u32 root = FindPane(ctx, group, kSexCards[c].root);
        const bool moved = s[c] != 1 || d[c][0] != 0 || d[c][1] != 0;
        if (root && (moved || option_moved.count(root))) MoveScaleNull(ctx, group, root, s[c], d[c][0], d[c][1], touched);
        const float l = 160 + (kSexCards[c].left - 160) * s[c] + d[c][0], t = 120 + (kSexCards[c].top - 120) * s[c] + d[c][1];
        if (moved && !hidden[c] && store.size() < store.capacity()) {  // its touch where it is drawn
            store.push_back(Bounds{UI800_SEX, kSexCards[c].left, kSexCards[c].top, kSexCards[c].left + kSexW, kSexCards[c].top + kSexH});
            // (screen = 200 + tx + (g - 160) S: the card's g is drawn at 160 + (g - 160) s + d)
            RoutedGroup r{&store.back(), {true, place.scale * s[c], place.tx + d[c][0] * place.scale,
                                          place.ty + d[c][1] * place.scale, UI800_SEX}};
            r.first = true;
            input_groups.push_back(r);
        }
        if (editing) {
            const u32 key = SEX_KEY + static_cast<u32>(c);
            const float sl = 200 + place.tx + (l - 160) * place.scale, st = 120 + place.ty + (t - 120) * place.scale;
            const float sw = kSexW * s[c] * place.scale, sh = kSexH * s[c] * place.scale;
            edit_blocks[key] = UserBlock{key, hidden[c] ? 4 : 1, hidden[c] ? sl - 20000 * place.scale : sl, st,
                                         (hidden[c] ? sl - 20000 * place.scale : sl) + sw, st + sh,
                                         static_cast<int>(Table::kBlockCount) + kPartCount + 1 + kPanelPieceCount +
                                             kCreationCount + 2 * kOptionCount + c};
        }
    }
    if (cursor && (cs != 1 || cd[0] != 0 || cd[1] != 0 || option_moved.count(cursor))) MoveScaleNull(ctx, group, cursor, cs, cd[0], cd[1], touched);
    return any;
}

/// (162) The creation's choices, each where the player put it (kOptions). Returns whether one is moved.
bool PlaceOptions(RCtx* ctx, u32 list, u32 count, const std::unordered_map<u32, UserPlace>& users, bool editing,
                  std::unordered_map<u32, UserBlock>& edit_blocks, std::vector<RoutedGroup>& input_groups) {
    static std::unordered_set<u32> touched;
    touched.clear();
    option_side ^= 1;
    std::vector<Bounds>& store = option_bounds[option_side];
    store.clear();
    if (store.capacity() < kOptionCount + kSexCount) store.reserve(kOptionCount + kSexCount);
    u32 boxes = 0, icons = 0;
    bool sub = false;  // (166) another screen's list (the L R «Categoría» shown)
    for (u32 i = 0; i < count; ++i) {
        const u32 group = rd32(ctx, list + 4 * i);
        if (group == 0 || !(rd32(ctx, group + GROUP_FLAGS) & GROUP_SHOWN)) continue;
        const u32 hash = rd32(ctx, group);
        if (hash == UI415_BOXES) boxes = group;
        else if (hash == UI800_ICONS) icons = group;
        else if (hash == UI800_SWITCH) sub = true;
    }
    bool any = false;
    constexpr MenuTouch place = CreationPlacement();
    // which choice the cursor is on (its null at the root, the boxes' root at 152, 80 with the boxes under it)
    float cursor_game[2] = {0, 0};
    const u32 cursor = boxes ? FindPane(ctx, boxes, UI415_CURSOR) : 0;
    if (cursor) {
        const u32 data = rd32(ctx, cursor + PANE_DATA);
        const auto it = option_moved.find(cursor);
        float cx = data ? ReadFloat(ctx, data) : 0, cy = data ? ReadFloat(ctx, data + 4) : 0;
        if (it != option_moved.end() && it->second.wrote[0] == cx && it->second.wrote[1] == cy)
            cx = it->second.game[0], cy = it->second.game[1];
        cursor_game[0] = cx, cursor_game[1] = cy;
    }
    // (166, «ese cuadro flotante se desprendió») the cursor goes with the choice it is on, and while it slides from one
    // to another, by as much of each as it has gone (the two nearest, along the way between them)
    float option_d[kOptionCount][2] = {};
    // (167: the L R «Categoría» keeps its group's shown flag back on the main screen, after a new game: the main's
    // choices took the lists' places, some hidden) the main screen is the one with the choices' icons on it
    if (sub && icons) {
        const u32 first_icon = FindPane(ctx, icons, kOptions[0].icon_player);
        u32 at = 0;
        const u32 bit = first_icon ? ShownBit(ctx, first_icon, &at) : 0;
        if (bit && (rd32(ctx, at) & bit)) sub = false;
    }
    for (int o = 0; boxes && o < kOptionCount; ++o) {
        if (const auto u = users.find((sub ? OPTION_KEY_SUB : OPTION_KEY) + static_cast<u32>(o)); u != users.end() && u->second.mode != UserMode::Hidden)
            option_d[o][0] = u->second.dx / place.scale, option_d[o][1] = u->second.dy / place.scale;
    }
    float cursor_d[2] = {0, 0};
    bool cursor_on = false;
    if (cursor) {
        int a = -1, b = -1;
        float da = 1e9f, db = 1e9f;
        for (int o = 0; o < kOptionCount; ++o) {
            const float bx = 153.0f - (kOptions[o].left - 8), by = 80.0f - (kOptions[o].top - 40);
            const float d = std::hypot(cursor_game[0] - bx, cursor_game[1] - by);
            if (d < da) b = a, db = da, a = o, da = d;
            else if (d < db) b = o, db = d;
        }
        if (a >= 0 && da < 4) {
            cursor_d[0] = option_d[a][0], cursor_d[1] = option_d[a][1], cursor_on = true;
        } else if (a >= 0 && b >= 0) {
            const float ax = 153.0f - (kOptions[a].left - 8), ay = 80.0f - (kOptions[a].top - 40);
            const float bx = 153.0f - (kOptions[b].left - 8), by = 80.0f - (kOptions[b].top - 40);
            const float vx = bx - ax, vy = by - ay, len2 = vx * vx + vy * vy;
            const float t = len2 > 0 ? ((cursor_game[0] - ax) * vx + (cursor_game[1] - ay) * vy) / len2 : 0;
            const float off = std::abs((cursor_game[0] - ax) * vy - (cursor_game[1] - ay) * vx) / std::sqrt(std::max(len2, 1e-6f));
            if (t >= 0 && t <= 1 && off < 6) {
                cursor_d[0] = option_d[a][0] + t * (option_d[b][0] - option_d[a][0]);
                cursor_d[1] = option_d[a][1] + t * (option_d[b][1] - option_d[a][1]);
                cursor_on = true;
            }
        }
    }
    if (cursor && ((cursor_on && (cursor_d[0] != 0 || cursor_d[1] != 0)) || option_moved.count(cursor) != 0))
        MovePane(ctx, boxes, cursor, cursor_d[0], cursor_d[1], touched);
    {  // (169, Zax: the frame «que se desprendió» still showed at a choice's own place now and then) with the choices
       // moved, the cursor's thin frame is not drawn: the chosen box lights up by itself
        static u32 hid_cursor = 0;
        bool moved_any = false;
        for (int o = 0; o < kOptionCount; ++o) moved_any = moved_any || option_d[o][0] != 0 || option_d[o][1] != 0;
        u32 at = 0;
        const u32 bit = cursor ? ShownBit(ctx, cursor, &at) : 0;
        if (cursor && bit && moved_any) {
            if (rd32(ctx, at) & bit) { wr32(ctx, at, rd32(ctx, at) & ~bit); Redraw(ctx, boxes, cursor); }
            hid_cursor = cursor;
        } else if (cursor && bit && hid_cursor == cursor) {
            if (!(rd32(ctx, at) & bit)) { wr32(ctx, at, rd32(ctx, at) | bit); Redraw(ctx, boxes, cursor); }
            hid_cursor = 0;
        }
    }
    for (int o = 0; boxes && o < kOptionCount; ++o) {
        const OptionPiece& op = kOptions[o];
        const u32 key = (sub ? OPTION_KEY_SUB : OPTION_KEY) + static_cast<u32>(o);
        float dx = 0, dy = 0;
        bool hidden = false;
        if (const auto u = users.find(key); u != users.end()) {
            dx = u->second.dx / place.scale, dy = u->second.dy / place.scale;
            hidden = u->second.mode == UserMode::Hidden;
        }
        if (hidden) dx += 20000.0f;
        const bool moved = dx != 0 || dy != 0;
        any = any || moved;
        if (moved || option_moved.count(FindPane(ctx, boxes, op.box))) {
            MovePane(ctx, boxes, FindPane(ctx, boxes, op.box), dx, dy, touched);
            if (icons) {
                MovePane(ctx, icons, FindPane(ctx, icons, op.icon_player), dx, dy, touched);
                if (op.icon_otomo) MovePane(ctx, icons, FindPane(ctx, icons, op.icon_otomo), dx, dy, touched);
            }
        }
        // (166) a box the game does not show on this screen (Ropa has six): no frame, no touch
        u32 shown_at = 0;
        const u32 box_pane = FindPane(ctx, boxes, op.box);
        const u32 shown_bit = box_pane ? ShownBit(ctx, box_pane, &shown_at) : 0;
        if (box_pane && shown_bit && !(rd32(ctx, shown_at) & shown_bit)) continue;
        if (moved && !hidden) {  // its touch: where it is drawn, to where the game hit-tests it
            store.push_back(Bounds{UI415_BOXES, op.left, op.top, op.left + 150, op.top + 20});
            RoutedGroup r{&store.back(), {true, place.scale, place.tx + dx * place.scale, place.ty + dy * place.scale, UI415_BOXES}};
            r.first = true;
            input_groups.push_back(r);
        }
        if (editing) {
            const float l = (op.left + dx - 160) * place.scale + 200 + place.tx, t = (op.top + dy - 120) * place.scale + 120 + place.ty;
            edit_blocks[key] = UserBlock{key, hidden ? 4 : 1, hidden ? l - 20000 * place.scale : l, t,
                                         (hidden ? l - 20000 * place.scale : l) + 150 * place.scale, t + 20 * place.scale,
                                         static_cast<int>(Table::kBlockCount) + kPartCount + 1 + kPanelPieceCount +
                                             kCreationCount + (sub ? kOptionCount : 0) + o};
        }
    }
    if (PlaceSexCards(ctx, list, count, users, editing, edit_blocks, input_groups, store, touched)) any = true;
    // the panes no choice moves now: back as the game had them
    for (auto it = option_moved.begin(); it != option_moved.end();) {
        if (touched.count(it->first) != 0) { ++it; continue; }
        GiveMovedBack(ctx, it->first, it->second);
        it = option_moved.erase(it);
    }
    return any;
}

std::string Frame(RCtx* ctx, bool on, bool wide, bool creating) {
    copies.clear();  // Map projections are also used with the two-screen layout.
    if (!on) {
        quest_board_bits.store(0, std::memory_order_relaxed);
        town_on_top.store(false, std::memory_order_relaxed);
        if (was_on) {
            GiveAllBack(ctx);
            PublishMenuTouch({});
            was_on = false;
            was_creating = false;
            return "one screen: off, the touch screen's menus back on it";
        }
        return {};
    }
    const u32 layout = rd32(ctx, SMHLAYOUT_INSTANCE);
    const u32 main = layout ? rd32(ctx, layout + SMHLAYOUT_MAIN) : 0;
    const u32 list = main ? rd32(ctx, main + ULAYOUT_GROUPS) : 0;
    const u32 count = main ? rd32(ctx, main + ULAYOUT_GROUP_COUNT) : 0;
    moves.clear();
    cuts.clear();
    right_edge.clear();
    if (list == 0 || count == 0 || count > 0x2000) {
        PublishMenuTouch({});
        quest_board_bits.store(0, std::memory_order_relaxed);
        town_on_top.store(false, std::memory_order_relaxed);
        return {};
    }
    // Release every moved group when passing between title, creation and play, including
    // anonymous GUI groups that the general one-screen table does not enumerate.
    if (was_creating != creating) {
        GiveAllBack(ctx);
        // (168, Zax's video: cancelling the creation and starting it again, the choices went twice as far and out of
        // sight: the game keeps its layout, and the moved places were taken as the game's own) the choices' panes back
        // as the game had them (where nothing else set them since), before the creation is left or entered
        for (const auto& [pane, m] : option_moved) GiveMovedBack(ctx, pane, m);
        option_moved.clear();
        was_creating = creating;
    }
    std::string line;
    {   // (prueba 385, a measure) the touches since the last frame
        std::lock_guard lock(touch_said_mutex);
        if (!touch_said.empty()) line = std::move(touch_said), touch_said.clear();
    }
    if (!was_on) {
        was_on = true;
        line = fmt::format("one screen: on ({} groups placed by {} rules)", Table::kBlockCount, std::size(Table::kScreens));
    }
    ++frames_on;

    // (0.4.51) the player's own places as they are now, and what the placing screen is told this frame
    std::unordered_map<u32, UserPlace> users;
    const bool editing = user_editing.load(std::memory_order_relaxed);
    if (user_count.load(std::memory_order_relaxed) != 0) {
        std::lock_guard lock(user_mutex);
        users = user_places;
    }
    // (0.2.0-beta 132, Zax: «sin asignaciones por cuadro») this frame's lists, their memory kept from frame to frame
    // (Frame runs on the game's thread only)
    static std::unordered_map<u32, UserBlock> edit_blocks;
    edit_blocks.clear();

    // the names shown, and the pseudo names
    static std::vector<bool> shown;
    shown.assign(Table::kNameCount, false);
    static std::vector<std::pair<u32, int>> placed;  // (group, block)
    placed.clear();
    static std::vector<u32> unknown_shown;  // (0.0.6) pieces shown that no name of the table is
    unknown_shown.clear();
    placed.reserve(256);
    for (u32 i = 0; i < count; ++i) {
        const u32 group = rd32(ctx, list + 4 * i);
        if (group == 0) continue;
        if (creating) {
            placed.emplace_back(group, -1);
            continue;
        }
        const u32 name = rd32(ctx, group);
        // (0.0.7 prueba 395, a measure for a general split, Zax: «que sea general»: every group the game draws, once a
        // session: its panes by name, kind and depth, a null's place, a sprite's place and size, a text's place; read
        // with the rule the layouts follow (touch pixels = (160, 120) − the layout's x and y), each board can be cut)
        {
            static std::unordered_set<u32> dumped;
            constexpr bool kPaneDump = false;  // (0.0.7, the public build: prueba 395's measure off)
            if (kPaneDump && dumped.size() < 512 && dumped.count(name) == 0 && rd32(ctx, group + GROUP_FIRST_PANE) != 0) {
                dumped.insert(name);
                std::string tree;
                u32 stack[8], depths[8];
                int depth = 0, level = 0;
                u32 pane = rd32(ctx, group + GROUP_FIRST_PANE);
                for (int walked = 0; pane != 0 && walked < 400; ++walked) {
                    const u32 data = rd32(ctx, pane + PANE_DATA);
                    const u32 kind = rd32(ctx, pane + PANE_KIND) & 0xFF;
                    tree += fmt::format(" {}{:08X}/k{:X}", std::string(level, '.'), rd32(ctx, pane), kind);
                    if (data && kind == 0) {
                        tree += fmt::format("@{:g},{:g}s{:g}x{:g}", ReadFloat(ctx, data + 0x10), ReadFloat(ctx, data + 0x14),
                                            ReadFloat(ctx, data + 0x20), ReadFloat(ctx, data + 0x24));
                    } else if (data && kind == 1) {
                        tree += fmt::format("@{:g},{:g}", ReadFloat(ctx, data), ReadFloat(ctx, data + 4));
                    } else if (data && kind == 2) {
                        tree += fmt::format("@{:g},{:g}", ReadFloat(ctx, data + 0x18), ReadFloat(ctx, data + 0x1C));
                    }
                    if (const u32 child = rd32(ctx, pane + PANE_CHILD); child != 0 && depth < 8) {
                        depths[depth] = level; stack[depth++] = rd32(ctx, pane + PANE_NEXT);
                        pane = child; ++level;
                        continue;
                    }
                    pane = rd32(ctx, pane + PANE_NEXT);
                    while (pane == 0 && depth > 0) { pane = stack[--depth]; level = depths[depth]; }
                }
                line += (line.empty() ? "" : "; ") + fmt::format("one screen: the panes of {:08X}:{}", name, tree);
            }
        }
        const int n = NameIndex(name);
        if (n < 0) {
            // (0.0.6) a piece shown that the table does not know (the save's «¿Quieres guardar tu progreso?»): for the log
            if ((rd32(ctx, group + GROUP_FLAGS) & GROUP_SHOWN) && unknown_shown.size() < 24) unknown_shown.push_back(name);
            continue;
        }
        if (rd32(ctx, group + GROUP_FLAGS) & GROUP_SHOWN) shown[n] = true;
        if (Table::kNames[n].block != 0xFFFF) placed.emplace_back(group, Table::kNames[n].block);
    }
    if (const int n = NameIndex(PSEUDO_PROMPT); n >= 0) {
        shown[n] = rd8(ctx, PROMPT_OWNER + PROMPT_BOUND) != 0 && rd8(ctx, PROMPT_OWNER + PROMPT_KIND0) == 3 &&
                   rd8(ctx, PROMPT_OWNER + PROMPT_KIND1) == 6;
    }
    // (MH4N_ONESCREEN_TRACE=1: the log says when ui006's button kinds or their binding change, for the PC runner)
    static const bool trace = std::getenv("MH4N_ONESCREEN_TRACE") != nullptr;
    if (trace) {
        static u32 last_kinds = ~0u;
        const u32 kinds = rd8(ctx, PROMPT_OWNER + PROMPT_BOUND) << 16 | rd8(ctx, PROMPT_OWNER + PROMPT_KIND0) << 8 |
                          rd8(ctx, PROMPT_OWNER + PROMPT_KIND1);
        if (kinds != last_kinds) {
            last_kinds = kinds;
            line += fmt::format("{}one screen: ui006 kinds {} {} bound {}", line.empty() ? "" : "; ", kinds >> 8 & 0xFF,
                                kinds & 0xFF, kinds >> 16);
        }
    }
    // (0.2.0-beta 130) in a quest itself (not its results)
    bool hunting = false;
    {
        const u32 control = rd32(ctx, GAME_CONTROL);
        const u32 mode = control ? rd8(ctx, control + GAME_CONTROL_MODE) : 0;
        hunting = mode == 1;
        if (const int n = NameIndex(PSEUDO_QUEST); n >= 0) shown[n] = mode == 1 || mode == 5;
    }

    // the screen in force on each channel: the first whose rule holds
    int chosen[kChannels] = {-1, -1, -1};
    // (0.2.0-beta 154) the town's pieces stay where the player put them while the Guild Card's, the gestures' or the
    // friends' buttons are open (those come to the top screen with the touch screen's piece, PlacePanel)
    static const int town_screen = [] {
        const int tabs = BlockOfId("town.tabs");
        for (int s = 0; tabs >= 0 && s < static_cast<int>(std::size(Table::kScreens)); ++s) {
            const Table::Screen& sc = Table::kScreens[s];
            for (u16 e = 0; e < sc.entry_count; ++e)
                if (Table::kEntries[sc.entry_first + e].block == tabs) return s;
        }
        return -1;
    }();
    static std::vector<bool> town_shown;
    if (town_screen >= 0) {
        town_shown = shown;
        for (const u32 h : kTownMenus)
            if (const int n = NameIndex(h); n >= 0) town_shown[n] = false;
    }
    for (int s = 0; s < static_cast<int>(std::size(Table::kScreens)); ++s) {
        const Table::Screen& sc = Table::kScreens[s];
        if (sc.channel >= kChannels || chosen[sc.channel] >= 0) continue;
        const std::vector<bool>& seen = s == town_screen ? town_shown : shown;
        if (Has(seen, sc.all_first, sc.all_count, true) &&
            (sc.any_count == 0 || Has(seen, sc.any_first, sc.any_count, false)) &&
            !Has(seen, sc.none_first, sc.none_count, false)) {
            chosen[sc.channel] = s;
        }
    }
    // (the log says which screens are in force when they change: the first 200 times, so a menu that goes back and forth
    // can't fill it)
    // (0.0.6, Zax: «el sí no no funciona» in the save's «¿Quieres guardar tu progreso?»: no screen of the table for it)
    // the pieces shown that the table does not know, when they change: a few lines a session, for adding that screen
    {
        static std::vector<u32> said;
        static int unknown_lines = 0;
        std::vector<u32> now = unknown_shown;
        std::sort(now.begin(), now.end());
        // (only with no screen of its own on the description's channel: the table's two strips, its last two, or none)
        const int strips = static_cast<int>(std::size(Table::kScreens)) - 2;
        if (now != said && !now.empty() && unknown_lines < 40 && (chosen[2] < 0 || chosen[2] >= strips)) {
            said = now, ++unknown_lines;
            std::string names;
            for (const u32 h : now) names += fmt::format(" {:08X}", h);
            line += (line.empty() ? "" : "; ") + fmt::format("one screen: pieces shown the table does not know ({} {} {}):{}",
                                                              chosen[0], chosen[1], chosen[2], names);
        }
    }
    const std::string screens = fmt::format("{} {} {}", chosen[0], chosen[1], chosen[2]);
    if (screens != last_screens) {
        last_screens = screens;
        static int logged = 0;
        if ((line.empty() || trace) && logged < 200) {
            line += (line.empty() ? "" : "; ") + ("one screen: screens " + screens) +
                    (++logged == 200 ? " (no more of these)" : "");
        }
    }

    constexpr auto creation = CreationPlacement();
    const bool keyboard_open = Port::Keyboard::Current().open;  // (160)
    bool creation_moved = false;  // (161) a piece of the creation the player moved: each piece answers where it is
    creation_side ^= 1;
    creation_bounds[creation_side].clear();
    if (creation_bounds[creation_side].capacity() < 512) creation_bounds[creation_side].reserve(512);
    u32 board = 0;  // (0.4.60) the quest counter's board, as QuestBoardBits says it
    bool town = false;  // (130) the town's pieces are on the top screen this frame
    MenuTouch next_menu;
    int input_priority = 0;
    static std::vector<RoutedGroup> input_groups;  // (132: swapped with the last frame's, its memory kept)
    input_groups.clear();
    static std::vector<ButtonZone> zones;  // (171: TouchButton's, swapped as the groups are)
    zones.clear();
    bool plates_on_top = false;  // (171: CreationPlatesOnTop's)
    u32 title_page = 0;          // (171) the title's page shown (its options, its language, its saves), for its questions
    bool page_plates = false;    // and whether the game's own Accept / Back plates are shown with it
    // (153) the groups with pieces of their own, as placed (PlaceParts)
    static std::vector<PlacedGroup> part_groups;
    part_groups.clear();
    rest_hidden_groups.clear();
    // (154) the groups the table put on the top screen this frame, and the quest list's place (PlacePanel)
    static std::unordered_set<u32> topped;
    topped.clear();
    bool list_on = false;
    Place list_drawn;
    static const int rank_button = BlockOfId("ui409:ui409_button_que00"), rank_hit = BlockOfId("ui409:ui409_hit_area_v");
    const auto table_place = [&](int ruled) {
        Place place = Table::kDefaults[ruled];
        for (int c = 0; c < kChannels; ++c) {
            if (chosen[c] < 0) continue;
            const Table::Screen& sc = Table::kScreens[chosen[c]];
            const Table::Entry* first = Table::kEntries + sc.entry_first;
            const Table::Entry* last = first + sc.entry_count;
            const auto* it = std::lower_bound(first, last, ruled,
                                              [](const Table::Entry& e, int b) { return e.block < b; });
            if (it != last && it->block == ruled) {
                place = it->place.flags & F_COMPOSE ? Compose(it->place, place) : it->place;
            }
        }
        return place;
    };
    // (0.2.0-beta 155, Zax's videos: the town's pieces stayed over the black of a loading) the game's «loading» mark
    // (lyt\common\ui015_loading) is up: the town's pieces are out of sight until it goes
    bool loading = false;
    for (u32 i = 0; !creating && i < count; ++i) {
        const u32 group = rd32(ctx, list + 4 * i);
        if (group != 0 && rd32(ctx, group) == 0x6F5C0154u && (rd32(ctx, group + GROUP_FLAGS) & GROUP_SHOWN)) {
            loading = true;
            break;
        }
    }
    // (171, Zax's capture of the title: the description of the chosen entry stayed on the touch screen, and he marked the
    // empty corner at the bottom left for it) the title's menus are up: their description (ui006_help00) with them
    bool title_menus = false;
    // (171) the creation's screens after the companion's (the touch panels' type A / B, its description): no carpet
    // (ui801) under them, the hunt's picture is: the pieces go over it as the game's help pages do (ui011, 129…)
    bool carpet = false;
    for (u32 i = 0; creating && i < count && !carpet; ++i) {
        const u32 group = rd32(ctx, list + 4 * i);
        carpet = group != 0 && rd32(ctx, group) == 0xE5F653CAu && (rd32(ctx, group + GROUP_FLAGS) & GROUP_SHOWN);
    }
    for (u32 i = 0; !creating && i < count && !title_menus; ++i) {
        const u32 group = rd32(ctx, list + 4 * i);
        if (group == 0 || !(rd32(ctx, group + GROUP_FLAGS) & GROUP_SHOWN)) continue;
        switch (rd32(ctx, group)) {
        case 0x654A24EEu: case 0xAB4FC26Au: case 0x92D39CBAu: case 0xFEC14916u: title_menus = true; break;  // ui803
        default: break;
        }
    }
    // (171, Zax: «que respondan al tacto desde el inicio») nothing of the game's is shown on its touch screen (the
    // title's «PRESS A», the logos): a touch anywhere is the button the game waits for (TouchButton, with the app's
    // word that this is the front end). The title's backdrop alone does not count.
    {
        bool bare = !creating && !title_menus;
        for (u32 i = 0; bare && i < count; ++i) {
            const u32 group = rd32(ctx, list + 4 * i);
            if (group == 0) continue;
            const u32 flags = rd32(ctx, group + GROUP_FLAGS);
            if (!(flags & GROUP_SHOWN) || rd32(ctx, group) == 0x2828480Eu) continue;
            const auto it = notes.find(group);
            const u32 view = it != notes.end() && it->second.view ? it->second.game_view : (flags & VIEW_MASK) >> VIEW_SHIFT;
            if (view == VIEW_TOUCH) bare = false;
        }
        bare_touch_screen.store(bare, std::memory_order_relaxed);
    }
    static std::string front_now, front_was;  // (171, the measure below: the last frame's list, said when it changes)
    if (front_now != front_was) {
        front_was = front_now;
        if (!front_now.empty()) line += (line.empty() ? "" : "; ") + ("one screen: the title's groups:" + front_now);
    }
    front_now.clear();
    // (0.0.5c, Zax: «Solo multijugador… Ayuda en el principal») with the world map's menu open the town's bar (Ayuda ·
    // Solo / multijugador · Cerrar) stays on the top screen at the town's place, its pieces where the player put them
    bool world_open = false;
    for (u32 i = 0; !creating && !hunting && i < count && !world_open; ++i) {
        const u32 group = rd32(ctx, list + 4 * i);
        // (0.0.5c, found on Zax's phone: «el botón verde se mueve de lugar») the world map itself (ui430_l_worldmap, its
        // board ui430_l_uraita), not any menu that opens a piece: the local hall's «Info de jugador» (ui500_PL_list) and the
        // hunters for hire took the bar to Solo/multijugador's place
        const u32 h = group ? rd32(ctx, group) : 0;
        world_open = (h == 0x0A4A3626u || h == 0x950F29DDu) && (rd32(ctx, group + GROUP_FLAGS) & GROUP_SHOWN);
    }
    // (0.0.5c, Zax, with a video of a hunt: «aquí poder ocupar los ajustes como hicimos en el lobby… solo esto») in a hunt,
    // the game's own menus of its touch screen open (Personalizar paneles, Grupos de paneles, Posición de la búsqueda de
    // cazador: lyt ui004_*, ui002_custum / _myset / _seach): their groups are pieces of their own as in the town, each
    // where the player puts it; the hunt's touch screen otherwise stays as the table has it
    bool hunt_menu = false;
    for (u32 i = 0; !creating && hunting && i < count && !hunt_menu; ++i) {
        const u32 group = rd32(ctx, list + 4 * i);
        const u32 h = group ? rd32(ctx, group) : 0;
        switch (h) {
        case 0x4DCD4A94u: case 0x1EDAA111u: case 0x7C90987Du: case 0x523797F0u:  // ui004_customize, _set_window(01), _myset
        case 0xB386A59Eu: case 0x31E7A2CAu: case 0xA901EFD9u:                    // ui002_custum, _myset, _seach
            hunt_menu = (rd32(ctx, group + GROUP_FLAGS) & GROUP_SHOWN) != 0;
            break;
        default: break;
        }
    }
    // (0.0.5c, Zax: «cuando se ponga pause que los botones ya no se encuentre presente solo para quitar el pause») the
    // START menu's touch screen in a hunt (ui002_custum: Personalizar paneles) is shown: with the menu itself up, or with
    // the game paused from it (Menú › Pausa: the list goes, the touch screen stays, everything dimmed). Hooks tells which
    {
        bool custum = false;
        for (u32 i = 0; !creating && hunting && i < count && !custum; ++i) {
            const u32 group = rd32(ctx, list + 4 * i);
            custum = group && rd32(ctx, group) == 0xB386A59Eu && (rd32(ctx, group + GROUP_FLAGS) & GROUP_SHOWN) != 0;
        }
        hunt_start_panel.store(custum, std::memory_order_relaxed);
    }
    // (0.0.5c) the local or online mode: the town's online mark of those modes is shown (town.online: 30ED2DE6, 9A8E1D72;
    // C8805DF5 is the offline one's)
    // (found on Zax's phone: with the town's map open the mark is not shown, and the bar went to the offline place) the
    // mode is kept from the last mark seen: the local / online ones set it, the offline one (C8805DF5) clears it
    static bool online_mode = false;
    for (u32 i = 0; !creating && !hunting && i < count; ++i) {
        const u32 group = rd32(ctx, list + 4 * i);
        const u32 h = group ? rd32(ctx, group) : 0;
        if (h == 0 || !(rd32(ctx, group + GROUP_FLAGS) & GROUP_SHOWN)) continue;
        if (h == 0x30ED2DE6u || h == 0x9A8E1D72u) online_mode = true;
        else if (h == 0xC8805DF5u) online_mode = false;
    }
    bar_online = !creating && online_mode;
    // (0.0.5c, found on Zax's phone: in the local mode with the world map open the left button is Ayuda again, and it took
    // Teclado's place) the world map's menu first: Ayuda and Solo/multijugador there, Teclado and Chat only without it
    if (world_open) bar_online = false;
    const auto town_place = [&](int ruled, Place& out) {
        if (town_screen < 0) return false;
        const Table::Screen& sc = Table::kScreens[town_screen];
        const Table::Entry* first = Table::kEntries + sc.entry_first;
        const Table::Entry* last = first + sc.entry_count;
        const auto* it = std::lower_bound(first, last, ruled, [](const Table::Entry& e, int b) { return e.block < b; });
        if (it == last || it->block != ruled) return false;
        out = it->place.flags & F_COMPOSE ? Compose(it->place, Table::kDefaults[ruled]) : it->place;
        return (out.flags & F_TOP) != 0;
    };
    for (const auto& [group, block] : placed) {
        // (133) a block that goes with another (the town's labels with its map) takes that one's place and the player's
        const int ruled = creating ? block : Leader(block);
        Place place = creating ? Place{} : table_place(ruled);
        if (title_menus && rd32(ctx, group) == 0xAA4CB539u && !(place.flags & F_TOP))  // (171) bottom left, as the menu
            place = Place{static_cast<u8>(F_TOP | F_PRIORITY_SET), 3, 0.9f, {-47.0f, -47.0f}, 10.0f};
        // (0.2.0-beta 153, Zax: «el Alto / Bajo tiene bugs: utiliza el del juego, como lo que hiciste con el mapa») the
        // game's own rank button (Heavenfall hid it) drawn where the board puts it: with the board's area the game
        // hit-tests it in (ui409_hit_area_v, whose ui409_v_n is under the button on the touch screen), so a touch on
        // it is the game's own; moved by the player, that boundary goes with it (kParts)
        if (!creating && ruled == rank_button && rank_hit >= 0 && (place.flags & F_HIDDEN)) place = table_place(rank_hit);
        if (!creating && world_open && !(place.flags & F_TOP) && rd32(ctx, group) == 0x0FC2D1CBu) {
            Place town_at;
            if (town_place(ruled, town_at)) place = town_at;
        }
        // (0.0.5c, Zax in the local mode: «te falta sacar cositas de la pantalla inferior estando en línea») out of the
        // offline town no screen of the table is in force, and the town's pieces the game shows (its tabs, its map buttons,
        // its online mark) stayed below: where no screen is in force, each at the town's place and the player's
        else if (!creating && !hunting && chosen[0] < 0 && !(place.flags & F_TOP) && TownBlock(ruled) &&
                 (rd32(ctx, group + GROUP_FLAGS) & GROUP_SHOWN)) {
            Place town_at;
            if (town_place(ruled, town_at)) place = town_at;
        }
        const Place table = place;
        Note& note = notes[group];
        if (const u32 hash = rd32(ctx, group); note.hash != hash) note = Note{hash};
        const u32 flags = rd32(ctx, group + GROUP_FLAGS);
        const u32 view = (flags & VIEW_MASK) >> VIEW_SHIFT;
        if (!note.view || view != note.written_view) note.game_view = view;  // (the game's own, or it set it again)
        // (171, a measure for the title's screens: what is shown there and where the table puts it)
        if (title_menus && (flags & GROUP_SHOWN))
            front_now += fmt::format(" {:08X}/{}@{:.2f},{:.0f},{:.0f}", note.hash, note.game_view, place.scale, place.tx[1], place.ty);
        if (title_menus && (flags & GROUP_SHOWN)) {
            if (IsPlate(note.hash)) page_plates = true;
            if (note.hash == 0x92D39CBAu || note.hash == 0xFEC14916u || note.hash == 0xAB4FC26Au) title_page = note.hash;
        }
        if (creating) {
            // All touch-owned groups share the projection. The game supplies text, colors,
            // hit tests and z-order, including the yes/no plates above the creator beneath.
            // Its native top-view groups (the character and heading) keep their own layout.
            place.scale = 1.0f;
            // (0.2.0-beta 160, Zax's captures: «Aceptar» and «Atrás» stood over the port's arrows and through its
            // keyboard) the common Yes / Back plates (ui006_button00/01/02) stay on the hidden touch screen while
            // creating: the port's ✓ and ↶ are them
            // (169, Zax: «esos 2 botones de aceptar y atrás no se encuentran») they are pieces of the creation again, on
            // the main screen where the player puts them (or hides them); only the keyboard still keeps them below
            if (note.game_view == VIEW_TOUCH && note.hash == UI015_BG) {
                // (171, Zax: «que la pantalla inferior deje de estar tapada de negro») a dialog's dark backdrop stays on
                // the touch screen: on the main one it darkened and blacked out a block of the picture
                place.flags = F_BOTTOM;
            } else if (note.game_view == VIEW_TOUCH) {
                // (over the hunt, in the game's own order among them; ui006's description and plates over its board,
                // seen on the phone: the description stayed under the board's wood)
                const bool common = IsPlate(note.hash) || note.hash == 0xAA4CB539u || note.hash == 0xDD4B85AFu;
                place.flags = carpet ? F_TOP : static_cast<u8>(F_TOP | F_PRIORITY_ADD);
                place.priority = carpet ? 0 : common ? 158 : 100;  // (the table's +58 for the bar, over the board)
                place.scale = creation.scale;
                place.tx[1] = creation.tx;
                place.ty = creation.ty;
                if (flags & GROUP_SHOWN) {next_menu = creation;next_menu.route=note.hash;}
            }
        }
        // (0.4.51) the player's own place for this block or group, over the table's. (0.2.0-beta 161, Zax: «asegúrate
        // de desfragmentarlo») the character creation's pieces too (its choices, its message, its name plate…), each
        // over the creation's own place
        const int creation_piece = creating ? CreationIndex(note.hash) : -1;
        const int dyn_piece = creating && creation_piece < 0 && note.game_view == VIEW_TOUCH && (place.flags & F_TOP) &&
                                      (flags & GROUP_SHOWN)
                                  ? DynIndex(note.hash, true)
                                  : -1;
        const u32 user_key = creating ? (note.game_view == VIEW_TOUCH && (place.flags & F_TOP)
                                             ? (BlockKey(ruled) != 0 ? BlockKey(ruled)
                                                : creation_piece >= 0 || dyn_piece >= 0 ? CreationKey(note.hash) : 0)
                                             : 0)
                                      : !creating && world_open && rd32(ctx, group) == 0x0FC2D1CBu ? kSoloKey  // (0.0.5c)
                                      : !creating && bar_online && rd32(ctx, group) == 0x0FC2D1CBu ? kChatKey
                                                                                                    : BlockKey(ruled);
        Place unhidden = place;  // (where it is, or would be if the player had not hidden it: for the placing screen)
        bool user_hid = false;
        CutMove user_move;  // (132) the player's move of the block, for its cut
        if (const auto user = user_key ? users.find(user_key) : users.end(); user != users.end()) {
            const UserPlace& u = user->second;
            if (u.scale > 0) user_move = CutMove{u.scale, u.dx};
            if (u.scale > 0) {  // (after the table's: about the top screen's centre)
                place.scale *= u.scale;
                for (int own = 0; own < 2; ++own) place.tx[own] = u.scale * place.tx[own] + u.dx;
                place.ty = u.scale * place.ty + u.dy;
            }
            unhidden = place;
            if (u.mode == UserMode::Hidden && !(place.flags & F_HIDDEN)) {
                user_hid = true;
                // (prueba 398, Zax: «al ocultar el cuadro de madera desaparecen los demás») a group cut into pieces stays
                // drawn: only what is not a piece of it is hidden (PlaceParts)
                if (!creating && HasParts(note.hash)) rest_hidden_groups.insert(group);
                else place.flags = static_cast<u8>((place.flags & ~(F_TOP | F_BOTTOM)) | F_HIDDEN);
            }
        }
        // (0.0.5c, Zax: «el botón búsqueda de cazador siempre está presente, incomoda hasta en pantallas de carga… que esté
        // presente cuando se le pueda utilizar», «cuando estoy en el cofre o en lugares donde no estoy en el pueblo») the
        // green «Búsq. cazador» bar (ui002_up_bar00) only while the hunter walks the town: not over a load, a scene, a
        // talk, a menu (the item box's among them) or a hunt; with the world map open it is «Solo/multijugador», kept
        if (!creating && !editing && note.hash == 0x0FC2D1CBu && !world_open && !(place.flags & F_HIDDEN)) {
            const int c = Port::Hooks::ContextActions();
            if (!(c & 1) || (c & (2 | 32 | 0x20000000)))
                place.flags = static_cast<u8>((place.flags & ~(F_TOP | F_BOTTOM)) | F_HIDDEN);
        }
        // (0.2.0-beta 152) the quest counter's levels' page: which rank button the game shows (ui409_button_que01, the
        // red «Alto» of the low rank's page; ui409_button_que00, the blue «Bajo» of the high rank's), wherever it is put
        if (!creating && (flags & GROUP_SHOWN)) {
            if (note.hash == UI409_RANK_HIGH_BUTTON) board |= 4;
            else if (note.hash == UI409_RANK_LOW_BUTTON) board |= 8;
        }
        u32 want = note.game_view;
        if (note.hash == UI015_BG && !(place.flags & F_HIDDEN)) place.flags = static_cast<u8>((place.flags & ~F_TOP) | F_BOTTOM);  // (171)
        if (place.flags & F_HIDDEN) {
            want = VIEW_NONE;
        } else if (place.flags & F_TOP) {
            want = VIEW_TOP;
        } else if (place.flags & F_BOTTOM) {
            want = VIEW_TOUCH;
        }
        // (0.2.0-beta 130, Zax: «vi la pantalla inferior dibujada en el juego») the hunters' cards (lyt\common\ui032:
        // their papers with sex, money and time, and their balloons) stay on the touch screen during a hunt: on the top
        // one they stood over the hunt in its bottom left corner
        if (hunting && want == VIEW_TOP && note.game_view == VIEW_TOUCH && HunterCards(note.hash)) want = note.game_view;
        // (0.0.5c) a hunt's menu open: its groups go to the pieces of their own (below), not with the table's block
        // (seen on Zax's phone: the panels' grid came empty and the bar was missing) every group of its touch screen
        if (hunt_menu && note.game_view == VIEW_TOUCH) want = note.game_view;
        // (132) a town's piece on the top screen: drawn, touched and shown to the placing screen at the picture's right
        // edge, a margin in (TownDx, kTownMarginY). (133) Every group of the town's blocks: the hunter's mark and the
        // map's other marks were left out of it, and stood the picture's extra half to the left of the map
        const bool town_piece = !creating && !hunting && TownBlock(block) && note.game_view == VIEW_TOUCH;
        if (town_piece && loading && want == VIEW_TOP) want = VIEW_NONE;  // (155)
        // (0.2.0-beta 160, Zax: «estos botones que no se vean cuando salga el teclado») while the game's keyboard is
        // open (the port's own is over it), the common Yes / Back plates stay on the hidden touch screen
        if (keyboard_open && want == VIEW_TOP && IsPlate(note.hash)) want = note.game_view;
        // Hit testing stays in original stylus pixels even though these groups draw on the top LCD.
        // Use the transform actually selected by the active rules, including translated save slots.
        // (161) the creation's pieces where they are: a moved one answers on its own frame before the rest; the others
        // all over the touch screen at the creation's place, as the one projection did (CreationPlacement)
        if (creating && want == VIEW_TOP && note.game_view == VIEW_TOUCH && (flags & GROUP_SHOWN)) {
            const bool moved = user_key != 0 && users.count(user_key) != 0;
            // (171, found on the phone: a dialog's «No» over a moved choice went to the choice) a dialog or message of the
            // creation (dyn_piece) answers on its own frame before the choices, moved or not
            const bool boxed = moved || dyn_piece >= 0;
            float bl = 0, bt = 0, br = 320, bb = 240;
            if (boxed && creation_piece >= 0) {
                const CreationBox& c = kCreationBoxes[creation_piece];
                bl = c.left, bt = c.top, br = c.right, bb = c.bottom;
            } else if (boxed && !FrameBox(note.hash, bl, bt, br, bb)) bl = 0, bt = 0, br = 320, bb = 240;
            std::vector<Bounds>& store = creation_bounds[creation_side];
            if (store.size() < store.capacity()) {
                store.push_back(Bounds{note.hash, bl, bt, br, bb});
                RoutedGroup r{&store.back(), {true, place.scale, place.tx[1], place.ty, note.hash}};
                r.first = boxed;
                input_groups.push_back(r);
            }
            if (IsPlate(note.hash)) plates_on_top = true;
            // (171, Zax: «no responden el R y L») the «L R Category» sign is the game's guide for the two buttons, not a
            // button of its touch screen: a touch on its left half is L, on its right half R, wherever the piece is put
            if (note.hash == UI800_SWITCH && creation_piece >= 0) {
                const CreationBox& c = kCreationBoxes[creation_piece];
                const float mid = (c.left + c.right) * 0.5f;
                const MenuTouch at{true, place.scale, place.tx[1], place.ty, note.hash};
                zones.push_back({at, c.left - 6, c.top - 4, mid, c.bottom + 4, 9});
                zones.push_back({at, mid, c.top - 4, c.right + 6, c.bottom + 4, 8});
            }
            if (note.hash == UI800_SWITCH || note.hash == 0xDE21B86Au) {  // (171, a measure: where these two pieces are)
                static float seen[2][3] = {};
                float* was = seen[note.hash == UI800_SWITCH ? 0 : 1];
                if (was[0] != place.scale || was[1] != place.tx[1] || was[2] != place.ty) {
                    was[0] = place.scale, was[1] = place.tx[1], was[2] = place.ty;
                    line += (line.empty() ? "" : "; ") + fmt::format("one screen: piece {:08X} at scale {:.3f}, {:.1f} {:.1f}{}",
                                                                      note.hash, place.scale, place.tx[1], place.ty, moved ? " (moved)" : "");
                }
            }
            if (moved) creation_moved = true;
        }
        if (!creating && want == VIEW_TOP && note.game_view == VIEW_TOUCH && (flags & GROUP_SHOWN)) {
            const auto* surface = std::lower_bound(std::begin(eligible), std::end(eligible), note.hash,
                [](const Bounds& bounds, u32 hash){ return bounds.hash < hash; });
            // (0.0.5c, found on Zax's phone: «Cazadores a sueldo no responde al touch») found or not is said once, here:
            // a box of its own put in its place (kForHire, kSearchBar) can lie in memory right after the table, where its
            // address is the table's end, and the group was taken as one with no touch
            const bool found = surface != std::end(eligible) && surface->hash == note.hash;
            // (153) the town's buttons without their world map (a piece of its own, kParts): only the hunters for hire
            static constexpr Bounds kForHire{0xF64D8AF5u, 258, 94, 320, 166};
            // (0.0.5c, Zax: «Mapa del pueblo no responde al touch») in the local and online modes the same group's lower
            // button is the town map's, not a piece of its own: there the group answers on its whole frame
            if (found && surface->hash == kForHire.hash && !bar_online) surface = &kForHire;
            // (158) the town's bar without its Menu button (a piece of its own, kParts): only the hunter search
            static constexpr Bounds kSearchBar{0x0FC2D1CBu, 0, 0, 252, 30};
            if (found && surface->hash == kSearchBar.hash) surface = &kSearchBar;
            if (found)
                input_groups.push_back({surface, {true, place.scale,
                    place.tx[1] + (town_piece ? TownDx(picture_rows.load(std::memory_order_relaxed)) : 0.0f),
                    place.ty + (town_piece ? kTownMarginY : 0.0f)}});
            if (note.hash == UI420_TABS) town = true;
            if (note.hash == UI409_TICKET) board |= 3;
            else if (note.hash == UI409_LIST || note.hash == UI409_Q_MENU) board |= 1;
            int rank = 0;
            switch (note.hash) {
            case 0x654A24EEu: rank = 1; break; // ui803_top_menu
            case 0xAB4FC26Au: rank = 2; break; // ui803_continue
            case 0x92D39CBAu: case 0xFEC14916u: rank = 3; break; // language/game settings
            // (171, Zax, with a capture of the title's «Connect to the Internet…? Yes / No»: «que la opción sí / no esté
            // disponible para touch») a Yes / No window over the title's menus is the one the finger is for: it is drawn
            // at its own place and size, and the touch went by the menu's beneath it (the phone's log: a finger on «Yes»
            // reached the game 20 pixels under the button, as ui803_top_menu's)
            case 0xABF6A35Bu: case 0x7A6D9C9Au: if (title_menus) rank = 4; break; // ui015_YN_window, _1
            }
            if (rank > input_priority) {
                input_priority = rank;
                next_menu = {true, place.scale, place.tx[1], place.ty,note.hash};
            }
        }
        // (0.4.51) for the placing screen: the touch-screen groups on the top screen now, or hidden by the player
        if (editing && user_key != 0 && note.game_view == VIEW_TOUCH && (flags & GROUP_SHOWN) && note.hash != 0xF5D23813u &&
            (want == VIEW_TOP || user_hid) && (unhidden.flags & F_TOP)) {
            // (133) every group by what it shows (FrameBox), touched or not
            float bl, bt, br, bb;
            const bool creation_frame = creation_piece >= 0;
            if (creation_frame) {
                const CreationBox& c = kCreationBoxes[creation_piece];
                bl = c.left, bt = c.top, br = c.right, bb = c.bottom;
            }
            // (171) a piece of the creation with no boundary of its own: the whole touch screen
            if (!creation_frame && dyn_piece >= 0 && !RestBox(note.hash, bl, bt, br, bb) && !FrameBox(note.hash, bl, bt, br, bb))
                bl = 0, bt = 0, br = 320, bb = 240;
            if (creation_frame || dyn_piece >= 0 || RestBox(note.hash, bl, bt, br, bb) || FrameBox(note.hash, bl, bt, br, bb)) {
                // (132) a town's piece where it is drawn: its frame was the console's place, the picture's extra half
                // to the left of the piece
                const float ex = town_piece ? TownDx(picture_rows.load(std::memory_order_relaxed)) : 0.0f;
                const float ey = town_piece ? kTownMarginY : 0.0f;
                const float left = (bl - 160) * unhidden.scale + 200 + unhidden.tx[1] + ex;
                const float top = (bt - 120) * unhidden.scale + 120 + unhidden.ty + ey;
                const float right = (br - 160) * unhidden.scale + 200 + unhidden.tx[1] + ex;
                const float bottom = (bb - 120) * unhidden.scale + 120 + unhidden.ty + ey;
                UserBlock& b = edit_blocks[user_key];
                if (b.key == 0) {
                    b = UserBlock{user_key, user_hid ? 4 : 1, left, top, right, bottom,
                                  creation_frame && BlockKey(ruled) == 0
                                      ? static_cast<int>(Table::kBlockCount) + kPartCount + 1 + kPanelPieceCount + creation_piece
                                  : dyn_piece >= 0 && BlockKey(ruled) == 0
                                      ? static_cast<int>(Table::kBlockCount) + kPartCount + 1 + kPanelPieceCount + kCreationCount +
                                            2 * kOptionCount + kSexCount + dyn_piece
                                      : user_key == kSoloKey ? static_cast<int>(Table::kBlockCount) + kPartSolo  // (town.solo)
                                      : user_key == kChatKey ? static_cast<int>(Table::kBlockCount) + kPartChat
                                      : ruled};
                } else {
                    b.left = std::min(b.left, left), b.top = std::min(b.top, top);
                    b.right = std::max(b.right, right), b.bottom = std::max(b.bottom, bottom);
                }
            }
        }
        if (want != note.game_view) {
            if (view != want) {
                wr32(ctx, group + GROUP_FLAGS, (flags & ~VIEW_MASK) | want << VIEW_SHIFT);
                wr8(ctx, group + 0x42, 3);
            }
            note.view = true;
            note.written_view = want;
        } else if (panel_groups.count(group) == 0) {  // (154: the touch screen's piece's are its own to give back)
            GiveBackView(ctx, group, note);
        }
        // the draw priority: the place's, or the game's plus the place's
        const u32 order = rd32(ctx, group + GROUP_ORDER);
        const u32 priority = (order & PRIORITY_MASK) >> PRIORITY_SHIFT;
        if (!note.priority || priority != note.written_priority) note.game_priority = priority;
        if (want == VIEW_TOP && (place.flags & (F_PRIORITY_SET | F_PRIORITY_ADD))) {
            const int wanted = place.flags & F_PRIORITY_SET ? place.priority
                                                            : static_cast<int>(note.game_priority) + place.priority;
            const u32 target = static_cast<u32>(std::clamp(wanted, 0, 0xFF));
            if (priority != target) {
                wr32(ctx, group + GROUP_ORDER, (order & ~PRIORITY_MASK) | target << PRIORITY_SHIFT);
                CallGame(ctx, FN_GROUP_CHANGED, group);
            }
            note.priority = true;
            note.written_priority = target;
        } else if (panel_groups.count(group) == 0) {
            GiveBackPriority(ctx, group, note);
        }
        // (MH4N_ONESCREEN_UNMOVED=<name hash>: that group is not moved, as when the draw has no room left for its
        // constants, for the PC runner)
        static const u32 unmoved_test = [] {
            const char* v = std::getenv("MH4N_ONESCREEN_UNMOVED");
            return v ? static_cast<u32>(std::strtoul(v, nullptr, 16)) : 0u;
        }();
        if (want == VIEW_TOP && (place.scale != 1.0f || place.tx[0] != 0 || place.tx[1] != 0 || place.ty != 0) &&
            (unmoved_test == 0 || rd32(ctx, group) != unmoved_test)) {
            const int own = note.game_view == VIEW_TOUCH ? 1 : 0;
            moves[group] = Move{place.scale, place.tx[own], place.ty};
        }
        if (want == VIEW_TOP && town_piece) right_edge.insert(group);
        // (prueba 398, Zax: «al mover ese cuadro de madera desaparecen los demás») a group cut into pieces is not cut to its
        // own 400 pixels: its pieces stand anywhere
        else if (want == VIEW_TOP && wide && (!creating || note.game_view == VIEW_TOUCH) && (creating || !HasParts(note.hash)))
            cuts[group] = user_move;
        for (auto& [pane, h] : hidden) {
            if (h.group == group) h.seen = true;
        }
        if (!creating && want == VIEW_TOP) HidePanes(ctx, group);
        if (want == VIEW_TOP) topped.insert(group);  // (154)
        if (!creating && note.hash == UI409_LIST && want == VIEW_TOP && (flags & GROUP_SHOWN)) {
            list_on = true;
            list_drawn = place;
        }
        if (!creating && (ruled == rank_button || std::any_of(std::begin(kParts), std::end(kParts),
                                                              [&](const PartDef& p) { return p.group == note.hash; }))) {
            PlacedGroup pg;
            pg.group = group, pg.hash = note.hash, pg.ruled = ruled, pg.table = table, pg.drawn = place;
            pg.own = note.game_view == VIEW_TOUCH ? 1 : 0;
            pg.ex = town_piece ? TownDx(picture_rows.load(std::memory_order_relaxed)) : 0.0f;
            pg.ey = town_piece ? kTownMarginY : 0.0f;
            pg.top = want == VIEW_TOP, pg.shown = (flags & GROUP_SHOWN) != 0;
            pg.rest_hidden = rest_hidden_groups.count(group) != 0;
            part_groups.push_back(pg);
        }
    }
    // (154) the touch screen's menus the table leaves there: on the top screen too (kPanelNames)
    {
        static std::unordered_set<u32> now;
        now.clear();
        bool panel_on = hunt_menu;  // (0.0.5c)
        for (u32 i = 0; !creating && !hunting && i < count; ++i) {
            const u32 group = rd32(ctx, list + 4 * i);
            if (group == 0) continue;
            if (PanelRole(rd32(ctx, group)) == PANEL_TRIGGER && (rd32(ctx, group + GROUP_FLAGS) & GROUP_SHOWN)) {
                panel_on = true;
                break;
            }
        }
        // the piece's place: the player's over the default (centred, 85 %)
        // (0.0.5c, Zax: «que todo sea independiente y no estén enlazados») the piece as a whole is no longer moved:
        // each of its groups is a piece of its own over this default place (`independent`, its key hash ^ kPieceKey)
        Place panel{};
        panel.flags = F_TOP;
        panel.scale = kPanelScale;
        const bool panel_hidden = false;
        constexpr u32 kPieceKey = 0x5A4C0000u;
        struct OwnPiece { u32 hash; Place at; bool hidden; };
        static std::vector<OwnPiece> own_pieces;
        own_pieces.clear();
        // (0.0.5c, tried on Zax's phone: in the town and the hall, with no menu open, the touch screen's own boards and
        // frames came over the picture) the town's touch-screen backdrops start hidden: on the placing screen among the
        // hidden ones, to be shown where the player wants them
        static constexpr u32 kHiddenAtFirst[] = {0x379F74FBu, 0x57F9684Au, 0x688A1837u, 0x6C95DAD7u, 0x714A8F3Eu, 0x7D574B5Du};
        // (0.0.5c, Zax: «cuando se toca el mapa no sale» como la propuesta A) the world map's menu at the top right of the
        // picture, at 60 %, its bar (Ayuda · Solo/multijugador) above it, its board hidden: each piece still its own
        Place world = panel;
        world.scale = 0.6f;
        world.tx[0] = world.tx[1] = 169.2f;
        world.ty = -37.2f;
        Place world_bar = world;
        world_bar.ty = -46.0f;
        const auto world_icon = [](u32 h) {  // (ui430's online, offline and ad hoc marks: over the map's corner)
            return h == 0xEC74676Bu || h == 0x8D1D570Bu || h == 0x70741515u;
        };
        // (0.0.6 prueba 381, Zax at the Smithy: «quiero esos recursos de la pantalla inferior en la principal») a place he
        // gave a touch-screen piece on another screen can take it past the edge here (the game draws it elsewhere at the
        // Smithy: «X Ver pantalla / Y Habilidades» and the cross went left of the picture): at the Smithy, a piece of his
        // is kept inside the screen, moved only by what was outside; his place itself is not changed
        bool keep_inside = false;
        const auto independent = [&](u32 hash, bool& hid, const Place& base) {
            Place own = base;  // (the default this piece starts from)
            hid = std::find(std::begin(kHiddenAtFirst), std::end(kHiddenAtFirst), hash) != std::end(kHiddenAtFirst);
            if (const auto u = users.find(hash ^ kPieceKey); u != users.end() && u->second.scale > 0) {
                hid = u->second.mode == UserMode::Hidden;
                own.scale = base.scale * u->second.scale;
                own.tx[0] = own.tx[1] = u->second.scale * base.tx[1] + u->second.dx;
                own.ty = u->second.scale * base.ty + u->second.dy;
                if (keep_inside && !editing) {  // (prueba 382: «no se pueden acomodar a los cantos»: not while he places it)
                    float bl = 0, bt = 0, br = 320, bb = 240;
                    const auto* surface = std::lower_bound(std::begin(eligible), std::end(eligible), hash,
                        [](const Bounds& b, u32 h) { return b.hash < h; });
                    if (surface != std::end(eligible) && surface->hash == hash) bl = surface->left, bt = surface->top, br = surface->right, bb = surface->bottom;
                    else if (!RestBox(hash, bl, bt, br, bb) && !FrameBox(hash, bl, bt, br, bb)) bl = 0, bt = 0, br = 320, bb = 240;
                    const float l = (bl - 160) * own.scale + 200 + own.tx[1], r = (br - 160) * own.scale + 200 + own.tx[1];
                    const float t = (bt - 120) * own.scale + 120 + own.ty, b = (bb - 120) * own.scale + 120 + own.ty;
                    float dx = 0, dy = 0;
                    // (prueba 382) the edges are the phone's, the wider picture's: past 0-400 by half the extra rows each side
                    const std::uint32_t wr = wide_rows.load(std::memory_order_relaxed);
                    const float lo = wr > 400 ? -(static_cast<float>(wr) - 400) / 2 : 0, hi = 400 - lo;
                    if (r - l <= hi - lo) dx = l < lo ? lo - l : (r > hi ? hi - r : 0);
                    if (b - t <= 240) dy = t < 0 ? -t : (b > 240 ? 240 - b : 0);
                    own.tx[0] = own.tx[1] = own.tx[1] + dx;
                    own.ty += dy;
                }
            }
            if (std::none_of(own_pieces.begin(), own_pieces.end(), [&](const OwnPiece& o) { return o.hash == hash; }))
                own_pieces.push_back({hash, own, hid});
            return own;
        };
        bool panel_seen = false;
        bool piece_seen[kPanelPieceCount] = {}, piece_hidden[kPanelPieceCount] = {};
        // (171, Zax, 6-12-2026, with a picture of the placing screen at the quest counter: «esto quisiera que se mueva»)
        // the game's «Aceptar» / «Atrás» plates at the quest counter went with the quest list's place and had none of
        // their own, so no finger could take them on the placing screen: each is a piece now, with its own place over
        // the list's (its key: the plate's hash with kBoardPlateKey; its frame and its name: the creation's boxes')
        constexpr u32 kBoardPlateKey = 0x5A0B0000u;
        constexpr u32 kBoardPlates[3] = {0x5547DCD4u, 0x2240EC42u, 0xBB49BDF8u};
        bool board_plate_seen[3] = {}, board_plate_hidden[3] = {};
        const auto board_place = [&](int which, bool* hidden) {
            Place own = list_drawn;
            if (const auto u = users.find(kBoardPlates[which] ^ kBoardPlateKey); u != users.end() && u->second.scale > 0) {
                if (hidden != nullptr) *hidden = u->second.mode == UserMode::Hidden;
                own.scale = list_drawn.scale * u->second.scale;
                own.tx[0] = own.tx[1] = u->second.scale * list_drawn.tx[1] + u->second.dx;
                own.ty = u->second.scale * list_drawn.ty + u->second.dy;
            }
            return own;
        };
        for (u32 i = 0; (panel_on || list_on) && !creating && (!hunting || hunt_menu) && i < count; ++i) {
            const u32 group = rd32(ctx, list + 4 * i);
            if (group == 0 || topped.count(group) != 0) continue;
            const u32 hash = rd32(ctx, group);
            const int role = PanelRole(hash);
            if (role < 0 || (role != PANEL_PAGE && !panel_on)) continue;
            if (keyboard_open && IsPlate(hash)) continue;  // (160)
            const u32 flags = rd32(ctx, group + GROUP_FLAGS);
            if (!(flags & GROUP_SHOWN)) continue;
            Note& note = notes[group];
            if (note.hash != hash) note = Note{hash};
            const u32 view = (flags & VIEW_MASK) >> VIEW_SHIFT;
            if (!note.view || view != note.written_view) note.game_view = view;
            if (note.game_view != VIEW_TOUCH) continue;
            const bool with_list = role == PANEL_PAGE && list_on && !panel_on;
            if (!with_list) panel_seen = true;
            if (!with_list && panel_hidden) continue;
            // (158) a piece of the world map's menu: its own place over the piece's, or hidden by itself (on the hidden
            // touch screen, as the game has it)
            const int piece = with_list ? -1 : PanelPieceOf(hash);
            Place own = piece >= 0 ? world : panel;
            const int board_plate = with_list && IsPlate(hash) ? (hash == kBoardPlates[0] ? 0 : hash == kBoardPlates[1] ? 1 : 2) : -1;
            if (board_plate >= 0) {
                board_plate_seen[board_plate] = true;
                own = board_place(board_plate, &board_plate_hidden[board_plate]);
                if (board_plate_hidden[board_plate]) continue;  // (hidden by the player: left on the hidden touch screen)
            }
            if (piece >= 0) {
                piece_seen[piece] = true;
                const auto u = users.find(kPanelPieces[piece].key);
                const bool user = u != users.end() && u->second.scale > 0;
                // (0.0.5c) the map's board starts hidden (the propuesta A: the map alone)
                if (user ? u->second.mode == UserMode::Hidden : piece == 0) {
                    piece_hidden[piece] = true;
                    continue;
                }
                if (user) {
                    own.scale = world.scale * u->second.scale;
                    own.tx[0] = own.tx[1] = u->second.scale * world.tx[1] + u->second.dx;
                    own.ty = u->second.scale * world.ty + u->second.dy;
                }
            }
            if (board_plate < 0 && !with_list && piece < 0) {  // (0.0.5c) a piece of its own
                bool hid = false;
                own = independent(hash, hid, world_icon(hash) ? world : panel);
                if (hid) continue;  // (hidden by the player: left on the hidden touch screen)
            }
            const Place& at = board_plate >= 0 || with_list ? (board_plate >= 0 ? own : list_drawn) : own;
            if (view != VIEW_TOP) {
                wr32(ctx, group + GROUP_FLAGS, (flags & ~VIEW_MASK) | VIEW_TOP << VIEW_SHIFT);
                wr8(ctx, group + 0x42, 3);
            }
            note.view = true;
            note.written_view = VIEW_TOP;
            // above the town's pieces (88 to 91), each in its own order
            const u32 order = rd32(ctx, group + GROUP_ORDER);
            const u32 priority = (order & PRIORITY_MASK) >> PRIORITY_SHIFT;
            if (!note.priority || priority != note.written_priority) note.game_priority = priority;
            const u32 target = std::min<u32>(note.game_priority + 100, 0xFF);
            if (priority != target) {
                wr32(ctx, group + GROUP_ORDER, (order & ~PRIORITY_MASK) | target << PRIORITY_SHIFT);
                CallGame(ctx, FN_GROUP_CHANGED, group);
            }
            note.priority = true;
            note.written_priority = target;
            moves[group] = Move{at.scale, at.tx[1], at.ty};
            if (wide) cuts[group] = with_list ? CutMove{} : CutMove{at.scale / kPanelScale, at.tx[1]};
            const auto* surface = std::lower_bound(std::begin(eligible), std::end(eligible), hash,
                [](const Bounds& b, u32 h) { return b.hash < h; });
            if (surface != std::end(eligible) && surface->hash == hash) {
                RoutedGroup r{surface, {true, at.scale, at.tx[1], at.ty}};
                r.first = true;
                input_groups.push_back(r);
            }
            now.insert(group);
            if (hash == 0xF5D23813u) {  // (0.0.5c) «Info de jugador»'s pieces (kParts) over its place
                PlacedGroup pg;
                pg.group = group, pg.hash = hash, pg.table = at, pg.drawn = at, pg.top = true, pg.shown = true;
                part_groups.push_back(pg);
            }
        }
        // (0.0.5c, Zax's video and «traer todo esos recursos a la principal»: the panels' editor, their groups, the help's
        // pages, the online state, the menu's side panel… stayed on the hidden touch screen, seen only with its picture
        // on) every other group the game shows on its touch screen, out of a hunt, the title and the creation, comes to
        // the top screen with the touch screen's piece: at its place («Pantalla inferior» on the placing screen, moved,
        // sized or hidden there), over the game's other menus. A touch on it reaches the game where no piece takes it.
        // Its dark backdrop (ui015_bg), the hunters' cards and the title's backdrop stay below.
        {
            static constexpr Bounds kLooseFrame{0, 0, 0, 320, 240};
            static std::unordered_set<u32> told;  // (the log names each such group once: the next pieces are found by them)
            // (prueba 360, seen on Zax's phone: the Smithy's screens match no rule of the table (-1 -1 -1); they are
            // known by their own pieces, 03317738 and C1DC38C6, shown on all of them)
            // (prueba 370, seen on Zax's phone: the Meld's «New Order» also shows those two pieces, and its touch screen's
            // board came up in front of all; the Smithy's screens match no rule of the table at all (-1 -1 -1))
            const bool smithy_now = (chosen[1] >= 38 && chosen[1] <= 40) ||
                (chosen[0] < 0 && chosen[1] < 0 && chosen[2] < 0 &&
                 std::find(unknown_shown.begin(), unknown_shown.end(), 0x03317738u) != unknown_shown.end() &&
                 std::find(unknown_shown.begin(), unknown_shown.end(), 0xC1DC38C6u) != unknown_shown.end());
            keep_inside = smithy_now;  // (prueba 381)
            smithy_shown.store(smithy_now, std::memory_order_relaxed);  // (prueba 375)
            for (u32 i = 0; !creating && (!hunting || hunt_menu) && !title_menus && !loading && i < count; ++i) {
                const u32 group = rd32(ctx, list + 4 * i);
                if (group == 0 || topped.count(group) != 0 || now.count(group) != 0) continue;
                const u32 hash = rd32(ctx, group);
                if (hash == UI015_BG || hash == 0x2828480Eu || HunterCards(hash)) continue;
                if (hash == 0x0FC2D1CBu) continue;  // (0.0.5c: «Búsq. cazador»: where the table and its rule put it, above)
                if (PanelRole(hash) == PANEL_PAGE && !IsPlate(hash)) continue;  // (ui006's page marks: with their list)
                const u32 flags = rd32(ctx, group + GROUP_FLAGS);
                // (the table's, but for the common Aceptar / Atrás plates it leaves below: with the menu's side panel, a
                // piece of their own like the rest, 0.0.5c)
                // (0.0.5c: and ui006_key_assign, the local and online modes' key assignment, a piece like the rest)
                // (0.0.5c) in a hunt's menu (hunt_menu) the table's groups too: the whole touch screen in pieces
                bool backdrop = false;
                if (const int n = NameIndex(hash); !hunt_menu && n >= 0 && Table::kNames[n].block != 0xFFFF && !(IsPlate(hash) && !keyboard_open) &&
                                                   hash != 0xA45BBB3Fu) {
                    // (0.0.5c, Zax at his item box: «en todo cofre tiene pantalla inferior», its sets, its looks' screens
                    // (ropa, peinado, rasgos, color de ojos), its camera) a table's group the game shows on its touch
                    // screen and the table left there or hid comes to the top one too, a piece like the rest; the
                    // touch screen's cross (ui006_cross) stays below, and the boards behind (their «_bg», «uraita»,
                    // «bace») come hidden at first, for the player to show on the placing screen
                    const auto it = notes.find(group);
                    const char* id = BlockId(Table::kNames[n].block);
                    const bool touch_game = (flags & GROUP_SHOWN) && it != notes.end() && it->second.game_view == VIEW_TOUCH;
                    // (0.0.6 prueba 359, Zax at the Smithy with the touch screen's picture on: «fíjate los recursos de la
                    // pantalla inferior, tráelo a la principal»: its cross carries «X Ver pantalla / Y Habilidades» there)
                    // the cross comes too, a piece like the rest: shown at first at the Smithy's lists, the equipment box
                    // and the talismans (the table's screens 38 to 40), hidden at first elsewhere (shown from «Ocultos»)
                    const bool cross = hash == 0x3A59C5D9u;
                    if (!touch_game) {
                        // (a measure: a table's group shown by the game and left below, named once in the log)
                        static std::unordered_set<u32> left_told;
                        if (touch_game && left_told.size() < 96 && left_told.insert(hash).second)
                            line += (line.empty() ? "" : "; ") +
                                    fmt::format("one screen: left below {:08X} ({}, view {})", hash, id,
                                                (flags & VIEW_MASK) >> VIEW_SHIFT);
                        continue;
                    }
                    backdrop = std::strstr(id, "_bg") != nullptr || std::strstr(id, "uraita") != nullptr ||
                               std::strstr(id, "_bace") != nullptr || (cross && !smithy_now) ||
                               // (prueba 371, Zax at the Meld, «New Order»: its touch screen's whole board, a yellow box over
                               // the list he could not reach: under 688A1837, the same size) a board behind, hidden at first
                               hash == 0xC36FDC03u;
                }
                if (keyboard_open && IsPlate(hash)) continue;
                if (!(flags & GROUP_SHOWN)) continue;
                Note& note = notes[group];
                if (note.hash != hash) note = Note{hash};
                const u32 view = (flags & VIEW_MASK) >> VIEW_SHIFT;
                if (!note.view || view != note.written_view) note.game_view = view;
                if (note.game_view != VIEW_TOUCH) continue;
                bool hid = false;
                const Place own = independent(hash, hid, hash == 0x0FC2D1CBu ? world_bar : world_icon(hash) ? world : panel);
                if (backdrop && users.find(hash ^ kPieceKey) == users.end()) {  // (a board behind: hidden at first)
                    hid = true;
                    for (OwnPiece& o : own_pieces) if (o.hash == hash) o.hidden = true;
                }
                if (told.size() < 96 && told.insert(hash).second)
                    line += (line.empty() ? "" : "; ") + fmt::format("one screen: brought from the touch screen {:08X}{}", hash,
                                                                      hid ? " (hidden by the player)" : "");
                if (hid) continue;
                if (view != VIEW_TOP) {
                    wr32(ctx, group + GROUP_FLAGS, (flags & ~VIEW_MASK) | VIEW_TOP << VIEW_SHIFT);
                    wr8(ctx, group + 0x42, 3);
                }
                note.view = true;
                note.written_view = VIEW_TOP;
                const u32 order = rd32(ctx, group + GROUP_ORDER);
                const u32 priority = (order & PRIORITY_MASK) >> PRIORITY_SHIFT;
                if (!note.priority || priority != note.written_priority) note.game_priority = priority;
                // (prueba 361, Zax circling the Smithy's piece drawn under its list: «esto lo quiero adelante de todos») at the
                // Smithy the pieces brought from the touch screen go in front of everything the top screen draws
                // (prueba 362: its key assignment, «X Ver pantalla / Y Habilidades», over the other pieces too)
                const u32 target = smithy_now ? (hash == 0xA45BBB3Fu ? 0xFFu : 0xFEu) : std::min<u32>(note.game_priority + 100, 0xFF);
                if (priority != target) {
                    wr32(ctx, group + GROUP_ORDER, (order & ~PRIORITY_MASK) | target << PRIORITY_SHIFT);
                    CallGame(ctx, FN_GROUP_CHANGED, group);
                }
                note.priority = true;
                note.written_priority = target;
                moves[group] = Move{own.scale, own.tx[1], own.ty};
                if (wide) cuts[group] = CutMove{own.scale / kPanelScale, own.tx[1]};
                // its touch: on its own frame where the game's layouts give one (among the others: the smallest piece
                // under the finger takes it, MapMenuTouch; a big page no longer covers the town's buttons), else the
                // whole touch screen at its place, only where nothing else took the finger
                const auto* surface = std::lower_bound(std::begin(eligible), std::end(eligible), hash,
                    [](const Bounds& b, u32 h) { return b.hash < h; });
                if (surface != std::end(eligible) && surface->hash == hash) {
                    RoutedGroup r{surface, {true, own.scale, own.tx[1], own.ty}};
                    input_groups.push_back(r);
                } else {
                    RoutedGroup r{&kLooseFrame, {true, own.scale, own.tx[1], own.ty}};
                    r.last = true;
                    input_groups.push_back(r);
                }
                now.insert(group);
            }
            // (0.0.6 prueba 363, Zax at the Smithy, marking its orange board: «¿y si quitas ese cuadrado anaranjado?») the
            // Smithy's own backdrop (of its pieces the table does not know, on the top screen, the one drawn first: the
            // lowest priority) is a piece too, hidden at first (taken out of sight); shown again from «Ocultos»
            if (smithy_now) {
                u32 lowest = 0x100;
                // (0.0.6 prueba 379, Zax at the Smithy's lists: «quitemos esos bordes anaranjados con su silueta») the
                // orange board with its zigzag edge is drawn at the same lowest priority as the backdrop hidden since 363:
                // every piece of that lowest priority is hidden at first now, each shown again from «Ocultos»
                std::vector<std::pair<u32, u32>> backs;  // (group, hash) at the lowest priority
                for (u32 i = 0; i < count; ++i) {
                    const u32 group = rd32(ctx, list + 4 * i);
                    if (group == 0 || now.count(group) != 0) continue;
                    const u32 hash = rd32(ctx, group);
                    if (NameIndex(hash) >= 0) continue;
                    const u32 flags = rd32(ctx, group + GROUP_FLAGS);
                    if (!(flags & GROUP_SHOWN) || (flags & VIEW_MASK) >> VIEW_SHIFT != VIEW_TOP) continue;
                    const u32 pr = (rd32(ctx, group + GROUP_ORDER) & PRIORITY_MASK) >> PRIORITY_SHIFT;
                    if (pr < lowest) lowest = pr, backs.clear();
                    if (pr == lowest) backs.emplace_back(group, hash);
                }
                // (prueba 381, Zax: «quitar ese fondo anaranjado»; prueba 380's measure: the Smithy's top screen drawn
                // first is ui001_pop1, F24BC1DA, priority 0: the orange board with its zigzag edge) hidden at first at the
                // Smithy only, like its backdrop; shown again from «Ocultos»
                for (u32 i = 0; i < count; ++i) {
                    const u32 group = rd32(ctx, list + 4 * i);
                    if (group == 0 || rd32(ctx, group) != 0xF24BC1DAu) continue;
                    const u32 flags = rd32(ctx, group + GROUP_FLAGS);
                    if ((flags & GROUP_SHOWN) && (flags & VIEW_MASK) >> VIEW_SHIFT == VIEW_TOP) backs.emplace_back(group, 0xF24BC1DAu);
                }
                for (const auto& [back, back_hash] : backs) {
                    bool hid = false;
                    Place same{};
                    same.scale = 1.0f;
                    const Place own = independent(back_hash, hid, same);
                    if (users.find(back_hash ^ kPieceKey) == users.end()) {
                        hid = true;
                        for (OwnPiece& o : own_pieces) if (o.hash == back_hash) o.hidden = true;
                    }
                    if (hid) moves[back] = Move{1.0f, 20000.0f, 0.0f};
                    else if (own.scale != 1.0f || own.tx[1] != 0.0f || own.ty != 0.0f) moves[back] = Move{own.scale, own.tx[1], own.ty};
                }
            }
        }
        // the placing screen: the piece as a whole (the touch screen's frame where it is drawn)
        for (const OwnPiece& o : own_pieces) {  // (0.0.5c) each piece of its own, framed by what the layouts say of it
            if (!editing) break;
            float bl = 0, bt = 0, br = 320, bb = 240;
            const auto* surface = std::lower_bound(std::begin(eligible), std::end(eligible), o.hash,
                [](const Bounds& b, u32 h) { return b.hash < h; });
            if (surface != std::end(eligible) && surface->hash == o.hash) bl = surface->left, bt = surface->top, br = surface->right, bb = surface->bottom;
            else if (!RestBox(o.hash, bl, bt, br, bb) && !FrameBox(o.hash, bl, bt, br, bb)) bl = 0, bt = 0, br = 320, bb = 240;
            if (o.hash == 0xF5D23813u) continue;  // (0.0.5c: «Info de jugador» is in its pieces, kParts)
            const int d = DynIndex(o.hash, true);
            if (d < 0) continue;
            const u32 key = o.hash ^ kPieceKey;
            edit_blocks[key] = UserBlock{key, o.hidden ? 4 : 1, (bl - 160) * o.at.scale + 200 + o.at.tx[1],
                                         (bt - 120) * o.at.scale + 120 + o.at.ty, (br - 160) * o.at.scale + 200 + o.at.tx[1],
                                         (bb - 120) * o.at.scale + 120 + o.at.ty,
                                         static_cast<int>(Table::kBlockCount) + kPartCount + 1 + kPanelPieceCount + kCreationCount +
                                             2 * kOptionCount + kSexCount + d};
        }
        if (false && editing && panel_seen) {  // (0.0.5c: the whole piece no longer)
            edit_blocks[PANEL_KEY] = UserBlock{PANEL_KEY, panel_hidden ? 4 : 1, (0 + 40 - 200) * panel.scale + 200 + panel.tx[1],
                                               (0 - 120) * panel.scale + 120 + panel.ty,
                                               (320 + 40 - 200) * panel.scale + 200 + panel.tx[1],
                                               (240 - 120) * panel.scale + 120 + panel.ty,
                                               static_cast<int>(Table::kBlockCount) + kPartCount};
        }
        for (int p = 0; editing && p < kPanelPieceCount; ++p) {  // (158) the world map's menu's pieces, each by itself
            if (!piece_seen[p]) continue;
            const PanelPiece& pp = kPanelPieces[p];
            Place own = world;
            if (const auto u = users.find(pp.key); u != users.end() && u->second.scale > 0) {
                own.scale = world.scale * u->second.scale;
                own.tx[1] = u->second.scale * world.tx[1] + u->second.dx;
                own.ty = u->second.scale * world.ty + u->second.dy;
            }
            edit_blocks[pp.key] = UserBlock{pp.key, piece_hidden[p] ? 4 : 1, (pp.left - 160) * own.scale + 200 + own.tx[1],
                                            (pp.top - 120) * own.scale + 120 + own.ty,
                                            (pp.right - 160) * own.scale + 200 + own.tx[1],
                                            (pp.bottom - 120) * own.scale + 120 + own.ty,
                                            static_cast<int>(Table::kBlockCount) + kPartCount + 1 + p};
        }
        for (int b = 0; editing && b < 3; ++b) {  // (171) the quest counter's plates, each by itself
            if (!board_plate_seen[b]) continue;
            const int c = CreationIndex(kBoardPlates[b]);  // (its frame on the touch screen, and its name)
            if (c < 0) continue;
            const CreationBox& box = kCreationBoxes[c];
            const Place own = board_place(b, nullptr);
            const u32 key = kBoardPlates[b] ^ kBoardPlateKey;
            edit_blocks[key] = UserBlock{key, board_plate_hidden[b] ? 4 : 1, (box.left - 160) * own.scale + 200 + own.tx[1],
                                         (box.top - 120) * own.scale + 120 + own.ty,
                                         (box.right - 160) * own.scale + 200 + own.tx[1],
                                         (box.bottom - 120) * own.scale + 120 + own.ty,
                                         static_cast<int>(Table::kBlockCount) + kPartCount + 1 + kPanelPieceCount + c};
        }
        // (155) a hunt's target camera and Signal panels on the top screen (SetExtract)
        extracted.clear();
        extract_side ^= 1;
        for (u32 i = 0; !creating && hunting && !hunt_menu && i < count; ++i) {  // (0.0.5c: not with its menu open)
            const u32 group = rd32(ctx, list + 4 * i);
            if (group == 0 || topped.count(group) != 0) continue;
            const u32 hash = rd32(ctx, group);
            int which = -1, target_kind = -1, signal_kind = -1;
            for (int k = 0; k < 3; ++k)
                if (kTargetGroups[k] == hash) which = 0, target_kind = k;
            for (int k = 0; k < 6; ++k)
                if (kSignalGroups[k] == hash) signal_kind = k;
            if (target_kind >= 0 || signal_kind >= 0) {  // (its hidden plates: walked, shown again unless kept below)
                for (auto& [pane, h] : hidden)
                    if (h.group == group) h.seen = true;
            }
            for (int k = 0; which < 0 && k < 6; ++k) {
                if (kSignalGroups[k] != hash) continue;
                u32 at = 0;
                const u32 pane = FindPane(ctx, group, kSignalPanes[k]);
                const u32 bit = pane ? ShownBit(ctx, pane, &at) : 0;
                if (bit != 0 && (rd32(ctx, at) & bit)) which = 1;  // (the panel shows the Signal)
            }
            if (which < 0) continue;
            const Extract& e = extracts[which];
            if (e.slot < 0 || e.hidden) continue;
            const u32 flags = rd32(ctx, group + GROUP_FLAGS);
            if (!(flags & GROUP_SHOWN)) continue;
            Note& note = notes[group];
            if (note.hash != hash) note = Note{hash};
            const u32 view = (flags & VIEW_MASK) >> VIEW_SHIFT;
            if (!note.view || view != note.written_view) note.game_view = view;
            if (note.game_view != VIEW_TOUCH) continue;
            if (view != VIEW_TOP) {
                wr32(ctx, group + GROUP_FLAGS, (flags & ~VIEW_MASK) | VIEW_TOP << VIEW_SHIFT);
                wr8(ctx, group + 0x42, 3);
            }
            note.view = true;
            note.written_view = VIEW_TOP;
            // its slot (two columns of three, 160 x 68, under the touch screen's top bar) centred at the part's box
            const float left = 160.0f * static_cast<float>(e.slot / 3), top = 36.0f + 68.0f * static_cast<float>(e.slot % 3);
            // (at 75 %: the game's 48-pixel squares at the HUD's own size; the part's size changes it after)
            constexpr float kBase = 0.75f;
            const float tx = kExtractAt[which][0] - (kBase * (left + 80 + 40 - 200) + 200);
            const float ty = kExtractAt[which][1] - (kBase * (top + 34 - 120) + 120);
            moves[group] = Move{kBase, tx, ty};  // (the part's own move after it: hooks.cpp)
            extracted[group] = which;
            if (target_kind >= 0) HideNamed(ctx, group, kTargetPlates[target_kind], kTargetPlateCount);
            if (target_kind == 1) HideNamed(ctx, group, kTargetPlatesMore, 2);
            Bounds& b = extract_bounds[extract_side][which];
            // (the Signal: its square only, 40 x 37 in the slot's middle, a little above its centre, as it is drawn)
            // (158) the target camera's touch: its icons only (one in the middle, or two side by side), not its slot;
            // the Signal's: its whole panel, as the game's
            b = which == 1 ? Bounds{hash, left, top, left + 160, top + 68}
                : target_kind == 1 ? Bounds{hash, left + 12, top + 4, left + 148, top + 64}
                                   : Bounds{hash, left + 50, top + 4, left + 110, top + 64};
            RoutedGroup r{&b, {true, kBase * e.scale, tx * e.scale + e.tx, ty * e.scale + e.ty}};
            r.first = true;
            input_groups.push_back(r);
            now.insert(group);
        }
        // the ones it put there before and no longer: as the game had them
        for (const u32 group : panel_groups) {
            if (now.count(group) != 0 || topped.count(group) != 0) continue;
            const auto it = notes.find(group);
            if (it != notes.end() && rd32(ctx, group) == it->second.hash) {
                GiveBackView(ctx, group, it->second);
                GiveBackPriority(ctx, group, it->second);
            }
        }
        panel_groups.swap(now);
    }
    if (!creating) PlaceParts(ctx, part_groups, users, editing, edit_blocks, input_groups);  // (153)
    // (0.0.7 prueba 386, Zax at the Arena: «quitar ese icono de voltear hoja») the Arena's counter, its choice and its quest
    // list (the table's screens 9-11) are drawn with the quest counter's board, but have no page to turn: no board said
    // there, so the app's «Pasar página» key stays away; the quest counter keeps it
    const bool arena = chosen[0] >= 9 && chosen[0] <= 11;
    quest_board_bits.store(creating || arena ? 0 : board, std::memory_order_relaxed);
    town_on_top.store(!creating && town, std::memory_order_relaxed);
    // The live prompt owner binds its Yes and No buttons over the underlying menu.
    // Never deliver a press to the title, inventory or quest board through that modal.
    if (const int prompt = NameIndex(PSEUDO_PROMPT); !creating && prompt >= 0 && shown[prompt]) {
        next_menu = {};
        input_groups.erase(std::remove_if(input_groups.begin(), input_groups.end(), [](const RoutedGroup& g) {
            switch (g.bounds->hash) {
            case 0x2240EC42u: case 0x5547DCD4u: case 0xBB49BDF8u: // ui006_button01/00/02
            case 0x3A59C5D9u: case 0x58F49C97u: case 0x5969BF97u: // ui006_cross/right00/left00
                return false;
            default: return true;
            }
        }), input_groups.end());
    }
    if (creating && PlaceOptions(ctx, list, count, users, editing, edit_blocks, input_groups)) creation_moved = true;
    if (creating && creation_moved) next_menu = {};  // (161: the pieces' own routes, not the one projection)
    else if (creating) input_groups.erase(std::remove_if(input_groups.begin(), input_groups.end(),
                                              [](const RoutedGroup& g) { return !g.first; }), input_groups.end());
    // (0.0.7, Zax: «las crucetas izquierda y derecha de la encargada, las verdes, son pad derecha y pad izquierdo»; «las
    // flechas derechas no funcionan») the Quest Counter's two big green arrows beside its list (ui409_ticket's): the right
    // one is drawn over the list's right edge, where its touch reached the list's rows; each is now the cross's press,
    // right (bit 4) and left (bit 5), in the guest pixels of the ticket as it is placed (measured on Zax's phone: the
    // right arrow at 221-241 x 137-162, the left one at 11-34)
    for (const RoutedGroup& g : input_groups)
        if (g.bounds != nullptr && g.bounds->hash == UI409_TICKET) {
            zones.push_back({g.touch, 228, 132, 256, 168, 4});
            zones.push_back({g.touch, 0, 132, 38, 168, 5});
        }
    PublishMenuTouch(next_menu, input_groups);
    // (171, Zax, with a video of the title: «tenemos problemas del sí / no») the questions of the title's pages («Change
    // the in-game language?», «Use the Circle Pad Pro?», «Load this character?») are drawn by the game on its top screen:
    // no touch of its own reaches them, and with no pad on these screens «Yes» could not be chosen at all. What tells
    // one is up (the phone's log): the page is shown and the game's Accept / Back plates are not, for longer than the
    // page takes to come in. A touch on «Yes» moves the choice to it and accepts (on the saves, where «Yes» is the
    // choice already, it accepts); a touch on «No» is the cancel button. The zones are the top screen's own pixels
    // (400 x 240, where the game draws the two words), so they follow the picture on any screen and format.
    {
        static u32 asked = 0;
        static std::chrono::steady_clock::time_point since;
        // (0.0.6, Zax's phone: «el sí no no funciona» in «¿Quieres guardar tu progreso?» on the way back to town) the
        // save's window: its pieces 674359AD and FF58808A shown (as on the title's own saves), no page of the table for
        // it: the same question, the same two words in the same place («Sí» measured on Zax's phone where the title's
        // «Yes» is)
        // (0.0.6, Zax: «el touch de la herrería no funciona») only with no screen of the table on the description's
        // channel (none, or one of its two strips: as on the save's window): a menu of the game (the Smithy's) that shows
        // the same window pieces is no save's question, its touch stays its own
        const int strips = static_cast<int>(std::size(Table::kScreens)) - 2;
        const bool saving = !creating && title_page == 0 && (chosen[2] < 0 || chosen[2] >= strips) &&
                            std::find(unknown_shown.begin(), unknown_shown.end(), 0x674359ADu) != unknown_shown.end() &&
                            std::find(unknown_shown.begin(), unknown_shown.end(), 0xFF58808Au) != unknown_shown.end();
        save_window.store(saving, std::memory_order_relaxed);
        const u32 asking = !creating && title_page != 0 && !page_plates ? title_page : saving ? 0xFF58808Au : 0;
        const auto now = std::chrono::steady_clock::now();
        if (asking != asked) asked = asking, since = now;
        if (asking != 0 && now - since >= std::chrono::milliseconds(400)) {
            const MenuTouch top{true, 1.0f, 0.0f, 0.0f, asking};  // (Map: the top screen's x - 40, its y)
            zones.push_back({top, 95, 150, 152, 184, asking == 0xAB4FC26Au ? 0 : 5 | (0 + 1) << 8});  // Yes: (left,) A
            zones.push_back({top, saving ? 168.0f : 185.0f, 150, 245, 184, 1});                          // No: B
            // (the save's «No» was measured at 170 to 223 of these pixels: from 168 it takes the whole word)
        }
    }
    {
        std::lock_guard lock(menu_input_mutex);
        button_zones.swap(zones);
    }
    creation_plates.store(creating && plates_on_top, std::memory_order_relaxed);
    if (editing) {
        std::lock_guard lock(user_mutex);
        user_blocks.clear();
        for (const auto& [key, b] : edit_blocks) user_blocks.push_back(b);
        // (171, a measure: Zax marked the quest board's «Aceptar» and «Atrás» as pieces he cannot move) what the placing
        // screen is offered, said when it changes: each block's key and where its frame is
        // (0.0.4, a player's log: a line a frame while a block was dragged) said when the blocks offered change, not
        // when one of them moves
        static std::string offered;
        std::vector<const UserBlock*> sorted;
        for (const UserBlock& b : user_blocks) sorted.push_back(&b);
        std::sort(sorted.begin(), sorted.end(), [](const UserBlock* a, const UserBlock* b) { return a->key < b->key; });
        std::string now_offered, now_keys;
        for (const UserBlock* b : sorted) {
            now_offered += fmt::format(" {:08X}@{:.0f},{:.0f}-{:.0f},{:.0f}", b->key, b->left, b->top, b->right, b->bottom);
            now_keys += fmt::format(" {:08X}", b->key);
        }
        if (now_keys != offered) {
            offered = now_keys;
            line += (line.empty() ? "" : "; ") + ("one screen: the placing screen's blocks:" + now_offered);
        }
    }
    // the panes hidden before: shown again once their group is no longer on the top screen (forgotten if it is gone)
    for (auto it = hidden.begin(); it != hidden.end();) {
        Hidden& h = it->second;
        if (h.seen && h.kept) {
            h.seen = h.kept = false;
            ++it;
            continue;
        }
        if (h.seen) ShowAgain(ctx, it->first, h);
        it = hidden.erase(it);
    }
    if (line.empty() && !cut_line.empty()) line = std::move(cut_line), cut_line.clear();
    if (!unmoved_line.empty()) line += (line.empty() ? "" : "; ") + unmoved_line, unmoved_line.clear();
    return line;
}

void ObjectScissor(RCtx* ctx, u32 object, u32 draw, u32 screen) {
    const auto cut = screen == 0 ? cuts.find(object) : cuts.end();
    Cut(ctx, draw, cut != cuts.end(), cut != cuts.end() ? cut->second : CutMove{});
}

bool MapOrtho(RCtx* ctx,u32 draw,float (&matrix)[16]) {
    u32 base=rd32(ctx,draw+CDRAW_VIEWPORT);
    if (swap.ours && swap.draw==draw && base==swap.ours) base=swap.game;
    const u32 shader=rd32(ctx,draw+CDRAW_SHADER);
    const u32 desc=shader?rd32(ctx,shader+SHADER_VIEWPORT_LAYOUT):0;
    if (!base || !desc || (rd32(ctx,desc+0x14)&0xffff)<PROJ+16) return false;
    for(u32 i=0;i<16;i++) matrix[i]=F(ctx,base+4*(PROJ+i));
    return true;
}

void ObjectConstants(RCtx* ctx, u32 object, u32 draw, u32 constants, u32 screen, float hud_x, float hud_y, float hud_scale,float map_width,
                     bool hud_part) {
    (void)constants;
    const u32 block = rd32(ctx, draw + CDRAW_VIEWPORT);
    const auto it = screen == 0 ? moves.find(object) : moves.end();
    const float shrink = screen == 0 && !hud_part ? menu_shrink.load(std::memory_order_relaxed) : 1.0f;
    if (it == moves.end() && hud_x == 0 && hud_y == 0 && hud_scale == 1 && shrink >= 1.0f) {
        if (swap.ours != 0 && swap.draw == draw && block == swap.ours) {  // the pass's own constants again
            wr32(ctx, draw + CDRAW_VIEWPORT, swap.game);
            wr32(ctx, draw + CDRAW_DIRTY, rd32(ctx, draw + CDRAW_DIRTY) | 1);
        }
        return;
    }
    const u32 game = swap.draw == draw && swap.ours != 0 && block == swap.ours ? swap.game : block;
    const u32 shader = rd32(ctx, draw + CDRAW_SHADER);
    const u32 layout = shader ? rd32(ctx, shader + SHADER_VIEWPORT_LAYOUT) : 0;
    const u32 size = layout ? ((rd32(ctx, layout + 0x14) & 0xFFFF) * 4 + 15) & ~15u : 0;
    u32 at = rd32(ctx, draw + CDRAW_ROOM);
    u32 end = rd32(ctx, draw + CDRAW_ROOM_END);
    Move m = it == moves.end() ? Move{1.0f, 0.0f, 0.0f} : it->second;
    if (right_edge.count(object) != 0) {  // (132: a margin in from the edges, TownDx)
        // (0.0.7a) a narrower screen: as on Zax's phone, made smaller (menu_shrink); a wider one: at its own edge
        m.tx += TownDx(shrink < 1.0f ? kBaseRows : picture_rows.load(std::memory_order_relaxed));
        m.ty += kTownMarginY;
    }
    m.scale *= hud_scale;
    m.tx = m.tx * hud_scale + hud_x;
    m.ty = m.ty * hud_scale + hud_y;
    if (shrink < 1.0f) m.scale *= shrink, m.tx *= shrink, m.ty *= shrink;  // (menu_shrink)
    const auto words_xor = [&](u32 from) {
        u32 x = 0;
        for (u32 i = 0; i < size; i += 4) x ^= rd32(ctx, from + i) * (i + 1);
        return x;
    };
    // a copy made this frame for the same pass constants and the same move: shared (it lies below the room's next
    // free byte, in the same room, and nothing wrote over it)
    for (const Copy& c : copies) {
        if (c.draw == draw && c.game == game && c.end == end && c.scale == m.scale && c.tx == m.tx && c.ty == m.ty && c.map_width==map_width &&
            c.at + size <= at && size >= (PROJ + 16) * 4 && size <= 0x400 && words_xor(c.at) == c.check) {
            wr32(ctx, draw + CDRAW_VIEWPORT, c.at);
            wr32(ctx, draw + CDRAW_DIRTY, rd32(ctx, draw + CDRAW_DIRTY) | 1);
            swap = Swap{draw, game, c.at};
            return;
        }
    }
    // (only where the library knows the function's address: a library of another version made before the port listed
    // it has none, and USA v1.3.0's would be another function there)
    const auto& table = GameAddressTable();
    const bool room_more_known =
        table.empty() || std::binary_search(table.begin(), table.end(),
                                            std::make_pair(FN_ROOM_MORE.Usa(), GameAddress(FN_ROOM_MORE.Usa())));
    if (room_more_known && game != 0 && size >= (PROJ + 16) * 4 && size <= 0x400 && at + size > end) {
        // the room is full: a new one, as the game takes one for its own constants (the copies of this frame in the
        // full room stay where they are; this room's are made anew)
        CallGame(ctx, FN_ROOM_MORE, draw, size);
        at = rd32(ctx, draw + CDRAW_ROOM);
        end = rd32(ctx, draw + CDRAW_ROOM_END);
        static bool refill_logged = false;
        if (!refill_logged) {
            refill_logged = true;
            unmoved_line = fmt::format("one screen: the draw's constant room was full: a new one from the game's "
                                       "allocator, {:08X}..{:08X}", at, end);
        }
    }
    if (game == 0 || size < (PROJ + 16) * 4 || size > 0x400 || at == 0 || at + size > end) {
        // (no room: drawn where the game puts it this frame; the log says so for the first few groups)
        if (unmoved.size() < 8 && unmoved.insert(rd32(ctx, object)).second) {
            unmoved_line = fmt::format("one screen: group {:08X} drawn unmoved (constants {:08X}, size {:#x}, room "
                                       "{:08X}..{:08X})", rd32(ctx, object), game, size, at, end);
        }
        return;
    }
    wr32(ctx, draw + CDRAW_ROOM, at + size);
    for (u32 i = 0; i < size; i += 4) wr32(ctx, at + i, rd32(ctx, game + i));
    // pixels p of the top screen go to scale * (p - centre) + centre + (tx, ty): the projection's two rows scaled,
    // then moved (its x row is the screen's height, up; its y row the screen's width, to the left)
    const float m00 = F(ctx, game + 4 * (PROJ + 0)), m11 = F(ctx, game + 4 * (PROJ + 5));
    for (u32 column = 0; column < 4; ++column) {
        for (u32 row = 0; row < 2; ++row) {
            const u32 a = at + 4 * (PROJ + 4 * column + row);
            float value=F(ctx,a)*m.scale;
            if (map_width>0) {
                // Add the screen-space pixel offset times clip.w to each column. This also
                // works for a non-identity camera and never disturbs the depth/w rows.
                float w=F(ctx,game+4*(PROJ+4*column+3));
                value-=w*(row==0?2*m.ty/240.f:2*m.tx/map_width);
            }
            WF(ctx,a,value);
        }
    }
    if (map_width<=0) {
        WF(ctx, at + 4 * (PROJ + 12), F(ctx, at + 4 * (PROJ + 12)) - m.ty * m00);
        WF(ctx, at + 4 * (PROJ + 13), F(ctx, at + 4 * (PROJ + 13)) - m.tx * m11);
    }
    wr32(ctx, draw + CDRAW_VIEWPORT, at);
    wr32(ctx, draw + CDRAW_DIRTY, rd32(ctx, draw + CDRAW_DIRTY) | 1);
    swap = Swap{draw, game, at};
    if (copies.size() < 64) copies.push_back(Copy{draw, game, end, m.scale, m.tx, m.ty, map_width, at, words_xor(at)});
}

}  // namespace Port::OneScreen
