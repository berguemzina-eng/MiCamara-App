package com.berguemzina.micamara;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.nio.ByteBuffer;

public class EncuadreTest {
    private static boolean[] cuadros(int x0, int y0, int x1, int y1) {
        boolean[] b = new boolean[Movimiento.ANCHO * Movimiento.ALTO];
        for (int y = y0; y <= y1; y++) for (int x = x0; x <= x1; x++) b[y * Movimiento.ANCHO + x] = true;
        return b;
    }

    @Test public void elRecorteRodeaElMovimientoSinSalirse() {
        for (int x = 0; x < 30; x++) for (int y = 0; y < 14; y++) {
            int[] r = Encuadre.recorte(cuadros(x, y, x + 1, y + 3), 2304, 1296);
            assertTrue(r[0] >= 0 && r[1] >= 0 && r[0] + r[2] <= 2304 && r[1] + r[2] <= 1296);
            assertTrue(r[0] <= x * 72 && r[0] + r[2] >= (x + 2) * 72 && r[1] <= y * 72 && r[1] + r[2] >= (y + 4) * 72);
        }
        assertArrayEquals(new int[]{0, 0, 2304}, Encuadre.recorte(cuadros(0, 0, -1, -1), 2304, 1296));
        assertEquals(1296, Encuadre.recorte(cuadros(0, 0, 31, 17), 2304, 1296)[2]);
    }

    @Test public void soloCuentaQuienEstaDondeSeMueve() {
        boolean[] b = cuadros(10, 8, 11, 12); // De 720 a 864 a lo ancho, de 576 a 936 a lo alto
        assertTrue(Encuadre.toca(b, new float[]{500, 700, 1000, 900}, 2304, 1296));
        assertFalse(Encuadre.toca(b, new float[]{500, 1200, 1000, 1400}, 2304, 1296));
        assertFalse(Encuadre.toca(b, new float[]{0, 700, 500, 900}, 2304, 1296));
    }

    @Test public void losColoresSalenComoSon() {
        int an = 640, al = 360;
        byte[] f = new byte[an * al * 3 / 2];
        java.util.Arrays.fill(f, 0, an * al, (byte) 81); // Rojo puro en YUV: 81, 90, 240
        for (int i = an * al; i < f.length; i += 2) {
            f[i] = (byte) 240;
            f[i + 1] = 90;
        }
        ByteBuffer b = ByteBuffer.allocate(Encuadre.LADO * Encuadre.LADO * 3);
        Encuadre.pintar(f, an, al, new int[]{0, 0, 640}, b);
        assertEquals(0, b.remaining());
        assertTrue((b.get(0) & 255) > 245 && (b.get(1) & 255) < 10 && (b.get(2) & 255) < 10);
        assertEquals(127, b.get(b.capacity() - 1)); // Debajo de la imagen no hay nada.
    }
}
