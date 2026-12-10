// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
// MH4U-Project Zax (Zax, 0.4.69): the game's options while it runs (zax_opciones.h), our own. A change is written to
// mh4u.ini at once (the line where it is, comments and order kept; else added at the end) and, when the game can take it
// while it runs, handed to the game's own thread at its next frame (Port::Hooks::SetOption must run there). Below, the
// HUD layout editor's (ZaxHudLayoutPanel.java): what the game draws of its HUD, and the parts' places and sizes.
#include "zax_reemplazar.h"
#include "zax_opciones.h"

#ifdef __ANDROID__
#include <jni.h>
#endif

#include <algorithm>
#include <cerrno>
#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <fstream>
#include <map>
#include <mutex>
#include <set>
#include <sstream>
#include <string>
#include <utility>
#include <vector>

#include "zax_ajustes.h"
#include "zax_registro.h"
#include "hooks.h"
#include "mh4n/registry.h"
#include "mh4n/runtime.h"

namespace {

std::mutex g_lock;
std::string g_ini;                                           // the user's mh4u.ini
std::vector<std::pair<std::string, std::string>> g_pending;  // (for the game's thread)

// What Port::Hooks::SetOption takes while the game runs; any other key waits for the next start. The HUD's parts
// (hud_<part>) and item_bar, the place an older version kept the item bar's in, are taken too.
const std::set<std::string>& live_keys() {
    static const std::set<std::string> keys = {
        "fps", "refresh_rate", "even_pace", "fps_free", "dither", "antialiasing", "fov", "render_flags_set", "render_flags_clear",
        "kick", "target", "skip", "skip_panel", "skip_hint", "touch_overlay", "quest_overlay", "target_overlay",
        "hud_edges", "bloom", "motion_blur", "motion_blur_strength", "depth_of_field", "radial_blur", "haze",
        "skip_end", "skip_end_hold", "gather_all", "qol_hold_gather", "qol_flex_cancel", "qol_sharpen_cancel",
        "qol_rewards_no_limit", "rewards_send_all", "qol_drink_walk", "qol_drink_legs", "single_screen", "effects",
        "monsters_on_map", "damage_numbers", "damage_number_burst", "lock_light", "monster_health_bar", "monster_focus",
        "quick_items", "bow_aim", "net_sync", "horn_songs", "first_person", "fp_fov", "fp_shake", "fp_free", "fp_return", "fp_eye", "fp_lock_third", "town_camera", "zax_vitals_bars", "zax_vitals_style",
        "zax_sharp_style", "zax_vitals_fx", "zax_bar_type"};
    return keys;
}

// A line's text without the blanks around it
std::string bare(const std::string& s) {
    const auto first = s.find_first_not_of(" \t\r");
    if (first == std::string::npos) return "";
    const auto last = s.find_last_not_of(" \t\r");
    return s.substr(first, last - first + 1);
}

// "key = value" -> key and value; false for a comment, an empty line or one with no '='
bool split_line(const std::string& line, std::string* key, std::string* value) {
    const std::string t = bare(line);
    if (t.empty() || t[0] == '#') return false;
    const auto eq = t.find('=');
    if (eq == std::string::npos) return false;
    *key = bare(t.substr(0, eq));
    *value = bare(t.substr(eq + 1));
    return true;
}

// mh4u.ini with these keys set: each where it is, the new ones at the end; written beside it, then put in its place
bool write_ini(const std::map<std::string, std::string>& edits) {
    std::vector<std::string> lines;
    errno = 0;
    std::ifstream in(g_ini);
    if (!in && errno != ENOENT) return false;
    for (std::string line; std::getline(in, line);) lines.push_back(line);
    if (in.bad()) return false;
    in.close();
    std::set<std::string> done;
    for (std::string& line : lines) {
        std::string key, value;
        if (!split_line(line, &key, &value)) continue;
        const auto it = edits.find(key);
        if (it == edits.end()) continue;
        line = key + " = " + it->second;
        done.insert(key);
    }
    for (const auto& [key, value] : edits)
        if (!done.count(key)) lines.push_back(key + " = " + value);
    const std::string temp = g_ini + ".zax.tmp";
    {
        std::ofstream out(temp, std::ios::trunc);
        for (const std::string& line : lines) out << line << '\n';
        out.flush();
        if (!out) {
            std::remove(temp.c_str());
            return false;
        }
    }
    if (zax_reemplazar(temp.c_str(), g_ini.c_str()) != 0) {
        std::remove(temp.c_str());
        return false;
    }
    return true;
}

// (133) mh4u.ini with these keys under their new names: each old line takes the new key (dropped if the new one is there
// already). For a file from an earlier build or brought with «Importar». True when the file changed
bool rename_keys(const std::vector<std::pair<std::string, std::string>>& names) {
    std::vector<std::string> lines;
    std::ifstream in(g_ini);
    if (!in) return false;
    for (std::string line; std::getline(in, line);) lines.push_back(line);
    if (in.bad()) return false;
    in.close();
    std::set<std::string> present;
    for (const std::string& line : lines) {
        std::string key, value;
        if (split_line(line, &key, &value)) present.insert(key);
    }
    bool changed = false;
    std::vector<std::string> out;
    for (const std::string& line : lines) {
        std::string key, value;
        if (split_line(line, &key, &value)) {
            const auto it = std::find_if(names.begin(), names.end(), [&](const auto& n) { return n.first == key; });
            if (it != names.end()) {
                changed = true;
                if (present.insert(it->second).second) out.push_back(it->second + " = " + value);
                continue;
            }
        }
        out.push_back(line);
    }
    if (!changed) return false;
    const std::string temp = g_ini + ".zax.tmp";
    {
        std::ofstream file(temp, std::ios::trunc);
        for (const std::string& line : out) file << line << '\n';
        file.flush();
        if (!file) {
            std::remove(temp.c_str());
            return false;
        }
    }
    if (zax_reemplazar(temp.c_str(), g_ini.c_str()) != 0) {
        std::remove(temp.c_str());
        return false;
    }
    return true;
}

// (171, Zax: «el filo de World se quita para siempre») mh4u.ini without the World-style gauge's switch, under either of
// its names: who had it on gets the port's own blade (zax_sharp_style = 2). True when the file changed
bool drop_world_gauge() {
    std::vector<std::string> lines;
    std::ifstream in(g_ini);
    if (!in) return false;
    for (std::string line; std::getline(in, line);) lines.push_back(line);
    if (in.bad()) return false;
    in.close();
    bool found = false, was_on = false;
    std::vector<std::string> out;
    for (const std::string& line : lines) {
        std::string key, value;
        if (split_line(line, &key, &value) && (key == "world_sharpness" || key == "hf_world_sharpness")) {
            found = true;
            was_on = was_on || value == "1" || value == "true" || value == "on" || value == "yes";
            continue;
        }
        out.push_back(line);
    }
    if (!found) return false;
    if (was_on) {
        bool set = false;
        for (std::string& line : out) {
            std::string key, value;
            if (split_line(line, &key, &value) && key == "zax_sharp_style") {
                line = "zax_sharp_style = 2";
                set = true;
            }
        }
        if (!set) out.push_back("zax_sharp_style = 2");
    }
    const std::string temp = g_ini + ".zax.tmp";
    {
        std::ofstream file(temp, std::ios::trunc);
        for (const std::string& line : out) file << line << '\n';
        file.flush();
        if (!file) {
            std::remove(temp.c_str());
            return false;
        }
    }
    if (zax_reemplazar(temp.c_str(), g_ini.c_str()) != 0) {
        std::remove(temp.c_str());
        return false;
    }
    return true;
}

// On the game's thread, at each new frame: what was set since the last one
void hand_over(mh4n::Runtime& runtime) {
    runtime.OnFrame([](mh4n::u32, mh4n::u64) {
        std::vector<std::pair<std::string, std::string>> now;
        {
            std::lock_guard lock(g_lock);
            if (g_pending.empty()) return;
            now.swap(g_pending);
        }
        for (const auto& [key, value] : now) Port::Hooks::SetOption(key, value);
    });
}
MH4N_REGISTER(mh4n::BootStep, "zz.zax.opciones", mh4n::BootStep{mh4n::Phase::Started, hand_over});

}  // namespace

