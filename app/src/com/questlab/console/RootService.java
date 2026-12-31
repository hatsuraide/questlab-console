package com.questlab.console;

import android.app.Service;
import android.content.Intent;
import android.os.IBinder;

import java.io.ByteArrayOutputStream;
import java.io.FileInputStream;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

/** Foreground state machine for payload provisioning and root. */
public class RootService extends Service {
    public static final String ACTION_BOOT = "com.questlab.console.BOOT";
    public static final String ACTION_ROOT_NOW = "com.questlab.console.ROOT_NOW";
    public static final String ACTION_VERIFY = "com.questlab.console.VERIFY";
    public static final String ACTION_PROVISION = "com.questlab.console.PROVISION";
    public static final String ACTION_STOP = "com.questlab.console.STOP";
    public static final String ACTION_REBOOT = "com.questlab.console.REBOOT";

    private static final AtomicBoolean RUNNING = new AtomicBoolean(false);

    private static final String VERIFY_CMD =
            "echo UID=$(su -c id -u 2>/dev/null || echo -1); " +
            "echo ENFORCE=$(getenforce 2>/dev/null); " +
            "echo MAGISK=$(pidof magiskd 2>/dev/null); " +
            "echo SU=$(test -e /system/bin/su && echo 1 || echo 0); " +
            "echo SESSION=$(grep -c SESSION_DONE /data/local/tmp/session.log 2>/dev/null || echo 0); " +
            "echo TIMER=$(pidof timer 2>/dev/null); " +
            "echo BUILD=$(getprop ro.build.version.incremental)";

    private StatusRepository repo;
    private SettingsStore settings;
    private Notifications notifications;
    private String bootId = "";
    private String selinux = "";
    private String magisk = "";
    private String suUid = "";
    private String suBinary = "";
    private String sessionDone = "";
    private String timerPid = "";
    private String lastRun = "";

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null || intent.getAction() == null
                ? ACTION_ROOT_NOW : intent.getAction();
        if (ACTION_STOP.equals(action)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        if (!RUNNING.compareAndSet(false, true)) {
            return START_NOT_STICKY;
        }

        repo = StatusRepository.get(this);
        settings = new SettingsStore(this);
        notifications = new Notifications(this);
        bootId = readBootId();
        lastRun = settings.lastRun();

        startForeground(Notifications.ID_ROOT,
                notifications.foreground(getString(R.string.notif_rooting)));
        setState(RootStatus.State.IDLE, "Starting…");
        new Thread(() -> run(action), "questlab-root").start();
        return START_NOT_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) { return null; }

