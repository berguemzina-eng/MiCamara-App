package com.berguemzina.micamara;

import static com.berguemzina.micamara.Textos.t;

import android.content.Context;
import android.media.MediaCodec;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.util.Log;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.Calendar;
import java.util.List;

/** El día entero en menos de un minuto: una imagen cada dos minutos, puestas seguidas sin volver a comprimirlas. */
final class Resumen {
    static final long CADA = 2 * 60_000;
    private static final int POR_SEGUNDO = 15, DIAS = 5, MARCA = 0x4D435231;

    private Resumen() {}

    static File carpeta(Context c) {
        File f = new File(c.getFilesDir(), "resumen");
        f.mkdirs();
        return f;
    }

    private static long hoy() {
        Calendar c = Calendar.getInstance();
        for (int k : new int[]{Calendar.HOUR_OF_DAY, Calendar.MINUTE, Calendar.SECOND, Calendar.MILLISECOND}) c.set(k, 0);
        return c.getTimeInMillis();
    }

    private static File crudo(Historial.Suceso s) {
        return new File(s.video.getPath().replace(".mp4", ".dia"));
    }

    /** Añade una imagen entera al día de hoy. */
    static synchronized void anadir(Context c, String camara, String mime, byte[] csd0, byte[] csd1, int ancho, int alto, byte[] imagen, byte[] jpeg) throws IOException {
        File d = carpeta(c);
        if (d.getUsableSpace() < 1L << 30) return;
        Historial.Suceso s = new Historial.Suceso(hoy(), camara, d);
        File f = crudo(s);
        boolean nuevo = !f.exists();
        if (nuevo) limpiar(d);
        try (DataOutputStream o = new DataOutputStream(new FileOutputStream(f, true))) {
            if (nuevo) {
                o.writeInt(MARCA);
                o.writeUTF(mime);
                o.writeInt(ancho);
                o.writeInt(alto);
                o.writeInt(csd0.length);
                o.write(csd0);
                o.writeInt(csd1 == null ? 0 : csd1.length);
                if (csd1 != null) o.write(csd1);
            }
            o.writeInt(imagen.length);
            o.write(imagen);
        }
        Historial.escribir(s.foto, jpeg);
    }

    private static void limpiar(File d) {
        long limite = hoy() - DIAS * 24L * 3600_000;
        for (Historial.Suceso s : Historial.todos(d)) {
            if (s.hora >= limite) continue;
            Historial.borrar(s);
            if (!crudo(s).delete()) Log.i("MiCamara", "Sin crudo");
        }
    }

    /** Hace los vídeos que falten o que hayan crecido. Tarda poco porque no comprime nada. */
    static synchronized List<Historial.Suceso> preparar(Context c) {
        File d = carpeta(c);
        for (Historial.Suceso s : Historial.todos(d)) {
            File f = crudo(s);
            if (!f.exists() || (s.video.exists() && s.video.lastModified() >= f.lastModified())) continue;
            try {
                hacer(f, s.video);
            } catch (IOException | RuntimeException e) {
                Log.w("MiCamara", "No se ha podido hacer el resumen", e);
            }
        }
        return Historial.todos(d);
    }

    private static void hacer(File de, File a) throws IOException {
        File parcial = new File(a.getPath() + ".tmp");
        int n = 0;
        try (DataInputStream i = new DataInputStream(new BufferedInputStream(new FileInputStream(de), 1 << 16))) {
            if (i.readInt() != MARCA) throw new IOException("No es un resumen");
            String mime = i.readUTF();
            int an = i.readInt(), al = i.readInt();
            byte[] csd0 = leer(i), csd1 = leer(i);
            MediaFormat f = Directo.formatoVideo(mime, csd0, csd1.length == 0 ? null : csd1, an, al);
            MediaMuxer m = new MediaMuxer(parcial.getPath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            try {
                int p = m.addTrack(f);
                m.start();
                while (true) {
                    byte[] d;
                    try {
                        d = leer(i);
                    } catch (EOFException e) {
                        break;
                    }
                    MediaCodec.BufferInfo b = new MediaCodec.BufferInfo();
                    b.set(0, d.length, n++ * 1_000_000L / POR_SEGUNDO, MediaCodec.BUFFER_FLAG_KEY_FRAME);
                    m.writeSampleData(p, ByteBuffer.wrap(d), b);
                }
                if (n > 0) m.stop();
            } finally {
                m.release();
            }
        }
        if (n < 2) {
            if (!parcial.delete()) Log.i("MiCamara", "Resumen vacío");
            return;
        }
        if (!parcial.renameTo(a)) throw new IOException(t("No se ha podido guardar"));
        Log.i("MiCamara", "Resumen de " + n + " imágenes");
    }

    private static byte[] leer(DataInputStream i) throws IOException {
        int n = i.readInt();
        if (n < 0 || n > 16 << 20) throw new IOException("Resumen estropeado");
        byte[] b = new byte[n];
        i.readFully(b);
        return Arrays.copyOf(b, n);
    }

    static void borrar(Historial.Suceso s) {
        Historial.borrar(s);
        if (!crudo(s).delete()) Log.i("MiCamara", "Sin crudo");
    }
}
