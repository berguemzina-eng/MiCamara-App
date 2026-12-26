package com.berguemzina.micamara;

import android.app.Activity;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Botones redondos en una fila que se desliza. */
final class Fichas {
    private Fichas() {}

    static LinearLayout fila(Activity a, ViewGroup donde) {
        float d = a.getResources().getDisplayMetrics().density;
        HorizontalScrollView h = new HorizontalScrollView(a);
        h.setHorizontalScrollBarEnabled(false);
        h.setFocusable(false);
        LinearLayout f = new LinearLayout(a);
        h.addView(f);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = Math.round(10 * d);
        donde.addView(h, p);
        return f;
    }

    static void poner(LinearLayout f, String texto, boolean puesta, Runnable r) {
        float d = f.getResources().getDisplayMetrics().density;
        TextView v = new TextView(f.getContext());
        v.setText(texto);
        v.setTextSize(15);
        v.setGravity(Gravity.CENTER);
        v.setMinHeight(Math.round(44 * d));
        v.setPadding(Math.round(16 * d), 0, Math.round(16 * d), 0);
        v.setBackgroundResource(R.drawable.ficha);
        v.setSelected(puesta);
        v.setTextColor(f.getContext().getColor(puesta ? R.color.sobre_farol : R.color.texto));
        v.setFocusable(true);
        v.setOnClickListener(x -> r.run());
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        if (f.getChildCount() > 0) p.setMarginStart(Math.round(8 * d));
        f.addView(v, p);
    }
}