    private void run(String action) {
        AdbClient adb = null;
        try {
            if (ACTION_REBOOT.equals(action)) {
                adb = connect(settings.maxRetries());
                repo.log("REBOOT requested");
                try { adb.reboot(); } catch (Throwable t) { repo.log("REBOOT " + t); }
                setState(RootStatus.State.IDLE, "Rebooting…");
                return;
            }
            if (ACTION_VERIFY.equals(action)) {
                adb = connect(settings.maxRetries());
                verifyOnly(adb);
                return;
            }
            if (ACTION_PROVISION.equals(action)) {
                adb = connect(settings.maxRetries());
                setState(RootStatus.State.PROVISIONING, "Pushing payload…");
                PayloadManager.Summary s = PayloadManager.ensure(this, adb, true);
                repo.log("PAYLOAD pushed=" + s.pushed + "/" + s.total
                        + " timer=" + s.timerBytes + " bytes");
                setState(RootStatus.State.IDLE, "Payload provisioned");
                return;
            }

            if (ACTION_BOOT.equals(action)) {
                if (!settings.autoRoot()) {
                    repo.log("BOOT skipped: auto-root disabled");
                    setState(RootStatus.State.IDLE, "Auto-root disabled");
                    return;
                }
                if (bootId.equals(settings.lastAttemptBoot())) {
                    repo.log("BOOT skipped: already attempted " + bootId);
                    setState(RootStatus.State.IDLE, "Already attempted this boot");
                    return;
                }
                int delay = settings.delaySeconds();
                if (delay > 0) {
                    setState(RootStatus.State.WAITING_ADB, "Waiting " + delay + "s for boot…");
                    sleep(delay * 1000L);
                }
            }

            KeyManager keys = new KeyManager(this);
            if (!keys.hasKey()) {
                throw new IOException("No ADB key. Open Settings → ADB key → Generate, then authorize it.");
            }

            adb = connect(settings.maxRetries());
            repo.log("ADB_CONNECTED boot=" + bootId);

            // One authoritative state check: live root, half-dead root
            // (permissive/su mirror but su dead), or clean unrooted boot.
            String pre = adb.shell(VERIFY_CMD, 60_000);
            parseVerify(pre);
            repo.log("PRECHECK " + compact());
            if ("0".equals(suUid)) {
                boolean parked = !timerPid.isEmpty();
                repo.log("ROOT already live" + (parked ? " (parked timer " + timerPid + ")" : ""));
                finishRoot(parked ? RootStatus.State.ROOTED_PARKED : RootStatus.State.ROOTED,
                        parked ? "Root live; parked zombie — reboot before another attempt"
                               : "Root already live");
                return;
            }
            if (deadRoot()) {
                repo.log("DEAD_ROOT selinux=" + selinux + " su=" + suBinary
                        + " session=" + sessionDone);
                setState(RootStatus.State.NEEDS_REBOOT,
                        "Dead root session (SELinux " + selinux + ", su mirror " + suBinary
                        + ") — reboot before rooting again");
                notifications.alert(getString(R.string.notif_reboot),
                        "Reboot required before another root attempt");
                return;
            }

            settings.setLastAttemptBoot(bootId);
            setState(RootStatus.State.PROVISIONING, "Checking payload…");
            PayloadManager.Summary summary = PayloadManager.ensure(this, adb, false);
            repo.log("PAYLOAD pushed=" + summary.pushed + "/" + summary.total
                    + " timer=" + summary.timerBytes + " bytes");

            setState(RootStatus.State.CALIBRATING, "Warming tracefs…");
            String ids = adb.shell(exec("timer", "ids"), 180_000);
            repo.log("IDS1 " + tail(ids, 3));
            ids = adb.shell(exec("timer", "ids"), 180_000);
            repo.log("IDS2 " + tail(ids, 3));

            setState(RootStatus.State.ROOTING, "Running payload…");
            String rootOut = PayloadManager.DIR + "/questlab-root.out";
            String rootRc = PayloadManager.DIR + "/questlab-root.rc";
            // Detach: a failed plant parks the timer process forever and it
            // inherits the shell's PTY, which would otherwise hang the stream.
            String launch = "cd " + PayloadManager.DIR + "; rm -f questlab-root.out questlab-root.rc; "
                    + "nohup sh -c '" + exec("timer", "caps run " + PayloadManager.DIR + "/session.sh")
                    + " > " + rootOut + " 2>&1; echo $? > " + rootRc
                    + "' </dev/null >/dev/null 2>&1 &";
            try {
                adb.shell(launch, 4_000);
            } catch (Throwable t) {
                // The detached payload's daemons can hold the PTY open, so the
                // launch shell timing out is expected; poll for root instead.
                repo.log("ROOT launch shell: " + t);
            }
            repo.log("ROOT launched detached");

            boolean rooted = false;
            boolean exited = false;
            Integer rc = null;
            long deadline = System.currentTimeMillis() + 180_000L;
            while (System.currentTimeMillis() < deadline) {
                sleep(2000);
                try {
                    Integer c = lastInt(adb.shell("cat " + rootRc + " 2>/dev/null", 10_000));
                    if (c != null) { rc = c; exited = true; }
                } catch (Throwable ignored) {}
                String check = adb.shell(VERIFY_CMD, 30_000);
                parseVerify(check);
                if ("0".equals(suUid)) { rooted = true; break; }
                if (exited && rc != null && rc != 0) break;
                if (exited && rc != null && rc == 0) {
                    sleep(1000);
                    parseVerify(adb.shell(VERIFY_CMD, 30_000));
                    if ("0".equals(suUid)) rooted = true;
                    break;
                }
            }

            String rootText = "";
            try {
                rootText = adb.shell("tail -n 120 " + rootOut + " 2>/dev/null; echo ---SESSION---; "
                        + "tail -n 8 " + PayloadManager.DIR + "/session.log 2>/dev/null", 15_000);
            } catch (Throwable ignored) {}
            repo.log("ROOT_OUTPUT\n" + tail(rootText, 40));

            if (rooted) {
                // A clean timer exit writes the rc file; a parked timer never does.
                for (int i = 0; i < 6 && !exited; i++) {
                    try {
                        Integer c = lastInt(adb.shell("cat " + rootRc + " 2>/dev/null", 10_000));
                        if (c != null) { rc = c; exited = true; }
                    } catch (Throwable ignored) {}
                    if (!exited) sleep(500);
                }
                boolean parked = !exited
                        || rootText.contains("PARKED=1")
                        || rootText.contains("parking without reap")
                        || !timerPid.isEmpty();
                RootStatus.State state = parked
                        ? RootStatus.State.ROOTED_PARKED : RootStatus.State.ROOTED;
                String detail = parked
                        ? "Root live; parked zombie — reboot before another attempt"
                        : "su available; SELinux " + selinux;
                setState(state, detail);

                try {
                    String post = adb.shell("su -c 'sh " + PayloadManager.DIR + "/post-root.sh'",
                            120_000);
                    repo.log("POST_ROOT " + tail(post, 8));
                } catch (Throwable postError) {
                    repo.log("POST_ROOT_FAIL " + postError);
                }
                finishRoot(state, detail);
            } else {
                throw new IOException("root failed: " + tail(rootText, 2));
            }
        } catch (Throwable t) {
            String msg = t.getMessage() == null ? t.toString() : t.getMessage();
            repo.log("FAIL " + msg);
            setState(RootStatus.State.FAILED, msg);
            notifications.alert(getString(R.string.notif_failed), msg);
        } finally {
            if (adb != null) adb.close();
            RUNNING.set(false);
            stopForeground(true);
            stopSelf();
        }
    }

