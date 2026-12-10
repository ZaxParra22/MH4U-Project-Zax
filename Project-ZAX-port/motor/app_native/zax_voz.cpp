// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
// MH4U-Project Zax (Zax, 0.4.72): the room's voice (zax_voz.h), Zax's choice «B: micro abierto»: what the microphone
// hears goes out only while a voice opens its gate (zax_voz_core.h); a tap on «Micro abierto» silences it (ZaxVoz.java).
//
// Who is in the voice: every three seconds a Hello to the whole room; each MH4U-Project Zax with the voice on answers its
// sender (Ack) and is known by its room address; a Bye when the voice goes off; ten seconds without a word of theirs and
// they are gone. Azahar and the other MH4U apps only get the Hellos and Byes, a kind of frame they pass over.
// The voice: 16 kHz mono, Opus at 16 kb/s in 20 ms frames, two a packet, to each one in the voice. Theirs: a queue each
// (zax_voz_core.h Jitter), decoded and mixed on SDL's audio thread, into a stream of its own beside the game's, open only
// while someone else is in the voice.
//
// Threads: the microphone's frames come on Java's capture thread (nativeMic), the room's on its network thread (Heard),
// the mix on SDL's audio thread (Mix), the rest on SDL's main thread (zax_voz_frame). g_lock keeps the voices' table;
// the room's listener and the audio stream are never removed with it held (each waits for its own thread).
#ifdef __ANDROID__

#include "zax_voz.h"

#include <SDL3/SDL.h>
#include <jni.h>
#include <opus.h>

#include <algorithm>
#include <atomic>
#include <cstdio>
#include <map>
#include <mutex>
#include <optional>
#include <string>
#include <vector>

#include "mh4n/rooms.h"
#include "zax_capa.h"
#include "zax_en_vivo.h"
#include "zax_voz_core.h"

namespace rooms = mh4n::rooms;
using namespace zax_voz;

