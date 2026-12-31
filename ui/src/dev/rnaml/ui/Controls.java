package dev.rnaml.ui;

import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.ClipDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.*;

/** 向当前纵向内容区顺序添加控件，返回真实系统 View，便于继续定制。 */
public final class Controls {
    public interface Change { void set(int value); }
    public interface Toggle { void set(boolean value); }
    private final LinearLayout body;
    public final Palette theme;
    private final ColorStateList tint;

    public Controls(LinearLayout body, Palette p) {
        this.body = body;
        theme = p;
        tint = new ColorStateList(new int[][]{{android.R.attr.state_checked}, {}}, new int[]{p.primary,p.outline});
    }
    public <T extends View> T add(T view) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1,-2);
        if (body.getChildCount() > 0) lp.topMargin = theme.unit(6);
        body.addView(view,lp);
        return view;
    }
    TextView label(String s, int sp, int color) {
        TextView t = new TextView(theme.context);
        t.setText(s);
        t.setTextColor(color);
        t.setTextSize(sp * theme.font);
        t.setGravity(Gravity.CENTER_VERTICAL);
        return t;
    }
    public TextView text(String s) { return add(label(s,14,theme.ink)); }
    public TextView section(String s) {
        TextView t = label(s,14,theme.primary);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(0,theme.unit(6),0,0);
        return add(t);
    }
    public TextView row(String key, String value) {
        LinearLayout row = new LinearLayout(theme.context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(theme.unit(42));
        row.setBackground(theme.round(theme.container,12));
        int pad = theme.unit(12);
        row.setPadding(pad,pad/2,pad,pad/2);
        row.addView(label(key,14,theme.muted),new LinearLayout.LayoutParams(0,-2,0.9f));
        TextView t = label(value,14,theme.ink);
        t.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        row.addView(t,new LinearLayout.LayoutParams(0,-2,1.3f));
        add(row);
        return t;
    }
    Button button(String title, boolean primary, Runnable action) {
        Button b = new Button(theme.context,null,0);
        b.setAllCaps(false);
        b.setGravity(Gravity.CENTER);
        b.setTextSize(15 * theme.font);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setText(title);
        b.setStateListAnimator(null);
        b.setMinWidth(0);
        b.setMinimumWidth(theme.dp(48));
        b.setMinimumHeight(theme.dp(48));
        b.setPadding(theme.unit(8),theme.unit(8),theme.unit(8),theme.unit(8));
        b.setTextColor(new ColorStateList(new int[][]{{-android.R.attr.state_enabled},{}},
                new int[]{theme.muted,primary ? theme.onPrimary : theme.primary}));
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{-android.R.attr.state_enabled},theme.round(theme.container,28));
        states.addState(new int[]{},theme.ripple(primary ? theme.primary : theme.selected,28));
        b.setBackground(states);
        b.setOnClickListener(v -> action.run());
        return b;
    }
    public Button action(String title, boolean primary, Runnable action) { return add(button(title,primary,action)); }

    private void compound(CompoundButton b, String title, boolean checked) {
        b.setText(title);
        b.setTextColor(theme.ink);
        b.setTextSize(15 * theme.font);
        b.setMinHeight(theme.dp(48));
        b.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        b.setChecked(checked);
        b.setBackground(theme.ripple(0,12));
    }
    public CheckBox check(String name, boolean checked, Toggle change) {
        CheckBox b = new CheckBox(theme.context);
        compound(b,name,checked);
        b.setButtonTintList(tint);
        b.setOnCheckedChangeListener((v,on) -> change.set(on));
        return add(b);
    }
    private StateListDrawable switchPart(int on, int off, int w, int h) {
        StateListDrawable d = new StateListDrawable();
        for (boolean active : new boolean[]{true,false}) {
            GradientDrawable shape = theme.round(active ? on : off,24);
            shape.setSize(theme.dp(w),theme.dp(h));
            d.addState(new int[]{active ? android.R.attr.state_checked : -android.R.attr.state_checked},shape);
        }
        return d;
    }
    public Switch toggle(String name, boolean checked, Toggle change) {
        Switch b = new Switch(theme.context);
        compound(b,name,checked);
        b.setShowText(false);
        b.setSplitTrack(false);
        b.setSwitchMinWidth(theme.dp(48));
        b.setSwitchPadding(theme.dp(8));
        b.setTrackDrawable(switchPart(theme.primary, theme.outline,48,26));
        b.setThumbDrawable(switchPart(theme.onPrimary,theme.surface,24,24));
        b.setOnCheckedChangeListener((v,on) -> change.set(on));
        return add(b);
    }
    public RadioGroup radio(String[] names, int selected, Change change) {
        RadioGroup group = new RadioGroup(theme.context);
        group.setOrientation(LinearLayout.VERTICAL);
        for (int i=0; i<names.length; i++) {
            RadioButton b = new RadioButton(theme.context);
            b.setId(View.generateViewId());
            compound(b,names[i],false);
            b.setButtonTintList(tint);
            group.addView(b,new RadioGroup.LayoutParams(-1,-2));
            if (i == selected) group.check(b.getId());
        }
        group.setOnCheckedChangeListener((g,id) -> { if (id != View.NO_ID) change.set(g.indexOfChild(g.findViewById(id))); });
        return add(group);
    }
    public EditText input(String hint, String initial) {
        EditText input = new EditText(theme.context);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setSingleLine();
        input.setMinHeight(theme.dp(48));
        input.setHint(hint);
        input.setText(initial);
        input.setTextColor(theme.ink);
        input.setHintTextColor(theme.muted);
        input.setTextSize(16 * theme.font);
        input.setBackground(theme.round(theme.container,14));
        int pad = theme.unit(12);
        input.setPadding(pad,pad,pad,pad);
        return add(input);
    }
    private LayerDrawable track() {
        GradientDrawable bg = theme.round(theme.selected,8), line = theme.round(theme.primary,8);
        bg.setSize(theme.dp(64),theme.dp(6));
        line.setSize(theme.dp(64),theme.dp(6));
        LayerDrawable d = new LayerDrawable(new Drawable[]{bg, new ClipDrawable(line,Gravity.START,ClipDrawable.HORIZONTAL)});
        d.setId(0,android.R.id.background);
        d.setId(1,android.R.id.progress);
        return d;
    }
    public ProgressBar progress(int max, int position) {
        ProgressBar b = new ProgressBar(theme.context,null,android.R.attr.progressBarStyleHorizontal);
        b.setIndeterminate(false);
        b.setProgressDrawable(track());
        b.setMax(max);
        b.setProgress(position);
        add(b).getLayoutParams().height = theme.dp(8);
        return b;
    }
    public SeekBar slider(String name, int low, int high, int initial, String unit, Change live, Change commit) {
        TextView t = text(name + "   " + initial + unit);
        SeekBar b = new SeekBar(theme.context);
        b.setMax(high-low);
        b.setProgressDrawable(track());
        b.setSplitTrack(false);
        GradientDrawable thumb = theme.round(theme.primary,20);
        thumb.setSize(theme.dp(10),theme.dp(28));
        b.setThumb(thumb);
        b.setPadding(theme.dp(10),0,theme.dp(10),0);
        b.setProgress(initial-low);
        b.setContentDescription(name);
        b.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            boolean tracking;
            @Override public void onStartTrackingTouch(SeekBar bar) { tracking = true; }
            @Override public void onProgressChanged(SeekBar bar, int n, boolean user) {
                t.setText(name + "   " + (n+low) + unit);
                if (!user) return;
                live.set(n+low);
                if (!tracking) commit.set(n+low);
            }
            @Override public void onStopTrackingTouch(SeekBar bar) { tracking = false; commit.set(bar.getProgress()+low); }
        });
        add(b).getLayoutParams().height = theme.dp(48);
        return b;
    }
}
