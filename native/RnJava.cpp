#include "RnJava.h"
#include <algorithm>
#include <cstdio>
#include <limits>
#include <mutex>
#include <stdexcept>
#include <unordered_map>
#ifdef __ANDROID__
#include <android/log.h>
#endif

#if defined(__GNUC__)
#pragma GCC visibility push(hidden)
#endif
namespace rnui::java {
namespace {
thread_local std::string lastError;
using Failure = std::runtime_error;
using Token = std::shared_ptr<std::atomic_bool>;
using Lifetimes = std::vector<std::weak_ptr<std::atomic_bool>>;

// 只分离由本次调用附加的线程，嵌套调用及 Java 回调沿用所在的线程。
struct Env {
    JavaVM* vm;
    JNIEnv* e = nullptr;
    bool attached = false;
    explicit Env(JavaVM* machine) : vm(machine) {
        auto status = vm->GetEnv(reinterpret_cast<void**>(&e), JNI_VERSION_1_6);
        if (status == JNI_EDETACHED) {
#ifdef __ANDROID__
            status = vm->AttachCurrentThread(&e, nullptr);
#else
            status = vm->AttachCurrentThread(reinterpret_cast<void**>(&e), nullptr);
#endif
            attached = status == JNI_OK;
        }
        if (status != JNI_OK) e = nullptr;
    }
    ~Env() { if (attached) vm->DetachCurrentThread(); }
    JNIEnv* get() const {
        if (!e) throw Failure("无法附加当前线程到 JavaVM");
        return e;
    }
};

jsize lengthOf(std::size_t n) {
    if (n > static_cast<std::size_t>((std::numeric_limits<jsize>::max)()))
        throw Failure("数组长度超出 JNI 范围");
    return static_cast<jsize>(n);
}

std::string utf8(JNIEnv*, jstring);
void check(JNIEnv* e) {
    if (!e->ExceptionCheck()) return;
    auto thrown = e->ExceptionOccurred();
    e->ExceptionClear();
    // 异常自身的 toString 也可能抛异常，不能再次递归解析。
    static thread_local bool describing = false;
    if (describing || !thrown) {
        if (thrown) e->DeleteLocalRef(thrown);
        throw Failure("Java 异常，无法读取详情");
    }
    describing = true;
    std::string text;
    if (e->PushLocalFrame(12) == JNI_OK) {
        try {
            auto cls = e->FindClass("java/lang/Throwable");
            check(e);
            auto id = e->GetMethodID(cls, "toString", "()Ljava/lang/String;");
            check(e);
            auto message = static_cast<jstring>(e->CallObjectMethod(thrown, id));
            check(e);
            if (message) text = utf8(e, message);
        } catch (...) {
            e->ExceptionClear();
        }
        e->PopLocalFrame(nullptr);
    } else e->ExceptionClear();
    e->DeleteLocalRef(thrown);
    describing = false;
    throw Failure(text.empty() ? "Java 异常，无法读取详情" : text);
}

template<class T> T require(JNIEnv* e, T value, const char* message) {
    check(e);
    if (!value) throw Failure(message);
    return value;
}

struct Frame {
    JNIEnv* e;
    explicit Frame(JNIEnv* env) : e(env) {
        check(e);
        if (e->PushLocalFrame(24) != JNI_OK) {
            check(e);
            throw Failure("创建 JNI 局部引用帧失败");
        }
    }
    jobject take(jobject result) {
        auto env = std::exchange(e, nullptr);
        return env->PopLocalFrame(result);
    }
    ~Frame() { if (e) e->PopLocalFrame(nullptr); }
};

jclass systemClass(JNIEnv* e, const char* name) {
    return require(e, e->FindClass(name), name);
}
jmethodID method(JNIEnv* e, jclass cls, const char* name, const char* signature) {
    return require(e, e->GetMethodID(cls, name, signature), name);
}
jmethodID staticMethod(JNIEnv* e, jclass cls, const char* name, const char* signature) {
    return require(e, e->GetStaticMethodID(cls, name, signature), name);
}

jbyteArray bytes(JNIEnv* e, const void* data, std::size_t size) {
    auto n = lengthOf(size);
    auto a = require(e, e->NewByteArray(n), "创建 byte[] 失败");
    if (n) e->SetByteArrayRegion(a, 0, n, static_cast<const jbyte*>(data));
    check(e);
    return a;
}

// JNI 的 Modified UTF-8 无法直接处理标准 UTF-8 的四字节字符和内嵌零字节。
jstring stringOf(JNIEnv* e, const std::string& text) {
    Frame frame(e);
    auto cls = systemClass(e, "java/lang/String");
    auto ctor = method(e, cls, "<init>", "([BLjava/lang/String;)V");
    auto encoding = require(e, e->NewStringUTF("UTF-8"), "创建编码名失败");
    auto data = bytes(e, text.data(), text.size());
    auto s = require(e, e->NewObject(cls, ctor, data, encoding), "创建字符串失败");
    return static_cast<jstring>(frame.take(s));
}
std::string utf8(JNIEnv* e, jstring text) {
    auto cls = systemClass(e, "java/lang/String");
    auto get = method(e, cls, "getBytes", "(Ljava/lang/String;)[B");
    auto encoding = require(e, e->NewStringUTF("UTF-8"), "创建编码名失败");
    auto a = static_cast<jbyteArray>(require(e, e->CallObjectMethod(text, get, encoding), "读取字符串失败"));
    auto n = e->GetArrayLength(a);
    check(e);
    std::string result(n, '\0');
    if (n) e->GetByteArrayRegion(a, 0, n, reinterpret_cast<jbyte*>(result.data()));
    check(e);
    return result;
}

bool alive(const Lifetimes& tokens) {
    for (const auto& weak : tokens) {
        auto t = weak.lock();
        if (!t || !t->load()) return false;
    }
    return true;
}

struct Runtime {
    JavaVM* vm = nullptr;
    jclass bridge = nullptr;
    jmethodID invoke = nullptr, proxy = nullptr;
    std::mutex mutex;
    std::unordered_map<jlong, std::shared_ptr<Callback>> callbacks;
    // 仅登记带令牌的派生强引用。键指向 Ref 内不再改动的令牌表，Ref 析构前在同一把锁下注销。
    std::unordered_map<const Lifetimes*, jobject> derived;
    jobject remove(const Lifetimes& tokens) {
        std::lock_guard<std::mutex> lock(mutex);
        auto node = derived.extract(&tokens);
        return node ? node.mapped() : nullptr;
    }
    ~Runtime() {
        if (!bridge) return;
        Env env(vm);
        if (!env.e) return;
        for (const auto& entry : derived) env.e->DeleteGlobalRef(entry.second);
        env.e->DeleteGlobalRef(bridge);
    }
};
using Session = std::shared_ptr<Runtime>;
Session active;
std::atomic<jlong> sequence{1};

Session session() {
    auto s = std::atomic_load(&active);
    if (!s) throw Failure("JavaBridge 未初始化或已关闭");
    return s;
}

void validate(const Lifetimes& tokens) {
    if (!alive(tokens)) throw Failure("借用的 Java 对象已过期");
}

// 同步反射中发生的回调错误也交还给最外层调用者，异步回调错误记录到调用线程。
thread_local std::string* callbackError = nullptr;
struct CallbackScope {
    std::string error;
    std::string* previous = std::exchange(callbackError, &error);
    ~CallbackScope() { callbackError = previous; }
};

jobject JNICALL dispatch(JNIEnv*, jclass, jlong, jstring, jobjectArray) noexcept;
} // namespace

std::string LastError() { return lastError; }

bool Init(JNIEnv* e, jclass bridge) {
    try {
        if (!e) throw Failure("缺少 JNIEnv");
        Frame frame(e);
        if (!bridge) throw Failure("缺少 JavaBridge 类");
        auto old = std::atomic_load(&active);
        if (old && e->IsSameObject(old->bridge, bridge)) {
            lastError.clear();
            return true;
        }
        auto s = std::make_shared<Runtime>();
        if (e->GetJavaVM(&s->vm) != JNI_OK) throw Failure("获取 JavaVM 失败");
        s->bridge = static_cast<jclass>(require(e, e->NewGlobalRef(bridge), "无法保留 JavaBridge"));
        s->invoke = staticMethod(e, bridge, "invoke",
            "(Ljava/lang/Object;Ljava/lang/String;Ljava/lang/String;[Ljava/lang/String;[Ljava/lang/Object;)Ljava/lang/Object;");
        s->proxy = staticMethod(e, bridge, "proxy", "(Ljava/lang/String;J)Ljava/lang/Object;");
        // 桌面 JDK 的 JNINativeMethod 使用可写字符指针。
        char name[] = "dispatch";
        char sig[] = "(JLjava/lang/String;[Ljava/lang/Object;)Ljava/lang/Object;";
        JNINativeMethod entry{name, sig, reinterpret_cast<void*>(dispatch)};
        auto status = e->RegisterNatives(bridge, &entry, 1);
        check(e);
        if (status != JNI_OK) throw Failure("注册 JavaBridge.dispatch 失败");
        std::atomic_store(&active, std::move(s));
        lastError.clear();
        return true;
    } catch (const std::exception& ex) { lastError = ex.what(); }
    catch (...) { lastError = "初始化 JavaBridge 失败"; }
    return false;
}

void Shutdown() {
    // 旧监听器可能仍在 Java 队列中，保留无状态的 dispatch 入口，旧句柄一律失效。
    auto old = std::atomic_exchange(&active, Session{});
    if (!old) return;
    decltype(old->callbacks) retired;
    std::lock_guard<std::mutex> lock(old->mutex);
    retired.swap(old->callbacks);
}

void Expire(const Token& lifetime) noexcept {
    if (!lifetime) return;
    lifetime->store(false);
    auto s = std::atomic_load(&active);
    if (!s) return;
    Env env(s->vm);
    if (!env.e) return;
    // 与登记、提升为局部引用互斥。任一来源失效就释放，包括旧调用方已置 false 的令牌。
    std::lock_guard<std::mutex> lock(s->mutex);
    for (auto it = s->derived.begin(); it != s->derived.end();) {
        if (alive(*it->first)) {
            ++it;
        } else {
            env.e->DeleteGlobalRef(it->second);
            it = s->derived.erase(it);
        }
    }
}

struct Object::Ref {
    JavaVM* vm = nullptr;
    std::weak_ptr<Runtime> owner;
    // 普通强引用和借用弱引用随 Ref 销毁，受令牌约束的强引用只放在 Runtime::derived。
    jobject handle = nullptr;
    jweak borrowed = nullptr;
    Lifetimes tokens;
    jlong proxyId = 0;
    ~Ref() {
        if (proxyId) {
            if (auto s = owner.lock()) {
                // 捕获的对象可能又持有代理，锁外销毁闭包。
                std::shared_ptr<Callback> retired;
                std::lock_guard<std::mutex> lock(s->mutex);
                auto it = s->callbacks.find(proxyId);
                if (it != s->callbacks.end()) {
                    retired = std::move(it->second);
                    s->callbacks.erase(it);
                }
            }
        }
        if (!handle && !borrowed && !tokens.empty()) {
            if (auto s = owner.lock()) handle = s->remove(tokens);
        }
        if (!handle && !borrowed) return;
        Env env(vm);
        if (!env.e) return;
        if (borrowed) env.e->DeleteWeakGlobalRef(borrowed);
        else env.e->DeleteGlobalRef(handle);
    }
};

namespace {
template<class T>
jobject primitive(JNIEnv* e, const char* name, const char* sig, T n) {
    auto cls = systemClass(e, name);
    auto id = staticMethod(e, cls, "valueOf", sig);
    return require(e, e->CallStaticObjectMethod(cls, id, n), "基本类型装箱失败");
}
jobject boxed(JNIEnv* e, bool n) { return primitive(e, "java/lang/Boolean", "(Z)Ljava/lang/Boolean;", n); }
jobject boxed(JNIEnv* e, std::int8_t n) { return primitive(e, "java/lang/Byte", "(B)Ljava/lang/Byte;", n); }
jobject boxed(JNIEnv* e, std::int16_t n) { return primitive(e, "java/lang/Short", "(S)Ljava/lang/Short;", n); }
jobject boxed(JNIEnv* e, char16_t n) { return primitive(e, "java/lang/Character", "(C)Ljava/lang/Character;", n); }
jobject boxed(JNIEnv* e, std::int32_t n) { return primitive(e, "java/lang/Integer", "(I)Ljava/lang/Integer;", jint(n)); }
jobject boxed(JNIEnv* e, std::int64_t n) { return primitive(e, "java/lang/Long", "(J)Ljava/lang/Long;", jlong(n)); }
jobject boxed(JNIEnv* e, float n) { return primitive(e, "java/lang/Float", "(F)Ljava/lang/Float;", n); }
jobject boxed(JNIEnv* e, double n) { return primitive(e, "java/lang/Double", "(D)Ljava/lang/Double;", n); }
jobject boxed(JNIEnv* e, const std::string& text) { return stringOf(e, text); }
jobject boxed(JNIEnv* e, const Bytes& a) { return bytes(e, a.data(), a.size()); }
jobject boxed(JNIEnv* e, const Ints& a) {
    auto n = lengthOf(a.size());
    auto array = require(e, e->NewIntArray(n), "创建 int[] 失败");
    if (n) {
        // Windows JDK 的 jint 可能是 long。
        std::vector<jint> data(a.begin(), a.end());
        e->SetIntArrayRegion(array, 0, n, data.data());
        check(e);
    }
    return array;
}
jobject boxed(JNIEnv*, std::monostate) { return nullptr; }
} // namespace

struct Access {
    static Object fail(std::string reason) {
        Object out;
        lastError = out.error = std::move(reason);
        return out;
    }

