#include "RnAmlPanel.h"
#include "RnAmlUi.h"
#include <mod/amlmod.h>
#include <cassert>
#include <stdexcept>

TestHost host;
TestHost* aml = &host;
bool rnui::detail::installPanel(JNIEnv* e, jobject page, Prepare fn) { return fn(e, static_cast<jclass>(page)); }
bool rnui::dispose(JNIEnv*) { return true; }

namespace {
using namespace rnui::java;

void collect() {
    assert(Static("java.lang.System", "gc").Error().empty());
}

void testLifetimes(JNIEnv* e) {
    auto window = std::make_shared<std::atomic_bool>(true);
    auto text = e->NewStringUTF(std::string(1024, 'x').c_str());
    auto view = Wrap(e, text, window);
    auto other = std::make_shared<std::atomic_bool>(true);
    auto observer = Wrap(e, text, other);
    auto length = view.Call("length"); // 超出 Integer 缓存范围
    auto child = New("java.lang.StringBuilder", {view.Call("toString")});
    // 模拟控件持有窗口：只要派生强引用还在，原字符串就无法被回收。
    auto context = New("java.util.concurrent.atomic.AtomicReference", {view});
    e->DeleteLocalRef(text);
    collect();
    assert(child.Call("length").Int() == 1024 && length.Int() == 1024);
    assert(context.Call("get").String().size() == 1024);
    assert(observer.Valid());
    Expire(window);
    collect();
    assert(!window->load() && !child.Valid() && !length.Valid() && !context.Valid());
    assert(other->load() && !observer.Valid());
    Expire(other);
}

void testDispatch(JNIEnv* e, bool fail) {
    auto window = std::make_shared<std::atomic_bool>(true);
    auto text = e->NewStringUTF("context");
    auto view = Wrap(e, text, window);
    Object escaped, argument;
    auto proxy = Proxy("java.util.function.Function", [&](const std::string&, const std::vector<Object>& args) {
        argument = args.at(0);
        escaped = New("java.util.AbstractMap$SimpleEntry", {argument, view});
        collect();
        assert(escaped.Call("getValue").String() == "context");
        if (fail) throw std::runtime_error("预期的回调异常");
        return escaped;
    });
    auto result = proxy.Call("apply", {"key"});
    e->DeleteLocalRef(text);
    assert(!argument.Valid() && !escaped.Valid());
    if (fail) assert(result.Error() == "预期的回调异常");
    else assert(result.Call("getKey").String() == "key");
    result = {};
    collect();
    // 即使 C++ 仍保存 escaped，回调结束也必须释放它对窗口对象的强引用。
    assert(window->load() && !view.Valid());
    Expire(window);
}
} // namespace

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
    panel.Fullscreen([] { return true; });
    assert(panel.Show());
    testLifetimes(e);
    testDispatch(e, false);
    testDispatch(e, true);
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
