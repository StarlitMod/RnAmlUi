package dev.rnaml.ui;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import java.lang.ref.WeakReference;

/** 一个内嵌类加载器对应一个运行实例。页面模型可以跨窗口存在，不能保留旧窗口。 */
public final class Ui implements Application.ActivityLifecycleCallbacks {
    public interface Page {
        boolean accepts(Activity activity);
        String title();
        String[] tabs();
        void build(Panel panel, int tab);
        default boolean startOpen(Activity activity) { return false; }
        default android.app.Dialog createWindow(Activity activity) { return null; }
        default void detached() {}
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static Ui current;
    static String resourceFile;
    static final String TAG = "RnAmlUi";
    public final String abi;
    public final int dexBytes;
    public final long loadMicros;
    public final String loaderName;
    private final Application app;
    private final Class<? extends Page> pageType;
    Page page;
    private Activity owner;
    private Panel root;
    private boolean visible = true;

    private Ui(Application app, String entry, String abi, int bytes, long micros) throws ReflectiveOperationException {
        ClassLoader loader = Ui.class.getClassLoader();
        pageType = loader.loadClass(entry).asSubclass(Page.class);
        loaderName = loader.getClass().getSimpleName();
        this.app = app;
        this.abi = abi;
        dexBytes = bytes;
        loadMicros = micros;
    }

    public static native int event(int action, int value);

    private static void register(Application app, String entry, String abi, int bytes, long micros)
            throws ReflectiveOperationException {
        if (current != null) return;
        Ui ui = new Ui(app, entry, abi, bytes, micros);
        app.registerActivityLifecycleCallbacks(ui);
        current = ui;
        Log.i(TAG, entry + " / " + ui.loaderName + " / " + abi + " / " + micros + " us");
    }

    // 主线程 onCreate 内先注册，避免错过同一轮消息中的 onResume。页面代码不在 JNI 锁内执行。
    private static boolean post(int cmd, Context context, String entry, String abi, int bytes, long micros)
            throws ReflectiveOperationException {
        Application application = context == null ? null : (Application) context.getApplicationContext();
        if (cmd == 0 && Looper.myLooper() == Looper.getMainLooper()) register(application, entry, abi, bytes, micros);
        WeakReference<Activity> candidate = new WeakReference<>(context instanceof Activity ? (Activity)context : null);
        return MAIN.post(() -> {
            try {
                if (cmd == 0) register(application, entry, abi, bytes, micros);
                Ui ui = current;
                if (ui == null) return;
                Activity a = candidate.get();
                switch (cmd) {
                    case 0: case 1: if (a != null) ui.onActivityResumed(a); break;
                    case 2: ui.visible = true; if (ui.root != null) ui.root.open(); break;
                    case 3: ui.visible = false; if (ui.root != null) ui.root.hidePanel(); break;
                    case 4:
                        current = null;
                        ui.app.unregisterActivityLifecycleCallbacks(ui);
                        ui.detach();
                        break;
                }
            } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
                Log.e(TAG, entry + " 界面命令失败 " + cmd, ex);
            }
        });
    }

    @Override public void onActivityResumed(Activity a) {
        if (current != this || a == owner || a.isFinishing() || a.isDestroyed()) return;
        try {
            if (page == null) page = pageType.getConstructor().newInstance();
            if (!page.accepts(a)) return;
            detach();
            owner = a;
            root = new Panel(a, this);
            if (!visible) root.hidePanel();
            // 游戏从启动页切到渲染画面时会替换整个 content，入口应和内容区平级。
            View decor = a.getWindow().getDecorView();
            if (decor instanceof FrameLayout) {
                ((FrameLayout) decor).addView(root, new FrameLayout.LayoutParams(-1, -1));
            } else {
                a.addContentView(root, new ViewGroup.LayoutParams(-1, -1));
            }
            root.requestApplyInsets();
            if (visible && page.startOpen(a)) root.open();
            Log.i(TAG, "已挂载 " + page.getClass().getName() + " / " + a.getClass().getName()
                    + " / " + root.getParent().getClass().getSimpleName());
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
            Log.e(TAG, "挂载失败", ex);
            detach();
        }
    }

    public void remount() {
        Activity a = owner;
        MAIN.post(() -> {
            if (a == null || owner != a || current != this) return;
            detach();
            onActivityResumed(a);
            if (root != null && visible) root.open();
        });
    }

    private void detach() {
        Panel old = root;
        owner = null;
        root = null;
        if (old == null) return;
        old.release();
        if (old.getParent() instanceof ViewGroup) ((ViewGroup)old.getParent()).removeView(old);
        try { page.detached(); }
        catch (RuntimeException ex) { Log.e(TAG, "页面释放失败", ex); }
    }

    @Override public void onActivityPaused(Activity a) { if (owner == a) detach(); }
    @Override public void onActivityDestroyed(Activity a) { if (owner == a) detach(); }
    @Override public void onActivityCreated(Activity a, Bundle b) {}
    @Override public void onActivityStarted(Activity a) {}
    @Override public void onActivityStopped(Activity a) {}
    @Override public void onActivitySaveInstanceState(Activity a, Bundle b) {}
}