namespace {

constexpr Uint64 kHelloEvery = 3000, kGone = 10000, kTalking = 300, kNamesEvery = 1000;
constexpr std::size_t kMaxQueued = 25, kPrebuffer = 4;  // (500 ms waiting at most; 80 ms gathered before it plays: 135, with
                                                         // packets of 60 ms, a packet and a frame of margin for the link)
constexpr int kBitrate = 16000;

using Mac = rooms::MacAddress;

struct Voice {
    std::string name;
    Uint64 heard = 0, spoke = 0;  // (its last frame of any kind; its last voice)
    Jitter queue;
    OpusDecoder* decoder = nullptr;  // (the audio thread's, under g_lock)
    float level = 0;
};

std::mutex g_lock;
std::map<Mac, Voice> g_voices;  // the others in the voice, by room address
std::vector<Mac> g_ack;         // the Hellos to answer, for the main thread
Mac g_self{};

std::atomic<bool> g_on{false}, g_muted{false}, g_room{false}, g_self_talking{false};
std::atomic<int> g_volume{80}, g_sensitivity{50}, g_self_level{0};
// (171, Zax, 6-12-2026: «que el audio del juego baje a un 50 % cuando se ocupe el chat de voz, para que no interrumpa»)
// the part of its volume the game sounds at while someone speaks, this phone too (100: it is left alone)
std::atomic<int> g_duck{50};
constexpr Uint64 kDuckHold = 900;  // (ms after the last word before the game comes back)
constexpr int kDuckStep = 4;       // (a turn of the main loop: 50 points in about a fifth of a second, no jump)

// (main thread)
bool g_joined = false;
Mac g_joined_mac{};
std::uint64_t g_listener = 0;
Uint64 g_hello_at = 0, g_names_at = 0;
Uint64 g_talk_at = 0;  // (171) the last moment someone spoke
int g_duck_now = 100;  // (the part of the game's volume asked for last)
SDL_AudioStream* g_out = nullptr;

void Drop(Voice& v) {
    if (v.decoder != nullptr) opus_decoder_destroy(v.decoder);
    v.decoder = nullptr;
}

void Send(const Mac& to, const std::vector<std::uint8_t>& bytes) {
    rooms::WifiPacket p;
    p.type = static_cast<rooms::WifiPacket::Type>(kFrameType);
    p.destination = to;
    p.data = bytes;
    rooms::Default().SendWifi(std::move(p));
}

std::vector<Mac> Others() {
    std::lock_guard<std::mutex> l(g_lock);
    std::vector<Mac> to;
    to.reserve(g_voices.size());
    for (const auto& [mac, v] : g_voices) to.push_back(mac);
    return to;
}

// ---- the room's frames (its network thread) --------------------------------------------------------------------------

void Heard(const rooms::WifiPacket& p) {
    if (static_cast<std::uint8_t>(p.type) != kFrameType || !g_on.load()) return;
    std::optional<Message> m = Decode(p.data.data(), p.data.size());
    if (!m) return;
    const Uint64 now = SDL_GetTicks();
    std::lock_guard<std::mutex> l(g_lock);
    if (p.transmitter == g_self) return;
    if (m->kind == Kind::Bye) {
        const auto it = g_voices.find(p.transmitter);
        if (it != g_voices.end()) {
            Drop(it->second);
            g_voices.erase(it);
        }
        return;
    }
    Voice& v = g_voices[p.transmitter];
    v.heard = now;
    if (m->kind == Kind::Hello) {
        if (std::find(g_ack.begin(), g_ack.end(), p.transmitter) == g_ack.end()) g_ack.push_back(p.transmitter);
    } else if (m->kind == Kind::Voice) {
        v.spoke = now;
        v.queue.Push(m->seq, std::move(m->frames), kMaxQueued);
    }
}

// ---- the voices' sound (SDL's audio thread) ---------------------------------------------------------------------------

void SDLCALL Mix(void*, SDL_AudioStream* stream, int additional, int) {
    std::int16_t out[kFrame];
    while (additional > 0) {
        std::int32_t sum[kFrame] = {};
        {
            std::lock_guard<std::mutex> l(g_lock);
            for (auto& [mac, v] : g_voices) {
                std::vector<std::uint8_t> frame;
                if (!v.queue.Pop(&frame, kPrebuffer)) {
                    v.level *= .7f;
                    continue;
                }
                if (v.decoder == nullptr) {
                    int error = 0;
                    v.decoder = opus_decoder_create(kRate, 1, &error);
                    if (error != OPUS_OK) v.decoder = nullptr;
                    if (v.decoder == nullptr) continue;
                }
                std::int16_t pcm[kFrame];
                const int n = frame.empty() ? opus_decode(v.decoder, nullptr, 0, pcm, kFrame, 0)  // (a lost one: made up)
                                            : opus_decode(v.decoder, frame.data(), static_cast<opus_int32>(frame.size()),
                                                          pcm, kFrame, 0);
                if (n <= 0) continue;
                for (int i = 0; i < n; ++i) sum[i] += pcm[i];
                v.level = std::clamp((Dbfs(pcm, n) + 60.f) / 50.f, 0.f, 1.f);
            }
        }
        const float gain = static_cast<float>(g_volume.load()) / 100.f * 1.6f;  // (100 %: a little over the voice as it came)
        for (int i = 0; i < kFrame; ++i)
            out[i] = static_cast<std::int16_t>(std::clamp(static_cast<int>(std::lround(sum[i] * gain)), -32768, 32767));
        SDL_PutAudioStreamData(stream, out, static_cast<int>(sizeof out));
        additional -= static_cast<int>(sizeof out);
    }
}

void OpenSound() {
    if (g_out != nullptr) return;
    const SDL_AudioSpec spec{SDL_AUDIO_S16, 1, kRate};
    g_out = SDL_OpenAudioDeviceStream(SDL_AUDIO_DEVICE_DEFAULT_PLAYBACK, &spec, Mix, nullptr);
    if (g_out == nullptr) {
        std::fprintf(stderr, "[voz] the voices' sound could not open: %s\n", SDL_GetError());
        return;
    }
    SDL_ResumeAudioStreamDevice(g_out);
}

void CloseSound() {  // (never with g_lock held: the audio thread takes it)
    if (g_out == nullptr) return;
    SDL_DestroyAudioStream(g_out);
    g_out = nullptr;
}

// ---- in a room, and out of it (SDL's main thread) ---------------------------------------------------------------------

void Join(const Mac& mac) {
    {
        std::lock_guard<std::mutex> l(g_lock);
        g_self = mac;
    }
    g_listener = rooms::Default().AddWifiListener(Heard);
    g_joined = true;
    g_joined_mac = mac;
    g_hello_at = 0;  // (a Hello at once)
    g_room = true;
    std::fprintf(stderr, "[voz] in the room's voice\n");
}

void Leave(bool say_bye) {
    if (say_bye) Send(rooms::kBroadcastMac, Encode(Kind::Bye));
    if (g_listener != 0) rooms::Default().RemoveWifiListener(g_listener);
    g_listener = 0;
    CloseSound();
    {
        std::lock_guard<std::mutex> l(g_lock);
        for (auto& [mac, v] : g_voices) Drop(v);
        g_voices.clear();
        g_ack.clear();
        g_self = Mac{};
    }
    g_joined = false;
    g_room = false;
    std::fprintf(stderr, "[voz] out of the room's voice\n");
}

// The names the room gives each address; and the ones not heard for ten seconds go (a Hello comes every three)
void Names(Uint64 now) {
    const rooms::Status status = rooms::GetStatus();
    std::map<Mac, std::string> names;
    for (const rooms::Member& m : status.members) names[m.mac] = m.nickname;
    std::lock_guard<std::mutex> l(g_lock);
    for (auto it = g_voices.begin(); it != g_voices.end();) {
        if (now - it->second.heard > kGone) {
            Drop(it->second);
            it = g_voices.erase(it);
            continue;
        }
        const auto name = names.find(it->first);
        if (name != names.end()) it->second.name = name->second;
        ++it;
    }
}

}  // namespace

