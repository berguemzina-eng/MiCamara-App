package com.berguemzina.micamara;

import android.content.Context;
import android.content.pm.PackageManager;

final class Aparato {
    private Aparato() {}

    static boolean tele(Context c) {
        return c.getPackageManager().hasSystemFeature(PackageManager.FEATURE_LEANBACK);
    }
}
