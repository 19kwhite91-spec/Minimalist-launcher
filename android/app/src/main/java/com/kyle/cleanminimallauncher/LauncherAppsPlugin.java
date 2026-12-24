package com.kyle.cleanminimallauncher;

import android.content.Intent;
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

/**
 * Native bridge: list launchable installed apps + launch by package name.
 * JS: Capacitor.Plugins.LauncherApps.listApps() / .launchApp({packageName})
 *
 * TODO Step 3: real icon extraction — loadIcon() -> Bitmap -> base64 PNG
 * data URL per app (cache it; do it off the UI thread). Icons are the
 * main remaining piece before the home screen shows Kyle's real apps.
 * Badges need a NotificationListenerService + user granting notification
 * access in Settings — separate step, not in this stub.
 */
@CapacitorPlugin(name = "LauncherApps")
public class LauncherAppsPlugin extends Plugin {

    // PackageManager queries + label loading are slow on low-RAM phones;
    // never run them on Capacitor's main/UI thread or startup freezes.
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();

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
                for (ResolveInfo info : found) {
                    String pkg = info.activityInfo.packageName;
                    if (pkg.equals(self)) continue; // don't list ourselves
                    CharSequence label = info.loadLabel(pm);
                    rows.add(new String[]{
                        label != null ? label.toString() : pkg,
                        pkg,
                        info.activityInfo.name
                    });
                }
                Collections.sort(rows, (a, b) -> a[0].compareToIgnoreCase(b[0]));

                JSArray apps = new JSArray();
                for (String[] row : rows) {
                    JSObject app = new JSObject();
                    app.put("label", row[0]);
                    app.put("packageName", row[1]);
                    app.put("activityName", row[2]);
                    // app.put("icon", iconToBase64(...)); // Step 3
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
