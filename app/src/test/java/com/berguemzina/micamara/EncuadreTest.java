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

    @Test public void laLineaTieneUnLadoQueAvisa() {
        float[] l = Encuadre.linea("0.1,0.6,0.9,0.6"); // De izquierda a derecha: avisa abajo.
        assertTrue(Encuadre.pisa(l, new float[]{300, 500, 900, 700}, 2304, 1296));
        assertFalse(Encuadre.pisa(l, new float[]{100, 500, 700, 700}, 2304, 1296));
        assertTrue(Encuadre.pisa(Encuadre.linea("0.9,0.6,0.1,0.6"), new float[]{100, 500, 700, 700}, 2304, 1296));
        float[] v = Encuadre.linea("0.5,0.1,0.5,0.9"); // De arriba abajo: avisa la izquierda.
        assertTrue(Encuadre.pisa(v, new float[]{300, 100, 900, 300}, 2304, 1296));
        assertFalse(Encuadre.pisa(v, new float[]{300, 1900, 900, 2100}, 2304, 1296));
        for (String s : new String[]{"", "1,2,3", "a,b,c,d"}) assertEquals(null, Encuadre.linea(s));
    }

    @Test public void quienEstaEnLoTapadoNoCuenta() {
        StringBuilder z = new StringBuilder("0".repeat(144));
        z.setCharAt(5 * 16 + 3, '1');
        float[] ahi = {200, 432, 800, 575}; // Pies en la columna 3, fila 5.
        assertTrue(Encuadre.tapado(z.toString(), ahi, 2304, 1296));
        assertFalse(Encuadre.tapado(z.toString(), new float[]{200, 1432, 800, 1575}, 2304, 1296));
        assertFalse(Encuadre.tapado("", ahi, 2304, 1296));
        int[] r = Encuadre.alrededor(new float[]{1200, 2200, 1290, 2300}, 2304, 1296);
        assertTrue(r[0] >= 0 && r[0] + r[2] <= 2304 && r[1] + r[2] <= 1296 && r[0] + r[2] >= 2300);
    }

    @Test public void unCocheAparcadoNoSeMueve() {
        float[] coche = {576, 720, 936, 1440}; // 10 x 5 cuadros
        assertTrue(Encuadre.parte(cuadros(10, 8, 11, 12), coche, 2304, 1296) < .3f); // Pasa alguien por delante.
        assertTrue(Encuadre.parte(cuadros(10, 8, 19, 12), coche, 2304, 1296) > .9f);
        assertEquals(0, Encuadre.tipo(0));
        assertEquals(1, Encuadre.tipo(2));
        assertEquals(2, Encuadre.tipo(16));
        assertEquals(-1, Encuadre.tipo(62));
    }
}
