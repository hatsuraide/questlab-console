package com.questlab.console;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;

/** Process-wide status + log bus. */
public final class StatusRepository {
    private static final String TAG = "QuestLab";
    private static final int MAX_MEMORY_LOG = 200_000;
    private static final long MAX_FILE_LOG = 512_000;
    private static volatile StatusRepository instance;

    public interface Listener { void onStatus(RootStatus status); }
    public interface LogListener { void onLog(String line); }

    private final Context app;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();
    private final CopyOnWriteArrayList<LogListener> logListeners = new CopyOnWriteArrayList<>();
    private final StringBuilder log = new StringBuilder();
    private final SimpleDateFormat clock = new SimpleDateFormat("HH:mm:ss", Locale.US);

    private RootStatus status = RootStatus.unknown();

    private StatusRepository(Context context) {
        this.app = context.getApplicationContext();
    }

    public static StatusRepository get(Context context) {
        if (instance == null) {
            synchronized (StatusRepository.class) {
                if (instance == null) instance = new StatusRepository(context);
            }
        }
        return instance;
    }

    public RootStatus status() { return status; }

    public void setStatus(RootStatus next) {
        status = next;
        main.post(() -> {
            for (Listener l : listeners) l.onStatus(next);
        });
    }

    public void addListener(Listener l) { if (l != null) listeners.addIfAbsent(l); }
    public void removeListener(Listener l) { listeners.remove(l); }
    public void addLogListener(LogListener l) { if (l != null) logListeners.addIfAbsent(l); }
    public void removeLogListener(LogListener l) { logListeners.remove(l); }

    public void log(String message) {
        String line = clock.format(new Date()) + "  " + message;
        Log.i(TAG, message);
        synchronized (log) {
            log.append(line).append('\n');
            if (log.length() > MAX_MEMORY_LOG) {
                log.delete(0, log.length() - MAX_MEMORY_LOG);
            }
        }
        appendFile(line);
        main.post(() -> {
            for (LogListener l : logListeners) l.onLog(line);
        });
    }

    public String logText() {
        synchronized (log) { return log.toString(); }
    }

    public void clearLog() {
        synchronized (log) { log.setLength(0); }
        File f = new File(app.getFilesDir(), "questlab.log");
        //noinspection ResultOfMethodCallIgnored
        f.delete();
    }

    private void appendFile(String line) {
        try {
            File f = new File(app.getFilesDir(), "questlab.log");
            if (f.length() > MAX_FILE_LOG) {
                File old = new File(app.getFilesDir(), "questlab.log.1");
                //noinspection ResultOfMethodCallIgnored
                old.delete();
                //noinspection ResultOfMethodCallIgnored
                f.renameTo(old);
            }
            FileOutputStream out = new FileOutputStream(f, true);
            out.write((line + "\n").getBytes("UTF-8"));
            out.close();
        } catch (Throwable ignored) {
        }
    }
}
