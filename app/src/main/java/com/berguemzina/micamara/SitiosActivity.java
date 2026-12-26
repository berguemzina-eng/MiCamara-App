package com.berguemzina.micamara;

import static com.berguemzina.micamara.Textos.t;

import android.content.Intent;
import android.os.Bundle;

/** Las líneas y las zonas de una cámara. */
public final class SitiosActivity extends PantallaAjustes {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        poner(t("Líneas y zonas"));
    }

    @Override protected void onResume() {
        super.onResume();
        lista.removeAllViews();
        String id = getIntent().getStringExtra("camara");
        Camara c = null;
        for (Camara x : new Almacen(this).camaras()) if (x.id.equals(id)) c = x;
        if (c == null) {
            finish();
            return;
        }
        texto(c.sitios.isEmpty() ? t("Marca un sitio y solo avisará de quien pase por él. Puedes poner varios y darles nombre: el aviso dirá cuál ha sido.") : t("Solo avisa de lo que pasa por uno de estos sitios. El resto queda en el historial."));
        for (int i = 0; i < c.sitios.size(); i++) {
            int n = i;
            Sitio s = c.sitios.get(i);
            String que = s.esLinea() ? t("Línea") : t("Zona");
            fila(s.nombre.isEmpty() ? que + " " + (i + 1) : s.nombre, que, () -> abrir(id, n, s.esLinea()));
        }
        fila(t("Añadir una línea"), t("Avisa cuando alguien pasa al otro lado"), () -> abrir(id, -1, true));
        fila(t("Añadir una zona"), t("Avisa cuando alguien entra en los cuadros que marques"), () -> abrir(id, -1, false));
    }

    private void abrir(String id, int cual, boolean linea) {
        startActivity(new Intent(this, SitioActivity.class).putExtra("camara", id).putExtra("cual", cual).putExtra("linea", linea));
    }
}