// (171) The game's sound goes down while someone speaks and comes back kDuckHold after the last word, a step a turn.
// `voz`: in a room with the voice on; out of it the game is back at its own volume.
static void Duck(bool voz, Uint64 now) {
    bool hablan = false;
    if (voz) {
        hablan = g_self_talking.load();
        std::lock_guard<std::mutex> l(g_lock);
        for (const auto& [mac, v] : g_voices)
            if (v.spoke != 0 && now - v.spoke < kTalking) hablan = true;
    }
    if (hablan) g_talk_at = now;
    const bool bajar = voz && g_talk_at != 0 && now - g_talk_at < kDuckHold;
    const int meta = bajar ? std::clamp(g_duck.load(), 0, 100) : 100;
    if (g_duck_now == meta) return;
    g_duck_now += std::clamp(meta - g_duck_now, -kDuckStep, kDuckStep);
    zax_volumen_voz(g_duck_now);
}

void zax_voz_frame() {
    const Uint64 now = SDL_GetTicks();
    const std::optional<Mac> mac = rooms::Default().RoomMac();
    const bool want = g_on.load() && mac.has_value();
    if (g_joined && (!want || *mac != g_joined_mac)) Leave(mac.has_value());  // (the voice off, the room left or changed)
    if (!want) {
        Duck(false, now);
        return;
    }
    if (!g_joined) Join(*mac);
    std::vector<Mac> ack;
    {
        std::lock_guard<std::mutex> l(g_lock);
        ack.swap(g_ack);
    }
    for (const Mac& to : ack) Send(to, Encode(Kind::Ack));
    if (g_hello_at == 0 || now - g_hello_at >= kHelloEvery) {
        g_hello_at = now;
        Send(rooms::kBroadcastMac, Encode(Kind::Hello));
    }
    if (now - g_names_at >= kNamesEvery) {
        g_names_at = now;
        Names(now);
    }
    bool others;
    {
        std::lock_guard<std::mutex> l(g_lock);
        others = !g_voices.empty();
    }
    if (others) OpenSound();
    else CloseSound();  // (alone in the voice: no stream of its own running)
    Duck(others, now);  // (171: alone in the voice nobody hears this phone, and the game stays as it is)
}