void zax_opciones_iniciar(const std::string& user_dir) {
    std::lock_guard lock(g_lock);
    g_ini = user_dir + "/mh4u.ini";
    // (133) the horn songs' switch lost its old prefix: its value keeps, once
    if (rename_keys({{"hf_horn_songs", "horn_songs"}}))
        std::fprintf(stderr, "[settings] mh4u.ini: horn_songs under its new name\n");
    if (drop_world_gauge()) std::fprintf(stderr, "[settings] mh4u.ini: the World-style gauge's switch is gone\n");
    // (135) The wait for a stalled player (net_sync) off, once, as 4u-native 1.0.2 has it: the old template wrote it on,
    // and in a far room it held the game back for up to 4.6 s at a time. The player can turn it on again (Red)
    if (!zax_ajuste_bool("Network", "NetSyncOff135", false)) {
        if (write_ini({{"net_sync", "off"}})) std::fprintf(stderr, "[settings] mh4u.ini: net_sync off (the wait for a stalled player), once\n");
        zax_ajuste_poner("Network", "NetSyncOff135", "on");
        zax_ajustes_guardar();
    }
    // (0.2.0-beta) The weapon's gauge is a part of its own now (hud_weapon): where the player had moved, sized or
    // hidden the sharpness with it, it starts from the same place, size and state, once
    const auto ini = zax_ini_leer(g_ini);
    if (!ini.empty() && ini.find("hud_weapon") == ini.end()) {
        std::map<std::string, std::string> edits;
        if (const auto filo = ini.find("hud_sharpness"); filo != ini.end()) edits["hud_weapon"] = filo->second;
        if (const auto ocultos = ini.find("hud_hidden"); ocultos != ini.end()) {
            const unsigned long m = std::strtoul(ocultos->second.c_str(), nullptr, 10);
            if ((m & 4u) != 0 && (m & 128u) == 0) edits["hud_hidden"] = std::to_string(m | 128u);
        }
        if (edits.find("hud_weapon") == edits.end() && !edits.empty()) edits["hud_weapon"] = "0 0";
        if (!edits.empty() && write_ini(edits))
            std::fprintf(stderr, "[settings] mh4u.ini: the weapon's gauge starts where the sharpness was (hud_weapon)\n");
    }
    // (0.2.0-beta 132) The Frenzy's mark is a part of its own too (hud_frenzy): it starts where the bars' move and size
    // left it (its own pivot is 14 pixels under theirs: the same place at any size) and hidden if they were, once
    const auto otra = zax_ini_leer(g_ini);
    if (!otra.empty() && otra.find("hud_frenzy") == otra.end()) {
        std::map<std::string, std::string> edits;
        if (const auto barras = otra.find("hud_bars"); barras != otra.end()) {
            std::istringstream coords(barras->second);
            float dx = 0, dy = 0;
            int percent = 100;
            if ((coords >> dx >> dy) && std::isfinite(dx) && std::isfinite(dy)) {
                if (!(coords >> percent)) percent = 100;
                percent = std::clamp(percent, 50, 200);
                dy += 14.0f * (percent / 100.0f - 1.0f);
                edits["hud_frenzy"] = std::to_string(std::lround(dx)) + " " + std::to_string(std::lround(dy)) + " " +
                                      std::to_string(percent);
            }
        }
        if (const auto ocultos = otra.find("hud_hidden"); ocultos != otra.end()) {
            const unsigned long m = std::strtoul(ocultos->second.c_str(), nullptr, 10);
            if ((m & 2u) != 0 && (m & 256u) == 0) edits["hud_hidden"] = std::to_string(m | 256u);
        }
        if (edits.find("hud_frenzy") == edits.end()) edits["hud_frenzy"] = "0 0";
        if (write_ini(edits))
            std::fprintf(stderr, "[settings] mh4u.ini: the Frenzy's mark starts where the bars left it (hud_frenzy)\n");
    }
}

