package com.berguemzina.micamara;

import android.app.Application;
import android.content.ComponentName;
import android.content.pm.PackageManager;
import android.content.res.Configuration;

public final class App extends Application {
    @Override public void onCreate() {
        super.onCreate();
        Textos.cargar(this);
        if (!Aparato.tele(this)) return;
        ComponentName s = new ComponentName(this, Salvapantallas.class);
        PackageManager p = getPackageManager();
        if (p.getComponentEnabledSetting(s) != PackageManager.COMPONENT_ENABLED_STATE_ENABLED) p.setComponentEnabledSetting(s, PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP);
    }

    @Override public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        Textos.cargar(this);
    }
}
