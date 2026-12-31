package com.questlab.console;

import android.app.Activity;
import android.os.Bundle;
import android.widget.ScrollView;
import android.widget.TextView;

public class LogActivity extends Activity {
    private StatusRepository repo;
    private TextView logText;
    private ScrollView scroll;
    private StatusRepository.LogListener logListener;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_log);

        repo = StatusRepository.get(this);
        logText = findViewById(R.id.log_text);
        scroll = findViewById(R.id.log_scroll);

        findViewById(R.id.btn_back).setOnClickListener(v -> finish());
        findViewById(R.id.btn_share).setOnClickListener(v ->
                Diagnostics.shareText(this, "QuestLab log", repo.logText()));
        findViewById(R.id.btn_clear).setOnClickListener(v -> {
            repo.clearLog();
            logText.setText(R.string.log_empty);
        });

        refresh();
        logListener = line -> runOnUiThread(() -> {
            String current = logText.getText().toString();
            if (current.equals(getString(R.string.log_empty))) current = "";
            logText.setText(current + line + "\n");
            scroll.post(() -> scroll.fullScroll(ScrollView.FOCUS_DOWN));
        });
        repo.addLogListener(logListener);
    }

    @Override
    protected void onDestroy() {
        repo.removeLogListener(logListener);
        super.onDestroy();
    }

    private void refresh() {
        String text = repo.logText();
        logText.setText(text.isEmpty() ? getString(R.string.log_empty) : text);
        scroll.post(() -> scroll.fullScroll(ScrollView.FOCUS_DOWN));
    }
}
