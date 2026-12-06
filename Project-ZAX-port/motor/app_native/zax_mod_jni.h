#pragma once
// (0.4.40, Project Zax) Included only by zax_main.cpp, after val_habar_input.h. The Java side's ZaxMod: the
// panel Ajustes › Mods › Gestionar mods and the touch controls' buttons for what the mod
// adds. The mod's options are the hooks' (zax_mod.h: read and changed on the emulation thread, as
// its own Mod Settings changes them); the kick and the C-stick are the touch controls' input; the two port settings are
// the ones a pair of the panel turns off when the mod's own does the same (mh4u-app.ini, read again when saved).
#include <jni.h>

#include "platform/weapon_names.h"  // (0.4.55: the icon sheet's item area, from the player's game)

#include <algorithm>
#include <array>
#include <string>
#include <vector>

// (0.4.44) A text for Java from UTF-8 (the game's names): through UTF-16, so that a character past U+FFFF or a
// malformed byte never reaches NewStringUTF (modified UTF-8 only); a malformed byte becomes U+FFFD.
inline jstring ZaxJavaText(JNIEnv* env, const std::string& text) {
    std::u16string out;
    out.reserve(text.size());
    for (std::size_t i = 0; i < text.size();) {
        const unsigned char c = static_cast<unsigned char>(text[i]);
        const int extra = c < 0x80 ? 0 : (c >> 5) == 6 ? 1 : (c >> 4) == 14 ? 2 : (c >> 3) == 30 ? 3 : -1;
        char32_t code = extra == 0 ? c : extra == 1 ? c & 0x1f : extra == 2 ? c & 0x0f : c & 0x07;
        bool ok = extra >= 0 && i + static_cast<std::size_t>(extra) < text.size();
        for (int k = 1; ok && k <= extra; ++k) {
            const unsigned char d = static_cast<unsigned char>(text[i + static_cast<std::size_t>(k)]);
            if ((d & 0xc0) != 0x80) ok = false;
            else code = code << 6 | (d & 0x3f);
        }
        if (!ok) {
            out.push_back(u'\ufffd');
            ++i;
            continue;
        }
        i += static_cast<std::size_t>(extra) + 1;
        if (code >= 0x10000) {
            code -= 0x10000;
            out.push_back(static_cast<char16_t>(0xd800 + (code >> 10)));
            out.push_back(static_cast<char16_t>(0xdc00 + (code & 0x3ff)));
        } else {
            out.push_back(static_cast<char16_t>(code));
        }
    }
    return env->NewString(reinterpret_cast<const jchar*>(out.data()), static_cast<jsize>(out.size()));
}

