package com.berguemzina.micamara;

import static com.berguemzina.micamara.Textos.t;

import android.graphics.Bitmap;
import android.os.Bundle;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;

/** Tapar con el dedo la calle, un árbol o lo que no haga falta vigilar. */
public final class ZonaActivity extends Pantalla {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.zona);
        String id = getIntent().getStringExtra("camara");
        Almacen a = new Almacen(this);
        Camara c = null;
        for (Camara x : a.camaras()) if (x.id.equals(id)) c = x;
        if (c == null) {
            finish();
            return;
        }
        Cuadros q = findViewById(R.id.cuadros);
        File f = Historial.ultima(this, id);
        Bitmap foto = f.exists() ? Widget.chica(f, 1280) : null;
        q.imagen(foto);
        q.zona(c.zona);
        if (foto == null) ((TextView) findViewById(R.id.ayuda)).setText(t("Aún no hay imagen de esta cámara. Ábrela una vez en directo y vuelve."));
        findViewById(R.id.limpiar).setOnClickListener(v -> q.zona(""));
        findViewById(R.id.guardar).setOnClickListener(v -> {
            if (q.todoTapado()) {
                Toast.makeText(this, t("Deja al menos un cuadro sin tapar"), Toast.LENGTH_LONG).show();
                return;
            }
            a.cambiar(id, x -> x.zona = q.zona());
            Vigilante.ajustar(this);
            finish();
        });
    }
}
