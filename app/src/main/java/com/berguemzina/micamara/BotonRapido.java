package com.berguemzina.micamara;

import static com.berguemzina.micamara.Textos.t;

import android.app.PendingIntent;
import android.content.Intent;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

/** El botón del panel de arriba del teléfono: enciende y apaga los avisos. */
public final class BotonRapido extends TileService {
    private boolean hay() {
        for (Camara c : new Almacen(this).camaras()) if (c.vigilar) return true;
        return false;
    }

    private void pintar() {
        Tile t = getQsTile();
        if (t == null) return;
        boolean si = hay() && !new Almacen(this).vigilancia().pausada;
        t.setState(si ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        t.setSubtitle(si ? t("Vigilando") : t("Apagada"));
        t.updateTile();
    }

    @Override public void onStartListening() {
        pintar();
    }

    @SuppressWarnings("StartActivityAndCollapseDeprecated")
    @Override public void onClick() {
        if (!hay()) { // Aún no se ha elegido ninguna cámara: se lleva a donde se elige.
            Intent i = new Intent(this, VigilanciaActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if (Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(PendingIntent.getActivity(this, 5, i, PendingIntent.FLAG_IMMUTABLE));
            else startActivityAndCollapse(i);
            return;
        }
        Almacen a = new Almacen(this);
        Almacen.Vigilancia v = a.vigilancia();
        v.pausada = !v.pausada;
        a.vigilancia(v);
        Vigilante.ajustar(this);
        pintar();
    }
}
