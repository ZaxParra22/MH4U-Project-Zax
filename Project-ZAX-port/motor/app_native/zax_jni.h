// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
// MH4U-Project Zax (Zax, 0.4.75): the app's calls into Java, in one place (zax_main.cpp's and zax_lan.cpp's were two
// copies of the same steps)
#pragma once

#include <SDL3/SDL_system.h>
#include <jni.h>

#include <cstdarg>

// Whether the last call left a Java exception pending. A pending one would make the next JNI call abort the app, so it is
// written to logcat (with its stack) and cleared here; the caller only decides what its own result is then.
inline bool zax_jni_fallo(JNIEnv* env) {
    if (env == nullptr || env->ExceptionCheck() == JNI_FALSE) return false;
    env->ExceptionDescribe();  // (to logcat, before it's gone)
    env->ExceptionClear();
    return true;
}

// A static method of the game's activity class (ZaxJuego: "topeDeCuadros", "caidaDelMotor"...), from a thread that has a
// JNIEnv from SDL (its own). `llamar(env, clase, metodo)` makes the call and gives its result; R() when there is no activity
// yet, no such method or it threw. Its local references are freed before returning.
template <typename Llamada>
auto zax_jni_actividad(const char* nombre, const char* firma, Llamada&& llamar) -> decltype(llamar(nullptr, nullptr, nullptr)) {
    using R = decltype(llamar(nullptr, nullptr, nullptr));
    auto* env = static_cast<JNIEnv*>(SDL_GetAndroidJNIEnv());
    auto actividad = static_cast<jobject>(SDL_GetAndroidActivity());
    if (env == nullptr || actividad == nullptr) return R();
    jclass clase = env->GetObjectClass(actividad);
    const jmethodID metodo = env->GetStaticMethodID(clase, nombre, firma);
    R resultado = metodo != nullptr ? llamar(env, clase, metodo) : R();
    if (zax_jni_fallo(env)) resultado = R();  // (asking for a method that isn't there throws too)
    env->DeleteLocalRef(clase);
    env->DeleteLocalRef(actividad);
    return resultado;
}

// The same for a method that returns nothing; its arguments as C passes them to "...": a jboolean or a short as an int, a
// float as a double (JNI's V calls read them that way)
inline void zax_jni_llamar(const char* nombre, const char* firma, ...) {
    va_list argumentos;
    va_start(argumentos, firma);
    zax_jni_actividad(nombre, firma, [&](JNIEnv* env, jclass clase, jmethodID metodo) {
        env->CallStaticVoidMethodV(clase, metodo, argumentos);
        return true;
    });
    va_end(argumentos);
}
