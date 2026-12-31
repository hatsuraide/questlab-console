package com.questlab.console;

import android.content.Context;
import android.util.Base64;

import com.cgutman.adblib.AdbBase64;
import com.cgutman.adblib.AdbCrypto;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.util.Locale;

/** Owns the app's ADB keypair and its authorization. */
public final class KeyManager {
    private static final String PRIV = "adbkey";
    private static final String PUB = "adbkey.pub";
    private static final String ADB = "adbkey.adb";

    public static final class Result {
        public final int code;
        public final String output;
        Result(int code, String output) { this.code = code; this.output = output; }
        public boolean ok() { return code == 0; }
    }

    private static final class B64 implements AdbBase64 {
        @Override public String encodeToString(byte[] data) {
            return Base64.encodeToString(data, Base64.NO_WRAP);
        }
    }

    private final Context c;

    public KeyManager(Context context) { c = context.getApplicationContext(); }

    public boolean hasKey() { return priv().isFile() && pub().isFile(); }

    private File priv() { return new File(c.getFilesDir(), PRIV); }
    private File pub() { return new File(c.getFilesDir(), PUB); }
    private File adb() { return new File(c.getFilesDir(), ADB); }

    public void generate() throws Exception {
        AdbCrypto crypto = AdbCrypto.generateAdbKeyPair(new B64());
        crypto.saveAdbKeyPair(priv(), pub());
        String key = new String(crypto.getAdbPublicKeyPayload(), "UTF-8")
                .replace("\u0000", "")
                .replace("unknown@unknown", "questlab@console")
                .trim();
        FileOutputStream out = new FileOutputStream(adb());
        out.write(key.getBytes("UTF-8"));
        out.close();
    }

    public AdbCrypto load() throws Exception {
        return AdbCrypto.loadAdbKeyPair(new B64(), priv(), pub());
    }

    public String publicKeyString() {
        try {
            return read(adb()).trim();
        } catch (Throwable t) {
            return "";
        }
    }

    public String fingerprint() {
        try {
            byte[] der = readBytes(pub());
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] d = md.digest(der);
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < d.length; i++) {
                if (i > 0) sb.append(':');
                sb.append(String.format(Locale.US, "%02X", d[i]));
            }
            return sb.toString();
        } catch (Throwable t) {
            return "";
        }
    }

    /**
     * Append the app key to adb_keys and restart adbd. Requires a live root
     * session (Magisk will prompt the first time).
     */
    public Result authorizeWithSu() {
        String key = publicKeyString();
        if (key.isEmpty()) return new Result(1, "no key generated");
        // adb_keys is system:shell 0640. The rooted shell has no
        // CAP_DAC_OVERRIDE, so append as uid 1000 (system, the owner), then
        // restart adbd as uid 0.
        String cmd = "mkdir -p /data/misc/adb; test -f /data/misc/adb/adb_keys || " +
                "touch /data/misc/adb/adb_keys; " +
                "grep -qF \"" + key + "\" /data/misc/adb/adb_keys || " +
                "echo \"" + key + "\" >> /data/misc/adb/adb_keys; " +
                "chmod 640 /data/misc/adb/adb_keys";
        try {
            Process p = Runtime.getRuntime().exec(new String[]{"su", "1000", "-c", cmd});
            String out = drain(p.getInputStream()) + drain(p.getErrorStream());
            int code = p.waitFor();
            if (code != 0) return new Result(code, out.trim());
            Process restart = Runtime.getRuntime().exec(new String[]{"su", "0", "-c",
                    "setprop ctl.restart adbd"});
            out += drain(restart.getInputStream()) + drain(restart.getErrorStream());
            int rcode = restart.waitFor();
            return new Result(rcode, out.trim());
        } catch (Throwable t) {
            return new Result(1, String.valueOf(t));
        }
    }

    private static String drain(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] b = new byte[4096];
        int n;
        while ((n = in.read(b)) > 0) out.write(b, 0, n);
        return out.toString("UTF-8");
    }

    private static byte[] readBytes(File f) throws IOException {
        InputStream in = new java.io.FileInputStream(f);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] b = new byte[4096];
        int n;
        while ((n = in.read(b)) > 0) out.write(b, 0, n);
        in.close();
        return out.toByteArray();
    }

    private static String read(File f) throws IOException {
        return new String(readBytes(f), "UTF-8");
    }
}
