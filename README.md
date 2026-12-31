# RnAmlUi

Android AML 插件 UI 库和可交互的组件目录。每个插件按进程位数分发一个 SO，里面包含页面、组件、资源和 JNI 回调。宿主可以没有 DEX，也可以有自己的 Material、AndroidX 和 Kotlin。目标最低 Android 5.0（API 21）；目前官方组件版实测为 Android 16 ARM64。

## 宿主没有 DEX，谁来加载界面？

- **零 DEX 测试应用**：清单使用系统 `android.app.NativeActivity` 和 `android:hasCode="false"`。系统加载 `libUiHost.so`，调用 `ANativeActivity_onCreate`。这一路没有 AML。
- **实际 AML 插件**：宿主已有的 AML 加载 `mods` 中的插件 SO，进入 `ON_MOD_LOAD`。插件从 AML 获取 JNI 环境和应用上下文。在 GTASA 2.10 ARM64 的主菜单已验证可以打开并关闭目录。

两条路径都调用 `rnui::install`。官方版的 DEX 和资源表随 SO 一起交付，运行时写入应用私有代码缓存，由独立的 `DexClassLoader` 和 `MaterialContext` 读取。宿主无需合并插件的类或资源。

## 先试目录

独立测试应用启动后直接进入目录。点组件缩略图查看用途，再点示例实际操作。右上角调色板切换明暗、强调色、字号与形状。可试「按钮 → 填充按钮」的图标和禁用状态、「滑动条 → 范围滑动条」的双滑块、「输入框 → 描边与字数限制」的计数与错误提示。浮动按钮的添加次数由 C++ 回传。

目录有 16 类、42 个示例，保留手绘缩略图。示例使用 Google Material Components for Android 1.13.0 的 View 控件，列表等组合示例也使用框架布局和 AndroidX。目录不等于所有公开属性的测试清单。开发者直接使用上游控件 API，编译时自动迁移包名。

两份目录各有自己的 AML 入口。原版 `demo/aml` 用 Java 组装页面；`demo/cpp-catalog` 用 C++ 组装控件、绘制缩略图、导航并处理事件。两者共用示例文案、加号图标和 SDK。C++ 版不编译原版的 Java 页面，仍由插件内的 Java 桥调用 Android 和 Material 控件。

| 实现 | 构建命令 | `build/` 下的压缩包 | ARM64 / ARM32 |
| --- | --- | --- | --- |
| Java 目录 | `python tools/build.py` | `RnAmlUi-demo.zip` | `libRnUiDemo64.so` / `libRnUiDemo32.so` |
| C++ 目录 | `python tools/build.py --cpp-catalog` | `RnAmlUi-cpp-catalog.zip` | `libRnCatalog64.so` / `libRnCatalog32.so` |

从压缩包的 `mods/` 选 **宿主进程** 对应的文件，按加载器的命名和目录要求安装。64 位手机也可能运行 32 位应用。启动后点浮动入口。首次对照建议分别加载，两个入口的初始位置可能重叠。

**直接在手机上对照两版**：运行 `python tools/build.py --cpp-catalog --cpp-host`，安装 `build/cpp-catalog-debug.apk`。首次启动直接打开 C++ 目录，不需要 AML。Java 版用 `python tools/build.py --host-libs` 和 `python samples/hosts/empty/build.py` 生成 `build/empty-debug.apk`。两者包名不同，可以并装。不要安装 `build/cpp-catalog.apk`，它只是嵌入 SO 的组件包。

## 构建

准备 Python 3.9+、JDK 17 或 21、Gradle 8.8（在 PATH 或用 `GRADLE_BIN` 指向可执行文件）。设置 `ANDROID_HOME`，安装 Platform 35、Build Tools 35.0.0、NDK 25.2.9519653 和 CMake 3.22.1。首次构建官方版需要 Google Maven、Maven Central 或完整缓存。

```sh
python tools/build.py
```

- `build/RnAmlUi-sdk.zip`：开发 SDK，含生产 JAR、独立资源工程、CMake、工具、说明和许可。`build/sdk/` 是解压结果，Demo 直接使用它。
- `build/RnAmlUi-demo.zip`：双架构插件、实际依赖与改名清单、许可和修改说明。
- `build/catalog.apk`：仅用于嵌入 SO 的中间包，不能作为应用安装。`build/catalog.dependencies.txt` 列出本次解析的 Maven 坐标和实际映射。

`--sdk-only` 只导出 SDK。`--check21` 需要额外安装 Platform 21，用 5.0 的 android.jar 复编基础层（不含高版本分支、Material 和 Demo）。`--host-libs` 同时构建两个独立验证应用所需的库，APK 打包命令见 [验证与排错](docs/验证与排错.md)。

## 只写 C++ 的 AML 面板

在仓库根目录运行 `python tools/build.py --cpp-demo`。`build/RnAmlUi-cpp-demo.zip` 内的 `libRnPanel64.so` 和 `libRnPanel32.so` 按进程位数选一个。首次挂载自动展开，拖动标题移动，收起后点浮动入口重开。「混音」页有两份独立的音量控件，关闭某一路时只禁用该路滑杆。「预设」页可输入名称、添加复选项和清空列表；「外观」页可点按自绘色块、选字号和打分。示例只操作自身状态，不修改游戏音频。

