#include "RnAmlPanel.h"
#include "RnAmlUi.h"
#ifndef RNUI_NATIVE_HOST
#include <mod/amlmod.h>
#endif
#include <android/log.h>
#include <atomic>
#include <mutex>
#include <stdexcept>
#include <unordered_map>

namespace rnui {
namespace {
using Task = std::function<void()>;
using Node = std::shared_ptr<View>;
std::mutex lifecycle;
std::shared_ptr<PanelRuntime> active;
std::vector<std::shared_ptr<PanelRuntime>> closing;

void check(JNIEnv* e) {
    if (!e->ExceptionCheck()) return;
    e->ExceptionDescribe();
    e->ExceptionClear();
    throw std::runtime_error("Java 控件调用失败");
}
struct Frame {
    JNIEnv* env;
    explicit Frame(JNIEnv* e) : env(e) { if (env->PushLocalFrame(20) != JNI_OK) check(env); }
    ~Frame() { env->PopLocalFrame(nullptr); }
};
jbyteArray bytes(JNIEnv* e, const std::string& value) {
    auto array = e->NewByteArray(value.size());
    check(e);
    if (!value.empty()) e->SetByteArrayRegion(array, 0, value.size(), reinterpret_cast<const jbyte*>(value.data()));
    check(e);
    return array;
}
std::string stringOf(JNIEnv* e, jbyteArray array) {
    std::string text(e->GetArrayLength(array), '\0');
    if (!text.empty()) e->GetByteArrayRegion(array, 0, text.size(), reinterpret_cast<jbyte*>(text.data()));
    check(e);
    return text;
}
struct Lifetime {
    std::shared_ptr<std::atomic_bool> valid = std::make_shared<std::atomic_bool>(true);
    ~Lifetime() { java::Expire(valid); }
};
}

// 树和控件只在主线程挂接。跨线程的入口仅投递任务，不直接修改节点。
struct PanelRuntime : std::enable_shared_from_this<PanelRuntime> {
    struct Binding {
        Lifetime lifetime;
        Node view;
        jlong parent;
    };
    std::string title;
    bool fullscreen = false, open = true;
    std::function<bool()> back;
    Node root;
    JavaVM* vm = nullptr;
    jclass renderer = nullptr;
    jmethodID apply, remove, post, dialog;
    std::atomic<jlong> generation{0};
    std::atomic<bool> disposed{false};
    jlong next = 0;
    std::unordered_map<jlong, Binding> bindings;
    std::unordered_map<View*, jlong> ids;
    std::mutex pending;
    std::unordered_map<jlong, Task> tasks;
    jlong sequence = 0;

