// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
#pragma once
#include <cstdlib>
#include "zax_heat.h"
#include "zax_gpu.h"  // (0.0.6: gpu_nivel)
#include "zax_scale_governor.h"
#include "zax_arranque.h"
#include "zax_upscale.h"
namespace zax_render {
static std::mutex settings_mutex;
inline int maximum() {
    const int limit=zax_gpu_escala_max();
    const int most=4*std::clamp(limit > 0 ? limit : 10, 1, 10);
    const int safe=zax_arranque_tope_cuartos();  // (0.2.0-beta: a safe start's level, zax_arranque.h)
    return safe > 0 ? std::min(most, safe) : most;
}
// (171, Zax, with a new phone whose resolution began at 3x and whose levels all drew at 3x: «que se muestre toda la
// escala, no solo x3») The whole scale on every phone, from 0.5x. The Adreno fix's floor (3x where zax_adreno_bandas():
// coloured streaks below it on those drivers) is no longer a limit of what the player can choose: it is where such a
// phone starts with nothing chosen (requested(), through zax_escala_usada), what the dynamic range and the heat keep to
// by themselves, and what `adreno_floor` tells the menu, which says so on its pages.
inline int minimum() {
    return std::min(maximum(),2);
}
/// The Adreno fix's floor in quarters (12: 3x), or 0 where there is none (another GPU, a newer driver, AdrenoFix off).
inline int adreno_floor() {
    return zax_adreno_arreglo_pedido() && zax_adreno_bandas() ? std::min(maximum(),12) : 0;
}
inline int requested() {
    int q=zax_ajuste_int("Graphics","RenderQuarters",0);
    if (!q) q=4*zax_escala_usada(zax_ajuste_int("Graphics","RenderScale",100),zax_adreno_arreglo_pedido());
    return std::clamp(q,minimum(),maximum());
}
inline int legacy_base() {
    const int legacy=zax_escala_usada(zax_ajuste_int("Graphics","RenderScale",100),zax_adreno_arreglo_pedido())*4;
    return std::clamp(zax_ajuste_int("Graphics","RenderProfileQuarters",legacy),minimum(),maximum());
}
// Older installations stored only the effective quarter step. Preserve that scale
// even when its ratio to the old preset is outside the slider's usable range.
inline int legacy_percent() {
    return (100 * requested() + legacy_base() / 2) / legacy_base();
}
inline int base() {
    if (zax_ajuste_int("Graphics","RenderPercent",0)>0) return legacy_base();
    const int pct=legacy_percent();
    return pct>=25 && pct<=300 ? legacy_base() : requested();
}
inline int percent() {
    const int saved=zax_ajuste_int("Graphics","RenderPercent",0);
    if (saved>0) return std::clamp(saved,25,300);  // (0.4.40: up to 300 %, Zax's ask; 200 before)
    const int pct=legacy_percent();
    return pct>=25 && pct<=300 ? pct : 100;
}
inline std::atomic<bool> adaptive{false};
inline std::atomic<int> adaptive_lo{2}, adaptive_hi{40}, adaptive_fps{30};
// (Project Zax, 0.4.42, Zax's «Más opciones» of the resolution) the scale asked for (fixed mode), a scale of its own in the
// towns (where nothing is fought: the dynamic range does not apply there), and the resolution held a little lower while
// the phone is hot. (Motor Zax 0.4.63) The heat is zax_heat.cpp's: it looks ahead (the system's forecast, its thermal
// status, the battery), holds a quarter step down when hot (two when very hot) and only where the GPU is the busy part,
// one step at a time with long waits; on as it comes (the menu's switch turns it off).
inline std::atomic<int> fixed_q{12};
inline std::atomic<bool> town_on{false}, thermal_on{false};
inline std::atomic<int> town_q{0};
inline std::atomic<int> place{-1};          // the game's place (Hooks::GameState): 1 a town
inline std::atomic<int> heat_steps{0};      // the quarter steps the heat holds now (zax_heat_steps, read each 2 s)
inline int held(int q) {
    if (!thermal_on.load()) return q;
    // (171) the heat never takes a phone with the Adreno fix under its 3x by itself (only from a scale chosen under it)
    const int floor=adreno_floor()>0 && q>=adreno_floor() ? adreno_floor() : minimum();
    return std::max(floor, q - heat_steps.load());
}
inline bool in_town() { return town_on.load() && place.load() == 1; }
inline int ceiling(int hi) { return thermal_on.load() ? std::max(adaptive_lo.load(), held(hi)) : hi; }
/// The scale the renderer is asked for now, from the settings read last (configure) and the place and the heat.
inline void apply() {
    int q;
    if (in_town()) {
        q=held(std::clamp(town_q.load(),minimum(),maximum()));
    } else if (adaptive.load()) {
        // (the governor's scale kept inside the range: back from a town's, or under a lower ceiling while hot)
        const int lo=adaptive_lo.load(),hi=ceiling(std::max(lo,adaptive_hi.load()));
        const int current=static_cast<int>(mh4n::zaxRequestedScale.load());
        q=std::clamp(current>0?current:fixed_q.load(),lo,hi);
    } else {
        q=held(fixed_q.load());
    }
    mh4n::zaxRequestedScale.store(static_cast<unsigned>(q));
}
/// (0.2.0-beta 135) A measurement's fixed resolution, in quarters: the live probe's (motor/sonda-viva.txt, zax_main.cpp's
/// SondaViva) or else MH4U_TRACE_SCALE's (zax_main.cpp's measurement aids); this run only, dynamic off, nothing of the
/// player's settings changed. 0: none.
inline std::atomic<int> probe_q{0};
inline int measured() {
    const char* v=std::getenv("MH4U_TRACE_SCALE");
    const int q=probe_q.load()>0 ? probe_q.load() : v!=nullptr ? std::atoi(v) : 0;
    return q>0 ? std::clamp(q,minimum(),maximum()) : 0;
}
inline void configure() {
    if (const int q=measured(); q>0) {
        adaptive.store(false,std::memory_order_release); town_on.store(false); thermal_on.store(false);
        zax_heat_allow_steps(false);
        fixed_q.store(q);
        mh4n::zaxRequestedScale.store(static_cast<unsigned>(q));
        static int said=0;
        if (said!=q) std::fprintf(stderr,"[Info] App: a measurement: the resolution fixed at ×%.2f for this run (dynamic off)\n",q/4.0);
        said=q;
        return;
    }
    const int lo=std::clamp(zax_ajuste_int("Graphics","DynamicMinQuarters",std::max(minimum(),adreno_floor())),minimum(),maximum());
    const int hi=std::clamp(zax_ajuste_int("Graphics","DynamicMaxQuarters",requested()),lo,maximum());
    adaptive_lo.store(lo); adaptive_hi.store(hi);
    adaptive_fps.store(std::clamp(zax_ajuste_int("Graphics","DynamicFps",30),15,120));
    adaptive.store(zax_ajuste_bool("Graphics","DynamicScale",false),std::memory_order_release);
    fixed_q.store(requested());
    town_on.store(zax_ajuste_bool("Graphics","TownScale",false));
    town_q.store(std::clamp(zax_ajuste_int("Graphics","TownQuarters",std::min(maximum(),requested()+4)),minimum(),maximum()));
    thermal_on.store(zax_ajuste_bool("Graphics","ThermalStep",false));  // (off as it comes: the resolution the player chose)
    zax_heat_allow_steps(thermal_on.load());
    const int q=requested();
    mh4n::zaxRequestedScale.store(adaptive.load()?std::clamp(q,lo,ceiling(hi)):q);
    apply();
}
/// Each turn of the app's loop: where the game is (its place), and every 2 s the phone's heat. A change asks the renderer
/// for the scale again (and says so in log.txt).
inline void tick(int game_place) {
    const int before=place.exchange(game_place);
    if (before!=game_place && town_on.load() && (before==1 || game_place==1)) {
        std::lock_guard lock(settings_mutex);
        apply();
        std::fprintf(stderr,"[Info] App: resolution: %s, ×%.2f\n",game_place==1?"the town's own scale":"the hunt's scale",
                     mh4n::zaxRequestedScale.load()/4.0);
    }
    static uint64_t next=0;
    const uint64_t now=SDL_GetTicks();
    if (now<next) return;
    next=now+2000;
    const int steps=zax_heat_steps();  // (zax_heat.cpp: its [heat] line says why)
    if (steps==heat_steps.load()) return;
    const int was=heat_steps.exchange(steps);
    if (!thermal_on.load()) return;
    std::lock_guard lock(settings_mutex);
    apply();
    std::fprintf(stderr,"[Info] App: resolution: %s for the heat (%d quarter step%s below): ×%.2f\n",
                 steps>was?"held lower":"back up",steps,steps==1?"":"s",mh4n::zaxRequestedScale.load()/4.0);
}
inline void observe(uint64_t ns) {
    static ZaxScaleGovernor governor;
    // (0.4.48) the GPU's time since the last picture (pacing::g_gpu_total_ns, 0 where it is not measured)
    static uint64_t last_gpu=0, last_wait=0;
    const uint64_t gpu_total=mh4n::pacing::g_gpu_total_ns.load(std::memory_order_relaxed);
    const uint64_t gpu_ns=last_gpu!=0 && gpu_total>=last_gpu ? gpu_total-last_gpu : 0;
    last_gpu=gpu_total;
    // (0.2.0-beta 135) the renderer's waits for the GPU since the last picture: what says the GPU is the limit
    const uint64_t wait_total=mh4n::pacing::g_gpu_wait_ns.load(std::memory_order_relaxed);
    const uint64_t wait_ns=wait_total>=last_wait ? wait_total-last_wait : 0;
    last_wait=wait_total;
    if (!adaptive.load(std::memory_order_acquire) || in_town()) {governor.reset();return;}
    // (0.2.0-beta 97) the steady pacing holds a slower even step because the game's own processor time does not fit the
    // faster one: fewer pixels would not bring it back, and a resize is a stall. The scale stays while that lasts.
    if (mh4n::pacing::g_steady_step.load(std::memory_order_relaxed) > 1 &&
        mh4n::pacing::g_steady_processor.load(std::memory_order_relaxed) != 0) {governor.reset();return;}
    const int actual=static_cast<int>(mh4n::zaxActiveScale.load());
    int current=static_cast<int>(mh4n::zaxRequestedScale.load());
    if (actual!=current) {governor.reset();return;}
    const int lo=adaptive_lo.load(),hi=ceiling(std::max(lo,adaptive_hi.load()));
    const auto next=governor.sample(ns,gpu_ns,wait_ns,current,lo,hi,adaptive_fps.load());
    if (next!=current) {
        unsigned expected=static_cast<unsigned>(current);
        if(adaptive.load() && mh4n::zaxRequestedScale.compare_exchange_strong(expected,static_cast<unsigned>(next))) {
            // (0.4.52: each change in log.txt, with what it was for; they are few now)
            if (governor.why_gpu()>=0.0)
                std::fprintf(stderr,"[Info] App: resolution: dynamic, ×%.2f -> ×%.2f (%s: the GPU's span %.0f %% of a frame's, the renderer waiting for it %.0f %% of the time, the frames' %.0f %%)\n",
                             current/4.0,next/4.0,governor.why(),governor.why_gpu()*100.0,governor.wait_share*100.0,governor.why_ratio()*100.0);
            else
                std::fprintf(stderr,"[Info] App: resolution: dynamic, ×%.2f -> ×%.2f (%s: the frames' time %.0f %% of a frame's; the GPU's is not measured)\n",
                             current/4.0,next/4.0,governor.why(),governor.why_ratio()*100.0);
        }
    }
}
#ifdef __ANDROID__
inline std::string key(JNIEnv* env,jstring name) {
    if (!name) return {};
    const char* ptr=env->GetStringUTFChars(name,nullptr);
    if (!ptr) return {};
    std::string result(ptr);
    env->ReleaseStringUTFChars(name,ptr);
    return result;
}
#endif
}

