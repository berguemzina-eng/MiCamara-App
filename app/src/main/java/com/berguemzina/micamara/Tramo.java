package com.berguemzina.micamara;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

/** Una barra con dos asas para elegir de dónde a dónde. */
public final class Tramo extends View {
    interface Oyente {
        /** Dónde está el asa que se mueve, y si ya se ha soltado. */
        void mueve(int ms, boolean suelta);
    }

    private final Paint fondo = new Paint(Paint.ANTI_ALIAS_FLAG), dentro = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float punto = getResources().getDisplayMetrics().density;
    private int largo = 1, desde, hasta = 1, asa;
    private Oyente oyente;

    public Tramo(Context c, AttributeSet a) {
        super(c, a);
        fondo.setColor(c.getColor(R.color.borde));
        dentro.setColor(c.getColor(R.color.farol));
        fondo.setStrokeWidth(4 * punto);
        dentro.setStrokeWidth(8 * punto);
    }

    void poner(int largo, int desde, int hasta, Oyente o) {
        this.largo = Math.max(1, largo);
        this.desde = desde;
        this.hasta = hasta;
        oyente = o;
        invalidate();
    }

    int desde() {
        return desde;
    }

    int hasta() {
        return hasta;
    }

    private float x(int ms) {
        float m = 24 * punto;
        return m + (getWidth() - 2 * m) * ms / largo;
    }

    @Override protected void onDraw(Canvas c) {
        float y = getHeight() / 2f, a = x(desde), b = x(hasta);
        c.drawLine(x(0), y, x(largo), y, fondo);
        c.drawLine(a, y, b, y, dentro);
        for (float p : new float[]{a, b}) c.drawRoundRect(p - 6 * punto, y - 16 * punto, p + 6 * punto, y + 16 * punto, 6 * punto, 6 * punto, dentro);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        int que = e.getActionMasked();
        float m = 24 * punto;
        int ms = Math.round(Math.max(0, Math.min(1, (e.getX() - m) / (getWidth() - 2 * m))) * largo);
        if (que == MotionEvent.ACTION_DOWN) {
            getParent().requestDisallowInterceptTouchEvent(true);
            asa = Math.abs(e.getX() - x(desde)) < Math.abs(e.getX() - x(hasta)) || (desde == hasta && ms < desde) ? 0 : 1;
        }
        int minimo = Math.min(1000, largo);
        if (asa == 0) desde = Math.max(0, Math.min(ms, hasta - minimo));
        else hasta = Math.min(largo, Math.max(ms, desde + minimo));
        invalidate();
        boolean suelta = que == MotionEvent.ACTION_UP || que == MotionEvent.ACTION_CANCEL;
        if (oyente != null) oyente.mueve(asa == 0 ? desde : hasta, suelta);
        if (suelta) performClick();
        return true;
    }

    @Override public boolean performClick() {
        return super.performClick();
    }
}
