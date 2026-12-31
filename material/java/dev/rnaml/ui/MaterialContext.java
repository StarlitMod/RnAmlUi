package dev.rnaml.ui;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.res.AssetManager;
import android.content.res.Resources;
import android.view.ContextThemeWrapper;
import android.view.LayoutInflater;
import dev.rnaml.material.R;

/** 只为插件控件提供资源、主题与类加载器，窗口服务仍然来自当前 Activity。 */
public final class MaterialContext extends ContextThemeWrapper {
    private final Resources resources;
    private final Resources.Theme theme;
    private LayoutInflater inflater;

    public MaterialContext(Context base, boolean dark, int accent) {
        super(base, 0);
        String path = Ui.resourceFile;
        if (path == null) throw new IllegalStateException("当前插件未嵌入 Material 资源");
        ApplicationInfo info = new ApplicationInfo();
        info.packageName = R.class.getName().replaceFirst("\\.R$", ".resources");
        info.uid = android.os.Process.myUid();
        info.sourceDir = info.publicSourceDir = path;
        try {
            resources = base.getPackageManager().getResourcesForApplication(info);
        } catch (PackageManager.NameNotFoundException ex) {
            throw new IllegalStateException("无法打开独立 Material 资源", ex);
        }
        theme = resources.newTheme();
        theme.applyStyle(dark ? R.style.RnNight : R.style.RnDay, true);
        int[] colors = dark ? new int[]{R.style.RnBlueDark, R.style.RnMintDark, R.style.RnRoseDark}
                : new int[]{R.style.RnBlue, R.style.RnMint, R.style.RnRose};
        theme.applyStyle(colors[accent], true);
    }
    @Override public Resources getResources() { return resources; }
    @Override public AssetManager getAssets() { return resources.getAssets(); }
    @Override public Resources.Theme getTheme() { return theme; }
    @Override public void setTheme(int id) { theme.applyStyle(id, true); }
    @Override public ClassLoader getClassLoader() { return MaterialContext.class.getClassLoader(); }
    @Override public Object getSystemService(String name) {
        if (!LAYOUT_INFLATER_SERVICE.equals(name)) return super.getSystemService(name);
        if (inflater == null) inflater = LayoutInflater.from(getApplicationContext()).cloneInContext(this);
        return inflater;
    }
}
