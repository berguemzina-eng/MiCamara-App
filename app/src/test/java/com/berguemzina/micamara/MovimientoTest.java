package com.berguemzina.micamara;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Random;

public class MovimientoTest {
    private final Random azar = new Random(7);
    private final Movimiento m = new Movimiento();

    private float[] escena(float luz) {
        float[] f = new float[Movimiento.ANCHO * Movimiento.ALTO];
        for (int i = 0; i < f.length; i++) f[i] = (40 + 90 * ((i * 37 % 100) / 100f)) * luz + (float) azar.nextGaussian() * 1.5f;
        return f;
    }

    private static float[] conPersona(float[] f, int x) {
        for (int y = 8; y < 13; y++) for (int k = 0; k < 2; k++) f[y * Movimiento.ANCHO + x + k] = 15;
        return f;
    }

    @Test public void quietoNoAvisa() {
        for (int i = 0; i < 500; i++) assertFalse(m.mirar(escena(1)));
    }

    @Test public void unaPersonaAvisa() {
        for (int i = 0; i < 20; i++) m.mirar(escena(1));
        assertTrue(m.mirar(conPersona(escena(1), 10)));
        assertTrue(m.mirar(conPersona(escena(1), 18)));
    }

    @Test public void loQueSeTapaNoAvisa() {
        char[] z = new char[144];
        java.util.Arrays.fill(z, '0');
        for (int y = 0; y < 9; y++) for (int x = 4; x < 7; x++) z[y * 16 + x] = '1';
        m.zona(new String(z));
        for (int i = 0; i < 20; i++) m.mirar(escena(1));
        assertFalse(m.mirar(conPersona(escena(1), 10)));
        assertTrue(m.mirar(conPersona(escena(1), 20)));
    }

    @Test public void horarioDeNoche() {
        assertTrue(Horario.dentro(23 * 60, 22 * 60, 7 * 60));
        assertTrue(Horario.dentro(3 * 60, 22 * 60, 7 * 60));
        assertFalse(Horario.dentro(7 * 60, 22 * 60, 7 * 60));
        assertFalse(Horario.dentro(12 * 60, 22 * 60, 7 * 60));
        assertTrue(Horario.dentro(12 * 60, 9 * 60, 18 * 60));
        assertEquals(60, Horario.falta(23 * 60 + 30, 30));
        assertEquals(1440, Horario.falta(100, 100));
    }

    @Test public void amanecerNoAvisa() {
        for (int i = 0; i < 300; i++) assertFalse("" + i, m.mirar(escena(1 + i / 500f)));
    }

    @Test public void deDiaANocheNoAvisa() {
        for (int i = 0; i < 20; i++) m.mirar(escena(1));
        for (int i = 0; i < 20; i++) {
            float[] f = escena(.4f);
            for (int k = 0; k < f.length; k++) f[k] = 160 - f[k];
            assertFalse(m.mirar(f));
        }
    }

    @Test public void unArbolSeAprende() {
        int avisos = 0;
        for (int i = 0; i < 200; i++) {
            float[] f = escena(1);
            for (int y = 2; y < 8; y++) for (int x = 24; x < 30; x++) f[y * Movimiento.ANCHO + x] += azar.nextInt(50) - 25;
            if (m.mirar(f) && i > 60) avisos++;
        }
        assertEquals(0, avisos);
    }

    @Test public void unCocheAparcadoAvisaUnRatoYYa() {
        for (int i = 0; i < 20; i++) m.mirar(escena(1));
        assertTrue(m.mirar(conPersona(escena(1), 10)));
        boolean ultimo = true;
        for (int i = 0; i < 60; i++) ultimo = m.mirar(conPersona(escena(1), 10));
        assertFalse(ultimo);
    }
}
