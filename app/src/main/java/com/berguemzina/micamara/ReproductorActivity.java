package com.berguemzina.micamara;

import static com.berguemzina.micamara.Textos.t;

import android.graphics.BitmapFactory;
import android.media.MediaPlayer;
import android.media.PlaybackParams;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.VideoView;

import java.io.File;
import java.io.IOException;
import java.util.Locale;
import java.util.function.Consumer;

/** Ve un movimiento guardado o el último minuto, y deja compartirlo, guardarlo o borrarlo. */
public final class ReproductorActivity extends Pantalla {
    private final Handler reloj = new Handler(Looper.getMainLooper());
    private VideoView video;
    private SeekBar barra;
    private TextView tiempo, pausa;
    private boolean moviendo;
    private int por;
    private static final float[] VELOCIDADES = {1, 2, 4, .5f};
    private int velocidad;
    private MediaPlayer motor;
    private File origen;
    private Tramo tramo;
    private boolean recortando;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.reproductor);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        ((TextView) findViewById(R.id.titulo)).setText(getIntent().getStringExtra("titulo"));
        video = findViewById(R.id.video);
        barra = findViewById(R.id.barra);
        tiempo = findViewById(R.id.tiempo);
        pausa = findViewById(R.id.pausa);
        int que = getIntent().getIntExtra("que", 0);
        String temporal = getIntent().getStringExtra("rebobinado");
        Historial.Suceso s = temporal != null ? null : new Historial.Suceso(getIntent().getLongExtra("hora", 0), getIntent().getStringExtra("camara"), que == 1 ? Continua.carpeta(this) : que == 2 ? Resumen.carpeta(this) : Historial.carpeta(this));
        File f = temporal != null ? new File(Proveedor.carpetaTemporal(this), temporal) : s.video.exists() ? s.video : s.foto;
        boolean hayVideo = f.getName().endsWith(".mp4");
        if (!f.exists()) {
            finish();
            return;
        }
        por = b == null ? 0 : b.getInt("por");
        if (hayVideo) {
            video.setVideoPath(f.getPath());
            video.setOnPreparedListener(m -> {
                motor = m;
                barra.setMax(video.getDuration());
                video.seekTo(por);
                video.start();
                acelerar();
                contar();
            });
            video.setOnCompletionListener(m -> pintar());
            video.setOnErrorListener((m, q, e) -> {
                Toast.makeText(this, t("No se ha podido abrir este vídeo"), Toast.LENGTH_LONG).show();
                return true;
            });
        } else {
            video.setVisibility(View.GONE);
            findViewById(R.id.linea).setVisibility(View.GONE);
            pausa.setVisibility(View.GONE);
            ImageView i = findViewById(R.id.foto);
            i.setVisibility(View.VISIBLE);
            i.setImageBitmap(BitmapFactory.decodeFile(f.getPath()));
        }
        pausa.setOnClickListener(v -> alternar());
        origen = f;
        tramo = findViewById(R.id.tramo);
        TextView rapido = findViewById(R.id.velocidad);
        rapido.setText("1×");
        rapido.setOnClickListener(v -> {
            velocidad = (velocidad + 1) % VELOCIDADES.length;
            rapido.setText(new String[]{"1×", "2×", "4×", "½×"}[velocidad]);
            rapido.setSelected(velocidad != 0);
            rapido.setTextColor(getColor(velocidad != 0 ? R.color.sobre_farol : R.color.texto));
            acelerar();
        });
        View recortar = findViewById(R.id.recortar);
        // Con el mando de la tele no se puede arrastrar, y allí tampoco se comparte.
        if (!hayVideo || Aparato.tele(this)) recortar.setVisibility(View.GONE);
        recortar.setOnClickListener(v -> recortar(!recortando));
        findViewById(R.id.marco).setOnClickListener(v -> {
            if (hayVideo) alternar();
        });
        barra.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar x, int n, boolean persona) {
                if (persona) video.seekTo(n);
            }

            @Override public void onStartTrackingTouch(SeekBar x) {
                moviendo = true;
            }

            @Override public void onStopTrackingTouch(SeekBar x) {
                moviendo = false;
            }
        });
        View compartir = findViewById(R.id.compartir);
        if (Aparato.tele(this)) compartir.setVisibility(View.GONE);
        compartir.setOnClickListener(v -> con(compartir, x -> startActivity(Compartir.con(this, Proveedor.uri(x), hayVideo))));
        findViewById(R.id.guardar).setOnClickListener(v -> {
            con(v, x -> {
            v.setEnabled(false);
            String nombre = getIntent().getStringExtra("nombre");
            new Thread(() -> {
                boolean bien = false;
                try {
                    Galeria.copiar(getApplicationContext(), nombre == null ? t("Movimiento") : nombre, x);
                    bien = true;
                } catch (IOException | RuntimeException e) {
                    android.util.Log.w("MiCamara", "No se ha podido copiar", e);
                }
                String t = bien ? t("Guardado en la galería") : t("No se ha podido guardar");
                runOnUiThread(() -> {
                    v.setEnabled(true);
                    Toast.makeText(this, t, Toast.LENGTH_LONG).show();
                });
            }, "copiar").start();
            });
        });
        View borrar = findViewById(R.id.borrar);
        borrar.setVisibility(s == null ? View.GONE : View.VISIBLE);
        borrar.setOnClickListener(v -> {
            if (que == 2) Resumen.borrar(s);
            else Historial.borrar(s);
            finish();
        });
    }

    private void alternar() {
        if (video.isPlaying()) video.pause();
        else {
            video.start();
            acelerar();
        }
        pintar();
    }

    /** Con el vídeo parado no se toca: cambiar la velocidad lo pondría en marcha. */
    private void acelerar() {
        if (motor == null || !video.isPlaying()) return;
        try {
            motor.setPlaybackParams(new PlaybackParams().setSpeed(VELOCIDADES[velocidad]).setAudioFallbackMode(PlaybackParams.AUDIO_FALLBACK_MODE_MUTE));
            android.util.Log.i("MiCamara", "Velocidad: " + motor.getPlaybackParams().getSpeed());
        } catch (IllegalStateException | IllegalArgumentException e) {
            android.util.Log.i("MiCamara", "Sin cambiar la velocidad: " + e);
        }
    }

    private static String reloj(int ms) {
        return String.format(Locale.ROOT, "%d:%02d", ms / 60000, ms / 1000 % 60);
    }

    private void recortar(boolean si) {
        int largo = video.getDuration();
        if (si && largo < 2000) {
            Toast.makeText(this, t("Este vídeo es muy corto"), Toast.LENGTH_LONG).show();
            return;
        }
        recortando = si;
        findViewById(R.id.recorte).setVisibility(si ? View.VISIBLE : View.GONE);
        ((TextView) findViewById(R.id.recortar)).setText(si ? t("Entero") : t("Recortar"));
        if (!si) return;
        // Se empieza proponiendo los segundos de alrededor de lo que se está viendo.
        int a = Math.max(0, Math.min(video.getCurrentPosition() - 5000, largo - 10_000)), b = Math.min(largo, a + 10_000);
        tramo.poner(largo, a, b, (ms, suelta) -> {
            if (video.isPlaying()) video.pause();
            video.seekTo(suelta ? tramo.desde() : ms);
            if (suelta) alternar();
            contarTrozo();
        });
        video.seekTo(a);
        contarTrozo();
    }

    private void contarTrozo() {
        ((TextView) findViewById(R.id.cuanto)).setText("\u2066" + reloj(tramo.desde()) + " – " + reloj(tramo.hasta()) + "\u2069  ·  " + t("Se comparte y se guarda solo este trozo"));
    }

    /** Da el vídeo entero o, si se está recortando, el trozo elegido. */
    private void con(View boton, Consumer<File> r) {
        if (!recortando) {
            r.accept(origen);
            return;
        }
        boton.setEnabled(false);
        int a = tramo.desde(), b = tramo.hasta();
        new Thread(() -> {
            File x = new File(Proveedor.carpetaTemporal(this), "trozo-" + System.currentTimeMillis() + ".mp4");
            boolean bien = true;
            try {
                Recorte.hacer(origen, x, a, b);
                android.util.Log.i("MiCamara", "Recortado: " + x.length() + " de " + origen.length());
            } catch (IOException e) {
                android.util.Log.w("MiCamara", "No se ha podido recortar", e);
                bien = false;
            }
            boolean fin = bien;
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                boton.setEnabled(true);
                if (fin) r.accept(x);
                else Toast.makeText(this, t("No se ha podido recortar"), Toast.LENGTH_LONG).show();
            });
        }, "recortar").start();
    }

    private void pintar() {
        boolean va = video.isPlaying();
        pausa.setText(va ? t("Pausa") : t("Ver"));
        pausa.setCompoundDrawablesRelativeWithIntrinsicBounds(0, va ? R.drawable.pausa : R.drawable.ver, 0, 0);
        if (recortando && va && video.getCurrentPosition() >= tramo.hasta()) video.seekTo(tramo.desde()); // Repite el trozo.
        int a = video.getCurrentPosition(), t = Math.max(0, video.getDuration());
        if (!moviendo) barra.setProgress(a);
        tiempo.setText(reloj(a) + " / " + reloj(t));
    }

    private void contar() {
        pintar();
        reloj.removeCallbacksAndMessages(null);
        reloj.postDelayed(this::contar, 300);
    }

    @Override protected void onPause() {
        super.onPause();
        por = video.getCurrentPosition();
        video.pause();
        reloj.removeCallbacksAndMessages(null);
    }

    @Override protected void onSaveInstanceState(Bundle b) {
        super.onSaveInstanceState(b);
        b.putInt("por", por);
    }

    @Override public boolean onKeyDown(int k, KeyEvent e) {
        if (k == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || k == KeyEvent.KEYCODE_SPACE) {
            alternar();
            return true;
        }
        return super.onKeyDown(k, e);
    }
}
