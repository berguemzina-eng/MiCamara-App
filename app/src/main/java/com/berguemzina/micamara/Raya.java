package com.berguemzina.micamara;

import static com.berguemzina.micamara.Textos.t;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import java.util.Locale;

/** La imagen de la cámara con una línea que se mueve por las puntas. El lado pintado es el que avisa. */
public final class Raya extends View {
    private final Paint foto = new Paint(Paint.FILTER_BITMAP_FLAG), lado = new Paint(Paint.ANTI_ALIAS_FLAG), raya = new Paint(Paint.ANTI_ALIAS_FLAG), punta = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float punto = getResources().getDisplayMetrics().density;
    private float[] l = {.1f, .6f, .9f, .6f};
    private Bitmap imagen;
    private int cogida = -1;

    public Raya(Context c, AttributeSet a) {
        super(c, a);
        lado.setColor(0x70F2B544);
        raya.setColor(c.getColor(R.color.farol));
        raya.setStrokeWidth(4 * punto);
        punta.setColor(c.getColor(R.color.farol));
        setContentDescription(t("Línea sobre la imagen de la cámara"));
    }

    void imagen(Bitmap b) {
        imagen = b;
        invalidate();
    }

    void linea(String s) {
        float[] x = Encuadre.linea(s);
        if (x != null) l = x;
        invalidate();
    }

    String linea() {
        return String.format(Locale.ROOT, "%.3f,%.3f,%.3f,%.3f", l[0], l[1], l[2], l[3]);
    }

    void cambiarLado() {
        l = new float[]{l[2], l[3], l[0], l[1]};
        invalidate();
    }

    @Override protected void onMeasure(int w, int h) {
        int an = MeasureSpec.getSize(w);
        setMeasuredDimension(an, an * 9 / 16);
    }

    @Override protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        c.drawColor(getContext().getColor(R.color.pared));
        if (imagen != null) c.drawBitmap(imagen, null, new RectF(0, 0, w, h), foto);
        // La línea sigue más allá de las puntas, hasta los bordes: el lado es media imagen.
        float x0 = l[0] * w, y0 = l[1] * h, x1 = l[2] * w, y1 = l[3] * h, dx = x1 - x0, dy = y1 - y0;
        float k = 3f * (w + h) / Math.max(1, (float) Math.hypot(dx, dy));
        Path p = new Path();
        p.moveTo(x0 - dx * k, y0 - dy * k);
        p.lineTo(x1 + dx * k, y1 + dy * k);
        p.lineTo(x1 + dx * k - dy * k, y1 + dy * k + dx * k);
        p.lineTo(x0 - dx * k - dy * k, y0 - dy * k + dx * k);
        p.close();
        c.drawPath(p, lado);
        c.drawLine(x0 - dx * k, y0 - dy * k, x1 + dx * k, y1 + dy * k, raya);
        c.drawCircle(x0, y0, 13 * punto, punta);
        c.drawCircle(x1, y1, 13 * punto, punta);
    }

    @SuppressWarnings("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent e) {
        float x = Math.max(0, Math.min(1, e.getX() / getWidth())), y = Math.max(0, Math.min(1, e.getY() / getHeight()));
        if (e.getAction() == MotionEvent.ACTION_DOWN) {
            double a = Math.hypot((x - l[0]) * getWidth(), (y - l[1]) * getHeight()), b = Math.hypot((x - l[2]) * getWidth(), (y - l[3]) * getHeight());
            cogida = a <= b ? 0 : 2;
            getParent().requestDisallowInterceptTouchEvent(true);
        }
        if (cogida >= 0 && (e.getAction() == MotionEvent.ACTION_DOWN || e.getAction() == MotionEvent.ACTION_MOVE)) {
            int otra = 2 - cogida;
            // Con las dos puntas juntas no habría línea.
            if (Math.hypot(x - l[otra], y - l[otra + 1]) > .08) {
                l[cogida] = x;
                l[cogida + 1] = y;
                invalidate();
            }
        }
        if (e.getAction() == MotionEvent.ACTION_UP || e.getAction() == MotionEvent.ACTION_CANCEL) cogida = -1;
        return true;
    }
}
