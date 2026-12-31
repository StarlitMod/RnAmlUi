#include <mod/amlmod.h>
#include <android/log.h>
#include <memory>
#include "RnAmlPanel.h"

MYMOD(dev.rnaml.cppdemo, Rn Panel, 0.1.0, RnAmlUi)
namespace UI = rnui;

ON_MOD_LOAD() {
    struct Settings { bool enabled = true; int volume = 80; };
    auto settings = std::make_shared<Settings>();
    auto panel = UI::CreatePanel("提示音设置");
    panel.AddSwitch("开启提示音", settings->enabled, [settings](bool on) {
        settings->enabled = on;
    });
    panel.AddSlider("音量", 0, 100, settings->volume, [settings](int value) {
        settings->volume = value;
    });
    panel.AddButton("查看设置", [settings] {
        if (settings->enabled) aml->ShowToast(false, "提示音已开启，音量 %d%%", settings->volume);
        else aml->ShowToast(false, "提示音已关闭");
    });
    panel.AddResetButton("恢复默认");
    if (!panel.Show()) __android_log_print(ANDROID_LOG_ERROR, "RnPanel", "面板启动失败");
}

ON_MOD_UNLOAD() {
    UI::Dispose();
}
