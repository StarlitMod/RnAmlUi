package dev.rnaml.demo;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import dev.rnaml.ui.Controls;
import dev.rnaml.ui.Palette;
import dev.rnaml.ui.MaterialContext;
import dev.rnaml.ui.Ui;
import dev.rnaml.material.R;
import com.google.android.material.button.MaterialButton;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

final class Catalog extends Dialog {
    static final class State {
        int group = -1, sample = -1, homeY, detailY;
        int level = 65, choice;
        boolean enabled = true, saved;
        String text = "";
    }

    enum Item {
        BUTTON("按钮", "点击按钮执行一项操作。用填充色突出页面中最重要的操作。", "填充按钮", "浅色按钮", "描边按钮", "文字按钮"),
        FAB("浮动操作按钮", "突出当前页面最常用的操作，例如添加一项内容。", "添加按钮", "带文字的浮动按钮"),
        CARD("卡片", "把同一主题的内容和操作放在一起。", "填充卡片", "描边卡片"),
        CHECK("复选框", "从一组选项中选择任意多项。", "多选", "全选"),
        SWITCH("开关", "立刻开启或关闭一项设置。", "独立开关", "联动开关"),
        RADIO("单选按钮", "从一组互斥的选项中选出一项。", "竖排单选", "横排单选"),
        SLIDER("滑动条", "在一个范围内连续调节数值，或按固定步长选择。", "连续滑动条", "分级滑动条"),
        PROGRESS("进度指示器", "表示操作的完成比例，或提示操作还在进行。", "线形进度", "环形进度"),
        FIELD("输入框", "输入和编辑文字，必要时显示辅助信息。", "单行输入", "字数限制"),
        DIALOG("对话框", "在继续之前，请用户做出选择或确认。", "确认操作", "选择一项"),
        CHIP("标签", "用紧凑的选项筛选内容或选择一个类别。", "筛选标签", "单选标签"),
        TABS("选项卡", "在同一层级的内容之间切换。", "双选项卡", "三选项卡"),
        LIST("列表", "按顺序浏览相关内容，点按一行展开详情。", "单行列表", "双行列表"),
        MENU("菜单", "在触发操作的位置附近展示一组命令。", "排序菜单", "更多操作"),
        SNACK("消息条", "短暂显示操作结果，可附带一次撤销操作。", "简短消息", "撤销操作"),
        TYPE("文字样式", "通过字号与字重区分标题、正文和标签。", "标题与正文", "字号对照");

        final String title, description;
        final String[] examples;
        String[] samples(MaterialContext context) {
            int id;
            switch (this) {
                case BUTTON: id=R.array.buttons; break;
                case FIELD: id=R.array.fields; break;
                case CHECK: id=R.array.checks; break;
                case PROGRESS: id=R.array.progress_types; break;
                case SLIDER: id=R.array.sliders; break;
                case DIALOG: id=R.array.dialogs; break;
                default: return examples;
            }
            return context.getResources().getStringArray(id);
        }
        Item(String title, String description, String... examples) {
            this.title = title;
            this.description = description;
            this.examples = examples;
        }
    }

    final Activity activity;
    final State state;
    final boolean standalone;
    private final SharedPreferences prefs;
    private FrameLayout root;
    private ScrollView scroll;
    private View sheet;
    Palette p;
    MaterialContext material;
    int radius(int dp) { return Math.round(p.dp(dp) * new float[]{0, .36f, 1}[shape]); }
    private float font;
    private int mode, color, size, shape;
    private Dialog child;

