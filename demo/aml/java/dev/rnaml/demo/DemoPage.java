package dev.rnaml.demo;

import android.app.Activity;
import android.app.Dialog;
import dev.rnaml.ui.Panel;
import dev.rnaml.ui.Ui;

public final class DemoPage implements Ui.Page {
    final Catalog.State state = new Catalog.State();

    @Override public boolean accepts(Activity a) { return true; }
    @Override public String title() { return "Rn UI Catalog"; }
    @Override public String[] tabs() { return new String[0]; }
    @Override public void build(Panel panel, int tab) {}

    @Override public boolean startOpen(Activity a) {
        String name = a.getPackageName();
        return name.equals("dev.rnaml.host.material") || name.equals("dev.rnaml.host.empty");
    }

    // 独立窗口也能在由 NativeActivity 接管画面和输入的宿主中接收触摸。
    @Override public Dialog createWindow(Activity activity) {
        return new Catalog(activity, state, startOpen(activity));
    }
}
