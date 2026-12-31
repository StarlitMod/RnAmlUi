#include <android/log.h>
#include "Examples.h"

static rnui::Panel catalogPanel(bool startOpen) {
    auto panel = rnui::CreatePanel(catalog::s::title);
    panel.Root()->SetSize(rnui::Match,rnui::Match);
    auto page = panel.Add<catalog::Catalog>();
    panel.Fullscreen([page] { return page->Back(); },startOpen);
    return panel;
}

#ifdef RNUI_NATIVE_HOST
#include <android/native_activity.h>
#include "RnAmlUi.h"

extern "C" JNIEXPORT void ANativeActivity_onCreate(ANativeActivity* activity, void*, size_t) {
    // Activity 重建沿用原来的页面实例，生命周期回调负责挂载新窗口。
    static bool installed = false;
    if (installed) {
        rnui::attach(activity->env,activity->clazz);
        rnui::show(activity->env);
        return;
    }
    installed = catalogPanel(true).Show(activity->env,activity->clazz);
    if (!installed) __android_log_print(ANDROID_LOG_ERROR,"RnCatalog","组件目录启动失败");
}
#else
#include <mod/amlmod.h>
MYMOD(dev.rnaml.cppcatalog, Rn Cpp Catalog, 1.0.0, RnAmlUi)

ON_MOD_LOAD() {
    if (!catalogPanel(false).Show()) __android_log_print(ANDROID_LOG_ERROR,"RnCatalog","组件目录启动失败");
}
ON_MOD_UNLOAD() { rnui::Dispose(); }
#endif
