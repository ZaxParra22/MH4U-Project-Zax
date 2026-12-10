// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
// Motor Zax: the GL pieces of our own passes (zax_upscale_gl.cpp) and the code that runs them in between SDL's drawing
// (zax_upscale.cpp). Main thread only: SDL's GL context is current there.
//   Version()   the context's version, from the GL's own numbers (on the PC, the desktop GL under its ES 3.1 profile)
//   Build()     a program from its two texts; on failure the stage and the driver's words, in `why`
//   SdlState    SDL's state kept around a pass: SDL's renderer remembers what it bound and enabled, so a pass in
//               between gets a plain state (no blending, scissor, depth, culling or vertex arrays: the passes draw a
//               triangle from gl_VertexID) and leaves behind exactly what it found.
#pragma once

#include <GLES3/gl31.h>

#include <cstdio>

#ifndef GL_MAJOR_VERSION  // (a desktop GL header without the GL 3.0 names)
#define GL_MAJOR_VERSION 0x821B
#define GL_MINOR_VERSION 0x821C
#endif

namespace zax_gl {

// major * 10 + minor (31: 3.1); 0 when the context will not say (an ES 2.0 one refuses the query)
inline int Version() {
    GLint major = 0, minor = 0;
    glGetIntegerv(GL_MAJOR_VERSION, &major);
    glGetIntegerv(GL_MINOR_VERSION, &minor);
    while (glGetError() != GL_NO_ERROR) {
    }  // (the refusal leaves an error behind: not SDL's to find)
    return major > 0 ? major * 10 + minor : 0;
}

// The program of `vertex` and `fragment`, left in use, its samplers (`samplers`, in order) on texture units 0, 1, ...
// 0 when a stage does not compile or the two do not link; `why` then says which, in the driver's own words.
inline GLuint Build(const char* vertex, const char* fragment, const char* name, const char* const* samplers, int count,
                    char* why, int why_size) {
    struct Stage {
        GLenum kind;
        const char* text;
        const char* called;
        GLuint id;
    } stages[] = {{GL_VERTEX_SHADER, vertex, "vertex", 0}, {GL_FRAGMENT_SHADER, fragment, "fragment", 0}};
    char said[768] = {};
    const char* uncompiled = nullptr;  // (the stage that did not compile)
    bool unlinked = false;
    const GLuint program = glCreateProgram();
    for (Stage& s : stages) {
        if (uncompiled != nullptr || program == 0) break;
        s.id = glCreateShader(s.kind);
        glShaderSource(s.id, 1, &s.text, nullptr);
        glCompileShader(s.id);
        GLint compiled = GL_FALSE;
        glGetShaderiv(s.id, GL_COMPILE_STATUS, &compiled);
        if (compiled == GL_FALSE) {
            glGetShaderInfoLog(s.id, sizeof said, nullptr, said);
            uncompiled = s.called;
        } else {
            glAttachShader(program, s.id);
        }
    }
    if (program != 0 && uncompiled == nullptr) {
        glLinkProgram(program);
        GLint linked = GL_FALSE;
        glGetProgramiv(program, GL_LINK_STATUS, &linked);
        if (linked == GL_FALSE) {
            glGetProgramInfoLog(program, sizeof said, nullptr, said);
            unlinked = true;
        }
    }
    for (const Stage& s : stages)
        if (s.id != 0) glDeleteShader(s.id);  // (attached ones live on inside the program)
    if (program == 0 || uncompiled != nullptr || unlinked) {
        if (program == 0) std::snprintf(why, why_size, "the %s program could not be made", name);
        else if (unlinked) std::snprintf(why, why_size, "the %s program, linked: %s", name, said);
        else std::snprintf(why, why_size, "the %s program's %s shader: %s", name, uncompiled, said);
        if (program != 0) glDeleteProgram(program);
        return 0;
    }
    glUseProgram(program);
    for (int unit = 0; unit < count; ++unit) glUniform1i(glGetUniformLocation(program, samplers[unit]), unit);
    return program;
}

class SdlState {
public:
    explicit SdlState(int units) : units_(units < 1 ? 1 : units > kMostUnits ? kMostUnits : units) {
        const struct {
            GLenum name;
            GLint* into;
        } bindings[] = {{GL_FRAMEBUFFER_BINDING, &framebuffer_}, {GL_CURRENT_PROGRAM, &program_},
                        {GL_ACTIVE_TEXTURE, &active_}, {GL_VIEWPORT, viewport_}, {GL_ARRAY_BUFFER_BINDING, &buffer_}};
        for (const auto& b : bindings) glGetIntegerv(b.name, b.into);
        for (int u = 0; u < units_; ++u) {
            glActiveTexture(GL_TEXTURE0 + u);
            glGetIntegerv(GL_TEXTURE_BINDING_2D, &textures_[u]);
        }
        for (int a = 0; a < kArrays; ++a) {
            glGetVertexAttribiv(a, GL_VERTEX_ATTRIB_ARRAY_ENABLED, &arrays_[a]);
            glDisableVertexAttribArray(a);
        }
        for (int c = 0; c < kCaps; ++c) {
            enabled_[c] = glIsEnabled(Cap(c));
            glDisable(Cap(c));
        }
        glBindBuffer(GL_ARRAY_BUFFER, 0);
    }

    ~SdlState() {
        for (int c = 0; c < kCaps; ++c) {
            if (enabled_[c] != GL_FALSE) glEnable(Cap(c));
            else glDisable(Cap(c));
        }
        for (int a = 0; a < kArrays; ++a) {
            if (arrays_[a] != 0) glEnableVertexAttribArray(a);
            else glDisableVertexAttribArray(a);
        }
        glBindBuffer(GL_ARRAY_BUFFER, static_cast<GLuint>(buffer_));
        glViewport(viewport_[0], viewport_[1], viewport_[2], viewport_[3]);
        glUseProgram(static_cast<GLuint>(program_));
        glBindFramebuffer(GL_FRAMEBUFFER, static_cast<GLuint>(framebuffer_));
        for (int u = units_ - 1; u >= 0; --u) {
            glActiveTexture(GL_TEXTURE0 + u);
            glBindTexture(GL_TEXTURE_2D, static_cast<GLuint>(textures_[u]));
        }
        glActiveTexture(static_cast<GLenum>(active_));
    }

    SdlState(const SdlState&) = delete;
    SdlState& operator=(const SdlState&) = delete;

    // The framebuffer bound on the way in (often the window's own: a pass can draw straight into it)
    GLuint Framebuffer() const { return static_cast<GLuint>(framebuffer_); }

private:
    static constexpr int kMostUnits = 5, kArrays = 4, kCaps = 4;
    static GLenum Cap(int i) {
        switch (i) {
            case 0: return GL_BLEND;
            case 1: return GL_SCISSOR_TEST;
            case 2: return GL_DEPTH_TEST;
            default: return GL_CULL_FACE;
        }
    }
    int units_;
    GLint framebuffer_ = 0, program_ = 0, active_ = GL_TEXTURE0, viewport_[4] = {}, buffer_ = 0;
    GLint textures_[kMostUnits] = {}, arrays_[kArrays] = {};
    GLboolean enabled_[kCaps] = {};
};

}  // namespace zax_gl
