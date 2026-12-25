package com.berguemzina.micamara.rtsp;

import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class RelojTest {
    private static final int PASO = 6000; // 15 imágenes por segundo a 90 kHz

    /** Pasa imágenes que llegan con ese retraso y devuelve cuánto se atrasa la última respecto a su llegada. */
    private static long[] pasar(Reloj r, int desde, int n, long retraso) {
        long antes = -1, atraso = 0;
        for (int i = desde; i < desde + n; i++) {
            long llega = 1_000_000_000L + i * 1_000_000L * PASO / 90000 + retraso;
            long us = r.us(i * PASO, llega);
            assertTrue(us > antes);
            assertTrue(us <= llega);
            antes = us;
            atraso = llega - us;
        }
        return new long[]{atraso, antes};
    }

    @Test public void siElRetrasoSeQuedaElRelojSeAcostumbra() {
        Reloj r = new Reloj(90000);
        assertTrue(pasar(r, 0, 60, 50_000)[0] < 5_000);
        assertTrue("Un tirón corto no lo mueve", pasar(r, 60, 5, 900_000)[0] > 800_000);
        assertTrue(pasar(r, 65, 60, 50_000)[0] < 5_000);
        assertTrue("Un retraso que no se va, sí", pasar(r, 125, 90, 900_000)[0] < 5_000);
    }

    @Test public void laPrimeraTardeNoDejaRetraso() {
        Reloj r = new Reloj(90000);
        pasar(r, 0, 1, 700_000);
        long[] x = new long[2];
        for (int i = 1; i < 30; i++) {
            long llega = 1_000_000_000L + i * 1_000_000L * PASO / 90000 + (i < 5 ? 700_000 - i * 150_000 : 0);
            x[0] = llega - r.us(i * PASO, llega);
        }
        assertTrue(x[0] < 5_000);
    }

    @Test public void aguantaLaVueltaACero() {
        Reloj r = new Reloj(90000);
        long a = r.us(0xFFFFF000, 5_000_000), b = r.us(0xFFFFF000 + 90000, 6_000_000);
        assertTrue(Math.abs(b - a - 1_000_000) < 100);
    }
}
