package com.berguemzina.micamara;

import static com.berguemzina.micamara.Textos.t;

import android.icu.text.SimpleDateFormat;
import android.os.Bundle;
import android.text.format.DateFormat;
import android.view.ViewGroup;
import android.widget.LinearLayout;

import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import java.util.Map;

/** Cuántas veces ha pasado algo, a qué horas y qué días. */
public final class CuentasActivity extends PantallaAjustes {
    private static final int[] DIAS = {1, 7, 30};
    private int dias = 7;
    /** Qué se cuenta en las barras; 0 es todo. */
    private char tipo;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (b != null) {
            dias = b.getInt("dias");
            tipo = b.getChar("tipo");
        }
        poner(t("Cuentas"));
        pintar();
    }

    @Override protected void onSaveInstanceState(Bundle b) {
        super.onSaveInstanceState(b);
        b.putInt("dias", dias);
        b.putChar("tipo", tipo);
    }

    private static long inicio(int haceDias) {
        Calendar c = Calendar.getInstance();
        for (int k : new int[]{Calendar.HOUR_OF_DAY, Calendar.MINUTE, Calendar.SECOND, Calendar.MILLISECOND}) c.set(k, 0);
        c.add(Calendar.DAY_OF_MONTH, -haceDias);
        return c.getTimeInMillis();
    }

    private void pintar() {
        lista.removeAllViews();
        LinearLayout f = Fichas.fila(this, lista);
        String[] n = {t("Hoy"), t("7 días"), t("30 días")};
        for (int i = 0; i < 3; i++) {
            int d = DIAS[i];
            Fichas.poner(f, n[i], dias == d, () -> {
                dias = d;
                pintar();
            });
        }
        int[] cuantos = new int[4], horas = new int[24], porDia = new int[dias];
        long[] empieza = new long[dias];
        for (int i = 0; i < dias; i++) empieza[i] = inicio(dias - 1 - i);
        Calendar c = Calendar.getInstance();
        int suma = 0;
        for (Map.Entry<Long, Character> e : Cuentas.leer(this).tailMap(empieza[0]).entrySet()) {
            char x = e.getValue();
            cuantos[x == Que.PERSONA ? 0 : x == Que.COCHE ? 1 : x == Que.ANIMAL ? 2 : 3]++;
            if (tipo != 0 && x != tipo) continue;
            suma++;
            c.setTimeInMillis(e.getKey());
            horas[c.get(Calendar.HOUR_OF_DAY)]++;
            for (int i = dias - 1; i >= 0; i--) if (e.getKey() >= empieza[i]) {
                porDia[i]++;
                break;
            }
        }
        titulo(t("Qué ha pasado. Toca uno para ver sus horas"));
        String[] que = {t("Personas"), t("Coches"), t("Animales"), t("Otros movimientos")};
        char[] cual = {Que.PERSONA, Que.COCHE, Que.ANIMAL, Que.NADA};
        LinearLayout g = Fichas.fila(this, lista);
        for (int i = 0; i < 4; i++) {
            char x = cual[i];
            Fichas.poner(g, que[i] + "  " + cuantos[i], tipo == x, () -> {
                tipo = tipo == x ? 0 : x;
                pintar();
            });
        }
        if (suma == 0) {
            texto(t("Aún no hay nada que contar en estos días."));
            return;
        }
        String[] e = new String[24];
        for (int i = 0; i < 24; i += 6) e[i] = Horario.texto(i * 60);
        int punta = 0;
        for (int i = 0; i < 24; i++) if (horas[i] > horas[punta]) punta = i;
        titulo(t("A qué horas"));
        grafica(horas, e, t("A qué horas"));
        texto(t("Cuando más, de ") + Horario.texto(punta * 60) + t(" a ") + Horario.texto((punta + 1) % 24 * 60) + ".");
        if (dias > 1) {
            String[] d = new String[dias];
            Locale l = getResources().getConfiguration().getLocales().get(0);
            SimpleDateFormat forma = new SimpleDateFormat(DateFormat.getBestDateTimePattern(l, dias == 7 ? "EEE" : "dMMM"), l);
            for (int i = 0; i < dias; i++) if (dias == 7 || i % 7 == 1) d[i] = forma.format(new Date(empieza[i]));
            titulo(t("Cada día"));
            grafica(porDia, d, t("Cada día"));
        }
        texto(t("Se cuenta una vez por minuto como mucho, así que varias personas seguidas pueden contar como una."));
    }

    private void grafica(int[] n, String[] e, String que) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = dp(8);
        Grafica g = new Grafica(this, n, e, que);
        g.setLayoutDirection(android.view.View.LAYOUT_DIRECTION_LTR);
        lista.addView(g, p);
    }
}
