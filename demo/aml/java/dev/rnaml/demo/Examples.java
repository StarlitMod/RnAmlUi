package dev.rnaml.demo;

import android.app.AlertDialog;
import android.content.res.ColorStateList;
import android.text.Editable;
import android.text.InputFilter;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import dev.rnaml.ui.Controls;
import dev.rnaml.ui.Palette;
import dev.rnaml.ui.Ui;

final class Examples {
    static void build(Catalog app, LinearLayout body, Catalog.Item item, int index) {
        Palette p = app.p;
        Catalog.State state = app.state;
        Controls c = new Controls(body,p);
        boolean second = index == 1;
        switch (item) {
            case BUTTON: {
                Button b = c.action("收藏",index==0,() -> {});
                b.getLayoutParams().width = -2;
                b.setPadding(p.dp(28),p.dp(10),p.dp(28),p.dp(10));
                if (index==2) b.setBackground(app.border(p.surface,28));
                if (index==3) b.setBackgroundColor(0);
                b.setText(state.saved ? "取消收藏" : "收藏");
                b.setOnClickListener(v -> { state.saved=!state.saved; b.setText(state.saved ? "取消收藏" : "收藏"); });
                break;
            }
            case FAB: {
                TextView t = c.text("已添加 " + Ui.event(0,0) + " 项");
                t.setGravity(Gravity.CENTER);
                Button plus = c.action(second ? "＋  添加" : "＋",false,() -> t.setText("已添加 " + Ui.event(1,1) + " 项"));
                plus.setContentDescription("添加");
                plus.getLayoutParams().width = p.dp(second ? 124 : 56);
                plus.setMinHeight(p.dp(56));
                plus.setTextSize((second ? 16 : 24)*p.font);
                plus.setBackground(p.round(p.selected,16));
                break;
            }
            case CARD: {
                LinearLayout card = app.box(false);
                card.setPadding(p.dp(20),p.dp(20),p.dp(20),p.dp(20));
                card.setBackground(second ? app.border(p.surface,20) : p.round(p.container,20));
                card.addView(app.label("周末徒步",22,p.ink));
                TextView info = app.label("周六  09:30  湖滨公园",15,p.muted);
                info.setPadding(0,p.dp(8),0,p.dp(20));
                card.addView(info);
                TextView more = app.label("查看详情",15,p.primary);
                card.addView(more);
                app.click(card,() -> {
                    card.setSelected(!card.isSelected());
                    info.setText(card.isSelected() ? "周六  09:30  湖滨公园\n东门集合，沿湖步道全长 6 公里。" : "周六  09:30  湖滨公园");
                    more.setText(card.isSelected() ? "收起" : "查看详情");
                });
                c.add(card);
                break;
            }
            case CHECK: {
                String[] names = {"照片","视频","文档"};
                CheckBox[] options = new CheckBox[names.length];
                CheckBox all = second ? c.check("全选",false,v -> {}) : null;
                for(int i=0;i<options.length;i++) options[i]=c.check(names[i],i==0,checked -> {
                    if(all!=null) all.setChecked(options[0].isChecked() && options[1].isChecked() && options[2].isChecked());
                });
                if(all!=null) all.setOnClickListener(v -> {
                    boolean next=all.isChecked();
                    for(CheckBox box:options) box.setChecked(next);
                });
                break;
            }
            case SWITCH: {
                Switch master=c.toggle("接收通知",state.enabled,on -> state.enabled=on);
                if(second) {
                    Switch sound=c.toggle("提示音",true,on -> {});
                    sound.setEnabled(state.enabled);
                    master.setOnCheckedChangeListener((v,on) -> { state.enabled=on; sound.setEnabled(on); });
                }
                break;
            }
            case RADIO: {
                RadioGroup group=c.radio(new String[]{"步行","骑行","驾车"},state.choice,i -> state.choice=i);
                if(second) {
                    group.setOrientation(LinearLayout.HORIZONTAL);
                    for(int i=0;i<group.getChildCount();i++) group.getChildAt(i).setLayoutParams(new RadioGroup.LayoutParams(0,-2,1));
                }
                break;
            }
            case SLIDER:
                if(second) c.slider("档位",1,5,3,"",n -> {},n -> {});
                else c.slider("音量",0,100,state.level,"%",n -> state.level=n,n -> {});
                break;
            case PROGRESS:
                if(second) {
                    ProgressBar ring = new ProgressBar(p.context);
                    ring.setIndeterminateTintList(ColorStateList.valueOf(p.primary));
                    body.addView(ring,p.dp(52),p.dp(52));
                    c.toggle("播放动画",true,on -> ring.setVisibility(on ? View.VISIBLE : View.INVISIBLE));
                } else {
                    ProgressBar progress=c.progress(100,state.level);
                    c.slider("进度",0,100,state.level,"%",n -> { state.level=n; progress.setProgress(n); },n -> {});
                }
                break;
            case FIELD: {
                c.section("昵称");
                EditText field=c.input("输入昵称",state.text);
                TextView hint=c.text("");
                hint.setTextColor(p.muted);
                field.addTextChangedListener(new TextWatcher() {
                    @Override public void beforeTextChanged(CharSequence s,int start,int count,int after) {}
                    @Override public void onTextChanged(CharSequence s,int start,int before,int count) {}
                    @Override public void afterTextChanged(Editable s) {
                        state.text=s.toString();
                        hint.setText(second ? s.length()+" / 16" : s.length()==0 ? "" : "你好，"+s);
                    }
                });
                if(second) field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(16)});
                field.setText(state.text);
                field.setSelection(field.length());
                break;
            }
            case DIALOG: {
                TextView result=c.text(second ? "步行" : "草稿已保存");
                result.setGravity(Gravity.CENTER);
                c.action(second ? "选择出行方式" : "删除草稿",true,() -> {
                    AlertDialog.Builder dialog = new AlertDialog.Builder(p.context);
                    if(second) {
                        String[] modes={"步行","骑行","驾车"};
                        dialog.setTitle("出行方式").setItems(modes,(d,n) -> result.setText(modes[n]));
                    } else dialog.setTitle("删除草稿？").setMessage("删除后无法恢复。")
                            .setPositiveButton("删除",(d,n) -> result.setText("已删除草稿"));
                    app.present(dialog.setNegativeButton("取消",null).create());
                }).getLayoutParams().width=-2;
                break;
            }
            case CHIP: case TABS: {
                boolean tabs=item==Catalog.Item.TABS;
                String[] names=tabs ? (second ? new String[]{"推荐","关注","最近"} : new String[]{"推荐","关注"}) : new String[]{"旅行","摄影","美食"};
                LinearLayout line=app.box(true);
                c.add(line);
                TextView output=c.text("");
                output.setGravity(Gravity.CENTER);
                for(String title:names) {
                    TextView b=app.label(title,15,p.ink);
                    b.setGravity(Gravity.CENTER);
                    b.setMinimumHeight(p.dp(48));
                    LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);
                    lp.setMargins(p.dp(2),0,p.dp(2),0);
                    line.addView(b,lp);
                    b.setOnClickListener(v -> {
                        boolean next=!v.isSelected() || tabs || second;
                        StringBuilder selected=new StringBuilder();
                        for(int j=0;j<line.getChildCount();j++) {
                            TextView t=(TextView)line.getChildAt(j);
                            boolean on=t==v ? next : !tabs && !second && t.isSelected();
                            t.setSelected(on);
                            t.setTextColor(on ? p.primary : p.muted);
                            t.setBackground(tabs ? p.round(on ? p.selected : p.surface,4) : on ? p.round(p.selected,18) : app.border(p.surface,18));
                            if(on) selected.append(t.getText()).append("  ");
                        }
                        output.setText(tabs ? new String[]{"本周热门路线","关注的徒步小组","最近浏览的地点"}[line.indexOfChild(v)] : selected.length()==0 ? "全部" : selected.toString().trim());
                    });
                }
                line.getChildAt(0).performClick();
                break;
            }
            case LIST: {
                String[] cities={"杭州","成都","大理"}, places={"西湖","锦里","洱海"};
                for(int i=0;i<cities.length;i++) {
                    int n=i;
                    TextView row=app.label(cities[i]+(second ? "\n"+places[i] : ""),16,p.ink);
                    row.setPadding(p.dp(16),p.dp(16),p.dp(16),p.dp(16));
                    row.setBackground(p.round(p.container,12));
                    app.click(row,() -> {
                        row.setSelected(!row.isSelected());
                        row.setText(cities[n]+(second ? "\n"+places[n] : "")+(row.isSelected() ? "\n"+(second ? "周末出行，停留两天" : places[n]) : ""));
                    });
                    c.add(row);
                }
                break;
            }
            case MENU: {
                TextView t=c.text(second ? "相册" : "按时间");
                t.setGravity(Gravity.CENTER);
                Button b=c.action(second ? "更多操作" : "排序方式",false,() -> {});
                b.getLayoutParams().width=-2;
                b.setOnClickListener(v -> {
                    PopupMenu menu=new PopupMenu(p.context,v);
                    String[] values=second ? new String[]{"收藏","隐藏","归档"} : new String[]{"按时间","按名称","按大小"};
                    for(String value:values) menu.getMenu().add(value);
                    menu.setOnMenuItemClickListener(m -> { t.setText(m.getTitle()); return true; });
                    menu.show();
                });
                break;
            }
            case SNACK: {
                TextView itemName=c.text("周末计划");
                itemName.setGravity(Gravity.CENTER);
                TextView bar=app.label(second ? "已移除                 撤销" : "已保存",15,p.surface);
                bar.setBackground(p.round(p.ink,12));
                bar.setMinHeight(p.dp(52));
                bar.setPadding(p.dp(16),0,p.dp(16),0);
                Runnable hide=() -> bar.setVisibility(View.GONE);
                c.action(second ? "移除" : "保存",true,() -> {
                    if(second) itemName.setText("暂无计划");
                    bar.setVisibility(View.VISIBLE);
                    bar.removeCallbacks(hide);
                    bar.postDelayed(hide,4000);
                }).getLayoutParams().width=-2;
                c.add(bar).setVisibility(View.GONE);
                if(second) bar.setOnClickListener(v -> { itemName.setText("周末计划"); hide.run(); });
                break;
            }
            case TYPE:
                if(second) for(int sp:new int[]{32,28,22,18,16,14,12}) body.addView(app.label("山海之间   "+sp,sp,p.ink));
                else {
                    body.addView(app.label("山海之间",28,p.ink));
                    c.text("沿着海岸向北走，越过山脊，灯塔就在下一处转角。");
                    c.section("旅行笔记");
                }
                break;
        }
    }
}
