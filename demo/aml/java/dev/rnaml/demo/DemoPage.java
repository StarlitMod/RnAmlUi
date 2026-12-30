package dev.rnaml.demo;

import android.app.Activity;
import android.os.Build;
import android.text.Editable;
import android.text.TextWatcher;
import android.widget.*;
import dev.rnaml.ui.Controls;
import dev.rnaml.ui.Panel;
import dev.rnaml.ui.Ui;

import java.util.Locale;

public final class DemoPage implements Ui.Page {
    private int step = 1, level = 60;
    private boolean enabled = true, notify = false;
    private String name = "";

    // 通用演示允许所有前台窗口。实际插件应在此限定要显示的 Activity。
    @Override public boolean accepts(Activity activity) { return true; }
    @Override public String title() { return "Rn UI"; }
    @Override public String[] tabs() { return new String[]{"组件","外观","运行信息"}; }
    @Override public void build(Panel panel, int tab) {
        Controls c = panel.controls();
        if (tab == 1) { panel.appearance(); return; }
        if (tab == 2) {
            Ui ui = panel.runtime;
            c.section("当前环境");
            c.row("Android", Build.VERSION.RELEASE + " / API " + Build.VERSION.SDK_INT);
            c.row("架构",ui.abi);
            c.row("加载器",ui.loaderName);
            c.row("内嵌 DEX",ui.dexBytes + " B");
            c.row("加载耗时",String.format(Locale.ROOT,"%.2f ms",ui.loadMicros/1000.0));
            c.row("父加载器",Ui.class.getClassLoader().getParent().getClass().getSimpleName());
            c.action("重新挂载面板",false,ui::remount);
            return;
        }
        c.section("原生回调");
        TextView count = c.row("C++ 计数",String.valueOf(Ui.event(0,0)));
        Button plus = c.action("增加 " + step,true,() -> {
            int n = Ui.event(1,step);
            count.setText(String.valueOf(n));
            if (notify) panel.message((name.isEmpty() ? "当前计数" : name) + "：" + n);
        });
        plus.setEnabled(enabled);
        c.toggle("允许计数",enabled,on -> { enabled = on; plus.setEnabled(on); });
        c.section("每次增加");
        c.radio(new String[]{"1 次","5 次"},step == 1 ? 0 : 1,i -> {
            step = i == 0 ? 1 : 5;
            plus.setText("增加 " + step);
        });
        c.check("显示计数提示",notify,on -> notify = on);
        EditText input = c.input("提示名称",name);
        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s,int start,int count,int after) {}
            @Override public void onTextChanged(CharSequence s,int start,int before,int count) { name = s.toString(); }
            @Override public void afterTextChanged(Editable s) {}
        });
        c.action("清零",false,() -> panel.confirm("将计数清零？","清零",() -> count.setText(String.valueOf(Ui.event(2,0)))));
        c.section("进度联动");
        ProgressBar progress = c.progress(100,level);
        c.slider("进度",0,100,level,"%",n -> { level = n; progress.setProgress(n); },n -> {});
    }
}
