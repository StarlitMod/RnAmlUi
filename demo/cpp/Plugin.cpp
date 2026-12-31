#include <mod/amlmod.h>
#include <android/log.h>
#include "RnAmlPanel.h"

MYMOD(dev.rnaml.cppdemo, Rn Views, 0.2.0, RnAmlUi)
namespace UI = rnui;
namespace Java = rnui::java;

// 同一个组合控件可以多次使用；每份实例都有独立的音量和开关。
class Channel : public UI::Column {
public:
    Channel(std::string title, int level) {
        auto toggle = Add<UI::Switch>(title, true);
        auto slider = Add<UI::Slider>("音量", 0, 100, level);
        auto progress = Add<UI::ProgressBar>(100, level);
        toggle->SetOnCheckedChangeListener([slider, progress](bool on) {
            slider->SetEnabled(on);
            progress->SetVisible(on);
        });
        slider->SetOnValueChangeListener([progress](int n) { progress->SetValue(n); });
        SetPadding(12);
    }
};

// 借用的 Canvas 仅在当前绘制回调中有效。
class Swatch : public UI::View {
    bool mint = false;
public:
    Swatch() { SetSize(UI::Match, 48); }
    void OnDraw(const Java::Object& canvas, int) override {
        canvas.Call("drawColor", {int(mint ? 0xff00695d : 0xff214f9d)}, {"int"});
    }
    bool OnTouch(int action, const Java::Object&) override {
        if (action == 1) { mint = !mint; Invalidate(); }
        return true;
    }
};

// 未封装的系统控件与 Java 接口监听。代理在控件解绑时一起释放。
class Rating : public UI::JavaView {
    Java::Object listener;
    std::shared_ptr<UI::TextView> summary;
    int stars = 3;
public:
    explicit Rating(std::shared_ptr<UI::TextView> label)
        : JavaView("android.widget.RatingBar"), summary(std::move(label)) { SetSize(UI::WrapContent, UI::WrapContent); }
    void OnAttached() override {
        auto bar = AndroidView();
        bar.Call("setStepSize", {1.f});
        bar.Call("setRating", {float(stars)});
        listener = Java::Proxy("android.widget.RatingBar$OnRatingBarChangeListener",
            [this](const std::string&, const std::vector<Java::Object>& args) {
                stars = args.at(1).Call("intValue").Int();
                summary->SetText("评分：" + std::to_string(stars) + " 星");
                return Java::Object{};
            });
        bar.Call("setOnRatingBarChangeListener", {listener});
    }
    void OnDetached() override { listener = {}; }
};

class AddPreset : public UI::Button {
    std::shared_ptr<UI::EditText> name;
    std::shared_ptr<UI::Column> list;
public:
    AddPreset(std::shared_ptr<UI::EditText> input, std::shared_ptr<UI::Column> presets)
        : Button("添加预设"), name(input), list(presets) {}
    void OnClick() override {
        if (name->GetText().empty()) { aml->ShowToast(false, "请输入预设名称"); return; }
        // 以原始包名调用插件自带的 Gson，保存名称后再从 JSON 元素取值。
        auto preset = Java::New("com.google.gson.JsonObject");
        auto result = preset.Call("addProperty", {"name", name->GetText()});
        auto label = preset.Call("get", {"name"}).Call("getAsString");
        if (!result.Error().empty() || !label.Valid()) {
            __android_log_print(ANDROID_LOG_ERROR, "RnPanel", "%s / %s", result.Error().c_str(), label.Error().c_str());
            aml->ShowToast(false, "预设未添加");
            return;
        }
        auto item = list->Add<UI::CheckBox>(label.String(), true);
        item->SetMargin(4);
        name->SetText("");
    }
};

ON_MOD_LOAD() {
    auto panel = UI::CreatePanel("声音预设");
    auto tabs = panel.Add<UI::Tabs>(UI::Labels{"混音", "预设", "外观"});
    auto mixer = panel.Add<UI::Column>();
    mixer->Add<UI::Card>()->Add<Channel>("提示音", 80);
    mixer->Add<UI::Card>()->Add<Channel>("背景音", 35);
    mixer->Add<UI::ResetButton>("恢复默认");

    auto editor = panel.Add<UI::Column>();
    editor->SetVisible(false);
    auto name = editor->Add<UI::EditText>("预设名称");
    auto presets = editor->Add<UI::Column>();
    editor->Add<AddPreset>(name, presets);
    auto clear = editor->Add<UI::Button>("清空预设");
    clear->SetOnClickListener([presets] {
        UI::Dialog("清空预设？", "已添加的预设将全部删除。", "清空", "取消", [presets] { presets->RemoveAllViews(); });
    });

    auto style = panel.Add<UI::Column>();
    style->SetVisible(false);
    style->Add<UI::TextView>("点按色块切换颜色");
    style->Add<Swatch>();
    auto sample = style->Add<UI::TextView>("预览文字");
    style->Add<UI::Dropdown>(UI::Labels{"标准字号", "大字号"})->SetOnValueChangeListener(
        [sample](int n) { sample->SetTextSize(n ? 22 : 14); });
    style->Add<UI::RadioGroup>(UI::Labels{"显示预览", "隐藏预览"})->SetOnValueChangeListener(
        [sample](int n) { sample->SetVisible(!n); });
    auto summary = style->Add<UI::TextView>("评分：3 星");
    style->Add<Rating>(summary);
    tabs->SetOnValueChangeListener([mixer, editor, style](int index) {
        mixer->SetVisible(index == 0);
        editor->SetVisible(index == 1);
        style->SetVisible(index == 2);
    });
    if (!panel.Show()) __android_log_print(ANDROID_LOG_ERROR, "RnPanel", "面板启动失败");
}
ON_MOD_UNLOAD() { UI::Dispose(); }
