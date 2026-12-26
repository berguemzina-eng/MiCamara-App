package com.berguemzina.micamara;

import static com.berguemzina.micamara.Textos.t;

import android.os.Bundle;
import android.util.Log;

import com.berguemzina.micamara.red.ClaveMala;
import com.berguemzina.micamara.red.Onvif;
import com.berguemzina.micamara.red.Red;

import java.io.IOException;

/** La visión nocturna y la luz, si la cámara deja tocarlas desde fuera de su app. */
public final class NocheActivity extends PantallaAjustes {
    private interface Orden {
        Onvif.Noche hacer(Red r) throws IOException;
    }

    private Camara camara;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        poner(t("Noche y luz"));
        String id = getIntent().getStringExtra("camara");
        for (Camara c : new Almacen(this).camaras()) if (c.id.equals(id)) camara = c;
        if (camara == null) {
            finish();
            return;
        }
        preguntar();
    }

    private void preguntar() {
        if (camara.puerto == 0) { // Puesta a mano, sin ONVIF.
            pintar(new Onvif.Noche(), null);
            return;
        }
        pedir(t("Preguntando a la cámara qué deja cambiar…"), r -> Onvif.noche(r, camara.host, camara.puerto, camara.usuario, camara.clave, null, null));
    }

    private void pedir(String mientras, Orden o) {
        lista.removeAllViews();
        texto(mientras);
        new Thread(() -> {
            Onvif.Noche n = null;
            String mal = null;
            try {
                Red r = Wifi.hacia(getApplicationContext(), camara, "rtsp://" + camara.host + ":" + camara.puerto + "/");
                if (r == null) mal = t("Sin wifi de casa");
                else n = o.hacer(r);
            } catch (ClaveMala e) {
                mal = t("La contraseña ha cambiado");
            } catch (IOException e) {
                Log.i("MiCamara", "Noche: " + e);
                mal = t("La cámara no contesta");
            }
            Onvif.Noche fin = n;
            String error = mal;
            runOnUiThread(() -> {
                if (!isDestroyed()) pintar(fin, error);
            });
        }, "noche").start();
    }

    private void pintar(Onvif.Noche n, String error) {
        lista.removeAllViews();
        if (error != null) {
            texto(error);
            fila(t("Probar otra vez"), camara.nombre, this::preguntar);
            return;
        }
        Log.i("MiCamara", "Noche: " + n.modo + " " + n.modos + " " + n.ordenes);
        if (n.modos.isEmpty() && n.ordenes.isEmpty()) {
            texto(t("Esta cámara no deja cambiar la visión nocturna ni la luz desde otras apps. Sigue cambiando sola cuando oscurece."));
            fila(t("Probar otra vez"), camara.nombre, this::preguntar);
            return;
        }
        if (!n.modos.isEmpty()) {
            titulo(t("Visión nocturna"));
            for (String m : n.modos) {
                boolean este = m.equals(n.modo);
                String s = m.equals("AUTO") ? t("Automática") : m.equals("OFF") ? t("Siempre de noche") : t("Siempre de día");
                String d = m.equals("AUTO") ? t("Cambia sola cuando oscurece") : m.equals("OFF") ? t("Con infrarrojos, en blanco y negro") : t("En color, aunque se vea oscuro");
                fila((este ? "✓  " : "") + s, d, () -> pedir(t("Cambiando…"), r -> {
                    Onvif.Noche x = Onvif.noche(r, camara.host, camara.puerto, camara.usuario, camara.clave, m, null);
                    runOnUiThread(() -> decir(m.equals(x.modo) ? t("Hecho") : t("La cámara no ha hecho caso")));
                    return x;
                }));
            }
        }
        if (!n.ordenes.isEmpty()) {
            titulo(t("Luz"));
            for (String o : n.ordenes) {
                boolean ir = o.toLowerCase(java.util.Locale.ROOT).contains("irlamp"), si = o.endsWith("|On"), no = o.endsWith("|Off");
                fila(si ? t("Encender") : no ? t("Apagar") : t("Automática"), ir ? t("Los infrarrojos") : t("La luz blanca"), () -> pedir(t("Cambiando…"), r -> {
                    Onvif.Noche x = Onvif.noche(r, camara.host, camara.puerto, camara.usuario, camara.clave, null, o);
                    runOnUiThread(() -> decir(t("Hecho")));
                    return x;
                }));
            }
        }
    }

    private void decir(String t) {
        if (!isDestroyed()) android.widget.Toast.makeText(this, t, android.widget.Toast.LENGTH_LONG).show();
    }
}