bool zax_voz_talker(std::string* name) {
    if (!g_room.load()) return false;
    const Uint64 now = SDL_GetTicks();
    std::lock_guard<std::mutex> l(g_lock);
    const Voice* best = nullptr;
    for (const auto& [mac, v] : g_voices)
        if (v.spoke != 0 && now - v.spoke < kTalking && (best == nullptr || v.spoke > best->spoke)) best = &v;
    if (best == nullptr) return false;
    if (name != nullptr) *name = best->name.empty() ? (settings_spanish() ? "Cazador" : "Hunter") : best->name;
    return true;
}

// ---- the microphone (Java's capture thread) ---------------------------------------------------------------------------

namespace {

struct Mic {
    OpusEncoder* encoder = nullptr;
    Gate gate;
    std::int16_t before[kFrame] = {};  // (the frame before: the gate opens on the second loud one)
    bool have_before = false, sending = false;
    std::uint16_t seq = 0;
    std::vector<std::vector<std::uint8_t>> pending;
};
std::mutex g_mic_lock;
Mic g_mic;

void EncodeOne(const std::int16_t* pcm) {
    std::uint8_t bytes[kMaxFrameBytes];
    const opus_int32 n = opus_encode(g_mic.encoder, pcm, kFrame, bytes, static_cast<opus_int32>(sizeof bytes));
    if (n > 0) g_mic.pending.emplace_back(bytes, bytes + n);
}

void SendPending(const std::vector<Mac>& to) {
    if (g_mic.pending.empty()) return;
    const std::vector<std::uint8_t> bytes = Encode(Kind::Voice, g_mic.seq++, g_mic.pending);
    g_mic.pending.clear();
    for (const Mac& mac : to) Send(mac, bytes);
}

void Speak(const std::int16_t* pcm) {
    std::lock_guard<std::mutex> l(g_mic_lock);
    const bool open = g_mic.gate.Feed(pcm, kFrame, g_sensitivity.load());
    g_self_level = static_cast<int>(std::lround(g_mic.gate.level * 100));
    g_self_talking = open && !g_muted.load();
    const std::vector<Mac> to = g_room.load() ? Others() : std::vector<Mac>{};
    // (135, after a phone's log: in a far room the voice raised the game's frames sent again from 90 to 490 a minute)
    // While the room link holds frames back for a lost one, or did so in the last 3 s, the voice waits: the game's
    // frames go first, and a word lost there is better than the hunt held back
    const long long trouble = rooms::LinkTroubleAgoMs();
    const bool link_busy = trouble >= 0 && trouble < 3000;
    static bool told_busy = false;
    if (link_busy && open && !told_busy) {
        told_busy = true;
        std::fprintf(stderr, "[voz] the voice waits while the room's link holds frames back (the game first)\n");
    } else if (!link_busy && told_busy) {
        told_busy = false;
    }
    const bool send = open && !g_muted.load() && g_on.load() && !to.empty() && !link_busy;
    if (!send) {
        if (g_mic.sending) SendPending(to);  // (the word's last frame)
        g_mic.sending = false;
        std::copy(pcm, pcm + kFrame, g_mic.before);
        g_mic.have_before = true;
        return;
    }
    if (g_mic.encoder == nullptr) {
        int error = 0;
        g_mic.encoder = opus_encoder_create(kRate, 1, OPUS_APPLICATION_VOIP, &error);
        if (error != OPUS_OK || g_mic.encoder == nullptr) {
            g_mic.encoder = nullptr;
            return;
        }
        opus_encoder_ctl(g_mic.encoder, OPUS_SET_BITRATE(kBitrate));
        opus_encoder_ctl(g_mic.encoder, OPUS_SET_COMPLEXITY(5));
        opus_encoder_ctl(g_mic.encoder, OPUS_SET_SIGNAL(OPUS_SIGNAL_VOICE));
    }
    if (!g_mic.sending) {  // (a new word: from a clean start, with the frame before it)
        opus_encoder_ctl(g_mic.encoder, OPUS_RESET_STATE);
        g_mic.pending.clear();
        if (g_mic.have_before) EncodeOne(g_mic.before);
        g_mic.sending = true;
    }
    EncodeOne(pcm);
    if (g_mic.pending.size() >= static_cast<std::size_t>(kFramesPerPacket)) SendPending(to);
}

std::string Utf8(JNIEnv* env, jstring s) {
    if (s == nullptr) return {};
    const char* chars = env->GetStringUTFChars(s, nullptr);
    std::string out = chars != nullptr ? chars : "";
    if (chars != nullptr) env->ReleaseStringUTFChars(s, chars);
    return out;
}

}  // namespace

