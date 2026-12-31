#pragma once
#include "RnAmlPanel.h"
#include "Preview.h"
#include "CatalogStrings.h"
#include <algorithm>
#include <array>
#include <cmath>
#include <stdexcept>

namespace catalog {
using namespace rnui;
using java::Object;
using std::string;
using Objects = std::vector<Object>;
using Action = std::function<void()>;
constexpr auto renderer = "dev.rnaml.ui.CppRenderer";
constexpr auto material = "com.google.android.material.";

inline Object checked(Object result) {
    auto error = result.Error();
    if (!error.empty()) throw std::runtime_error(error);
    return result;
}
inline Object call(const Object& obj, const string& method, const java::Args& args = {}, const java::Types& types = {}) {
    return checked(obj.Call(method, args, types));
}
inline int resource(const string& type, const string& name) {
    return checked(java::Static("dev.rnaml.material.R$" + type, "#" + name)).Int();
}
inline string format(string text, int first, int second = 0) {
    auto replace = [&](const string& key, string value) {
        auto i = text.find(key);
        if (i != string::npos) text.replace(i, key.size(), value);
    };
    replace("%1$d", std::to_string(first));
    replace("%2$d", std::to_string(second));
    replace("%%", "%");
    return text;
}

class Catalog : public FrameLayout {
    int group = -1, sample = -1, homeY = 0, detailY = 0;
    int level = 65, choice = 0, count = 0;
    bool enabled = true, saved = false;
    string nickname;
    std::array<int,4> optionsIndex{0,0,1,2};
    const std::array<string,4> keys{"mode","color","size","shape"};
    int widthDp = 0;
    float font = 1, rounding = 1, systemFont = 1;
    Object palette, prefs;
    Colors colors{};
    std::shared_ptr<ScrollView> scroll;
    std::shared_ptr<FrameLayout> sheet;
    std::shared_ptr<Column> content;
    Objects listeners;
    Object menuListener;

