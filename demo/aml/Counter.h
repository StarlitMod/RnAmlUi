#pragma once
#include "RnAmlUi.h"

// 与 DemoPage 的按钮对应，只在主线程调用，进程退出即清零。
inline jint JNICALL onEvent(JNIEnv*, jclass, jint action, jint value) {
    static int count = 0;
    if (action == 1) count = (count + value) % 10000;
    if (action == 2) count = 0;
    return count;
}
