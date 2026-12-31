package dev.rnaml.ui;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.*;

/** 用记录器替代 Android 及其反射目标；目录、页面组装、导航、事件和 JNI 使用生产 C++。 */
public final class CatalogHost {
    static native void start();
    static native void stop();
    static native boolean signal(long generation, long id, int event, int n, byte[] text, Object extra);
    static native Object dispatch(long id, String method, Object[] args);
    static Class<?> renderer() { return CatalogHost.class; }
    static Class<?> javaBridge() { return CatalogHost.class; }
    static void initialize(byte[] title, boolean full, boolean open) { assert full && !open; }
    static long gen = 1, prompt;
    static final Map<Long,CatalogHost> nodes = new LinkedHashMap<>();
    long id, parent, click, change;
    int[] props;
    String kind, label;
    static String decode(byte[] text) { return new String(text,StandardCharsets.UTF_8); }
    static Object apply(long generation,long id,long parent,byte[] kind,byte[] label,int[] props,byte[][] opts) {
        assert generation == gen && (parent == 0 || nodes.containsKey(parent));
        CatalogHost v = nodes.computeIfAbsent(id,k -> new CatalogHost());
        v.id=id; v.parent=parent; v.kind=decode(kind); v.label=decode(label); v.props=props;
        return v;
    }
    static void remove(long generation,long id) {
        assert nodes.remove(id) != null;
        for (CatalogHost child : new ArrayList<>(nodes.values())) if (child.parent == id) remove(generation,child.id);
    }
    static boolean post(long generation,long task) { return false; }
    static void dialog(long generation,byte[] a,byte[] b,byte[] c,byte[] d,long task) { prompt=task; }
    static Object proxy(String iface,long id) { return id; }
    static Object invoke(Object target,String owner,String method,String[] types,Object[] args) {
        CatalogHost v = target instanceof CatalogHost ? (CatalogHost)target : new CatalogHost();
        switch (method) {
            case "getWindowToken": return null;
            case "getInt": return args[1];
            case "#screenWidthDp": return 800;
            case "#fontScale": return 1f;
            case "getTextSize": return 16f;
            case "dp": return args[0];
            case "getScrollY": case "length": return 0;
            case "getId": return 1;
            case "round": if ("java.lang.Math".equals(owner)) return Math.round((Float)args[0]); break;
            case "setOnClickListener": v.click=(Long)args[0]; return null;
            case "addOnChangeListener": v.change=(Long)args[0]; return null;
            case "setText": v.label=String.valueOf(args[0]); return null;
            case "getValues": return Arrays.asList(40f,75f);
            case "get": return ((List<?>)target).get((Integer)args[0]);
        }
        if (method.startsWith("#")) return 1;
        return new CatalogHost();
    }
    static CatalogHost find(String name) {
        return nodes.values().stream().filter(v -> name.equals(v.label) || name.equals(v.kind)).findFirst()
            .orElseThrow(() -> new AssertionError("页面缺少 " + name));
    }
    void tap() {
        if (click != 0) dispatch(click,"onClick",new Object[]{this});
        else assert signal(gen,id,3,0,null,null);
    }
    static void open(String text) { nodes.get(find(text).parent).tap(); }
    static void back() { assert signal(gen,0,10,0,null,null); }
    static void checkExample(String name) {
        switch (name) {
            case "填充按钮": find("收藏").tap(); find("取消收藏"); break;
            case "添加按钮": find("com.google.android.material.floatingactionbutton.FloatingActionButton").tap(); find("已添加 1 项"); break;
            case "填充卡片": find("Card").tap(); find("收起"); break;
            case "联动开关": assert signal(gen,find("接收通知").id,4,0,null,null); assert find("提示音").props[3]==0; break;
            case "范围滑动条": {
                CatalogHost v=find("com.google.android.material.slider.RangeSlider");
                dispatch(v.change,"onValueChange",new Object[]{v,40f,true}); find("40 至 75 公里"); break;
            }
            case "环形进度": {
                CatalogHost v=find("com.google.android.material.slider.Slider");
                dispatch(v.change,"onValueChange",new Object[]{v,32.6f,true}); find("33%"); break;
            }
            case "确认操作": find("删除草稿").tap(); assert signal(gen,prompt,8,0,null,null); find("已删除草稿"); break;
            case "选择一项": case "底部弹层": find("选择出行方式").tap(); break;
            case "三选项卡": assert signal(gen,find("Tabs").id,4,2,null,null); find("最近浏览的地点"); break;
            case "单行列表": find("杭州").tap(); find("杭州\n西湖").tap(); find("杭州"); break;
            case "排序菜单": find("排序方式").tap(); break;
            case "撤销操作": find("移除").tap(); find("暂无计划"); break;
        }
    }
    public static void main(String[] args) throws Exception {
        System.load(args[0]);
        start();
        assert signal(gen,0,1,0,null,null);
        find("Canvas").tap(); find("显示模式"); find("深色").tap(); find("薄荷").tap(); find("大").tap(); find("微圆").tap(); back();
        int groups = 0, examples = 0;
        for (String line : Files.readAllLines(Paths.get(args[1]))) {
            String[] names = line.split("\\t");
            open(names[0]); find(names[1]); ++groups;
            for (int i=2;i<names.length;i++) {
                open(names[i]); find(names[i]); checkExample(names[i]); ++examples;
                back(); find(names[1]);
            }
            back(); find("Rn UI Catalog");
        }
        assert groups == 16 && examples == 42;
        assert !signal(gen,0,10,0,null,null);
        assert signal(gen,0,2,0,null,null);
        nodes.clear(); gen++;
        assert signal(gen,0,1,0,null,null);
        open("按钮"); open("填充按钮"); find("取消收藏");
        stop(); assert signal(gen,0,2,0,null,null);
        System.out.println("C++ 目录与 Java 版对照："+groups+" 类、"+examples+" 个示例，往返、主题和代表性交互通过（桌面记录器）");
    }
}
