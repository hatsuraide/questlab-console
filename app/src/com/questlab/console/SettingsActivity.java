package com.questlab.console;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

public class SettingsActivity extends Activity {
    private static final String PANEL_PKG = "com.questlab.agentpanel";

    private SettingsStore settings;
    private KeyManager keys;

    private Switch swAuto, swOta, swHorizon, swAwake;
    private EditText editDelay, editRetries, editAdbPort, editPanelUrl, editPairCode;
    private TextView txtKeyStatus, txtPayloadStatus;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);

        settings = new SettingsStore(this);
        keys = new KeyManager(this);

        swAuto = findViewById(R.id.sw_auto);
        swOta = findViewById(R.id.sw_ota);
        swHorizon = findViewById(R.id.sw_horizon);
        swAwake = findViewById(R.id.sw_awake);
        editDelay = findViewById(R.id.edit_delay);
        editRetries = findViewById(R.id.edit_retries);
        editAdbPort = findViewById(R.id.edit_adb_port);
        editPanelUrl = findViewById(R.id.edit_panel_url);
        editPairCode = findViewById(R.id.edit_pair_code);
        txtKeyStatus = findViewById(R.id.txt_key_status);
        txtPayloadStatus = findViewById(R.id.txt_payload_status);

        findViewById(R.id.btn_back).setOnClickListener(v -> finish());

        swAuto.setOnCheckedChangeListener((v, c) -> settings.setAutoRoot(c));
        swOta.setOnCheckedChangeListener((v, c) -> settings.setBlockOta(c));
        swHorizon.setOnCheckedChangeListener((v, c) -> settings.setDisableHorizon(c));
        swAwake.setOnCheckedChangeListener((v, c) -> settings.setKeepAwake(c));

        numberWatcher(editDelay, 0, 300, settings.delaySeconds(), settings::setDelaySeconds);
        numberWatcher(editRetries, 1, 600, settings.maxRetries(), settings::setMaxRetries);
        numberWatcher(editAdbPort, 1, 65535, settings.adbPort(), settings::setAdbPort);

        editPanelUrl.addTextChangedListener(simpleWatcher(() -> settings.setPanelUrl(editPanelUrl.getText().toString())));
        editPairCode.addTextChangedListener(simpleWatcher(() -> settings.setPairCode(editPairCode.getText().toString())));

        findViewById(R.id.btn_open_panel).setOnClickListener(v -> launchPanel(false));
        findViewById(R.id.btn_pair_open).setOnClickListener(v -> launchPanel(true));

        findViewById(R.id.btn_generate_key).setOnClickListener(v -> generateKey());
        findViewById(R.id.btn_copy_key).setOnClickListener(v -> copyKey());
        findViewById(R.id.btn_authorize_key).setOnClickListener(v -> authorizeKey());
        findViewById(R.id.btn_provision).setOnClickListener(v -> start(RootService.ACTION_PROVISION));

        findViewById(R.id.btn_export_log).setOnClickListener(v -> Diagnostics.shareLog(this));
        findViewById(R.id.btn_copy_diag).setOnClickListener(v -> {
            Diagnostics.copyDiagnostics(this);
            toast(getString(R.string.diagnostics_copied));
        });
        findViewById(R.id.btn_reset).setOnClickListener(v -> resetSettings());

        load();
    }

    private void load() {
        swAuto.setChecked(settings.autoRoot());
        swOta.setChecked(settings.blockOta());
        swHorizon.setChecked(settings.disableHorizon());
        swAwake.setChecked(settings.keepAwake());
        editDelay.setText(String.valueOf(settings.delaySeconds()));
        editRetries.setText(String.valueOf(settings.maxRetries()));
        editAdbPort.setText(String.valueOf(settings.adbPort()));
        editPanelUrl.setText(settings.panelUrl());
        editPairCode.setText(settings.pairCode());
        updateKeyStatus();
        txtPayloadStatus.setText(PayloadManager.describe(this));
    }

    private interface IntSetter { void set(int value); }

    private void numberWatcher(EditText view, int min, int max, int fallback, IntSetter setter) {
        view.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                if (s.length() == 0) return;
                int v;
                try { v = Integer.parseInt(s.toString()); } catch (Throwable t) { return; }
                if (v < min || v > max) return;
                setter.set(v);
            }
        });
    }

    private TextWatcher simpleWatcher(Runnable save) {
        return new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) { save.run(); }
        };
    }

    private void updateKeyStatus() {
        if (keys.hasKey()) {
            txtKeyStatus.setText(getString(R.string.key_fingerprint, keys.fingerprint()));
        } else {
            txtKeyStatus.setText(R.string.key_none);
        }
    }

    private void generateKey() {
        try {
            keys.generate();
            updateKeyStatus();
            toast(getString(R.string.key_generated));
        } catch (Throwable t) {
            toast("Key generation failed: " + t);
        }
    }

    private void copyKey() {
        String key = keys.publicKeyString();
        if (key.isEmpty()) {
            toast(getString(R.string.key_none));
            return;
        }
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        cm.setPrimaryClip(ClipData.newPlainText("QuestLab ADB key", key));
        toast(getString(R.string.key_copied));
    }

    private void authorizeKey() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.btn_authorize_key)
                .setMessage(R.string.key_authorize_hint)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, (d, w) -> {
                    toast("Authorizing…");
                    new Thread(() -> {
                        KeyManager.Result r = keys.authorizeWithSu();
                        runOnUiThread(() -> toast(r.ok()
                                ? "Key authorized"
                                : "Authorization failed: " + r.output));
                    }, "key-auth").start();
                })
                .show();
    }

    private void launchPanel(boolean pair) {
        Intent i = getPackageManager().getLaunchIntentForPackage(PANEL_PKG);
        if (i == null) {
            toast(getString(R.string.panel_missing));
            return;
        }
        i.putExtra("server_url", settings.panelUrl());
        String code = settings.pairCode();
        if (pair && !code.isEmpty()) i.putExtra("pair_code", code);
        startActivity(i);
    }

    private void start(String action) {
        Intent i = new Intent(this, RootService.class);
        i.setAction(action);
        startForegroundService(i);
        toast("Started");
    }

    private void resetSettings() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.btn_reset)
                .setMessage(R.string.reset_confirm)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, (d, w) -> {
                    settings.reset();
                    load();
                })
                .show();
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }
}
