package com.berguemzina.micamara;

import android.graphics.ImageFormat;
import android.graphics.Rect;
import android.graphics.YuvImage;
import android.media.Image;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;

/** Descifra imágenes enteras sueltas, sin pantalla. Gasta mucho menos que ver el vídeo. */
final class Fotograma {
    /** Una imagen en memoria: el brillo en cuadrícula y, si se pide, un JPEG. */
    static final class Imagen {
        final float[] luz = new float[Movimiento.ANCHO * Movimiento.ALTO];
        private byte[] nv21;
        private int ancho, alto;

        int ancho() {
            return ancho;
        }

        int alto() {
            return alto;
        }

        void pintar(int[] recorte, ByteBuffer a) {
            Encuadre.pintar(nv21, ancho, alto, recorte, a);
        }

        byte[] jpeg() {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            new YuvImage(nv21, ImageFormat.NV21, ancho, alto, null).compressToJpeg(new Rect(0, 0, ancho, alto), 85, o);
            return o.toByteArray();
        }
    }

    private final MediaCodec codec;
    private final byte[] cabecera;

    Fotograma(String mime, byte[] csd0, byte[] csd1, int ancho, int alto) throws IOException {
        cabecera = new byte[csd0.length + (csd1 == null ? 0 : csd1.length)];
        System.arraycopy(csd0, 0, cabecera, 0, csd0.length);
        if (csd1 != null) System.arraycopy(csd1, 0, cabecera, csd0.length, csd1.length);
        codec = MediaCodec.createDecoderByType(mime);
        try {
            MediaFormat f = MediaFormat.createVideoFormat(mime, ancho > 0 ? ancho : 1920, alto > 0 ? alto : 1080);
            f.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible);
            f.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, Math.max(1 << 20, ancho * alto));
            codec.configure(f, null, null, 0);
            codec.start();
        } catch (RuntimeException e) {
            codec.release();
            throw e;
        }
    }

    /** null si no ha salido ninguna imagen. */
    Imagen sacar(byte[] datos) {
        int i = codec.dequeueInputBuffer(200_000);
        ByteBuffer b = i < 0 ? null : codec.getInputBuffer(i);
        if (b == null) return null;
        b.clear();
        if (b.capacity() < cabecera.length + datos.length) {
            codec.queueInputBuffer(i, 0, 0, 0, 0);
            return null;
        }
        b.put(cabecera);
        b.put(datos);
        codec.queueInputBuffer(i, 0, cabecera.length + datos.length, 0, 0);
        i = codec.dequeueInputBuffer(200_000);
        // El final obliga al decodificador a soltar la imagen sin esperar a las siguientes.
        if (i >= 0) codec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
        Imagen r = null;
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        long limite = System.nanoTime() + 3_000_000_000L;
        while (System.nanoTime() < limite) {
            int o = codec.dequeueOutputBuffer(info, 50_000);
            if (o < 0) continue;
            if (info.size > 0 && r == null) {
                Image im = codec.getOutputImage(o);
                if (im != null) r = copiar(im);
            }
            codec.releaseOutputBuffer(o, false);
            if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break;
        }
        codec.flush();
        return r;
    }

    void cerrar() {
        codec.release();
    }

    private static Imagen copiar(Image im) {
        Imagen r = new Imagen();
        Rect c = im.getCropRect();
        int an = c.width() & ~1, al = c.height() & ~1;
        r.ancho = an;
        r.alto = al;
        r.nv21 = new byte[an * al * 3 / 2];
        Image.Plane[] p = im.getPlanes();
        byte[] fila = new byte[Math.max(p[0].getRowStride(), Math.max(p[1].getRowStride(), p[2].getRowStride()))];
        for (int y = 0; y < al; y++) {
            leer(p[0], c.top + y, fila);
            int s = p[0].getPixelStride();
            for (int x = 0; x < an; x++) r.nv21[y * an + x] = fila[(c.left + x) * s];
        }
        for (int k = 0; k < 2; k++) {
            Image.Plane q = p[k == 0 ? 2 : 1]; // En NV21 va primero V y luego U.
            int s = q.getPixelStride();
            for (int y = 0; y < al / 2; y++) {
                leer(q, c.top / 2 + y, fila);
                for (int x = 0; x < an / 2; x++) r.nv21[an * al + y * an + 2 * x + k] = fila[(c.left / 2 + x) * s];
            }
        }
        long[] suma = new long[r.luz.length];
        int[] n = new int[r.luz.length];
        int paso = Math.max(1, an / 640);
        for (int y = 0; y < al; y += paso) {
            int g = y * Movimiento.ALTO / al * Movimiento.ANCHO;
            for (int x = 0; x < an; x += paso) {
                int k = g + x * Movimiento.ANCHO / an;
                suma[k] += r.nv21[y * an + x] & 255;
                n[k]++;
            }
        }
        for (int k = 0; k < n.length; k++) r.luz[k] = n[k] == 0 ? 0 : (float) suma[k] / n[k];
        return r;
    }

    private static void leer(Image.Plane p, int y, byte[] fila) {
        ByteBuffer b = p.getBuffer().duplicate();
        int de = y * p.getRowStride();
        if (de >= b.limit()) return;
        b.position(de);
        b.get(fila, 0, Math.min(p.getRowStride(), b.remaining()));
    }
}
