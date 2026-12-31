#pragma once
#include <functional>
#include <string>
#include <vector>

namespace rnui {
class __attribute__((visibility("hidden"))) Panel {
public:
    explicit Panel(std::string title);
    Panel& AddSwitch(std::string label, bool initial, std::function<void(bool)> changed);
    Panel& AddSlider(std::string label, int low, int high, int initial, std::function<void(int)> changed);
    Panel& AddButton(std::string label, std::function<void()> clicked);
    // 依次通知发生变化的开关和滑杆，最后调用 clicked。
    Panel& AddResetButton(std::string label, std::function<void()> clicked = {});
    bool Show() const;

private:
    enum Kind { Title = 0, Switch = 1, Slider = 2, Button = 3, Reset = 4 };
    struct Item {
        Kind kind;
        std::string label;
        int low, high, initial;
        std::function<void(int)> callback;
    };
    std::string title;
    std::vector<Item> items;
    friend struct PanelRuntime;
};

__attribute__((visibility("hidden"))) Panel CreatePanel(std::string title);
__attribute__((visibility("hidden"))) bool Dispose();
}
