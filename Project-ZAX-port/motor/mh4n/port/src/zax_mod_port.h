// (0.4.44, Project Zax) the mod (code under GPL-3.0 carried to the port: see THIRD_PARTY_NOTICES)
// in the port's own code: its features without the mod in the game, and so without recompiling anything. Each is off
// until the player turns it on in Ajustes › Mods › Gestionar mods (ZaxPanel, approved by Zax:
// docs/propuestas/2026-11-24-mods-en-nuestro-codigo.png and 2026-11-24-mods-iconos.png).
//
// Included in hooks.cpp's private namespace, after zax_mod.h. The addresses are USA v1.3.0's: the mod's own
// (the EUR update's) carried by its version map (core/game/executable/generated/versions/usa_update.json, whose SHA-256
// is the USA update's executable, a6d5278c...), and each read where the game's code uses it (Zax's executable, studied
// in place: nothing of it is copied).
//
// What runs where:
//   - the fast talk (FastTalkPad, from sMhPad::update, after the game's): while the app's button «Diálogo rápido» is
//     held in a conversation, the button that goes on (B) is pressed every other frame for the conversation's window,
//     as the mod's fast_text does (interface/fast_text/fast_text.s), and never at the message's end: the window then
//     waits for the player, so nothing after the conversation (a menu, a question) ever sees a press of ours;
// (mh4n/native_calls.h: included at the top of hooks.cpp, outside its namespaces)

/// Runs `step` with the guest's registers and flags as they were (the game's function called next must see them).
template <typename Step>
void KeepingRegisters(RCtx* ctx, Step step) {
    std::remove_reference_t<decltype(ctx->r)> before;  // (r0..r15)
    std::memcpy(before, ctx->r, sizeof before);
    const u32 n = ctx->fn, z = ctx->fz, c = ctx->fc, v = ctx->fv, next = ctx->expect_next;
    step();
    std::memcpy(ctx->r, before, sizeof before);
    ctx->fn = n, ctx->fz = z, ctx->fc = c, ctx->fv = v, ctx->expect_next = next;
}

/// The local hunter's address in the guest (0 before there is one), where his weapon does not matter
inline u32 HunterHere(RCtx* ctx) {
    int unused_weapon = -1;
    return LocalHunter(ctx, &unused_weapon);
}

// ── the fast talk ─────────────────────────────────────────────────────────────────────────────────────────────────
// FUN_005a92e8, the conversation window's update (the mod's message_update, FUN_005a9310), gets the GUI's buttons
// pressed this frame from its callers ((*0x010572e0) + 0x348, the pad the menus read) and runs the typewriter of the
// message at 0x01096630 (+0x10; its current command at +0x124, the command's kind in its low half-word). With B
// (0x20) it goes on: the page shown at once while it is being written (FUN_00ae4b54), the next page at a page's end
// (kind 0x0a). Kind 0x16 is the message's end (FUN_00ae4884's state 4, the update's result 3): there B moves the window
// on to the message's next line, which the mod never presses and neither do we.
GameAddr PAD_CONTROL{0x010572e0};      // sMhPad*: the pad whose GUI words the menus read
GameAddr MESSAGE_WINDOW{0x01096630};   // the conversation's message (+0x10 its typewriter)
constexpr u32 PAD_GUI_PRESSED = 0x348;
constexpr u32 GUI_BUTTON_B = 0x20;
constexpr u32 MESSAGE_COMMAND = 0x10 + 0x124;  // the typewriter's current command*
constexpr u32 COMMAND_MESSAGE_END = 0x16;
std::atomic<bool> fast_talk_held{false};  // SetFastTalkHeld: the app's button «Diálogo rápido»
u32 fast_talk_frames = 0;

void FastTalkPad(RCtx* ctx) {
    const bool talking = dialog_drawn_at != 0 && frames - dialog_drawn_at <= 2;
    if (!fast_talk_held.load(std::memory_order_relaxed) || !talking || OneScreen::ConfirmationOpen(ctx)) {
        fast_talk_frames = 0;
        return;
    }
    const u32 command = rd32(ctx, MESSAGE_WINDOW + MESSAGE_COMMAND);
    if (command == 0 || (command & 3) != 0 || !P().GuestMapped(command, 4)) return;  // (no message: its end)
    const u32 word = rd32(ctx, command);
    if ((word & 0x80000000u) != 0 || (word & 0xffff) == COMMAND_MESSAGE_END) return;  // (the end: the player's)
    // every other frame, so that each page shows for two frames at least (as the mod's)
    if ((fast_talk_frames++ & 1) != 0) return;
    const u32 pad = rd32(ctx, PAD_CONTROL);
    if (!HeapPointer(pad)) return;
    wr32(ctx, pad + PAD_GUI_PRESSED, rd32(ctx, pad + PAD_GUI_PRESSED) | GUI_BUTTON_B);
}

