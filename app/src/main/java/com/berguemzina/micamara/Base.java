package com.berguemzina.micamara;

import android.app.Activity;
import android.content.Context;
import android.view.View;

/** Cualquier pantalla, en el idioma elegido. */
abstract class Base extends Activity {
    @Override protected void attachBaseContext(Context c) {
        super.attachBaseContext(Textos.vestir(c));
    }

    @Override public void setContentView(int diseno) {
        super.setContentView(diseno);
        // Que una línea en árabe que empieza por el nombre de la cámara también vaya a la derecha.
        if (Textos.arabe(this)) getWindow().getDecorView().setTextDirection(View.TEXT_DIRECTION_RTL);
        Textos.vestir(findViewById(android.R.id.content));
    }
}
