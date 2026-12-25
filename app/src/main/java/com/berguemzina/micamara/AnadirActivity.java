package com.berguemzina.micamara;

import static com.berguemzina.micamara.Textos.t;

import android.os.Bundle;
import android.view.View;
import android.view.WindowInsets;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.berguemzina.micamara.red.Buscador;

import java.util.HashSet;
import java.util.Set;

/** Busca cámaras en el wifi y entra en la que se elija. */
public final class AnadirActivity extends Base {
    private LinearLayout lista;
    private View rueda, otraVez;
    private TextView busqueda;
    private Buscador buscador;
    private int encontradas, turno;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.anadir);
        View raiz = findViewById(R.id.raiz);
        Barras.bajoLasBarras(getWindow());
        raiz.setOnApplyWindowInsetsListener((v, i) -> {
            int[] m = Barras.margenes(i, true);
            v.setPadding(m[0], m[1], m[2], m[3]);
            return i;
        });
        lista = findViewById(R.id.lista);
        rueda = findViewById(R.id.rueda);
        otraVez = findViewById(R.id.otra_vez);
        busqueda = findViewById(R.id.busqueda);
        findViewById(R.id.atras).setOnClickListener(v -> finish());
        otraVez.setOnClickListener(v -> buscar());
        findViewById(R.id.con_qr).setOnClickListener(v -> startActivityForResult(new android.content.Intent(this, EmparejarActivity.class), 1));
        findViewById(R.id.a_mano).setOnClickListener(v -> entrar(new Camara(), true));
    }

    @Override protected void onStart() {
        super.onStart();
        Candado.entra();
        if (encontradas == 0) buscar();
    }

    @Override protected void onActivityResult(int que, int como, android.content.Intent d) {
        super.onActivityResult(que, como, d);
        if (como != RESULT_OK) return;
        setResult(RESULT_OK);
        finish();
    }

    @Override protected void onStop() {
        super.onStop();
        Candado.sale();
        parar();
        quieta();
    }

    private void parar() {
        turno++;
        if (buscador != null) buscador.parar();
        buscador = null;
    }

    private void buscar() {
        parar();
        int este = turno;
        lista.removeAllViews();
        encontradas = 0;
        Wifi red = Wifi.actual(this);
        if (red == null) {
            quieta();
            busqueda.setText((Aparato.tele(this) ? t("Conecta la tele") : t("Conecta el móvil")) + t(" al wifi de casa, el mismo de la cámara."));
            return;
        }
        rueda.setVisibility(View.VISIBLE);
        otraVez.setVisibility(View.GONE);
        busqueda.setText(t("Buscando cámaras…"));
        Set<String> mias = new HashSet<>();
        for (Camara c : new Almacen(this).camaras()) mias.add(c.host);
        Buscador s = new Buscador(red, (host, puerto, nombre) -> runOnUiThread(() -> {
            if (este == turno) poner(host, puerto, nombre, mias.contains(host));
        }));
        buscador = s;
        new Thread(() -> {
            Directo.buscar(this, red, s);
            runOnUiThread(() -> {
                if (este == turno) quieta();
            });
        }, "buscar").start();
    }

    private void quieta() {
        rueda.setVisibility(View.GONE);
        otraVez.setVisibility(View.VISIBLE);
        busqueda.setText(encontradas == 0 ? t("No ha aparecido ninguna. Lo normal es que falte activar ONVIF: mira los pasos de abajo.") : t("Toca tu cámara para entrar."));
    }

    private void poner(String host, int puerto, String nombre, boolean mia) {
        encontradas++;
        View f = getLayoutInflater().inflate(R.layout.fila, lista, false);
        ((TextView) f.findViewById(R.id.nombre)).setText(nombre.isEmpty() ? t("Cámara") : nombre);
        ((TextView) f.findViewById(R.id.detalle)).setText(mia ? host + t("  ·  Ya la tienes") : host);
        f.setOnClickListener(v -> {
            Camara c = null;
            for (Camara x : new Almacen(this).camaras()) if (x.host.equals(host)) c = x;
            if (c == null) {
                c = new Camara();
                c.host = host;
            }
            c.puerto = puerto;
            entrar(c, false);
        });
        lista.addView(f);
        if (encontradas == 1 && Aparato.tele(this)) f.requestFocus();
    }

    private void entrar(Camara c, boolean aMano) {
        Entrar.pedir(this, c, aMano, () -> {
            setResult(RESULT_OK);
            finish();
        });
    }
}