已有 AML 插件解压 SDK 至 `vendor/RnAmlUi`，选一个唯一的入口全名，由工具生成页面：

```sh
python vendor/RnAmlUi/tools/material.py --cpp com.example.myplugin.SettingsPage build/panel.apk
```

```cmake
include("${CMAKE_CURRENT_SOURCE_DIR}/vendor/RnAmlUi/cmake/RnAmlUi.cmake")
rn_aml_ui(MyPlugin CPP_PANEL ENTRY com.example.myplugin.SettingsPage MATERIAL_APK build/panel.apk)
```

`MyPlugin` 需要能包含 `<mod/amlmod.h>`。在已有 `MYMOD` 的插件中加入以下代码；如果已有加载和卸载函数，合并函数体：

```cpp
#include "RnAmlPanel.h"
namespace UI = rnui;

ON_MOD_LOAD() {
    static bool enabled = true;
    static int volume = 80;
    auto panel = UI::CreatePanel("提示音设置");
    panel.AddSwitch("开启提示音", enabled, [](bool on) { enabled = on; });
    panel.AddSlider("音量", 0, 100, volume, [](int n) { volume = n; });
    panel.AddButton("查看设置", [] {
        if (enabled) aml->ShowToast(false, "音量 %d%%", volume);
        else aml->ShowToast(false, "提示音已关闭");
    });
    panel.AddResetButton("恢复默认");
    if (!panel.Show() && aml) aml->ShowToast(false, "面板未打开");
}
ON_MOD_UNLOAD() { UI::Dispose(); }
```

完整示例见 `demo/cpp/Plugin.cpp`。面板声明和事件写在 C++，SDK 内部仍使用独立的官方 Material View 和 JNI。仅改控件文字、范围或业务逻辑时只需重编 SO。每个 SO 同时支持一个面板，回调在 Android 主线程执行，按值捕获需要保留的数据。详见 [接入与原理](docs/接入与原理.md)。

### 继承、组合与联动

同一面板可以混用上面的便捷方法和下面的对象接口。`Add<T>` 返回实际派生对象，修改属性会同步到对应的 Android 控件。

```cpp
class CounterButton : public UI::Button {
    int count = 0;
public:
    CounterButton() : Button("添加") {}
    void OnClick() override { SetText("已添加 " + std::to_string(++count)); }
};

// 在 ON_MOD_LOAD 中，panel.Show() 之前：
auto column = panel.Add<UI::Column>();
auto button = column->Add<CounterButton>();
column->Add<UI::Switch>("允许添加", true)->SetOnCheckedChangeListener(
    [button](bool on) { button->SetEnabled(on); });
```

还可以继承 `UI::JavaView` 包装已有 Android 控件，或继承 `UI::View` 处理绘制和触摸。`demo/cpp/Plugin.cpp` 的 `Rating` 用接口代理监听系统评分控件，`AddPreset` 直接调用 Gson。编译这份完整示例时，给上面的 `material.py --cpp` 命令追加 `--dependency com.google.code.gson:gson:2.10.1 --relocate com.google.gson`。使用仓库 `--cpp-demo` 命令会自动传入。升级自旧版 C++ 面板时应重新生成 `panel.apk`。

## 自定义 Java 页面

解压 SDK 至 `vendor/RnAmlUi`。入口是实现 `Ui.Page` 的公开 Java 类，使用插件独有的包名，将页面代码放在同包或子包下。构建官方组件时，先在插件工程运行：

```sh
python vendor/RnAmlUi/tools/material.py java com.example.myplugin.SettingsPage build/settings.apk --res res
```

没有自定义资源时省略 `--res res`。有目标宿主包时追加 `--host host.apk`，遇到同名类会停止。页面或资源变动后先重跑此命令，再构建各 ABI。

```cmake
include("${CMAKE_CURRENT_SOURCE_DIR}/vendor/RnAmlUi/cmake/RnAmlUi.cmake")
rn_aml_ui(MyPlugin ENTRY com.example.myplugin.SettingsPage MATERIAL_APK build/settings.apk)
```

只需要手绘面板时，将 `MATERIAL_APK build/settings.apk` 改成 `SOURCE_DIR java`，跳过 `material.py`。轻量版单 DEX 不提供官方控件和插件资源表。两条路线共用 `rnui::install`、`attach`、`show`、`hide` 和 `dispose`。

详见 [接入与原理](docs/接入与原理.md)。本仓库的 `demo/aml` 是完整示例，`samples/hosts` 只用于测试。手绘目录保留在同仓标签 `v0.2.0-handdrawn`。

## 隔离与许可

插件使用独立类加载器和资源表，不改宿主 ClassLoader 或主题。类名比对只覆盖提供的 APK；宿主和插件仍共享进程、窗口及部分系统缓存。请在目标宿主验证生命周期、输入法和需要 Activity 支持的功能。`dispose` 不表示可以立即卸载 SO。

当前官方组件版的 56 项 Maven 依赖按 POM（含继承的父 POM）核对为 Apache 2.0。再分发请保留 `third_party/Apache-2.0.txt`、`third_party/NOTICE.txt`、实际清单及适用的上游声明。示例另附 AML 公开头文件的 MIT 许可。第三方许可不替本库自有代码授权。