    template<class T, class F> static T run(F fn) {
        try {
            auto s = session();
            Env env(s->vm);
            auto e = env.get();
            Frame frame(e);
            CallbackScope scope;
            T result = fn(e, s);
            check(e);
            if (!scope.error.empty()) throw Failure(scope.error);
            lastError.clear();
            return result;
        } catch (const std::exception& ex) { lastError = ex.what(); }
        catch (...) { lastError = "Java 桥发生未知 C++ 异常"; }
        if constexpr (std::is_same_v<T, Object>) return fail(lastError);
        else return T{};
    }

    static Object borrow(JNIEnv* e, const Session& s, jobject value, const Token& lifetime) {
        if (!value) return {};
        Object out;
        auto& ref = out.ref = std::make_shared<Object::Ref>();
        ref->vm = s->vm;
        ref->owner = s;
        ref->tokens = {lifetime};
        ref->borrowed = require(e, e->NewWeakGlobalRef(value), "创建 Java 弱引用失败");
        return out;
    }

    static Object hold(JNIEnv* e, const Session& s, jobject value, Lifetimes tokens = {}) {
        if (!value) return {};
        Object out;
        auto& ref = out.ref = std::make_shared<Object::Ref>();
        ref->vm = s->vm;
        ref->owner = s;
        ref->handle = require(e, e->NewGlobalRef(value), "创建 Java 对象引用失败");
        if (!tokens.empty()) {
            std::lock_guard<std::mutex> lock(s->mutex);
            validate(tokens);
            ref->tokens = std::move(tokens);
            s->derived.emplace(&ref->tokens, ref->handle);
            ref->handle = nullptr;
        }
        return out;
    }

