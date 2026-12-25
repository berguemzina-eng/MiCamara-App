package com.berguemzina.micamara;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** La app se escribe en español; el árabe está en res/raw/arabe.txt, una línea por texto. */
final class Textos {
    private static volatile Map<String, String> tabla = Map.of();

    private Textos() {}

    /** El texto en el idioma elegido. Si faltara la traducción, sale en español. */
    static String t(String es) {
        return tabla.getOrDefault(es, es);
    }

    private static SharedPreferences ajustes(Context c) {
        return c.getSharedPreferences("idioma", Context.MODE_PRIVATE);
    }

    /** "", "es" o "ar". Vacío es como esté el aparato. */
    static String elegido(Context c) {
        return ajustes(c).getString("cual", "");
    }

    static void elegir(Context c, String cual) {
        ajustes(c).edit().putString("cual", cual).commit();
        cargar(c);
    }

    private static Locale delAparato() {
        return Resources.getSystem().getConfiguration().getLocales().get(0);
    }

    static boolean arabe(Context c) {
        String s = elegido(c);
        return s.isEmpty() ? delAparato().getLanguage().equals("ar") : s.equals("ar");
    }

    static void cargar(Context c) {
        if (!arabe(c)) {
            tabla = Map.of();
            return;
        }
        if (!tabla.isEmpty()) return;
        Map<String, String> m = new HashMap<>();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(c.getResources().openRawResource(R.raw.arabe), StandardCharsets.UTF_8))) {
            for (String l; (l = r.readLine()) != null; ) {
                int i = l.indexOf('\t');
                if (i > 0) m.put(l.substring(0, i).replace("\\n", "\n"), l.substring(i + 1).replace("\\n", "\n"));
            }
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        tabla = m;
    }

    /** El mismo aparato, pero con las fechas y el sentido de lectura del idioma elegido. */
    static Context vestir(Context c) {
        cargar(c);
        Locale suyo = delAparato();
        boolean ar = arabe(c);
        // En Marruecos y Argelia los números se escriben como aquí: 12:30.
        Locale l = ar ? (suyo.getLanguage().equals("ar") ? suyo : Locale.forLanguageTag("ar-MA")) : suyo.getLanguage().equals("es") ? suyo : Locale.forLanguageTag("es-ES");
        // Solo se cambia el idioma: copiar lo demás dejaría la pantalla clavada en vertical.
        Configuration n = new Configuration();
        n.setLocale(l);
        return c.createConfigurationContext(n);
    }

    /** Traduce lo que viene escrito en un diseño. */
    static View vestir(View v) {
        if (tabla.isEmpty()) return v;
        if (v.getContentDescription() != null) v.setContentDescription(t(v.getContentDescription().toString()));
        if (v instanceof TextView x) {
            String s = x.getText().toString();
            if (tabla.containsKey(s)) x.setText(t(s));
        }
        if (v instanceof ViewGroup g) for (int i = 0; i < g.getChildCount(); i++) vestir(g.getChildAt(i));
        return v;
    }
}
