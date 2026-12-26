package com.berguemzina.micamara;

import static com.berguemzina.micamara.Textos.t;

import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.text.format.DateFormat;
import android.text.format.DateUtils;
import android.util.LruCache;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Todos los movimientos, del más nuevo al más viejo. */
public final class HistorialActivity extends Pantalla {
    private final Map<String, String> nombres = new HashMap<>();
    private final LruCache<Long, Bitmap> fotos = new LruCache<>(60);
    private final ExecutorService hilo = Executors.newSingleThreadExecutor();
    private List<Historial.Suceso> sucesos = new ArrayList<>();
    private Lista lista;
    private int que;
    private TextView[] fichas;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.historial);
        for (Camara c : new Almacen(this).camaras()) nombres.put(c.id, c.nombre);
        fichas = new TextView[]{findViewById(R.id.movimientos), findViewById(R.id.continua), findViewById(R.id.resumen)};
        que = b == null ? 0 : b.getInt("que");
        for (int i = 0; i < 3; i++) {
            int n = i;
            fichas[i].setOnClickListener(v -> {
                que = n;
                cargar();
            });
        }
        lista = new Lista();
        ListView l = findViewById(R.id.lista);
        l.setAdapter(lista);
        l.setOnItemClickListener((p, v, i, id) -> {
            Historial.Suceso s = sucesos.get(i);
            startActivity(new Intent(this, ReproductorActivity.class).putExtra("hora", s.hora).putExtra("camara", s.camara).putExtra("que", que).putExtra("titulo", nombre(s) + ", " + cuando(s.hora)));
        });
        findViewById(R.id.borrar).setOnClickListener(v -> new AlertDialog.Builder(this).setTitle(t("¿Borrar todo?")).setMessage(t("Se borra todo lo de esta lista. Lo que hayas guardado en la galería se queda."))
                .setNegativeButton(t("Cancelar"), null).setPositiveButton(t("Borrar"), (d, w) -> {
                    for (Historial.Suceso s : sucesos) if (que == 2) Resumen.borrar(s); else Historial.borrar(s);
                    cargar();
                }).show());
    }

    @Override protected void onResume() {
        super.onResume();
        cargar();
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        hilo.shutdownNow();
    }

    private void cargar() {
        for (int i = 0; i < 3; i++) {
            fichas[i].setSelected(i == que);
            fichas[i].setTextColor(getColor(i == que ? R.color.sobre_farol : R.color.texto));
        }
        TextView vacio = findViewById(R.id.vacio);
        if (que == 2) {
            // Los vídeos del día se montan al entrar; tarda un momento.
            sucesos = new ArrayList<>();
            vacio.setText(t("Preparando los vídeos…"));
            pintar();
            new Thread(() -> {
                List<Historial.Suceso> l = Resumen.preparar(getApplicationContext());
                l.removeIf(s -> !s.video.exists());
                runOnUiThread(() -> {
                    if (que != 2 || isDestroyed()) return;
                    sucesos = l;
                    vacio.setText(t("Aquí saldrá cada día en menos de un minuto. Se va haciendo solo mientras se vigila."));
                    pintar();
                });
            }, "resumen").start();
            return;
        }
        sucesos = que == 0 ? Historial.todos(this) : Continua.todos(this);
        if (que == 1) sucesos.removeIf(s -> !s.video.exists());
        vacio.setText(que == 0 ? t("Aquí saldrán los movimientos con su foto y su vídeo. Actívalo en los tres puntos, en Vigilancia y avisos.") : t("Aquí saldrá todo lo grabado, en trozos de diez minutos. Actívalo en Vigilancia y avisos, en Grabar siempre."));
        pintar();
    }

    @Override protected void onSaveInstanceState(Bundle b) {
        super.onSaveInstanceState(b);
        b.putInt("que", que);
    }

    private void pintar() {
        boolean nada = sucesos.isEmpty();
        findViewById(R.id.vacio).setVisibility(nada ? View.VISIBLE : View.GONE);
        findViewById(R.id.borrar).setVisibility(nada ? View.GONE : View.VISIBLE);
        lista.notifyDataSetChanged();
    }

    private String nombre(Historial.Suceso s) {
        return nombres.getOrDefault(s.camara, t("Cámara quitada"));
    }

    private String cuando(long t) {
        if (que == 2) {
            if (DateUtils.isToday(t)) return t("hoy");
            if (DateUtils.isToday(t + DateUtils.DAY_IN_MILLIS)) return t("ayer");
            return DateUtils.formatDateTime(this, t, DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_SHOW_WEEKDAY);
        }
        String h = DateFormat.getTimeFormat(this).format(new Date(t));
        if (DateUtils.isToday(t)) return t("hoy a las ") + h;
        if (DateUtils.isToday(t + DateUtils.DAY_IN_MILLIS)) return t("ayer a las ") + h;
        return DateUtils.formatDateTime(this, t, DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_SHOW_WEEKDAY | DateUtils.FORMAT_ABBREV_ALL) + ", " + h;
    }

    private final class Lista extends BaseAdapter {
        @Override public int getCount() {
            return sucesos.size();
        }

        @Override public Object getItem(int i) {
            return sucesos.get(i);
        }

        @Override public long getItemId(int i) {
            return sucesos.get(i).hora;
        }

        @Override public View getView(int i, View v, ViewGroup p) {
            if (v == null) v = getLayoutInflater().inflate(R.layout.suceso, p, false);
            Historial.Suceso s = sucesos.get(i);
            String c = cuando(s.hora);
            ((TextView) v.findViewById(R.id.nombre)).setText(c.substring(0, 1).toUpperCase(java.util.Locale.getDefault()) + c.substring(1));
            ((TextView) v.findViewById(R.id.detalle)).setText(nombre(s) + (que == 1 ? "  ·  " + Math.max(1, Math.round((s.video.lastModified() - s.hora) / 60_000f)) + t(" min") : que == 2 ? t("  ·  El día entero") : (s.video.exists() ? t("  ·  Vídeo") : t("  ·  Foto")) + (s.nadie.exists() ? (s.nadie.length() == 0 ? t("  ·  Sin personas") : t("  ·  No cruzó la línea")) : "")));
            ImageView im = v.findViewById(R.id.imagen);
            im.setTag(s.hora);
            Bitmap b = fotos.get(s.hora);
            im.setImageBitmap(b);
            if (b == null && !hilo.isShutdown()) hilo.execute(() -> {
                Bitmap n = Widget.chica(s.foto, 320);
                if (n == null) return;
                fotos.put(s.hora, n);
                runOnUiThread(() -> {
                    if (Long.valueOf(s.hora).equals(im.getTag())) im.setImageBitmap(n);
                });
            });
            return v;
        }
    }
}
