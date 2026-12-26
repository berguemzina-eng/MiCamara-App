package com.berguemzina.micamara;

import static com.berguemzina.micamara.Textos.t;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.service.dreams.DreamService;
import android.util.Log;
import android.view.Surface;
import android.view.View;
import android.widget.TextView;

/** La cámara cuando la tele está un rato sin usarse. Si la vigila este aparato, enseña lo que ya recibe y no le quita el sitio. */
public final class Salvapantallas extends DreamService implements Visor.Oyente, Directo.Vista, Reparto.Oyente {
    private static final int CADA = 3000;
    private final Handler reloj = new Handler(Looper.getMainLooper());
    private Almacen almacen;
    private Camara camara;
    private Visor visor;
    private TextView nota;
    private View hora;
    private Directo directo;
    private boolean oyendo;
    private int vueltas;
    private volatile Decodificador decodificador;
    private volatile long ultima;

    @Override protected void attachBaseContext(Context c) {
        super.attachBaseContext(Textos.vestir(c));
    }

    @Override public void onAttachedToWindow() {
        super.onAttachedToWindow();
        setInteractive(false);
        setFullscreen(true);
        setContentView(R.layout.salvapantallas);
        visor = findViewById(R.id.visor);
        nota = findViewById(R.id.nota);
        hora = findViewById(R.id.hora);
        visor.quieto();
        visor.oyente(this);
        almacen = new Almacen(this);
        for (Camara c : almacen.camaras()) if (camara == null || c.id.equals(almacen.elegida())) camara = c;
        nota.setText(camara == null ? t("Aún no hay ninguna cámara") : t("Conectando…"));
        Log.i("MiCamara", "Salvapantallas puesto");
        mirar();
    }

    @Override public void onDetachedFromWindow() {
        reloj.removeCallbacksAndMessages(null);
        soltar();
        super.onDetachedFromWindow();
    }

    /** ¿Le toca vigilarla ahora a este aparato? */
    private boolean vigilada() {
        Almacen.Vigilancia v = almacen.vigilancia();
        for (Camara c : almacen.camaras()) if (c.id.equals(camara.id)) return c.vigilar && !v.pausada && v.toca(Horario.ahora());
        return false;
    }

    private void mirar() {
        reloj.removeCallbacksAndMessages(null);
        reloj.postDelayed(this::mirar, CADA);
        // La hora cambia de sitio de vez en cuando para no marcar la pantalla.
        if (vueltas++ % 40 == 0) {
            float d = getResources().getDisplayMetrics().density;
            hora.setTranslationX((vueltas / 40 * 37 % 160 - 80) * d);
            hora.setTranslationY(-(vueltas / 40 * 23 % 60) * d);
        }
        if (camara == null || visor.lienzo() == null) return;
        if (vigilada()) {
            if (directo != null) directo.parar();
            directo = null;
            if (!oyendo) {
                oyendo = true;
                ultima = SystemClock.elapsedRealtime();
                Reparto.oir(camara.id, this);
            }
            boolean va = decodificador != null && SystemClock.elapsedRealtime() - ultima < 10_000;
            if (!va) estado(SystemClock.elapsedRealtime() - ultima < 20_000 ? Directo.Estado.CONECTANDO : Directo.Estado.CORTADO);
            else if (nota.getVisibility() == View.VISIBLE) estado(Directo.Estado.EN_VIVO);
        } else {
            callar();
            if (directo == null) directo = new Directo(this, camara, almacen, visor.lienzo(), false, false, this);
        }
    }

    private void callar() {
        if (!oyendo) return;
        oyendo = false;
        Reparto.callar(this);
        Decodificador d = decodificador;
        decodificador = null;
        if (d != null) d.cerrar();
    }

    private void soltar() {
        callar();
        if (directo != null) directo.parar();
        directo = null;
    }

    // ---- Lo que recibe la vigilancia ----

    @Override public void empieza(AvisoPantalla.Fuente f) {
        reloj.post(() -> {
            Surface s = visor.lienzo();
            if (!oyendo || s == null) return;
            Decodificador viejo = decodificador;
            if (viejo != null) viejo.cerrar();
            Decodificador d = new Decodificador(s, new Decodificador.Oyente() {
                @Override public void medida(int an, int al) {
                    reloj.post(() -> visor.medida(an, al));
                }

                @Override public void primeraImagen() {
                    Log.i("MiCamara", "Salvapantallas con lo que recibe la vigilancia");
                    reloj.post(() -> estado(Directo.Estado.EN_VIVO));
                }
            });
            d.formato(f.mime, f.csd0, f.csd1, f.ancho, f.alto);
            decodificador = d;
        });
    }

    @Override public void imagen(byte[] d, boolean clave, long us) {
        Decodificador x = decodificador;
        if (x == null) return;
        ultima = SystemClock.elapsedRealtime();
        x.imagen(d, clave, us);
    }

    // ---- La pantalla ----

    @Override public void lienzo(Surface s) {
        mirar();
    }

    @Override public void sinLienzo() {
        soltar();
    }

    @Override public void toque() {}

    @Override public void estado(Directo.Estado e) {
        boolean vivo = e == Directo.Estado.EN_VIVO;
        if (vivo && directo != null) Log.i("MiCamara", "Salvapantallas en directo");
        visor.ensenar(vivo);
        nota.setVisibility(vivo ? View.GONE : View.VISIBLE);
        nota.setText(switch (e) {
            case CLAVE_MALA -> t("La contraseña ha cambiado");
            case CORTADO -> t("No contesta");
            case SIN_WIFI -> t("Sin wifi de casa");
            default -> t("Conectando…");
        });
    }

    @Override public void medida(int an, int al) {
        visor.medida(an, al);
    }

    @Override public void haySonido(boolean si) {}

    @Override public void grabado(Uri u, boolean fallo) {}
}