bool zax_opcion_al_reiniciar(const std::string& key) {
    if (live_keys().count(key) || key == "item_bar") return false;
    return key.rfind("hud_", 0) != 0;
}

bool zax_opcion_solo_ahora(const std::string& clave, const std::string& valor) {
    if (live_keys().count(clave) == 0) return false;
    std::lock_guard lock(g_lock);
    g_pending.emplace_back(clave, valor);
    return true;
}

bool zax_opcion_poner(const std::string& key, const std::string& value) {
    std::lock_guard lock(g_lock);
    if (!g_ini.empty()) {
        // (in the log, with the session's time, what changed: [settings])
        const auto before = zax_ini_leer(g_ini);
        const auto was = before.find(key);
        if (was == before.end() || was->second != value)
            std::fprintf(stderr, "[settings] %s mh4u.ini: %s from %s to %s\n", zax_reloj(), key.c_str(),
                         was == before.end() ? "(none)" : zax_ocultar(was->second).c_str(), zax_ocultar(value).c_str());
        if (!write_ini({{key, value}})) return false;
    }
    if (zax_opcion_al_reiniciar(key)) return false;
    g_pending.emplace_back(key, value);
    return true;
}

std::string zax_opcion(const std::string& key, const std::string& fallback) {
    std::lock_guard lock(g_lock);
    std::ifstream in(g_ini);
    std::string value = fallback;
    for (std::string line, k, v; std::getline(in, line);)
        if (split_line(line, &k, &v) && k == key) value = v;  // (the last one, as the game reads it)
    return value;
}

