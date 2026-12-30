# RnAmlUi

给 Android AML 插件用的轻量 UI 库。插件作者写 Java 页面和 C++ 回调，构建时把页面、控件和 JNI 桥一起放进自己的 SO。玩家按进程位数安装一个 SO，不用另装 UI 包或复制 DEX。

**目标为 Android 5.0（API 21）及以上。** 生产端只用 Android 公开 API 和系统自带 Java 类。文本、输入法、焦点、无障碍和滚动交给系统 View，图标、圆角、状态色和轨道用 Canvas / Drawable 实现 Material 3 风格。没有引入 Google Material、AndroidX、Kotlin、Compose 或宿主 `R`。这是面板组件库，不覆盖 Google 全套组件。

## 先试 Demo

已有 `RnAmlUi-demo.zip` 时，按 **宿主进程** 选一个文件，放入相应 AML 加载器的插件目录，再启动宿主。64 位手机也可能运行 32 位应用。Demo 使用仓库内 `third_party/aml` 的公开接口，接入前核对加载器版本和命名规则。

| 进程 | 压缩包内文件 |
| --- | --- |
| arm64-v8a | `mods/libRnUiDemo64.so` |
| armeabi-v7a | `mods/libRnUiDemo32.so` |

点圆形入口打开面板；拖动入口或标题移动位置，右上角收起。

- **组件**：点“增加 1”看 C++ 返回的计数，切换步长、禁用计数、输入提示名称、确认清零，拖动滑杆观察进度。
- **外观**：调明暗、强调色、入口直径、面板比例、文字大小和不透明度，重开后沿用上次设置。
- **运行信息**：查看系统版本、进程 ABI、DEX 大小、加载器和加载耗时；“重新挂载面板”用于体验窗口重建。

没有 AML 环境也可以用两个独立测试 APK。一个只有系统 `NativeActivity`、宿主自身零 DEX，另一个带真实的 Material 3 和与 SDK 同名的类。两者都用 Demo 的页面和回调，只有启动入口不同。见 [验证与排错](docs/验证与排错.md)。

## 从源码构建

准备 Python 3.9+、JDK 17 或 21（`java`、`javac`、`keytool` 在 PATH），设置 `ANDROID_HOME` 指向 Android SDK。仓库脚本使用 Android SDK Platform 35、Build Tools 35.0.0、NDK 25.2.9519653 和 CMake 3.22.1（含 Ninja）。生产库及 Demo 构建不用 Gradle。

在仓库根目录执行：

```sh
python tools/build.py
```

| 产物 | 给谁用 |
| --- | --- |
| `build/RnAmlUi-sdk.zip` | 插件开发者。解压即是 CMake 可引用的 SDK，附本 README 和两份接入文档 |
| `build/sdk/` | 本次导出的 SDK，构建 Demo 时直接用这个目录 |
| `build/RnAmlUi-demo.zip` | 测试者。包含双架构插件和 AML 许可 |

只导出生产库用 `python tools/build.py --sdk-only`。另装 Platform 21 后加 `--check21`，会用 Android 5.0 的 `android.jar` 复编基础 UI 和 Demo 页面。`--host-libs` 额外构建两个测试 APK 需要的原生库。旧系统的实际运行情况见验证记录。

## 接入已有插件

1. 把 SDK 解压到插件工程的 `vendor/RnAmlUi/`。不要把源码仓库根目录当成导出的 SDK。
2. 在已有的 Android `SHARED` 目标后调用下列函数，替换目标名、入口名和页面目录。页面源码用 Java 8，入口类实现 `Ui.Page`，有公开无参构造。

```cmake
include("${CMAKE_CURRENT_SOURCE_DIR}/vendor/RnAmlUi/cmake/RnAmlUi.cmake")
rn_aml_ui(MyPlugin ENTRY com.example.myplugin.SettingsPage SOURCE_DIR java)
```

3. 在加载器取得有效 `JNIEnv*` 和 `Application` 或前台 `Activity` 后调用 `rnui::install(env, context, onEvent)`。已拿到前台窗口可用 `rnui::attach(env, activity)`。只有 Application 时，等下一次符合条件的 Activity 恢复。
4. 按原插件方式编译和分发。不要把 SDK 的 JAR 加入宿主 APK，也不用修改宿主 ClassLoader 或主题。

**[完整可复制示例、控件 API 和加载原理](docs/接入与原理.md)** · **[构建测试宿主、实测范围和排错](docs/验证与排错.md)**

## 源码导航

| 目录 | 内容 |
| --- | --- |
| `ui/src/dev/rnaml/ui/` | `Ui.Page`、生命周期、面板、控件、主题与版本分支 |
| `native/` | `RnAmlUi.h` 对外接口和 `UiLoader.cpp` 加载实现 |
| `tools/`、`cmake/` | JAR、D8、单 DEX 嵌入和 SDK 导出 |
| `demo/aml/` | 真实 AML 入口、`Counter.h` 和 `DemoPage.java` |
| `samples/hosts/` | 测试专用 APK，依赖不会进入生产 JAR |
| `third_party/aml/` | Demo 使用的 AML 接口头、来源和 MIT 许可 |

插件与宿主共用同一 Android 进程。独立加载器解决类名和版本冲突，不提供进程隔离。库只加载随本插件构建的界面，不接受外部 DEX 文件或下载地址。`dispose` 用于移除界面，不能据此立即卸载 SO。
