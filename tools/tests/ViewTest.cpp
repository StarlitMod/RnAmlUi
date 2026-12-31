#include "RnAmlView.h"
#include <cassert>
using namespace rnui;
struct Count : Button {
    int n = 0;
    void OnClick() override { SetText(std::to_string(++n)); }
};
struct Pair : Column {
    std::shared_ptr<Count> count = Add<Count>();
    std::shared_ptr<Slider> slider = Add<Slider>("亮度", -10, 50, -5);
};
int main() {
    auto scroll = std::make_shared<ScrollView>();
    assert(scroll->Add<Column>() && !scroll->Add<Column>());
    scroll->RemoveAllViews();
    assert(scroll->Add<Row>());
    auto root = std::make_shared<Row>();
    auto a = root->Add<Pair>(), b = root->Add<Pair>();
    assert(!a->AddView(root) && !a->AddView(a) && !b->AddView(a->count));
    a->ChildAt(0)->OnClick();
    assert(a->count->GetText() == "1" && !b->count->n);
    assert(!a->slider->SetValue(-11) && a->slider->GetValue() == -5);
    assert(!Slider("", 0, 0, 0).Valid());
    int events = 0;
    a->slider->SetOnValueChangeListener([&](int n) { assert(n == -5); ++events; root->RemoveView(b); });
    a->slider->SetValue(30);
    auto field = root->Add<EditText>("名称", "𠀀");
    field->SetText("修改");
    assert(!events);
    auto reset = root->Add<ResetButton>("恢复默认");
    reset->OnClick(); reset->OnClick();
    assert(events == 1 && !b->Parent() && field->GetText() == "𠀀");
    root->RemoveAllViews();
    assert(!root->ChildCount() && root->AddView(b));
    root.reset();
    assert(!b->Parent());
}