    // 先提升局部强引用，再使用对象，避免弱引用在检查与调用之间被回收。
    static jobject local(JNIEnv* e, const Session& s, const Object& obj, Lifetimes* derived = nullptr) {
        if (!obj.error.empty()) throw Failure(obj.error);
        if (!obj.ref) return nullptr;
        auto& ref = *obj.ref;
        if (ref.owner.lock() != s) throw Failure("Java 对象所属的桥已关闭");
        jobject value;
        if (ref.handle) {
            value = e->NewLocalRef(ref.handle);
        } else if (ref.borrowed) {
            validate(ref.tokens);
            value = e->NewLocalRef(ref.borrowed);
        } else {
            std::lock_guard<std::mutex> lock(s->mutex);
            auto it = s->derived.find(&ref.tokens);
            if (it == s->derived.end() || !alive(ref.tokens)) throw Failure("借用的 Java 对象已过期");
            value = e->NewLocalRef(it->second);
        }
        require(e, value, "Java 对象已被回收");
        if (derived) {
            for (const auto& token : ref.tokens) {
                auto same = [&](const auto& t) { return !t.owner_before(token) && !token.owner_before(t); };
                if (std::none_of(derived->begin(), derived->end(), same)) derived->push_back(token);
            }
        }
        return value;
    }

