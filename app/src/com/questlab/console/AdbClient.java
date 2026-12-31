package com.questlab.console;

import com.cgutman.adblib.AdbConnection;
import com.cgutman.adblib.AdbCrypto;
import com.cgutman.adblib.AdbStream;

import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** Thin wrapper around AdbLib: connect and run shell commands. */
public final class AdbClient implements Closeable {
    private Socket socket;
    private AdbConnection connection;
    private String host;
    private int port;
    private AdbCrypto crypto;
    private int connectTimeoutMs;

    public void connect(String host, int port, AdbCrypto crypto, int connectTimeoutMs) throws Exception {
        this.host = host;
        this.port = port;
        this.crypto = crypto;
        this.connectTimeoutMs = connectTimeoutMs;
        openConnection();
    }

    /**
     * adbd on Horizon OS closes the transport after a shell stream exits, so
     * every shell command gets a fresh TCP + ADB connection. Slower than
     * reusing one, but the old one-shot auto-root app did the same thing by
     * running a single monolithic shell script.
     */
    private synchronized void openConnection() throws Exception {
        close();
        Socket s = new Socket();
        s.setTcpNoDelay(true);
        s.connect(new InetSocketAddress(host, port), connectTimeoutMs);
        s.setSoTimeout(600_000);
        AdbConnection c = AdbConnection.create(s, crypto);
        c.connect();
        socket = s;
        connection = c;
        Log.i("QuestLab", "ADB open " + host + ":" + port);
    }

    public synchronized AdbConnection connection() throws Exception {
        if (connection == null) openConnection();
        return connection;
    }

    public String shell(String command, long timeoutMs) throws Exception {
        String tag = command.length() > 70 ? command.substring(0, 70) : command;
        tag = tag.replace('\n', ' ');
        Log.i("QuestLab", "SHELL> " + tag);
        try {
            openConnection();
            final AdbConnection c = connection;
            AdbStream stream = c.open("shell:");
            try {
                stream.write(command + "\nexit\n");

                ExecutorService exec = Executors.newSingleThreadExecutor();
                Future<String> future = exec.submit(() -> readAll(stream));
                try {
                    String out = future.get(timeoutMs, TimeUnit.MILLISECONDS);
                    Log.i("QuestLab", "SHELL< " + out.length() + " bytes");
                    return out;
                } catch (TimeoutException e) {
                    throw new IOException("shell timeout after " + timeoutMs + " ms", e);
                } finally {
                    exec.shutdownNow();
                }
            } finally {
                try { stream.close(); } catch (Throwable ignored) {}
                close();
            }
        } catch (Exception e) {
            Log.i("QuestLab", "SHELL! " + e);
            throw e;
        }
    }

    private static String readAll(AdbStream stream) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            byte[] chunk;
            while ((chunk = stream.read()) != null) {
                out.write(chunk);
                if (out.size() > 8 * 1024 * 1024) break;
            }
        } catch (Throwable ignored) {
        }
        try {
            return out.toString("UTF-8");
        } catch (Throwable t) {
            return "";
        }
    }

    /** Ask adbd to reboot via the reboot: service; falls back to svc power reboot. */
    public void reboot() {
        try {
            openConnection();
            final AdbConnection c = connection;
            Thread t = new Thread(() -> {
                try { c.open("reboot:"); } catch (Throwable ignored) {}
            });
            t.setDaemon(true);
            t.start();
            try { t.join(2500); } catch (InterruptedException ignored) {}
        } catch (Throwable ignored) {
        }
        close();
        try { shell("svc power reboot", 5000); } catch (Throwable ignored) {}
    }

    @Override
    public void close() {
        try {
            if (connection != null) connection.close();
        } catch (Throwable ignored) {
        }
        try {
            if (socket != null) socket.close();
        } catch (Throwable ignored) {
        }
        connection = null;
        socket = null;
    }
}