    Catalog(Activity activity, State state, boolean standalone) {
        super(activity, android.R.style.Theme_Material_Light_NoActionBar);
        this.activity = activity;
        this.state = state;
        this.standalone = standalone;
        prefs = activity.getSharedPreferences("dev.rnaml.demo.catalog", 0);
        mode = prefs.getInt("mode", 0);
        color = prefs.getInt("color", 0);
        size = prefs.getInt("size", 1);
        shape = prefs.getInt("shape", 2);
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Window w = getWindow();
        w.setLayout(MATCH_PARENT, MATCH_PARENT);
        w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        w.setStatusBarColor(0);
        w.setNavigationBarColor(0);
        if (android.os.Build.VERSION.SDK_INT >= 30) w.setDecorFitsSystemWindows(false);
        immersive(w);
        root = new FrameLayout(getContext());
        root.setOnApplyWindowInsetsListener((v, i) -> {
            v.setPadding(i.getSystemWindowInsetLeft(), i.getSystemWindowInsetTop(),
                    i.getSystemWindowInsetRight(), i.getSystemWindowInsetBottom());
            return i;
        });
        setContentView(root);
        render(false);
    }

    private static void immersive(Window window) {
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController bars = window.getDecorView().getWindowInsetsController();
            if (bars != null) {
                bars.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                bars.hide(WindowInsets.Type.systemBars());
            }
        } else {
            View decor = window.getDecorView();
            decor.setSystemUiVisibility(decor.getSystemUiVisibility() | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
        }
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (focused) immersive(getWindow());
    }

    @Override protected void onStop() {
        if (child != null) child.dismiss();
        remember();
        super.onStop();
    }

    private void remember() {
        if (scroll == null) return;
        if (state.group < 0) state.homeY = scroll.getScrollY();
        else if (state.sample < 0) state.detailY = scroll.getScrollY();
    }

    private void go(int group, int sample) {
        remember();
        if (group != state.group) state.detailY = 0;
        state.group = group;
        state.sample = sample;
        render(false);
    }

    @Override public void onBackPressed() {
        if (sheet != null) { root.removeView(sheet); sheet = null; }
        else if (state.sample >= 0) go(state.group, -1);
        else if (state.group >= 0) go(-1, -1);
        else if (standalone) activity.finish();
        else dismiss();
    }

