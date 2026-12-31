#pragma once
#include <jni.h>
#include <atomic>
#include <cstddef>
#include <cstdint>
#include <functional>
#include <memory>
#include <string>
#include <type_traits>
#include <utility>
#include <variant>
#include <vector>

#if defined(__GNUC__)
#pragma GCC visibility push(hidden)
#endif
namespace rnui::java {

// 传入本插件类加载器实际加载的 JavaBridge。初始化和标量转换失败可查当前线程的 LastError。
bool Init(JNIEnv*, jclass bridge);
void Shutdown();
std::string LastError();

class Arg;
using Args = std::vector<Arg>;
using Types = std::vector<std::string>;
using Bytes = std::vector<std::uint8_t>;
using Ints = std::vector<int>;

struct Access;
class Object {
public:
    Object() = default;
    // 空 types 交给 Java 推断。读写字段分别用 "#name"、"=name"。
    Object Call(const std::string& member, const Args& args = {}, const Types& types = {}) const;
    bool Valid() const;
    // void 和 Java null 均为无值且无错误；调用失败、引用过期则有错误。
    std::string Error() const;
    std::string String() const;
    int Int() const;
    bool Bool() const;
    Bytes ByteArray() const;
    Ints IntArray() const;
private:
    friend struct Access;
    struct Ref;
    std::shared_ptr<Ref> ref;
    std::string error;
};

// 先保存 C++ 值，调用时在当前线程的局部引用帧内装箱。
class Arg {
public:
    Arg(std::nullptr_t) : value(std::monostate{}) {}
    Arg(const char* text) : Arg(nullptr) { if (text) value = std::string(text); }
    Arg(std::string text) : value(std::move(text)) {}
    Arg(Object object) : value(std::move(object)) {}
    Arg(bool n) : value(n) {}
    Arg(float n) : value(n) {}
    Arg(double n) : value(n) {}
    template<class T, std::enable_if_t<std::is_integral_v<T>, int> = 0>
    Arg(T n) {
        if constexpr (std::is_same_v<T, char16_t> || std::is_same_v<T, jchar>) value = char16_t(n);
        else if constexpr (sizeof(T) == 1) value = std::int8_t(n);
        else if constexpr (sizeof(T) == 2) value = std::int16_t(n);
        else if constexpr (sizeof(T) == 4) value = std::int32_t(n);
        else value = std::int64_t(n);
    }
    Arg(Bytes bytes) : value(std::move(bytes)) {}
    Arg(Ints ints) : value(std::move(ints)) {}
    template<class T, std::enable_if_t<std::is_integral_v<T> && (sizeof(T) == 1 || sizeof(T) == 4), int> = 0>
    Arg(const std::vector<T>& a) {
        if constexpr (sizeof(T) == 1) value = Bytes(a.begin(), a.end());
        else value = Ints(a.begin(), a.end());
    }
private:
    friend struct Access;
    std::variant<std::monostate, Object, std::string, bool, std::int8_t, std::int16_t,
                 char16_t, std::int32_t, std::int64_t, float, double, Bytes, Ints> value;
};

Object New(const std::string& owner, const Args& args = {}, const Types& types = {});
Object Static(const std::string& owner, const std::string& member,
              const Args& args = {}, const Types& types = {});
Object Box(const Arg& value);
// Wrap 只弱引用原对象；实例和参数的令牌沿返回值传播，派生值在有效期内由 Object 强持有。
Object Wrap(JNIEnv*, jobject, const std::shared_ptr<std::atomic_bool>& lifetime);
// 窗口或借用范围结束时调用，置 false 并释放关联的派生强引用。可重复调用。
void Expire(const std::shared_ptr<std::atomic_bool>& lifetime) noexcept;
// 回调在 Java 调用线程同步执行，参数仅在本次回调中有效。返回 {} 表示 null 或 void。
using Callback = std::function<Object(const std::string&, const std::vector<Object>&)>;
Object Proxy(const std::string& iface, Callback callback);

} // namespace rnui::java
#if defined(__GNUC__)
#pragma GCC visibility pop
#endif
