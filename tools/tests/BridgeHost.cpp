#include "RnAmlPanel.h"
#include "RnAmlUi.h"
#include <mod/amlmod.h>
#include <cassert>

TestHost host;
TestHost* aml = &host;
bool rnui::detail::installPanel(JNIEnv* e, jobject page, Prepare fn) { return fn(e, static_cast<jclass>(page)); }
bool rnui::dispose(JNIEnv*) { return true; }

struct TestButton : rnui::Button {
    rnui::java::Object old;
    int mounts = 0;
    void OnAttached() override {
        if (++mounts == 2) assert(!old.Valid());
        old = AndroidView();
        assert(old.Valid());
    }
    void OnClick() override { assert(mounts == 2 && rnui::Dispose()); }
};
extern "C" JNIEXPORT void JNICALL Java_dev_rnaml_ui_BridgeHost_start(JNIEnv* e, jclass page) {
    host = {e, page};
    auto panel = rnui::CreatePanel("测试𠀀");
    auto button = panel.Add<TestButton>();
    panel.AddSlider("范围", -10, 10, 0, [button](int n) { button->SetText(std::to_string(n)); });
    assert(panel.Show());
    using namespace rnui::java;
    assert(New("java.lang.StringBuilder").Call("append", {"测试𠀀"}).Call("toString").String() == "测试𠀀");
    assert(Static("java.lang.Math", "max", {2,7}, {"int","int"}).Int() == 7);
    assert(!New("java.lang.NoSuchType").Error().empty());
    assert(Box(Bytes{1,2,255}).ByteArray() == Bytes({1,2,255}));
    auto proxy = Proxy("java.util.concurrent.Callable", [](const std::string& method, const std::vector<Object>&) {
        assert(method == "call");
        return Box(42);
    });
    assert(proxy.Call("call").Int() == 42);
}
