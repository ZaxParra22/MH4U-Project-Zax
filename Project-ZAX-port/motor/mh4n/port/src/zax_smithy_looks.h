// (0.4.58, Project Zax) The Smithy's layered gear screen: the line «Equipo superpuesto» of the Smithy's menu (the
// line of 0.4.57d, zax_smithy_tree.h) opens it in the Smithy itself, as the mod's layered_selector does (GPL-3.0, used with its
// authors' consent), the port's way: Zax (26-11-2026: «que se vea el personaje con su
// armadura y sus cambios en tiempo real… con recursos del juego… que haya para seleccionar camarada o cazador»).
//   - the entry is the Smithy's own menu, its lines the hunter and the cats there are (the menu's tables lent for it:
//     its count and its lines' messages, its cursor; its texts by the text renderer's string slot, as the line's own);
//   - a character chosen, the menu goes away and the game's own preview stands where the forge's does: the hunter in
//     the Smithy's try-on (FUN_009edcb4: its armour, or its weapon in its hands; FUN_00b0ab40 / FUN_00b0af34 dress it,
//     the lobby loader loads it, as the mod's hunter_reload), a cat in the palico list's own (FUN_00a2666c, the frame
//     bound and shown as the mod's felyne_preview_open; FUN_00a37224 dresses it from a copy of its record). Each part
//     wears the look the app's cursor is on, or the one chosen, or the piece worn: the change is seen at once;
//   - the app draws the looks where the game has its list (ZaxTreeScreen's looks mode, with the game's pieces), and
//     keeps the choices (a look per piece, as the port's layered gear since 0.4.44: ZaxMod.look); the engine
//     writes them into the game's tables in the town, the hunter's (zax_mod_port.h LayeredApply) and, new, the cats'
//     (PalicoLooksApply: a palico piece's model, its record + 0); the cats in the area are dressed again then, as
//     The mod's felyne_redress. While the screen is open the tables are the game's own (the preview shows each piece
//     by itself), the looks back once the town is free again.
// What it can not do as the mod does: a cat's suit hides its helm by the piece's id (FUN_002f8910), so a suit look on a
// piece that is not one shows the helm over it (the mod's hooks give the look's id there; the port changes no code).
// Included in hooks.cpp's private namespace, after zax_smithy_tree.h; USA v1.3.0's addresses (config/port_addresses.txt).
namespace SmithyTree {

GameAddr FN_MODEL_DRAWN{0x00b09c90};      // (model, mode): its status + 0x93d2 (4 the try-on's, 2 not drawn)
constexpr u32 MODEL_DRAWN = 4;
GameAddr FN_CAT_TRY_ON{0x00a2666c};        // (obj, part, id, record, mode): the palico list's preview cat (3: nothing)
GameAddr FN_CAT_TRY_ON_READY{0x00a64dd8};  // (obj): its models loaded
GameAddr FN_CAT_TRY_ON_CLOSE{0x00a11c1c};  // (obj, 1)
GameAddr FN_CAT_TRY_ON_TURN{0x00a268d8};   // (obj, 1): its touch and stick, every frame
GameAddr FN_FRAME_BIND{0x0059e5a8}, FN_FRAME_SHOW{0x0059f544}, FN_FRAME_RESET{0x0059e8d0};   // the preview's frame
GameAddr FN_CAT_DRESS{0x00a37224};         // (obj, actor, record): an actor takes a cat record's gear
GameAddr FN_CAT_MAIN{0x00c2060c};          // (save): the main cat's record
GameAddr FN_CAT_SECOND{0x00696ff4};        // (): the second cat's record, 0 none
GameAddr FN_CAT_MAIN_ACTIVE{0x00a2d89c};   // (): there is a main cat
GameAddr FN_CAT_TOWN_ACTOR{0x00a5e464};    // (town, 0): the main cat's actor in the area, 0 none
GameAddr FN_CAT_SECOND_ACTOR{0x009fd74c};  // (town): the second cat's
GameAddr PALICO_HAD_AT{0x00fcf7f0};        // s16 per kind: the kind's first bit in the save's palico bit arrays
constexpr u32 OBJ_CAT_ACTOR = 0x18954, CAT_ACTOR_STATUS = 0xe2c, CAT_SETTLE_A = 0xec, CAT_SETTLE_B = 0xf0;
constexpr u32 CAT_SETTLE = 0x40800000;     // 4.0f (the mod's felyne_preview_look: the status' timers after a change)
constexpr u32 CAT_RECORD = 0xe8, CAT_NAME_CHARS = 10, CAT_TRY_NOTHING = 3, CAT_TRY_BIG = 1;
constexpr u32 CAT_PART_AT[PALICO_KINDS] = {0x3a, 0x3e, 0x36};   // by kind (armour, helm, weapon): its id in the record
constexpr u32 PALICO_HAD = 0xdb10;         // save data + : the palico's pieces had once (FUN_00c2268c's first array)
constexpr u32 PALICO_COUNT[PALICO_KINDS] = {174, 168, 179};    // records of each kind (the mod's tables/layout.py)
constexpr u32 PALICO_SIZE[PALICO_KINDS] = {16, 16, 20};
constexpr u32 OBJ_MENU_SHOWN = OBJ_MENU + MENU_DRAWN, NO_MENU = 0xff, MENU_AGAIN = 0xfe;
constexpr u32 PREVIEW_ARMOR = 1, PREVIEW_WEAPON = 2, PREVIEW_CAT = 3;
constexpr u32 CURSOR_SIZE = 0x18, BUTTON_Y = 0x8000;
constexpr int SEL_NONE = 0, SEL_ENTRY = 1, SEL_LOOKS = 2;
constexpr int LOOK_NONE_YET = -2, LOOK_OWN = -1;
constexpr u32 HUNTER_PARTS = 6, CAT_PARTS = 3;
// the hunter's parts as the screen orders them (weapon, head, body, arms, waist, legs) and the cats' (helm, armour, weapon)
constexpr u32 HUNTER_PART_TYPE[HUNTER_PARTS] = {0, 5, 1, 2, 3, 4};
constexpr u32 CAT_PART_KIND[CAT_PARTS] = {1, 0, 2};
constexpr const char* HUNTER_PART_NAME[HUNTER_PARTS] = {"Arma", "Cabeza", "Torso", "Brazos", "Cintura", "Piernas"};
constexpr const char* CAT_PART_NAME[CAT_PARTS] = {"Casco", "Armadura", "Arma"};
constexpr const char16_t* ENTRY_HELP = u"Elige a quién vestir: tu cazador\no uno de tus camaradas.";
constexpr const char16_t* LOOKS_HELP = u"Mira cada aspecto en el modelo y\nelige el de cada parte.";

struct LookPart {
    u32 type = 0, worn = 0;   // a hunter's armour part 1-5 or weapon class 7-20, a cat's 30 + kind; the piece worn
};

// ── the emulation thread's own ───────────────────────────────────────────────────────────────────────────────────
int sel = SEL_NONE;
u32 sel_menu = 0, sel_own = 0;     // the Smithy's menu the screen came from, and the line's row in it
u8 sel_count_saved = 0;
u32 sel_lines_saved[7] = {};
u8 sel_cursor_saved[CURSOR_SIZE] = {};
u32 sel_entries = 0;               // the entry's lines: the hunter, then the cats there are
std::vector<LookPart> sel_parts;   // of the character on the screen
int sel_who = 0;                   // 0 the hunter, 1 the main cat, 2 the second
u32 sel_part = 0;
int sel_look = LOOK_NONE_YET;      // the look under the app's cursor, for sel_part: a piece, 0 none, LOOK_OWN
u32 prev_open = 0;                 // the preview open: PREVIEW_ARMOR, PREVIEW_WEAPON, PREVIEW_CAT, 0 none
bool view_kept = false;            // (0.4.65) the Smithy's view is the try-on's while the hunter's preview is open
u8 view_saved = 0;                 //          and the menu's, for when it shuts
std::vector<int> prev_worn;        // what the preview wears, by part (-1 not yet known)
u64 sel_heard = 0;
u32 cats_redress = 0;              // (0.4.58) frames left to dress the area's cats again (their looks written)
std::map<u32, u32> palico_original;   // kind << 16 | id -> the piece's own model

// ── shared with the app's thread (lock) ──────────────────────────────────────────────────────────────────────────
int sel_shared = SEL_NONE, sel_serial = 0, sel_who_shared = 0;
bool sel_app = false;
std::string sel_text;

bool SelectorUp() { return sel != SEL_NONE; }
// (0.4.65) The entry (who to dress) is up: the Smithy's menu is its list, a direct menu for a tap (zax_menu_cursor.inc)
bool EntryListUp() { return sel == SEL_ENTRY; }

void SelPublish() {
    std::lock_guard guard(lock);
    sel_shared = sel;
    sel_who_shared = sel_who;
}

// ── the cats ─────────────────────────────────────────────────────────────────────────────────────────────────────
/// The cats there are: the main one's record, then the second's (0 none).
u32 CatRecord(RCtx* ctx, int which) {
    const u32 save = rd32(ctx, ITEM_BOX_OWNER);
    if (!HeapPointer(save) || CallGame(ctx, FN_CAT_MAIN_ACTIVE, {}) == 0) return 0;
    const u32 record = which == 1 ? CallGame(ctx, FN_CAT_MAIN, {save}) : which == 2 ? CallGame(ctx, FN_CAT_SECOND, {}) : 0;
    return HeapPointer(record) && P().GuestMapped(record, CAT_RECORD) ? record : 0;
}

u32 PalicoRecordAt(u32 kind, u32 id) {
    const u32 table = kind == 2 ? static_cast<u32>(PALICO_WEAPONS) : kind == 1 ? static_cast<u32>(PALICO_HELMS)
                                                                         : static_cast<u32>(PALICO_ARMOR);
    return table + id * PALICO_SIZE[kind];
}

/// A palico piece's model (its record + 0), as the game has it now; 0 none.
u32 PalicoModel(RCtx* ctx, u32 kind, u32 id) {
    if (kind >= PALICO_KINDS || id >= PALICO_COUNT[kind]) return 0;
    const u32 at = PalicoRecordAt(kind, id);
    return P().GuestMapped(at, 2) ? rd16(ctx, at) : 0;
}

/// The piece was had once (the save's palico bits, the first of FUN_00c2268c's arrays).
bool PalicoHad(RCtx* ctx, u32 save, u32 kind, u32 id) {
    const int first = static_cast<s16>(rd16(ctx, PALICO_HAD_AT + 2 * kind));
    const u32 bit = static_cast<u32>(first) + id;
    return (rd8(ctx, save + SAVE_DATA + PALICO_HAD + (bit >> 3)) >> (bit & 7) & 1) != 0;
}

std::string CatName(RCtx* ctx, u32 record) {
    std::string out;
    for (u32 i = 0; i < CAT_NAME_CHARS; ++i) {
        const u32 c = rd16(ctx, record + 2 * i);
        if (c == 0) break;
        if (c < 0x80) out += static_cast<char>(c);
        else if (c < 0x800) out += static_cast<char>(0xc0 | c >> 6), out += static_cast<char>(0x80 | (c & 0x3f));
        else out += static_cast<char>(0xe0 | c >> 12), out += static_cast<char>(0x80 | (c >> 6 & 0x3f)),
             out += static_cast<char>(0x80 | (c & 0x3f));
    }
    return out;
}

/// The cats' looks into the game's tables (its pieces' models), as LayeredApply does the hunter's: from `wanted`, the
/// app's choices of types 30-32 (30 + kind; a look of the same kind, 0 none for a helm or an armour). Each piece has its
/// own model back when its look goes. Only in a town with no menu open (LayeredStep's); the area's cats dressed after.
void PalicoLooksApply(RCtx* ctx, const std::vector<LookChoice>& wanted) {
    std::map<u32, u32> want;   // key -> model
    for (const LookChoice& l : wanted) {
        if (l.type < static_cast<int>(PALICO_TYPE) || l.type >= static_cast<int>(PALICO_TYPE + PALICO_KINDS)) continue;
        const u32 kind = static_cast<u32>(l.type) - PALICO_TYPE, id = static_cast<u32>(l.id);
        if (id == 0 || id >= PALICO_COUNT[kind] || l.look < 0 || static_cast<u32>(l.look) >= PALICO_COUNT[kind]) continue;
        if (l.look == 0 && kind == 2) continue;   // (a cat's weapon always has one)
        const u32 key = kind << 16 | id;
        if (!palico_original.count(key)) palico_original[key] = PalicoModel(ctx, kind, id);
        const u32 look = static_cast<u32>(l.look), look_key = kind << 16 | look;
        const auto own = palico_original.find(look_key);
        want[key] = look == 0 ? 0 : own != palico_original.end() ? own->second : PalicoModel(ctx, kind, look);
    }
    bool changed = false;
    for (auto it = palico_original.begin(); it != palico_original.end();) {
        const u32 kind = it->first >> 16, id = it->first & 0xffff, at = PalicoRecordAt(kind, id);
        const auto w = want.find(it->first);
        const u32 model = w != want.end() ? w->second : it->second;
        if (P().GuestMapped(at, 2) && rd16(ctx, at) != model) wr16(ctx, at, static_cast<u16>(model)), changed = true;
        it = w != want.end() ? std::next(it) : palico_original.erase(it);
    }
    if (changed) {
        cats_redress = 2;
        LogInfo("zax mods: the cats' layered gear, {} looks worn", want.size());
    }
}

/// The cats' pieces with their own models in the tables (the screen shows each piece by itself); the looks back later.
void PalicoPristine(RCtx* ctx) {
    for (const auto& [key, model] : palico_original) {
        const u32 at = PalicoRecordAt(key >> 16, key & 0xffff);
        if (P().GuestMapped(at, 2)) wr16(ctx, at, static_cast<u16>(model));
    }
    palico_original.clear();
}

/// The cats in the area take their records again (the mod's felyne_redress), once the town is free.
void CatsRedress(RCtx* ctx) {
    if (cats_redress == 0 || !InTownFree(ctx)) return;
    if (--cats_redress != 0) return;   // (a frame after the tables: the game's own frame between)
    const u32 town = rd32(ctx, LOBBY_MAIN);
    if (!HeapPointer(town)) return;
    if (const u32 main = CatRecord(ctx, 1)) {
        if (const u32 actor = CallGame(ctx, FN_CAT_TOWN_ACTOR, {town, 0}); HeapPointer(actor)) CallGame(ctx, FN_CAT_DRESS, {town, actor, main});
        if (const u32 second = CatRecord(ctx, 2))
            if (const u32 actor = CallGame(ctx, FN_CAT_SECOND_ACTOR, {town}); HeapPointer(actor)) CallGame(ctx, FN_CAT_DRESS, {town, actor, second});
    }
}

// ── what the screen shows ────────────────────────────────────────────────────────────────────────────────────────
/// The look chosen for the piece (type, id): a piece, 0 none, LOOK_OWN its own.
int ChosenLook(u32 type, u32 id) {
    std::lock_guard guard(layered_lock);
    for (const LookChoice& l : layered_wanted)
        if (static_cast<u32>(l.type) == type && static_cast<u32>(l.id) == id) return l.look;
    return LOOK_OWN;
}

/// The screen's lines for character `who` (0 the hunter, 1-2 a cat): for each part, the piece worn and the look chosen,
/// then the looks (a tree of single pieces for ZaxTreeModel: the pieces had once or in the box, one a model, and for an
/// armour part «no piece»), rarity by rarity. Empty: nothing to show.
std::string LooksText(RCtx* ctx, int who) {
    sel_parts.clear();
    const u32 equipment = Equipment(ctx), save = rd32(ctx, ITEM_BOX_OWNER);
    if (equipment == 0 || !HeapPointer(save)) return {};
    auto clean = [](std::string text) {
        for (char& ch : text) if (ch == '\t' || ch == '\n') ch = ' ';
        return text;
    };
    struct Look {
        u32 id, rarity;
        std::string name;
    };
    std::string text;
    if (who == 0) {
        const u32 hunter = TownHunter(ctx);
        const u32 status = hunter ? rd32(ctx, hunter + MOD_HUNTER_STATUS) : 0;
        if (!HeapPointer(status)) return {};
        const u32 data = save + SAVE_DATA, slots = std::min<u32>(CallGame(ctx, FN_BOX_SLOTS, {save, data}), MOST_BOX);
        text = "S 0 " + std::to_string(HUNTER_PARTS) + " 1\tCazador\n";
        for (u32 p = 0; p < HUNTER_PARTS; ++p) {
            const u32 at = p == 0 ? STATUS_WEAPON : ArmorWornAt(HUNTER_PART_TYPE[p]);
            const u32 type = rd8(ctx, status + at), worn = rd16(ctx, status + at + REF_ID);
            const bool weapon = p == 0;
            if (weapon ? type < FIRST_WEAPON || type > LAST_WEAPON : type != HUNTER_PART_TYPE[p]) return {};
            sel_parts.push_back({type, worn});
            const u32 count = GearCount(ctx, equipment, type);
            std::set<u32> offered{worn};
            for (u32 slot = 0; slot < slots; ++slot) {
                const u32 ref = data + BOX_AT + slot * GEAR_REF;
                if (rd8(ctx, ref) == type) offered.insert(rd16(ctx, ref + REF_ID));
            }
            for (u32 id = 1; id < count; ++id)
                if (CallGame(ctx, FN_GEAR_FLAG, {save, type, id, GEAR_HAD}) != 0) offered.insert(id);
            std::vector<Look> looks;
            std::set<u32> models;
            for (const u32 id : offered) {   // (one a model: the lowest id shows it; the worn piece always)
                const u32 record = id != 0 && id < count ? GearRecord(ctx, equipment, type, id) : 0;
                const u32 m = record ? GearModels(ctx, type, record) : 0;
                if (record == 0 || m == 0 || (id != worn && models.count(m))) continue;
                std::string name = clean(GearName(ctx, type, id));
                if (name.empty()) continue;
                models.insert(m);
                looks.push_back({id, static_cast<u32>(std::max(0, GearRarity(ctx, equipment, type, record))), name});
            }
            const u32 none = weapon ? 0 : count;   // («no piece»: an id past the part's own, for the app)
            if (!weapon) looks.push_back({none, 0, "Sin pieza"});
            std::stable_sort(looks.begin(), looks.end(), [](const Look& a, const Look& b) { return a.rarity < b.rarity; });
            text += "P " + std::to_string(p) + " " + std::to_string(type) + " " + std::to_string(worn) + " " +
                    std::to_string(ChosenLook(type, worn)) + " " + std::to_string(none) + "\t" + HUNTER_PART_NAME[p] + "\n";
            text += "T " + std::to_string(type) + " 0 " + std::to_string(count + 1) + " 0 1\n";
            std::string order = "O";
            for (const Look& l : looks) {
                text += "W " + std::to_string(l.id) + " " + std::to_string(std::min<u32>(l.rarity, 9)) + " 0 0 0 0 0 0 0 0 " +
                        std::to_string(6 | (l.id == worn ? 1 : 0)) + " 0 0 0 0\t" + l.name + "\n";
                order += " " + std::to_string(l.id);
            }
            text += order + "\n";
        }
        return text;
    }
    const u32 record = CatRecord(ctx, who);
    if (record == 0) return {};
    std::string name = clean(CatName(ctx, record));
    text = "S " + std::to_string(who) + " " + std::to_string(CAT_PARTS) + " 0\t" + (name.empty() ? "Camarada" : name) + "\n";
    for (u32 p = 0; p < CAT_PARTS; ++p) {
        const u32 kind = CAT_PART_KIND[p], type = PALICO_TYPE + kind, worn = rd16(ctx, record + CAT_PART_AT[kind]);
        sel_parts.push_back({type, worn});
        std::vector<Look> looks;
        std::set<u32> models;
        for (u32 id = 1; id < PALICO_COUNT[kind]; ++id) {
            if (id != worn && !PalicoHad(ctx, save, kind, id)) continue;
            const u32 m = PalicoModel(ctx, kind, id);
            if (m == 0 || (id != worn && models.count(m))) continue;
            std::string piece = clean(GameMessage(ctx, PALICO_NAMES + kind, id));
            if (piece.empty()) continue;
            models.insert(m);
            looks.push_back({id, PalicoRarity(ctx, kind, id), piece});
        }
        const bool may_none = kind != 2;
        const u32 none = may_none ? PALICO_COUNT[kind] : 0;
        if (may_none) looks.push_back({none, 0, "Sin pieza"});
        std::stable_sort(looks.begin(), looks.end(), [](const Look& a, const Look& b) { return a.rarity < b.rarity; });
        text += "P " + std::to_string(p) + " " + std::to_string(type) + " " + std::to_string(worn) + " " +
                std::to_string(ChosenLook(type, worn)) + " " + std::to_string(none) + "\t" + CAT_PART_NAME[p] + "\n";
        text += "T " + std::to_string(type) + " 0 " + std::to_string(PALICO_COUNT[kind] + 1) + " 0 1\n";
        std::string order = "O";
        for (const Look& l : looks) {
            text += "W " + std::to_string(l.id) + " " + std::to_string(std::min<u32>(l.rarity, 9)) + " 0 0 0 0 0 0 0 0 " +
                    std::to_string(6 | (l.id == worn ? 1 : 0)) + " 0 0 0 0\t" + l.name + "\n";
            order += " " + std::to_string(l.id);
        }
        text += order + "\n";
    }
    return text;
}

// ── the preview ──────────────────────────────────────────────────────────────────────────────────────────────────
/// What part `p` wears on the preview: the look under the cursor (its part), else the one chosen, else the piece worn.
u32 PreviewPiece(u32 p) {
    const LookPart& part = sel_parts[p];
    int look = p == sel_part && sel_look != LOOK_NONE_YET ? sel_look : ChosenLook(part.type, part.worn);
    if (look == LOOK_OWN || look < 0) return part.worn;
    const bool weapon = part.type >= FIRST_WEAPON && part.type <= LAST_WEAPON;
    if (look == 0 && (weapon || part.type == PALICO_TYPE + 2)) return part.worn;   // (a weapon is always there)
    return static_cast<u32>(look);
}

u32 PreviewModeFor(u32 p) {
    if (sel_who != 0) return PREVIEW_CAT;
    return p == 0 ? PREVIEW_WEAPON : PREVIEW_ARMOR;
}

void PreviewShut(RCtx* ctx, u32 obj) {
    if (view_kept) {   // (0.4.65) the menu's view back
        wr8(ctx, obj + ST + ST_VIEW, view_saved);
        view_kept = false;
    }
    if (prev_open == PREVIEW_CAT) {
        CallGame(ctx, FN_CAT_TRY_ON_CLOSE, {obj, 1});
        CallGame(ctx, FN_FRAME_CLOSE, {obj + OBJ_FRAME});
    } else if (prev_open != 0) {
        PreviewClose(ctx, obj);
    }
    prev_open = 0;
}

/// The game's own preview of the character, in the mode of part `p` (a hunter's armour or weapon, a cat).
void PreviewStart(RCtx* ctx, u32 obj, u32 p) {
    const u32 mode = PreviewModeFor(p);
    PreviewShut(ctx, obj);
    prev_worn.assign(sel_parts.size(), -1);
    if (mode == PREVIEW_CAT) {
        const u32 record = CatRecord(ctx, sel_who);
        if (record == 0) return;
        GuestScratch copy(ctx, CAT_RECORD);
        for (u32 i = 0; i < CAT_RECORD; i += 4) wr32(ctx, copy.at + i, rd32(ctx, record + i));
        CallGame5(ctx, FN_CAT_TRY_ON, {obj, CAT_TRY_NOTHING, 0, copy.at}, CAT_TRY_BIG);
        CallGame(ctx, FN_FRAME_BIND, {obj + OBJ_FRAME});
        CallGame(ctx, FN_FRAME_SHOW, {obj + OBJ_FRAME, 1});
        CallGame(ctx, FN_FRAME_RESET, {obj + OBJ_FRAME});
    } else {
        const u32 hunter = TownHunter(ctx);
        const u32 status = hunter ? rd32(ctx, hunter + MOD_HUNTER_STATUS) : 0;
        if (!HeapPointer(status)) return;
        GuestScratch ref(ctx, GEAR_REF);
        const u32 from = status + (mode == PREVIEW_WEAPON ? STATUS_WEAPON : STATUS_ARMOR);
        for (u32 i = 0; i < GEAR_REF; i += 4) wr32(ctx, ref.at + i, rd32(ctx, from + i));
        CallGame(ctx, FN_MODEL_OPEN, {obj, ref.at, mode});
    }
    prev_open = mode;
    LogInfo("smithy looks: the preview of {} open ({})", sel_who == 0 ? "the hunter" : "a cat",
            mode == PREVIEW_CAT ? "the palico list's" : mode == PREVIEW_WEAPON ? "its weapon" : "its armour");
}

/// Every update of the screen: the preview's own controls, and, once its last load has ended, what changed put on.
void PreviewFrame(RCtx* ctx, u32 obj, u32 st) {
    if (prev_open != PreviewModeFor(sel_part)) PreviewStart(ctx, obj, sel_part);
    if (prev_open == 0 || sel_parts.empty()) return;
    const u32 equipment = Equipment(ctx);
    if (equipment == 0) return;
    if (prev_open == PREVIEW_CAT) {
        CallGame(ctx, FN_CAT_TRY_ON_TURN, {obj, 1});
        const u32 actor = rd32(ctx, obj + OBJ_CAT_ACTOR), record = CatRecord(ctx, sel_who);
        if (!HeapPointer(actor) || record == 0 || CallGame(ctx, FN_CAT_TRY_ON_READY, {obj}) == 0) return;
        bool changed = false;
        for (u32 p = 0; p < sel_parts.size(); ++p) changed |= prev_worn[p] != static_cast<int>(PreviewPiece(p));
        if (!changed) return;
        GuestScratch copy(ctx, CAT_RECORD);
        for (u32 i = 0; i < CAT_RECORD; i += 4) wr32(ctx, copy.at + i, rd32(ctx, record + i));
        for (u32 p = 0; p < sel_parts.size(); ++p) {
            const u32 piece = PreviewPiece(p);
            wr16(ctx, copy.at + CAT_PART_AT[sel_parts[p].type - PALICO_TYPE], static_cast<u16>(piece));
            prev_worn[p] = static_cast<int>(piece);
        }
        CallGame(ctx, FN_CAT_DRESS, {obj, actor, copy.at});
        if (const u32 status = rd32(ctx, actor + CAT_ACTOR_STATUS); HeapPointer(status)) {
            wr32(ctx, status + CAT_SETTLE_A, CAT_SETTLE);
            wr32(ctx, status + CAT_SETTLE_B, CAT_SETTLE);
            wr8(ctx, status + 1, 0);
            wr8(ctx, status + 5, 0);
        }
        return;
    }
    CallGame(ctx, FN_MODEL_INPUT, {obj});
    // (0.4.59) The try-on's camera works only on the forge's try-on view (FUN_009fc714: the state's view, + 0x1bc, 3);
    // on any other it sets the model's draw mode (its status + 0x93d2) to 2, the model not drawn: the hunter was a
    // black frame here, the Smithy's menu's view not that one. And the model's mode the try-on's own (4, as FUN_009edcb4
    // leaves it: FUN_00b09c90) every frame.
    // (0.4.65, Zax: «quisiera que cuando se ponga cazador se le pueda ver») The view was lent for the camera's call only,
    // so the Smithy drew its frame with the menu's view: the hunter came out with the try-on's camera over the whole
    // picture, too near to be seen (his apron's cloth across the screen in Zax's video). It stays the try-on's while his
    // preview is open, as the forge's own try-on tab keeps it; the menu's view is back when the preview shuts.
    if (!view_kept) {
        view_saved = static_cast<u8>(rd8(ctx, st + ST_VIEW));
        view_kept = true;
    }
    wr8(ctx, st + ST_VIEW, static_cast<u8>(VIEW_MODEL));
    CallGame(ctx, FN_MODEL_CAMERA, {obj, st, prev_open == PREVIEW_WEAPON ? MODEL_WEAPON : MODEL_ARMOR});
    const u32 model = rd32(ctx, obj + OBJ_MODEL);
    if (HeapPointer(model)) CallGame(ctx, FN_MODEL_DRAWN, {model, MODEL_DRAWN});
    if (!HeapPointer(model) || CallGame(ctx, FN_MODEL_READY, {obj, model}) == 0) return;
    bool changed = false;
    for (u32 p = 0; p < sel_parts.size(); ++p) {
        const u32 piece = PreviewPiece(p);
        if (prev_worn[p] == static_cast<int>(piece)) continue;
        GuestScratch ref(ctx, GEAR_REF);
        CallGame(ctx, FN_MAKE_RECORD, {equipment, ref.at, sel_parts[p].type, piece});
        if (p == 0) CallGame(ctx, FN_HUNTER_WEAPON, {model, ref.at, 1});
        else CallGame(ctx, FN_HUNTER_EQUIP, {model, ref.at});
        prev_worn[p] = static_cast<int>(piece);
        changed = true;
    }
    if (changed) CallGame(ctx, FN_HUNTER_LOAD, {LOBBY_HUNTER_LOADER, model});
}

// ── the entry: the Smithy's own menu, lent ───────────────────────────────────────────────────────────────────────
std::u16string EntryLabel(RCtx* ctx, u32 line) {
    if (line == 0) return u"Cazador";
    std::u16string label = line == 1 ? u"Camarada" : u"Camarada 2";
    if (const u32 record = CatRecord(ctx, static_cast<int>(line))) {
        std::u16string name;
        for (u32 i = 0; i < CAT_NAME_CHARS; ++i) {
            const u16 c = static_cast<u16>(rd16(ctx, record + 2 * i));
            if (c == 0) break;
            name += static_cast<char16_t>(c);
        }
        if (!name.empty()) label += u": " + name;
    }
    return label;
}

void EntryTexts(RCtx* ctx, u32 obj, u32 st) {
    for (u32 i = 0; i < sel_entries; ++i) PaneText(ctx, LineRef(ctx, obj, i), EntryLabel(ctx, i).c_str());
    PaneText(ctx, LineRef(ctx, obj, COPY_LINE), EntryLabel(ctx, rd8(ctx, st + ST_CURSOR_ROW)).c_str());
    WithSlot(ctx, ENTRY_HELP, [&] { CallGame(ctx, FN_HELP, {1, FILE_LOBBY, SLOT_ALONE}); });
}

/// The Smithy's menu becomes the entry: its count and lines (ItemBox's «Cambiar aspecto» until our texts are on them),
/// its cursor on the first; drawn again by the Smithy's tail (its menu shown marked as another).
void EntryShow(RCtx* ctx, u32 obj, u32 st, u32 row) {
    wr8(ctx, MENU_COUNTS + sel_menu, static_cast<u8>(sel_entries));
    for (u32 i = 0; i < 7; ++i) {
        const u32 at = MENU_LINES + 28 * sel_menu + 4 * i;
        if (i < sel_entries) wr16(ctx, at, FILE_ITEM_BOX), wr16(ctx, at + 2, CHANGE_LOOK);
        else wr32(ctx, at, sel_lines_saved[i]);
    }
    const u32 cur = st + ST_CURSOR;
    wr8(ctx, cur, 0);
    wr8(ctx, cur + 1, static_cast<u8>(row));
    wr8(ctx, cur + 2, 1);
    wr8(ctx, cur + 3, static_cast<u8>(sel_entries));
    wr16(ctx, cur + 4, static_cast<u16>(row));
    wr32(ctx, cur + 8, 0xffffffffu);   // (no sound of its own on A: the screen's)
    wr32(ctx, cur + 0xc, 4);
    wr32(ctx, cur + 0x10, 4);
    wr32(ctx, cur + 0x14, 0);
    wr8(ctx, obj + OBJ_MENU_SHOWN, static_cast<u8>(MENU_AGAIN));
    CallGame(ctx, FN_MENU_SET, {obj, sel_menu, row, 0xff});
}

/// The line chosen (LineStep): the screen's entry, in the Smithy's state 3.
void SelectorOpen(RCtx* ctx, u32 obj, u32 st, u32 menu, u32 own) {
    sel_menu = menu;
    sel_own = own;
    sel_count_saved = static_cast<u8>(rd8(ctx, MENU_COUNTS + menu));
    for (u32 i = 0; i < 7; ++i) sel_lines_saved[i] = rd32(ctx, MENU_LINES + 28 * menu + 4 * i);
    for (u32 i = 0; i < CURSOR_SIZE; ++i) sel_cursor_saved[i] = static_cast<u8>(rd8(ctx, st + ST_CURSOR + i));
    sel_entries = 1 + (CatRecord(ctx, 1) ? 1 : 0) + (CatRecord(ctx, 1) && CatRecord(ctx, 2) ? 1 : 0);
    sel = SEL_ENTRY;
    sel_who = 0;
    sel_heard = updates;
    EntryShow(ctx, obj, st, 0);
    SelPublish();
    LogInfo("smithy looks: the entry ({} lines)", sel_entries);
}

/// Back to the Smithy's own menu, as it was (its tables, its cursor on the line), state 1.
void SelectorClose(RCtx* ctx, u32 obj, u32 st) {
    PreviewShut(ctx, obj);
    wr8(ctx, MENU_COUNTS + sel_menu, sel_count_saved);
    for (u32 i = 0; i < 7; ++i) wr32(ctx, MENU_LINES + 28 * sel_menu + 4 * i, sel_lines_saved[i]);
    for (u32 i = 0; i < CURSOR_SIZE; ++i) wr8(ctx, st + ST_CURSOR + i, sel_cursor_saved[i]);
    wr8(ctx, obj + OBJ_MENU_SHOWN, static_cast<u8>(MENU_AGAIN));
    CallGame(ctx, FN_MENU_SET, {obj, sel_menu, rd8(ctx, st + ST_CURSOR_ROW), 0xff});
    wr8(ctx, st, static_cast<u8>(STATE_CHOOSE));
    sel = SEL_NONE;
    sel_parts.clear();
    SelPublish();
    {
        std::lock_guard guard(layered_lock);
        layered_dirty = true;   // (the looks into the tables again once the town is free)
    }
    LogInfo("smithy looks: closed, back to the menu");
}

/// The screen ended from whatever level (its line no longer wanted): the Smithy's menu back.
void SelectorEnd(RCtx* ctx, u32 obj, u32 st) {
    if (sel != SEL_NONE) SelectorClose(ctx, obj, st);
}

/// The Smithy is closing or gone: only the tables lent are given back (the Smithy takes its own screens down).
void SelectorReset(RCtx* ctx) {
    if (sel == SEL_NONE) return;
    wr8(ctx, MENU_COUNTS + sel_menu, sel_count_saved);
    for (u32 i = 0; i < 7; ++i) wr32(ctx, MENU_LINES + 28 * sel_menu + 4 * i, sel_lines_saved[i]);
    sel = SEL_NONE;
    prev_open = 0;
    view_kept = false;
    sel_parts.clear();
    SelPublish();
    std::lock_guard guard(layered_lock);
    layered_dirty = true;
}

/// A character chosen in the entry: the menu away, the tables the game's own, its looks to the app, its preview.
void LooksOpen(RCtx* ctx, u32 obj, int who) {
    LayeredPristine(ctx);
    PalicoPristine(ctx);
    std::string text = LooksText(ctx, who);
    if (text.empty() || sel_parts.empty()) {
        Play(ctx, SOUND_ERROR);
        return;
    }
    Play(ctx, SOUND_DECIDE);
    CallGame(ctx, FN_MENU_SET, {obj, NO_MENU, 0, 0});
    sel_who = who;
    sel_part = who == 0 ? 1 : 0;
    sel_look = LOOK_NONE_YET;
    sel = SEL_LOOKS;
    sel_heard = updates;
    {
        std::lock_guard guard(lock);
        sel_text = std::move(text);
        ++sel_serial;
        keys.clear();
        orders.clear();
        modal = false;
    }
    SelPublish();
    WithSlot(ctx, LOOKS_HELP, [&] { CallGame(ctx, FN_HELP, {1, FILE_LOBBY, SLOT_ALONE}); });
    LogInfo("smithy looks: {} ({} parts)", who == 0 ? "the hunter" : "a cat", sel_parts.size());
}

/// From the looks back to the entry, the cursor on that character.
void LooksBack(RCtx* ctx, u32 obj, u32 st) {
    PreviewShut(ctx, obj);
    const u32 row = static_cast<u32>(sel_who);
    sel = SEL_ENTRY;
    sel_parts.clear();
    EntryShow(ctx, obj, st, row < sel_entries ? row : 0);
    SelPublish();
    Play(ctx, SOUND_CANCEL);
    LogInfo("smithy looks: back to the entry");
}

/// Every update of the Smithy while the screen is up (its state 3): the entry's turn of the menu, or the looks'.
void SelectorStep(RCtx* ctx, u32 obj, u32 st) {
    bool app;
    std::vector<Order> now;
    int serial;
    {
        std::lock_guard guard(lock);
        app = sel_app;
        sel_app = false;
        now.swap(orders);
        serial = sel_serial;
    }
    if (app) sel_heard = updates;
    if (sel == SEL_ENTRY) {
        EntryTexts(ctx, obj, st);
        const u32 got = CallGame(ctx, FN_CURSOR, {obj, st + ST_CURSOR, 0});
        const u32 row = rd8(ctx, st + ST_CURSOR_ROW);
        wr16(ctx, st + ST_CURSOR + 4, static_cast<u16>(row));   // (0.4.65: the index a tap's menu reads, with the row)
        CallGame(ctx, FN_MENU_SET, {obj, sel_menu, row, 0xff});
        if (got == 2) SelectorClose(ctx, obj, st);
        else if (got == 1) LooksOpen(ctx, obj, static_cast<int>(row));
        return;
    }
    if (updates - sel_heard > LINE_SILENT_FRAMES) {   // (the app's screen is gone: the Smithy's menu back)
        LogInfo("smithy looks: the app does not answer");
        SelectorClose(ctx, obj, st);
        return;
    }
    for (const Order& o : now) {
        if ((o.serial & 0x7fff) != (serial & 0x7fff)) continue;
        if (o.kind == 10 && o.way >= 0 && static_cast<u32>(o.way) < sel_parts.size()) {   // the cursor's look, its part
            sel_part = static_cast<u32>(o.way);
            sel_look = o.id;
            if (o.sound != 0) Play(ctx, static_cast<u32>(o.sound));
        } else if (o.kind == 11) {   // a look chosen (the app's): the preview follows it
            if (o.sound != 0) Play(ctx, static_cast<u32>(o.sound));
        } else if (o.kind == 4 && o.sound != 0) {
            Play(ctx, static_cast<u32>(o.sound));
        } else if (o.kind == 13) {
            LooksBack(ctx, obj, st);
            return;
        }
    }
    // the keys: B back to the entry; the rest the app's (its cursor, A, X the next part, Y its own look)
    const u32 dirs = CallGame(ctx, FN_DIRS, {obj});
    const u32 rows = HeldRows(ctx, dirs);
    auto pressed = [&](u32 bits) { return CallGame(ctx, FN_PRESSED, {obj, bits}) != 0; };
    if (pressed(BUTTON_B)) {
        LooksBack(ctx, obj, st);
        return;
    }
    if (pressed(BUTTON_A)) Key('A', 0);
    else if (pressed(BUTTON_X)) Key('X', 0);
    else if (pressed(BUTTON_Y)) Key('Y', 0);
    else if (dirs & DIR_UP) Key('U', rows);
    else if (dirs & DIR_DOWN) Key('D', rows);
    else if (dirs & DIR_LEFT) Key('L', 1);
    else if (dirs & DIR_RIGHT) Key('R', 1);
    PreviewFrame(ctx, obj, st);
}

}  // namespace SmithyTree