    int dp(int n) { return p.dp(n); }
    LinearLayout box(boolean horizontal) {
        LinearLayout l = new LinearLayout(p.context);
        l.setOrientation(horizontal ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }
    TextView label(String s, int sp, int ink) {
        TextView t = new TextView(p.context);
        t.setText(s);
        t.setTextSize(sp * font);
        t.setTextColor(ink);
        t.setGravity(Gravity.CENTER_VERTICAL);
        return t;
    }
    GradientDrawable border(int bg, int radius) {
        GradientDrawable d = p.round(bg, radius);
        d.setStroke(Math.max(1,dp(1)), (p.outline & 0xffffff) | 0x66000000);
        return d;
    }
    void click(View v, Runnable action) {
        v.setFocusable(true);
        v.setOnClickListener(b -> action.run());
        if (v.getBackground() != null) {
            v.setBackground(new android.graphics.drawable.RippleDrawable(
                    android.content.res.ColorStateList.valueOf(p.dark ? 0x30ffffff : 0x25182745), v.getBackground(), null));
        }
    }
    private void icon(LinearLayout bar, int id, String name, Runnable action) {
        View v = new Preview(p, id);
        v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        v.setContentDescription(name);
        v.setBackground(p.round(p.primary, 24));
        click(v, action);
        bar.addView(v, dp(48), dp(48));
    }
    private void render(boolean picker) {
        if (getCurrentFocus() instanceof EditText) {
            InputMethodManager imm = (InputMethodManager)activity.getSystemService(Activity.INPUT_METHOD_SERVICE);
            imm.hideSoftInputFromWindow(root.getWindowToken(), 0);
        }
        boolean night = (activity.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        font = new float[]{0.88f, 1, 1.18f}[size];
        p = new Palette(activity, mode == 0 ? night : mode == 2, color, 1, font, new float[]{0, .36f, 1}[shape]);
        if (material == null || picker) {
            material = new MaterialContext(activity, p.dark, color);
            if (MaterialButton.class.getClassLoader() != Ui.class.getClassLoader())
                throw new IllegalStateException("组件与页面加载器不一致");
            android.util.Log.i("RnAmlUi", MaterialButton.class.getName() + " / " +
                    material.getResources().getResourcePackageName(R.style.RnDay));
        }
        root.removeAllViews();
        sheet = null;
        root.setBackgroundColor(p.primary);
        immersive(getWindow());
        LinearLayout page = box(false), bar = box(true);
        root.addView(page, MATCH_PARENT, MATCH_PARENT);
        page.setBackgroundColor(p.surface);
        bar.setBackgroundColor(p.primary);
        bar.setMinimumHeight(dp(60));
        bar.setPadding(dp(4),0,dp(4),0);
        Item item = state.group < 0 ? null : Item.values()[state.group];
        if (item != null) icon(bar, -1, "返回", this::onBackPressed);
        String title = item == null ? "Rn UI Catalog" : state.sample < 0 ? item.title : item.samples(material)[state.sample];
        TextView name = label(title, 21, p.onPrimary);
        name.setTypeface(Typeface.create("sans-serif-medium", 0));
        name.setPadding(dp(item == null ? 16 : 6), dp(6), 0, dp(6));
        bar.addView(name, new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1));
        icon(bar, -2, "主题", this::picker);
        icon(bar, -3, "更多", () -> menu(bar.getChildAt(bar.getChildCount()-1), item));
        page.addView(bar, MATCH_PARENT, WRAP_CONTENT);
        scroll = new ScrollView(p.context);
        scroll.setFillViewport(true);
        page.addView(scroll, new LinearLayout.LayoutParams(MATCH_PARENT, 0, 1));
        LinearLayout body = box(false);
        body.setGravity(Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        body.setFocusableInTouchMode(true);
        scroll.addView(body, MATCH_PARENT, WRAP_CONTENT);
        if (item == null) grid(body);
        else {
            int w = Math.min(560, activity.getResources().getConfiguration().screenWidthDp);
            LinearLayout content = box(false);
            content.setPadding(dp(20), dp(20), dp(20), dp(24));
            body.addView(content, dp(w), WRAP_CONTENT);
            if (state.sample < 0) detail(content, item);
            else {
                body.setGravity(Gravity.CENTER);
                content.setGravity(Gravity.CENTER);
                Examples.build(this, content, item, state.sample);
            }
        }
        int y = item == null ? state.homeY : state.sample < 0 ? state.detailY : 0;
        ScrollView view = scroll;
        if (y > 0) view.post(() -> view.scrollTo(0, y));
        if (picker) picker();
    }

    private void grid(LinearLayout body) {
        Configuration cfg = activity.getResources().getConfiguration();
        int columns = Math.max(1, Math.min(6, (int)(cfg.screenWidthDp / (156 * Math.max(1, cfg.fontScale * font)))));
        int divider = (p.outline & 0xffffff) | 0x45000000;
        LinearLayout row = null;
        for (Item item : Item.values()) {
            if (item.ordinal() % columns == 0) {
                row = box(true);
                row.setWeightSum(columns);
                row.setBaselineAligned(false);
                body.addView(row, MATCH_PARENT, WRAP_CONTENT);
            }
            LinearLayout tile = box(false);
            tile.setGravity(Gravity.CENTER_HORIZONTAL);
            tile.setPadding(dp(16),dp(12),dp(16),dp(13));
            tile.setBackgroundColor(p.surface);
            tile.addView(new Preview(p,item.ordinal()), MATCH_PARENT,dp(126));
            TextView t = label(item.title, 15, p.ink);
            tile.addView(t,MATCH_PARENT,WRAP_CONTENT);
            click(tile, () -> go(item.ordinal(), -1));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, MATCH_PARENT, 1);
            lp.rightMargin = item.ordinal() % columns == columns-1 ? 0 : 1;
            lp.bottomMargin = 1;
            row.setBackgroundColor(divider);
            row.addView(tile, lp);
        }
    }

    private void detail(LinearLayout l, Item item) {
        l.addView(new Preview(p,item.ordinal()),MATCH_PARENT,dp(155));
        Controls c = new Controls(l,p);
        c.section("用途");
        c.text(item.description).setLineSpacing(dp(4),1);
        c.section("示例").setPadding(0,dp(20),0,dp(6));
        String[] samples = item.samples(material);
        for (int i=0; i<samples.length; i++) {
            final int index = i;
            LinearLayout link = box(true);
            link.setMinimumHeight(dp(68));
            link.setPadding(dp(18),dp(12),dp(12),dp(12));
            link.setBackground(border(p.surface,14));
            link.addView(label(samples[i],16,p.ink),new LinearLayout.LayoutParams(0,WRAP_CONTENT,1));
            link.addView(new Preview(p,-4),dp(24),dp(24));
            click(link,() -> go(item.ordinal(),index));
            c.add(link);
        }
    }

    private void picker() {
        FrameLayout scrim = new FrameLayout(p.context);
        scrim.setBackgroundColor(0x55000000);
        scrim.setOnClickListener(v -> onBackPressed());
        ScrollView list = new ScrollView(p.context);
        list.setBackground(p.round(p.surface,24));
        list.setClickable(true);
        LinearLayout l = box(false);
        l.setPadding(dp(20),dp(14),dp(20),dp(20));
        list.addView(l);
        l.addView(label("主题",22,p.ink));
        options(l,"显示模式",new String[]{"跟随系统","浅色","深色"},mode,i -> mode=i);
        options(l,"强调色",new String[]{"海蓝","薄荷","莓红"},color,i -> color=i);
        options(l,"文字大小",new String[]{"小","标准","大"},size,i -> size=i);
        options(l,"形状",new String[]{"直角","微圆","圆润"},shape,i -> shape=i);
        new Controls(l,p).action("完成",true,this::onBackPressed);
        int width = activity.getResources().getConfiguration().screenWidthDp >= 560 ? dp(540) : MATCH_PARENT;
        scrim.addView(list,new FrameLayout.LayoutParams(width,WRAP_CONTENT,Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));
        root.addView(scrim,MATCH_PARENT,MATCH_PARENT);
        sheet = scrim;
    }

    private void options(LinearLayout l,String title,String[] labels,int selected,Controls.Change set) {
        TextView section = label(title,14,p.muted);
        section.setPadding(0,dp(12),0,dp(6));
        l.addView(section);
        LinearLayout line = box(true);
        l.addView(line,MATCH_PARENT,WRAP_CONTENT);
        for (int i=0; i<labels.length; i++) {
            int n=i;
            TextView b = label(labels[i],14,i==selected ? p.onPrimary : p.ink);
            b.setGravity(Gravity.CENTER);
            b.setSelected(i==selected);
            b.setMinHeight(dp(48));
            b.setBackground(p.round(i==selected ? p.primary : p.container,24));
            click(b,() -> { set.set(n); saveTheme(true); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,WRAP_CONTENT,1);
            if (i>0) lp.leftMargin=dp(4);
            line.addView(b,lp);
        }
    }
    private void saveTheme(boolean picker) {
        remember();
        prefs.edit().putInt("mode",mode).putInt("color",color).putInt("shape",shape).putInt("size",size).apply();
        material = null;
        render(picker);
    }
    private void menu(View anchor, Item item) {
        PopupMenu menu = new PopupMenu(p.context,anchor);
        if (item != null) menu.getMenu().add("组件目录").setOnMenuItemClickListener(i -> { go(-1,-1); return true; });
        menu.getMenu().add("恢复默认主题").setOnMenuItemClickListener(i -> {
            mode=color=0; size=1; shape=2; saveTheme(false); return true;
        });
        menu.getMenu().add("查看设计参考").setOnMenuItemClickListener(i -> {
            try { activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://m3.material.io/blog/jetpack-compose-catalog"))); }
            catch (android.content.ActivityNotFoundException e) { Toast.makeText(activity,"未找到浏览器",0).show(); }
            return true;
        });
        menu.getMenu().add("关闭目录").setOnMenuItemClickListener(i -> { dismiss(); return true; });
        menu.show();
    }
    void present(Dialog dialog) {
        child = dialog;
        dialog.setOnDismissListener(d -> { if (child == d) child=null; });
        immersive(dialog.getWindow());
        dialog.show();
        immersive(dialog.getWindow());
    }
}
