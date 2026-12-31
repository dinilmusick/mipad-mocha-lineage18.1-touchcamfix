package com.local.foresthome;

import android.content.Intent;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

public class NotifCounterService extends NotificationListenerService {
    public static final String ACTION_NOTIF_CHANGED = "com.local.foresthome.NOTIF_CHANGED";
    public static volatile int count = 0;

    private void updateCount() {
        try {
            StatusBarNotification[] active = getActiveNotifications();
            count = (active != null) ? active.length : 0;
        } catch (Throwable t) {
            count = 0;
        }
        sendBroadcast(new Intent(ACTION_NOTIF_CHANGED).setPackage(getPackageName()));
    }

    @Override public void onListenerConnected() { updateCount(); }
    @Override public void onNotificationPosted(StatusBarNotification sbn) { updateCount(); }
    @Override public void onNotificationRemoved(StatusBarNotification sbn) { updateCount(); }
}