// [0] 1 the mod's options are in the running code, 2 a character is loaded; [1] the item wheel's switch (0 not chosen,
// 1 on, 2 off); [2] the mod's version; [3 + n] option n: its count | its installed place << 4 | the place in use << 8 |
// 1 << 12 when the character chose it.
extern "C" JNIEXPORT jintArray JNICALL Java_com_mh4u_projectzax_ZaxMod_snapshot(JNIEnv* env, jclass) {
    const Port::Hooks::ZaxModState s = Port::Hooks::ZaxModNow();
    constexpr int n = Port::Hooks::ZaxModState::kOptions;
    jint out[3 + n] = {};
    out[0] = (s.found ? 1 : 0) | (s.found && s.saved ? 2 : 0);
    out[1] = s.wheel;
    out[2] = s.version;
    for (int i = 0; i < n; ++i)
        out[3 + i] = s.count[i] | s.initial[i] << 4 | s.value[i] << 8 | (s.chosen[i] ? 1 << 12 : 0);
    jintArray array = env->NewIntArray(3 + n);
    if (array != nullptr) env->SetIntArrayRegion(array, 0, 3 + n, out);
    return array;
}
extern "C" JNIEXPORT jboolean JNICALL Java_com_mh4u_projectzax_ZaxMod_choose(JNIEnv*, jclass, jint id, jint place) {
    return Port::Hooks::ZaxModChoose(id, place);
}
extern "C" JNIEXPORT jboolean JNICALL Java_com_mh4u_projectzax_ZaxMod_wheel(JNIEnv*, jclass, jboolean on) {
    return Port::Hooks::ZaxModWheel(on);
}
extern "C" JNIEXPORT void JNICALL Java_com_mh4u_projectzax_ZaxMod_kick(JNIEnv*, jclass, jboolean held) {
    Port::Hooks::SetKickHeld(held);
}
// (0.2.0-beta 148) «Apuntado libre»: the shot button's drag, left and right; answers 0 none, 1 out of the sight, 2 in it
extern "C" JNIEXPORT jint JNICALL Java_com_mh4u_projectzax_ZaxMod_freeAim(JNIEnv*, jclass, jint way) {
    return Port::Hooks::SetFreeAim(way);
}
// (171) the same with the drag's up and down (1000 the finger all the way up): out of the sight the view tilts by it
extern "C" JNIEXPORT jint JNICALL Java_com_mh4u_projectzax_ZaxMod_freeAim2(JNIEnv*, jclass, jint way, jint up) {
    return Port::Hooks::SetFreeAim(way, up);
}
// (0.2.0-beta 148) «Paso atrás» del arco: the stick's angle toward the hunter's back (-1: no bow out)
extern "C" JNIEXPORT jint JNICALL Java_com_mh4u_projectzax_ZaxMod_backstep(JNIEnv*, jclass) {
    return Port::Hooks::BeginBackstep();
}
// (0.4.44) the button «Diálogo rápido» held: the mod's fast text in the port's own code (zax_mod_port.h)
extern "C" JNIEXPORT void JNICALL Java_com_mh4u_projectzax_ZaxMod_fastTalk(JNIEnv*, jclass, jboolean held) {
    Port::Hooks::SetFastTalkHeld(held);
}
// (0.4.59) the layered gear's panel open in the town: the camera round to the hunter's front, and back
extern "C" JNIEXPORT void JNICALL Java_com_mh4u_projectzax_ZaxMod_faceCamera(JNIEnv*, jclass, jboolean front) {
    Port::Hooks::FaceHunterCamera(front);
}
// (0.4.44) the item wheel in the port's own code: the pouch ("slot\titem\tcount\tname" a line each; "" with no hunter
// read yet) and the pick
// (0.2.0-beta 102) the item box for the wheel's editor: "0\titem\tcount\tname" a line each ("" until read)
extern "C" JNIEXPORT jstring JNICALL Java_com_mh4u_projectzax_ZaxMod_boxText(JNIEnv* env, jclass) {
    Port::Hooks::AskBox();
    bool known = false;
    std::string text;
    for (const auto& p : Port::Hooks::Box(&known)) {
        std::string name = p.name;
        for (char& c : name) if (c == '\t' || c == '\n') c = ' ';
        text += std::to_string(p.slot) + "\t" + std::to_string(p.item) + "\t" + std::to_string(p.count) + "\t" + name + "\n";
    }
    if (!known) text.clear();
    return ZaxJavaText(env, text);
}
extern "C" JNIEXPORT jstring JNICALL Java_com_mh4u_projectzax_ZaxMod_pouchText(JNIEnv* env, jclass) {
    Port::Hooks::AskPouch();
    bool known = false;
    std::string text;
    for (const auto& p : Port::Hooks::Pouch(&known)) {
        std::string name = p.name;
        for (char& c : name) if (c == '\t' || c == '\n') c = ' ';
        text += std::to_string(p.slot) + "\t" + std::to_string(p.item) + "\t" + std::to_string(p.count) + "\t" + name + "\n";
    }
    if (!known) text.clear();
    return ZaxJavaText(env, text);
}
// (0.4.55, Motor Zax) the game's own pictures for the wheel and the lists: an item's {cell, ARGB tint} as the running
// game has it (null before the first pouch read, or with none), and the icon sheet's item area read from the player's
// game ({width, height, then its pixels ARGB}; null while it is being read, or with none). Nothing of it is in the app.
extern "C" JNIEXPORT jintArray JNICALL Java_com_mh4u_projectzax_ZaxMod_itemLook(JNIEnv* env, jclass, jint item) {
    int cell = 0;
    std::uint32_t argb = 0;
    if (!Port::Hooks::ItemLook(item, &cell, &argb)) return nullptr;
    const jint out[2] = {cell, static_cast<jint>(argb)};
    jintArray array = env->NewIntArray(2);
    if (array) env->SetIntArrayRegion(array, 0, 2, out);
    return array;
}
extern "C" JNIEXPORT jintArray JNICALL Java_com_mh4u_projectzax_ZaxMod_itemSheet(JNIEnv* env, jclass) {
    const int language = Port::Hooks::ItemLanguage();
    if (language < 0) return nullptr;
    mh4n::platform::weapon_names::Prepare(language);  // (once a language)
    std::vector<std::uint8_t> rgba;
    int width = 0, height = 0;
    if (!mh4n::platform::weapon_names::ItemSheet(language, &rgba, &width, &height)) return nullptr;
    std::vector<jint> out(2 + static_cast<std::size_t>(width) * height);
    out[0] = width, out[1] = height;
    for (std::size_t i = 0; i < static_cast<std::size_t>(width) * height; ++i)
        out[2 + i] = static_cast<jint>(std::uint32_t{rgba[4 * i + 3]} << 24 | std::uint32_t{rgba[4 * i]} << 16 |
                                       std::uint32_t{rgba[4 * i + 1]} << 8 | rgba[4 * i + 2]);
    jintArray array = env->NewIntArray(static_cast<jsize>(out.size()));
    if (array) env->SetIntArrayRegion(array, 0, static_cast<jsize>(out.size()), out.data());
    return array;
}
// a piece of gear's {cell, ARGB tint}: its equipment type's cell and its rarity's colour, from the running game's tables
extern "C" JNIEXPORT jintArray JNICALL Java_com_mh4u_projectzax_ZaxMod_gearLook(JNIEnv* env, jclass, jint type, jint rarity) {
    int cell = 0;
    std::uint32_t argb = 0;
    if (!Port::Hooks::GearLook(type, rarity, &cell, &argb)) return nullptr;
    const jint out[2] = {cell, static_cast<jint>(argb)};
    jintArray array = env->NewIntArray(2);
    if (array) env->SetIntArrayRegion(array, 0, 2, out);
    return array;
}
// a texture of the player's game ({width, height, then its pixels ARGB}; null while it is being read, or with none):
// `arc` and `name` as the game names them, %L the folder of the game's language (platform/weapon_names.h)
extern "C" JNIEXPORT jintArray JNICALL Java_com_mh4u_projectzax_ZaxMod_gameTexture(JNIEnv* env, jclass, jstring arc, jstring name) {
    const int language = Port::Hooks::ItemLanguage();
    if (language < 0 || arc == nullptr || name == nullptr) return nullptr;
    auto text = [env](jstring s) {
        const char* chars = env->GetStringUTFChars(s, nullptr);
        std::string out = chars ? chars : "";
        if (chars) env->ReleaseStringUTFChars(s, chars);
        return out;
    };
    std::vector<std::uint8_t> rgba;
    int width = 0, height = 0;
    if (!mh4n::platform::weapon_names::GameTexture(language, text(arc), text(name), &rgba, &width, &height)) return nullptr;
    std::vector<jint> out(2 + static_cast<std::size_t>(width) * height);
    out[0] = width, out[1] = height;
    for (std::size_t i = 0; i < static_cast<std::size_t>(width) * height; ++i)
        out[2 + i] = static_cast<jint>(std::uint32_t{rgba[4 * i + 3]} << 24 | std::uint32_t{rgba[4 * i]} << 16 |
                                       std::uint32_t{rgba[4 * i + 1]} << 8 | rgba[4 * i + 2]);
    jintArray array = env->NewIntArray(static_cast<jsize>(out.size()));
    if (array) env->SetIntArrayRegion(array, 0, static_cast<jsize>(out.size()), out.data());
    return array;
}
// the game's text font: {an int[]: the font's size, its page's width and height, then six numbers a glyph (code, x, y,
// width, height, advance); a byte[]: the page's alpha, a byte a texel}; null while it is being read, or with none
extern "C" JNIEXPORT jobjectArray JNICALL Java_com_mh4u_projectzax_ZaxMod_gameFont(JNIEnv* env, jclass) {
    const int language = Port::Hooks::ItemLanguage();
    if (language < 0) return nullptr;
    std::vector<std::int32_t> glyphs;
    std::vector<std::uint8_t> alpha;
    int width = 0, height = 0, size = 0;
    if (!mh4n::platform::weapon_names::GameFont(language, &glyphs, &alpha, &width, &height, &size)) return nullptr;
    std::vector<jint> head{size, width, height};
    head.insert(head.end(), glyphs.begin(), glyphs.end());
    jintArray numbers = env->NewIntArray(static_cast<jsize>(head.size()));
    jbyteArray page = env->NewByteArray(static_cast<jsize>(alpha.size()));
    jclass object = env->FindClass("java/lang/Object");
    jobjectArray out = object ? env->NewObjectArray(2, object, nullptr) : nullptr;
    if (!numbers || !page || !out) return nullptr;
    env->SetIntArrayRegion(numbers, 0, static_cast<jsize>(head.size()), head.data());
    env->SetByteArrayRegion(page, 0, static_cast<jsize>(alpha.size()), reinterpret_cast<const jbyte*>(alpha.data()));
    env->SetObjectArrayElement(out, 0, numbers);
    env->SetObjectArrayElement(out, 1, page);
    return out;
}
extern "C" JNIEXPORT void JNICALL Java_com_mh4u_projectzax_ZaxMod_wheelPick(JNIEnv*, jclass, jint item) {
    Port::Hooks::WheelSelect(item);
}
extern "C" JNIEXPORT jint JNICALL Java_com_mh4u_projectzax_ZaxMod_wheelState(JNIEnv*, jclass) {
    return Port::Hooks::WheelResult();
}
// (0.4.44) the Hunting Horn's songs: a line each, "n1 n2 n3 n4 count lit state effect seconds\tname"; "" none
extern "C" JNIEXPORT jstring JNICALL Java_com_mh4u_projectzax_ZaxMod_hornText(JNIEnv* env, jclass) {
    std::string text;
    for (const auto& r : Port::Hooks::HornSongs()) {
        std::string name = r.name;
        for (char& c : name) if (c == '\t' || c == '\n') c = ' ';
        text += std::to_string(r.notes[0]) + " " + std::to_string(r.notes[1]) + " " + std::to_string(r.notes[2]) + " " +
                std::to_string(r.notes[3]) + " " + std::to_string(r.count) + " " + std::to_string(r.lit) + " " +
                std::to_string(r.state) + " " + std::to_string(r.effect) + " " +
                std::to_string(static_cast<int>(r.seconds_left)) + "\t" + name + "\n";
    }
    return ZaxJavaText(env, text);
}
// (0.4.44) the rare materials' exchange: the items to read, their reading ("can\n" then "item count room\tname" a line
// each), the trade and its result
extern "C" JNIEXPORT void JNICALL Java_com_mh4u_projectzax_ZaxMod_exchangeAsk(JNIEnv* env, jclass, jintArray items) {
    std::vector<int> list;
    if (items != nullptr) {
        const jsize n = std::min<jsize>(env->GetArrayLength(items), 1024);
        list.resize(static_cast<std::size_t>(n));
        if (n > 0) env->GetIntArrayRegion(items, 0, n, reinterpret_cast<jint*>(list.data()));
    }
    Port::Hooks::ExchangeAsk(list);
}
extern "C" JNIEXPORT jstring JNICALL Java_com_mh4u_projectzax_ZaxMod_exchangeText(JNIEnv* env, jclass) {
    bool can = false;
    const auto items = Port::Hooks::ExchangeItems(&can);
    std::string text = can ? "1\n" : "0\n";
    for (const auto& i : items) {
        std::string name = i.name;
        for (char& c : name) if (c == '\t' || c == '\n') c = ' ';
        text += std::to_string(i.item) + " " + std::to_string(i.count) + " " + std::to_string(i.room) + "\t" + name + "\n";
    }
    return ZaxJavaText(env, text);
}
extern "C" JNIEXPORT void JNICALL Java_com_mh4u_projectzax_ZaxMod_exchangeTrade(JNIEnv* env, jclass, jint rare,
                                                                                jintArray items, jintArray counts) {
    std::vector<std::pair<int, int>> pay;
    if (items != nullptr && counts != nullptr) {
        const jsize n = std::min<jsize>(std::min(env->GetArrayLength(items), env->GetArrayLength(counts)), 64);
        std::vector<jint> a(static_cast<std::size_t>(n)), b(static_cast<std::size_t>(n));
        if (n > 0) {
            env->GetIntArrayRegion(items, 0, n, a.data());
            env->GetIntArrayRegion(counts, 0, n, b.data());
        }
        for (jsize i = 0; i < n; ++i) pay.emplace_back(a[static_cast<std::size_t>(i)], b[static_cast<std::size_t>(i)]);
    }
    Port::Hooks::ExchangeTrade(rare, pay);
}
extern "C" JNIEXPORT jint JNICALL Java_com_mh4u_projectzax_ZaxMod_exchangeState(JNIEnv*, jclass) {
    return Port::Hooks::ExchangeResult();
}
// (0.4.44) the weapon tree: the class to read, its reading (Port::Hooks::TreeText's lines), a purchase and its result
extern "C" JNIEXPORT void JNICALL Java_com_mh4u_projectzax_ZaxMod_treeAsk(JNIEnv*, jclass, jint type) {
    Port::Hooks::TreeAsk(type);
}
extern "C" JNIEXPORT jstring JNICALL Java_com_mh4u_projectzax_ZaxMod_treeText(JNIEnv* env, jclass) {
    return ZaxJavaText(env, Port::Hooks::TreeText());
}
extern "C" JNIEXPORT void JNICALL Java_com_mh4u_projectzax_ZaxMod_treeBuy(JNIEnv*, jclass, jint kind, jint type, jint id) {
    Port::Hooks::TreeBuy(kind, type, id);
}
extern "C" JNIEXPORT jint JNICALL Java_com_mh4u_projectzax_ZaxMod_treeState(JNIEnv*, jclass) {
    return Port::Hooks::TreeResult();
}
// (0.4.57) the weapon tree in the Smithy itself (Port::Hooks::SmithyTreeState and the rest: hooks.h)
extern "C" JNIEXPORT jint JNICALL Java_com_mh4u_projectzax_ZaxMod_smithyState(JNIEnv*, jclass, jboolean wanted) {
    return Port::Hooks::SmithyTreeState(wanted == JNI_TRUE);
}
extern "C" JNIEXPORT jstring JNICALL Java_com_mh4u_projectzax_ZaxMod_smithyKeys(JNIEnv* env, jclass) {
    const std::string keys = Port::Hooks::SmithyTreeKeys();
    return keys.empty() ? nullptr : ZaxJavaText(env, keys);
}
extern "C" JNIEXPORT void JNICALL Java_com_mh4u_projectzax_ZaxMod_smithyOrder(JNIEnv*, jclass, jint serial, jint kind, jint id,
                                                                              jint way, jint sound) {
    Port::Hooks::SmithyTreeOrder(serial, kind, id, way, sound);
}
extern "C" JNIEXPORT void JNICALL Java_com_mh4u_projectzax_ZaxMod_smithyModal(JNIEnv*, jclass, jboolean on) {
    Port::Hooks::SmithyTreeModal(on == JNI_TRUE);
}
// (0.4.58) the Smithy's layered gear screen (Port::Hooks::SmithyLooksState and SmithyLooksText: hooks.h)
extern "C" JNIEXPORT jint JNICALL Java_com_mh4u_projectzax_ZaxMod_smithyLooksState(JNIEnv*, jclass) {
    return Port::Hooks::SmithyLooksState();
}
extern "C" JNIEXPORT jstring JNICALL Java_com_mh4u_projectzax_ZaxMod_smithyLooksText(JNIEnv* env, jclass) {
    const std::string text = Port::Hooks::SmithyLooksText();
    return env->NewStringUTF(text.c_str());
}
// (0.4.57d) the Smithy's menu line of layered gear (Port::Hooks::SmithyLineState: hooks.h)
extern "C" JNIEXPORT jint JNICALL Java_com_mh4u_projectzax_ZaxMod_smithyLine(JNIEnv*, jclass, jboolean wanted, jboolean closed) {
    return Port::Hooks::SmithyLineState(wanted == JNI_TRUE, closed == JNI_TRUE);
}
// (0.4.44) layered gear: the looks (type, id, look a piece, flat), the worn and the looks offered (Port::Hooks::LayeredText)
extern "C" JNIEXPORT void JNICALL Java_com_mh4u_projectzax_ZaxMod_layeredSet(JNIEnv* env, jclass, jintArray looks) {
    std::vector<std::array<int, 3>> list;
    if (looks != nullptr) {
        const jsize n = std::min<jsize>(env->GetArrayLength(looks), 3 * 64);
        std::vector<jint> flat(static_cast<std::size_t>(n));
        if (n > 0) env->GetIntArrayRegion(looks, 0, n, flat.data());
        for (jsize i = 0; i + 2 < n; i += 3)
            list.push_back({flat[static_cast<std::size_t>(i)], flat[static_cast<std::size_t>(i + 1)],
                            flat[static_cast<std::size_t>(i + 2)]});
    }
    Port::Hooks::LayeredSet(list);
}
extern "C" JNIEXPORT void JNICALL Java_com_mh4u_projectzax_ZaxMod_layeredAsk(JNIEnv*, jclass) {
    Port::Hooks::LayeredAsk();
}
extern "C" JNIEXPORT jstring JNICALL Java_com_mh4u_projectzax_ZaxMod_layeredText(JNIEnv* env, jclass) {
    return ZaxJavaText(env, Port::Hooks::LayeredText());
}
extern "C" JNIEXPORT void JNICALL Java_com_mh4u_projectzax_ZaxMod_cstick(JNIEnv*, jclass, jint x, jint y) {
    val_habar_cstick(x, y);
}
// 0: the port's lock-on ([Controls] LockOn, on by default); 1: a controller's right stick is the game's C-stick
// ([Controls] RightStick = cstick; camera, the port's own turn, by default). 1 on, 0 off.
extern "C" JNIEXPORT jint JNICALL Java_com_mh4u_projectzax_ZaxMod_portSetting(JNIEnv*, jclass, jint which) {
    if (which == 0) return zax_ajuste_bool("Controls", "LockOn", true) ? 1 : 0;
    if (which == 1) {
        std::string v = zax_ajuste("Controls", "RightStick", "camera");
        std::transform(v.begin(), v.end(), v.begin(), [](unsigned char c) { return static_cast<char>(std::tolower(c)); });
        return v == "cstick" ? 1 : 0;
    }
    return -1;
}
extern "C" JNIEXPORT jboolean JNICALL Java_com_mh4u_projectzax_ZaxMod_setPortSetting(JNIEnv*, jclass, jint which, jboolean on) {
    if (which == 0) zax_ajuste_poner("Controls", "LockOn", on ? "on" : "off");
    else if (which == 1) zax_ajuste_poner("Controls", "RightStick", on ? "cstick" : "camera");
    else return false;
    std::string error;
    if (!zax_ajustes_guardar(&error)) {
        Anotar("The mods' panel: saving a port setting: %s", error.c_str());
        return false;
    }
    return true;
}
