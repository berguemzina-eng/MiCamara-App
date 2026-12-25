package com.berguemzina.micamara;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.util.Log;

import java.io.IOException;

/** Suena como un despertador, aunque el teléfono esté en silencio, hasta que se para o pasan 40 segundos. */
final class Alarma {
    private static final Handler RELOJ = new Handler(Looper.getMainLooper());
    private static MediaPlayer sonando;
    private static Vibrator vibrador;

    private Alarma() {}

    static void sonar(Context c) {
        RELOJ.post(() -> {
            if (sonando != null) return;
            AudioAttributes a = new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build();
            for (int tipo : new int[]{RingtoneManager.TYPE_ALARM, RingtoneManager.TYPE_RINGTONE, RingtoneManager.TYPE_NOTIFICATION}) {
                Uri u = RingtoneManager.getDefaultUri(tipo);
                if (u == null) continue;
                MediaPlayer m = new MediaPlayer();
                try {
                    m.setAudioAttributes(a);
                    m.setDataSource(c, u);
                    m.setLooping(true);
                    m.prepare();
                    m.start();
                    sonando = m;
                    break;
                } catch (IOException | RuntimeException e) {
                    m.release();
                }
            }
            Log.i("MiCamara", sonando == null ? "Alarma sin sonido" : "Alarma sonando");
            vibrador = c.getSystemService(Vibrator.class);
            if (vibrador != null && vibrador.hasVibrator()) vibrador.vibrate(VibrationEffect.createWaveform(new long[]{0, 700, 400}, 0), a);
            RELOJ.postDelayed(Alarma::parar, 40_000);
        });
    }

    static void parar() {
        RELOJ.post(() -> {
            RELOJ.removeCallbacksAndMessages(null);
            if (sonando != null) sonando.release();
            sonando = null;
            if (vibrador != null) vibrador.cancel();
            vibrador = null;
        });
    }
}
