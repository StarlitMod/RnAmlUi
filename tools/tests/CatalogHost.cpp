#include "Examples.h"
#include <mod/amlmod.h>
#include <cassert>

extern "C" JNIEXPORT void JNICALL Java_dev_rnaml_ui_CatalogHost_start(JNIEnv* e, jclass type) {
    *aml = {e,type};
    auto panel = rnui::CreatePanel(catalog::s::title);
    auto page = panel.Add<catalog::Catalog>();
    panel.Fullscreen([page] { return page->Back(); });
    assert(panel.Show());
}
extern "C" JNIEXPORT void JNICALL Java_dev_rnaml_ui_CatalogHost_stop(JNIEnv*, jclass) {
    assert(rnui::Dispose());
}