// ---- the HUD layout editor's engine side, for the phone's (ZaxHudLayoutPanel.java, through the JNI below) and the PC's
// (pc/motor/zax_pc_hud.cpp). zax_hud_foto: the top screen's width, then each part's box (left, top, right, bottom, in
// the top screen's pixels at its kept size and with no offset) and its kept offset (dx, dy), then each part's pivot (x,
// y) and size (1 = the game's); empty while the game has not drawn its HUD.
bool zax_hud_foto(std::vector<float>& out) {
    const auto game = Port::Hooks::CurrentGameState();
    constexpr int count = Port::Hooks::HUD_PART_COUNT;
    static_assert(count == 11);  // (132: the Frenzy's mark, the ninth; 155: the target camera's and the Signal's panels)
    out.clear();
    if (game.frame == 0 || game.top_width <= 0) return false;
    constexpr int length = 1 + count*9;
    std::vector<float> data(length, 0.f);
    data[0] = static_cast<float>(game.top_width);
    for (int i = 0; i < count; ++i) {
        const auto& part = game.hud[i];
        if (!(part.rect[2] > part.rect[0] && part.rect[3] > part.rect[1])) return false;
        float* row = data.data() + 1 + 6*i;
        // Live previews may still be queued when a new editor opens. Recover the neutral box
        // from the frame actually drawn, then express it at the committed position and scale.
        const std::string key = std::string("hud_") + Port::Hooks::HudPartKey(i);
        const std::string stored = zax_opcion(key, i == 6 ? zax_opcion("item_bar","0 0") : "0 0");
        std::istringstream coords(stored);
        float dx=0,dy=0;int percent=100;
        if (!(coords>>dx>>dy) || !std::isfinite(dx) || !std::isfinite(dy)) dx=dy=0;
        if (!(coords>>percent)) percent=100;
        float scale=std::clamp(percent,50,200)/100.0f;
        const bool framed=i==4 && (game.quest_map_measured || (game.place==Port::Hooks::GameState::PLACE_TOWN &&
                                  game.menu==0 && game.town_panel==2));
        if(framed) {
            const float w=(part.rect[2]-part.rect[0])*data[0]/part.scale;
            const float h=(part.rect[3]-part.rect[1])*240.f/part.scale;
            scale=std::min(scale,std::min((game.map_view[2]-game.map_view[0]-6)/w,(game.map_view[3]-game.map_view[1]-6)/h));
        }
        for (int j=0;j<4;++j) {
            const int axis=j&1;
            const float local=part.rect[j]*(axis?240.f:data[0])-part.offset[axis]-part.pivot[axis];
            row[j]=part.pivot[axis]+local*scale/part.scale;
        }
        // Positions saved in one scene may extend beyond the next village's map or a smaller viewport.
        row[4]=std::clamp(dx,std::min(-row[0],data[0]-row[2]),std::max(-row[0],data[0]-row[2]));
        row[5]=std::clamp(dy,std::min(-row[1],240.f-row[3]),std::max(-row[1],240.f-row[3]));
        if(framed) {
            row[4]=std::clamp(dx,game.map_view[0]+3-row[0],std::max(game.map_view[0]+3-row[0],game.map_view[2]-3-row[2]));
            row[5]=std::clamp(dy,game.map_view[1]+3-row[1],std::max(game.map_view[1]+3-row[1],game.map_view[3]-3-row[3]));
        }
        float* extra = data.data() + 1 + count*6 + 3*i;
        extra[0] = part.pivot[0]; extra[1] = part.pivot[1]; extra[2] = scale;
    }
    out = std::move(data);
    return true;
}

