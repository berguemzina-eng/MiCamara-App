package com.berguemzina.micamara;

import static com.berguemzina.micamara.Textos.t;

import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.widget.ImageView;
import android.widget.TextView;

import com.berguemzina.micamara.red.Canal;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;

import java.util.Base64;
import java.util.Map;

/** Enseña un QR para que otro aparato le pase sus cámaras a este. El código vale solo mientras se ve. */
public final class EmparejarActivity extends Pantalla {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.emparejar);
        if (!Aparato.tele(this)) ((TextView) findViewById(R.id.titulo)).setText(t("Traer las cámaras"));
    }

    @Override protected void onStart() {
        super.onStart();
        if (isFinishing()) return;
        TextView ayuda = findViewById(R.id.ayuda);
        ImageView qr = findViewById(R.id.qr);
        Wifi w = Wifi.actual(this);
        String ip = w == null ? null : w.yo();
        if (ip == null) {
            ayuda.setText(t("Este aparato tiene que estar en el wifi de casa."));
            return;
        }
        byte[] k = Canal.nuevaClave();
        Estacion.ofrecida = k;
        Estacion.alEmparejar = new Estacion.Oyente() {
            @Override public void conectado(String nombre) {
                runOnUiThread(() -> ayuda.setText(t("Conectado con ") + nombre + t(". Recibiendo las cámaras…")));
            }

            @Override public void camaras(int cuantas) {
                runOnUiThread(() -> {
                    setResult(RESULT_OK);
                    finish();
                });
            }
        };
        Vigilante.ajustar(this);
        String t = new Uri.Builder().scheme("micamara").authority("enlace").appendQueryParameter("h", ip).appendQueryParameter("p", "" + Casa.PUERTO)
                .appendQueryParameter("k", Base64.getUrlEncoder().withoutPadding().encodeToString(k)).build().toString();
        qr.setImageBitmap(dibujar(t));
    }

    @Override protected void onStop() {
        super.onStop();
        Estacion.ofrecida = null;
        Estacion.alEmparejar = null;
        Vigilante.ajustar(this);
    }

    private static Bitmap dibujar(String t) {
        try {
            BitMatrix m = new QRCodeWriter().encode(t, BarcodeFormat.QR_CODE, 0, 0, Map.of(EncodeHintType.MARGIN, 3));
            int n = m.getWidth(), k = 12;
            Bitmap b = Bitmap.createBitmap(n * k, n * k, Bitmap.Config.ARGB_8888);
            int[] f = new int[n * k];
            for (int y = 0; y < n; y++) {
                for (int x = 0; x < n * k; x++) f[x] = m.get(x / k, y) ? 0xFF0E1A20 : 0xFFFFFFFF;
                for (int j = 0; j < k; j++) b.setPixels(f, 0, n * k, 0, y * k + j, n * k, 1);
            }
            return b;
        } catch (WriterException e) {
            throw new IllegalStateException(e);
        }
    }
}
