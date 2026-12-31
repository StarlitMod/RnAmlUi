package dev.rnaml.ui;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Canvas;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.LongSparseArray;
import android.util.TypedValue;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.Window;
import android.view.WindowManager;
import android.widget.CompoundButton;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.RadioGroup;
import android.widget.TextView;

import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.checkbox.MaterialCheckBox;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import com.google.android.material.radiobutton.MaterialRadioButton;
import com.google.android.material.slider.LabelFormatter;
import com.google.android.material.slider.Slider;
import com.google.android.material.tabs.TabLayout;
import com.google.android.material.textfield.MaterialAutoCompleteTextView;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.android.material.textview.MaterialTextView;
import dev.rnaml.material.R;

import java.lang.ref.WeakReference;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

/** C++ 保存页面状态。静态 JNI 入口只弱引用当前窗口，控件由页面持有。 */
public class CppRenderer implements Ui.Page {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static volatile WeakReference<Mount> current = new WeakReference<>(null);
    private static volatile String heading = "";
    private static long sequence;
    private Mount mount;
    private boolean first = true;

    private static native boolean signal(long generation, long id, int event, int value,
                                         byte[] text, Object extra);

    public static Class<?> renderer() { return CppRenderer.class; }
    public static Class<?> javaBridge() { return JavaBridge.class; }
    private static boolean fullscreen, openInitially;
    public static void initialize(byte[] title, boolean full, boolean open) {
        heading = decode(title);
        fullscreen = full;
        openInitially = open;
    }

    private static String decode(byte[] bytes) {
        return bytes == null ? "" : new String(bytes, StandardCharsets.UTF_8);
    }

    @Override public boolean accepts(Activity activity) { return true; }
    @Override public String title() { return heading; }
    @Override public String[] tabs() { return new String[0]; }
    @Override public boolean startOpen(Activity activity) {
        boolean open = first && openInitially;
        first = false;
        return open;
    }

