package com.questlab.console;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class RunReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        Intent service = new Intent(context, RootService.class);
        service.setAction(RootService.ACTION_ROOT_NOW);
        context.startForegroundService(service);
    }
}
