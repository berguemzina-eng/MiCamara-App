package com.berguemzina.micamara;

import android.content.Context;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.util.Log;

import com.berguemzina.micamara.rtsp.Pista;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.concurrent.LinkedBlockingQueue;

/** Graba el vídeo tal como lo manda la cámara, sin volver a comprimirlo, en un MP4 de la galería. */
final class Grabador {
    interface Oyente {
        /** uri es null si no ha quedado nada que guardar. */
        void acabado(Uri uri, boolean fallo);
    }

    private static final class Trozo {
        final byte[] datos;
        final boolean video, clave;
        final long us;

        Trozo(byte[] datos, boolean video, boolean clave, long us) {
            this.datos = datos;
            this.video = video;
            this.clave = clave;
            this.us = us;
        }
    }

    private static final Trozo FIN = new Trozo(null, false, false, 0);
    private static final int[] FRECUENCIAS = {96000, 88200, 64000, 48000, 44100, 32000, 24000, 22050, 16000, 12000, 11025, 8000, 7350};

    private final Context contexto;
    private final Oyente oyente;
    private final MediaFormat formatoVideo;
    private final Pista sonido;
    private final LinkedBlockingQueue<Trozo> cola = new LinkedBlockingQueue<>();
    private final String nombre;
    private final File destino;
    private volatile boolean cerrado;

    private MediaMuxer mezcla;
    private int pistaVideo, pistaSonido = -1;
    private long base = -1, ultimoVideo = -1, ultimoSonido = -1;
    private Voz voz;
    private MediaCodec aac;
    private long muestrasDentro, muestrasFuera;

    /** A la galería. */
    Grabador(Context contexto, String nombre, MediaFormat formatoVideo, Pista sonido, Oyente oyente) {
        this(contexto, nombre, null, formatoVideo, sonido, oyente);
    }

    /** A un archivo de la app; aparece con su nombre solo cuando está completo. */
    Grabador(Context contexto, File destino, MediaFormat formatoVideo, Pista sonido, Oyente oyente) {
        this(contexto, "", destino, formatoVideo, sonido, oyente);
    }

    private Grabador(Context contexto, String nombre, File destino, MediaFormat formatoVideo, Pista sonido, Oyente oyente) {
        this.destino = destino;
        this.contexto = contexto;
        this.nombre = nombre;
        this.formatoVideo = formatoVideo;
        this.sonido = sonido;
        this.oyente = oyente;
        new Thread(this::escribir, "grabar").start();
    }

    void video(byte[] d, boolean clave, long us) {
        if (!cerrado) cola.add(new Trozo(d, true, clave, us));
    }

    void sonido(byte[] d, long us) {
        if (!cerrado) cola.add(new Trozo(d, false, false, us));
    }

    void acabar() {
        if (cerrado) return;
        cerrado = true;
        cola.add(FIN);
    }

