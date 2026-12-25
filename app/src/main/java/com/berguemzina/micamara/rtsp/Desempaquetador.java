package com.berguemzina.micamara.rtsp;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Junta los paquetes RTP de una pista hasta tener imágenes enteras o trozos de sonido. */
final class Desempaquetador {
    private static final byte[] INICIO = {0, 0, 0, 1};
    private static final int MAXIMO = 8 << 20;

    private final Pista pista;
    private final Rtsp.Oyente oyente;
    private final Reloj reloj;
    private final boolean h265;

    private int siguiente = -1, horaCuadro;
    private boolean hayCuadro, roto, clave, conImagen, medioNal;
    private final ByteArrayOutputStream cuadro = new ByteArrayOutputStream(1 << 16);
    private final List<byte[]> cabeceras = new ArrayList<>(Arrays.asList(null, null, null));
    private boolean cabecerasNuevas;
    /** Se ha perdido algo: las siguientes imágenes solo dicen lo que cambia y saldrían grises o emborronadas. */
    private boolean esperaClave;
    private boolean vista;
    private ByteArrayOutputStream suelto; // la cabecera que se está recibiendo a trozos

    Desempaquetador(Pista pista, Rtsp.Oyente oyente) {
        this.pista = pista;
        this.oyente = oyente;
        reloj = new Reloj(pista.reloj);
        h265 = "H265".equals(pista.codec);
        for (byte[] p : pista.parametros) guardarCabecera(p);
    }

    void paquete(byte[] b, int n) {
        if (n < 12 || (b[0] & 0xC0) != 0x80) return;
        if ((b[1] & 0x7F) != pista.tipo) return;
        int desde = 12 + 4 * (b[0] & 15);
        if ((b[0] & 0x10) != 0) {
            if (desde + 4 > n) return;
            desde += 4 + 4 * u16(b, desde + 2);
        }
        int hasta = n;
        if ((b[0] & 0x20) != 0) hasta -= b[n - 1] & 255;
        if (desde >= hasta) return;
        boolean marca = (b[1] & 0x80) != 0;
        int numero = u16(b, 2);
        int hora = (b[4] & 255) << 24 | (b[5] & 255) << 16 | (b[6] & 255) << 8 | (b[7] & 255);
        boolean falta = siguiente >= 0 && numero != siguiente;
        siguiente = numero + 1 & 0xFFFF;

        if (!pista.esVideo) {
            sonido(b, desde, hasta, hora);
            return;
        }
        if (hayCuadro && hora != horaCuadro) {
            if (falta) roto = true;
            soltar();
        }
        if (!hayCuadro) {
            hayCuadro = true;
            horaCuadro = hora;
            if (falta) {
                esperaClave = true;
                roto = !esPrincipio(b, desde, hasta);
            }
        } else if (falta) {
            roto = true;
        }
        if (h265) video265(b, desde, hasta);
        else video264(b, desde, hasta);
        if (cuadro.size() > MAXIMO) roto = true;
        // Algunas cámaras ponen la marca también en las cabeceras: solo cuenta si ya hay imagen.
        if (marca && conImagen) soltar();
    }

    /** ¿Empieza aquí una imagen? Lo dicen las cabeceras o el primer bit del primer trozo. */
    private boolean esPrincipio(byte[] b, int i, int fin) {
        int t = tipo(b[i]), n = h265 ? 2 : 1;
        if (t == (h265 ? 48 : 24)) return true;
        if (t == (h265 ? 49 : 28)) {
            if (fin - i < n + 2 || (b[i + n] & 0x80) == 0) return false;
            t = b[i + n] & (h265 ? 63 : 31);
            n++;
        }
        if (h265 ? t >= 32 && t <= 35 : t >= 6 && t <= 9) return true;
        return fin - i > n && (b[i + n] & 0x80) != 0;
    }

    private void video264(byte[] b, int i, int fin) {
        int t = b[i] & 31;
        if (t >= 1 && t <= 23) {
            nal(b, i, fin);
        } else if (t == 24) {
            for (i++; i + 2 < fin; ) {
                int n = u16(b, i);
                i += 2;
                if (n == 0 || i + n > fin) break;
                nal(b, i, i + n);
                i += n;
            }
        } else if (t == 28 && fin - i > 2) {
            int f = b[i + 1];
            trozo(b, i + 2, fin, (f & 0x80) != 0, (f & 0x40) != 0, new byte[]{(byte) (b[i] & 0xE0 | f & 31)});
        }
    }

    private void video265(byte[] b, int i, int fin) {
        if (fin - i < 3) return;
        int t = b[i] >> 1 & 63;
        if (t == 48) {
            for (i += 2; i + 2 < fin; ) {
                int n = u16(b, i);
                i += 2;
                if (n < 2 || i + n > fin) break;
                nal(b, i, i + n);
                i += n;
            }
        } else if (t == 49) {
            int f = b[i + 2];
            if (fin - i > 3) trozo(b, i + 3, fin, (f & 0x80) != 0, (f & 0x40) != 0, new byte[]{(byte) (b[i] & 0x81 | (f & 63) << 1), b[i + 1]});
        } else if (t < 48) {
            nal(b, i, fin);
        }
    }

