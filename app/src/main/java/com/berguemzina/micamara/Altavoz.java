package com.berguemzina.micamara;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;

import com.berguemzina.micamara.rtsp.Pista;

/** Lo que se oye de la cámara. */
final class Altavoz {
    private final Pista pista;
    private final Voz voz;
    private AudioTrack salida;

    Altavoz(Pista pista) {
        this.pista = pista;
        voz = new Voz(pista);
    }

    synchronized void sonido(byte[] d, long us) {
        byte[] pcm = voz.pcm(d, us);
        if (salida == null) {
            int c = pista.canales == 1 ? AudioFormat.CHANNEL_OUT_MONO : AudioFormat.CHANNEL_OUT_STEREO;
            int justo = AudioTrack.getMinBufferSize(pista.reloj, c, AudioFormat.ENCODING_PCM_16BIT);
            int cuarto = pista.reloj * pista.canales * 2 / 4;
            try {
                salida = new AudioTrack.Builder()
                        .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                        .setAudioFormat(new AudioFormat.Builder().setSampleRate(pista.reloj).setChannelMask(c).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                        .setBufferSizeInBytes(Math.max(justo, cuarto)).build();
                salida.play();
            } catch (RuntimeException e) {
                salida = null;
                return;
            }
        }
        // Lo que no cabe se tira: es mejor perder un trocito que oírlo cada vez más tarde.
        salida.write(pcm, 0, pcm.length, AudioTrack.WRITE_NON_BLOCKING);
    }

    synchronized void cerrar() {
        voz.cerrar();
        if (salida != null) salida.release();
        salida = null;
    }
}
