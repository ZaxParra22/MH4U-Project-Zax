// One screen: the game's touch-screen menus drawn on the top screen by the game itself (single_screen in mh4u.ini).
#pragma once

#include <cstdint>
#include <string>
#include <vector>

struct RCtx;

namespace Port::OneScreen {

/// The touch input bounds of the title's visible menu, after the game's one-screen transforms.
struct MenuTouch {
    bool visible = false;
    float scale = 1, tx = 0, ty = 0;
    std::uint32_t route=0;
    bool Map(float x, float y, float& touch_x, float& touch_y) const {
        if (!visible || scale <= 0) return false;
        touch_x = (x - 200 - tx) / scale + 160;
        touch_y = (y - 120 - ty) / scale + 120;
        return touch_x >= 0 && touch_x < 320 && touch_y >= 0 && touch_y < 240;
    }
};
/// The creation panel uses one projection for every live choice, label and modal.
constexpr MenuTouch CreationPlacement() { return {true, 0.55f, 108.0f, -48.0f}; }

/// Convert a touch on a visible relocated menu back to guest stylus pixels.
bool ConfirmationOpen(RCtx* ctx);
/// (0.0.1) ui006's button slots, for a talk's question (hooks' TalkAsks): bit 9 its groups are bound, bit 8 bound with
/// both the «Yes» and the «No» plates in any of its four slots (ConfirmationOpen asks for them in the first two).
std::uint32_t AnswerPlates(RCtx* ctx);
/// (0.0.6) The save's own «¿Quieres guardar tu progreso?» window is up (no page of the table: its pieces seen by Frame).
bool SaveWindowShown();
/// (0.0.6 prueba 375) The Smithy is up on the one screen (Frame's): its rows and its loose page take no touch.
bool SmithyShown();
/// (0.0.6 prueba 382) hooks' WideRows each frame: the phone's edges for the pieces kept inside at the Smithy.
void SetWideRows(std::uint32_t rows);
/// (0.0.1) The four slots' kinds as they are, one byte each from the first (the log's note of a waiting talk).
std::uint32_t PromptKinds(RCtx* ctx);
bool MapMenuTouch(float x, float y, float& sx, float& sy,std::uint32_t* route=nullptr);
/// (0.0.5c) A piece of the touch screen brought to the top one (its own frame, not the loose page's) is under the
/// top screen's point x, y: the game's touch takes the finger there, before a menu's list under it. Any thread.
bool PieceTouch(float x, float y);
/// (0.2.0-beta 171, Zax: «no responden el R y L… que respondan al tacto desde el inicio») A touch that is a button's
/// press: on a piece the game shows only as a button's guide (the creation's «L R Category»: its left half L, its right
/// half R), or anywhere while the game waits for a button with nothing on its touch screen (`waiting`: the title's
/// «PRESS A», the logos). x, y as MapMenuTouch's. Returns the button's HID bit (0 A, 8 R, 9 L), or -1.
int TouchButton(float x, float y, bool waiting);
/// (171, Zax: «check y volver… en new game no») The new hunter's screens show the game's own Accept / Back plates on the
/// main screen now (they answer the finger): the app's ✓ and ↶ are not needed over them.
bool CreationPlatesOnTop();
std::string TakeTouchLog();  // (158: the touches' diagnosis, for the log)

// (0.4.51, Project Zax) The player's own places for the menus the game draws on the top screen, over the table's: a
// block of the table (the root groups that move together) moved and scaled about the top screen's centre, or hidden.
// `key`: the block's (the least name hash of its groups), as UserBlocks gives it. dx, dy in the top screen's pixels. The
// app keeps them and gives them again at each start (ZaxMenuPlaces). (Top: kept for the values the app stores; it does
// nothing.)
enum class UserMode : int { Table = 0, Top = 1, Hidden = 2 };
void SetUserPlace(std::uint32_t key, UserMode mode, float dx, float dy, float scale);
void ClearUserPlaces();
/// What the placing screen shows: a block of touch-screen groups on the top screen now (state 1) or one the player hid
/// (4); its box in the top screen's pixels (0..400 across, 0..240 down).
struct UserBlock {
    std::uint32_t key = 0;
    int state = 0;
    float left = 0, top = 0, right = 0, bottom = 0;
    int block = -1;  // (0.2.0-beta 132) the table's block (onescreen_table.h, kDefaults' order), for its name
};
/// While on, Frame keeps the list UserBlocks returns (the last frame's).
void EditUserPlaces(bool on);
std::vector<UserBlock> UserBlocks();
/// (0.2.0-beta 132) A block's id in config/onescreen.json ("town.bar", "ui409:ui409_ticket"…), for its name on the
/// placing screen; "" for none.
const char* BlockId(int block);

/// hooks.cpp's sMhMain::frame, before the game's frame. Returns a line for the log, or "". `wide`: the top screen is
/// rendered wider than the console's 400 pixels (wide_render), so the menus placed on it are cut to those 400.
std::string Frame(RCtx* ctx, bool on, bool wide = false, bool creating = false);

// Neutral orthographic camera of the layout pass, before any editor projection was applied.
bool MapOrtho(RCtx* ctx,std::uint32_t draw,float (&matrix)[16]);

/// hooks.cpp's nLayout::objectConstants, after the game's, for every object of a layout pass (`screen` as below): the
/// scissor the object is drawn with, cut to the console's 400 pixels for a group placed on a wider top screen.
void ObjectScissor(RCtx* ctx, std::uint32_t object, std::uint32_t draw, std::uint32_t screen);

/// hooks.cpp's nLayout::objectConstants, after the game wrote the object's constants at `constants` (x, y, z, w, then
/// the colour) for the layout pass of `screen` (0 the top screen, 7 the touch screen).
void ObjectConstants(RCtx* ctx, std::uint32_t object, std::uint32_t draw, std::uint32_t constants,
                     std::uint32_t screen, float hud_x = 0, float hud_y = 0, float hud_scale = 1, float map_width = 0,
                     bool hud_part = false);
/// (0.0.7a) How much of the base's picture (536 of its pixels across, Zax's phone) this screen shows: the game's menus
/// are drawn as on it, made that much smaller about the middle (1: as they are).
void SetMenuShrink(float k);

/// (1.0.2) Whether `object` is a group this frame's arrangement places on the top screen (its own scale and move).
bool Placed(std::uint32_t object);

/// (0.4.60, Project Zax; Zax: «eventos táctiles para misión… cuadro que se toque, cuadro que se muestre») The quest
/// counter's board (lyt\lobby\ui409, the touch screen's in the game) as this frame draws it on the top screen: bit 0 one
/// of its pages is up (the levels, ui409_ticket; the quest list, ui409_list; the choice, ui409_q_menu), bit 1 its levels'
/// page (the rank's switch beside its heading). 0 with one screen off. Any thread.
std::uint32_t QuestBoardBits();
/// (0.2.0-beta 130) The town's pieces (its bar, tabs, map, name, online mark and buttons) are on the top screen, each a
/// piece of its own (config/onescreen.json, town_panel): the touch screen's corner picture is not needed. Any thread.
bool TownPanelOnTop();
/// (0.0.5c) In a hunt, the START menu's touch screen (Personalizar paneles, Grupos de paneles, Posición de la búsqueda de
/// cazador) is shown this frame: with the menu up, or the game paused from it. False with one screen off. Any thread.
bool HuntStartPanelShown();
/// (130) The top screen's picture across, in its pixels (400, or more with a wide picture): the town's pieces stand at
/// its right edge. The emulation thread, before Frame.
void SetPictureRows(std::uint32_t rows);
/// (0.2.0-beta 155) The target camera's (which 0) and the Signal's (1) panels taken from the touch screen to the top one
/// in a hunt: their slot (-1 none), and their HUD part's move (scale, then tx, ty in the top screen's pixels), or hidden.
void SetExtract(int which, int slot, float scale, float tx, float ty, bool hidden);
/// Which of those a group drawn now is (0 or 1), or -1.
int ExtractedPart(std::uint32_t object);

/// (1.0.2, the HUD's size: hooks.cpp) After ObjectConstants, a top-screen object that is not placed drawn with a copy of
/// the pass's constants as a placed group is: the top screen's pixels p go to scale * (p - centre) + centre + (tx, ty)
/// (the picture's centre; tx right, ty down). False when nothing was done (placed, nothing to do, or no room left).
bool ScaleObject(RCtx* ctx, std::uint32_t object, std::uint32_t draw, float scale, float tx, float ty);

}  // namespace Port::OneScreen
