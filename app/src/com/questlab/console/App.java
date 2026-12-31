package com.questlab.console;

import android.app.Application;

public class App extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        StatusRepository.get(this);
    }
}
