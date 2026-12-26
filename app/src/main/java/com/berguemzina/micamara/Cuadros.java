package com.berguemzina.micamara;

import static com.berguemzina.micamara.Textos.t;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

/** La imagen de la cámara con una cuadrícula encima: se pinta con el dedo lo que no hay que mirar. */
public final class Cuadros extends View {
    private static final int AN = 16, AL = 9;
    private final boolean[] fuera = new boolean[AN * AL];
    private final Paint foto = new Paint(Paint.FILTER_BITMAP_FLAG), tapa = new Paint(), raya = new Paint();
    private Bitmap imagen;
    private boolean pintando;
    private float antesX, antesY;

    public Cuadros(Context c, AttributeSet a) {
        super(c, a);
        tapa.setColor(0xC8F06A5E);
        raya.setColor(0x40FFFFFF);
        setContentDescription(t("Cuadrícula de la zona que se vigila"));
    }

    /** Lo pintado no se tapa, se elige. */
    void elegir() {
        tapa.setColor(0x90F5B84A);
    }

    void imagen(Bitmap b) {
        imagen = b;
        invalidate();
    }

    void zona(String z) {
        for (int i = 0; i < fuera.length; i++) fuera[i] = z.length() == fuera.length && z.charAt(i) == '1';
        invalidate();
    }

    String zona() {
        StringBuilder s = new StringBuilder();
        boolean alguna = false;
        for (boolean b : fuera) {
            s.append(b ? '1' : '0');
            alguna |= b;
        }
        return alguna ? s.toString() : "";
    }

    boolean todoTapado() {
        for (boolean b : fuera) if (!b) return false;
        return true;
    }

    @Override protected void onMeasure(int w, int h) {
        int an = MeasureSpec.getSize(w);
        setMeasuredDimension(an, an * 9 / 16);
    }

    @Override protected void onDraw(Canvas c) {
        float x = getWidth() / (float) AN, y = getHeight() / (float) AL;
        c.drawColor(getContext().getColor(R.color.pared));
        if (imagen != null) c.drawBitmap(imagen, null, new RectF(0, 0, getWidth(), getHeight()), foto);
        for (int i = 0; i < fuera.length; i++) if (fuera[i]) c.drawRect(i % AN * x, i / AN * y, (i % AN + 1) * x, (i / AN + 1) * y, tapa);
        for (int i = 1; i < AN; i++) c.drawLine(i * x, 0, i * x, getHeight(), raya);
        for (int i = 1; i < AL; i++) c.drawLine(0, i * y, getWidth(), i * y, raya);
    }

    @SuppressWarnings("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent e) {
        float x = e.getX() * AN / getWidth(), y = e.getY() * AL / getHeight();
        if (e.getAction() == MotionEvent.ACTION_DOWN) {
            int i = cuadro(x, y);
            pintando = i < 0 || !fuera[i]; // Empezar sobre algo tapado sirve para destaparlo.
            antesX = x;
            antesY = y;
            getParent().requestDisallowInterceptTouchEvent(true);
        }
        if (e.getAction() == MotionEvent.ACTION_DOWN || e.getAction() == MotionEvent.ACTION_MOVE) {
            // El dedo puede ir más deprisa que la pantalla: se pinta todo el camino.
            int pasos = 1 + (int) (4 * Math.max(Math.abs(x - antesX), Math.abs(y - antesY)));
            for (int k = 0; k <= pasos; k++) {
                int i = cuadro(antesX + (x - antesX) * k / pasos, antesY + (y - antesY) * k / pasos);
                if (i >= 0) fuera[i] = pintando;
            }
            antesX = x;
            antesY = y;
            invalidate();
        }
        return true;
    }

    private static int cuadro(float x, float y) {
        return x < 0 || y < 0 || x >= AN || y >= AL ? -1 : (int) y * AN + (int) x;
    }
}
