cmake_minimum_required(VERSION 3.22)
project(RnCatalog LANGUAGES CXX)
set(CMAKE_CXX_VISIBILITY_PRESET hidden)
set(CMAKE_VISIBILITY_INLINES_HIDDEN ON)
option(RN_TEST_HOST "使用 NativeActivity 直接启动 C++ 目录" OFF)
if(RN_TEST_HOST)
    set(plugin UiHost)
elseif(ANDROID_ABI STREQUAL "arm64-v8a")
    set(plugin RnCatalog64)
elseif(ANDROID_ABI STREQUAL "armeabi-v7a")
    set(plugin RnCatalog32)
else()
    message(FATAL_ERROR "AML 示例只面向 ARM32/ARM64")
endif()

# 从共用字符串资源和组件目录生成当前架构的头文件。
find_package(Python3 3.9 REQUIRED COMPONENTS Interpreter)
set(strings "${CMAKE_CURRENT_BINARY_DIR}/CatalogStrings.h")
add_custom_command(OUTPUT "${strings}"
    COMMAND "${Python3_EXECUTABLE}" "${CMAKE_CURRENT_SOURCE_DIR}/strings.py" "${strings}"
    DEPENDS "${CMAKE_CURRENT_SOURCE_DIR}/strings.py"
            "${CMAKE_CURRENT_SOURCE_DIR}/../aml/res/values/strings.xml"
            "${CMAKE_CURRENT_SOURCE_DIR}/catalog.xml"
    VERBATIM)
add_library(${plugin} SHARED Plugin.cpp "${strings}")
target_include_directories(${plugin} PRIVATE "${CMAKE_CURRENT_BINARY_DIR}")
target_link_options(${plugin} PRIVATE -Wl,--strip-all)
if(RN_TEST_HOST)
    target_compile_definitions(${plugin} PRIVATE RNUI_NATIVE_HOST)
    target_link_options(${plugin} PRIVATE -Wl,--exclude-libs,ALL)
else()
    target_include_directories(${plugin} PRIVATE ../../third_party/aml)
    target_link_libraries(${plugin} PRIVATE dl)
    set(exports "${CMAKE_CURRENT_SOURCE_DIR}/../cpp/exports.map")
    target_link_options(${plugin} PRIVATE "-Wl,--version-script=${exports}")
    set_property(TARGET ${plugin} APPEND PROPERTY LINK_DEPENDS "${exports}")
endif()
include("${RN_UI_SDK}/cmake/RnAmlUi.cmake")
rn_aml_ui(${plugin} CPP_PANEL ENTRY dev.rnaml.cppcatalog.CatalogPage MATERIAL_APK "${RN_MATERIAL_APK}")
