package com.berguemzina.micamara;

import android.content.Context;
import android.util.Log;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** La grabación de todo el día, en trozos de diez minutos. Cuando se llena el sitio, se borra lo más viejo. */
final class Continua {
    static final long TROZO = 10 * 60_000;
    /** Nunca se deja el aparato sin sitio, se haya elegido lo que se haya elegido. */
    private static final long LIBRE = 1500L << 20;

    private Continua() {}

    static File carpeta(Context c) {
        File f = new File(c.getFilesDir(), "continua");
        f.mkdirs();
        return f;
    }

    static List<Historial.Suceso> todos(Context c) {
        return Historial.todos(carpeta(c));
    }

    static long ocupa(Context c) {
        long n = 0;
        for (Historial.Suceso s : todos(c)) n += s.foto.length() + s.video.length();
        return n;
    }

    /** Prepara el sitio para otro trozo. null si no cabe ni borrando lo viejo. */
    static Historial.Suceso nuevo(Context c, String camara, int gigas) {
        File d = carpeta(c);
        List<Historial.Suceso> l = new ArrayList<>(todos(c));
        long suma = ocupa(c), tope = (long) gigas << 30;
        // Un trozo de diez minutos en alta calidad ronda los 150 MB.
        while (!l.isEmpty() && (suma + (150L << 20) > tope || d.getUsableSpace() < LIBRE)) {
            Historial.Suceso viejo = l.remove(l.size() - 1);
            suma -= viejo.foto.length() + viejo.video.length();
            Historial.borrar(viejo);
        }
        if (d.getUsableSpace() < LIBRE) {
            Log.w("MiCamara", "No queda sitio para grabar");
            return null;
        }
        return new Historial.Suceso(System.currentTimeMillis(), camara, d);
    }

    /** Lo que quedó a medias por un corte de luz o un cierre. */
    static void limpiarRestos(File d) {
        File[] l = d.listFiles((x, n) -> n.endsWith(".tmp"));
        if (l != null) for (File f : l) if (!f.delete()) Log.i("MiCamara", "No se borra " + f.getName());
    }
}
