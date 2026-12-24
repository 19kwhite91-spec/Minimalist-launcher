package com.kyle.cleanminimallauncher;

import android.app.Notification;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import java.util.concurrent.ConcurrentHashMap;

/**
 * Counts active notifications per package for launcher badges.
 * Only runs after the user grants notification access in Android
 * Settings (Settings > Apps > Special app access > Notification access).
 * Counts live in a static map the LauncherApps plugin reads; nothing
 * leaves the device and notification content is never read.
 */
public class BadgeService extends NotificationListenerService {

    public static final ConcurrentHashMap<String, Integer> COUNTS =
        new ConcurrentHashMap<>();

    private void rebuild() {
        COUNTS.clear();
        try {
            StatusBarNotification[] active = getActiveNotifications();
            if (active == null) return;
            for (StatusBarNotification sbn : active) {
                if (sbn == null || sbn.getNotification() == null) continue;
                // Skip group summaries so a bundle counts once per child.
                if ((sbn.getNotification().flags
                        & Notification.FLAG_GROUP_SUMMARY) != 0) continue;
                String pkg = sbn.getPackageName();
                if (pkg == null) continue;
                Integer c = COUNTS.get(pkg);
                COUNTS.put(pkg, c == null ? 1 : c + 1);
            }
        } catch (Exception ignored) {
            // Service not yet connected / permission revoked: no badges.
        }
    }

    @Override
    public void onListenerConnected() {
        rebuild();
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        rebuild();
    }

    @Override
    public void onNotificationRemoved(StatusBarNotification sbn) {
        rebuild();
    }

    @Override
    public void onListenerDisconnected() {
        COUNTS.clear();
    }
}
