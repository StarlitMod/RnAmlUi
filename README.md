# RnAmlUi

Android AML 插件 UI 库和可交互的组件目录。每个插件按进程位数分发一个 SO，里面包含页面、组件、资源和 JNI 回调。宿主可以没有 DEX，也可以有自己的 Material、AndroidX 和 Kotlin。目标最低 Android 5.0（API 21）；目前官方组件版实测为 Android 16 ARM64。

## 宿主没有 DEX，谁来加载界面？

- **零 DEX 测试应用**：清单使用系统 `android.app.NativeActivity` 和 `android:hasCode="false"`。系统加载 `libUiHost.so`，调用 `ANativeActivity_onCreate`。这一路没有 AML。
- **实际 AML 插件**：宿主已有的 AML 加载 `mods` 中的插件 SO，进入 `ON_MOD_LOAD`。插件从 AML 获取 JNI 环境和应用上下文。在 GTASA 2.10 ARM64 的主菜单已验证可以打开并关闭目录。

两条路径都调用 `rnui::install`。官方版的 DEX 和资源表随 SO 一起交付，运行时写入应用私有代码缓存，由独立的 `DexClassLoader` 和 `MaterialContext` 读取。宿主无需合并插件的类或资源。

## 先试目录

独立测试应用启动后直接进入目录。点组件缩略图查看用途，再点示例实际操作。右上角调色板切换明暗、强调色、字号与形状。可试「按钮 → 填充按钮」的图标和禁用状态、「滑动条 → 范围滑动条」的双滑块、「输入框 → 描边与字数限制」的计数与错误提示。浮动按钮的添加次数由 C++ 回传。

目录有 16 类、42 个示例，保留手绘缩略图。示例使用 Google Material Components for Android 1.13.0 的 View 控件，列表等组合示例也使用框架布局和 AndroidX。目录不等于所有公开属性的测试清单。开发者直接使用上游控件 API，编译时自动迁移包名。

使用 AML 时，从 `build/RnAmlUi-demo.zip` 选 **宿主进程** 对应的文件，按加载器的命名和目录要求安装。启动后点浮动入口。64 位手机也可能运行 32 位应用。

| 进程 | 文件 |
| --- | --- |
| arm64-v8a | `mods/libRnUiDemo64.so` |
| armeabi-v7a | `mods/libRnUiDemo32.so` |

## 构建

准备 Python 3.9+、JDK 17 或 21、Gradle 8.8（在 PATH 或用 `GRADLE_BIN` 指向可执行文件）。设置 `ANDROID_HOME`，安装 Platform 35、Build Tools 35.0.0、NDK 25.2.9519653 和 CMake 3.22.1。首次构建官方版需要 Google Maven、Maven Central 或完整缓存。

```sh
python tools/build.py
```

- `build/RnAmlUi-sdk.zip`：开发 SDK，含生产 JAR、独立资源工程、CMake、工具、说明和许可。`build/sdk/` 是解压结果，Demo 直接使用它。
- `build/RnAmlUi-demo.zip`：双架构插件、实际依赖与改名清单、许可和修改说明。
- `build/catalog.apk`：仅用于嵌入 SO 的中间包，不能作为应用安装。`build/catalog.dependencies.txt` 列出本次解析的 Maven 坐标和实际映射。

`--sdk-only` 只导出 SDK。`--check21` 需要额外安装 Platform 21，用 5.0 的 android.jar 复编基础层（不含高版本分支、Material 和 Demo）。`--host-libs` 同时构建两个独立验证应用所需的库，APK 打包命令见 [验证与排错](docs/验证与排错.md)。

## 接入已有插件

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
