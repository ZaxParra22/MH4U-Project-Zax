// Stand-ins for what the frame's pace calls on Android and the tests never reach (tests/zax_pace_test.cpp).
#include <SDL3/SDL.h>
#include <android/native_window.h>
#include <cstdarg>
#include <cstdio>
#include <cstdlib>

extern "C" {
struct AChoreographer;
AChoreographer* AChoreographer_getInstance(void) { return nullptr; }
struct ALooper;
ALooper* ALooper_prepare(int) { return nullptr; }
int ALooper_pollOnce(int, int*, int*, void**) { return 0; }
int __android_log_print(int, const char*, const char* fmt, ...) {  // (to stderr, as the app's own log goes)
    char line[2048];
    std::va_list args;
    va_start(args, fmt);
    const int length = std::vsnprintf(line, sizeof line, fmt, args);
    va_end(args);
    std::fputs(line, stderr);
    return length;
}
int32_t ANativeWindow_setFrameRate(ANativeWindow*, float, int8_t) { return -1; }
int32_t ANativeWindow_setFrameRateWithChangeStrategy(ANativeWindow*, float, int8_t, int8_t) { return -1; }
const char* zax_env(const char* name, const char* old_name) {
    const char* v = std::getenv(name);
    return v != nullptr || old_name == nullptr ? v : std::getenv(old_name);
}
SDL_PropertiesID SDL_GetWindowProperties(SDL_Window*) { return 0; }
void* SDL_GetPointerProperty(SDL_PropertiesID, const char*, void* fallback) { return fallback; }
}
