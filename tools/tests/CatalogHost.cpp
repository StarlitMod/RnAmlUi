#include "Examples.h"
#include <cassert>

extern "C" JNIEXPORT void JNICALL Java_dev_rnaml_ui_CatalogHost_start(JNIEnv* e, jclass type) {
    auto panel = rnui::CreatePanel(catalog::s::title);
    auto page = panel.Add<catalog::Catalog>();
    panel.Fullscreen([page] { return page->Back(); }, true);
    assert(!panel.Show(e,nullptr));
    assert(panel.Show(e,type));
    assert(!panel.Show(e,type));
}
extern "C" JNIEXPORT void JNICALL Java_dev_rnaml_ui_CatalogHost_stop(JNIEnv* e, jclass) {
    assert(rnui::Dispose(e));
}
