package com.berguemzina.micamara;

import static com.berguemzina.micamara.Textos.t;

import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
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
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Calendar;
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
    /** Lo que se busca: 0, 0 y -1 si da igual. */
    private char tipo;
    private long dia;
    private int desde = -1, hasta;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.historial);
        for (Camara c : new Almacen(this).camaras()) nombres.put(c.id, c.nombre);
        fichas = new TextView[]{findViewById(R.id.movimientos), findViewById(R.id.continua), findViewById(R.id.resumen)};
        if (b != null) {
            que = b.getInt("que");
            tipo = b.getChar("tipo");
            dia = b.getLong("dia");
            desde = b.getInt("desde");
            hasta = b.getInt("hasta");
        }
        findViewById(R.id.cuentas).setOnClickListener(v -> startActivity(new Intent(this, CuentasActivity.class)));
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
        findViewById(R.id.borrar).setOnClickListener(v -> new AlertDialog.Builder(this).setTitle(busca() ? t("¿Borrar lo que has encontrado?") : t("¿Borrar todo?")).setMessage(t("Se borra todo lo de esta lista. Lo que hayas guardado en la galería se queda."))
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
        filtros();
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
        if (busca()) {
            sucesos.removeIf(s -> !pasa(s));
            vacio.setText(t("No hay nada así. Toca lo que has elegido arriba para quitarlo."));
        }
        pintar();
    }

    @Override protected void onSaveInstanceState(Bundle b) {
        super.onSaveInstanceState(b);
        b.putInt("que", que);
        b.putChar("tipo", tipo);
        b.putLong("dia", dia);
        b.putInt("desde", desde);
        b.putInt("hasta", hasta);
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

    private String detalle(Historial.Suceso s) {
        String d = nombre(s);
        if (que == 1) return d + "  ·  " + Math.max(1, Math.round((s.video.lastModified() - s.hora) / 60_000f)) + t(" min");
        if (que == 2) return d + t("  ·  El día entero");
        d += s.video.exists() ? t("  ·  Vídeo") : t("  ·  Foto");
        Que x = Que.de(s);
        if (x.tipo != Que.NADA) d += "  ·  " + Que.corto(x.tipo) + (x.sitio.isEmpty() ? "" : ": " + x.sitio);
        if (!s.nadie.exists()) return d;
        return d + (s.nadie.length() > 0 ? t("  ·  Fuera de la línea o la zona") : x.tipo == Que.NADA ? t("  ·  Sin personas") : t("  ·  Sin avisar"));
    }

    // ---- Buscar ----

    private boolean busca() {
        return que < 2 && ((que == 0 && tipo != 0) || dia != 0 || desde >= 0);
    }

    private boolean pasa(Historial.Suceso s) {
        if (que == 0 && tipo != 0 && Que.de(s).tipo != tipo) return false;
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(dia);
        c.add(Calendar.DAY_OF_MONTH, 1);
        if (dia != 0 && (s.hora < dia || s.hora >= c.getTimeInMillis())) return false;
        c.setTimeInMillis(s.hora);
        return desde < 0 || Horario.dentro(c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE), desde, hasta);
    }

    private void filtros() {
        LinearLayout l = findViewById(R.id.filtros);
        l.removeAllViews();
        l.setVisibility(que == 2 ? View.GONE : View.VISIBLE);
        if (que == 2) return;
        LinearLayout f = Fichas.fila(this, l);
        if (que == 0) {
            String[] n = {t("Personas"), t("Coches"), t("Animales")};
            for (int i = 0; i < 3; i++) {
                char x = Que.TIPOS[i];
                Fichas.poner(f, n[i], tipo == x, () -> {
                    tipo = tipo == x ? 0 : x;
                    cargar();
                });
            }
        }
        Fichas.poner(f, dia == 0 ? t("Día") : DateUtils.formatDateTime(this, dia, DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_ABBREV_ALL), dia != 0, this::elegirDia);
        Fichas.poner(f, desde < 0 ? t("Hora") : Horario.texto(desde) + " – " + Horario.texto(hasta), desde >= 0, this::elegirHoras);
    }

    /** Si ya había uno puesto, tocarlo lo quita. */
    private void elegirDia() {
        if (dia != 0) {
            dia = 0;
            cargar();
            return;
        }
        Calendar c = Calendar.getInstance();
        DatePickerDialog d = new DatePickerDialog(this, (v, a, m, n) -> {
            c.set(a, m, n, 0, 0, 0);
            c.set(Calendar.MILLISECOND, 0);
            dia = c.getTimeInMillis();
            cargar();
        }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH));
        d.getDatePicker().setMaxDate(System.currentTimeMillis());
        d.show();
    }

    private void elegirHoras() {
        if (desde >= 0) {
            desde = -1;
            cargar();
            return;
        }
        boolean h24 = DateFormat.is24HourFormat(this);
        TimePickerDialog a = new TimePickerDialog(this, (v, h, m) -> {
            TimePickerDialog b = new TimePickerDialog(this, (w, i, n) -> {
                desde = h * 60 + m;
                hasta = i * 60 + n;
                cargar();
            }, (h + 1) % 24, 0, h24);
            b.setTitle(t("Hasta qué hora"));
            b.show();
        }, 22, 0, h24);
        a.setTitle(t("Desde qué hora"));
        a.show();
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
            ((TextView) v.findViewById(R.id.detalle)).setText(detalle(s));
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
