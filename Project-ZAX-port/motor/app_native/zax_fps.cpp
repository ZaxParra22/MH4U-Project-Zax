// Motor Zax: the FPS counter's numbers (zax_fps.h).
//
// The game's frames come in on the host thread (zax_fps_frame: the time between two of its pictures) into a window of
// the last 240 (ZaxFrameWindow.h): the rate and time over the last half second, the slowest 1 %, the last 64 for the
// trace. Android's plate (ZaxPerf.java) reads them by JNI each time it draws; a PC draws its own plate here, the same
// look: charcoal with a gold frame, the numbers and an orange trace of the frame times, between the health bar's end and
// the target camera's icons unless the layout editor moved it.
#include "zax_fps.h"

#include <algorithm>
#include <atomic>
#include <cfloat>
#include <cmath>
#include <cstdint>
#include <cstdio>
#include <mutex>

#include <SDL3/SDL.h>
#ifdef __ANDROID__
#include <jni.h>
#endif

#include "ZaxFrameWindow.h"
#include "imgui.h"
#include "mh4n/pacing_trace.h"

namespace {

std::atomic<bool> g_visible{
#ifdef __ANDROID__
    true
#else
    false
#endif
};
std::atomic<float> g_cap{30.0f};
std::atomic<bool> g_spanish{false};
std::atomic<unsigned> g_generation{0};  // a new history (back in front, the counter turned on, a new limit)

std::mutex g_lock;
ZaxFrameWindow g_window;  // (under g_lock)
uint64_t g_last_frame_at = 0;

// The [Info] perf line every 30 s of play: the rate, the worst frame and how many took over 50 ms (a visible hitch)
struct Thirty {
    uint64_t since = 0;
    uint32_t frames = 0, hitches = 0;
    double total_ms = 0;
    float worst_ms = 0;
} g_thirty;

void ThirtyAdd(uint64_t ns) {
    if (ns == 0 || ns > 5000000000ull) return;
    const uint64_t now = SDL_GetTicksNS();
    if (g_thirty.since == 0) g_thirty.since = now;
    const float ms = static_cast<float>(ns / 1e6);
    ++g_thirty.frames, g_thirty.total_ms += ms;
    g_thirty.worst_ms = std::max(g_thirty.worst_ms, ms);
    if (ms > 50.f) ++g_thirty.hitches;
    if (now - g_thirty.since < 30000000000ull) return;
    std::fprintf(stderr, "[Info] perf: %u frames in %.0f s, %.1f FPS, worst frame %.0f ms, %u over 50 ms\n",
                 g_thirty.frames, (now - g_thirty.since) / 1e9, g_thirty.frames * 1000.0 / std::max(1.0, g_thirty.total_ms),
                 g_thirty.worst_ms, g_thirty.hitches);
    g_thirty = Thirty{};
}

std::atomic<float> g_rect[4];
std::atomic<uint64_t> g_rect_at{0};

}  // namespace

