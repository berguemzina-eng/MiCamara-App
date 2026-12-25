package com.berguemzina.micamara;

import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.os.Build;
import android.util.Log;
import android.view.Surface;

import java.io.IOException;
import java.nio.ByteBuffer;

/** Convierte lo que manda la cámara en imágenes sobre la pantalla. */
final class Decodificador {
    interface Oyente {
        void medida(int ancho, int alto);

        void primeraImagen();
    }

    /** Un pequeño colchón para que los tirones del wifi no se noten. */
    private static final long COLCHON = 120_000;

    private final Surface lienzo;
    private final Oyente oyente;
    private MediaCodec codec;
    private Thread salida;
    private boolean esperandoClave = true, cerrado;
    private String mime;
    private byte[] csd0, csd1;
    private int ancho, alto;
    private volatile boolean vista;

    Decodificador(Surface lienzo, Oyente oyente) {
        this.lienzo = lienzo;
        this.oyente = oyente;
    }

    synchronized void formato(String mime, byte[] csd0, byte[] csd1, int ancho, int alto) {
        this.mime = mime;
        this.csd0 = csd0;
        this.csd1 = csd1;
        this.ancho = ancho > 0 ? ancho : 1920;
        this.alto = alto > 0 ? alto : 1080;
        parar();
    }

    synchronized void imagen(byte[] datos, boolean clave, long us) {
        if (cerrado || mime == null || (esperandoClave && !clave)) return;
        try {
            if (codec == null) abrir();
            int i = codec.dequeueInputBuffer(250_000);
            ByteBuffer b = i < 0 ? null : codec.getInputBuffer(i);
            if (b == null || b.capacity() < datos.length) {
                if (i >= 0) codec.queueInputBuffer(i, 0, 0, us, 0);
                esperandoClave = true;
                return;
            }
            b.clear();
            b.put(datos);
            codec.queueInputBuffer(i, 0, datos.length, us, clave ? MediaCodec.BUFFER_FLAG_KEY_FRAME : 0);
            esperandoClave = false;
        } catch (IOException | IllegalStateException e) {
            Log.w("MiCamara", "El decodificador se ha parado", e);
            parar();
        }
    }

    private void abrir() throws IOException {
        MediaCodec c = MediaCodec.createDecoderByType(mime);
        try {
            MediaFormat f = MediaFormat.createVideoFormat(mime, ancho, alto);
            f.setByteBuffer("csd-0", ByteBuffer.wrap(csd0));
            if (csd1 != null) f.setByteBuffer("csd-1", ByteBuffer.wrap(csd1));
            f.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, Math.max(2 << 20, ancho * alto));
            f.setInteger(MediaFormat.KEY_PRIORITY, 0);
            if (Build.VERSION.SDK_INT >= 30 && c.getCodecInfo().getCapabilitiesForType(mime).isFeatureSupported(MediaCodecInfo.CodecCapabilities.FEATURE_LowLatency)) {
                f.setInteger(MediaFormat.KEY_LOW_LATENCY, 1);
            }
            c.configure(f, lienzo, null, 0);
            c.start();
        } catch (RuntimeException e) {
            c.release();
            throw e instanceof IllegalStateException ? e : new IllegalStateException(e);
        }
        codec = c;
        vista = false;
        salida = new Thread(() -> pintar(c), "pintar");
        salida.start();
    }

    private void pintar(MediaCodec c) {
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        long pintada = 0;
        try {
            while (!Thread.currentThread().isInterrupted()) {
                int i = c.dequeueOutputBuffer(info, 20_000);
                if (i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat f = c.getOutputFormat();
                    int an = f.getInteger(MediaFormat.KEY_WIDTH), al = f.getInteger(MediaFormat.KEY_HEIGHT);
                    if (f.containsKey("crop-right")) an = f.getInteger("crop-right") - f.getInteger("crop-left") + 1;
                    if (f.containsKey("crop-bottom")) al = f.getInteger("crop-bottom") - f.getInteger("crop-top") + 1;
                    oyente.medida(an, al);
                }
                if (i < 0) continue;
                long falta = info.presentationTimeUs + COLCHON - System.nanoTime() / 1000;
                if (falta > 2000) Thread.sleep(Math.min(falta, 500_000) / 1000);
                // Con mucho retraso se saltan imágenes para alcanzar el directo, pero nunca se deja de pintar.
                long ahora = System.nanoTime() / 1000;
                boolean pinta = info.size > 0 && (falta > -300_000 || ahora - pintada > 150_000);
                c.releaseOutputBuffer(i, pinta);
                if (pinta) pintada = ahora;
                if (pinta && !vista) {
                    vista = true;
                    oyente.primeraImagen();
                }
            }
        } catch (InterruptedException | IllegalStateException e) {
            // Se ha parado desde fuera o el decodificador ha fallado: imagen() lo vuelve a abrir.
        }
    }

    /** Para siempre: después ya no toca el lienzo. */
    synchronized void cerrar() {
        cerrado = true;
        parar();
    }

    synchronized void parar() {
        esperandoClave = true;
        if (codec == null) return;
        MediaCodec c = codec;
        codec = null;
        salida.interrupt();
        boolean cortado = false;
        while (salida.isAlive()) {
            try {
                salida.join();
            } catch (InterruptedException e) {
                cortado = true;
            }
        }
        try {
            c.stop();
        } catch (IllegalStateException e) {
            // Ya había fallado.
        }
        c.release();
        if (cortado) Thread.currentThread().interrupt();
    }
}
