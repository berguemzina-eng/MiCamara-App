package com.berguemzina.micamara;

import java.util.Arrays;

/**
 * Decide si se ha movido algo comparando la imagen, en una cuadrícula, con lo que suele haber.
 * Aprende solo qué zonas se mueven siempre (un árbol) y no hace caso de los cambios de luz.
 */
final class Movimiento {
    static final int ANCHO = 32, ALTO = 18;
    private static final int MINIMO = 5;

    private float[] fondo;
    private boolean[] saltar;
    private final float[] ruido = new float[ANCHO * ALTO];
    private int vistas;
    private boolean[] donde = new boolean[ANCHO * ALTO];

    /** zona: 16 x 9 cuadros con 1 en los que no hay que mirar. */
    void zona(String zona) {
        if (zona.length() != 144) {
            saltar = null;
            return;
        }
        saltar = new boolean[ANCHO * ALTO];
        for (int y = 0; y < ALTO; y++) for (int x = 0; x < ANCHO; x++) saltar[y * ANCHO + x] = zona.charAt(y / 2 * 16 + x / 2) == '1';
    }

    boolean mirar(float[] luz) {
        int n = luz.length;
        if (fondo == null) {
            fondo = luz.clone();
            Arrays.fill(ruido, 2);
            vistas = 1;
            return false;
        }
        float[] d = new float[n];
        for (int i = 0; i < n; i++) d[i] = luz[i] - fondo[i];
        float[] orden = d.clone();
        Arrays.sort(orden);
        float comun = orden[n / 2]; // Lo que cambia en toda la imagen es la luz, no algo que pasa.
        boolean[] mueve = new boolean[n];
        int cuantas = 0, dentro = 0;
        for (int i = 0; i < n; i++) {
            if (Math.abs(d[i] - comun) > Math.max(12, 4 * ruido[i])) {
                mueve[i] = true;
                cuantas++;
                if (saltar == null || !saltar[i]) dentro++;
            }
        }
        if (cuantas > n / 2) {
            // Ha cambiado casi todo: la cámara ha pasado de día a noche o se ha encendido un foco.
            fondo = luz.clone();
            vistas = Math.min(vistas, 3);
            return false;
        }
        for (int i = 0; i < n; i++) {
            float e = Math.min(40, Math.abs(d[i] - comun));
            ruido[i] += (mueve[i] ? .12f : .06f) * (e - ruido[i]);
            fondo[i] += (mueve[i] ? .12f : .3f) * d[i];
        }
        for (int i = 0; i < n; i++) mueve[i] &= saltar == null || !saltar[i];
        donde = mueve;
        return ++vistas > 4 && dentro >= MINIMO;
    }

    /** Los cuadros que se movían en la última imagen, sin contar los tapados. */
    boolean[] donde() {
        return donde;
    }

    /** Vuelve a aprender el fondo, por ejemplo después de un corte largo. */
    void olvidar() {
        fondo = null;
    }
}
