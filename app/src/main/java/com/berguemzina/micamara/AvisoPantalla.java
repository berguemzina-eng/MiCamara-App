package com.berguemzina.micamara;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.PixelFormat;
import android.graphics.SurfaceTexture;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;
import android.view.Gravity;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.TextView;

/** El aviso con foto que sale en una esquina de la tele, encima de lo que se esté viendo. */
final class AvisoPantalla {
    private static final Handler RELOJ = new Handler(Looper.getMainLooper());
    private static final int[] ANCHOS = {260, 380, 580};
    private static final int FOTO = 12_000, VIVO = 20_000, MAXIMO = 120_000;
    private static View puesto;
    private static long desde;
    private static volatile Decodificador vivo;
    private static volatile String deCual;

    /** De dónde sale el vídeo: de lo que ya recibe la vigilancia, sin conectarse otra vez a la cámara. */
    static final class Fuente {
        final String camara, mime;
        final byte[] csd0, csd1;
        final int ancho, alto;

        Fuente(String camara, String mime, byte[] csd0, byte[] csd1, int ancho, int alto) {
            this.camara = camara;
            this.mime = mime;
            this.csd0 = csd0;
            this.csd1 = csd1;
            this.ancho = ancho;
            this.alto = alto;
        }
    }

    private AvisoPantalla() {}

    static boolean sePuede(Context c) {
        return Settings.canDrawOverlays(c);
    }

    /** f: para verlo en directo; null si solo hay foto. */
    static void ensenar(Context contexto, String camara, byte[] jpeg, Que q, Fuente f, int esquina, int tamano) {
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
            ((TextView) v.findViewById(R.id.nombre)).setText(q.texto(camara));
            ImageView foto = v.findViewById(R.id.imagen);
            int an = Math.round(ANCHOS[tamano] * c.getResources().getDisplayMetrics().density);
            View marco = v.findViewById(R.id.marco);
            marco.getLayoutParams().width = an;
            marco.getLayoutParams().height = an * 9 / 16;
            foto.setImageBitmap(b);
            if (f != null) preparar(v.findViewById(R.id.video), foto, f);
            WindowManager.LayoutParams p = new WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED, PixelFormat.TRANSLUCENT);
            p.gravity = (esquina < 2 ? Gravity.TOP : Gravity.BOTTOM) | (esquina % 2 == 0 ? Gravity.RIGHT : Gravity.LEFT);
            int m = Math.round(28 * c.getResources().getDisplayMetrics().density);
            p.x = m;
            p.y = m;
            try {
                w.addView(v, p);
                puesto = v;
                desde = SystemClock.elapsedRealtime();
                Log.i("MiCamara", "Aviso en pantalla");
                RELOJ.postDelayed(() -> quitar(w), f == null ? FOTO : VIVO);
            } catch (RuntimeException e) {
                Log.w("MiCamara", "No se ha podido enseñar el aviso", e);
            }
        });
    }

    private static void preparar(TextureView x, View foto, Fuente f) {
        x.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
            @Override public void onSurfaceTextureAvailable(SurfaceTexture s, int an, int al) {
                Decodificador d = new Decodificador(new Surface(s), new Decodificador.Oyente() {
                    @Override public void medida(int ancho, int alto) { }

                    @Override public void primeraImagen() {
                        Log.i("MiCamara", "Aviso en directo");
                        foto.post(() -> foto.setVisibility(View.INVISIBLE));
                    }
                });
                d.formato(f.mime, f.csd0, f.csd1, f.ancho, f.alto);
                deCual = f.camara;
                vivo = d;
            }

            @Override public void onSurfaceTextureSizeChanged(SurfaceTexture s, int an, int al) { }

            @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture s) {
                apagar();
                return true;
            }

            @Override public void onSurfaceTextureUpdated(SurfaceTexture s) { }
        });
    }

    /** Cada imagen que recibe la vigilancia pasa por aquí mientras hay un aviso puesto. */
    static void imagen(String camara, byte[] d, boolean clave, long us) {
        Decodificador v = vivo;
        if (v != null && camara.equals(deCual)) v.imagen(d, clave, us);
    }

    /** Sigue pasando algo: el vídeo se queda un poco más, pero no para siempre. */
    static void alargar(Context c, String camara) {
        if (vivo == null || !camara.equals(deCual)) return;
        RELOJ.post(() -> {
            if (puesto == null || vivo == null) return;
            long queda = desde + MAXIMO - SystemClock.elapsedRealtime();
            RELOJ.removeCallbacksAndMessages(null);
            WindowManager w = c.getApplicationContext().getSystemService(WindowManager.class);
            RELOJ.postDelayed(() -> quitar(w), Math.max(0, Math.min(queda, VIVO)));
        });
    }

    private static void apagar() {
        Decodificador d = vivo;
        vivo = null;
        if (d != null) d.cerrar();
    }

    private static void quitar(WindowManager w) {
        RELOJ.removeCallbacksAndMessages(null);
        apagar();
        if (puesto != null) w.removeView(puesto);
        puesto = null;
    }
}
