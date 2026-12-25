package com.berguemzina.micamara;

import static com.berguemzina.micamara.Textos.t;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.text.format.DateFormat;
import android.view.View;
import android.widget.RemoteViews;

import java.io.File;
import java.util.Date;

/** La última imagen de la cámara en la pantalla de inicio. */
public final class Widget extends AppWidgetProvider {
    @Override public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        pintar(c);
    }

    static void pintar(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        if (m == null) return;
        int[] ids = m.getAppWidgetIds(new ComponentName(c, Widget.class));
        if (ids.length == 0) return;
        Almacen a = new Almacen(c);
        Camara cual = null;
        File foto = null;
        for (Camara x : a.camaras()) { // La que tenga la imagen más nueva.
            File f = Historial.ultima(c, x.id);
            if (cual == null || f.lastModified() > foto.lastModified()) {
                cual = x;
                foto = f;
            }
        }
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget);
        Bitmap b = foto == null ? null : chica(foto, 640);
        v.setViewVisibility(R.id.imagen, b == null ? View.GONE : View.VISIBLE);
        if (b != null) v.setImageViewBitmap(R.id.imagen, b);
        v.setTextViewText(R.id.nombre, cual == null ? "Mi Cámara" : b == null ? cual.nombre + t("  ·  Toca para verla") : cual.nombre + "  ·  " + DateFormat.getTimeFormat(c).format(new Date(foto.lastModified())));
        v.setContentDescription(R.id.imagen, t("Última imagen de la cámara"));
        Intent i = new Intent(c, PrincipalActivity.class);
        if (cual != null) i.putExtra("camara", cual.id);
        v.setOnClickPendingIntent(R.id.raiz, PendingIntent.getActivity(c, 6, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT));
        m.updateAppWidget(ids, v);
    }

    /** Una foto encogida, sin cargarla entera en memoria. */
    static Bitmap chica(File f, int ancho) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getPath(), o);
        if (o.outWidth <= 0) return null;
        o.inSampleSize = Integer.highestOneBit(Math.max(1, o.outWidth / ancho));
        o.inJustDecodeBounds = false;
        return BitmapFactory.decodeFile(f.getPath(), o);
    }
}