    static jobject argument(JNIEnv* e, const Session& s, const Arg& arg, Lifetimes& tokens) {
        return std::visit([&](const auto& value) -> jobject {
            if constexpr (std::is_same_v<std::decay_t<decltype(value)>, Object>)
                return local(e, s, value, &tokens);
            else return boxed(e, value);
        }, arg.value);
    }

    static Object invoke(const Object* target, const std::string* owner, const std::string& member,
                         const Args& args, const Types& types) {
        return run<Object>([&](JNIEnv* e, const Session& s) {
            Lifetimes tokens;
            auto instance = target ? local(e, s, *target, &tokens) : nullptr;
            if (target && !instance) throw Failure("不能调用 null 实例：" + member);
            auto name = owner ? stringOf(e, *owner) : nullptr;
            auto key = stringOf(e, member);
            jobjectArray signature = nullptr;
            if (!types.empty()) {
                auto cls = systemClass(e, "java/lang/String");
                signature = require(e, e->NewObjectArray(lengthOf(types.size()), cls, nullptr), "创建参数类型表失败");
                jsize i = 0;
                for (const auto& type : types) {
                    auto text = stringOf(e, type);
                    e->SetObjectArrayElement(signature, i++, text);
                    check(e);
                    e->DeleteLocalRef(text);
                }
            }
            auto cls = systemClass(e, "java/lang/Object");
            auto values = require(e, e->NewObjectArray(lengthOf(args.size()), cls, nullptr), "创建参数表失败");
            jsize i = 0;
            for (const auto& arg : args) {
                Frame frame(e);
                auto value = argument(e, s, arg, tokens);
                e->SetObjectArrayElement(values, i++, value);
                check(e);
            }
            validate(tokens);
            auto result = e->CallStaticObjectMethod(s->bridge, s->invoke, instance, name, key, signature, values);
            check(e);
            return hold(e, s, result, std::move(tokens));
        });
    }