    private AdbClient connect(int attempts) throws Exception {
        KeyManager keys = new KeyManager(this);
        if (!keys.hasKey()) throw new IOException("No ADB key");
        Exception last = null;
        for (int i = 1; i <= attempts; i++) {
            AdbClient adb = new AdbClient();
            try {
                adb.connect("127.0.0.1", settings.adbPort(), keys.load(), 3000);
                repo.log("ADB connected on attempt " + i);
                return adb;
            } catch (Exception e) {
                last = e;
                adb.close();
                if (i == 1 || i % 10 == 0) {
                    repo.log("ADB retry " + i + "/" + attempts + ": " + e);
                    setState(RootStatus.State.WAITING_ADB,
                            "Waiting for local ADB (" + i + "/" + attempts + ")");
                }
                sleep(1000);
            }
        }
        throw new IOException("ADB connect failed: " + last);
    }

    private void verifyOnly(AdbClient adb) throws Exception {
        String v = adb.shell(VERIFY_CMD, 60_000);
        parseVerify(v);
        repo.log("VERIFY " + compact());
        if ("0".equals(suUid)) {
            boolean parked = !timerPid.isEmpty();
            finishRoot(parked ? RootStatus.State.ROOTED_PARKED : RootStatus.State.ROOTED,
                    parked ? "Root live; parked zombie — reboot before another attempt"
                           : "Verified: su available");
        } else if (deadRoot()) {
            repo.log("DEAD_ROOT selinux=" + selinux + " su=" + suBinary
                    + " session=" + sessionDone);
            setState(RootStatus.State.NEEDS_REBOOT,
                    "Dead root session (SELinux " + selinux + ", su mirror " + suBinary
                    + ") — reboot required");
            notifications.alert(getString(R.string.notif_reboot),
                    "Reboot required before another root attempt");
        } else {
            setState(RootStatus.State.FAILED, "Not rooted (su uid="
                    + (suUid.isEmpty() ? "?" : suUid) + ")");
        }
    }

