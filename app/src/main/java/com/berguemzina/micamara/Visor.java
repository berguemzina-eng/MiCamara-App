package com.berguemzina.micamara;

import static com.berguemzina.micamara.Textos.t;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.SurfaceTexture;
import android.util.AttributeSet;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.Surface;
import android.view.TextureView;
import android.view.ViewGroup;

/** La imagen de la cámara: entera al principio, y con dos dedos se acerca hasta llenar todo el alto. */
public final class Visor extends ViewGroup implements TextureView.SurfaceTextureListener {
    interface Oyente {
        void lienzo(Surface s);

        void sinLienzo();

        void toque();
    }

    private static final float MAXIMO = 8;

    private final TextureView imagen;
    private final Rect hueco = new Rect();
    private Oyente oyente;
    private Surface superficie;
    private boolean quieto;
    private Paint pintura;
    private int ancho = 16, alto = 9;
    private float zoom = 1, x, y;
    private final ScaleGestureDetector pellizco;
    private final GestureDetector gestos;

    public Visor(Context c, AttributeSet a) {
        super(c, a);
        imagen = new TextureView(c);
        imagen.setSurfaceTextureListener(this);
        imagen.setAlpha(0);
        addView(imagen);
        pellizco = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector d) {
                acercar(zoom * d.getScaleFactor(), d.getFocusX(), d.getFocusY());
                return true;
            }
        });
        pellizco.setQuickScaleEnabled(false);
        gestos = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) {
                return true;
            }

            @Override public boolean onScroll(MotionEvent a, MotionEvent b, float dx, float dy) {
                x -= dx;
                y -= dy;
                colocar();
                return true;
            }

            @Override public boolean onSingleTapConfirmed(MotionEvent e) {
                return performClick();
            }

            @Override public boolean onDoubleTap(MotionEvent e) {
                acercar(zoom > 1.05f ? 1 : Math.max(2, llenar()), e.getX(), e.getY());
                return true;
            }
        });
        setContentDescription(t("Imagen de la cámara. Toca dos veces para acercar."));
        setFocusable(true);
    }

    void oyente(Oyente o) {
        oyente = o;
    }

    /** Sin zoom ni toques: solo enseña la imagen. */
    void quieto() {
        quieto = true;
        setFocusable(false);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    /** La parte de la pantalla que dejan libre las barras. */
    void hueco(int arriba, int abajo) {
        if (hueco.top == arriba && hueco.bottom == abajo) return;
        hueco.top = arriba;
        hueco.bottom = abajo;
        requestLayout();
    }

    void medida(int an, int al) {
        if (an <= 0 || al <= 0 || (an == ancho && al == alto)) return;
        ancho = an;
        alto = al;
        requestLayout();
    }

    void ensenar(boolean si) {
        imagen.animate().alpha(si ? 1 : .25f).setDuration(250).start();
    }

    void vaciar() {
        imagen.animate().cancel();
        imagen.setAlpha(0);
        zoom = 1;
        x = y = 0;
        colocar();
    }

    /** Dónde está la imagen en la pantalla: de ahí sale la ventana flotante. */
    Rect dondeSeVe() {
        int[] p = new int[2];
        getLocationInWindow(p);
        return new Rect(p[0] + imagen.getLeft(), p[1] + imagen.getTop(), p[0] + imagen.getRight(), p[1] + imagen.getBottom());
    }

    /** La imagen entera con todo su detalle, aunque en pantalla esté ampliada. */
    Bitmap foto() {
        return foto(ancho);
    }

    /** Lo mismo, con ese ancho como mucho. */
    Bitmap foto(int maximo) {
        int an = Math.min(maximo, ancho);
        if (!imagen.isAvailable()) return null;
        Bitmap b = imagen.getBitmap(an, an * alto / ancho);
        if (b == null || pintura == null) return b;
        Bitmap c = Bitmap.createBitmap(b.getWidth(), b.getHeight(), Bitmap.Config.ARGB_8888);
        new Canvas(c).drawBitmap(b, 0, 0, pintura);
        return c;
    }

    /** Sube la luz y el contraste de lo que se ve; el vídeo que se graba no cambia. */
    void aclarar(boolean si) {
        pintura = null;
        if (si) {
            float k = 1.9f, mas = 14;
            pintura = new Paint();
            pintura.setColorFilter(new ColorMatrixColorFilter(new float[]{k, 0, 0, 0, mas, 0, k, 0, 0, mas, 0, 0, k, 0, mas, 0, 0, 0, 1, 0}));
        }
        imagen.setLayerPaint(pintura);
    }

    Surface lienzo() {
        return superficie;
    }

    private int libre() {
        return Math.max(1, getHeight() - hueco.top - hueco.bottom);
    }

    private float llenar() {
        return imagen.getHeight() == 0 ? 2 : libre() / (float) imagen.getHeight();
    }

    private void acercar(float z, float fx, float fy) {
        z = Math.max(1, Math.min(MAXIMO, z));
        float cx = getWidth() / 2f, cy = hueco.top + libre() / 2f, k = z / zoom;
        x = (fx - cx) - ((fx - cx) - x) * k;
        y = (fy - cy) - ((fy - cy) - y) * k;
        zoom = z;
        colocar();
    }

    private void colocar() {
        float mx = Math.max(0, (imagen.getWidth() * zoom - getWidth()) / 2), my = Math.max(0, (imagen.getHeight() * zoom - libre()) / 2);
        x = Math.max(-mx, Math.min(mx, x));
        y = Math.max(-my, Math.min(my, y));
        imagen.setScaleX(zoom);
        imagen.setScaleY(zoom);
        imagen.setTranslationX(x);
        imagen.setTranslationY(y);
    }

    @Override protected void onMeasure(int w, int h) {
        setMeasuredDimension(MeasureSpec.getSize(w), MeasureSpec.getSize(h));
        int an = getMeasuredWidth(), al = Math.max(1, getMeasuredHeight() - hueco.top - hueco.bottom);
        if ((long) an * alto > (long) al * ancho) an = (int) ((long) al * ancho / alto);
        else al = (int) ((long) an * alto / ancho);
        imagen.measure(MeasureSpec.makeMeasureSpec(an, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(al, MeasureSpec.EXACTLY));
    }

    @Override protected void onLayout(boolean cambia, int l, int t, int r, int b) {
        int x0 = (getWidth() - imagen.getMeasuredWidth()) / 2, y0 = hueco.top + (libre() - imagen.getMeasuredHeight()) / 2;
        imagen.layout(x0, y0, x0 + imagen.getMeasuredWidth(), y0 + imagen.getMeasuredHeight());
        colocar();
    }

    @SuppressWarnings("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent e) {
        if (quieto) return false;
        pellizco.onTouchEvent(e);
        if (!pellizco.isInProgress()) gestos.onTouchEvent(e);
        return true;
    }

    @Override public boolean performClick() {
        super.performClick();
        if (oyente != null) oyente.toque();
        return true;
    }

    @Override public void onSurfaceTextureAvailable(SurfaceTexture t, int w, int h) {
        superficie = new Surface(t);
        if (oyente != null) oyente.lienzo(superficie);
    }

    @Override public void onSurfaceTextureSizeChanged(SurfaceTexture t, int w, int h) {}

    @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture t) {
        if (oyente != null) oyente.sinLienzo();
        if (superficie != null) superficie.release();
        superficie = null;
        return true;
    }

    @Override public void onSurfaceTextureUpdated(SurfaceTexture t) {}
}
