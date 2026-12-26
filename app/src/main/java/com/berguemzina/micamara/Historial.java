package com.berguemzina.micamara;

import static com.berguemzina.micamara.Textos.t;

import android.content.Context;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Los movimientos guardados: una foto y, casi siempre, un vídeo de cada uno. */
final class Historial {
    private static final long MAXIMO = 1L << 30, DIAS = 30L * 24 * 3600_000;

    static final class Suceso {
        final long hora;
        final String camara;
        final File foto, video;
        /** Si existe, se movió algo pero no era una persona, y por eso no se avisó. */
        final File nadie;
        /** Qué era y en qué sitio; ver Que. */
        final File tipo;

        Suceso(long hora, String camara, File dir) {
            this.hora = hora;
            this.camara = camara;
            foto = new File(dir, hora + "_" + camara + ".jpg");
            video = new File(dir, hora + "_" + camara + ".mp4");
            nadie = new File(dir, hora + "_" + camara + ".nadie");
            tipo = new File(dir, hora + "_" + camara + ".tipo");
        }
    }

    private Historial() {}

    static File carpeta(Context c) {
        File f = new File(c.getFilesDir(), "movimientos");
        f.mkdirs();
        return f;
    }

    static Suceso nuevo(Context c, String camara, byte[] jpeg) throws IOException {
        limpiar(c);
        Suceso s = new Suceso(System.currentTimeMillis(), camara, carpeta(c));
        escribir(s.foto, jpeg);
        return s;
    }

    /** Lo último que se ha visto de cada cámara, para el widget y para elegir la zona. */
    static File ultima(Context c, String camara) {
        return new File(c.getFilesDir(), "ultima_" + camara + ".jpg");
    }

    static void escribir(File f, byte[] d) throws IOException {
        File t = new File(f.getPath() + ".tmp");
        try (OutputStream o = new FileOutputStream(t)) {
            o.write(d);
        }
        if (!t.renameTo(f)) throw new IOException(t("No se ha podido guardar"));
    }

    static Suceso de(File dir, String nombre) {
        int i = nombre.indexOf('_');
        if (i < 0 || !nombre.endsWith(".jpg")) return null;
        try {
            return new Suceso(Long.parseLong(nombre.substring(0, i)), nombre.substring(i + 1, nombre.length() - 4), dir);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** Del más nuevo al más viejo. */
    static List<Suceso> todos(Context c) {
        return todos(carpeta(c));
    }

    static List<Suceso> todos(File d) {
        List<Suceso> r = new ArrayList<>();
        String[] n = d.list();
        if (n != null) for (String x : n) {
            Suceso s = de(d, x);
            if (s != null) r.add(s);
        }
        Collections.sort(r, (a, b) -> Long.compare(b.hora, a.hora));
        return r;
    }

    static void borrar(Suceso s) {
        if (!s.foto.delete() | (s.video.exists() && !s.video.delete()) | (s.nadie.exists() && !s.nadie.delete()) | (s.tipo.exists() && !s.tipo.delete())) Log.i("MiCamara", "Ya no estaba");
    }

    /** Se queda con lo último: un mes y un giga como mucho. */
    private static void limpiar(Context c) {
        long suma = 0, limite = System.currentTimeMillis() - DIAS;
        for (Suceso s : todos(c)) {
            suma += s.foto.length() + s.video.length();
            if (suma > MAXIMO || s.hora < limite) borrar(s);
        }
    }
}