    private void nal(byte[] b, int i, int fin) {
        medioNal = false;
        suelto = null;
        mirar(b, i, fin);
        cuadro.write(INICIO, 0, 4);
        cuadro.write(b, i, fin - i);
        if (esCabecera(b[i])) guardarCabecera(Arrays.copyOfRange(b, i, fin));
    }

    private void trozo(byte[] b, int i, int fin, boolean primero, boolean ultimo, byte[] cab) {
        if (primero) {
            mirar(cab, 0, cab.length);
            cuadro.write(INICIO, 0, 4);
            cuadro.write(cab, 0, cab.length);
            medioNal = true;
            suelto = esCabecera(cab[0]) ? new ByteArrayOutputStream() : null;
            if (suelto != null) suelto.write(cab, 0, cab.length);
        } else if (!medioNal) {
            roto = true; // Falta el principio.
            return;
        }
        cuadro.write(b, i, fin - i);
        if (suelto != null) suelto.write(b, i, fin - i);
        if (ultimo) {
            medioNal = false;
            if (suelto != null && !roto) guardarCabecera(suelto.toByteArray());
            suelto = null;
        }
    }

    private int tipo(byte cab) {
        return h265 ? cab >> 1 & 63 : cab & 31;
    }

    private void mirar(byte[] b, int i, int fin) {
        int t = tipo(b[i]);
        if (h265 ? t < 32 : t >= 1 && t <= 5) conImagen = true;
        if (h265 ? t >= 16 && t <= 21 : t == 5) clave = true;
    }

    private boolean esCabecera(byte cab) {
        int t = tipo(cab);
        return h265 ? t >= 32 && t <= 34 : t == 7 || t == 8;
    }

    private void guardarCabecera(byte[] nal) {
        int t = tipo(nal[0]);
        int sitio = h265 ? t - 32 : t - 6;
        if (sitio < 0 || sitio > 2) return;
        if (Arrays.equals(cabeceras.get(sitio), nal)) return;
        cabeceras.set(sitio, nal);
        cabecerasNuevas = true;
    }

    private void soltar() {
        byte[] datos = cuadro.toByteArray();
        boolean vale = conImagen && !roto && !medioNal, k = clave;
        if (roto || medioNal) esperaClave = true;
        int hora = horaCuadro;
        cuadro.reset();
        hayCuadro = roto = clave = conImagen = medioNal = false;
        suelto = null;
        if (!vale || ((!vista || esperaClave) && !k)) return; // No se puede empezar por la mitad.
        if (k && cabecerasNuevas) {
            byte[] sps = cabeceras.get(1), pps = cabeceras.get(2);
            if (sps == null || pps == null || (h265 && cabeceras.get(0) == null)) return;
            int[] m = Medida.leer(sps, h265);
            oyente.formato(pista, h265 ? unir(cabeceras.get(0), sps, pps) : unir(sps), h265 ? null : unir(pps), m == null ? 0 : m[0], m == null ? 0 : m[1]);
            cabecerasNuevas = false;
        } else if (!vista) {
            return;
        }
        vista = true;
        esperaClave = false;
        oyente.imagen(datos, k, reloj.us(hora, System.nanoTime() / 1000));
    }

    private void sonido(byte[] b, int i, int fin, int hora) {
        long ahora = System.nanoTime() / 1000;
        if (!"AAC".equals(pista.codec)) {
            oyente.sonido(Arrays.copyOfRange(b, i, fin), reloj.us(hora, ahora));
            return;
        }
        if (fin - i < 2) return;
        int por = pista.bitsLargo + pista.bitsIndice;
        if (por <= 0 || por > 32) return;
        int bits = u16(b, i), datos = i + 2 + (bits + 7) / 8, p = (i + 2) * 8;
        if (datos > fin) return;
        for (int k = 0; k < bits / por; k++) {
            int n = 0;
            for (int j = 0; j < pista.bitsLargo; j++, p++) n = n << 1 | (b[p >> 3] >> (7 - (p & 7)) & 1);
            p += pista.bitsIndice;
            if (n <= 0 || datos + n > fin) return;
            oyente.sonido(Arrays.copyOfRange(b, datos, datos + n), reloj.us(hora + k * 1024, ahora));
            datos += n;
        }
    }

    private static byte[] unir(byte[]... nals) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        for (byte[] n : nals) {
            o.write(INICIO, 0, 4);
            o.write(n, 0, n.length);
        }
        return o.toByteArray();
    }

    static int u16(byte[] b, int i) {
        return (b[i] & 255) << 8 | (b[i + 1] & 255);
    }
}
