package com.berguemzina.micamara;

import java.util.HashMap;
import java.util.Map;

/** El vídeo que ya recibe la vigilancia, para quien quiera verlo en este aparato sin conectarse otra vez a la cámara. */
final class Reparto {
    interface Oyente {
        void empieza(AvisoPantalla.Fuente f);

        void imagen(byte[] d, boolean clave, long us);
    }

    private static final Map<String, AvisoPantalla.Fuente> FUENTES = new HashMap<>();
    private static String cual;
    private static Oyente oyente;

    private Reparto() {}

    static synchronized void empieza(AvisoPantalla.Fuente f) {
        FUENTES.put(f.camara, f);
        if (f.camara.equals(cual)) oyente.empieza(f);
    }

    static synchronized void acaba(String camara) {
        FUENTES.remove(camara);
    }

    static void imagen(String camara, byte[] d, boolean clave, long us) {
        Oyente o;
        synchronized (Reparto.class) {
            o = camara.equals(cual) ? oyente : null;
        }
        if (o != null) o.imagen(d, clave, us);
    }

    static synchronized void oir(String camara, Oyente o) {
        cual = camara;
        oyente = o;
        AvisoPantalla.Fuente f = FUENTES.get(camara);
        if (f != null) o.empieza(f);
    }

    static synchronized void callar(Oyente o) {
        if (oyente != o) return;
        cual = null;
        oyente = null;
    }
}
