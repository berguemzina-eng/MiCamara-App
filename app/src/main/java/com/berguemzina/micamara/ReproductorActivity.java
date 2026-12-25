package com.berguemzina.micamara;

import static com.berguemzina.micamara.Textos.t;

import android.graphics.BitmapFactory;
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

/** Ve un movimiento guardado o el último minuto, y deja compartirlo, guardarlo o borrarlo. */
public final class ReproductorActivity extends Pantalla {
    private final Handler reloj = new Handler(Looper.getMainLooper());
    private VideoView video;
    private SeekBar barra;
    private TextView tiempo, pausa;
    private boolean moviendo;
    private int por;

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
                barra.setMax(video.getDuration());
                video.seekTo(por);
                video.start();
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
        compartir.setOnClickListener(v -> startActivity(Compartir.con(this, Proveedor.uri(f), hayVideo)));
        findViewById(R.id.guardar).setOnClickListener(v -> {
            v.setEnabled(false);
            String nombre = getIntent().getStringExtra("nombre");
            new Thread(() -> {
                boolean bien = false;
                try {
                    Galeria.copiar(getApplicationContext(), nombre == null ? t("Movimiento") : nombre, f);
                    bien = true;
                } catch (IOException | RuntimeException e) {
                    android.util.Log.w("MiCamara", "No se ha podido copiar", e);
                }
                String t = bien ? t("Guardado en la galería") : t("No se ha podido guardar");
                runOnUiThread(() -> Toast.makeText(this, t, Toast.LENGTH_LONG).show());
            }, "copiar").start();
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
        else video.start();
        pintar();
    }

    private void pintar() {
        boolean va = video.isPlaying();
        pausa.setText(va ? t("Pausa") : t("Ver"));
        pausa.setCompoundDrawablesRelativeWithIntrinsicBounds(0, va ? R.drawable.pausa : R.drawable.ver, 0, 0);
        int a = video.getCurrentPosition(), t = Math.max(0, video.getDuration());
        if (!moviendo) barra.setProgress(a);
        tiempo.setText(String.format(Locale.ROOT, "%d:%02d / %d:%02d", a / 60000, a / 1000 % 60, t / 60000, t / 1000 % 60));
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
