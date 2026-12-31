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
    private native void openCatalog();

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        FrameLayout host = new FrameLayout(this);
        MaterialButton open = new MaterialButton(this);
        open.setText(Ui.label());
        open.setOnClickListener(v -> openCatalog());
        host.addView(open, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        setContentView(host);
        install();
        install(); // 重复安装也只打开一份目录。
    }
}
