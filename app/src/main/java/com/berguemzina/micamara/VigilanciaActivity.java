package com.berguemzina.micamara;

import static com.berguemzina.micamara.Textos.t;

import android.Manifest;
import android.app.AlertDialog;
import android.app.TimePickerDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.text.format.DateFormat;

import java.util.function.BiConsumer;
import java.util.function.Consumer;

/** Qué cámaras vigilar, cuándo y cómo avisar. */
public final class VigilanciaActivity extends PantallaAjustes {
    private Almacen almacen;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        almacen = new Almacen(this);
        poner(t("Vigilancia y avisos"));
        pintar();
    }

    private void pintar() {
        lista.removeAllViews();
        Almacen.Vigilancia v = almacen.vigilancia();
        boolean tele = Aparato.tele(this);
        Enlace otro = almacen.vigilante();
        if (otro != null) fila(t("Vigila ") + otro.nombre, t("Este móvil recibe sus avisos y casi no gasta. Toca para cambiarlo."), () -> startActivity(new Intent(this, AparatosActivity.class)));
        titulo(t("Cámaras"));
        boolean alguna = false;
        for (Camara c : almacen.camaras()) {
            alguna |= c.vigilar;
            interruptor(c.nombre, t("Avisar si se mueve algo"), c.vigilar, si -> {
                almacen.cambiar(c.id, x -> x.vigilar = si);
                if (si) {
                    cambiar(x -> x.pausada = false);
                    pedirPermisos();
                } else {
                    guardado();
                }
            });
            if (c.vigilar) {
                int fuera = (int) c.zona.chars().filter(x -> x == '1').count();
                if (!tele) fila(t("Zona de ") + c.nombre, fuera == 0 ? t("Mira toda la imagen") : t("Hay zonas que no mira"), () -> startActivity(new Intent(this, ZonaActivity.class).putExtra("camara", c.id)));
                if (!tele) fila(t("Líneas y zonas de ") + c.nombre, c.sitios.isEmpty() ? t("Que avise solo si alguien pasa por un sitio") : t("Solo avisa en ") + nombres(c), () -> startActivity(new Intent(this, SitiosActivity.class).putExtra("camara", c.id)));
            }
        }
        if (!alguna) return;
        titulo(t("Cuándo"));
        interruptor(t("Solo a unas horas"), v.horario ? t("Vigila de ") + Horario.texto(v.desde) + t(" a ") + Horario.texto(v.hasta) : t("Ahora vigila todo el día"), v.horario, si -> cambiar(x -> x.horario = si));
        if (v.horario) horas(v.desde, v.hasta, (d, h) -> cambiar(x -> {
            x.desde = d;
            x.hasta = h;
        }));
        titulo(t("Avisar solo de"));
        interruptor(t("Personas"), v.elige() ? t("Lo que no elijas queda en el historial, sin avisar") : t("Si no eliges nada, avisa de cualquier movimiento"), v.personas, si -> cambiar(x -> x.personas = si));
        interruptor(t("Coches y motos"), t("Los que se mueven, no los aparcados"), v.coches, si -> cambiar(x -> x.coches = si));
        interruptor(t("Gatos y perros"), t("Y otros animales grandes"), v.animales, si -> cambiar(x -> x.animales = si));
        titulo(t("Qué hace"));
        String[] cuanta = {t("Poca: solo lo grande y claro"), t("Normal"), t("Mucha: también lo pequeño o lejano")};
        fila(t("Sensibilidad"), cuanta[v.sensible], () -> elegir(t("Sensibilidad"), cuanta, v.sensible, (x, i) -> x.sensible = i));
        fila(t("Alguien que se queda"), v.quieto == 0 ? t("Un aviso fuerte si una persona no se va") : t("Aviso fuerte a los ") + v.quieto + t(" min"), this::quieto);
        interruptor(t("Guardar un vídeo"), t("Desde unos segundos antes del movimiento"), v.clips, si -> cambiar(x -> x.clips = si));
        interruptor(t("Con todo el detalle"), t("Se ve mejor quién es, y gasta algo más de batería"), v.calidad, si -> cambiar(x -> x.calidad = si));
        interruptor(t("Avisar si la cámara se apaga"), t("O si se queda sin wifi"), v.caida, si -> cambiar(x -> x.caida = si));
        interruptor(t("Grabar siempre"), v.siempre ? t("Guarda todo y borra solo lo más viejo. Se para mientras miras la cámara en este aparato.") : t("Todo el día, no solo los movimientos"), v.siempre, si -> cambiar(x -> x.siempre = si));
        if (v.siempre) fila(t("Hasta ") + v.gigas + t(" GB"), otro != null ? t("Se guarda y se ve en ") + otro.nombre : t("Ahora ocupa ") + String.format(java.util.Locale.ROOT, "%.1f", Continua.ocupa(this) / 1e9) + t(" GB, y quedan ") + getFilesDir().getUsableSpace() / 1_000_000_000L + t(" GB libres"), this::espacio);
        boolean hayTele = tele;
        for (Enlace e : almacen.enlaces()) hayTele |= e.tele && e.llamo;
        if (hayTele) {
            titulo(t("El aviso en la tele"));
            if (tele || otro != null) interruptor(t("En directo en la tele"), t("El aviso de la esquina enseña el vídeo, no solo una foto"), v.directo, si -> cambiar(x -> x.directo = si));
            fila(t("Dónde sale"), esquinas()[v.esquina], () -> elegir(t("Dónde sale"), esquinas(), v.esquina, (x, i) -> x.esquina = i));
            fila(t("Tamaño"), tamanos()[v.tamano], () -> elegir(t("Tamaño"), tamanos(), v.tamano, (x, i) -> x.tamano = i));
            fila(t("Ver cómo queda"), t("Enseña uno de prueba en la tele"), this::probar);
        }
        if (tele) return; // La alarma suena donde está la persona.
        interruptor(t("Alarma fuerte"), v.alarma ? t("Suena de ") + Horario.texto(v.alarmaDesde) + t(" a ") + Horario.texto(v.alarmaHasta) + t(", aunque el móvil esté en silencio") : t("Suena como un despertador, aunque el móvil esté en silencio"), v.alarma, si -> cambiar(x -> x.alarma = si));
        if (v.alarma) {
            horas(v.alarmaDesde, v.alarmaHasta, (d, h) -> cambiar(x -> {
                x.alarmaDesde = d;
                x.alarmaHasta = h;
            }));
            fila(t("Probar la alarma"), t("Suena 5 segundos"), () -> {
                Alarma.sonar(this);
                lista.postDelayed(Alarma::parar, 5000);
            });
        }
        titulo(t("Cuando no estoy en casa"));
        Telegram g = almacen.telegram();
        fila(t("Avisos por Telegram"), g.listo() ? t("Conectado con ") + g.quien : t("La foto y el vídeo, sin VPN"), () -> startActivity(new Intent(this, TelegramActivity.class)));
    }

    @Override protected void onResume() {
        super.onResume();
        pintar();
    }

    private void cambiar(Consumer<Almacen.Vigilancia> c) {
        Almacen.Vigilancia v = almacen.vigilancia();
        c.accept(v);
        almacen.vigilancia(v);
        guardado();
    }

    private void guardado() {
        Vigilante.ajustar(this);
        Casa.contarCambios(this);
        lista.post(this::pintar);
    }

    private void horas(int desde, int hasta, BiConsumer<Integer, Integer> r) {
        fila(t("Empieza a las ") + Horario.texto(desde), t("Toca para cambiarla"), () -> hora(desde, h -> r.accept(h, hasta)));
        fila(t("Acaba a las ") + Horario.texto(hasta), t("Toca para cambiarla"), () -> hora(hasta, h -> r.accept(desde, h)));
    }

    private void hora(int minuto, Consumer<Integer> r) {
        new TimePickerDialog(this, (v, h, m) -> r.accept(h * 60 + m), minuto / 60, minuto % 60, DateFormat.is24HourFormat(this)).show();
    }

    private static String nombres(Camara c) {
        StringBuilder s = new StringBuilder();
        for (Sitio x : c.sitios) s.append(s.length() == 0 ? "" : ", ").append(!x.nombre.isEmpty() ? x.nombre : x.esLinea() ? t("Línea") : t("Zona"));
        return s.toString();
    }

    private static String[] esquinas() {
        return new String[]{t("Arriba a la derecha"), t("Arriba a la izquierda"), t("Abajo a la derecha"), t("Abajo a la izquierda")};
    }

    private static String[] tamanos() {
        return new String[]{t("Pequeño"), t("Mediano"), t("Grande")};
    }

    private void elegir(String titulo, String[] que, int cual, BiConsumer<Almacen.Vigilancia, Integer> r) {
        new AlertDialog.Builder(this).setTitle(titulo).setSingleChoiceItems(que, cual, (d, i) -> {
            cambiar(x -> r.accept(x, i));
            d.dismiss();
        }).setNegativeButton(t("Cancelar"), null).show();
    }

    private void probar() {
        Camara c = null;
        java.io.File f = null;
        for (Camara x : almacen.camaras()) if (Historial.ultima(this, x.id).exists()) {
            c = x;
            f = Historial.ultima(this, x.id);
        }
        if (c == null) {
            decir(t("Aún no hay imagen de esta cámara. Ábrela una vez en directo y vuelve."));
            return;
        }
        if (Aparato.tele(this) && !AvisoPantalla.sePuede(this)) {
            decir(t("Falta el permiso: en el menú de la cámara, «Permitir avisos en pantalla»"));
            return;
        }
        String nombre = c.nombre;
        java.nio.file.Path foto = f.toPath();
        new Thread(() -> {
            boolean bien;
            try {
                byte[] j = java.nio.file.Files.readAllBytes(foto);
                Almacen.Vigilancia v = almacen.vigilancia();
                if (Aparato.tele(this)) AvisoPantalla.ensenar(this, nombre, j, new Que(), null, v.esquina, v.tamano);
                bien = Aparato.tele(this) || Casa.probarAviso(getApplicationContext(), nombre, j);
            } catch (java.io.IOException e) {
                bien = false;
            }
            boolean fin = bien;
            runOnUiThread(() -> {
                if (!isDestroyed() && !fin) decir(t("La tele no contesta. Mira que esté encendida y en el mismo wifi."));
            });
        }, "prueba").start();
    }

    private void decir(String t) {
        android.widget.Toast.makeText(this, t, android.widget.Toast.LENGTH_LONG).show();
    }

    private void quieto() {
        int[] m = {0, 1, 2, 5, 10};
        String[] s = new String[m.length];
        int cual = 0;
        for (int i = 0; i < m.length; i++) {
            s[i] = m[i] == 0 ? t("No avisar") : m[i] + t(" min");
            if (m[i] == almacen.vigilancia().quieto) cual = i;
        }
        new AlertDialog.Builder(this).setTitle(t("¿Cuánto puede quedarse alguien?")).setSingleChoiceItems(s, cual, (d, i) -> {
            cambiar(x -> x.quieto = m[i]);
            d.dismiss();
        }).setNegativeButton(t("Cancelar"), null).show();
    }

    private void espacio() {
        int[] g = {2, 5, 10, 20, 50};
        String[] t = new String[g.length];
        int cual = 0;
        for (int i = 0; i < g.length; i++) {
            t[i] = g[i] + t(" GB");
            if (g[i] == almacen.vigilancia().gigas) cual = i;
        }
        new AlertDialog.Builder(this).setTitle(t("¿Cuánto espacio puede usar?")).setSingleChoiceItems(t, cual, (d, i) -> {
            cambiar(x -> x.gigas = g[i]);
            d.dismiss();
        }).setNegativeButton(t("Cancelar"), null).show();
    }

    // ---- Permisos ----

    private void pedirPermisos() {
        guardado();
        if (Aparato.tele(this)) return;
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
        else pedirBateria();
    }

    @Override public void onRequestPermissionsResult(int que, String[] p, int[] r) {
        super.onRequestPermissionsResult(que, p, r);
        if (r.length == 0) return;
        if (r[0] == PackageManager.PERMISSION_GRANTED) {
            guardado();
            pedirBateria();
        } else {
            new AlertDialog.Builder(this).setTitle(t("Sin notificaciones")).setMessage(t("Sin ese permiso no puedo avisarte. Actívalo en los ajustes del teléfono, en las notificaciones de Mi Cámara.")).setPositiveButton(t("Entendido"), null).show();
        }
    }

    /** Sin esto, Android duerme la app a los pocos minutos de apagar la pantalla. */
    @SuppressWarnings("BatteryLife")
    private void pedirBateria() {
        if (getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(getPackageName())) return;
        new AlertDialog.Builder(this).setTitle(t("Para que no se duerma")).setMessage(t("Android para las apps cuando apagas la pantalla. Para poder avisarte, deja que Mi Cámara funcione en segundo plano. Gastará más batería."))
                .setNegativeButton(t("Ahora no"), null).setPositiveButton(t("Permitir"), (d, w) -> {
                    try {
                        startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + getPackageName())));
                    } catch (ActivityNotFoundException e) {
                        startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));
                    }
                }).show();
    }
}
