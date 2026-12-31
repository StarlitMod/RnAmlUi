package dev.rnaml.ui;

import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.concurrent.ConcurrentHashMap;

/** 插件内的 JNI 入口。只查找公开成员，类名由当前插件的重定位表解释。 */
public final class JavaBridge {
    private static final Object[] EMPTY = new Object[0];
    private static final ConcurrentHashMap<Signature, Member> CACHE = new ConcurrentHashMap<>();

    private JavaBridge() {}

    public static Class<?> resolve(String originalName) throws ClassNotFoundException {
        if (originalName == null || originalName.isEmpty()) {
            throw new IllegalArgumentException("缺少类名");
        }
        switch (originalName) {
            case "boolean": return boolean.class;
            case "byte": return byte.class;
            case "short": return short.class;
            case "char": return char.class;
            case "int": return int.class;
            case "long": return long.class;
            case "float": return float.class;
            case "double": return double.class;
            case "void": return void.class;
        }
        if (originalName.endsWith("[]")) {
            Class<?> component = resolve(originalName.substring(0, originalName.length() - 2));
            return Array.newInstance(component, 0).getClass();
        }
        return Class.forName(Relocations.map(originalName), false, JavaBridge.class.getClassLoader());
    }

    // 键只持有类和签名，不保留实例。显式 Integer 和自动推断的 Integer 可能选中不同重载。
    private static final class Signature {
        final Class<?> owner;
        final String name;
        final boolean isStatic, auto;
        final Class<?>[] params;

        Signature(Class<?> owner, String name, boolean isStatic, String[] types, Object[] args)
                throws ClassNotFoundException {
            this.owner = owner;
            this.name = name;
            this.isStatic = isStatic;
            auto = types == null;
            if (!auto && types.length != args.length) {
                throw new IllegalArgumentException(name + " 的 types 与 args 数量不一致");
            }
            params = new Class<?>[args.length];
            for (int i = 0; i < args.length; i++) {
                if (auto && args[i] == null) {
                    throw new IllegalArgumentException(name + " 的参数 " + i + " 为 null，请显式指定 types");
                }
                params[i] = auto ? args[i].getClass() : resolve(types[i]);
                if (args[i] == null && params[i].isPrimitive()) {
                    throw new IllegalArgumentException(name + " 的基本类型参数 " + i + " 不能为 null");
                }
            }
        }

        @Override public int hashCode() {
            int hash = 31 * owner.hashCode() + name.hashCode();
            return 31 * hash + Arrays.hashCode(params) + (isStatic ? 1 : 0) + (auto ? 2 : 0);
        }

        @Override public boolean equals(Object other) {
            if (!(other instanceof Signature)) return false;
            Signature that = (Signature) other;
            return owner == that.owner && isStatic == that.isStatic && auto == that.auto
                    && name.equals(that.name) && Arrays.equals(params, that.params);
        }

        @Override public String toString() {
            return owner.getName() + "." + name + Arrays.toString(params);
        }
    }

    /** 无参可传空数组或 null；字段写入和 void 方法返回 null。 */
    public static Object invoke(Object target, String owner, String member, String[] types, Object[] args)
            throws Exception {
        if (member == null || member.isEmpty()) throw new IllegalArgumentException("缺少成员名");
        if (args == null) args = EMPTY;
        Class<?> cls = target == null ? resolve(owner) : target.getClass();
        Signature key = new Signature(cls, member, target == null, types, args);
        Member found = CACHE.get(key);
        if (found == null) {
            found = lookup(key);
            CACHE.putIfAbsent(key, found);
        }
        try {
            if (found instanceof Constructor) return ((Constructor<?>) found).newInstance(args);
            if (found instanceof Method) return ((Method) found).invoke(target, args);
            Field field = (Field) found;
            if (member.startsWith("#")) return field.get(target);
            field.set(target, args[0]);
            return null;
        } catch (InvocationTargetException e) {
            Throwable cause = e.getCause();
            if (cause instanceof Exception) throw (Exception) cause;
            if (cause instanceof Error) throw (Error) cause;
            throw e;
        }
    }

    private static Member lookup(Signature key) throws ReflectiveOperationException {
        Class<?> cls = key.owner;
        String name = key.name;
        if (name.startsWith("#") || name.startsWith("=")) {
            boolean write = name.startsWith("=");
            if (key.params.length != (write ? 1 : 0)) {
                throw new IllegalArgumentException("字段读取需零个参数，写入需一个参数：" + key);
            }
            Field field = cls.getField(name.substring(1));
            if (Modifier.isStatic(field.getModifiers()) != key.isStatic) {
                throw new NoSuchFieldException("字段的静态或实例调用方式不符：" + key);
            }
            if (write && !key.auto && key.params[0] != field.getType()) {
                throw new IllegalArgumentException("字段类型应为 " + field.getType().getName() + "：" + key);
            }
            return field;
        }
        boolean construct = name.equals("<init>");
        if (construct && !key.isStatic) throw new IllegalArgumentException("构造时 target 必须为 null");
        Class<?>[] params = key.auto ? select(key, construct) : key.params;
        if (construct) return cls.getConstructor(params);
        Method method = cls.getMethod(name, params);
        if (Modifier.isStatic(method.getModifiers()) != key.isStatic) {
            throw new NoSuchMethodException("方法的静态或实例调用方式不符：" + key);
        }
        if (!key.isStatic && !Modifier.isPublic(method.getDeclaringClass().getModifiers())) {
            // 系统 API 可能返回非公开实现（例如 Arrays.asList），通过公开接口调用。
            Method api = publicDeclaration(cls, name, params);
            if (api == null) throw new IllegalAccessException("找不到公开声明：" + key);
            return api;
        }
        return method;
    }

