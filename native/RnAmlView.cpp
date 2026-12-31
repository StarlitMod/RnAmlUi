#include "RnAmlView.h"
#include <algorithm>

namespace rnui {
void View::SetSize(int w, int h) {
    if (w < WrapContent || h < WrapContent) return;
    width = w;
    height = h;
    Invalidate();
}
void View::SetWeight(float w) {
    if (w >= 0 && w <= 1000000) Change(weight, int(w * 1000));
}
void View::SetPadding(int dp) { if (dp >= 0) Change(padding, dp); }
void View::SetMargin(int dp) { if (dp >= 0) Change(margin, dp); }
void View::Invalidate() { if (auto fn = update) fn(*this); }
void View::SetOnClickListener(std::function<void()> listener) {
    clicked = std::move(listener);
    Invalidate();
}
void View::OnClick() { if (auto fn = clicked) fn(); }

ViewGroup::~ViewGroup() {
    for (auto& child : children) child->parent = nullptr;
}
bool ViewGroup::AddView(const std::shared_ptr<View>& child) {
    if (!child || child->parent || child->update || (update && !child->Valid())) return false;
    if (kind == "ScrollView" && !children.empty()) return false;
    for (View* p = this; p; p = p->Parent()) if (p == child.get()) return false;
    children.push_back(child);
    child->parent = this;
    if (auto fn = subtree) fn(child, true);
    return true;
}
bool ViewGroup::RemoveView(std::shared_ptr<View> child) {
    auto found = std::find(children.begin(), children.end(), child);
    if (found == children.end()) return false;
    children.erase(found);
    child->parent = nullptr;
    if (auto fn = subtree) fn(child, false);
    return true;
}
void ViewGroup::RemoveAllViews() {
    auto snapshot = children;
    for (auto& child : snapshot) RemoveView(child);
}
bool ViewGroup::Valid() const {
    return std::all_of(children.begin(), children.end(), [](const auto& v) { return v->Valid(); });
}
void ViewGroup::Reset() {
    auto snapshot = children;
    for (auto& child : snapshot) if (child->parent == this) child->Reset();
}
void ResetButton::OnClick() {
    View* top = this;
    while (top->Parent()) top = top->Parent();
    if (top != this) top->Reset();
    Button::OnClick();
}
ValueView::ValueView(std::string type, std::string label, int min, int max, int start)
    : TextView(std::move(type), std::move(label)), initial(start) {
    low = min;
    high = max;
    value = start;
}
bool ValueView::SetValue(int n) {
    if (n < low || n > high) return false;
    Change(value, n);
    return true;
}
void ValueView::Input(int n, std::string) {
    if (n == value || n < low || n > high) return;
    value = n;
    OnValueChanged(n);
}
void ValueView::OnValueChanged(int n) { if (auto fn = changed) fn(n); }
void ValueView::Reset() {
    if (initial != value && SetValue(initial)) OnValueChanged(initial);
}
bool Slider::Valid() const {
    constexpr int limit = 1 << 24;
    return ValueView::Valid() && low < high && low >= -limit && high <= limit && high - low <= limit;
}
void EditText::Input(int, std::string s) {
    if (s == text) return;
    text = std::move(s);
    OnTextChanged(text);
}
void EditText::OnTextChanged(const std::string& s) { if (auto fn = changed) fn(s); }
void EditText::Reset() {
    if (text == initial) return;
    SetText(initial);
    OnTextChanged(text);
}
}
