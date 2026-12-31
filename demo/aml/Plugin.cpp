#include <mod/amlmod.h>
#include <android/log.h>
#include "Counter.h"

MYMOD(dev.rnaml.demo, Rn UI Catalog, 0.3.2, RnAmlUi)

ON_MOD_LOAD() {
    if (!aml || !rnui::install(aml->GetJNIEnvironment(), aml->GetAppContextObject(), onEvent))
        __android_log_print(ANDROID_LOG_ERROR, "RnUiDemo", "AML 未能启动示例界面");
}

ON_MOD_UNLOAD() {
    if (aml) rnui::dispose(aml->GetJNIEnvironment());
}
