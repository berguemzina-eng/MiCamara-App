package com.berguemzina.micamara;

import android.content.Intent;
import android.view.View;

/** Lo que comparten las pantallas de lista: márgenes, botón de volver y huella. */
abstract class Pantalla extends Base {
    @Override public void setContentView(int diseno) {
        super.setContentView(diseno);
        Barras.bajoLasBarras(getWindow());
        findViewById(R.id.raiz).setOnApplyWindowInsetsListener((v, i) -> {
            int[] m = Barras.margenes(i, false);
            v.setPadding(m[0], m[1], m[2], m[3]);
            return i;
        });
        View atras = findViewById(R.id.atras);
        if (atras != null) atras.setOnClickListener(v -> finish());
    }

    /** Las fotos y los vídeos son tan privados como la cámara: si la app está cerrada, primero la huella. */
    @Override protected void onStart() {
        super.onStart();
        Candado.entra();
        if (!Candado.cerrado(this)) return;
        startActivity(new Intent(this, PrincipalActivity.class));
        finish();
    }

    @Override protected void onStop() {
        super.onStop();
        Candado.sale();
    }

    int dp(int n) {
        return Math.round(n * getResources().getDisplayMetrics().density);
    }
}