int zax_hud_ocultos() {
    const std::string stored = zax_opcion("hud_hidden", "0");
    char* end = nullptr;
    const unsigned long mask = std::strtoul(stored.c_str(), &end, 10);
    return end != stored.c_str() ? static_cast<int>(mask & ((1u << Port::Hooks::HUD_PART_COUNT) - 1)) : 0;
}

bool zax_hud_ocultar(int mask, bool save) {
    if (mask < 0 || mask >= (1 << Port::Hooks::HUD_PART_COUNT)) return false;
    std::map<std::string,std::string> edits{{"hud_hidden", std::to_string(mask)}};
    std::lock_guard lock(g_lock);
    if (save && (g_ini.empty() || !write_ini(edits))) return false;
    g_pending.insert(g_pending.end(), edits.begin(), edits.end());
    return true;
}

int zax_hud_dibujados() {
    const auto game = Port::Hooks::CurrentGameState();
    int mask = 0;
    for (int i = 0; i < Port::Hooks::HUD_PART_COUNT; ++i)
        if (game.hud[i].seen) mask |= 1 << i;
    return mask;
}

int zax_hud_mapa() {
    const auto game = Port::Hooks::CurrentGameState();
    const auto& map = game.hud[4];
    int bits = 0;
    if (game.place == Port::Hooks::GameState::PLACE_QUEST) bits |= 1;
    if (game.place == Port::Hooks::GameState::PLACE_TOWN) bits |= 2;
    if (game.menu != 0) bits |= 4;
    if (game.quest_map_measured) bits |= 8;
    if (map.shown) bits |= 16;
    if (map.seen) bits |= 32;
    if (game.town_panel == 2) bits |= 64;
    return bits;
}

void zax_hud_restaurar(int changed) {
    // A village map can clamp an offset valid on the quest HUD. Restore the stored value
    // verbatim so cancelling a village edit also restores the next mission's layout.
    std::map<std::string,std::string> original;
    for (int i=0;i<Port::Hooks::HUD_PART_COUNT;++i) {
        if (!(changed & (1<<i))) continue;
        const std::string key=std::string("hud_")+Port::Hooks::HudPartKey(i);
        original[key]=zax_opcion(key,i==6?zax_opcion("item_bar","0 0"):"0 0");
    }
    std::lock_guard lock(g_lock);
    g_pending.insert(g_pending.end(),original.begin(),original.end());
}

