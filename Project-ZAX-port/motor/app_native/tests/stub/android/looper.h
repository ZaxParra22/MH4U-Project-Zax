#pragma once
#ifdef __cplusplus
extern "C" {
#endif
typedef struct ALooper ALooper;
ALooper* ALooper_prepare(int opts);
int ALooper_pollOnce(int timeoutMillis, int* outFd, int* outEvents, void** outData);
#ifdef __cplusplus
}
#endif
