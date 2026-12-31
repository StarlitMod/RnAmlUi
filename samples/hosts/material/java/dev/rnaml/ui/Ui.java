package dev.rnaml.ui;

// 与 SDK 入口故意同名，但没有任何 UI 桥方法。误用宿主加载器时面板将无法注册。
public final class Ui {
    public static String label() { return "打开组件目录"; }
}
