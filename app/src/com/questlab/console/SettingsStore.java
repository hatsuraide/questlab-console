package com.questlab.console;

import android.content.Context;
import android.content.SharedPreferences;

/** Typed access to every setting. One source of truth for UI and service. */
public final class SettingsStore {
    private static final String PREFS = "questlab_settings";

    private final SharedPreferences p;

    public SettingsStore(Context context) {
        p = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public boolean autoRoot() { return p.getBoolean("auto_root", true); }
    public void setAutoRoot(boolean v) { p.edit().putBoolean("auto_root", v).apply(); }

    public int delaySeconds() { return clamp(p.getInt("delay_seconds", 8), 0, 300); }
    public void setDelaySeconds(int v) { p.edit().putInt("delay_seconds", clamp(v, 0, 300)).apply(); }

    public int maxRetries() { return clamp(p.getInt("max_retries", 60), 1, 600); }
    public void setMaxRetries(int v) { p.edit().putInt("max_retries", clamp(v, 1, 600)).apply(); }

    public int adbPort() { return clamp(p.getInt("adb_port", 5555), 1, 65535); }
    public void setAdbPort(int v) { p.edit().putInt("adb_port", clamp(v, 1, 65535)).apply(); }

    public boolean blockOta() { return p.getBoolean("block_ota", true); }
    public void setBlockOta(boolean v) { p.edit().putBoolean("block_ota", v).apply(); }

    public boolean disableHorizon() { return p.getBoolean("disable_horizon", true); }
    public void setDisableHorizon(boolean v) { p.edit().putBoolean("disable_horizon", v).apply(); }

    public boolean keepAwake() { return p.getBoolean("keep_awake", true); }
    public void setKeepAwake(boolean v) { p.edit().putBoolean("keep_awake", v).apply(); }

    public String panelUrl() {
        String v = p.getString("panel_url", "http://192.168.1.100:4096");
        return v == null || v.trim().isEmpty() ? "http://192.168.1.100:4096" : v.trim();
    }
    public void setPanelUrl(String v) { p.edit().putString("panel_url", v == null ? "" : v.trim()).apply(); }

    public String pairCode() {
        String v = p.getString("pair_code", "");
        return v == null ? "" : v.trim();
    }
    public void setPairCode(String v) { p.edit().putString("pair_code", v == null ? "" : v.trim()).apply(); }

    public String lastAttemptBoot() { return p.getString("last_attempt_boot", ""); }
    public void setLastAttemptBoot(String v) { p.edit().putString("last_attempt_boot", v).apply(); }

    public String lastRun() { return p.getString("last_run", ""); }
    public void setLastRun(String v) { p.edit().putString("last_run", v).apply(); }

    public void reset() { p.edit().clear().apply(); }

    public String snapshot() {
        return "auto_root=" + autoRoot()
                + "\ndelay_seconds=" + delaySeconds()
                + "\nmax_retries=" + maxRetries()
                + "\nadb_port=" + adbPort()
                + "\nblock_ota=" + blockOta()
                + "\ndisable_horizon=" + disableHorizon()
                + "\nkeep_awake=" + keepAwake()
                + "\npanel_url=" + panelUrl()
                + "\npair_code_set=" + !pairCode().isEmpty()
                + "\nlast_attempt_boot=" + lastAttemptBoot()
                + "\nlast_run=" + lastRun();
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
