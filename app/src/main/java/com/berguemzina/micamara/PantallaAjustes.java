package com.berguemzina.micamara;

import static com.berguemzina.micamara.Textos.t;

import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;

import java.util.function.Consumer;

/** Una pantalla hecha de filas e interruptores. */
abstract class PantallaAjustes extends Pantalla {
    LinearLayout lista;

    void poner(String nombre) {
        setContentView(R.layout.vigilancia);
        ((TextView) findViewById(R.id.titulo)).setText(nombre);
        lista = findViewById(R.id.lista);
    }

    void texto(String t) {
        TextView v = new TextView(this);
        v.setText(t);
        v.setTextSize(15);
        v.setLineSpacing(0, 1.25f);
        v.setTextColor(getColor(R.color.apagado));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = dp(10);
        lista.addView(v, p);
    }

    void titulo(String t) {
        TextView v = new TextView(this);
        v.setText(t);
        v.setTextSize(15);
        v.setTextColor(getColor(R.color.apagado));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = dp(26);
        lista.addView(v, p);
    }

    private View nueva(String t, String d) {
        View f = getLayoutInflater().inflate(R.layout.ajuste, lista, false);
        ((TextView) f.findViewById(R.id.nombre)).setText(t);
        ((TextView) f.findViewById(R.id.detalle)).setText(d);
        lista.addView(f);
        return f;
    }

    void fila(String t, String d, Runnable r) {
        View f = nueva(t, d);
        f.findViewById(R.id.interruptor).setVisibility(View.GONE);
        f.setOnClickListener(v -> r.run());
    }

    void interruptor(String t, String d, boolean si, Consumer<Boolean> r) {
        View f = nueva(t, d);
        Switch s = f.findViewById(R.id.interruptor);
        s.setChecked(si);
        f.setContentDescription(t + ". " + d + ". " + (si ? t("Activado") : t("Desactivado")));
        f.setOnClickListener(v -> {
            s.setChecked(!si);
            r.accept(!si);
        });
    }
}
