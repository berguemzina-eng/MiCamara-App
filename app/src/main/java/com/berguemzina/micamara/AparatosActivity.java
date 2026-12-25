package com.berguemzina.micamara;

import static com.berguemzina.micamara.Textos.t;

import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.List;

/** La tele y los demás aparatos con los que se comparten las cámaras. */
public final class AparatosActivity extends PantallaAjustes {
    private interface Orden {
        JSONObject hacer() throws JSONException;
    }

    private Almacen almacen;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        almacen = new Almacen(this);
        poner(t("Tele y otros aparatos"));
    }

    @Override protected void onResume() {
        super.onResume();
        pintar();
    }

    private void pintar() {
        lista.removeAllViews();
        List<Enlace> l = almacen.enlaces();
        if (l.isEmpty()) texto(t("Pasa tus cámaras a la tele o a otro móvil tuyo sin escribir contraseñas. En la tele, abre Mi Cámara y entra en «Más», «Conectar con el móvil». Saldrá un código QR."));
        for (Enlace e : l) {
            titulo(e.nombre);
            if (e.llamo) {
                interruptor(t("Vigila en vez de este móvil"), e.vigila ? t("Los avisos te llegan aquí y el móvil casi no gasta") : t("Así no gastas batería. Tiene que estar siempre enchufado y con wifi."), e.vigila, si -> vigilar(e, si));
                if (e.tele) interruptor(t("Avisos en su pantalla"), t("Una foto en la esquina, encima de lo que estés viendo"), e.avisar, si -> {
                    almacen.enlace(e, x -> x.avisar = si);
                    pintar();
                });
                fila(t("Pasarle las cámaras otra vez"), t("Si has añadido alguna o cambiado la contraseña"), () -> pedir(e, () -> Casa.camaras(this), () -> decir(t("Hecho"))));
            }
            fila(t("Quitar"), t("Deja de estar conectado con este aparato"), () -> new AlertDialog.Builder(this).setTitle(t("¿Quitar “") + e.nombre + t("”?")).setMessage(t("Las cámaras que ya tiene se quedan en él; bórralas allí si no las quieres."))
                    .setNegativeButton(t("Cancelar"), null).setPositiveButton(t("Quitar"), (d, w) -> {
                        if (e.vigila) pedir(e, () -> Casa.vigilar(this, false), () -> { });
                        almacen.quitar(e);
                        Vigilante.ajustar(this);
                        pintar();
                    }).show());
        }
        titulo(t("Conectar otro"));
        fila(t("Leer un código QR"), t("El que sale en la tele o en el otro móvil"), () -> startActivity(new Intent(this, EscanerActivity.class)));
    }

    private void vigilar(Enlace e, boolean si) {
        pedir(e, () -> Casa.vigilar(this, si), () -> {
            for (Enlace x : almacen.enlaces()) almacen.enlace(x, y -> y.vigila = si && java.util.Arrays.equals(y.clave, e.clave));
            Vigilante.ajustar(this);
            boolean alguna = false;
            for (Camara c : almacen.camaras()) alguna |= c.vigilar;
            pintar();
            if (si && !alguna) startActivity(new Intent(this, VigilanciaActivity.class)); // Falta decir qué cámaras.
        });
    }

    private void pedir(Enlace e, Orden o, Runnable bien) {
        new Thread(() -> {
            boolean va;
            try {
                va = "bien".equals(Casa.pedir(getApplicationContext(), e, o.hacer(), null).optString("que"));
            } catch (IOException | JSONException | RuntimeException x) {
                android.util.Log.i("MiCamara", "Sin respuesta: " + x);
                va = false;
            }
            boolean fin = va;
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                if (fin) bien.run();
                else decir(e.nombre + t(" no contesta. Mira que esté encendido y en el mismo wifi."));
                pintar();
            });
        }, "pedir").start();
    }

    private void decir(String t) {
        Toast.makeText(this, t, Toast.LENGTH_LONG).show();
    }
}