// (0.0.1 for PC) What ZaxRender.read and .write do, without JNI, so that the PC's menu (pc/motor) sets the same things
namespace zax_render {
inline int leer(const std::string& key) {
    if (g_juego.load()==nullptr) return -1;
    if (key=="depth_focus") return mh4n::scene_focus.load();
    if (key=="facet_style") return mh4n::facet_strength.load();
    if (key=="depth_tier") return mh4n::scene_tier.load();
    if (key=="glow_radius") return mh4n::glow_radius.load();
    if (key=="shadow_strength") return mh4n::shadow_strength.load();
    if (key=="shadow_edges") return mh4n::shadow_edges.load();               // (0.4.42)
    if (key=="shadow_scale") return mh4n::shadow_scale.load();               // (0.4.65)
    if (key=="ui_language") {                                                // (0.4.65) 0 the phone's, 1 English, 2 Spanish
        const std::string now=zax_ajuste("Interface","Language","auto");
        return now=="en" ? 1 : now=="es" ? 2 : 0;
    }
    if (key=="edge_rebuild") return zax_upscale_rebuild() ? 1 : 0;           // (0.2.0-beta)
    if (key=="edge_smooth") return mh4n::edge_smooth.load();                 // (0.4.52)
    if (key=="town_scale") return town_on.load() ? 1 : 0;
    if (key=="town_quarters") return town_q.load();
    if (key=="thermal_step") return thermal_on.load() ? 1 : 0;
    if (key=="thermal_hot") return heat_steps.load()>0 ? 1 : 0;
    if (key=="blur_radius") return mh4n::blur_radius.load();
    if (key=="monster_bars_x") return zax_hunt::g_bars_x.load();
    if (key=="monster_bars_y") return zax_hunt::g_bars_y.load();
    if (key=="monster_bars_size") return zax_hunt::g_bars_size.load();
    if (key=="monster_bars_hidden") return zax_hunt::g_bars_hidden.load() ? 1 : 0;
    if (key=="dynamic") return adaptive.load();
    if (key=="dynamic_min") return adaptive_lo.load();
    if (key=="dynamic_max") return adaptive_hi.load();
    if (key=="dynamic_fps") return adaptive_fps.load();
    if (key=="min") return minimum();
    if (key=="adreno_floor") return adreno_floor();  // (171: 12 on a phone with the Adreno fix, else 0)
    if (key=="gpu_nivel") return zax_gpu_nivel_tope();  // (0.0.6: the highest quality level this GPU holds, 0..7)
    if (key=="max") return maximum();
    if (key=="actual") return mh4n::zaxActiveScale.load();
    if (key=="width" || key=="height") {
        std::lock_guard lock(g_publicado.cerrojo);
        return static_cast<int>(key=="width" ? g_publicado.arriba.ancho : g_publicado.arriba.alto);
    }
    std::lock_guard lock(settings_mutex);
    if (key=="quarters") return requested();
    if (key=="base") return base();
    if (key=="percent") return percent();
    return -1;
}

inline bool escribir(const std::string& key,int value) {
    if (g_juego.load()==nullptr) return false;
    if (key=="tilt_sensor") {
        // (ZaxTilt, 0.4.32) The sensor the 3D relief takes the phone's tilt from, and the one it gave up for it (a sensor the
        // phone lists that sends nothing): the type plus 100 times the quiet one's. A line in log.txt; nothing is kept.
        const auto name=[](int type) {
            switch (type) {
            case 15: return "rotación (giroscopio)";
            case 11: return "rotación con brújula";
            case 9: return "gravedad";
            case 1: return "acelerómetro";
            case 0: return "ninguno";
            default: return "otro";
            }
        };
        const int used=value%100,quiet=value/100;
        if (value<0 || quiet>99) return false;
        if (quiet) Anotar("Relieve 3D: el sensor de %s no envía datos; se usa %s", name(quiet), name(used));
        else Anotar("Relieve 3D: inclinación del sensor de %s%s", name(used),
                  used==1 || used==9 ? " (sin giroscopio: el volante mueve a los lados, inclinar atrás arriba y abajo)" : "");
        return true;
    }
    if (key=="monster_bars_editing") {
        // (ZaxHudLayoutPanel, 0.4.33) the layout editor open: the monsters' bars drawn to be moved, a stand-in if needed
        if (value!=0 && value!=1) return false;
        zax_hunt::g_editing.store(value==1);
        return true;
    }
    if (key=="monster_bars_hidden") {
        // (0.4.38, the layout editor) the monsters' bars hidden or shown; kept in mh4u-app.ini
        if (value!=0 && value!=1) return false;
        std::lock_guard lock(settings_mutex);
        zax_ajuste_poner_int("Graphics","MonsterBarsHidden",value);
        if (!zax_ajustes_guardar_pronto()) {zax_ajustes_releer();return false;}
        zax_hunt::g_bars_hidden.store(value==1);
        return true;
    }
    if (key=="monster_bars_x" || key=="monster_bars_y" || key=="monster_bars_size") {
        // (the layout editor) the bars' block's top right corner in thousandths of the top screen's picture, -1 their own
        // place; their size in percent. Live as the editor moves them, kept in mh4u-app.ini.
        const bool size=key=="monster_bars_size";
        if (size ? (value<50 || value>200) : (value<-1 || value>1000)) return false;
        std::lock_guard lock(settings_mutex);
        zax_ajuste_poner_int("Graphics",size?"MonsterBarsSize":key=="monster_bars_x"?"MonsterBarsX":"MonsterBarsY",value);
        if (!zax_ajustes_guardar_pronto()) {zax_ajustes_releer();return false;}
        (size?zax_hunt::g_bars_size:key=="monster_bars_x"?zax_hunt::g_bars_x:zax_hunt::g_bars_y).store(value);
        return true;
    }
    const int low=minimum(),high=maximum();
    std::lock_guard lock(settings_mutex);
    if (key=="edge_rebuild") {
        // (0.2.0-beta) the top screen's reconstruction (zax_upscale.h): 0 off, 1 on. It shows at the next picture
        if (value!=0 && value!=1) return false;
        zax_ajuste_poner_int("Graphics","EdgeRebuild",value);
        if (!zax_ajustes_guardar_pronto()) {zax_ajustes_releer();return false;}
        zax_upscale_rebuild_set(value==1);
        return true;
    }
    if (key=="edge_smooth") {
        // (0.4.52) the engine's own edge smoothing (the scene pass): 0 off, 1 on. It shows at the next picture
        if (value!=0 && value!=1) return false;
        zax_ajuste_poner_int("Graphics","EdgeSmooth",value);
        if (!zax_ajustes_guardar_pronto()) {zax_ajustes_releer();return false;}
        mh4n::edge_smooth.store(value);
        return true;
    }
    if (key=="shadow_scale") {
        // (0.4.65, Zax: «que se independice de la resolución, que haya una barra para verlo en x») the shadow maps' own
        // scale, x1 (the 3DS's texels) to x4, whatever the screen's (mh4n NativeGpu::ShadowMapScale): at the next map drawn
        if (value<1 || value>mh4n::kShadowScaleMax) return false;
        zax_ajuste_poner_int("Graphics","ShadowScale",value);
        if (!zax_ajustes_guardar_pronto()) {zax_ajustes_releer();return false;}
        mh4n::shadow_scale.store(value);
        return true;
    }
    if (key=="ui_language") {
        // (0.4.65, Zax: «cuando está en inglés todo lo convierte en inglés») the launcher's language for the engine's own
        // texts too (settings_spanish): 0 the phone's, 1 English, 2 Spanish. The app's views take it from ZaxLang
        static const char* const languages[] = {"auto","en","es"};
        if (value<0 || value>2) return false;
        zax_ajuste_poner("Interface","Language",languages[value]);
        if (!zax_ajustes_guardar_pronto()) {zax_ajustes_releer();return false;}
        return true;
    }
    if (key=="shadow_edges") {
        // (0.4.42) the shadows' edges: 0 the game's, 1 soft, 2 very soft (0.4.43: at every resolution); (0.4.64) 3 detailed
        // (one texel) and 4 procedural; (0.4.65) the map's scale is a bar of its own, shadow_scale
        if (value<0 || value>4) return false;
        zax_ajuste_poner_int("Graphics","ShadowEdges",value);
        if (!zax_ajustes_guardar_pronto()) {zax_ajustes_releer();return false;}
        mh4n::shadow_edges.store(value);
        return true;
    }
    if (key=="town_scale" || key=="thermal_step" || key=="town_quarters") {
        // (0.4.42) the resolution's «Más opciones»: a town scale of its own (and its value), one step down when hot
        if (key=="town_quarters" ? (value<low || value>high) : (value!=0 && value!=1)) return false;
        if (key=="town_quarters") zax_ajuste_poner_int("Graphics","TownQuarters",value);
        else zax_ajuste_poner("Graphics",key=="town_scale" ? "TownScale" : "ThermalStep",value ? "on" : "off");
        if (!zax_ajustes_guardar_pronto()) {zax_ajustes_releer();return false;}
        configure();
        return true;
    }
    if (key=="depth_focus" || key=="facet_style" || key=="depth_tier" || key=="glow_radius" || key=="blur_radius" ||
        key=="shadow_strength") {
        if (value<0 || value>(key=="depth_tier"?2:100)) return false;
        const char* option = key=="depth_focus" ? "SceneFocus" : key=="depth_tier" ? "SceneTier" :
                             key=="glow_radius" ? "GlowRadius" : key=="blur_radius" ? "BlurRadius" :
                             key=="shadow_strength" ? "ShadowStrength" : "FacetStrength";
        zax_ajuste_poner_int("Graphics",option,value);
        if (!zax_ajustes_guardar_pronto()) {zax_ajustes_releer();return false;}
        auto& live = key=="depth_focus" ? mh4n::scene_focus : key=="depth_tier" ? mh4n::scene_tier :
                     key=="glow_radius" ? mh4n::glow_radius : key=="blur_radius" ? mh4n::blur_radius :
                     key=="shadow_strength" ? mh4n::shadow_strength : mh4n::facet_strength;
        live.store(value);
        return true;
    }
    if (key=="dynamic" || key=="dynamic_min" || key=="dynamic_max" || key=="dynamic_fps") {
        if(key=="dynamic") {
            if(value!=0 && value!=1)return false;
            zax_ajuste_poner("Graphics","DynamicScale",value ? "on" : "off");
        } else if(key=="dynamic_fps") {
            if(value!=30 && value!=60 && value!=90 && value!=120)return false;
            zax_ajuste_poner_int("Graphics","DynamicFps",value);
        } else {
            if(value<low || value>high || (key=="dynamic_min" && value>adaptive_hi.load())
               || (key=="dynamic_max" && value<adaptive_lo.load()))return false;
            zax_ajuste_poner_int("Graphics",key=="dynamic_min" ? "DynamicMinQuarters" : "DynamicMaxQuarters",value);
        }
        if(!zax_ajustes_guardar_pronto()){zax_ajustes_releer();return false;}
        configure();return true;
    }
    int base=zax_render::base(),percent=zax_render::percent();
    if (key=="percent") {
        if (value<25 || value>300) return false;
        percent=value;
    } else if (key=="base" || key=="quarters") {
        if (value<low || value>high) return false;
        base=value;
        if (key=="quarters") percent=100;
    } else return false;
    const int q=std::clamp((base*percent+50)/100,low,high);
    zax_ajuste_poner_int("Graphics","RenderProfileQuarters",base);
    zax_ajuste_poner_int("Graphics","RenderPercent",percent);
    zax_ajuste_poner_int("Graphics","RenderQuarters",q);
    if (!zax_ajustes_guardar_pronto()) { zax_ajustes_releer(); return false; }
    configure();
    return true;
}
}  // namespace zax_render

#ifdef __ANDROID__
extern "C" JNIEXPORT jint JNICALL Java_com_mh4u_projectzax_ZaxRender_read(JNIEnv* env,jclass,jstring input) {
    return zax_render::leer(zax_render::key(env,input));
}
extern "C" JNIEXPORT jboolean JNICALL Java_com_mh4u_projectzax_ZaxRender_write(JNIEnv* env,jclass,jstring input,jint value) {
    return zax_render::escribir(zax_render::key(env,input),value) ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT void JNICALL Java_com_mh4u_projectzax_ZaxRender_tilt(JNIEnv*,jclass,jfloat x,jfloat y) {
    // (a value out of range, NaN included, counts as no tilt)
    mh4n::tilt_x.store(x>-2.0f && x<2.0f ? std::clamp(static_cast<float>(x),-1.0f,1.0f) : 0.0f,std::memory_order_relaxed);
    mh4n::tilt_y.store(y>-2.0f && y<2.0f ? std::clamp(static_cast<float>(y),-1.0f,1.0f) : 0.0f,std::memory_order_relaxed);
}
#endif  // __ANDROID__