extern "C" {

void zax_fps_set(bool visible, float fps_cap, bool spanish) {
#ifdef __ANDROID__
    visible = true;  // (the numbers are always kept: the plate itself is ZaxPerf.java's, shown or not there)
#endif
    if ((visible && !g_visible.load()) || fps_cap != g_cap.load()) ++g_generation;
    g_visible = visible, g_cap = fps_cap, g_spanish = spanish;
}

float zax_fps_cap(void) { return g_cap.load(); }
float zax_fps_limit_cap(int limit) {
    if (limit <= 0) return 30.0f;
    if (limit >= 1000) {
        const uint64_t ns = mh4n::pacing::g_display_period_ns.load(std::memory_order_relaxed);
        return ns != 0 ? static_cast<float>(1e9 / static_cast<double>(ns)) : 60.0f;
    }
    return static_cast<float>(limit);
}
void zax_fps_resume(void) { ++g_generation; }
bool zax_fps_visible(void) { return g_visible.load(); }
void zax_fps_poll(void) {}

void zax_fps_frame(uint64_t ns) {
    if (!g_visible.load()) return;
    const unsigned gen = g_generation.load();
    std::lock_guard<std::mutex> hold(g_lock);
    g_window.add(ns, gen);
    g_last_frame_at = SDL_GetTicksNS();
    ThirtyAdd(ns);
}

bool zax_fps_rect(float r[4]) {
    const uint64_t at = g_rect_at.load();
    if (at == 0 || SDL_GetTicksNS() - at > 500000000ull) return false;
    for (int i = 0; i < 4; ++i) r[i] = g_rect[i].load();
    return true;
}

#ifdef __ANDROID__
// ZaxPerf.java: the FPS, the frame time, the slowest 1 %'s FPS, the trace's length and the trace (ZaxFrameWindow::read);
// zeros while the counter has nothing recent (1.5 s without a frame of the game's: a load, a menu of the app's)
JNIEXPORT void JNICALL Java_com_mh4u_projectzax_ZaxPerf_nativeRead(JNIEnv* env, jclass, jfloatArray target) {
    constexpr int size = ZaxFrameWindow::Graph + 4;
    if (target == nullptr || env->GetArrayLength(target) < size) return;
    ZaxFrameWindow copy;
    uint64_t at;
    {
        std::lock_guard<std::mutex> hold(g_lock);
        copy = g_window;
        at = g_last_frame_at;
    }
    float values[size] = {};
    if (g_visible.load() && copy.epoch == g_generation.load() && SDL_GetTicksNS() - at < 1500000000ull) copy.read(values);
    env->SetFloatArrayRegion(target, 0, size, values);
}
#endif

void zax_fps_draw(float w, float h) {
#ifdef __ANDROID__
    (void)w, (void)h;  // (Android: ZaxPerf.java's view)
#else
    if (!g_visible.load()) return;
    ZaxFrameWindow copy;
    {
        std::lock_guard<std::mutex> hold(g_lock);
        copy = g_window;
    }
    if (copy.epoch != g_generation.load() || copy.count < 2) return;
    float v[ZaxFrameWindow::Graph + 4];
    copy.read(v);
    const float fps = v[0], ms = v[1], cap = std::max(1.0f, g_cap.load());
    const int traced = static_cast<int>(v[3]);
    float worst = 0;
    for (int i = 0; i < traced; ++i) worst = std::max(worst, v[4 + i]);
    const bool es = g_spanish.load();
    const ImU32 kPanel = IM_COL32(22, 23, 23, 233), kEdge = IM_COL32(135, 125, 111, 180),
                kGold = IM_COL32(255, 160, 88, 255), kDim = IM_COL32(204, 199, 187, 180),
                kInk = IM_COL32(248, 243, 230, 255), kGood = IM_COL32(166, 220, 164, 255),
                kBad = IM_COL32(255, 129, 99, 255);
    const auto one_place = [es](char* out, size_t n, float x) {
        std::snprintf(out, n, "%.1f", x);
        for (char* p = out; es && *p; ++p)
            if (*p == '.') *p = ',';
    };
    char f[16], m[16], mx[16];
    std::snprintf(f, sizeof f, "%.0f", fps);
    one_place(m, sizeof m, ms);
    one_place(mx, sizeof mx, worst);
    struct Piece {
        const char* text;
        ImU32 colour;
    } line[12];
    int n = 0;
    line[n++] = {f, fps >= cap * .95f ? kGood : fps >= cap * .75f ? kGold : kBad};
    line[n++] = {" FPS", kGold};
    line[n++] = {" \xC2\xB7 ", kDim}, line[n++] = {ms > 0 ? m : "--", kInk}, line[n++] = {" ms", kGold};
    line[n++] = {" \xC2\xB7 ", kDim}, line[n++] = {es ? "m\xC3\xA1x " : "max ", kGold}, line[n++] = {mx, kInk};
    // the plate: text 2.6 % of the screen's height (down to 80 % of that where the gap is narrower)
    ImFont* font = ImGui::GetFont();
    float size = .026f * h, padx = .5f * size, pady = .22f * size, text_w = 0;
    for (int i = 0; i < n; ++i) text_w += font->CalcTextSizeA(size, FLT_MAX, 0, line[i].text).x;
    const float lo = .49f * w, hi = .76f * w;
    if (text_w + 2 * padx > hi - lo) {
        const float k = std::max((hi - lo) / (text_w + 2 * padx), .8f);
        size *= k, padx *= k, pady *= k, text_w *= k;
    }
    const float trace_h = size * .48f, pw = text_w + 2 * padx, ph = size + 3 * pady + trace_h;
    float x0 = pw <= hi - lo ? std::clamp(.62f * w - pw * .5f, lo, hi - pw) : (lo + hi - pw) * .5f, y0 = .01f * h;
    touch_fps_place(w, h, pw, ph, &x0, &y0);
    const ImVec2 p0(x0, y0), p1(x0 + pw, y0 + ph);
    g_rect[0] = p0.x, g_rect[1] = p0.y, g_rect[2] = p1.x, g_rect[3] = p1.y, g_rect_at = SDL_GetTicksNS();
    ImDrawList* dl = ImGui::GetBackgroundDrawList();
    const float stroke = .004f * h;
    dl->AddRectFilled(p0, p1, kPanel, pady);
    dl->AddRect(p0, p1, kEdge, pady, std::max(1.f, stroke * .32f));
    if (traced > 1) {  // the trace: the last frame times against the limit's (its line), the latest marked
        const float budget = 1000.f / cap;
        float top = budget * 1.5f;
        for (int i = 0; i < traced; ++i) top = std::max(top, v[4 + i]);
        const float bottom = p1.y - pady, left = p0.x + padx, right = p1.x - padx;
        const float limit_y = bottom - trace_h * budget / top;
        dl->AddLine(ImVec2(left, limit_y), ImVec2(right, limit_y), kEdge);
        ImVec2 pts[ZaxFrameWindow::Graph];
        for (int i = 0; i < traced; ++i)
            pts[i] = ImVec2(left + (right - left) * i / float(ZaxFrameWindow::Graph - 1), bottom - trace_h * v[4 + i] / top);
        dl->AddPolyline(pts, traced, kGold, std::max(1.f, stroke * .36f));
        dl->AddCircleFilled(pts[traced - 1], std::max(1.5f, stroke * .66f), kInk);
    }
    float x = p0.x + padx;
    const float y = p0.y + pady;
    for (int i = 0; i < n; ++i) {
        dl->AddText(font, size, ImVec2(x + size * .05f, y + size * .06f), IM_COL32(0, 0, 0, 200), line[i].text);
        dl->AddText(font, size, ImVec2(x, y), line[i].colour, line[i].text);
        x += font->CalcTextSizeA(size, FLT_MAX, 0, line[i].text).x;
    }
#endif
}

}  // extern "C"
