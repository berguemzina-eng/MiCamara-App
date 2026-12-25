package com.berguemzina.micamara;

import static com.berguemzina.micamara.Textos.t;

import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.widget.TextView;
import android.widget.Toast;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Los pasos para ver la cámara desde la calle, ya con la dirección de esta casa puesta. */
public final class FueraActivity extends Base {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.fuera);
        Barras.bajoLasBarras(getWindow());
        findViewById(R.id.raiz).setOnApplyWindowInsetsListener((v, i) -> {
            int[] m = Barras.margenes(i, false);
            v.setPadding(m[0], m[1], m[2], m[3]);
            return i;
        });
        String casa = "";
        for (Camara c : new Almacen(this).camaras()) {
            Matcher m = Pattern.compile("^(\\d+\\.\\d+\\.\\d+)\\.\\d+$").matcher(c.host);
            if (casa.isEmpty() && m.find()) casa = m.group(1) + ".0/24";
        }
        String red = casa.isEmpty() ? "192.168.1.0/24" : casa;
        ((TextView) findViewById(R.id.red)).setText(red);
        findViewById(R.id.copiar).setOnClickListener(v -> {
            getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("red", red));
            Toast.makeText(this, t("Copiado"), Toast.LENGTH_SHORT).show();
        });
        findViewById(R.id.atras).setOnClickListener(v -> finish());
        findViewById(R.id.tienda).setOnClickListener(v -> abrir("https://play.google.com/store/apps/details?id=com.tailscale.ipn"));
        findViewById(R.id.consola).setOnClickListener(v -> abrir("https://login.tailscale.com/admin/machines"));
    }

    private void abrir(String u) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(u)));
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, u, Toast.LENGTH_LONG).show();
        }
    }

    @Override protected void onStart() {
        super.onStart();
        Candado.entra();
    }

    @Override protected void onStop() {
        super.onStop();
        Candado.sale();
    }
}
