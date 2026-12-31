#pragma once
#include "RnAmlView.h"
#include "RnJava.h"

namespace rnui {
class __attribute__((visibility("hidden"))) Panel {
public:
    explicit Panel(std::string title);
    template<class T, class... Args> std::shared_ptr<T> Add(Args&&... args) {
        return root->Add<T>(std::forward<Args>(args)...);
    }
    std::shared_ptr<Column> Root() const { return root; }
    Panel& AddSwitch(std::string label, bool initial, std::function<void(bool)> changed);
    Panel& AddSlider(std::string label, int low, int high, int initial, std::function<void(int)> changed);
    Panel& AddButton(std::string label, std::function<void()> clicked);
    Panel& AddResetButton(std::string label, std::function<void()> clicked = {});
    Panel& Fullscreen(std::function<bool()> onBack, bool startOpen = false) {
        fullscreen = true;
        open = startOpen;
        back = std::move(onBack);
        return *this;
    }
#ifndef RNUI_NATIVE_HOST
    bool Show() const;
#endif
    bool Show(JNIEnv* env, jobject context) const;
private:
    bool fullscreen = false, open = true;
    std::function<bool()> back;
    std::string title;
    std::shared_ptr<Column> root;
};

__attribute__((visibility("hidden"))) Panel CreatePanel(std::string title);
#ifndef RNUI_NATIVE_HOST
__attribute__((visibility("hidden"))) bool Dispose();
#endif
__attribute__((visibility("hidden"))) bool Dispose(JNIEnv* env);
__attribute__((visibility("hidden"))) bool Post(std::function<void()> task);
__attribute__((visibility("hidden"))) bool Dialog(const std::string& title, const std::string& message,
    const std::string& positive, const std::string& negative, std::function<void()> confirmed);
}
