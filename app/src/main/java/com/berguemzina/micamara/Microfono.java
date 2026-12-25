package com.berguemzina.micamara;

import android.annotation.SuppressLint;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.util.Log;

import java.util.function.Consumer;

/** Lo que se dice al móvil, en trozos de 20 ms y en el formato que entiende la cámara (G.711). */
final class Microfono {
    private static final int RITMO = 8000, TROZO = 160;
    private volatile boolean parado;

    /** ley: "PCMU" o "PCMA". */
    @SuppressLint("MissingPermission")
    Microfono(String ley, Consumer<byte[]> salida) {
        new Thread(() -> {
            AudioRecord r = null;
            try {
                int n = Math.max(AudioRecord.getMinBufferSize(RITMO, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT), TROZO * 8);
                r = new AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION, RITMO, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, n);
                r.startRecording();
                short[] s = new short[TROZO];
                while (!parado) {
                    int k = r.read(s, 0, TROZO);
                    if (k <= 0) break;
                    byte[] b = new byte[k];
                    for (int i = 0; i < k; i++) b[i] = ley.equals("PCMA") ? aA(s[i]) : aMu(s[i]);
                    if (!parado) salida.accept(b);
                }
            } catch (RuntimeException e) {
                Log.w("MiCamara", "Sin micrófono", e);
            } finally {
                if (r != null) r.release();
            }
        }, "microfono").start();
    }

    void parar() {
        parado = true;
    }

    static byte aMu(int v) {
        int signo = v < 0 ? 0x80 : 0;
        v = Math.min(Math.abs(v), 32635) + 132;
        int e = 7;
        for (int m = 0x4000; (v & m) == 0 && e > 0; m >>= 1) e--;
        return (byte) ~(signo | e << 4 | v >> e + 3 & 15);
    }

    static byte aA(int v) {
        int signo = v >= 0 ? 0x80 : 0;
        v = Math.min(v >= 0 ? v : -v - 1, 32767);
        int r;
        if (v < 256) {
            r = v >> 4;
        } else {
            int e = 7;
            for (int m = 0x4000; (v & m) == 0 && e > 1; m >>= 1) e--;
            r = e << 4 | v >> e + 3 & 15;
        }
        return (byte) ((signo | r) ^ 0x55);
    }
}
