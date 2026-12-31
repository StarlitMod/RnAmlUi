#pragma once
#include <jni.h>

namespace rnui {
// 回调在主线程执行。不要保存 JNIEnv 或局部引用，也不要在此做耗时工作。
using Event = jint (JNICALL *)(JNIEnv*, jclass, jint action, jint value);

// 返回 true 表示已向主线程提交请求。每个 SO 一个实例，使用调用线程的 JNIEnv。
__attribute__((visibility("hidden"))) bool install(JNIEnv*, jobject context, Event);
__attribute__((visibility("hidden"))) bool attach(JNIEnv*, jobject activity);
__attribute__((visibility("hidden"))) bool show(JNIEnv*);
__attribute__((visibility("hidden"))) bool hide(JNIEnv*);
__attribute__((visibility("hidden"))) bool dispose(JNIEnv*);

namespace detail {
using Prepare = bool (*)(JNIEnv*, jclass entry);
__attribute__((visibility("hidden"))) bool installPanel(JNIEnv*, jobject, Event, Prepare);
__attribute__((visibility("hidden"))) bool isCurrent(JNIEnv*, jclass);
}
}
