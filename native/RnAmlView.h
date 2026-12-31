#pragma once
#include <functional>
#include <memory>
#include <string>
#include <utility>
#include <vector>

#pragma GCC visibility push(hidden)
namespace rnui {
namespace java { class Object; }
class ViewGroup;
struct PanelRuntime;
using Labels = std::vector<std::string>;
constexpr int Match = -1, WrapContent = -2;

// C++ 节点跨窗口保留。Android 控件只在本次挂载期间可访问。
class View : public std::enable_shared_from_this<View> {
public:
    View() : View("Canvas", "") {}
    virtual ~View() = default;
    View(const View&) = delete;
    View& operator=(const View&) = delete;
    ViewGroup* Parent() const { return parent; }
    bool IsEnabled() const { return enabled; }
    bool IsVisible() const { return visible; }
    void SetEnabled(bool on) { Change(enabled, on); }
    void SetVisible(bool on) { Change(visible, on); }
    void SetSize(int widthDp, int heightDp);
    void SetWeight(float value);
    void SetPadding(int dp);
    void SetMargin(int dp);
    void SetOnClickListener(std::function<void()> listener);
    virtual void OnClick();
    virtual void OnAttached() {}
    virtual void OnDetached() {}
    virtual void OnDraw(const java::Object& canvas, int width) {}
    virtual bool OnTouch(int action, const java::Object& motion) { return false; }
    java::Object AndroidView() const;
    void Invalidate();
    virtual void Reset() {}
    virtual bool Valid() const { return true; }
protected:
    View(std::string type, std::string label) : kind(std::move(type)), text(std::move(label)) {}
    template<class T> void Change(T& field, T next) {
        if (field == next) return;
        field = std::move(next);
        Invalidate();
    }
    virtual void Input(int, std::string) {}
    const std::string kind;
    std::string text;
    Labels options;
    int value = 0, low = 0, high = 0, textSize = 0;
private:
    friend class ViewGroup;
    friend struct PanelRuntime;
    // 父节点析构或移除时清空；允许在派生容器构造函数内 Add。
    ViewGroup* parent = nullptr;
    bool enabled = true, visible = true;
    int width = Match, height = WrapContent, weight = 0, padding = -1, margin = 0;
    std::function<void()> clicked;
    std::function<void(View&)> update;
    std::function<void(std::shared_ptr<View>, bool)> subtree;
    std::shared_ptr<java::Object> peer;
    virtual ViewGroup* Group() { return nullptr; }
};

class ViewGroup : public View {
public:
    ~ViewGroup() override;
    template<class T, class... Args> std::shared_ptr<T> Add(Args&&... args) {
        auto child = std::make_shared<T>(std::forward<Args>(args)...);
        return AddView(child) ? child : nullptr;
    }
    bool AddView(const std::shared_ptr<View>& child);
    bool RemoveView(std::shared_ptr<View> child);
    void RemoveAllViews();
    size_t ChildCount() const { return children.size(); }
    std::shared_ptr<View> ChildAt(size_t i) const { return i < children.size() ? children[i] : nullptr; }
    bool Valid() const override;
    void Reset() override;
protected:
    explicit ViewGroup(std::string kind) : View(std::move(kind), "") {}
private:
    friend struct PanelRuntime;
    ViewGroup* Group() override { return this; }
    std::vector<std::shared_ptr<View>> children;
};
class Column : public ViewGroup { public: Column() : ViewGroup("Column") {} };
class Row : public ViewGroup { public: Row() : ViewGroup("Row") {} };
class FrameLayout : public ViewGroup { public: FrameLayout() : ViewGroup("FrameLayout") {} };
class ScrollView : public ViewGroup { public: ScrollView() : ViewGroup("ScrollView") {} };
class Card : public ViewGroup { public: Card() : ViewGroup("Card") {} };
class JavaView : public View {
public:
    explicit JavaView(std::string name, int themeOverlay = 0) : View("JavaView", std::move(name)) {
        value = themeOverlay;
    }
    bool Valid() const override { return !text.empty(); }
};
class TextView : public View {
public:
    explicit TextView(std::string label = {}) : TextView("TextView", std::move(label)) {}
    void SetText(std::string label) { Change(text, std::move(label)); }
    const std::string& GetText() const { return text; }
    void SetTextSize(int sp) { if (sp > 0) Change(textSize, sp); }
protected:
    TextView(std::string kind, std::string label) : View(std::move(kind), std::move(label)) {}
};
class Button : public TextView {
public:
    explicit Button(std::string label = {}) : Button("Button", std::move(label)) {}
protected:
    Button(std::string kind, std::string label) : TextView(std::move(kind), std::move(label)) {}
};
class ResetButton : public Button {
public:
    explicit ResetButton(std::string label) : Button("ResetButton", std::move(label)) {}
    void OnClick() override;
};
class EditText : public TextView {
public:
    explicit EditText(std::string hint, std::string content = {}) : TextView("EditText", content), initial(content) {
        options.push_back(std::move(hint));
    }
    void SetOnTextChangedListener(std::function<void(const std::string&)> fn) { changed = std::move(fn); }
    virtual void OnTextChanged(const std::string& s);
    void Reset() override;
private:
    void Input(int, std::string s) override;
    std::string initial;
    std::function<void(const std::string&)> changed;
};
class ValueView : public TextView {
public:
    int GetValue() const { return value; }
    bool SetValue(int n);
    bool Valid() const override { return low <= value && value <= high; }
    void SetOnValueChangeListener(std::function<void(int)> fn) { changed = std::move(fn); }
    virtual void OnValueChanged(int n);
    void Reset() override;
protected:
    ValueView(std::string type, std::string label, int min, int max, int start);
private:
    void Input(int n, std::string) override;
    const int initial;
    std::function<void(int)> changed;
};
class Switch : public ValueView {
public:
    explicit Switch(std::string label, bool on = false) : Switch("Switch", std::move(label), on) {}
    bool IsChecked() const { return value != 0; }
    void SetChecked(bool on) { SetValue(on); }
    void SetOnCheckedChangeListener(std::function<void(bool)> fn) { SetOnValueChangeListener(std::move(fn)); }
protected:
    Switch(std::string type, std::string label, bool on) : ValueView(std::move(type), std::move(label), 0, 1, on) {}
};
class CheckBox : public Switch {
public:
    explicit CheckBox(std::string label, bool on = false) : Switch("CheckBox", std::move(label), on) {}
};
class Slider : public ValueView {
public:
    Slider(std::string label, int min, int max, int start) : ValueView("Slider", std::move(label), min, max, start) {}
    bool Valid() const override;
};
class ProgressBar : public ValueView {
public:
    explicit ProgressBar(int max = 100, int start = 0) : ValueView("ProgressBar", "", 0, max, start) {}
    bool Valid() const override { return high > 0 && ValueView::Valid(); }
};
class Selection : public ValueView {
protected:
    Selection(std::string type, Labels labels, int selected)
        : ValueView(std::move(type), "", 0, int(labels.size()) - 1, selected) { options = std::move(labels); }
};
class RadioGroup : public Selection {
public: explicit RadioGroup(Labels labels, int index = 0) : Selection("RadioGroup", std::move(labels), index) {}
};
class Tabs : public Selection {
public: explicit Tabs(Labels labels, int index = 0) : Selection("Tabs", std::move(labels), index) {}
};
class Dropdown : public Selection {
public: explicit Dropdown(Labels labels, int index = 0) : Selection("Dropdown", std::move(labels), index) {}
};
}
#pragma GCC visibility pop
