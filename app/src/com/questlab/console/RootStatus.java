package com.questlab.console;

/** Immutable snapshot of the root subsystem. */
public final class RootStatus {
    public enum State {
        UNKNOWN, IDLE, WAITING_ADB, PROVISIONING, CALIBRATING, ROOTING,
        VERIFYING, ROOTED, ROOTED_PARKED, NEEDS_REBOOT, FAILED
    }

    public final State state;
    public final String detail;
    public final String selinux;
    public final String magisk;
    public final String bootId;
    public final String suUid;
    public final String lastRun;
    public final long updatedAt;

    public RootStatus(State state, String detail, String selinux, String magisk,
                      String bootId, String suUid, String lastRun) {
        this.state = state;
        this.detail = detail == null ? "" : detail;
        this.selinux = selinux == null ? "" : selinux;
        this.magisk = magisk == null ? "" : magisk;
        this.bootId = bootId == null ? "" : bootId;
        this.suUid = suUid == null ? "" : suUid;
        this.lastRun = lastRun == null ? "" : lastRun;
        this.updatedAt = System.currentTimeMillis();
    }

    public boolean rooted() {
        return state == State.ROOTED || state == State.ROOTED_PARKED;
    }

    /** True when the only sane next action is a reboot. */
    public boolean needsReboot() {
        return state == State.ROOTED_PARKED || state == State.NEEDS_REBOOT;
    }

    public static RootStatus unknown() {
        return new RootStatus(State.UNKNOWN, "", "", "", "", "", "");
    }

    public static RootStatus idle() {
        return new RootStatus(State.IDLE, "", "", "", "", "", "");
    }
}
