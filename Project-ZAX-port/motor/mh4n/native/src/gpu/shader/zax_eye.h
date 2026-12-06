#pragma once

// Ours (MH4U-project Zax): the 3D relief's eye. When the phone turns (Java's ZaxTilt), the eye moves as the console's own
// 3D moves it, on the game's own geometry: every 3D world point's position shifts on screen by how far behind the
// subject it lies, as through a window, and a nearer one the other way. The game draws its scene as always, once: no
// picture is warped and nothing is drawn over it. Always in a vertex stage: the translated one (vertex_shader.cpp, its
// `parallax` configs; in the form that feeds the lighting fix-up's geometry stage it moves the outputs that stage places,
// so the fix-up stays the PICA's) and the CPU path's trivial one (cpuvertex/shaders/trivial.vert, which copies this text:
// keep them alike). The values are VertexUniformData's zax_eye and zax_depth (vertex_shader.h); all zero, nothing moves.

namespace mh4n::gpu::shader {

// The members after clip_coef in the vs_data block (std140, offsets 32 and 48).
inline constexpr const char* kZaxEyeMembers = "    vec4 zax_eye;\n    vec4 zax_depth;\n";

// ZaxEye(p): p is gl_Position's value (x, y after the viewport's flip, -z, w).
inline constexpr const char* kZaxEyeGlsl = R"(
vec4 ZaxEye(vec4 p) {
    // A flat draw (w = 1, the HUD's kind) and a point at or behind the eye stay where they are.
    if ((zax_eye.x == 0.0 && zax_eye.y == 0.0) || zax_eye.z <= 0.0 || p.w <= 0.0001 || abs(p.w - 1.0) < 0.001) {
        return p;
    }
    float d = -(p.z / p.w) * zax_depth.x + zax_depth.y;  // the depth the fragment stage stores (WriteDepth)
    if (zax_depth.z != 0.0) {
        d *= p.w;  // (W-buffering)
    }
    float nz = zax_eye.w != 0.0 ? d : 1.0 - d;  // nearer is higher, about one over the distance
    p.xy += zax_eye.xy * (clamp(1.0 - nz / zax_eye.z, -1.5, 1.0) * p.w);
    return p;
}
)";

}  // namespace mh4n::gpu::shader
