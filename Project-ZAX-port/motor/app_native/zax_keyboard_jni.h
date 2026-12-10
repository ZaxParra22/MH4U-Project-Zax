// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
#pragma once
#include "swkbd_bridge.h"
#include <jni.h>

namespace zax_keyboard {
inline jstring to_java(JNIEnv* env, const std::u16string& text) {
    return env->NewString(reinterpret_cast<const jchar*>(text.data()), static_cast<jsize>(text.size()));
}
inline bool queue(JNIEnv* env, jlong serial, jstring value, Port::Keyboard::FrontendAction action) {
    if (!value || serial < 1 || serial > UINT32_MAX) return false;
    const jsize len = env->GetStringLength(value);
    const jchar* chars = env->GetStringChars(value, nullptr);
    if (!chars) return false;
    std::u16string text(chars, chars + len);
    env->ReleaseStringChars(value, chars);
    return Port::Keyboard::Queue(static_cast<std::uint32_t>(serial), action, text);
}
}
extern "C" JNIEXPORT jobject JNICALL Java_com_mh4u_projectzax_ZaxKeyboardBridge_snapshot(JNIEnv* env, jclass) {
    const auto r = Port::Keyboard::Current();
    if (!r.open) return nullptr;
    const jclass cls = env->FindClass("com/mh4u/projectzax/ZaxKeyboardBridge$Request");
    if (!cls) return nullptr;
    const jmethodID init = env->GetMethodID(cls, "<init>", "(JIIIIIIZLjava/lang/String;Ljava/lang/String;)V");
    if (!init) return nullptr;
    jstring hint = zax_keyboard::to_java(env, r.hint);
    if (!hint) return nullptr;
    jstring text = zax_keyboard::to_java(env, r.text);
    if (!text) return nullptr;
    return env->NewObject(cls, init, static_cast<jlong>(r.serial), static_cast<jint>(r.max_length),
        static_cast<jint>(r.buttons), static_cast<jint>(r.accept), static_cast<jint>(r.filters),
        static_cast<jint>(r.max_digits), static_cast<jint>(r.text_serial), static_cast<jboolean>(r.numeric),
        hint, text);
}
extern "C" JNIEXPORT jboolean JNICALL Java_com_mh4u_projectzax_ZaxKeyboardBridge_edit(JNIEnv* env, jclass, jlong serial, jstring value) {
    return zax_keyboard::queue(env, serial, value, Port::Keyboard::FrontendAction::Edit);
}
extern "C" JNIEXPORT jboolean JNICALL Java_com_mh4u_projectzax_ZaxKeyboardBridge_submit(JNIEnv* env, jclass, jlong serial, jstring value) {
    return zax_keyboard::queue(env, serial, value, Port::Keyboard::FrontendAction::Submit);
}
extern "C" JNIEXPORT jboolean JNICALL Java_com_mh4u_projectzax_ZaxKeyboardBridge_cancel(JNIEnv*, jclass, jlong serial) {
    return serial >= 1 && serial <= UINT32_MAX && Port::Keyboard::Queue(
        static_cast<std::uint32_t>(serial), Port::Keyboard::FrontendAction::Cancel, {});
}
