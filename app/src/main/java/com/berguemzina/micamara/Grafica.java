package com.berguemzina.micamara;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/** Barras de un solo color, con el número encima de la más alta y etiquetas debajo. */
final class Grafica extends View {
    private final Paint barra = new Paint(Paint.ANTI_ALIAS_FLAG), base = new Paint(), letra = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float punto = getResources().getDisplayMetrics().density;
    private final int[] cuantos;
    private final String[] nombres;
    private int maximo, mayor;

    /** nombres: null en las barras que no llevan etiqueta. */
    Grafica(Context c, int[] cuantos, String[] nombres, String descripcion) {
        super(c);
        this.cuantos = cuantos;
        this.nombres = nombres;
        for (int i = 0; i < cuantos.length; i++) if (cuantos[i] > maximo) {
            maximo = cuantos[i];
            mayor = i;
        }
        barra.setColor(c.getColor(R.color.farol));
        base.setColor(c.getColor(R.color.borde));
        letra.setColor(c.getColor(R.color.apagado));
        letra.setTextSize(12 * getResources().getDisplayMetrics().scaledDensity);
        letra.setTextAlign(Paint.Align.CENTER);
        setContentDescription(descripcion);
    }

    @Override protected void onMeasure(int w, int h) {
        setMeasuredDimension(MeasureSpec.getSize(w), Math.round(170 * punto));
    }

    @Override protected void onDraw(Canvas c) {
        float abajo = getHeight() - 24 * punto, arriba = 22 * punto, paso = (float) getWidth() / cuantos.length, hueco = Math.max(paso * .25f, paso - 28 * punto);
        c.drawRect(0, abajo, getWidth(), abajo + punto, base);
        for (int i = 0; i < cuantos.length; i++) {
            float x = i * paso, medio = x + paso / 2;
            if (cuantos[i] > 0) {
                float y = abajo - Math.max(3 * punto, (abajo - arriba) * cuantos[i] / maximo), r = Math.min(4 * punto, (paso - hueco) / 2);
                c.drawRoundRect(new RectF(x + hueco / 2, y, x + paso - hueco / 2, abajo), r, r, barra);
                c.drawRect(x + hueco / 2, Math.max(y + r, abajo - r), x + paso - hueco / 2, abajo, barra);
                if (i == mayor) c.drawText(String.valueOf(maximo), Math.max(12 * punto, Math.min(getWidth() - 12 * punto, medio)), y - 6 * punto, letra);
            }
            if (nombres[i] != null) {
                float mitad = letra.measureText(nombres[i]) / 2;
                c.drawText(nombres[i], Math.max(mitad, Math.min(getWidth() - mitad, medio)), getHeight() - 5 * punto, letra);
            }
        }
    }
}
