// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
// MH4U-Project Zax (Zax, 0.4.68): the room's chat for the port's own chat column (ZaxChat.java, Zax's choice «chat B»:
// a fourth column of the menu at the right, with its tabs, the lines as rows, quick replies and a bar to write). The
// room's lines and its sending are the engine's (zax_sala.h); this hands them across threads: the SDL thread copies
// each new line here and sends what was written (zax_charla_frame, from zax_capa.cpp), the app's thread reads and
// writes through the JNI below. Our own.
#ifdef __ANDROID__

#include <jni.h>

#include <atomic>
#include <cstdio>
#include <deque>
#include <mutex>
#include <string>
#include <vector>

#include "zax_ajustes.h"
#include "mh4n/rooms.h"
#include "zax_sala.h"
#include "zax_json.h"

namespace {

struct Line {
    unsigned serial = 0;
    const char* kind = "chat";
    std::string nick, text;
};

std::mutex g_lock;
std::vector<Line> g_lines;            // (the last 200)
std::deque<std::string> g_outgoing;   // what the column sent, for the SDL thread to say
std::atomic<bool> g_in_room{false}, g_open{false};
unsigned g_copied = 0;                // the newest serial copied (SDL thread)

const char* kind_of(ZaxSalaLinea::Tipo t) {
    switch (t) {
    case ZaxSalaLinea::Charla: return "chat";
    case ZaxSalaLinea::Mia: return "mine";
    case ZaxSalaLinea::Entro: return "joined";
    case ZaxSalaLinea::Salio: return "left";
    case ZaxSalaLinea::Sacado: return "kicked";
    case ZaxSalaLinea::Vetado: return "banned";
    case ZaxSalaLinea::EntreYo: return "you_joined";
    case ZaxSalaLinea::SaliYo: return "you_left";
    default: return nullptr;  // (failures stay notices over the game)
    }
}

std::string utf8_of(JNIEnv* env, jbyteArray bytes) {
    if (!bytes) return {};
    const jsize n = env->GetArrayLength(bytes);
    std::string out(static_cast<size_t>(n), '\0');
    if (n > 0) env->GetByteArrayRegion(bytes, 0, n, reinterpret_cast<jbyte*>(&out[0]));
    return out;
}

}  // namespace

// Each frame on the SDL thread (zax_capa.cpp, after the room's events: zax_sala_cuadro): the new lines in, the written ones out
void zax_charla_frame() {
    const mh4n::rooms::Status st = mh4n::rooms::GetStatus();
    g_in_room = st.state == mh4n::rooms::State::Joined || st.state == mh4n::rooms::State::Moderator;
    std::deque<std::string> say;
    {
        std::lock_guard<std::mutex> l(g_lock);
        say.swap(g_outgoing);
    }
    for (const std::string& text : say)
        if (!zax_sala_decir(text)) std::fprintf(stderr, "[chat] a line from the chat column, not sent: not in a room\n");
    const std::vector<ZaxSalaLinea>& lines = zax_sala_lineas();
    std::vector<Line> fresh;
    for (const ZaxSalaLinea& n : lines) {
        if (n.serie <= g_copied) continue;
        g_copied = n.serie;
        const char* kind = kind_of(n.tipo);
        if (!kind) continue;
        if ((n.tipo == ZaxSalaLinea::Charla || n.tipo == ZaxSalaLinea::Mia) && zax_sala_linea_oculta(n.texto)) kind = "zx";  // (137)
        fresh.push_back(Line{n.serie, kind, n.nick, n.texto});
    }
    if (fresh.empty()) return;
    std::lock_guard<std::mutex> l(g_lock);
    for (Line& f : fresh) g_lines.push_back(std::move(f));
    if (g_lines.size() > 200) g_lines.erase(g_lines.begin(), g_lines.begin() + (g_lines.size() - 200));
}

// The column is open: the room's chat lines are its, not notices over the game (zax_capa.cpp)
bool zax_charla_open() { return g_open.load(); }

extern "C" JNIEXPORT jbyteArray JNICALL
Java_com_mh4u_projectzax_ZaxChat_nativeLines(JNIEnv* env, jclass, jint after) {
    std::string json = "{\"room\":" + std::string(g_in_room.load() ? "true" : "false") +
                       ",\"me\":" + zax_json_text(zax_ajuste("Network", "Nickname")) + ",\"lines\":[";
    {
        std::lock_guard<std::mutex> l(g_lock);
        bool first = true;
        for (const Line& line : g_lines) {
            if (static_cast<jint>(line.serial) <= after) continue;
            json += first ? "" : ",";
            first = false;
            json += "{\"s\":" + std::to_string(line.serial) + ",\"k\":\"" + line.kind + "\",\"n\":" + zax_json_text(line.nick) +
                    ",\"t\":" + zax_json_text(line.text) + "}";
        }
    }
    json += "]}";
    jbyteArray out = env->NewByteArray(static_cast<jsize>(json.size()));
    if (out) env->SetByteArrayRegion(out, 0, static_cast<jsize>(json.size()), reinterpret_cast<const jbyte*>(json.data()));
    return out;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_mh4u_projectzax_ZaxChat_nativeSay(JNIEnv* env, jclass, jbyteArray utf8) {
    std::string text = utf8_of(env, utf8);
    if (text.empty() || !g_in_room.load()) return JNI_FALSE;
    if (text.size() > mh4n::rooms::kMaxMessageSize) text.resize(mh4n::rooms::kMaxMessageSize);
    std::lock_guard<std::mutex> l(g_lock);
    g_outgoing.push_back(std::move(text));
    return JNI_TRUE;
}

extern "C" JNIEXPORT void JNICALL
Java_com_mh4u_projectzax_ZaxChat_nativeOpen(JNIEnv*, jclass, jboolean open) {
    g_open = open == JNI_TRUE;
}

#endif  // __ANDROID__
