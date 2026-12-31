package dev.rnaml.ui;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;

/** JVM 只替代 Android 窗口，JNI 与反射实现来自生产源码。 */
public final class BridgeHost {
    private static native void start();
    private static native boolean signal(long generation, long id, int event, int n, byte[] text, Object extra);
    static Class<?> renderer() { return BridgeHost.class; }
    static Class<?> javaBridge() { return JavaBridge.class; }
    static void initialize(byte[] title, boolean fullscreen, boolean open) {
        assert decode(title).equals("测试𠀀") && fullscreen && !open;
    }
    static String decode(byte[] text) { return new String(text, StandardCharsets.UTF_8); }
    static final HashMap<String, Long> ids = new HashMap<>();
    static final HashMap<Long, String> labels = new HashMap<>();
    static final HashMap<Long, Object> views = new HashMap<>();
    static Object apply(long gen, long id, long parent, byte[] type, byte[] label, int[] props, byte[][] options) {
        assert props.length == 12 && (parent == 0 || views.containsKey(parent));
        ids.put(decode(type), id);
        labels.put(id, decode(label));
        if (!views.containsKey(id)) views.put(id, new StringBuilder());
        return views.get(id);
    }
    static void remove(long gen, long id) { views.remove(id); }
    static boolean post(long gen, long task) { return false; }
    static void dialog(long gen, byte[] a, byte[] b, byte[] c, byte[] d, long task) {}
    public static void main(String[] args) {
        System.load(args[0]);
        start();
        assert signal(1,0,1,0,null,null);
        assert signal(1,0,10,0,null,null);
        long button = ids.get("Button"), slider = ids.get("Slider");
        assert signal(1,slider,4,-4,null,null);
        assert labels.get(button).equals("-4");
        assert signal(1,0,2,0,null,null);
        views.clear();
        assert signal(2,0,1,0,null,null);
        assert !signal(1,slider,4,0,null,null) && !signal(2,slider,4,0,null,null);
        assert labels.get(ids.get("Button")).equals("-4");
        assert signal(2,ids.get("Button"),3,0,null,null);
        assert !signal(2,ids.get("Button"),3,0,null,null);
        assert signal(2,0,2,0,null,null);
        System.out.println("JNI 代理、窗口重挂、过期事件与回调内释放通过");
    }
}
