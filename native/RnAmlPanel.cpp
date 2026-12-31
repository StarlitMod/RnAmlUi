#include "RnAmlPanel.h"
#include "RnAmlUi.h"
#include <mod/amlmod.h>
#include <android/log.h>
#include <climits>
#include <memory>
#include <mutex>
#include <utility>

namespace rnui {
namespace {
std::mutex lifecycle;
std::shared_ptr<const Panel> active;
}

Panel::Panel(std::string name) : title(std::move(name)) {}
Panel CreatePanel(std::string title) { return Panel(std::move(title)); }

Panel& Panel::AddSwitch(std::string label, bool initial, std::function<void(bool)> changed) {
    items.push_back({Switch, std::move(label), 0, 1, initial, std::move(changed)});
    return *this;
}

Panel& Panel::AddSlider(std::string label, int low, int high, int initial, std::function<void(int)> changed) {
    items.push_back({Slider, std::move(label), low, high, initial, std::move(changed)});
    return *this;
}

Panel& Panel::AddButton(std::string label, std::function<void()> clicked) {
    items.push_back({Button, std::move(label), 0, 0, 0, [fn = std::move(clicked)](int) { if (fn) fn(); }});
    return *this;
}

Panel& Panel::AddResetButton(std::string label, std::function<void()> clicked) {
    AddButton(std::move(label), std::move(clicked));
    items.back().kind = Reset;
    return *this;
}

struct __attribute__((visibility("hidden"))) PanelRuntime {
    // installPanel 同步调用，声明只发一次，不保留 JNIEnv 或 Java 局部引用。
    static bool prepare(JNIEnv* env, jclass page) {
        auto declare = env->GetStaticMethodID(page, "declare", "([BIIII)V");
        if (!declare) return false;
        auto send = [&](const std::string& text, int kind, int low, int high, int initial) {
            if (text.empty() || text.size() > INT_MAX) return false;
            auto size = static_cast<jsize>(text.size());
            auto bytes = env->NewByteArray(size);
            if (!bytes) return false;
            env->SetByteArrayRegion(bytes, 0, size, reinterpret_cast<const jbyte*>(text.data()));
            if (!env->ExceptionCheck()) env->CallStaticVoidMethod(page, declare, bytes, kind, low, high, initial);
            env->DeleteLocalRef(bytes);
            return !env->ExceptionCheck();
        };
        if (!send(active->title, Panel::Title, 0, 0, 0)) return false;
        for (const auto& item : active->items)
            if (!send(item.label, item.kind, item.low, item.high, item.initial)) return false;
        return true;
    }

    static jint JNICALL event(JNIEnv* env, jclass sender, jint id, jint value) {
        std::shared_ptr<const Panel> panel;
        {
            std::lock_guard<std::mutex> lock(lifecycle);
            if (!active || !detail::isCurrent(env, sender)) return 0;
            panel = active;
        }
        // 旧窗口的排队事件不能投给新实例；业务回调允许重入 Dispose。
        if (id < 0 || static_cast<size_t>(id) >= panel->items.size()) return 0;
        const auto& item = panel->items[id];
        if (value < item.low || value > item.high || !item.callback) return 0;
#ifdef __cpp_exceptions
        try {
#endif
            item.callback(value);
#ifdef __cpp_exceptions
        } catch (...) {
            __android_log_print(ANDROID_LOG_ERROR, "RnAmlUi", "面板回调异常：%d", id);
            return 0;
        }
#endif
        return 1;
    }
};

bool Panel::Show() const {
    if (!aml || title.empty() || items.empty()) return false;
    for (const auto& item : items) {
        // Material Slider 使用 float。限制端点和跨度，确保每个整数步长可表示。
        constexpr int limit = 1 << 24;
        if (item.label.empty() || (item.kind == Slider &&
            (item.low >= item.high || item.initial < item.low || item.initial > item.high ||
             item.low < -limit || item.high > limit || item.high - item.low > limit))) return false;
    }
    auto snapshot = std::make_shared<Panel>(*this);
    auto env = aml->GetJNIEnvironment();
    if (!env) return false;
    auto context = aml->GetAppContextObject();
    std::lock_guard<std::mutex> lock(lifecycle);
    if (active) return false;
    active = snapshot;
    if (detail::installPanel(env, context, PanelRuntime::event, PanelRuntime::prepare)) return true;
    active.reset();
    return false;
}

bool Dispose() {
    std::shared_ptr<const Panel> retired;
    std::lock_guard<std::mutex> lock(lifecycle);
    if (!active) return true;
    if (!aml || !dispose(aml->GetJNIEnvironment())) return false;
    retired = std::move(active);
    return true;
}
}
