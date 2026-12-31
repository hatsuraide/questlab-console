package com.questlab.console;

import android.content.Context;
import android.content.res.AssetManager;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

/** Pushes the versioned payload into /data/local/tmp and writes questlab.conf. */
public final class PayloadManager {
    public static final String DIR = "/data/local/tmp";

    private static final String[] FILES = {
            "timer",
            "session.sh",
            "post-root.sh",
            "ota-block.sh",
            "submount",
            "asuid",
            "fixdir",
            "rb_daemon",
            "rb_su",
            "singularity_magisk.sh",
            "singularity-Magisk.apk"
    };

    private static final String[] EXEC = {
            "timer", "session.sh", "post-root.sh", "ota-block.sh",
            "submount", "asuid", "fixdir", "rb_daemon", "rb_su"
    };

    public static final class Summary {
        public final int total;
        public final int pushed;
        public final long timerBytes;
        Summary(int total, int pushed, long timerBytes) {
            this.total = total; this.pushed = pushed; this.timerBytes = timerBytes;
        }
    }

    private PayloadManager() {}

    public static Summary ensure(Context ctx, AdbClient adb, boolean force) throws Exception {
        adb.shell("mkdir -p " + DIR + "; chmod 777 " + DIR + "; " +
                "touch " + DIR + "/session.log " + DIR + "/rootbeer_daemon.log; " +
                "chmod 666 " + DIR + "/session.log " + DIR + "/rootbeer_daemon.log", 30_000);

        int pushed = 0;
        long timerBytes = 0;
        for (String name : FILES) {
            byte[] data = readAsset(ctx, name);
            if (name.equals("timer")) timerBytes = data.length;
            String remote = DIR + "/" + name;
            boolean always = name.endsWith(".sh");
            if (!force && !always && remoteSize(adb, remote) == data.length) {
                continue;
            }
            AdbSync.push(adb.connection(), remote, data);
            pushed++;
        }

        StringBuilder chmod = new StringBuilder();
        for (String name : EXEC) chmod.append("chmod 755 ").append(DIR).append('/').append(name).append("; ");
        chmod.append("chmod 644 ").append(DIR).append("/singularity_magisk.sh; ");
        chmod.append("chmod 644 ").append(DIR).append("/singularity-Magisk.apk");
        adb.shell(chmod.toString(), 30_000);

        writeConf(ctx, adb);
        return new Summary(FILES.length, pushed, timerBytes);
    }

    private static void writeConf(Context ctx, AdbClient adb) throws Exception {
        SettingsStore s = new SettingsStore(ctx);
        String conf = "BLOCK_OTA=" + (s.blockOta() ? 1 : 0) + "\n"
                + "DISABLE_HORIZON=" + (s.disableHorizon() ? 1 : 0) + "\n"
                + "KEEP_AWAKE=" + (s.keepAwake() ? 1 : 0) + "\n";
        String cmd = "cat > " + DIR + "/questlab.conf <<'EOF'\n" + conf + "EOF\n"
                + "chmod 644 " + DIR + "/questlab.conf";
        adb.shell(cmd, 15_000);
    }

    private static long remoteSize(AdbClient adb, String remote) {
        try {
            String out = adb.shell("stat -c %s " + remote + " 2>/dev/null || echo -1", 15_000);
            String[] lines = out.split("\\r?\\n");
            for (int i = lines.length - 1; i >= 0; i--) {
                String t = lines[i].trim();
                if (t.matches("-?\\d+")) return Long.parseLong(t);
            }
        } catch (Throwable ignored) {
        }
        return -1;
    }

    private static byte[] readAsset(Context ctx, String name) throws IOException {
        AssetManager am = ctx.getAssets();
        InputStream in;
        try {
            in = am.open("payload/" + name);
        } catch (IOException e) {
            throw new IOException("missing payload asset payload/" + name
                    + "; run scripts/fetch-payload.sh and rebuild", e);
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] b = new byte[64 * 1024];
        int n;
        while ((n = in.read(b)) > 0) out.write(b, 0, n);
        in.close();
        return out.toByteArray();
    }

    public static String describe(Context ctx) {
        try {
            int count = 0;
            long timer = 0;
            for (String name : FILES) {
                try {
                    byte[] d = readAsset(ctx, name);
                    count++;
                    if (name.equals("timer")) timer = d.length;
                } catch (Throwable ignored) {
                }
            }
            if (count == 0) return ctx.getString(R.string.payload_missing);
            return ctx.getString(R.string.payload_summary, count, human(timer));
        } catch (Throwable t) {
            return ctx.getString(R.string.payload_missing);
        }
    }

    private static String human(long bytes) {
        if (bytes >= 1024 * 1024) return String.format(java.util.Locale.US, "%.1f MB", bytes / 1048576.0);
        if (bytes >= 1024) return (bytes / 1024) + " KB";
        return bytes + " B";
    }
}
