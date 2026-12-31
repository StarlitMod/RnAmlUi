#pragma once
#include "Catalog.h"

namespace catalog {
constexpr auto clickListener = "android.view.View$OnClickListener";

inline void Catalog::buttons(int index) {
    if (index == 5) {
        auto groupView = widget("button.MaterialButtonToggleGroup",WrapContent);
        call(groupView,"setSingleSelection",{true});
        call(groupView,"setSelectionRequired",{true});
        auto theme = java::New("android.view.ContextThemeWrapper",{context(),resource("style","RnOutlined")});
        for (const auto& name : s::travel) {
            auto b = java::New("com.google.android.material.button.MaterialButton",{theme});
            call(b,"setText",{name});
            call(b,"setTextSize",{14*font});
            call(groupView,"addView",{b});
        }
        call(groupView,"check",{call(call(groupView,"getChildAt",{0}),"getId")});
        return;
    }
    const char* styles[] = {"","RnTonal","RnOutlined","RnText","RnRaised"};
    auto b = widget("button.MaterialButton",WrapContent,index ? resource("style",styles[index]) : 0);
    call(b,"setText",{saved ? s::unfavorite : s::favorite});
    call(b,"setCornerRadius",{radius(24)});
    call(b,"setTextSize",{14*font});
    call(b,"setOnClickListener",{listen(clickListener,[this,b](const string&,const Objects&) {
        saved = !saved;
        call(b,"setText",{saved ? s::unfavorite : s::favorite});
        return Object{};
    })});
    toggle(s::enabled,true)->SetOnCheckedChangeListener([b](bool on) { call(b,"setEnabled",{on}); });
    toggle(s::with_icon,false)->SetOnCheckedChangeListener([b](bool on) {
        int icon = on ? checked(java::Static("android.R$drawable","#btn_star_big_on")).Int() : 0;
        call(b,"setIconResource",{icon});
    });
}

inline void Catalog::checks(int index) {
    if (index == 2) {
        auto box = content->Add<CheckBox>(s::terms);
        box->SetTextSize(std::lround(16*font));
        auto v = box->AndroidView();
        call(v,"setErrorAccessibilityLabel",{s::required});
        call(v,"setErrorShown",{true});
        auto note = output(s::required);
        box->SetOnCheckedChangeListener([v,note](bool ok) {
            call(v,"setErrorShown",{!ok});
            note->SetVisible(!ok);
        });
        return;
    }
    auto all = index == 1 ? widget("checkbox.MaterialCheckBox") : Object{};
    std::vector<std::shared_ptr<CheckBox>> boxes;
    for (const auto& name : s::media) {
        boxes.push_back(content->Add<CheckBox>(name,boxes.empty()));
        boxes.back()->SetTextSize(std::lround(16*font));
    }
    if (!index) return;
    call(all,"setText",{s::all});
    call(all,"setTextSize",{16*font});
    call(all,"setCheckedState",{2});
    call(all,"setOnClickListener",{listen(clickListener,[all,boxes](const string&,const Objects&) {
        bool on = call(all,"isChecked").Bool();
        for (auto& box : boxes) box->SetChecked(on);
        return Object{};
    })});
    std::vector<std::weak_ptr<CheckBox>> refs(boxes.begin(),boxes.end());
    for (auto& box : boxes) box->SetOnCheckedChangeListener([all,refs](bool) {
        size_t checkedCount = 0;
        for (const auto& ref : refs) if (auto v = ref.lock(); v && v->IsChecked()) ++checkedCount;
        call(all,"setCheckedState",{checkedCount == 0 ? 0 : checkedCount == refs.size() ? 1 : 2});
    });
}

inline void Catalog::sliders(bool progress, int index) {
    if (index == 2 && progress) {
        auto ring = widget("progressindicator.CircularProgressIndicator",WrapContent);
        call(ring,"setIndeterminate",{true});
        toggle(s::animate,true)->SetOnCheckedChangeListener([ring](bool on) { call(ring,"setVisibility",{on ? 0 : 4}); });
        return;
    }
    if (index == 2) {
        auto result = output(format(s::range,20,75));
        auto slider = widget("slider.RangeSlider");
        call(slider,"setValueTo",{100.f});
        call(slider,"setStepSize",{5.f});
        auto values = java::New("java.util.ArrayList");
        call(values,"add",{20.f});
        call(values,"add",{75.f});
        call(slider,"setValues",{values});
        call(slider,"addOnChangeListener",{listen("com.google.android.material.slider.RangeSlider$OnChangeListener",
            [result](const string&,const Objects& args) {
                auto values = call(args[0],"getValues");
                result->SetText(format(s::range,call(values,"get",{0}).Int(),call(values,"get",{1}).Int()));
                return Object{};
            })});
        return;
    }
    bool steps = !progress && index == 1;
    auto text = progress ? s::percentage : steps ? s::level : s::volume;
    auto result = output(format(text,steps ? 3 : level));
    Object indicator;
    if (progress) {
        indicator = index ? widget("progressindicator.CircularProgressIndicator",WrapContent)
                          : widget("progressindicator.LinearProgressIndicator");
        call(indicator,"setProgressCompat",{level,false});
    }
    auto slider = widget("slider.Slider");
    call(slider,"setValueTo",{steps ? 5.f : 100.f});
    if (steps) {
        call(slider,"setValueFrom",{1.f});
        call(slider,"setStepSize",{1.f});
    }
    call(slider,"setValue",{steps ? 3.f : float(level)});
    call(slider,"addOnChangeListener",{listen("com.google.android.material.slider.Slider$OnChangeListener",
        [this,result,indicator,steps,text](const string&,const Objects& args) {
            int n = checked(java::Static("java.lang.Math","round",{args[1]},{"float"})).Int();
            if (!steps) level = n;
            result->SetText(format(text,n));
            if (indicator.Valid()) call(indicator,"setProgressCompat",{n,true});
            return Object{};
        })});
}

inline void Catalog::field(int index) {
    auto layout = widget("textfield.TextInputLayout",Match,index ? resource("style","RnField") : 0);
    auto input = java::New("com.google.android.material.textfield.TextInputEditText",{call(layout,"getContext")});
    call(input,"setSingleLine");
    call(input,"setTextSize",{16*font});
    call(layout,"addView",{input,Match,WrapContent});
    call(layout,"setHint",{index == 2 ? s::password : index == 3 ? s::price : s::nickname});
    call(layout,"setEndIconMode",{index == 2 ? 1 : 2});
    float r = radius(8);
    call(layout,"setBoxCornerRadii",{r,r,r,r});
    if (index == 2) call(input,"setInputType",{0x81});
    if (index == 3) {
        call(input,"setInputType",{0x2002});
        call(layout,"setPrefixText",{s::currency});
        call(layout,"setSuffixText",{s::unit});
    }
    if (index > 1) return;
    if (index == 1) {
        call(layout,"setCounterEnabled",{true});
        call(layout,"setCounterMaxLength",{16});
    }
    call(input,"addTextChangedListener",{listen("android.text.TextWatcher",[this,index,layout](const string& method,const Objects& args) {
        if (method == "afterTextChanged") {
            nickname = args[0].String();
            if (index == 1) {
                bool overflow = call(args[0],"length").Int() > 16;
                call(layout,"setError",{overflow ? java::Arg(s::length_error) : java::Arg(nullptr)},{"java.lang.CharSequence"});
            }
        }
        return Object{};
    })});
    call(input,"setText",{nickname});
    call(input,"setSelection",{call(input,"length")});
}

inline void Catalog::dialogs(int index) {
    auto result = output(index ? s::travel[choice] : s::draft);
    auto button = action(index ? s::choose_mode : s::remove_draft);
    if (!index) {
        button->SetOnClickListener([result] {
            Dialog(s::confirm_delete,s::irreversible,s::delete_action,s::cancel,[result] { result->SetText(s::deleted); });
        });
        return;
    }
    // 每次打开只保留当前弹窗的代理，关闭页面时由按钮释放。
    button->SetOnClickListener([this,index,result,held=std::make_shared<Objects>()] {
        auto& callbacks = *held;
        callbacks.clear();
        auto ctx = context();
        Object dialog;
        if (index == 1) {
            auto builder = java::New("com.google.android.material.dialog.MaterialAlertDialogBuilder",{ctx});
            call(builder,"setTitle",{s::travel_mode});
            callbacks.push_back(checked(java::Proxy("android.content.DialogInterface$OnClickListener",
                [result](const string&,const Objects& args) {
                    result->SetText(s::travel.at(args[1].Int()));
                    return Object{};
                })));
            call(builder,"setItems",{resource("array","travel"),callbacks.back()});
            call(builder,"setNegativeButton",{s::cancel,nullptr},{"java.lang.CharSequence","android.content.DialogInterface$OnClickListener"});
            dialog = call(builder,"create");
        } else {
            dialog = checked(java::New("com.google.android.material.bottomsheet.BottomSheetDialog",{ctx}));
            auto box = java::New("android.widget.LinearLayout",{ctx});
            call(box,"setOrientation",{1});
            int pad = dp(20);
            call(box,"setPadding",{pad,pad,pad,pad});
            auto theme = java::New("android.view.ContextThemeWrapper",{ctx,resource("style","RnText")});
            for (const auto& name : s::travel) {
                auto b = java::New("com.google.android.material.button.MaterialButton",{theme});
                call(b,"setText",{name});
                callbacks.push_back(checked(java::Proxy(clickListener,[result,name,dialog](const string&,const Objects&) {
                    result->SetText(name);
                    call(dialog,"dismiss");
                    return Object{};
                })));
                call(b,"setOnClickListener",{callbacks.back()});
                call(box,"addView",{b,Match,WrapContent});
            }
            call(dialog,"setContentView",{box});
        }
        checked(java::Static(renderer,"present",{dialog}));
    });
}

inline void Catalog::examples(s::Group id, int index) {
    bool second = index == 1;
    switch (id) {
        case s::BUTTON: buttons(index); break;
        case s::FAB: {
            auto result = output(format(s::count_items,count));
            auto fab = widget(second ? "floatingactionbutton.ExtendedFloatingActionButton" :
                                       "floatingactionbutton.FloatingActionButton",WrapContent);
            call(fab,second ? "setText" : "setContentDescription",{s::add});
            call(fab,second ? "setIconResource" : "setImageResource",{resource("drawable","catalog_add")});
            if (second) {
                call(fab,"setTextSize",{0,std::stof(call(fab,"getTextSize").String())*font});
                call(fab,"setMinHeight",{std::max(dp(48),call(fab,"getMinHeight").Int())});
                call(fab,"setCornerRadius",{radius(24)});
            }
            call(fab,"setOnClickListener",{listen(clickListener,[this,result](const string&,const Objects&) {
                count = (count + 1) % 10000;
                result->SetText(format(s::count_items,count));
                return Object{};
            })});
            break;
        }
        case s::CARD: {
            auto card = content->Add<Card>();
            card->SetPadding(20);
            auto v = card->AndroidView();
            call(v,"setRadius",{float(radius(16))});
            call(v,"setStrokeWidth",{second ? dp(1) : 0});
            call(v,"setStrokeColor",{colors.outline});
            call(v,"setCardBackgroundColor",{second ? colors.surface : colors.container});
            label(*card,s::hike,22,colors.ink)->SetMargin(6);
            label(*card,s::meeting,16,colors.ink)->SetMargin(6);
            auto route = label(*card,s::route,16,colors.ink);
            route->SetMargin(6);
            route->SetVisible(false);
            auto link = label(*card,s::details,14,colors.primary);
            link->SetMargin(6);
            card->SetOnClickListener([route,link] {
                route->SetVisible(!route->IsVisible());
                link->SetText(route->IsVisible() ? s::collapse : s::details);
            });
            break;
        }
        case s::CHECK: checks(index); break;
        case s::SWITCH: {
            auto master = toggle(s::notifications,enabled);
            auto sound = second ? toggle(s::sound,true) : nullptr;
            if (sound) sound->SetEnabled(enabled);
            master->SetOnCheckedChangeListener([this,sound](bool on) {
                enabled = on;
                if (sound) sound->SetEnabled(on);
            });
            break;
        }
        case s::RADIO: {
            auto radio = content->Add<RadioGroup>(s::travel,choice);
            radio->SetTextSize(std::lround(16*font));
            if (second) {
                auto g = radio->AndroidView();
                call(g,"setOrientation",{0});
                for (int i=0;i<int(s::travel.size());++i) {
                    auto lp = java::New("android.widget.RadioGroup$LayoutParams",{0,WrapContent,1.f});
                    call(call(g,"getChildAt",{i}),"setLayoutParams",{lp});
                }
            }
            radio->SetOnValueChangeListener([this](int n) { choice = n; });
            break;
        }
        case s::SLIDER: case s::PROGRESS: sliders(id == s::PROGRESS,index); break;
        case s::FIELD: field(index); break;
        case s::DIALOG: dialogs(index); break;
        case s::CHIP: {
            auto g = widget("chip.ChipGroup");
            call(g,"setSingleSelection",{second});
            call(g,"setSelectionRequired",{second});
            for (const auto& name : s::topics) {
                auto chip = java::New("com.google.android.material.chip.Chip",{context()});
                call(chip,"setText",{name});
                call(chip,"setTextSize",{14*font});
                call(chip,"setCheckable",{true});
                call(chip,"setCheckedIconVisible",{true});
                call(chip,"setChipCornerRadius",{float(radius(16))});
                call(g,"addView",{chip});
            }
            auto result = output(s::topics[0]);
            call(g,"setOnCheckedStateChangeListener",{listen("com.google.android.material.chip.ChipGroup$OnCheckedStateChangeListener",
                [result](const string&,const Objects& args) {
                    string text;
                    int size = call(args[1],"size").Int();
                    for (int i=0;i<size;++i) {
                        auto chip = call(args[0],"findViewById",{call(args[1],"get",{i})});
                        if (i) text += "、";
                        text += call(chip,"getText").String();
                    }
                    result->SetText(text.empty() ? s::all_topics : text);
                    return Object{};
                })});
            call(g,"check",{call(call(g,"getChildAt",{0}),"getId")});
            break;
        }
        case s::TABS: {
            auto tabs = content->Add<Tabs>(Labels(s::tabs.begin(),s::tabs.begin()+2+index));
            call(tabs->AndroidView(),"setTabMode",{checked(java::Static("com.google.android.material.tabs.TabLayout","#MODE_FIXED"))});
            if (font != 1.f) tabs->SetTextSize(std::lround(14*font));
            auto result = output(s::content[0]);
            tabs->SetOnValueChangeListener([result](int n) { result->SetText(s::content.at(n)); });
            break;
        }
        case s::LIST: {
            for (size_t i=0;i<s::cities.size();++i) {
                auto title = s::cities[i]+(second ? "\n"+s::places[i] : "");
                auto extra = second ? s::stay : s::places[i];
                auto row = label(*content,title,16,colors.ink);
                row->SetPadding(16);
                row->SetMargin(6);
                clickable(row->AndroidView(),colors.container,12);
                row->SetOnClickListener([t=row.get(),title,extra] {
                    bool open = t->GetText() == title;
                    call(t->AndroidView(),"setSelected",{open});
                    t->SetText(open ? title+"\n"+extra : title);
                });
            }
            break;
        }
        case s::MENU: {
            auto names = second ? s::actions : s::sorts;
            auto result = output(second ? s::album : names[0]);
            auto b = action(second ? s::more_actions : s::sort_by);
            b->SetOnClickListener([this,anchor=b->AndroidView(),names,result] {
                popup(anchor,names,[names,result](int n) { result->SetText(names.at(n)); });
            });
            break;
        }
        case s::SNACK: {
            auto result = output(s::plan);
            auto b = action(second ? s::remove : s::save);
            auto undo = listen(clickListener,[result](const string&,const Objects&) {
                result->SetText(s::plan);
                return Object{};
            });
            b->SetOnClickListener([this,second,anchor=b->AndroidView(),result,undo] {
                auto snack = checked(java::Static("com.google.android.material.snackbar.Snackbar","make",
                    {context(),anchor,second ? s::removed : s::saved,0}));
                if (second) {
                    result->SetText(s::empty_plan);
                    call(snack,"setAction",{s::undo,undo});
                }
                call(snack,"show");
            });
            break;
        }
        case s::TYPE: {
            const char* styles[] = {"HeadlineMedium","TitleLarge","TitleMedium","BodyLarge","BodyMedium","LabelSmall"};
            for (int i=0;i<6;++i) {
                if (!second && i%2 == 0) continue;
                auto text = content->Add<TextView>(second || i==1 ? s::sea : i==3 ? s::paragraph : s::notes);
                text->SetMargin(6);
                auto style = checked(java::Static("com.google.android.material.R$style",string("#TextAppearance_Material3_")+styles[i]));
                auto t = text->AndroidView();
                call(t,"setTextAppearance",{context(),style});
                call(t,"setTextSize",{0,std::stof(call(t,"getTextSize").String())*font});
            }
            break;
        }
    }
}
}
