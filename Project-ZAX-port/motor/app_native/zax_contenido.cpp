// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
// MH4U-Project Zax (Zax, 0.4.73): the game's title and the port's own cheats (zax_contenido.h); and the session's drink
// mod (ZaxDrinkMod.java, 0.4.4x).
#include "zax_contenido.h"

#include <jni.h>
#include <sys/stat.h>
#include <unistd.h>

#include <cstdio>
#include <fstream>
#include <iterator>
#include <string>
#include <vector>

#include "cheats/cheat_engine.h"
#include "cheats/gateway_cheat.h"
#include "mods/mod_list.h"

namespace {

constexpr unsigned long long kUsa = 0x0004000000126300ull;
constexpr char kNote[] = "app_cheats_added.txt";  // (the note every earlier version wrote: a folder already filled stays filled)

std::string Slurp(const std::string& path) {
    std::ifstream in(path, std::ios::binary);
    return std::string(std::istreambuf_iterator<char>(in), std::istreambuf_iterator<char>());
}

std::string WithoutTrailing(std::string s, const char* chars) {
    const size_t end = s.find_last_not_of(chars);
    s.erase(end == std::string::npos ? 0 : end + 1);
    return s;
}

// The cheats of a text, each from its [Name] line to the next one's: (its name line, the whole block)
std::vector<std::pair<std::string, std::string>> Blocks(const std::string& text) {
    std::vector<std::pair<std::string, std::string>> out;
    size_t at = text.find('[');
    while (at != std::string::npos) {
        const size_t line_end = text.find('\n', at);
        size_t next = text.find("\n[", at);
        next = next == std::string::npos ? text.size() : next + 1;
        const std::string name = text.substr(at, (line_end == std::string::npos ? text.size() : line_end) - at);
        out.emplace_back(WithoutTrailing(name, "\r "), WithoutTrailing(text.substr(at, next - at), "\r\n"));
        at = next < text.size() ? next : std::string::npos;
    }
    return out;
}

}  // namespace

unsigned long long zax_juego_titulo(const std::string& game_folder) {
    unsigned char header[0x208];
    std::ifstream in(game_folder + "/exheader.bin", std::ios::binary);
    if (!in.read(reinterpret_cast<char*>(header), sizeof header)) return kUsa;
    unsigned long long id = 0;
    for (int i = 0x207; i >= 0x200; --i) id = id << 8 | header[i];  // (the program id, little-endian)
    id &= ~0x0000000E00000000ull;  // (an update's: its base game's)
    return id >> 32 == 0x00040000ull ? id : kUsa;
}

void zax_trucos_propios(const std::string& user_dir, unsigned long long title, const std::string& text) {
    if (user_dir.empty() || text.empty()) return;
    const std::string folder = user_dir + "/cheats", note = folder + "/" + kNote;
    if (access(note.c_str(), F_OK) == 0) return;
    const std::string path = mh4n::cheats::CheatFilePath(user_dir, title);
    const std::string file = Slurp(path);
    std::string added;
    int count = 0;
    for (const auto& [name, block] : Blocks(text)) {
        if (file.find(name) != std::string::npos) continue;  // (already there, on or off)
        added += block + "\n\n";
        ++count;
    }
    mkdir(folder.c_str(), 0770);
    if (count > 0) {
        std::ofstream out(path, std::ios::binary | std::ios::app);
        if (!file.empty()) out << (file.back() == '\n' ? "\n" : "\n\n");
        out << added;
        if (!out) {
            std::fprintf(stderr, "[Info] App: the port's cheats: %s could not be written\n", path.c_str());
            return;
        }
    }
    std::ofstream(note) << "The port's own cheats (faster eating and drinking) were added to this folder's cheats file once.\n";
    std::fprintf(stderr, "[Info] App: the port's cheats: %d added to %s, off\n", count, path.c_str());
}

// ---- the session's drink mod (ZaxDrinkMod.java): for this run only, checked against the game's code -------------------

extern "C" JNIEXPORT jstring JNICALL Java_com_mh4u_projectzax_ZaxDrinkMod_gameCode(JNIEnv* env, jclass) {
    const auto library = mh4n::mods::RunningLibrary();
    const std::string folder = mh4n::mods::RunningGameFolder();
    const bool usa_code = library.known && mh4n::mods::RunningProgramId() == kUsa && library.text_base == 0x00100000 &&
                          library.text_size == 0x00CEC734;
    return usa_code && !folder.empty() ? env->NewStringUTF((folder + "/code.bin").c_str()) : nullptr;
}

// action: -1 asks whether it is on, 0 takes it off, 1 puts the mod of `path` on (1 on, 0 off, negative: why not)
extern "C" JNIEXPORT jint JNICALL Java_com_mh4u_projectzax_ZaxDrinkMod_change(JNIEnv* env, jclass, jstring path, jint action) {
    const auto engine = mh4n::cheats::Current();
    if (!engine) return -1;
    if (action < 0) return engine->DrinkModActive() ? 1 : 0;
    if (action == 0) {
        engine->SetDrinkMod(nullptr);
        return 0;
    }
    if (path == nullptr ||
        !mh4n::mods::CheckCode(mh4n::mods::RunningGameFolder(), {}, mh4n::mods::RunningLibrary()).matches)
        return -2;
    const char* chars = env->GetStringUTFChars(path, nullptr);
    if (chars == nullptr) return -3;
    const std::string file = chars;
    env->ReleaseStringUTFChars(path, chars);
    const auto mods = mh4n::cheats::GatewayCheat::LoadFile(file);
    if (mods.size() != 1 || mods[0]->InvalidLines() != 0 || mods[0]->GetName() != "Trago rapido (beber x2.5)") return -3;
    return engine->SetDrinkMod(mods[0]) ? 1 : -4;
}
