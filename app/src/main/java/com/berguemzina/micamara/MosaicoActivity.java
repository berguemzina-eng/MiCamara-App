package com.berguemzina.micamara;

import static com.berguemzina.micamara.Textos.t;

import android.content.res.Configuration;
import android.net.Uri;
import android.os.Bundle;
import android.view.Surface;
import android.view.View;
import android.view.WindowManager;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Todas las cámaras a la vez, con el vídeo pequeño de cada una. */
public final class MosaicoActivity extends Base {
    private final List<Celda> celdas = new ArrayList<>();
    private boolean visible;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.mosaico);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        Barras.bajoLasBarras(getWindow());
        Rejilla r = findViewById(R.id.rejilla);
        findViewById(R.id.raiz).setOnApplyWindowInsetsListener((v, i) -> {
            int[] m = Barras.margenes(i, false);
            v.setPadding(m[0], m[1], m[2], m[3]);
            return i;
        });
        Almacen a = new Almacen(this);
        for (Camara c : a.camaras()) {
            View v = getLayoutInflater().inflate(R.layout.celda, r, false);
            celdas.add(new Celda(c, v, a));
            r.addView(v);
        }
        findViewById(R.id.atras).setOnClickListener(v -> finish());
        if (Aparato.tele(this)) findViewById(R.id.arriba).setVisibility(View.GONE);
        else girada(getResources().getConfiguration());
    }

    private void girada(Configuration c) {
        boolean tumbada = c.orientation == Configuration.ORIENTATION_LANDSCAPE;
        Barras.esconder(getWindow(), tumbada);
        findViewById(R.id.arriba).setVisibility(tumbada ? View.GONE : View.VISIBLE);
    }

    @Override public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        if (!Aparato.tele(this)) girada(c);
    }

    @Override protected void onStart() {
        super.onStart();
        Candado.entra();
        if (Candado.cerrado(this)) { // La huella la pide la pantalla principal.
            finish();
            return;
        }
        visible = true;
        for (Celda c : celdas) c.empezar();
    }

    /** Se sueltan las cámaras ya, sin esperar a que Android quite la pantalla: la siguiente las necesita. */
    @Override public void finish() {
        visible = false;
        for (Celda c : celdas) c.parar();
        super.finish();
    }

    @Override protected void onStop() {
        super.onStop();
        Candado.sale();
        visible = false;
        for (Celda c : celdas) c.parar();
    }

    private final class Celda implements Visor.Oyente, Directo.Vista {
        private final Camara camara;
        private final Almacen almacen;
        private final Visor visor;
        private final TextView estado;
        private Directo directo;

        Celda(Camara c, View v, Almacen a) {
            camara = c;
            almacen = a;
            visor = v.findViewById(R.id.visor);
            estado = v.findViewById(R.id.estado);
            ((TextView) v.findViewById(R.id.nombre)).setText(c.nombre);
            visor.quieto();
            visor.oyente(this);
            v.setContentDescription(t("Ver ") + c.nombre + t(" en grande"));
            v.setOnClickListener(x -> {
                almacen.elegir(c.id);
                finish();
            });
        }

        void empezar() {
            if (!visible || directo != null || visor.lienzo() == null) return;
            estado(Directo.Estado.CONECTANDO);
            directo = new Directo(MosaicoActivity.this, camara, almacen, visor.lienzo(), false, true, this);
        }

        void parar() {
            if (directo != null) directo.parar();
            directo = null;
        }

        @Override public void lienzo(Surface s) {
            empezar();
        }

        @Override public void sinLienzo() {
            parar();
        }

        @Override public void toque() {}

        @Override public void estado(Directo.Estado e) {
            boolean vivo = e == Directo.Estado.EN_VIVO;
            visor.ensenar(vivo);
            estado.setVisibility(vivo ? View.GONE : View.VISIBLE);
            estado.setText(switch (e) {
                case CLAVE_MALA -> t("Contraseña mala. Toca para cambiarla.");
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
}
