package com.questlab.console;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

/** Notification channels and builders. */
public final class Notifications {
    public static final String CHANNEL_ROOT = "root_status";
    public static final String CHANNEL_ALERT = "root_alerts";
    public static final int ID_ROOT = 1;
    public static final int ID_ALERT = 2;

    private final Context c;
    private final NotificationManager nm;

    public Notifications(Context context) {
        c = context.getApplicationContext();
        nm = c.getSystemService(NotificationManager.class);
        if (nm.getNotificationChannel(CHANNEL_ROOT) == null) {
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL_ROOT, c.getString(R.string.notif_channel_root),
                    NotificationManager.IMPORTANCE_LOW);
            ch.setShowBadge(false);
            nm.createNotificationChannel(ch);
        }
        if (nm.getNotificationChannel(CHANNEL_ALERT) == null) {
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL_ALERT, c.getString(R.string.notif_channel_alert),
                    NotificationManager.IMPORTANCE_HIGH);
            nm.createNotificationChannel(ch);
        }
    }

    private PendingIntent openMain() {
        Intent i = new Intent(c, MainActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(c, 10, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private PendingIntent openLogs() {
        Intent i = new Intent(c, LogActivity.class);
        return PendingIntent.getActivity(c, 11, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private PendingIntent stopService() {
        Intent i = new Intent(c, RootService.class);
        i.setAction(RootService.ACTION_STOP);
        return PendingIntent.getService(c, 12, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    public Notification foreground(String text) {
        Notification.Builder b = new Notification.Builder(c, CHANNEL_ROOT)
                .setSmallIcon(android.R.drawable.ic_lock_lock)
                .setContentTitle(c.getString(R.string.app_name))
                .setContentText(text)
                .setContentIntent(openMain())
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .addAction(new Notification.Action.Builder(
                        android.R.drawable.ic_menu_info_details,
                        c.getString(R.string.btn_logs), openLogs()).build())
                .addAction(new Notification.Action.Builder(
                        android.R.drawable.ic_menu_close_clear_cancel,
                        c.getString(R.string.notif_stop), stopService()).build());
        return b.build();
    }

    public void update(String text) {
        nm.notify(ID_ROOT, foreground(text));
    }

    public void alert(String title, String text) {
        Notification n = new Notification.Builder(c, CHANNEL_ALERT)
                .setSmallIcon(android.R.drawable.ic_dialog_alert)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(openMain())
                .setAutoCancel(true)
                .build();
        nm.notify(ID_ALERT, n);
    }

    public void cancelAll() {
        nm.cancel(ID_ROOT);
        nm.cancel(ID_ALERT);
    }
}
