package com.berguemzina.micamara;

import android.app.Application;
import android.content.res.Configuration;

public final class App extends Application {
    @Override public void onCreate() {
        super.onCreate();
        Textos.cargar(this);
    }

    @Override public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        Textos.cargar(this);
    }
}
