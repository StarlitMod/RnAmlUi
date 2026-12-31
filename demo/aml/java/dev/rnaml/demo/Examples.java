package dev.rnaml.demo;

import android.content.Context;
import android.text.*;
import android.util.TypedValue;
import android.view.*;
import android.widget.*;
import androidx.appcompat.widget.PopupMenu;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.checkbox.MaterialCheckBox;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.floatingactionbutton.*;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.progressindicator.*;
import com.google.android.material.radiobutton.MaterialRadioButton;
import com.google.android.material.slider.*;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.tabs.TabLayout;
import com.google.android.material.textfield.*;
import com.google.android.material.textview.MaterialTextView;
import dev.rnaml.material.R;
import dev.rnaml.ui.Ui;

import static android.view.ViewGroup.LayoutParams.*;

final class Examples {
    private final Catalog app;
    private final Catalog.State state;
    private final LinearLayout body;
    private final Context ctx;

    Examples(Catalog app, LinearLayout body) {
        this.app=app;
        this.body=body;
        this.state=app.state;
        ctx=app.material;
    }

    private String[] array(int res) { return ctx.getResources().getStringArray(res); }
    private <T extends View> T add(T view, int width) {
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(width,WRAP_CONTENT);
        lp.topMargin=app.dp(12);
        body.addView(view,lp);
        return view;
    }
    private MaterialTextView output() {
        MaterialTextView t=add(new MaterialTextView(ctx),MATCH_PARENT);
        t.setGravity(Gravity.CENTER);
        return t;
    }
    private MaterialButton button(int title, View.OnClickListener click) {
        MaterialButton b=add(new MaterialButton(ctx),WRAP_CONTENT);
        b.setText(title);
        b.setOnClickListener(click);
        return b;
    }
    private MaterialSwitch toggle(int title, boolean on) {
        MaterialSwitch s=add(new MaterialSwitch(ctx),MATCH_PARENT);
        s.setText(title);
        s.setChecked(on);
        return s;
    }
    private void style(View view) {
        if (view instanceof TextView) {
            TextView t=(TextView)view;
            t.setTextSize(TypedValue.COMPLEX_UNIT_PX,t.getTextSize()*app.p.font);
            if (t.isClickable()) t.setMinHeight(Math.max(t.getMinHeight(),app.dp(48)));
        }
        if (view instanceof MaterialButton && !(view.getParent() instanceof MaterialButtonToggleGroup))
            ((MaterialButton)view).setCornerRadius(app.radius(24));
        if (view instanceof ViewGroup) {
            ViewGroup g=(ViewGroup)view;
            for(int i=0;i<g.getChildCount();i++) style(g.getChildAt(i));
        }
    }
    static void build(Catalog app, LinearLayout body, Catalog.Item item, int index) {
        Examples demo=new Examples(app,body);
        demo.show(item,index);
        demo.style(body);
    }
    private void show(Catalog.Item item,int index) {
        boolean second=index==1;
        switch (item) {
            case BUTTON: buttons(index); break;
            case FAB: {
                TextView count=output();
                count.setText(ctx.getString(R.string.count_items,Ui.event(0,0)));
                View fab;
                if(second) {
                    ExtendedFloatingActionButton b=new ExtendedFloatingActionButton(ctx);
                    b.setText(R.string.add);
                    b.setIconResource(R.drawable.catalog_add);
                    fab=b;
                } else {
                    FloatingActionButton b=new FloatingActionButton(ctx);
                    b.setImageResource(R.drawable.catalog_add);
                    b.setContentDescription(ctx.getString(R.string.add));
                    fab=b;
                }
                add(fab,WRAP_CONTENT).setOnClickListener(v -> count.setText(ctx.getString(R.string.count_items,Ui.event(1,1))));
                break;
            }
            case CARD: {
                MaterialCardView card=add(new MaterialCardView(ctx),MATCH_PARENT);
                card.setRadius(app.radius(16));
                card.setStrokeWidth(second ? app.dp(1) : 0);
                card.setStrokeColor(app.p.outline);
                card.setCardBackgroundColor(second ? app.p.surface : app.p.container);
                LinearLayout content=new LinearLayout(ctx);
                content.setOrientation(LinearLayout.VERTICAL);
                int pad=app.dp(20);
                content.setPadding(pad,pad,pad,pad);
                card.addView(content);
                for(int id:new int[]{R.string.hike,R.string.meeting,R.string.route,R.string.details}) {
                    MaterialTextView t=new MaterialTextView(ctx);
                    t.setText(id);
                    if(id==R.string.hike) t.setTextSize(22);
                    if(id==R.string.details) t.setTextColor(app.p.primary);
                    if(id==R.string.route) t.setVisibility(View.GONE);
                    t.setPadding(0,app.dp(6),0,app.dp(6));
                    content.addView(t);
                }
                card.setOnClickListener(v -> {
                    boolean open=content.getChildAt(2).getVisibility()!=View.VISIBLE;
                    content.getChildAt(2).setVisibility(open ? View.VISIBLE : View.GONE);
                    ((TextView)content.getChildAt(3)).setText(open ? R.string.collapse : R.string.details);
                });
                break;
            }
            case CHECK: checks(index); break;
            case SWITCH: {
                MaterialSwitch master=toggle(R.string.notifications,state.enabled);
                MaterialSwitch sound=second ? toggle(R.string.sound,true) : null;
                if(sound!=null) sound.setEnabled(state.enabled);
                master.setOnCheckedChangeListener((v,on) -> {
                    state.enabled=on;
                    if(sound!=null) sound.setEnabled(on);
                });
                break;
            }
            case RADIO: {
                RadioGroup group=add(new RadioGroup(ctx),MATCH_PARENT);
                group.setOrientation(second ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
                for(String name:array(R.array.travel)) {
                    MaterialRadioButton radio=new MaterialRadioButton(ctx);
                    radio.setId(View.generateViewId());
                    radio.setText(name);
                    group.addView(radio,new RadioGroup.LayoutParams(second ? 0 : MATCH_PARENT,WRAP_CONTENT,second ? 1 : 0));
                }
                group.check(group.getChildAt(state.choice).getId());
                group.setOnCheckedChangeListener((g,id) -> state.choice=g.indexOfChild(g.findViewById(id)));
                break;
            }
            case SLIDER: case PROGRESS: sliders(item==Catalog.Item.PROGRESS,index); break;
            case FIELD: field(index); break;
            case DIALOG: dialogs(index); break;
            case CHIP: {
                ChipGroup chips=add(new ChipGroup(ctx),MATCH_PARENT);
                chips.setSingleSelection(second);
                chips.setSelectionRequired(second);
                for(String name:array(R.array.topics)) {
                    Chip chip=new Chip(ctx);
                    chip.setText(name);
                    chip.setCheckable(true);
                    chip.setCheckedIconVisible(true);
                    chip.setChipCornerRadius(app.radius(16));
                    chips.addView(chip);
                }
                TextView result=output();
                chips.setOnCheckedStateChangeListener((g,ids) -> {
                    java.util.List<CharSequence> selected=new java.util.ArrayList<>();
                    for(int id:ids) selected.add(((Chip)g.findViewById(id)).getText());
                    result.setText(ids.isEmpty() ? ctx.getString(R.string.all_topics) : TextUtils.join("、",selected));
                });
                chips.check(chips.getChildAt(0).getId());
                break;
            }
            case TABS: {
                TabLayout tabs=add(new TabLayout(ctx),MATCH_PARENT);
                TextView result=output();
                String[] titles=array(R.array.tabs), content=array(R.array.content);
                tabs.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
                    public void onTabSelected(TabLayout.Tab tab) { result.setText(content[tab.getPosition()]); }
                    public void onTabUnselected(TabLayout.Tab tab) {}
                    public void onTabReselected(TabLayout.Tab tab) {}
                });
                for(int i=0;i<index+2;i++) tabs.addTab(tabs.newTab().setText(titles[i]));
                break;
            }
            case LIST: {
                String[] cities=array(R.array.cities), places=array(R.array.places);
                for(int i=0;i<cities.length;i++) {
                    MaterialTextView row=add(new MaterialTextView(ctx),MATCH_PARENT);
                    String title=cities[i]+(second ? "\n"+places[i] : "");
                    String extra=second ? ctx.getString(R.string.stay) : places[i];
                    row.setText(title);
                    int pad=app.dp(16);
                    row.setPadding(pad,pad,pad,pad);
                    row.setBackground(app.p.round(app.p.container,12));
                    app.click(row,() -> {
                        row.setSelected(!row.isSelected());
                        row.setText(row.isSelected() ? title+"\n"+extra : title);
                    });
                }
                break;
            }
            case MENU: {
                TextView result=output();
                String[] options=array(second ? R.array.actions : R.array.sorts);
                result.setText(second ? ctx.getString(R.string.album) : options[0]);
                button(second ? R.string.more_actions : R.string.sort_by,v -> {
                    PopupMenu menu=new PopupMenu(ctx,v);
                    for(String value:options) menu.getMenu().add(value);
                    menu.setOnMenuItemClickListener(m -> { result.setText(m.getTitle()); return true; });
                    menu.show();
                });
                break;
            }
            case SNACK: {
                TextView result=output();
                result.setText(R.string.plan);
                button(second ? R.string.remove : R.string.save,v -> {
                    Snackbar snack=Snackbar.make(ctx,v,ctx.getString(second ? R.string.removed : R.string.saved),Snackbar.LENGTH_LONG);
                    if(second) {
                        result.setText(R.string.empty_plan);
                        snack.setAction(R.string.undo,b -> result.setText(R.string.plan));
                    }
                    snack.show();
                });
                break;
            }
            case TYPE: {
                int[] styles={com.google.android.material.R.style.TextAppearance_Material3_HeadlineMedium,
                        com.google.android.material.R.style.TextAppearance_Material3_TitleLarge,
                        com.google.android.material.R.style.TextAppearance_Material3_TitleMedium,
                        com.google.android.material.R.style.TextAppearance_Material3_BodyLarge,
                        com.google.android.material.R.style.TextAppearance_Material3_BodyMedium,
                        com.google.android.material.R.style.TextAppearance_Material3_LabelSmall};
                for(int i=0;i<styles.length;i++) {
                    if(!second && i!=1 && i!=3 && i!=5) continue;
                    MaterialTextView t=add(new MaterialTextView(ctx),MATCH_PARENT);
                    t.setTextAppearance(ctx,styles[i]);
                    t.setText(second || i==1 ? R.string.sea : i==3 ? R.string.paragraph : R.string.notes);
                }
                break;
            }
        }
    }

    private void buttons(int index) {
        if(index==5) {
            MaterialButtonToggleGroup group=add(new MaterialButtonToggleGroup(ctx),WRAP_CONTENT);
            group.setSingleSelection(true);
            group.setSelectionRequired(true);
            for(String name:array(R.array.travel)) {
                MaterialButton b=new MaterialButton(new ContextThemeWrapper(ctx,R.style.RnOutlined));
                b.setText(name);
                group.addView(b);
            }
            group.check(group.getChildAt(0).getId());
            return;
        }
        int style=new int[]{0,R.style.RnTonal,R.style.RnOutlined,R.style.RnText,R.style.RnRaised}[index];
        MaterialButton b=add(new MaterialButton(style==0 ? ctx : new ContextThemeWrapper(ctx,style)),WRAP_CONTENT);
        b.setText(state.saved ? R.string.unfavorite : R.string.favorite);
        b.setOnClickListener(v -> {
            state.saved=!state.saved;
            b.setText(state.saved ? R.string.unfavorite : R.string.favorite);
        });
        toggle(R.string.enabled,true).setOnCheckedChangeListener((v,on) -> b.setEnabled(on));
        toggle(R.string.with_icon,false).setOnCheckedChangeListener((v,on) ->
                b.setIconResource(on ? android.R.drawable.btn_star_big_on : 0));
    }

    private void checks(int index) {
        if(index==2) {
            MaterialCheckBox box=add(new MaterialCheckBox(ctx),MATCH_PARENT);
            box.setText(R.string.terms);
            box.setErrorAccessibilityLabel(ctx.getString(R.string.required));
            TextView notice=output();
            notice.setText(R.string.required);
            box.setErrorShown(true);
            box.setOnCheckedChangeListener((v,ok) -> {
                box.setErrorShown(!ok);
                notice.setVisibility(ok ? View.GONE : View.VISIBLE);
            });
            return;
        }
        MaterialCheckBox all=index==1 ? add(new MaterialCheckBox(ctx),MATCH_PARENT) : null;
        String[] names=array(R.array.media);
        MaterialCheckBox[] boxes=new MaterialCheckBox[names.length];
        for(int i=0;i<names.length;i++) {
            MaterialCheckBox box=boxes[i]=add(new MaterialCheckBox(ctx),MATCH_PARENT);
            box.setText(names[i]);
            box.setChecked(i==0);
        }
        if(all==null) return;
        all.setText(R.string.all);
        all.setCheckedState(MaterialCheckBox.STATE_INDETERMINATE);
        all.setOnClickListener(v -> {
            boolean next=all.isChecked();
            for(MaterialCheckBox box:boxes) box.setChecked(next);
        });
        for(MaterialCheckBox box:boxes) box.setOnCheckedChangeListener((v,on) -> {
            int count=0;
            for(MaterialCheckBox child:boxes) if(child.isChecked()) count++;
            all.setCheckedState(count==0 ? MaterialCheckBox.STATE_UNCHECKED : count==boxes.length ?
                    MaterialCheckBox.STATE_CHECKED : MaterialCheckBox.STATE_INDETERMINATE);
        });
    }

    private void sliders(boolean progress,int index) {
        if(index==2 && progress) {
            CircularProgressIndicator ring=add(new CircularProgressIndicator(ctx),WRAP_CONTENT);
            ring.setIndeterminate(true);
            toggle(R.string.animate,true).setOnCheckedChangeListener((v,on) -> ring.setVisibility(on ? View.VISIBLE : View.INVISIBLE));
            return;
        }
        TextView value=output();
        if(index==2) {
            RangeSlider range=add(new RangeSlider(ctx),MATCH_PARENT);
            range.setValueTo(100);
            range.setStepSize(5);
            range.setValues(20f,75f);
            range.addOnChangeListener((s,n,user) -> value.setText(ctx.getString(R.string.range,
                    s.getValues().get(0).intValue(),s.getValues().get(1).intValue())));
            value.setText(ctx.getString(R.string.range,20,75));
            return;
        }
        BaseProgressIndicator<?> indicator=!progress ? null : index==0 ?
                add(new LinearProgressIndicator(ctx),MATCH_PARENT) : add(new CircularProgressIndicator(ctx),WRAP_CONTENT);
        boolean steps=!progress && index==1;
        Slider slider=add(new Slider(ctx),MATCH_PARENT);
        slider.setValueTo(steps ? 5 : 100);
        slider.setValueFrom(steps ? 1 : 0);
        if(steps) slider.setStepSize(1);
        slider.setValue(steps ? 3 : state.level);
        int label=progress ? R.string.percentage : steps ? R.string.level : R.string.volume;
        value.setText(ctx.getString(label,Math.round(slider.getValue())));
        if(indicator!=null) indicator.setProgressCompat(state.level,false);
        slider.addOnChangeListener((s,n,user) -> {
            if(!steps) state.level=Math.round(n);
            value.setText(ctx.getString(label,Math.round(n)));
            if(indicator!=null) indicator.setProgressCompat(state.level,true);
        });
    }

    private void field(int index) {
        Context theme=index==0 ? ctx : new ContextThemeWrapper(ctx,R.style.RnField);
        TextInputLayout layout=add(new TextInputLayout(theme),MATCH_PARENT);
        TextInputEditText input=new TextInputEditText(layout.getContext());
        input.setSingleLine();
        layout.addView(input,MATCH_PARENT,WRAP_CONTENT);
        layout.setHint(index==2 ? R.string.password : index==3 ? R.string.price : R.string.nickname);
        layout.setEndIconMode(index==2 ? TextInputLayout.END_ICON_PASSWORD_TOGGLE : TextInputLayout.END_ICON_CLEAR_TEXT);
        int r=app.radius(8);
        layout.setBoxCornerRadii(r,r,r,r);
        if(index==2) input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        if(index==3) {
            input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
            layout.setPrefixText(ctx.getString(R.string.currency));
            layout.setSuffixText(ctx.getString(R.string.unit));
        }
        if(index>1) return;
        if(index==1) {
            layout.setCounterEnabled(true);
            layout.setCounterMaxLength(16);
        }
        input.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s,int start,int count,int after) {}
            public void onTextChanged(CharSequence s,int start,int before,int count) {}
            public void afterTextChanged(Editable s) {
                state.text=s.toString();
                if(index==1) layout.setError(s.length()>16 ? ctx.getString(R.string.length_error) : null);
            }
        });
        input.setText(state.text);
        input.setSelection(input.length());
    }

    private void dialogs(int index) {
        String[] names=array(R.array.travel);
        TextView result=output();
        result.setText(index==0 ? ctx.getString(R.string.draft) : names[state.choice]);
        button(index==0 ? R.string.remove_draft : R.string.choose_mode,v -> {
            if(index==2) {
                BottomSheetDialog sheet=new BottomSheetDialog(ctx);
                LinearLayout list=new LinearLayout(ctx);
                list.setOrientation(LinearLayout.VERTICAL);
                int pad=app.dp(20);
                list.setPadding(pad,pad,pad,pad);
                for(String name:names) {
                    MaterialButton b=new MaterialButton(new ContextThemeWrapper(ctx,R.style.RnText));
                    b.setText(name);
                    b.setOnClickListener(child -> { result.setText(name); sheet.dismiss(); });
                    list.addView(b,MATCH_PARENT,WRAP_CONTENT);
                }
                sheet.setContentView(list);
                app.present(sheet);
                return;
            }
            MaterialAlertDialogBuilder d=new MaterialAlertDialogBuilder(ctx);
            if(index==1) d.setTitle(R.string.travel_mode).setItems(names,(dialog,n) -> result.setText(names[n]));
            else d.setTitle(R.string.confirm_delete).setMessage(R.string.irreversible)
                    .setPositiveButton(R.string.delete,(dialog,n) -> result.setText(R.string.deleted));
            app.present(d.setNegativeButton(R.string.cancel,null).create());
        });
    }
}
