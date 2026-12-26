package com.berguemzina.micamara;

import static com.berguemzina.micamara.Textos.t;

import android.graphics.Bitmap;
import android.os.Bundle;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;

/** Poner una línea o una zona sobre la imagen, y darle nombre. */
public final class SitioActivity extends Pantalla {
    private boolean linea;
    private Raya raya;
    private Cuadros cuadros;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.sitio);
        String id = getIntent().getStringExtra("camara");
        int cual = getIntent().getIntExtra("cual", -1);
        linea = getIntent().getBooleanExtra("linea", true);
        Almacen a = new Almacen(this);
        Camara c = null;
        for (Camara x : a.camaras()) if (x.id.equals(id)) c = x;
        if (c == null || cual >= c.sitios.size()) {
            finish();
            return;
        }
        Sitio s = cual < 0 ? new Sitio() : c.sitios.get(cual);
        raya = findViewById(R.id.raya);
        cuadros = findViewById(R.id.cuadros);
        TextView ayuda = findViewById(R.id.ayuda);
        EditText nombre = findViewById(R.id.nombre);
        ((TextView) findViewById(R.id.titulo)).setText(linea ? t("Línea que avisa") : t("Zona que avisa"));
        ayuda.setText(linea ? t("Mueve las dos puntas. Avisa cuando alguien pisa el lado pintado de amarillo.") : t("Pinta con el dedo dónde quieres que avise. Pasa otra vez para despintarlo."));
        raya.setVisibility(linea ? View.VISIBLE : View.GONE);
        cuadros.setVisibility(linea ? View.GONE : View.VISIBLE);
        findViewById(R.id.lado).setVisibility(linea ? View.VISIBLE : View.GONE);
        cuadros.elegir();
        File f = Historial.ultima(this, id);
        Bitmap foto = f.exists() ? Widget.chica(f, 1280) : null;
        raya.imagen(foto);
        cuadros.imagen(foto);
        raya.linea(b != null ? b.getString("linea") : s.linea);
        cuadros.zona(b != null ? b.getString("zona") : s.zona);
        if (b == null) nombre.setText(s.nombre);
        if (foto == null) ayuda.setText(t("Aún no hay imagen de esta cámara. Ábrela una vez en directo y vuelve."));
        findViewById(R.id.lado).setOnClickListener(v -> raya.cambiarLado());
        View quitar = findViewById(R.id.limpiar);
        quitar.setVisibility(cual < 0 ? View.GONE : View.VISIBLE);
        quitar.setOnClickListener(v -> guardar(a, id, x -> {
            if (cual < x.sitios.size()) x.sitios.remove(cual);
        }));
        findViewById(R.id.guardar).setOnClickListener(v -> {
            Sitio n = new Sitio();
            n.nombre = nombre.getText().toString().trim();
            if (linea) n.linea = raya.linea();
            else n.zona = cuadros.zona();
            if (!linea && n.zona.isEmpty()) {
                Toast.makeText(this, t("Pinta al menos un cuadro"), Toast.LENGTH_LONG).show();
                return;
            }
            guardar(a, id, x -> {
                if (cual >= 0 && cual < x.sitios.size()) x.sitios.set(cual, n);
                else x.sitios.add(n);
            });
        });
    }

    @Override protected void onSaveInstanceState(Bundle b) {
        super.onSaveInstanceState(b);
        if (raya == null) return;
        b.putString("linea", raya.linea());
        b.putString("zona", cuadros.zona());
    }

    private void guardar(Almacen a, String id, java.util.function.Consumer<Camara> que) {
        a.cambiar(id, que);
        Vigilante.ajustar(this);
        Casa.contarCambios(this);
        finish();
    }
}