    int dp(int n) const { return call(palette,"dp",{n}).Int(); }
    int radius(int n) const { return std::lround(dp(n)*rounding); }
    Object context() const { return call(content->AndroidView(),"getContext"); }
    Object round(int color, int r) const { return call(palette,"round",{color,r}); }
    Object listen(const string& type, java::Callback callback) {
        listeners.push_back(checked(java::Proxy(type, std::move(callback))));
        return listeners.back();
    }
    void clickable(const Object& view, int color, int r) {
        call(view,"setFocusable",{true});
        auto tint = java::Static("android.content.res.ColorStateList","valueOf",{0x26182745});
        auto bg = java::New("android.graphics.drawable.RippleDrawable",{tint,round(color,r),nullptr},
            {"android.content.res.ColorStateList","android.graphics.drawable.Drawable","android.graphics.drawable.Drawable"});
        call(view,"setBackground",{bg});
    }
    std::shared_ptr<TextView> label(ViewGroup& parent, string text, int sp, int color) {
        auto t = parent.Add<TextView>(std::move(text));
        t->SetTextSize(std::lround(sp*font));
        call(t->AndroidView(),"setTextColor",{color});
        return t;
    }
    void icon(Row& bar, int id, const string& name, Action action) {
        auto v = bar.Add<Preview>(colors,id);
        v->SetSize(48,48);
        v->SetOnClickListener(std::move(action));
        call(v->AndroidView(),"setContentDescription",{name});
        call(v->AndroidView(),"setImportantForAccessibility",{1});
        checked(java::Static("androidx.appcompat.widget.TooltipCompat","setTooltipText",{v->AndroidView(),name}));
        clickable(v->AndroidView(),colors.primary,24);
    }
    void remember() {
        if (!scroll || sample >= 0) return;
        (group < 0 ? homeY : detailY) = call(scroll->AndroidView(),"getScrollY").Int();
    }
    void go(int nextGroup, int nextSample = -1) {
        remember();
        if (group != nextGroup) detailY = 0;
        group = nextGroup;
        sample = nextSample;
        render();
    }
    void grid() {
        int columns = std::clamp(int(widthDp/(156*std::max(1.f,systemFont*font))),1,6);
        std::shared_ptr<Row> row;
        for (const auto& item : s::items) {
            if (item.id % columns == 0) {
                row = content->Add<Row>();
                call(row->AndroidView(),"setWeightSum",{float(columns)});
                call(row->AndroidView(),"setBaselineAligned",{false});
            }
            auto tile = row->Add<Column>();
            tile->SetSize(0,Match);
            tile->SetWeight(1);
            tile->SetPadding(12);
            tile->SetMargin(1);
            tile->Add<Preview>(colors,item.id)->SetSize(Match,126);
            label(*tile,item.title,15,colors.ink);
            tile->SetOnClickListener([this,id=item.id] { go(id); });
            clickable(tile->AndroidView(),colors.surface,0);
        }
        call(content->AndroidView(),"setBackgroundColor",{int((colors.outline & 0xffffff) | 0x45000000)});
    }
    void detail() {
        const auto& item = s::items[group];
        content->Add<Preview>(colors,group)->SetSize(Match,155);
        label(*content,s::purpose,14,colors.primary)->SetMargin(6);
        label(*content,item.description,16,colors.ink)->SetMargin(6);
        label(*content,s::examples,14,colors.primary)->SetMargin(6);
        for (int i = 0; i < int(item.samples.size()); ++i) {
            auto link = content->Add<Row>();
            link->SetPadding(12);
            link->SetMargin(4);
            call(link->AndroidView(),"setMinimumHeight",{dp(68)});
            auto title = label(*link,item.samples[i],16,colors.ink);
            title->SetSize(0,WrapContent);
            title->SetWeight(1);
            link->Add<Preview>(colors,-4)->SetSize(24,24);
            link->SetOnClickListener([this,i] { go(group,i); });
            clickable(link->AndroidView(),colors.container,14);
        }
    }
    void render() {
        auto root = AndroidView();
        auto ctx = call(root,"getContext");
        auto token = call(root,"getWindowToken");
        if (token.Valid()) call(call(ctx,"getSystemService",{"input_method"}),"hideSoftInputFromWindow",{token,0});
        listeners.clear();
        menuListener = {};
        sheet.reset();
        RemoveAllViews();
        call(root,"setBackgroundColor",{colors.surface});
        auto page = Add<Column>();
        page->SetSize(Match,Match);
        auto bar = page->Add<Row>();
        bar->SetPadding(4);
        call(bar->AndroidView(),"setMinimumHeight",{dp(60)});
        call(bar->AndroidView(),"setBackgroundColor",{colors.primary});
        if (group >= 0) icon(*bar,-1,s::back,[this] { Back(); });
        auto title = group < 0 ? s::title : sample < 0 ? s::items[group].title : s::items[group].samples.at(sample);
        auto heading = label(*bar,title,21,colors.onPrimary);
        heading->SetSize(0,WrapContent);
        heading->SetWeight(1);
        heading->SetPadding(group < 0 ? 12 : 6);
        icon(*bar,-2,s::theme,[this] { picker(); });
        icon(*bar,-3,s::more,[this,anchor=bar.get()] { menu(anchor->ChildAt(anchor->ChildCount()-1)->AndroidView()); });
        scroll = page->Add<ScrollView>();
        scroll->SetSize(Match,0);
        scroll->SetWeight(1);
        // 关闭窗口时 OnDetached 已拿不到子控件，趁 Android 分离滚动区时保存位置。
        if (sample < 0) {
            call(scroll->AndroidView(),"addOnAttachStateChangeListener",{
                listen("android.view.View$OnAttachStateChangeListener",[this](const string& method,const Objects&) {
                    if (method == "onViewDetachedFromWindow") remember();
                    return Object{};
                })});
        }
        auto body = scroll->Add<Column>();
        call(body->AndroidView(),"setGravity",{sample < 0 ? 49 : 17});
        call(body->AndroidView(),"setFocusableInTouchMode",{true});
        content = body->Add<Column>();
        if (group < 0) grid();
        else {
            if (widthDp >= 600) content->SetSize(560,WrapContent);
            content->SetPadding(20);
            if (sample < 0) detail();
            else {
                call(content->AndroidView(),"setGravity",{17});
                examples(s::items[group].id,sample);
            }
        }
        int y = group < 0 ? homeY : sample < 0 ? detailY : 0;
        if (y > 0) checked(java::Static(renderer,"restoreScroll",{scroll->AndroidView(),y}));
    }
    void applyTheme(bool save, bool showPicker) {
        if (save) {
            remember();
            auto editor = call(prefs,"edit");
            for (int i=0;i<4;++i) call(editor,"putInt",{keys[i],optionsIndex[i]});
            call(editor,"apply");
        }
        auto cfg = call(call(AndroidView(),"getResources"),"getConfiguration");
        widthDp = call(cfg,"#screenWidthDp").Int();
        systemFont = std::stof(call(cfg,"#fontScale").String());
        bool dark = optionsIndex[0] ? optionsIndex[0] == 2 : (call(cfg,"#uiMode").Int() & 48) == 32;
        font = std::array<float,3>{.88f,1,1.18f}[optionsIndex[2]];
        rounding = std::array<float,3>{0,.36f,1}[optionsIndex[3]];
        palette = checked(java::Static(renderer,"theme",{dark,optionsIndex[1],font,rounding}));
        auto color = [&](const char* field) { return call(palette,field).Int(); };
        colors = {color("#primary"),color("#selected"),color("#ink"),color("#onPrimary"),
                  color("#surface"),color("#container"),color("#outline"),color("#muted")};
        render();
        if (showPicker) picker();
    }
    void picker() {
        sheet = Add<FrameLayout>();
        sheet->SetSize(Match,Match);
        call(sheet->AndroidView(),"setBackgroundColor",{0x55000000});
        sheet->SetOnClickListener([this] { Back(); });
        auto list = sheet->Add<ScrollView>();
        list->SetSize(widthDp >= 560 ? 540 : Match,WrapContent);
        auto lp = call(list->AndroidView(),"getLayoutParams");
        call(lp,"=gravity",{81});
        call(list->AndroidView(),"setLayoutParams",{lp});
        call(list->AndroidView(),"setBackground",{round(colors.surface,24)});
        call(list->AndroidView(),"setClickable",{true});
        auto box = list->Add<Column>();
        box->SetPadding(20);
        label(*box,s::theme,22,colors.ink);
        const Labels* names[] = {&s::modes,&s::colors,&s::sizes,&s::shapes};
        for (int i=0;i<4;++i) {
            label(*box,s::settings[i],14,colors.muted)->SetMargin(6);
            auto row = box->Add<Row>();
            for (int j=0;j<3;++j) {
                bool selected = optionsIndex[i] == j;
                auto t = label(*row,names[i]->at(j),14,selected ? colors.onPrimary : colors.ink);
                t->SetSize(0,WrapContent);
                t->SetMargin(2);
                t->SetWeight(1);
                auto v = t->AndroidView();
                call(v,"setGravity",{17});
                call(v,"setMinHeight",{dp(48)});
                call(v,"setSelected",{selected});
                clickable(v,selected ? colors.primary : colors.container,24);
                t->SetOnClickListener([this,i,j] { optionsIndex[i] = j; applyTheme(true,true); });
            }
        }
        box->Add<Button>(s::done)->SetOnClickListener([this] { Back(); });
    }
    void popup(Object anchor, const Labels& names, std::function<void(int)> choose) {
        auto menu = checked(java::New("androidx.appcompat.widget.PopupMenu",{context(),anchor}));
        auto list = call(menu,"getMenu");
        for (int i=0;i<int(names.size());++i) call(list,"add",{0,i+1,i,names[i]});
        menuListener = checked(java::Proxy("androidx.appcompat.widget.PopupMenu$OnMenuItemClickListener",
            [choose](const string&,const Objects& a) { choose(call(a[0],"getItemId").Int()-1); return java::Box(true); }));
        call(menu,"setOnMenuItemClickListener",{menuListener});
        call(menu,"show");
    }
    void menu(Object anchor) {
        Labels names{s::reset,s::reference,s::close};
        if (group >= 0) names.insert(names.begin(),s::home);
        popup(anchor,names,[this](int i) {
            switch (i-(group>=0)) {
                case -1: go(-1); break;
                case 0: optionsIndex = {0,0,1,2}; applyTheme(true,false); break;
                case 1: {
                    auto uri = java::Static("android.net.Uri","parse",{"https://m3.material.io/blog/jetpack-compose-catalog"});
                    auto intent = java::New("android.content.Intent",{"android.intent.action.VIEW",uri});
                    if (!context().Call("startActivity",{intent}).Error().empty())
                        call(java::Static("android.widget.Toast","makeText",{context(),s::no_browser,0}),"show");
                    break;
                }
                case 2: checked(java::Static(renderer,"closeWindow")); break;
            }
        });
    }
    void examples(s::Group id, int index);
    void sliders(bool progress, int index);
    void field(int index);
    void dialogs(int index);
    void checks(int index);
    void buttons(int index);
    Object widget(const string& name, int width = Match, int style = 0) {
        auto v = content->Add<JavaView>(material+name,style);
        v->SetSize(width,WrapContent);
        v->SetMargin(6);
        return v->AndroidView();
    }
    std::shared_ptr<TextView> output(string text) {
        auto t = label(*content,text,16,colors.ink);
        t->SetMargin(6);
        call(t->AndroidView(),"setGravity",{17});
        return t;
    }
    std::shared_ptr<Button> action(string text) {
        auto v = content->Add<Button>(text);
        v->SetSize(WrapContent,WrapContent);
        v->SetTextSize(std::lround(14*font));
        v->SetMargin(6);
        call(v->AndroidView(),"setCornerRadius",{radius(24)});
        return v;
    }
    std::shared_ptr<Switch> toggle(string text, bool on) {
        auto v = content->Add<Switch>(text,on);
        v->SetTextSize(std::lround(16*font));
        return v;
    }
public:
    Catalog() { SetSize(Match,Match); }
    void OnAttached() override {
        prefs = call(call(AndroidView(),"getContext"),"getSharedPreferences",{"dev.rnaml.cppcatalog",0});
        for (int i=0;i<4;++i) optionsIndex[i] = std::clamp(call(prefs,"getInt",{keys[i],optionsIndex[i]}).Int(),0,2);
        applyTheme(false,false);
    }
    void OnDetached() override {
        listeners.clear();
        menuListener = palette = prefs = {};
        scroll.reset();
        sheet.reset();
        content.reset();
        RemoveAllViews();
    }
    bool Back() {
        if (sheet) { RemoveView(sheet); sheet.reset(); }
        else if (sample >= 0) go(group);
        else if (group >= 0) go(-1);
        else return false;
        return true;
    }
};
}
