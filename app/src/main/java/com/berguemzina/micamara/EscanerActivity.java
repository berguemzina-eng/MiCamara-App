package com.berguemzina.micamara;

import static com.berguemzina.micamara.Textos.t;

import android.Manifest;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.ImageFormat;
import android.graphics.Matrix;
import android.hardware.Camera;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.view.TextureView;
import android.widget.TextView;

import com.berguemzina.micamara.red.Canal;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.LuminanceSource;
import com.google.zxing.PlanarYUVLuminanceSource;
import com.google.zxing.ReaderException;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.net.InetAddress;
import java.util.Base64;

/** Lee el QR de otro aparato y le pasa las cámaras de este. */
@SuppressWarnings("deprecation")
public final class EscanerActivity extends Pantalla {
    private TextureView vista;
    private Camera camara;
    private boolean leyendo, resuelto;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.escaner);
        vista = findViewById(R.id.vista);
        Uri u = getIntent().getData();
        if (u != null) {
            entender(u.toString());
            return;
        }
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) requestPermissions(new String[]{Manifest.permission.CAMERA}, 1);
    }

    @Override public void onRequestPermissionsResult(int que, String[] p, int[] r) {
        super.onRequestPermissionsResult(que, p, r);
        if (r.length > 0 && r[0] != PackageManager.PERMISSION_GRANTED) ((TextView) findViewById(R.id.ayuda)).setText(t("Sin permiso de cámara no puedo leer el código. Puedes darlo en los ajustes del teléfono."));
    }

    @Override protected void onResume() {
        super.onResume();
        if (!resuelto && !isFinishing() && checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) vista.post(this::abrir);
    }

    @Override protected void onPause() {
        super.onPause();
        cerrar();
    }

    private void abrir() {
        if (camara != null || isFinishing() || resuelto) return;
        if (!vista.isAvailable()) {
            vista.postDelayed(this::abrir, 100);
            return;
        }
        try {
            camara = Camera.open();
            if (camara == null) throw new IOException("Sin cámara");
            Camera.Parameters p = camara.getParameters();
            Camera.Size mejor = p.getPreviewSize();
            for (Camera.Size s : p.getSupportedPreviewSizes()) if (s.width <= 1920 && s.width * s.height > mejor.width * mejor.height) mejor = s;
            p.setPreviewSize(mejor.width, mejor.height);
            p.setPreviewFormat(ImageFormat.NV21);
            if (p.getSupportedFocusModes().contains(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE)) p.setFocusMode(Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE);
            camara.setParameters(p);
            camara.setDisplayOrientation(90);
            // La imagen llena la pantalla sin deformarse: lo que sobra se queda fuera.
            float an = vista.getWidth(), al = vista.getHeight(), k = Math.max(an / mejor.height, al / mejor.width);
            Matrix m = new Matrix();
            m.setScale(mejor.height * k / an, mejor.width * k / al, an / 2, al / 2);
            vista.setTransform(m);
            camara.setPreviewTexture(vista.getSurfaceTexture());
            int w = mejor.width, h = mejor.height;
            camara.setPreviewCallback((d, c) -> mirar(d, w, h));
            camara.startPreview();
        } catch (IOException | RuntimeException e) {
            Log.w("MiCamara", "No se puede abrir la cámara", e);
            ((TextView) findViewById(R.id.ayuda)).setText(t("No se puede usar la cámara ahora mismo. Cierra otras apps que la usen y vuelve a entrar."));
            cerrar();
        }
    }

    private void cerrar() {
        if (camara == null) return;
        camara.setPreviewCallback(null);
        camara.release();
        camara = null;
    }

    private void mirar(byte[] d, int w, int h) {
        if (leyendo || resuelto) return;
        leyendo = true;
        byte[] copia = d.clone();
        new Thread(() -> {
            String t = leer(new PlanarYUVLuminanceSource(copia, w, h, 0, 0, w, h, false));
            runOnUiThread(() -> {
                leyendo = false;
                if (t != null && !resuelto && !isFinishing()) entender(t);
            });
        }, "qr").start();
    }

    static String leer(LuminanceSource s) {
        try {
            return new QRCodeReader().decode(new BinaryBitmap(new HybridBinarizer(s))).getText();
        } catch (ReaderException e) {
            return null; // En esta imagen no hay ninguno.
        }
    }

    private void entender(String t) {
        Enlace e = deQr(t);
        if (e == null) {
            ((TextView) findViewById(R.id.ayuda)).setText(t("Ese código no es de Mi Cámara. Busca el que sale en la tele, en «Conectar con el móvil»."));
            return;
        }
        resuelto = true;
        cerrar();
        // Las contraseñas de las cámaras son delicadas: se dice a dónde van antes de mandarlas.
        new AlertDialog.Builder(this).setTitle(t("¿Conectar con este aparato?")).setMessage(t("Se le pasarán tus cámaras y sus contraseñas, cifradas y sin salir de tu casa. Hazlo solo si es un aparato tuyo.\n\nDirección: ") + e.host)
                .setNegativeButton(t("Cancelar"), (d, w) -> finish()).setOnCancelListener(d -> finish()).setPositiveButton(t("Conectar"), (d, w) -> conectar(e)).show();
    }

    /** Solo valen direcciones de casa: un código malicioso no puede llevarse las cámaras a internet. */
    static Enlace deQr(String t) {
        try {
            Uri u = Uri.parse(t);
            if (!"micamara".equals(u.getScheme()) || !"enlace".equals(u.getHost())) return null;
            Enlace e = new Enlace();
            e.host = u.getQueryParameter("h");
            e.puerto = Integer.parseInt(u.getQueryParameter("p"));
            e.clave = Base64.getUrlDecoder().decode(u.getQueryParameter("k"));
            e.llamo = true;
            if (!e.host.matches("\\d{1,3}(\\.\\d{1,3}){3}") || !InetAddress.getByName(e.host).isSiteLocalAddress()) return null;
            return e.clave.length == Canal.CLAVE && e.puerto > 0 && e.puerto < 65536 ? e : null;
        } catch (IOException | RuntimeException x) {
            return null;
        }
    }

    private void conectar(Enlace e) {
        TextView ayuda = findViewById(R.id.ayuda);
        ayuda.setText(t("Conectando…"));
        new Thread(() -> {
            String mal = null;
            try {
                JSONObject r = Casa.pedir(this, e, Casa.orden("hola").put("nombre", Casa.yo(this)), null);
                e.nombre = r.optString("nombre", t("Otro aparato"));
                e.tele = r.optBoolean("tele");
                e.avisar = e.tele;
                Casa.pedir(this, e, Casa.camaras(this), null);
                new Almacen(this).enlace(e, y -> { });
            } catch (IOException | JSONException | RuntimeException x) {
                Log.w("MiCamara", "No se ha podido conectar", x);
                mal = t("No se ha podido conectar. Mira que los dos aparatos estén en el mismo wifi y que el código siga en la pantalla.");
            }
            String fin = mal;
            runOnUiThread(() -> {
                if (isFinishing()) return;
                if (fin != null) {
                    new AlertDialog.Builder(this).setMessage(fin).setPositiveButton(t("Entendido"), (d, w) -> finish()).setOnCancelListener(d -> finish()).show();
                    return;
                }
                startActivity(new Intent(this, AparatosActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP));
                finish();
            });
        }, "conectar").start();
    }
}
