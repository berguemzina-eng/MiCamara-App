package com.berguemzina.micamara;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;

/** Reparte las cámaras por la pantalla para que cada una se vea lo más grande posible. */
public final class Rejilla extends ViewGroup {
    private int columnas = 1, an, al;

    public Rejilla(Context c, AttributeSet a) {
        super(c, a);
    }

    @Override protected void onMeasure(int w, int h) {
        int W = MeasureSpec.getSize(w), H = MeasureSpec.getSize(h), n = Math.max(1, getChildCount());
        int dw = W - getPaddingLeft() - getPaddingRight(), dh = H - getPaddingTop() - getPaddingBottom(), g = hueco();
        an = 0;
        for (int c = 1; c <= n; c++) {
            int f = (n + c - 1) / c;
            int x = Math.min((dw - g * (c - 1)) / c, (dh - g * (f - 1)) / f * 16 / 9);
            if (x > an) {
                an = x;
                columnas = c;
            }
        }
        al = an * 9 / 16;
        for (int i = 0; i < getChildCount(); i++) getChildAt(i).measure(MeasureSpec.makeMeasureSpec(an, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(al, MeasureSpec.EXACTLY));
        setMeasuredDimension(W, H);
    }

    private int hueco() {
        return Math.round(6 * getResources().getDisplayMetrics().density);
    }

    @Override protected void onLayout(boolean cambia, int l, int t, int r, int b) {
        int n = getChildCount(), g = hueco(), filas = (n + columnas - 1) / columnas;
        int y0 = getPaddingTop() + (getHeight() - getPaddingTop() - getPaddingBottom() - filas * al - (filas - 1) * g) / 2;
        for (int i = 0; i < n; i++) {
            int f = i / columnas, enFila = Math.min(columnas, n - f * columnas);
            int x0 = getPaddingLeft() + (getWidth() - getPaddingLeft() - getPaddingRight() - enFila * an - (enFila - 1) * g) / 2;
            int x = x0 + i % columnas * (an + g), y = y0 + f * (al + g);
            View v = getChildAt(i);
            v.layout(x, y, x + an, y + al);
        }
    }
}
