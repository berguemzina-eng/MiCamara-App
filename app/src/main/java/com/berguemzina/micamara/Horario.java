package com.berguemzina.micamara;

import java.util.Calendar;
import java.util.Locale;

/** Un trozo del día en minutos desde medianoche. Puede pasar de un día a otro. */
final class Horario {
    private Horario() {}

    static boolean dentro(int minuto, int desde, int hasta) {
        if (desde == hasta) return true;
        return desde < hasta ? minuto >= desde && minuto < hasta : minuto >= desde || minuto < hasta;
    }

    static int ahora() {
        Calendar c = Calendar.getInstance();
        return c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE);
    }

    /** Minutos que faltan para esa hora, de 1 a 1440. */
    static int falta(int minuto, int hora) {
        int f = (hora - minuto + 1440) % 1440;
        return f == 0 ? 1440 : f;
    }

    static String texto(int minuto) {
        return String.format(Locale.ROOT, "%02d:%02d", minuto / 60, minuto % 60);
    }
}
