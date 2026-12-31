package com.questlab.console;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (!Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) return;
        SettingsStore settings = new SettingsStore(context);
        if (!settings.autoRoot()) return;
        Intent service = new Intent(context, RootService.class);
        service.setAction(RootService.ACTION_BOOT);
        context.startForegroundService(service);
    }
}
