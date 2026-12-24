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

import java.util.Collections;
import java.util.List;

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

    @PluginMethod
    public void listApps(PluginCall call) {
        PackageManager pm = getContext().getPackageManager();
        Intent main = new Intent(Intent.ACTION_MAIN, null);
        main.addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> found = pm.queryIntentActivities(main, 0);
        Collections.sort(found, (a, b) ->
            a.loadLabel(pm).toString().compareToIgnoreCase(b.loadLabel(pm).toString()));

        JSArray apps = new JSArray();
        String self = getContext().getPackageName();
        for (ResolveInfo info : found) {
            String pkg = info.activityInfo.packageName;
            if (pkg.equals(self)) continue; // don't list ourselves
            JSObject app = new JSObject();
            app.put("label", info.loadLabel(pm).toString());
            app.put("packageName", pkg);
            app.put("activityName", info.activityInfo.name);
            // app.put("icon", iconToBase64(info.loadIcon(pm))); // Step 3
            apps.put(app);
        }
        JSObject result = new JSObject();
        result.put("apps", apps);
        call.resolve(result);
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