bool zax_hud_aplicar(const float* coords, int changed, bool save) {
    constexpr int count = Port::Hooks::HUD_PART_COUNT;
    if (coords == nullptr || changed < 0 || changed >= 1<<count) return false;
    std::map<std::string,std::string> edits;
    for (int i = 0; i < count; ++i) {
        if (!(changed & (1<<i))) continue;
        const float dx = coords[i*3], dy = coords[i*3+1], scale = coords[i*3+2];
        // (0.2.0-beta 132) across a wider picture: up to 1024 pixels (hooks.cpp's own limit)
        if (!std::isfinite(dx) || !std::isfinite(dy) || std::fabs(dx)>1024 || std::fabs(dy)>240 || !std::isfinite(scale) || scale<50 || scale>200) return false;
        auto value = std::to_string(std::lround(dx)) + " " + std::to_string(std::lround(dy)) + " " + std::to_string(std::lround(scale));
        edits[std::string("hud_")+Port::Hooks::HudPartKey(i)] = value;
        if (i==6) edits["item_bar"] = value;  // (the part of the items)
    }
    if (edits.empty()) return true;
    std::lock_guard lock(g_lock);
    if (save && (g_ini.empty() || !write_ini(edits))) return false;
    g_pending.insert(g_pending.end(), edits.begin(), edits.end());
    return true;
}

#ifdef __ANDROID__  // (the phone's editor: ZaxHudLayoutPanel.java)
extern "C" JNIEXPORT jfloatArray JNICALL
Java_com_mh4u_projectzax_ZaxHudLayoutPanel_snapshot(JNIEnv* env, jclass) {
    std::vector<float> data;
    if (!zax_hud_foto(data)) return nullptr;
    auto result = env->NewFloatArray(static_cast<jsize>(data.size()));
    if (result) env->SetFloatArrayRegion(result, 0, static_cast<jsize>(data.size()), data.data());
    return result;
}

// (0.4.38) The game's HUD parts hidden in the layout editor (hud_hidden, a bit each in HudPartKey's order), and their
// change: live while the editor shows it, kept in mh4u.ini on confirmation.
extern "C" JNIEXPORT jint JNICALL
Java_com_mh4u_projectzax_ZaxHudLayoutPanel_hiddenParts(JNIEnv*, jclass) { return zax_hud_ocultos(); }
extern "C" JNIEXPORT jboolean JNICALL
Java_com_mh4u_projectzax_ZaxHudLayoutPanel_hideParts(JNIEnv*, jclass, jint mask, jboolean save) {
    return zax_hud_ocultar(mask, save) ? JNI_TRUE : JNI_FALSE;
}

// (0.4.38) The game's HUD parts it has drawn in this place, a bit each (HudPartKey's order): the layout editor shows
// no empty box for one the game does not draw (the target camera's icon in a hunt that has none).
extern "C" JNIEXPORT jint JNICALL
Java_com_mh4u_projectzax_ZaxHudLayoutPanel_shownParts(JNIEnv*, jclass) { return zax_hud_dibujados(); }

// (0.2.0-beta, Zax: «el mapa ahora no se muestra para modificar ni tamaño ni HUD») What the layout editor says of the
// map while it frames it: 1 a quest, 2 a town, 4 a menu of the game has the controls, 8 the map's terrain is measured on
// the top screen now, 16 the part was drawn in the last frames, 32 at least once, 64 the town's touch screen on its map.
extern "C" JNIEXPORT jint JNICALL
Java_com_mh4u_projectzax_ZaxHudLayoutPanel_mapState(JNIEnv*, jclass) { return zax_hud_mapa(); }

extern "C" JNIEXPORT void JNICALL
Java_com_mh4u_projectzax_ZaxHudLayoutPanel_restore(JNIEnv*, jclass, jint changed) { zax_hud_restaurar(changed); }

extern "C" JNIEXPORT jboolean JNICALL
Java_com_mh4u_projectzax_ZaxHudLayoutPanel_apply(JNIEnv* env, jclass, jfloatArray positions, jint changed, jboolean save) {
    constexpr int count = Port::Hooks::HUD_PART_COUNT;
    if (!positions || env->GetArrayLength(positions) != count*3) return JNI_FALSE;
    jfloat coords[count*3];
    env->GetFloatArrayRegion(positions, 0, count*3, coords);
    if (env->ExceptionCheck()) return JNI_FALSE;
    return zax_hud_aplicar(coords, changed, save) ? JNI_TRUE : JNI_FALSE;
}
#endif  // __ANDROID__