    private static Method publicDeclaration(Class<?> cls, String name, Class<?>[] params) {
        if (cls == null) return null;
        if (Modifier.isPublic(cls.getModifiers())) {
            try {
                Method method = cls.getMethod(name, params);
                if (Modifier.isPublic(method.getDeclaringClass().getModifiers())
                        && !Modifier.isStatic(method.getModifiers())) return method;
            } catch (NoSuchMethodException ignored) {
                // 继续查找其他接口或父类。
                return null;
            }
        }
        for (Class<?> iface : cls.getInterfaces()) {
            Method method = publicDeclaration(iface, name, params);
            if (method != null) return method;
        }
        return publicDeclaration(cls.getSuperclass(), name, params);
    }

    // 只保留未被其他签名逐参数胜出的候选，避免按反射枚举顺序或参数顺序打破歧义。
    private static Class<?>[] select(Signature key, boolean construct) throws NoSuchMethodException {
        ArrayList<Class<?>[]> best = new ArrayList<>();
        if (construct) {
            for (Constructor<?> ctor : key.owner.getConstructors()) {
                consider(best, key.params, ctor.getParameterTypes());
            }
        } else {
            for (Method method : key.owner.getMethods()) {
                // 非公开父类的公开方法可能只有编译器生成的桥接入口（例如 Material Slider）。
                if (method.getName().equals(key.name)
                        && Modifier.isStatic(method.getModifiers()) == key.isStatic) {
                    consider(best, key.params, method.getParameterTypes());
                }
            }
        }
        if (best.isEmpty()) throw new NoSuchMethodException("没有匹配的公开重载：" + key);
        if (best.size() > 1) {
            throw new IllegalArgumentException("重载歧义：" + key + "，请显式指定 types："
                    + Arrays.deepToString(best.toArray()));
        }
        return best.get(0);
    }

    private static void consider(ArrayList<Class<?>[]> best, Class<?>[] actual, Class<?>[] candidate) {
        if (candidate.length != actual.length) return;
        for (int i = 0; i < actual.length; i++) {
            if (rank(actual[i], candidate[i]) < 0) return;
        }
        for (int i = best.size() - 1; i >= 0; i--) {
            Class<?>[] old = best.get(i);
            if (atLeastAsGood(actual, old, candidate)) return;
            if (atLeastAsGood(actual, candidate, old)) best.remove(i);
        }
        best.add(candidate);
    }

    private static boolean atLeastAsGood(Class<?>[] actual, Class<?>[] a, Class<?>[] b) {
        for (int i = 0; i < actual.length; i++) {
            if (a[i] == b[i]) continue;
            int left = rank(actual[i], a[i]), right = rank(actual[i], b[i]);
            if (left > right || (left == right && !b[i].isAssignableFrom(a[i]))) return false;
        }
        return true;
    }

    // 顺序：精确拆箱、精确引用、基本类型拓宽、引用向上转型。char 不能转为 short。
    private static int rank(Class<?> actual, Class<?> param) {
        if (actual == param) return 1;
        if (!param.isPrimitive()) return param.isAssignableFrom(actual) ? 10 : -1;
        if (actual == Boolean.class) return param == boolean.class ? 0 : -1;
        if (actual == Character.class && param == char.class) return 0;
        int from = numericIndex(actual), to = numericIndex(param);
        if (actual == Character.class && to >= 2) return to + 1;
        if (from < 0 || to < from) return -1;
        return from == to ? 0 : 1 + to - from;
    }

    private static int numericIndex(Class<?> type) {
        if (type == byte.class || type == Byte.class) return 0;
        if (type == short.class || type == Short.class) return 1;
        if (type == int.class || type == Integer.class) return 2;
        if (type == long.class || type == Long.class) return 3;
        if (type == float.class || type == Float.class) return 4;
        if (type == double.class || type == Double.class) return 5;
        return -1;
    }

    private static native Object dispatch(long id, String method, Object[] args);

    public static Object proxy(String iface, long id) throws ClassNotFoundException {
        Class<?> type = resolve(iface);
        if (!type.isInterface() || !Modifier.isPublic(type.getModifiers())) {
            throw new IllegalArgumentException("需要公开接口：" + iface);
        }
        return Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (self, method, args) -> {
            String name = method.getName();
            if (method.getDeclaringClass() == Object.class) {
                if (name.equals("equals")) return self == args[0];
                if (name.equals("hashCode")) return System.identityHashCode(self);
                if (name.equals("toString")) return "JavaBridge.proxy(" + iface + ", " + id + ")";
            }
            // 约定零句柄不回调，原生侧对已失效的句柄返回 null。
            Object result = id == 0 ? null : dispatch(id, name, args == null ? EMPTY : args);
            Class<?> returns = method.getReturnType();
            if (result == null && returns.isPrimitive() && returns != void.class) {
                return Array.get(Array.newInstance(returns, 1), 0);
            }
            return result;
        });
    }
}
