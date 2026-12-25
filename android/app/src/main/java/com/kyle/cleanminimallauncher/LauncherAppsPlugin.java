package com.kyle.cleanminimallauncher;

import android.app.role.RoleManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;
import android.speech.RecognizerIntent;
import android.speech.tts.TextToSpeech;
import java.util.Locale;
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
 * Badges: BadgeService (NotificationListenerService) counts active
 * notifications per package after the user grants notification access;
 * getBadges() reads that map and reports whether access is granted.
 */
@CapacitorPlugin(name = "LauncherApps")
public class LauncherAppsPlugin extends Plugin {

    // PackageManager queries + label loading are slow on low-RAM phones;
    // never run them on Capacitor's main/UI thread or startup freezes.
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private static final ConcurrentHashMap<String,String> ICON_CACHE = new ConcurrentHashMap<>();
    private TextToSpeech tts;
    private PluginCall voiceCall;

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

    @PluginMethod
    public void openAppInfo(PluginCall call) {
        String pkg = call.getString("packageName");
        if (pkg == null || pkg.isEmpty()) {
            call.reject("packageName is required");
            return;
        }
        try {
            Intent intent = new Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:" + pkg));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            getContext().startActivity(intent);
            call.resolve();
        } catch (Exception e) {
            call.reject("openAppInfo failed: " + e.getMessage());
        }
    }

    @PluginMethod
    public void uninstallApp(PluginCall call) {
        String pkg = call.getString("packageName");
        if (pkg == null || pkg.isEmpty()) {
            call.reject("packageName is required");
            return;
        }
        try {
            // Android shows its own uninstall confirmation; we cannot
            // (and should not) remove apps silently.
            Intent intent = new Intent(Intent.ACTION_DELETE,
                Uri.parse("package:" + pkg));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            getContext().startActivity(intent);
            call.resolve();
        } catch (Exception e) {
            call.reject("uninstallApp failed: " + e.getMessage());
        }
    }

    @PluginMethod
    public void openDefaultHomeSettings(PluginCall call) {
        try {
            Context ctx = getContext();
            Intent intent = null;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                RoleManager roles = (RoleManager)
                    ctx.getSystemService(Context.ROLE_SERVICE);
                if (roles != null
                        && roles.isRoleAvailable(RoleManager.ROLE_HOME)
                        && !roles.isRoleHeld(RoleManager.ROLE_HOME)) {
                    intent = roles.createRequestRoleIntent(
                        RoleManager.ROLE_HOME);
                }
            }
            if (intent == null) {
                intent = new Intent(Settings.ACTION_HOME_SETTINGS);
            }
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(intent);
            call.resolve();
        } catch (Exception e) {
            try {
                Intent fallback = new Intent(Settings.ACTION_SETTINGS);
                fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                getContext().startActivity(fallback);
                call.resolve();
            } catch (Exception e2) {
                call.reject("openDefaultHomeSettings failed: "
                    + e2.getMessage());
            }
        }
    }

    @PluginMethod
    public void openNotificationAccess(PluginCall call) {
        try {
            Intent intent = new Intent(
                Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            getContext().startActivity(intent);
            call.resolve();
        } catch (Exception e) {
            call.reject("openNotificationAccess failed: " + e.getMessage());
        }
    }

    @PluginMethod
    public void getBadges(PluginCall call) {
        try {
            String enabled = Settings.Secure.getString(
                getContext().getContentResolver(),
                "enabled_notification_listeners");
            boolean granted = false;
            if (enabled != null) {
                ComponentName ours = new ComponentName(getContext(),
                    BadgeService.class);
                for (String part : enabled.split(":")) {
                    ComponentName cn =
                        ComponentName.unflattenFromString(part);
                    if (ours.equals(cn)) { granted = true; break; }
                }
            }
            JSObject badges = new JSObject();
            if (granted) {
                for (java.util.Map.Entry<String, Integer> e
                        : BadgeService.COUNTS.entrySet()) {
                    badges.put(e.getKey(), e.getValue());
                }
            }
            JSObject result = new JSObject();
            result.put("badges", badges);
            result.put("granted", granted);
            call.resolve(result);
        } catch (Exception e) {
            call.reject("getBadges failed: " + e.getMessage());
        }
    }

    @PluginMethod
    public void startVoice(final PluginCall call) {
        voiceCall = call;
        call.setKeepAlive(true);
        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault());
        intent.putExtra(RecognizerIntent.EXTRA_PROMPT, "Say a command");
        intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3);
        try {
            startActivityForResult(call, intent, "voiceResult");
        } catch (Exception e) {
            call.reject("No speech recognizer: " + e.getMessage());
        }
    }

    @com.getcapacitor.annotation.ActivityCallback
    private void voiceResult(PluginCall call, androidx.activity.result.ActivityResult result) {
        if (call == null) return;
        try {
            Intent data = result.getData();
            if (result.getResultCode() == android.app.Activity.RESULT_OK && data != null) {
                ArrayList<String> matches = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
                JSObject ret = new JSObject();
                ret.put("text", (matches != null && !matches.isEmpty()) ? matches.get(0) : "");
                call.resolve(ret);
            } else {
                JSObject ret = new JSObject();
                ret.put("text", "");
                call.resolve(ret);
            }
        } catch (Exception e) {
            call.reject("voice failed: " + e.getMessage());
        }
    }

    @PluginMethod
    public void speak(final PluginCall call) {
        final String text = call.getString("text", "");
        getActivity().runOnUiThread(() -> {
            try {
                if (tts == null) {
                    tts = new TextToSpeech(getContext(), status -> {
                        if (status == TextToSpeech.SUCCESS) {
                            tts.setLanguage(Locale.getDefault());
                            tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "taz");
                        }
                    });
                } else {
                    tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "taz");
                }
                call.resolve();
            } catch (Exception e) { call.reject(e.getMessage()); }
        });
    }
}
