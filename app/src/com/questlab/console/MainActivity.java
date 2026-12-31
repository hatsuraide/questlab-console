package com.questlab.console;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.widget.Button;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity implements StatusRepository.Listener {
    private static final String PANEL_PKG = "com.questlab.agentpanel";

    private SettingsStore settings;
    private StatusRepository repo;

    private TextView statusTitle;
    private TextView statusDetail;
    private TextView statusMeta;
    private TextView statusLast;
    private TextView txtVersion;

    private Switch swAuto;
    private Switch swOta;
    private Switch swHorizon;
    private Switch swAwake;
    private Button btnRoot;
    private long lastAutoVerify;
    private boolean skipNextAutoVerify;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        settings = new SettingsStore(this);
        repo = StatusRepository.get(this);
        repo.addListener(this);

        statusTitle = findViewById(R.id.status_title);
        statusDetail = findViewById(R.id.status_detail);
        statusMeta = findViewById(R.id.status_meta);
        statusLast = findViewById(R.id.status_last);
        txtVersion = findViewById(R.id.txt_version);

        swAuto = findViewById(R.id.sw_auto);
        swOta = findViewById(R.id.sw_ota);
        swHorizon = findViewById(R.id.sw_horizon);
        swAwake = findViewById(R.id.sw_awake);

        btnRoot = findViewById(R.id.btn_root);
        btnRoot.setOnClickListener(v -> rootNow());
        findViewById(R.id.btn_verify).setOnClickListener(v -> start(RootService.ACTION_VERIFY));
        findViewById(R.id.btn_settings).setOnClickListener(v ->
                startActivity(new Intent(this, SettingsActivity.class)));
        findViewById(R.id.btn_logs).setOnClickListener(v ->
                startActivity(new Intent(this, LogActivity.class)));
        findViewById(R.id.btn_panel).setOnClickListener(v -> launchPanel(false));

        bindSwitch(swAuto, settings.autoRoot(), settings::setAutoRoot);
        bindSwitch(swOta, settings.blockOta(), settings::setBlockOta);
        bindSwitch(swHorizon, settings.disableHorizon(), settings::setDisableHorizon);
        bindSwitch(swAwake, settings.keepAwake(), settings::setKeepAwake);

        try {
            String v = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            txtVersion.setText(getString(R.string.version, v));
        } catch (Throwable ignored) {
            txtVersion.setText(getString(R.string.version, "0.1.0"));
        }

        requestNotificationPermission();
        handleExtras(getIntent());
        if (!skipNextAutoVerify) autoVerify();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleExtras(intent);
    }

    /** Small automation surface: am start ... --ez open_settings true. */
    private void handleExtras(Intent intent) {
        if (intent == null) return;
        if (intent.getBooleanExtra("root_now", false)
                || intent.getBooleanExtra("reboot", false)
                || intent.getBooleanExtra("provision", false)) {
            skipNextAutoVerify = true;
        }
        if (intent.getBooleanExtra("generate_key", false)) {
            try {
                new KeyManager(this).generate();
                Toast.makeText(this, R.string.key_generated, Toast.LENGTH_SHORT).show();
            } catch (Throwable t) {
                Toast.makeText(this, "Key generation failed: " + t, Toast.LENGTH_LONG).show();
            }
        }
        if (intent.getBooleanExtra("open_settings", false)) {
            startActivity(new Intent(this, SettingsActivity.class));
        }
        if (intent.getBooleanExtra("provision", false)) {
            start(RootService.ACTION_PROVISION);
        }
        if (intent.getBooleanExtra("root_now", false)) {
            start(RootService.ACTION_ROOT_NOW);
        }
        if (intent.getBooleanExtra("reboot", false)) {
            start(RootService.ACTION_REBOOT);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshSwitches();
        updateStatus(repo.status());
        if (skipNextAutoVerify) {
            skipNextAutoVerify = false;
        } else {
            autoVerify();
        }
    }

    /** Refresh the dashboard from the device whenever the app comes forward. */
    private void autoVerify() {
        long now = System.currentTimeMillis();
        if (now - lastAutoVerify < 10_000L) return;
        lastAutoVerify = now;
        Intent i = new Intent(this, RootService.class);
        i.setAction(RootService.ACTION_VERIFY);
        startForegroundService(i);
    }

    @Override
    protected void onDestroy() {
        repo.removeListener(this);
        super.onDestroy();
    }

    private interface BoolSetter { void set(boolean value); }

    private void bindSwitch(Switch view, boolean initial, BoolSetter setter) {
        view.setOnCheckedChangeListener(null);
        view.setChecked(initial);
        view.setOnCheckedChangeListener((buttonView, isChecked) -> setter.set(isChecked));
    }

    private void refreshSwitches() {
        setChecked(swAuto, settings.autoRoot());
        setChecked(swOta, settings.blockOta());
        setChecked(swHorizon, settings.disableHorizon());
        setChecked(swAwake, settings.keepAwake());
    }

    private void setChecked(Switch view, boolean value) {
        if (view.isChecked() == value) return;
        view.setOnCheckedChangeListener(null);
        view.setChecked(value);
        view.setOnCheckedChangeListener((buttonView, isChecked) -> {
            if (view == swAuto) settings.setAutoRoot(isChecked);
            else if (view == swOta) settings.setBlockOta(isChecked);
            else if (view == swHorizon) settings.setDisableHorizon(isChecked);
            else if (view == swAwake) settings.setKeepAwake(isChecked);
        });
    }

    private void rootNow() {
        RootStatus status = repo.status();
        if (status.needsReboot()) {
            new AlertDialog.Builder(this)
                    .setTitle(R.string.reboot_confirm_title)
                    .setMessage(R.string.reboot_confirm)
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton(R.string.btn_reboot,
                            (d, w) -> start(RootService.ACTION_REBOOT))
                    .show();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(R.string.root_confirm_title)
                .setMessage(R.string.root_confirm)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.btn_root_now, (d, w) -> start(RootService.ACTION_ROOT_NOW))
                .show();
    }

    private void start(String action) {
        Intent i = new Intent(this, RootService.class);
        i.setAction(action);
        startForegroundService(i);
        int msg = RootService.ACTION_REBOOT.equals(action)
                ? R.string.reboot_running : R.string.root_running;
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }

    private void launchPanel(boolean pair) {
        Intent i = getPackageManager().getLaunchIntentForPackage(PANEL_PKG);
        if (i == null) {
            Toast.makeText(this, R.string.panel_missing, Toast.LENGTH_LONG).show();
            return;
        }
        i.putExtra("server_url", settings.panelUrl());
        String code = settings.pairCode();
        if (pair && !code.isEmpty()) i.putExtra("pair_code", code);
        startActivity(i);
        Toast.makeText(this, R.string.panel_opened, Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onStatus(RootStatus status) {
        updateStatus(status);
    }

    private void updateStatus(RootStatus s) {
        String label;
        int color;
        switch (s.state) {
            case ROOTED:
                label = getString(R.string.status_rooted);
                color = getColor(R.color.ok);
                break;
            case ROOTED_PARKED:
                label = getString(R.string.status_parked);
                color = getColor(R.color.ok);
                break;
            case NEEDS_REBOOT:
                label = getString(R.string.status_needs_reboot);
                color = getColor(R.color.warn);
                break;
            case WAITING_ADB:
                label = getString(R.string.status_waiting);
                color = getColor(R.color.accent);
                break;
            case PROVISIONING:
                label = getString(R.string.status_provisioning);
                color = getColor(R.color.accent);
                break;
            case CALIBRATING:
                label = getString(R.string.status_calibrating);
                color = getColor(R.color.accent);
                break;
            case ROOTING:
                label = getString(R.string.status_rooting);
                color = getColor(R.color.accent);
                break;
            case VERIFYING:
                label = getString(R.string.status_verify);
                color = getColor(R.color.accent);
                break;
            case FAILED:
                label = getString(R.string.status_failed);
                color = getColor(R.color.danger);
                break;
            case IDLE:
                label = getString(R.string.status_idle);
                color = getColor(R.color.muted);
                break;
            default:
                label = getString(R.string.status_unknown);
                color = getColor(R.color.muted);
                break;
        }
        statusTitle.setText(label);
        statusTitle.setTextColor(color);
        statusDetail.setText(s.detail);

        String se = s.selinux.isEmpty() ? "—" : s.selinux;
        String mg = s.magisk.isEmpty() ? "—" : s.magisk;
        String boot = s.bootId.isEmpty() ? "—" : s.bootId.substring(0, Math.min(8, s.bootId.length()));
        statusMeta.setText(getString(R.string.status_meta, se, mg, boot));
        statusLast.setText(getString(R.string.status_last,
                s.lastRun.isEmpty() ? "never" : s.lastRun));
        if (btnRoot != null) {
            btnRoot.setText(s.needsReboot() ? R.string.btn_reboot : R.string.btn_root_now);
        }
    }

    private void requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
        }
    }
}
