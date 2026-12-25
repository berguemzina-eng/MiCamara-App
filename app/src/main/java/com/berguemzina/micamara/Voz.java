package com.berguemzina.micamara;

import android.media.MediaCodec;
import android.media.MediaFormat;

import com.berguemzina.micamara.rtsp.Pista;

import java.io.IOException;
import java.nio.ByteBuffer;

/** Convierte el sonido de la cámara en muestras de 16 bits. */
final class Voz {
    private final Pista pista;
    private MediaCodec aac;

    Voz(Pista pista) {
        this.pista = pista;
    }

    byte[] pcm(byte[] d, long us) {
        if (pista.codec.equals("AAC")) return deAac(d, us);
        boolean mu = pista.codec.equals("PCMU");
        byte[] r = new byte[d.length * 2];
        for (int i = 0; i < d.length; i++) {
            int v = mu ? deMu(d[i]) : deA(d[i]);
            r[2 * i] = (byte) v;
            r[2 * i + 1] = (byte) (v >> 8);
        }
        return r;
    }

    private static int deMu(int b) {
        b = ~b;
        int v = (((b & 15) << 3) + 132 << (b >> 4 & 7)) - 132;
        return (b & 0x80) != 0 ? -v : v;
    }

    private static int deA(int b) {
        b ^= 0x55;
        int e = b >> 4 & 7, v = ((b & 15) << 4) + 8;
        if (e > 0) v = v + 256 << e - 1;
        return (b & 0x80) != 0 ? v : -v;
    }

    private byte[] deAac(byte[] d, long us) {
        byte[] r = new byte[0];
        try {
            if (aac == null) {
                MediaCodec c = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_AUDIO_AAC);
                MediaFormat f = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, pista.reloj, pista.canales);
                f.setByteBuffer("csd-0", ByteBuffer.wrap(pista.config));
                c.configure(f, null, null, 0);
                c.start();
                aac = c;
            }
            int i = aac.dequeueInputBuffer(0);
            ByteBuffer b = i < 0 ? null : aac.getInputBuffer(i);
            if (b != null) {
                b.clear();
                b.put(d);
                aac.queueInputBuffer(i, 0, d.length, us, 0);
            }
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            while ((i = aac.dequeueOutputBuffer(info, 0)) != MediaCodec.INFO_TRY_AGAIN_LATER) {
                if (i < 0) continue;
                ByteBuffer o = aac.getOutputBuffer(i);
                if (o != null && info.size > 0) {
                    byte[] n = java.util.Arrays.copyOf(r, r.length + info.size);
                    o.position(info.offset);
                    o.get(n, r.length, info.size);
                    r = n;
                }
                aac.releaseOutputBuffer(i, false);
            }
        } catch (IOException | RuntimeException e) {
            cerrar();
        }
        return r;
    }

    void cerrar() {
        if (aac != null) aac.release();
        aac = null;
    }
}