// ---- Java (ZaxVoz.java) -----------------------------------------------------------------------------------------------

extern "C" {

// The settings, as the menu leaves them: the voice on, its volume and the microphone's sensitivity (0 to 100), muted
JNIEXPORT void JNICALL Java_com_mh4u_projectzax_ZaxVoz_nativeConfig(JNIEnv*, jclass, jboolean on, jint volume, jint sensitivity,
                                                              jboolean muted, jint duck) {
    g_duck = std::clamp<int>(duck, 0, 100);  // (171: the game's volume while someone speaks)
    g_on = on != JNI_FALSE;
    g_volume = std::clamp<int>(volume, 0, 100);
    g_sensitivity = std::clamp<int>(sensitivity, 0, 100);
    g_muted = muted != JNI_FALSE;
}

// 20 ms of the microphone: 320 samples at 16 kHz
JNIEXPORT void JNICALL Java_com_mh4u_projectzax_ZaxVoz_nativeMic(JNIEnv* env, jclass, jshortArray pcm, jint frames) {
    if (pcm == nullptr || frames != kFrame || env->GetArrayLength(pcm) < kFrame) return;
    std::int16_t buffer[kFrame];
    env->GetShortArrayRegion(pcm, 0, kFrame, reinterpret_cast<jshort*>(buffer));
    Speak(buffer);
}

// What the chips show, a line each: «in a room|voice on|I speak|my level|muted», then «name|speaks|level» for each one
JNIEXPORT jstring JNICALL Java_com_mh4u_projectzax_ZaxVoz_nativeState(JNIEnv* env, jclass) {
    const Uint64 now = SDL_GetTicks();
    std::string out = std::string(g_room.load() ? "1" : "0") + "|" + (g_on.load() ? "1" : "0") + "|" +
                      (g_self_talking.load() ? "1" : "0") + "|" + std::to_string(g_self_level.load()) + "|" +
                      (g_muted.load() ? "1" : "0") + "\n";
    {
        std::lock_guard<std::mutex> l(g_lock);
        for (const auto& [mac, v] : g_voices) {
            const bool speaks = v.spoke != 0 && now - v.spoke < kTalking;
            out += (v.name.empty() ? std::string("?") : v.name) + "|" + (speaks ? "1" : "0") + "|" +
                   std::to_string(static_cast<int>(std::lround(v.level * 100))) + "\n";
        }
    }
    return env->NewStringUTF(out.c_str());
}

// Something to say on the line at the top (the microphone's permission, the earphones' hint)
JNIEXPORT void JNICALL Java_com_mh4u_projectzax_ZaxVoz_nativeNotice(JNIEnv* env, jclass, jstring english, jstring spanish) {
    zax_capa_notice(Utf8(env, english), Utf8(env, spanish), 7);
}

}  // extern "C"

#endif  // __ANDROID__