    private void parseVerify(String text) {
        String uid = "", se = "", mg = "", su = "", ses = "", tmr = "";
        for (String line : text.split("\\r?\\n")) {
            String t = line.trim();
            if (t.startsWith("UID=")) uid = t.substring(4).trim();
            else if (t.startsWith("ENFORCE=")) se = t.substring(8).trim();
            else if (t.startsWith("MAGISK=")) mg = t.substring(7).trim();
            else if (t.startsWith("SU=")) su = t.substring(3).trim();
            else if (t.startsWith("SESSION=")) ses = t.substring(8).trim();
            else if (t.startsWith("TIMER=")) tmr = t.substring(6).trim();
        }
        suUid = uid;
        selinux = se;
        magisk = mg;
        suBinary = su;
        sessionDone = ses;
        timerPid = tmr;
    }

    private String compact() {
        return "UID=" + suUid + " ENFORCE=" + selinux + " MAGISK=" + magisk
                + " SU=" + suBinary + " TIMER=" + timerPid + " SESSION=" + sessionDone;
    }

    /** Permissive/su mirror present but su does not answer: half-dead session. */
    private boolean deadRoot() {
        boolean permissive = "permissive".equalsIgnoreCase(selinux.trim());
        boolean suPresent = "1".equals(suBinary.trim());
        return !"0".equals(suUid.trim()) && (permissive || suPresent);
    }

    private static Integer lastInt(String text) {
        if (text == null) return null;
        String[] lines = text.split("\\r?\\n");
        for (int i = lines.length - 1; i >= 0; i--) {
            String t = lines[i].trim();
            if (t.matches("-?\\d+")) {
                try { return Integer.parseInt(t); } catch (NumberFormatException ignored) {}
            }
        }
        return null;
    }

    private String suUid(AdbClient adb) {
        try {
            String out = adb.shell("echo UID=$(su -c id -u 2>/dev/null || echo -1)", 20_000);
            for (String line : out.split("\\r?\\n")) {
                String t = line.trim();
                if (t.startsWith("UID=")) return t.substring(4).trim();
            }
        } catch (Throwable ignored) {
        }
        return "";
    }

    private String parseUid(String text) {
        String[] lines = text.split("\\r?\\n");
        for (int i = lines.length - 1; i >= 0; i--) {
            String t = lines[i].trim();
            if (t.matches("\\d+")) return t;
        }
        return "";
    }

    private String readSelinux(AdbClient adb) {
        try { return adb.shell("getenforce", 10_000).trim(); } catch (Throwable t) { return ""; }
    }

    private String readMagisk(AdbClient adb) {
        try { return adb.shell("pidof magiskd", 10_000).trim(); } catch (Throwable t) { return ""; }
    }

    private void finishRoot(RootStatus.State state, String detail) {
        lastRun = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date());
        settings.setLastRun(lastRun);
        setState(state, detail);
        if (state == RootStatus.State.ROOTED_PARKED) {
            notifications.alert(getString(R.string.notif_parked), detail);
        } else {
            notifications.update(getString(R.string.notif_rooted));
        }
    }

    private void setState(RootStatus.State state, String detail) {
        RootStatus s = new RootStatus(state, detail, selinux, magisk, bootId, suUid, lastRun);
        repo.setStatus(s);
        if (notifications != null) notifications.update(detail);
    }

    private static String exec(String name, String args) {
        return PayloadManager.DIR + "/" + name + " " + args;
    }

    private static String tail(String text, int lines) {
        String[] all = text.split("\\r?\\n");
        int start = Math.max(0, all.length - lines);
        StringBuilder sb = new StringBuilder();
        for (int i = start; i < all.length; i++) {
            if (all[i].trim().isEmpty()) continue;
            sb.append(all[i]).append('\n');
        }
        return sb.toString().trim();
    }

    private static void sleep(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException ignored) {}
    }

    private String readBootId() {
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