    private void escribir() {
        Uri uri = null;
        File parcial = destino == null ? null : new File(destino.getPath() + ".tmp");
        boolean fallo = false;
        ParcelFileDescriptor fichero = null;
        try {
            if (destino != null) {
                fichero = ParcelFileDescriptor.open(parcial, ParcelFileDescriptor.MODE_CREATE | ParcelFileDescriptor.MODE_TRUNCATE | ParcelFileDescriptor.MODE_READ_WRITE);
            } else {
                uri = Galeria.nuevo(contexto, nombre, true);
                fichero = contexto.getContentResolver().openFileDescriptor(uri, "rw");
            }
            if (fichero == null) throw new IOException("La galería no deja escribir");
            mezcla = new MediaMuxer(fichero.getFileDescriptor(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            pistaVideo = mezcla.addTrack(formatoVideo);
            if (sonido != null) ponerSonido();
            mezcla.start();
            for (Trozo t; (t = cola.take()) != FIN; ) {
                if (t.video) ponerVideo(t);
                else if (pistaSonido >= 0 && base >= 0 && t.us >= base) ponerVoz(t);
            }
            if (aac != null && ultimoSonido >= 0) acabarVoz();
            if (aac != null) Log.i("MiCamara", "Sonido grabado: " + muestrasFuera * 1000 / sonido.reloj + " de " + muestrasDentro * 1000 / sonido.reloj + " ms");
        } catch (IOException | RuntimeException | InterruptedException e) {
            Log.w("MiCamara", "La grabación ha fallado", e);
            fallo = true;
        }
        cerrado = true;
        boolean algo = ultimoVideo >= 0;
        try {
            if (mezcla != null) mezcla.stop();
        } catch (RuntimeException e) {
            algo = false;
        }
        if (mezcla != null) mezcla.release();
        if (aac != null) aac.release();
        if (voz != null) voz.cerrar();
        try {
            if (fichero != null) fichero.close();
        } catch (IOException e) {
            fallo = true;
        }
        if (uri != null) Galeria.acabar(contexto, uri, algo);
        if (destino != null) {
            algo = algo && parcial.renameTo(destino);
            if (algo) uri = Proveedor.uri(destino);
            else if (!parcial.delete()) fallo = true;
        }
        oyente.acabado(algo ? uri : null, fallo || !algo);
    }

    private void ponerVideo(Trozo t) {
        if (base < 0) {
            if (!t.clave) return;
            base = t.us;
        }
        long us = Math.max(t.us - base, ultimoVideo + 1);
        ultimoVideo = us;
        MediaCodec.BufferInfo i = new MediaCodec.BufferInfo();
        i.set(0, t.datos.length, us, t.clave ? MediaCodec.BUFFER_FLAG_KEY_FRAME : 0);
        mezcla.writeSampleData(pistaVideo, ByteBuffer.wrap(t.datos), i);
    }

    private void ponerSonido() throws IOException {
        MediaFormat f = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sonido.reloj, sonido.canales);
        if (sonido.codec.equals("AAC")) {
            f.setByteBuffer("csd-0", ByteBuffer.wrap(sonido.config));
        } else {
            // Un MP4 no admite el sonido de la cámara tal cual: se pasa a AAC.
            int n = -1;
            for (int k = 0; k < FRECUENCIAS.length; k++) if (FRECUENCIAS[k] == sonido.reloj) n = k;
            if (n < 0) return;
            f.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC);
            f.setInteger(MediaFormat.KEY_BIT_RATE, 32000 * sonido.canales);
            f.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 1 << 16);
            try {
                aac = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC);
                aac.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
                aac.start();
            } catch (IOException | RuntimeException e) {
                Log.w("MiCamara", "Se graba sin sonido", e);
                if (aac != null) aac.release();
                aac = null;
                return;
            }
            voz = new Voz(sonido);
            f = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sonido.reloj, sonido.canales);
            f.setByteBuffer("csd-0", ByteBuffer.wrap(new byte[]{(byte) (2 << 3 | n >> 1), (byte) ((n & 1) << 7 | sonido.canales << 3)}));
        }
        pistaSonido = mezcla.addTrack(f);
    }

    private void ponerVoz(Trozo t) {
        MediaCodec.BufferInfo i = new MediaCodec.BufferInfo();
        if (aac == null) {
            i.set(0, t.datos.length, t.us - base, MediaCodec.BUFFER_FLAG_KEY_FRAME);
            muestra(ByteBuffer.wrap(t.datos), i);
            return;
        }
        codificar(voz.pcm(t.datos, t.us), t.us - base);
    }

    /** Espera lo que haga falta a que haya sitio: si se tirara sonido, el resto iría adelantado a la imagen. */
    private void codificar(byte[] pcm, long us) {
        long limite = System.nanoTime() + 2_000_000_000L;
        for (int p = 0; p < pcm.length; ) {
            sacar(0);
            int n = aac.dequeueInputBuffer(5_000);
            ByteBuffer b = n < 0 ? null : aac.getInputBuffer(n);
            if (b == null) {
                if (System.nanoTime() > limite) return;
                continue;
            }
            b.clear();
            int k = Math.min(pcm.length - p, b.capacity() & ~3);
            b.put(pcm, p, k);
            aac.queueInputBuffer(n, 0, k, us + p * 1_000_000L / (2L * sonido.canales * sonido.reloj), 0);
            p += k;
            muestrasDentro += k / (2 * sonido.canales);
        }
        sacar(0);
    }

    /** Pasa al vídeo el sonido ya comprimido. Devuelve true cuando ha salido el último trozo. */
    private boolean sacar(long espera) {
        MediaCodec.BufferInfo i = new MediaCodec.BufferInfo();
        int n;
        while ((n = aac.dequeueOutputBuffer(i, espera)) != MediaCodec.INFO_TRY_AGAIN_LATER) {
            if (n < 0) continue;
            ByteBuffer o = aac.getOutputBuffer(n);
            boolean fin = (i.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
            if (o != null && i.size > 0 && (i.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                i.flags &= ~MediaCodec.BUFFER_FLAG_END_OF_STREAM;
                muestra(o, i);
                muestrasFuera += 1024;
            }
            aac.releaseOutputBuffer(n, false);
            if (fin) return true;
        }
        return false;
    }

    private void acabarVoz() {
        int n = aac.dequeueInputBuffer(200_000);
        if (n < 0) return;
        aac.queueInputBuffer(n, 0, 0, Math.max(0, ultimoSonido), MediaCodec.BUFFER_FLAG_END_OF_STREAM);
        for (int k = 0; k < 20; k++) if (sacar(25_000)) return;
    }

    private void muestra(ByteBuffer b, MediaCodec.BufferInfo i) {
        ultimoSonido = Math.max(i.presentationTimeUs, ultimoSonido + 1);
        i.presentationTimeUs = ultimoSonido;
        mezcla.writeSampleData(pistaSonido, b, i);
    }
}
