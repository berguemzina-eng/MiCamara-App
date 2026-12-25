package com.berguemzina.micamara;

import static com.berguemzina.micamara.Textos.t;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.PixelFormat;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.TextView;

/** El aviso con foto que sale en una esquina de la tele, encima de lo que se esté viendo. */
final class AvisoPantalla {
    private static final Handler RELOJ = new Handler(Looper.getMainLooper());
    private static View puesto;

    private AvisoPantalla() {}

    static boolean sePuede(Context c) {
        return Settings.canDrawOverlays(c);
    }

    static void ensenar(Context contexto, String camara, byte[] jpeg) {
        Context c = contexto.getApplicationContext();
        Bitmap b = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.length);
        RELOJ.post(() -> {
            if (!sePuede(c)) {
                Log.i("MiCamara", "Falta permiso para enseñar avisos encima");
                return;
            }
            WindowManager w = c.getSystemService(WindowManager.class);
            quitar(w);
            View v = View.inflate(c, R.layout.aviso_pantalla, null);
            ((TextView) v.findViewById(R.id.nombre)).setText(t("Movimiento en ") + camara);
            ((ImageView) v.findViewById(R.id.imagen)).setImageBitmap(b);
            WindowManager.LayoutParams p = new WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT);
            p.gravity = Gravity.TOP | Gravity.END;
            int m = Math.round(28 * c.getResources().getDisplayMetrics().density);
            p.x = m;
            p.y = m;
            try {
                w.addView(v, p);
                puesto = v;
                Log.i("MiCamara", "Aviso en pantalla");
                RELOJ.postDelayed(() -> quitar(w), 12_000);
            } catch (RuntimeException e) {
                Log.w("MiCamara", "No se ha podido enseñar el aviso", e);
            }
        });
    }

    private static void quitar(WindowManager w) {
        RELOJ.removeCallbacksAndMessages(null);
        if (puesto != null) w.removeView(puesto);
        puesto = null;
    }
}
