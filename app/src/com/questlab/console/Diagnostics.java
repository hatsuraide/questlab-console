package com.questlab.console;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import java.io.ByteArrayOutputStream;
import java.io.FileInputStream;

public final class Diagnostics {
    private Diagnostics() {}

    public static void shareLog(Activity activity) {
        shareText(activity, "QuestLab log", StatusRepository.get(activity).logText());
    }

    public static void shareText(Activity activity, String subject, String text) {
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType("text/plain");
        i.putExtra(Intent.EXTRA_SUBJECT, subject);
        i.putExtra(Intent.EXTRA_TEXT, text);
        activity.startActivity(Intent.createChooser(i, subject));
    }

    public static void copyDiagnostics(Activity activity) {
        SettingsStore settings = new SettingsStore(activity);
        RootStatus status = StatusRepository.get(activity).status();
        String log = StatusRepository.get(activity).logText();
        if (log.length() > 12000) log = log.substring(log.length() - 12000);

        StringBuilder sb = new StringBuilder();
        sb.append("QuestLab Console diagnostics\n");
        sb.append("device=").append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append('\n');
        sb.append("android=").append(Build.VERSION.RELEASE).append(" sdk=").append(Build.VERSION.SDK_INT).append('\n');
        sb.append("boot_id=").append(bootId()).append('\n');
        sb.append("status=").append(status.state).append('\n');
        sb.append("detail=").append(status.detail).append('\n');
        sb.append("selinux=").append(status.selinux).append('\n');
        sb.append("magisk=").append(status.magisk).append('\n');
        sb.append("su_uid=").append(status.suUid).append('\n');
        sb.append("last_run=").append(status.lastRun).append('\n');
        sb.append("settings:\n").append(settings.snapshot()).append('\n');
        sb.append("log:\n").append(log).append('\n');

        ClipboardManager cm = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
        cm.setPrimaryClip(ClipData.newPlainText("QuestLab diagnostics", sb.toString()));
    }

    private static String bootId() {
        try {
            FileInputStream in = new FileInputStream("/proc/sys/kernel/random/boot_id");
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] b = new byte[64];
            int n;
            while ((n = in.read(b)) > 0) out.write(b, 0, n);
            in.close();
            return out.toString("UTF-8").trim();
        } catch (Throwable t) {
            return "unknown";
        }
    }
}
