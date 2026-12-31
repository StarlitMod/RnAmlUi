package dev.rnaml.ui;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.Window;
import android.view.WindowInsets;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;

/** Activity 内的非模态面板。外层不消费空白区域的触摸事件。 */
public final class Panel extends FrameLayout {
    public final Ui runtime;
    public final SharedPreferences preferences;
    private final Activity activity;
    private final String[] tabs;
    private Palette p;
    private Mark bubble;
    private LinearLayout sheet;
    private ScrollView scroll;
    private Controls controls;
    private Dialog dialog;
    private int tab;
    private float x, y;

    Panel(Activity a, Ui ui) {
        super(a);
        activity = a;
        runtime = ui;
        tabs = ui.page.tabs();
        preferences = a.getSharedPreferences("rnui." + ui.page.getClass().getName(), Context.MODE_PRIVATE);
        x = preferences.getFloat("x",0.94f);
        y = preferences.getFloat("y",0.36f);
        setSaveFromParentEnabled(false);
        setLayoutDirection(LAYOUT_DIRECTION_LTR);
        create(false,0);
    }
    public Controls controls() { return controls; }
    public Palette palette() { return p; }

    private void create(boolean expand, int offset) {
        removeAllViews();
        boolean night = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        p = new Palette(activity, preferences.getBoolean("dark",night), preferences.getInt("accent",0),
                preferences.getInt("size",100)/100f, preferences.getInt("font",100)/100f);
        bubble = new Mark(p,false,"展开" + runtime.page.title());
        bubble.setOnClickListener(v -> open());
        bubble.setOnTouchListener(new Drag(bubble));
        addView(bubble,new LayoutParams(-2,-2));
        resizeBubble(preferences.getInt("bubble",44));
        sheet = new LinearLayout(p.context);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setClickable(true);
        sheet.setFocusableInTouchMode(true);
        sheet.setBackground(p.round(p.surface,26));
        sheet.getBackground().setAlpha(preferences.getInt("opacity",98)*255/100);
        int pad = p.unit(14);
        sheet.setPadding(pad,p.unit(6),pad,pad);
        addView(sheet,new LayoutParams(-2,-2));
        scroll = new ScrollView(p.context);
        LinearLayout content = new LinearLayout(p.context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(0,p.unit(6),0,p.unit(4));
        controls = new Controls(content,p);
        LinearLayout header = new LinearLayout(p.context);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = controls.label(runtime.page.title(),19,p.ink);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setPadding(p.unit(6),0,0,0);
        title.setOnTouchListener(new Drag(sheet));
        header.addView(title,new LinearLayout.LayoutParams(0,-1,1));
        Mark close = new Mark(p,true,"收起面板");
        close.setOnClickListener(v -> collapse());
        header.addView(close,new LinearLayout.LayoutParams(p.dp(48),p.dp(48)));
        sheet.addView(header,new LinearLayout.LayoutParams(-1,-2));
        if (tabs.length > 1) {
            HorizontalScrollView rail = new HorizontalScrollView(p.context);
            rail.setFillViewport(true);
            rail.setHorizontalScrollBarEnabled(false);
            LinearLayout nav = new LinearLayout(p.context);
            for (int i=0; i<tabs.length; ++i) {
                final int index = i;
                Button b = controls.button(tabs[i],false,() -> { if (tab != index) { tab = index; refresh(0); } });
                b.setSingleLine();
                b.setSelected(i == tab);
                b.setBackground(p.ripple(i == tab ? p.selected : p.container, i == tab ? 26 : 12));
                b.setTextColor(i == tab ? p.primary : p.muted);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2,-2,1);
                if (i != 0) lp.leftMargin = p.dp(3);
                nav.addView(b,lp);
                if (i == tab) b.post(() -> rail.scrollTo(Math.max(0,b.getLeft()-(rail.getWidth()-b.getWidth())/2),0));
            }
            rail.addView(nav);
            sheet.addView(rail,new LinearLayout.LayoutParams(-1,-2));
        }
        scroll.addView(content,new ScrollView.LayoutParams(-1,-2));
        sheet.addView(scroll,new LinearLayout.LayoutParams(-1,-2,1));
        sheet.setVisibility(GONE);
        if (expand) {
            open();
            ScrollView view = scroll;
            if (offset != 0) view.post(() -> view.scrollTo(0,offset));
        }
    }
    private void resizeBubble(int n) {
        bubble.diameter = p.dp(n);
        LayoutParams lp = (LayoutParams)bubble.getLayoutParams();
        lp.width = lp.height = Math.max(p.dp(48),bubble.diameter);
        bubble.setLayoutParams(lp);
        bubble.invalidate();
    }
    private void refresh(int offset) {
        release();
        create(true,offset);
    }
    public void refresh() { refresh(scroll.getScrollY()); }
    public void open() {
        setVisibility(VISIBLE);
        if (sheet.getVisibility() == VISIBLE || dialog != null) return;
        Dialog window = runtime.page.createWindow(activity);
        if (window != null) {
            window.setOnDismissListener(d -> { if (dialog == window) dialog = null; });
            window.show();
            dialog = window;
            return;
        }
        LinearLayout content = (LinearLayout)scroll.getChildAt(0);
        if (content.getChildCount() == 0) {
            try { runtime.page.build(this,tab); }
            catch (RuntimeException | LinkageError ex) {
                Log.e(Ui.TAG,"创建页面失败",ex);
                content.removeAllViews();
                controls.text("页面暂时无法打开");
            }
        }
        bubble.setVisibility(GONE);
        sheet.setVisibility(VISIBLE);
        sheet.requestFocus();
        WindowCompat.reveal(sheet);
    }
    public void collapse() {
        release();
        sheet.setVisibility(GONE);
        bubble.setVisibility(VISIBLE);
    }
    void hidePanel() { collapse(); setVisibility(GONE); }
    void release() {
        if (dialog != null) dialog.dismiss();
        if (sheet.findFocus() instanceof EditText) {
            InputMethodManager imm = (InputMethodManager)activity.getSystemService(Context.INPUT_METHOD_SERVICE);
            imm.hideSoftInputFromWindow(getWindowToken(),0);
            sheet.requestFocus();
        }
        sheet.animate().cancel();
    }
    public void message(String value) { Toast.makeText(activity,value,Toast.LENGTH_SHORT).show(); }
    public void confirm(String question, String action, Runnable confirmed) {
        if (dialog != null) return;
        Dialog d = new Dialog(activity,p.dark ? android.R.style.Theme_Material_Dialog : android.R.style.Theme_Material_Light_Dialog);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout body = new LinearLayout(p.context);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setBackground(p.round(p.surface,26));
        int pad = p.unit(20);
        body.setPadding(pad,pad,pad,pad);
        Controls c = new Controls(body,p);
        c.text(question);
        c.action(action,true,() -> { d.dismiss(); confirmed.run(); });
        c.action("取消",false,d::dismiss);
        d.setContentView(body);
        d.getWindow().setBackgroundDrawable(new ColorDrawable(0));
        d.setOnDismissListener(which -> dialog = null);
        d.setCanceledOnTouchOutside(true);
        d.show();
        dialog = d;
    }
    private void set(String key, int value) {
        preferences.edit().putInt(key,value).apply();
        post(this::refresh);
    }
    /** 内置外观页，设置按入口完整类名隔离。 */
    public void appearance() {
        controls.toggle("深色模式",p.dark,on -> { preferences.edit().putBoolean("dark",on).apply(); post(this::refresh); });
        controls.section("强调色");
        controls.radio(new String[]{"海蓝","薄荷","莓红"},preferences.getInt("accent",0),i -> set("accent",i));
        controls.section("布局");
        controls.slider("入口直径",24,72,preferences.getInt("bubble",44)," dp",this::resizeBubble,
                n -> preferences.edit().putInt("bubble",n).apply());
        controls.slider("面板大小",70,130,preferences.getInt("size",100),"%",n -> {},n -> set("size",n));
        controls.slider("文字大小",80,150,preferences.getInt("font",100),"%",n -> {},n -> set("font",n));
        controls.slider("面板不透明度",80,100,preferences.getInt("opacity",98),"%",
                n -> sheet.getBackground().setAlpha(n*255/100),n -> preferences.edit().putInt("opacity",n).apply());
    }
    @Override public WindowInsets onApplyWindowInsets(WindowInsets insets) {
        Rect r = WindowCompat.safe(insets);
        int margin = p.dp(8);
        setPadding(r.left+margin,r.top+margin,r.right+margin,r.bottom+margin);
        return insets;
    }
    @Override protected void onMeasure(int w, int h) {
        super.onMeasure(w,h);
        if (sheet.getVisibility() != VISIBLE) return;
        int width = Math.max(0,getMeasuredWidth()-getPaddingLeft()-getPaddingRight());
        int height = Math.max(0,getMeasuredHeight()-getPaddingTop()-getPaddingBottom());
        sheet.measure(MeasureSpec.makeMeasureSpec(Math.min(width,p.unit(368)),MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(Math.min(height,p.unit(560)),MeasureSpec.AT_MOST));
    }
    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed,l,t,r,b);
        place(sheet.getVisibility() == VISIBLE ? sheet : bubble);
    }
    private int rangeX(View v) { return Math.max(0,getWidth()-getPaddingLeft()-getPaddingRight()-v.getWidth()); }
    private int rangeY(View v) { return Math.max(0,getHeight()-getPaddingTop()-getPaddingBottom()-v.getHeight()); }
    private void place(View v) {
        v.setTranslationX(x*rangeX(v));
        v.setTranslationY(y*rangeY(v));
    }
    private static float bound(float n) { return Math.max(0,Math.min(1,n)); }
    private final class Drag implements OnTouchListener {
        final View target;
        final int slop = ViewConfiguration.get(activity).getScaledTouchSlop();
        float startX, startY, downX, downY;
        boolean moved, active;
        Drag(View target) { this.target = target; }
        @Override public boolean onTouch(View v, MotionEvent e) {
            int action = e.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                active = true;
                moved = false;
                startX = x; startY = y;
                downX = e.getRawX(); downY = e.getRawY();
                v.setPressed(true);
                return true;
            }
            if (!active) return true;
            if (action == MotionEvent.ACTION_CANCEL || action == MotionEvent.ACTION_POINTER_DOWN) {
                active = false;
                v.setPressed(false);
                x = startX; y = startY; place(target);
            } else if (action == MotionEvent.ACTION_MOVE) {
                float dx = e.getRawX()-downX, dy = e.getRawY()-downY;
                if (dx*dx+dy*dy > slop*slop) moved = true;
                if (moved) {
                    if (rangeX(target) > 0) x = bound(startX+dx/rangeX(target));
                    if (rangeY(target) > 0) y = bound(startY+dy/rangeY(target));
                    place(target);
                }
            } else if (action == MotionEvent.ACTION_UP) {
                active = false;
                v.setPressed(false);
                if (moved) preferences.edit().putFloat("x",x).putFloat("y",y).apply();
                else if (target == bubble) v.performClick();
            }
            return true;
        }
    }
}
