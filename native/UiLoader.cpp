#include "RnAmlUi.h"
#include "UiPayload.h"
#include <android/log.h>
#include <chrono>
#include <cerrno>
#include <cstdio>
#include <mutex>
#include <string>
#include <sys/stat.h>
#include <unistd.h>

namespace rnui {
namespace {
using Clock = std::chrono::steady_clock;
std::mutex gate;
jclass bridge = nullptr;
jmethodID post = nullptr;
jlong loadMicros = 0;
#if defined(__aarch64__)
constexpr char abi[] = "arm64-v8a";
#elif defined(__arm__)
constexpr char abi[] = "armeabi-v7a";
#elif defined(__x86_64__)
constexpr char abi[] = "x86_64";
#else
#error Unsupported ABI
#endif

// 资源包和旧版 ART 使用应用私有路径。只读标记在写入前设置，写完再原子发布。
bool publish(const std::string& dir, const std::string& path) {
    if (mkdir(dir.c_str(), 0700) && errno != EEXIST) return false;
    std::string tmp = dir + "/ui-XXXXXX";
    const int fd = mkstemp(tmp.data());
    if (fd < 0) return false;
    if (fchmod(fd, 0400) != 0) {
        close(fd);
        unlink(tmp.c_str());
        return false;
    }
    size_t done = 0;
    while (done < sizeof(kUiDex)) {
        const ssize_t n = write(fd, kUiDex + done, sizeof(kUiDex) - done);
        if (n < 0 && errno == EINTR) continue;
        if (n <= 0) break;
        done += n;
    }
    const bool ready = done == sizeof(kUiDex);
    if (close(fd) == 0 && ready && rename(tmp.c_str(), path.c_str()) == 0) return true;
    unlink(tmp.c_str());
    return false;
}

jobject fromFile(JNIEnv* e, jobject context, jobject parent, std::string& dex) {
    auto ctx = e->FindClass("android/content/Context");
    auto get = ctx ? e->GetMethodID(ctx, "getCodeCacheDir", "()Ljava/io/File;") : nullptr;
    if (!get) return nullptr;
    auto cache = e->CallObjectMethod(context, get);
    if (e->ExceptionCheck() || !cache) return nullptr;
    auto file = e->FindClass("java/io/File");
    auto absolute = file ? e->GetMethodID(file, "getAbsolutePath", "()Ljava/lang/String;") : nullptr;
    if (!absolute) return nullptr;
    auto path = static_cast<jstring>(e->CallObjectMethod(cache, absolute));
    if (e->ExceptionCheck() || !path) return nullptr;
    auto chars = e->GetStringUTFChars(path, nullptr);
    if (!chars) return nullptr;
    const auto dir = std::string(chars) + "/rnui-" + kEntry;
    e->ReleaseStringUTFChars(path, chars);
#ifdef RN_MATERIAL_PAYLOAD
    dex = dir + kPackage;
#else
    dex = dir + "/ui.dex";
#endif
    if (!publish(dir, dex)) return nullptr;
    const auto optimized = dir + "/opt";
    if (mkdir(optimized.c_str(), 0700) && errno != EEXIST) return nullptr;
    auto cls = e->FindClass("dalvik/system/DexClassLoader");
    auto ctor = cls ? e->GetMethodID(cls, "<init>", "(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/ClassLoader;)V") : nullptr;
    if (!ctor) return nullptr;
    auto src = e->NewStringUTF(dex.c_str());
    auto opt = src ? e->NewStringUTF(optimized.c_str()) : nullptr;
    return opt ? e->NewObject(cls, ctor, src, opt, nullptr, parent) : nullptr;
}

jobject memory(JNIEnv* e, jobject parent) {
    auto cls = e->FindClass("dalvik/system/InMemoryDexClassLoader");
    auto ctor = cls ? e->GetMethodID(cls, "<init>", "(Ljava/nio/ByteBuffer;Ljava/lang/ClassLoader;)V") : nullptr;
    if (!ctor) return nullptr;
    // 只借用 SO 的常量区，SO 必须在整个 UI 生命周期内保持加载。
    auto buffer = e->NewDirectByteBuffer(const_cast<unsigned char*>(kUiDex), sizeof(kUiDex));
    return buffer ? e->NewObject(cls, ctor, buffer, parent) : nullptr;
}

bool bind(JNIEnv* e, jobject context, Event callback, detail::Prepare prepare, const char*& stage) {
    const auto start = Clock::now();
    stage = "平台类加载器";
    auto version = e->FindClass("android/os/Build$VERSION");
    auto field = version ? e->GetStaticFieldID(version, "SDK_INT", "I") : nullptr;
    if (!field) return false;
    int api = e->GetStaticIntField(version, field);
    if (api < 21) return false;
    auto type = e->FindClass("java/lang/Class");
    auto get = type ? e->GetMethodID(type, "getClassLoader", "()Ljava/lang/ClassLoader;") : nullptr;
    if (!get) return false;
    auto view = e->FindClass("android/view/View");
    if (!view) return false;
    auto parent = e->CallObjectMethod(view, get);
    if (e->ExceptionCheck() || !parent) return false;
    std::string path;
#ifdef RN_MATERIAL_PAYLOAD
    stage = "Material 资源包";
    auto loader = fromFile(e, context, parent, path);
#else
    constexpr char kBridge[] = "dev.rnaml.ui.Ui";
    stage = api >= 26 ? "内存 DEX" : "私有缓存 DEX";
    auto loader = api >= 26 ? memory(e, parent) : fromFile(e, context, parent, path);
#endif
    if (e->ExceptionCheck() || !loader) return false;
    stage = "加载 UI 桥";
    auto cl = e->FindClass("java/lang/ClassLoader");
    auto load = cl ? e->GetMethodID(cl, "loadClass", "(Ljava/lang/String;)Ljava/lang/Class;") : nullptr;
    if (!load) return false;
    auto name = e->NewStringUTF(kBridge);
    if (!name) return false;
    auto ui = static_cast<jclass>(e->CallObjectMethod(loader, load, name));
    if (e->ExceptionCheck() || !ui) return false;
    auto owner = e->CallObjectMethod(ui, get);
    if (e->ExceptionCheck() || !e->IsSameObject(loader, owner)) return false;
#ifdef RN_MATERIAL_PAYLOAD
    auto resource = e->GetStaticFieldID(ui, "resourceFile", "Ljava/lang/String;");
    auto apk = resource ? e->NewStringUTF(path.c_str()) : nullptr;
    if (!apk) return false;
    e->SetStaticObjectField(ui, resource, apk);
    if (e->ExceptionCheck()) return false;
#endif
    if (prepare) {
        stage = "传入 C++ 面板声明";
        auto entry = e->NewStringUTF(kEntry);
        if (!entry) return false;
        auto page = static_cast<jclass>(e->CallObjectMethod(loader, load, entry));
        if (e->ExceptionCheck() || !page || !prepare(e, page)) return false;
    }
    stage = "注册事件";
    JNINativeMethod methods[] = {{"event", "(II)I", reinterpret_cast<void*>(callback)}};
    if (e->RegisterNatives(ui, methods, 1) != JNI_OK) return false;
    post = e->GetStaticMethodID(ui, "post", "(ILandroid/content/Context;Ljava/lang/String;Ljava/lang/String;IJ)Z");
    if (!post) return false;
    bridge = static_cast<jclass>(e->NewGlobalRef(ui));
    loadMicros = std::chrono::duration_cast<std::chrono::microseconds>(Clock::now() - start).count();
    return bridge != nullptr;
}

enum Command { Install, Attach, Show, Hide, Dispose };
bool request(JNIEnv* e, Command cmd, jobject context = nullptr, Event callback = nullptr,
             detail::Prepare prepare = nullptr) {
    if (!e || e->ExceptionCheck()) return false;
    std::lock_guard<std::mutex> lock(gate);
    if (e->PushLocalFrame(32) != JNI_OK) {
        e->ExceptionClear();
        return false;
    }
    const char* stage = "未安装";
    bool ok = false;
    const bool first = !bridge;
    if (bridge ? !prepare : (cmd == Install && bind(e, context, callback, prepare, stage))) {
        stage = "提交主线程";
        auto entry = e->NewStringUTF(kEntry);
        auto arch = entry ? e->NewStringUTF(abi) : nullptr;
        if (arch) ok = e->CallStaticBooleanMethod(bridge, post, static_cast<jint>(cmd), context,
            entry, arch, static_cast<jint>(sizeof(kUiDex)), loadMicros);
    } else if (cmd == Dispose) ok = true;
    if (e->ExceptionCheck()) {
        e->ExceptionDescribe();
        e->ExceptionClear();
        ok = false;
    }
    if (!ok) __android_log_print(ANDROID_LOG_ERROR, "RnAmlUi", "%s: %s失败", kEntry, stage);
    if (bridge && ((cmd == Dispose && ok) || (first && !ok))) {
        e->DeleteGlobalRef(bridge);
        bridge = nullptr;
        post = nullptr;
    }
    e->PopLocalFrame(nullptr);
    return ok;
}
}

bool detail::installPanel(JNIEnv* e, jobject context, Event fn, Prepare prepare) {
    return context && fn && prepare && request(e, Install, context, fn, prepare);
}
bool detail::isCurrent(JNIEnv* e, jclass sender) {
    std::lock_guard<std::mutex> lock(gate);
    return bridge && e->IsSameObject(bridge, sender);
}
bool install(JNIEnv* e, jobject context, Event fn) { return context && fn && request(e, Install, context, fn); }
bool attach(JNIEnv* e, jobject activity) { return activity && request(e, Attach, activity); }
bool show(JNIEnv* e) { return request(e, Show); }
bool hide(JNIEnv* e) { return request(e, Hide); }
bool dispose(JNIEnv* e) { return request(e, Dispose); }
}
