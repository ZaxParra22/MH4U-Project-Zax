// (0.4.57, Project Zax) The weapon tree where the game has its forge list: the mod's Smithy tree
// (its core/interface/weapon_tree/weapon_tree.c, GPL-3.0, used with its authors' consent: see
// used with their consent) carried to the port's own code, without the mod in the game and so without recompiling
// anything. Zax (25-11-2026): the tree is not a button of the app: it comes up when a weapon class is chosen at the
// Smithy, as in the mod.
//
// How the mod does it, and how the port does the same without changing the game's code:
//   - the Smithy (cLbMain's facility 4, FUN_009ad564 in USA v1.3.0) keeps its state at cLbMain + 0xb708 and switches on
//     its first byte; state 7 is never set by the game and its case is the switch's end. The mod points that case at its
//     own update. The port has no word to point: the Smithy's update begins by asking PanelManager::isTapped(8), which
//     is one of the port's hook points since 1.0 (config/hooks.txt), so that call, seen with its return address
//     (FUN_009ad564 + 0x3c), is "the Smithy's update is running, before its switch": Prologue runs there what the mod
//     runs in state 7, and the game's switch then does nothing;
//   - the mod's entry replaces the branch to the forge's own entry after A on a weapon class (state 2: the state byte
//     is 4 by then, the class at + 7), builds the tree and sets state 7; the forge's entry runs on. The port sees it at
//     the next update: the state was 2 at the last one, is 4 now with its sub-state 0 and the menu's row 0 (Forge
//     Weapons, + 0x24), so the forge's entry has just run and state 4 has not: state 7 from there, as the mod's;
//   - what state 7 does is the mod's, call by call (tree_show, keys, row_fill, show_stats, status_frame, model_frame,
//     list_help, next_view, stats_page, tree_close): the game's own stats panel and materials box show the weapon under
//     the tree's cursor, through row 0 of the forge's list;
//   - (0.4.57c) Forge Armor (the menu's line 1, the same list, state 4, with an armour part's type at + 7): the armour
//     tree, which the mod has not (Zax, 25-11-2026: «árbol de armadura… créalos con lo aprendido»): each look's pieces
//     on one line (TreeRead's armour, zax_mod_port.h), the game's armour panel and materials for the piece under the
//     cursor, its own try-on (the piece on the model, its camera's armour kind);
//   - (0.4.57c) Upgrade (state 8): the mod's from_box replaces the call that lists a box weapon's upgrades (A on it in
//     the box, sub-state 0) by the tree on that copy. The port sees the list just opened (sub-state 2 after 0, the game
//     having hidden the box and bound the panels, as the mod's path on does) and goes to state 7 on it, under the mod's
//     conditions (Upgrade's mode 1, not a bowgun, not customized, with weapons to upgrade into); its upgrades take that
//     copy, and leaving goes back to the box as the game's list does (the mod's tree_close).
//   - (0.4.57d) Zax (26-11-2026: «añade lo que falta»): Forge Palico Gear (the menu's line 3: state 9, the game's own
//     list in pages) on a tree of its own over that list, each rarity's pieces on lines of seven (as the armour's
//     single pieces): the tree's cursor moves the game's own list (its page and row, as its keys would: its panels and
//     materials box follow), and buying is the game's own: its list takes A on that row (the port's press, as the fast
//     talk's B), asks its own question and makes the piece; the tree comes back when the list is the list again;
//   - (0.4.57d) Hone (the menu's line 5: state 10): as the mod's from_box for Upgrade, the tree on the weapon chosen in
//     the box (sub-state 8 after 0: the game has taken the box away), the weapons that can be honed marked; A on it
//     goes on to the game's own choices of honing, B back to the box as Hone's own way back (0x009e5598);
//   - (0.4.57d) the menu's line of layered gear (the mod's layered_equipment.py: a line after the last of the
//     Smithy's three menus, «Equipo superpuesto»): the menus' tables in memory (their count, the line's message: ItemBox's
//     «Cambiar aspecto» until ours is drawn) while the app wants it; the line's own text, the cursor's copy of it and its
//     help through the text renderer's string slot and a message of that slot alone (the mod's name_line), the menu's
//     turns with the cursor on the line being the port's (the game would put another line's help there: its state 3,
//     which it never sets, for that update); chosen, the port's own layered gear opens (ZaxPanel) with the
//     Smithy waiting in state 3, and comes back to its menu as it was when the app's screen closes. Never with the mod
//     in the game: its own line is there.
// The tree itself (which weapons, where, the cursor's moves) is the app's (ZaxTreeModel, the mod's placing), which
// draws it where the game has its list (ZaxTreeScreen): the engine tells it the keys the Smithy read (Keys) and is told
// the weapon under the cursor (Show). Buying is the port's (TreeForge, TreeUpgrade: the game's calls one by one); the
// game's own question, the smith's scene and "Equip now?" are a later part.
//
// Included in hooks.cpp's private namespace, after zax_mod_port.h. USA v1.3.0's addresses, from the mod's own (the
// European update's) by its version map, each in config/port_addresses.txt.
namespace SmithyTree {

GameAddr UPDATE{0x009ad564};         // the Smithy's update (cLbMain, facility 4)
constexpr u32 TAPPED_RETURN = 0x3c;  // where its call of PanelManager::isTapped(8) returns
GameAddr LOBBY_MAIN{0x00edbe90};     // cLbMain*: the towns' controller (the mod's preview_mode)
GameAddr FN_PRESSED{0x009ac36c};     // (obj, buttons): pressed this frame, as the facility's menus read them
GameAddr FN_DIRS{0x009b37f8};        // (obj): the directions pressed or repeating
GameAddr FN_FORGE_HIDE{0x00a1c608};  // (obj): the forge's own panels off
GameAddr FN_ROW_SHOW{0x00a38450};    // (obj, st): the list's row into the status view
GameAddr FN_STATUS_DRAW{0x009f9588}; // (obj, view, 1, 1): the panels, the materials, the page
GameAddr FN_PANELS_HIDE{0x00283290};
GameAddr FN_GROUP_SHOW{0x00ae538c};  // (group, shown)
GameAddr MATERIAL_GROUPS{0x0108a800};  // u32[10]: the materials box's groups
GameAddr FN_MONEY_WRITE{0x00a52828}, FN_MONEY_SHOW{0x00a5d3ec};
GameAddr FN_HELP{0x00298560};        // (1, lobby message file, message): the help line
GameAddr FN_MENU_CLOSE{0x009e6bac}, FN_ANIM_END{0x002ed784};
GameAddr GUI_ANIM{0x0108b40c};       // the lobby GUI's animation the forge's entry starts
GameAddr FN_FRAME_CLOSE{0x0059f658}, FN_VIEWPORT_CLOSE{0x00c00e78};
GameAddr CAMERA_CONTROL{0x0105729c};
GameAddr FN_MODEL_INPUT{0x00a27278}, FN_MODEL_CAMERA{0x009fc714}, FN_MODEL_READY{0x00a64e64};
GameAddr FN_WEAPON_LOOK{0x002f9894}, FN_MODEL_OPEN{0x009edcb4}, FN_GEAR_ARMOR{0x002f1000};
GameAddr FN_VIEW_KIND{0x00a14070};   // (obj, view, kind)
GameAddr FN_WINDOW_INPUT{0x00aa642c}, FN_PAGER_STEP{0x005ed64c}, FN_PAGER_LEFT{0x0026f3f4}, FN_PAGER_RIGHT{0x00271334};
GameAddr FN_NEW_CLEAR{0x00c235b4};   // (save, type, id, 2): the save's "new" mark off
GameAddr FN_STATUS_RESET{0x009ff298};  // (obj, st, 1): the status view as the forge's entry sets it
GameAddr FN_PANELS_RELEASE{0x0027ff58}, FN_BOX_MENU{0x00aa1b0c};  // the stats panels let go; (obj, menu): the box again

constexpr u32 FACILITY = 0x9788, FACILITY_SMITHY = 4;
constexpr u32 ST = 0xb708;                    // the Smithy's state block
constexpr u32 ST_SUB = 1, ST_X = 5, ST_TYPE = 7, ST_WORN_SHOWN = 8, ST_ROW = 0x10, ST_PAGE_ROWS = 0x1c, ST_MENU_ROW = 0x24;
constexpr u32 ST_VIEW = 0x1bc, ST_LIST = 0x434, ST_OWN_RECIPE = ST_LIST + 0x14;  // (rows 1 and 2: unused with one row)
constexpr u32 STATE_MENU = 2, STATE_LIST = 4, STATE_TREE = 7, STATE_UPGRADE = 8;
constexpr u32 ST_SUB_FLAG = 2, ST_MODE = 4, MODE_UPGRADE = 1, UPGRADE_BOX = 0, UPGRADE_LIST = 2;
constexpr u32 OBJ_BOX_SLOT = 0xbc78, OBJ_BOX_MENU = 0xd3f4, VIEW_COMPARE = 2;
constexpr u32 LIGHT_BOWGUN = 11, HEAVY_BOWGUN = 12;
constexpr u32 OBJ_PREVIEW = 0x6c, OBJ_FRAME = 0x104e8, OBJ_TAB_KINDS = 0xb891, OBJ_TAB = 0xb8a0, OBJ_TAB_COUNT = 0xb8aa;
constexpr u32 OBJ_PAGER = 0xb8cc, OBJ_PAGE = 0xb8d0, OBJ_PAGES = 0xb8d2, OBJ_HUNTER = SMITHY_HUNTER, OBJ_MODEL = 0xb964;
constexpr u32 OBJ_LOOK_A = 0xc120, OBJ_LOOK_B = 0xc1c8;
constexpr u32 GEAR_LOOK = 0x31;
constexpr u32 VIEW_MODEL = 3, VIEW_DETAIL = 4, MODEL_ARMOR = 1, MODEL_WEAPON = 2;
constexpr u32 MENU_WEAPONS = 0, MENU_ARMOR = 1;   // the Smithy's menu: its line chosen (Forge Weapons, Forge Armor)
constexpr u32 PAD_HELD = 0x340;
constexpr u32 BUTTON_A = 0x10, BUTTON_B = 0x20, BUTTON_X = 0x4000, BUTTON_L = 0x100, BUTTON_R = 0x200;
constexpr u32 DIR_UP = 1, DIR_DOWN = 2, DIR_LEFT = 4, DIR_RIGHT = 8;
constexpr u32 SOUND_CANCEL = 2, SOUND_CURSOR = 4, SOUND_VIEW = 6, SOUND_STATS_PAGE = 0x1b;
constexpr u32 FILE_SMITHY = 6;
// the game's own help lines of the forge (payable; no materials; no money; neither; the box full) and of Upgrade
// (payable; the copy has decorations; no materials; no money; neither): the mod's CAPS_SOURCES
constexpr u32 HELP_FORGE[5] = {0x29, 0x4c, 0x4d, 0x4e, 0x4f}, HELP_UPGRADE[5] = {0x2f, 0x5e, 0x55, 0x56, 0x57};
constexpr u32 HOLD[2][2] = {{60, 2}, {150, 5}};  // up or down held: from [0] frames on, [1] rows a step (curated)
constexpr int CLOSED = 0, BUILT = 1, OPEN = 2;
constexpr int WAY_FORGE = 0, WAY_UPGRADE = 1;
constexpr u64 APP_SILENT_FRAMES = 240;        // the app has not asked for this many updates: the tree is put away
constexpr u32 STATE_ENTRY = 0, STATE_CHOOSE = 1, STATE_OURS = 3, STATE_PALICO = 9, STATE_HONE = 10;
constexpr u32 MENU_PALICO = 3;                 // the menu's line chosen: Forge Palico Gear
constexpr u32 HONE_BOX = 0, HONE_CHOSEN = 8;   // Hone's sub-states: its box; a weapon that can be honed chosen there
constexpr int MODE_HUNTER = 0, MODE_PALICO = 1, MODE_HONE = 2;
constexpr u32 HELP_HONE = 71, HELP_NO_HONE = 96;   // E_makeshop: «Selecciona el equipamiento…», «No puedes perfeccionar…»

// (0.4.57d) The palico's list (state 9, FUN_00a1a42c): pages of 8 rows (+ 0x10 the row, + 0x16 the page, + 0x18 the
// pages, + 0x1c the page's rows), a row of 20 bytes at + 0x434 (its kind: 0 armour, 1 helm, 2 weapon; + 2 what is
// missing, 0 when it can be made; + 4 its id; + 8 its price; + 0xc its recipe, its materials at + 4), made by
// FUN_00a7fbdc(obj, st, page). A row chosen, as the list's own moves (0x00a1a900): + 0x1f4 its materials, + 0x1cc 4, and
// FUN_00a8a79c(obj, kind, id) its panels. Records (the mod's core/equipment/tables/records.py): a weapon 20 bytes, its
// rarity as shown at + 0x0e; armour and helms 16 bytes, at + 0x0a. Names: the common message files 64 + kind, by id.
GameAddr FN_PALICO_LIST{0x00a7fbdc}, FN_PALICO_PANEL{0x00a8a79c};
GameAddr PALICO_ARMOR{0x00f59a00}, PALICO_HELMS{0x00f5a4e0}, PALICO_WEAPONS{0x00f58c04};
constexpr u32 ST_PAGE = 0x16, ST_PAGES = 0x18, ST_ROW_WAIT = 0x1cc, ST_MATERIALS = 0x1f4;
constexpr u32 ROW_SIZE = 20, ROW_MISSING = 2, ROW_ID = 4, ROW_PRICE = 8, ROW_RECIPE = 0xc, PAGE_ROWS = 8, MOST_PAGES = 64;
constexpr u32 PALICO_NAMES = 64, PALICO_TYPE = 30, PALICO_KINDS = 3, MOST_PALICO = 1024;

// (0.4.57d) The menu's line of layered gear. The facility menu (cLbMain + 0x98d0, drawn by FUN_00a528a8 from
// per-menu tables, the mod's layered_equipment.py): + 0x0c its text panes' refs (a group and a pane each, 8 bytes),
// + 0x1ac the menu drawn. The Smithy's cursor (+ 0x20, FUN_009bc91c / FUN_009bc97c): + 0x21 its row, + 0x23 its rows,
// + 0x24 the line under it, + 0x34 the lines that may not be chosen.
GameAddr MENU_COUNTS{0x00e045a0};    // u8 per facility menu (18): the lines it draws
GameAddr MENU_LINES{0x00df2814};     // 7 x (u16 file, u16 message) per menu: the lines' texts (files 0 and 3: common)
GameAddr LINE_PANES{0x00e045e6};     // u8 per line (7: the cursor's copy of its line): its first text pane's ref
GameAddr DESCRIPTIONS{0x00edbd2c};   // u16 per line of the Smithy's menus: its help line (E_makeshop)
GameAddr TEXT_RENDERER{0x0109a220};  // the text renderer: + 0x2c + 4 x slot a string slot's text, + 0x4c its length
GameAddr FN_TEXT_LOBBY{0x005a8804};  // (ref, lobby file, message): a text pane shows a lobby message
GameAddr FN_TEXT_SLOT{0x005a9980};   // (slot, text, length): the slot keeps the text's address
GameAddr FN_TEXT_SHOW{0x00ae75c4};   // (a text pane's data, shown)
GameAddr FN_MENU_SET{0x00a1ea54};    // (obj, menu, row, bright lines): as the Smithy's state 1 sets its menu each update
GameAddr FN_CURSOR{0x009bc97c};      // (obj, cursor, 0): 1 A on a line that may be chosen, 2 B, else 0 (its moves done)
GameAddr FN_MENU_WAITS{0x00291554};  // (0x44d): the Smithy's state 1 does nothing while it is not 0
GameAddr FN_KEY_BAR{0x00aa6ae8};     // (obj, kind): the facility's key bar
constexpr u32 OBJ_MENU = 0x98d0, MENU_REFS = 0x0c, MENU_DRAWN = 0x1ac, COPY_LINE = 7, MENU_WAIT = 0x44d;
constexpr u32 ST_CURSOR = 0x20, ST_CURSOR_ROW = 0x21, ST_CURSOR_ROWS = 0x23, ST_CURSOR_MASK = 0x34;
constexpr u32 LINE_MENUS[3] = {17, 1, 2}, LINE_OWN[3] = {6, 5, 4};   // the Smithy's menus, and the line each gets
constexpr u32 FILE_LOBBY = 0, SLOT_ALONE = 46;      // Lobby's message 46: the string slot 0 alone (every language)
constexpr u32 FILE_ITEM_BOX = 22, CHANGE_LOOK = 6;  // ItemBox's «Cambiar aspecto»: the line before ours is drawn on it
constexpr u32 SLOT_TEXT = 0x2c, SLOT_LENGTH = 0x4c;
constexpr u64 LINE_SILENT_FRAMES = 240;
// The mod's own words of the line (its layered_looks.json, «entry» and «entry_help»), by the game's language
// (0x0105722c: jpn, eng, fre, spa, ger, ita; Japanese has none of the mod's, and the port's is Spanish)
// (0.4.60, Zax: «que diga superpuesta») the port's Spanish: «Armadura superpuesta», as its button and its panel
constexpr const char16_t* LINE_LABEL[6] = {u"Armadura superpuesta", u"Layered Gear", u"Équipement spécial",
                                           u"Armadura superpuesta", u"Dekorausrüstung", u"Stile equipaggiamento"};
constexpr const char16_t* LINE_HELP[6] = {
    u"Cambia el aspecto de tu\narmadura y de tus armas.", u"Change how your armor and\nweapons look, piece by piece.",
    u"Changez l'apparence de votre\narmure et de vos armes.", u"Cambia el aspecto de tu\narmadura y de tus armas.",
    u"Ändere das Aussehen deiner\nRüstung und Waffen.", u"Cambia l'aspetto della tua\narmatura e delle tue armi."};

// ── the emulation thread's own ───────────────────────────────────────────────────────────────�
int open = CLOSED;
u32 type = 0, cursor = 0, held = 0, last_state = 0xff, last_sub = 0xff;
u32 fixed = NO_SLOT;        // entered from Upgrade: the box slot chosen there (its upgrades take it; leaving goes back there)
std::atomic<int> seen{0};   // frames left of "the Smithy's update ran a moment ago" (the app readies its pieces by it)
int way = WAY_FORGE;
u64 updates = 0, app_asked_at = 0;  // the update at which the app last asked
int mode = MODE_HUNTER;     // (0.4.57d) the tree's: a hunter's class, the palico's list, or Hone's weapon
u32 tried = 0;              // (0.4.58) the armour piece the try-on model was last given
struct PalicoPiece {
    u32 page, row, id;
};
std::vector<PalicoPiece> palico;   // the palico's list as its pages hold it (the kind shown), while the tree is up
u32 palico_kind = 0;
u32 palico_back = 0;        // the piece the game's own question is about (0: none): the tree again after it
bool line_tables = false;   // the menus' tables carry the line now
bool line_pass = false;     // this update's state 3 is the line's turn of the menu (state 1 again at the next)
bool line_screen = false;   // the Smithy waits in state 3 for the app's layered gear
u64 line_heard = 0;         // the update at which the app last asked about the line

// ── shared with the app's thread (lock) ──────────────────────────────────────────────────────────�
std::mutex lock;
bool wanted = false;        // the app's switch is on and its screen is there to draw the tree
int shared_open = CLOSED, shared_type = 0, shared_serial = 0;
std::string keys;           // the keys read since the app last asked: a letter and a digit each
bool modal = false;         // the app has a window of its own open: every key is its
struct Order {
    int serial = 0, kind = 0, id = 0, way = 0, sound = 0;   // kind 1 show, 2 close, 3 seen, 4 sound
};
std::vector<Order> orders;
bool app_asked = false;     // the app asked since the last update (its screen is alive)
// (0.4.57d) the line of layered gear: the app wants it (its layered gear on); it asked since the last update; it closed
// the screen the line opened; the Smithy waits for that screen; the line is in the menus' tables
bool line_wanted = false, line_app = false, line_closed = false, line_asked = false, line_shown = false;

void Play(RCtx* ctx, u32 sound) {
    if (const u32 manager = rd32(ctx, SOUND_MANAGER); manager != 0) CallGame(ctx, FN_PLAY_SOUND, {manager, sound});
}

void Publish() {
    std::lock_guard guard(lock);
    shared_open = open;
    shared_type = static_cast<int>(type);
}

u32 TabKind(RCtx* ctx, u32 obj) {
    return rd8(ctx, obj + OBJ_TAB_KINDS + static_cast<u32>(static_cast<s16>(rd16(ctx, obj + OBJ_TAB))));
}

/// The box slot `id` is upgraded from: a copy of a weapon that upgrades into it, not customized; the one worn first.
u32 CopyOf(RCtx* ctx, const TreeClass& c, u32 id) {
    u32 found = NO_SLOT;
    for (u32 slot = 0, slots = c.BoxSlots(); slot < slots; ++slot) {
        const u32 ref = c.BoxRef(slot), parent = rd16(ctx, ref + REF_ID);
        if (rd8(ctx, ref) != c.type || parent == 0 || parent >= c.count || !c.Real(parent)) continue;
        if (CallGame(ctx, FN_CUSTOMIZED, {c.equipment, ref}) != 0) continue;
        const std::vector<u32> children = c.Children(parent);
        if (std::find(children.begin(), children.end(), id) == children.end()) continue;
        if (CallGame(ctx, FN_SLOT_WORN, {c.save, c.data, slot}) != 0) return slot;
        if (found == NO_SLOT) found = slot;
    }
    return found;
}

/// The mod's row_fill: the forge list's row 0 (what FN_ROW_SHOW shows) with the cursor's weapon as `way` gets it: its
/// create recipe, else the upgrade record's materials, copied to a recipe of our own (in the list's unused rows). The
/// row's bits say what is missing, as the game's.
void RowFill(RCtx* ctx, u32 obj, u32 st) {
    TreeClass c{};
    if (!TreeClassOf(ctx, static_cast<int>(type), &c) || cursor == 0 || cursor >= c.count) return;
    u32 flags = 0, price = 0, recipe = 0;
    int index = way == WAY_UPGRADE || mode == MODE_HONE ? -1 : c.Recipe(cursor, &recipe);
    if (mode == MODE_HONE) {   // (0.4.57d) the weapon itself: what honing it takes is the game's choices' after
        recipe = st + ST_OWN_RECIPE;
        for (u32 i = 0; i < 24; i += 2) wr16(ctx, recipe + i, 0);
    } else if (index >= 0) {
        flags = CallGame(ctx, FN_RECIPE_STATE, {obj, c.type, static_cast<u32>(index), 0});
        if (flags & RECIPE_HIDDEN) flags = (flags & ~RECIPE_HIDDEN) | RECIPE_NO_MATERIALS;
        price = CallGame(ctx, FN_FORGE_PRICE, {c.equipment, c.type, cursor});
    } else {
        price = c.Price(cursor);
        recipe = st + ST_OWN_RECIPE;
        for (u32 i = 0; i < 24; i += 2) wr16(ctx, recipe + i, 0);
        u32 materials = 0;
        const u32 record = c.Upgrade(cursor, &materials);
        bool have = record != 0;
        for (u32 i = 0; record != 0 && i < materials; ++i) {
            const u32 item = rd16(ctx, record + 4 * i), need = rd16(ctx, record + 4 * i + 2);
            wr16(ctx, recipe + RECIPE_MATERIALS + 4 * i, static_cast<u16>(item));
            wr16(ctx, recipe + RECIPE_MATERIALS + 4 * i + 2, static_cast<u16>(need));
            if (item != 0 && CallGame(ctx, FN_ITEM_COUNT, {c.save, item}) < need) have = false;
        }
        if (!have || CopyOf(ctx, c, cursor) == NO_SLOT) flags |= RECIPE_NO_MATERIALS;
        if (rd32(ctx, c.save + SAVE_MONEY) < price) flags |= RECIPE_NO_MONEY;
    }
    const u32 row = st + ST_LIST;
    wr8(ctx, row, static_cast<u8>(c.type));
    wr8(ctx, row + 1, 0);
    wr16(ctx, row + 2, static_cast<u16>(flags));
    wr16(ctx, row + 4, static_cast<u16>(cursor));
    wr16(ctx, row + 6, 0);
    wr32(ctx, row + 8, price);
    wr32(ctx, row + 0xc, recipe);
    wr16(ctx, st + ST_ROW, 0);
    wr16(ctx, st + ST_PAGE_ROWS, 1);
}

/// The mod's show_stats: the row, the view the player chose kept, and the game's own show of it.
void ShowStats(RCtx* ctx, u32 obj, u32 st) {
    RowFill(ctx, obj, st);
    wr8(ctx, st + ST_VIEW, static_cast<u8>(TabKind(ctx, obj)));
    CallGame(ctx, FN_ROW_SHOW, {obj, st});
}

void PreviewClose(RCtx* ctx, u32 obj) {
    CallGame(ctx, FN_FRAME_CLOSE, {obj + OBJ_FRAME});
    wr8(ctx, obj + OBJ_PREVIEW, 0);
    CallGame(ctx, FN_VIEWPORT_CLOSE, {rd32(ctx, CAMERA_CONTROL)});
}

/// (0.4.57d) The port's press of the GUI's buttons `bits` this frame (as the fast talk's B, FastTalkPad): what the
/// facility's menus read after it is that press too.
void Press(RCtx* ctx, u32 bits) {
    const u32 pad = rd32(ctx, PAD_CONTROL);
    if (HeapPointer(pad)) wr32(ctx, pad + PAD_GUI_PRESSED, rd32(ctx, pad + PAD_GUI_PRESSED) | bits);
}

/// The app's tree from `text` (TreeRead's lines, or the palico's), of the app's type `t` and the tree's mode `m`: built,
/// for state 7 to open.
bool Built(std::string text, u32 t, int m) {
    {
        std::lock_guard guard(tree_lock);
        tree_text = std::move(text);
    }
    type = t;
    mode = m;
    cursor = 0;
    tried = 0;
    way = WAY_FORGE;
    held = 0;
    open = BUILT;
    app_asked_at = updates;
    std::lock_guard guard(lock);
    ++shared_serial;
    shared_open = open;
    shared_type = static_cast<int>(type);
    keys.clear();
    orders.clear();
    modal = false;
    app_asked = false;
    return true;
}

// ── (0.4.57d) the palico's list ─────────────────────────────────────────────────────────────────────────────────
/// A palico piece's rarity as the tree's lines give a hunter's (0 for rarity 1: its record's is the rarity shown).
u32 PalicoRarity(RCtx* ctx, u32 kind, u32 id) {
    if (id >= MOST_PALICO) return 0;
    const u32 at = kind == 2 ? static_cast<u32>(PALICO_WEAPONS) + id * 20 + 0x0e
                             : static_cast<u32>(kind == 1 ? PALICO_HELMS : PALICO_ARMOR) + id * 16 + 0x0a;
    const u32 shown = P().GuestMapped(at, 1) ? rd8(ctx, at) : 1;
    return shown >= 1 && shown <= 10 ? shown - 1 : 0;
}

/// The tree's lines of the palico's pieces of `kind`: the game's own list, page by page (each made as its keys would
/// make it, the page shown made again after). Empty: nothing listed.
std::string PalicoRead(RCtx* ctx, u32 obj, u32 st, u32 kind) {
    palico.clear();
    const u32 save = rd32(ctx, ITEM_BOX_OWNER);
    const int pages = static_cast<s16>(rd16(ctx, st + ST_PAGES)), shown = static_cast<s16>(rd16(ctx, st + ST_PAGE));
    const u32 row_shown = rd16(ctx, st + ST_ROW);
    if (!HeapPointer(save) || pages <= 0 || pages > static_cast<int>(MOST_PAGES) || shown < 0 || shown >= pages ||
        kind >= PALICO_KINDS)
        return {};
    auto clean = [](std::string text) {
        for (char& ch : text) if (ch == '\t' || ch == '\n') ch = ' ';
        return text;
    };
    std::string lines, links;
    u32 most = 0;
    for (int page = 0; page < pages; ++page) {
        CallGame(ctx, FN_PALICO_LIST, {obj, st, static_cast<u32>(page)});
        const u32 rows = std::min<u32>(rd16(ctx, st + ST_PAGE_ROWS), PAGE_ROWS);
        for (u32 r = 0; r < rows; ++r) {
            const u32 row = st + ST_LIST + r * ROW_SIZE, id = rd16(ctx, row + ROW_ID);
            if (rd8(ctx, row) != kind || id == 0 || id >= MOST_PALICO) continue;
            if (std::any_of(palico.begin(), palico.end(), [id](const PalicoPiece& p) { return p.id == id; })) continue;
            const u32 missing = rd16(ctx, row + ROW_MISSING), price = rd32(ctx, row + ROW_PRICE), recipe = rd32(ctx, row + ROW_RECIPE);
            palico.push_back({static_cast<u32>(page), r, id});
            most = std::max(most, id);
            // as TreeRead's: id rarity attack affinity element value status value slots price flags owned upgradable
            // forge_price recipe_state, then the name (flags 4: listed by the forge; its state the row's own)
            lines += "W " + std::to_string(id) + " " + std::to_string(PalicoRarity(ctx, kind, id)) + " 0 0 0 0 0 0 0 " +
                     std::to_string(price) + " 4 0 0 " + std::to_string(price) + " " + std::to_string(missing) + "\t" +
                     clean(GameMessage(ctx, PALICO_NAMES + kind, id)) + "\n";
            if (recipe != 0 && P().GuestMapped(recipe, RECIPE_MATERIALS + 16)) {
                std::string line;
                for (u32 i = 0; i < 4; ++i) {
                    const u32 item = rd16(ctx, recipe + RECIPE_MATERIALS + 4 * i);
                    const int n = static_cast<s16>(rd16(ctx, recipe + RECIPE_MATERIALS + 4 * i + 2));
                    if (item != 0 && item < ITEM_COUNT && n > 0 && n < 100) line += " " + std::to_string(item) + " " + std::to_string(n);
                }
                if (!line.empty()) links += "C " + std::to_string(id) + line + "\n";
            }
        }
    }
    CallGame(ctx, FN_PALICO_LIST, {obj, st, static_cast<u32>(shown)});
    wr16(ctx, st + ST_ROW, static_cast<u16>(row_shown));
    if (palico.empty()) return {};
    std::string order = "O";
    for (const PalicoPiece& p : palico) order += " " + std::to_string(p.id);
    return "T " + std::to_string(PALICO_TYPE + kind) + " 0 " + std::to_string(most + 1) + " " +
           std::to_string(rd32(ctx, save + SAVE_MONEY)) + " 1\n" + lines + links + order + "\n";
}

/// Forge Palico Gear's list is shown (state 9): its tree over it (the list's own pieces stay under the tree's window);
/// `start`, the piece the tree opens on (0: the first).
bool EnterPalico(RCtx* ctx, u32 obj, u32 st, u32 start) {
    const u32 kind = rd8(ctx, st + ST_TYPE);
    if (kind >= PALICO_KINDS) return false;
    std::string text = PalicoRead(ctx, obj, st, kind);
    if (text.empty()) return false;
    if (start != 0) text += "F " + std::to_string(start) + "\n";
    palico_kind = kind;
    LogInfo("smithy tree: palico list of kind {}, {} pieces", kind, palico.size());
    return Built(std::move(text), PALICO_TYPE + kind, MODE_PALICO);
}

/// The list's own row of `id` chosen, as its keys would choose it: its page made when it is another, the row, its
/// materials and its panels. False when the list does not hold it there any more.
bool PalicoShow(RCtx* ctx, u32 obj, u32 st, u32 id) {
    const auto it = std::find_if(palico.begin(), palico.end(), [id](const PalicoPiece& p) { return p.id == id; });
    if (it == palico.end()) return false;
    if (rd16(ctx, st + ST_PAGE) != it->page) {
        wr16(ctx, st + ST_PAGE, static_cast<u16>(it->page));
        CallGame(ctx, FN_PALICO_LIST, {obj, st, it->page});
    }
    const u32 row = st + ST_LIST + it->row * ROW_SIZE;
    if (rd16(ctx, row + ROW_ID) != id || rd8(ctx, row) != palico_kind) return false;
    wr16(ctx, st + ST_ROW, static_cast<u16>(it->row));
    wr32(ctx, st + ST_MATERIALS, rd32(ctx, row + ROW_RECIPE) + 4);
    wr16(ctx, st + ST_ROW_WAIT, 4);
    CallGame(ctx, FN_PALICO_PANEL, {obj, palico_kind, id});
    cursor = id;
    return true;
}

/// The palico's tree put away, the game's list there again (state 9); `press`, its B pressed too (the app's «Volver»:
/// the list's own B then takes the player back to the classes, as a B on the tree does this same update).
void PalicoClose(RCtx* ctx, u32 st, bool press) {
    open = CLOSED;
    cursor = 0;
    mode = MODE_HUNTER;
    palico.clear();
    Publish();
    wr8(ctx, st, static_cast<u8>(STATE_PALICO));
    if (press) Press(ctx, BUTTON_B);
    LogInfo("smithy tree: palico list closed (the list's own B)");
}

/// The app's «make it» on `id`: the list's own row of it, the list again, and A pressed there: the game's own question
/// (FUN_00a1a42c at 0x00a1a690: a row that may be made, its question in sub-state 1) and its making; the tree after.
void PalicoBuy(RCtx* ctx, u32 obj, u32 st, u32 id) {
    if (!PalicoShow(ctx, obj, st, id)) {
        Play(ctx, SOUND_ERROR);
        return;
    }
    open = CLOSED;
    cursor = 0;
    mode = MODE_HUNTER;
    Publish();
    palico_back = id;
    wr8(ctx, st, static_cast<u8>(STATE_PALICO));
    Press(ctx, BUTTON_A);
    LogInfo("smithy tree: palico piece {} to the game's own question", id);
}

/// The mod's tree_close: from Upgrade, back to the box as the upgrade list's B (FUN_009fa284); else as the forge's own B
/// from its list, back to the class menu.
void Close(RCtx* ctx, u32 obj, u32 st, bool press = false) {
    if (mode == MODE_PALICO) {   // (0.4.57d) the game's list again, its own B
        PalicoClose(ctx, st, press);
        return;
    }
    const bool hone = mode == MODE_HONE;
    open = CLOSED;
    cursor = 0;
    mode = MODE_HUNTER;
    Publish();
    PreviewClose(ctx, obj);
    if (fixed != NO_SLOT) {   // (Upgrade's box; 0.4.57d, Hone's: as its own way back, 0x009e5598)
        fixed = NO_SLOT;
        wr8(ctx, st + ST_SUB, 0);
        wr8(ctx, st + ST_SUB_FLAG, 0);
        if (!hone) CallGame(ctx, FN_VIEW_KIND, {obj, st + ST_VIEW, VIEW_COMPARE});
        Play(ctx, SOUND_CANCEL);
        wr8(ctx, st, static_cast<u8>(hone ? STATE_HONE : STATE_UPGRADE));
        CallGame(ctx, FN_PANELS_RELEASE, {});
        CallGame(ctx, FN_BOX_MENU, {obj, rd8(ctx, obj + OBJ_BOX_MENU)});
        if (hone) CallGame(ctx, FN_KEY_BAR, {obj, 2});
        LogInfo("smithy tree: closed, back to the box");
        return;
    }
    Play(ctx, SOUND_CANCEL);
    wr8(ctx, st, static_cast<u8>(STATE_MENU));
    CallGame(ctx, FN_FORGE_HIDE, {obj});
    CallGame(ctx, FN_MENU_CLOSE, {obj});
    CallGame(ctx, FN_ANIM_END, {GUI_ANIM});
    LogInfo("smithy tree: closed, back to the classes");
}

/// The Smithy ends, or left state 7 by itself: nothing of the game is touched (it is taking the Smithy down).
void End(const char* why) {
    if (open == CLOSED) return;
    open = CLOSED;
    cursor = 0;
    fixed = NO_SLOT;
    mode = MODE_HUNTER;
    palico.clear();
    Publish();
    LogInfo("smithy tree: put away ({})", why);
}

/// A recipe of the class and the game's own tables read: the app's tree (TreeRead's lines).
bool Enter(RCtx* ctx, u32 st, int m = MODE_HUNTER, const std::string& extra = {}) {
    const u32 t = rd8(ctx, st + ST_TYPE);
    if ((t < FIRST_WEAPON || t > LAST_WEAPON) && (t < FIRST_ARMOR || t > LAST_ARMOR)) return false;   // (0.4.57d: armour)
    std::string text = TreeRead(ctx, static_cast<int>(t), true);
    if (text.find("\nW ") == std::string::npos) return false;
    if (fixed != NO_SLOT) {   // (from Upgrade: the copy chosen, where the tree opens; ZaxTreeModel's "F")
        if (const u32 save = rd32(ctx, ITEM_BOX_OWNER); HeapPointer(save))
            text += "F " + std::to_string(rd16(ctx, save + SAVE_DATA + BOX_AT + fixed * GEAR_REF + REF_ID)) + "\n";
    }
    return Built(std::move(text) + extra, t, m);
}

/// The mod's held_rows: a step of up or down moves one row, then the curated steps' once held that long.
u32 HeldRows(RCtx* ctx, u32 dirs) {
    const u32 pad = rd32(ctx, PAD_CONTROL);
    const u32 down = HeapPointer(pad) ? rd32(ctx, pad + PAD_HELD) : 0, pressed = HeapPointer(pad) ? rd32(ctx, pad + PAD_GUI_PRESSED) : 0;
    if (!(down & (DIR_UP | DIR_DOWN)) || (pressed & (DIR_UP | DIR_DOWN))) held = 0;
    else if (held < 0xffff) ++held;
    u32 rows = 1;
    for (const auto& step : HOLD)
        if (held >= step[0]) rows = step[1];
    (void)dirs;
    return rows;
}

/// The mod's next_view: the forge's next tab (stats, try on, compare), the model opened on entering try on.
void NextView(RCtx* ctx, u32 obj, u32 st) {
    if (rd8(ctx, st + ST_VIEW) == VIEW_DETAIL) return;
    wr8(ctx, st + ST_X, 1);
    const u32 old = TabKind(ctx, obj);
    const int count = static_cast<s16>(rd16(ctx, obj + OBJ_TAB_COUNT));
    if (count > 1) {
        Play(ctx, SOUND_VIEW);
        const int tab = static_cast<s16>(rd16(ctx, obj + OBJ_TAB));
        wr16(ctx, obj + OBJ_TAB, static_cast<u16>(tab + 1 >= count ? 0 : tab + 1));
    }
    CallGame(ctx, FN_VIEW_KIND, {obj, st + ST_VIEW, TabKind(ctx, obj)});
    CallGame(ctx, FN_ROW_SHOW, {obj, st});
    const u32 kind = TabKind(ctx, obj);
    const u32 equipment = Equipment(ctx);
    if (kind == VIEW_MODEL && kind != old && cursor != 0 && equipment != 0) {
        tried = 0;
        GuestScratch ref(ctx, GEAR_REF);
        CallGame(ctx, FN_MAKE_RECORD, {equipment, ref.at, type, cursor});
        CallGame(ctx, FN_MODEL_OPEN, {obj, ref.at, CallGame(ctx, FN_GEAR_ARMOR, {equipment, rd8(ctx, ref.at)}) != 0 ? 1u : MODEL_WEAPON});
    } else {
        PreviewClose(ctx, obj);
    }
}

/// The mod's stats_page: the status view's page with L / R, as the forge list's own.
void StatsPage(RCtx* ctx, u32 obj, u32 st) {
    if (rd8(ctx, st + ST_VIEW) == VIEW_DETAIL) return;
    const u32 input = CallGame(ctx, FN_WINDOW_INPUT, {obj});
    const u32 page = static_cast<u32>(static_cast<s32>(static_cast<s16>(rd16(ctx, obj + OBJ_PAGE))));
    const u32 pages = static_cast<u32>(static_cast<s32>(static_cast<s16>(rd16(ctx, obj + OBJ_PAGES))));
    // FUN_005ed64c(page, pages, input, L, R, sound, obj + 0xb8cc): three of its arguments on the stack
    const u32 sp = ctx->r[13];
    ctx->r[13] = sp - 16;
    wr32(ctx, sp - 16, BUTTON_R);
    wr32(ctx, sp - 12, SOUND_STATS_PAGE);
    wr32(ctx, sp - 8, obj + OBJ_PAGER);
    const u32 next = CallGame(ctx, FN_PAGER_STEP, {page, pages, input, BUTTON_L});
    ctx->r[13] = sp;
    wr16(ctx, obj + OBJ_PAGE, static_cast<u16>(next));
    if (input & BUTTON_L) CallGame(ctx, FN_PAGER_LEFT, {});
    else if (input & BUTTON_R) CallGame(ctx, FN_PAGER_RIGHT, {});
}

/// The mod's model_frame: every frame of the list, the try-on model's touch and camera, and the piece under the cursor
/// on it once it is loaded (else the hunter's own look).
void ModelFrame(RCtx* ctx, u32 obj, u32 st) {
    const bool armor = type >= FIRST_ARMOR && type <= LAST_ARMOR;
    CallGame(ctx, FN_MODEL_INPUT, {obj});
    CallGame(ctx, FN_MODEL_CAMERA, {obj, st, armor ? MODEL_ARMOR : MODEL_WEAPON});   // (the game's list: its line's kind)
    const u32 model = rd32(ctx, obj + OBJ_MODEL);
    if (CallGame(ctx, FN_MODEL_READY, {obj, model}) == 0) return;
    const u32 equipment = Equipment(ctx);
    if (equipment == 0) return;
    if (rd8(ctx, obj + OBJ_PREVIEW) == 0 || model == 0) {
        if (armor) return;   // (the weapon's look kept: the mod's own care, for a weapon tree)
        const u32 hunter = rd32(ctx, obj + OBJ_HUNTER);
        const u32 gear = HeapPointer(hunter) ? rd32(ctx, hunter + MOD_HUNTER_STATUS) : 0;
        if (!HeapPointer(gear)) return;
        wr8(ctx, gear + GEAR_LOOK, static_cast<u8>(CallGame5(ctx, FN_WEAPON_LOOK, {equipment, gear + STATUS_WEAPON, 1, obj + OBJ_LOOK_A}, obj + OBJ_LOOK_B)));
    } else if (cursor != 0 && (!armor || tried != cursor)) {
        GuestScratch ref(ctx, GEAR_REF);
        CallGame(ctx, FN_MAKE_RECORD, {equipment, ref.at, type, cursor});
        if (armor) {   // (an armour piece on the model, as the redress: put on, then loaded; 0.4.58, once a piece)
            CallGame(ctx, FN_HUNTER_EQUIP, {model, ref.at});
            CallGame(ctx, FN_HUNTER_LOAD, {LOBBY_HUNTER_LOADER, model});
            tried = cursor;
        } else {
            CallGame(ctx, FN_HUNTER_WEAPON, {model, ref.at, 1});
        }
        wr8(ctx, st + ST_WORN_SHOWN, 1);
    }
}

/// The mod's status_frame, as the game draws its list's frame: the materials box and the panels hidden, then the
/// status view and the money.
void StatusFrame(RCtx* ctx, u32 obj, u32 st) {
    for (u32 g = 0; g < 10; ++g) CallGame(ctx, FN_GROUP_SHOW, {rd32(ctx, MATERIAL_GROUPS + 4 * g), 0});
    CallGame(ctx, FN_PANELS_HIDE, {});
    CallGame(ctx, FN_STATUS_DRAW, {obj, st + ST_VIEW, 1, 1});
    if (const u32 save = rd32(ctx, ITEM_BOX_OWNER); HeapPointer(save)) {
        CallGame(ctx, FN_MONEY_WRITE, {obj, rd32(ctx, save + SAVE_MONEY), 1});
        CallGame(ctx, FN_MONEY_SHOW, {obj, 1, 0});
    }
}

/// The mod's list_help: the help line says why the row cannot be bought, with the game's own messages.
void ListHelp(RCtx* ctx, u32 st) {
    if (cursor == 0) return;
    if (mode == MODE_HONE) {   // (0.4.57d) Hone's own lines: the weapon can be honed, or not
        TreeClass c{};
        const bool can = TreeClassOf(ctx, static_cast<int>(type), &c) && c.Record(cursor) != 0 &&
                         (rd8(ctx, c.Record(cursor) + (c.melee ? 0x16 : 0x1c)) & 0x20) != 0;
        CallGame(ctx, FN_HELP, {1, FILE_SMITHY, can ? HELP_HONE : HELP_NO_HONE});
        return;
    }
    const u32 flags = rd16(ctx, st + ST_LIST + 2);
    const bool lacks = flags & RECIPE_NO_MATERIALS, money = flags & RECIPE_NO_MONEY;
    u32 message;
    if (way == WAY_FORGE) {
        message = HELP_FORGE[(flags & RECIPE_BOX_FULL) ? 4 : lacks && money ? 3 : money ? 2 : lacks ? 1 : 0];
    } else {
        int which = lacks && money ? 4 : money ? 3 : lacks ? 2 : 0;
        if (which == 0) {
            TreeClass c{};
            if (TreeClassOf(ctx, static_cast<int>(type), &c)) {
                const u32 slot = CopyOf(ctx, c, cursor);
                if (slot != NO_SLOT && CallGame(ctx, FN_DECO_COUNT, {c.equipment, c.BoxRef(slot)}) != 0) which = 1;
            }
        }
        message = HELP_UPGRADE[which];
    }
    CallGame(ctx, FN_HELP, {1, FILE_SMITHY, message});
}

void Key(char letter, u32 n) {
    std::lock_guard guard(lock);
    if (keys.size() >= 64) return;   // (the app is not reading: nothing piles up)
    keys.push_back(letter);
    keys.push_back(static_cast<char>('0' + std::min<u32>(n, 9)));
}

/// What the app asked since the last update: the weapon under its cursor, a close, a sound, a "new" mark seen.
void Orders(RCtx* ctx, u32 obj, u32 st) {
    std::vector<Order> now;
    int serial;
    {
        std::lock_guard guard(lock);
        now.swap(orders);
        serial = shared_serial;
    }
    for (const Order& o : now) {
        if ((o.serial & 0x7fff) != (serial & 0x7fff) || open != OPEN) continue;   // (of a tree that is gone)
        if (o.kind == 1 && o.id > 0 && mode == MODE_PALICO) {   // (0.4.57d) the game's own list's row of it
            PalicoShow(ctx, obj, st, static_cast<u32>(o.id));
            if (o.sound != 0) Play(ctx, static_cast<u32>(o.sound));
        } else if (o.kind == 1 && o.id > 0) {
            cursor = static_cast<u32>(o.id);
            way = o.way == WAY_UPGRADE ? WAY_UPGRADE : WAY_FORGE;
            ShowStats(ctx, obj, st);
            if (o.sound != 0) Play(ctx, static_cast<u32>(o.sound));
        } else if (o.kind == 2) {
            Close(ctx, obj, st, true);
            return;
        } else if (o.kind == 5 && o.id > 0 && mode == MODE_PALICO) {   // (0.4.57d) made by the game's own list
            PalicoBuy(ctx, obj, st, static_cast<u32>(o.id));
            return;
        } else if (o.kind == 6 && mode == MODE_HONE && fixed != NO_SLOT) {   // (0.4.57d) on to Hone's own choices
            open = CLOSED;
            cursor = 0;
            fixed = NO_SLOT;
            mode = MODE_HUNTER;
            Publish();
            PreviewClose(ctx, obj);
            Play(ctx, SOUND_DECIDE);
            wr8(ctx, st, static_cast<u8>(STATE_HONE));   // (its sub-state still 8: the choices show at once)
            LogInfo("smithy tree: on to Hone's own choices");
            return;
        } else if (o.kind == 3 && o.id > 0) {
            if (const u32 save = rd32(ctx, ITEM_BOX_OWNER); HeapPointer(save)) CallGame(ctx, FN_NEW_CLEAR, {save, type, static_cast<u32>(o.id), GEAR_NEW});
        } else if (o.kind == 4 && o.sound != 0) {
            Play(ctx, static_cast<u32>(o.sound));
        }
    }
}

/// The mod's keys: what the Smithy's own menus would read this frame. The tree's moves are the app's (its tree), and
/// so are its windows' keys; B, X and L / R are done here as the mod does them.
void Keys(RCtx* ctx, u32 obj, u32 st) {
    const u32 dirs = CallGame(ctx, FN_DIRS, {obj});
    const u32 rows = HeldRows(ctx, dirs);
    wr8(ctx, st + ST_X, 0);
    bool app_window;
    {
        std::lock_guard guard(lock);
        app_window = modal;
    }
    auto pressed = [&](u32 bits) { return CallGame(ctx, FN_PRESSED, {obj, bits}) != 0; };
    if (pressed(BUTTON_B)) {
        if (app_window) Key('B', 0);
        else Close(ctx, obj, st);
    } else if (pressed(BUTTON_A)) {
        Key('A', 0);
    } else if (!app_window && mode != MODE_PALICO && pressed(BUTTON_X)) {
        NextView(ctx, obj, st);
    } else if (!app_window && mode != MODE_PALICO && pressed(BUTTON_L | BUTTON_R)) {
        StatsPage(ctx, obj, st);
    } else if (dirs & DIR_UP) {
        Key('U', rows);
    } else if (dirs & DIR_DOWN) {
        Key('D', rows);
    } else if (dirs & DIR_LEFT) {
        Key('L', 1);
    } else if (dirs & DIR_RIGHT) {
        Key('R', 1);
    }
}

/// Every update of the Smithy in state 7: the mod's update, for its list.
void Update(RCtx* ctx, u32 obj, u32 st) {
    if (open == BUILT && mode == MODE_PALICO) {   // (0.4.57d) the game's own list stays under the tree, its row followed
        open = OPEN;
        Publish();
        LogInfo("smithy tree: open on the palico's kind {}", palico_kind);
    }
    if (open == BUILT) {   // the mod's tree_show: the forge's own panels off, the list's first row shown meanwhile
        CallGame(ctx, FN_FORGE_HIDE, {obj});
        open = OPEN;
        Publish();
        wr8(ctx, st + ST_VIEW, static_cast<u8>(TabKind(ctx, obj)));
        CallGame(ctx, FN_ROW_SHOW, {obj, st});
        LogInfo("smithy tree: open on class {}", type);
    }
    {
        std::lock_guard guard(lock);
        if (app_asked) app_asked_at = updates, app_asked = false;
    }
    if (updates - app_asked_at > APP_SILENT_FRAMES) {   // the app's screen is gone: the game's menu must not be left with no way out
        LogInfo("smithy tree: the app does not answer");
        Close(ctx, obj, st);
        std::lock_guard guard(lock);
        wanted = false;
        return;
    }
    Orders(ctx, obj, st);
    if (open != OPEN) return;
    Keys(ctx, obj, st);
    if (open != OPEN || mode == MODE_PALICO) return;   // (the palico's panels are the game's list's own)
    ModelFrame(ctx, obj, st);
    StatusFrame(ctx, obj, st);
    ListHelp(ctx, st);
}

/// The mod's from_box: Upgrade just listed the upgrades of the box weapon in `slot`; the tree on that copy instead, under
/// the mod's conditions. True when the tree took it (the Smithy then goes to state 7).
bool FromBox(RCtx* ctx, u32 obj, u32 st) {
    const u32 save = rd32(ctx, ITEM_BOX_OWNER), equipment = Equipment(ctx);
    if (!HeapPointer(save) || equipment == 0 || rd8(ctx, st + ST_MODE) != MODE_UPGRADE) return false;
    const u32 slot = rd16(ctx, obj + OBJ_BOX_SLOT);
    TreeClass c{};
    if (!TreeClassOf(ctx, static_cast<int>(rd8(ctx, st + ST_TYPE)), &c) || slot >= c.BoxSlots()) return false;
    const u32 ref = c.BoxRef(slot), t = rd8(ctx, ref), id = rd16(ctx, ref + REF_ID);
    if (t != c.type || t == LIGHT_BOWGUN || t == HEAVY_BOWGUN || id == 0 || id >= c.count || !c.Real(id)) return false;
    if (CallGame(ctx, FN_CUSTOMIZED, {equipment, ref}) != 0 || c.Children(id).empty()) return false;
    fixed = slot;
    if (!Enter(ctx, st)) {
        fixed = NO_SLOT;
        return false;
    }
    CallGame(ctx, FN_STATUS_RESET, {obj, st, 1});
    LogInfo("smithy tree: from the box, slot {} (weapon {} of class {})", slot, id, t);
    return true;
}

/// (0.4.57d) Hone has just taken a weapon from its box (sub-state 8 after 0: the box away, the panels bound, its own
/// choices next): the tree on that copy, as the mod's from_box. True when the tree took it (the Smithy then goes to 7).
bool FromHone(RCtx* ctx, u32 obj, u32 st) {
    const u32 save = rd32(ctx, ITEM_BOX_OWNER), equipment = Equipment(ctx);
    if (!HeapPointer(save) || equipment == 0) return false;
    const u32 slot = rd16(ctx, obj + OBJ_BOX_SLOT);
    TreeClass c{};
    if (!TreeClassOf(ctx, static_cast<int>(rd8(ctx, st + ST_TYPE)), &c) || c.armor || slot >= c.BoxSlots()) return false;
    const u32 ref = c.BoxRef(slot), t = rd8(ctx, ref), id = rd16(ctx, ref + REF_ID);
    if (t != c.type || id == 0 || id >= c.count || !c.Real(id)) return false;
    fixed = slot;
    if (!Enter(ctx, st, MODE_HONE, "H 1\n")) {   // (ZaxTreeModel: a line of two at least)
        fixed = NO_SLOT;
        return false;
    }
    LogInfo("smithy tree: from Hone's box, slot {} (weapon {} of class {})", slot, id, t);
    return true;
}

// ── (0.4.57d) the menu's line of layered gear ────────────────────────────────────────────────────────────────────
// (0.4.58) its screen, zax_smithy_looks.h
bool SelectorUp();
void SelectorOpen(RCtx* ctx, u32 obj, u32 st, u32 menu, u32 own);
void SelectorStep(RCtx* ctx, u32 obj, u32 st);
void SelectorEnd(RCtx* ctx, u32 obj, u32 st);
void SelectorReset(RCtx* ctx);
void CatsRedress(RCtx* ctx);

/// The game's language as the line's words go (Japanese and the rest: Spanish, the port's own).
u32 LineLanguage() {
    const int l = item_language.load(std::memory_order_relaxed);
    return l >= 1 && l <= 5 ? static_cast<u32>(l) : 3;
}

/// `lay` with the text renderer's string slot 0 holding `text` (the slot keeps its address: on the guest's stack, for
/// the layout `lay` makes), the slot as it was after.
template <typename Lay>
void WithSlot(RCtx* ctx, const char16_t* text, Lay lay) {
    u32 n = 0;
    while (text[n] != 0 && n < 120) ++n;
    const u32 old_text = rd32(ctx, TEXT_RENDERER + SLOT_TEXT), old_length = rd32(ctx, TEXT_RENDERER + SLOT_LENGTH);
    GuestScratch buffer(ctx, 2 * n + 4);
    for (u32 i = 0; i < n; ++i) wr16(ctx, buffer.at + 2 * i, text[i]);
    wr16(ctx, buffer.at + 2 * n, 0);
    CallGame(ctx, FN_TEXT_SLOT, {0, buffer.at, n});
    lay();
    wr32(ctx, TEXT_RENDERER + SLOT_TEXT, old_text);
    wr32(ctx, TEXT_RENDERER + SLOT_LENGTH, old_length);
}

/// The facility menu's ref of line `line`'s first text pane (7: the cursor's copy of its line).
u32 LineRef(RCtx* ctx, u32 obj, u32 line) { return obj + OBJ_MENU + MENU_REFS + 8 * rd8(ctx, LINE_PANES + line); }

/// The text pane of `ref` shows `text` (the mod's name_line: the slot's message, shown, drawn again).
void PaneText(RCtx* ctx, u32 ref, const char16_t* text) {
    const u32 pane = rd32(ctx, ref + 4);
    if (!HeapPointer(pane) || !HeapPointer(rd32(ctx, pane + 8))) return;
    WithSlot(ctx, text, [&] { CallGame(ctx, FN_TEXT_LOBBY, {ref, FILE_LOBBY, SLOT_ALONE}); });
    CallGame(ctx, FN_TEXT_SHOW, {rd32(ctx, pane + 8), 1});
    const u32 next = rd32(ctx, pane + 0x14);
    if (!HeapPointer(next)) return;
    if (const u32 dirty = rd32(ctx, next + 0xc); HeapPointer(dirty)) wr8(ctx, dirty + 0x12, 3);
    else CallGame(ctx, FN_MOD_PANE_REDRAW, {rd32(ctx, ref), next});
}

/// The menus' tables with the line (`on`) or as the game's. Only when they are the game's own to begin with.
void LineTables(RCtx* ctx, bool on) {
    if (on == line_tables) return;
    for (int k = 0; k < 3; ++k) {
        const u32 count = MENU_COUNTS + LINE_MENUS[k], line = MENU_LINES + 28 * LINE_MENUS[k] + 4 * LINE_OWN[k];
        if (!P().GuestMapped(count, 1) || !P().GuestMapped(line, 4)) return;
        if (on && (rd8(ctx, count) != LINE_OWN[k] || rd32(ctx, line) != 0)) {
            LogInfo("smithy line: menu {} is not the game's own ({} lines): no line", LINE_MENUS[k], rd8(ctx, count));
            return;
        }
    }
    for (int k = 0; k < 3; ++k) {
        const u32 count = MENU_COUNTS + LINE_MENUS[k], line = MENU_LINES + 28 * LINE_MENUS[k] + 4 * LINE_OWN[k];
        wr8(ctx, count, static_cast<u8>(on ? LINE_OWN[k] + 1 : LINE_OWN[k]));
        wr16(ctx, line, static_cast<u16>(on ? FILE_ITEM_BOX : 0));
        wr16(ctx, line + 2, static_cast<u16>(on ? CHANGE_LOOK : 0));
    }
    line_tables = on;
    {
        std::lock_guard guard(lock);
        line_shown = on;
    }
    LogInfo("smithy line: the menus' tables {}", on ? "with the line" : "as the game's");
}

/// The line's waits and turns let go (the Smithy closes or is gone): the tables the game's again.
void LineReset(RCtx* ctx) {
    line_pass = false;
    if (line_screen) {
        line_screen = false;
        std::lock_guard guard(lock);
        line_asked = false;
    }
    LineTables(ctx, false);
}

/// Every update of the Smithy, before the rest: the line in its menus (state 0 draws one after this), its text, the
/// menu's turns with the cursor on it, its choice and the wait for the app's screen. True when this update is the
/// line's (the Smithy in state 3: the game's switch and its help line do nothing in it).
bool LineStep(RCtx* ctx, u32 obj, u32 st) {
    bool want, closed;
    {
        std::lock_guard guard(lock);
        if (line_app) line_heard = updates, line_app = false;
        want = line_wanted && updates - line_heard <= LINE_SILENT_FRAMES && mod_data == 0;   // (the mod's own line else)
        closed = line_closed;
        line_closed = false;
    }
    u32 state = rd8(ctx, st);
    if (line_pass) {   // (the last update was the line's turn: the menu's are the game's again)
        line_pass = false;
        if (state == STATE_OURS) wr8(ctx, st, static_cast<u8>(state = STATE_CHOOSE));
    }
    (void)closed;
    if (SelectorUp()) {   // (0.4.58) the line's screen, in the Smithy's state 3
        if (state != STATE_OURS) {   // (the game moved the Smithy on by itself)
            SelectorReset(ctx);
        } else if (!want) {
            SelectorEnd(ctx, obj, st);
            state = STATE_CHOOSE;
        } else {
            SelectorStep(ctx, obj, st);
            return true;
        }
    }
    if (state == STATE_ENTRY) LineTables(ctx, want);
    if (!line_tables || state != STATE_CHOOSE) return false;
    const u32 menu = rd8(ctx, obj + OBJ_MENU + MENU_DRAWN);
    int k = -1;
    for (int i = 0; i < 3; ++i)
        if (LINE_MENUS[i] == menu) k = i;
    if (k < 0) return false;
    const u32 own = LINE_OWN[k];
    if (rd8(ctx, st + ST_CURSOR_ROWS) == own) {   // (state 0 set the cursor for the game's lines: one more, ours free)
        wr8(ctx, st + ST_CURSOR_ROWS, static_cast<u8>(own + 1));
        wr32(ctx, st + ST_CURSOR_MASK, rd32(ctx, st + ST_CURSOR_MASK) & ~(1u << own));
    }
    if (rd8(ctx, st + ST_CURSOR_ROWS) != own + 1) return false;
    const u32 language = LineLanguage();
    PaneText(ctx, LineRef(ctx, obj, own), LINE_LABEL[language]);
    if (rd8(ctx, st + ST_CURSOR_ROW) != own || rd8(ctx, st + ST_CURSOR) != 0) return false;
    // the cursor on the line: this turn of the menu is the line's, as the game's state 1 would make it
    if (CallGame(ctx, FN_MENU_WAITS, {MENU_WAIT}) != 0 || CallGame(ctx, FN_PRESSED, {obj, BUTTON_B}) != 0) return false;
    const u32 got = CallGame(ctx, FN_CURSOR, {obj, st + ST_CURSOR, 0});
    const u32 row = rd8(ctx, st + ST_CURSOR_ROW);
    // (0.4.65) the absolute index with the row, as the game's confirm leaves it: a tap on the menu (zax_menu_cursor.inc)
    // and the game's own turn after this one find them agreeing
    wr16(ctx, st + ST_CURSOR + 4, static_cast<u16>(rd8(ctx, st + ST_CURSOR) * rd8(ctx, st + ST_CURSOR_ROWS) + row));
    CallGame(ctx, FN_MENU_SET, {obj, menu, row, 0xff});
    wr8(ctx, st, static_cast<u8>(STATE_OURS));
    if (got == 1 && row == own) {   // (0.4.58) its screen: the Smithy's menu becomes its entry
        Play(ctx, SOUND_DECIDE);
        LogInfo("smithy line: chosen, the layered gear screen");
        SelectorOpen(ctx, obj, st, menu, own);
        return true;
    }
    line_pass = true;
    if (row == own) {
        PaneText(ctx, LineRef(ctx, obj, COPY_LINE), LINE_LABEL[language]);
        WithSlot(ctx, LINE_HELP[language], [&] { CallGame(ctx, FN_HELP, {1, FILE_LOBBY, SLOT_ALONE}); });
    } else {   // (the cursor left it: that line's own help, as the game's state 1 gives it)
        CallGame(ctx, FN_HELP, {1, FILE_SMITHY, rd16(ctx, DESCRIPTIONS + 2 * row)});
    }
    return true;
}

/// From PanelManager::isTapped's hook, after the game's: `caller` is where the call returns.
void Prologue(RCtx* ctx, u32 caller, bool tapped) {
    if (caller != UPDATE + TAPPED_RETURN) return;
    const u32 obj = rd32(ctx, LOBBY_MAIN);
    if (!HeapPointer(obj) || obj != ctx->r[5] || rd8(ctx, obj + FACILITY) != FACILITY_SMITHY) return;
    const u32 st = obj + ST;
    ++updates;
    seen.store(30, std::memory_order_relaxed);
    if (tapped) {   // (the Smithy is closing itself: its end follows this call)
        End("the Smithy's close");
        SelectorReset(ctx);
        LineReset(ctx);
        palico_back = 0;
        last_state = last_sub = 0xff;
        return;
    }
    if (LineStep(ctx, obj, st)) {   // (0.4.57d) this update is the line's: its turn of the menu, or the wait
        last_state = rd8(ctx, st);
        last_sub = rd8(ctx, st + ST_SUB);
        return;
    }
    const u32 state = rd8(ctx, st);
    if (open != CLOSED && state != STATE_TREE) End("another state");
    const u32 line = rd16(ctx, st + ST_MENU_ROW), kind = rd8(ctx, st + ST_TYPE);
    if (open == CLOSED && state == STATE_LIST && last_state == STATE_MENU && rd8(ctx, st + ST_SUB) == 0 &&
        ((line == MENU_WEAPONS && kind >= FIRST_WEAPON && kind <= LAST_WEAPON) ||
         (line == MENU_ARMOR && kind >= FIRST_ARMOR && kind <= LAST_ARMOR))) {
        bool on;
        {
            std::lock_guard guard(lock);
            on = wanted;
        }
        if (on && Enter(ctx, st)) wr8(ctx, st, static_cast<u8>(STATE_TREE));
    }
    if (open == CLOSED && state == STATE_UPGRADE && rd8(ctx, st + ST_SUB) == UPGRADE_LIST && last_state == STATE_UPGRADE &&
        last_sub == UPGRADE_BOX) {   // (A on a box weapon: the game has just listed its upgrades)
        bool on;
        {
            std::lock_guard guard(lock);
            on = wanted;
        }
        if (on && FromBox(ctx, obj, st)) wr8(ctx, st, static_cast<u8>(STATE_TREE));
    }
    {   // (0.4.57d) the palico's list (just shown from the classes, or again after the game's question), Hone's weapon
        bool on;
        {
            std::lock_guard guard(lock);
            on = wanted;
        }
        const u32 sub = rd8(ctx, st + ST_SUB);
        if (state != STATE_PALICO && state != STATE_TREE) palico_back = 0;
        if (open == CLOSED && state == STATE_PALICO && sub == 0 && on &&
            ((last_state == STATE_MENU && line == MENU_PALICO) || palico_back != 0)) {
            const u32 start = palico_back;
            palico_back = 0;
            if (EnterPalico(ctx, obj, st, start)) wr8(ctx, st, static_cast<u8>(STATE_TREE));
        }
        if (open == CLOSED && state == STATE_HONE && sub == HONE_CHOSEN && last_state == STATE_HONE &&
            last_sub == HONE_BOX && on && FromHone(ctx, obj, st))
            wr8(ctx, st, static_cast<u8>(STATE_TREE));
    }
    last_state = rd8(ctx, st);
    last_sub = rd8(ctx, st + ST_SUB);
    if (open != CLOSED && last_state == STATE_TREE) Update(ctx, obj, st);
    if (open == CLOSED && rd8(ctx, st) == STATE_TREE) wr8(ctx, st, static_cast<u8>(STATE_MENU));  // (never left in 7)
}

/// sMhMain::frame, after the game's: the tree is put away when the Smithy is no longer there.
void FrameEnd(RCtx* ctx) {
    if (const int left = seen.load(std::memory_order_relaxed); left > 0) seen.store(left - 1, std::memory_order_relaxed);
    CatsRedress(ctx);   // (0.4.58) the area's cats, once their looks are in the tables
    if (open == CLOSED && !line_tables && !line_screen && !line_pass && palico_back == 0 && !SelectorUp()) return;
    const u32 obj = rd32(ctx, LOBBY_MAIN);
    const bool smithy = HeapPointer(obj) && rd8(ctx, obj + FACILITY) == FACILITY_SMITHY;
    if (!smithy) {   // (0.4.57d) the line's tables the game's again, nothing waiting (0.4.58: the screen's first)
        SelectorReset(ctx);
        LineReset(ctx);
        palico_back = 0;
    }
    if (open != CLOSED && (!smithy || rd8(ctx, obj + ST) != STATE_TREE)) End("the Smithy is gone");
}

/// The purchases the app asks for are made while the tree is open in the Smithy (TreeStep).
bool Buying() { return open == OPEN; }
u32 Object(RCtx* ctx) { return open == OPEN ? rd32(ctx, LOBBY_MAIN) : 0; }
u32 FixedSlot() { return open == OPEN ? fixed : NO_SLOT; }

}  // namespace SmithyTree