// ── a talk that asks ────────────────────────────────────────────
// (0.0.1, Zax: «ese caravanero con pad izquierda y derecha, encargada de gremio no nada de pad») What tells a question
// (the Caravaneer's «Yes / No») from a line anyone says, by what the game itself holds, never by how long the talk has
// been left waiting:
//   - the yes / no plates are bound, in whichever of ui006's button slots (OneScreen::AnswerPlates); or
//   - the message's typewriter has been waiting 1.5 s on a command that is neither a page's end nor the message's: a
//     line waits only on those two (FastTalkPad above), so a wait on anything else is the message's own choice.
// Neither has been seen on the phone in a question yet. So each time a talk has waited half a second the log says, once,
// where it waits and what the frame drew («talk: waits…»): one read of log.txt after a question settles which it is.
constexpr u32 COMMAND_PAGE_END = 0x0a;
bool TalkAsks(RCtx* ctx, bool talking) {
    static u32 at = 0;            // the typewriter's command, last frame
    static u64 since = 0;         // since when it has been that one
    static bool moved = false;    // it went from one command to another in this talk (not a pointer left from before)
    static bool told = false;     // this wait is in the log already
    static int lines = 0;
    const u64 now = HostNs();
    if (!talking) {
        at = 0, since = 0, moved = told = false, talk_drawn_count = 0;
        return false;
    }
    const u32 command = rd32(ctx, MESSAGE_WINDOW + MESSAGE_COMMAND);
    const bool mapped = command != 0 && (command & 3) == 0 && P().GuestMapped(command, 4);
    const u32 word = mapped ? rd32(ctx, command) : 0;
    const u32 kind = word & 0xffff;
    if (command != at) {
        if (at != 0) moved = true;
        at = command, since = now, told = false;
    }
    const bool line_end = !mapped || (word & 0x80000000u) != 0 || kind == COMMAND_PAGE_END || kind == COMMAND_MESSAGE_END;
    const u32 plates = OneScreen::AnswerPlates(ctx);
    // (0.0.5b, Zax's log of 0.0.5b: the Caravaneer's «Sí / No» waits on the message's end, 0x16, as any line does; its
    // commands are records of four words, the kind and its argument: «01 1D7 · 40000005 · 01 1D8 · 16») A line's end
    // needs nothing more; a question's end names its choice: the end's own argument. A question = the message's end
    // with an argument, left waiting 1.5 s (the player reading it).
    u32 end_arg = 0;
    if (mapped && kind == COMMAND_MESSAGE_END && P().GuestMapped(command, 16))
        end_arg = rd32(ctx, command + 4) | rd32(ctx, command + 8);
    const bool asks = (plates & 0x100) != 0 || (moved && !line_end && now - since >= 1'500'000'000ull) ||
                      (end_arg != 0 && now - since >= 1'500'000'000ull);
    // (0.0.4) the measure is done (0.0.1: TalkAsks): a few lines a session, no more (a player's log was full of them).
    // (0.0.5a, Zax, with the Caravaneer's «¿Te quieres unir a la caravana? Sí / No» and no pad under it) the waits of
    // 1.5 s and more, the ones a question makes, up to twelve a session: the start's own talks used up the six of 0.0.4
    if (!told && now - since >= 1'500'000'000ull && lines < 12) {
        told = true, ++lines;
        std::string drawn;
        for (int i = 0; i < talk_drawn_count; ++i)
            drawn += fmt::format(" {:08X}{}", talk_drawn[i].hash, talk_drawn[i].screen == 0 ? "" : talk_drawn[i].screen == 7 ? "t" : "?");
        // (0.0.5b, Zax's log of 0.0.5a: the Caravaneer's «Sí / No» waits on the message's end, 0x16, as any line does)
        // the twelve words before the one it waits on: the message's own choice, if it has one, is among them; a line's
        // and a question's side by side say which command it is
        std::string before;
        if (mapped && command >= 48 && P().GuestMapped(command - 48, 48))
            for (u32 a = command - 48; a < command; a += 4) before += fmt::format(" {:08X}", rd32(ctx, a));
        // (and the record it waits on with the one after: the end's argument, and what follows it)
        before += " |";
        if (mapped && P().GuestMapped(command, 32))
            for (u32 a = command; a < command + 32; a += 4) before += fmt::format(" {:08X}", rd32(ctx, a));
        LogInfo("talk: waits at {} (word {:08X}, moved {}), ui006 bound {} kinds {:08X}, plates drawn {}, asks {}; before{}; drew{}",
                !mapped ? std::string("no command") : fmt::format("kind {:02X}", kind), word, moved ? 1 : 0, plates >> 9 & 1,
                OneScreen::PromptKinds(ctx), talk_plate_at != 0 && frames - talk_plate_at <= 2 ? 1 : 0, asks ? 1 : 0,
                before.empty() ? std::string(" -") : before, drawn);
    }
    talk_drawn_count = 0;  // (the next frame's own)
    return asks;
}

// ── the blade's sharpness, read from the game (for the port's own gauge, zax_vitals.h) ─────────────────────────
GameAddr MOD_HEALTH_BINDER{0x01083edc};     // the HUD's health group*
GameAddr MOD_EQUIPMENT{0x00f3ed1c};         // the equipment data object of the getters*
GameAddr FN_MOD_PLAYER_GET{0x00af9a60};     // (sPlayer, index): the hunter
GameAddr FN_MOD_IS_GUNNER{0x00d04d84};      // (hunter, 1): nonzero with a bow or a bowgun
GameAddr FN_MOD_SHARPNESS_ENDS{0x002f0f14}; // (equipment, the weapon's type and id): seven s16, where each colour ends
GameAddr FN_MOD_PANE_REDRAW{0x00ae6b78};    // (group, pane): drawn again
constexpr u32 MOD_GAME_MODE = 0x2b, MOD_QUEST_MODE = 1, MOD_LOCAL_INDEX = 0x2f;
constexpr u32 MOD_SHOWN = 0x400, MOD_GROUP_FLAGS = 0x44;
constexpr u32 MOD_HUNTER_STATUS = 0xe30, MOD_HUNTER_WORK = 0xa29c, MOD_WEAPON = 0x1c0;
constexpr u32 MOD_LEVEL = 0x293, MOD_SHARPNESS = 0x294, MOD_CAP = 0x296;
constexpr int MOD_LEVELS = 7;
bool ModInQuest(RCtx* ctx) {
    const u32 control = rd32(ctx, GAME_CONTROL), hud = rd32(ctx, MOD_HEALTH_BINDER);
    return HeapPointer(control) && rd8(ctx, control + MOD_GAME_MODE) == MOD_QUEST_MODE && HeapPointer(hud) &&
           (rd32(ctx, hud + MOD_GROUP_FLAGS) & MOD_SHOWN) != 0;
}

/// This console's hunter with a blade: its work, its status in `*status`; 0 otherwise.
u32 ModBladeWork(RCtx* ctx, u32* status) {
    const u32 control = rd32(ctx, GAME_CONTROL), manager = rd32(ctx, SPLAYER);
    if (!HeapPointer(control) || !HeapPointer(manager)) return 0;
    const s32 index = static_cast<s8>(rd8(ctx, control + MOD_LOCAL_INDEX));
    const u32 hunter = CallGame(ctx, FN_MOD_PLAYER_GET, {manager, static_cast<u32>(index)});
    if (!HeapPointer(hunter)) return 0;
    *status = rd32(ctx, hunter + MOD_HUNTER_STATUS);
    const u32 work = rd32(ctx, hunter + MOD_HUNTER_WORK);
    if (!HeapPointer(*status) || !HeapPointer(work)) return 0;
    return CallGame(ctx, FN_MOD_IS_GUNNER, {hunter, 1}) == 0 ? work : 0;
}

// ── the game's own texts: a message of one of its common files ──────────────────────────────────────────────────
// The table at 0x0109a080 holds the loaded common message files by number (the game's list of their paths at
// 0x00f006c4: 0 Common, 3 Menu, 4 itemName, 15-20 the armour's names, 27-40 the weapons' names by class...), and
// FUN_00cdfa30(file, message) gives a message's string entry: (its UTF-16 text, a length, its length in characters),
// 0 past the file's end (the mod's message_string, FUN_00cdfa80).
GameAddr COMMON_FILES{0x0109a080};
GameAddr FN_MESSAGE_STRING{0x00cdfa30};
constexpr u32 FILE_MENU = 3, FILE_ITEM_NAME = 4;

/// The message as UTF-8, its markup (<...>) left out; "" when there is none.
std::string GameMessage(RCtx* ctx, u32 file, u32 message) {
    const u32 table = rd32(ctx, COMMON_FILES + 4 * file);
    if (table == 0 || !P().GuestMapped(table, 4)) return {};
    const u32 entry = CallGame(ctx, FN_MESSAGE_STRING, {table, message});
    if (entry == 0 || !P().GuestMapped(entry, 12)) return {};
    const u32 text = rd32(ctx, entry), length = std::min<u32>(rd32(ctx, entry + 8), 256);
    if (text == 0 || length == 0 || !P().GuestMapped(text, 2 * length)) return {};
    std::string out;
    bool markup = false;
    for (u32 i = 0; i < length; ++i) {
        u32 c = rd16(ctx, text + 2 * i);
        if (c == 0) break;
        if (c >= 0xd800 && c < 0xdc00 && i + 1 < length) {  // (a pair)
            const u32 low = rd16(ctx, text + 2 * (i + 1));
            if (low >= 0xdc00 && low < 0xe000) c = 0x10000 + ((c - 0xd800) << 10) + (low - 0xdc00), ++i;
        }
        if (c == '<') { markup = true; continue; }
        if (markup) { if (c == '>') markup = false; continue; }
        if (c == '\r') continue;
        if (c < 0x80) out += static_cast<char>(c == '\n' ? ' ' : c);
        else if (c < 0x800) out += static_cast<char>(0xc0 | c >> 6), out += static_cast<char>(0x80 | (c & 0x3f));
        else if (c < 0x10000)
            out += static_cast<char>(0xe0 | c >> 12), out += static_cast<char>(0x80 | (c >> 6 & 0x3f)),
                out += static_cast<char>(0x80 | (c & 0x3f));
        else
            out += static_cast<char>(0xf0 | c >> 18), out += static_cast<char>(0x80 | (c >> 12 & 0x3f)),
                out += static_cast<char>(0x80 | (c >> 6 & 0x3f)), out += static_cast<char>(0x80 | (c & 0x3f));
    }
    return out;
}

// ── the item wheel (after the mod's radial_menu, in the port's way) ───────────────────────────────────────────
// The hunter's pouch is in its status (+0xe30): {u16 item, u16 quantity} at +0x236 + 4 x slot, slots 0-23 the items
// (FUN_00b108ec(hunter, item), the game's "which slot holds it", reads them so, 0xffff when none does). The wheel picks
// an item by putting its slot on the item bar as the bar's own turn does (ItemBarStep's way, under the item-bar
// handler's own conditions), and the app then uses it with the button that uses the item on the bar, sheathing the
// weapon first when it is out, as the mod's wheel does.
GameAddr FN_ITEM_SLOT{0x00b108ec};   // (hunter, item): its pouch slot, 0xffff none
constexpr u32 HUNTER_STATUS_WORD = 0xe30, POUCH = 0x236, POUCH_ITEMS = 24, NO_SLOT = 0xffff;
constexpr u32 SOUND_ERROR = 3;

struct PouchSlot {
    int slot = 0, item = 0, count = 0;
    std::string name;
};
std::mutex pouch_lock;
std::vector<PouchSlot> pouch_read;            // (pouch_lock) the last reading
bool pouch_known = false;                     // (pouch_lock) a hunter was there to read
std::atomic<bool> pouch_asked{false};
// (0.2.0-beta 102, Zax: «restaura este tu bolsa y tu baúl… que vaya») the item box, read by the game's own count of
// each item (FN_ITEM_COUNT, the one the rare materials' exchange pays from), a part of the item list each frame
std::vector<PouchSlot> box_read, box_reading;  // (pouch_lock) the last whole reading; (the emulation thread's) the one going on
bool box_known = false;                        // (pouch_lock) a save was there to read
std::atomic<bool> box_asked{false};
u32 box_next = 0;                              // (the emulation thread's) the next item id to count, 0 none going on
std::unordered_map<u32, std::string> item_names;  // (the emulation thread's) the names read so far

const std::string& ItemName(RCtx* ctx, u32 item) {
    auto it = item_names.find(item);
    if (it == item_names.end()) it = item_names.emplace(item, GameMessage(ctx, FILE_ITEM_NAME, item)).first;
    return it->second;
}

// (0.4.55, Motor Zax) How the game itself draws each item and each piece of gear, read from the running game: nothing
// of it is in the app.
//   an item: its record of the item table (20 bytes an id: +4 the cell of the icon sheet's item area, +5 which of
//   cItem's 14 tints) and the tints the game builds as it starts (u32, ABGR; FUN_005e6488 reads them). FUN_00c0ddc8
//   draws an item with them: u = (cell % 10) x 24 / 256, v = (208 + (cell / 10) x 24) / 512.
//   a piece of gear: the cell of its equipment type (u8[21]: 0 none, 1-6 body, arms, waist, legs, head and talisman,
//   7-20 the weapons; FUN_00c0e89c reads it) and its rarity's colour (R, G, B a rarity, ten of them: FUN_00c0e120).
// Read once, as soon as the game has built its tints; checked before it is believed (every cell below 120, every tint
// below 14), so a game that keeps them elsewhere gives none.
// (ITEM_TABLE: hooks.cpp has it already, for the item screens)
GameAddr ITEM_TINTS{0x0108a1b4};
GameAddr GEAR_CELLS{0x00fb8110};
GameAddr RARITY_COLOURS{0x00e063f6};
constexpr u32 ITEM_RECORD = 20, ITEM_COUNT = 1937, ITEM_TINT_COUNT = 14, ITEM_CELLS = 120, GEAR_TYPES = 21, RARITIES = 10;
struct ItemLookRead {
    u8 cell = 0;
    u32 argb = 0;
};
std::mutex item_look_lock;
std::vector<ItemLookRead> item_looks;  // (item_look_lock) by item id; empty until read, or with none
u8 gear_cells[GEAR_TYPES] = {};        // (item_look_lock) by equipment type, with item_looks
u32 rarity_argb[RARITIES] = {};        // (item_look_lock) by rarity - 1, with item_looks
std::atomic<int> item_language{-1};    // the game's language now (the sheet's and the font's)
int item_looks_state = 0;              // (the emulation thread's) 0 to be read, 1 read, 2 not this game's
u32 item_looks_wait = 0;               // (the emulation thread's) frames until the next try

void ItemLooksStep(RCtx* ctx) {
    if (const u32 control = rd32(ctx, GAME_CONTROL); HeapPointer(control))
        item_language.store(rd8(ctx, control + 0x11), std::memory_order_relaxed);  // (the game's language: weapon_tree.cpp)
    if (item_looks_state != 0) return;
    if (!ITEM_TABLE.Known() || !ITEM_TINTS.Known() || !GEAR_CELLS.Known() || !RARITY_COLOURS.Known()) {
        item_looks_state = 2;
        return;
    }
    if (item_looks_wait != 0) {
        --item_looks_wait;
        return;
    }
    u32 tints[ITEM_TINT_COUNT];
    for (u32 i = 0; i < ITEM_TINT_COUNT; ++i) {
        tints[i] = rd32(ctx, ITEM_TINTS + 4 * i);
        if (tints[i] >> 24 != 0xFF) {  // (the game has not built them yet: again in half a second)
            item_looks_wait = 30;
            return;
        }
    }
    auto argb = [](u32 r, u32 g, u32 b) { return 0xFF000000u | r << 16 | g << 8 | b; };
    std::vector<ItemLookRead> looks(ITEM_COUNT);
    for (u32 id = 0; id < ITEM_COUNT; ++id) {
        const u32 cell = rd8(ctx, ITEM_TABLE + ITEM_RECORD * id + 4), tint = rd8(ctx, ITEM_TABLE + ITEM_RECORD * id + 5);
        if (cell >= ITEM_CELLS || tint >= ITEM_TINT_COUNT) {  // (not the table this was written for)
            item_looks_state = 2;
            LogInfo("the game's looks: item {} has cell {} and tint {}: not this game's table, none read", id, cell, tint);
            return;
        }
        looks[id] = {static_cast<u8>(cell), argb(tints[tint] & 0xFF, tints[tint] >> 8 & 0xFF, tints[tint] >> 16 & 0xFF)};
    }
    u8 cells[GEAR_TYPES];
    for (u32 type = 0; type < GEAR_TYPES; ++type) {
        cells[type] = static_cast<u8>(rd8(ctx, GEAR_CELLS + type));
        if (cells[type] >= ITEM_CELLS) {
            item_looks_state = 2;
            LogInfo("the game's looks: equipment type {} has cell {}: not this game's table, none read", type, cells[type]);
            return;
        }
    }
    u32 colours[RARITIES];
    for (u32 i = 0; i < RARITIES; ++i)
        colours[i] = argb(rd8(ctx, RARITY_COLOURS + 3 * i), rd8(ctx, RARITY_COLOURS + 3 * i + 1), rd8(ctx, RARITY_COLOURS + 3 * i + 2));
    item_looks_state = 1;
    LogInfo("the game's looks read from the running game: {} items, {} tints, {} equipment types, {} rarities (rarity 1 "
            "{:06X}, rarity 10 {:06X})", ITEM_COUNT, ITEM_TINT_COUNT, GEAR_TYPES, RARITIES, colours[0] & 0xFFFFFF,
            colours[RARITIES - 1] & 0xFFFFFF);
    std::lock_guard lock(item_look_lock);
    item_looks = std::move(looks);
    std::copy(std::begin(cells), std::end(cells), std::begin(gear_cells));
    std::copy(std::begin(colours), std::end(colours), std::begin(rarity_argb));
}

void PouchStep(RCtx* ctx) {
    if (!pouch_asked.exchange(false, std::memory_order_relaxed)) return;
    const u32 hunter = HunterHere(ctx);
    const u32 status = hunter ? rd32(ctx, hunter + HUNTER_STATUS_WORD) : 0;
    std::vector<PouchSlot> slots;
    if (HeapPointer(status)) {
        for (u32 k = 0; k < POUCH_ITEMS; ++k) {
            const u32 item = rd16(ctx, status + POUCH + 4 * k), count = rd16(ctx, status + POUCH + 4 * k + 2);
            if (item == 0 || count == 0) continue;
            slots.push_back({static_cast<int>(k), static_cast<int>(item), static_cast<int>(count), ItemName(ctx, item)});
        }
    }
    std::lock_guard lock(pouch_lock);
    pouch_read = std::move(slots);
    pouch_known = HeapPointer(status);
}

std::atomic<int> wheel_item{-1};      // WheelSelect: the item to put on the bar, -1 none
std::atomic<int> wheel_result{0};     // 0 waiting, 1 on the bar, 2 not carried, 3 not now
std::atomic<s64> wheel_asked_at{0};

// (171, Zax, 6-12: «haz que el menú radial funcione con cosas del cofre sin haber tenido que equiparlo») with the app's
// switch on (WheelSelect's 0x10000), an item of the wheel that is not in the pouch comes out of the item box: one of it,
// into an empty slot of the pouch (WheelFromBox, below the game's item functions)
std::atomic<bool> wheel_from_box{false};
u32 WheelFromBox(RCtx* ctx, u32 hunter, u32 item);

void WheelStep(RCtx* ctx) {
    const int item = wheel_item.load(std::memory_order_relaxed);
    if (item < 0) return;
    const u32 hunter = HunterHere(ctx);
    const u32 items = hunter ? rd32(ctx, hunter + HUNTER_ITEMS) : 0;
    const bool late = SteadyNs() - wheel_asked_at.load(std::memory_order_relaxed) > ITEM_STEP_KEEP;
    if (!HeapPointer(items)) {
        if (late) wheel_item = -1, wheel_result = 3;
        return;
    }
    u32 slot = CallGame(ctx, FN_ITEM_SLOT, {hunter, static_cast<u32>(item)}) & 0xffff;
    // (0.0.6, Zax: «hay consumibles infinitos debido al menú radial») the item box is the town's, as in the game: in a
    // quest the wheel uses only what the pouch carries; it no longer takes one more out of the box each time the pouch's
    // runs out (an endless supply in the hunt)
    // (0.0.6 prueba 367, Zax again: «el menú radial al utilizar cosas del baúl hace que genere consumibles infinitos»)
    // only in a town (the game's mode 2): never in a quest of any kind, the Arena's equipment (3) or any moment the mode
    // can't be read
    const u32 game_control = rd32(ctx, GAME_CONTROL);
    const bool in_town = HeapPointer(game_control) && rd8(ctx, game_control + MOD_GAME_MODE) == 2;
    if ((slot == NO_SLOT || slot >= POUCH_ITEMS) && wheel_from_box.load(std::memory_order_relaxed) && in_town) {
        // (only when the item could be put on the bar now: nothing leaves the box for a step that is then not taken)
        const bool bar_now = item_bar_drawn_at != 0 && frames - item_bar_drawn_at <= ITEM_BAR_FRAMES;
        if (!bar_now || GameMenuOpen(ctx) || !ItemSelectAllowed(ctx, hunter)) {
            if (late) wheel_item = -1, wheel_result = 3;
            return;
        }
        slot = WheelFromBox(ctx, hunter, static_cast<u32>(item));
    }
    if (slot == NO_SLOT || slot >= POUCH_ITEMS) {
        wheel_item = -1;
        wheel_result = 2;
        if (const u32 sound = rd32(ctx, SOUND_MANAGER); sound != 0) CallGame(ctx, FN_PLAY_SOUND, {sound, SOUND_ERROR});
        return;
    }
    const bool bar = item_bar_drawn_at != 0 && frames - item_bar_drawn_at <= ITEM_BAR_FRAMES;
    if (!bar || GameMenuOpen(ctx) || !ItemSelectAllowed(ctx, hunter)) {
        if (late) wheel_item = -1, wheel_result = 3;
        return;
    }
    if (rd16(ctx, items + ITEMS_SLOT) != slot) {
        wr16(ctx, items + ITEMS_SLOT, static_cast<u16>(slot));
        wr8(ctx, items + ITEMS_TURN, static_cast<u8>(rd8(ctx, items + ITEMS_TURN) | 2));
        if (const u32 sound = rd32(ctx, SOUND_MANAGER); sound != 0) CallGame(ctx, FN_PLAY_SOUND, {sound, SOUND_ITEM_TURN});
    }
    wheel_item = -1;
    wheel_result = 1;
}

// (0.4.57) the tree in the Smithy itself (zax_smithy_tree.h, after this file): while it is open the purchases are made
// there, with the Smithy's own object (the materials' taker, its hunter, its "a worn piece changed" mark)
namespace SmithyTree {
bool Buying();
u32 Object(RCtx* ctx);
u32 FixedSlot();   // (0.4.57c) entered from Upgrade: the box slot chosen there, NO_SLOT otherwise
void FrameEnd(RCtx* ctx);
constexpr u32 SMITHY_HUNTER = 0xb960, SMITHY_GEAR_CHANGED = 0x97cd;
}  // namespace SmithyTree

/// sMhMain::frame, after the game's: what the app asked of the pouch and the wheel.
void HornStep(RCtx* ctx);
void ExchangeStep(RCtx* ctx);
void TreeStep(RCtx* ctx);
void LayeredStep(RCtx* ctx);
void BoxStep(RCtx* ctx);
void ModPortFrameEnd(RCtx* ctx) {
    ItemLooksStep(ctx);  // (0.4.55: the game's own looks, once; its language, every frame)
    PouchStep(ctx);
    BoxStep(ctx);
    WheelStep(ctx);
    HornStep(ctx);
    ExchangeStep(ctx);
    TreeStep(ctx);
    LayeredStep(ctx);
    SmithyTree::FrameEnd(ctx);  // (0.4.57)
}

// ── the Hunting Horn's songs (after the mod's interface/horn_songs/horn_songs.c, in the port's way) ─────────────
// While this console's hunter holds a Hunting Horn in a quest (status +0x1c0 == 18), the songs it can play: each of the
// game's 75 songs (notes at 0x00f31e3a, four a song, newest first, 0 none) whose every note is one of the horn's three
// (its note set at work +0x16c, the triplets at 0x00f31da4), in the table's order, at most eight (FUN_00277e68's rule,
// the equipment menu's list). Each with its name (the Menu file's message of 0x00ed2858[0x00ed256a[song]]), how the
// notes played (work +0x930, newest first) meet it (the mod's match: full, or the first k lit), and whether the
// hunter has its effect (0x0100c44c[song], and the mod's EFFECT_NEEDS: each effect's slots and least levels, the
// slots' levels at work +0x804 and times at +0x824), green, or purple in its encore. The app draws the list.
GameAddr HORN_SONG_NOTES{0x00f31e3a}, HORN_NOTE_TRIPLETS{0x00f31da4}, HORN_SONG_NAMES{0x00ed256a},
    HORN_NAME_MESSAGES{0x00ed2858}, HORN_SONG_EFFECTS{0x0100c44c};
constexpr u32 HORN_WEAPON_TYPE = 0x1c0, HORN_TYPE = 18, HORN_NOTE_SET = 0x16c, HORN_PLAYED = 0x930;
constexpr u32 HORN_EFFECT_LEVEL = 0x804, HORN_EFFECT_TIME = 0x824;
constexpr int HORN_SONGS = 75, HORN_SETS = 50, HORN_NOTES = 4, HORN_ROWS = 8, HORN_EFFECTS = 52, HORN_SLOTS = 29;
constexpr u8 HORN_NO_SLOT = 0xff;
constexpr int HORN_BOOST_SLOT = 3, HORN_BOOST_LEAST = 30, HORN_EXTEND_SLOT = 26;
// The mod's EFFECT_NEEDS (horn_songs.py): per effect, up to two (slot, least level)
constexpr u8 HORN_NEEDS[HORN_EFFECTS][2][2] = {
    {{0, 1}, {255, 0}}, {{1, 1}, {255, 0}}, {{1, 5}, {255, 0}}, {{2, 1}, {255, 0}}, {{2, 5}, {255, 0}},
    {{3, 30}, {255, 0}}, {{3, 40}, {255, 0}}, {{3, 50}, {255, 0}},
    {{4, 1}, {255, 0}}, {{4, 3}, {255, 0}}, {{4, 5}, {255, 0}},
    {{5, 1}, {255, 0}}, {{5, 5}, {255, 0}}, {{6, 1}, {255, 0}},
    {{255, 0}, {255, 0}}, {{255, 0}, {255, 0}}, {{255, 0}, {255, 0}}, {{255, 0}, {255, 0}}, {{255, 0}, {255, 0}},
    {{255, 0}, {255, 0}},
    {{7, 1}, {255, 0}}, {{7, 5}, {255, 0}}, {{8, 1}, {255, 0}}, {{9, 1}, {255, 0}}, {{10, 1}, {255, 0}},
    {{11, 1}, {255, 0}}, {{11, 5}, {255, 0}},
    {{12, 1}, {255, 0}}, {{13, 1}, {255, 0}}, {{14, 1}, {255, 0}}, {{15, 1}, {255, 0}},
    {{16, 1}, {255, 0}}, {{16, 5}, {255, 0}}, {{17, 1}, {255, 0}}, {{17, 5}, {255, 0}}, {{18, 1}, {255, 0}},
    {{18, 5}, {255, 0}}, {{19, 1}, {255, 0}}, {{19, 5}, {255, 0}}, {{20, 1}, {255, 0}}, {{20, 5}, {255, 0}},
    {{255, 0}, {255, 0}}, {{26, 1}, {255, 0}}, {{21, 1}, {255, 0}},
    {{1, 1}, {2, 1}},
    {{22, 1}, {255, 0}}, {{23, 1}, {255, 0}}, {{27, 1}, {255, 0}}, {{24, 1}, {255, 0}}, {{25, 1}, {255, 0}},
    {{11, 1}, {4, 3}},
    {{28, 1}, {255, 0}},
};
static_assert(sizeof(HORN_NEEDS) == HORN_EFFECTS * 4, "an effect's needs");

struct HornState {
    u8 boost_level = 0xff;
    float boost_time = 0, extend_time = 0;
    bool boost_encore = false;
    std::unordered_map<u32, std::string> names;  // a song's name, read once
} horn;
std::mutex horn_lock;
std::vector<HornRow> horn_rows;  // (horn_lock) what the app draws; empty: no list now

void HornWatchBoost(RCtx* ctx, u32 work) {
    const float time = ReadF32(ctx, work + HORN_EFFECT_TIME + 4 * HORN_BOOST_SLOT);
    const float extend = ReadF32(ctx, work + HORN_EFFECT_TIME + 4 * HORN_EXTEND_SLOT);
    const u8 level = rd8(ctx, work + HORN_EFFECT_LEVEL + HORN_BOOST_SLOT);
    if (!(time > 0.0f) || level != horn.boost_level) horn.boost_encore = false;
    else if (time > horn.boost_time && !(extend > horn.extend_time)) horn.boost_encore = true;
    horn.boost_level = level;
    horn.boost_time = time;
    horn.extend_time = extend;
}

/// The time left of the song's effect (ticks, the least of its slots'), 0 without it; `*encore` every slot's.
float HornEffectLeft(RCtx* ctx, u32 work, int song, bool* encore) {
    const u32 effect = rd8(ctx, HORN_SONG_EFFECTS + song);
    *encore = false;
    if (effect >= HORN_EFFECTS) return 0.0f;
    *encore = true;
    float left = 0.0f;
    bool any = false;
    for (int i = 0; i < 2; ++i) {
        const u32 slot = HORN_NEEDS[effect][i][0], least = HORN_NEEDS[effect][i][1];
        if (slot == HORN_NO_SLOT) continue;
        if (slot >= HORN_SLOTS) return 0.0f;
        const float time = ReadF32(ctx, work + HORN_EFFECT_TIME + 4 * slot);
        const u32 level = rd8(ctx, work + HORN_EFFECT_LEVEL + slot);
        if (!(time > 0.0f) || level < least) return 0.0f;
        if (least >= static_cast<u32>(HORN_BOOST_LEAST) ? !horn.boost_encore : (level & 1) != 0) *encore = false;
        if (left == 0.0f || time < left) left = time;
        any = true;
    }
    if (!any) *encore = false;
    return left;
}

void HornStep(RCtx* ctx) {
    std::vector<HornRow> rows;
    u32 status = 0, work = 0;
    if (options.horn_songs && ModInQuest(ctx)) {
        const u32 control = rd32(ctx, GAME_CONTROL), manager = rd32(ctx, SPLAYER);
        const s32 index = static_cast<s8>(rd8(ctx, control + MOD_LOCAL_INDEX));
        const u32 hunter = HeapPointer(manager) ? CallGame(ctx, FN_MOD_PLAYER_GET, {manager, static_cast<u32>(index)}) : 0;
        if (HeapPointer(hunter)) status = rd32(ctx, hunter + MOD_HUNTER_STATUS), work = rd32(ctx, hunter + MOD_HUNTER_WORK);
    }
    if (HeapPointer(status) && HeapPointer(work) && rd8(ctx, status + HORN_WEAPON_TYPE) == HORN_TYPE &&
        rd8(ctx, work + HORN_NOTE_SET) < HORN_SETS) {
        HornWatchBoost(ctx, work);
        const u32 set = rd8(ctx, work + HORN_NOTE_SET);
        const u32 triplet[3] = {rd8(ctx, HORN_NOTE_TRIPLETS + 3 * set), rd8(ctx, HORN_NOTE_TRIPLETS + 3 * set + 1),
                                rd8(ctx, HORN_NOTE_TRIPLETS + 3 * set + 2)};
        u8 played[HORN_NOTES] = {};
        int heard = 0;
        while (heard < HORN_NOTES && (played[heard] = rd8(ctx, work + HORN_PLAYED + heard)) != 0) ++heard;
        for (int song = 0; song < HORN_SONGS && static_cast<int>(rows.size()) < HORN_ROWS; ++song) {
            bool any = false, playable = true;
            for (int i = 0; i < HORN_NOTES; ++i) {
                const u32 note = rd8(ctx, HORN_SONG_NOTES + HORN_NOTES * song + i);
                if (note == 0) continue;
                if (note != triplet[0] && note != triplet[1] && note != triplet[2]) playable = false;
                any = true;
            }
            if (!any || !playable) continue;
            HornRow row;
            for (int i = HORN_NOTES - 1; i >= 0; --i)  // (the table's are newest first: the first to play first)
                if (const u8 note = rd8(ctx, HORN_SONG_NOTES + HORN_NOTES * song + i); note != 0) row.notes[row.count++] = note;
            int k = std::min(row.count, heard);
            for (; k > 0; --k) {
                int j = 0;
                while (j < k && row.notes[j] == played[k - 1 - j]) ++j;
                if (j == k) break;
            }
            row.lit = k;
            row.state = k == row.count ? 2 : k > 0 ? 1 : 0;
            bool encore = false;
            const float left = HornEffectLeft(ctx, work, song, &encore);
            row.effect = left > 0.0f ? (encore ? 2 : 1) : 0;
            row.seconds_left = left / 60.0f;  // (the effects' time is in 1/60 s)
            auto name = horn.names.find(song);
            if (name == horn.names.end()) {
                const u32 index = rd8(ctx, HORN_SONG_NAMES + song);
                name = horn.names.emplace(song, GameMessage(ctx, FILE_MENU, rd32(ctx, HORN_NAME_MESSAGES + 4 * index))).first;
            }
            row.name = name->second;
            rows.push_back(std::move(row));
        }
    }
    std::lock_guard lock(horn_lock);
    horn_rows = std::move(rows);
}

// ── the rare materials' exchange (after the mod's gameplay/wyporium/rare_exchange.c, in the port's way) ─────────
// The mod's trade: hand over `units` items (any mix) of a rare item's pool, get one of it in the item box. The app
// keeps the table (the mod's generated/rare_exchange.json) and draws the screens; the engine reads what the player
// holds and makes the trade with the game's own item functions, in a town and with no menu of the game open:
//   FUN_00c21ac8(save, item): how many the pouch and the box hold; FUN_00a02c28(0, item, 1): room in the box;
//   FUN_00aab018(_, item, n): n taken, the box first, then the pouch; FUN_00c1ea00(save, item, n, where): into the box.
GameAddr FN_ITEM_COUNT{0x00c21ac8}, FN_ITEM_ROOM{0x00a02c28}, FN_ITEM_TAKE{0x00aab018}, FN_ITEM_GIVE{0x00c1ea00};
/// (171) One of `item` out of the item box into the first empty slot of the pouch: the box's count goes down by the
/// game's own function, and the slot is written only once it has. Its slot, or NO_SLOT (none in the box, no empty slot,
/// no save, or the game did not take it).
u32 WheelFromBox(RCtx* ctx, u32 hunter, u32 item) {
    const u32 save = rd32(ctx, ITEM_BOX_OWNER);
    const u32 status = hunter ? rd32(ctx, hunter + HUNTER_STATUS_WORD) : 0;
    if (!HeapPointer(save) || !HeapPointer(status) || !FN_ITEM_COUNT.Known() || !FN_ITEM_TAKE.Known()) return NO_SLOT;
    if (item == 0 || item >= ITEM_COUNT) return NO_SLOT;
    u32 empty = NO_SLOT;
    for (u32 k = 0; k < POUCH_ITEMS && empty == NO_SLOT; ++k)
        if (rd16(ctx, status + POUCH + 4 * k) == 0 || rd16(ctx, status + POUCH + 4 * k + 2) == 0) empty = k;
    if (empty == NO_SLOT) return NO_SLOT;
    const u32 before = CallGame(ctx, FN_ITEM_COUNT, {save, item});
    if (before == 0 || before >= 10000) return NO_SLOT;
    CallGame(ctx, FN_ITEM_TAKE, {0, item, 1});
    const u32 after = CallGame(ctx, FN_ITEM_COUNT, {save, item});
    if (after + 1 != before) {
        LogInfo("zax mods: the wheel asked the item box for item {}: the game did not take it ({} before, {} after)", item,
                before, after);
        return NO_SLOT;
    }
    wr16(ctx, status + POUCH + 4 * empty, static_cast<u16>(item));
    wr16(ctx, status + POUCH + 4 * empty + 2, 1);
    LogInfo("zax mods: the wheel took one of item {} out of the item box into pouch slot {} ({} left there)", item, empty, after);
    return empty;
}

/// (102) The item box, as the game counts it: 240 item ids a frame (the whole list in about eight frames), only with a
/// save loaded. The app shows it under the pouch in the wheel's editor.
void BoxStep(RCtx* ctx) {
    if (box_next == 0) {
        if (!box_asked.exchange(false, std::memory_order_relaxed)) return;
        box_next = 1;
        box_reading.clear();
    }
    const u32 save = rd32(ctx, ITEM_BOX_OWNER);
    if (!HeapPointer(save) || !FN_ITEM_COUNT.Known()) {
        box_next = 0;
        std::lock_guard lock(pouch_lock);
        box_known = false;
        return;
    }
    const u32 end = std::min<u32>(box_next + 240, ITEM_COUNT);
    for (u32 id = box_next; id < end; ++id) {
        const u32 n = CallGame(ctx, FN_ITEM_COUNT, {save, id});
        if (n > 0 && n < 10000) box_reading.push_back({0, static_cast<int>(id), static_cast<int>(n), ItemName(ctx, id)});
    }
    box_next = end;
    if (box_next < ITEM_COUNT) return;
    box_next = 0;
    std::lock_guard lock(pouch_lock);
    box_read = std::move(box_reading);
    box_reading.clear();
    box_known = true;
}

struct ItemReading {
    int item = 0, count = 0, room = 0;
    std::string name;
};
std::mutex exchange_lock;
std::vector<int> exchange_asked;              // (exchange_lock) the items to read at the next frame
std::vector<ItemReading> exchange_read;       // (exchange_lock) the last reading
bool exchange_can = false;                    // (exchange_lock) a trade can be made now (a town, no game menu)
struct ExchangeOrder {
    int rare = 0;
    std::vector<std::pair<int, int>> pay;     // (item, how many)
};
std::vector<ExchangeOrder> exchange_orders;   // (exchange_lock)
std::atomic<int> exchange_result{0};          // 0 none yet, 1 done, 2 not enough, 3 no room, 4 not now

bool ExchangeAllowed(RCtx* ctx) {
    const u32 control = rd32(ctx, GAME_CONTROL);
    const u32 save = rd32(ctx, ITEM_BOX_OWNER);
    return HeapPointer(control) && HeapPointer(save) && game_state.place == GameState::PLACE_TOWN && !GameMenuOpen(ctx);
}

void ExchangeStep(RCtx* ctx) {
    std::vector<int> asked;
    std::vector<ExchangeOrder> orders;
    {
        std::lock_guard lock(exchange_lock);
        asked.swap(exchange_asked);
        orders.swap(exchange_orders);
    }
    if (asked.empty() && orders.empty()) return;
    const u32 save = rd32(ctx, ITEM_BOX_OWNER);
    const bool can = ExchangeAllowed(ctx);
    for (const ExchangeOrder& order : orders) {
        int result = 1;
        if (!can) result = 4;
        int total = 0;
        for (const auto& [item, n] : order.pay) {
            if (result == 1 && (n < 0 || static_cast<int>(CallGame(ctx, FN_ITEM_COUNT, {save, static_cast<u32>(item)})) < n)) result = 2;
            total += n;
        }
        if (result == 1 && total <= 0) result = 2;
        if (result == 1 && static_cast<s32>(CallGame(ctx, FN_ITEM_ROOM, {0, static_cast<u32>(order.rare), 1})) < 1) result = 3;
        if (result == 1) {
            for (const auto& [item, n] : order.pay)
                if (n > 0) CallGame(ctx, FN_ITEM_TAKE, {0, static_cast<u32>(item), static_cast<u32>(n)});
            // (its last argument: where the item went, a few words the game writes; room for them below the stack)
            const u32 sp = ctx->r[13];
            ctx->r[13] = (sp - 0x80) & ~7u;
            const u32 where = ctx->r[13] + 0x40;
            CallGame(ctx, FN_ITEM_GIVE, {save, static_cast<u32>(order.rare), 1, where});
            ctx->r[13] = sp;
            LogInfo("zax mods: the rare item {} for {} items", order.rare, total);
        }
        exchange_result.store(result, std::memory_order_relaxed);
    }
    std::vector<ItemReading> read;
    for (const int item : asked) {
        ItemReading r;
        r.item = item;
        if (HeapPointer(save)) {
            r.count = static_cast<int>(CallGame(ctx, FN_ITEM_COUNT, {save, static_cast<u32>(item)}));
            r.room = static_cast<s32>(CallGame(ctx, FN_ITEM_ROOM, {0, static_cast<u32>(item), 1}));
        }
        r.name = ItemName(ctx, static_cast<u32>(item));
        read.push_back(std::move(r));
    }
    std::lock_guard lock(exchange_lock);
    if (!asked.empty()) exchange_read = std::move(read);
    exchange_can = can;
}

// ── the hunter in the town, dressed again ────────────────────────────────────────────────────────────────────────────
// The mod's layered_redress_index (equipment/layered/layered_online.c) and hunter_reload (layered_selector.c): in the
// village or the Gathering Hall (sGameControl + 0x2b == 2), the local hunter (its lobby index at + 0x2f) is the lobby
// loader's (the object at 0x0109d8c4: + 0x123c its hunters, + 0xa68 their nine load states each, 0x1b8 apart from
// + 0x20); unless one of its load states is 2 or more (a load under way: tried again at a later frame), its five armour
// records (status + 0x70, 0x1c apart: body, arms, waist, legs, head) and its weapon's (+ 0x1c0) are given to it again
// (FUN_00b0ab40, FUN_00b0af34) and its models are asked for (FUN_0065fc80), as the Smithy does when it closes.
GameAddr LOBBY_HUNTER_LOADER{0x0109d8c4};
GameAddr FN_HUNTER_EQUIP{0x00b0ab40}, FN_HUNTER_WEAPON{0x00b0af34}, FN_HUNTER_LOAD{0x0065fc80};
constexpr u32 GAME_HUB = 2;
constexpr u32 HALL_HUNTERS = 0x123c, HALL_STATES = 0xa68, HALL_STATE_SIZE = 0x1b8, HALL_STATE_AT = 0x20, HALL_LOADS = 9;
constexpr u32 STATUS_ARMOR = 0x70, STATUS_WEAPON = 0x1c0, GEAR_REF = 0x1c;
constexpr int ARMOR_PARTS = 5;

/// In the village or the Gathering Hall, walking (no menu of the game open): when the port may buy and dress.
bool InTownFree(RCtx* ctx) {
    const u32 control = rd32(ctx, GAME_CONTROL);
    return HeapPointer(control) && rd8(ctx, control + MOD_GAME_MODE) == GAME_HUB &&
           game_state.place == GameState::PLACE_TOWN && !GameMenuOpen(ctx);
}

/// The local hunter of the town (the lobby loader's), 0 when there is none.
u32 TownHunter(RCtx* ctx) {
    const u32 control = rd32(ctx, GAME_CONTROL);
    if (!HeapPointer(control) || rd8(ctx, control + MOD_GAME_MODE) != GAME_HUB) return 0;
    const u32 index = rd8(ctx, control + MOD_LOCAL_INDEX);
    if (index > 3) return 0;
    const u32 hunter = rd32(ctx, LOBBY_HUNTER_LOADER + HALL_HUNTERS + 4 * index);
    return HeapPointer(hunter) ? hunter : 0;
}

/// The local hunter dressed again; false while one of its models is loading (to be tried again at a later frame).
bool RedressTownHunter(RCtx* ctx) {
    const u32 control = rd32(ctx, GAME_CONTROL);
    if (!HeapPointer(control) || rd8(ctx, control + MOD_GAME_MODE) != GAME_HUB) return false;
    const u32 index = rd8(ctx, control + MOD_LOCAL_INDEX);
    const u32 hunter = TownHunter(ctx);
    const u32 states = rd32(ctx, LOBBY_HUNTER_LOADER + HALL_STATES);
    if (hunter == 0 || !HeapPointer(states)) return true;  // (nobody to dress)
    for (u32 i = 0; i < HALL_LOADS; ++i)
        if (rd8(ctx, states + index * HALL_STATE_SIZE + HALL_STATE_AT + i) >= 2) return false;
    const u32 status = rd32(ctx, hunter + MOD_HUNTER_STATUS);
    if (!HeapPointer(status)) return true;
    for (int i = 0; i < ARMOR_PARTS; ++i) CallGame(ctx, FN_HUNTER_EQUIP, {hunter, status + STATUS_ARMOR + i * GEAR_REF});
    CallGame(ctx, FN_HUNTER_WEAPON, {hunter, status + STATUS_WEAPON, 1});
    CallGame(ctx, FN_HUNTER_LOAD, {LOBBY_HUNTER_LOADER, hunter});
    return true;
}
std::atomic<bool> redress_pending{false};

/// Room below the guest's stack for a call's out-arguments (`at`, `size` bytes, zeroed); the stack as it was after.
struct GuestScratch {
    RCtx* ctx;
    u32 sp, at;
    GuestScratch(RCtx* c, u32 size) : ctx(c), sp(c->r[13]) {
        ctx->r[13] = (sp - size - 0x40) & ~7u;
        at = ctx->r[13] + 0x40;
        for (u32 i = 0; i + 4 <= size; i += 4) wr32(ctx, at + i, 0);
    }
    ~GuestScratch() { ctx->r[13] = sp; }
    GuestScratch(const GuestScratch&) = delete;
    GuestScratch& operator=(const GuestScratch&) = delete;
};

// ── the equipment's records ──────────────────────────────────────────────────────────────────────────────────────
// The equipment control (*0x00f3ed1c) and the game's readers of its tables (the tables are in the executable's data:
// The mod's core/equipment/tables/layout.py): FUN_002f455c(equipment, type) how many records a type has,
// FUN_002f4674(equipment, type, id) the record (armour 1-5: body, arms, waist, legs, head, models +0 male and +2
// female; weapons 7-20: model +0). Each common message file of names is the type's: armour 14 + type, weapons 20 + type.
GameAddr FN_GEAR_COUNT{0x002f455c}, FN_GEAR_RECORD{0x002f4674}, FN_GEAR_MELEE{0x002f2150}, FN_GEAR_FLAG{0x00c1fdf0};
constexpr u32 SAVE_DATA = 0x5c, SAVE_MONEY = 0x90, BOX_AT = 0x173e, REF_ID = 2, GEAR_HAD = 0, GEAR_NEW = 2;
GameAddr FN_ITEM_SEEN{0x00c1bea8};   // (save, its data, item): the item was obtained once (the forge lists a recipe by it)
constexpr u32 FIRST_WEAPON = 7, LAST_WEAPON = 20, GLAIVE = 19;
constexpr u32 MOST_RECORDS = 1200;

u32 Equipment(RCtx* ctx) {
    const u32 equipment = rd32(ctx, MOD_EQUIPMENT);
    return HeapPointer(equipment) || (equipment != 0 && P().GuestMapped(equipment, 4)) ? equipment : 0;
}

bool GearType(u32 type) { return (type >= 1 && type <= 5) || (type >= FIRST_WEAPON && type <= LAST_WEAPON); }

u32 GearCount(RCtx* ctx, u32 equipment, u32 type) {
    return std::min<u32>(CallGame(ctx, FN_GEAR_COUNT, {equipment, type}), MOST_RECORDS);
}

/// The record of (type, id), 0 when there is none.
u32 GearRecord(RCtx* ctx, u32 equipment, u32 type, u32 id) {
    if (!GearType(type) || id == 0 || id >= GearCount(ctx, equipment, type)) return 0;
    const u32 record = CallGame(ctx, FN_GEAR_RECORD, {equipment, type, id});
    return record != 0 && P().GuestMapped(record, 4) ? record : 0;
}

/// A piece's models: an armour's male | female << 16, a weapon's model.
u32 GearModels(RCtx* ctx, u32 type, u32 record) {
    return type < FIRST_WEAPON ? rd16(ctx, record) | rd16(ctx, record + 2) << 16 : rd16(ctx, record);
}
void SetGearModels(RCtx* ctx, u32 type, u32 record, u32 models) {
    wr16(ctx, record, models & 0xffff);
    if (type < FIRST_WEAPON) wr16(ctx, record + 2, models >> 16);
}

/// (0.4.55) A piece's rarity as the game's tables have it (0 the first: what the game gives its colour's reader,
/// FUN_00c0e120): an armour's at +5 of its record, a melee weapon's at +0x13, a bowgun's or a bow's at +4 (the reads of
/// the game's FUN_002f1270). 0 with no record.
int GearRarity(RCtx* ctx, u32 equipment, u32 type, u32 record) {
    if (record == 0) return 0;
    if (type < FIRST_WEAPON) return static_cast<int>(rd8(ctx, record + 5));
    return static_cast<int>(rd8(ctx, record + (CallGame(ctx, FN_GEAR_MELEE, {equipment, type}) != 0 ? 0x13 : 0x04)));
}

std::string GearName(RCtx* ctx, u32 type, u32 id) {
    return GameMessage(ctx, type < FIRST_WEAPON ? 14 + type : 20 + type, id);
}

// ── the weapon tree (after the mod's interface/weapon_tree/weapon_tree.c, in the port's way) ─────────────────────
// The mod's tree in the START menu: a class's weapons as the tree of their upgrades, forged and upgraded from it. In
// the port the app draws the tree; the engine reads the class and buys with the game's own calls, as the mod's
// forge_buy and upgrade_buy make them, call by call, in a town with no menu of the game open (the Smithy's scene is not
// played):
//   a record (FUN_002f4674): melee price +4, attack +8, affinity +0xb, element +0xc/+0xd (x10; negative: it needs
//   Awaken), status +0xe/+0xf, slots +0x10, rarity +0x13, flags +0x16; ranged rarity +4, price +8, attack +0xc, slots
//   +0x10, affinity +0x11, element +0x12/+0x13, status +0x14/+0x15, flags +0x1c; the flags' low bits 1 or 2: a weapon
//   that exists. FUN_002f2150(equipment, type): melee.
//   FUN_002f1320(equipment, type, id), the Insect Glaive's FUN_002f4aa0(equipment, id): the materials into `id` (4, 2)
//   and the weapons `id` upgrades into (+0x10: 4; +8: 1); record 0 past the class's.
//   FUN_002f20ec(equipment, 1, index): the weapons' create recipes (+0 type, 0xff after the last; +2 id; +4 four
//   materials); FUN_009be784(_, type, index, 0): the recipe's state (0x10 not offered yet, 8 materials, 4 money,
//   2 no room in the box; its first argument is not read); FUN_002f77d0(equipment, type, id): the forge's price.
//   FUN_00c1fdf0(save, type, id, 0): had once. The save (*0x00fcf7ec): + 0x5c its data (+ 0x173e the equipment box,
//   a reference of 0x1c bytes a slot: + 0 type, + 2 id; FUN_00c1e7b4(save, data) its slots), + 0x90 the money.
// Forging: FUN_002f2a84 the reference, FUN_00c24358 into the box, FUN_00c27714 the money, FUN_00aab018 the materials,
// FUN_00c1e5c8 the tally. Upgrading a copy in the box (the one worn first; never a customized one, FUN_002f3e64, which
// the game's Smithy strengthens instead): its decorations back into the box (FUN_002f2c8c, FUN_002f2240, FUN_002f0e9c,
// FUN_00c1ea00), the materials, the tally, the money, FUN_00c257d4 the copy, FUN_00b0aa9c the hunter's status, and the
// hunter dressed again when it wears it (FUN_00c1ace8).
GameAddr FN_UPGRADE_RECORD{0x002f1320}, FN_GLAIVE_RECORD{0x002f4aa0}, FN_CREATE_RECIPE{0x002f20ec};
GameAddr FN_RECIPE_STATE{0x009be784}, FN_FORGE_PRICE{0x002f77d0}, FN_MAKE_RECORD{0x002f2a84}, FN_GEAR_BOX_ADD{0x00c24358};
GameAddr FN_MONEY_ADD{0x00c27714}, FN_FORGE_TALLY{0x00c1e5c8}, FN_UPGRADE_APPLY{0x00c257d4};
GameAddr FN_HUNTER_REFRESH{0x00b0aa9c}, FN_BOX_SLOTS{0x00c1e7b4}, FN_SLOT_WORN{0x00c1ace8}, FN_CUSTOMIZED{0x002f3e64};
GameAddr FN_DECO_COUNT{0x002f2c8c}, FN_DECO_IDS{0x002f2240}, FN_DECO_RECORD{0x002f0e9c};
constexpr u32 RECIPE_ARMOR = 0, RECIPE_WEAPON = 1, RECIPE_END = 0xff, RECIPE_ID = 2, RECIPE_MATERIALS = 4, MOST_RECIPES = 4096;
constexpr u32 RECIPE_HIDDEN = 0x10, RECIPE_NO_MATERIALS = 8, RECIPE_NO_MONEY = 4, RECIPE_BOX_FULL = 2;
constexpr u32 UPGRADE_CHILDREN = 0x10, GLAIVE_CHILD = 8, MOST_BOX = 2000, DECOS = 3;
constexpr u32 SOUND_DECIDE = 1;

struct TreeOrder {
    int kind = 0, type = 0, id = 0;   // kind 1 forge, 2 upgrade
};
std::mutex tree_lock;
int tree_asked = 0;                   // (tree_lock) the class to read at the next frame, 0 none
std::string tree_text;                // (tree_lock) the last reading
std::vector<TreeOrder> tree_orders;   // (tree_lock)
std::atomic<int> tree_result{0};      // 0 none yet, 1 done, 2 materials, 3 box full, 4 not offered / not now, 5 money,
                                      // 6 no copy to upgrade

// (0.4.57c) An armour part's pieces too (types 1-5, "the armour tree"): a record of 40 bytes, + 0 its male model,
// + 4 its kind (bit 0x10: a gunner's; bits 0-1: a man's, a woman's), + 5 its rarity, + 6 bit 0x80 a piece the forge never makes (no recipe: the
// game's duplicates), + 7 its defense, + 8 its price (u16); its create recipes are the armour's (FUN_002f20ec kind 0).
// No piece upgrades into another: the tree joins the pieces of one look (the same model, the same kind), in the table's
// order (low rank, then high, then G), as one line.
constexpr u32 ARMOR_MODEL = 0x00, ARMOR_KIND = 0x04, ARMOR_GUNNER = 0x10, ARMOR_RARITY = 0x05, ARMOR_FLAGS = 0x06,
              ARMOR_NO_FORGE = 0x80, ARMOR_DEFENSE = 0x07, ARMOR_PRICE = 0x08, FIRST_ARMOR = 1, LAST_ARMOR = 5;
/// The hunter's status: the armour piece worn of type 1-5 (body, arms, waist, legs, head at + 0x70, 0x1c apart).
constexpr u32 ArmorWornAt(u32 type) { return STATUS_ARMOR + (type == 5 ? 4 : type - 1) * GEAR_REF; }

struct TreeClass {
    RCtx* ctx;
    u32 equipment, save, data, type;
    bool melee, armor;
    u32 count;
    u32 Record(u32 id) const { return GearRecord(ctx, equipment, type, id); }
    bool Real(u32 id) const {
        const u32 r = Record(id);
        if (r == 0) return false;
        if (armor) return (rd8(ctx, r + ARMOR_FLAGS) & ARMOR_NO_FORGE) == 0;
        const u32 flags = rd8(ctx, r + (melee ? 0x16 : 0x1c)) & 3;
        return flags == 1 || flags == 2;
    }
    u32 Price(u32 id) const {
        const u32 r = Record(id);
        if (r == 0) return 0;
        return armor ? rd16(ctx, r + ARMOR_PRICE) : rd32(ctx, r + (melee ? 4 : 8));
    }
    /// The upgrade record into `id` and how many materials it has; 0 when there is none (never for armour).
    u32 Upgrade(u32 id, u32* materials) const {
        if (armor) return 0;
        u32 record;
        if (type == GLAIVE) {
            record = CallGame(ctx, FN_GLAIVE_RECORD, {equipment, id});
            if (id != 0 && record == CallGame(ctx, FN_GLAIVE_RECORD, {equipment, 0})) return 0;
            *materials = 2;
        } else {
            record = CallGame(ctx, FN_UPGRADE_RECORD, {equipment, type, id});
            if (id != 0 && record == CallGame(ctx, FN_UPGRADE_RECORD, {equipment, type, 0})) return 0;
            *materials = 4;
        }
        return record != 0 && P().GuestMapped(record, 24) ? record : 0;
    }
    std::vector<u32> Children(u32 id) const {
        std::vector<u32> out;
        u32 materials = 0;
        const u32 record = Upgrade(id, &materials);
        if (record == 0) return out;
        const u32 n = type == GLAIVE ? 1 : 4, at = record + (type == GLAIVE ? GLAIVE_CHILD : UPGRADE_CHILDREN);
        for (u32 i = 0; i < n; ++i) {
            const u32 child = rd16(ctx, at + 2 * i);
            if (child != 0 && child != id && child < count && Real(child)) out.push_back(child);
        }
        return out;
    }
    u32 BoxSlots() const { return std::min<u32>(CallGame(ctx, FN_BOX_SLOTS, {save, data}), MOST_BOX); }
    u32 BoxRef(u32 slot) const { return data + BOX_AT + slot * GEAR_REF; }
    /// The create recipe of `id` (its index into the table), or -1.
    int Recipe(u32 id, u32* recipe) const {
        for (u32 index = 0; index < MOST_RECIPES; ++index) {
            const u32 r = CallGame(ctx, FN_CREATE_RECIPE, {equipment, armor ? RECIPE_ARMOR : RECIPE_WEAPON, index});
            if (r == 0 || !P().GuestMapped(r, 24) || rd8(ctx, r) == RECIPE_END) return -1;
            if (rd8(ctx, r) == type && rd16(ctx, r + RECIPE_ID) == id) {
                *recipe = r;
                return static_cast<int>(index);
            }
        }
        return -1;
    }
};

bool TreeClassOf(RCtx* ctx, int type, TreeClass* c) {
    const bool armor = type >= static_cast<int>(FIRST_ARMOR) && type <= static_cast<int>(LAST_ARMOR);
    if (!armor && (type < static_cast<int>(FIRST_WEAPON) || type > static_cast<int>(LAST_WEAPON))) return false;
    c->armor = armor;
    c->ctx = ctx;
    c->equipment = Equipment(ctx);
    c->save = rd32(ctx, ITEM_BOX_OWNER);
    if (c->equipment == 0 || !HeapPointer(c->save)) return false;
    c->data = c->save + SAVE_DATA;
    c->type = static_cast<u32>(type);
    c->melee = !armor && CallGame(ctx, FN_GEAR_MELEE, {c->equipment, c->type}) != 0;
    c->count = GearCount(ctx, c->equipment, c->type);
    return c->count > 0;
}

std::string TreeRead(RCtx* ctx, int type, bool can) {
    TreeClass c{};
    if (!TreeClassOf(ctx, type, &c)) return {};
    auto clean = [](std::string text) {
        for (char& ch : text) if (ch == '\t' || ch == '\n') ch = ' ';
        return text;
    };
    std::vector<int> owned(c.count, 0), upgradable(c.count, 0);
    for (u32 slot = 0, slots = c.BoxSlots(); slot < slots; ++slot) {
        const u32 ref = c.BoxRef(slot);
        const u32 id = rd16(ctx, ref + REF_ID);
        if (rd8(ctx, ref) != c.type || id == 0 || id >= c.count) continue;
        ++owned[id];
        if (CallGame(ctx, FN_CUSTOMIZED, {c.equipment, ref}) == 0) ++upgradable[id];
    }
    u32 worn_id = 0;
    if (const u32 hunter = TownHunter(ctx)) {
        const u32 status = rd32(ctx, hunter + MOD_HUNTER_STATUS), at = c.armor ? ArmorWornAt(c.type) : STATUS_WEAPON;
        if (HeapPointer(status) && rd8(ctx, status + at) == c.type) worn_id = rd16(ctx, status + at + REF_ID);
    }
    std::map<u32, std::pair<int, u32>> recipes;   // id -> (index, recipe)
    for (u32 index = 0; index < MOST_RECIPES; ++index) {
        const u32 r = CallGame(ctx, FN_CREATE_RECIPE, {c.equipment, c.armor ? RECIPE_ARMOR : RECIPE_WEAPON, index});
        if (r == 0 || !P().GuestMapped(r, 24) || rd8(ctx, r) == RECIPE_END) break;
        if (rd8(ctx, r) == c.type) recipes.emplace(rd16(ctx, r + RECIPE_ID), std::make_pair(static_cast<int>(index), r));
    }
    // (armour) each piece's next of the same look: the tree's line from it (the pieces of one model and kind, in order)
    std::map<u32, u32> next_of;
    if (c.armor) {
        std::map<u32, u32> last;   // model << 8 | kind -> the last piece of that look met
        for (u32 id = 1; id < c.count; ++id) {
            if (!c.Real(id)) continue;
            const u32 r = c.Record(id), model = rd16(ctx, r + ARMOR_MODEL);
            if (model == 0) continue;   // (no model: a piece that shows no head, not a look)
            const u32 look = model << 8 | rd8(ctx, r + ARMOR_KIND);   // (its kind: gunner, and who may wear it)
            if (const auto it = last.find(look); it != last.end()) next_of[it->second] = id;
            last[look] = id;
        }
    }
    std::set<u32> items;
    std::string text = "T " + std::to_string(type) + " " + std::to_string(c.melee ? 1 : 0) + " " + std::to_string(c.count) +
                       " " + std::to_string(rd32(ctx, c.save + SAVE_MONEY)) + " " + std::to_string(can ? 1 : 0) + "\n";
    std::string links;
    for (u32 id = 1; id < c.count; ++id) {
        if (!c.Real(id)) continue;
        const u32 r = c.Record(id);
        const bool m = c.melee, a = c.armor;
        // (armour: its rarity and defense; no affinity, element, status nor slots in the tree's lines)
        const int rarity = rd8(ctx, r + (a ? ARMOR_RARITY : m ? 0x13 : 0x04));
        const int attack = a ? rd8(ctx, r + ARMOR_DEFENSE) : rd16(ctx, r + (m ? 0x08 : 0x0c));
        const int affinity = a ? 0 : static_cast<s8>(rd8(ctx, r + (m ? 0x0b : 0x11)));
        const int element = a ? 0 : rd8(ctx, r + (m ? 0x0c : 0x12));
        const int element_value = a ? 0 : static_cast<s8>(rd8(ctx, r + (m ? 0x0d : 0x13)));
        const int status = a ? 0 : rd8(ctx, r + (m ? 0x0e : 0x14));
        const int status_value = a ? 0 : static_cast<s8>(rd8(ctx, r + (m ? 0x0f : 0x15)));
        const int slots = a ? 0 : rd8(ctx, r + 0x10);
        int flags = 0;
        if (id == worn_id) flags |= 1;
        if (CallGame(ctx, FN_GEAR_FLAG, {c.save, c.type, id, GEAR_HAD}) != 0) flags |= 2;
        if (CallGame(ctx, FN_GEAR_FLAG, {c.save, c.type, id, GEAR_NEW}) != 0) flags |= 8;   // the save's "new" mark
        if (!a && (rd8(ctx, r + (m ? 0x16 : 0x1c)) & 0x20) != 0) flags |= 32;   // (0.4.57d) it can be honed (Hone's test)
        {   // the first material of the upgrade into it was obtained once: the tree shows it then (0.4.56)
            u32 n = 0;
            if (const u32 up = c.Upgrade(id, &n)) {
                for (u32 i = 0; i < n; ++i) {
                    const u32 item = rd16(ctx, up + 4 * i);
                    if (item == 0) continue;
                    if (item < ITEM_COUNT && CallGame(ctx, FN_ITEM_SEEN, {c.save, c.data, item}) != 0) flags |= 16;
                    break;
                }
            }
        }
        int recipe_state = 0, forge_price = 0;
        if (const auto it = recipes.find(id); it != recipes.end()) {
            flags |= 4;
            recipe_state = static_cast<int>(CallGame(ctx, FN_RECIPE_STATE, {0, c.type, static_cast<u32>(it->second.first), 0}));
            forge_price = static_cast<int>(CallGame(ctx, FN_FORGE_PRICE, {c.equipment, c.type, id}));
            links += "C " + std::to_string(id);
            for (u32 i = 0; i < 4; ++i) {
                const u32 item = rd16(ctx, it->second.second + RECIPE_MATERIALS + 4 * i);
                const int n = static_cast<s16>(rd16(ctx, it->second.second + RECIPE_MATERIALS + 4 * i + 2));
                if (item != 0 && n > 0) links += " " + std::to_string(item) + " " + std::to_string(n), items.insert(item);
            }
            links += "\n";
        }
        text += "W " + std::to_string(id) + " " + std::to_string(rarity) + " " + std::to_string(attack) + " " +
                std::to_string(affinity) + " " + std::to_string(element) + " " + std::to_string(element_value) + " " +
                std::to_string(status) + " " + std::to_string(status_value) + " " + std::to_string(slots) + " " +
                std::to_string(c.Price(id)) + " " + std::to_string(flags) + " " + std::to_string(owned[id]) + " " +
                std::to_string(upgradable[id]) + " " + std::to_string(forge_price) + " " + std::to_string(recipe_state) +
                "\t" + clean(GearName(ctx, c.type, id)) + "\n";
        std::vector<u32> children = c.Children(id);
        if (c.armor) {
            if (const auto it = next_of.find(id); it != next_of.end()) children.push_back(it->second);
        }
        if (!children.empty()) {
            links += "K " + std::to_string(id);
            for (const u32 child : children) links += " " + std::to_string(child);
            links += "\n";
        }
        u32 materials = 0;
        if (const u32 up = c.Upgrade(id, &materials)) {
            std::string line;
            for (u32 i = 0; i < materials; ++i) {
                const u32 item = rd16(ctx, up + 4 * i);
                const int n = static_cast<s16>(rd16(ctx, up + 4 * i + 2));
                if (item != 0 && n > 0) line += " " + std::to_string(item) + " " + std::to_string(n), items.insert(item);
            }
            if (!line.empty()) links += "U " + std::to_string(id) + line + "\n";
        }
    }
    text += links;
    {   // the create recipes' order: the tree places its roots by it (0.4.56)
        std::vector<std::pair<int, u32>> order;
        for (const auto& [id, found] : recipes) order.emplace_back(found.first, id);
        std::sort(order.begin(), order.end());
        std::string line = "O";
        for (const auto& [index, id] : order) line += " " + std::to_string(id);
        text += line + "\n";
    }
    for (const u32 item : items)
        text += "I " + std::to_string(item) + " " + std::to_string(CallGame(ctx, FN_ITEM_COUNT, {c.save, item})) + "\t" +
                clean(ItemName(ctx, item)) + "\n";
    return text;
}

int TreeForge(RCtx* ctx, const TreeClass& c, u32 id) {
    u32 recipe = 0;
    const int index = c.Recipe(id, &recipe);
    if (index < 0) return 4;
    const u32 state = CallGame(ctx, FN_RECIPE_STATE, {0, c.type, static_cast<u32>(index), 0});
    if (state & RECIPE_HIDDEN) return 4;
    if (state & RECIPE_NO_MATERIALS) return 2;
    if (state & RECIPE_NO_MONEY) return 5;
    if (state & RECIPE_BOX_FULL) return 3;
    const u32 price = CallGame(ctx, FN_FORGE_PRICE, {c.equipment, c.type, id});
    GuestScratch ref(ctx, GEAR_REF);
    CallGame(ctx, FN_MAKE_RECORD, {c.equipment, ref.at, c.type, id});
    const u32 slot = CallGame(ctx, FN_GEAR_BOX_ADD, {c.save, c.data, rd8(ctx, ref.at), rd16(ctx, ref.at + REF_ID)}) & 0xffff;
    if (slot == NO_SLOT) return 3;
    CallGame(ctx, FN_MONEY_ADD, {c.save, static_cast<u32>(-static_cast<s32>(price))});
    for (u32 i = 0; i < 4; ++i) {
        const u32 item = rd16(ctx, recipe + RECIPE_MATERIALS + 4 * i);
        const int n = static_cast<s16>(rd16(ctx, recipe + RECIPE_MATERIALS + 4 * i + 2));
        if (item != 0 && n > 0) CallGame(ctx, FN_ITEM_TAKE, {SmithyTree::Object(ctx), item, static_cast<u32>(n)});
    }
    CallGame(ctx, FN_FORGE_TALLY, {c.save, ref.at});
    LogInfo("zax mods: forged weapon {} of class {} into slot {}", id, c.type, slot);
    return 1;
}

int TreeUpgrade(RCtx* ctx, const TreeClass& c, u32 id) {
    u32 materials = 0;
    const u32 record = c.Upgrade(id, &materials);
    if (record == 0 || id >= c.count || !c.Real(id)) return 4;
    // the copy: of a weapon that upgrades into `id`, not customized; the one chosen in Upgrade first (the tree opened
    // from it), then the one worn (the mod's copy_of)
    u32 copy = NO_SLOT;
    bool worn = false;
    const u32 chosen = SmithyTree::FixedSlot();
    if (chosen != NO_SLOT && chosen < c.BoxSlots()) {
        const u32 ref = c.BoxRef(chosen), parent = rd16(ctx, ref + REF_ID);
        if (rd8(ctx, ref) == c.type && parent != 0 && parent < c.count && c.Real(parent) &&
            CallGame(ctx, FN_CUSTOMIZED, {c.equipment, ref}) == 0) {
            const std::vector<u32> children = c.Children(parent);
            if (std::find(children.begin(), children.end(), id) != children.end()) copy = chosen, worn = true;
        }
    }
    for (u32 slot = 0, slots = c.BoxSlots(); copy == NO_SLOT && slot < slots; ++slot) {
        const u32 ref = c.BoxRef(slot), parent = rd16(ctx, ref + REF_ID);
        if (rd8(ctx, ref) != c.type || parent == 0 || parent >= c.count || !c.Real(parent)) continue;
        if (CallGame(ctx, FN_CUSTOMIZED, {c.equipment, ref}) != 0) continue;
        const std::vector<u32> children = c.Children(parent);
        if (std::find(children.begin(), children.end(), id) == children.end()) continue;
        const bool on = CallGame(ctx, FN_SLOT_WORN, {c.save, c.data, slot}) != 0;
        if (copy == NO_SLOT || (on && !worn)) copy = slot, worn = on;
        if (worn) break;
    }
    if (copy == NO_SLOT) return 6;
    for (u32 i = 0; i < materials; ++i) {
        const u32 item = rd16(ctx, record + 4 * i);
        const int n = static_cast<s16>(rd16(ctx, record + 4 * i + 2));
        if (item != 0 && n > 0 && static_cast<int>(CallGame(ctx, FN_ITEM_COUNT, {c.save, item})) < n) return 2;
    }
    const u32 price = c.Price(id);
    if (rd32(ctx, c.save + SAVE_MONEY) < price) return 5;
    const u32 copy_ref = c.BoxRef(copy);
    {   // its decorations back into the box
        GuestScratch decos(ctx, 16 + 0x40);
        const u32 n = std::min<u32>(CallGame(ctx, FN_DECO_COUNT, {c.equipment, copy_ref}), DECOS);
        CallGame(ctx, FN_DECO_IDS, {c.equipment, copy_ref, decos.at, 1});
        for (u32 i = 0; i < n; ++i) {
            const u32 deco = CallGame(ctx, FN_DECO_RECORD, {c.equipment, rd16(ctx, decos.at + 2 * i)});
            if (deco == 0 || !P().GuestMapped(deco, 2)) continue;
            CallGame(ctx, FN_ITEM_GIVE, {c.save, rd16(ctx, deco), 1, decos.at + 0x10});
        }
    }
    GuestScratch child(ctx, GEAR_REF);
    wr8(ctx, child.at, static_cast<u8>(c.type));
    wr16(ctx, child.at + REF_ID, static_cast<u16>(id));
    for (u32 i = 0; i < materials; ++i) {
        const u32 item = rd16(ctx, record + 4 * i);
        const int n = static_cast<s16>(rd16(ctx, record + 4 * i + 2));
        if (item != 0 && n > 0) CallGame(ctx, FN_ITEM_TAKE, {SmithyTree::Object(ctx), item, static_cast<u32>(n)});
    }
    CallGame(ctx, FN_FORGE_TALLY, {c.save, child.at});
    CallGame(ctx, FN_MONEY_ADD, {c.save, static_cast<u32>(-static_cast<s32>(price))});
    CallGame(ctx, FN_UPGRADE_APPLY, {c.save, c.data, copy, child.at});
    const u32 smithy = SmithyTree::Object(ctx);
    const u32 smithy_hunter = smithy != 0 ? rd32(ctx, smithy + SmithyTree::SMITHY_HUNTER) : 0;
    if (const u32 hunter = HeapPointer(smithy_hunter) ? smithy_hunter : TownHunter(ctx))
        CallGame(ctx, FN_HUNTER_REFRESH, {c.save, hunter, c.data, 1});
    if (CallGame(ctx, FN_SLOT_WORN, {c.save, c.data, copy}) != 0) {
        // (in the Smithy the game dresses the hunter again by its own mark, as after its own upgrade)
        if (smithy != 0) wr8(ctx, smithy + SmithyTree::SMITHY_GEAR_CHANGED, 1);
        else redress_pending.store(true, std::memory_order_relaxed);
    }
    LogInfo("zax mods: upgraded the copy in slot {} into weapon {} of class {}", copy, id, c.type);
    return 1;
}

void TreeStep(RCtx* ctx) {
    int asked = 0;
    std::vector<TreeOrder> orders;
    {
        std::lock_guard lock(tree_lock);
        std::swap(asked, tree_asked);
        orders.swap(tree_orders);
    }
    if (asked != 0 && !GearType(static_cast<u32>(asked))) asked = 0;   // (0.4.57d: the palico's tree is the Smithy's own reading)
    if (asked == 0 && orders.empty()) return;
    const bool can = InTownFree(ctx) || SmithyTree::Buying();
    for (const TreeOrder& order : orders) {
        TreeClass c{};
        int result = 4;
        if (can && TreeClassOf(ctx, order.type, &c) && order.id > 0 && static_cast<u32>(order.id) < c.count)
            result = order.kind == 1 ? TreeForge(ctx, c, static_cast<u32>(order.id))
                   : order.kind == 2 ? TreeUpgrade(ctx, c, static_cast<u32>(order.id)) : 4;
        if (const u32 sound = rd32(ctx, SOUND_MANAGER); sound != 0)
            CallGame(ctx, FN_PLAY_SOUND, {sound, result == 1 ? SOUND_DECIDE : SOUND_ERROR});
        tree_result.store(result, std::memory_order_relaxed);
        if (asked == 0) asked = order.type;   // (read again after a purchase)
    }
    std::string text = asked != 0 ? TreeRead(ctx, asked, can) : std::string();
    std::lock_guard lock(tree_lock);
    if (asked != 0) tree_text = std::move(text);
}

// ── layered gear (after the mod's equipment/layered, in the port's way) ───────────────────────────────────────────
// The mod gives the local hunter's model getters (FUN_002f4258 armour, FUN_002f0fd4 weapon) the looks it bought at
// the Smithy. Without recompiling, the port changes what those getters read: a piece the player chose a look for has,
// in the game's table, the look's models (an armour's male and female, a weapon's, the same class only; 0: no armour,
// the game's own "nothing worn" for that part), and has its own back when the look is taken off or the option is off.
// The app keeps the choices (a look per piece, not per character) and the engine writes them only in the village or
// the Gathering Hall with no menu of the game open, never in a quest (whose models were loaded before it began); then
// the hunter is dressed again. Record 0 (nothing worn) is never written. What it means: in this game every copy of that
// piece looks so (the box, the Smithy, another player wearing it); the other players see the real gear.
struct LookChoice {
    int type = 0, id = 0, look = 0;   // look: a piece of the same type, 0 no armour (armour only)
};
std::mutex layered_lock;
std::vector<LookChoice> layered_wanted;   // (layered_lock)
bool layered_dirty = false;               // (layered_lock) to be written
bool layered_asked = false;               // (layered_lock) the worn and the owned to read at the next frame
std::string layered_text;                 // (layered_lock) the last reading
std::map<u32, u32> layered_original;      // (engine thread) type << 16 | id -> the piece's own models

void LayeredApply(RCtx* ctx, const std::vector<LookChoice>& wanted) {
    const u32 equipment = Equipment(ctx);
    if (equipment == 0) return;
    std::map<u32, int> want;
    for (const LookChoice& l : wanted) {
        const u32 type = static_cast<u32>(l.type), id = static_cast<u32>(l.id);
        if (!GearType(type) || id == 0 || GearRecord(ctx, equipment, type, id) == 0) continue;
        if (l.look < 0 || (l.look == 0 && type >= FIRST_WEAPON)) continue;
        if (l.look > 0 && GearRecord(ctx, equipment, type, static_cast<u32>(l.look)) == 0) continue;
        want[type << 16 | id] = l.look;
    }
    for (const auto& [key, look] : want)
        if (!layered_original.count(key))
            layered_original[key] = GearModels(ctx, key >> 16, GearRecord(ctx, equipment, key >> 16, key & 0xffff));
    auto own = [&](u32 type, u32 id) {
        const auto it = layered_original.find(type << 16 | id);
        return it != layered_original.end() ? it->second : GearModels(ctx, type, GearRecord(ctx, equipment, type, id));
    };
    std::vector<std::pair<u32, u32>> targets;   // key -> models
    for (const auto& [key, original] : layered_original) {
        const auto it = want.find(key);
        const u32 type = key >> 16;
        targets.emplace_back(key, it == want.end() ? original : it->second == 0 ? 0 : own(type, static_cast<u32>(it->second)));
    }
    bool changed = false;
    for (const auto& [key, models] : targets) {
        const u32 type = key >> 16, record = GearRecord(ctx, equipment, type, key & 0xffff);
        if (record == 0) continue;
        if (type >= FIRST_WEAPON && (models & 0xffff) == 0) continue;   // (a weapon always has a model)
        if (GearModels(ctx, type, record) != models) SetGearModels(ctx, type, record, models), changed = true;
    }
    for (auto it = layered_original.begin(); it != layered_original.end();)
        it = want.count(it->first) ? std::next(it) : layered_original.erase(it);
    if (changed) {
        redress_pending.store(true, std::memory_order_relaxed);
        LogInfo("zax mods: layered gear, {} looks worn", want.size());
    }
}

std::string LayeredRead(RCtx* ctx, bool can) {
    const u32 equipment = Equipment(ctx), save = rd32(ctx, ITEM_BOX_OWNER), hunter = TownHunter(ctx);
    if (equipment == 0 || !HeapPointer(save) || hunter == 0) return {};
    const u32 status = rd32(ctx, hunter + MOD_HUNTER_STATUS);
    if (!HeapPointer(status)) return {};
    auto clean = [](std::string text) {
        for (char& ch : text) if (ch == '\t' || ch == '\n') ch = ' ';
        return text;
    };
    std::string text = can ? "1\n" : "0\n";
    std::set<u32> types;
    const u32 weapon = rd8(ctx, status + STATUS_WEAPON);
    // (0.4.55: each line has the piece's rarity too, 0 the first, after its id: the app tints its picture with it)
    auto rarity = [&](u32 type, u32 id) {
        return std::to_string(GearRarity(ctx, equipment, type, GearRecord(ctx, equipment, type, id)));
    };
    text += "W " + std::to_string(weapon) + " " + std::to_string(rd16(ctx, status + STATUS_WEAPON + REF_ID)) + " " +
            rarity(weapon, rd16(ctx, status + STATUS_WEAPON + REF_ID)) + "\t" +
            clean(GearName(ctx, weapon, rd16(ctx, status + STATUS_WEAPON + REF_ID))) + "\n";
    if (weapon >= FIRST_WEAPON && weapon <= LAST_WEAPON) types.insert(weapon);
    for (int i = 0; i < ARMOR_PARTS; ++i) {
        const u32 ref = status + STATUS_ARMOR + i * GEAR_REF, type = rd8(ctx, ref), id = rd16(ctx, ref + REF_ID);
        text += "W " + std::to_string(type) + " " + std::to_string(id) + " " + rarity(type, id) + "\t" +
                clean(GearName(ctx, type, id)) + "\n";
        if (type >= 1 && type <= 5) types.insert(type);
    }
    // the looks offered: the pieces of those types in the box or had once (a model for the part)
    std::set<u32> offered;
    const u32 data = save + SAVE_DATA;
    for (u32 slot = 0, slots = std::min<u32>(CallGame(ctx, FN_BOX_SLOTS, {save, data}), MOST_BOX); slot < slots; ++slot) {
        const u32 ref = data + BOX_AT + slot * GEAR_REF, type = rd8(ctx, ref), id = rd16(ctx, ref + REF_ID);
        if (types.count(type) && id != 0) offered.insert(type << 16 | id);
    }
    for (const u32 type : types)
        for (u32 id = 1, n = GearCount(ctx, equipment, type); id < n; ++id)
            if (CallGame(ctx, FN_GEAR_FLAG, {save, type, id, GEAR_HAD}) != 0) offered.insert(type << 16 | id);
    for (const u32 key : offered) {
        const u32 type = key >> 16, id = key & 0xffff;
        const auto it = layered_original.find(key);
        const u32 record = GearRecord(ctx, equipment, type, id);
        if (record == 0) continue;
        const u32 models = it != layered_original.end() ? it->second : GearModels(ctx, type, record);
        if (models == 0) continue;
        std::string name = clean(GearName(ctx, type, id));
        if (name.empty()) continue;
        text += "O " + std::to_string(type) + " " + std::to_string(id) + " " +
                std::to_string(GearRarity(ctx, equipment, type, record)) + "\t" + name + "\n";
    }
    return text;
}

bool layered_was_free = false;   // (engine thread) the last frame was in a town with no menu of the game open

/// (0.4.58) The hunter's pieces with their own models in the tables again (the Smithy's layered gear screen shows each
/// piece by itself), the looks to be written again once the town is free (LayeredStep).
void LayeredPristine(RCtx* ctx) {
    if (const u32 equipment = Equipment(ctx); equipment != 0)
        for (const auto& [key, models] : layered_original)
            if (const u32 record = GearRecord(ctx, equipment, key >> 16, key & 0xffff)) SetGearModels(ctx, key >> 16, record, models);
    layered_original.clear();
    std::lock_guard lock(layered_lock);
    layered_dirty = true;
}

namespace SmithyTree {   // (0.4.58, zax_smithy_looks.h) the cats' looks
void PalicoLooksApply(RCtx* ctx, const std::vector<LookChoice>& wanted);
}

void LayeredStep(RCtx* ctx) {
    const bool free_now = InTownFree(ctx);
    if (redress_pending.load(std::memory_order_relaxed) && free_now && RedressTownHunter(ctx))
        redress_pending.store(false, std::memory_order_relaxed);
    bool dirty, asked;
    std::vector<LookChoice> wanted;
    {
        std::lock_guard lock(layered_lock);
        // each time the town is back (from a quest, a menu, a new start of the game): the tables checked again
        if (free_now && !layered_was_free && (!layered_wanted.empty() || !layered_original.empty())) layered_dirty = true;
        layered_was_free = free_now;
        dirty = layered_dirty;
        asked = layered_asked;
        if (dirty) wanted = layered_wanted;
    }
    if (!dirty && !asked) return;
    const bool can = free_now;
    if (dirty && can) {
        LayeredApply(ctx, wanted);
        SmithyTree::PalicoLooksApply(ctx, wanted);   // (0.4.58) the cats' too
        std::lock_guard lock(layered_lock);
        layered_dirty = false;
    }
    if (!asked) return;
    std::string text = LayeredRead(ctx, can);
    std::lock_guard lock(layered_lock);
    layered_asked = false;
    layered_text = std::move(text);
}