    @Override public Dialog createWindow(Activity activity) {
        if (!fullscreen) return null;
        return new Dialog(activity, android.R.style.Theme_Material_Light_NoActionBar) {
            private Mount content;
            @Override protected void onCreate(android.os.Bundle state) {
                super.onCreate(state);
                Window w = getWindow();
                w.setLayout(MATCH_PARENT, MATCH_PARENT);
                w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
                w.setStatusBarColor(0);
                w.setNavigationBarColor(0);
                androidx.core.view.WindowCompat.setDecorFitsSystemWindows(w, false);
                LinearLayout root = column(activity);
                androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
                    androidx.core.graphics.Insets safe = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                            | WindowInsetsCompat.Type.displayCutout() | WindowInsetsCompat.Type.ime());
                    v.setPadding(safe.left, safe.top, safe.right, safe.bottom);
                    return insets;
                });
                setContentView(root);
                Prompt.immersive(w);
                boolean dark = (activity.getResources().getConfiguration().uiMode & 0x30) == 0x20;
                content = new Mount(new Controls(root, new Palette(activity, dark, 0, 1, 1)), 0, this);
                attach(content);
            }
            @Override public void onWindowFocusChanged(boolean focused) {
                super.onWindowFocusChanged(focused);
                if (focused) Prompt.immersive(getWindow());
            }
            @Override public void onBackPressed() {
                if (content == mount && content != null && signal(content.generation, 0, 10, 0, null, null)) return;
                super.onBackPressed();
            }
            @Override protected void onStop() {
                if (content == mount) detached();
                super.onStop();
            }
        };
    }

    @Override public void build(Panel panel, int tab) {
        attach(new Mount(panel.controls(), panel.preferences.getInt("accent", 0), null));
    }

    private void attach(Mount next) {
        requireMain();
        detached();
        mount = next;
        current = new WeakReference<>(mount);
        boolean built = false;
        try {
            built = signal(mount.generation, 0, 1, 0, null, null);
            if (!built) throw new IllegalStateException("C++ 面板挂载失败");
        } finally {
            if (!built) detached();
        }
    }

    // 收起时 Panel.release() 仍保留内容，只有页面解绑或重新构建才结束这一代。
    @Override public void detached() {
        Mount old = mount;
        if (old == null) return;
        mount = null;
        if (current.get() == old) current.clear();
        try {
            if (old.prompt != null) old.prompt.cancel();
            while (old.roots.size() > 0) old.remove(old.roots.get(old.roots.size() - 1));
        } finally {
            signal(old.generation, 0, 2, 0, null, null);
        }
    }

    private static void requireMain() {
        if (Looper.myLooper() != Looper.getMainLooper())
            throw new IllegalStateException("请通过 Post 在主线程操作面板");
    }

    private static Mount active(long generation) {
        Mount m = current.get();
        return m != null && m.generation == generation ? m : null;
    }

    private static Mount screen() {
        requireMain();
        Mount m = current.get();
        if (m == null || m.window == null) throw new IllegalStateException("没有全屏窗口");
        return m;
    }

    public static void closeWindow() { screen().window.dismiss(); }

    // 返回值供 C++ 读取颜色与 dp。已挂载的 View 保留原主题，后续新建的 View 使用新主题。
    public static Palette theme(boolean dark, int accent, float font, float rounding) {
        Mount m = screen();
        Context base = m.controls.theme.context;
        Palette p = new Palette(base, dark, accent, 1, font, rounding);
        m.theme = new MaterialContext(base, dark, accent);
        m.window.getWindow().getDecorView().setBackgroundColor(p.primary);
        return p;
    }

    public static void present(Dialog dialog) {
        Mount m = screen();
        if (m.prompt != null) m.prompt.cancel();
        m.prompt = new Prompt(m.generation, 0);
        m.prompt.show(dialog);
    }

    public static void restoreScroll(android.widget.ScrollView view, int y) {
        view.post(() -> view.scrollTo(0, y));
    }

    public static boolean post(long generation, long task) {
        return active(generation) != null && MAIN.post(() -> {
            if (active(generation) != null) signal(generation, task, 8, 0, null, null);
        });
    }

    public static Object apply(long generation, long id, long parent, byte[] kind, byte[] text,
                               int[] props, byte[][] options) {
        requireMain();
        Mount m = active(generation);
        if (m == null || id <= 0) return null;
        String name = decode(kind), label = decode(text);
        Node node = m.nodes.get(id);
        if (node == null) {
            Node owner = m.nodes.get(parent);
            if (parent != 0 && (owner == null || owner.container == null)) return null;
            node = new Node(m, id, parent, name, label, props[0]);
            if (owner == null) m.controls.add(node.outer);
            else owner.container.addView(node.outer, MATCH_PARENT, WRAP_CONTENT);
            (owner == null ? m.roots : owner.children).add(node);
            m.nodes.put(id, node);
        } else if (node.parent != parent || !node.kind.equals(name)) {
            return null;
        }
        node.updating = true;
        try {
            node.update(m.controls.theme, label, props, options);
        } finally {
            node.updating = false;
        }
        return node.view;
    }

    public static void remove(long generation, long id) {
        requireMain();
        Mount m = active(generation);
        if (m == null) return;
        Node node = m.nodes.get(id);
        if (node != null) m.remove(node);
    }

    private static final class Mount {
        final long generation = ++sequence;
        final Controls controls;
        MaterialContext theme;
        final Dialog window;
        final LongSparseArray<Node> nodes = new LongSparseArray<>();
        final ArrayList<Node> roots = new ArrayList<>();
        Prompt prompt;
        int dispatchDepth;

        Mount(Controls controls, int accent, Dialog window) {
            this.controls = controls;
            this.window = window;
            theme = new MaterialContext(controls.theme.context, controls.theme.dark, accent);
        }

        void forget(Node node) {
            nodes.remove(node.id);
            for (Node child : node.children) forget(child);
            node.children.clear();
            if (node.view instanceof MaterialAutoCompleteTextView)
                ((MaterialAutoCompleteTextView) node.view).dismissDropDown();
        }

        void remove(Node node) {
            Node parent = nodes.get(node.parent);
            (parent == null ? roots : parent.children).remove(node);
            forget(node);
            // 回调可同步删除自己或祖先。绘制、触摸分发期间不能直接改父控件正在遍历的数组。
            View outer = node.outer;
            if (dispatchDepth != 0) MAIN.post(() -> unlink(outer));
            else unlink(outer);
        }

        static void unlink(View view) {
            ViewParent parent = view.getParent();
            if (parent instanceof ViewGroup) ((ViewGroup) parent).removeView(view);
        }
    }

    private static LinearLayout column(Context context) {
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        return box;
    }

    private static View javaView(Context context, String name) {
        try {
            return JavaBridge.resolve(name).asSubclass(View.class).getConstructor(Context.class)
                    .newInstance(context);
        } catch (ReflectiveOperationException ex) {
            throw new IllegalArgumentException("无法构造控件：" + name, ex);
        }
    }

    private static final class Node {
        final long generation, id, parent;
        final String kind;
        // 对外返回实际控件，布局属性应用在包含标签或输入框装饰的最外层。
        final View view, outer;
        final ArrayList<Node> children = new ArrayList<>();
        ViewGroup container;
        TextView caption;
        float defaultSize;
        String label;
        String[] choices;
        boolean updating, clickBound;
        boolean originalClickable;
        int[] previous;

        Node(Mount m, long id, long parent, String kind, String text, int value) {
            generation = m.generation;
            this.id = id;
            this.parent = parent;
            this.kind = kind;
            MaterialContext ctx = m.theme;
            View wrapper = null;
            switch (kind) {
                case "Column": view = container = column(ctx); break;
                case "Row": {
                    LinearLayout row = new LinearLayout(ctx);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    view = container = row;
                    break;
                }
                case "FrameLayout": view = container = new FrameLayout(ctx); break;
                case "Card": {
                    MaterialCardView card = new MaterialCardView(ctx);
                    container = column(ctx);
                    card.addView(container, MATCH_PARENT, WRAP_CONTENT);
                    view = card;
                    break;
                }
                case "TextView": view = new MaterialTextView(ctx); break;
                case "Button": view = new MaterialButton(ctx); break;
                case "ResetButton":
                    view = new MaterialButton(new ContextThemeWrapper(ctx, R.style.RnOutlined));
                    break;
                case "Switch": case "CheckBox": {
                    CompoundButton button = kind.equals("Switch") ? new MaterialSwitch(ctx) : new MaterialCheckBox(ctx);
                    button.setMinHeight(m.controls.theme.dp(48));
                    button.setOnCheckedChangeListener((v, checked) -> change(checked ? 1 : 0));
                    view = button;
                    break;
                }
                case "Slider": {
                    LinearLayout box = column(ctx);
                    caption = new MaterialTextView(ctx);
                    Slider slider = new Slider(ctx);
                    slider.setLabelBehavior(LabelFormatter.LABEL_GONE);
                    slider.setStepSize(1);
                    slider.addOnChangeListener((v, position, user) -> {
                        if (!user || updating) return;
                        int n = Math.round(position);
                        showValue(n);
                        change(n);
                    });
                    box.addView(caption, MATCH_PARENT, WRAP_CONTENT);
                    box.addView(slider, MATCH_PARENT, WRAP_CONTENT);
                    wrapper = box;
                    view = slider;
                    break;
                }
                case "RadioGroup": {
                    RadioGroup group = new RadioGroup(ctx);
                    group.setOrientation(LinearLayout.VERTICAL);
                    group.setOnCheckedChangeListener((g, checked) -> {
                        if (!updating && checked != View.NO_ID) change(g.indexOfChild(g.findViewById(checked)));
                    });
                    view = group;
                    break;
                }
                case "EditText": {
                    TextInputLayout field = new TextInputLayout(new ContextThemeWrapper(ctx, R.style.RnField));
                    TextInputEditText input = new TextInputEditText(field.getContext());
                    input.setSingleLine();
                    field.addView(input, MATCH_PARENT, WRAP_CONTENT);
                    input.addTextChangedListener(new TextWatcher() {
                        @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                        @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
                        @Override public void afterTextChanged(Editable s) {
                            if (!updating) emit(5, 0, s.toString().getBytes(StandardCharsets.UTF_8), null);
                        }
                    });
                    wrapper = field;
                    view = input;
                    break;
                }
                case "ProgressBar": {
                    LinearProgressIndicator progress = new LinearProgressIndicator(ctx);
                    progress.setIndeterminate(false);
                    view = progress;
                    break;
                }
                case "Dropdown": {
                    TextInputLayout field = new TextInputLayout(new ContextThemeWrapper(ctx, R.style.RnField));
                    // 保留 Material 自己安装的展开/收起监听，原生未消费时继续正常分发。
                    MaterialAutoCompleteTextView menu = new MaterialAutoCompleteTextView(field.getContext()) {
                        @Override public boolean dispatchTouchEvent(MotionEvent event) {
                            return (isEnabled() && Node.this.touch(this, event)) || super.dispatchTouchEvent(event);
                        }
                    };
                    menu.setKeyListener(null);
                    field.addView(menu, MATCH_PARENT, WRAP_CONTENT);
                    field.setEndIconMode(TextInputLayout.END_ICON_DROPDOWN_MENU);
                    menu.setOnItemClickListener((list, row, index, key) -> change(index));
                    wrapper = field;
                    view = menu;
                    break;
                }
                case "Tabs": {
                    TabLayout tabs = new TabLayout(ctx);
                    tabs.setTabMode(TabLayout.MODE_AUTO);
                    tabs.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
                        @Override public void onTabSelected(TabLayout.Tab tab) { change(tab.getPosition()); }
                        @Override public void onTabUnselected(TabLayout.Tab tab) {}
                        @Override public void onTabReselected(TabLayout.Tab tab) {}
                    });
                    view = tabs;
                    break;
                }
                case "Canvas":
                    view = new View(ctx) {
                        @Override protected void onDraw(Canvas canvas) {
                            super.onDraw(canvas);
                            emit(6, getWidth(), null, canvas);
                        }
                    };
                    break;
                case "ScrollView": {
                    android.widget.ScrollView scroll = new android.widget.ScrollView(ctx);
                    scroll.setFillViewport(true);
                    view = container = scroll;
                    break;
                }
                case "JavaView": view = javaView(value == 0 ? ctx : new ContextThemeWrapper(ctx, value), text); break;
                default: throw new IllegalArgumentException("未知控件：" + kind);
            }
            outer = wrapper == null ? view : wrapper;
            if (caption == null && view instanceof TextView) caption = (TextView) view;
            if (caption != null) defaultSize = caption.getTextSize();
            originalClickable = view.isClickable();
            // 下拉菜单的触摸监听由 Material 管理，替换它会使点击展开失效。
            if (!kind.equals("Dropdown")) view.setOnTouchListener(this::touch);
        }

        boolean emit(int event, int value, byte[] text, Object extra) {
            Mount m = active(generation);
            if (updating || m == null || m.nodes.get(id) != this) return false;
            // 数值和点击回调也可能嵌套在原控件的 onTouchEvent 中。
            m.dispatchDepth++;
            try {
                return signal(generation, id, event, value, text, extra);
            } finally {
                m.dispatchDepth--;
            }
        }

        void change(int n) { emit(4, n, null, null); }

        boolean touch(View v, MotionEvent motion) {
            int action = motion.getActionMasked();
            boolean handled = emit(7, action, null, motion);
            if (handled && action == MotionEvent.ACTION_DOWN && v.getParent() != null)
                v.getParent().requestDisallowInterceptTouchEvent(true);
            return handled;
        }

        void showValue(int n) {
            caption.setText(label.isEmpty() ? Integer.toString(n) : label + "   " + n);
        }

        void update(Palette palette, String text, int[] p, byte[][] options) {
            boolean enabled = p[3] != 0;
            if (outer.isEnabled() != enabled) outer.setEnabled(enabled);
            if (view.isEnabled() != enabled) view.setEnabled(enabled);
            outer.setVisibility(p[4] != 0 ? View.VISIBLE : View.GONE);
            layout(palette, p);
            // clickable 表示有额外点击回调，不能把开关、编辑器等自身的交互关掉。
            boolean bind = p[11] != 0 || kind.equals("Button") || kind.equals("ResetButton");
            if (bind != clickBound) {
                clickBound = bind;
                view.setOnClickListener(bind ? v -> emit(3, 0, null, null) : null);
                view.setClickable(bind || originalClickable);
            }
            if (caption != null && (previous == null || previous[10] != p[10])) {
                if (p[10] > 0) caption.setTextSize(p[10]);
                else if (previous != null) caption.setTextSize(TypedValue.COMPLEX_UNIT_PX, defaultSize);
            }
            int value = p[0];
            label = text;
            switch (kind) {
                case "TextView": case "Button": case "ResetButton": case "Switch": case "CheckBox":
                    if (!TextUtils.equals(caption.getText(), text)) caption.setText(text);
                    if (view instanceof CompoundButton) {
                        CompoundButton button = (CompoundButton) view;
                        if (button.isChecked() != (value != 0)) button.setChecked(value != 0);
                    }
                    break;
                case "Slider": {
                    Slider slider = (Slider) view;
                    if (slider.getValueFrom() != p[1]) slider.setValueFrom(p[1]);
                    if (slider.getValueTo() != p[2]) slider.setValueTo(p[2]);
                    if (slider.getValue() != value) slider.setValue(value);
                    slider.setContentDescription(text);
                    caption.setEnabled(enabled);
                    showValue(value);
                    break;
                }
                case "ProgressBar": {
                    LinearProgressIndicator progress = (LinearProgressIndicator) view;
                    if (progress.getMax() != p[2]) progress.setMax(p[2]);
                    progress.setProgressCompat(value, false);
                    break;
                }
                case "EditText": {
                    TextInputLayout field = (TextInputLayout) outer;
                    String hint = options == null || options.length == 0 ? "" : decode(options[0]);
                    if (!TextUtils.equals(field.getHint(), hint)) field.setHint(hint);
                    TextInputEditText input = (TextInputEditText) view;
                    // 原样回写会打断输入法组词；真正替换内容时保留选区和焦点。
                    if (!TextUtils.equals(input.getText(), text)) {
                        int start = input.getSelectionStart(), end = input.getSelectionEnd();
                        input.setText(text);
                        int length = input.length();
                        if (previous == null || start < 0 || end < 0) input.setSelection(length);
                        else input.setSelection(Math.min(start, length), Math.min(end, length));
                    }
                    break;
                }
                case "RadioGroup": case "Dropdown": case "Tabs":
                    select(options, value, enabled, p[10]);
                    break;
                case "Canvas": case "JavaView": view.invalidate(); break;
            }
            previous = p;
        }

        void layout(Palette palette, int[] p) {
            if (p[8] >= 0 && (previous == null || previous[8] != p[8])) {
                int pad = palette.dp(p[8]);
                if (kind.equals("Card")) ((MaterialCardView) view).setContentPadding(pad, pad, pad, pad);
                else view.setPadding(pad, pad, pad, pad);
            }
            if (previous != null && previous[5] == p[5] && previous[6] == p[6]
                    && previous[7] == p[7] && previous[9] == p[9]) return;
            ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) outer.getLayoutParams();
            lp.width = p[5] < 0 ? p[5] : palette.dp(p[5]);
            lp.height = p[6] < 0 ? p[6] : palette.dp(p[6]);
            if (lp instanceof LinearLayout.LayoutParams) ((LinearLayout.LayoutParams) lp).weight = p[7] / 1000f;
            int margin = palette.dp(p[9]);
            lp.setMargins(margin, margin, margin, margin);
            outer.setLayoutParams(lp);
        }

        void select(byte[][] options, int index, boolean enabled, int size) {
            String[] names = new String[options.length];
            for (int i = 0; i < names.length; i++) names[i] = decode(options[i]);
            boolean changed = !Arrays.equals(choices, names);
            choices = names;
            boolean resize = previous == null || previous[10] != size;
            if (view instanceof RadioGroup) {
                RadioGroup group = (RadioGroup) view;
                if (changed) {
                    group.clearCheck();
                    group.removeAllViews();
                    for (String name : names) {
                        MaterialRadioButton button = new MaterialRadioButton(view.getContext());
                        button.setId(View.generateViewId());
                        button.setText(name);
                        defaultSize = button.getTextSize();
                        group.addView(button, new RadioGroup.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
                    }
                }
                for (int i = 0; i < names.length; i++) {
                    TextView button = (TextView) group.getChildAt(i);
                    button.setEnabled(enabled);
                    if (changed || resize) {
                        if (size > 0) button.setTextSize(size);
                        else button.setTextSize(TypedValue.COMPLEX_UNIT_PX, defaultSize);
                    }
                }
                int checked = group.getChildAt(index).getId();
                if (group.getCheckedRadioButtonId() != checked) group.check(checked);
            } else if (view instanceof TabLayout) {
                TabLayout tabs = (TabLayout) view;
                if (changed) {
                    tabs.removeAllTabs();
                    for (String name : names) tabs.addTab(tabs.newTab().setText(name), false);
                }
                ViewGroup strip = (ViewGroup) tabs.getChildAt(0);
                for (int i = 0; i < names.length; i++) {
                    strip.getChildAt(i).setEnabled(enabled);
                    TabLayout.Tab tab = tabs.getTabAt(i);
                    if (changed || resize) {
                        if (size > 0) {
                            MaterialTextView title = new MaterialTextView(tabs.getContext());
                            title.setText(names[i]);
                            title.setTextSize(size);
                            title.setTextColor(tabs.getTabTextColors());
                            tab.setCustomView(title);
                        } else if (!changed) tab.setCustomView((View) null);
                    }
                }
                if (tabs.getSelectedTabPosition() != index) tabs.selectTab(tabs.getTabAt(index));
            } else {
                MaterialAutoCompleteTextView menu = (MaterialAutoCompleteTextView) view;
                if (changed) menu.setSimpleItems(names);
                if (!TextUtils.equals(menu.getText(), names[index])) menu.setText(names[index], false);
            }
        }
    }

    public static void dialog(long generation, byte[] title, byte[] message, byte[] positive,
                              byte[] negative, long task) {
        requireMain();
        Mount m = active(generation);
        if (m == null) return;
        if (m.prompt != null) m.prompt.cancel();
        Prompt prompt = new Prompt(generation, task);
        m.prompt = prompt;
        try {
            MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(m.theme);
            builder.setTitle(decode(title)).setMessage(decode(message))
                    .setPositiveButton(decode(positive), (d, which) -> prompt.finish(true));
            String cancel = decode(negative);
            if (!cancel.isEmpty()) builder.setNegativeButton(cancel, null);
            prompt.show(builder.create());
        } catch (RuntimeException | LinkageError ex) {
            prompt.cancel();
            throw ex;
        }
    }

    private static final class Prompt {
        final long generation, task;
        Dialog dialog;
        boolean done;

        Prompt(long generation, long task) {
            this.generation = generation;
            this.task = task;
        }

        void show(Dialog d) {
            dialog = d;
            d.setOnDismissListener(ignored -> finish(false));
            Window window = d.getWindow();
            // 先隐藏系统栏再接管焦点，避免切到对话框时闪出导航栏。
            window.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
            View decor = window.getDecorView();
            decor.getViewTreeObserver().addOnWindowFocusChangeListener(focused -> {
                if (focused) immersive(window);
            });
            d.show();
            immersive(window);
            window.clearFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
        }

        void finish(boolean accepted) {
            if (done) return;
            done = true;
            Mount m = active(generation);
            if (m != null && m.prompt == this) m.prompt = null;
            if (task != 0) signal(generation, task, accepted ? 8 : 9, 0, null, null);
        }

        void cancel() {
            finish(false);
            if (dialog != null) dialog.dismiss();
        }

        static void immersive(Window window) {
            WindowInsetsControllerCompat bars = androidx.core.view.WindowCompat.getInsetsController(
                    window, window.getDecorView());
            bars.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            bars.hide(WindowInsetsCompat.Type.systemBars());
        }
    }
}
