package com.berguemzina.micamara;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Al encender el teléfono, al actualizar la app o a la hora pedida, la vigilancia sigue donde estaba. */
public final class Arranque extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        if (Vigilante.CALLAR.equals(i.getAction())) Alarma.parar();
        else Vigilante.ajustar(c);
    }
}
