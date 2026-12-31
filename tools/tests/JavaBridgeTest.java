package dev.rnaml.ui;

import java.io.Serializable;
import java.util.Arrays;
import java.util.Objects;

import static dev.rnaml.ui.JavaBridge.invoke;
import static dev.rnaml.ui.JavaBridge.resolve;

/** 直接运行 main。测试重定位时，首个参数传入映射到 JavaBridgeTest$Lib 的原类名。 */
public final class JavaBridgeTest {
    public static final class Lib {
        public static String label;
        public int value;

        public Lib(int value) { this.value = value; }
        public Lib(Integer value) { this.value = -value; }
        public Lib self() { return this; }
        public String pick(int n) { return "int"; }
        public String pick(Integer n) { return "Integer"; }
        public String pick(Object n) { return "Object"; }
        public String pick(CharSequence n) { return "CharSequence"; }
        public String widen(long n) { return "long"; }
        public String widen(double n) { return "double"; }
        public String ambiguous(CharSequence text) { return "text"; }
        public String ambiguous(Serializable text) { return "serial"; }
        public static Lib first(Lib[] libs) { return libs[0]; }
        public void fail() { throw new IllegalStateException("业务异常"); }
        private void hidden() {}
    }

    static class BaseSlider {
        public float valueTo(float n) { return n; }
    }
    public static final class Slider extends BaseSlider {}

    public interface Callback {
        boolean enabled();
        char letter();
        long count();
        double ratio();
        String title();
        void run();
    }

    private static void equal(Object expected, Object actual) {
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError("期望 " + expected + "，实际 " + actual);
        }
    }

    private interface Action { void run() throws Exception; }

    private static void expect(Class<? extends Exception> type, String text, Action action) throws Exception {
        try {
            action.run();
        } catch (Exception e) {
            if (type.isInstance(e) && String.valueOf(e.getMessage()).contains(text)) return;
            throw e;
        }
        throw new AssertionError("应抛出 " + type.getName() + "：" + text);
    }

    public static void main(String[] args) throws Exception {
        String owner = args.length == 0 ? Lib.class.getName() : args[0];
        equal(Lib.class, resolve(owner));
        equal(Lib[][].class, resolve(owner + "[][]"));
        equal(byte[].class, resolve("byte[]"));
        equal(int.class, resolve("int"));
        Object[] number = {7};
        String[] boxed = {"java.lang.Integer"};
        Lib lib = (Lib) invoke(null, owner, "<init>", null, number);
        equal(7, lib.value);
        equal(100f, invoke(new Slider(), null, "valueTo", null, new Object[]{100f}));
        equal(-7, ((Lib) invoke(null, owner, "<init>", boxed, number)).value);
        equal(lib, invoke(lib, null, "self", null, null));
        equal(lib, invoke(null, owner, "first", new String[]{owner + "[]"}, new Object[]{new Lib[]{lib}}));

        equal("int", invoke(lib, null, "pick", null, number));
        equal("Integer", invoke(lib, null, "pick", boxed, number));
        equal("int", invoke(lib, null, "pick", null, number));
        equal("Integer", invoke(lib, null, "pick", boxed, new Object[]{null}));
        equal("CharSequence", invoke(lib, null, "pick", null, new Object[]{"abc"}));
        equal("long", invoke(lib, null, "widen", null, number));
        equal("text", invoke(lib, null, "ambiguous", new String[]{"java.lang.CharSequence"}, new Object[]{"a"}));
        equal(7, invoke(null, "java.lang.Math", "max", null, new Object[]{3, 7}));
        equal("AB", invoke(null, "java.lang.String", "<init>", new String[]{"byte[]"},
                new Object[]{new byte[]{65, 66}}));
        equal("a", invoke(Arrays.asList("a"), null, "get", new String[]{"int"}, new Object[]{0}));

        equal(null, invoke(lib, null, "=value", null, new Object[]{12}));
        equal(12, invoke(lib, null, "#value", null, null));
        invoke(null, owner, "=label", null, new Object[]{"ok"});
        equal("ok", invoke(null, owner, "#label", null, null));
        invoke(null, owner, "=label", new String[]{"java.lang.String"}, new Object[]{null});
        equal(null, Lib.label);

        expect(IllegalArgumentException.class, "null", () -> invoke(lib, null, "pick", null, new Object[]{null}));
        expect(IllegalArgumentException.class, "歧义", () -> invoke(lib, null, "ambiguous", null, new Object[]{"a"}));
        expect(IllegalArgumentException.class, "数量", () -> invoke(lib, null, "pick", boxed, null));
        expect(IllegalArgumentException.class, "字段", () -> invoke(lib, null, "=value", null, null));
        expect(NoSuchFieldException.class, "静态", () -> invoke(null, owner, "#value", null, null));
        expect(NoSuchMethodException.class, "pick", () -> invoke(null, owner, "pick", null, number));
        expect(NoSuchMethodException.class, "hidden", () -> invoke(lib, null, "hidden", null, null));
        expect(IllegalStateException.class, "业务异常", () -> invoke(lib, null, "fail", null, null));
        expect(IllegalArgumentException.class, "接口", () -> JavaBridge.proxy(owner, 0));

        Callback callback = (Callback) JavaBridge.proxy(Callback.class.getName(), 0);
        equal(true, callback.equals(callback));
        equal(false, callback.equals(null));
        equal(System.identityHashCode(callback), callback.hashCode());
        equal(true, callback.toString().contains(Callback.class.getName()));
        equal(false, callback.enabled());
        equal('\0', callback.letter());
        equal(0L, callback.count());
        equal(0.0, callback.ratio());
        equal(null, callback.title());
        callback.run();
        System.out.println("JavaBridgeTest 通过：" + owner + " -> " + resolve(owner).getName());
    }
}