    JNIEnv* env() const {
        JNIEnv* e = nullptr;
        if (vm->GetEnv(reinterpret_cast<void**>(&e), JNI_VERSION_1_6) != JNI_OK)
            throw std::runtime_error("请通过 Post 在主线程更新 View");
        return e;
    }
    static bool prepare(JNIEnv* e, jclass page) {
        auto& self = *active;
        auto getClass = [&](const char* name) {
            auto method = e->GetStaticMethodID(page, name, "()Ljava/lang/Class;");
            check(e);
            auto type = static_cast<jclass>(e->CallStaticObjectMethod(page, method));
            check(e);
            return type;
        };
        try {
            e->GetJavaVM(&self.vm);
            auto cls = getClass("renderer");
            self.renderer = static_cast<jclass>(e->NewGlobalRef(cls));
            check(e);
            char name[] = "signal", signature[] = "(JJII[BLjava/lang/Object;)Z";
            JNINativeMethod methods[] = {{name, signature, reinterpret_cast<void*>(signal)}};
            if (e->RegisterNatives(cls, methods, 1) != JNI_OK) return false;
            auto method = [&](const char* name, const char* signature) {
                auto id = e->GetStaticMethodID(cls, name, signature);
                check(e);
                return id;
            };
            self.apply = method("apply", "(JJJ[B[B[I[[B)Ljava/lang/Object;");
            self.remove = method("remove", "(JJ)V");
            self.post = method("post", "(JJ)Z");
            self.dialog = method("dialog", "(J[B[B[B[BJ)V");
            auto init = method("initialize", "([BZZ)V");
            e->CallStaticVoidMethod(cls, init, bytes(e, self.title), self.fullscreen, self.open);
            check(e);
            return java::Init(e, getClass("javaBridge"));
        } catch (const std::exception& ex) {
            __android_log_print(ANDROID_LOG_ERROR, "RnAmlUi", "%s", ex.what());
            return false;
        }
    }
    void paint(jlong id) {
        auto e = env();
        Frame frame(e);
        auto& b = bindings.at(id);
        auto keep = b.view;
        auto token = b.lifetime.valid;
        auto& v = *keep;
        const jint values[] = {v.value, v.low, v.high, v.enabled, v.visible, v.width, v.height,
            v.weight, v.padding, v.margin, v.textSize, !!v.clicked};
        auto props = e->NewIntArray(12);
        check(e);
        e->SetIntArrayRegion(props, 0, 12, values);
        check(e);
        auto arrayType = e->FindClass("[B");
        check(e);
        auto choices = e->NewObjectArray(v.options.size(), arrayType, nullptr);
        check(e);
        for (size_t i = 0; i < v.options.size(); i++) {
            auto value = bytes(e, v.options[i]);
            e->SetObjectArrayElement(choices, i, value);
            e->DeleteLocalRef(value);
            check(e);
        }
        auto object = e->CallStaticObjectMethod(renderer, apply, generation.load(), id, b.parent,
            bytes(e, v.kind), bytes(e, v.text), props, choices);
        check(e);
        if (!object) throw std::runtime_error("控件挂载失败");
        if (*token && !v.peer) v.peer = std::make_shared<java::Object>(java::Wrap(e, object, token));
    }
    void mount(const Node& node, jlong parent) {
        if (disposed || ids.count(node.get())) return;
        auto id = ++next;
        auto& b = bindings[id];
        b.view = node;
        b.parent = parent;
        ids[node.get()] = id;
        auto weak = weak_from_this();
        node->update = [weak,id](View&) {
            if (auto self = weak.lock(); self && !self->disposed && self->bindings.count(id)) self->paint(id);
        };
        node->subtree = [weak,id](Node child, bool add) {
            if (auto self = weak.lock(); self && !self->disposed && self->bindings.count(id)) {
                if (add) self->mount(child, id);
                else self->drop(child, true);
            }
        };
        paint(id);
        if (auto group = node->Group()) {
            auto snapshot = group->children;
            for (auto& child : snapshot) {
                if (!bindings.count(id)) return;
                if (child->Parent() == group) mount(child, id);
            }
        }
        if (!disposed && bindings.count(id)) node->OnAttached();
    }
    void drop(const Node& node, bool notifyJava) {
        auto it = ids.find(node.get());
        if (it == ids.end()) return;
        auto id = it->second;
        ids.erase(it);
        bindings.erase(id);
        node->peer.reset();
        node->update = {};
        node->subtree = {};
        if (notifyJava) {
            auto e = env();
            e->CallStaticVoidMethod(renderer, remove, generation.load(), id);
            check(e);
        }
        if (auto group = node->Group()) {
            auto snapshot = group->children;
            for (auto& child : snapshot) drop(child, false);
        }
        try { node->OnDetached(); }
        catch (...) { __android_log_print(ANDROID_LOG_ERROR, "RnAmlUi", "解绑回调异常"); }
    }
    void detach() {
        generation = 0;
        drop(root, false);
        std::unordered_map<jlong, Task> old;
        std::lock_guard<std::mutex> lock(pending);
        old.swap(tasks);
    }
    jlong enqueue(Task task) {
        std::lock_guard<std::mutex> lock(pending);
        tasks.emplace(++sequence, std::move(task));
        return sequence;
    }
    Task take(jlong id) {
        std::lock_guard<std::mutex> lock(pending);
        auto handle = tasks.extract(id);
        return handle ? std::move(handle.mapped()) : Task{};
    }
    bool handle(JNIEnv* e, jlong gen, jlong id, int event, int n, jbyteArray text, jobject extra) {
        if (event == 1) {
            if (generation) detach();
            generation = gen;
            try { mount(root, 0); } catch (...) { detach(); throw; }
            return true;
        }
        if (!gen || gen != generation) return false;
        if (event == 2) { detach(); return true; }
        if (event == 10) return back && back();
        if (event == 8 || event == 9) {
            auto task = take(id);
            if (task && event == 8) task();
            return true;
        }
        auto found = bindings.find(id);
        if (found == bindings.end()) return false;
        auto v = found->second.view;
        Lifetime scope;
        switch (event) {
            case 3: v->OnClick(); break;
            case 4: v->Input(n, {}); break;
            case 5: if (text) v->Input(0, stringOf(e, text)); break;
            case 6: v->OnDraw(java::Wrap(e, extra, scope.valid), n); break;
            case 7: return v->OnTouch(n, java::Wrap(e, extra, scope.valid));
            default: return false;
        }
        return true;
    }
    static jboolean JNICALL signal(JNIEnv* e, jclass cls, jlong gen, jlong id, jint event, jint n,
                                   jbyteArray text, jobject extra) {
        std::shared_ptr<PanelRuntime> self;
        {
            std::lock_guard<std::mutex> lock(lifecycle);
            if (active && e->IsSameObject(active->renderer, cls)) self = active;
            else if (event == 2) {
                for (auto i = closing.begin(); i != closing.end(); ++i) {
                    if (!e->IsSameObject((*i)->renderer, cls)) continue;
                    self = *i;
                    closing.erase(i);
                    e->DeleteGlobalRef(self->renderer);
                    self->renderer = nullptr;
                    break;
                }
            }
        }
        if (!self) return false;
        try { return self->handle(e, gen, id, event, n, text, extra); }
        catch (const std::exception& ex) { __android_log_print(ANDROID_LOG_ERROR, "RnAmlUi", "%s", ex.what()); }
        catch (...) { __android_log_print(ANDROID_LOG_ERROR, "RnAmlUi", "控件回调异常"); }
        return false;
    }
};

java::Object View::AndroidView() const { return peer ? *peer : java::Object{}; }
Panel::Panel(std::string name) : title(std::move(name)), root(std::make_shared<Column>()) {}
Panel CreatePanel(std::string title) { return Panel(std::move(title)); }
Panel& Panel::AddSwitch(std::string label, bool initial, std::function<void(bool)> fn) {
    Add<Switch>(std::move(label), initial)->SetOnCheckedChangeListener(std::move(fn));
    return *this;
}
Panel& Panel::AddSlider(std::string label, int low, int high, int initial, std::function<void(int)> fn) {
    if (auto v = Add<Slider>(std::move(label), low, high, initial)) v->SetOnValueChangeListener(std::move(fn));
    return *this;
}
Panel& Panel::AddButton(std::string label, Task fn) {
    Add<Button>(std::move(label))->SetOnClickListener(std::move(fn));
    return *this;
}
Panel& Panel::AddResetButton(std::string label, Task fn) {
    Add<ResetButton>(std::move(label))->SetOnClickListener(std::move(fn));
    return *this;
}

#ifndef RNUI_NATIVE_HOST
bool Panel::Show() const {
    auto e = aml ? aml->GetJNIEnvironment() : nullptr;
    return e && Show(e, aml->GetAppContextObject());
}
#endif

bool Panel::Show(JNIEnv* e, jobject context) const {
    if (!e || !context || title.empty() || !root->ChildCount() || root->Parent() || !root->Valid()) return false;
    auto session = std::make_shared<PanelRuntime>();
    session->root = root;
    session->title = title;
    session->fullscreen = fullscreen;
    session->open = open;
    session->back = back;
    std::lock_guard<std::mutex> lock(lifecycle);
    if (active || !closing.empty()) return false;
    active = session;
    if (detail::installPanel(e, context, PanelRuntime::prepare)) return true;
    if (session->renderer) e->DeleteGlobalRef(session->renderer);
    active.reset();
    java::Shutdown();
    return false;
}

bool Post(Task task) {
    if (!task) return false;
    std::unique_lock<std::mutex> lock(lifecycle);
    auto self = active;
    if (!self || !self->generation) return false;
    auto gen = self->generation.load();
    JNIEnv* e = nullptr;
    bool attach = self->vm->GetEnv(reinterpret_cast<void**>(&e), JNI_VERSION_1_6) == JNI_EDETACHED;
#ifdef __ANDROID__
    if (attach && self->vm->AttachCurrentThread(&e, nullptr) != JNI_OK) return false;
#else
    if (attach && self->vm->AttachCurrentThread(reinterpret_cast<void**>(&e), nullptr) != JNI_OK) return false;
#endif
    if (!e) return false;
    auto id = self->enqueue(std::move(task));
    bool ok = e->CallStaticBooleanMethod(self->renderer, self->post, gen, id);
    if (e->ExceptionCheck()) { e->ExceptionDescribe(); e->ExceptionClear(); ok = false; }
    if (attach) self->vm->DetachCurrentThread();
    lock.unlock();
    if (!ok || gen != self->generation) { self->take(id); return false; }
    return true;
}

bool Dialog(const std::string& title, const std::string& message, const std::string& positive,
            const std::string& negative, Task confirmed) {
    std::shared_ptr<PanelRuntime> self;
    {
        std::lock_guard<std::mutex> lock(lifecycle);
        self = active;
    }
    if (!self || !self->generation) return false;
    auto id = self->enqueue(std::move(confirmed));
    try {
        auto e = self->env();
        Frame frame(e);
        e->CallStaticVoidMethod(self->renderer, self->dialog, self->generation.load(), bytes(e, title),
            bytes(e, message), bytes(e, positive), bytes(e, negative), id);
        check(e);
        return true;
    } catch (...) { self->take(id); return false; }
}

#ifndef RNUI_NATIVE_HOST
bool Dispose() { return Dispose(aml ? aml->GetJNIEnvironment() : nullptr); }
#endif

bool Dispose(JNIEnv* e) {
    std::unique_lock<std::mutex> lock(lifecycle);
    auto session = active;
    if (!session) return true;
    if (!e || !dispose(e)) return false;
    session->disposed = true;
    if (session->generation) closing.push_back(session);
    else e->DeleteGlobalRef(session->renderer);
    active.reset();
    java::Shutdown();
    lock.unlock();
    return true;
}
}
