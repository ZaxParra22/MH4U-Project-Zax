// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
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

// (PC) The figures' and the words' fonts of the plate (zax_pc_main.cpp loads them; null: the frame's own)
static ImFont* g_figures = nullptr;
static ImFont* g_words = nullptr;
static float g_ms_now = 0;  // (the frame time of the last quarter second's reading)
// (PC) Where the plate goes: its left and top as fractions of the room the window leaves it (ZaxHudDraft's .46, .02 as
// it comes); the PC's layout editor moves it ([PC] FpsX / FpsY in mh4u-app.ini, thousandths)
static std::atomic<float> g_lugar_x{.46f}, g_lugar_y{.02f};
void zax_fps_lugar(float x, float y) { g_lugar_x = std::clamp(x, 0.f, 1.f), g_lugar_y = std::clamp(y, 0.f, 1.f); }
void zax_fps_lugar_leer(float* x, float* y) { *x = g_lugar_x.load(), *y = g_lugar_y.load(); }
void zax_fps_fonts(ImFont* figures, ImFont* words) { g_figures = figures, g_words = words; }

void zax_fps_draw(float w, float h) {
#ifdef __ANDROID__
    (void)w, (void)h;  // (Android: ZaxPerf.java's view)
#else
    // (PC, 0.0.1 for PC: «que tenga el contador de FPS de Zax Android») ZaxPerf.java's «Placa fina», drawn the same: the
    // figure in white with its unit in green, the frame time at the right, and under them the last sixteen seconds as FPS
    // (one point a quarter second, between its own lowest and highest), a fine grid cut by the trace over a faint plasma
    // tint fading to the sides and down, a dot on the newest. No plate and no frame. Where ZaxHudDraft puts it (.46, .02).
    if (!g_visible.load()) return;
    static float trace[64];
    static int trace_count = 0, trace_head = 0, shown_fps = 0;
    static uint64_t sampled_at = 0;
    const uint64_t now = SDL_GetTicksNS() / 1000000;
    if (now - sampled_at >= 250) {
        ZaxFrameWindow copy;
        uint64_t at;
        {
            std::lock_guard<std::mutex> hold(g_lock);
            copy = g_window;
            at = g_last_frame_at;
        }
        float v[ZaxFrameWindow::Graph + 4] = {};
        if (copy.epoch == g_generation.load() && SDL_GetTicksNS() - at < 1500000000ull) copy.read(v);
        if (sampled_at == 0 || now - sampled_at > 1500) trace_count = trace_head = shown_fps = 0;
        sampled_at = now;
        shown_fps = static_cast<int>(std::lround(v[0]));
        g_ms_now = v[1];
        if (v[1] > 0) {
            trace[trace_head] = v[1];
            trace_head = (trace_head + 1) % 64;
            trace_count = std::min(trace_count + 1, 64);
        }
    }
    const float ms = g_ms_now;
    const float dp = std::max(.8f, h / 1080.f * 1.55f);
    const float mw = 171 * dp, mh = 81 * dp;
    const float x0 = g_lugar_x.load() * std::max(0.f, w - mw), y0 = g_lugar_y.load() * std::max(0.f, h - mh);
    ImDrawList* dl = ImGui::GetBackgroundDrawList();
    ImFont* figures = g_figures != nullptr ? g_figures : ImGui::GetFont();
    ImFont* words = g_words != nullptr ? g_words : ImGui::GetFont();
    const auto text = [&](ImFont* f, float size_dp, float x, float base_dp, ImU32 col, const char* t) {
        const float size = size_dp * dp, y = y0 + base_dp * dp - size * .80f;
        dl->AddText(f, size, ImVec2(x, y + .8f * dp), IM_COL32(0, 0, 0, 0xf0), t);
        dl->AddText(f, size, ImVec2(x, y), col, t);
        return f->CalcTextSizeA(size, FLT_MAX, 0, t).x;
    };
    char value[16];
    if (shown_fps > 0) std::snprintf(value, sizeof value, "%d", shown_fps);
    else std::snprintf(value, sizeof value, "\xE2\x80\x94");
    const float vw = text(figures, 24, x0 + 6 * dp, 27, IM_COL32(255, 255, 255, 255), value);
    text(words, 10.5f, x0 + 10 * dp + vw, 27, IM_COL32(0x79, 0xee, 0x86, 255), "FPS");
    char msb[24];
    if (ms > 0) {
        std::snprintf(msb, sizeof msb, "%.1f ms", ms);
        if (g_spanish.load())
            for (char* p = msb; *p; ++p)
                if (*p == '.') *p = ',';
    } else {
        std::snprintf(msb, sizeof msb, "\xE2\x80\x94 ms");
    }
    const float msw = figures->CalcTextSizeA(11.5f * dp, FLT_MAX, 0, msb).x;
    text(figures, 11.5f, x0 + mw - 6 * dp - msw, 27, IM_COL32(0xdf, 0xe8, 0xdf, 255), msb);
    const int n = trace_count;
    if (n > 1) {
        const auto point = [&](int i) { return trace[(trace_head - trace_count + i + 64) % 64]; };
        const auto fps = [&](int i) { const float m = point(i); return m > 0 ? 1000.f / m : 0.f; };
        float best = 1.f, worst = FLT_MAX;
        for (int i = 0; i < n; ++i) {
            const float v = fps(i);
            best = std::max(best, v);
            if (v > 0) worst = std::min(worst, v);
        }
        if (worst > best) worst = best;
        const float left = x0 + 6 * dp, right = x0 + mw - 6 * dp, top = y0 + 38 * dp, base = y0 + mh - 6 * dp, span = base - top;
        const float floor_ = best - std::max(best - worst, best * .10f);
        ImVec2 pts[64];
        for (int i = 0; i < n; ++i) {
            const float x = left + (right - left) * (64 - n + i) / 63.f;
            const float y = base - span * std::clamp((fps(i) - floor_) / std::max(1e-3f, best - floor_), 0.f, 1.f);
            pts[i] = ImVec2(x, y);
        }
        const float width = right - left, edge = std::max(1.f, width * .16f);
        const auto side = [&](float x) { return std::clamp(std::min(x - left, right - x) / edge, 0.f, 1.f); };
        // the plasma tint: one quad a segment, from the trace down to the base, its colour as the gradient there
        const auto tint = [&](float y, float x) {  // (0xd2ffea / 0xa8f5d2, .90 at the top, .47 at .55, 0 at the base)
            const float d = std::clamp((y - top) / std::max(1.f, span), 0.f, 1.f);
            const float a = d < .55f ? .90f - .43f * d / .55f : .47f * (1.f - d) / .45f;
            return IM_COL32(0xbd, 0xfa, 0xde, static_cast<int>(255 * a * (70.f / 255.f) * side(x)));
        };
        for (int i = 0; i + 1 < n; ++i) {
            const ImVec2 a = pts[i], b = pts[i + 1];
            dl->PrimReserve(6, 4);
            const ImVec2 uv = ImGui::GetFontTexUvWhitePixel();
            const ImDrawIdx k = static_cast<ImDrawIdx>(dl->_VtxCurrentIdx);
            dl->PrimWriteVtx(a, uv, tint(a.y, a.x));
            dl->PrimWriteVtx(b, uv, tint(b.y, b.x));
            dl->PrimWriteVtx(ImVec2(b.x, base), uv, tint(base, b.x));
            dl->PrimWriteVtx(ImVec2(a.x, base), uv, tint(base, a.x));
            dl->PrimWriteIdx(k), dl->PrimWriteIdx(k + 1), dl->PrimWriteIdx(k + 2);
            dl->PrimWriteIdx(k), dl->PrimWriteIdx(k + 2), dl->PrimWriteIdx(k + 3);
        }
        // the mesh, cut by the trace: the lines down from it, and across under it
        const float step = 4.4f * dp, thin = std::max(1.f, .5f * dp);
        const auto trace_y = [&](float x, float* y) {
            for (int i = 0; i + 1 < n; ++i)
                if (x >= pts[i].x && x <= pts[i + 1].x) {
                    const float t = (x - pts[i].x) / std::max(1e-3f, pts[i + 1].x - pts[i].x);
                    *y = pts[i].y + (pts[i + 1].y - pts[i].y) * t;
                    return true;
                }
            return false;
        };
        for (float gx = left; gx <= right + .01f; gx += step) {
            float ty;
            if (!trace_y(gx, &ty)) continue;
            dl->AddLine(ImVec2(gx, ty), ImVec2(gx, base), (tint(ty, gx) & ~IM_COL32_A_MASK) |
                        (static_cast<ImU32>(std::min(255.f, 255 * side(gx) * .55f)) << IM_COL32_A_SHIFT), thin);
        }
        for (float gy = base; gy >= top - .01f; gy -= step) {
            const float d = (gy - top) / std::max(1.f, span);
            const int alpha = static_cast<int>(255 * (d < .55f ? .90f - .43f * d / .55f : .47f * (1.f - d) / .45f) * .8f);
            for (int i = 0; i + 1 < n; ++i) {  // (the part of each segment's span where the trace stands above the line)
                const ImVec2 a = pts[i], b = pts[i + 1];
                if (a.y > gy && b.y > gy) continue;
                const float cross = std::abs(b.y - a.y) < 1e-3f ? a.x : a.x + (gy - a.y) * (b.x - a.x) / (b.y - a.y);
                const float xa = a.y > gy ? cross : a.x, xb = b.y > gy ? cross : b.x;
                const float mid = (xa + xb) * .5f;
                dl->AddLine(ImVec2(xa, gy), ImVec2(xb, gy), IM_COL32(0xd2, 0xff, 0xea, static_cast<int>(alpha * side(mid))), thin);
            }
        }
        // the trace: a dark line under it, its green glow and a thin light line on top; a dot on the newest
        dl->AddPolyline(pts, n, IM_COL32(0, 0, 0, 0x80), 2.8f * dp);
        dl->AddPolyline(pts, n, IM_COL32(0x79, 0xee, 0x86, 0x90), 2.2f * dp);
        dl->AddPolyline(pts, n, IM_COL32(0xea, 0xff, 0xf0, 0xff), 1.0f * dp);
        dl->AddCircleFilled(ImVec2(pts[n - 1].x, pts[n - 1].y + .6f * dp), 2.4f * dp, IM_COL32(0, 0, 0, 0xe0));
        dl->AddCircleFilled(pts[n - 1], 2.4f * dp, IM_COL32(255, 255, 255, 255));
    }
    g_rect[0] = x0, g_rect[1] = y0, g_rect[2] = x0 + mw, g_rect[3] = y0 + mh;  // (the PC's layout editor frames it there)
    g_rect_at = SDL_GetTicksNS();
#endif
}

}  // extern "C"
