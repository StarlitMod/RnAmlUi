#include <android/native_activity.h>
#include "Counter.h"

// 无 DEX 宿主传入框架 NativeActivity，与实际 AML 使用同一安装接口。
extern "C" JNIEXPORT void ANativeActivity_onCreate(ANativeActivity* activity, void*, size_t) {
    rnui::install(activity->env,activity->clazz,onEvent);
}

extern "C" JNIEXPORT void JNICALL Java_dev_rnaml_host_HostActivity_openCatalog(JNIEnv* env, jobject) {
    rnui::show(env);
}

extern "C" JNIEXPORT void JNICALL Java_dev_rnaml_host_HostActivity_install(JNIEnv* env, jobject activity) {
    rnui::install(env,activity,onEvent);
}
