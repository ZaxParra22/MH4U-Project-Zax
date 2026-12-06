#pragma once
#include <stdint.h>
struct ANativeWindow;
typedef struct ANativeWindow ANativeWindow;
// (the frame-rate vote's calls and values, as the NDK's header gives them; the tests never reach them)
enum { ANATIVEWINDOW_FRAME_RATE_COMPATIBILITY_DEFAULT = 0, ANATIVEWINDOW_FRAME_RATE_COMPATIBILITY_FIXED_SOURCE = 1 };
enum { ANATIVEWINDOW_CHANGE_FRAME_RATE_ONLY_IF_SEAMLESS = 0, ANATIVEWINDOW_CHANGE_FRAME_RATE_ALWAYS = 1 };
#ifdef __cplusplus
extern "C" {
#endif
int32_t ANativeWindow_setFrameRate(ANativeWindow* window, float frameRate, int8_t compatibility);
int32_t ANativeWindow_setFrameRateWithChangeStrategy(ANativeWindow* window, float frameRate, int8_t compatibility,
                                                     int8_t changeFrameRateStrategy);
#ifdef __cplusplus
}
#endif
