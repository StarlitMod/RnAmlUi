#include <mod/amlmod.h>
#include <android/log.h>
#include "Examples.h"

MYMOD(dev.rnaml.cppcatalog, Rn Cpp Catalog, 1.0.0, RnAmlUi)

ON_MOD_LOAD() {
    auto panel = rnui::CreatePanel(catalog::s::title);
    panel.Root()->SetSize(rnui::Match,rnui::Match);
    auto page = panel.Add<catalog::Catalog>();
    panel.Fullscreen([page] { return page->Back(); });
    if (!panel.Show()) __android_log_print(ANDROID_LOG_ERROR,"RnCatalog","组件目录启动失败");
}
ON_MOD_UNLOAD() { rnui::Dispose(); }
