package com.kyle.cleanminimallauncher;

import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.util.Base64;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;

import com.getcapacitor.JSArray;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.io.ByteArrayOutputStream;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Native bridge: list launchable installed apps + launch by package name.
 * JS: Capacitor.Plugins.LauncherApps.listApps() / .launchApp({packageName})
 *
 * Icons: loadIcon() -> 96px Bitmap -> base64 PNG data URL, cached in
 * memory, all on the IO thread.
 * Badges need a NotificationListenerService + user granting notification
 * access in Settings — separate step, not in this stub.
 */
@CapacitorPlugin(name = "LauncherApps")
public class LauncherAppsPlugin extends Plugin {

    // PackageManager queries + label loading are slow on low-RAM phones;
    // never run them on Capacitor's main/UI thread or startup freezes.
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private static final ConcurrentHashMap<String,String> ICON_CACHE = new ConcurrentHashMap<>();

    private String iconDataUrl(PackageManager pm, ResolveInfo info, String pkg) {
        String cached = ICON_CACHE.get(pkg);
        if (cached != null) return cached;
        try {
            Drawable d = info.loadIcon(pm);
            if (d == null) return null;
            int size = 96;
            Bitmap bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bmp);
            d.setBounds(0, 0, size, size);
            d.draw(canvas);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out);
            bmp.recycle();
            String url = "data:image/png;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP);
            ICON_CACHE.put(pkg, url);
            return url;
        } catch (Exception e) {
            return null;
        }
    }

    @PluginMethod
    public void listApps(final PluginCall call) {
        IO.execute(() -> {
            try {
                PackageManager pm = getContext().getPackageManager();
                Intent main = new Intent(Intent.ACTION_MAIN, null);
                main.addCategory(Intent.CATEGORY_LAUNCHER);
                List<ResolveInfo> found = pm.queryIntentActivities(main, 0);
                String self = getContext().getPackageName();

                // Cache each label once; loadLabel() in a sort comparator
                // re-loads resources O(n log n) times and can ANR.
                List<String[]> rows = new ArrayList<>();
                java.util.HashMap<String,ResolveInfo> byPkg = new java.util.HashMap<>();
                for (ResolveInfo info : found) {
                    String pkg = info.activityInfo.packageName;
                    if (pkg.equals(self)) continue; // don't list ourselves
                    CharSequence label = info.loadLabel(pm);
                    rows.add(new String[]{
                        label != null ? label.toString() : pkg,
                        pkg,
                        info.activityInfo.name
                    });
                    byPkg.put(pkg, info);
                }
                Collections.sort(rows, (a, b) -> a[0].compareToIgnoreCase(b[0]));

                JSArray apps = new JSArray();
                for (String[] row : rows) {
                    JSObject app = new JSObject();
                    app.put("label", row[0]);
                    app.put("packageName", row[1]);
                    app.put("activityName", row[2]);
                    String icon = iconDataUrl(pm, byPkg.get(row[1]), row[1]);
                    if (icon != null) app.put("icon", icon);
                    apps.put(app);
                }
                JSObject result = new JSObject();
                result.put("apps", apps);
                call.resolve(result);
            } catch (Exception e) {
                call.reject("listApps failed: " + e.getMessage());
            }
        });
    }

    @PluginMethod
    public void launchApp(PluginCall call) {
        String pkg = call.getString("packageName");
        if (pkg == null || pkg.isEmpty()) {
            call.reject("packageName is required");
            return;
        }
        Intent launch = getContext().getPackageManager()
            .getLaunchIntentForPackage(pkg);
        if (launch == null) {
            call.reject("No launchable activity for " + pkg);
            return;
        }
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
            | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        getContext().startActivity(launch);
        call.resolve();
    }
}
