package com.berguemzina.micamara;

import java.util.HashMap;
import java.util.Map;

/** Qué cámaras se están viendo ahora. Hay cámaras que solo atienden a uno: la vigilancia les deja el sitio. */
final class EnUso {
    private static final Map<String, Integer> VISTAS = new HashMap<>();
    private static Runnable alCambiar;

    private EnUso() {}

    static void entrar(String id) {
        synchronized (VISTAS) {
            VISTAS.merge(id, 1, Integer::sum);
        }
        avisar();
    }

    static void salir(String id) {
        synchronized (VISTAS) {
            VISTAS.computeIfPresent(id, (k, n) -> n > 1 ? n - 1 : null);
        }
        avisar();
    }

    static boolean ahora(String id) {
        synchronized (VISTAS) {
            return VISTAS.containsKey(id);
        }
    }

    static void oyente(Runnable r) {
        synchronized (VISTAS) {
            alCambiar = r;
        }
    }

    private static void avisar() {
        Runnable r;
        synchronized (VISTAS) {
            r = alCambiar;
        }
        if (r != null) r.run();
    }
}
