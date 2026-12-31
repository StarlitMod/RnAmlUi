# RnAmlUi

RnAmlUi 是面向 Android AML 插件的 UI 库。用 **C++17** 就能组合、继承控件，处理事件，调用插件自带的 Java 库。也可以直接用 **Java** 写页面。两种写法都能使用 Google Material Components for Android 1.13.0，按宿主进程架构分发一个 SO。

[接入与原理](docs/接入与原理.md) 讲怎么写插件、隔离依赖和处理窗口；[验证与排错](docs/验证与排错.md) 提供测试应用、复测步骤和实测范围。

## 先试 C++ 目录

在仓库根目录执行，工具版本见下节。只想体验目录，不需要安装游戏或 AML。

```sh
python tools/build.py --cpp-catalog --cpp-host
```

安装 **`build/cpp-catalog-debug.apk`**，首次启动直接进入目录。点缩略图查看用途和示例，右上角调色板可以切换明暗、强调色、字号和形状。试试「滑动条 → 范围滑动条」的双滑块，或「输入框 → 描边与字数限制」的字数提示。

两版目录各有 **16 类、42 个示例**，浏览方式参考 [Jetpack Compose Catalog](https://m3.material.io/blog/jetpack-compose-catalog)。当前渲染使用 Android View，不依赖 Compose，也没有 ImGui 或混合渲染选项。

| 想看什么 | 源码 | 页面和事件由谁处理 |
| --- | --- | --- |
| C++ 目录 | `demo/cpp-catalog/` | C++ 负责页面树、缩略图绘制指令、导航、主题和示例事件。SDK 的 Java 桥创建 Android 控件、处理窗口和转发事件 |
| Java 原版目录 | `demo/aml/` | Java 负责页面和多数交互；浮动按钮通过 `Ui.event` 读写 C++ 计数器 |
| C++ 声音预设 | `demo/cpp/Plugin.cpp` | 两份可复用的音量控件、动态增删预设、确认框、评分控件和 Gson 调用。只改示例自身状态 |

要和原版并装，再运行 `python tools/build.py --host-libs` 和 `python samples/hosts/empty/build.py`，安装 `build/empty-debug.apk`。两版共用部分文案、图标和 SDK，C++ 版不编译 `demo/aml/java`。两套测试应用包名不同，主题和状态也各自独立。

## 构建和交付

准备 Python 3.9+、JDK 17 或 21、Gradle 8.8。将 `java`、`javac`、`keytool` 加入 PATH；Gradle 可放入 PATH 或用 `GRADLE_BIN` 指向可执行文件。设置 `ANDROID_HOME`，安装 Android SDK Platform 35、Build Tools 35.0.0、NDK 25.2.9519653 和 CMake 3.22.1。首次构建 Material 组件包需要访问 Google Maven、Maven Central 或已有完整缓存。

| 仓库根目录命令 | `build/` 下的交付文件 | 用途 |
| --- | --- | --- |
| `python tools/build.py --sdk-only` | `RnAmlUi-sdk.zip` | 自己开发插件。解压后的 `build/sdk/` 也是仓库示例实际使用的 SDK |
| `python tools/build.py --cpp-catalog` | `RnAmlUi-cpp-catalog.zip` | C++ 目录，含 `libRnCatalog64.so` / `libRnCatalog32.so` |
| `python tools/build.py` | `RnAmlUi-demo.zip` | 默认构建 Java 目录，含 `libRnUiDemo64.so` / `libRnUiDemo32.so` |
| `python tools/build.py --cpp-demo` | `RnAmlUi-cpp-demo.zip` | C++ 声音预设，含 `libRnPanel64.so` / `libRnPanel32.so` |

- **安装 AML 插件**：从一个示例压缩包的 `mods/` 里选宿主进程对应的 SO，按目标加载器的命名和目录要求安装。64 位手机也能运行 32 位进程。两个目录默认显示浮动入口，声音预设首次挂载自动展开。两个目录同时加载时入口可能重叠。
- **构建测试应用**：`--cpp-host` 仅配合 `--cpp-catalog`，同时生成双 ARM 调试 APK。`--host-libs` 在构建 Java 目录插件的同时生成测试宿主库，应用需单独打包。
- **不要安装或单独分发** `catalog.apk`、`cpp-catalog.apk`、`panel.apk`。它们是嵌入 SO 的组件包。对应的 `*.dependencies.txt` 记录实际依赖及包名映射，示例 ZIP 中称为 `dependencies.txt`。
- 每次构建都会重新导出 SDK。不要并行运行写入同一 `build/sdk/` 的构建。可追加 `--check21`，用额外安装的 Platform 21 复编基础 Java 层。

## 在已有 AML 插件里写 C++ 面板

将 SDK 解压至插件工程的 `vendor/RnAmlUi/`，保留目录结构。以下命令在**插件工程根目录**执行。入口全名要和其他插件不同，`--cpp` 会生成这个类。

```sh
python vendor/RnAmlUi/tools/material.py --cpp com.example.myplugin.SettingsPage build/panel.apk
```

在现有 `add_library(MyPlugin SHARED ...)` 之后加入：

```cmake
include("${CMAKE_CURRENT_SOURCE_DIR}/vendor/RnAmlUi/cmake/RnAmlUi.cmake")
rn_aml_ui(MyPlugin CPP_PANEL ENTRY com.example.myplugin.SettingsPage MATERIAL_APK build/panel.apk)
```

确保目标能包含 `<mod/amlmod.h>`。下面是最小插件示例；已有 `MYMOD` 和加载、卸载函数时，保留原定义，只合并所需代码。

```cpp
#include <mod/amlmod.h>
#include "RnAmlPanel.h"

MYMOD(com.example.myplugin, MyPlugin, 1.0.0, Example)
namespace UI = rnui;

class CounterButton : public UI::Button {
    int count = 0;
public:
    CounterButton() : Button("添加") {}
    void OnClick() override { SetText("已添加 " + std::to_string(++count)); }
};

ON_MOD_LOAD() {
    auto panel = UI::CreatePanel("列表设置");
    auto column = panel.Add<UI::Column>();
    auto button = column->Add<CounterButton>();
    column->Add<UI::Switch>("允许添加", true)->SetOnCheckedChangeListener(
        [button](bool on) { button->SetEnabled(on); });
    if (!panel.Show() && aml) aml->ShowToast(false, "面板未打开");
}
ON_MOD_UNLOAD() { UI::Dispose(); }
```

`Add<T>` 返回实际派生对象。`Show()` 成功后运行时保留控件树，按钮和开关都可以在 `ON_MOD_LOAD` 返回后继续使用。不要在监听器中捕获局部变量的引用。每个 SO 同时只有一个活动面板。

简单设置可以直接用 `panel.AddSwitch`、`AddSlider`、`AddButton` 和 `AddResetButton`。未封装的 Android 控件用 `JavaView`；自绘和触摸用 `View::OnDraw`、`OnTouch`。详见 [接入与原理](docs/接入与原理.md) 中的控件树、Java 代理和 Gson 示例。

仅修改 C++ 逻辑时重编各 ABI 的 SO。更换 SDK、入口、依赖或资源时，先重新运行 `material.py`，再重编 SO。两种 ABI 能复用同一份组件包。

## 自己写 Java 页面

在 `java/` 下提供一个实现 `Ui.Page` 的公开类，带公开无参构造。入口包和子包放自己的页面。需要官方 Material 控件时，在插件根目录运行：

```sh
python vendor/RnAmlUi/tools/material.py java com.example.myplugin.SettingsPage build/settings.apk --res res
```

```cmake
include("${CMAKE_CURRENT_SOURCE_DIR}/vendor/RnAmlUi/cmake/RnAmlUi.cmake")
rn_aml_ui(MyPlugin ENTRY com.example.myplugin.SettingsPage MATERIAL_APK build/settings.apk)
```

没有自定义资源时省略 `--res res`。Java 页面通过 `rnui::install` 安装，在 `createWindow` 中用 `MaterialContext` 创建官方控件。只需要系统控件和轻量面板时，改用 `SOURCE_DIR java` 代替 `MATERIAL_APK build/settings.apk`，跳过 `material.py`。完整 Java 入口与 CMake 示例见 [接入与原理](docs/接入与原理.md)。

## 为什么宿主可以没有 DEX？

Android 的 `NativeActivity` 或宿主已有的 AML 负责加载 SO。SO 内置了页面所需的字节码；Material 版还包含独立资源表。C++ 的 `Panel::Show` 和 Java 页面的 `rnui::install` 共用加载器，但注册不同的回调。**零 DEX 指测试宿主没有自己的字节码**，应用仍使用 Android 运行时和 Activity。

Material 版在构建时迁移依赖包名，运行时使用独立类加载器、资源和主题。两种 `material.py` 命令都可以追加 `--host host.apk` 检查同名类。结果只覆盖参与比较的 APK，不覆盖后续加载的插件。插件仍共享进程、窗口和应用权限。注销是异步的，不能紧接着卸载 SO。

## 兼容性与许可

目标最低 Android 5.0（API 21）。C++ 和 Java 目录已在 Android 16 ARM64 真机上并装对照，实测了范围滑动条、输入框和主题切换。Java 目录另有 AML 主菜单实测记录，C++ 目录仍需在 AML 宿主中验证。详见 [验证与排错](docs/验证与排错.md)。

再分发请保留 `third_party/Apache-2.0.txt`、`third_party/NOTICE.txt`、实际依赖清单及适用的上游声明。AML 示例包另附公开接口头的 MIT 许可。新增依赖需单独核对许可。第三方许可不为 RnAmlUi 自有代码授权。