    static Object box(const Arg& arg) {
        return run<Object>([&](JNIEnv* e, const Session& s) {
            Lifetimes tokens;
            auto value = argument(e, s, arg, tokens);
            // 不把借用对象提升为全局强引用，也不丢失已有代理的所有权。
            if (auto original = std::get_if<Object>(&arg.value)) return *original;
            return hold(e, s, value);
        });
    }

    static Object proxy(const std::string& iface, Callback fn) {
        return run<Object>([&](JNIEnv* e, const Session& s) {
            if (!fn) throw Failure("缺少代理回调");
            auto id = sequence.fetch_add(1);
            auto name = stringOf(e, iface);
            auto value = require(e, e->CallStaticObjectMethod(s->bridge, s->proxy, name, id), "创建 Java 代理失败");
            auto out = hold(e, s, value);
            auto cb = std::make_shared<Callback>(std::move(fn));
            std::lock_guard<std::mutex> lock(s->mutex);
            if (s != std::atomic_load(&active)) throw Failure("JavaBridge 已关闭");
            s->callbacks.emplace(id, cb);
            out.ref->proxyId = id;
            return out;
        });
    }

    template<class T, class F> static T read(const Object& obj, F fn) {
        return run<T>([&](JNIEnv* e, const Session& s) {
            auto value = local(e, s, obj);
            if (!value) throw Failure("无法读取 null 或 void");
            return fn(e, value);
        });
    }
};

Object Wrap(JNIEnv* env, jobject value, const Token& lifetime) {
    return Access::run<Object>([&](JNIEnv* e, const Session& s) {
        if (env != e) throw Failure("JNIEnv 不属于当前线程");
        if (!lifetime || !lifetime->load()) throw Failure("借用的 Java 对象已过期");
        return Access::borrow(e, s, value, lifetime);
    });
}
Object Box(const Arg& value) { return Access::box(value); }
Object Proxy(const std::string& iface, Callback fn) { return Access::proxy(iface, std::move(fn)); }
Object New(const std::string& owner, const Args& args, const Types& types) {
    return Static(owner, "<init>", args, types);
}
Object Static(const std::string& owner, const std::string& member, const Args& args, const Types& types) {
    return Access::invoke(nullptr, &owner, member, args, types);
}
Object Object::Call(const std::string& member, const Args& args, const Types& types) const {
    return Access::invoke(this, nullptr, member, args, types);
}
bool Object::Valid() const {
    return ref && Access::read<bool>(*this, [](JNIEnv*, jobject) { return true; });
}
std::string Object::Error() const {
    if (!ref) return error;
    return Valid() ? std::string{} : lastError;
}
std::string Object::String() const {
    return Access::read<std::string>(*this, [](JNIEnv* e, jobject value) {
        auto cls = systemClass(e, "java/lang/Object");
        auto id = method(e, cls, "toString", "()Ljava/lang/String;");
        auto text = require(e, e->CallObjectMethod(value, id), "toString 返回 null");
        return utf8(e, static_cast<jstring>(text));
    });
}
int Object::Int() const {
    return Access::read<int>(*this, [](JNIEnv* e, jobject value) -> int {
        auto cls = systemClass(e, "java/lang/Number");
        if (e->IsInstanceOf(value, cls)) return e->CallIntMethod(value, method(e, cls, "intValue", "()I"));
        cls = systemClass(e, "java/lang/Character");
        if (e->IsInstanceOf(value, cls)) return e->CallCharMethod(value, method(e, cls, "charValue", "()C"));
        throw Failure("Int 需要 Number 或 Character");
    });
}
bool Object::Bool() const {
    return Access::read<bool>(*this, [](JNIEnv* e, jobject value) {
        auto cls = systemClass(e, "java/lang/Boolean");
        if (!e->IsInstanceOf(value, cls)) throw Failure("Bool 需要 Boolean");
        return e->CallBooleanMethod(value, method(e, cls, "booleanValue", "()Z")) == JNI_TRUE;
    });
}
Bytes Object::ByteArray() const {
    return Access::read<Bytes>(*this, [](JNIEnv* e, jobject value) {
        if (!e->IsInstanceOf(value, systemClass(e, "[B"))) throw Failure("ByteArray 需要 byte[]");
        auto a = static_cast<jbyteArray>(value);
        auto n = e->GetArrayLength(a);
        Bytes result(n);
        if (n) e->GetByteArrayRegion(a, 0, n, reinterpret_cast<jbyte*>(result.data()));
        return result;
    });
}
Ints Object::IntArray() const {
    return Access::read<Ints>(*this, [](JNIEnv* e, jobject value) {
        if (!e->IsInstanceOf(value, systemClass(e, "[I"))) throw Failure("IntArray 需要 int[]");
        auto a = static_cast<jintArray>(value);
        auto n = e->GetArrayLength(a);
        std::vector<jint> result(n);
        if (n) e->GetIntArrayRegion(a, 0, n, result.data());
        return Ints(result.begin(), result.end());
    });
}

namespace {
void report(JNIEnv* e, const char* reason) noexcept {
    if (e->ExceptionCheck()) e->ExceptionClear();
#ifdef __ANDROID__
    __android_log_print(ANDROID_LOG_ERROR, "RnAmlUi", "JavaBridge.dispatch: %s", reason);
#else
    std::fprintf(stderr, "JavaBridge.dispatch: %s\n", reason);
#endif
    try {
        lastError = reason;
        if (callbackError) *callbackError = reason;
    } catch (...) { /* 内存不足时只保留上面的日志。 */ }
}

jobject JNICALL dispatch(JNIEnv* e, jclass sender, jlong id, jstring name, jobjectArray values) noexcept {
    try {
        auto s = std::atomic_load(&active);
        if (!s || !e->IsSameObject(sender, s->bridge)) return nullptr;
        std::shared_ptr<Callback> fn;
        {
            std::lock_guard<std::mutex> lock(s->mutex);
            auto it = s->callbacks.find(id);
            if (it == s->callbacks.end()) return nullptr;
            fn = it->second;
        }
        Frame frame(e);
        if (!name) throw Failure("缺少代理方法名");
        auto member = utf8(e, name);
        struct CallbackLifetime {
            Token token = std::make_shared<std::atomic_bool>(true);
            ~CallbackLifetime() { Expire(token); }
        } lifetime;
        std::vector<Object> args;
        auto count = values ? e->GetArrayLength(values) : 0;
        check(e);
        args.reserve(count);
        for (jsize i = 0; i < count; ++i) {
            auto arg = e->GetObjectArrayElement(values, i);
            check(e);
            args.push_back(Access::borrow(e, s, arg, lifetime.token));
            if (arg) e->DeleteLocalRef(arg);
        }
        auto result = (*fn)(member, args);
        check(e);
        // 先把返回值转交到外层 JNI 帧，再由作用域析构统一释放回调派生值（异常也会释放）。
        return frame.take(Access::local(e, s, result));
    } catch (const std::exception& ex) { report(e, ex.what()); }
    catch (...) { report(e, "代理回调发生未知 C++ 异常"); }
    return nullptr;
}
} // namespace
} // namespace rnui::java
#if defined(__GNUC__)
#pragma GCC visibility pop
#endif
