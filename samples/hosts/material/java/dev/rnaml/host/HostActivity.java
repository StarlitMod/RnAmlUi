package dev.rnaml.host;

import android.os.Bundle;
import android.view.Gravity;
import android.widget.FrameLayout;
import androidx.appcompat.app.AppCompatActivity;
import com.google.android.material.button.MaterialButton;
import dev.rnaml.ui.Ui;

public final class HostActivity extends AppCompatActivity {
    static { System.loadLibrary("UiHost"); }
    private native void install();
    private int count;
    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        FrameLayout host = new FrameLayout(this);
        MaterialButton counter = new MaterialButton(this);
        counter.setText(Ui.label() + " 0");
        counter.setOnClickListener(v -> counter.setText(Ui.label() + " " + (++count)));
        host.addView(counter,new FrameLayout.LayoutParams(-2,-2,Gravity.START | Gravity.CENTER_VERTICAL));
        setContentView(host);
        install();
        install(); // 重复调用也只应出现一个入口。
    }
}
