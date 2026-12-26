package com.berguemzina.micamara;

import java.nio.ByteBuffer;

/** Las cuentas para enseñarle una imagen al detector de personas: qué trozo mirar y cómo encogerlo. */
final class Encuadre {
    static final int LADO = 320;

    private Encuadre() {}

    /** El cuadrado {x, y, lado} que rodea lo que se ha movido, con sitio de sobra. */
    static int[] recorte(boolean[] donde, int an, int al) {
        int x0 = Movimiento.ANCHO, y0 = Movimiento.ALTO, x1 = -1, y1 = -1;
        for (int i = 0; i < donde.length; i++) {
            if (!donde[i]) continue;
            int x = i % Movimiento.ANCHO, y = i / Movimiento.ANCHO;
            x0 = Math.min(x0, x);
            y0 = Math.min(y0, y);
            x1 = Math.max(x1, x);
            y1 = Math.max(y1, y);
        }
        if (x1 < 0) return new int[]{0, 0, Math.max(an, al)};
        float cx = (x0 + x1 + 1) / 2f * an / Movimiento.ANCHO, cy = (y0 + y1 + 1) / 2f * al / Movimiento.ALTO;
        float mide = Math.max((x1 - x0 + 1f) * an / Movimiento.ANCHO, (y1 - y0 + 1f) * al / Movimiento.ALTO);
        int lado = Math.round(Math.min(Math.min(an, al), Math.max(mide * 1.8f, Math.min(an, al) * .4f)));
        return new int[]{Math.round(Math.max(0, Math.min(an - lado, cx - lado / 2f))), Math.round(Math.max(0, Math.min(al - lado, cy - lado / 2f))), lado};
    }

    /** ¿Está la persona donde se ha movido algo? Alguien quieto en la calle tapada no cuenta. caja: arriba, izquierda, abajo, derecha, en puntos de la imagen. */
    static boolean toca(boolean[] donde, float[] caja, int an, int al) {
        float cx = (float) an / Movimiento.ANCHO, cy = (float) al / Movimiento.ALTO;
        for (int i = 0; i < donde.length; i++) {
            if (!donde[i]) continue;
            float x = i % Movimiento.ANCHO * cx, y = i / Movimiento.ANCHO * cy;
            if (x < caja[3] && x + cx > caja[1] && y < caja[2] && y + cy > caja[0]) return true;
        }
        return false;
    }

    /** Qué es cada cosa que sabe el detector: 0 persona, 1 coche o moto, 2 animal, -1 nada que interese. */
    static int tipo(int clase) {
        return switch (clase) {
            case 0 -> 0;
            case 2, 3, 5, 7 -> 1; // Coche, moto, autobús y camión
            case 16, 17, 18, 19, 20 -> 2; // Gato, perro, caballo, oveja y vaca
            default -> -1;
        };
    }

    /**
     * Qué parte de su anchura se está moviendo, de 0 a 1. Un coche oscuro que pasa solo cambia a ratos, pero de punta a punta;
     * uno aparcado por el que cruza alguien, solo en el trozo que le tapan.
     */
    static float parte(boolean[] donde, float[] caja, int an, int al) {
        float cx = (float) an / Movimiento.ANCHO, cy = (float) al / Movimiento.ALTO;
        int todas = 0, mueven = 0;
        for (int x = 0; x < Movimiento.ANCHO; x++) {
            if ((x + .5f) * cx < caja[1] || (x + .5f) * cx > caja[3]) continue;
            todas++;
            for (int y = 0; y < Movimiento.ALTO; y++) {
                if ((y + 1) * cy <= caja[0] || y * cy >= caja[2] || !donde[y * Movimiento.ANCHO + x]) continue;
                mueven++;
                break;
            }
        }
        return todas == 0 ? toca(donde, caja, an, al) ? 1 : 0 : (float) mueven / todas;
    }

    /** Las dos puntas, o null si no hay línea o no se entiende. */
    static float[] linea(String s) {
        String[] x = s.split(",");
        if (x.length != 4) return null;
        try {
            float[] l = new float[4];
            for (int i = 0; i < 4; i++) l[i] = Float.parseFloat(x[i]);
            return l;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** ¿Pisa esa persona el lado que avisa? Cuentan los pies: el centro de abajo de la caja. */
    static boolean pisa(float[] l, float[] caja, int an, int al) {
        float x = (caja[1] + caja[3]) / 2 / an, y = Math.min(1, caja[2] / al);
        return (l[2] - l[0]) * (y - l[1]) - (l[3] - l[1]) * (x - l[0]) > 0;
    }

    /** Un cuadrado con sitio alrededor de donde estaba alguien, por si sigue ahí. */
    static int[] alrededor(float[] caja, int an, int al) {
        float cx = (caja[1] + caja[3]) / 2, cy = (caja[0] + caja[2]) / 2, mide = Math.max(caja[3] - caja[1], caja[2] - caja[0]);
        int lado = Math.round(Math.min(Math.min(an, al), Math.max(mide * 1.6f, Math.min(an, al) * .4f)));
        return new int[]{Math.round(Math.max(0, Math.min(an - lado, cx - lado / 2f))), Math.round(Math.max(0, Math.min(al - lado, cy - lado / 2f))), lado};
    }

    /** ¿Tiene los pies en un cuadro tapado? zona: 16 x 9. */
    static boolean tapado(String zona, float[] caja, int an, int al) {
        if (zona.length() != 144) return false;
        int x = Math.max(0, Math.min(15, (int) ((caja[1] + caja[3]) / 2 / an * 16))), y = Math.max(0, Math.min(8, (int) (caja[2] / al * 9)));
        return zona.charAt(y * 16 + x) == '1';
    }

    /** Pone ese cuadrado, en rojo, verde y azul, a la medida del detector. Lo que cae fuera de la imagen queda gris. */
    static void pintar(byte[] nv21, int an, int al, int[] r, ByteBuffer a) {
        float paso = (float) r[2] / LADO;
        int n = Math.max(1, Math.min(4, Math.round(paso)));
        int color = an * al;
        for (int j = 0; j < LADO; j++) {
            for (int i = 0; i < LADO; i++) {
                int cx = r[0] + (int) ((i + .5f) * paso), cy = r[1] + (int) ((j + .5f) * paso);
                if (cx >= an || cy >= al) {
                    a.put((byte) 127).put((byte) 127).put((byte) 127);
                    continue;
                }
                int suma = 0;
                for (int k = 0; k < n; k++) {
                    int y = Math.min(al - 1, r[1] + (int) ((j + (k + .5f) / n) * paso)) * an;
                    for (int q = 0; q < n; q++) suma += nv21[y + Math.min(an - 1, r[0] + (int) ((i + (q + .5f) / n) * paso))] & 255;
                }
                int c = color + cy / 2 * an + (cx & ~1);
                float y = 1.164f * ((float) suma / (n * n) - 16), v = (nv21[c] & 255) - 128, u = (nv21[c + 1] & 255) - 128;
                a.put(punto(y + 1.596f * v)).put(punto(y - .392f * u - .813f * v)).put(punto(y + 2.017f * u));
            }
        }
    }

    private static byte punto(float x) {
        return (byte) Math.max(0, Math.min(255, Math.round(x)));
    }
}
