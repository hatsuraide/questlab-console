package com.questlab.console;

import com.cgutman.adblib.AdbConnection;
import com.cgutman.adblib.AdbStream;

import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.IOException;

/** Minimal ADB sync: push one file. Used to provision the payload. */
public final class AdbSync {

    public static void push(AdbConnection conn, String remotePath, byte[] data) throws Exception {
        Log.i("QuestLab", "SYNC open " + remotePath + " " + data.length);
        AdbStream stream = conn.open("sync:");
        try {
            // adbd's v1 SEND spec is "<path>,<mode>" (mode parsed with strtoul base 0).
            send(stream, "SEND", (remotePath + ",0644").getBytes("UTF-8"));

            int maxData = conn.getMaxData();
            if (maxData <= 16) maxData = 4096;
            int chunkSize = Math.min(32 * 1024, maxData - 8);
            int offset = 0;
            while (offset < data.length) {
                int len = Math.min(chunkSize, data.length - offset);
                ByteArrayOutputStream msg = new ByteArrayOutputStream(8 + len);
                msg.write("DATA".getBytes("UTF-8"));
                writeInt(msg, len);
                msg.write(data, offset, len);
                stream.write(msg.toByteArray());
                offset += len;
            }

            ByteArrayOutputStream done = new ByteArrayOutputStream(8);
            done.write("DONE".getBytes("UTF-8"));
            writeInt(done, 0);
            stream.write(done.toByteArray());

            String response = new String(readFully(stream, 4), "UTF-8");
            if ("FAIL".equals(response)) {
                int len = readInt(readFully(stream, 4));
                String message = new String(readFully(stream, len), "UTF-8");
                throw new IOException("sync failed: " + message);
            }
            if (!"OKAY".equals(response)) {
                throw new IOException("unexpected sync response: " + response);
            }

            stream.write("QUIT".getBytes("UTF-8"));
        } finally {
            try { stream.close(); } catch (Throwable ignored) {}
        }
    }

    private static void send(AdbStream stream, String id, byte[] payload) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream(8 + payload.length);
        out.write(id.getBytes("UTF-8"));
        writeInt(out, payload.length);
        out.write(payload);
        stream.write(out.toByteArray());
    }

    private static void writeInt(ByteArrayOutputStream out, int value) {
        out.write(value & 0xff);
        out.write((value >>> 8) & 0xff);
        out.write((value >>> 16) & 0xff);
        out.write((value >>> 24) & 0xff);
    }

    private static int readInt(byte[] b) {
        return (b[0] & 0xff) | ((b[1] & 0xff) << 8)
                | ((b[2] & 0xff) << 16) | ((b[3] & 0xff) << 24);
    }

    private static byte[] readFully(AdbStream stream, int len) throws Exception {
        byte[] out = new byte[len];
        int off = 0;
        while (off < len) {
            byte[] chunk = stream.read();
            if (chunk == null) throw new IOException("sync stream closed");
            int n = Math.min(chunk.length, len - off);
            System.arraycopy(chunk, 0, out, off, n);
            off += n;
        }
        return out;
    }
}
