package com.berguemzina.micamara;

import static com.berguemzina.micamara.Textos.t;

import android.graphics.Bitmap;
import android.os.Bundle;
import android.widget.TextView;

import java.io.File;

/** Poner en la imagen la línea que no se puede cruzar sin que avise. */
public final class LineaActivity extends Pantalla {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.linea);
        String id = getIntent().getStringExtra("camara");
        Almacen a = new Almacen(this);
        Camara c = null;
        for (Camara x : a.camaras()) if (x.id.equals(id)) c = x;
        if (c == null) {
            finish();
            return;
        }
        Raya r = findViewById(R.id.raya);
        File f = Historial.ultima(this, id);
        Bitmap foto = f.exists() ? Widget.chica(f, 1280) : null;
        r.imagen(foto);
        r.linea(b != null ? b.getString("linea") : c.linea);
        if (foto == null) ((TextView) findViewById(R.id.ayuda)).setText(t("Aún no hay imagen de esta cámara. Ábrela una vez en directo y vuelve."));
        findViewById(R.id.lado).setOnClickListener(v -> r.cambiarLado());
        findViewById(R.id.limpiar).setOnClickListener(v -> guardar(a, id, ""));
        findViewById(R.id.guardar).setOnClickListener(v -> guardar(a, id, r.linea()));
    }

    @Override protected void onSaveInstanceState(Bundle b) {
        super.onSaveInstanceState(b);
        Raya r = findViewById(R.id.raya);
        if (r != null) b.putString("linea", r.linea());
    }

    private void guardar(Almacen a, String id, String linea) {
        a.cambiar(id, x -> x.linea = linea);
        Vigilante.ajustar(this);
        Casa.contarCambios(this);
        finish();
    }
}
