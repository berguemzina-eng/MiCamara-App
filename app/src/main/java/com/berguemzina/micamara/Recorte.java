package com.berguemzina.micamara;

import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;

/** Saca un trozo de un vídeo sin volver a comprimirlo. Empieza en la última imagen entera antes de lo pedido. */
final class Recorte {
    private Recorte() {}

    /** Tiempos en milésimas. */
    static void hacer(File de, File a, long desde, long hasta) throws IOException {
        MediaExtractor e = new MediaExtractor();
        MediaMuxer m = null;
        boolean bien = false;
        try {
            e.setDataSource(de.getPath());
            m = new MediaMuxer(a.getPath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            int[] pista = new int[e.getTrackCount()];
            int video = -1, grande = 1 << 20;
            for (int i = 0; i < pista.length; i++) {
                MediaFormat f = e.getTrackFormat(i);
                if (f.getString(MediaFormat.KEY_MIME).startsWith("video/")) video = i;
                if (f.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) grande = Math.max(grande, f.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE));
                pista[i] = m.addTrack(f);
                e.selectTrack(i);
            }
            if (video < 0) throw new IOException("Sin vídeo");
            m.start();
            e.seekTo(desde * 1000, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
            // El sonido salta justo a lo pedido y la imagen, a la entera de antes: se vuelve a saltar ahí para que empiecen a la vez.
            while (e.getSampleTrackIndex() >= 0 && e.getSampleTrackIndex() != video) e.advance();
            if (e.getSampleTime() >= 0) e.seekTo(e.getSampleTime(), MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
            ByteBuffer b = ByteBuffer.allocate(grande);
            MediaCodec.BufferInfo x = new MediaCodec.BufferInfo();
            long cero = -1;
            while (true) {
                int n = e.readSampleData(b, 0), i = e.getSampleTrackIndex();
                long us = e.getSampleTime();
                if (n < 0 || us > hasta * 1000) break;
                if (cero < 0 && i == video) cero = us;
                if (cero >= 0 && us >= cero) {
                    x.set(0, n, us - cero, (e.getSampleFlags() & MediaExtractor.SAMPLE_FLAG_SYNC) != 0 ? MediaCodec.BUFFER_FLAG_KEY_FRAME : 0);
                    m.writeSampleData(pista[i], b, x);
                }
                e.advance();
            }
            if (cero < 0) throw new IOException("Trozo vacío");
            m.stop();
            bien = true;
        } catch (IllegalStateException | IllegalArgumentException x) {
            throw new IOException(x);
        } finally {
            e.release();
            try {
                if (m != null) m.release();
            } catch (IllegalStateException x) {
                bien = false;
            }
            if (!bien && a.exists() && !a.delete()) android.util.Log.i("MiCamara", "Recorte a medias");
        }
    }
}
