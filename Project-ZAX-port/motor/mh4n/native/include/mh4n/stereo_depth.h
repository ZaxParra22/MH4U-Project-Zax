#pragma once
#include <algorithm>
#include <atomic>
namespace mh4n {
inline std::atomic<int> stereo_depth{0};
inline std::atomic<int> scene_focus{0};
inline std::atomic<int> facet_strength{0};
inline std::atomic<int> scene_tier{1};
// The scene pass's own glow around bright parts and its depth of field, as the player's bars say (0-100, 0 none).
inline std::atomic<int> glow_radius{0};
inline std::atomic<int> blur_radius{0};
// One switch for each effect: the engine's goes with the game's own of the same name (the port's hooks keep these as
// its options bloom and depth_of_field say), so the pass takes GlowNow and FieldNow, never the bars themselves.
inline std::atomic<bool> glow_on{true};
inline std::atomic<bool> field_on{true};
// (Project Zax, 0.4.40) The shadows' strength, the player's bar: 0 none, 50 the game's own (a shadow lookup's darkness
// times strength / 50 up to there: fragment/shadow). (0.4.64, Zax: «negro intenso ... de ahí bajar intensidad») Above 50
// the colour of what is in a shadow is darkened too, down to black at 100 where the shadow is whole. And the glow's light
// kept from frame to frame (the scene pass).
inline std::atomic<int> shadow_strength{50};
// (0.4.42) The shadows' edges, the player's choice: 0 the game's lookup (four texels), 1 soft (nine), 2 very soft (sixteen).
// (0.4.64) 3 detailed (one texel, nothing mixed) and 4 procedural (a disc of eight).
// (0.4.43, Zax) At every resolution: the shadows are their own setting, not tied to the resolution's. fragment/shadow.
inline std::atomic<int> shadow_edges{0};
// (0.4.65, Zax: «que las sombras no necesiten estar en x3 ... que se independice de la resolución, que haya una barra para
// verlo en x») The shadow maps' own scale, the player's bar: 1 the 3DS's texels, 2 to 4 that many times across and down,
// whatever the screen's scale. A map's longer side stays within 2048 texels (16 MB at most): the scale lowered to fit.
inline std::atomic<int> shadow_scale{1};
inline constexpr int kShadowScaleMax = 4;
inline int ShadowMapScaleFor(unsigned width, unsigned height) {
    const unsigned longer = std::max({width, height, 1u});
    const int fits = std::max(1, static_cast<int>(2048u / longer));
    return std::clamp(shadow_scale.load(std::memory_order_relaxed), 1, std::min(kShadowScaleMax, fits));
}
// (Project Zax, 0.4.52, Zax: «que no haya diente de sierra o pixelado sin necesidad de subir la resolución») The scene
// pass's edge smoothing, the player's own switch: 0 off (nothing of it runs: as the app comes), 1 on. zax_scene_pass.inc.
inline std::atomic<int> edge_smooth{0};
inline int GlowNow() { return glow_on.load(std::memory_order_relaxed) ? glow_radius.load(std::memory_order_relaxed) : 0; }
inline int FieldNow() { return field_on.load(std::memory_order_relaxed) ? blur_radius.load(std::memory_order_relaxed) : 0; }
// The phone's tilt for the 3D relief (Java's ZaxTilt): the viewer's offset on the screen, right and down, -1 to 1.
inline std::atomic<float> tilt_x{0.0f};
inline std::atomic<float> tilt_y{0.0f};
}
